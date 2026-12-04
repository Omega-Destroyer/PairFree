@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropModels
import kotlin.concurrent.atomics.AtomicInt
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import platform.posix.O_RDWR
import platform.posix.POLLIN
import platform.posix.close as closeFile
import platform.posix.closedir
import platform.posix.errno
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.open as openFile
import platform.posix.opendir
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.read
import platform.posix.readdir
import platform.posix.write

/**
 * Moondrop's USB products on Linux through hidraw (docs/moondrop/PROTOCOL.md sections 6 and 10): the vendor-defined HID collections of vendor 35D8 whose HID name is a
 * product of the catalogue. The sysfs entry of each hidraw node says the vendor, the name and the report descriptor, from which the size of the output report is read.
 * The node needs read and write access (a udev rule or membership of the right group), which a failed open reports.
 */
internal object MoondropHidraw {
    private const val SYSFS = "/sys/class/hidraw"

    class Node(val name: String, val product: String, val outputBytes: Int)

    /** Never put the device path itself into settings or a report. */
    fun key(name: String): String = "usb:35d8:" + name.hashCode().toUInt().toString(16)

    private fun readFile(path: String, limit: Int = 8192): ByteArray? {
        val file = fopen(path, "r") ?: return null
        try {
            val buffer = ByteArray(limit)
            val count = buffer.usePinned { fread(it.addressOf(0), 1.convert(), limit.convert(), file) }.toInt()
            return buffer.copyOf(count)
        } finally {
            fclose(file)
        }
    }

    private fun entries(path: String): List<String> {
        val dir = opendir(path) ?: return emptyList()
        try {
            val out = mutableListOf<String>()
            while (true) {
                val entry = readdir(dir) ?: break
                val name = entry.pointed.d_name.toKString()
                if (name.startsWith("hidraw")) out += name
            }
            return out
        } finally {
            closedir(dir)
        }
    }

    /**
     * The bytes of the output report of the vendor-defined collection (usage page 0xFF00 or above) in a HID report descriptor, the report id included; 0 when it has none.
     * Items are read as the descriptor's short items: a size in the low two bits (3 meaning 4 bytes), a type and a tag.
     */
    fun outputBytes(descriptor: ByteArray): Int {
        var page = 0
        var size = 0
        var count = 0
        var id = 0
        var vendor = false
        var bits = 0
        var i = 0
        while (i < descriptor.size) {
            val prefix = descriptor[i].toInt() and 0xFF
            if (prefix == 0xFE) { i += 2 + (descriptor.getOrElse(i + 1) { 0 }.toInt() and 0xFF); continue }
            val length = when (prefix and 3) { 3 -> 4; else -> prefix and 3 }
            var value = 0
            for (b in 0 until length) value = value or ((descriptor.getOrElse(i + 1 + b) { 0 }.toInt() and 0xFF) shl (8 * b))
            when (prefix and 0xFC) {
                0x04 -> { page = value; vendor = page >= 0xFF00 }
                0x74 -> size = value
                0x94 -> count = value
                0x84 -> id = value
                0x90 -> if (vendor && (value and 1) == 0) bits += size * count
            }
            i += 1 + length
        }
        return if (bits == 0) 0 else 1 + (bits + 7) / 8
    }

    fun nodes(): List<Node> = entries(SYSFS).mapNotNull { name ->
        val uevent = readFile("$SYSFS/$name/device/uevent")?.decodeToString() ?: return@mapNotNull null
        val fields = uevent.lines().mapNotNull { line -> line.indexOf('=').takeIf { it > 0 }?.let { line.substring(0, it) to line.substring(it + 1) } }.toMap()
        val id = fields["HID_ID"]?.split(":") ?: return@mapNotNull null
        if (id.size < 3 || id[1].toLongOrNull(16) != 0x35D8L) return@mapNotNull null
        val hidName = fields["HID_NAME"]?.trim() ?: return@mapNotNull null
        val product = MoondropModels.ALL.firstOrNull { it.usb && (hidName.equals(it.name, true) || hidName.endsWith(" " + it.name, true)) } ?: return@mapNotNull null
        val bytes = outputBytes(readFile("$SYSFS/$name/device/report_descriptor") ?: return@mapNotNull null)
        if (bytes < 11) return@mapNotNull null
        Node(name, product.name, bytes)
    }

    fun devices(): List<Paired> = nodes().map { Paired(key(it.name), it.product, Brand.MOONDROP, model = it.product, wired = true) }

    fun open(address: String): MoondropHidrawLink {
        val node = nodes().firstOrNull { key(it.name) == address } ?: throw IOException("the Moondrop USB product is no longer connected")
        return MoondropHidrawLink("/dev/${node.name}", node.outputBytes)
    }
}

internal class MoondropHidrawLink(private val path: String, private val outputSize: Int) : ControlLink {
    private val descriptor = AtomicInt(UNOPENED)
    private val writeLock = Mutex()

    override suspend fun connect() = withContext(Dispatchers.IO) {
        if (descriptor.load() != UNOPENED) throw IOException("link is already closed or connected")
        val fd = openFile(path, O_RDWR)
        if (fd < 0) throw IOException("could not open $path (errno $errno): the user needs read and write access to the hidraw node")
        if (!descriptor.compareAndSet(UNOPENED, fd)) {
            closeFile(fd)
            throw IOException("link was closed while opening")
        }
    }

    /** A report is the frame (it starts with the report id) padded with zeros to the collection's output size. */
    override suspend fun send(frame: ByteArray): Unit = writeLock.withLock {
        withContext(Dispatchers.IO) {
            val fd = descriptor.load()
            if (fd < 0) throw IOException("not connected")
            if (frame.size > outputSize) throw IOException("a Moondrop USB report of ${frame.size} bytes does not fit $outputSize")
            val report = frame.copyOf(outputSize)
            val count = report.usePinned { write(fd, it.addressOf(0), report.size.convert()) }
            if (count.toInt() != report.size) throw IOException("could not send a complete Moondrop USB report (errno $errno)")
        }
    }

    override fun reads(): Flow<ByteArray> = flow {
        val buffer = ByteArray(1024)
        while (true) {
            val fd = descriptor.load()
            if (fd < 0) throw IOException("the Moondrop USB channel is closed")
            // Wait in short turns so that close() is noticed.
            val ready = memScoped {
                val p = alloc<pollfd>()
                p.fd = fd
                p.events = POLLIN.convert()
                poll(p.ptr, 1.convert(), POLL_MS)
            }
            if (ready < 0) throw IOException("the Moondrop USB channel failed (errno $errno)")
            if (ready == 0) continue
            val count = buffer.usePinned { read(fd, it.addressOf(0), buffer.size.convert()) }.toInt()
            if (count <= 0) throw IOException("the Moondrop USB channel closed (errno $errno)")
            emit(buffer.copyOf(count))
        }
    }.flowOn(Dispatchers.IO)

    override fun close() {
        while (true) {
            val fd = descriptor.load()
            if (fd == CLOSED) return
            if (descriptor.compareAndSet(fd, CLOSED)) {
                if (fd >= 0) closeFile(fd)
                return
            }
        }
    }

    private companion object {
        const val UNOPENED = -1
        const val CLOSED = -2
        const val POLL_MS = 200
    }
}
