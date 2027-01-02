package io.github.omegadestroyer.pairfree.protocol.sony

import io.github.omegadestroyer.pairfree.protocol.deadControls
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.PowerActions
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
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

private fun load(name: String): JsonObject = Json.parseToJsonElement(repoFile("data/sony/$name").readText()).jsonObject

private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content

private fun hex(s: String) = s.replace(" ", "").hexBytes()

private fun message(vararg bytes: Int, table: Int = 1, seq: Int = 0) =
    SonyMessage(if (table == 2) SonyWire.TABLE2 else SonyWire.TABLE1, seq, ByteArray(bytes.size) { bytes[it].toByte() })

private fun out(vararg bytes: Int, table: Int = 1) = SonyOut(table, ByteArray(bytes.size) { bytes[it].toByte() })

/** The frame, the tables and the model table, against Sony's app's constants and Gadgetbridge's notes. */
class SonyProtocolTest {
    private val vectors = load("test_vectors.json")

    @Test
    fun acknowledgementsAreSonysOwn() {
        for (case in vectors.getValue("acks").jsonArray.map { it.jsonObject }) {
            assertArrayEquals(hex(case.str("frame")), SonyFrame.ack(case.getValue("received_seq").jsonPrimitive.int))
        }
    }

    @Test
    fun framesEscapeAndRoundTrip() {
        val payload = byteArrayOf(0x3C, 0x3D, 0x3E, 0x01, 0x10)
        val frame = SonyFrame.build(SonyWire.TABLE1, 1, payload)
        assertEquals(0x3E, frame.first().toInt())
        assertEquals(0x3C, frame.last().toInt())
        // Inside, none of the three special bytes appears unescaped.
        val inside = frame.copyOfRange(1, frame.size - 1).toList()
        assertTrue(inside.none { it == 0x3C.toByte() || it == 0x3E.toByte() })
        assertTrue(inside.windowed(2).any { it == listOf(0x3D.toByte(), 0x2C.toByte()) })
        val parsed = SonyParser().feed(frame).single()
        assertEquals(SonyWire.TABLE1, parsed.dataType)
        assertEquals(1, parsed.seq)
        assertArrayEquals(payload, parsed.payload)
    }

    @Test
    fun theParserWaitsForWholeFramesAndDropsBadOnes() {
        val a = SonyFrame.build(SonyWire.TABLE1, 0, byteArrayOf(0x01, 0x00, 0x40, 0x10))
        val b = SonyFrame.build(SonyWire.TABLE2, 1, byteArrayOf(0x47, 0x01, 0x01, 0x01))
        val bad = a.copyOf().also { it[it.size - 2] = (it[it.size - 2] + 1).toByte() }
        val p = SonyParser()
        assertTrue(p.feed(a.copyOfRange(0, 5)).isEmpty())
        assertEquals(1, p.feed(a.copyOfRange(5, a.size) + bad + b.copyOfRange(0, 3)).size, "the bad checksum is dropped")
        assertEquals(listOf(SonyWire.TABLE2), p.feed(b.copyOfRange(3, b.size)).map { it.dataType })
        assertEquals(0, p.pending)
    }

    @Test
    fun theLinkAlternatesSequenceNumbers() {
        val link = SonyLink()
        assertEquals(0, SonyParser().feed(link.frame(out(0x00, 0x00))).single().seq)
        assertFalse(link.acked(SonyMessage(SonyWire.ACK, 0, ByteArray(0))), "an ACK with the same number is stale")
        assertTrue(link.acked(SonyMessage(SonyWire.ACK, 1, ByteArray(0))))
        assertEquals(1, SonyParser().feed(link.frame(out(0x04, 0x01))).single().seq)
        val (ack, fresh) = link.received(message(0x01, 0x00, 0x40, 0x10, seq = 0))
        assertArrayEquals(SonyFrame.ack(0), ack)
        assertTrue(fresh)
        assertFalse(link.received(message(0x01, 0x00, 0x40, 0x10, seq = 0)).second, "a resend is not handled twice")
    }

    @Test
    fun theFirstReplySaysTheTableSet() {
        for (case in vectors.getValue("first_replies").jsonArray.map { it.jsonObject }) {
            // Start from the other set: the reply's length decides.
            val expected = case.getValue("table_set").jsonPrimitive.int
            val s = SonySession(3 - expected)
            s.receive(SonyMessage(SonyWire.TABLE1, 0, hex(case.str("payload"))))
            assertEquals(expected, s.tableSet, case.str("model"))
            // Set 2 also asks for the functions of its second table.
            val table2 = if (expected == 2) listOf(out(0x06, 0x00, table = 2)) else emptyList()
            assertEquals(listOf(out(0x04, 0x01), out(0x04, 0x02), out(0x06, 0x00)) + table2, s.takeOutbox())
        }
    }

    @Test
    fun theGeneratedTablesMatchTheData() {
        val tables = load("commands.json").getValue("tables").jsonObject
        val objects = mapOf(
            "set1_table1" to SonyCommand.Set1.NAMES,
            "set1_table2" to SonyCommand.Set1Table2.NAMES,
            "set2_table1" to SonyCommand.Set2.NAMES,
            "set2_table2" to SonyCommand.Set2Table2.NAMES,
        )
        for ((key, names) in objects) {
            val rows = tables.getValue(key).jsonObject.getValue("commands").jsonArray.map { it.jsonObject }
            assertEquals(rows.associate { it.getValue("number").jsonPrimitive.int to it.str("name") }, names, key)
        }
        // PairFree reads the commands it uses through set 1's constants; set 2 numbers them alike.
        for (name in listOf("CONNECT_GET_PROTOCOL_INFO", "CONNECT_RET_DEVICE_INFO", "CONNECT_RET_SUPPORT_FUNCTION", "NCASM_GET_PARAM",
            "NCASM_RET_PARAM", "NCASM_SET_PARAM", "NCASM_NTFY_PARAM", "EQEBB_GET_CAPABILITY", "EQEBB_RET_CAPABILITY", "EQEBB_GET_PARAM",
            "EQEBB_RET_PARAM", "EQEBB_SET_PARAM", "EQEBB_NTFY_PARAM", "EQEBB_GET_EXTENDED_INFO", "EQEBB_RET_EXTENDED_INFO",
            "AUDIO_GET_PARAM", "AUDIO_RET_PARAM", "AUDIO_SET_PARAM", "AUDIO_NTFY_PARAM", "SYSTEM_GET_PARAM", "SYSTEM_RET_PARAM",
            "SYSTEM_SET_PARAM", "SYSTEM_NTFY_PARAM")
        ) {
            val one = SonyCommand.Set1.NAMES.entries.single { it.value == name }.key
            assertEquals(name, SonyCommand.Set2.NAMES[one], name)
        }
        // Firmware update is never sent.
        assertTrue(SonyCommand.Set2.UPDT_SET_PARAM in SonyCommand.Set2.NEVER_SEND)
        assertFalse(SonySession(2).allowed(out(SonyCommand.Set2.UPDT_SET_PARAM, 0)))
        assertTrue(SonySession(2).allowed(out(0x66, 0x17)))
    }

    @Test
    fun modelsAreKnownByServiceOrName() {
        val devices = load("devices.json").getValue("devices").jsonArray.map { it.jsonObject }
        assertEquals(devices.map { it.str("name") }, SonyModels.ALL.map { it.name })
        assertEquals("LinkBuds S", SonyModels.fromName("LinkBuds S")?.name, "the longest name wins")
        assertEquals("LinkBuds", SonyModels.fromName("LinkBuds")?.name)
        assertEquals("WH-1000XM4", SonyModels.fromName("WH-1000XM4")?.name)
        assertNull(SonyModels.fromName("LE_WH-1000XM5"), "the LE Audio side is not opened")
        assertNull(SonyModels.fromName("SOUNDPEATS H3"))
        // By the services the phone lists: set 2's first.
        val both = listOf(SonyWire.SET1_SERVICE.lowercase(), SonyWire.SET2_SERVICE.lowercase())
        assertEquals(SonyWire.SET2_SERVICE, SonyModels.identify("My headphones", both)?.service)
        assertNull(SonyModels.identify("My headphones", both)?.model)
        assertEquals(SonyWire.SET1_SERVICE, SonyModels.identify("WH-1000XM3", emptyList())?.service, "Gadgetbridge saw set 1")
        assertEquals(SonyWire.SET2_SERVICE, SonyModels.identify("WH-1000XM2", emptyList())?.service, "set 2 when nobody saw")
        assertNull(SonyModels.identify("Galaxy Buds3", emptyList()))
        assertEquals(1, SonyModels.tableSetOf(SonyWire.SET1_SERVICE))
        assertEquals(2, SonyModels.tableSetOf(SonyWire.SET2_SERVICE))
        assertEquals(Form.HEADPHONES, SonyModels.model("WH-1000XM4")?.form)
        assertEquals(Form.EARBUDS, SonyModels.model("WF-1000XM5")?.form)
        assertEquals(Form.EARBUDS, SonyModels.model("WF-9999", Form.EARBUDS)?.form, "an unknown model takes the form it is given")
    }

