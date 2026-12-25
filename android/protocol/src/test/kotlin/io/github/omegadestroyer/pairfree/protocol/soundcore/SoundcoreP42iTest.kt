package io.github.omegadestroyer.pairfree.protocol.soundcore

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The P42i (D1205) as the Soundcore app 5.0.35 reads and writes it (`D1205AnalysisService.e1`, `D1205CmdService`, `D1205AmbientSoundConfig`), checked
 * against a user's own reply (data/soundcore/reports/D1205_05.72.txt, issue #287). Not tried on earbuds.
 */
class SoundcoreP42iTest {
        private val p42i = (
        "01010909000030352e373230352e37320000000000000000000000000000000030352e37320902000000000000000000000000000000000000000000" +
            "00000000000000000000000000000000000004010000c0400000a0420000003f01000000400000484300002040010000c0bf008002446666a63f0100" +
            "00c03f00c073450000003fffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff" +
            "ffffff0affff6666f4f44f4f65025f01000000ff0064010000010101015a0000000100010100000000000001000000ffffffff"
        ).hexBytes()

    private fun session() = SoundcoreSession("D1205").also { assertTrue(it.receive(SoundcorePacket(SoundcoreCommand.STATE, p42i))) }

    private fun bodyHex(frame: ByteArray) = frame.copyOfRange(9, frame.size - 1).joinToString("") { "%02x".format(it) }

    private fun SoundcorePacket.hex() = body.joinToString("") { "%02x".format(it) }

