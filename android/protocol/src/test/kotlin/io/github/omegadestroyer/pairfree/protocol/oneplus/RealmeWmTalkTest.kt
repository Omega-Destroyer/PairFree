package io.github.omegadestroyer.pairfree.protocol.oneplus

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.ReportPrivacy
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * realme's serial models (`headset/wm`). The key below is made up for the tests: the real one is not in the repository (see [WmHandshakeKey]). The expected bytes were
 * made by a separate Python port of realme Link's frame routine and the standard HMAC, not by this code.
 */
class RealmeWmTalkTest {
    private val key = "unit-test-key".encodeToByteArray()
    private val challenge = ByteArray(16) { it.toByte() }

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun ByteArray.hex() = joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    private fun model(name: String) = OneplusModels.fromName(name)!!
    private fun talk(name: String, key: ByteArray = this.key) = RealmeWmTalk(model(name), key, random = { challenge })

    private val deviceHello = "524d560100003100a5608ee6c74a50a5df52f040b3ce5046dde7bcdce43faf4095bf84ed86fc80c8202122232425262728292a2b2c2d2e2f6b1e"
    private val authOk = "524d5602010002000acf7d"
    private val info = "524d56030200450005000201002104035596ff020601020701020802020903020a04020b00020c01021807021901021a00020502021507020d01020e02020f030210040212060213070214002b96"

    /** Runs the handshake and the first read, as the conversation would, and returns the talk ready with the earbuds' state. */
    private fun ready(name: String): RealmeWmTalk {
        val t = talk(name)
        assertEquals("524d5601000010000102030405060708090a0b0c0d0e0f499a", t.bytes(t.start().single()).hex())
        t.feed(hex(deviceHello))
        val auth = t.takeOutbox().single()
        assertEquals("524d56020100210aa5f1ab21dd431796f67c0158bc3a1417c5e5771c7b3f98977a837b0fe9e6b84db2d7", t.bytes(auth).hex())
        t.feed(hex(authOk))
        val ask = t.takeOutbox().single()
        assertEquals("524d5603020004ffffffffa58a", t.bytes(ask).hex())
        t.feed(hex(info))
        return t
    }

    @Test
    fun hmacMatchesTheStandardTestVector() {
        val mac = Hmac.sha256(ByteArray(20) { 0x0b }, "Hi There".encodeToByteArray())
        assertEquals("b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7", mac.hex())
    }

    @Test
    fun framesAreEncodedAndParsedWithTheAppsChecksum() {
        assertEquals("524d5604030003020702310c", WmParser.encode(4, 3, byteArrayOf(2, 7, 2)).hex())
        val parser = WmParser()
        val whole = hex(info)
        assertEquals(0, parser.feed(whole.copyOfRange(0, 30)).size)
        val frames = parser.feed(whole.copyOfRange(30, whole.size) + hex(authOk))
        assertEquals(2, frames.size)
        assertEquals(3, frames[0].frame.cmd)
        assertEquals(2, frames[1].frame.cmd)
        // a damaged checksum is dropped
        val bad = whole.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertEquals(0, WmParser().feed(bad).size)
    }

    @Test
    fun withoutTheKeyNothingIsSentAndTheRowsAskForIt() {
        val t = talk("realme Buds Qs", key = ByteArray(0))
        assertTrue(t.start().isEmpty())
        assertFalse(t.allowed(RealmeWmTalk.INFO_READ))
        assertFalse(t.allowed(WmFrame(RealmeWmTalk.CMD_HELLO, challenge)))
        val group = t.groups.single()
        assertEquals(RealmeWmTalk.KEY_GROUP, group.key)
        assertEquals(SettingTab.HOME, group.tab)
        assertEquals(Setting.Information(RealmeWmTalk.KEY_STATE, RealmeWmTalk.KEY_NEEDED), group.settings[0])
        assertEquals(Setting.Text(RealmeWmTalk.KEY_ROW, "", 128), group.settings[1])
        assertEquals(2, group.settings.size)
    }

