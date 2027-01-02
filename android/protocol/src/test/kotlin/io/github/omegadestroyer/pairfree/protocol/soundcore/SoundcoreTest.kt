package io.github.omegadestroyer.pairfree.protocol.soundcore

import io.github.omegadestroyer.pairfree.protocol.BatteryLevel
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun load(name: String): JsonObject = Json.parseToJsonElement(repoFile("data/soundcore/$name").readText()).jsonObject

private val vectors = load("test_vectors.json")

private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

private fun ints(o: JsonObject, key: String) = o.getValue(key).jsonArray.map { it.jsonPrimitive.int }.toIntArray()

/** The generated constants must say exactly what data/soundcore/commands.json says. */
class SoundcoreTablesTest {
    @Test
    fun commandNumbers() {
        val commands = load("commands.json").getValue("commands").jsonArray.map { it.jsonObject }
        assertTrue(commands.size >= 19)
        for (c in commands) {
            val field = SoundcoreCommand::class.java.getDeclaredField(c.str("id").uppercase())
            assertEquals(c.str("command").toInt(16), field.getInt(null), c.str("id"))
        }
        val never = commands.filter { it["never_send"]?.jsonPrimitive?.boolean == true }.map { it.str("command").toInt(16) }.toSet()
        assertEquals(never, SoundcoreCommand.NEVER_SEND)
        assertEquals(setOf(0x0581), SoundcoreCommand.NEVER_SEND)
    }
}

/** Every frame recorded from the Space A40, byte for byte (data/soundcore/test_vectors.json). */
class SoundcorePacketTest {
    private val frames = vectors.getValue("frames").jsonArray.map { it.jsonObject }

    @Test
    fun buildsEveryRecordedFrame() {
        assertEquals(57, frames.size)
        for (f in frames) {
            val command = f.str("command").toInt(16)
            val body = f.str("body").hexBytes()
            val built = if (f.str("direction") == "to_earbuds") SoundcorePacket.build(command, body) else SoundcorePacket.buildFromEarbuds(command, body)
            assertEquals(f.str("frame"), built.hex(), f.str("command"))
        }
    }

    @Test
    fun requestStateMatchesOpenScq30() {
        assertEquals("08ee00000001010a0002", SoundcorePacket.build(SoundcoreCommand.STATE).hex())
    }

    @Test
    fun parsesAStreamInPieces() {
        val incoming = frames.filter { it.str("direction") == "from_earbuds" }
        val stream = incoming.flatMap { it.str("frame").hexBytes().toList() }.toByteArray()
        val parser = SoundcoreParser()
        val got = stream.toList().chunked(7).flatMap { parser.feed(it.toByteArray()) }
        assertEquals(incoming.map { SoundcorePacket(it.str("command").toInt(16), it.str("body").hexBytes()) }, got)
        assertEquals(0, parser.rejected)
    }

    @Test
    fun dropsAPacketWithABadChecksum() {
        val good = SoundcorePacket.buildFromEarbuds(SoundcoreCommand.SURROUND_SOUND, byteArrayOf(1))
        val bad = good.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        val parser = SoundcoreParser()
        assertEquals(listOf(SoundcorePacket(SoundcoreCommand.SURROUND_SOUND, byteArrayOf(1))), parser.feed(byteArrayOf(0x55) + bad + good))
        assertEquals(1, parser.rejected)
    }
}

class A3936StateTest {
    private val case = vectors.getValue("a3936_state").jsonObject
    private val state = A3936State.parse(case.str("body").hexBytes())!!
    private val expect = case.getValue("expect").jsonObject

    @Test
    fun decodesTheRecordedState() {
        fun b(key: String) = expect.getValue(key).jsonPrimitive.boolean
        fun i(key: String) = expect.getValue(key).jsonPrimitive.int
        assertEquals(i("host_device"), state.hostDevice)
        assertEquals(b("both_connected"), state.bothConnected)
        assertEquals(i("battery_left"), state.batteryLeft)
        assertEquals(i("battery_right"), state.batteryRight)
        assertEquals(b("charging_left"), state.chargingLeft)
        assertEquals(b("charging_right"), state.chargingRight)
        assertEquals(expect.str("firmware_left"), state.firmwareLeft)
        assertEquals(expect.str("firmware_right"), state.firmwareRight)
        assertTrue(state.serialNumber.startsWith(expect.str("serial_prefix")))
        assertEquals(i("eq_preset"), state.eqPreset)
        assertEquals(i("age_range"), state.ageRange)
        assertEquals(i("sound_mode_cycle"), state.soundModeCycle)
        assertEquals(expect.str("sound_modes"), state.soundModes.hex())
        assertEquals(AmbientMode.of(i("ambient_mode")), state.ambientMode)
        assertEquals(b("touch_tone"), state.touchTone)
        assertEquals(i("case_battery"), state.caseBattery)
        assertEquals(i("color"), state.color)
        assertEquals(b("ldac"), state.ldac)
        assertEquals(b("multipoint"), state.multipoint)
        assertEquals(b("auto_power_off_enabled"), state.autoPowerOff)
        assertEquals(i("auto_power_off_index"), state.autoPowerOffIndex)
        assertEquals(b("gaming_mode"), state.gamingMode)
        assertEquals(expect.str("trailing"), state.trailing.hex())
    }

    @Test
    fun soundModeWritesMatchTheRecording() {
        // The Soundcore app turned noise cancelling on, then back to normal.
        val sent = vectors.getValue("frames").jsonArray.map { it.jsonObject }
            .filter { it.str("direction") == "to_earbuds" && it.str("command") == "0681" }.map { it.str("body") }
        assertEquals(listOf(state.soundModesWith(AmbientMode.NOISE_CANCELLING).hex(), state.soundModesWith(AmbientMode.NORMAL).hex()), sent)
    }

    @Test
    fun tooShortIsNotAState() {
        assertNull(A3936State.parse(ByteArray(A3936State.KNOWN_SIZE - 1)))
    }
}

class SoundcoreEqTest {
    @Test
    fun smoothingMatchesEveryRecordedCurve() {
        val cases = vectors.getValue("eq_smoothing").jsonArray.map { it.jsonObject }
        assertTrue(cases.size >= 4)
        for (c in cases) {
            assertEquals(c.str("smoothed"), SoundcoreEq.bytes(SoundcoreEq.smooth(ints(c, "bands_tenths"))).hex(), c.toString())
        }
    }

    @Test
    fun rebuildsEveryRecordedEqWrite() {
        val state = A3936State.parse(vectors.getValue("a3936_state").jsonObject.str("body").hexBytes())!!
        val writes = vectors.getValue("eq_writes").jsonArray.map { it.jsonObject }
        assertEquals(7, writes.size)
        for (w in writes) {
            val body = state.equalizerWrite(w.getValue("preset").jsonPrimitive.int, ints(w, "left_tenths"), ints(w, "right_tenths"))
            assertEquals(w.str("body"), body.hex())
        }
    }

    @Test
    fun byteEncoding() {
        assertEquals(0x78.toByte(), SoundcoreEq.toByte(0))
        assertEquals(0xB4.toByte(), SoundcoreEq.toByte(60))
        assertEquals(0x3C.toByte(), SoundcoreEq.toByte(-60))
        assertArrayEquals(intArrayOf(0, 60, -60), byteArrayOf(0x78, 0xB4.toByte(), 0x3C).map { SoundcoreEq.toTenths(it) }.toIntArray())
    }
}

/** The A40 on PairFree's screens, replayed from the recording. */
class SoundcoreSessionTest {
    private val frames = vectors.getValue("frames").jsonArray.map { it.jsonObject }

    private fun packet(direction: String, command: String, nth: Int = 0): SoundcorePacket =
        frames.filter { it.str("direction") == direction && it.str("command") == command }[nth]
            .let { SoundcorePacket(it.str("command").toInt(16), it.str("body").hexBytes()) }

    private fun connected(): SoundcoreSession =
        SoundcoreSession(SoundcoreSession.A3936).also { assertTrue(it.receive(packet("from_earbuds", "0101"))) }

    private fun ancNumber(name: String) = Command.ANC_MODE.labels.entries.first { it.value == name }.key

    @Test
    fun stateBecomesWhatTheScreensRead() {
        val s = connected().state
        assertEquals(100, s.batteryLeft)
        assertEquals(100, s.batteryRight)
        assertEquals(15, s.batteryCase)
        assertEquals(ancNumber("off"), s.number(Command.ANC_MODE))
        assertEquals(true, s.switch(Command.LDAC))
        assertEquals(false, s.switch(Command.MULTIPOINT))
        assertEquals(false, s.switch(Command.GAME_MODE))
        assertEquals("A3936", s.firmware?.code)
        assertEquals("06.43", s.firmware?.version)
    }

    @Test
    fun noiseModesSendWhatTheSoundcoreAppSent() {
        val session = connected()
        val anc = Command.ANC_MODE
        val sent = frames.filter { it.str("direction") == "to_earbuds" && it.str("command") == "0681" }.map { it.str("frame") }
        assertEquals(sent[0], session.set(anc, ancNumber("anc"))!!.hex())
        assertEquals(ancNumber("anc"), session.state.number(anc))
        session.receive(packet("from_earbuds", "0601", 0))
        assertEquals(sent[1], session.set(anc, ancNumber("off"))!!.hex())
        session.receive(packet("from_earbuds", "0601", 1))
        assertEquals(ancNumber("off"), session.state.number(anc))
    }

    @Test
    fun pushesUpdateTheScreens() {
        val session = connected()
        assertTrue(!session.receive(packet("from_earbuds", "0103")), "the same battery changes nothing")
        assertTrue(!session.receive(SoundcorePacket(SoundcoreCommand.SET_SOUND_MODES, ByteArray(0))), "an acknowledgement changes nothing")
        assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.BATTERY, byteArrayOf(4, 3, 50))))
        assertEquals(80, session.state.batteryLeft)
        assertEquals(60, session.state.batteryRight)
        assertEquals(50, session.state.batteryCase)
        // The earbuds report fifths, shown as bars as in the Soundcore app; the A40's case reports percent.
        assertEquals(BatteryLevel(4, 5), session.state.battery(Command.BATTERY_LEFT))
        assertEquals(BatteryLevel(3, 5), session.state.battery(Command.BATTERY_RIGHT))
        assertEquals(BatteryLevel(50), session.state.battery(Command.BATTERY_CASE))
        assertTrue(session.state.battery(Command.BATTERY_CASE)!!.isPercent)
        assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.BATTERY, byteArrayOf(-1, 3, 50))))
        assertEquals(BatteryLevel(null, 5), session.state.battery(Command.BATTERY_LEFT), "the left earbud is away")
    }

    @Test
    fun theStateGivesBatteriesInTheModelsSteps() {
        val session = connected()
        assertEquals(BatteryLevel(5, 5), session.state.battery(Command.BATTERY_LEFT), "05 in the recorded state")
        assertEquals(BatteryLevel(5, 5), session.state.battery(Command.BATTERY_RIGHT))
        assertEquals(BatteryLevel(15), session.state.battery(Command.BATTERY_CASE), "the case reads 15%")
    }

    @Test
    fun switchesAreOneByteFlags() {
        val session = connected()
        assertEquals(SoundcorePacket.build(SoundcoreCommand.GAMING_MODE, byteArrayOf(1)).hex(), session.set(Command.GAME_MODE, 1)!!.hex())
        assertEquals(SoundcorePacket.build(SoundcoreCommand.LDAC, byteArrayOf(0)).hex(), session.set(Command.LDAC, 0)!!.hex())
        assertEquals(SoundcorePacket.build(SoundcoreCommand.DUAL_CONNECTIONS_ENABLED, byteArrayOf(1)).hex(), session.set(Command.MULTIPOINT, 1)!!.hex())
        assertNull(session.set(Command.PROMPT_VOLUME, 50), "settings the A40 does not share are refused")
    }

    @Test
    fun neverBuildsANeverSendCommand() {
        val session = connected()
        for (command in Command.entries) {
            for (value in 0..2) {
                val frame = session.set(command, value) ?: continue
                val number = ((frame[5].toInt() and 0xFF) shl 8) or (frame[6].toInt() and 0xFF)
                assertTrue(number !in SoundcoreCommand.NEVER_SEND, command.name)
            }
        }
    }
}

/**
 * Every model's state layout (data/soundcore/devices.json), read from OpenSCQ30's parsers
 * (github.com/Oppzippy/OpenSCQ30, GPL-3.0-or-later) and checked against the replies in its tests.
 */
class SoundcoreLayoutTest {
    private val devices = load("devices.json").getValue("devices").jsonArray.map { it.jsonObject }
    private val replies = vectors.getValue("openscq30_states").jsonArray.map { it.jsonObject }
    private val version = Regex("""\d\d\.\d\d""")

    private fun reply(model: String, nth: Int = 0) = replies.filter { it.str("model") == model }[nth].str("body").hexBytes()

    @Test
    fun layoutsMatchDevicesJson() {
        assertEquals(devices.map { it.str("model") }, SoundcoreLayout.ALL.map { it.model })
        for (d in devices) {
            val layout = SoundcoreLayout.of(d.str("model"))!!
            val fields = d.getValue("state").jsonArray.map { f ->
                val name = f.jsonArray[0].jsonPrimitive.content
                SoundcoreField(name.removePrefix("optional:"), f.jsonArray[1].jsonPrimitive.int, name.startsWith("optional:"))
            }
            assertEquals(fields, layout.fields, layout.model)
            fun scale(key: String) = d["battery"]?.jsonObject?.get(key)?.jsonObject
                ?.let { BatteryScale(it.getValue("max").jsonPrimitive.int, it.getValue("offset").jsonPrimitive.int) }
            assertEquals(scale("earbuds"), layout.battery, layout.model)
            assertEquals(scale("case"), layout.case, layout.model)
            assertEquals(d["checksum"]?.jsonPrimitive?.boolean ?: true, layout.checksum, layout.model)
            assertEquals(d["service_uuid"]?.jsonPrimitive?.content, layout.serviceUuid, layout.model)
            val gaming = d["commands"]?.jsonObject?.get("gaming_mode")?.jsonPrimitive?.content?.toInt(16)
            assertEquals(gaming ?: SoundcoreCommand.GAMING_MODE, layout.gamingModeCommand, layout.model)
            val minFirmware = d["min_firmware"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content }.orEmpty()
            assertEquals(minFirmware, layout.minFirmware, layout.model)
            val app = d["soundcore_app"]?.jsonObject
            val lacks = app?.get("lacks")?.jsonArray.orEmpty().map { it.jsonPrimitive.content }.toSet()
            val features = d.getValue("openscq30").jsonObject.getValue("features").jsonArray + app?.get("features")?.jsonArray.orEmpty() +
                d["extra_features"]?.jsonArray.orEmpty()
            assertEquals(features.map { it.jsonPrimitive.content }.toSet() - lacks, layout.features, layout.model)
            assertEquals(d["vendor_ids"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }.toSet(), layout.vendorIds, layout.model)
        }
        assertEquals(BatteryScale(4), SoundcoreLayout.of("A3926")!!.battery, "the Soundcore app reads the A3926's levels from 0 to 4")
        assertTrue("sound_modes" !in SoundcoreLayout.of("A3926")!!.features, "the Soundcore app shows the A3926 no noise control")
        assertEquals(0x1085, SoundcoreLayout.of("A3947")!!.gamingModeCommand, "OpenSCQ30 a3947/modules/flag.rs")
        assertEquals(false, SoundcoreLayout.of("A3116")!!.checksum, "OpenSCQ30 a3116.rs: ChecksumKind::None")
        assertEquals(131, SoundcoreLayout.of("A3936")!!.minSize, "the A40's reply, as recorded")
    }

