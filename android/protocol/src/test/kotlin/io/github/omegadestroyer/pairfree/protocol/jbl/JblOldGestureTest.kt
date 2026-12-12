package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The Live 300TWS' touch controls in the older gesture variant (Live300TwsSdkControl with ProtocolVersion.VERSION_OLD, docs/jbl/PROTOCOL.md section 4.9.2): one frame a
 * gesture, `AA 71 03 <enable> <gesture> <action>`, read one gesture at a time with `AA 72 01 <gesture>`. The frames are built from JBL Headphones 5.37.10's code
 * (`BesDeviceStatusControl` case 15, `CmdGen.genSetGestureControlOld71`, `AppUtils.setCommandAiRoHaGesture`); no earbuds have answered them.
 */
class JblOldGestureTest {
    private val model = JblModels.ALL.first { it.name == "JBL LIVE300TWS" }

    private fun packet(hex: String) = JblReader().feed(hex.hexBytes()).single()

    private fun JblFrame.hex() = bytes().joinToString("") { "%02x".format(it) }

    private fun row(s: JblSession, key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == key }

    @Test
    fun theOlderVariantReadsFourGesturesOneAtATime() {
        val frames = JblSession(model).start().map { it.hex() }
        // The forward swipes and the right double and triple tap, as BesDeviceStatusControl asks for them.
        for (read in listOf("aa7202" + "0102", "aa7202" + "0104", "aa7202" + "010a", "aa7202" + "010b")) assertTrue(read in frames, read)
        // The model has no batch read (77).
        assertTrue(frames.none { it.startsWith("aa7701") })
    }

    @Test
    fun theSetsAreWrittenOneFramePerGestureInTheOrderOfJblsSettingsPage() {
        val s = JblSession(model)
        assertNull(row(s, "jbl_touch_left"), "nothing until the earbuds answer")
        // The right double tap answers with the next track: the right earbud holds the playback set.
        s.receive(packet("aa73030" + "10a05"))
        assertEquals(Setting.Choice("jbl_touch_right", "playback", listOf("playback", "ambient", "volume", "voice_assistant", "none")), row(s, "jbl_touch_right"))
        assertEquals(Setting.Choice("jbl_touch_left", null, listOf("playback", "ambient", "volume", "voice_assistant", "none")), row(s, "jbl_touch_left"))
        // Playback on the left: tap 8, double 5, triple 6, hold the phone's assistant (161), gestures 1, 3, 7 and 49 (bytes 06, 07, 08, 0C).
        val playback = s.change(SettingChange.Choice("jbl_touch_left", "playback"))!!.map { it.hex() }
        assertEquals(listOf("aa71030106" + "08", "aa71030107" + "05", "aa71030108" + "06", "aa7103010c" + "a1"), playback)
        // Ambient on the right: the Live 300TWS' tap is Ambient Aware (3), then the triple tap, the double (4) and the hold.
        val ambient = s.change(SettingChange.Choice("jbl_touch_right", "ambient"))!!.map { it.hex() }
        assertEquals(listOf("aa71030109" + "03", "aa7103010b" + "00", "aa7103010a" + "04", "aa7103010e" + "a1"), ambient)
        assertEquals("ambient", (row(s, "jbl_touch_right") as Setting.Choice).value)
        val volume = s.change(SettingChange.Choice("jbl_touch_left", "volume"))!!.map { it.hex() }
        assertEquals(listOf("aa71030106" + "01", "aa71030107" + "02", "aa71030108" + "00", "aa7103010c" + "a1"), volume)
        val none = s.change(SettingChange.Choice("jbl_touch_left", "none"))!!.map { it.hex() }
        assertEquals(listOf("aa71030107" + "00", "aa71030108" + "00", "aa71030106" + "00", "aa7103010c" + "00"), none)
        // Each change is read back with the same four reads.
        assertEquals(4, s.takeReadBacks().size)
    }

    @Test
    fun theVoiceAssistantIsOnOneEarbudAtATime() {
        val s = JblSession(model)
        s.receive(packet("aa73030" + "10a05"))
        val first = s.change(SettingChange.Choice("jbl_touch_right", "voice_assistant"))!!.map { it.hex() }
        assertEquals(listOf("aa71030109" + "a0", "aa7103010e" + "a1", "aa7103010a" + "00", "aa7103010b" + "00"), first)
        // The left takes it: the right goes back to playback in the same write, as the settings page does.
        val second = s.change(SettingChange.Choice("jbl_touch_left", "voice_assistant"))!!.map { it.hex() }
        assertEquals(
            listOf("aa71030106" + "a0", "aa7103010c" + "a1", "aa71030107" + "00", "aa71030108" + "00", "aa71030109" + "08", "aa7103010a" + "05", "aa7103010b" + "06", "aa7103010e" + "a1"),
            second,
        )
        assertEquals("playback", (row(s, "jbl_touch_right") as Setting.Choice).value)
    }

    @Test
    fun theAssistantTheEarbudsAreSetToDecidesTheVoiceAssistantSetAndTheHolds() {
        val s = JblSession(model)
        s.receive(packet("aa73030" + "10a05"))
        // The whole status with Google Assistant chosen (the byte after the EQ preset).
        s.receive(packet("aa22" + "09" + "30" + "00" + "00" + "00" + "00" + "01" + "00" + "00" + "01"))
        val google = s.change(SettingChange.Choice("jbl_touch_left", "voice_assistant"))!!.map { it.hex() }
        assertEquals(listOf("aa71030106" + "a2", "aa71030107" + "a3", "aa7103010c" + "a4", "aa71030108" + "00"), google)
        // The other sets leave the hold to the assistant that has it.
        val volume = s.change(SettingChange.Choice("jbl_touch_left", "volume"))!!.map { it.hex() }
        assertEquals("aa7103010c" + "00", volume.last())
        assertNotNull(volume)
    }
}
