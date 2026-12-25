package io.github.omegadestroyer.pairfree.protocol.walkers

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Walker's frames against the research package's vectors, and each family's conversation. Nothing here comes from a device. */
class WalkersTest {
    private val vectors: Map<String, ByteArray> by lazy {
        Json.parseToJsonElement(repoFile("data/walkers/research/vectors.json").readText()).jsonObject.getValue("vectors").jsonArray.associate { v ->
            val o = v.jsonObject
            o.getValue("name").jsonPrimitive.content to hex(o.getValue("bytes").jsonPrimitive.content)
        }
    }

    private fun hex(text: String): ByteArray = text.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun model(id: String): WalkersModel = WalkersModels.ALL.first { it.id == id }

    private fun rows(talk: WalkersTalk): Map<String, Setting> = talk.groups.flatMap { it.settings }.associateBy { it.key }

    private fun level(talk: WalkersTalk, key: String): Int = (rows(talk).getValue(key) as Setting.Level).value

    private fun choice(talk: WalkersTalk, key: String): String? = (rows(talk).getValue(key) as Setting.Choice).value

    private fun assertFrames(expected: List<String>, got: List<ByteArray>?) =
        assertEquals(expected.map { it.replace(" ", "").uppercase() }, got.orEmpty().map { f -> f.joinToString("") { "%02X".format(it) } })

    @Test
    fun theTableHoldsEveryProduct() {
        assertEquals(15, WalkersModels.ALL.size)
        assertEquals("SilencerBt2", WalkersModels.fromName("Restrictor™BT")?.id)
        assertEquals("Restrictor", WalkersModels.fromName("Restrictor BT")?.id)
        assertEquals("XcelMuff", WalkersModels.fromName("XCEL Digital BT 2.0")?.id)
        assertEquals("Suppressor", WalkersModels.fromName("LE-Suppressor")?.id)
        assertNull(WalkersModels.fromName("Walker's Shotsync"))
    }

    // ---- muffs ------------------------------------------------------------------------------------------------------------------------------------

    @Test
    fun muffFramesMatchTheVectors() {
        assertArrayEquals(vectors.getValue("muff_read"), WalkersMuffFrame.read())
        assertArrayEquals(vectors.getValue("muff_read_volume_scale"), WalkersMuffFrame.readVolumeScale())
        assertArrayEquals(vectors.getValue("muff_set_listening_hf_boost"), WalkersMuffFrame.write(85, listening = 3))
        assertArrayEquals(vectors.getValue("muff_set_auto_off_4h"), WalkersMuffFrame.write(85, sleep = 2))
        assertArrayEquals(vectors.getValue("muff_set_volume_raw_8"), WalkersMuffFrame.write(85, volume = 8))
    }

    @Test
    fun aMuffReplyFillsTheRows() {
        val talk = WalkersMuffTalk(model("RazorMuff"))
        // battery 55%, volume raw 6, sleep 2 (4Hrs), listening 3 (HF Boost)
        val fed = talk.feed(WalkersMuffFrame.of(0xAA, 55, 6, 2, 3))
        assertTrue(fed.changed)
        assertEquals(55, talk.state.battery(Command.BATTERY_LEFT)?.percent)
        assertEquals(5, level(talk, WalkersTalk.VOLUME))
        assertEquals("h4", choice(talk, WalkersTalk.AUTO_OFF))
        assertEquals("hf_boost", choice(talk, WalkersTalk.LISTENING))
        // the first reply asks for the volume scale
        assertFrames(listOf("5AFA000000000054"), talk.takeOutbox())
        assertEquals(9, talk.volumeMax)
    }

    @Test
    fun aMuffThatAnswersAfHasTheLargerScale() {
        val talk = WalkersMuffTalk(model("RazorMuff"))
        talk.feed(WalkersMuffFrame.of(0xAA, 90, 15, 4, 1))
        talk.takeOutbox()
        assertTrue(talk.feed(WalkersMuffFrame.of(0xAF)).changed)
        assertTrue(talk.largeScale)
        assertFrames(listOf("5AAA000000000004"), talk.takeOutbox())
        talk.feed(WalkersMuffFrame.of(0xAA, 90, 15, 4, 1))
        assertEquals(14, level(talk, WalkersTalk.VOLUME))
        assertEquals("off", choice(talk, WalkersTalk.AUTO_OFF))
    }