    @Test
    fun presetsComeFromTheData() {
        val presets = load("eq_presets.json").getValue("presets").jsonArray.map { it.jsonObject }
        assertEquals(presets.map { it.getValue("id").jsonPrimitive.int }, SonyEqs.ALL.map { it.id })
        assertEquals(presets.map { it["custom"]?.jsonPrimitive?.booleanOrNull == true }, SonyEqs.ALL.map { it.custom })
        assertEquals("Bright", SonyEqs.of(0x10)?.label)
        assertTrue(SonyEqs.of(0xA0)!!.custom)
        assertTrue(presets.none { it.getValue("id").jsonPrimitive.int == SONY_EQ_UNSPECIFIED }, "FF names no preset")
        assertTrue(presets.all { it.getValue("label").jsonPrimitive.content.isNotBlank() })
        assertTrue(presets.filter { it.containsKey("custom") }.all { it.getValue("custom").jsonPrimitive.boolean })
    }
}

/** One connection, set by set, against the layouts read from Sony's app. */
class SonySessionTest {
    private fun setting(s: SonySession, key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == key }

    /** A set 2 session that has listed [functions] (each with version 0). */
    private fun set2(vararg functions: Int): SonySession {
        val s = SonySession(2)
        s.receive(message(0x01, 0x00, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00))
        s.takeOutbox()
        s.receive(message(*(intArrayOf(0x07, 0x00, functions.size) + functions.flatMap { listOf(it, 0) })))
        return s
    }

    private fun set1(vararg functions: Int): SonySession {
        val s = SonySession(1)
        s.receive(message(0x01, 0x00, 0x40, 0x10))
        s.takeOutbox()
        s.receive(message(0x07, 0x00, functions.size, *functions))
        return s
    }

    @Test
    fun startsWithTheProtocolRequest() {
        assertEquals(listOf(out(0x00, 0x00)), SonySession(2).start())
    }

    @Test
    fun readsWhatSet2Lists() {
        val f = SonyFunction.Set2
        val s = set2(
            f.LEFT_RIGHT_BATTERY_LEVEL_INDICATOR, f.CRADLE_BATTERY_LEVEL_INDICATOR,
            f.MODE_NC_ASM_NOISE_CANCELLING_DUAL_AMBIENT_SOUND_MODE_LEVEL_ADJUSTMENT, f.PRESET_EQ, f.UPSCALING_AUTO_OFF,
            f.PLAYBACK_CONTROL_BY_WEARING_REMOVING_HEADPHONE_ON_OFF, f.SMART_TALKING_MODE_TYPE2,
        )
        assertEquals(
            listOf(
                out(0x22, 0x01), out(0x22, 0x02), out(0x66, 0x17), out(0x50, 0x00), out(0x5A, 0x00), out(0x56, 0x00),
                out(0xE6, 0x01), out(0xF6, 0x01), out(0xF6, 0x0C),
            ),
            s.takeOutbox(),
        )
        assertEquals(listOf(out(0x22, 0x01), out(0x22, 0x02)), s.batteryRequests())
    }

    @Test
    fun readsWhatSet1Lists() {
        val f = SonyFunction.Set1
        val s = set1(f.BATTERY_LEVEL, f.NOISE_CANCELLING_AND_AMBIENT_SOUND_MODE, f.PRESET_EQ, f.UPSCALING, f.CONTROL_BY_WEARING,
            f.SMART_TALKING_MODE, f.VOICE_GUIDANCE)
        assertEquals(
            listOf(
                out(0x10, 0x00), out(0x66, 0x02), out(0x50, 0x01), out(0x5A, 0x01), out(0x56, 0x01),
                out(0xE6, 0x02), out(0xF6, 0x03), out(0xF6, 0x05), out(0x46, 0x01, 0x01, table = 2),
            ),
            s.takeOutbox(),
        )
    }

    @Test
    fun theModelNameAndFirmwareMakeTheFirmwareLine() {
        val s = SonySession(2)
        s.receive(message(0x05, 0x01, 10, *"WH-1000XM5".encodeToByteArray().map { it.toInt() }.toIntArray()))
        s.receive(message(0x05, 0x02, 5, *"1.1.3".encodeToByteArray().map { it.toInt() }.toIntArray()))
        assertEquals("WH-1000XM5", s.state.firmware?.code)
        assertEquals("1.1.3", s.state.firmware?.version)
    }

    @Test
    fun batteriesBySet() {
        val s = set2(SonyFunction.Set2.LEFT_RIGHT_BATTERY_LEVEL_INDICATOR)
        // Left 70 charging, right away (0, as Gadgetbridge reads a missing earbud), then the case.
        s.receive(message(0x23, 0x01, 70, 1, 0, 0))
        s.receive(message(0x25, 0x02, 55, 0))
        assertEquals(70, s.state.batteryLeft)
        assertNull(s.state.batteryRight)
        assertEquals(55, s.state.batteryCase)
        val one = set1(SonyFunction.Set1.BATTERY_LEVEL)
        one.receive(message(0x11, 0x00, 40, 0))
        assertEquals(40, one.state.batteryLeft)
        // With thresholds (set 2's types 8 to 10), two more bytes follow.
        val t = set2(SonyFunction.Set2.LR_BATTERY_LEVEL_WITH_THRESHOLD)
        assertEquals(listOf(out(0x22, 0x09)), t.batteryRequests())
        t.receive(message(0x23, 0x09, 60, 0, 65, 0, 20, 20))
        assertEquals(65, t.state.batteryRight)
    }

    @Test
    fun leAudioSwitchModeAndTheConfirmationOfTheReconnection() {
        // LE Audio on or off: LEA type 12 (function 0x42); the mode: table 2's LEA type 2 (function 0x62), 0 to 2.
        val s = set2(SonyFunction.Set2.CLASSIC_ONLY_LE_CLASSIC_SETTING)
        assertTrue(out(0x46, 0x0C) in s.takeOutbox())
        s.receive(message(0x47, 0x0C, 0x00, 0x00))
        assertEquals(Setting.Toggle("le_audio", true), setting(s, "le_audio"))
        // An alert nobody asked for is left alone.
        s.receive(message(0x99, 0x00, 0x00, 0x01))
        assertTrue(s.takeOutbox().isEmpty())
        assertEquals(listOf(out(0x48, 0x0C, 0x01, 0x01)), s.change(SettingChange.Toggle("le_audio", false)))
        // The earbuds ask to confirm the reconnection: positive, once; a confirmation-only alert needs no answer.
        s.receive(message(0x99, 0x00, 0x00, 0x01))
        assertEquals(listOf(out(0x98, 0x00, 0x00, 0x01)), s.takeOutbox())
        s.receive(message(0x99, 0x00, 0x00, 0x01))
        assertTrue(s.takeOutbox().isEmpty())
        val m = set2()
        m.receive(message(0x07, 0x00, 0x01, 0x62, 0x00, table = 2))
        assertTrue(out(0x66, 0x02, table = 2) in m.takeOutbox())
        m.receive(message(0x67, 0x02, 0x01, table = 2))
        assertEquals("le_low_latency", (setting(m, "le_audio_mode") as Setting.Choice).value)
        assertEquals(listOf(out(0x68, 0x02, 0x02, table = 2)), m.change(SettingChange.Choice("le_audio_mode", "le_low_latency_eq")))
        // A flexible alert (type 6): message, a count of items, the items, then the action type.
        m.receive(message(0x99, 0x06, 0x03, 0x01, 0x07, 0x02))
        assertEquals(listOf(out(0x98, 0x06, 0x03, 0x01)), m.takeOutbox())
    }