    @Test
    fun everyModelsEqualizerWrites() {
        // The Sound tab offers every model's EQ, confirmed or not: each preset and a custom curve must make a write.
        val models = SoundcoreLayout.ALL.map { it.model }.filter { SoundcoreEqSpec.of(it) != null }
        assertTrue(models.size >= 38, "models with an EQ: ${models.size}")
        for (model in models) {
            val spec = SoundcoreEqSpec.of(model)!!
            for (preset in spec.presetSet.presets) {
                val packets = SoundcoreEqualizer.write(spec, null, SoundcoreEqualizer.forPreset(spec, preset))
                assertTrue(packets.isNotEmpty() && packets.all { it.body.isNotEmpty() }, "$model ${preset.name}")
            }
            // Some models take their presets only (the P20i's set has no custom preset).
            if (spec.presetSet.customPreset == null) continue
            val custom = SoundcoreEqScreen.custom(spec, List(SoundcoreEqScreen.layout(spec).bands.size) { 0 })
            assertNotNull(custom, "$model custom")
            assertTrue(SoundcoreEqualizer.write(spec, null, custom!!).isNotEmpty(), "$model custom write")
        }
    }

    @Test
    fun readsUsersReports() {
        val reports = vectors.getValue("report_states").jsonArray.map { it.jsonObject }
        assertTrue(reports.isNotEmpty())
        for (c in reports) {
            val where = c.str("report")
            val s = SoundcoreState.parse(SoundcoreLayout.of(c.str("model"))!!, c.str("body").hexBytes())!!
            assertEquals(c.getValue("battery_left").jsonPrimitive.int, s.batteryLeft, where)
            assertEquals(c.getValue("battery_right").jsonPrimitive.int, s.batteryRight, where)
            assertEquals(c.getValue("case_battery").jsonPrimitive.int, s.batteryCase, where)
            assertEquals(c.str("firmware"), s.firmware, where)
            for ((flag, on) in c.getValue("flags").jsonObject) assertEquals(on.jsonPrimitive.boolean, s.flag(flag), "$where: $flag")
        }
    }

    /**
     * The Q21i NC's 61-byte reply (issue #22, masked digits written as 0): the vendor parser (Soundcore 5.0.35, A3004AnalysisService) reads the
     * Q20i's bytes, then the dual connections switch (packet byte 50), the colour, and the auto power off switch and index.
     */
    @Test
    fun readsTheQ21iNcReplyAsTheVendorParserDoes() {
        val body = ("02003035" + "2e3030" + "30".repeat(16) + "7e7e8c82969" + "68c6450467878" + "000000000000" + "01" + "00" + "0100" + "03" + "0403" +
            "00".repeat(13)).hexBytes()
        assertEquals(61, body.size)
        val s = SoundcoreState.parse(SoundcoreLayout.of("A300B")!!, body)!!
        assertEquals(40, s.batteryLeft)
        assertEquals("05.00", s.firmware)
        assertEquals(true, s.flag("dual_connections_enabled"))
        assertEquals("0100", s.field("auto_power_off")!!.hex())
    }

    /** A tag-length-value reply (the Liberty Buds 2, Soundcore 5.0.35's D1206AnalysisService) and the writes its own command service makes. */
    @Test
    fun readsAndWritesTheLibertyBuds2sRecords() {
        fun rec(tag: Int, vararg v: Int) = byteArrayOf(tag.toByte(), v.size.toByte()) + ByteArray(v.size) { v[it].toByte() }
        fun text(s: String) = IntArray(s.length) { s[it].code }
        var reply = rec(1, 0) + rec(2, 1) + rec(3, 0, 80) + rec(4, 1, 81) + rec(5, *text("01.23")) + rec(6, *text("01.24")) +
            rec(7, *IntArray(16) { 0x41 + it }) + rec(8, 0, 90)
        // The touch controls, records 13 to 24: the value with both earbuds in, then with one (15 is off).
        for (tag in 13..24) reply += rec(tag, tag - 13, 15)
        reply += rec(27, 0b0000_1000, 0b0000_1000, 0, 0, 1) + rec(36, 1, 2, 0) + rec(37, 0x31, 0x22) + rec(38, 3, 4) + rec(41, 1, 2, 3, 4, 5, 6)
        val session = SoundcoreSession("D1206")
        assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.STATE, reply)))
        val state = SoundcoreState.parse(SoundcoreLayout.of("D1206")!!, reply)!!
        assertEquals("0001", state.field("tws_status")!!.hex())
        assertEquals("50510001", state.field("dual_battery")!!.hex())
        assertEquals("01.23", state.firmware)
        assertEquals("5a", state.field("case_battery")!!.hex())
        assertEquals("f0f1f2f3f4f5f6f7f8f9fafb", state.field("buttons")!!.hex())
        // The noise mode block as the app's write holds it: mode, manual level << 4 | 15, hear guard, automation, wind, 0, multi-scene, 0.
        assertEquals("011f010201000300", state.field("sound_modes")!!.hex())
        assertEquals(AmbientMode.TRANSPARENCY, state.ambientMode)
        // The serial and the case's address are hidden in a report.
        val hex = state.reportHex()
        assertTrue("41 42 43" !in hex && "01 02 03 04 05 06" !in hex, hex)
        // A noise mode change writes the app's eight bytes with the mode changed.
        val anc = session.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key)!!
        assertEquals(SoundcoreCommand.SET_SOUND_MODES, ((anc[5].toInt() and 0xFF) shl 8) or (anc[6].toInt() and 0xFF))
        assertEquals("001f010201000300", anc.copyOfRange(9, anc.size - 1).hex())
        // A touch control goes as 04 8C: side, gesture, the value with both earbuds in, the value with one.
        val group = SoundcoreButtonSpec.of("D1206")!!.groups.single()
        val packet = SoundcoreButtons.set(group, state, TouchSide.LEFT, TouchPress.DOUBLE, 6)!!.packets.single()
        assertEquals(0x048C, packet.command)
        assertEquals("0000060f", packet.body.hex())
    }

    /** The Space 2 Pro's six-byte noise mode write: mode, the first level's nibbles swapped from its reply, the transparency option, automation, wind, and the second level's high nibble. */
    @Test
    fun theSpace2ProRebuildsItsNoiseModeWrite() {
        fun rec(tag: Int, vararg v: Int) = byteArrayOf(tag.toByte(), v.size.toByte()) + ByteArray(v.size) { v[it].toByte() }
        val reply = rec(1, 0) + rec(3, 0, 70) + rec(5, *"02.01".map { it.code }.toIntArray()) + rec(7, *IntArray(16) { 0x30 }) +
            rec(27, 0, 0b0000_1000) + rec(36, 2, 1, 1) + rec(37, 0x12, 0x34) + rec(39, 1, 85, 0)
        val state = SoundcoreState.parse(SoundcoreLayout.of("D1406")!!, reply)!!
        assertEquals("022101010103", state.field("sound_modes")!!.hex())
        assertEquals("015500", state.field("limit_high_volume")!!.hex())
    }

    /** The `03 8A` equalizer (Soundcore 5.0.35, `CmmBtCmdService.m6` and `j5`): each payload byte for byte, the HearID state and time passed on. */
    @Test
    fun theNormalisedEqualizerWritesTheAppsBytes() {
        fun rec(tag: Int, vararg v: Int) = byteArrayOf(tag.toByte(), v.size.toByte()) + ByteArray(v.size) { v[it].toByte() }
        fun text(s: String) = IntArray(s.length) { s[it].code }
        val reply = rec(1, 0) + rec(2, 1) + rec(5, *text("01.23")) + rec(6, *text("01.24")) + rec(11, 4, 0) + rec(51, 0, 2, 0x78, 0x56, 0x34, 0x12)
        val state = SoundcoreState.parse(SoundcoreLayout.of("D1206")!!, reply)!!
        val presets = SoundcoreNormalizedSpec.of("D1206")!!.presets(state.firmware)
        assertEquals(listOf("Soundcore Signature", "Clear Vocals", "Powerful Bass", "Soothing Calm", "Balanced"), presets.map { it.name })
        assertEquals(listOf(0, 1, 2, 3, 4), presets.map { it.command })
        val signature = SoundcoreNormalizedEqualizer.preset(presets[0], null)
        assertEquals(0x038A, signature.command)
        assertEquals("000000000000000003020000c03f0060ea453333333f01000040400000f0419a99993e010000803f000048420000803f", signature.body.hex())
        // The earbuds' HearID state and time go back as they sent them.
        assertEquals(
            "040000027856341204020000803f00c0f3450000c03f0100000040000070420000003f01000060400000ba430000803f010000404000888c450000c03f",
            SoundcoreNormalizedEqualizer.preset(presets[4], state).body.hex(),
        )
        assertEquals(4, SoundcoreNormalizedEqualizer.position(state))
        val custom = SoundcoreNormalizedEqualizer.custom(listOf(0.0, 1.0, 2.0, 3.0, -3.5, 6.0, -6.0, 0.5), null)
        assertEquals(
            "fefe0000000000000801000000000000c8423333333f010000803f000048433333333f01000000400000c8433333333f0100004040000048443333333f" +
                "01000060c00000c8443333333f010000c040000048453333333f010000c0c00000c8453333333f010000003f000048463333333f",
            custom.body.hex(),
        )
        // The Liberty 5 Pro pair's list depends on the firmware: 3.48 to 3.98, 4.48 to 4.98 and so on add Balanced and move the Signature.
        val pro = SoundcoreNormalizedSpec.of("D1203")!!
        assertEquals(listOf(0, 1, 2, 3), pro.presets("03.47").map { it.command })
        assertEquals(listOf(4, 1, 2, 3, 0), pro.presets("03.48").map { it.command })
        assertEquals(listOf(4, 1, 2, 3, 0), pro.presets("03.98").map { it.command })
        assertEquals(listOf(0, 1, 2, 3), pro.presets("03.99").map { it.command })
        assertEquals(listOf(4, 1, 2, 3, 0), pro.presets("06.60").map { it.command })
        assertEquals(listOf(0, 1, 2, 3), pro.presets(null).map { it.command })
    }

    /** The Life NC (Soundcore 5.0.35, A3201DeviceManager): its own request, no checksum, and the writes of its three settings. */
    @Test
    fun theLifeNcAsksWithItsOwnRequestAndReadsItsRows() {
        val session = SoundcoreSession("A3201")
        val request = session.requestState()
        assertEquals("08ee00000001090900", request.hex(), "the request is `01 09` with no checksum")
        val reply = byteArrayOf(4, 1, 2, 1, 10) + "1.23".encodeToByteArray() + "A3201XXXXXXXXXXX".encodeToByteArray() + "Life NC".encodeToByteArray()
        assertTrue(session.receive(SoundcorePacket(0x0109, reply)))
        assertEquals(Value.Steps(4, 5), session.state.values[Command.BATTERY_LEFT])
        val rows = session.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Toggle("sc_vibration", true), rows["sc_vibration"])
        assertEquals(Setting.Toggle("sc_max_volume_switch", true), rows["sc_max_volume_switch"])
        assertEquals(Setting.Level("sc_max_volume", 10, 0, 16), rows["sc_max_volume"])
        fun write(change: SettingChange): String { val p = session.change(change)!!.single(); return "%04x:".format(p.command) + p.body.hex() }
        assertEquals("0182:00", write(SettingChange.Toggle("sc_vibration", false)))
        assertEquals("0184:00", write(SettingChange.Toggle("sc_max_volume_switch", false)))
        assertEquals("0185:0c", write(SettingChange.Level("sc_max_volume", 12)))
        assertTrue("41 33 32 30 31" !in session.lastState!!.reportHex(), "the serial is hidden in a report")
    }

    @Test
    fun theFitTestIsOfferedWhereTheAppHasAFitTestProvider() {
        // 5.0.35: `/module_fit_test_data/provider/<model>` for these, each sending `09 01` (Cmm2BtDeviceManager.k3) and reading two codes first.
        for (model in listOf("A3937", "A3954", "A3955", "A3957", "A3958", "A3968", "D1202", "D1202C", "D1205")) {
            val session = SoundcoreSession(model)
            assertTrue(session.state.fitTest, model)
            assertEquals(1, session.startFitTest()!!.size, model)
            assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.WEAR_FIT_DETECTION, byteArrayOf(0, 3))), model)
            assertEquals(FitResult.Fit.GOOD, session.state.fit?.left, model)
            assertEquals(FitResult.Fit.NOT_FIT, session.state.fit?.right, model)
        }
    }

    @Test
    fun theAeroFit2ProShowsTheVolumeBalanceAndSpatialAudioItsAppReads() {
        // A3875AnalysisService.e1: the balance at 74 (100 plus -6..6, `z3`) and the spatial switch, effect and sound mode at 79 to 81 (index in the whole reply).
        val body = ByteArray(86)
        "01.23".encodeToByteArray().copyInto(body, 4)
        "01.23".encodeToByteArray().copyInto(body, 9)
        "A3875XXXXXXXXXXX".encodeToByteArray().copyInto(body, 14)
        body[67 - 9] = 1 // the button block's length byte (the block is dropped before the fields after it)
        body[74 - 8] = 103
        body[79 - 8] = 1; body[80 - 8] = 2; body[81 - 8] = 0
        val session = SoundcoreSession("A3875")
        assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.STATE, body)))
        val rows = session.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Level("sc_volume_balance", 3, -6, 6), rows["sc_volume_balance"])
        assertEquals(Setting.Toggle("sc_spatial_audio", true), rows["sc_spatial_audio"])
        // With it on, the mode row shows music (sound mode 0) or movie (2: `a3953_spatial_audio_mode_movie`) and writes the switch, the stored effect and the mode.
        assertEquals(Setting.Choice("sc_spatial_mode", "music", listOf("music", "movie")), session.groups.flatMap { it.settings }.first { it.key == "sc_spatial_mode" })
        val m = session.change(SettingChange.Choice("sc_spatial_mode", "movie"))!!.single()
        assertEquals("1081:010202", "%04x:".format(m.command) + m.body.hex())
        val p = session.change(SettingChange.Toggle("sc_spatial_audio", false))!!.single()
        assertEquals("1081:000202", "%04x:".format(p.command) + p.body.hex())
    }

    @Test
    fun readsEveryReplyInOpenScq30sTests() {
        assertEquals(37, replies.size)
        assertEquals(21, replies.map { it.str("model") }.toSet().size)
        for (c in replies) {
            val where = c.str("openscq30_test")
            val layout = SoundcoreLayout.of(c.str("model"))!!
            val body = c.str("body").hexBytes()
            val s = SoundcoreState.parse(layout, body)
            assertNotNull(s, where)
            s!!
            for (level in listOf(s.batteryLeft, s.batteryRight, s.batteryCase)) assertTrue(level == null || level in 0..100, where)
            assertTrue(s.batteryLeft != null || s.batteryRight != null, "one earbud at least: $where")
            if (layout.has("firmware") || layout.has("dual_firmware")) assertTrue(s.firmware?.matches(version) == true, where)
            if (layout.has("sound_modes")) assertNotNull(s.ambientMode, where)
            assertEquals(body.size, s.reportHex().split(" ").size, where)
            if (layout.has("serial")) assertTrue("XX" in s.reportHex(), "serial masked: $where")
        }
    }

    @Test
    fun aReplyWhoseLeftEarbudIsAwayTakesTheRightFirmware() {
        // OpenSCQ30 a3955.rs: the left earbud's firmware bytes are not a version.
        val s = SoundcoreState.parse(SoundcoreLayout.of("A3955")!!, reply("A3955", 1))!!
        assertEquals("01.72", s.firmware)
        assertEquals(listOf("01.72"), s.firmwares)
    }

    @Test
    fun gameModeNeedsTheFirmwareThatHasIt() {
        // OpenSCQ30 a3959.rs: the P30i has game mode from firmware 01.60 on.
        val layout = SoundcoreLayout.of("A3959")!!
        val replies = replies.filter { it.str("model") == "A3959" }.map { SoundcoreState.parse(layout, it.str("body").hexBytes())!! }
        val old = replies.single { it.firmware == "01.59" }
        assertNull(old.flag("gaming_mode"))
        assertTrue(replies.filter { it.firmware!! >= "01.60" }.all { it.flag("gaming_mode") != null })
    }

    @Test
    fun theGenericReaderReadsTheA40AsItsOwnReaderDoes() {
        val body = vectors.getValue("a3936_state").jsonObject.str("body").hexBytes()
        val own = A3936State.parse(body)!!
        val s = SoundcoreState.parse(SoundcoreLayout.of("A3936")!!, body)!!
        assertEquals(own.firmwareLeft, s.firmware)
        assertEquals(listOf(own.firmwareLeft, own.firmwareRight), s.firmwares)
        assertEquals(own.batteryLeft * 20, s.batteryLeft)
        assertEquals(own.batteryRight * 20, s.batteryRight)
        assertEquals(own.caseBattery, s.batteryCase)
        assertArrayEquals(own.soundModes, s.soundModes)
        assertEquals(own.ambientMode, s.ambientMode)
        assertEquals(own.ldac, s.flag("ldac"))
        assertEquals(own.multipoint, s.flag("dual_connections_enabled"))
        assertEquals(own.gamingMode, s.flag("gaming_mode"))
        assertEquals(own.touchTone, s.flag("touch_tone"))
    }

    @Test
    fun batteryScales() {
        assertEquals(100, BatteryScale(5).percent(5))
        assertEquals(60, BatteryScale(5).percent(3))
        assertNull(BatteryScale(5).percent(255), "an earbud that is away")
        // An offset of 1, as OpenSCQ30 reads it: 0 is the first of ten steps and 9 the last (an AeroClip's report).
        assertEquals(10, BatteryScale(10, 1).percent(0))
        assertEquals(20, BatteryScale(10, 1).percent(1))
        assertEquals(100, BatteryScale(10, 1).percent(9))
        assertNull(BatteryScale(10, 1).percent(10), "above the scale")
        // Any number of steps: the reading keeps them, and only 100 is a percentage.
        assertEquals(BatteryLevel(3, 5), BatteryScale(5).reading(3))
        assertEquals(BatteryLevel(6, 7), BatteryScale(7).reading(6))
        assertEquals(BatteryLevel(10, 10), BatteryScale(10, 1).reading(9))
        assertEquals(BatteryLevel(1, 10), BatteryScale(10, 1).reading(0))
        assertEquals(BatteryLevel(null, 10), BatteryScale(10, 1).reading(255), "an earbud that is away")
        assertEquals(BatteryLevel(null, 5), BatteryScale(5).reading(null))
        assertTrue(!BatteryScale(5).reading(3).isPercent)
        assertTrue(BatteryScale(100).reading(42).isPercent)
        assertEquals(85, BatteryLevel(6, 7).percent)
    }
}

