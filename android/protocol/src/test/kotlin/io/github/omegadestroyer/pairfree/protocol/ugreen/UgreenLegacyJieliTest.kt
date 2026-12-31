package io.github.omegadestroyer.pairfree.protocol.ugreen

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.qcy.RcspFrame
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UgreenLegacyJieliTest {
    private fun batteryReply(left: Int, right: Int, case: Int): ByteArray = RcspFrame(
        command = false,
        wantsAnswer = false,
        opcode = 0xC1,
        sn = 0,
        payload = RcspFrame.ltv(0, byteArrayOf(left.toByte(), right.toByte(), case.toByte())),
    ).bytes()

    @Test
    fun studioMax2HasOneBatteryAndZeroIsUnknown() {
        val session = UgreenLegacyJieliSession("UGREEN Studio Max2")

        assertTrue(session.feed(batteryReply(100, 0, 0)).changed)
        assertEquals(100, session.state.batteryLeft)
        assertNull(session.state.batteryRight)
        assertNull(session.state.batteryCase)
        assertFalse(session.state.supports(Command.BATTERY_RIGHT))
        assertFalse(session.state.supports(Command.BATTERY_CASE))
    }

    @Test
    fun aHeadphoneCanCarryItsLevelInTheSecondByte() {
        val session = UgreenLegacyJieliSession("UGREEN Studio Pro")

        assertTrue(session.feed(batteryReply(0, 64, 0)).changed)
        assertEquals(64, session.state.batteryLeft)
        assertNull(session.state.batteryRight)
        assertNull(session.state.batteryCase)
    }

    @Test
    fun anEarbudKeepsItsKnownCellsAndStillIgnoresZero() {
        val session = UgreenLegacyJieliSession("UGREEN HiTune T3 Pro")

        assertTrue(session.feed(batteryReply(82, 64, 0)).changed)
        assertEquals(82, session.state.batteryLeft)
        assertEquals(64, session.state.batteryRight)
        assertNull(session.state.batteryCase)
    }

    @Test
    fun onlyOverEarLegacyNamesUseTheSingleBatteryLayout() {
        assertTrue(UgreenLegacyJieliModels.isHeadphones("UGREEN Studio Max2"))
        assertTrue(UgreenLegacyJieliModels.isHeadphones("UGREEN HiTune Max5c"))
        assertFalse(UgreenLegacyJieliModels.isHeadphones("UGREEN HiTune T3 Pro"))
        assertEquals("UGREEN Studio Max2", UgreenLegacyJieliModels.fromName("UGREEN Studio Max2"))
    }
}