    @Test
    fun theEarbudsNameTheRouteToReconnectOverAndAskToDropTheGattLink() {
        // LEA_NTFY_PARAM type 0E: 0 the serial channel, 1 Sony's GATT service, then the address as 17 ASCII characters (docs/sony/PROTOCOL.md, LE Audio).
        val s = set2(SonyFunction.Set2.CLASSIC_ONLY_LE_CLASSIC_SETTING)
        assertNull(s.reconnectRoute)
        val address = "AA:BB:CC:DD:EE:FF".encodeToByteArray().map { it.toInt() }.toIntArray()
        s.receive(message(0x49, 0x0E, 0x01, *address))
        assertEquals(1, s.reconnectRoute)
        s.receive(message(0x49, 0x0E, 0x00, *address))
        assertEquals(0, s.reconnectRoute)
        // The switch notification of type 12 still reads as before.
        s.receive(message(0x49, 0x0C, 0x01, 0x00))
        assertEquals(0, s.reconnectRoute)
        // COMMON_NTFY_PARAM 0A: DISCONNECT_TANDEM_GATT_REQUEST; the conversation is told to close the channel.
        assertFalse(s.closeRequested())
        s.receive(message(0x19, 0x0A))
        assertTrue(s.dropRequested && s.closeRequested())
    }

    @Test
    fun vibrationPowerSavingAndTheUpmixOption() {
        // Set 1: system type 1 (vibration) and 2 (power saving), the setting type 0, then 1 for on.
        val one = set1(SonyFunction.Set1.VIBRATOR, SonyFunction.Set1.POWER_SAVING_MODE)
        val reads = one.takeOutbox()
        assertTrue(out(0xF6, 0x01) in reads && out(0xF6, 0x02) in reads, "set 1's reads")
        one.receive(message(0xF7, 0x01, 0x00, 0x01))
        assertEquals(Setting.Toggle("vibrator", true), setting(one, "vibrator"))
        assertEquals(listOf(out(0xF8, 0x01, 0x00, 0x00)), one.change(SettingChange.Toggle("vibrator", false)))
        // Set 2: vibration is system type 0 with on as 0; the upmix option is audio type 10: none, cinema, game, music.
        val two = set2(SonyFunction.Set2.VIBRATOR_ON_OFF, SonyFunction.Set2.UPMIX_SERIES)
        two.receive(message(0xF7, 0x00, 0x00))
        assertEquals(listOf(out(0xF8, 0x00, 0x01)), two.change(SettingChange.Toggle("vibrator", false)))
        two.receive(message(0xE7, 0x0A, 0x02))
        assertEquals("upmix_game", (setting(two, "upmix_series") as Setting.Choice).value)
        assertEquals(listOf(out(0xE8, 0x0A, 0x03)), two.change(SettingChange.Choice("upmix_series", "upmix_music")))
    }

    @Test
    fun set2SimplerNoiseControlLayouts() {
        // 0x11 (Sony's un0.o): effect, NC on/off, ambient voice, ambient on/off.
        val a = set2(SonyFunction.Set2.NOISE_CANCELLING_ONOFF_AND_AMBIENT_SOUND_MODE_ONOFF)
        a.receive(message(0x67, 0x11, 0x01, 0x01, 0x01, 0x00, 0x00))
        assertEquals(1, a.state.number(Command.ANC_MODE), "noise cancelling")
        assertEquals(listOf(out(0x68, 0x11, 0x01, 0x01, 0x00, 0x00, 0x01)), a.set(Command.ANC_MODE, 2))
        // Type 1 (un0.n): effect, then the NC on/off that follows it.
        val n = set2(SonyFunction.Set2.NOISE_CANCELLING_ONOFF)
        n.receive(message(0x67, 0x01, 0x01, 0x00, 0x00))
        assertEquals(listOf(out(0x68, 0x01, 0x01, 0x01, 0x01)), n.change(SettingChange.Toggle("anc", true)))
        // Type 0x21 (un0.d): effect, ambient voice, ambient on/off.
        val m = set2(SonyFunction.Set2.AMBIENT_SOUND_MODE_ONOFF)
        m.receive(message(0x67, 0x21, 0x01, 0x00, 0x00, 0x00))
        assertEquals(listOf(out(0x68, 0x21, 0x01, 0x01, 0x00, 0x01)), m.change(SettingChange.Toggle("ambient_sound", true)))
    }

    @Test
    fun set2NoiseControlKeepsTheEarbudsLayout() {
        val s = set2(SonyFunction.Set2.MODE_NC_ASM_NOISE_CANCELLING_DUAL_AMBIENT_SOUND_MODE_LEVEL_ADJUSTMENT)
        // 0x17: changed, on, ambient (1), voice off, level 12.
        s.receive(message(0x67, 0x17, 0x01, 0x01, 0x01, 0x00, 12))
        assertEquals(2, s.state.number(Command.ANC_MODE), "transparency")
        assertEquals(12, (setting(s, "ambient_volume") as Setting.Level).value)
        assertEquals(listOf(out(0x68, 0x17, 0x01, 0x01, 0x00, 0x00, 12)), s.set(Command.ANC_MODE, 1))
        assertEquals(1, s.state.number(Command.ANC_MODE))
        assertEquals(listOf(out(0x68, 0x17, 0x01, 0x00, 0x00, 0x00, 12)), s.set(Command.ANC_MODE, 0))
        // Outside ambient sound the level and voice pass through do nothing: they show greyed out and refuse changes (issue #26).
        assertEquals(false, (setting(s, "ambient_volume") as Setting.Level).enabled)
        assertEquals(false, (setting(s, "voice_focus") as Setting.Toggle).enabled)
        assertNull(s.change(SettingChange.Toggle("voice_focus", true)))
        assertNull(s.change(SettingChange.Level("ambient_volume", 25)))
        assertEquals(listOf(out(0x68, 0x17, 0x01, 0x01, 0x01, 0x00, 12)), s.set(Command.ANC_MODE, 2))
        assertEquals(true, (setting(s, "ambient_volume") as Setting.Level).enabled)
        assertEquals(listOf(out(0x68, 0x17, 0x01, 0x01, 0x01, 0x01, 12)), s.change(SettingChange.Toggle("voice_focus", true)))
        assertEquals(listOf(out(0x68, 0x17, 0x01, 0x01, 0x01, 0x01, 20)), s.change(SettingChange.Level("ambient_volume", 25)))
        s.set(Command.ANC_MODE, 1)
        // A notification replaces what showed.
        s.receive(message(0x69, 0x17, 0x01, 0x01, 0x00, 0x00, 5))
        assertEquals(1, s.state.number(Command.ANC_MODE))
    }

    @Test
    fun set2EightByteLayoutsCarryTheNoiseCancellingValue() {
        // 0x16 (dual or single): on, ambient, NC value off, voice on, level 10.
        val s = set2(SonyFunction.Set2.MODE_NC_ASM_NOISE_CANCELLING_DUAL_SINGLE_AMBIENT_SOUND_MODE_LEVEL_ADJUSTMENT)
        s.receive(message(0x67, 0x16, 0x01, 0x01, 0x01, 0x00, 0x01, 10))
        // To noise cancelling: mode 0 and, as Gadgetbridge writes, dual (2).
        assertEquals(listOf(out(0x68, 0x16, 0x01, 0x01, 0x00, 0x02, 0x01, 10)), s.set(Command.ANC_MODE, 1))
        assertEquals(true, (setting(s, "wind_reduction") as Setting.Toggle).enabled)
        assertEquals(listOf(out(0x68, 0x16, 0x01, 0x01, 0x00, 0x01, 0x01, 10)), s.change(SettingChange.Toggle("wind_reduction", true)))
        // 0x17 with 8 bytes, as Gadgetbridge reads the WF-1000XM4, is read the same way.
        val x = set2(SonyFunction.Set2.MODE_NC_ASM_NOISE_CANCELLING_DUAL_AMBIENT_SOUND_MODE_LEVEL_ADJUSTMENT)
        x.receive(message(0x67, 0x17, 0x01, 0x01, 0x00, 0x02, 0x00, 3))
        assertEquals(1, x.state.number(Command.ANC_MODE))
        assertNull(setting(x, "wind_reduction"))
    }

