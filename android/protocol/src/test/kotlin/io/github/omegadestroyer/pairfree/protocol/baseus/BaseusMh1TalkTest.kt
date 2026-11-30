package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BaseusMh1TalkTest {
    @Test
    fun readsSplitReportsAndACombinedStatusBurst() {
        val talk = BaseusMh1Talk()
        assertTrue(talk.start().all(talk::allowed))
        assertFalse(talk.feed(hex("AA0228")).changed)
        assertTrue(talk.feed(hex("002801AA190010121012AA330166AA4200AA3000AA780000")).changed)
        assertEquals(40, talk.state.batteryLeft)
        assertEquals("1.0.18", talk.state.firmware?.text)
        assertEquals("Baseus Classic", talk.eqReport?.preset)
        assertTrue(talk.groups.flatMap { it.settings }.any { it is Setting.Choice && it.value == "indoor" })
        val ancOff = Command.ANC_MODE.labels.entries.single { it.value == "off" }.key
        val frames = talk.set(Command.ANC_MODE, ancOff)!!
        assertArrayEquals(hex("BA3400FF"), frames.first())
        assertArrayEquals(hex("BA33"), frames.last())
        assertEquals(2, frames.count(talk::allowed))
        assertFalse(talk.allowed(hex("BA3403FF")))
        assertFalse(talk.allowed(hex("BA80")))
    }

    @Test
    fun emitsVendorCurveRecordsAndShowsTheCustomCurveAfterSuccess() {
        val talk = BaseusMh1Talk()
        val curve = listOf(2, -6, 0, 0, 0, 0, 0, 6)
        talk.feed(hex("AA4201AA3000"))
        assertNull(talk.eq)
        assertNull(talk.eqCustomFrames(curve))
        talk.feed(hex("AA4200"))
        assertEquals(talk.eqReport, talk.eq)
        val classic = talk.eqPresetFrames("Baseus Classic")!!.first()
        assertArrayEquals(hex("BA3100E80314000A000100C80014000A000100640046000A000100AC0DAA0014000100F82AAA000A000200401F4600140001005E015A000A000100"), classic)
        val frames = talk.eqCustomFrames(curve)!!
        assertTrue(frames.all(talk::allowed))
        assertArrayEquals(hex("BA316564008C000A000100C8003C000A000100"), frames[0].copyOf(19))
        assertArrayEquals(hex("1027B4000A000100"), frames[0].takeLast(8).toByteArray())
        assertArrayEquals(hex("BA30"), frames[1])
        assertFalse(talk.allowed(frames[0].copyOf().also { it[5] = 181.toByte() }))
        talk.bytes(frames[0])
        talk.feed(hex("AA3101AA3065"))
        assertEquals(curve, talk.eqReport?.gains)
        talk.feed(hex("AA4202"))
        assertNull(talk.eq)
    }

    @Test
    fun gatesAdvancedSettingsOnReadsAndKeepsGestureWritesWithinTheMh1Table() {
        val talk = BaseusMh1Talk()
        val bind = SettingChange.Choice("baseus_double_press", "bass_boost")
        assertNull(talk.change(bind))
        talk.feed(hex("AA21000707AA9301FFAA780000AA9601"))
        val frames = talk.change(bind)!!
        assertArrayEquals(hex("BA22000D0D"), frames.first())
        assertArrayEquals(hex("BA2100"), frames.last())
        assertTrue(frames.all(talk::allowed))
        assertFalse(talk.allowed(hex("BA22000DFF")))
        assertFalse(talk.allowed(hex("BA22000101")))
        assertArrayEquals(hex("BA9401FF"), talk.change(SettingChange.Choice("ef_hearing_protection", "85"))!!.first())
        assertFalse(talk.allowed(hex("BA940100")))
        assertArrayEquals(hex("BA790100"), talk.change(SettingChange.Toggle("baseus_sleep_mode", true))!!.first())
        assertArrayEquals(hex("BA9700"), talk.change(SettingChange.Toggle("multipoint", false))!!.first())
    }

    private fun hex(text: String): ByteArray = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