/** Other models on PairFree's screens, from the replies in OpenSCQ30's tests. */
class SoundcoreModelSessionTest {
    private val replies = vectors.getValue("openscq30_states").jsonArray.map { it.jsonObject }

    private fun connected(model: String, nth: Int = 0): SoundcoreSession {
        val body = replies.filter { it.str("model") == model }[nth].str("body").hexBytes()
        return SoundcoreSession(model).also { assertTrue(it.receive(SoundcorePacket(SoundcoreCommand.STATE, body)), model) }
    }

    @Test
    fun everyReplyReachesTheScreens() {
        for (c in replies) {
            val model = c.str("model")
            val session = SoundcoreSession(model)
            assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.STATE, c.str("body").hexBytes())), c.str("openscq30_test"))
            assertEquals(model, session.state.firmware?.code)
        }
    }

    @Test
    fun liberty4NcHasLdacAndItsOwnGameModeCommand() {
        val session = connected("A3947")
        val s = session.state
        assertEquals(40, s.batteryLeft)
        assertEquals(80, s.batteryRight)
        assertEquals(40, s.batteryCase)
        assertEquals("05.88", s.firmware?.version)
        assertEquals(false, s.switch(Command.GAME_MODE))
        // The app's sound quality screen (A3947MoreActivity, A3952SoundQualityActivity) writes LDAC as `01 FF`; its state byte follows the wear detection byte.
        assertNotNull(s.switch(Command.LDAC), "the Liberty 4 NC has LDAC")
        assertEquals(SoundcorePacket.build(SoundcoreCommand.LDAC, byteArrayOf(1)).hex(), session.set(Command.LDAC, 1)!!.hex())
        assertEquals(SoundcorePacket.build(0x1085, byteArrayOf(1)).hex(), session.set(Command.GAME_MODE, 1)!!.hex())
    }

    /** A Liberty 4 NC's own reply (data/soundcore/reports/A3947_04.88.txt, issue #164, serial zeroed): 159 bytes, one more than the layout names. */
    @Test
    fun liberty4NcReadsItsOwnReplyWithTheTrailingByte() {
        val session = SoundcoreSession("A3947")
        val body = "00 01 05 04 00 00 30 34 2e 38 38 30 34 2e 38 38 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 30 31 2e 32 39 0a 00 78 78 78 78 78 78 78 78 78 78 ff ff ff ff ff ff ff ff ff ff 01 01 79 75 74 78 89 92 93 96 3c 3c 79 75 74 78 89 92 93 96 3c 3c 65 0c 70 55 02 79 75 74 78 89 92 93 96 3c 3c 79 75 74 78 89 92 93 96 3c 3c 11 00 12 11 66 11 66 11 32 11 33 11 44 11 44 00 ff 00 ff 37 02 50 00 01 01 01 02 00 00 00 00 ff 01 04 64 01 00 00 01 00 00 01 00 00 5a 01 01 01 01 02 01 01 ff".replace(" ", "").hexBytes()
        assertEquals(159, body.size)
        assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.STATE, body)))
        val s = session.state
        assertEquals("04.88", s.firmware?.version)
        assertEquals(100, s.batteryLeft)
        assertEquals(80, s.batteryRight)
        assertEquals(80, s.batteryCase)
        val rows = session.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Toggle("sc_low_battery_prompt", true), rows["sc_low_battery_prompt"], "firmware 04.88 offers the low battery prompt")
        // The same reply: LDAC is off (byte 146, the app's `A3947AnalysisService` reads it after the wear detection byte), two devices on (147, not offered by the app).
        assertEquals(false, s.switch(Command.LDAC), "the Liberty 4 NC's LDAC is read from its own reply")
        assertEquals(SoundcorePacket.build(SoundcoreCommand.LDAC, byteArrayOf(1)).hex(), session.set(Command.LDAC, 1)!!.hex())
        // The app greys game mode out with LDAC on (`A3947MoreActivity`): PairFree does as well.
        assertEquals(setOf(Command.GAME_MODE), SoundcoreModels.model("A3947")!!.ldacExcludes)
    }

    /** The Liberty Air 2 Pro and the other models the A3951 manager serves read LDAC from a reply of its own (`01 7F`), which they send only when the firmware has LDAC. */
    @Test
    fun theA3951FamilyAsksForLdacAndWritesItAsTheOtherModelsDo() {
        for (model in listOf("A3930", "A3951")) {
            val session = SoundcoreSession(model)
            assertTrue(session.requestLists().any { it.hex() == SoundcorePacket.build(SoundcoreCommand.LDAC_STATE).hex() }, "$model asks `01 7F`")
            // The app has no test reply for these models, so the state is a block of zeros as long as the layout reads.
            val body = ByteArray(200)
            // The reply may come before the state or after it.
            session.receive(SoundcorePacket(SoundcoreCommand.LDAC_STATE, byteArrayOf(1)))
            assertNull(session.set(Command.LDAC, 0), "$model: nothing to write before the state")
            assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.STATE, body)), model)
            assertEquals(true, session.state.switch(Command.LDAC), "$model: LDAC on, as `01 7F` said")
            assertEquals(SoundcorePacket.build(SoundcoreCommand.LDAC, byteArrayOf(0)).hex(), session.set(Command.LDAC, 0)!!.hex(), model)
            session.receive(SoundcorePacket(SoundcoreCommand.LDAC_STATE, byteArrayOf(0)))
            assertEquals(false, session.state.switch(Command.LDAC), model)
            // The second state keeps what the reply of its own said.
            session.receive(SoundcorePacket(SoundcoreCommand.STATE, body))
            assertEquals(false, session.state.switch(Command.LDAC), "$model: kept across the next state")
        }
        // A model whose earbuds do not answer never shows the switch.
        val quiet = SoundcoreSession("A3951")
        quiet.receive(SoundcorePacket(SoundcoreCommand.STATE, ByteArray(200)))
        assertNull(quiet.state.switch(Command.LDAC))
        assertNull(quiet.set(Command.LDAC, 1))
    }

    /** The Space 2 Pro and Pro Max (D1406, D1407) read LDAC from record 27 bit 2 (`D1406AnalysisService`) and write it as the other tag-length-value models do. */
    @Test
    fun theSpace2ProReadsLdacFromRecord27() {
        fun rec(tag: Int, vararg v: Int) = byteArrayOf(tag.toByte(), v.size.toByte()) + ByteArray(v.size) { v[it].toByte() }
        for (model in listOf("D1406", "D1407")) {
            val session = SoundcoreSession(model)
            // Record 27: touch lock, game mode, LDAC (4) and two devices (8) in its first byte.
            val reply = rec(3, 0, 80) + rec(5, '0'.code, '1'.code, '.'.code, '2'.code, '3'.code) + rec(27, 0b0000_0100, 0)
            assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.STATE, reply)), model)
            assertEquals(true, session.state.switch(Command.LDAC), model)
            assertEquals(SoundcorePacket.build(SoundcoreCommand.FUNCTION_SWITCH, byteArrayOf(2, 0)).hex(), session.set(Command.LDAC, 0)!!.hex(), model)
        }
    }

    @Test
    fun headphonesHaveOneBattery() {
        val s = connected("A3005").state
        // 7 in OpenSCQ30's test reply, which with its level_offset of 1 is 8 of 10.
        assertEquals(80, s.batteryLeft)
        assertNull(s.values[Command.BATTERY_RIGHT])
        assertNull(s.values[Command.BATTERY_CASE])
        assertEquals(true, s.switch(Command.MULTIPOINT))
    }

    @Test
    fun theCaseInABatteryUpdateIsReadOnlyOnTheA40() {
        val session = connected("A3947")
        assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.BATTERY, byteArrayOf(5, 5, 1))))
        assertEquals(100, session.state.batteryLeft)
        assertEquals(40, session.state.batteryCase, "unchanged: OpenSCQ30 does not name the third byte")
    }

    @Test
    fun oldP30iFirmwareHasNoGameMode() {
        val layout = SoundcoreLayout.of("A3959")!!
        val nth = replies.filter { it.str("model") == "A3959" }
            .indexOfFirst { SoundcoreState.parse(layout, it.str("body").hexBytes())!!.firmware == "01.59" }
        val session = connected("A3959", nth)
        assertNull(session.state.values[Command.GAME_MODE])
        assertNull(session.set(Command.GAME_MODE, 1))
    }

    @Test
    fun theMotionPlusSendsNoChecksum() {
        // OpenSCQ30 a3116.rs: ChecksumKind::None, and the length leaves the checksum out.
        val session = SoundcoreSession("A3116")
        assertEquals("08ee00000001010900", session.requestState().hex())
        val body = replies.first { it.str("model") == "A3116" }.str("body").hexBytes()
        val parser = SoundcoreParser(checksum = false)
        val packets = parser.feed(SoundcorePacket.buildFromEarbuds(SoundcoreCommand.STATE, body, checksum = false))
        assertEquals(listOf(SoundcorePacket(SoundcoreCommand.STATE, body)), packets)
        assertTrue(session.receive(packets.single()))
        assertEquals(100, session.state.batteryLeft)
    }

    @Test
    fun nothingIsSentBeforeTheFirstState() {
        val session = SoundcoreSession("A3947")
        for (command in listOf(Command.ANC_MODE, Command.GAME_MODE, Command.LDAC, Command.MULTIPOINT)) assertNull(session.set(command, 1))
    }

    /**
     * The Liberty 4 Pro (pull request 42 by Onlineraider, corrected against the 5.0.35 app's parser and OpenSCQ30): the state of
     * OpenSCQ30's test reply, and each write it takes, byte for byte.
     */
    @Test
    fun liberty4ProReadsAndWritesItsRows() {
        val session = connected("A3954")
        val rows = session.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Choice("a3954_ambient_mode", "normal", listOf("transparency", "normal", "anc", "airplane")), rows["a3954_ambient_mode"])
        assertTrue("a3954_anc_strength" !in rows && "a3954_transparency_strength" !in rows, "the middle of the slider has no strength")
        assertEquals(Setting.Toggle("a3954_wind_noise", false), rows["a3954_wind_noise"])
        assertEquals(Setting.Choice("a3954_easy_chat_wait", "5s", listOf("5s", "10s", "15s")), rows["a3954_easy_chat_wait"])
        assertEquals(Setting.Choice("a3954_auto_power_off_duration", "10", listOf("off", "10", "20", "30", "60")), rows["a3954_auto_power_off_duration"])
        assertEquals(Setting.Level("a3954_volume_limit_db", 95, 75, 100), rows["a3954_volume_limit_db"])
        // The shared switches are not shown twice.
        assertTrue(rows.keys.none { it.startsWith("a3954_") && (it.contains("wearing") || it.contains("low_battery") || it.contains("leak")) })
        assertNotNull(rows["sc_wearing_detection"])

        fun body(change: SettingChange): String { val p = session.change(change)!!.single(); return "%04x:".format(p.command) + p.body.hex() }
        // Noise cancelling is the high half of the slider and transparency the low half, as a real pair takes them (issue #50); the
        // app writes five bytes (the last is 0xFF).
        assertEquals("0681:00070000", body(SettingChange.Choice("a3954_ambient_mode", "anc")))
        assertEquals("0681:00080000", body(SettingChange.Level("a3954_anc_strength", 2)))
        assertEquals("0681:01050000", body(SettingChange.Choice("a3954_ambient_mode", "transparency")))
        assertEquals("0681:01010000", body(SettingChange.Level("a3954_transparency_strength", 5)))
        assertEquals("0681:01010001", body(SettingChange.Toggle("a3954_wind_noise", true)))
        val frame = session.frames(session.change(SettingChange.Toggle("a3954_wind_noise", true))!!).single()
        assertEquals("01010001ff", frame.copyOfRange(9, 14).hex(), "the app's fifth byte")
        // The level row stays while its mode is on, whatever slider the earbuds report (issue #50: it vanished when they moved it).
        fun level(key: String) = session.groups.flatMap { it.settings }.firstOrNull { it.key == key }
        assertEquals(Setting.Level("a3954_transparency_strength", 5, 1, 5), level("a3954_transparency_strength"))
        session.receive(SoundcorePacket(SoundcoreCommand.SOUND_MODES, byteArrayOf(1, 9, 0, 0)))
        assertNotNull(level("a3954_transparency_strength"), "shown even with the slider on the other side")
        session.receive(SoundcorePacket(SoundcoreCommand.SOUND_MODES, byteArrayOf(1, 3, 0, 0)))
        assertEquals(Setting.Level("a3954_transparency_strength", 3, 1, 5), level("a3954_transparency_strength"))
        // The limit goes with its third byte as reported; the switch and the wait time keep the byte next to them.
        assertEquals("2082:015500", body(SettingChange.Level("a3954_volume_limit_db", 85)))
        assertEquals("2082:005500", body(SettingChange.Toggle("a3954_volume_limit", false)))
        assertEquals("109d:0001", body(SettingChange.Choice("a3954_easy_chat_wait", "10s")))
        assertEquals("109d:0101", body(SettingChange.Toggle("a3954_easy_chat", true)))
        assertEquals("1081:010200", body(SettingChange.Choice("a3954_spatial_mode", "head_tracking")))
        assertEquals("1081:010103", body(SettingChange.Choice("a3954_spatial_mode", "gaming")))
        assertEquals("0787:00010000", body(SettingChange.Toggle("a3954_case_camera", true)))
        assertEquals("078a:00", body(SettingChange.Choice("a3954_case_language", "Japanese")))
        assertEquals("0186:0101", body(SettingChange.Choice("a3954_auto_power_off_duration", "20")))
        assertEquals("0181:01", body(SettingChange.Toggle("sc_wearing_detection", true)))
        assertNull(session.change(SettingChange.Level("a3954_anc_strength", 3)), "a strength only in its own mode")
    }

    /**
     * The A3951 family's noise control sub-modes (Soundcore 2.9.9 and 5.0.35, `A3951DeviceManager` and `A3951AmbientModel.getAmbientSoundParam`): the
     * Life Tune's reply from issue #219 (`00 00 01 00`: noise cancelling, transport), the scenes written in byte 1 with the other bytes as reported.
     */
    @Test
    fun theA3951FamilyReadsAndWritesItsNoiseSubModes() {
        val report = vectors.getValue("a3029_report").jsonObject
        fun session(model: String, body: ByteArray) = SoundcoreSession(model).also { assertTrue(it.receive(SoundcorePacket(SoundcoreCommand.STATE, body))) }
        fun SoundcoreSession.rows() = groups.flatMap { it.settings }.associateBy { it.key }
        fun SoundcoreSession.body(change: SettingChange): String { val p = change(change)!!.single(); return "%04x:".format(p.command) + p.body.hex() }
        fun SoundcoreSession.notice(hex: String) = receive(SoundcorePacket(SoundcoreCommand.SOUND_MODES, hex.hexBytes()))

        val tune = session("A3029", report.str("body").hexBytes())
        assertEquals(report.str("sound_modes"), SoundcoreState.parse(SoundcoreLayout.of("A3029")!!, report.str("body").hexBytes())!!.soundModes!!.hex())
        assertEquals(Setting.Choice("sc_anc_scene", "transport", listOf("transport", "outdoor", "indoor")), tune.rows()["sc_anc_scene"])
        assertNull(tune.rows()["sc_transparency_kind"], "the Life Tune has no transparency kinds (mHasTransSubItem)")
        assertNull(tune.rows()["sc_anc_custom_level"])
        assertEquals("0681:00010100", tune.body(SettingChange.Choice("sc_anc_scene", "outdoor")))
        assertEquals("0681:00020100", tune.body(SettingChange.Choice("sc_anc_scene", "indoor")))
        assertNull(tune.change(SettingChange.Choice("sc_anc_scene", "custom")), "custom is the Liberty Air 2 Pro's alone")
        // The mode keeps the scene: the app's noise cancelling button sends the scene last chosen.
        val anc = Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key
        assertEquals("00020100", tune.set(Command.ANC_MODE, anc)!!.copyOfRange(9, 13).hex())
        tune.notice("02020100")
        assertNull(tune.rows()["sc_anc_scene"], "no scene outside noise cancelling")

        // The Life Q20 and Life Q20+ have the modes without the scenes (the app passes false for mHasAncSubItem).
        for (model in listOf("A3025", "A3045")) assertNull(session(model, report.str("body").hexBytes()).rows()["sc_anc_scene"], model)

        // The Life Dot 2 NC: scenes and transparency kinds (byte 2: 0 fully transparent, 1 vocal mode).
        val air = session("A3931", ByteArray(36).plus("01000100".hexBytes()).plus(ByteArray(4)))
        assertEquals(Setting.Choice("sc_transparency_kind", "vocal", listOf("full", "vocal")), air.rows()["sc_transparency_kind"])
        assertEquals("0681:01000000", air.body(SettingChange.Choice("sc_transparency_kind", "full")))

        // The Liberty Air 2 Pro: custom noise cancelling (scene 3) with its level 0 to 10 in byte 3.
        val pro = session("A3951", ByteArray(77).plus("00030005".hexBytes()).plus(ByteArray(3)))
        assertEquals(Setting.Choice("sc_anc_scene", "custom", listOf("transport", "outdoor", "indoor", "custom")), pro.rows()["sc_anc_scene"])
        assertEquals(Setting.Level("sc_anc_custom_level", 5, 0, 10), pro.rows()["sc_anc_custom_level"])
        assertEquals("0681:00030008", pro.body(SettingChange.Level("sc_anc_custom_level", 8)))
        assertEquals("0681:00000008", pro.body(SettingChange.Choice("sc_anc_scene", "transport")))
    }

    /** A P30i / R50i NC recorded from the official app (issue #45): its state, and the seven-byte sound modes writes it sent. */
    @Test
    fun theP30iFamilyReadsAndWritesItsNoiseControl() {
        val state = "0001070" + "6ffff30312e363530312e" + "30".repeat(18) + "fefeb4647d82879687967878" + "00".repeat(10) + "0a" + "ffff636fffff4444" + "35" +
            "02510001" + "00ff00" + "31" + "01" + "00" + "00" + "0102" + "01" + "00" + "00".repeat(12)
        val session = SoundcoreSession("A3959").also { assertTrue(it.receive(SoundcorePacket(SoundcoreCommand.STATE, state.hexBytes()))) }
        fun rows() = session.groups.flatMap { it.settings }.associateBy { it.key }
        fun notice(hex: String) = session.receive(SoundcorePacket(SoundcoreCommand.SOUND_MODES, hex.hexBytes()))
        fun body(change: SettingChange): String { val p = session.change(change)!!.single(); return "%04x:".format(p.command) + p.body.hex() }

        // Normal mode: no noise cancelling rows, the power-off duration instead of a bare switch, and surround sound.
        assertTrue(rows().keys.none { it.startsWith("a3959_") })
        assertEquals(Setting.Choice("a3954_auto_power_off_duration", "30", listOf("off", "10", "20", "30", "60")), rows()["a3954_auto_power_off_duration"])
        assertNull(rows()["sc_auto_power_off"])
        assertEquals(Setting.Toggle("sc_surround_sound", false), rows()["sc_surround_sound"])
        // The official app writes the unset sensitivity byte as 0 where the earbuds report 0xFF.
        val frame = session.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key)!!
        assertEquals("00510001000000", frame.copyOfRange(9, 16).hex())

        notice("00550000000000")
        assertEquals(Setting.Choice("a3959_nc_mode", "manual", listOf("manual", "adaptive", "multi_scene")), rows()["a3959_nc_mode"])
        assertEquals(Setting.Level("a3959_manual_strength", 5, 1, 5), rows()["a3959_manual_strength"])
        assertEquals(Setting.Toggle("a3959_wind_noise", false), rows()["a3959_wind_noise"])
        assertEquals("0681:00450000000000", body(SettingChange.Level("a3959_manual_strength", 4)))
        notice("00550000000000")
        assertEquals("0681:00550001000000", body(SettingChange.Choice("a3959_nc_mode", "adaptive")))
        notice("00550000000000")
        assertEquals("0681:00550000010000", body(SettingChange.Toggle("a3959_wind_noise", true)))

        notice("00550001000000")
        assertEquals(Setting.Information("a3959_adaptive_level", "5/5"), rows()["a3959_adaptive_level"])
        // No sensitivity slider: the official app's byte 5 is the environment detection switch, which the earbuds keep as 1 or 0 and the app writes back so.
        assertNull(rows()["a3959_sensitivity"])
        notice("00550001000100")
        assertEquals("0681:00550001000100", body(SettingChange.Choice("a3959_nc_mode", "adaptive")))
        notice("00550001000700")
        assertEquals("0681:00550001000000", body(SettingChange.Choice("a3959_nc_mode", "adaptive")))
        notice("00550001000000")
        assertEquals("0681:00550002000000", body(SettingChange.Choice("a3959_nc_mode", "multi_scene")))

        notice("00550002000000")
        assertEquals(Setting.Choice("a3959_scene", "transport", listOf("transport", "outdoor", "indoor")), rows()["a3959_scene"])
        assertEquals("0681:00550002000001", body(SettingChange.Choice("a3959_scene", "outdoor")))
        notice("00550002000000")
        assertEquals("0681:00550002000002", body(SettingChange.Choice("a3959_scene", "indoor")))

        // Transparency has wind noise but no noise cancelling kind; the "wind detected" bit is the earbuds' own and never goes back (the app writes the switch alone).
        notice("01550001020000")
        assertNull(rows()["a3959_wind_detected"])
        assertNull(rows()["a3959_nc_mode"])
        assertEquals("0681:01550001010000", body(SettingChange.Toggle("a3959_wind_noise", true)))

        assertEquals("0186:0101", body(SettingChange.Choice("a3954_auto_power_off_duration", "20")))
        assertEquals("0186:0001", body(SettingChange.Choice("a3954_auto_power_off_duration", "off")))
        assertEquals("0286:01", body(SettingChange.Toggle("sc_surround_sound", true)))
        assertEquals("0901", session.startFitTest()!!.single().copyOfRange(5, 7).hex(), "the fit test the official app runs")
    }

    /** The P31i and R60i NC's eight-byte block, read from Soundcore 5.0.35 (`D1202AnalysisService.y3`, `D1202CmdService.M0`): the same ANC page as the P30i's. */
    @Test
    fun theP31iFamilyReadsAndWritesItsNoiseControlAsTheOfficialAppDoes() {
        // The state's fields up to the sound mode block are 119 bytes (data/soundcore/devices.json), then the block, then 12 bytes.
        fun state(modes: String) = "00".repeat(119) + modes + "00".repeat(13)
        val session = SoundcoreSession("D1202").also { assertTrue(it.receive(SoundcorePacket(SoundcoreCommand.STATE, state("00550001000000ff").hexBytes()))) }
        fun rows() = session.groups.flatMap { it.settings }.associateBy { it.key }
        fun notice(hex: String) = session.receive(SoundcorePacket(SoundcoreCommand.SOUND_MODES, hex.hexBytes()))
        fun body(change: SettingChange): String { val p = session.change(change)!!.single(); return "%04x:".format(p.command) + p.body.hex() }

        assertEquals(Setting.Choice("a3959_nc_mode", "adaptive", listOf("manual", "adaptive", "multi_scene")), rows()["a3959_nc_mode"])
        assertNull(rows()["a3959_sensitivity"])
        assertNull(rows()["a3959_wind_detected"])
        // Side tone (byte 2) goes back as 1 or 0, the wind byte as the suppression switch alone, the sensitivity (5) and real-time adaptive (7) bytes as reported.
        notice("0055010103040200")
        assertEquals("0681:0055010001040200", body(SettingChange.Choice("a3959_nc_mode", "manual")))
        notice("0055010103040200")
        assertEquals("0681:0055010101040200", body(SettingChange.Toggle("a3959_wind_noise", true)))
        notice("0055020103040200")
        assertEquals("0681:0055000001040200", body(SettingChange.Choice("a3959_nc_mode", "manual")))
    }
}