    @Test
    fun ambientOnlyIsASwitch() {
        val s = set2(SonyFunction.Set2.AMBIENT_SOUND_MODE_LEVEL_ADJUSTMENT)
        s.receive(message(0x67, 0x22, 0x01, 0x00, 0x00, 8))
        assertNull(s.state.number(Command.ANC_MODE), "no noise cancelling to choose")
        assertEquals(false, (setting(s, "ambient_sound") as Setting.Toggle).on)
        assertEquals(listOf(out(0x68, 0x22, 0x01, 0x01, 0x00, 8)), s.change(SettingChange.Toggle("ambient_sound", true)))
        assertNull(s.set(Command.ANC_MODE, 1))
    }

    @Test
    fun set1NoiseControlAsGadgetbridgeWritesIt() {
        val s = set1(SonyFunction.Set1.NOISE_CANCELLING_AND_AMBIENT_SOUND_MODE)
        // Type 2: on, dual/single/off setting, dual (NC), level adjustment, voice off, level 14.
        s.receive(message(0x67, 0x02, 0x01, 0x02, 0x02, 0x01, 0x00, 14))
        assertEquals(1, s.state.number(Command.ANC_MODE))
        assertEquals(false, (setting(s, "wind_reduction") as Setting.Toggle).on)
        // Ambient: 0x11 for on, NC value 0.
        assertEquals(listOf(out(0x68, 0x02, 0x11, 0x02, 0x00, 0x01, 0x00, 14)), s.set(Command.ANC_MODE, 2))
        assertEquals(2, s.state.number(Command.ANC_MODE))
        assertEquals(false, (setting(s, "wind_reduction") as Setting.Toggle).enabled, "wind is a noise cancelling setting")
        // Off: the effect byte 0, the rest kept.
        assertEquals(listOf(out(0x68, 0x02, 0x00, 0x02, 0x00, 0x01, 0x00, 14)), s.set(Command.ANC_MODE, 0))
        // On/off setting type: NC is 1.
        val o = set1(SonyFunction.Set1.NOISE_CANCELLING_AND_AMBIENT_SOUND_MODE)
        o.receive(message(0x67, 0x02, 0x00, 0x00, 0x00, 0x01, 0x01, 7))
        assertEquals(listOf(out(0x68, 0x02, 0x11, 0x00, 0x01, 0x01, 0x01, 7)), o.set(Command.ANC_MODE, 1))
        assertNull(setting(o, "wind_reduction"))
    }

    @Test
    fun theEqualizerFromWhatTheEarbudsSay() {
        val s = set2(SonyFunction.Set2.PRESET_EQ)
        s.takeOutbox()
        // Capability: 6 bands, 21 steps, Off (no name) and Bright (named), then Custom.
        s.receive(message(0x51, 0x00, 6, 21, 3, 0x00, 0, 0x10, 2, 'B'.code, 'r'.code, 0xA0, 0))
        // Band information: Clear Bass, then 400 Hz, 1 kHz, 2500 Hz, 6300 Hz, 16 kHz.
        s.receive(message(0x5B, 0x00, 6, 0x10, 0, 1, 0x01, 0x01, 0x90, 0x02, 0, 1, 0x01, 0x09, 0xC4, 0x01, 0x18, 0x9C, 0x02, 0, 16))
        s.receive(message(0x57, 0x00, 0x10, 6, 12, 10, 11, 9, 10, 13))
        val eq = s.eq!!
        assertEquals(listOf(0x00 to "Off", 0x10 to "Br", 0xA0 to "Custom"), eq.presets)
        assertEquals(listOf(0x00 to "Off", 0x10 to "Br"), eq.offered)
        assertEquals(SonyEq.STANDARD, eq.bands)
        assertEquals(listOf(400, 1000, 2500, 6300, 16000), eq.frequencies)
        assertEquals(2, eq.clearBass)
        assertEquals(listOf(0, 1, -1, 0, 3), eq.gains)
        assertFalse(eq.holdsCustom)
        assertEquals(2, (setting(s, "clear_bass") as Setting.Level).value)
        // A preset: its id, no values. The user's curve: Custom (A0) with every value, Clear Bass first.
        assertEquals(listOf(out(0x58, 0x00, 0x10, 0)), s.eqPreset(0x10))
        assertEquals(listOf(out(0x58, 0x00, 0xA0, 6, 12, 15, 5, 10, 10, 10)), s.eqCurve(listOf(5, -5, 0, 0, 0)))
        assertEquals(listOf(out(0x58, 0x00, 0xA0, 6, 7, 15, 5, 10, 10, 10)), s.change(SettingChange.Level("clear_bass", -3)))
        assertTrue(s.eq!!.holdsCustom)
        assertNull(s.eqPreset(0x77), "not one of theirs")
    }

    @Test
    fun theWf1000xm6EqualizerOfType4FromItsRecording() {
        // Issue #33: function 57 (PRESET_EQ_AND_ERRORCODE); Sony's app was seen asking status, param and extended info of type 4. PairFree also asks the capability.
        val s = SonySession(2)
        s.receive(message(0x01, 0x00, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00))
        s.takeOutbox()
        s.receive(message(0x07, 0x00, 1, 0x57, 0))
        val asked = s.takeOutbox().filter { it.table == 1 && it.payload.size >= 2 && it.payload[1].toInt() == 4 }
        assertTrue(asked.any { it.command == 0x5A } && asked.any { it.command == 0x56 }, "extended info and param of type 4")
        assertTrue(asked.any { it.command == 0x50 }, "the capability too: it gives the steps and the presets where the earbuds answer")
        assertEquals(6, s.eq!!.center, "13 steps until the earbuds say")
        s.receive(message(0x5B, 0x04, 0x0A, 1, 0, 31, 1, 0, 63, 1, 0, 125, 1, 0, 250, 1, 1, 244, 1, 3, 232, 1, 7, 208, 1, 15, 160, 1, 31, 64, 1, 62, 128))
        s.receive(message(0x57, 0x04, 0xA2, 0x0A, 8, 8, 7, 6, 6, 6, 6, 6, 6, 6))
        val eq = s.eq!!
        assertEquals(TEN, eq.frequencies)
        assertEquals(listOf(2, 2, 1, 0, 0, 0, 0, 0, 0, 0), eq.gains, "flat is 6 on this model")
        assertTrue(eq.holdsCustom && eq.customizable)
        // The app's own write: A1, ten values, flat 6 (`58 04 A1 0A 06 08 07 ...`).
        s.receive(message(0x57, 0x04, 0xA1, 0x0A, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6))
        assertEquals(listOf(out(0x58, 0x04, 0xA1, 10, 6, 8, 7, 6, 6, 6, 6, 6, 6, 6)), s.eqCurve(listOf(0, 2, 1, 0, 0, 0, 0, 0, 0, 0)))
    }

    private val TEN = listOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    @Test
    fun theUltModeEqualizerOfType3AsSonysAppReadsIt() {
        // Function 83 (PRESET_EQ_AND_ULT_MODE): capability with the ULT steps, then params that carry the ULT mode beside the preset (Sony's parsers, not a recording).
        val s = set2(SonyFunction.Set2.PRESET_EQ_AND_ULT_MODE)
        s.receive(message(0x51, 0x03, 6, 21, 2, 2, 0x00, 0, 0xA0, 0))
        s.receive(message(0x5B, 0x03, 6, 0x10, 0, 1, 0x01, 0x01, 0x90, 0x02, 0, 1, 0x01, 0x09, 0xC4, 0x01, 0x18, 0x9C, 0x02, 0, 16))
        s.receive(message(0x57, 0x03, 0x00, 0x01, 6, 12, 10, 11, 9, 10, 13))
        val eq = s.eq!!
        assertEquals(listOf(0x00 to "Off", 0xA0 to "Custom"), eq.presets)
        assertEquals(1, eq.ult)
        assertEquals(listOf(0, 1, -1, 0, 3), eq.gains)
        assertEquals(Setting.Choice("ult_mode", "ult_1", listOf("off", "ult_1", "ult_2")), setting(s, "ult_mode"))
        assertEquals(listOf(out(0x58, 0x03, 0x00, 0x01, 0)), s.eqPreset(0x00), "a preset keeps the ULT mode")
        assertEquals(listOf(out(0x58, 0x03, 0xA0, 0x01, 6, 12, 15, 5, 10, 10, 10)), s.eqCurve(listOf(5, -5, 0, 0, 0)))
        assertEquals(listOf(out(0x58, 0x03, 0xA0, 0x02, 6, 12, 15, 5, 10, 10, 10)), s.change(SettingChange.Choice("ult_mode", "ult_2")))
        assertEquals(2, s.eq!!.ult)
    }