    @Test
    fun aMuffWriteChangesOneFieldAndNeverMoreThanTheAppsMaximum() {
        val talk = WalkersMuffTalk(model("RazorMuff"))
        talk.feed(WalkersMuffFrame.of(0xAA, 85, 5, 4, 1))
        val out = talk.change(SettingChange.Level(WalkersTalk.VOLUME, 99))
        // the ten-step scale: the top is the raw value 10
        assertFrames(listOf("5ABB55000A1A1AA8"), out)
        assertTrue(out!!.all(talk::allowed))
        assertFrames(listOf("5AAA000000000004"), talk.takeReadBacks())
        assertArrayEquals(vectors.getValue("muff_set_listening_hf_boost"), talk.change(SettingChange.Choice(WalkersTalk.LISTENING, "hf_boost"))!!.single())
        assertArrayEquals(vectors.getValue("muff_set_auto_off_4h"), talk.change(SettingChange.Choice(WalkersTalk.AUTO_OFF, "h4"))!!.single())
    }

    @Test
    fun muffNotificationsAreTheLastFrameAndAnEchoIsIgnored() {
        val talk = WalkersMuffTalk(model("RazorMuff"))
        val two = WalkersMuffFrame.of(0xC7, 10, 2, 1, 1) + WalkersMuffFrame.of(0xC7, 70, 3, 1, 2)
        assertTrue(talk.feed(two).changed)
        assertEquals(70, talk.state.battery(Command.BATTERY_LEFT)?.percent)
        assertFalse(talk.feed(WalkersMuffFrame.of(0xBB, 0, 1, 1, 1)).changed)
        assertFalse(talk.feed(hex("5AAA000000000005")).changed)
    }

    // ---- walkie-talkie muffs ------------------------------------------------------------------------------------------------------------------------

    private class Presets : WalkersPresetStore {
        val saved = mutableListOf<WalkersPreset>()
        override fun list(): List<WalkersPreset> = saved.toList()
        override fun save(preset: WalkersPreset) {
            saved.removeAll { it.name == preset.name }
            saved.add(preset)
        }
        override fun remove(name: String) {
            saved.removeAll { it.name == name }
        }
    }

    @Test
    fun walkieFramesMatchTheVectors() {
        assertArrayEquals(vectors.getValue("walkie_read"), WalkersWalkieFrame.read())
        assertArrayEquals(vectors.getValue("walkie_write_ch3_sub12_vox_low"), WalkersWalkieFrame.write(5, 2, 12, 0, 1))
    }

    @Test
    fun walkieRowsAndWritesKeepTheVolumeTheEarbudsHold() {
        val presets = Presets()
        val talk = WalkersWalkieTalk(model("ReconWalkieTalkie"), presets)
        assertTrue(talk.feed(WalkersWalkieFrame.of(0xAA, 3, 5, 2, 12, 0, 1)).changed)
        assertEquals(75, talk.state.battery(Command.BATTERY_LEFT)?.percent)
        assertEquals(3, level(talk, WalkersWalkieTalk.MAIN))
        assertEquals(12, level(talk, WalkersWalkieTalk.SUB))
        assertEquals(0, level(talk, WalkersWalkieTalk.PRIORITY))
        assertEquals("low", choice(talk, WalkersWalkieTalk.VOX))
        assertEquals("custom", choice(talk, WalkersWalkieTalk.PRESET))
        val out = talk.change(SettingChange.Choice(WalkersWalkieTalk.VOX, "high"))!!
        assertFrames(listOf("5ABB0005020C00022A"), out)
        assertTrue(out.all(talk::allowed))

        // save the channels, change them, apply the preset again, delete it
        assertTrue(talk.change(SettingChange.Choice(WalkersWalkieTalk.SAVE, " Range "))!!.isEmpty())
        assertEquals(listOf(WalkersPreset("Range", 3, 12, 0)), presets.saved)
        assertEquals("Range", choice(talk, WalkersWalkieTalk.PRESET))
        talk.change(SettingChange.Level(WalkersWalkieTalk.MAIN, 22))
        assertEquals("custom", choice(talk, WalkersWalkieTalk.PRESET))
        val applied = talk.change(SettingChange.Choice(WalkersWalkieTalk.PRESET, "Range"))!!
        assertEquals(2, applied.single()[4].toInt())
        talk.change(SettingChange.Press(WalkersWalkieTalk.DELETE))
        assertTrue(presets.saved.isEmpty())
    }

