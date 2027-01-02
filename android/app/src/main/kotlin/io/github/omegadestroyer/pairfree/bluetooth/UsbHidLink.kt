package io.github.omegadestroyer.pairfree.bluetooth

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import io.github.omegadestroyer.pairfree.protocol.HidReports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeoutException

/**
 * A control channel in the reports of a USB device's vendor-defined HID collection, as the desktop's `MoondropUsbLink` has it. Android gives an app a whole interface and
 * takes it from the system meanwhile: the headphones' volume and play keys, which the BTD 700 sends over the same interface, reach the phone again once this is closed
 * (`releaseInterface` gives the interface back to the system's driver). Sound runs over other interfaces, which are never touched.
 */
class UsbHidLink(
    private val manager: UsbManager,
    private val device: UsbDevice,
    private val usagePage: Int,
    private val reportId: Int,
    private val log: ((String) -> Unit)? = null,
) : ControlLink {
    private class Open(val connection: UsbDeviceConnection, val hid: UsbInterface, val input: UsbEndpoint, val output: UsbEndpoint?, val reports: HidReports)

    private val lock = Any()
    private var open: Open? = null
    private var closed = false

    /** Reads and writes under way. The last one frees the connection after [close]: Android must not free it under a waiting read. */
    private var users = 0
    private var reading: UsbRequest? = null

    override suspend fun connect(): Unit = withContext(Dispatchers.IO) {
        if (!manager.hasPermission(device)) throw IOException("Android was not allowed to open the USB device")
        val connection = manager.openDevice(device) ?: throw IOException("could not open the USB device")
        val found = try {
            find(connection)
        } catch (e: RuntimeException) {
            connection.close()
            throw e
        }
        if (found == null) {
            connection.close()
            throw IOException("the USB device has no control channel PairFree knows")
        }
        val taken = synchronized(lock) { (!closed && open == null).also { if (it) open = found } }
        if (!taken) {
            free(found)
            throw IOException("the USB channel is already opened or closed")
        }
    }

    /** The HID interface whose report descriptor has the collection. An interface must be claimed before its descriptor can be read; the others are given back. */
    private fun find(connection: UsbDeviceConnection): Open? {
        for (i in 0 until device.interfaceCount) {
            val hid = device.getInterface(i)
            if (hid.interfaceClass != UsbConstants.USB_CLASS_HID || hid.alternateSetting != 0) continue
            val endpoints = (0 until hid.endpointCount).map(hid::getEndpoint).filter { it.type == UsbConstants.USB_ENDPOINT_XFER_INT }
            val input = endpoints.firstOrNull { it.direction == UsbConstants.USB_DIR_IN } ?: continue
            if (!connection.claimInterface(hid, true)) {
                log?.invoke("USB interface ${hid.id} could not be claimed")
                continue
            }
            val descriptor = ByteArray(MAX_DESCRIPTOR)
            val size = connection.controlTransfer(READ_INTERFACE, GET_DESCRIPTOR, REPORT_DESCRIPTOR, hid.id, descriptor, descriptor.size, TRANSFER_MS)
            val reports = if (size > 0) HidReports.find(descriptor.copyOf(size), usagePage, reportId) else null
            log?.invoke("USB interface ${hid.id}: descriptor of $size bytes, ${reports?.let { "reports of ${it.input} and ${it.output} bytes" } ?: "not the control channel"}")
            if (reports != null) return Open(connection, hid, input, endpoints.firstOrNull { it.direction == UsbConstants.USB_DIR_OUT }, reports)
            connection.releaseInterface(hid)
        }
        return null
    }

    /** A report is the frame (it starts with the report id) padded with zeros to the report's size. */
    override suspend fun send(frame: ByteArray): Unit = withContext(Dispatchers.IO) {
        use { o ->
            if (frame.size > o.reports.output) throw IOException("a USB report of ${frame.size} bytes does not fit ${o.reports.output}")
            val report = frame.copyOf(o.reports.output)
            val sent = if (o.output != null) {
                o.connection.bulkTransfer(o.output, report, report.size, TRANSFER_MS)
            } else {
                o.connection.controlTransfer(WRITE_INTERFACE, SET_REPORT, OUTPUT_REPORT or reportId, o.hid.id, report, report.size, TRANSFER_MS)
            }
            if (sent != report.size) throw IOException("could not send a complete USB report ($sent of ${report.size} bytes)")
        }
    }

    override fun reads(): Flow<ByteArray> = flow {
        use { o ->
            val request = UsbRequest()
            var waiting = false
            try {
                if (!request.initialize(o.connection, o.input)) throw IOException("could not read from the USB device")
                synchronized(lock) { reading = request }
                val buffer = ByteBuffer.allocateDirect(o.reports.input)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    buffer.clear()
                    if (synchronized(lock) { closed } || !request.queue(buffer)) throw IOException("the USB channel closed")
                    waiting = true
                    while (waiting) {
                        try {
                            val done = o.connection.requestWait(WAIT_MS)
                            waiting = false
                            if (done == null) throw IOException("the USB channel closed")
                        } catch (_: TimeoutException) {
                            currentCoroutineContext().ensureActive()
                            if (synchronized(lock) { closed }) throw IOException("the USB channel closed")
                        }
                    }
                    if (buffer.position() > 0) emit(ByteArray(buffer.position()).also { buffer.flip(); buffer.get(it) })
                }
            } finally {
                synchronized(lock) { reading = null }
                // The system still writes into the buffer until the read is taken back.
                if (waiting && request.cancel()) {
                    try {
                        o.connection.requestWait(WAIT_MS)
                    } catch (_: TimeoutException) {
                    }
                }
                request.close()
            }
        }
    }.flowOn(Dispatchers.IO)

    override fun close() {
        val last = synchronized(lock) {
            closed = true
            reading?.cancel()
            if (users == 0) open.also { open = null } else null
        }
        last?.let(::free)
    }

    private inline fun use(work: (Open) -> Unit) {
        val o = synchronized(lock) {
            if (closed) null else open?.also { users++ }
        } ?: throw IOException("the USB channel is closed")
        try {
            work(o)
        } finally {
            val last = synchronized(lock) { if (--users == 0 && closed) open.also { open = null } else null }
            last?.let(::free)
        }
    }

    private fun free(o: Open) {
        o.connection.releaseInterface(o.hid)
        o.connection.close()
    }

    private companion object {
        /** Standard request to an interface, and the class request that writes a report where there is no output endpoint (USB HID 1.11, sections 7.1.1 and 7.2.2). */
        const val READ_INTERFACE = 0x81
        const val WRITE_INTERFACE = 0x21
        const val GET_DESCRIPTOR = 0x06
        const val REPORT_DESCRIPTOR = 0x2200
        const val SET_REPORT = 0x09
        const val OUTPUT_REPORT = 0x0200
        const val MAX_DESCRIPTOR = 4096
        const val TRANSFER_MS = 2_000
        const val WAIT_MS = 500L
    }
}
