package io.github.omegadestroyer.pairfree.windows

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.jabra.JabraLinkWire

/** Jabra's Link 390 dongle on Windows: the vendor-defined HID collection that carries GNP (docs/jabra/PROTOCOL.md, "The Link 390 USB dongle"). */
internal object JabraLinkUsb {
    const val KEY_PREFIX = "usb:0b0e:"
    private val interfacePrefix = "\\\\?\\hid#vid_${JabraLinkWire.VENDOR.toString(16).padStart(4, '0')}&"

    /** Never put the device path itself into settings or a report. */
    private fun key(path: String): String = KEY_PREFIX + path.lowercase().hashCode().toUInt().toString(16)

    /** The product string tells the dongle from the other Jabra products with this vendor id; its product id differs between versions of the dongle. */
    private fun paths(): List<String> = MoondropUsbHid.interfaces(interfacePrefix).filter { path ->
        val info = MoondropUsbHid.info(path)
        info?.usagePage == JabraLinkWire.USAGE_PAGE && info.product.startsWith(JabraLinkWire.PRODUCT, ignoreCase = true)
    }

    fun devices(): List<Paired> = paths().map { Paired(key(it), JabraLinkWire.PRODUCT, Brand.JABRA, model = JabraLinkWire.PRODUCT, wired = true) }

    fun path(address: String): String? = paths().firstOrNull { key(it) == address }
}