    @Test
    fun walkieEchoesAndShortFramesAreIgnored() {
        val talk = WalkersWalkieTalk(model("RazorWalkieTalkie"))
        assertFalse(talk.feed(WalkersWalkieFrame.write(1, 1, 1, 1, 1)).changed)
        assertFalse(talk.feed(hex("5AAA00")).changed)
        assertTrue(talk.groups.isEmpty())
        assertNull(talk.change(SettingChange.Level(WalkersWalkieTalk.MAIN, 2)))
    }

    // ---- GAIA ---------------------------------------------------------------------------------------------------------------------------------------

    private fun gaia(id: String) = WalkersGaiaTalk(model(id))

    private fun WalkersGaiaTalk.answer(command: Int, vararg data: Int) = feed(WalkersGaiaFrame.of(command or 0x8000, 0, *data))

    @Test
    fun gaiaFramesMatchTheVectors() {
        val talk = gaia("Razor")
        assertArrayEquals(vectors.getValue("gaia_get_battery"), talk.poll().single())
        assertArrayEquals(vectors.getValue("gaia_set_left_volume_7"), WalkersGaiaFrame.of(0x0207, 7))
        assertArrayEquals(vectors.getValue("gaia_set_right_volume_7"), WalkersGaiaFrame.of(0x0216, 7))
        assertArrayEquals(vectors.getValue("gaia_get_left_volume"), talk.start()[1])
        assertArrayEquals(vectors.getValue("gaia_get_listening"), talk.start()[4])
        assertArrayEquals(vectors.getValue("gaia_set_listening_clear_voice"), WalkersGaiaFrame.of(0x0220, 1))
        assertArrayEquals(vectors.getValue("gaia_set_auto_off_off"), WalkersGaiaFrame.of(0x0215, 3))
        assertArrayEquals(vectors.getValue("gaia_event_ack"), talk.feed(vectors.getValue("gaia_event_charger")).now.single())
        assertTrue(talk.start().all(talk::allowed))
    }

    @Test
    fun gaiaRepliesFillTheRows() {
        val talk = gaia("Razor")
        talk.feed(vectors.getValue("gaia_reply_battery_4000mv"))
        assertEquals(79, talk.state.battery(Command.BATTERY_LEFT)?.percent)
        talk.feed(vectors.getValue("gaia_reply_left_volume_7"))
        talk.answer(0x0296, 7)
        talk.answer(0x0295, 3)
        talk.feed(vectors.getValue("gaia_reply_listening_clear_voice"))
        assertEquals(7, level(talk, WalkersTalk.VOLUME))
        assertEquals("off", choice(talk, WalkersTalk.AUTO_OFF))
        assertEquals("clear_voice", choice(talk, WalkersTalk.LISTENING))
        assertNull(rows(talk)[WalkersTalk.VOLUME_LEFT])
        assertFrames(listOf("000A020704", "000A021604"), talk.change(SettingChange.Level(WalkersTalk.VOLUME, 4)))
    }

    @Test
    fun theSilencerAnswersPercentAndTheOthersMillivolts() {
        assertEquals(64, gaia("SilencerBt").percent(64))
        assertEquals(100, gaia("Razor").percent(4300))
        assertEquals(0, gaia("Razor").percent(3000))
        assertEquals(58, gaia("SilencerBt2").percent(3800))
    }

    @Test
    fun earBalanceKeepsTheDifferenceAndStaysInRange() {
        val talk = gaia("SilencerBt2")
        talk.answer(0x0287, 3)
        talk.answer(0x0296, 5)
        assertEquals(5, level(talk, WalkersTalk.VOLUME))
        assertEquals(3, level(talk, WalkersTalk.VOLUME_LEFT))
        assertEquals(5, level(talk, WalkersTalk.VOLUME_RIGHT))
        // the Silencer BT 2.0 goes to 7
        assertFrames(listOf("000A020705", "000A021607"), talk.change(SettingChange.Level(WalkersTalk.VOLUME, 20)))
        assertFrames(listOf("000A020700", "000A021602"), talk.change(SettingChange.Level(WalkersTalk.VOLUME, 2)))
        assertFrames(listOf("000A020706", "000A021602"), talk.change(SettingChange.Level(WalkersTalk.VOLUME_LEFT, 6)))
        assertFalse(talk.allowed(WalkersGaiaFrame.of(0x0207, 8)))
    }

