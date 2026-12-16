package io.github.omegadestroyer.pairfree.protocol.qcy

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.protocol.PowerActions
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun load(name: String): JsonObject = Json.parseToJsonElement(repoFile("data/qcy/$name").readText()).jsonObject

private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content

private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

/** A report on the settings characteristic. */
private fun settings(hex: String) = GattEnvelope.received(QcyWire.SETTINGS_SHORT, hex.hexBytes())

/** The packet a session's single message writes to the command characteristic. */
private fun packet(messages: List<ByteArray>?): String {
    val out = GattEnvelope.out(messages!!.single())!!
    assertEquals(GattEnvelope.WRITE, out.operation)
    assertEquals(QcyWire.COMMAND_SHORT, out.short)
    return hex(out.value)
}

/** QCY's packets, adverts, model table and a session, against OpenQCY's MeloBuds N70 transcript and PeatsAudio's Capsule3 Pro examples. */
class QcyTest {
    private val vectors = load("test_vectors.json")
    private val n70 = vectors.getValue("n70").jsonObject

    private fun n70(): QcySession = QcySession(QcyModels.of(n70.getValue("vendor_id").jsonPrimitive.int))

    private fun setting(s: QcySession, key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == key }

    @Test
    fun requestsAndRepliesAsTheN70SentThem() {
        for (r in n70.getValue("requests").jsonArray.map { it.jsonObject }) {
            assertArrayEquals(r.str("bytes").hexBytes(), QcyPacket.request(r.str("item").toInt(16)), r.str("what"))
        }
        for (r in n70.getValue("replies").jsonArray.map { it.jsonObject }) {
            val e = QcyPacket.parse(r.str("bytes").hexBytes()).single()
            assertEquals(r.str("item").toInt(16), e.item, r.str("what"))
            assertEquals(r.str("value"), hex(e.value), r.str("what"))
        }
        // Several items in one packet, and a value that runs past the end stops the list.
        assertEquals(listOf(QcyItem.GAME_MODE, QcyItem.LDAC), QcyPacket.parse("ff060901022301 01".replace(" ", "").hexBytes()).map { it.item })
        assertEquals(1, QcyPacket.parse("ff0609010223 05 01".replace(" ", "").hexBytes()).size)
    }

