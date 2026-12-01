@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.linux.bluez.AF_BLUETOOTH
import io.github.omegadestroyer.pairfree.linux.bluez.BTPROTO_RFCOMM
import io.github.omegadestroyer.pairfree.linux.bluez.sockaddr_rc
import io.github.omegadestroyer.pairfree.linux.bluez.str2ba
import io.github.omegadestroyer.pairfree.protocol.FrameParser
import kotlin.concurrent.atomics.AtomicInt
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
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
import platform.posix.SOCK_STREAM
import platform.posix.close as closeSocket
import platform.posix.connect as connectSocket
import platform.posix.recv
import platform.posix.send
import platform.posix.shutdown
import platform.posix.socket
import platform.posix.errno

internal class LinuxRfcommLink(
    private val address: String,
    private val service: String,
    private val log: ((String) -> Unit)?,
) : ControlLink {
    private val descriptor = AtomicInt(UNOPENED)
    private val writeLock = Mutex()
    private var lastWrite: TimeMark? = null

    override suspend fun connect() = withContext(Dispatchers.IO) {
        if (descriptor.load() != UNOPENED) throw IOException("link is already closed or connected")

        val normalizedAddress = normalizeBluetoothAddress(address)
        val channel = rfcommChannel(normalizedAddress, service)
        val fd = socket(AF_BLUETOOTH, SOCK_STREAM, BTPROTO_RFCOMM)
        if (fd < 0) throw IOException("could not create RFCOMM socket (errno $errno)")
        if (!descriptor.compareAndSet(UNOPENED, fd)) {
            closeSocket(fd)
            throw IOException("link was closed while resolving its service")
        }

        val result = memScoped {
            val remote = alloc<sockaddr_rc>()
            remote.rc_family = AF_BLUETOOTH.toUShort()
            remote.rc_channel = channel.toUByte()
            if (str2ba(normalizedAddress.cstr, remote.rc_bdaddr.ptr) != 0) {
                close()
                throw IOException("not a Bluetooth address: $address")
            }
            connectSocket(fd, remote.ptr.reinterpret(), sizeOf<sockaddr_rc>().convert())
        }
        if (result != 0) {
            val error = errno
            close()
            throw IOException("could not open RFCOMM channel $channel (errno $error)")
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