    @Test
    fun theExtraBassLevelSoundEffectAndUltButtonFromSonysParsers() {
        val s = set2(SonyFunction.Set2.EBB, SonyFunction.Set2.SOUND_EFFECT, SonyFunction.Set2.ULT_SOUND_EFFECT_ASSIGN)
        val asked = s.takeOutbox().filter { it.table == 1 }.map { it.payload[0].toInt() and 0xFF to (it.payload[1].toInt() and 0xFF) }
        assertTrue((0x50 to 1) in asked && (0x56 to 1) in asked, "extra bass: capability and setting of type 1")
        assertTrue((0x50 to 0x30) in asked && (0x56 to 0x30) in asked && (0x50 to 0x40) in asked && (0x56 to 0x40) in asked)
        // Extra bass: the range -2 to 4 (signed bytes), the level 1.
        s.receive(message(0x51, 0x01, 0xFE, 0x04))
        s.receive(message(0x57, 0x01, 0x01))
        assertEquals(Setting.Level("ebb", 1, -2, 4), setting(s, "ebb"))
        assertEquals(listOf(out(0x58, 0x01, 0xFE)), s.change(SettingChange.Level("ebb", -9)), "kept within the earbuds' range, sent as a signed byte")
        assertEquals(Setting.Level("ebb", -2, -2, 4), setting(s, "ebb"))
        // Sound effect: off, ULT 1, ULT 2 and custom offered; the earbuds hold ULT 1.
        s.receive(message(0x51, 0x30, 4, 0, 2, 3, 4, 0))
        s.receive(message(0x57, 0x30, 2))
        assertEquals(Setting.Choice("sound_effect", "ult_1", listOf("off", "ult_1", "ult_2", "custom")), setting(s, "sound_effect"))
        assertEquals(listOf(out(0x58, 0x30, 3)), s.change(SettingChange.Choice("sound_effect", "ult_2")))
        s.receive(message(0x59, 0x30, 4))
        assertEquals("custom", (setting(s, "sound_effect") as Setting.Choice).value)
        // The ULT button: one to three of the effects enabled (0 enabled, 1 disabled).
        s.receive(message(0x51, 0x40, 1, 3))
        s.receive(message(0x57, 0x40, 3, 1, 0, 2, 0, 3, 1))
        assertEquals(Setting.Toggle("ult_button_ult", true), setting(s, "ult_button_ult"))
        assertEquals(Setting.Toggle("ult_button_ult_2", false), setting(s, "ult_button_ult_2"))
        assertEquals(listOf(out(0x58, 0x40, 3, 1, 0, 2, 0, 3, 0)), s.change(SettingChange.Toggle("ult_button_ult_2", true)))
        assertEquals(listOf(out(0x58, 0x40, 3, 1, 1, 2, 0, 3, 0)), s.change(SettingChange.Toggle("ult_button_ult", false)))
        assertEquals(listOf(out(0x58, 0x40, 3, 1, 1, 2, 1, 3, 0)), s.change(SettingChange.Toggle("ult_button_ult_1", false)))
        assertNull(s.change(SettingChange.Toggle("ult_button_ult_2", false)), "none enabled is below the earbuds' least")
    }

    @Test
    fun theCustomEqOfType31WithNoPreset() {
        // Function 55 (CUSTOM_EQ), as the ULT FIELD speakers list it: capability `51 31 bands steps`, setting `57 31 count steps`.
        val s = set2(SonyFunction.Set2.CUSTOM_EQ)
        s.receive(message(0x51, 0x31, 6, 21))
        s.receive(message(0x57, 0x31, 6, 12, 10, 11, 9, 10, 13))
        val eq = s.eq!!
        assertEquals(0x31, eq.type)
        assertEquals(listOf(0, 1, -1, 0, 3), eq.gains)
        assertEquals(listOf(out(0x58, 0x31, 6, 12, 15, 5, 10, 10, 10)), s.eqCurve(listOf(5, -5, 0, 0, 0)))
    }

    @Test
    fun set2WritesIntoTheUserSettingTheEarbudsHold() {
        // A WF-1000XM6 recording (issue #33): Sony's app selected User setting 1 (A1) and wrote its bands under A1.
        val s = set2(SonyFunction.Set2.PRESET_EQ)
        s.receive(message(0x51, 0x00, 6, 21, 3, 0x00, 0, 0xA1, 0, 0xA2, 0))
        s.receive(message(0x5B, 0x00, 6, 0x10, 0, 1, 0x01, 0x01, 0x90, 0x02, 0, 1, 0x01, 0x09, 0xC4, 0x01, 0x18, 0x9C, 0x02, 0, 16))
        s.receive(message(0x57, 0x00, 0xA1, 6, 10, 10, 10, 10, 10, 10))
        assertEquals(listOf(out(0x58, 0x00, 0xA1, 6, 10, 15, 5, 10, 10, 10)), s.eqCurve(listOf(5, -5, 0, 0, 0)))
    }

    @Test
    fun set1NamesNoPresetWithItsCurveAndWorksWithoutBandInformation() {
        val s = set1(SonyFunction.Set1.PRESET_EQ)
        s.receive(message(0x57, 0x01, 0xA0, 6, 10, 10, 10, 10, 10, 10))
        val eq = s.eq!!
        assertEquals(SonyEq.STANDARD, eq.bands, "six values: Clear Bass and five bands, as Sony's app draws them")
        assertEquals(listOf(out(0x58, 0x01, 0xFF, 6, 10, 20, 0, 10, 10, 10)), s.eqCurve(listOf(10, -10, 0, 0, 0)))
        assertNull(s.eqPreset(0x16), "the earbuds have not listed their presets")
        assertEquals(out(0x58, 0x01, 0x16, 0), eq.selectPreset(0x16))
    }

    @Test
    fun theEqualizerMessagesSonysAppSentToAVirtualWh1000xm3() {
        // data/sony/emulator_vectors.json: Sony Sound Connect against a synthetic WH-1000XM3, table set 1 (docs/sony/VIRTUAL_TESTING.md).
        val cases = load("emulator_vectors.json").getValue("cases").jsonArray.map { it.jsonObject }.filter { it.str("command") == "58" }
        assertTrue(cases.size >= 25)
        for (c in cases) {
            val p = hex(c.str("payload"))
            val s = set1(SonyFunction.Set1.PRESET_EQ)
            s.receive(message(0x57, 0x01, 0xFF, 6, 10, 10, 10, 10, 10, 10))
            val sent = if (p[1].toInt() and 0xFF == 0xFF) {
                // The user's curve: 0xFF, six values, Clear Bass first and the five bands after it, each the dB plus the centre (10).
                val v = p.drop(3).map { (it.toInt() and 0xFF) - 10 }
                s.eqCurve(v.drop(1))
                s.change(SettingChange.Level("clear_bass", v[0]))?.last() ?: s.eqCurve(v.drop(1))!!.last()
            } else {
                // A preset by its number: the number and no values.
                s.eq!!.selectPreset(p[1].toInt() and 0xFF)
            }
            assertEquals(out(0x58, *p.map { it.toInt() and 0xFF }.toIntArray()), sent, c.str("payload"))
        }
    }

