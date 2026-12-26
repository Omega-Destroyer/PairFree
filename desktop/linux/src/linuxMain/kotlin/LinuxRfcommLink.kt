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
import platform.posix.MSG_NOSIGNAL
import platform.posix.SHUT_RDWR
import platform.posix.close as closeSocket
import platform.posix.recv
import platform.posix.send
import platform.posix.shutdown
import platform.posix.errno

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
    private val writeLock = Mutex()
    private var lastWrite: TimeMark? = null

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
                if (descriptor.load() != fd) throw IOException("RFCOMM channel closed")
                val count = frame.usePinned {
                    send(fd, it.addressOf(sent), (frame.size - sent).toULong(), MSG_NOSIGNAL)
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
            val count = buffer.usePinned { recv(fd, it.addressOf(0), buffer.size.toULong(), 0) }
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
                    shutdown(fd, SHUT_RDWR)
                    closeSocket(fd)
                }
                return
            }
        }
    }

    private companion object {
        const val UNOPENED = -1
        const val CLOSED = -2
        const val WRITE_GAP_MS = 50L
    }
}
