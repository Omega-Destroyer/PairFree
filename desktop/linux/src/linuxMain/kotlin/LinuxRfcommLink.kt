@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.protocol.FrameParser
import kotlin.concurrent.atomics.AtomicInt
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import platform.posix.EAGAIN
import platform.posix.EINTR
import platform.posix.EWOULDBLOCK
import platform.posix.MSG_NOSIGNAL
import platform.posix.POLLIN
import platform.posix.POLLOUT
import platform.posix.SHUT_RDWR
import platform.posix.close as closeSocket
import platform.posix.errno
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recv
import platform.posix.send
import platform.posix.shutdown

/**
 * The classic serial channel, over BlueZ's `org.bluez.Profile1` mechanism ([LinuxProfile]): BlueZ itself opens the
 * RFCOMM socket (resolving [service]'s channel with its own SDP client) and hands the already-connected socket
 * to PairFree as a Unix file descriptor over D-Bus. No `socket(AF_BLUETOOTH, ...)` is opened in this process,
 * which is what lets this channel work inside Flatpak's sandbox too (its seccomp filter refuses that syscall
 * outright, `errno 97`, with no finish-args token to lift it; `flatpak/io.github.omegadestroyer.PairFree.yml`).
 * Once BlueZ has handed over the descriptor, sending and receiving on it are exactly as before: a kernel RFCOMM
 * socket either way.
 */
internal class LinuxRfcommLink(
    private val address: String,
    private val service: String,
    private val log: ((String) -> Unit)?,
) : ControlLink {
    private val descriptor = AtomicInt(UNOPENED)
    // How many send/recv syscalls are between their fd check and actually running: close() waits for this to reach
    // zero before freeing the fd number, so a close()+reopen elsewhere can never have a stale syscall land on its
    // new, same-numbered socket (a closed fd is free for the kernel to hand straight back out).
    private val inFlight = AtomicInt(0)
    private val writeLock = Mutex()
    private var lastWrite: TimeMark? = null

    /** True once registered as using [fd]; a close() already past its own check wins, so a late caller gets false. */
    private fun beginIo(fd: Int): Boolean {
        inFlight.fetchAndAdd(1)
        if (descriptor.load() == fd) return true
        inFlight.fetchAndAdd(-1)
        return false
    }

    private fun endIo() {
        inFlight.fetchAndAdd(-1)
    }

    override suspend fun connect() {
        if (descriptor.load() != UNOPENED) throw IOException("link is already closed or connected")
        val fd = LinuxProfile.connect(address, service, log)
        if (!descriptor.compareAndSet(UNOPENED, fd)) {
            withContext(Dispatchers.IO) { closeSocket(fd) }
            throw IOException("link was closed while BlueZ was opening its service")
        }
    }

    override suspend fun send(frame: ByteArray): Unit = writeLock.withLock {
        val wait = lastWrite?.let { WRITE_GAP_MS - it.elapsedNow().inWholeMilliseconds } ?: 0
        if (wait > 0) delay(wait)
        withContext(Dispatchers.IO) {
            val fd = descriptor.load()
            if (fd < 0) throw IOException("not connected")
            var sent = 0
            while (sent < frame.size) {
                if (!beginIo(fd)) throw IOException("RFCOMM channel closed")
                val count = try {
                    sendReady(fd, frame, sent)
                } finally {
                    endIo()
                }
                if (count <= 0L) throw IOException("RFCOMM send failed (errno $errno)")
                sent += count.toInt()
            }
        }
        lastWrite = TimeSource.Monotonic.markNow()
        log?.let { logger ->
            val frames = FrameParser().feed(frame)
            if (frames.isEmpty()) {
                logger("send " + frame.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') })
            } else {
                frames.forEach { logger("send $it") }
            }
        }
    }

    override fun reads(): Flow<ByteArray> = flow {
        val buffer = ByteArray(1024)
        while (true) {
            val fd = descriptor.load()
            if (fd < 0) throw IOException("RFCOMM channel closed")
            if (!beginIo(fd)) throw IOException("RFCOMM channel closed")
            val count = try {
                receiveReady(fd, buffer)
            } finally {
                endIo()
            }
            if (count <= 0L) throw IOException("RFCOMM channel closed (errno $errno)")
            emit(buffer.copyOf(count.toInt()))
        }
    }.flowOn(Dispatchers.IO)

    override fun close() {
        while (true) {
            val fd = descriptor.load()
            if (fd == CLOSED) return
            if (descriptor.compareAndSet(fd, CLOSED)) {
                if (fd >= 0) {
                    // Wakes a blocked recv() (returns 0), a blocked send() (fails) and a poll() at once, without yet
                    // freeing the fd number for the kernel to reuse.
                    shutdown(fd, SHUT_RDWR)
                    // Every read/write checks descriptor against its own fd before running one; this waits for
                    // whichever are already past that check (and so still own a use of this fd) to finish, which
                    // shutdown() above makes prompt, before the fd number is actually freed by closeSocket.
                    while (inFlight.load() > 0) Unit
                    closeSocket(fd)
                }
                return
            }
        }
    }

    /**
     * BlueZ hands the RFCOMM descriptor over non-blocking, just as it does GATT's descriptors ([LinuxGatt]);
     * a `recv()` that finds nothing waiting is [EAGAIN], not the end of the channel. Wait with `poll` and try again.
     * Runs inside [beginIo]/[endIo] so [close]'s shutdown wakes the wait and its fd cannot be reused underneath us.
     */
    private fun receiveReady(fd: Int, buffer: ByteArray): Long = memScoped {
        val waiting = alloc<pollfd>()
        waiting.fd = fd
        waiting.events = POLLIN.convert()
        waiting.revents = 0
        while (true) {
            val count = buffer.usePinned { recv(fd, it.addressOf(0), buffer.size.toULong(), 0) }
            if (count >= 0L) return@memScoped count
            val failure = errno
            if (failure == EINTR) continue
            if (failure != EAGAIN && failure != EWOULDBLOCK) return@memScoped -1L
            waiting.revents = 0
            val ready = poll(waiting.ptr, 1.convert(), -1)
            if (ready < 0 && errno != EINTR) return@memScoped -1L
        }
        @Suppress("UNREACHABLE_CODE")
        0L
    }

    /** The send side of [receiveReady]: wait for room when the non-blocking socket's buffer is full. */
    private fun sendReady(fd: Int, frame: ByteArray, offset: Int): Long = memScoped {
        val waiting = alloc<pollfd>()
        waiting.fd = fd
        waiting.events = POLLOUT.convert()
        waiting.revents = 0
        while (true) {
            val count = frame.usePinned { send(fd, it.addressOf(offset), (frame.size - offset).toULong(), MSG_NOSIGNAL) }
            if (count >= 0L) return@memScoped count
            val failure = errno
            if (failure == EINTR) continue
            if (failure != EAGAIN && failure != EWOULDBLOCK) return@memScoped -1L
            waiting.revents = 0
            val ready = poll(waiting.ptr, 1.convert(), -1)
            if (ready < 0 && errno != EINTR) return@memScoped -1L
        }
        @Suppress("UNREACHABLE_CODE")
        0L
    }

    private companion object {
        const val UNOPENED = -1
        const val CLOSED = -2
        const val WRITE_GAP_MS = 50L
    }
}
