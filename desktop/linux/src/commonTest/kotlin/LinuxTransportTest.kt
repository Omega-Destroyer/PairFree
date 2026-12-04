package io.github.omegadestroyer.pairfree.linux

import kotlin.test.Test
import kotlin.test.assertEquals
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
}
