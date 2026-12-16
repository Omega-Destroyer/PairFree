package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.deadControls
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun load(name: String): JsonObject = Json.parseToJsonElement(repoFile("data/bose/$name").readText()).jsonObject

private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content

private fun status(function: Int, hex: String) = BosePacket(function, BoseOperator.STATUS, hex.hexBytes())

private fun setGet(function: Int, vararg bytes: Int) = BosePacket.setGet(function, *bytes)

/** Packets, the tables and a session, against replies bosectl read from real Bose devices. */
class BoseTest {
    private val vectors = load("test_vectors.json")

    /** A session that has read the QC Ultra Headphones (2nd Gen) as bosectl captured them. */
    private fun ultra2(): BoseSession = BoseSession().also { s ->
        for (r in vectors.getValue("qc_ultra2_headphones").jsonArray.map { it.jsonObject }) {
            val (block, function) = r.str("function").split(".").map(String::toInt)
            s.receive(status(BoseFunction.of(block, function), r.str("payload")))
        }
    }

    private fun setting(s: BoseSession, key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == key }

    @Test
    fun requestsAreBuiltAsBosectlSendsThem() {
        val built = listOf(
            BosePacket.get(BoseFunction.STATUS_BATTERY_LEVEL),
            BosePacket.start(BoseFunction.AUDIO_MODES_CURRENT_MODE, 0, 0),
            BosePacket.setGet(BoseFunction.AUDIO_MODES_SETTINGS_CONFIG, 5, 0, 0, 0, 1),
        )
        val expected = vectors.getValue("requests").jsonArray.map { it.jsonObject.str("bytes").hexBytes() }
        assertEquals(expected.size, built.size)
        built.zip(expected).forEach { (p, bytes) -> assertArrayEquals(bytes, p.bytes(), p.toString()) }
    }

    @Test
    fun theParserSplitsByLength() {
        val a = status(BoseFunction.STATUS_BATTERY_LEVEL, "50ffff00").bytes()
        val b = status(BoseFunction.SETTINGS_MULTIPOINT, "07").bytes()
        val p = BoseParser()
        assertTrue(p.feed(a.copyOfRange(0, 5)).isEmpty())
        val got = p.feed(a.copyOfRange(5, a.size) + b)
        assertEquals(listOf(BoseFunction.STATUS_BATTERY_LEVEL, BoseFunction.SETTINGS_MULTIPOINT), got.map { it.function })
        assertArrayEquals("50ffff00".hexBytes(), got[0].payload)
        assertEquals(0, p.pending)
        // An operator above 7 means the stream is out of step: what is kept is dropped.
        assertTrue(p.feed(byteArrayOf(1, 2, 0x0F, 0)).isEmpty())
        assertEquals(0, p.pending)
    }

    @Test
    fun theGeneratedTableMatchesTheData() {
        val blocks = load("commands.json").getValue("blocks").jsonArray.map { it.jsonObject }
        val names = blocks.flatMap { b ->
            b.getValue("functions").jsonArray.map { f ->
                BoseFunction.of(b.getValue("block").jsonPrimitive.int, f.jsonObject.getValue("function").jsonPrimitive.int) to f.jsonObject.str("name")
            }
        }.toMap()
        assertEquals(names, BoseFunction.NAMES)
        assertEquals(0x0105, BoseFunction.SETTINGS_CNC)
        assertEquals(0x1F03, BoseFunction.AUDIO_MODES_CURRENT_MODE)
        assertTrue(BoseFunction.of(3, 1) in BoseFunction.NEVER_SEND, "firmware update")
        assertTrue(BoseFunction.CONTROL_FACTORY_DEFAULT in BoseFunction.NEVER_SEND)
        assertFalse(BoseSession().allowed(BosePacket.start(BoseFunction.CONTROL_FACTORY_DEFAULT)))
        assertTrue(BoseSession().allowed(BosePacket.get(BoseFunction.SETTINGS_CNC)))
    }

    @Test
    fun modelsByProductIdAndDevicesByServiceOrName() {
        val devices = load("devices.json").getValue("devices").jsonArray.map { it.jsonObject }
        assertEquals(devices.map { it.str("product_id").toInt(16) }, BoseModels.ALL.map { it.productId })
        assertEquals("Bose QC Ultra 2 HP", BoseModels.of(0x4082)?.name)
        assertEquals(Form.EARBUDS, BoseModels.of(0x4062)?.form)
        assertTrue(BoseModels.isBose("Fargo", listOf("0000febe-0000-1000-8000-00805f9b34fb")), "Bose's own service, whatever the name")
        assertTrue(BoseModels.isBose("Fargo", listOf("0000FDD2-0000-1000-8000-00805F9B34FB")))
        assertTrue(BoseModels.isBose("Bose QC45", emptyList()))
        assertFalse(BoseModels.isBose("WH-1000XM4", listOf("00001101-0000-1000-8000-00805f9b34fb")))
        // Issue #324: a renamed QC 45 lists BMAP's record next to a service of its own; BMAP's record alone is a Qualcomm default.
        val qc45 = listOf("00000000-deca-fade-deca-deafdecacaff", "00001101-0000-1000-8000-00805f9b34fb", "9b26d8c0-a8ed-440b-95b0-c4714a518bcc")
        assertTrue(BoseModels.isBose("My headphones", qc45))
        assertFalse(BoseModels.isBose("My headphones", qc45.take(2)))
    }

