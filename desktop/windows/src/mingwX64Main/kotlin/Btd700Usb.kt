package io.github.omegadestroyer.pairfree.windows

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Btd700Session
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Btd700Wire

/** Sennheiser's BTD 700 dongle on Windows: the vendor-defined HID collection with its control protocol (docs/sennheiser/PROTOCOL.md section 8). */
internal object Btd700Usb {
    const val KEY_PREFIX = "usb:3542:"
    private val interfacePrefix = "\\\\?\\hid#vid_${hex(Btd700Wire.VENDOR)}&pid_${hex(Btd700Wire.PRODUCT)}"

    private fun hex(value: Int) = value.toString(16).padStart(4, '0')

    /** Never put the device path itself into settings or a report. */
    private fun key(path: String): String = KEY_PREFIX + path.lowercase().hashCode().toUInt().toString(16)

    private fun paths(): List<String> = MoondropUsbHid.interfaces(interfacePrefix).filter { MoondropUsbHid.info(it)?.usagePage == Btd700Wire.USAGE_PAGE }

    fun devices(): List<Paired> = paths().map { Paired(key(it), "Sennheiser ${Btd700Session.NAME}", Brand.SENNHEISER, model = Btd700Session.NAME, wired = true) }

    fun path(address: String): String? = paths().firstOrNull { key(it) == address }
}