    @Test
    fun switchesBySet() {
        val f2 = SonyFunction.Set2
        val s = set2(f2.UPSCALING_AUTO_OFF, f2.PLAYBACK_CONTROL_BY_WEARING_REMOVING_HEADPHONE_ON_OFF, f2.SMART_TALKING_MODE_TYPE2)
        // Set 2: DSEE auto is 1; the others' on is 0.
        s.receive(message(0xE7, 0x01, 0x01))
        s.receive(message(0xF7, 0x01, 0x01))
        s.receive(message(0xF7, 0x0C, 0x00, 0x01))
        assertEquals(true, (setting(s, "dsee") as Setting.Toggle).on)
        assertEquals(false, (setting(s, "pause_taken_off") as Setting.Toggle).on)
        assertEquals(true, (setting(s, "speak_to_chat") as Setting.Toggle).on)
        assertEquals(listOf(out(0xE8, 0x01, 0x00)), s.change(SettingChange.Toggle("dsee", false)))
        assertEquals(listOf(out(0xF8, 0x01, 0x00)), s.change(SettingChange.Toggle("pause_taken_off", true)))
        assertEquals(listOf(out(0xF8, 0x0C, 0x01, 0x01)), s.change(SettingChange.Toggle("speak_to_chat", false)))
        assertEquals(false, (setting(s, "speak_to_chat") as Setting.Toggle).on)

        val f1 = SonyFunction.Set1
        val o = set1(f1.UPSCALING, f1.CONTROL_BY_WEARING, f1.SMART_TALKING_MODE, f1.VOICE_GUIDANCE)
        // Set 1: 1 is on, after a setting type.
        o.receive(message(0xE7, 0x02, 0x00, 0x00))
        o.receive(message(0xF7, 0x03, 0x00, 0x01))
        o.receive(message(0xF7, 0x05, 0x01, 0x00))
        o.receive(message(0x47, 0x01, 0x01, 0x01, table = 2))
        assertEquals(false, (setting(o, "dsee") as Setting.Toggle).on)
        assertEquals(true, (setting(o, "pause_taken_off") as Setting.Toggle).on)
        assertEquals(true, (setting(o, "voice_guidance") as Setting.Toggle).on)
        assertEquals(listOf(out(0xE8, 0x02, 0x00, 0x01)), o.change(SettingChange.Toggle("dsee", true)))
        assertEquals(listOf(out(0xF8, 0x03, 0x00, 0x00)), o.change(SettingChange.Toggle("pause_taken_off", false)))
        assertEquals(listOf(out(0xF8, 0x05, 0x01, 0x01)), o.change(SettingChange.Toggle("speak_to_chat", true)))
        assertEquals(listOf(out(0x48, 0x01, 0x01, 0x00, table = 2)), o.change(SettingChange.Toggle("voice_guidance", false)))
    }

    @Test
    fun aHeadsetsSpeakToChatReplyWithSettingTypeZeroOffersTheSwitch() {
        // The WH-1000XM4's own reply (data/sony/reports/WH-1000XM4_3.0.1.txt); a preview notification changes nothing.
        val s = set1(SonyFunction.Set1.SMART_TALKING_MODE)
        s.receive(message(0xF7, 0x05, 0x00, 0x01))
        assertEquals(true, (setting(s, "speak_to_chat") as Setting.Toggle).on)
        s.receive(message(0xF9, 0x05, 0x02, 0x00))
        assertEquals(true, (setting(s, "speak_to_chat") as Setting.Toggle).on)
        s.receive(message(0xF9, 0x05, 0x01, 0x00))
        assertEquals(false, (setting(s, "speak_to_chat") as Setting.Toggle).on)
    }

    @Test
    fun automaticPowerOffBySet() {
        // Set 1: SYSTEM type 4. The earbuds list their choices, then hold the active one and a time (Gadgetbridge
        // writes off as 11 00 and 30 minutes as 01 01).
        val o = set1(SonyFunction.Set1.AUTO_POWER_OFF)
        assertEquals(listOf(out(0xF0, 0x04), out(0xF6, 0x04)), o.takeOutbox())
        assertNull(setting(o, "auto_off"), "nothing until the earbuds answer")
        o.receive(message(0xF1, 0x04, 0x04, 0x00, 0x01, 0x10, 0x11))
        o.receive(message(0xF7, 0x04, 0x01, 0x01, 0x01))
        assertEquals(Setting.Choice("auto_off", "30", listOf("5", "30", "when_taken_off", "never")), setting(o, "auto_off"))
        assertEquals(listOf(out(0xF8, 0x04, 0x01, 0x11, 0x01)), o.change(SettingChange.Choice("auto_off", "never")), "the time stays")
        assertEquals(listOf(out(0xF8, 0x04, 0x01, 0x00, 0x00)), o.change(SettingChange.Choice("auto_off", "5")))
        assertNull(o.change(SettingChange.Choice("auto_off", "60")), "not one of the earbuds' choices")

        // Set 2: POWER type 5, with when taken off; the two ids alone.
        val s = set2(SonyFunction.Set2.AUTO_POWER_OFF, SonyFunction.Set2.AUTO_POWER_OFF_WITH_WEARING_DETECTION)
        assertEquals(listOf(out(0x20, 0x05), out(0x26, 0x05)), s.takeOutbox())
        s.receive(message(0x21, 0x05, 0x04, 0x00, 0x04, 0x10, 0x11))
        s.receive(message(0x27, 0x05, 0x10, 0x00))
        assertEquals(Setting.Choice("auto_off", "when_taken_off", listOf("5", "15", "when_taken_off", "never")), setting(s, "auto_off"))
        assertEquals(listOf(out(0x28, 0x05, 0x04, 0x04)), s.change(SettingChange.Choice("auto_off", "15")))
        s.receive(message(0x29, 0x05, 0x11, 0x04))
        assertEquals("never", (setting(s, "auto_off") as Setting.Choice).value, "a notification updates it")
    }

    @Test
    fun touchKeysBySet() {
        // Set 1: SYSTEM type 6. Each key: id, sensor or button, default, then its presets with their actions.
        val o = set1(SonyFunction.Set1.ASSIGNABLE_SETTINGS)
        assertEquals(listOf(out(0xF0, 0x06), out(0xF6, 0x06)), o.takeOutbox())
        o.receive(
            message(
                0xF1, 0x06, 0x02,
                0x00, 0x00, 0x00, 0x03, 0x00, 0x01, 0x00, 0x01, 0x20, 0x01, 0x00, 0x20, 0x10, 0x01, 0x00, 0x00,
                0x01, 0x00, 0x20, 0x03, 0x00, 0x01, 0x00, 0x01, 0x20, 0x01, 0x00, 0x20, 0x31, 0x01, 0x00, 0x32,
            ),
        )
        o.receive(message(0xF7, 0x06, 0x02, 0x00, 0x31))
        assertEquals(Setting.Choice("assign_left", "noise_control", listOf("noise_control", "playback", "volume")), setting(o, "assign_left"))
        assertEquals(
            Setting.Choice("assign_right", "google_assistant", listOf("noise_control", "playback", "google_assistant")),
            setting(o, "assign_right"),
            "an assistant is shown but not offered",
        )
        assertEquals(SettingTab.CONTROLS, o.groups.single { g -> g.settings.any { it.key == "assign_left" } }.tab)
        // As Gadgetbridge writes it: the type, the count, then every key's preset.
        assertEquals(listOf(out(0xF8, 0x06, 0x02, 0x00, 0x20)), o.change(SettingChange.Choice("assign_right", "playback")))
        assertEquals(listOf(out(0xF8, 0x06, 0x02, 0x10, 0x20)), o.change(SettingChange.Choice("assign_left", "volume")))

        // Set 2: type 3, whose presets carry a list of actions and a list of actions with functions to switch between.
        val s = set2(SonyFunction.Set2.ASSIGNABLE_SETTING)
        assertEquals(listOf(out(0xF0, 0x03), out(0xF6, 0x03)), s.takeOutbox())
        s.receive(message(0xF1, 0x03, 0x01, 0x01, 0x00, 0x20, 0x02, 0x20, 0x01, 0x00, 0x00, 0x20, 0x21, 0x00, 0x01, 0x00, 0x21, 0x02, 0x21, 0x22))
        s.receive(message(0xF7, 0x03, 0x01, 0x21))
        assertEquals(Setting.Choice("assign_right", "track", listOf("playback", "track")), setting(s, "assign_right"))
        assertEquals(listOf(out(0xF8, 0x03, 0x01, 0x20)), s.change(SettingChange.Choice("assign_right", "playback")))

        // Type 14 (with limitations): one more byte before the keys.
        val l = set2(SonyFunction.Set2.ASSIGNABLE_SETTING_WITH_LIMITATION)
        assertEquals(listOf(out(0xF0, 0x0E), out(0xF6, 0x0E)), l.takeOutbox())
        l.receive(message(0xF1, 0x0E, 0x00, 0x01, 0x02, 0x01, 0x00, 0x02, 0x00, 0x01, 0x00, 0x00, 0x01, 0xFF, 0x01, 0x00, 0x00, 0x00))
        l.receive(message(0xF7, 0x0E, 0x01, 0x00))
        assertEquals(Setting.Choice("assign_custom", "noise_control", listOf("noise_control", "none")), setting(l, "assign_custom"))
        assertEquals(listOf(out(0xF8, 0x0E, 0x01, 0xFF)), l.change(SettingChange.Choice("assign_custom", "none")))
    }