    @Test
    fun readsTheSwitchesFromTheReply() {
        val s = session()
        assertEquals(Value.Switch(false), s.state.values[Command.GAME_MODE], "offset 224")
        assertEquals(Value.Switch(false), s.state.values[Command.LDAC], "offset 204")
        assertEquals(Value.Switch(true), s.state.values[Command.MULTIPOINT], "offset 205")
        val rows = s.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Toggle("sc_low_battery_prompt", false), rows["sc_low_battery_prompt"])
        assertEquals(Setting.Toggle("sc_wearing_detection", true), rows["sc_wearing_detection"], "offset 215")
        assertEquals(Setting.Toggle("sc_in_ear_tone", true), rows["sc_in_ear_tone"], "offset 216")
        assertEquals("20", (rows["a3954_auto_power_off_duration"] as Setting.Choice).value, "switch 1, index 1 of 10, 20, 30, 60")
        assertEquals(Setting.Choice("sc_press_sensitivity", "low", listOf("low", "medium", "high")), rows["sc_press_sensitivity"], "the P42i's touch screen always lists it (D1205DataSource.g), whatever the firmware (issue #287, 05.72)")
        assertEquals(Setting.Toggle("sc_click_sound", true), rows["sc_click_sound"], "offset 224 less one: the byte before game mode")
        assertEquals(Setting.Toggle("sc_volume_limit", true), rows["sc_volume_limit"], "hearing protection on at 90 dB, offsets 208 to 210")
        assertEquals(Setting.Level("sc_volume_limit_db", 90, 75, 100), rows["sc_volume_limit_db"])
        assertEquals(Setting.Toggle("sc_hearing_health", false), rows["sc_hearing_health"])
        assertNull(rows["a3959_wind_noise"], "no wind row on the normal mode")
    }

    @Test
    fun writesTheNoiseModeAsTheAppsEightBytes() {
        val s = session()
        val anc = Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key
        assertEquals(SoundcoreCommand.SET_SOUND_MODES, 0x0681)
        assertEquals("005f010000" + "00ff00", bodyHex(s.set(Command.ANC_MODE, anc)!!))
        val rows = s.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Choice("d1205_nc_mode", "manual", listOf("manual", "transportation")), rows["d1205_nc_mode"])
        assertEquals(Setting.Level("a3959_manual_strength", 5, 1, 5), rows["a3959_manual_strength"])
        val commuter = s.change(SettingChange.Choice("d1205_nc_mode", "transportation"))!!.single()
        assertEquals("005f010200" + "00ff00", commuter.hex(), "kind 2 is the app's Transportation Mode (AncSubMode.Commuter)")
        val gear = s.change(SettingChange.Level("a3959_manual_strength", 2))!!.single()
        assertEquals("002f010000" + "00ff00", gear.hex(), "the low nibble goes back as 15, and a gear is the manual kind")
    }

    @Test
    fun adaptiveIsItsOwnModeAndTheUltraKindIsGearFive() {
        val s = session()
        assertEquals(Setting.Toggle("d1205_adaptive", false), s.groups.flatMap { it.settings }.first { it.key == "d1205_adaptive" })
        assertEquals("035f010000" + "00ff00", s.change(SettingChange.Toggle("d1205_adaptive", true))!!.single().hex(), "mode 3 is Adaptive (AmbientSoundEnums.Mode)")
        val rows = s.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Toggle("d1205_adaptive", true), rows["d1205_adaptive"])
        assertNull(rows["d1205_nc_mode"], "the type is a noise cancelling choice")
        assertEquals(Setting.Toggle("a3959_wind_noise", false), rows["a3959_wind_noise"], "wind noise reduction is on adaptive too")
        assertEquals("005f010000" + "00ff00", s.change(SettingChange.Toggle("d1205_adaptive", false))!!.single().hex())
    }

    @Test
    fun theNoiseCycleIsTheByteAfterTheButtons() {
        val s = session()
        val touch = s.touch!!
        assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.NORMAL), touch.noiseCycle, "the reply's byte is 0x65: both earbuds in, bits 0 to 3 (noise cancelling and normal)")
        assertEquals(listOf(AmbientMode.NOISE_CANCELLING, AmbientMode.TRANSPARENCY, AmbientMode.NORMAL, AmbientMode.ADAPTIVE), touch.noiseCycleModes)
        val three = touch.setNoiseCycle(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.TRANSPARENCY, AmbientMode.ADAPTIVE))!!
        assertEquals(listOf(SoundcoreCommand.SOUND_MODE_CYCLE to "6b"), three.packets.map { it.command to it.body.joinToString("") { b -> "%02x".format(b) } }, "both earbuds in: bits 0 to 3, the group of one earbud (bits 4 to 7, here 6: transparency and normal) kept")
        assertNull(touch.setNoiseCycle(setOf(AmbientMode.NORMAL)), "the app keeps at least two modes in the cycle")
    }

    @Test
    fun touchToneTouchLockSpatialAudioAndTheRest() {
        val s = session()
        val touch = s.touch!!
        assertEquals(true, touch.touchTone, "offset 202")
        assertEquals(true, touch.touchEnabled, "touch lock off")
        assertEquals("0183" to "01", touch.setTouchTone(true)!!.packets.single().let { "%04x".format(it.command) to it.body.joinToString("") { b -> "%02x".format(b) } })
        assertEquals("1094" to "01", touch.setTouchEnabled(false)!!.packets.single().let { "%04x".format(it.command) to it.body.joinToString("") { b -> "%02x".format(b) } }, "touch lock: 10 94, 1 locks")
        assertEquals("018e01", s.change(SettingChange.Toggle("sc_click_sound", true))!!.single().let { "%04x".format(it.command) + it.hex() })
        assertEquals("208701", s.change(SettingChange.Toggle("sc_hearing_health", true))!!.single().let { "%04x".format(it.command) + it.hex() })
        val spatial = s.change(SettingChange.Toggle("sc_spatial_audio", true))!!
        assertEquals("1081" + "010100", spatial.last().let { "%04x".format(it.command) + it.hex() }, "10 81: on, effect 1, mode 0 (SpatialAudioItemModelHandler)")
    }

    @Test
    fun theHearGuardIsOnTheTransparencyMode() {
        val s = session()
        val trans = Command.ANC_MODE.labels.entries.first { it.value == "transparency" }.key
        assertEquals("015f010000" + "00ff00", bodyHex(s.set(Command.ANC_MODE, trans)!!))
        val rows = s.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Toggle("a3959_hear_guard", true), rows["a3959_hear_guard"])
        assertEquals(Setting.Toggle("a3959_wind_noise", false), rows["a3959_wind_noise"])
        assertEquals("015f000000" + "00ff00", s.change(SettingChange.Toggle("a3959_hear_guard", false))!!.single().hex())
        assertEquals("015f000001" + "00ff00", s.change(SettingChange.Toggle("a3959_wind_noise", true))!!.single().hex())
    }

    @Test
    fun gameModeUsesTheClassicCommand() {
        // D1205CmdService.J3 writes `01 87` (the P42i's game mode; the Liberty 5's is `10 85`).
        val s = session()
        assertEquals(SoundcorePacket.build(SoundcoreCommand.GAMING_MODE, byteArrayOf(1)).joinToString(""), s.set(Command.GAME_MODE, 1)!!.joinToString(""))
    }
}
