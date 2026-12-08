package io.github.omegadestroyer.pairfree.linux

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LinuxTransportTest {
    @Test
    fun describesTheDistributionForTheDeviceReport() {
        val name = linuxPrettyName()

        assertTrue(name.isNotBlank(), "os-release should name the distribution")
        assertTrue("PRETTY_NAME" !in name, "the key itself must not be reported")
    }

    @Test
    fun readsTheHostNameTheEarbudsAreIntroducedTo() {
        val name = LinuxTransport().hostName()

        if (name != null) assertTrue(name.isNotBlank())
    }

    @Test
    fun readsAClockTheSmartCaseCanKeep() {
        val time = LinuxTransport().localTime()

        assertNotNull(time)
        assertTrue(time.year in 2020..2100, "unexpected year ${time.year}")
        assertTrue(time.month in 1..12, "unexpected month ${time.month}")
        assertTrue(time.day in 1..31, "unexpected day ${time.day}")
        assertTrue(time.weekday in 0..6, "unexpected weekday ${time.weekday}")
        assertTrue(time.hour in 0..23, "unexpected hour ${time.hour}")
        assertTrue(time.minute in 0..59, "unexpected minute ${time.minute}")
        assertTrue(time.second in 0..60, "unexpected second ${time.second}")
    }

    @Test
    fun treatsTheClassicAddressAsTheLeTarget() {
        val target = LinuxTransport().at("AA:BB:CC:DD:EE:FF")

        assertEquals("AA:BB:CC:DD:EE:FF", target.address)
    }

    @Test
    fun canScanForLeAdverts() {
        assertTrue(LinuxTransport().mayScan)
    }

    @Test
    fun shortensBluetoothBaseUuidsForServiceData() {
        assertEquals("fddf", LinuxLeScan.shortUuid("0000FDDF-0000-1000-8000-00805F9B34FB"))
        assertEquals("12345678-1234-5678-9abc-def012345678", LinuxLeScan.shortUuid("12345678-1234-5678-9abc-def012345678"))
    }

    @Test
    fun anAdvertIsNewOnlyWhenItsContentChanges() {
        val base = LeAdvert("AA:BB:CC:DD:EE:FF", "", emptyMap(), emptyList(), emptyMap())
        val same = LeAdvert("AA:BB:CC:DD:EE:FF", "", emptyMap(), emptyList(), emptyMap())
        val named = base.copy(name = "JBL")
        val withData = base.copy(manufacturer = mapOf(1 to byteArrayOf(1, 2)))

        with(LinuxLeScan) {
            assertEquals(base.signature(), same.signature())
            assertNotEquals(base.signature(), named.signature())
            assertNotEquals(base.signature(), withData.signature())
        }
    }
}
