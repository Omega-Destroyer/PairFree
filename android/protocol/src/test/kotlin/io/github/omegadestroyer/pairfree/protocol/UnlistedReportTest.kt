package io.github.omegadestroyer.pairfree.protocol

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UnlistedReportTest {
    @Test
    fun theOwnersNameAndTheAddressAreMaskedAndTheReasonIsKept() {
        val device = UnlistedReport.Device("Tyler's EPOS C20", "00:11:22:33:44:55", 0x0400, 0x240404, "classic", listOf("0000110B-0000-1000-8000-00805F9B34FB"))
        val text = UnlistedReport.text(device, "no brand recognised from its name or services", "PairFree 1.2.3", "Phone, Android 15", "https://example.invalid")
        assertFalse("Tyler" in text)
        assertFalse("33:44:55" in text)
        assertTrue("Bluetooth name:  XXX's EPOS C20" in text)
        assertTrue("Address:         00:11:22:XX:XX:XX" in text)
        assertTrue("Android class:   audio/video (0x240404)" in text)
        assertTrue("Its services:    0000110b-0000-1000-8000-00805f9b34fb" in text)
        assertTrue("Why not listed:  no brand recognised" in text)
    }

    @Test
    fun aDeviceAndroidKnowsLittleAboutStillGivesAReport() {
        val text = UnlistedReport.text(UnlistedReport.Device(null, "AA:BB:CC:DD:EE:FF", null, null, "LE", emptyList()), "v", "a", "p", "i")
        assertTrue("Bluetooth name:  (none)" in text)
        assertTrue("Android class:   not given" in text)
        assertTrue("Its services:    none known to Android" in text)
    }

    @Test
    fun theScanForRenamedEarbudsIsInTheReport() {
        val device = UnlistedReport.Device("French Quack", "AA:BB:CC:DD:EE:FF", 0x0400, 0x240404, "classic", emptyList())
        assertTrue("Scan:            not run" in UnlistedReport.text(device, "v", "a", "p", "i"))
        val summary = AdvertScanSummary(3, 1, setOf(24), mapOf(Maker.QCY to 3), 0, emptySet())
        val text = UnlistedReport.text(device, "v", "a", "p", "i", summary.text())
        assertTrue("Scan:            scanned for renamed earbuds: 3 adverts from 1 sender, sizes [24], per brand qcy 3" in text)
        assertFalse("AA:BB:CC:DD" in text)
    }
}