    @Test
    fun set2VoiceGuidanceByType() {
        // Set 2 lists its second table's functions on their own; voice guidance is one of them.
        val s = set2()
        s.receive(message(0x07, 0x00, 0x01, 0x45, 0x00, table = 2))
        assertEquals(setOf(0x45), s.functions2)
        assertEquals(listOf(out(0x46, 0x03, table = 2)), s.takeOutbox())
        s.receive(message(0x47, 0x03, 0x00, table = 2))
        assertEquals(true, (setting(s, "voice_guidance") as Setting.Toggle).on, "0 is on")
        assertEquals(listOf(out(0x48, 0x03, 0x01, table = 2)), s.change(SettingChange.Toggle("voice_guidance", false)))

        // The language-switch type sends the language back with the switch.
        val l = set2()
        l.receive(message(0x07, 0x00, 0x01, 0x44, 0x00, table = 2))
        assertEquals(listOf(out(0x46, 0x02, table = 2)), l.takeOutbox())
        l.receive(message(0x47, 0x02, 0x00, 0x05, table = 2))
        assertEquals(listOf(out(0x48, 0x02, 0x01, 0x05, table = 2)), l.change(SettingChange.Toggle("voice_guidance", false)))

        // The MTK types: on and off alone, though the reply of type 1 also holds the language.
        val m = set2()
        m.receive(message(0x07, 0x00, 0x02, 0x42, 0x00, 0x43, 0x00, table = 2))
        // Function 0x43 is the five-step volume (type 0x21), which is read too.
        assertEquals(listOf(out(0x46, 0x01, table = 2), out(0x46, 0x21, table = 2)), m.takeOutbox())
        m.receive(message(0x47, 0x01, 0x01, 0x02, table = 2))
        assertEquals(false, (setting(m, "voice_guidance") as Setting.Toggle).on)
        assertEquals(listOf(out(0x48, 0x01, 0x00, table = 2)), m.change(SettingChange.Toggle("voice_guidance", true)))
        // The volume: -2 to 2 as a signed byte; a write adds 0 to play a sample (Sony's app's feedback sound).
        m.receive(message(0x47, 0x21, 0xFF, table = 2))
        assertEquals(-1, (setting(m, "voice_guidance_volume") as Setting.Level).value)
        assertEquals(listOf(out(0x48, 0x21, 0x02, 0x00, table = 2)), m.change(SettingChange.Level("voice_guidance_volume", 2)))
    }

    @Test
    fun set2SecondTableSwitchesAndVolumeLimit() {
        // Table 2's functions: standby 0x20, caring charge 0x22, volume limit 0x55, auto volume 0xF3 and 0xF4 (Sony's app: Power, System and SafeListening types).
        val s = set2()
        s.receive(message(0x07, 0x00, 0x05, 0x20, 0x00, 0x22, 0x00, 0x55, 0x00, 0xF3, 0x00, 0xF4, 0x00, table = 2))
        val reads = s.takeOutbox()
        assertTrue(out(0x26, 0x00, table = 2) in reads, "standby's read")
        assertTrue(out(0x26, 0x01, table = 2) in reads, "caring charge's read")
        assertTrue(out(0xF6, 0x03, table = 2) in reads, "auto volume optimizer's read")
        assertTrue(out(0xF6, 0x04, table = 2) in reads, "limited auto volume's read")
        assertTrue(out(0x56, 0x05, table = 2) in reads, "volume limit's read")
        s.receive(message(0x27, 0x00, 0x00, table = 2))
        assertEquals(true, (setting(s, "auto_standby") as Setting.Toggle).on, "0 is on")
        assertEquals(listOf(out(0x28, 0x00, 0x01, table = 2)), s.change(SettingChange.Toggle("auto_standby", false)))
        s.receive(message(0xF7, 0x04, 0x01, table = 2))
        assertEquals(listOf(out(0xF8, 0x04, 0x00, table = 2)), s.change(SettingChange.Toggle("auto_volume_limited", true)))
        // The limit: a step 0 to 4, shown 1 to 5.
        s.receive(message(0x57, 0x05, 0x02, table = 2))
        assertEquals(3, (setting(s, "max_volume_limit") as Setting.Level).value)
        assertEquals(listOf(out(0x58, 0x05, 0x04, table = 2)), s.change(SettingChange.Level("max_volume_limit", 5)))
    }

    @Test
    fun theLeftRightBalanceCorrectionIsAnEqEbbSwitch() {
        // Function 0x5A; EQEBB type 0x50 (Sony's KMP code): on 0, off 1, off and never set up 2.
        val s = set2()
        s.receive(message(0x07, 0x00, 0x01, 0x5A, 0x00))
        assertTrue(out(0x56, 0x50) in s.takeOutbox())
        s.receive(message(0x57, 0x50, 0x02))
        assertEquals(Setting.Toggle("lr_balance_correction", false, enabled = false), setting(s, "lr_balance_correction"))
        s.receive(message(0x57, 0x50, 0x00))
        assertEquals(listOf(out(0x58, 0x50, 0x01)), s.change(SettingChange.Toggle("lr_balance_correction", false)))
    }

    @Test
    fun batterySafeModeHasAnEffectByte() {
        // Function 0x2B; power type 11 answers the switch, then whether the effect is active; a write adds 0, "do not change the effect".
        val s = set2()
        s.receive(message(0x07, 0x00, 0x01, 0x2B, 0x00))
        assertTrue(out(0x26, 0x0B) in s.takeOutbox())
        s.receive(message(0x27, 0x0B, 0x00, 0x01))
        assertEquals(true, (setting(s, "battery_safe_mode") as Setting.Toggle).on)
        assertEquals(listOf(out(0x28, 0x0B, 0x01, 0x00)), s.change(SettingChange.Toggle("battery_safe_mode", false)))
    }

    @Test
    fun set2FirstTableSwitchesFromTheirOwnTypes() {
        // Functions: caring charge 0x2C, stamina 0x2E, touch panel backlight 0x2F, auto play 0xB1.
        val s = set2()
        s.receive(message(0x07, 0x00, 0x04, 0x2C, 0x00, 0x2E, 0x00, 0x2F, 0x00, 0xB1, 0x00))
        val reads = s.takeOutbox()
        assertTrue(out(0x26, 0x0C) in reads, "caring charge's read")
        assertTrue(out(0x26, 0x0E) in reads, "stamina's read")
        assertTrue(out(0x26, 0x0F) in reads, "touch panel backlight's read")
        assertTrue(out(0xB6, 0x01) in reads, "auto play's read")
        s.receive(message(0xB7, 0x01, 0x01))
        assertEquals(false, (setting(s, "auto_play") as Setting.Toggle).on)
        assertEquals(listOf(out(0xB8, 0x01, 0x00)), s.change(SettingChange.Toggle("auto_play", true)))
        s.receive(message(0x27, 0x0F, 0x00))
        assertEquals(listOf(out(0x28, 0x0F, 0x01)), s.change(SettingChange.Toggle("touch_panel_backlight_off", false)))
    }

    @Test
    fun set2Switches() {
        val s = set2()
        // Functions: power saving (0x26), sound leakage reduction (0xE9), background music (0xE4); table 2's battery voice (0x46).
        s.receive(message(0x07, 0x00, 0x03, 0x26, 0x00, 0xE9, 0x00, 0xE4, 0x00))
        val reads = s.takeOutbox()
        assertTrue(out(0x26, 0x06) in reads, "power saving's read")
        assertTrue(out(0xE6, 0x07) in reads, "sound leakage reduction's read")
        assertTrue(out(0xE6, 0x03) in reads, "background music's read")
        s.receive(message(0x27, 0x06, 0x00))
        assertEquals(true, (setting(s, "power_saving") as Setting.Toggle).on, "0 is on")
        assertEquals(listOf(out(0x28, 0x06, 0x01)), s.change(SettingChange.Toggle("power_saving", false)))
        s.receive(message(0xE7, 0x03, 0x00, 0x02))
        assertEquals("large", (setting(s, "bgm_effect") as Setting.Choice).value)
        assertEquals(listOf(out(0xE8, 0x03, 0x01, 0x02)), s.change(SettingChange.Choice("bgm_effect", "off")))
        s.receive(message(0x07, 0x00, 0x01, 0x46, 0x00, table = 2))
        assertTrue(out(0x46, 0x30, table = 2) in s.takeOutbox(), "battery voice's read")
        s.receive(message(0x47, 0x30, 0x01, table = 2))
        assertEquals(listOf(out(0x48, 0x30, 0x00, table = 2)), s.change(SettingChange.Toggle("battery_voice", true)))
    }