/**
 * Every model's EQ (data/soundcore/devices.json eq, eq_presets.json), checked against OpenSCQ30's EQ
 * tests (github.com/Oppzippy/OpenSCQ30, GPL-3.0-or-later) and the Space A40's recorded writes.
 */
class SoundcoreEqualizerTest {
    private val devices = load("devices.json").getValue("devices").jsonArray.map { it.jsonObject }
    private val presetSets = load("eq_presets.json").getValue("sets").jsonObject

    private fun packets(list: List<SoundcorePacket>) = list.map { "%04x".format(it.command) to it.body.hex() }

    private fun values(e: kotlinx.serialization.json.JsonElement?): IntArray? =
        if (e == null || e is kotlinx.serialization.json.JsonNull) null else e.jsonArray.map { it.jsonPrimitive.int }.toIntArray()

    @Test
    fun specsMatchTheData() {
        val withEq = devices.filter { "eq" in it }
        assertEquals(withEq.map { it.str("model") }, SoundcoreEqSpec.ALL.map { it.model })
        assertEquals(70, withEq.size, "every model PairFree reads but the Sleep A30 and the AeroClip, plus the C40i, the V40i, the A30i, the Life Note C, the R50i VI, the P41i, the Sport X10, the Life Q20+, the Liberty 4, the Space 2 and thirteen more read from the app 2026-11-27")
        for (d in withEq) {
            val eq = d.getValue("eq").jsonObject
            val spec = SoundcoreEqSpec.of(d.str("model"))!!
            assertEquals(eq.str("write"), spec.write, spec.model)
            assertEquals(eq.getValue("channels").jsonPrimitive.int, spec.channels, spec.model)
            assertEquals(eq.getValue("bands").jsonPrimitive.int, spec.bands, spec.model)
            assertEquals(eq.str("presets"), spec.presets, spec.model)
            val set = presetSets.getValue(spec.presets).jsonObject
            assertEquals(set.getValue("presets").jsonArray.size, spec.presetSet.presets.size, spec.model)
            assertTrue(spec.presetSet.presets.isNotEmpty(), spec.model)
            // the EQ field in the state layout has room for what the spec reads
            val layout = SoundcoreLayout.of(spec.model)!!
            if (!spec.presetOnly) assertEquals(spec.presetBytes + spec.stateChannels * spec.bands, layout.locate("equalizer")!!.second, spec.model)
            spec.hearId?.let { h -> assertTrue(layout.has(h.field), "${spec.model} ${h.field}") }
        }
        assertEquals(255, SoundcoreEqSpec.of("A3936")!!.gender, "the Soundcore app sends FF on the A40")
        assertTrue(!SoundcoreEqSpec.of("A3949")!!.hasCustom, "OpenSCQ30: the P20i has no custom EQ")
    }