    @Test
    fun theKeyTheUserTypesStartsTheHandshakeIsKeptAndCanBeRemoved() {
        var kept: ByteArray? = null
        val t = RealmeWmTalk(model("realme Buds Qs"), ByteArray(0), { kept = it }, { challenge })
        val hello = t.change(SettingChange.Choice(RealmeWmTalk.KEY_ROW, "  unit-test-key "))!!.single()
        assertArrayEquals(key, kept)
        assertTrue(t.allowed(hello))
        assertEquals("524d5601000010000102030405060708090a0b0c0d0e0f499a", t.bytes(hello).hex())
        t.feed(hex(deviceHello))
        t.feed(hex(authOk))
        t.takeOutbox()
        t.feed(hex(info))
        val keyGroup = t.groups.first { it.key == RealmeWmTalk.KEY_GROUP }
        assertEquals(SettingTab.DEVICE, keyGroup.tab)
        assertEquals(Setting.Information(RealmeWmTalk.KEY_STATE, RealmeWmTalk.KEY_STORED), keyGroup.settings[0])
        assertTrue(keyGroup.settings.any { it is Setting.Action && it.key == RealmeWmTalk.KEY_REMOVE })
        // removing the key forgets it, empties the rows and sends nothing
        assertEquals(emptyList<WmFrame>(), t.change(SettingChange.Press(RealmeWmTalk.KEY_REMOVE)))
        assertEquals(0, kept!!.size)
        assertEquals(listOf(RealmeWmTalk.KEY_GROUP), t.groups.map { it.key })
        assertEquals(RealmeWmTalk.KEY_NEEDED, (t.groups.single().settings[0] as Setting.Information).value)
        assertFalse(t.allowed(RealmeWmTalk.INFO_READ))
    }

    @Test
    fun aKeyTheEarbudsRefuseIsReportedAsWrongAndCanBeEnteredAgain() {
        val t = talk("realme Buds Qs", key = "another-key".encodeToByteArray())
        t.start()
        t.feed(hex(deviceHello))
        val group = t.groups.single()
        assertEquals(SettingTab.HOME, group.tab)
        assertEquals(RealmeWmTalk.KEY_WRONG, (group.settings[0] as Setting.Information).value)
        assertEquals(1, t.change(SettingChange.Choice(RealmeWmTalk.KEY_ROW, "unit-test-key"))!!.size)
    }

    @Test
    fun theKeyIsScrubbedFromReports() {
        talk("realme Buds Qs").start()
        assertEquals("a [removed] b", ReportPrivacy.scrub("a unit-test-key b"))
        assertEquals("[removed]", ReportPrivacy.name("unit-test-key"))
    }

    @Test
    fun aWrongProofEndsTheHandshake() {
        val t = talk("realme Buds Qs")
        t.start()
        val forged = hex(deviceHello).also { it[10] = (it[10] + 1).toByte() }
        // the checksum no longer matches either, so the frame is dropped before the proof is looked at
        t.feed(forged)
        assertTrue(t.takeOutbox().isEmpty())
        val other = talk("realme Buds Qs", key = "another-key".encodeToByteArray())
        other.start()
        other.feed(hex(deviceHello))
        assertTrue(other.takeOutbox().isEmpty())
    }

    @Test
    fun theFamilyOfBudsQsHasKeysBothPressGameModeAndTheTwoSoundSwitches() {
        val t = ready("realme Buds Qs")
        val groups = t.groups.associateBy { it.key }
        assertEquals(setOf("oneplus_wm_key", "touch_left", "touch_right", "oneplus_touch_both", "oneplus_bass", "oneplus_enhancer", "oneplus_other"), groups.keys)
        val left = groups.getValue("touch_left").settings.filterIsInstance<Setting.Choice>().associate { it.key to it.value }
        assertEquals(mapOf("touch_double_left" to "play_pause", "touch_triple_left" to "next", "touch_hold_left" to "previous"), left)
        val right = groups.getValue("touch_right").settings.filterIsInstance<Setting.Choice>().associate { it.key to it.value }
        assertEquals(mapOf("touch_double_right" to "voice_assistant", "touch_triple_right" to "none", "touch_hold_right" to "play_pause"), right)
        assertEquals("game_mode", (groups.getValue("oneplus_touch_both").settings.single() as Setting.Choice).value)
        assertEquals(true, (groups.getValue("oneplus_bass").settings.single() as Setting.Toggle).on)
        assertEquals(false, (groups.getValue("oneplus_enhancer").settings.single() as Setting.Toggle).on)
        assertEquals(true, (groups.getValue("oneplus_other").settings.single() as Setting.Toggle).on)
        // the left earbud 85 %, the right one 22 % and charging (bit 7 is the charging flag), no case
        assertEquals(Value.Number(0x55), t.state.values[Command.BATTERY_LEFT])
        assertEquals(Value.Number(0x16), t.state.values[Command.BATTERY_RIGHT])
        assertNull(t.state.values[Command.BATTERY_CASE])
        assertEquals(Value.Text("2.1.0.33"), t.state.values[Command.FIRMWARE_VERSION])
    }