    /** Issue #444: the WH-1000XM4's two-devices switch, from the capability and value its recording from Sony's app holds. */
    @Test
    fun theXm4TwoDevicesSwitchIsReadAndWrittenInSetOnesLayout() {
        val s = set1(0xD1, 0xD2)
        val title = "MULTIPOINT_SETTING".encodeToByteArray().map { it.toInt() }
        val summary = "MULTIPOINT_SETTING_SUMMARY".encodeToByteArray().map { it.toInt() }
        s.takeOutbox()
        s.receive(message(0xD1, 0xD2, 0x02, title.size, *title.toIntArray(), summary.size, *summary.toIntArray(), 0x01, 0x00))
        assertEquals(listOf(out(0xD6, 0xD2)), s.takeOutbox())
        s.receive(message(0xD7, 0xD2, 0x01, 0x01))
        assertEquals(Value.Switch(true), s.state.values[Command.MULTIPOINT])
        assertEquals(listOf(out(0xD8, 0xD2, 0x01, 0x00)), s.set(Command.MULTIPOINT, 0))
        assertEquals(Value.Switch(false), s.state.values[Command.MULTIPOINT])
    }

    @Test
    fun generalSettings() {
        val s = set2()
        // General setting 1 (function 0xD1): its description asked in English, then its value.
        s.receive(message(0x07, 0x00, 0x02, 0xD1, 0x00, 0xD2, 0x00))
        val reads = s.takeOutbox()
        assertTrue(out(0xD0, 0xD1, 0x01) in reads && out(0xD0, 0xD2, 0x01) in reads)
        val title = "MULTIPOINT_SETTING".encodeToByteArray().map { it.toInt() }
        s.receive(message(0xD1, 0xD1, 0x00, 0x01, title.size, *title.toIntArray(), 0x00))
        assertEquals(listOf(out(0xD6, 0xD1)), s.takeOutbox())
        s.receive(message(0xD7, 0xD1, 0x00, 0x00))
        assertEquals(Value.Switch(true), s.state.values[Command.MULTIPOINT], "0 is on; multipoint goes on the shared switch")
        assertEquals(listOf(out(0xD8, 0xD1, 0x00, 0x01)), s.set(Command.MULTIPOINT, 0))
        // Another, with text of its own: a row titled by it.
        val raw = "Touch".encodeToByteArray().map { it.toInt() }
        s.receive(message(0xD1, 0xD2, 0x00, 0x00, raw.size, *raw.toIntArray(), 0x00))
        s.takeOutbox()
        s.receive(message(0xD7, 0xD2, 0x00, 0x01))
        assertEquals(false, (setting(s, "sony_gs_raw:Touch") as Setting.Toggle).on)
        assertEquals(listOf(out(0xD8, 0xD2, 0x00, 0x00)), s.change(SettingChange.Toggle("sony_gs_raw:Touch", true)))
    }

    @Test
    fun ncOptimizer() {
        val s = set2()
        // The personal optimizer (0x81): a start, then the earbuds report it idle again.
        s.receive(message(0x07, 0x00, 0x01, 0x81, 0x00))
        s.takeOutbox()
        assertEquals(listOf(out(0x84, 0x01, 0x00, 0x01)), s.change(SettingChange.Press("nc_optimizer")))
        s.receive(message(0x85, 0x01, 0x00, 0x00))
        assertEquals(false, (setting(s, "nc_optimizer") as Setting.Action).active, "idle again")
    }

    @Test
    fun powerOff() {
        val s = set2()
        s.receive(message(0x07, 0x00, 0x01, 0x23, 0x00))
        assertEquals(listOf(out(0x24, 0x03, 0x01)), s.change(SettingChange.Press(PowerActions.POWER_OFF)))
    }

    @Test
    fun connectionModeBySet() {
        // Set 1: AUDIO type 1, its setting type, then sound quality (0) or a stable connection (1).
        val o = set1(SonyFunction.Set1.CONNECTION_MODE)
        assertEquals(listOf(out(0xE6, 0x01)), o.takeOutbox())
        o.receive(message(0xE7, 0x01, 0x00, 0x01))
        assertEquals(Setting.Choice("connection_priority", "stable", listOf("sound_quality", "stable")), setting(o, "connection_priority"))
        assertEquals(listOf(out(0xE8, 0x01, 0x00, 0x00)), o.change(SettingChange.Choice("connection_priority", "sound_quality")))

        // Set 2: type 2 where the earbuds also report LDAC, else 0; low latency only shows when they report it.
        val s = set2(SonyFunction.Set2.CONNECTION_MODE_SOUND_QUALITY_CONNECTION_QUALITY, SonyFunction.Set2.CONNECTION_MODE_SOUND_QUALITY_SOUND_WITH_LDAC_STATUS_QUALITY_CONNECTION_QUALITY)
        assertEquals(listOf(out(0xE6, 0x02)), s.takeOutbox())
        s.receive(message(0xE7, 0x02, 0x02))
        assertEquals(listOf("sound_quality", "stable", "low_latency"), (setting(s, "connection_priority") as Setting.Choice).options)
        assertEquals(listOf(out(0xE8, 0x02, 0x01)), s.change(SettingChange.Choice("connection_priority", "stable")))
        assertEquals("stable", (setting(s, "connection_priority") as Setting.Choice).value)
    }

    @Test
    fun theReportKeepsTheLastOfEachKind() {
        val s = set2(SonyFunction.Set2.LEFT_RIGHT_BATTERY_LEVEL_INDICATOR)
        s.receive(message(0x23, 0x01, 70, 0, 60, 0))
        s.receive(message(0x25, 0x01, 69, 0, 60, 0))
        assertArrayEquals(byteArrayOf(0x23, 0x01, 70, 0, 60, 0), s.replies["1 23 01"])
        assertArrayEquals(byteArrayOf(0x25, 0x01, 69, 0, 60, 0), s.replies["1 25 01"])
    }

    /** Every control shown from this brand's test states writes something (ShownControls.kt). */
    @Test
    fun everyShownControlWrites() {
        val every = (0x00..0xFF).toList().toIntArray()
        for ((name, make) in listOf<Pair<String, () -> SonySession>>("set 1" to { set1(*every.copyOf(100)) }, "set 2" to { set2(*every.copyOf(100)) })) {
            assertEquals(emptyList<String>(), deadControls(name, make, { it.state }, { it.groups }, { s, c, v -> s.set(c, v) }, { s, c -> s.change(c) }))
        }
    }
}

/** The codec indicator: Sound Connect's COMMON audio codec messages in set 1, and its common status of type AUDIO_CODEC in set 2. */
class SonyCodecTest {
    private fun codec(s: SonySession) = s.groups.flatMap { it.settings }.filterIsInstance<Setting.Information>().singleOrNull { it.key == "codec_in_use" }?.value

    @Test
    fun set1AsksOnlyWhereListedAndShowsTheReply() {
        val s = SonySession(1)
        s.receive(message(0x01, 0x00, 0x40, 0x10))
        s.takeOutbox()
        s.receive(message(0x07, 0x00, 0x01, SonyFunction.Set1.CODEC_INDICATOR))
        assertTrue(s.takeOutbox().any { it.table == 1 && it.payload.contentEquals(hex("18 00")) })
        assertNull(codec(s))
        s.receive(message(0x19, 0x00, 0x10))
        assertEquals("LDAC", codec(s))
        s.receive(message(0x1B, 0x00, 0x02))
        assertEquals("AAC", codec(s))
        s.receive(message(0x1B, 0x00, 0x00))
        assertNull(codec(s), "not settled")
    }

    @Test
    fun set2ReadsTheCommonStatus() {
        val s = SonySession(2)
        s.receive(message(0x01, 0x00, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00))
        s.takeOutbox()
        s.receive(message(0x07, 0x00, 0x01, SonyFunction.Set2.CODEC_INDICATOR, 0x01))
        assertTrue(s.takeOutbox().any { it.table == 1 && it.payload.contentEquals(hex("12 02")) })
        s.receive(message(0x13, 0x02, 0x30))
        assertEquals("LC3", codec(s))
        s.receive(message(0x15, 0x02, 0xFF))
        assertEquals("other", codec(s))
    }
}