    @Test
    fun theA3947SendsTheAgeByteItReadsOrFFWhenTheEarbudsHoldNoHearId() {
        // CmmBtCmdService.p6 (via A3947CmdService t6): gender 0 and the age range read from the status byte, or FF FF with no HearID data.
        val spec = SoundcoreEqSpec.of("A3947")!!
        val target = SoundcoreEqualizer.forPreset(spec, spec.presetSet.presets.first())
        val hearId = SoundcoreHearId(List(2) { null }, 0, 0, 0, List(2) { null })
        fun after(status: Int): String {
            val body = SoundcoreEqualizer.write(spec, target, hearId, 0, 0, status != 0xFF, null, status).single().body
            return body.copyOfRange(2 + 2 + spec.channels * spec.bands, 2 + 2 + spec.channels * spec.bands + 3).hex()
        }
        assertEquals("ffff00", after(0xFF))
        assertEquals("ffff00", after(0xFE))
        assertEquals("003000", after(0x30))
    }

    @Test
    fun theA3040WritesAPlainCurveWhenTheEarbudsHoldNoCustomHearId() {
        // A3040CmdService.j5: without custom HearID values the app sends 02 83, the preset, the curve and the corrected curve (22 bytes).
        val spec = SoundcoreEqSpec.of("A3040")!!
        val packet = SoundcoreEqualizer.write(spec, null, SoundcoreEqualizer.forPreset(spec, spec.presetSet.presets.first())).single()
        assertEquals(0x0283, packet.command)
        assertEquals(22, packet.body.size)
    }

    @Test
    fun rebuildsOpenScq30sEqTests() {
        val cases = vectors.getValue("openscq30_eq").jsonArray.map { it.jsonObject }
        assertEquals(14, cases.size)
        assertEquals(11, cases.map { it.str("model") }.toSet().size)
        for (c in cases) {
            val where = c.str("openscq30_test")
            val spec = SoundcoreEqSpec.of(c.str("model"))!!
            val state = SoundcoreState.parse(SoundcoreLayout.of(spec.model)!!, c.str("state").hexBytes())!!
            val target = c["preset"]?.let { SoundcoreEqualizer.forPreset(spec, spec.preset(it.jsonPrimitive.content)!!) }
                ?: SoundcoreEqualizer.forCustom(spec, values(c["bands"])!!)!!
            val expected = c.getValue("packets").jsonArray.map { it.jsonObject.str("command") to it.jsonObject.str("body") }
            assertEquals(expected, packets(SoundcoreEqualizer.write(spec, state, target)), where)
        }
    }

    @Test
    fun rebuildsOpenScq30sPacketTests() {
        val cases = vectors.getValue("openscq30_eq_formats").jsonArray.map { it.jsonObject }
        assertEquals(8, cases.size)
        for (c in cases) {
            val where = c.str("openscq30_test")
            val channels = c.getValue("channels").jsonArray.map { values(it) }
            val bands = channels.first()!!.size
            val h = c["hear_id"]?.jsonObject
            val hearChannels = h?.getValue("curve")?.jsonArray?.size ?: 0
            val format = c.str("format").let { if (it == "hear_id" && c["forced"]?.jsonPrimitive?.boolean == true) "hear_id_forced" else it }
            val spec = SoundcoreEqSpec(
                "test", format, channels.size, bands, -120, 134, 1, presets = "common",
                hearId = h?.let { SoundcoreHearIdLayout("custom_hear_id", hearChannels, bands, emptyList()) },
            )
            val hearId = h?.let {
                SoundcoreHearId(
                    it.getValue("curve").jsonArray.map { v -> values(v) },
                    it.getValue("time").jsonPrimitive.content.toLong(),
                    it.getValue("type").jsonPrimitive.int,
                    it.getValue("genre").jsonPrimitive.int,
                    it.getValue("custom").jsonArray.map { v -> values(v) },
                )
            }
            val got = SoundcoreEqualizer.write(
                spec, SoundcoreEqConfig(c.getValue("preset").jsonPrimitive.int, channels), hearId,
                gender = c["gender"]?.jsonPrimitive?.int ?: 0, age = c["age"]?.jsonPrimitive?.int ?: 0,
                hearIdInitialized = true, current = null,
            ).single()
            if ("frame" in c) {
                assertEquals(c.str("frame"), SoundcorePacket.build(got.command, got.body).hex(), where)
            } else {
                assertEquals(c.str("command") to c.str("body"), "%04x".format(got.command) to got.body.hex(), where)
            }
        }
    }

    /** Issue #342: a Liberty 5 Pro's long press stored as 4 showed as "code x04". The app offers `custom_trans` (4, "Ambient Sound") on every press but the single one (`A3956DataSource.k`). */
    @Test
    fun theLibertyBuds5ProNamesTheAmbientSoundAction() {
        for (model in listOf("D1203", "D1204")) {
            val presses = SoundcoreButtonSpec.of(model)!!.groups.first().presses
            for (press in listOf(TouchPress.DOUBLE, TouchPress.TRIPLE, TouchPress.LONG)) {
                assertEquals("ambient_sound_mode", presses.getValue(press).actions.firstOrNull { it.id == 4 }?.name, "$model $press")
            }
            assertEquals(null, presses.getValue(TouchPress.SINGLE).actions.firstOrNull { it.id == 4 }, "$model single")
        }
    }

    @Test
    fun rebuildsTheA40sRecordedWrites() {
        // The Soundcore app's own writes, recorded from the owner's Space A40.
        val spec = SoundcoreEqSpec.of("A3936")!!
        val state = SoundcoreState.parse(SoundcoreLayout.of("A3936")!!, vectors.getValue("a3936_state").jsonObject.str("body").hexBytes())!!
        val writes = vectors.getValue("eq_writes").jsonArray.map { it.jsonObject }
        assertEquals(7, writes.size)
        for (w in writes) {
            val target = SoundcoreEqConfig(w.getValue("preset").jsonPrimitive.int, listOf(ints(w, "left_tenths"), ints(w, "right_tenths")))
            assertEquals(listOf("0387" to w.str("body")), packets(SoundcoreEqualizer.write(spec, state, target)))
        }
    }

    @Test
    fun presetsAndCustomCurvesAsTheSoundcoreAppSendsThem() {
        // Recorded on the A40: a custom curve sends bands 9 and 10 as 0, Soundcore Signature sends band 10 as -12 dB.
        val spec = SoundcoreEqSpec.of("A3936")!!
        val writes = vectors.getValue("eq_writes").jsonArray.map { it.jsonObject }
        val custom = writes.first { it.getValue("preset").jsonPrimitive.int == SoundcoreEq.CUSTOM_PRESET && ints(it, "left_tenths")[0] == 60 }
        val curve = ints(custom, "left_tenths").copyOf(8)
        assertEquals(SoundcoreEqConfig(SoundcoreEq.CUSTOM_PRESET, listOf(ints(custom, "left_tenths"), ints(custom, "right_tenths"))), SoundcoreEqualizer.forCustom(spec, curve))
        val signature = writes.first { it.getValue("preset").jsonPrimitive.int == 0 }
        assertEquals(SoundcoreEqConfig(0, listOf(ints(signature, "left_tenths"), ints(signature, "right_tenths"))), SoundcoreEqualizer.forPreset(spec, spec.preset("SoundcoreSignature")!!))
    }

    @Test
    fun checkedMeansARecordingOrAnOpenScq30Test() {
        val tested = vectors.getValue("openscq30_eq").jsonArray.map { it.jsonObject.str("model") }.toSet()
        for (spec in SoundcoreEqSpec.ALL) {
            val expected = when {
                spec.model == "A3936" -> "hardware"
                // Issue #468: a recording of the Soundcore app writing the Life Note 3i (A3983), six 02 83 writes.
                spec.model == "A3983" -> "hardware"
                // Users' recordings of the Soundcore app, rebuilt in SoundcoreSleepA20Test.
                spec.model == "A6611" || spec.model == "A3004" || spec.model == "A3012" -> "recording"
                spec.model in tested -> "openscq30_tests"
                else -> null
            }
            assertEquals(expected, spec.checked, spec.model)
        }
        assertEquals(16, SoundcoreEqSpec.ALL.count { it.checked != null })
    }

    @Test
    fun theScreenWorksInWholeDb() {
        val a40 = SoundcoreEqSpec.of("A3936")!!
        val layout = SoundcoreEqScreen.layout(a40)
        assertEquals(listOf(100, 200, 400, 800, 1600, 3200, 6400, 12800), layout.bands.map { it.hz })
        assertEquals(6, layout.userRangeDb)
        assertEquals(a40.presetSet.presets.size, layout.presets.size)
        assertEquals(4.0, layout.presets.first { it.name == "Acoustic" }.bands[0].gainDb)
        // +6 dB on the first band, as recorded from the Soundcore app
        val custom = SoundcoreEqScreen.custom(a40, listOf(6, 0, 0, 0, 0, 0, 0, 0))!!
        assertEquals(listOf(60, 0, 0, 0, 0, 0, 0, 0, 0, 0), custom.channels[0]!!.toList())
        assertEquals(listOf(6, 0, 0, 0, 0, 0, 0, 0), SoundcoreEqScreen.gainsDb(a40, custom))
        assertNull(SoundcoreEqScreen.preset(a40, custom))
        assertEquals("Soundcore Signature", SoundcoreEqScreen.preset(a40, SoundcoreEqualizer.forPreset(a40, a40.presetSet.presets[0]))!!.name)
        // Models whose values are tenths of a dB take half steps: +1.5 dB is 15, and the screen's gains come back to the half dB.
        assertEquals(0.5, SoundcoreEqScreen.stepDb(a40))
        val half = SoundcoreEqScreen.custom(a40, listOf(1.5, -0.5, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0))!!
        assertEquals(listOf(15, -5, 0, 0, 0, 0, 0, 0, 0, 0), half.channels[0]!!.toList())
        assertEquals(listOf(1.5, -0.5, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0), SoundcoreEqScreen.gainsDbFine(a40, half))
        assertEquals(SoundcoreEqScreen.custom(a40, listOf(6, 0, 0, 0, 0, 0, 0, 0)), SoundcoreEqScreen.custom(a40, listOf(6.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)))
        // whole-dB models keep their own range
        assertEquals(6, SoundcoreEqScreen.layout(SoundcoreEqSpec.of("A3116")!!).userRangeDb)
        assertEquals(12, SoundcoreEqScreen.layout(SoundcoreEqSpec.of("A3909")!!).userRangeDb)
        assertNull(SoundcoreEqScreen.custom(SoundcoreEqSpec.of("A3949")!!, List(8) { 0 }), "no custom curve on the P20i")
    }

    @Test
    fun readsTheEqBackFromTheState() {
        val spec = SoundcoreEqSpec.of("A3936")!!
        val body = vectors.getValue("a3936_state").jsonObject.str("body").hexBytes()
        val own = A3936State.parse(body)!!
        val read = SoundcoreEqualizer.read(spec, SoundcoreState.parse(SoundcoreLayout.of("A3936")!!, body)!!)!!
        assertEquals(own.eqPreset, read.preset)
        // Every model with a state reply in OpenSCQ30's tests: the EQ reads, with a preset or a curve in range.
        for (c in vectors.getValue("openscq30_states").jsonArray.map { it.jsonObject }) {
            val s = SoundcoreEqSpec.of(c.str("model")) ?: continue
            val state = SoundcoreState.parse(SoundcoreLayout.of(s.model)!!, c.str("body").hexBytes())!!
            val eq = SoundcoreEqualizer.read(s, state)
            assertNotNull(eq, c.str("openscq30_test"))
            for (ch in eq!!.channels.filterNotNull()) assertTrue(ch.all { it in s.min..s.max }, c.str("openscq30_test"))
        }
    }
}