    @Test
    fun settingsAreWrittenAsCommand4WithTwoThenTheAttributeAndTheValue() {
        val t = ready("realme Buds Qs")
        val next = t.change(SettingChange.Choice("touch_double_left", "next"))!!.single()
        assertTrue(t.allowed(next))
        assertEquals("524d5604030003020702310c", t.bytes(next).hex())
        assertEquals("524d5604030003020600227f", t.bytes(t.change(SettingChange.Toggle("game_mode", false))!!.single()).hex())
        assertEquals("021900", t.change(SettingChange.Toggle(RealmeAirTalk.DYNAMIC_KEY, false))!!.single().payload.hex())
        // each change asks for the state again a moment later
        assertArrayEquals(RealmeWmTalk.INFO_READ.payload, t.takeReadBacks().single().payload)
        // the row shows the new function at once
        val row = t.groups.first { it.key == "touch_left" }.settings.filterIsInstance<Setting.Choice>().first { it.key == "touch_double_left" }
        assertEquals("next", row.value)
    }

    @Test
    fun theQ2HasThreeSoundEffectsWrittenAsTheirOwnValues() {
        val t = ready("realme Buds Q2 Neo")
        val sound = t.groups.first { it.key == "oneplus_wm_sound" }.settings.single() as Setting.Choice
        // the information read held 1 for attribute 25
        assertEquals("bass_boost_plus", sound.value)
        assertEquals(listOf("bass_boost_plus", "balanced", "bright"), sound.options)
        assertEquals("524d560403000302190471b6", t.bytes(t.change(SettingChange.Choice(RealmeWmTalk.SOUND_KEY, "bright"))!!.single()).hex())
        // the Q2 has no sound enhance and no noise control: those writes are refused
        assertFalse(t.allowed(WmFrame(RealmeWmTalk.CMD_SETTING, byteArrayOf(2, 26, 1))))
        assertFalse(t.allowed(WmFrame(RealmeWmTalk.CMD_SETTING, byteArrayOf(2, 5, 1))))
        assertNull(t.set(Command.ANC_MODE, 1))
    }

