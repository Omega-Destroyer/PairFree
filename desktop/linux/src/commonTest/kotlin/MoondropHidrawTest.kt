package io.github.omegadestroyer.pairfree.linux

import kotlin.test.Test
import kotlin.test.assertEquals

class MoondropHidrawTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun theOutputReportOfAVendorCollectionIsItsBytesWithTheReportId() {
        // Usage page FF00, usage 1, collection, report id 4B, 63 bytes of input and 63 bytes of output, end of collection.
        val descriptor = bytes(0x06, 0x00, 0xFF, 0x09, 0x01, 0xA1, 0x01, 0x85, 0x4B, 0x75, 0x08, 0x95, 0x3F, 0x09, 0x01, 0x81, 0x02, 0x09, 0x01, 0x91, 0x02, 0xC0)
        assertEquals(64, MoondropHidraw.outputBytes(descriptor))
    }

    @Test
    fun aCollectionOfAStandardPageOrWithoutOutputHasNoOutputBytes() {
        // Consumer control (page 0C) with an output item, and a vendor page with input only.
        assertEquals(0, MoondropHidraw.outputBytes(bytes(0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x75, 0x08, 0x95, 0x04, 0x91, 0x02, 0xC0)))
        assertEquals(0, MoondropHidraw.outputBytes(bytes(0x06, 0x00, 0xFF, 0x09, 0x01, 0xA1, 0x01, 0x75, 0x08, 0x95, 0x04, 0x81, 0x02, 0xC0)))
    }

    @Test
    fun theKeyNeverHoldsThePath() {
        assertEquals(true, MoondropHidraw.key("hidraw3").startsWith("usb:35d8:"))
        assertEquals(false, MoondropHidraw.key("hidraw3").contains("hidraw"))
    }
}