    @Test
    fun startsWithTheReadsBosectlSends() {
        val start = BoseSession().start()
        assertEquals(BosePacket.get(BoseFunction.PRODUCT_INFO_BMAP_VERSION), start.first(), "the version first, as the QC35 and QC45 need")
        assertTrue(BosePacket.start(BoseFunction.AUDIO_MODES_GET_ALL) in start)
        assertTrue(start.all { BoseSession().allowed(it) })
        // Bose's app, run against a virtual QC Ultra 2 (data/bose/emulator_vectors.json), opened with 00.01, 00.02 and 00.03 (GET).
        val vectors = Json.parseToJsonElement(repoFile("data/bose/emulator_vectors.json").readText()).jsonObject.getValue("cases").jsonArray.map { it.jsonObject.getValue("frame").jsonPrimitive.content }
        assertEquals(vectors, start.take(3).map { p -> p.bytes().joinToString("") { "%02x".format(it) } })
    }

    @Test
    fun noModelShowsAStartModeRowAndModesWithTheirOwnLevelWriteItInTheMode() {
        // Issue #106: Bose's app has no screen for the mode at start (31.4), on any model.
        assertNull(setting(ultra2(), "bose_default_mode"))
        // A QuietComfort Headphones (4075) answers 31.2 and sends each mode's 31.6 with 47 bytes; the level is the mode's own.
        val s = BoseSession()
        s.receive(status(BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS, "407501"))
        s.receive(status(BoseFunction.AUDIO_MODES_CAPABILITIES, "0804000000"))
        s.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "02"))
        val name = "Mine".toByteArray().copyOf(32)
        val reply = byteArrayOf(2, 0, 7, 1, 1, 0) + name + byteArrayOf(0, 0, 0, 0x09, 4, 0, 2, 0, 0)
        assertEquals(47, reply.size)
        s.receive(BosePacket(BoseFunction.AUDIO_MODES_MODE_CONFIG, BoseOperator.STATUS, reply))
        assertEquals(Setting.Level("bose_anc_level", 6, 0, 10), setting(s, "bose_anc_level"))
        assertNull(setting(s, "noise_level"))
        val sent = s.change(SettingChange.Level("bose_anc_level", 9))!!.single()
        assertEquals(BoseFunction.AUDIO_MODES_MODE_CONFIG, sent.function)
        assertEquals(BoseOperator.SETGET, sent.operator)
        // [index, prompt x2, name x32, level (wire 1 = strength 9), auto, spatial, wind]: 39 bytes, no ANC byte on 47.
        assertEquals(byteArrayOf(2, 0, 7).toList() + name.toList() + byteArrayOf(1, 0, 2, 0).toList(), sent.payload.toList())
        assertEquals(Setting.Level("bose_anc_level", 9, 0, 10), setting(s, "bose_anc_level"))
    }

    @Test
    fun qcHeadphonesShowTheLevelOnlyWhereTheModeAllowsItAndWindBlockIsOff() {
        // The four modes of the report in issue #106 (data/bose/reports/4075_1.0.6_after_mode_button.txt), names zeroed: Quiet and Aware have flag 00,
        // the third mode flag 09 with wind block on (last byte 01), the fourth flag 09 without.
        fun config(index: Int, prompt: Int, flags: Int, level: Int, wind: Int) =
            byteArrayOf(index.toByte(), 0, prompt.toByte(), 0, 0, 1) + ByteArray(32) + byteArrayOf(0, 0, 0, flags.toByte(), level.toByte(), 0, 0, 0, wind.toByte())
        val s = BoseSession()
        s.receive(status(BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS, "407501"))
        s.receive(status(BoseFunction.AUDIO_MODES_CAPABILITIES, "0804000000"))
        s.receive(status(BoseFunction.SETTINGS_CNC, "0b0a03"))
        val modes = listOf(config(0, 1, 0x00, 0, 0), config(1, 2, 0x00, 10, 0), config(2, 8, 0x09, 0, 1), config(3, 14, 0x09, 10, 0))
        for (m in modes) s.receive(BosePacket(BoseFunction.AUDIO_MODES_MODE_CONFIG, BoseOperator.STATUS, m))
        val shows = (0..3).map { mode ->
            s.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "0$mode"))
            setting(s, "bose_anc_level") != null
        }
        assertEquals(listOf(false, false, false, true), shows)
        assertNull(setting(s, "noise_level"), "the 1.5 slider is not the level of a device whose modes hold it")
        // The wind block switch is the mode's own where its flag bit 3 is set (09): off in mode 3, on in mode 2, absent in Quiet and Aware (flag 00).
        assertEquals(Setting.Toggle("bose_wind_block", false), setting(s, "bose_wind_block"))
        val sent = s.change(SettingChange.Toggle("bose_wind_block", true))!!.single()
        assertEquals(BoseFunction.AUDIO_MODES_MODE_CONFIG, sent.function)
        assertEquals(BoseOperator.SETGET, sent.operator)
        // [index, prompt x2, name x32, level (wire 10), auto, spatial, wind]: the same mode with only the wind byte changed.
        assertEquals(byteArrayOf(3, 0, 14).toList() + ByteArray(32).toList() + byteArrayOf(10, 0, 0, 1).toList(), sent.payload.toList())
        assertNull(setting(s, "bose_anc_level"), "a mode with wind block on has no level")
        s.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "02"))
        assertEquals(Setting.Toggle("bose_wind_block", true), setting(s, "bose_wind_block"))
        s.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "00"))
        assertNull(setting(s, "bose_wind_block"))
    }

    @Test
    fun theModePollReadsTheCurrentModeOnceKnown() {
        val s = BoseSession()
        assertEquals(listOf(BoseFunction.STATUS_BATTERY_LEVEL), s.batteryRequests().map { it.function })
        s.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "02"))
        assertEquals(listOf(BoseFunction.STATUS_BATTERY_LEVEL, BoseFunction.AUDIO_MODES_CURRENT_MODE), s.batteryRequests().map { it.function })
        assertTrue(s.batteryRequests().all { s.allowed(it) && it.operator == BoseOperator.GET })
    }

    @Test
    fun theHeadphonesAreAskedToPushChangesAsBosesAppAsksAndThePushedModeShowsAtOnce() {
        // Issue #106. Bose's app (BluetoothCapableConnectionService) answers the block list by enabling notifications for the blocks it wants among those listed: 9.2 SETGET, 01, the bit set.
        val s = BoseSession()
        // blocks 0 ProductInfo, 1 Settings, 2 Status, 4 DeviceManagement, 5 AudioManagement, 7 Control, 9 Notification, 31 AudioModes (Control is not asked for)
        s.receive(status(BoseFunction.PRODUCT_INFO_ALL_FBLOCKS, "800002b7"))
        val ask = s.takeOutbox().single()
        assertEquals(BoseFunction.NOTIFICATION_BY_FBLOCK, ask.function)
        assertEquals(BoseOperator.SETGET, ask.operator)
        assertEquals("0180000237", ask.payload.joinToString("") { "%02x".format(it) })
        assertTrue(s.allowed(ask))
        // asked once per channel
        s.receive(status(BoseFunction.PRODUCT_INFO_ALL_FBLOCKS, "800002b7"))
        assertTrue(s.takeOutbox().isEmpty())
        // fewer blocks, fewer bytes (the highest block 9 needs two)
        val small = BoseSession()
        small.receive(status(BoseFunction.PRODUCT_INFO_ALL_FBLOCKS, "0207"))
        assertEquals("010207", small.takeOutbox().single().payload.joinToString("") { "%02x".format(it) })
        // a device without the Notification block is not asked
        val none = BoseSession()
        none.receive(status(BoseFunction.PRODUCT_INFO_ALL_FBLOCKS, "0007"))
        assertTrue(none.takeOutbox().isEmpty())
        // the pushed 31.3 (unasked, a STATUS) moves the mode row to the new mode at once: the QuietComfort Headphones' four modes of issue #106
        fun config(index: Int, prompt: Int, flags: Int, level: Int, wind: Int) =
            byteArrayOf(index.toByte(), 0, prompt.toByte(), 0, 0, 1) + "Mode $index".encodeToByteArray().copyOf(32) + byteArrayOf(0, 0, 0, flags.toByte(), level.toByte(), 0, 0, 0, wind.toByte())
        val q = BoseSession()
        q.receive(status(BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS, "407501"))
        q.receive(status(BoseFunction.AUDIO_MODES_CAPABILITIES, "0804000000"))
        for (m in listOf(config(0, 1, 0x00, 0, 0), config(1, 2, 0x00, 10, 0), config(2, 8, 0x09, 0, 1), config(3, 14, 0x09, 10, 0))) q.receive(BosePacket(BoseFunction.AUDIO_MODES_MODE_CONFIG, BoseOperator.STATUS, m))
        q.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "03"))
        val three = setting(q, "audio_mode") as Setting.Choice
        q.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "00"))
        val zero = setting(q, "audio_mode") as Setting.Choice
        assertTrue(three.value != null && zero.value != null && three.value != zero.value, "$three then $zero")
        assertEquals(three.options, zero.options)
    }

    @Test
    fun readsTheUltra2AsCaptured() {
        val s = ultra2()
        assertEquals(0x4082, s.productId)
        assertEquals("Bose QC Ultra 2 HP", s.model?.name)
        assertEquals("Bose QC Ultra 2 HP", s.state.firmware?.code)
        assertEquals("8.2.20+g34cf029", s.state.firmware?.version)
        assertEquals(80, s.state.batteryLeft, "one battery, component 0")
        assertNull(s.state.batteryRight)
        // Voice prompts 41: off, default, and not switchable (bit 7), as Bose's app reads it.
        assertNull(setting(s, "voice_prompts"))
        assertEquals(Setting.Level("bose_anc_level", 10, 0, 10), setting(s, "bose_anc_level"))
        assertEquals(listOf(0, -2, -6), listOf("eq_bass", "eq_mid", "eq_treble").map { (setting(s, it) as Setting.Level).value })
        assertEquals(-10, (setting(s, "eq_bass") as Setting.Level).min)
        // Multipoint 07: on, supported, can be turned off (Bose's bits; bosectl reads bit 1).
        assertEquals(Setting.Toggle("multipoint", on = true, enabled = true), setting(s, "multipoint"))
        assertEquals("medium", (setting(s, "sidetone_level") as Setting.Choice).value)
        assertEquals(listOf("off", "low", "medium", "high"), (setting(s, "sidetone_level") as Setting.Choice).options)
        assertEquals(true, (setting(s, "pause_taken_off") as Setting.Toggle).on)
        assertEquals(true, (setting(s, "auto_answer") as Setting.Toggle).on)
        assertTrue(s.replies.keys.none { it.startsWith("31.6") })
    }

    @Test
    fun ultra2LiveAudioChangesPreserveTheOtherSettings() {
        val s = ultra2()
        val function = BoseFunction.AUDIO_MODES_SETTINGS_CONFIG
        s.receive(status(function, "0000020001"))
        assertEquals(Setting.Toggle("bose_anc", true), setting(s, "bose_anc"))
        assertEquals(Setting.Toggle("bose_wind_block", false), setting(s, "bose_wind_block"))
        assertEquals(listOf(setGet(function, 0, 0, 2, 1, 1)), s.change(SettingChange.Toggle("bose_wind_block", true)))
        assertEquals(listOf(setGet(function, 0, 0, 2, 1, 0)), s.change(SettingChange.Toggle("bose_anc", false)))
        assertEquals(listOf(setGet(function, 0, 0, 1, 1, 0)), s.change(SettingChange.Choice("spatial_audio_mode", "room")))

        val otherModel = BoseSession()
        otherModel.receive(status(function, "0000020001"))
        assertNull(setting(otherModel, "bose_anc"))
        assertNull(setting(otherModel, "bose_wind_block"))
    }

    @Test
    fun theOtherSwitchesOfBosesAppAreRowsOnceTheirReadAnswers() {
        val s = BoseSession()
        assertNull(setting(s, "bose_conversation_mode"))
        s.receive(status(BoseFunction.SETTINGS_CONVERSATION_MODE, "01"))
        s.receive(status(BoseFunction.SETTINGS_FLIP_TO_OFF, "00"))
        s.receive(status(BoseFunction.SETTINGS_ALERTS, "02"))
        assertEquals(Setting.Toggle("bose_conversation_mode", true), setting(s, "bose_conversation_mode"))
        assertEquals(Setting.Toggle("bose_flip_to_off", false), setting(s, "bose_flip_to_off"))
        assertEquals(Setting.Toggle("bose_alert_ringtone", false), setting(s, "bose_alert_ringtone"))
        assertEquals(Setting.Toggle("bose_alert_haptics", true), setting(s, "bose_alert_haptics"))
        assertNull(setting(s, "bose_head_gesture"), "not read, so not offered")
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_FLIP_TO_OFF, 1)), s.change(SettingChange.Toggle("bose_flip_to_off", true)))
        // The two alert bits go in one byte, the other kept.
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_ALERTS, 3)), s.change(SettingChange.Toggle("bose_alert_ringtone", true)))
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_ALERTS, 1)), s.change(SettingChange.Toggle("bose_alert_haptics", false)))
        assertTrue(BosePacket.get(BoseFunction.SETTINGS_CONVERSATION_MODE) in BoseSession().start())
    }

    @Test
    fun onHeadDetectionLeAudioVolumeControlAndTheTeamsButton() {
        val s = BoseSession()
        // On-head detection (Bose's SettingsOnHeadDetectionResponse): enabled and the three automatic actions exist, then which are on.
        s.receive(status(BoseFunction.SETTINGS_ON_HEAD_DETECTION, "0f05"))
        assertEquals(Setting.Toggle("bose_on_head", true), setting(s, "bose_on_head"))
        assertEquals(Setting.Toggle("bose_on_head_play", true), setting(s, "bose_on_head_play"))
        assertEquals(Setting.Toggle("bose_on_head_answer", false), setting(s, "bose_on_head_answer"))
        assertEquals(Setting.Toggle("bose_on_head_transparency", true), setting(s, "bose_on_head_transparency"))
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_ON_HEAD_DETECTION, 1, 7)), s.change(SettingChange.Toggle("bose_on_head_answer", true)))
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_ON_HEAD_DETECTION, 0, 7)), s.change(SettingChange.Toggle("bose_on_head", false)))
        s.receive(status(BoseFunction.SETTINGS_LE_AUDIO_CONTROL, "01"))
        assertEquals(Setting.Toggle("bose_le_audio", true), setting(s, "bose_le_audio"))
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_LE_AUDIO_CONTROL, 0)), s.change(SettingChange.Toggle("bose_le_audio", false)))
        // Volume control: touch now, buttons and touch exist.
        s.receive(status(BoseFunction.SETTINGS_VOLUME_CONTROL, "0203"))
        val v = setting(s, "bose_volume_control") as Setting.Choice
        assertEquals("bose_volume_touch", v.value)
        assertEquals(listOf("bose_volume_off", "bose_volume_buttons", "bose_volume_touch", "bose_volume_motion"), v.options)
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_VOLUME_CONTROL, 1)), s.change(SettingChange.Choice("bose_volume_control", "bose_volume_buttons")))
        s.receive(status(BoseFunction.SETTINGS_TEAMS_BUTTON_MODE, "01"))
        assertEquals("bose_teams_dedicated", (setting(s, "bose_teams_button") as Setting.Choice).value)
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_TEAMS_BUTTON_MODE, 0)), s.change(SettingChange.Choice("bose_teams_button", "bose_teams_combination")))
    }

    @Test
    fun ultra2TouchControlsShowTheEnabledStateIndependentlyOfShortcut() {
        val function = BoseFunction.SETTINGS_DISABLE_CAPTOUCH
        val s = ultra2()
        assertNull(setting(s, "bose_touch_controls"))
        val shortcut = setting(s, "bose_button_128") as Setting.Choice
        assertEquals("disabled", shortcut.value)

        s.receive(status(function, "00"))
        val off = Setting.Toggle("bose_touch_controls", false)
        assertEquals(listOf(off, shortcut), s.groups.single { it.tab == SettingTab.CONTROLS && it.key == "touch" }.settings)
        assertTrue(s.groups.none { group -> group.tab == SettingTab.DEVICE && group.settings.any { it.key == off.key } })
        assertNull(setting(s, "bose_disable_touch"))
        assertEquals(listOf(setGet(function, 1)), s.change(SettingChange.Toggle("bose_touch_controls", true)))
        s.receive(status(function, "01"))
        assertEquals(Setting.Toggle("bose_touch_controls", true), setting(s, "bose_touch_controls"))
        assertEquals(shortcut, setting(s, "bose_button_128"))
        assertEquals(listOf(setGet(function, 0)), s.change(SettingChange.Toggle("bose_touch_controls", false)))

        val other = BoseSession()
        other.receive(status(BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS, "406201"))
        other.receive(status(function, "01"))
        assertNull(setting(other, "bose_touch_controls"))
        assertEquals(Setting.Toggle("bose_disable_touch", true), setting(other, "bose_disable_touch"))
        assertEquals(SettingTab.DEVICE, other.groups.single { group -> group.settings.any { it.key == "bose_disable_touch" } }.tab)
        assertEquals(listOf(setGet(function, 0)), other.change(SettingChange.Toggle("bose_disable_touch", false)))
    }

    @Test
    fun theHeadphoneVolumeAndTheFindChirp() {
        val s = BoseSession()
        assertNull(setting(s, "bose_volume"))
        // Bose's AudioManagementVolumeResponse: the highest level, then the current one.
        s.receive(status(BoseFunction.AUDIO_MANAGEMENT_VOLUME, "1008"))
        assertEquals(Setting.Level("bose_volume", 8, 0, 16), setting(s, "bose_volume"))
        assertEquals(listOf(setGet(BoseFunction.AUDIO_MANAGEMENT_VOLUME, 12)), s.change(SettingChange.Level("bose_volume", 12)))
        // The chirp: bit 0 of the status is whether it sounds; the action begins it or ends it.
        s.receive(status(BoseFunction.CONTROL_CHIRP, "00"))
        assertEquals(Setting.Action("find", false), setting(s, "find"))
        assertEquals(listOf(BosePacket.start(BoseFunction.CONTROL_CHIRP, 1)), s.change(SettingChange.Press("find")))
        assertEquals(listOf(BosePacket.start(BoseFunction.CONTROL_CHIRP, 0)), s.change(SettingChange.Press("find")))
    }

    @Test
    fun theStartModeTheRememberedModeAndTheAudioDelay() {
        val s = BoseSession()
        s.receive(status(BoseFunction.AUDIO_MODES_DEFAULT_MODE, "00"))
        s.receive(status(BoseFunction.AUDIO_MODES_PERSISTENCE, "01"))
        assertEquals(Setting.Toggle("bose_modes_persist", true), setting(s, "bose_modes_persist"))
        assertEquals(listOf(setGet(BoseFunction.AUDIO_MODES_PERSISTENCE, 0)), s.change(SettingChange.Toggle("bose_modes_persist", false)))
        // The delay: the current, the lowest and the highest, two bytes each, high byte first.
        s.receive(status(BoseFunction.AUDIO_MANAGEMENT_LATENCY, "0064" + "0032" + "00c8"))
        assertEquals(Setting.Level("bose_latency", 100, 50, 200), setting(s, "bose_latency"))
        assertEquals(listOf(setGet(BoseFunction.AUDIO_MANAGEMENT_LATENCY, 0, 150)), s.change(SettingChange.Level("bose_latency", 150)))
    }

    @Test
    fun theFitTestIsBosesFitQualityOnTheEarbudsThatHaveIt() {
        val s = BoseSession()
        assertNull(s.startFitTest(), "the model is not known yet")
        s.receive(status(BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS, "407200"))
        assertTrue(s.state.hasFitTest, "the QC Ultra Earbuds")
        val frames = s.startFitTest()!!
        assertEquals(listOf(BosePacket.start(BoseFunction.CONTROL_FIT_QUALITY).bytes().toList()), frames.map { it.toList() })
        assertTrue(s.allowed(BosePacket.start(BoseFunction.CONTROL_FIT_QUALITY)))
        // Left: personalisation complete at the customisable level is a good fit; right: complete at another level is not.
        s.receive(status(BoseFunction.CONTROL_FIT_QUALITY, "01000002"))
        s.receive(status(BoseFunction.CONTROL_FIT_QUALITY, "02000001"))
        assertEquals(io.github.omegadestroyer.pairfree.protocol.FitResult(io.github.omegadestroyer.pairfree.protocol.FitResult.Fit.GOOD, io.github.omegadestroyer.pairfree.protocol.FitResult.Fit.NOT_FIT), s.state.fit)
        // An error (not worn) is no result.
        s.receive(status(BoseFunction.CONTROL_FIT_QUALITY, "02010002"))
        assertEquals(io.github.omegadestroyer.pairfree.protocol.FitResult.Fit.UNKNOWN, s.state.fit!!.right)
        val headphones = BoseSession()
        headphones.receive(status(BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS, "400C00"))
        assertNull(headphones.startFitTest())
    }

    @Test
    fun earbudsReportEachSide() {
        val s = BoseSession()
        s.receive(status(BoseFunction.STATUS_BATTERY_LEVEL, vectors.str("qc_ultra2_earbuds_battery")))
        assertEquals(60, s.state.batteryRight)
        assertEquals(60, s.state.batteryLeft)
        assertEquals(80, s.state.batteryCase)
    }

    @Test
    fun writesAreSetGets() {
        val s = ultra2()
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_RANGE_CONTROL, 0xFE, 1)), s.change(SettingChange.Level("eq_mid", -2)))
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_RANGE_CONTROL, 4, 0)), s.change(SettingChange.Level("eq_bass", 4)))
        assertEquals(4, (setting(s, "eq_bass") as Setting.Level).value)
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_MULTIPOINT, 0)), s.change(SettingChange.Toggle("multipoint", false)))
        assertEquals(false, (setting(s, "multipoint") as Setting.Toggle).on)
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_AUTO_PLAY_PAUSE, 0)), s.change(SettingChange.Toggle("pause_taken_off", false)))
        // Sidetone: kept (bit 0 of the reply), then the level; low is 3.
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_SIDETONE, 1, 3)), s.change(SettingChange.Choice("sidetone_level", "low")))
        // Without AudioModes' settings, the level goes through Settings' CNC: the step and whether it is on.
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_CNC, 3, 1)), s.change(SettingChange.Level("bose_anc_level", 7)))
        // With them (31.10), there, the rest as the device reported.
        s.receive(status(BoseFunction.AUDIO_MODES_SETTINGS_CONFIG, "0000000001"))
        assertEquals(listOf(setGet(BoseFunction.AUDIO_MODES_SETTINGS_CONFIG, 7, 0, 0, 0, 1)), s.change(SettingChange.Level("bose_anc_level", 3)))
    }

    @Test
    fun ultra2ShowsCancellationStrengthAndWritesTheOppositeWireStep() {
        val s = ultra2()
        val config = BoseFunction.AUDIO_MODES_SETTINGS_CONFIG
        s.receive(status(config, "0a00020101"))
        assertEquals(Setting.Level("bose_anc_level", 0, 0, 10), setting(s, "bose_anc_level"))
        assertEquals(listOf(setGet(config, 0, 0, 2, 1, 1)), s.change(SettingChange.Level("bose_anc_level", 10)))
        s.receive(status(config, "0000020101"))
        assertEquals(Setting.Level("bose_anc_level", 10, 0, 10), setting(s, "bose_anc_level"))
        assertEquals(listOf(setGet(config, 10, 0, 2, 1, 1)), s.change(SettingChange.Level("bose_anc_level", 0)))

        val other = BoseSession()
        other.receive(status(BoseFunction.SETTINGS_CNC, "0b0703"))
        assertEquals(Setting.Level("noise_level", 7, 0, 10), setting(other, "noise_level"))
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_CNC, 3, 1)), other.change(SettingChange.Level("noise_level", 3)))
    }

    @Test
    fun theButtonAsBosesAppReadsItsMasks() {
        // bosectl's QC Ultra 2: the shortcut (80), long press (09), disabled (0E), then the mask 00 09 40 02. Read as
        // Bose's app reads it (bit 0 in the last byte): voice assistant, disabled, Spotify Tap and immersive audio;
        // the device's own action is among them, which bosectl's reading (switch device, track back, 22, 25) misses.
        val s = ultra2()
        assertEquals(
            Setting.Choice("bose_button_128", "disabled", listOf("voice_assistant", "disabled", "spatial_audio")),
            setting(s, "bose_button_128"),
            "Spotify Tap needs Spotify set up, so it is not offered",
        )
        assertEquals(SettingTab.CONTROLS, s.groups.single { g -> g.settings.any { it.key == "bose_button_128" } }.tab)
        // bosectl's notes: SETGET with the button, its gesture and the action.
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_BUTTONS, 0x80, 0x09, 1)), s.change(SettingChange.Choice("bose_button_128", "voice_assistant")))
        assertEquals("voice_assistant", (setting(s, "bose_button_128") as Setting.Choice).value)
        // An action the device cannot take now (the second mask) is not offered.
        s.receive(status(BoseFunction.SETTINGS_BUTTONS, "80090e0009400200000002"))
        assertEquals(listOf("disabled", "spatial_audio"), (setting(s, "bose_button_128") as Setting.Choice).options)
    }

    @Test
    fun standbyTimerAndSpatialAudio() {
        val s = BoseSession()
        assertTrue(BosePacket.get(BoseFunction.SETTINGS_STANDBY_TIMER) in s.start())
        assertTrue(BosePacket.get(BoseFunction.AUDIO_MANAGEMENT_SPATIAL_AUDIO_MODE) in s.start())
        // Minutes, as based-connect writes them to the QC35 (0 is never).
        s.receive(status(BoseFunction.SETTINGS_STANDBY_TIMER, "14"))
        assertEquals(Setting.Choice("auto_off", "20", listOf("5", "20", "40", "60", "180", "never")), setting(s, "auto_off"))
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_STANDBY_TIMER, 0)), s.change(SettingChange.Choice("auto_off", "never")))
        assertEquals("never", (setting(s, "auto_off") as Setting.Choice).value)
        // Bose's app reads three bytes as the first and the third: 24 hours here, kept as a choice.
        s.receive(status(BoseFunction.SETTINGS_STANDBY_TIMER, "a00005"))
        assertEquals("1440", (setting(s, "auto_off") as Setting.Choice).value)
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_STANDBY_TIMER, 0xA0, 0x05)), s.change(SettingChange.Choice("auto_off", "1440")))

        // Spatial audio (5.15): 0 off, 1 fixed to the room, 2 to the head.
        s.receive(status(BoseFunction.AUDIO_MANAGEMENT_SPATIAL_AUDIO_MODE, "01"))
        assertEquals(Setting.Choice("spatial_audio_mode", "room", listOf("off", "room", "head")), setting(s, "spatial_audio_mode"))
        assertEquals(listOf(setGet(BoseFunction.AUDIO_MANAGEMENT_SPATIAL_AUDIO_MODE, 2)), s.change(SettingChange.Choice("spatial_audio_mode", "head")))
    }

    @Test
    fun aRefusedWriteIsReadAgain() {
        val s = ultra2()
        s.change(SettingChange.Toggle("multipoint", false))
        // Error 5: the operator needs Bose's sign-in on this model.
        s.receive(BosePacket(BoseFunction.SETTINGS_MULTIPOINT, BoseOperator.ERROR, byteArrayOf(5)))
        assertEquals(listOf(BosePacket.get(BoseFunction.SETTINGS_MULTIPOINT)), s.takeOutbox())
        s.receive(status(BoseFunction.SETTINGS_MULTIPOINT, "07"))
        assertEquals(true, (setting(s, "multipoint") as Setting.Toggle).on)
        // An error to a read only means the device does not have it: nothing to read again.
        s.receive(BosePacket(BoseFunction.STATUS_IN_EAR, BoseOperator.ERROR, byteArrayOf(4)))
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun modesFromTheirConfigurations() {
        val s = ultra2()
        fun config(index: Int, prompt: Int, userSlot: Boolean, configured: Boolean, name: String): BosePacket {
            val p = ByteArray(48)
            p[0] = index.toByte()
            p[2] = prompt.toByte()
            p[3] = (if (userSlot) 1 else 0).toByte()
            p[4] = (if (configured) 1 else 0).toByte()
            name.encodeToByteArray().copyInto(p, 6)
            return BosePacket(BoseFunction.AUDIO_MODES_MODE_CONFIG, BoseOperator.STATUS, p)
        }
        s.receive(config(0, 1, false, false, "Quiet"))
        s.receive(config(1, 2, false, false, "Aware"))
        s.receive(config(4, 10, true, true, "Home"))
        s.receive(config(5, 0, true, false, "None"))
        s.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "01"))
        val mode = setting(s, "audio_mode") as Setting.Choice
        assertEquals(listOf("Quiet", "Aware", "Home"), mode.options, "an empty user slot is left out")
        assertEquals("Aware", mode.value)
        assertEquals(listOf(BosePacket.start(BoseFunction.AUDIO_MODES_CURRENT_MODE, 4, 1)), s.change(SettingChange.Choice("audio_mode", "Home")))
        assertEquals("Home", (setting(s, "audio_mode") as Setting.Choice).value)
        // The device answers the switch with the mode it took.
        s.receive(BosePacket(BoseFunction.AUDIO_MODES_CURRENT_MODE, BoseOperator.RESULT, byteArrayOf(0)))
        assertEquals("Quiet", (setting(s, "audio_mode") as Setting.Choice).value)
    }

    @Test
    fun theQc35sNoiseCancellingIsAChoice() {
        val s = BoseSession()
        s.receive(status(BoseFunction.SETTINGS_ANR, "0100"))
        assertEquals(Setting.Choice("anr", "high", listOf("off", "low", "high", "wind")), setting(s, "anr"))
        assertEquals(listOf(setGet(BoseFunction.SETTINGS_ANR, 2)), s.change(SettingChange.Choice("anr", "wind")))
    }

    @Test
    fun anEqBandWithItsRangeTheWrongWayRoundDoesNotBreakTheRows() {
        val s = BoseSession()
        // Bass with minimum 10 and maximum -10, then mid as Bose's devices send it.
        s.receive(status(BoseFunction.SETTINGS_RANGE_CONTROL, "0af60000" + "f60a0201"))
        assertNull(setting(s, "eq_bass"))
        assertEquals(Setting.Level("eq_mid", 2, -10, 10), setting(s, "eq_mid"))
    }

    @Test
    fun theQuietComfortEarbudsListOnlyBmapsOwnService() {
        // the services of the connection report in issue #69: no standard serial port, Bose's BMAP service instead
        val earbuds = listOf("00000000-deca-fade-deca-deafdecacaff", "0000110b-0000-1000-8000-00805f9b34fb", "2d064aa9-32b5-4970-865c-643742bd2862")
        assertEquals("00000000-deca-fade-deca-deafdecacaff", BoseService.forServices(earbuds))
        // a device with the standard port keeps it, even when it lists BMAP too, and so does one that lists neither
        assertEquals(null, BoseService.forServices(earbuds + "00001101-0000-1000-8000-00805F9B34FB"))
        assertEquals(null, BoseService.forServices(emptyList()))
    }

    @Test
    fun theLeBoseRomEarbudsOfIssue400AreBosesAndOpenBmap() {
        // issue #400: services of the report (BMAP and two of the earbuds' own; none of FEBE, FDD2, Bragi, no serial port)
        val uuids = listOf("00000000-deca-fade-deca-deafdecacaff", "0000eb03-d102-11e1-9b23-00025b00a5a5", "85dbf2f9-73e3-43f5-a129-971b91c72f1e")
        assertEquals(io.github.omegadestroyer.pairfree.protocol.Maker.BOSE, io.github.omegadestroyer.pairfree.protocol.Identify.maker("LE-BoseRom", uuids))
        assertEquals(io.github.omegadestroyer.pairfree.protocol.Maker.BOSE, io.github.omegadestroyer.pairfree.protocol.Identify.maker("LE-BoseRom", emptyList()))
        // with no standard serial port the channel opens on BMAP's service, as for the earbuds of issue #69
        assertEquals("00000000-deca-fade-deca-deafdecacaff", BoseService.forServices(uuids))
    }

    @Test
    fun theListOfPairedDevicesIsReadNamedAndManaged() {
        // Issue #71, as Bose's app reads it: a byte with a bit per connected entry, then six bytes per device.
        val s = BoseSession()
        val phone = "001122334455"
        val laptop = "66778899aabb"
        s.receive(status(BoseFunction.DEVICE_MANAGEMENT_LIST_DEVICES, "01$phone$laptop"))
        // each device whose name is not known is asked for
        assertEquals(
            listOf(BosePacket(BoseFunction.DEVICE_MANAGEMENT_INFO, BoseOperator.GET, phone.hexBytes()), BosePacket(BoseFunction.DEVICE_MANAGEMENT_INFO, BoseOperator.GET, laptop.hexBytes())),
            s.takeOutbox(),
        )
        // flags: bit 0 connected, bit 1 this phone; two bytes, then the name (not a Bose product)
        s.receive(status(BoseFunction.DEVICE_MANAGEMENT_INFO, phone + "03" + "0000" + "50686f6e65"))
        s.receive(status(BoseFunction.DEVICE_MANAGEMENT_INFO, laptop + "00" + "0000" + "4c6170746f70"))
        // the phone's own entry is never offered, the laptop can be connected and forgotten but not disconnected (it is not connected)
        assertNull(setting(s, BoseSession.KEY_PEER_DISCONNECT))
        assertEquals(Setting.Choice(BoseSession.KEY_PEER_CONNECT, null, listOf("Laptop")), setting(s, BoseSession.KEY_PEER_CONNECT))
        assertEquals(Setting.Choice(BoseSession.KEY_PEER_DELETE, null, listOf("Laptop")), setting(s, BoseSession.KEY_PEER_DELETE))
        // connect is 0 and the address, as Bose's DeviceManagementConnectStartPacket
        assertEquals(
            listOf(BosePacket(BoseFunction.DEVICE_MANAGEMENT_CONNECT, BoseOperator.START, ("00" + laptop).hexBytes())),
            s.change(SettingChange.Choice(BoseSession.KEY_PEER_CONNECT, "Laptop")),
        )
        // a finished connection reads the list again
        s.receive(BosePacket(BoseFunction.DEVICE_MANAGEMENT_CONNECT, BoseOperator.RESULT, laptop.hexBytes()))
        assertEquals(listOf(BosePacket.get(BoseFunction.DEVICE_MANAGEMENT_LIST_DEVICES)), s.takeOutbox())
        s.receive(status(BoseFunction.DEVICE_MANAGEMENT_LIST_DEVICES, "03$phone$laptop"))
        assertEquals(Setting.Choice(BoseSession.KEY_PEER_DISCONNECT, null, listOf("Laptop")), setting(s, BoseSession.KEY_PEER_DISCONNECT))
        assertEquals(
            listOf(BosePacket(BoseFunction.DEVICE_MANAGEMENT_DISCONNECT, BoseOperator.START, laptop.hexBytes())),
            s.change(SettingChange.Choice(BoseSession.KEY_PEER_DISCONNECT, "Laptop")),
        )
        // the phone's own entry cannot be reached by a change
        assertNull(s.change(SettingChange.Choice(BoseSession.KEY_PEER_DELETE, "Phone")))
    }

    /** Every control shown from this brand's test states writes something (ShownControls.kt). */
    @Test
    fun everyShownControlWrites() {
        assertEquals(emptyList<String>(), deadControls("QC Ultra 2", ::ultra2, { it.state }, { it.groups }, { _, _, _ -> null }, { s, c -> s.change(c) }))
    }
}
