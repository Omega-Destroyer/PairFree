package io.github.omegadestroyer.pairfree.bluetooth

import io.github.omegadestroyer.pairfree.protocol.sennheiser.Btd700Wire
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Android reads the dongles to open PairFree for from a file of its own, in decimal. */
class UsbDevicesTest {
    @Test
    fun theFileNamesTheDonglesPairFreeControls() {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/usb_devices.xml")).getElementsByTagName("usb-device")
        val ids = (0 until nodes.length).map { nodes.item(it).attributes.run { getNamedItem("vendor-id").nodeValue.toInt() to getNamedItem("product-id").nodeValue.toInt() } }
        assertEquals(listOf(Btd700Wire.VENDOR to Btd700Wire.PRODUCT), ids)
    }
}