class SoundcoreModelsTest {
    @Test
    fun identifiesPairedDevices() {
        val a40 = "0cf12d31-fac3-4553-bd80-d6832e7b3936"
        val spp = "00001101-0000-1000-8000-00805f9b34fb"
        assertEquals(SoundcoreModels.Match("A3936", a40), SoundcoreModels.identify("Space A40 renamed", listOf(spp, a40)))
        assertEquals(SoundcoreModels.Match("A3947", null), SoundcoreModels.identify("soundcore liberty 4 nc", listOf(spp)))
        // A vendor service that names no known model: the name says the model, the service is still opened (as OpenSCQ30 does).
        val other = "0cf12d31-fac3-4553-bd80-d6832e7c0001"
        assertEquals(SoundcoreModels.Match("A3947", other), SoundcoreModels.identify("Soundcore Liberty 4 NC", listOf(other)))
        // Models whose service OpenSCQ30 fixes.
        assertEquals(SoundcoreModels.Match("A3930", spp), SoundcoreModels.identify("Soundcore Liberty 2 Pro+", listOf(other)))
        assertEquals(SoundcoreModels.Match("A3116", "0cf12d31-fac3-4553-bd80-d6832e7b3116"), SoundcoreModels.identify("Soundcore Motion+", emptyList()))
        // The Life A1 lists no serial service at all (issue #583); the app opens the model's own.
        assertEquals(SoundcoreModels.Match("A3927", "0cf12d31-fac3-4553-bd80-d6832e7b3927"), SoundcoreModels.identify("Soundcore Life A1", emptyList()))
        // Issue #76: the app lists the Liberty Buds 2 without the maker's word, the earbuds may carry it.
        for (name in listOf("Liberty Buds 2", "Soundcore Liberty Buds 2", "soundcore Liberty Buds 2", "Anker Liberty Buds 2", "Soundcore-Liberty Buds 2")) {
            assertEquals("D1206", SoundcoreModels.identify(name, listOf(spp))?.model, name)
        }
        assertNull(SoundcoreModels.identify("SOUNDPEATS H3", listOf(spp)))
        assertNull(SoundcoreModels.identify("", emptyList()))
    }

    @Test
    fun reportOnlyModels() {
        // Models only the Soundcore app's strings name: found by their service or name, with nothing to read but a report.
        // Every model the Soundcore app 5.0.35 registers for earbuds and headphones now has a layout: a name finds one, not a report-only entry.
        val lifeNc = "0cf12d31-fac3-4553-bd80-d6832e7b3201"
        assertEquals(SoundcoreModels.Match("A3201", lifeNc), SoundcoreModels.identify("soundcore Life NC", listOf(lifeNc)))
        assertEquals(SoundcoreModels.Match("A3201", null), SoundcoreModels.identify("Soundcore Life NC", emptyList()))
        assertTrue(SoundcoreModels.ALL.none { it.reportOnly })
        assertTrue(!SoundcoreModels.model("A3953")!!.reportOnly, "the Liberty 4 is read from Soundcore 3.3.0")
        assertTrue(!SoundcoreModels.model("A3936")!!.reportOnly)
        // A Soundcore vendor service naming a number PairFree does not know at all: report only too.
        val unknown = "0cf12d31-fac3-4553-bd80-d6832e7b9999"
        assertEquals(SoundcoreModels.Match("A9999", unknown), SoundcoreModels.identify("Some new earbuds", listOf(unknown)))
        assertTrue(SoundcoreLayout.orReportOnly("A9999").fields.isEmpty())
        // The session keeps the reply for the report, with anything that looks like a serial number masked.
        val session = SoundcoreSession("A9999")
        val serial = "9999A1B2C3D4E5F6".encodeToByteArray()
        val body = byteArrayOf(1, 1, 5, 5) + "01.23".encodeToByteArray() + serial + byteArrayOf(0x10, 0x20)
        session.receive(SoundcorePacket(SoundcoreCommand.STATE, body))
        val hex = session.lastState!!.reportHex().split(" ")
        assertEquals(body.size, hex.size)
        assertEquals(List(serial.size) { "XX" }, hex.subList(9, 9 + serial.size))
        assertEquals(listOf("01", "01", "05", "05"), hex.subList(0, 4))
    }

    @Test
    fun everyNameNamesOneModel() {
        val names = SoundcoreModels.ALL.flatMap { m -> m.names.map { it.lowercase() } }
        assertEquals(names.size, names.toSet().size)
        for (m in SoundcoreModels.ALL) for (n in m.names) assertEquals(m.code, SoundcoreModels.fromName(n))
    }

    @Test
    fun oneBatteryMeansHeadphonesOrASpeaker() {
        for (m in SoundcoreModels.ALL) {
            if (m.reportOnly) continue // no layout yet: their form comes from the Soundcore app's product names
            val layout = SoundcoreLayout.of(m.code)!!
            val twoEarbuds = layout.has("dual_battery") || layout.has("dual_battery_level")
            assertEquals(twoEarbuds, m.form == Form.EARBUDS, m.code)
        }
        assertEquals(Form.SPEAKER, SoundcoreModels.model("A3116")!!.form, "Motion+")
        assertEquals(Form.HEADPHONES, SoundcoreModels.model("A3028")!!.form, "Life Q30")
        assertEquals(Form.EARBUDS, SoundcoreModels.model("A3936")!!.form, "Space A40")
    }

    @Test
    fun everyModelCanBeRead() {
        assertEquals(SoundcoreModels.ALL.map { it.code }.toSet(), SoundcoreSession.SUPPORTED_MODELS)
    }

    @Test
    fun tableMatchesDevicesJson() {
        val devices = load("devices.json").getValue("devices").jsonArray.map { it.jsonObject }
        assertEquals(devices.map { it.str("model") }, SoundcoreModels.ALL.map { it.code })
        for (d in devices) {
            val model = SoundcoreModels.model(d.str("model"))!!
            val excludes = d["ldac_excludes"]?.jsonArray?.map { Command.valueOf(it.jsonPrimitive.content.uppercase()) }.orEmpty().toSet()
            assertEquals(excludes, model.ldacExcludes)
            assertTrue(!model.isQualcomm, "never send GAIA frames to Soundcore earbuds")
        }
        val codes = SoundcoreModels.ALL.map { it.code }.toSet()
        assertTrue(codes.containsAll(SoundcoreSession.SUPPORTED_MODELS), "a model PairFree can read is in the table")
        assertEquals(setOf(Command.MULTIPOINT), SoundcoreModels.model("A3936")!!.ldacExcludes)
    }

    @Test
    fun modelFromServiceUuid() {
        assertEquals("A3936", SoundcoreModels.fromServiceUuid("0cf12d31-fac3-4553-bd80-d6832e7b3936"))
        assertEquals("A3936", SoundcoreModels.fromServiceUuid("0CF12D31-FAC3-4553-BD80-D6832E7B3936"))
        assertEquals("A3116", SoundcoreModels.fromServiceUuid("0cf12d31-fac3-4553-bd80-d6832e7b3116"))
        assertNull(SoundcoreModels.fromServiceUuid("00001101-0000-1000-8000-00805f9b34fb"))
        assertTrue(SoundcoreModels.isVendorService("0cf12d31-fac3-4553-bd80-d6832e7b3936"))
        // Hex ids, as the Soundcore app (2.9.9) has them: a variant a model lists, else an id of its own, for a report.
        assertEquals("A3926", SoundcoreModels.fromServiceUuid("0cf12d31-fac3-4553-bd80-d6832e7b392b"))
        assertEquals("A39AC", SoundcoreModels.fromServiceUuid("0cf12d31-fac3-4553-bd80-d6832e7b39ac"))
        assertNull(SoundcoreModels.fromServiceUuid("0cf12d31-fac3-4553-bd80-d6832e7b39zz"))
        val variant = "0cf12d31-fac3-4553-bd80-d6832e7b392b"
        assertEquals(SoundcoreModels.Match("A3926", variant), SoundcoreModels.identify("Soundcore Life Dot 2S", listOf(variant)))
        val unknown = "0cf12d31-fac3-4553-bd80-d6832e7b39ac"
        assertEquals(SoundcoreModels.Match("A39AC", unknown), SoundcoreModels.identify("New earbuds", listOf(unknown)))
    }

    @Test
    fun modelsTheSoundcoreAppReadsLikeAnother() {
        // Not in OpenSCQ30: found by their service or name, with the layout of the model the Soundcore app reads them like.
        val lifeA1 = "0cf12d31-fac3-4553-bd80-d6832e7b3927"
        assertEquals(SoundcoreModels.Match("A3927", lifeA1), SoundcoreModels.identify("Soundcore Life A1", listOf(lifeA1)))
        val spp = "00001101-0000-1000-8000-00805f9b34fb"
        assertEquals(SoundcoreModels.Match("A3913", spp), SoundcoreModels.identify("Soundcore Liberty 2", emptyList()), "SPP, as the app opens")
        assertEquals(SoundcoreModels.Match("A3910", spp), SoundcoreModels.identify("Soundcore Liberty Air 2", emptyList()))
        for ((model, like) in mapOf("A3927" to "A3926", "A3982" to "A3933", "A3993" to "A3933", "A3913" to "A3909", "A3025" to "A3029")) {
            assertTrue(!SoundcoreModels.model(model)!!.reportOnly, model)
            // The 3i family's byte 137 is the two-connection switch (`A3933DeviceManager.c1`); the A3933 skips it.
            val own = SoundcoreLayout.of(model)!!.fields.map { if (it.name == "dual_connections_enabled") it.copy(name = "skip") else it }
            assertEquals(SoundcoreLayout.of(like)!!.fields, own, model)
            assertEquals(SoundcoreButtonSpec.of(like)?.groups, SoundcoreButtonSpec.of(model)?.groups, model)
        }
        assertEquals(Form.HEADPHONES, SoundcoreModels.model("A3025")!!.form, "Life Q20")
    }
}

/** Touch controls: OpenSCQ30's tests and the A40's recorded writes, rebuilt byte for byte. */
class SoundcoreButtonsTest {
    private val devices = load("devices.json").getValue("devices").jsonArray.map { it.jsonObject }
    private val actionSets = load("button_actions.json").getValue("sets").jsonObject
    private val a40Body = vectors.getValue("a3936_state").jsonObject.str("body").hexBytes()
    private val a40 = SoundcoreState.parse(SoundcoreLayout.of("A3936")!!, a40Body)!!

    private fun packets(list: List<SoundcorePacket>) = list.map { "%04x".format(it.command) to it.body.hex() }

    private fun button(name: String) =
        TouchSide.valueOf(name.substringBefore('_').uppercase()) to TouchPress.valueOf(name.substringAfter('_').uppercase())

    private fun JsonObject.bool(key: String) = getValue(key).jsonPrimitive.boolean

    /** One step of a test case: a button set to an action (null: off), or a switch. */
    private fun apply(touch: SoundcoreTouch, step: JsonObject): SoundcoreButtons.Change? = when {
        "button" in step -> {
            val (side, press) = button(step.str("button"))
            val call = step["during_call"]?.jsonPrimitive?.boolean == true
            val (group, buttons) = touch.groups.first { it.first.duringCall == call }
            val id = step["action"]?.jsonPrimitive?.contentOrNull?.let { a ->
                buttons.first { it.side == side && it.press == press }.choices.first { it.name == a }.id
            }
            touch.setButton(group, side, press, id)
        }
        "touch_tone" in step -> touch.setTouchTone(step.bool("touch_tone"))
        "touch_lock" in step -> touch.setTouchLock(step.bool("touch_lock"))
        "touch_enabled" in step -> touch.setTouchEnabled(step.bool("touch_enabled"))
        else -> error("unknown step $step")
    }

    private fun read(touch: SoundcoreTouch, name: String): TouchButton {
        val (side, press) = button(name)
        return touch.groups.filter { !it.first.duringCall }.flatMap { it.second }.first { it.side == side && it.press == press }
    }

    @Test
    fun specsMatchTheData() {
        val withButtons = devices.filter { "buttons" in it }
        assertEquals(withButtons.map { it.str("model") }, SoundcoreButtonSpec.ALL.map { it.model })
        assertEquals(59, withButtons.size)
        for (d in devices) {
            // OpenSCQ30, or for a model it lacks the Soundcore app, offers touch actions on exactly these models (the
            // A3031's state holds them, but OpenSCQ30 does not offer them), and a recording adds the Sleep A20's.
            val app = d["soundcore_app"]?.jsonObject?.get("features")?.jsonArray.orEmpty()
            val features = (d.getValue("openscq30").jsonObject.getValue("features").jsonArray + app).map { it.jsonPrimitive.content }
            val recorded = d["buttons"]?.jsonObject?.get("checked")?.jsonPrimitive?.content == "recording"
            assertEquals(features.any { it.endsWith("button_configuration") && !it.startsWith("reset") } || recorded, "buttons" in d, d.str("model"))
        }
        for (d in withButtons) {
            val spec = SoundcoreButtonSpec.of(d.str("model"))!!
            val layout = SoundcoreLayout.of(spec.model)!!
            val b = d.getValue("buttons").jsonObject
            assertEquals(b["reset"]?.jsonPrimitive?.boolean ?: false, spec.reset, spec.model)
            assertEquals(b["checked"]?.jsonPrimitive?.content, spec.checked, spec.model)
            val groups = b.getValue("groups").jsonArray.map { it.jsonObject }
            assertEquals(groups.size, spec.groups.size, spec.model)
            for ((g, json) in spec.groups.zip(groups)) {
                // A group fills its state fields exactly: a byte per enabled flag and a byte per action.
                val size = g.fields.sumOf { layout.locate(it)!!.second }
                val bytes = g.order.sumOf { (_, press) -> if (g.presses.getValue(press).enabled == ButtonByte.NONE) 1 else 2 }
                assertEquals(size, bytes, spec.model)
                assertEquals(json.getValue("order").jsonArray.size, g.order.size, spec.model)
                for ((name, p) in json.getValue("presses").jsonObject) {
                    val press = g.presses.getValue(TouchPress.valueOf(name.uppercase()))
                    val set = actionSets.getValue(p.jsonObject.str("actions")).jsonArray.map {
                        SoundcoreAction(it.jsonArray[0].jsonPrimitive.int, it.jsonArray[1].jsonPrimitive.content)
                    }
                    assertEquals(set, press.actions, spec.model)
                    assertEquals(p.jsonObject.getValue("id").jsonPrimitive.int, press.id, spec.model)
                    assertTrue(press.actions.none { it.id == 0xF }, "F means off: ${spec.model}")
                }
            }
        }
        assertEquals(0x0487, SoundcoreButtonSpec.of("A3330")!!.groups.single { it.duringCall }.actionCommand, "OpenSCQ30 a3330.rs")
    }