    @Test
    fun theRaptorOffersListeningModeWithItsOwnNote() {
        val talk = gaia("Raptor")
        talk.answer(0x02A0, 2)
        assertEquals("hf_boost", choice(talk, WalkersTalk.LISTENING_HIDDEN))
        assertFrames(listOf("000A022003"), talk.change(SettingChange.Choice(WalkersTalk.LISTENING_HIDDEN, "power_boost")))
    }

    @Test
    fun aRefusedReadShowsNoRow() {
        val talk = gaia("Razor")
        talk.feed(WalkersGaiaFrame.of(0x8295, 1))
        assertTrue(talk.groups.isEmpty())
        assertTrue(0x0295 in talk.refused)
    }

    @Test
    fun gaiaNeverSendsTheFirmwareUpgradeCommandsOrTheOthersOnTheNeverSendList() {
        val talk = gaia("Razor")
        val banned = listOf(0x0640, 0x0641, 0x0642, 0x0643, 0x0630, 0x0121, 0x0104, 0x0202, 0x0204, 0x0203, 0x0750, 0x0100, 0x010E)
        for (command in banned) {
            assertFalse(talk.allowed(WalkersGaiaFrame.of(command)), "0x%04X".format(command))
            assertFalse(talk.allowed(WalkersGaiaFrame.of(command, 1)), "0x%04X".format(command))
        }
        assertFalse(talk.start().any { WalkersGaiaFrame.command(it) in banned })
    }

    // ---- AudioWise ----------------------------------------------------------------------------------------------------------------------------------

    private fun aw() = WalkersAudioWiseTalk(model("Disrupter"))

    /** A reply frame as the earbuds send it: `50 49 type`, five filler bytes, the body's length low byte first, the body. */
    private fun frame(type: Int, vararg body: Int): ByteArray =
        byteArrayOf(0x50, 0x49, type.toByte(), 0, 0, 0, 0, 0, body.size.toByte(), 0) + ByteArray(body.size) { body[it].toByte() }

    private fun WalkersAudioWiseTalk.answer(group: Int, id: Int, vararg data: Int, status: Int = 0) {
        val head = if (group == 2) intArrayOf(group, id, data.size + 1, status) else intArrayOf(group, id, data.size)
        feed(frame(0x0B, *(head + data)))
    }

    /** Sends a read as the conversation would, so the talk knows which group the answer belongs to. */
    private fun WalkersAudioWiseTalk.ask(group: Int, id: Int) {
        bytes(WalkersAudioWiseFrame.request(WalkersAudioWiseId(group, id), false))
    }

    private fun WalkersAudioWiseTalk.tell(group: Int, id: Int, vararg data: Int) {
        ask(group, id)
        answer(group, id, *data)
    }

    @Test
    fun audioWiseRequestsMatchTheVectors() {
        fun number(frame: ByteArray) = frame.copyOf().also { it[3] = 1 }
        val id = WalkersAudioWiseFrame
        fun read(group: Int, n: Int) = number(id.request(WalkersAudioWiseId(group, n), false))
        fun write(group: Int, n: Int, vararg data: Int) = number(id.request(WalkersAudioWiseId(group, n), true, ByteArray(data.size) { data[it].toByte() }))
        assertArrayEquals(vectors.getValue("aw_get_battery"), read(0, 5))
        assertArrayEquals(vectors.getValue("aw_get_mode"), read(2, 5))
        assertArrayEquals(vectors.getValue("aw_set_mode_360_clear_voice"), write(2, 5, 5))
        assertArrayEquals(vectors.getValue("aw_set_volume_7_7"), write(2, 0x1D, 7, 7))
        assertArrayEquals(vectors.getValue("aw_ambient_on"), write(2, 0x15, 1))
        assertArrayEquals(vectors.getValue("aw_set_life_style"), write(2, 0x0B, 0x12, 3, 0x12, 3))
        assertArrayEquals(vectors.getValue("aw_nc_on_front_clear_voice"), write(2, 9, 1, 0xDC, 1, 0))
        assertArrayEquals(vectors.getValue("aw_eq_on"), write(1, 9, 1))
        assertArrayEquals(vectors.getValue("aw_preamp_0"), write(1, 8, 0, 0))
        assertArrayEquals(vectors.getValue("aw_bands_rock"), write(1, 7, 5, 4, 3, 2, -1, -2, 1, 3, 4, 5, 5, 4, 3, 2, -1, -2, 1, 3, 4, 5))
    }

