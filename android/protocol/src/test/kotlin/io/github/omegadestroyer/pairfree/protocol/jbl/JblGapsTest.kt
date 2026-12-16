package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The settings the 2026-12-11 pass over docs/jbl/PROTOCOL.md's unbuilt sentences added: the Tour One's noise cancelling mode (command 91's sub-modes), the voice assistant the
 * earbuds are set to deciding the hold gesture a touch set writes, and the older BES gesture variant of the Live 300TWS. Values are built from JBL Headphones 5.37.10's code;
 * no earbuds have answered them.
 */
class JblGapsTest {
    private fun model(name: String) = JblModels.ALL.first { it.name == name }

    private fun packet(hex: String) = JblReader().feed(hex.hexBytes()).single()

    private fun JblFrame.hex() = bytes().joinToString("") { "%02x".format(it) }

    private fun row(s: JblSession, key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == key }

    @Test
    fun theTourOnesNoiseCancellingModeIsASubModeOfCommand91() {
        val s = JblSession(model("JBL TOUR ONE"))
        assertTrue("aa910101" in s.start().map { it.hex() }, "AscCardForAncMode asks for the sub-mode with 91 01")
        assertNull(row(s, "jbl_anc_style"), "nothing until the earbuds answer")
        // The reply: sub-command 02 and the sub-mode (ANCSubModes: 5 adaptive, 2 everyday).
        s.receive(packet("aa91020205"))
        assertEquals(Setting.Choice("jbl_anc_style", "adaptive", listOf("adaptive", "everyday")), row(s, "jbl_anc_style"))
        assertEquals("aa91020002", s.change(SettingChange.Choice("jbl_anc_style", "everyday"))!!.first().hex())
        assertEquals(Setting.Choice("jbl_anc_style", "everyday", listOf("adaptive", "everyday")), row(s, "jbl_anc_style"))
        assertEquals("aa91020005", s.change(SettingChange.Choice("jbl_anc_style", "adaptive"))!!.first().hex())
        // The app shows the off sub-mode as Everyday too.
        s.receive(packet("aa91020200"))
        assertEquals("everyday", (row(s, "jbl_anc_style") as Setting.Choice).value)
        // Models without the Tour One's card do not ask.
        assertTrue("aa910101" !in JblSession(model("JBL Tune Flex 2")).start().map { it.hex() })
    }

    @Test
    fun theAssistantTheEarbudsAreSetToDecidesTheHoldAGestureSetWrites() {
        val s = JblSession(model("JBL TUNE230NC TWS"))
        s.receive(packet("aa7711" + "01" + "060b" + "0704" + "0800" + "0ca1" + "090a" + "0a05" + "0b06" + "0ea1"))
        // Until the status is read the phone's own assistant (A1) is held, as before: playback on the left.
        assertEquals("aa7709000" + "60a" + "0705" + "0806" + "0c" + "a1", s.change(SettingChange.Choice("jbl_touch_left", "playback"))!!.single().hex())
        // The whole status: type 30, noise, ambient, auto power-off, EQ preset, then the assistant (01 Google Assistant).
        s.receive(packet("aa22" + "09" + "30" + "00" + "00" + "00" + "00" + "01" + "00" + "00" + "01"))
        assertEquals("aa7709000" + "60a" + "0705" + "0806" + "0c" + "a4", s.change(SettingChange.Choice("jbl_touch_left", "playback"))!!.single().hex(), "Google Assistant holds 164")
        assertEquals("aa77090009" + "0a" + "0a05" + "0b06" + "0e" + "a4", s.change(SettingChange.Choice("jbl_touch_right", "playback"))!!.single().hex())
        assertEquals("aa7709000601070208000c00", s.change(SettingChange.Choice("jbl_touch_left", "volume"))!!.single().hex(), "the other sets leave the hold to the assistant that has it")
        s.receive(packet("aa22" + "09" + "30" + "00" + "00" + "00" + "00" + "02" + "00" + "00" + "01"))
        assertEquals("aa7709000" + "60a" + "0705" + "0806" + "0c" + "a6", s.change(SettingChange.Choice("jbl_touch_left", "playback"))!!.single().hex(), "Alexa holds 166")
        // The phone's own (DF) is the choice JBL's app starts with.
        s.receive(packet("aa22" + "09" + "30" + "00" + "00" + "00" + "00" + "df" + "00" + "00" + "01"))
        assertEquals("aa7709000601070208000ca1", s.change(SettingChange.Choice("jbl_touch_left", "volume"))!!.single().hex())
    }
}
