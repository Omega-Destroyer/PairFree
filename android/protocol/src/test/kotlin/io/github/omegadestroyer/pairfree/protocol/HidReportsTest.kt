package io.github.omegadestroyer.pairfree.protocol

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The descriptors are written by hand after the HID specification: a dongle's own was not recorded. */
class HidReportsTest {
    private fun hex(text: String) = text.trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()

    /** Volume and play keys in a one-byte report 1. */
    private val keys = "05 0c 09 01 a1 01 85 01 15 00 25 01 09 e9 09 ea 75 01 95 02 81 02 95 06 81 03 c0"

    /** A vendor collection on [page] with [count]-byte reports [id] in both directions. */
    private fun vendor(page: String, id: String, count: String) =
        "06 $page 09 01 a1 01 85 $id 15 00 26 ff 00 75 08 95 $count 09 02 81 02 09 03 91 02 c0"

    @Test
    fun theSizesComeFromTheCollectionAskedFor() {
        val reports = HidReports.find(hex("$keys ${vendor("a1 ff", "33", "1f")} ${vendor("a2 ff", "34", "3d")}"), 0xFFA2, 0x34)!!
        assertEquals(62, reports.output)
        assertEquals(62, reports.input)
    }

    @Test
    fun theLongestInputReportCounts() {
        val reports = HidReports.find(hex("${vendor("99 ff", "35", "3f")} ${vendor("a2 ff", "34", "13")}"), 0xFFA2, 0x34)!!
        assertEquals(20, reports.output)
        assertEquals(64, reports.input)
    }

    @Test
    fun anotherPageOrReportIsNotTaken() {
        assertNull(HidReports.find(hex("$keys ${vendor("00 ff", "34", "3f")}"), 0xFFA2, 0x34))
        assertNull(HidReports.find(hex(vendor("a2 ff", "33", "3f")), 0xFFA2, 0x34))
    }

    @Test
    fun pushPopAndAUsageWithItsPageAreRead() {
        // The page comes from a four-byte usage, and the pushed report size is back after the pop.
        val reports = HidReports.find(hex("05 01 75 08 95 0f 85 34 0b 01 00 a2 ff a1 01 a4 75 01 b4 09 02 81 02 09 03 91 02 c0"), 0xFFA2, 0x34)!!
        assertEquals(16, reports.output)
    }

    @Test
    fun aBrokenDescriptorIsRefused() {
        assertNull(HidReports.find(ByteArray(0), 0xFFA2, 0x34))
        assertNull(HidReports.find(hex("06 a2"), 0xFFA2, 0x34))
        assertNull(HidReports.find(hex("fe"), 0xFFA2, 0x34))
        assertNull(HidReports.find(hex("b4"), 0xFFA2, 0x34))
    }
}