    @Test
    fun audioWiseSequenceCountsAndEveryOpeningReadIsAllowed() {
        val talk = aw()
        val start = talk.start()
        assertTrue(start.all(talk::allowed))
        assertEquals(1, talk.bytes(start[0])[3].toInt())
        assertEquals(2, talk.bytes(start[1])[3].toInt())
        repeat(125) { talk.bytes(start[0]) }
        assertEquals(0, talk.bytes(start[0])[3].toInt())
    }

    @Test
    fun audioWiseStreamIsSplitByItsLength() {
        val reader = WalkersAudioWiseReader()
        val both = vectors.getValue("aw_ack_of_sequence_1") + vectors.getValue("aw_battery_answer_90_90_100")
        assertEquals(0, reader.feed(both.copyOfRange(0, 7)).size)
        val frames = reader.feed(both.copyOfRange(7, both.size))
        assertEquals(2, frames.size)
        assertArrayEquals(vectors.getValue("aw_battery_answer_90_90_100"), frames[1])
    }

    @Test
    fun audioWiseAnswersFillTheRows() {
        val talk = aw()
        talk.ask(0, 5)
        assertTrue(talk.feed(vectors.getValue("aw_battery_answer_90_90_100")).changed)
        assertEquals(90, talk.state.battery(Command.BATTERY_LEFT)?.percent)
        assertEquals(100, talk.state.battery(Command.BATTERY_CASE)?.percent)
        talk.tell(2, 5, 5)
        assertEquals("sound_360", choice(talk, WalkersAudioWiseTalk.FOCUS))
        assertEquals("clear_voice", choice(talk, WalkersTalk.LISTENING))
        // the noise cancelling of that mode is asked for next
        assertFrames(listOf("50410B0004020901 05".replace(" ", "")), talk.takeOutbox())
        talk.tell(2, 0x1D, 9, 7)
        talk.tell(2, 0x15, 1)
        talk.tell(2, 0x0B, 0x13)
        assertEquals(9, level(talk, WalkersTalk.VOLUME))
        assertEquals(7, level(talk, WalkersTalk.VOLUME_RIGHT))
        assertEquals("max_protection", choice(talk, WalkersAudioWiseTalk.AMBIENT_MODE))
        assertNull(rows(talk)[WalkersAudioWiseTalk.NOISE_CANCELLING])
        talk.tell(2, 0x0B, 0x12)
        talk.tell(2, 9, 0xE0)
        assertEquals(true, (rows(talk).getValue(WalkersAudioWiseTalk.NOISE_CANCELLING) as Setting.Toggle).on)
        talk.tell(0, 0x0D, 0, 6, 7, 0, 0, 1)
        assertEquals("0.6.7", talk.state.firmware?.text)
        // muted: the app shows 0
        talk.tell(2, 0x15, 0)
        assertEquals(0, level(talk, WalkersTalk.VOLUME))
    }

    @Test
    fun audioWiseBudsAloneHideTheOtherSide() {
        val talk = aw()
        talk.tell(0, 4, 0x01)
        talk.tell(0, 5, 0, 80, 60)
        assertNull(talk.state.battery(Command.BATTERY_LEFT))
        assertEquals(80, talk.state.battery(Command.BATTERY_RIGHT)?.percent)
        talk.feed(frame(0x0B, 0x40, 5, 3, 88, 77, 66))
        assertEquals(77, talk.state.battery(Command.BATTERY_RIGHT)?.percent)
    }

    @Test
    fun audioWiseVolumeTurnsTheSwitchOnAndOff() {
        val talk = aw()
        talk.tell(2, 0x1D, 4, 4)
        talk.tell(2, 0x15, 1)
        val out = talk.change(SettingChange.Level(WalkersTalk.VOLUME, 0))!!
        assertFrames(listOf("50410B000482150100", "50410B0005821D020000"), out)
        assertTrue(out.all(talk::allowed))
    }