    @Test
    fun rebuildsOpenScq30sTests() {
        val cases = vectors.getValue("openscq30_buttons").jsonArray.map { it.jsonObject }
        // OpenSCQ30's A3947 touch lock test is left out: the Soundcore app never offers that switch (command_evidence.json, semantics).
        assertEquals(8, cases.size)
        for (c in cases) {
            val where = c.str("openscq30_test")
            var state = SoundcoreState.parse(SoundcoreLayout.of(c.str("model"))!!, c.str("state").hexBytes())!!
            for ((name, want) in c["reads"]?.jsonObject.orEmpty()) {
                val touch = SoundcoreTouch.of(state)
                when (name) {
                    "touch_tone" -> assertEquals(want.jsonPrimitive.boolean, touch.touchTone, where)
                    "touch_enabled" -> assertEquals(want.jsonPrimitive.boolean, touch.touchEnabled, where)
                    else -> {
                        val b = read(touch, name)
                        assertEquals(want.jsonPrimitive.contentOrNull, b.action?.name, "$where $name")
                        if (want.jsonPrimitive.contentOrNull == null) assertNull(b.actionId, "$where $name is off")
                    }
                }
            }
            val sent = mutableListOf<SoundcorePacket>()
            for (step in c["steps"]?.jsonArray.orEmpty().map { it.jsonObject }) {
                val change = apply(SoundcoreTouch.of(state), step)
                assertNotNull(change, "$where $step")
                sent += change!!.packets
                state = change.state
            }
            val expected = c["packets"]?.jsonArray.orEmpty().map { it.jsonObject.str("command") to it.jsonObject.str("body") }
            assertEquals(expected.sortedBy { it.toString() }, packets(sent).sortedBy { it.toString() }, "in any order: $where")
        }
    }

    @Test
    fun rebuildsTheA40sRecordedWrites() {
        val touch = SoundcoreTouch.of(a40)
        assertEquals("volume_down", read(touch, "left_single").action?.name)
        assertEquals("volume_up", read(touch, "right_single").action?.name, "on with both earbuds in (01), off with one")
        assertEquals("next_song", read(touch, "left_double").action?.name)
        assertEquals("play_pause", read(touch, "right_double").action?.name)
        assertEquals("ambient_sound_mode", read(touch, "left_long").action?.name)
        assertEquals("ambient_sound_mode", read(touch, "right_long").action?.name)
        assertEquals(false, touch.touchTone)
        assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.NORMAL), touch.noiseCycle)
        assertNull(touch.touchLock)
        assertNull(touch.touchEnabled)
        assertTrue(touch.canReset)

        var state = a40
        for (step in vectors.getValue("a3936_buttons").jsonObject.getValue("steps").jsonArray.map { it.jsonObject }) {
            val change = apply(SoundcoreTouch.of(state), step)!!
            val frames = change.packets.map { SoundcorePacket.build(it.command, it.body).hex() }
            assertEquals(step.getValue("frames").jsonArray.map { it.jsonPrimitive.content }, frames, step.toString())
            state = change.state
        }
        assertEquals(a40.field("buttons")!!.hex(), state.field("buttons")!!.hex(), "every change was undone, as in the recording")
    }

    @Test
    fun withOneEarbudInTheHighBitsApply() {
        val touch = SoundcoreTouch.of(a40.with("tws_status", byteArrayOf(1, 0)))
        assertEquals("play_pause", read(touch, "left_double").action?.name, "63: 3 with both in, 6 with one")
        assertNull(read(touch, "right_single").actionId, "enabled 01: off with one earbud in")
        val change = touch.setButton(touch.groups.single().first, TouchSide.LEFT, TouchPress.SINGLE, 3)!!
        assertEquals(listOf("0481" to "000231"), packets(change.packets), "only the high four bits change")
    }

    @Test
    fun theSessionFollowsTheTwsStatus() {
        val session = SoundcoreSession("A3936")
        session.receive(SoundcorePacket(SoundcoreCommand.STATE, a40Body))
        assertEquals("next_song", read(session.touch!!, "left_double").action?.name)
        session.receive(SoundcorePacket(SoundcoreCommand.TWS_STATUS, byteArrayOf(1, 0)))
        assertEquals("play_pause", read(session.touch!!, "left_double").action?.name, "one earbud in after 01 02")
    }

    @Test
    fun turningOneSideOffTurnsTheOtherOffWhereOpenScq30Does() {
        // The A3926 uses OpenSCQ30's common settings: single presses go off together, and a change to
        // several buttons goes as one 04 84 with every button's bytes.
        val case = vectors.getValue("openscq30_buttons").jsonArray.map { it.jsonObject }.single { it.str("model") == "A3926" }
        val touch = SoundcoreTouch.of(SoundcoreState.parse(SoundcoreLayout.of("A3926")!!, case.str("state").hexBytes())!!)
        val group = touch.groups.single().first
        val change = touch.setButton(group, TouchSide.LEFT, TouchPress.SINGLE, null)!!
        assertEquals(listOf("0484" to "010001000100010000000000"), packets(change.packets))
        assertNull(read(SoundcoreTouch.of(change.state), "right_single").actionId)
        assertNull(touch.setButton(group, TouchSide.LEFT, TouchPress.DOUBLE, null), "double press cannot be turned off")
    }

    @Test
    fun theLibertyAir2SwitchesEachTouchOnItsOwn() {
        // The Soundcore app (2.9.9) reads a switch and an action for each touch, then on newer firmware single taps.
        val layout = SoundcoreLayout.of("A3910")!!
        val head = ByteArray(31).also { it[1] = 1 } // TWS status 00 01, zeros up to the end of the HearID
        val buttons = byteArrayOf(1, 2, 1, 5, 1, 3, 0, 6) // left double previous, left long assistant, right double next, right long off
        val touch = SoundcoreTouch.of(SoundcoreState.parse(layout, head + buttons + byteArrayOf(0, 1) + byteArrayOf(1, 6, 0, 6))!!)
        assertEquals(2, touch.groups.size)
        assertEquals("previous_song", read(touch, "left_double").action?.name)
        assertEquals("voice_assistant", read(touch, "left_long").action?.name)
        assertNull(read(touch, "right_long").actionId, "its switch is off")
        assertEquals("play_pause", read(touch, "left_single").action?.name)
        assertNull(read(touch, "right_single").actionId)
        assertTrue(read(touch, "left_double").canTurnOff)
        assertTrue(read(touch, "left_double").choices.none { it.name == "ambient_sound_mode" }, "the app offers no noise-mode action")
        val group = touch.groups.first().first
        val off = touch.setButton(group, TouchSide.LEFT, TouchPress.DOUBLE, null)!!
        assertEquals(listOf("0483" to "000000"), packets(off.packets), "only that switch, as the app sends it")
        assertNull(read(SoundcoreTouch.of(off.state), "left_double").actionId)
        assertEquals("next_song", read(SoundcoreTouch.of(off.state), "right_double").action?.name, "the other side keeps its own")
        val on = touch.setButton(group, TouchSide.RIGHT, TouchPress.LONG, 2)!!
        assertEquals(listOf("0481" to "010102", "0483" to "010101"), packets(on.packets))
        // Older firmware: no single taps.
        assertEquals(1, SoundcoreTouch.of(SoundcoreState.parse(layout, head + buttons + byteArrayOf(0))!!).groups.size)
    }

    @Test
    fun theA40TurnsALongPressOffOnOneSideOnly() {
        // Issue #473: the app's A3936 custom screen writes one side's switch (`A1(isLeft, press, untws, tws)`), also for the long press.
        val touch = SoundcoreTouch.of(a40)
        val group = touch.groups.single().first
        assertEquals(true, read(touch, "left_long").actionId != null && read(touch, "right_long").actionId != null)
        val off = touch.setButton(group, TouchSide.RIGHT, TouchPress.LONG, null)!!
        assertEquals(1, off.packets.count { it.command == SoundcoreCommand.BUTTON_ENABLED }, "one switch write")
        assertEquals(1, off.packets.size)
        assertNull(read(SoundcoreTouch.of(off.state), "right_long").actionId)
        assertEquals(read(touch, "left_long").actionId, read(SoundcoreTouch.of(off.state), "left_long").actionId, "the left long press keeps its action")
    }

    @Test
    fun noiseCycleAndReset() {
        val touch = SoundcoreTouch.of(a40)
        // The A40's button takes three modes; Adaptive is only on models that list it (issue #76).
        val three = setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.TRANSPARENCY, AmbientMode.NORMAL)
        val all = touch.setNoiseCycle(AmbientMode.entries.toSet())!!
        assertEquals(listOf("0682" to "07"), packets(all.packets))
        assertEquals(three, SoundcoreTouch.of(all.state).noiseCycle)
        assertNull(touch.setNoiseCycle(emptySet()), "the cycle needs a mode")
        assertEquals("0482" to "", packets(listOf(touch.reset()!!)).single())
    }

    @Test
    fun everyReplyInOpenScq30sTestsReadsItsTouchControls() {
        for (c in vectors.getValue("openscq30_states").jsonArray.map { it.jsonObject }) {
            val spec = SoundcoreButtonSpec.of(c.str("model")) ?: continue
            val touch = SoundcoreTouch.of(SoundcoreState.parse(SoundcoreLayout.of(spec.model)!!, c.str("body").hexBytes())!!)
            assertEquals(spec.groups.size, touch.groups.size, c.str("openscq30_test"))
            for ((group, buttons) in touch.groups) assertEquals(group.order.size, buttons.size)
        }
    }
}

/** The Sleep A20 (A6611): a user's recording of the Soundcore app (GitHub issue #8), rebuilt byte for byte. */
class SoundcoreSleepA20Test {
    private val rec = vectors.getValue("a6611_recording").jsonObject
    private val state = SoundcoreState.parse(SoundcoreLayout.of("A6611")!!, rec.str("state").hexBytes())!!

    private fun JsonObject.frames() = getValue("frames").jsonArray.map { it.jsonPrimitive.content }

    @Test
    fun readsTheRecordedState() {
        assertEquals(131, state.size)
        assertEquals("03.22", state.firmware)
        assertEquals(listOf(100, 100, 90), listOf(state.batteryLeft, state.batteryRight, state.batteryCase))
        val eq = SoundcoreEqualizer.read(SoundcoreEqSpec.of("A6611")!!, state)!!
        assertEquals(0, eq.preset)
        assertEquals(List(10) { 0 }, eq.channels[0]!!.toList())
        assertNull(eq.channels[1], "FF for the right curve")
        val touch = SoundcoreTouch.of(state)
        fun action(side: TouchSide, press: TouchPress) =
            touch.groups.single().second.first { it.side == side && it.press == press }.action?.name
        assertEquals("change_mode", action(TouchSide.LEFT, TouchPress.DOUBLE))
        assertEquals("play_pause", action(TouchSide.RIGHT, TouchPress.DOUBLE))
        assertEquals("volume_down", action(TouchSide.LEFT, TouchPress.TRIPLE))
        assertEquals("volume_up", action(TouchSide.RIGHT, TouchPress.TRIPLE))
        // Read from the app's own parser (A6611AnalysisService.e1, Soundcore 5.0.35), not seen changing in a recording.
        assertEquals(true, touch.touchTone, "byte 75")
        assertEquals(false, state.flag("low_battery_prompt"), "byte 76")
        assertEquals(0, state.byte("listening_mode"), "byte 65, Bluetooth")
        assertEquals(0, state.byte("default_listening_mode"), "byte 66")
        assertEquals(0, state.byte("auto_power_off_prompt"), "byte 124")
        assertEquals(1, state.byte("listening_mode_prompt"), "byte 125")
        assertEquals(90, state.batteryCase, "byte 126")
        assertTrue(touch.canReset, "the shared Controls screen's reset footer (04 82)")
    }

    @Test
    fun rebuildsTheRecordedEqWrites() {
        val spec = SoundcoreEqSpec.of("A6611")!!
        val steps = rec.getValue("eq").jsonArray.map { it.jsonObject }
        assertEquals(13, steps.size)
        for (step in steps) {
            val target = step["preset"]?.let { SoundcoreEqualizer.forPreset(spec, spec.preset(it.jsonPrimitive.content)!!) }
                ?: SoundcoreEqualizer.forCustom(spec, ints(step, "bands"))!!
            val packets = SoundcoreEqualizer.write(spec, state, target).map { "%04x".format(it.command) to it.body.hex() }
            assertEquals(listOf("0283" to step.str("body")), packets, step.toString())
        }
    }