    @Test
    fun theWirelessProSwitchesNoiseControlAndCyclesAndHasItsOwnKeys() {
        val t = ready("realme Buds Wireless Pro")
        assertEquals(Value.Number(Command.ANC_MODE.labels.entries.first { it.value == "off" }.key), t.state.values[Command.ANC_MODE])
        val transparency = Command.ANC_MODE.labels.entries.first { it.value == "transparency" }.key
        assertEquals("524d5604030003020503474f", t.bytes(t.set(Command.ANC_MODE, transparency)!!.single()).hex())
        val groups = t.groups.associateBy { it.key }
        assertEquals(setOf("oneplus_wm_key", "noise", "oneplus_wm_fk", "oneplus_wm_anc", "oneplus_wm_sound", "oneplus_enhancer", "oneplus_other"), groups.keys)
        val cycle = groups.getValue("noise").settings.filterIsInstance<Setting.Toggle>().associate { it.key to it.on }
        assertEquals(mapOf("cycle_anc" to true, "cycle_off" to true, "cycle_transparency" to true), cycle)
        // turning transparency out of the cycle leaves 1 + 2 = 3; the app keeps at least two modes
        assertEquals("021503", t.change(SettingChange.Toggle("cycle_transparency", false))!!.single().payload.hex())
        assertNull(t.change(SettingChange.Toggle("cycle_off", false)))
        val fk = groups.getValue("oneplus_wm_fk").settings.filterIsInstance<Setting.Choice>().associate { it.key to it.value }
        assertEquals(mapOf("touch_single_whole" to "play_pause", "touch_double_whole" to "next", "touch_triple_whole" to "previous", "touch_hold_whole" to "voice_assistant"), fk)
        val anc = groups.getValue("oneplus_wm_anc").settings.filterIsInstance<Setting.Choice>().associate { it.key to it.value }
        assertEquals(mapOf("touch_noise_double_whole" to "switch_device", "touch_noise_triple_whole" to "game_mode", "touch_noise_hold_whole" to "none"), anc)
        assertEquals("021207", t.change(SettingChange.Choice("touch_noise_double_whole", "game_mode"))!!.single().payload.hex())
        assertEquals("020f01", t.change(SettingChange.Choice("touch_triple_whole", "play_pause"))!!.single().payload.hex())
        // the earbuds' own keys do not exist on the neckband
        assertNull(t.change(SettingChange.Choice("touch_double_left", "next")))
    }

    @Test
    fun theWirelessProBeforeFirmware2_1_0_33HasOneBassSwitchInsteadOfThreeSoundEffects() {
        val t = talk("realme Buds Wireless Pro")
        t.start()
        t.feed(hex(deviceHello))
        t.takeOutbox()
        t.feed(hex(authOk))
        t.takeOutbox()
        // the same records with firmware 2.1.0.32, framed with their own checksum
        val body = hex(info).copyOfRange(7, hex(info).size - 2).also { it[6] = 0x20 }
        t.feed(WmParser.encode(3, 2, body))
        val keys = t.groups.map { it.key }
        assertTrue("oneplus_bass" in keys)
        assertFalse("oneplus_wm_sound" in keys)
        assertTrue(RealmeWmTalk.atLeast("2.1.0.33", "2.1.0.33"))
        assertTrue(RealmeWmTalk.atLeast("2.2.0.1", "2.1.0.33"))
        assertFalse(RealmeWmTalk.atLeast("2.1.0.32", "2.1.0.33"))
        assertFalse(RealmeWmTalk.atLeast("1.9.9.99", "2.1.0.33"))
    }

    @Test
    fun notificationsUpdateTheRowsAndTheFirmwareCommandsAreNeverAllowed() {
        val t = ready("realme Buds Qs")
        t.feed(hex("524d5605090006020600021902fe72"))
        assertEquals(false, (t.groups.first { it.key == "oneplus_other" }.settings.single() as Setting.Toggle).on)
        assertEquals(false, (t.groups.first { it.key == "oneplus_bass" }.settings.single() as Setting.Toggle).on)
        for (cmd in 0x81..0x86) assertFalse(t.allowed(WmFrame(cmd, ByteArray(0))))
        assertFalse(t.allowed(WmFrame(RealmeWmTalk.CMD_SETTING, byteArrayOf(2, 7, 9))))
        assertFalse(t.allowed(WmFrame(RealmeWmTalk.CMD_SETTING, byteArrayOf(2, 99, 1))))
        assertFalse(t.allowed(WmFrame(RealmeWmTalk.CMD_SETTING, byteArrayOf(3, 7, 1))))
        assertArrayEquals(byteArrayOf(-1, -1, -1, -1), RealmeWmTalk.INFO_READ.payload)
    }

    @Test
    fun theModelsAreFoundOnlyByTheirWholeNames() {
        assertEquals("q", model("realme Buds Q").wm)
        assertEquals("qs", model("realme Buds Qs").wm)
        assertEquals("q2", model("realme Buds Q2").wm)
        assertEquals("q2", model("DIZO GoPods D").wm)
        assertEquals("pro", model("realme Buds Wireless Pro").wm)
        // longer names stay with their own models
        assertEquals("", OneplusModels.fromName("realme Buds Q2s")?.wm)
        assertEquals("", OneplusModels.fromName("realme Buds Q3")?.wm)
    }
}
