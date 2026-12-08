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
        assertNull(rows["sc_press_sensitivity"], "the app shows it only on firmware 1.77 to 1.99 and 2.77 to 2.99")
        assertNull(rows["a3959_wind_noise"], "no wind row on the normal mode")
    }

    @Test
    fun writesTheNoiseModeAsTheAppsEightBytes() {
        val s = session()
        val anc = Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key
        assertEquals(SoundcoreCommand.SET_SOUND_MODES, 0x0681)
        assertEquals("005f010000" + "00ff00", bodyHex(s.set(Command.ANC_MODE, anc)!!))
        val rows = s.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Choice("a3959_nc_mode", "manual", listOf("manual", "adaptive", "multi_scene")), rows["a3959_nc_mode"])
        assertEquals(Setting.Level("a3959_manual_strength", 5, 1, 5), rows["a3959_manual_strength"])
        val commuter = s.change(SettingChange.Choice("a3959_nc_mode", "multi_scene"))!!.single()
        assertEquals("005f010200" + "00ff00", commuter.hex())
        val gear = s.change(SettingChange.Level("a3959_manual_strength", 2))!!.single()
        assertEquals("002f010200" + "00ff00", gear.hex(), "the low nibble goes back as 15")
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