    @Test
    fun noiseScenesAsOpenQcyWroteThem() {
        val s = n70()
        val noisy = n70.getValue("replies").jsonArray.map { it.jsonObject }.first { it.str("item") == "17" }.str("bytes")
        val writes = n70.getValue("writes").jsonArray.map { it.jsonObject.str("bytes") }
        s.receive(settings(noisy))
        assertEquals(ancNumber("anc"), s.state.number(Command.ANC_MODE))
        val scene = setting(s, "anc_scene") as Setting.Choice
        assertEquals("noisy", scene.value)
        assertEquals(listOf("adaptive", "indoor", "commuting", "noisy", "anti_wind"), scene.options)
        assertEquals(Setting.Level("anc_scene_level", 3, 1, 3), setting(s, "anc_scene_level"))
        // From the noisy scene at value 2, each scene keeps the strength where it has one.
        for ((option, expected) in listOf("indoor" to 1, "commuting" to 2, "noisy" to 3, "anti_wind" to 4, "adaptive" to 0)) {
            s.receive(settings(noisy))
            assertEquals(writes[expected], packet(s.change(SettingChange.Choice("anc_scene", option))), option)
        }
        assertEquals(GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.request(QcyItem.ANC_SETTING)).toList(), s.takeReadBacks().single().toList())
        // Off, then back to cancelling at the scene last used.
        assertEquals("ff051703020000", packet(s.set(Command.ANC_MODE, ancNumber("off"))))
        assertEquals("ff051703010500", packet(s.set(Command.ANC_MODE, ancNumber("anc"))))
        // Transparency has seven levels on the N70; QCY's app sends scene 1 at value 0 as scene 2.
        assertEquals("ff051703030104", packet(s.set(Command.ANC_MODE, ancNumber("transparency"))))
        assertEquals(Setting.Level("transparency_strength", 5, 1, 7), setting(s, "transparency_strength"))
        assertEquals("ff051703030200", packet(s.change(SettingChange.Level("transparency_strength", 1))))
    }

    @Test
    fun theSettingsAPanelPicksFromAList() {
        // The panel rows of type 1000 (cmdid 46 music mode, 51 touch sensitivity): the earbuds report one value byte, the panel names each.
        val v200 = QcySession(QcyModels.of(16818))
        v200.receive(settings("ff03" + "2e0103"))
        val mode = setting(v200, "qcy_music_mode") as Setting.Choice
        assertEquals("gaming", mode.value)
        assertEquals(listOf("music", "gaming", "movie"), mode.options)
        assertEquals("ff032e0104", packet(v200.change(SettingChange.Choice("qcy_music_mode", "movie"))))
        val c30 = QcySession(QcyModels.of(19794))
        c30.receive(settings("ff03" + "330134"))
        assertEquals("high", (setting(c30, "qcy_touch_sensitivity") as Setting.Choice).value)
        assertEquals("ff0333012d", packet(c30.change(SettingChange.Choice("qcy_touch_sensitivity", "normal"))))
    }

    @Test
    fun switchesAndWearing() {
        val s = n70()
        for (r in n70.getValue("replies").jsonArray.map { it.jsonObject }) s.receive(settings(r.str("bytes")))
        assertEquals(false, s.state.switch(Command.GAME_MODE))
        assertEquals(true, s.state.switch(Command.LDAC))
        assertEquals(true, s.state.switch(Command.MULTIPOINT))
        assertEquals(false, s.state.switch(Command.IN_EAR_DETECTION))
        assertEquals(Setting.Toggle("sleep_mode", false), setting(s, "sleep_mode"))
        assertEquals(Setting.Toggle("wind_detection", true), setting(s, "wind_detection"))
        assertEquals("ff03090101", packet(s.set(Command.GAME_MODE, 1)))
        assertEquals("ff03230102", packet(s.set(Command.LDAC, 0)))
        // Wearing detection keeps the music and noise bytes it reported.
        val writes = n70.getValue("writes").jsonArray.map { it.jsonObject.str("bytes") }
        assertEquals(writes[5], packet(s.set(Command.IN_EAR_DETECTION, 1)))
        assertEquals(writes[6], packet(s.set(Command.IN_EAR_DETECTION, 0)))
        assertEquals("ff03100101", packet(s.change(SettingChange.Toggle("sleep_mode", true))))
    }

    @Test
    fun theSessionAsksForWhatTheModelHas() {
        val start = n70().start()
        val reads = start.map { GattEnvelope.out(it)!! }.filter { it.operation == GattEnvelope.READ }.map { it.short }
        assertEquals(listOf(QcyWire.VERSION_SHORT, QcyWire.BATTERY_SHORT, QcyWire.SETTINGS_SHORT, QcyWire.KEYS_SHORT, QcyWire.EQ_SHORT), reads)
        val asked = start.map { GattEnvelope.out(it)!! }.filter { it.operation == GattEnvelope.WRITE }.map { QcyPacket.parse(it.value).single().u8(0) }
        assertEquals(listOf(QcyItem.TONE_VOLUME, QcyItem.ANC_SETTING, QcyItem.GAME_MODE, QcyItem.WIND_DETECTION, QcyItem.SLEEP_MODE, QcyItem.LDAC, QcyItem.MULTIPOINT, QcyItem.BALANCE, QcyItem.POWER_MANAGER, QcyItem.DISCONNECT_POWER, QcyItem.MULTI_EQ_2, QcyItem.MAX_EQ_COUNT), asked)
        val s = n70()
        assertTrue(start.all(s::allowed))
        assertFalse(s.allowed(GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.of(QcyItem.FACTORY_RESET))))
        assertFalse(s.allowed(GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.of(QcyItem.PAIR_NAME, 0x41))))
        assertFalse(s.allowed(GattEnvelope.write(QcyWire.SETTINGS_SHORT, byteArrayOf(1))))
    }

    @Test
    fun modelsWithTwoOfTheThreeModes() {
        // The Era 5 has transparency and off: a switch, and no shared noise control.
        val era = QcySession(QcyModels.ALL.first { it.name == "QCY Era 5" })
        era.receive(settings("ff051703020000"))
        assertNull(era.state.values[Command.ANC_MODE])
        assertEquals(Setting.Toggle("ambient_sound", false), setting(era, "ambient_sound"))
        assertEquals("ff051703030104", packet(era.change(SettingChange.Toggle("ambient_sound", true))))
        // Adaptive noise cancelling and off: a noise cancelling switch.
        val adaptive = QcySession(QcyModels.ALL.first { m -> m.anc.size == 2 && m.mode("cancelling") != null })
        adaptive.receive(settings("ff051703010500"))
        assertEquals(Setting.Toggle("anc", true), setting(adaptive, "anc"))
        assertEquals("ff051703020000", packet(adaptive.change(SettingChange.Toggle("anc", false))))
    }

    @Test
    fun anUnknownModelWithOneByteNoise() {
        // The Capsule3 Pro: QCY-built, reporting the older one-byte noise mode.
        val s = QcySession(null)
        s.receive(settings("ff030c0102"))
        assertEquals(ancNumber("off"), s.state.number(Command.ANC_MODE))
        val on = vectors.getValue("capsule3").jsonArray.map { it.jsonObject.str("bytes") }
        assertEquals(on[0], packet(s.set(Command.ANC_MODE, ancNumber("anc"))))
        assertEquals(on[1], hex(QcyPacket.request(QcyItem.MULTIPOINT)))
    }

    @Test
    fun batteryVersionAndAdvert() {
        val a = vectors.getValue("advert").jsonObject
        val advert = QcyAdvert.parse(a.str("bytes").hexBytes())!!
        assertEquals(a.getValue("vendor_id").jsonPrimitive.int, advert.vendorId)
        assertEquals(a.str("classic"), advert.classicAddress)
        assertEquals(a.str("other"), advert.otherAddress)
        assertEquals(listOf(60, 96, 43), listOf(advert.left, advert.right, advert.case))
        assertTrue(advert.matches(a.str("other").lowercase()))
        assertTrue(advert.hasBattery)
        // Earbuds in their case: no earbud's battery (0, or over 100), as QCY's Devicebind.isNoBattery; the case's own does not count.
        val inCase = a.str("bytes").hexBytes().also { it[5] = 0; it[6] = 0x80.toByte() }
        assertFalse(QcyAdvert.parse(inCase)!!.hasBattery)
        assertNull(QcyAdvert.parse(ByteArray(10)))
        // The advert's battery shows before anything is read; the battery characteristic replaces it.
        val s = QcySession(QcyModels.of(advert.vendorId), advert)
        assertEquals(60, s.state.batteryLeft)
        s.receive(GattEnvelope.received(QcyWire.BATTERY_SHORT, "d00000".hexBytes()))
        assertEquals(80, s.state.batteryLeft)
        assertNull(s.state.batteryRight, "0 is unknown")
        s.receive(GattEnvelope.received(QcyWire.VERSION_SHORT, byteArrayOf(3, 0, 13)))
        assertEquals("5D45_3.0.13", (s.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        s.receive(GattEnvelope.received(QcyWire.VERSION_SHORT, "QCYTS04_20240101_V1.2".encodeToByteArray()))
        assertEquals("QCYTS04_20240101_V1.2", s.firmware)
    }

    @Test
    fun timedPowerOff() {
        // The QCY C1's control panel has the timed power off: read with the switches, then two bytes each of the
        // minutes set and the minutes left, low first, as QCY's app reads them (PowerManagerDataBean).
        val s = QcySession(QcyModels.of(4577))
        assertTrue(s.start().any { GattEnvelope.out(it)?.value?.let(::hex) == hex(QcyPacket.request(QcyItem.POWER_MANAGER)) })
        s.receive(settings("ff0614041e001400"))
        assertEquals(Setting.Choice("power_off_timer", "30", listOf("off", "15", "30", "60", "90")), setting(s, "power_off_timer"))
        // As QCY's app writes it: the minutes, low first, then two zeros.
        assertNull(s.change(SettingChange.Choice("power_off_timer", "120")), "not one of the choices")
        assertEquals("ff0614045a000000", packet(s.change(SettingChange.Choice("power_off_timer", "90"))))
        // 65535 is off, and so is nothing left.
        s.receive(settings("ff061404ffff0000"))
        assertEquals("off", (setting(s, "power_off_timer") as Setting.Choice).value)
        assertEquals("ff061404ffff0000", packet(s.change(SettingChange.Choice("power_off_timer", "off"))))
        // 0 minutes turns the earbuds off at once (QCY's power-off button): the power off action, which the user confirms.
        assertEquals("ff06140400000000", packet(s.change(SettingChange.Press(PowerActions.POWER_OFF))))
        assertTrue(s.allowed(GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.of(QcyItem.POWER_MANAGER, 0, 0, 0, 0))))
        // The prompt volume: the volume and its highest; one byte on vendor 16737, else the volume and 0.
        s.receive(settings("ff041d02050f"))
        assertEquals(Setting.Level("prompt_volume", 5, 0, 15), setting(s, "prompt_volume"))
        assertEquals("ff041d020a00", packet(s.change(SettingChange.Level("prompt_volume", 10))))
        assertTrue(s.allowed(GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.of(QcyItem.POWER_MANAGER, 15, 0, 0, 0))))
        // A model whose panel lacks it shows nothing.
        assertNull(setting(QcySession(QcyModels.ALL.first { !it.sleepTimer && it.protocol == QcyProtocol.QCY }).also { it.receive(settings("ff0614041e001400")) }, "power_off_timer"))
    }

    @Test
    fun touchControls() {
        val s = n70()
        // Single, double, triple and hold on each side: play/pause, next and previous, the assistant, volume.
        s.receive(GattEnvelope.received(QcyWire.KEYS_SHORT, "0101 0201 0303 0402 0504 0604 0905 0A06".replace(" ", "").hexBytes()))
        val left = s.groups.first { it.key == "touch_left" }
        assertEquals(SettingTab.CONTROLS, left.tab)
        val double = left.settings.first { it.key == "touch_double_left" } as Setting.Choice
        assertEquals("next", double.value)
        assertEquals(listOf("none", "play_pause", "previous", "next", "voice_assistant", "volume_up", "volume_down", "game_mode"), double.options)
        val write = GattEnvelope.out(s.change(SettingChange.Choice("touch_double_left", "previous"))!!.single())!!
        assertEquals(QcyWire.KEYS_SHORT, write.short)
        // Only the key and its action, as QCY's app writes a button (ControlerPanl's cmdBytes, QCYConnectManager.setKeyFunction; issue #125).
        assertEquals("0302", hex(write.value))
        assertEquals("previous", (s.groups.first { it.key == "touch_left" }.settings.first { it.key == "touch_double_left" } as Setting.Choice).value)
        assertNotNull(s.groups.firstOrNull { it.key == "touch_right" })
    }

    @Test
    fun aT18TouchWriteIsTheOneKeyChanged() {
        // Issue #125: the T18 (1.0.98) kept its old triple tap and hold while PairFree wrote the whole table; QCY's app writes the event id and the action alone.
        val s = QcySession(QcyModels.of(0x4A11))
        s.receive(GattEnvelope.received(QcyWire.KEYS_SHORT, "0100020103030403050206020700080009020a03".hexBytes()))
        assertEquals("0603", hex(GattEnvelope.out(s.change(SettingChange.Choice("touch_triple_right", "next"))!!.single())!!.value))
        assertEquals("0a01", hex(GattEnvelope.out(s.change(SettingChange.Choice("touch_hold_right", "play_pause"))!!.single())!!.value))
    }

    @Test
    fun theN65WritesItsPanelsOffBytesAndKeepsLdacAndTwoDevicesApart() {
        // Issue #190 and the N65's panel (vendor id 32891): its switches' off bytes are 00 (270100, 230100, 240100), and its LDAC note says LDAC turns
        // multi-device connection off; the user found the reverse too.
        val s = QcySession(QcyModels.of(32891))
        s.receive(settings("ff0c" + "270101" + "230101" + "240100"))
        assertEquals("ff03270100", packet(s.change(SettingChange.Toggle("dynamic_eq", false))))
        assertEquals("ff03240101", packet(s.set(Command.MULTIPOINT, 1)))
        assertEquals(false, (s.state.values[Command.LDAC] as Value.Switch).on, "the earbuds turn LDAC off")
        assertTrue(s.takeReadBacks().map { hex(GattEnvelope.out(it)!!.value) }.containsAll(listOf("ff03fe0124", "ff03fe0123")))
        assertEquals("ff03230101", packet(s.set(Command.LDAC, 1)))
        assertEquals(false, (s.state.values[Command.MULTIPOINT] as Value.Switch).on)
        assertEquals("ff03230100", packet(s.set(Command.LDAC, 0)))
    }

    // The vectors of the next tests are those of grosserknallkopf's pull request #359 (issue #190), read on a MeloBuds N65 with the app he names, unless a
    // comment says PairFree's own: the saved capture in data/qcy/reports predates these rows, so no capture of ours holds them.
    @Test
    fun theN65sNewerRowsHeadAiSpatialGameSleepAndDisconnectPower() {
        val s = QcySession(QcyModels.of(32891))
        val ai = "5606010001030101"
        val matrix = "562d" + "0100010102" + "0101010102" + "0102010202" + "0200010101" + "0201010102" + "0202010402" + "0300010400" + "0301010400" + "0302010402"
        for (packet in listOf("ff03500101", "ff0a51080101020203000400", "ff0854" + ai.substring(2), "ff035b0101", "ff044a020000", "ff03100102", "ff041f020500")) {
            s.receive(settings(packet))
        }
        s.receive(settings("ff2f" + matrix))
        assertEquals(Setting.Toggle("qcy_head_control", true), setting(s, "qcy_head_control"))
        assertEquals("accept", (setting(s, "qcy_head_nod") as Setting.Choice).value)
        assertEquals("reject", (setting(s, "qcy_head_shake") as Setting.Choice).value)
        assertEquals(Setting.Toggle("qcy_ai_anc", true), setting(s, "qcy_ai_anc"))
        assertEquals("anc_noisy_3", (setting(s, "qcy_ai_2_1") as Setting.Choice).value)
        assertEquals("anc_anti_wind_3", (setting(s, "qcy_ai_2_2") as Setting.Choice).value)
        val aiOptions = (setting(s, "qcy_ai_1_0") as Setting.Choice).options
        assertTrue(aiOptions.contains("transparency_4"))
        assertFalse(aiOptions.contains("transparency_5"), "the N65 takes four transparency levels, not six")
        assertFalse(aiOptions.contains("adaptive"), "QCY's AI matrix has no adaptive target")
        assertEquals("off", (setting(s, "qcy_spatial") as Setting.Choice).value)
        // The game mode is the Home tab's quick switch; only the effects are a row.
        assertNull(setting(s, "qcy_game_mode"))
        assertEquals(Setting.Toggle("qcy_game_effects", false), setting(s, "qcy_game_effects"))
        assertEquals(false, (s.state.values[Command.GAME_MODE] as Value.Switch).on)
        // Item 10 stays the older sleep mode on this model: QCY's panel calls it "Sleeping Mode" (01 on, 02 off), and 02 is off.
        assertEquals(Setting.Toggle("sleep_mode", false), setting(s, "sleep_mode"))
        assertNull(setting(s, "qcy_touch_controls"))
        assertEquals("5", (setting(s, "qcy_disconnect_power") as Setting.Choice).value)

        assertEquals("ff03500100", packet(s.change(SettingChange.Toggle("qcy_head_control", false))))
        assertEquals("ff0451020102", packet(s.change(SettingChange.Choice("qcy_head_nod", "reject"))))
        assertEquals("ff085406040000000001", packet(s.change(SettingChange.Toggle("qcy_ai_anc", false))))
        assertEquals("ff0756050201010301", packet(s.change(SettingChange.Choice("qcy_ai_2_1", "anc_indoor_2"))))
        assertEquals("ff0756050202010400", packet(s.change(SettingChange.Choice("qcy_ai_2_2", "anc_anti_wind_1"))))
        assertEquals("ff0756050100030106", packet(s.change(SettingChange.Choice("qcy_ai_1_0", "transparency_4"))))
        assertEquals("ff035b0102", packet(s.change(SettingChange.Choice("qcy_spatial", "fixed"))))
        assertEquals("ff044a020100", packet(s.set(Command.GAME_MODE, 1)))
        assertEquals("ff044a020101", packet(s.change(SettingChange.Toggle("qcy_game_effects", true))))
        assertEquals("ff03100101", packet(s.change(SettingChange.Toggle("sleep_mode", true))))
        assertEquals("ff03100102", packet(s.change(SettingChange.Toggle("sleep_mode", false))))
        assertEquals("ff041f021e00", packet(s.change(SettingChange.Choice("qcy_disconnect_power", "30"))))
    }

    @Test
    fun aTransparencyCellIsReadFromTheLowByteOfTheModelsFirstLevel() {
        // PairFree's own vectors (review of #359): the N65's item 17 range starts at 0x030103, so a cell holding value 5 is level 3 and value 3 is level 1,
        // and writing level 3 puts the value 5 back. Before, the packed `from` was subtracted and every transparency cell read as level 1.
        val s = QcySession(QcyModels.of(32891))
        s.receive(settings("ff2f562d" + "0100030105" + "0101030103" + "0102030106" + "0200010101" + "0201010102" + "0202010402" + "0300010400" + "0301010400" + "0302010402"))
        assertEquals("transparency_3", (setting(s, "qcy_ai_1_0") as Setting.Choice).value)
        assertEquals("transparency_1", (setting(s, "qcy_ai_1_1") as Setting.Choice).value)
        assertEquals("transparency_4", (setting(s, "qcy_ai_1_2") as Setting.Choice).value)
        assertEquals("ff0756050100030105", packet(s.change(SettingChange.Choice("qcy_ai_1_0", "transparency_3"))))
        assertEquals("ff0756050101030103", packet(s.change(SettingChange.Choice("qcy_ai_1_1", "transparency_1"))))
    }

    @Test
    fun theOtherN65SMatrixStartsWhereItsPanelDoes() {
        // The 807E has not been tried on earbuds: its transparency range is its panel's (030100 to 030106), and the panel's AI row starts at level 1 and ends at 6.
        val s = QcySession(QcyModels.of(32894))
        s.receive(settings("ff2f562d" + "0100030104" + "0101010102" + "0102010202" + "0200010101" + "0201010102" + "0202010402" + "0300010400" + "0301010400" + "0302010402"))
        val options = (setting(s, "qcy_ai_1_0") as Setting.Choice).options
        assertTrue(options.contains("transparency_6"))
        assertFalse(options.contains("transparency_7"))
        assertEquals("transparency_4", (setting(s, "qcy_ai_1_0") as Setting.Choice).value)
        assertEquals("ff0756050100030101", packet(s.change(SettingChange.Choice("qcy_ai_1_0", "transparency_1"))))
    }

    @Test
    fun theNewerRowsAreAskedOnlyOnTheModelsWhosePanelListsThem() {
        fun asked(session: QcySession) = session.start().map { GattEnvelope.out(it)!! }.filter { it.operation == GattEnvelope.WRITE }.map { QcyPacket.parse(it.value).single().u8(0) }
        val newer = listOf(QcyItem.HEAD_ACTION, QcyItem.SENSOR_CONFIG, QcyItem.AI_ANC, QcyItem.AI_ANC_DEFAULT, QcyItem.AI_ANC_CONFIG, QcyItem.SPACE_AUDIO_MODE, QcyItem.GAME_CONFIG, QcyItem.DISCONNECT_POWER, QcyItem.PHONE_INFO, QcyItem.PHONE_STATUS, QcyItem.MULTI_PAIR)
        // The T7 (19858): its panel has none of the newer rows. The N70's has "Disconnect and power off", so it is asked for item 1F and nothing else of them.
        val older = asked(QcySession(QcyModels.of(19858)))
        assertTrue(newer.none { it in older }, "an older model is not asked for rows its panel lacks: $older")
        val n70 = asked(n70())
        assertTrue(QcyItem.DISCONNECT_POWER in n70 && (newer - QcyItem.DISCONNECT_POWER).none { it in n70 }, n70.toString())
        val n65 = asked(QcySession(QcyModels.of(32891)))
        assertTrue(n65.containsAll(newer), "the N65's panel has them all: $n65")
        val unknown = asked(QcySession(null))
        assertTrue(unknown.containsAll(newer), "a model PairFree does not know is asked for everything: $unknown")
        // The item 1F row is only on a model whose panel lists it (61 models); another model's answer to it shows nothing.
        val without = QcySession(QcyModels.of(19858))
        without.receive(settings("ff041f020500"))
        assertNull(setting(without, "qcy_disconnect_power"))
    }

    @Test
    fun thePhoneListAndPairingModeShowOnlyOnceTheEarbudsAnswer() {
        // The 4D vector is the contributor's. The pairing button waits for an answer to item 66 or 4D, and names with a comma or called "none" stay as they are.
        val s = QcySession(QcyModels.of(32891))
        assertNull(setting(s, "qcy_pair"))
        assertNull(s.change(SettingChange.Press("qcy_pair")))
        s.receive(settings("ff0e4d0c010a02c4aa21edb03c414243"))
        assertEquals("ABC", (setting(s, "qcy_phones_connected") as Setting.Information).value)
        assertEquals(Setting.Action("qcy_pair", false), setting(s, "qcy_pair"))
        assertEquals("ff03660101", packet(s.change(SettingChange.Press("qcy_pair"))))
        assertEquals(Setting.Action("qcy_pair", true), setting(s, "qcy_pair"))
        assertEquals("ff03660100", packet(s.change(SettingChange.Press("qcy_pair"))))

        // Two phones, one called "none" and one "Ann, Bob's": the lines show the names whole.
        val names = QcySession(QcyModels.of(32891))
        val none = "6e6f6e65"
        val comma = "416e6e2c20426f622773"
        fun entry(status: String, mac: String, name: String) = "%02x".format(7 + name.length / 2) + status + mac + name
        val list = "02" + entry("02", "c4aa21edb03c", none) + entry("01", "c4aa21edb03d", comma)
        names.receive(settings("ff" + "%02x".format(2 + list.length / 2) + "4d" + "%02x".format(list.length / 2) + list))
        assertEquals("none", (setting(names, "qcy_phones_connected") as Setting.Information).value)
        assertEquals("none, Ann, Bob's", (setting(names, "qcy_phones_paired") as Setting.Information).value)
    }

    @Test
    fun aPhoneIsConnectedDisconnectedAndDeletedByItem4DAsQcyAudioSendsIt() {
        // QCY Audio 1.2.2 (MultiConfigVM, QCYDeviceManager.setPhoneBTAction): item 4D, action (1 connect, 2 delete, 3 disconnect), the phone's six address bytes in list order.
        val s = QcySession(QcyModels.of(32891))
        fun entry(status: String, mac: String, name: String) = "%02x".format(7 + name.length / 2) + status + mac + name
        val list = "02" + entry("02", "c4aa21edb03c", "414243") + entry("01", "c4aa21edb03d", "416e6e")
        s.receive(settings("ff" + "%02x".format(2 + list.length / 2) + "4d" + "%02x".format(list.length / 2) + list))
        assertEquals(listOf("Ann"), (setting(s, "qcy_phone_connect") as Setting.Choice).options)
        assertEquals(listOf("ABC"), (setting(s, "qcy_phone_disconnect") as Setting.Choice).options)
        assertEquals(listOf("ABC", "Ann"), (setting(s, "qcy_phone_delete") as Setting.Choice).options)
        assertEquals("ff094d0701c4aa21edb03d", packet(s.change(SettingChange.Choice("qcy_phone_connect", "Ann"))))
        assertEquals("ff094d0703c4aa21edb03c", packet(s.change(SettingChange.Choice("qcy_phone_disconnect", "ABC"))))
        assertEquals("ff094d0702c4aa21edb03d", packet(s.change(SettingChange.Choice("qcy_phone_delete", "Ann"))))
        assertNull(s.change(SettingChange.Choice("qcy_phone_delete", "nobody")))
        // A phone that is connecting (status 4) blocks connecting another; three connected phones are the most.
        val busy = QcySession(QcyModels.of(32891))
        val l2 = "02" + entry("04", "c4aa21edb03c", "414243") + entry("01", "c4aa21edb03d", "416e6e")
        busy.receive(settings("ff" + "%02x".format(2 + l2.length / 2) + "4d" + "%02x".format(l2.length / 2) + l2))
        assertNull(setting(busy, "qcy_phone_connect"))
    }

    @Test
    fun theNoiseButtonsCycleIsWrittenAsTriplesAndEcoAndBassAreSwitches() {
        // QCY Audio 1.2.2 (BtnAncCfgVM): item 65 is the triples of mode, scene and level, no count. Its row is in the A30's panel (32893) only.
        val a30 = QcySession(QcyModels.of(32893))
        assertNull(setting(a30, "qcy_btn_off"))
        a30.receive(settings("ff0865" + "06" + "010400" + "020000"))
        assertEquals(Setting.Toggle("qcy_btn_wind", true), setting(a30, "qcy_btn_wind"))
        assertEquals(Setting.Toggle("qcy_btn_off", true), setting(a30, "qcy_btn_off"))
        assertEquals(Setting.Toggle("qcy_btn_transparency", false), setting(a30, "qcy_btn_transparency"))
        assertEquals("ff0b65" + "09" + "010400" + "020000" + "030104", packet(a30.change(SettingChange.Toggle("qcy_btn_transparency", true))))
        assertEquals("ff0865" + "06" + "020000" + "030104", packet(a30.change(SettingChange.Toggle("qcy_btn_wind", false))))
        assertEquals("ff0565" + "03" + "030104", packet(a30.change(SettingChange.Toggle("qcy_btn_off", false))))
        assertNull(a30.change(SettingChange.Toggle("qcy_btn_transparency", false)), "the cycle keeps one mode at least")
        assertNull(setting(QcySession(QcyModels.of(32891)), "qcy_btn_off"))
        // Eco Mode (item 53, the A30) and bass boost (item 57, the C50i): 01 on, 00 off.
        a30.receive(settings("ff03530101"))
        assertEquals(Setting.Toggle("power_saving", true), setting(a30, "power_saving"))
        assertEquals("ff03530100", packet(a30.change(SettingChange.Toggle("power_saving", false))))
        val c50i = QcySession(QcyModels.of(32890))
        c50i.receive(settings("ff03570100"))
        assertEquals(Setting.Toggle("bass_boost", false), setting(c50i, "bass_boost"))
        assertEquals("ff03570101", packet(c50i.change(SettingChange.Toggle("bass_boost", true))))
    }

    @Test
    fun theReportNeverKeepsThePairedPhones() {
        // Items 4D (each phone's address and name) and 4F (an address) are the user's and other people's; the N65's own capture of 4F is masked in data/qcy/reports.
        val s = QcySession(QcyModels.of(32891))
        s.receive(settings("ff0e4d0c010a02c4aa21edb03c414243"))
        s.receive(settings("ff094f07bbfb3403dc3c03"))
        s.receive(settings("ff03100102"))
        assertFalse(s.replies.containsKey("4D"), s.replies.keys.toString())
        assertFalse(s.replies.containsKey("4F"), s.replies.keys.toString())
        assertTrue(s.replies.containsKey("10"))
        val jieli = QcyJieliSession(QcyModels.of(32891))
        assertTrue(jieli.replies.keys.none { it == "4D" || it == "4F" })
    }

    @Test
    fun findMyEarbudsIsThePhonesSound() {
        // The panel's "Find headset" row: QCY's app (4.0.7, LocalMapActivity.playAlarm) plays a looping sound on the phone and sends nothing to the earbuds.
        val s = QcySession(QcyModels.of(32891))
        val find = s.groups.first { it.key == "find" }
        assertEquals(listOf<Setting>(Setting.Action("find_phone", false)), find.settings)
        assertEquals(emptyList<ByteArray>(), s.change(SettingChange.Press("find_phone")))
        assertEquals(Setting.Action("find_phone", true), setting(s, "find_phone"))
        assertEquals(emptyList<ByteArray>(), s.change(SettingChange.Press("find_phone")))
        assertEquals(Setting.Action("find_phone", false), setting(s, "find_phone"))
    }

    @Test
    fun theModelTable() {
        val devices = load("devices.json").getValue("devices").jsonArray.map { it.jsonObject }
        assertEquals(devices.size, QcyModels.ALL.size)
        assertEquals(devices.size, QcyModels.ALL.map { it.vendorId }.toSet().size)
        val m = QcyModels.of(23877)!!
        assertEquals("QCY MeloBuds N70", m.name)
        assertEquals(QcyProtocol.QCY, m.protocol)
        assertEquals("wuqi", m.family)
        assertEquals(Form.HEADPHONES, QcyModels.ALL.first { it.name == "QCY H3 Pro" }.form)
        assertEquals(QcyProtocol.JIELI, QcyModels.ALL.first { it.name == "QCY H3 Pro" }.protocol)
        assertTrue(QcyModels.fromName("QCY-T13").size > 1, "several vendor ids share the T13's name")
        assertTrue(QcyModels.identify("QCY MeloBuds N70"))
        assertTrue(QcyModels.identify("QCY-T13"))
        assertFalse(QcyModels.identify("Galaxy Buds3"))
        assertEquals("QCY MeloBuds N70", QcyModels.model("5D45")?.names?.single())
    }

    @Test
    fun thePanelPresetsThatSitOnTheModelsBandsAreCurves() {
        // 2026-11-12: QCY's control panels list each preset's gains (dB per band); 108 models have presets on their own bands.
        val devices = load("devices.json").getValue("devices").jsonArray.map { it.jsonObject }
        var withCurves = 0
        for (d in devices) {
            val spec = QcyModels.of(d.getValue("vendor_id").jsonPrimitive.int)?.eq ?: continue
            val json = d["eq"]?.jsonObject?.get("preset_gains")?.jsonArray.orEmpty()
            assertEquals(json.size, spec.presetGains.size, d.getValue("name").toString())
            for ((name, gains) in spec.presetGains) {
                assertEquals(spec.bands, gains.size, name)
            }
            if (spec.presetGains.isNotEmpty()) withCurves++
        }
        assertEquals(108, withCurves)
        val era = QcyModels.ALL.first { it.eq?.presetGains?.isNotEmpty() == true }.eq!!
        assertEquals(10, era.presetGains.values.first().size)
    }

    private fun ancNumber(name: String): Int = Command.ANC_MODE.labels.entries.first { it.value == name }.key

    @Test
    fun theParametricEq() {
        val s = QcySession(QcyModels.of(23877))
        val start = s.start().mapNotNull { GattEnvelope.out(it) }
        assertTrue(start.any { it.operation == GattEnvelope.READ && it.short == QcyWire.EQ_SHORT })
        assertTrue(start.any { it.short == QcyWire.COMMAND_SHORT && hex(it.value) == "ff03fe0122" })
        assertNull(s.eq, "nothing before the earbuds answer")
        // Three bands as Quicky's notes lay item 22 out: 31 Hz +3 dB, 1 kHz -1.5 dB, 16 kHz 0 dB (built by hand, not recorded).
        s.receive(settings("ff1a2218" + "080000" + "1f002c01640000" + "e8036aff8d0001" + "803e0000460002"))
        assertEquals(QcyEq(listOf(31, 1000, 16000), listOf(3, -2, 0), custom = true, maxDb = 8, qs = listOf(1.0, 1.41, 0.7)), s.eq)
        // A curve of the user's own: QCY's custom index, a master gain that keeps the highest band from clipping, the earbuds' bands and Qs.
        val w = s.eqCustom(listOf(4, -9, 8))!!.single()
        assertEquals("ff1a2218" + "ffe0fc" + "1f009001640000" + "e803e0fc8d0001" + "803e2003460002", hex(GattEnvelope.out(w)!!.value))
        assertTrue(s.allowed(w))
        assertEquals("ff03fe0122", hex(GattEnvelope.out(s.takeReadBacks().single())!!.value))
        // The same curve with the earbuds' own bands given is the same write; a moved band changes its frequency and Q only.
        val own = listOf(io.github.omegadestroyer.pairfree.protocol.EqBandTune(31, 1.0), io.github.omegadestroyer.pairfree.protocol.EqBandTune(1000, 1.41), io.github.omegadestroyer.pairfree.protocol.EqBandTune(16000, 0.7))
        assertEquals(hex(GattEnvelope.out(w)!!.value), hex(GattEnvelope.out(s.eqCustom(listOf(4, -9, 8), own)!!.single())!!.value))
        val moved = s.eqCustom(listOf(4, -9, 8), listOf(own[0], io.github.omegadestroyer.pairfree.protocol.EqBandTune(2000, 3.0), own[2]))!!.single()
        assertEquals("ff1a2218" + "ffe0fc" + "1f009001640000" + "d007e0fc2c0101" + "803e2003460002", hex(GattEnvelope.out(moved)!!.value))
        assertNull(s.eqCustom(listOf(4, -9, 8), own.take(2)))
    }

    @Test
    fun aParametricPresetGoesOutAsQcysAppWritesIt() {
        // 2026-11-24: the N70's panel lists "Default" with bands of its own (QCY's id 1, master gain -12 dB, six bands); QCY's app writes it as the parametric EQ under that id
        // and pads the earbuds' ten slots with empty bands (frequency 0, gain 0, Q 0, type 255). Built from the panel and QCY's code, not recorded.
        val s = QcySession(QcyModels.of(23877))
        assertNull(s.eqPreset("Default"), "before the earbuds have answered for their parametric EQ")
        s.receive(settings("ff4b2249" + "080000" + (1..10).joinToString("") { le(100 * it) + le(0) + le(100) + "01" }))
        assertNull(s.eqPreset("No such preset"))
        val w = s.eqPreset("Default")!!.single()
        val bands = "c8007cfc46000284039cff460002f00ac800780002342144fd5e0102581b9cff780003983a38ff900102"
        val empty = "000000000000" + "ff"
        assertEquals("ff4b2249" + "01" + "50fb" + bands + empty.repeat(4), hex(GattEnvelope.out(w)!!.value))
        assertTrue(s.allowed(w))
        assertEquals("ff03fe0122", hex(GattEnvelope.out(s.takeReadBacks().single())!!.value))
        assertTrue(QcyModels.of(23877)!!.eq!!.paramPresets.any { it.name == "Default" && it.id == 1 && it.masterDb == -12.0 && it.bands.size == 6 })
    }

    private fun le(v: Int) = "%02x%02x".format(v and 0xFF, (v shr 8) and 0xFF)

    @Test
    fun theFitTestIsItem11() {
        // 2026-11-24, from QCY's app 4.0.7 (CompactnessActivityEarphone, setCompactnessEnable): 01 01 01 starts it, the earbuds answer item 11 with a status (2: a result), then the
        // left and the right result (3 good, 1 or 2 poor, else failed), and the app turns it off. Not recorded; 20 models' panels have "Fit detection".
        val s = QcySession(QcyModels.of(23872))
        assertEquals(20, QcyModels.ALL.count { it.fitTest })
        assertNull(QcySession(QcyModels.ALL.first { !it.fitTest }).startFitTest(), "a model without the screen")
        s.receive(settings("ff0511030000" + "00"))
        assertTrue(s.state.hasFitTest && s.state.fitSound)
        val w = s.startFitTest()!!.single()
        assertEquals("ff051103010101", hex(GattEnvelope.out(w)!!.value))
        assertTrue(s.allowed(w))
        s.receive(settings("ff051103010203"))
        assertNull(s.state.fit, "status 1 is the test running, not a result")
        s.receive(settings("ff051103020302"))
        assertEquals(FitResult(FitResult.Fit.GOOD, FitResult.Fit.NOT_FIT), s.state.fit)
        assertEquals("ff051103000000", hex(GattEnvelope.out(s.takeOutbox().single())!!.value))
        s.receive(settings("ff051103020900"))
        assertEquals(FitResult(FitResult.Fit.UNKNOWN, FitResult.Fit.UNKNOWN), s.state.fit)
        // A JieLi model sends the same item inside JieLi's custom command.
        val jl = QcyJieliSession(QcyModels.of(QcyModels.ALL.first { it.fitTest && it.protocol != QcyProtocol.QCY }.vendorId))
        assertTrue(jl.startFitTest()!!.isNotEmpty())
    }

    @Test
    fun theFitSoundIsPairFreesOwnAndShapedLikeQcys() {
        val rate = 16000
        val a = QcyFitSound.make(rate, 5)
        assertEquals(rate * 5, a.size)
        assertTrue(a.contentEquals(QcyFitSound.make(rate, 5)), "the same every time")
        val rms = kotlin.math.sqrt(a.sumOf { (it * it).toDouble() } / a.size)
        assertEquals(QcyFitSound.RMS, rms, 0.01)
        assertTrue(a.maxOf { kotlin.math.abs(it) } <= QcyFitSound.PEAK + 1e-6)
        // Power in a band by a plain DFT over one second at 1 Hz steps (the 50-Hz-and-up bands only need every tenth bin).
        val one = DoubleArray(rate) { a[it].toDouble() }
        fun power(hz: Int): Double {
            var re = 0.0
            var im = 0.0
            for (i in one.indices) {
                val w = 2 * kotlin.math.PI * hz * i / rate
                re += one[i] * kotlin.math.cos(w)
                im -= one[i] * kotlin.math.sin(w)
            }
            return re * re + im * im
        }
        val low = (10..100 step 5).sumOf { power(it) }
        val high = (4100..7900 step 100).sumOf { power(it) }
        assertTrue(low > high * 50, "mostly below 100 Hz: $low against $high")
    }

    @Test
    fun thePersonalisedListeningTest() {
        // 2026-11-24, from QCY's app 4.0.7 (CustomEQEdit2Activity, BeepTool2, getMaxGain, setSideEQData); 8 models' panels have it. Built from the code, not recorded.
        val spec = QcyModels.of(23872)!!.eq!!.personal!!
        assertEquals(8, spec.bands.size)
        assertEquals(63, spec.bands.first().hz)
        assertEquals(-65.3, spec.bands.first().db)
        assertEquals(8, QcyModels.ALL.count { it.eq?.personal != null })
        // Two bands: the tone's level and how a band settles.
        val two = QcyPersonal(listOf(QcyPersonal.Band(63, 0.7, 2, 2.0, -65.3), QcyPersonal.Band(1000, 0.7, 2, 2.0, -86.9)), 4.0, emptyList())
        val test = QcyPersonalTest(two)
        assertEquals(-55.3, test.toneDb, 1e-9, "gain 2 is 10 dB above the reference")
        test.heard()
        test.heard()
        assertEquals(0, test.gain)
        test.heard()
        assertEquals(-2, test.gain, "two steps at a time below 500 Hz once the gain is 0 or less")
        assertEquals(-70.3, test.toneDb, 1e-9)
        test.heard()
        assertEquals(-4, test.gain)
        test.heard()
        assertEquals(0, test.band, "heard once at -4: not settled")
        test.heard()
        assertEquals(1, test.band)
        assertEquals(-4, test.left[0])
        // Not heard: a step up each time, settled by two failures at 6.
        repeat(4) { test.notHeard() }
        assertEquals(6, test.gain)
        test.notHeard()
        assertEquals(1, test.band)
        test.notHeard()
        assertEquals(0, test.band)
        assertEquals(1, test.ear)
        assertEquals(6, test.left[1])
        assertFalse(test.finished)
        // The right ear in a hurry: hear it at once at the lowest gain.
        repeat(2) {
            repeat(10) { test.notHeard() }
        }
        assertTrue(test.finished)
        // The frames: item 46 then 47 under index 11, eight bands of seven bytes (hertz, gain, Q, type), and a master gain.
        val frames = QcyModels.of(23872)!!.eq!!.personal!!.let { QcyPersonalTest(it).frames() }
        assertEquals(2, frames.size)
        val left = GattEnvelope.out(frames[0])!!.value
        assertEquals(QcyItem.MULTI_EQ_LEFT, left[2].toInt() and 0xFF)
        assertEquals(3 + 8 * 7, left[3].toInt() and 0xFF)
        assertEquals(11, left[4].toInt())
        assertEquals(QcyItem.MULTI_EQ_RIGHT, GattEnvelope.out(frames[1])!!.value[2].toInt() and 0xFF)
        assertTrue(frames.all { QcySession(QcyModels.of(23872)).allowed(it) })
        assertEquals("ff03450101", hex(GattEnvelope.out(QcyPersonal.testMode(true))!!.value))
        // The master gain: one band raised 8 dB at 63 Hz peaks at 8.5 dB, over the panel's 4, so the master is -10 + (4 - 8.5).
        val master = two.maxGain(listOf(QcyParamPreset.Band(63, 8.0, 0.7, 2)))
        assertEquals(-14.5, master, 0.05)
        assertEquals(-10.0, two.maxGain(listOf(QcyParamPreset.Band(63, 0.0, 0.7, 2))), 1e-9, "flat: the last master gain")
    }

    @Test
    fun theEqCharacteristic() {
        val s = QcySession(QcyModels.of(4577))
        // A preset (type 1): its curve is QCY's server data, so it is not a known curve.
        s.receive(GattEnvelope.received(QcyWire.EQ_SHORT, "0100000000000000000000".hexBytes()))
        assertEquals(false, s.eq?.custom)
        // A custom curve: type FF, then a gain per band in dB.
        val w = s.eqCustom(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, -9))!!.single()
        val out = GattEnvelope.out(w)!!
        assertEquals(QcyWire.EQ_SHORT, out.short)
        assertEquals("ff010203040506070808f8", hex(out.value))
        assertTrue(s.allowed(w))
        assertFalse(s.allowed(GattEnvelope.write(QcyWire.EQ_SHORT, "0100000000000000000000".hexBytes())), "a preset write: PairFree has no preset curves")
        s.receive(GattEnvelope.received(QcyWire.EQ_SHORT, "ff010203040506070808f8".hexBytes()))
        assertEquals(QcyEq(listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000), listOf(1, 2, 3, 4, 5, 6, 7, 8, 8, -8), custom = true, maxDb = 8), s.eq)
        // A JieLi model takes the parametric EQ only, inside JieLi's custom command.
        val jl = QcyJieliSession(QcyModels.of(32883))
        assertNull(jl.eqCustom(List(10) { 0 }))
    }
}