    @Test
    fun audioWiseModeAndNoiseCancellingWrites() {
        val talk = aw()
        talk.tell(2, 5, 1)
        talk.tell(2, 0x0B, 0x13)
        assertEquals("front_focus", choice(talk, WalkersAudioWiseTalk.FOCUS))
        assertFrames(listOf("50410B00048205 0105".replace(" ", "")), talk.change(SettingChange.Choice(WalkersAudioWiseTalk.FOCUS, "sound_360")))
        assertNull(talk.change(SettingChange.Toggle(WalkersAudioWiseTalk.NOISE_CANCELLING, true)))
        assertFrames(listOf("50410B0007820B0412031203"), talk.change(SettingChange.Choice(WalkersAudioWiseTalk.AMBIENT_MODE, "life_style")))
        talk.tell(2, 5, 1)
        val nc = talk.change(SettingChange.Toggle(WalkersAudioWiseTalk.NOISE_CANCELLING, true))!!
        assertFrames(listOf("50410B0007820904 01DC0100".replace(" ", "")), nc)
        assertTrue(nc.all(talk::allowed))
    }

    @Test
    fun audioWiseEqualizer() {
        val talk = aw()
        assertNull(talk.eqReport)
        talk.tell(1, 9, 0)
        talk.tell(1, 8, 0, 0)
        talk.tell(1, 7, *IntArray(20))
        assertEquals("Default", talk.eqReport?.preset)
        val rock = talk.eqPresetFrames("Rock")!!
        // off: turned on first, then the preamp and the bands
        assertFrames(listOf("50410B000481090101", "50410B0005810802 0000".replace(" ", ""), "50410B001781071405040302FFFE0103040505040302FFFE01030405"), rock)
        assertTrue(rock.all(talk::allowed))
        talk.tell(1, 9, 1)
        val custom = talk.eqCustomFrames(List(10) { if (it == 0) 20 else -20 })!!
        assertEquals(1, custom.size)
        assertTrue(custom.all(talk::allowed))
        talk.tell(1, 7, 5, 4, 3, 2, -1 and 0xFF, -2 and 0xFF, 1, 3, 4, 5, 5, 4, 3, 2, 0xFF, 0xFE, 1, 3, 4, 5)
        assertEquals("Rock", talk.eqReport?.preset)
        assertFrames(listOf("50410B000581080 2FDFD".replace(" ", "")), talk.change(SettingChange.Level(WalkersAudioWiseTalk.PREAMP, -3)))
    }

    @Test
    fun audioWiseRefusesTheFirmwareAndResetFrames() {
        val talk = aw()
        fun request(group: Int, id: Int, write: Boolean, size: Int = 0) = WalkersAudioWiseFrame.request(WalkersAudioWiseId(group, id), write, ByteArray(size))
        for (id in listOf(0x13, 0x1F, 0x0F, 0x11, 0x12)) assertFalse(talk.allowed(request(2, id, true, 1)))
        assertFalse(talk.allowed(request(0, 0xC1, true, 1)))
        assertFalse(talk.allowed(request(3, 0x3D, true, 1)))
        for (type in listOf(0x02, 0x03, 0x04, 0x06, 0x07)) assertFalse(talk.allowed(request(1, 9, true, 1).also { it[2] = type.toByte() }), "type $type")
    }

    // ---- Bluetrum -----------------------------------------------------------------------------------------------------------------------------------

    private fun bt() = WalkersBluetrumTalk(model("Suppressor"))

    private fun WalkersBluetrumTalk.reply(command: Int, vararg data: Int) =
        feed(WalkersBluetrumFrame.of(WalkersBluetrumFrame.GET, command, 0, *data))

    @Test
    fun bluetrumFramesMatchTheVectors() {
        val talk = bt()
        assertArrayEquals(vectors.getValue("bt_get_battery"), talk.start().first())
        assertTrue(talk.start().all(talk::allowed))
        assertTrue(talk.feed(vectors.getValue("bt_reply_battery_90_90_100")).changed)
        assertEquals(90, talk.state.battery(Command.BATTERY_LEFT)?.percent)
        assertEquals(100, talk.state.battery(Command.BATTERY_CASE)?.percent)
        val success = talk.feed(vectors.getValue("bt_set_reply_success"))
        assertFalse(success.changed)
        assertEquals(listOf<Any>((0x80 shl 8) or 6), success.answers)
        assertArrayEquals(vectors.getValue("bt_set_volume_7_7"), WalkersBluetrumFrame.of(0x80, 6, 7, 7))
    }