    /**
     * GitHub issue #11: the Q20i's noise mode writes are six bytes, the app's own (A3004CmdService.M0): the mode, the strengths, the automation mode, then the wind
     * byte as its suppression bit alone and the sensitivity as reported. The first reply of the recording holds `8D FC` there; the app wrote `01 FC`.
     */
    @Test
    fun theQ20iWritesTheSixByteSoundModesTheAppWrites() {
        val q20i = vectors.getValue("a3004_recording").jsonObject
        val writes = q20i.getValue("sound_mode_writes").jsonArray.map { it.jsonPrimitive.content }
        val first = q20i.str("state").replace("0100000001fc", "02000000" + "8dfc")
        val session = SoundcoreSession("A3004").also { assertTrue(it.receive(SoundcorePacket(SoundcoreCommand.STATE, first.hexBytes()))) }
        fun mode(name: String): String {
            val frame = session.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == name }.key)!!
            assertEquals(SoundcoreCommand.SET_SOUND_MODES, ((frame[5].toInt() and 0xFF) shl 8) or (frame[6].toInt() and 0xFF))
            return frame.copyOfRange(9, 15).hex()
        }
        assertEquals(writes, listOf(mode("anc"), mode("off"), mode("transparency")))
    }

    /** GitHub issue #11: a Q20i's every EQ write from the Soundcore app, Bass Booster as preset 7E 7E. */
    @Test
    fun rebuildsTheQ20isRecordedEqWrites() {
        val q20i = vectors.getValue("a3004_recording").jsonObject
        val spec = SoundcoreEqSpec.of("A3004")!!
        val state = SoundcoreState.parse(SoundcoreLayout.of("A3004")!!, q20i.str("state").hexBytes())!!
        assertEquals("05.08", state.firmware)
        assertEquals(0x11, SoundcoreEqualizer.read(spec, state)!!.preset, "Rock, the last preset the user picked")
        val steps = q20i.getValue("eq").jsonArray.map { it.jsonObject }
        assertEquals(25, steps.size)
        for (step in steps) {
            val target = step["preset"]?.let { SoundcoreEqualizer.forPreset(spec, spec.preset(it.jsonPrimitive.content)!!) }
                ?: SoundcoreEqualizer.forCustom(spec, ints(step, "bands"))!!
            val packets = SoundcoreEqualizer.write(spec, state, target).map { "%04x".format(it.command) to it.body.hex() }
            assertEquals(listOf("0283" to step.str("body")), packets, step.toString())
        }
    }

    /**
     * GitHub issue #337: an H30i's every EQ write from the Soundcore app, each preset as the Q20i's (the A3005's set, Bass Booster as 7E 7E,
     * which the app's `A3012CmdService.q6` writes) and the custom curves' flat, raised and lowered bands, with its switch writes.
     */
    @Test
    fun rebuildsTheH30isRecordedEqAndSwitchWrites() {
        val h30i = vectors.getValue("a3012_recording").jsonObject
        val spec = SoundcoreEqSpec.of("A3012")!!
        assertEquals("recording", spec.checked)
        val state = SoundcoreState.parse(SoundcoreLayout.of("A3012")!!, h30i.str("state").hexBytes())!!
        assertEquals("01.24", state.firmware)
        val held = SoundcoreEqualizer.read(spec, state)!!
        assertEquals(SoundcoreEq.CUSTOM_PRESET, held.preset, "a custom curve, as the user left it")
        assertEquals(7, held.channels.single()!![0], "the first band 0.7 dB up")
        val steps = h30i.getValue("eq").jsonArray.map { it.jsonObject }
        assertEquals(43, steps.size)
        for (step in steps) {
            val target = step["preset"]?.let { SoundcoreEqualizer.forPreset(spec, spec.preset(it.jsonPrimitive.content)!!) }
                ?: SoundcoreEqualizer.forCustom(spec, ints(step, "bands"))!!
            val packets = SoundcoreEqualizer.write(spec, state, target).map { "%04x".format(it.command) to it.body.hex() }
            assertEquals(listOf("0283" to step.str("body")), packets, step.toString())
        }
        // What the earbuds hold after each preset is read back as that preset, the Bass Booster by its 7E 7E.
        for (step in steps.filter { it["preset"] != null }) {
            val reply = state.with("equalizer", step.str("body").hexBytes().copyOfRange(0, 12))
            assertEquals(step.str("preset"), SoundcoreEqScreen.preset(spec, SoundcoreEqualizer.read(spec, reply)!!)!!.key)
        }
        val session = SoundcoreSession("A3012")
        assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.STATE, h30i.str("state").hexBytes())))
        val rows = session.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Toggle("sc_low_battery_prompt", true), rows["sc_low_battery_prompt"])
        val writes = h30i.getValue("switch_writes").jsonArray.map { it.jsonObject }
        val made = listOf(false, true).map { on -> session.change(SettingChange.Toggle("sc_low_battery_prompt", on))!!.single() }
            .map { "%04x".format(it.command) to it.body.hex() }
        assertEquals(writes.take(2).map { it.str("command") to it.str("body") }, made)
        assertEquals(
            writes.drop(2).map { SoundcorePacket.build(0x0b84, it.str("body").hexBytes()).hex() },
            listOf(1, 0).map { session.set(Command.MULTIPOINT, it)!!.hex() },
        )
    }

    /**
     * GitHub issue #337, 0.24.2: the H30i's own state reply (battery 07, firmware 01.24, serial masked, a Signature curve, the switches) gave no battery, so the Home tab
     * showed "Reading the earbuds" for ever: its layout had no scale. A reply that holds a battery needs a scale for it, for every model.
     */
    @Test
    fun theH30isBatteryIsReadAndEveryLayoutWithOneHasAScale() {
        val session = SoundcoreSession("A3012")
        val reply = "070030312e323400000000000000000000000000000000" + "00007878787878787878780031" + "0001" + "ff".repeat(17)
        assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.STATE, reply.hexBytes())))
        assertEquals(BatteryLevel(8, 10), session.state.battery(Command.BATTERY_LEFT), "07 is the level 8 of 10 (sent as 0 to 9)")
        assertEquals(80, session.state.battery(Command.BATTERY_LEFT)!!.percent)
        val without = SoundcoreLayout.ALL.filter { l -> l.battery == null && listOf("dual_battery", "dual_battery_level", "single_battery", "single_battery_charging_first", "battery_level").any(l::has) }.map { it.model }
        assertEquals(emptyList<String>(), without, "a state that holds a battery level and no scale to read it by")
    }

    @Test
    fun rebuildsTheRecordedTouchWrites() {
        val steps = rec.getValue("buttons").jsonArray.map { it.jsonObject }
        assertEquals(6, steps.size)
        for (step in steps) {
            // Each from the buttons the earbuds reported just before: they keep the low four bits in both halves.
            val touch = SoundcoreTouch.of(state.with("buttons", step.str("before").hexBytes()))
            val (group, buttons) = touch.groups.single()
            val name = step.str("button")
            val side = TouchSide.valueOf(name.substringBefore('_').uppercase())
            val press = TouchPress.valueOf(name.substringAfter('_').uppercase())
            val id = step["action"]?.jsonPrimitive?.contentOrNull?.let { a ->
                buttons.first { it.side == side && it.press == press }.choices.first { it.name == a }.id
            }
            val change = touch.setButton(group, side, press, id)!!
            assertEquals(step.frames(), change.packets.map { SoundcorePacket.build(it.command, it.body).hex() }, step.toString())
        }
    }

    @Test
    fun theSleepTimerIsABrandRow() {
        val session = SoundcoreSession("A6611")
        session.receive(SoundcorePacket(SoundcoreCommand.STATE, rec.str("state").hexBytes()))
        val row = session.groups.single { it.key == "sleep" }.settings.first { it.key == "sleep_timer" } as Setting.Choice
        assertEquals("sleep_timer", row.key)
        assertEquals("off", row.value, "02 78 00 01: off, 120 minutes kept")
        assertEquals("30", row.options[1])
        assertEquals("480", row.options.last())
        for (step in rec.getValue("sleep_timer").jsonArray.map { it.jsonObject }) {
            val packets = session.change(SettingChange.Choice("sleep_timer", step.str("option")))!!
            assertEquals(step.frames(), packets.map { SoundcorePacket.build(it.command, it.body).hex() }, step.toString())
        }
        assertEquals("off", (session.groups.single { it.key == "sleep" }.settings.first { it.key == "sleep_timer" } as Setting.Choice).value)
        assertNull(SoundcoreSession("A3936").also { it.receive(SoundcorePacket(SoundcoreCommand.STATE, vectors.getValue("a3936_state").jsonObject.str("body").hexBytes())) }.groups.firstOrNull { it.key == "sleep" }, "the A40 has no sleep timer")
    }

    @Test
    fun theSleepA30HasNoiseCancellingAndListeningModeRows() {
        // GitHub issue #24: the Sleep A30 (D1301) showed none of its switches. Layout and commands are OpenSCQ30's (d1301); no recording yet.
        val layout = SoundcoreLayout.of("D1301")!!
        val session = SoundcoreSession("D1301")
        session.receive(SoundcorePacket(SoundcoreCommand.STATE, ByteArray(layout.minSize)))
        val home = session.groups.single { it.key == "sleep_sound" }
        assertEquals(SettingTab.HOME, home.tab)
        assertEquals(listOf("sleep_noise_canceling", "sleep_listening_mode"), home.settings.map { it.key })
        assertEquals(Setting.Toggle("sleep_noise_canceling", false), home.settings[0])
        assertEquals(Setting.Choice("sleep_listening_mode", "bluetooth", listOf("bluetooth", "local")), home.settings[1])
        val on = session.change(SettingChange.Toggle("sleep_noise_canceling", true))!!.single()
        assertEquals("0687" to "01", "%04x".format(on.command) to on.body.hex())
        assertEquals(Setting.Toggle("sleep_noise_canceling", true), session.groups.single { it.key == "sleep_sound" }.settings[0])
        val local = session.change(SettingChange.Choice("sleep_listening_mode", "local"))!!.single()
        assertEquals("01a9" to "01", "%04x".format(local.command) to local.body.hex())
        val start = session.change(SettingChange.Choice("sleep_default_listening_mode", "local"))!!.single()
        assertEquals("1095" to "01", "%04x".format(start.command) to start.body.hex())
        assertEquals("109e", "%04x".format(session.change(SettingChange.Toggle("sleep_auto_power_off_prompt", true))!!.single().command))
        assertNull(session.change(SettingChange.Toggle("sleep_noise_canceling_x", true)))
        val a20 = SoundcoreSession("A6611").also { it.receive(SoundcorePacket(SoundcoreCommand.STATE, rec.str("state").hexBytes())) }.groups.singleOrNull { it.key == "sleep_sound" }
        assertEquals(listOf("sleep_listening_mode"), a20?.settings?.map { it.key }, "the A20 has the listening mode (01 A9) and no noise cancelling")
    }

    @Test
    fun theReportShowsTheFirmwareBesideTheSerial() {
        // The right firmware ends in digits right before the serial; only the located serial is hidden.
        val withSerial = rec.str("state").hexBytes().also { "6611F49D00000000".encodeToByteArray().copyInto(it, 14) }
        val hex = SoundcoreState.parse(SoundcoreLayout.of("A6611")!!, withSerial)!!.reportHex().split(" ")
        assertEquals(listOf("30", "33", "2e", "32", "32"), hex.subList(9, 14), "the right firmware, 03.22")
        assertTrue(hex.subList(14, 30).all { it == "XX" })
    }
}

/** Whatever state a model's earbuds send, reading it must not throw: a crash there closes the app on connecting (issue #7). */
class SoundcoreRobustnessTest {
    @Test
    fun randomStatesReadWithoutThrowing() {
        val random = kotlin.random.Random(7)
        for (layout in SoundcoreLayout.ALL) {
            repeat(50) { round ->
                val size = layout.minSize + if (round % 2 == 0) 0 else random.nextInt(0, 64)
                val body = random.nextBytes(size)
                val session = SoundcoreSession(layout.model)
                session.receive(SoundcorePacket(SoundcoreCommand.STATE, body))
                session.receive(SoundcorePacket(SoundcoreCommand.BATTERY, random.nextBytes(3)))
                session.groups
                val state = session.lastState ?: return@repeat
                state.reportHex()
                SoundcoreEqSpec.of(layout.model)?.let { SoundcoreEqualizer.read(it, state) }
                val touch = SoundcoreTouch.of(state)
                for ((group, buttons) in touch.groups) for (b in buttons) touch.setButton(group, b.side, b.press, b.choices.firstOrNull()?.id)
            }
        }
    }
}

/** The frames the Soundcore app 2.9.9 sent to a synthetic Life Q30 (data/soundcore/emulator_vectors.json, docs/soundcore/VIRTUAL_TESTING.md). */
class SoundcoreVirtualQ30Test {
    private val v = load("emulator_vectors.json")
    private val spec = SoundcoreEqSpec.of("A3028")!!
    private val checksum = SoundcoreLayout.of("A3028")!!.checksum
    private val cases = v.getValue("cases").jsonArray.map { it.jsonObject }

    private fun sent(config: SoundcoreEqConfig): String {
        val packet = SoundcoreEqualizer.write(spec, null, config).single()
        return SoundcorePacket.build(packet.command, packet.body, checksum).hex()
    }

    @Test
    fun everyPresetTheAppSentIsWhatPairFreeSends() {
        val presets = cases.filter { it.str("command") == "0281" && it.containsKey("preset_name") }
        assertEquals(22, presets.size)
        val missing = mutableListOf<String>()
        for (c in presets) {
            val name = c.str("preset_name")
            val preset = spec.presetSet.presets.firstOrNull { it.name.replace(" ", "").replace("&", "").equals(name.replace(" ", ""), true) }
            if (preset == null) { missing += name; continue }
            assertEquals(c.str("frame"), sent(SoundcoreEqualizer.forPreset(spec, preset)), name)
        }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun theCustomCurvesAndTheRecalledProfiles() {
        // Eight bands, each byte the tenths of a dB above -12.0 (60 is -6.0 dB, 120 flat, 180 +6.0 dB).
        val customs = cases.filter { it.str("command") == "0281" && it.str("payload").startsWith("fefe") } +
            v.getValue("local_profile_recall").jsonArray.map { it.jsonObject }.flatMap { r -> r.getValue("frames").jsonArray.map { f -> JsonObjectOf(f.jsonPrimitive.content) } }
        assertTrue(customs.size >= 9)
        for (c in customs) {
            val frame = c.str("frame")
            val body = frame.substring(18, frame.length - 2).hexBytes()
            val tenths = IntArray(8) { (body[2 + it].toInt() and 0xFF) + spec.min }
            val config = SoundcoreEqualizer.forCustom(spec, tenths)!!
            assertEquals(frame, sent(config))
        }
    }

    private fun JsonObjectOf(frame: String): JsonObject = Json.parseToJsonElement("""{"frame":"$frame"}""").jsonObject

    /**
     * Issue #76: a switch the screens show must be one [SoundcoreSession.set] can write. The earbuds' LDAC and game mode notices (`01 7F`, `01 11`) must not add a switch to a
     * model whose state holds no such field, and the Liberty Buds 2 holds LDAC in record 27 bit 2.
     */
    @Test
    fun aNoticeNeverShowsASwitchThatCannotBeWritten() {
        for (m in SoundcoreModels.ALL) {
            val s = SoundcoreSession(m.code)
            s.receive(SoundcorePacket(SoundcoreCommand.LDAC_STATE, byteArrayOf(1)))
            s.receive(SoundcorePacket(SoundcoreCommand.GAMING_MODE_UPDATE, byteArrayOf(1)))
            assertTrue(!s.state.supports(Command.LDAC) && !s.state.supports(Command.GAME_MODE), "${m.code}: a switch before any state")
        }
        assertTrue(SoundcoreLayout.of("D1206")!!.fields.any { it.name == "ldac" }, "the Liberty Buds 2 writes LDAC from record 27")
    }

    /** Issue #76: the Liberty Buds 2's button offers the app's ambient sound action with its four modes, and the transparency action. */
    @Test
    fun theLibertyBuds2sButtonActionsAndCycle() {
        val layout = SoundcoreLayout.of("D1206")!!
        assertTrue("ambient_sound_mode_cycle_tws" in layout.features && "ambient_sound_mode_cycle_adaptive" in layout.features)
        val set = SoundcoreButtonSpec.of("D1206")!!.groups.single().presses.values.first { it.actions.any { a -> a.name == "ambient_sound_mode" } }.actions
        assertEquals("transparency", set.single { it.id == 4 }.name)
        assertEquals("ambient_sound_mode", set.single { it.id == 8 }.name)
    }
}