    @Test
    fun bluetrumWritesTurnTheSwitchesOnOnlyWithAVolumeChange() {
        val talk = bt()
        talk.reply(6, 4, 4)
        talk.reply(7, 0)
        talk.reply(9, 0)
        talk.reply(8, 0)
        talk.reply(2, 0x78)
        assertEquals("h2", choice(talk, WalkersTalk.AUTO_OFF))
        val out = talk.change(SettingChange.Level(WalkersTalk.VOLUME, 7))!!
        assertFrames(listOf("FF80090101", "FF80070101", "FF8006020707"), out)
        assertTrue(out.all(talk::allowed))
        assertFrames(listOf("FF8006020707"), talk.change(SettingChange.Level(WalkersTalk.VOLUME, 7)))
        assertArrayEquals(vectors.getValue("bt_set_listening_hf_boost"), talk.change(SettingChange.Choice(WalkersTalk.LISTENING, "hf_boost"))!!.single())
    }

    @Test
    fun bluetrumOffersOnlyTheTimesOneByteHolds() {
        val talk = bt()
        talk.reply(2, 0x68)
        val row = rows(talk).getValue(WalkersTalk.AUTO_OFF) as Setting.Choice
        assertNull(row.value)
        assertEquals(listOf("h2", "h4"), row.options)
        assertNull(talk.change(SettingChange.Choice(WalkersTalk.AUTO_OFF, "h6")))
        assertArrayEquals(vectors.getValue("bt_set_auto_off_2h"), talk.change(SettingChange.Choice(WalkersTalk.AUTO_OFF, "h2"))!!.single())
        // a firmware that answers two bytes is read as such
        talk.reply(2, 0x68, 0x01)
        assertEquals("h6", choice(talk, WalkersTalk.AUTO_OFF))
    }

    /** Frames a contributor recorded between the Walker's Link app and a Suppressor (pull request #345): nothing PairFree did, but what these earbuds send. */
    @Test
    fun bluetrumReadsTheRecordedFrames() {
        val talk = bt()
        talk.feed(vectors.getValue("bt_recorded_battery_reply"))
        assertEquals(100, talk.state.battery(Command.BATTERY_RIGHT)?.percent)
        assertEquals(66, talk.state.battery(Command.BATTERY_CASE)?.percent)
        talk.feed(vectors.getValue("bt_recorded_firmware_reply"))
        assertEquals("0.2.5", talk.state.firmware?.text)
        talk.feed(vectors.getValue("bt_recorded_auto_off_4h_reply"))
        assertEquals("h4", choice(talk, WalkersTalk.AUTO_OFF))
        // after the app's one-byte 6 hours the earbuds held 0x0C68: none of the choices
        talk.feed(vectors.getValue("bt_recorded_auto_off_after_6h_reply"))
        assertNull(choice(talk, WalkersTalk.AUTO_OFF))
        // a touch-and-hold is pushed without a result byte
        talk.reply(8, 0)
        assertTrue(talk.feed(vectors.getValue("bt_recorded_listening_push")).changed)
        assertEquals("power_boost", choice(talk, WalkersTalk.LISTENING))
        // the battery push is laid out differently: the battery is read again
        assertFalse(talk.feed(vectors.getValue("bt_recorded_battery_push")).changed)
        assertEquals(100, talk.state.battery(Command.BATTERY_LEFT)?.percent)
        assertFrames(listOf("FF400300"), talk.takeOutbox())
    }

    @Test
    fun bluetrumNeverRestoresDefaults() {
        val talk = bt()
        assertFalse(talk.allowed(WalkersBluetrumFrame.of(WalkersBluetrumFrame.SET, 5, 1)))
        assertFalse(talk.allowed(WalkersBluetrumFrame.of(WalkersBluetrumFrame.GET, 5)))
        assertFalse(talk.allowed(WalkersBluetrumFrame.of(WalkersBluetrumFrame.GET, 1)))
    }
}
