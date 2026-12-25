package io.github.omegadestroyer.pairfree.protocol.nothing

import io.github.omegadestroyer.pairfree.protocol.deadControls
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

private fun load(name: String): JsonObject = Json.parseToJsonElement(repoFile("data/nothing/$name").readText()).jsonObject

private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content

private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

/** A reply from the earbuds to [request], with a CRC and response code [code]. */
private fun reply(request: Int, payload: String = "", code: Int = 0) =
    NothingFrame(request and NothingWire.REPLY_MASK, payload.hexBytes(), 0x0120 or code)

/** Frames, the tables and a session, against frames built by hand and payloads nada and nadamas read from real earbuds. */
class NothingTest {
    private val vectors = load("test_vectors.json")
    private val payloads = vectors.getValue("payloads").jsonObject

    private fun payload(name: String) = payloads.getValue(name).jsonObject

    /** A session that has read a model's product id and firmware. */
    private fun session(productId: String, firmware: String = "1.0.1.80", hint: NothingModel? = null): NothingSession = NothingSession(hint).also { s ->
        val id = productId.chunked(2).reversed().joinToString("")
        s.receive(reply(NothingCommand.GET_DEVICE_MODEL, id))
        s.receive(reply(NothingCommand.GET_HOST_VERSION_DEVICE, hex(firmware.encodeToByteArray())))
    }

    private fun setting(s: NothingSession, key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == key }

    @Test
    fun timedPowerOffCallTransparencyAndTheAdvancedEqualizerSwitch() {
        // Nothing X's Flutter layer: NtEarPowerTime (mode 0 shut down or 1 standby, the minutes low byte first), call transparency (a byte) and the advanced EQ mode (a byte).
        val hp = session("B175")
        hp.receive(reply(NothingCommand.GET_AUTO_POWER_OFF_TIME, "007800"))
        assertEquals(Setting.Choice("power_off_time", "120", listOf("30", "60", "120", "180", "240")), setting(hp, "power_off_time"))
        val w = hp.change(SettingChange.Choice("power_off_time", "60"))!!.single()
        assertEquals(NothingCommand.SET_AUTO_POWER_OFF_TIME, w.command)
        assertEquals("003c00", hex(w.payload))
        val e3 = session("B173")
        e3.receive(reply(NothingCommand.GET_CALL_TRANSPARENCY, "01"))
        e3.receive(reply(NothingCommand.GET_ADVANCE_CUSTOM_EQ_MODE, "00"))
        assertEquals(Setting.Toggle("call_transparency", true), setting(e3, "call_transparency"))
        assertEquals("00", hex(e3.change(SettingChange.Toggle("call_transparency", false))!!.single().payload))
        assertEquals("0100", hex(e3.change(SettingChange.Toggle("advanced_eq", true))!!.single().payload))
        val one = session("B181")
        one.receive(reply(NothingCommand.GET_AUTO_POWER_OFF_TIME, "007800"))
        assertEquals(null, setting(one, "power_off_time"))
    }

    /** Nothing X 3.10.5: the scenario mode's 2 is sound leakage protection, on the models whose table row has it. */
    @Test
    fun soundLeakageProtectionOnTheClipPro() {
        val clip = session("B189")
        clip.receive(reply(NothingCommand.GET_SCENARIO_MODE, "00"))
        assertEquals(Setting.Toggle("leakage_protection", false), setting(clip, "leakage_protection"))
        val on = clip.change(SettingChange.Toggle("leakage_protection", true))!!.single()
        assertEquals(NothingCommand.SET_SCENARIO_MODE, on.command)
        assertEquals("02", hex(on.payload))
        assertEquals("00", hex(clip.change(SettingChange.Toggle("leakage_protection", false))!!.single().payload))
        val other = session("B171")
        other.receive(reply(NothingCommand.GET_SCENARIO_MODE, "02"))
        assertEquals(null, setting(other, "leakage_protection"))
    }

    /** The Headphone (1) Pro has head tracking (Nothing's page for it); the Headphone (a) has spatial audio alone. */
    @Test
    fun headTrackingOnTheHeadphone1ProOnly() {
        val pro = session("B192")
        pro.receive(reply(NothingCommand.GET_SPATIAL_AUDIO, "0100"))
        assertEquals(Setting.Toggle("head_tracking", false, enabled = true), setting(pro, "head_tracking"))
        assertEquals("0101", hex(pro.change(SettingChange.Toggle("head_tracking", true))!!.single().payload))
        val a = session("B198")
        a.receive(reply(NothingCommand.GET_SPATIAL_AUDIO, "0100"))
        // Its card offers concert and movie beside on and off (Nothing X 3.10.5, EarSpatialAudioCard.initSpatialList: bits 8 and 16 of 28).
        assertEquals(Setting.Choice("nt_spatial_mode", "on", listOf("off", "on", "concert", "movie")), setting(a, "nt_spatial_mode"))
        assertEquals(null, setting(a, "head_tracking"))
        assertEquals("00", hex(a.change(SettingChange.Choice("nt_spatial_mode", "off"))!!.single().payload))
        assertEquals("02", hex(a.change(SettingChange.Choice("nt_spatial_mode", "concert"))!!.single().payload))
        assertEquals("03", hex(a.change(SettingChange.Choice("nt_spatial_mode", "movie"))!!.single().payload))
        a.receive(reply(NothingCommand.GET_SPATIAL_AUDIO, "03"))
        assertEquals("movie", (setting(a, "nt_spatial_mode") as Setting.Choice).value)
        // The Headphone (1) Pro's table says nothing of them.
        assertEquals(null, setting(pro, "nt_spatial_mode"))
    }

    /** A user's report from a Nothing Ear (3) B201 (issue #334, data/nothing/reports/B201_1.0.1.68.txt): every answer in it is read. */
    @Test
    fun theB201ReportDecodes() {
        val lines = repoFile("data/nothing/reports/B201_1.0.1.68.txt").readText().lines()
        val answers = lines.mapNotNull { Regex("^ +(C[0-9A-F]{3}): ?([0-9a-f ]*)$").matchEntire(it.trimEnd()) }
            .associate { it.groupValues[1].toInt(16) to it.groupValues[2].replace(" ", "") }
        assertEquals(13, answers.size)
        val s = NothingSession(null)
        for ((command, payload) in answers) s.receive(reply(command, payload))
        assertEquals("B201", s.productId)
        assertEquals("Nothing Ear (3) (B201)", s.model?.name)
        assertEquals("1.0.1.68", s.firmware)
        assertEquals(Value.Number(100), s.state.values[Command.BATTERY_RIGHT])
        // Bass boost on; spatial audio off; dual connection off; LDAC.
        assertEquals(Setting.Toggle("bass_boost", true), setting(s, "bass_boost"))
        assertEquals(Setting.Toggle("spatial_audio", false), setting(s, "spatial_audio"))
        assertEquals(Setting.Toggle("dual_connection", false), setting(s, "dual_connection"))
        assertEquals("ldac", (setting(s, "codec") as Setting.Choice).value)
        // The custom curve: a low shelf of -4 dB at 140 Hz, a flat peak and a flat high shelf.
        assertNotNull(s.eq)
    }

    @Test
    fun theAdvancedEqualizerCurveOfARecording() {
        // data/nothing/reports/B174_1.0.1.28.txt (issue #91): the curve an Ear (open) answered C04D with, which is the one Nothing X had written.
        val recorded = "000800000000010000000000005c420000803f01000000000000dc420000803f010000000000005c430000803f01000000000000dc430000803f01000000000000a5440000803f010000000000404e450000803f01000000000040ce450000803f010000000000404e460000803f"
        val s = session("B174")
        s.receive(reply(NothingCommand.GET_ADVANCE_CUSTOM_EQ_MODE, "01"))
        s.receive(reply(NothingCommand.GET_ADVANCE_CUSTOM_EQ_VALUE, recorded))
        assertEquals(Setting.Level("nt_eq_gain_1", 0, -12, 12), setting(s, "nt_eq_gain_1"))
        assertEquals(Setting.Level("nt_eq_hz", 55, 20, 99), setting(s, "nt_eq_hz"))
        assertEquals(Setting.Level("nt_eq_q", 10, 1, 100), setting(s, "nt_eq_q"))
        val flat = s.change(SettingChange.Press("nt_eq_reset"))!!.single()
        assertEquals(NothingCommand.SET_ADVANCE_CUSTOM_EQ_VALUE, flat.command)
        assertEquals(recorded, hex(flat.payload))
        // Picking another band sends nothing and shows that band's frequency.
        assertEquals(0, s.change(SettingChange.Choice("nt_eq_band", "band5"))!!.size)
        assertEquals(Setting.Level("nt_eq_hz", 1320, 1000, 2999), setting(s, "nt_eq_hz"))
        // A boost of 6 dB goes with a total gain of -7 dB: minus one more than the peak's whole dB (EQAlgorithm).
        val boosted = NothingAdvancedEq.flat().with(4, gainDb = 6f)
        assertEquals(-7f, boosted.totalGainDb)
        assertEquals(boosted, NothingAdvancedEq.parse(boosted.payload()))
        val written = s.change(SettingChange.Level("nt_eq_gain_5", 12))!!.single()
        assertEquals(hex(boosted.payload()), hex(written.payload))
        // A cut alone still goes with -1 dB, and nothing leaves Nothing X's limits.
        assertEquals(-1f, NothingAdvancedEq.flat().with(0, gainDb = -3f).totalGainDb)
        assertEquals(NothingEqBand(1, 6f, 99f, 10f), NothingAdvancedEq.flat().with(0, gainDb = 20f, hz = 500f, q = 50f).bands[0])
        // The rows show only while the advanced equalizer is on.
        s.change(SettingChange.Toggle("advanced_eq", false))
        assertEquals(null, setting(s, "nt_eq_gain_1"))
    }

    @Test
    fun diracOpteoPresets() {
        // Nothing X's DiracEQMode: 0 Opteo, 1 rock, 2 electronic, 3 pop, 4 enhance vocals, 5 classical, 6 custom; the models whose table row has diracOpteoSupport.
        val s = session("B184")
        s.receive(reply(NothingCommand.GET_DIRAC_OPTEO_EQ, "03"))
        assertEquals("dirac_pop", (setting(s, "dirac_eq") as Setting.Choice).value)
        val w = s.change(SettingChange.Choice("dirac_eq", "dirac_vocals"))!!.single()
        assertEquals(NothingCommand.SET_DIRAC_OPTEO_EQ, w.command)
        assertEquals("04", hex(w.payload))
        s.receive(reply(NothingCommand.GET_DIRAC_OPTEO_EQ, "06"))
        assertEquals("custom", (setting(s, "dirac_eq") as Setting.Choice).value)
        val ear2 = session("B155")
        ear2.receive(reply(NothingCommand.GET_DIRAC_OPTEO_EQ, "03"))
        assertEquals(null, setting(ear2, "dirac_eq"))
    }

    @Test
    fun twoDevicesAndPersonalisedNoiseCancelling() {
        // Nothing X's DualConnectViewModel: anything but 0 is on, 1 and 0 written; DeviceANCSwitch: the switch, then the calibration byte.
        val s = session("B155")
        s.receive(reply(NothingCommand.GET_DUAL_ENABLE, "01"))
        s.receive(reply(NothingCommand.GET_PERSONALIZED_ANC, "0100"))
        assertEquals(Setting.Toggle("dual_connection", true), setting(s, "dual_connection"))
        assertEquals(Setting.Toggle("personalised_anc", true), setting(s, "personalised_anc"))
        val off = s.change(SettingChange.Toggle("dual_connection", false))!!.single()
        assertEquals(NothingCommand.SET_DUAL_ENABLE, off.command)
        assertEquals("00", hex(off.payload))
        assertEquals("00", hex(s.change(SettingChange.Toggle("personalised_anc", false))!!.single().payload))
        // The Ear (1) has no two-devices switch in Nothing X's table.
        val one = session("B181")
        one.receive(reply(NothingCommand.GET_DUAL_ENABLE, "01"))
        assertEquals(null, setting(one, "dual_connection"))
    }

    @Test
    fun theCrcIsModbus() {
        val check = vectors.getValue("crc_check").jsonObject
        assertEquals(check.str("crc").toInt(16), NothingFrame.crc16(check.str("ascii").encodeToByteArray()))
    }

    @Test
    fun framesAreBuiltByteForByte() {
        for (f in vectors.getValue("frames").jsonArray.map { it.jsonObject }) {
            val crc = f.getValue("crc").jsonPrimitive.boolean
            val frame = NothingFrame(f.str("command").toInt(16), f.str("payload").hexBytes(), NothingFrame.control(crc), f.getValue("fsn").jsonPrimitive.int)
            assertArrayEquals(f.str("bytes").hexBytes(), frame.bytes(), f.str("what"))
        }
    }

    /** A reply of [command]'s answer carrying [payload], built as the earbuds do, with the CRC bytes [crcOf] makes of the frame without them. */
    private fun wire(request: Int, payload: String, crcOf: (ByteArray) -> Int = { NothingFrame.crc16(it) }): ByteArray {
        val head = reply(request, payload).bytes().let { it.copyOfRange(0, it.size - 2) }
        val crc = crcOf(head)
        return head + byteArrayOf(crc.toByte(), (crc shr 8).toByte())
    }

    /**
     * Issues #255, #335 and #341 (CMF Buds 2a, Neo and Pro 2): the earbuds answered every read and PairFree understood none, as it dropped
     * each frame whose CRC it could not verify. Nothing X checks no CRC, nada takes such frames ("some devices have buggy CRC") and
     * nadamas logs the mismatch and carries on, so the parser does too and counts them for the device report.
     */
    @Test
    fun repliesWithACrcThatDoesNotMatchAreStillRead() {
        val talk = NothingTalk(NothingModels.fromName("CMF Buds 2a"))
        val stream = wire(NothingCommand.GET_DEVICE_MODEL, "85b1") { 0x1234 } +
            wire(NothingCommand.GET_HOST_VERSION_DEVICE, hex("1.0.1.74".encodeToByteArray())) { 0 } +
            wire(NothingCommand.GET_REMOTE_BATTERY_LEVEL, "03026403620463") { it.size }
        // One read, or in pieces: the same frames come out.
        val frames = talk.feed(stream).answers.map { it as NothingFrame }
        assertEquals(listOf(0x401C, 0x4042, 0x4007), frames.map { it.command })
        assertEquals(3, talk.parser.crcMismatches)
        assertEquals(3, talk.parser.frames)
        assertEquals(0L, talk.parser.skipped)
        assertEquals("55 20 01 1c".split(' ').map { it.toInt(16).toByte() }, talk.parser.firstBytes.toList())
        assertEquals("B185", talk.session.productId)
        assertEquals("1.0.1.74", talk.session.firmware)
        assertEquals(Value.Number(100), talk.session.state.values[Command.BATTERY_LEFT])
        assertEquals(Value.Number(98), talk.session.state.values[Command.BATTERY_RIGHT])
        assertEquals(Value.Number(99), talk.session.state.values[Command.BATTERY_CASE])
        val split = NothingParser()
        val piecewise = stream.toList().chunked(7).flatMap { split.feed(it.toByteArray()) }
        assertEquals(3, piecewise.size)
        assertEquals(3, split.crcMismatches)
    }

    /** Frames whose CRC follows another rule are read, and the parser names the rule so a device report settles which one the earbuds use. */
    @Test
    fun aCrcOfAnotherRuleIsNamed() {
        val parser = NothingParser()
        val noStart = wire(NothingCommand.GET_DEVICE_MODEL, "85b1") { NothingFrame.crc16(it, 1, it.size) }
        val requestCmd = wire(NothingCommand.GET_HOST_VERSION_DEVICE, hex("1.0.1.74".encodeToByteArray())) {
            NothingFrame.crc16(it.copyOf().also { b -> b[4] = (b[4].toInt() or 0x80).toByte() })
        }
        assertEquals(2, parser.feed(noStart + requestCmd).size)
        assertEquals(mapOf("MODBUS without the start byte" to 1, "MODBUS with the command's bit 15 set" to 1), parser.crcVariantHits)
        assertEquals(0, parser.crcMismatches)
    }

    /** A frame that sets the CRC bit but arrives as exactly header and payload is one without CRC bytes, as Nothing X's splitter takes it. */
    @Test
    fun repliesThatSetTheCrcBitWithoutCrcBytesAreStillRead() {
        val one = wire(NothingCommand.GET_HOST_VERSION_DEVICE, hex("1.0.1.74".encodeToByteArray()))
        val plain = one.copyOfRange(0, one.size - 2)
        // The first reply on its own, as one read.
        val alone = NothingParser()
        assertEquals("1.0.1.74", alone.feed(plain).single().payload.decodeToString())
        assertEquals(1, alone.crcMissing)
        assertEquals(0, alone.pending)
        // Several in one read: the next 55 shows where each ends.
        val many = NothingParser()
        val frames = many.feed(plain + wire(NothingCommand.GET_DEVICE_MODEL, "85b1").let { it.copyOfRange(0, it.size - 2) } + plain)
        assertEquals(listOf(0x4042, 0x401C, 0x4042), frames.map { it.command })
        assertEquals(3, many.crcMissing)
        // Once a frame with a correct CRC has been read, a frame that stops short of its CRC waits for it.
        val checked = NothingParser()
        assertEquals(1, checked.feed(one).size)
        assertEquals(0, checked.feed(plain).size)
        assertEquals(1, checked.feed(one.copyOfRange(one.size - 2, one.size)).size)
        assertEquals(0, checked.crcMissing)
    }

    @Test
    fun theParserSplitsJoinsAndChecks() {
        val r = vectors.getValue("replies").jsonArray.single().jsonObject
        val bytes = r.str("bytes").hexBytes()
        val p = NothingParser()
        // Split across reads, after a stray byte.
        assertTrue(p.feed(byteArrayOf(0x13) + bytes.copyOfRange(0, 6)).isEmpty())
        val frames = p.feed(bytes.copyOfRange(6, bytes.size) + bytes)
        assertEquals(2, frames.size)
        assertEquals(r.str("command").toInt(16), frames[0].command)
        assertEquals(r.str("payload"), hex(frames[0].payload))
        assertEquals(NothingCommand.GET_CURRENT_NOISE_REDUCTION, frames[0].answers)
        assertTrue(frames[0].ok)
        assertFalse(frames[0].isRequest)
        assertEquals(0, p.pending)
        // A wrong CRC no longer drops a frame (Nothing X never checks it); the parser counts it.
        val bad = bytes.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        val q = NothingParser()
        assertEquals(2, q.feed(bad + bytes).size)
        assertEquals(1, q.crcMismatches)
        // Bytes that are no frame, wrong CRC or not, are still dropped: a bad CRC followed by neither the end nor a next frame.
        assertEquals(0, NothingParser().feed(bad + byteArrayOf(1, 2, 3, 4)).size)
        // The Ear (1)'s frames carry no CRC.
        val plain = NothingFrame(0x4007, "010255".hexBytes(), NothingFrame.control(false))
        assertEquals("010255", hex(NothingParser().feed(plain.bytes()).single().payload))
    }

    @Test
    fun theSessionReadsWhatNothingXReads() {
        val start = NothingSession().start()
        assertEquals(NothingCommand.GET_PROTOCOL_VERSION, start.first().command)
        assertEquals(NothingCommand.GET_DEVICE_MODEL, start[1].command)
        val noise = start.first { it.command == NothingCommand.GET_CURRENT_NOISE_REDUCTION }
        assertEquals("03", hex(noise.payload))
        // Sequence numbers count up from 0.
        assertEquals((0 until start.size).toList(), start.map { it.fsn })
        // The Ear (2) and Ear (a) go without the protocol version; nothing private or forbidden is read.
        assertEquals(NothingCommand.GET_DEVICE_MODEL, NothingSession(NothingModels.of("B155")).start().first().command)
        assertTrue(start.all { NothingSession().allowed(it) })
        val s = NothingSession()
        assertFalse(s.allowed(s.frame(NothingCommand.RESTORE_FACTORY_SETTING)))
        assertFalse(s.allowed(s.frame(NothingCommand.GET_REMOTE_CONFIGURATION)))
        assertFalse(s.allowed(s.frame(NothingCommand.OTA_FIND_NEW_VERSION)))
    }

    @Test
    fun theModelAndFirmwareComeFromTheReplies() {
        val p = payload("b187_model")
        val s = NothingSession()
        s.receive(reply(NothingCommand.GET_DEVICE_MODEL, p.str("payload")))
        assertEquals(p.str("product_id"), s.productId)
        assertEquals("CMF Buds Pro 2", s.model?.name)
        val fw = payload("b187_firmware")
        s.receive(reply(NothingCommand.GET_HOST_VERSION_DEVICE, fw.str("payload")))
        assertEquals(fw.str("firmware"), s.firmware)
        assertEquals("B187_1.0.1.74", (s.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        val ear3a = NothingSession().also { it.receive(reply(NothingCommand.GET_DEVICE_MODEL, payload("b190_model").str("payload"))) }
        assertEquals("Nothing Ear (3a)", ear3a.model?.name)
    }

    @Test
    fun theNoiseReportAsTheB184SentIt() {
        val s = session("B184")
        s.receive(reply(NothingCommand.GET_CURRENT_NOISE_REDUCTION, payload("b184_noise_transparency").str("payload")))
        assertEquals(ancNumber("transparency"), s.state.number(Command.ANC_MODE))
        assertNull(setting(s, "noise_strength"), "no strength while in transparency")
        s.receive(reply(NothingCommand.GET_CURRENT_NOISE_REDUCTION, payload("b184_noise_high").str("payload")))
        assertEquals(ancNumber("anc"), s.state.number(Command.ANC_MODE))
        val strength = setting(s, "noise_strength") as Setting.Choice
        assertEquals("high", strength.value)
        assertEquals(listOf("adaptive", "high", "mid", "low"), strength.options)
        assertEquals(SettingTab.HOME, s.groups.first { g -> g.settings.any { it.key == "noise_strength" } }.tab)
        // Low, then off, then back on: cancelling returns at the strength last set.
        assertEquals("01" + "03" + "00", hex(s.change(SettingChange.Choice("noise_strength", "low"))!!.single().payload))
        assertEquals("010500", hex(s.set(Command.ANC_MODE, ancNumber("off"))!!.single().payload))
        val on = s.set(Command.ANC_MODE, ancNumber("anc"))!!.single()
        assertEquals(NothingCommand.SET_CURRENT_NOISE_REDUCTION, on.command)
        assertEquals("010300", hex(on.payload))
        assertEquals(NothingCommand.GET_CURRENT_NOISE_REDUCTION, s.takeReadBacks().single().command)
        // The earbuds' own change arrives as an event.
        s.receive(NothingFrame(NothingCommand.EVENT_NOISE_REDUCTION_LEVEL_CHANGED, "010700020300".hexBytes(), 0x0120))
        assertEquals(ancNumber("transparency"), s.state.number(Command.ANC_MODE))
    }

    @Test
    fun fitTestOnTheModelsThatHaveItAndNoOther() {
        val ear2 = session("B155")
        assertTrue(ear2.state.hasFitTest)
        val frame = NothingParser().feed(ear2.startFitTest()!!.single()).single()
        assertEquals(NothingCommand.SET_LEAK_DETECT, frame.command)
        assertEquals("01", hex(frame.payload))
        assertTrue(ear2.allowed(frame))
        ear2.receive(NothingFrame(NothingCommand.EVENT_TIP_FIT_RESULT, "0001".hexBytes(), 0x0120))
        assertEquals(FitResult(FitResult.Fit.GOOD, FitResult.Fit.NOT_FIT), ear2.state.fit)
        // The Ear (1) has none.
        val ear1 = session("B181")
        assertEquals(null, ear1.startFitTest())
    }

    @Test
    fun modelsWithoutTransparencyOrNoiseCancelling() {
        // The Ear (stick) has noise cancelling only from firmware x.x.2, and never transparency: a switch.
        val stick = session("B157", "1.0.2.10")
        stick.receive(reply(NothingCommand.GET_CURRENT_NOISE_REDUCTION, "010500020100"))
        assertNull(stick.state.values[Command.ANC_MODE])
        assertEquals(Setting.Toggle("anc", false), setting(stick, "anc"))
        assertEquals("010100", hex(stick.change(SettingChange.Toggle("anc", true))!!.single().payload))
        val older = session("B157", "1.0.1.79")
        older.receive(reply(NothingCommand.GET_CURRENT_NOISE_REDUCTION, "010500020100"))
        assertNull(setting(older, "anc"))
        // The Ear (open) has none at all; the CMF Buds have one strength, so no strength row.
        val open = session("B174")
        open.receive(reply(NothingCommand.GET_CURRENT_NOISE_REDUCTION, "010500020100"))
        assertNull(open.state.values[Command.ANC_MODE])
        val buds = session("B168")
        buds.receive(reply(NothingCommand.GET_CURRENT_NOISE_REDUCTION, "010100020100"))
        assertEquals(ancNumber("anc"), buds.state.number(Command.ANC_MODE))
        assertNull(setting(buds, "noise_strength"))
    }

    @Test
    fun batteries() {
        val s = session("B184")
        // Left 80 % and charging, right 72 %, case 90 %.
        s.receive(reply(NothingCommand.GET_REMOTE_BATTERY_LEVEL, "03" + "02d0" + "0348" + "045a"))
        assertEquals(80, s.state.batteryLeft)
        assertEquals(72, s.state.batteryRight)
        assertEquals(90, s.state.batteryCase)
        s.receive(NothingFrame(NothingCommand.EVENT_BATTERY_CHANGED, "01023c".hexBytes(), 0x0120))
        assertEquals(60, s.state.batteryLeft)
        // Headphones report one battery for the whole product.
        val hp = session("B170")
        hp.receive(reply(NothingCommand.GET_REMOTE_BATTERY_LEVEL, "010646"))
        assertEquals(70, hp.state.batteryLeft)
        assertNull(hp.state.values[Command.BATTERY_RIGHT])
    }

    @Test
    fun soundSettings() {
        val s = session("B184")
        s.receive(reply(NothingCommand.GET_EQ_MODE, "0300"))
        // A known model's presets are on the Sound tab's equalizer, not a row.
        assertNull(setting(s, "eq_preset"))
        assertEquals(NothingEq("bass", false, null), s.eq)
        assertEquals(listOf("balanced", "bass", "treble", "voice"), s.eqPresets)
        val eq = s.eqPreset("voice")!!.single()
        assertEquals(NothingCommand.SET_EQ_MODE, eq.command)
        assertEquals("0100", hex(eq.payload))
        // A model PairFree does not know keeps the row.
        val unknown = NothingSession()
        unknown.receive(reply(NothingCommand.GET_EQ_MODE, "0300"))
        assertEquals(Setting.Choice("eq_preset", "bass", listOf("balanced", "bass", "treble", "voice")), setting(unknown, "eq_preset"))
        s.receive(reply(NothingCommand.GET_BASS_BOOST, "0003"))
        assertEquals(Setting.Toggle("bass_boost", false), setting(s, "bass_boost"))
        assertNull(setting(s, "bass_level"), "the level shows while Ultra Bass is on")
        assertEquals("0103", hex(s.change(SettingChange.Toggle("bass_boost", true))!!.single().payload))
        assertEquals("0105", hex(s.change(SettingChange.Level("bass_level", 5))!!.single().payload))
        s.receive(reply(NothingCommand.GET_SPATIAL_AUDIO, "00"))
        assertEquals("01", hex(s.change(SettingChange.Toggle("spatial_audio", true))!!.single().payload))
        assertNull(setting(s, "head_tracking"), "earbuds have no head tracking")
        // Dirac models (eq 0 in Nothing X's table) have no presets PairFree knows, but the custom curve.
        val dirac = session("B172")
        dirac.receive(reply(NothingCommand.GET_EQ_MODE, "0000"))
        assertNull(setting(dirac, "eq_preset"))
        assertTrue(dirac.eqPresets.isEmpty())
        assertNotNull(dirac.simpleEqFilters)
        // Headphones with head tracking write both bytes.
        val hp = session("B170")
        hp.receive(reply(NothingCommand.GET_SPATIAL_AUDIO, "0100"))
        val ht = setting(hp, "head_tracking") as Setting.Toggle
        assertTrue(ht.enabled)
        assertEquals("0101", hex(hp.change(SettingChange.Toggle("head_tracking", true))!!.single().payload))
    }

    @Test
    fun theFramesNothingXSentToAVirtualEar2() {
        // data/nothing/emulator_vectors.json: Nothing X 3.4.15 against a synthetic Ear (2) (docs/nothing/VIRTUAL_TESTING.md).
        val cases = Json.parseToJsonElement(repoFile("data/nothing/emulator_vectors.json").readText()).jsonObject.getValue("cases").jsonArray.map { it.jsonObject }
        fun payloads(command: String, evidence: String = "vendor_app_bluetooth_tx") =
            cases.filter { it.getValue("command").jsonPrimitive.content == command && it.getValue("evidence").jsonPrimitive.content == evidence }
                .map { it.getValue("payload").jsonPrimitive.content }
        val s = session("B155")
        s.receive(reply(NothingCommand.GET_EXTRA_FEATURE_STATUS, "010101"))
        s.receive(reply(NothingCommand.GET_HOST_LAG_MODE, "0200"))
        // Low lag: one byte, 01 on and 02 off.
        assertEquals(listOf("01", "02"), payloads("f040"))
        assertEquals("01", hex(s.set(Command.GAME_MODE, 1)!!.single().payload))
        assertEquals("02", hex(s.set(Command.GAME_MODE, 0)!!.single().payload))
        // In-ear detection: a count of one, the feature, on or off.
        assertEquals(listOf("010100", "010101"), payloads("f004"))
        assertEquals("010100", hex(s.set(Command.IN_EAR_DETECTION, 0)!!.single().payload))
        assertEquals("010101", hex(s.set(Command.IN_EAR_DETECTION, 1)!!.single().payload))
        // Noise (F00F): the app wrote 01 and the mode, 00: high 1, mid 2, low 3, adaptive 4, off 5, transparency 7.
        assertEquals(setOf("010100", "010200", "010300", "010400", "010500", "010700"), payloads("f00f").toSet())
        s.receive(reply(NothingCommand.GET_CURRENT_NOISE_REDUCTION, "010100"))
        assertEquals(setOf("010100", "010200", "010300", "010400"), NothingModels.of("B155")!!.config("1.0.1.80").anc.filter { it in setOf("high", "mid", "low", "adaptive") }
            .map { hex(s.change(SettingChange.Choice("noise_strength", it))!!.single().payload) }.toSet())
        assertEquals("010500", hex(s.set(Command.ANC_MODE, ancNumber("off"))!!.single().payload))
        assertEquals("010700", hex(s.set(Command.ANC_MODE, ancNumber("transparency"))!!.single().payload))
        // The left double pinch (F003: a count of one, the left earbud 2, button 1, gesture 2, then the action): previous 8, next 9, assistant 11.
        s.receive(reply(NothingCommand.GET_KEY_CONFIGURATION, "080201020903010209020103080301030802010716030107160201090103010901"))
        val pinch = payloads("f003").toSet()
        assertEquals(setOf("0102010208", "010201020b", "0102010209"), pinch)
        for ((option, expected) in listOf("previous" to "0102010208", "next" to "0102010209", "voice_assistant" to "010201020b")) {
            assertEquals(expected, hex(s.change(SettingChange.Choice("touch_double_left", option))!!.single().payload), option)
        }
        // The presets, two bytes: balanced 0, voice 1, more treble 2, more bass 3, custom 5.
        assertEquals(listOf("0300", "0200", "0100", "0000", "0500"), payloads("f010"))
        assertEquals(listOf("0300", "0200", "0100", "0000"), listOf("bass", "treble", "voice", "balanced").map { hex(s.eqPreset(it)!!.single().payload) })
        // The custom curve the app's own view model wrote for mid +1, treble -3 and bass +6 (invoked by hand, so the evidence is
        // "original_callback_invoked"): the same bytes as PairFree's, now that the Ear (2)'s high shelf has Q .7.
        val vendor = payloads("f041", "original_callback_invoked").single()
        val frames = s.eqCustom(listOf(6, 1, -3))!!
        assertEquals(vendor, hex(frames.last().payload))
    }

    @Test
    fun theCustomEqTakesHalfSteps() {
        // The filters' gains are floats: bass +1.5 dB is 3FC00000, and the total gain is minus the highest gain.
        val s = session("B155")
        s.receive(reply(NothingCommand.GET_EQ_MODE, "0000"))
        val whole = s.eqCustomDb(listOf(2.0, 0.0, 0.0))!!.last().payload
        assertEquals(hex(s.eqCustom(listOf(2, 0, 0))!!.last().payload), hex(whole))
        val frames = s.eqCustomDb(listOf(1.5, -0.5, 0.0))!!
        assertTrue(hex(frames.last().payload).contains("0000c0bf"), "the total gain of -1.5")
        assertTrue(hex(frames.last().payload).contains("000000bf"), "mid -0.5")
    }

    @Test
    fun theCustomEqAsNothingXWritesIt() {
        val s = session("B155")
        assertTrue(NothingCommand.GET_CUSTOM_EQ_VALUE in NothingSession(NothingModels.of("B155")).start().map { it.command })
        assertEquals(NothingSimpleEq(140.0, 0.8, 980.0, 0.7, 3400.0, 0.7), s.simpleEqFilters)
        s.receive(reply(NothingCommand.GET_EQ_MODE, "0000"))
        // Bass +3, mid -2, treble +6: the custom mode first, then mid, treble and bass with a total gain of -6,
        // as little-endian floats, and the zeros Nothing X's buffer leaves at the end (computed in Python).
        val frames = s.eqCustom(listOf(3, -2, 6))!!
        assertEquals(listOf(NothingCommand.SET_EQ_MODE, NothingCommand.SET_CUSTOM_EQ), frames.map { it.command })
        assertEquals("0500", hex(frames[0].payload))
        assertEquals(
            "030000c0c001000000c0000075443333333f020000c040008054453333333f000000404000000c43cdcc4c3f000000000000000000",
            hex(frames[1].payload),
        )
        assertEquals(listOf(NothingCommand.GET_EQ_MODE, NothingCommand.GET_CUSTOM_EQ_VALUE), s.takeReadBacks().map { it.command })
        // Once custom, only the curve goes.
        assertEquals(listOf(NothingCommand.SET_CUSTOM_EQ), s.eqCustom(listOf(0, 0, 0))!!.map { it.command })
        // The earbuds report the curve as they hold it, in their order.
        s.receive(reply(NothingCommand.GET_CUSTOM_EQ_VALUE, "030000c0c001000000c0000075443333333f020000c040008054453333333f000000404000000c43cdcc4c3f"))
        s.receive(reply(NothingCommand.GET_EQ_MODE, "0500"))
        assertEquals(NothingEq(null, true, listOf(3, -2, 6)), s.eq)
        // The Ear (1) has presets only.
        assertNull(session("B181").eqCustom(listOf(0, 0, 0)))
    }

    @Test
    fun sharedSwitchesAndTheCodec() {
        val s = session("B162")
        s.receive(reply(NothingCommand.GET_EXTRA_FEATURE_STATUS, "010101"))
        s.receive(reply(NothingCommand.GET_HOST_LAG_MODE, "0200"))
        s.receive(reply(NothingCommand.GET_LHDC_COMMANDS, "0000"))
        assertEquals(true, s.state.switch(Command.IN_EAR_DETECTION))
        assertEquals(false, s.state.switch(Command.GAME_MODE))
        assertEquals("010100", hex(s.set(Command.IN_EAR_DETECTION, 0)!!.single().payload))
        assertEquals("01", hex(s.set(Command.GAME_MODE, 1)!!.single().payload), "one byte, as Nothing X's screen writes it")
        assertEquals("02", hex(s.set(Command.GAME_MODE, 0)!!.single().payload))
        assertEquals(Setting.Choice("codec", "standard", listOf("standard", "ldac")), setting(s, "codec"))
        assertEquals("0200", hex(s.change(SettingChange.Choice("codec", "ldac"))!!.single().payload))
        // Finding: each earbud on its own, by its battery part number.
        val find = s.set(Command.FIND_RIGHT, 1)!!.single()
        assertEquals(NothingCommand.SET_WHERE_AM_I, find.command)
        assertEquals("0301", hex(find.payload))
        assertEquals(true, s.state.switch(Command.FIND_RIGHT))
        // The Ear (open) has no in-ear detection, whatever it answers.
        val open = session("B174")
        open.receive(reply(NothingCommand.GET_EXTRA_FEATURE_STATUS, "010101"))
        assertNull(open.state.values[Command.IN_EAR_DETECTION])
        // Headphones ring as one.
        val hp = session("B170")
        assertEquals("01", hex(hp.change(SettingChange.Press("find"))!!.single().payload))
    }

    @Test
    fun whatTheEarbudsDoNotHaveStaysHidden() {
        val s = session("B184")
        // An empty payload (the CMF Buds Pro 2's way) and "not supported" (response code 3) both hide the setting.
        s.receive(reply(NothingCommand.GET_EQ_MODE, ""))
        s.receive(reply(NothingCommand.GET_BASS_BOOST, "", code = 3))
        assertNull(setting(s, "eq_preset"))
        assertNull(setting(s, "bass_boost"))
        // A refused write is read again.
        s.receive(reply(NothingCommand.GET_LHDC_COMMANDS, "0000"))
        s.change(SettingChange.Choice("codec", "ldac"))
        s.receive(reply(NothingCommand.SET_LHDC_COMMANDS, "", code = 4))
        assertEquals(NothingCommand.GET_LHDC_COMMANDS, s.takeOutbox().single().command)
        // Not activated: activate once, then read everything again.
        val fresh = NothingSession()
        fresh.receive(reply(NothingCommand.GET_DEVICE_MODEL, "", code = 2))
        val again = fresh.takeOutbox()
        assertEquals(NothingCommand.SET_PROTOCOL_ACTIVATED, again.first().command)
        assertTrue(again.any { it.command == NothingCommand.GET_REMOTE_BATTERY_LEVEL })
        fresh.receive(reply(NothingCommand.GET_EQ_MODE, "", code = 2))
        assertTrue(fresh.takeOutbox().isEmpty(), "only once")
    }

    @Test
    fun theEarOneTakesNoCrc() {
        val ear1 = NothingModels.fromName("ear (1)")
        assertEquals("B181", ear1?.productId)
        val s = NothingSession(ear1)
        assertFalse(s.crc)
        assertFalse(s.start().first().hasCrc)
        assertTrue(NothingSession(NothingModels.fromName("CMF Buds 2a")).crc)
    }

    @Test
    fun touchControls() {
        val s = session("B155")
        // The Ear (2)'s default key table: each side's double, triple, hold and double-hold.
        val defaults = NothingModels.of("B155")!!.configs.last()
        s.receive(reply(NothingCommand.GET_KEY_CONFIGURATION, "080201020903010209020103080301030802010716030107160201090103010901"))
        val left = s.groups.first { it.key == "touch_left" }
        assertEquals(SettingTab.CONTROLS, left.tab)
        assertEquals(Setting.Choice("touch_double_left", "next", listOf("previous", "next", "voice_assistant")), left.settings.first { it.key == "touch_double_left" })
        // The default noise cycle shows as noise control.
        assertEquals("noise_control", (left.settings.first { it.key == "touch_hold_left" } as Setting.Choice).value)
        assertTrue(s.groups.any { it.key == "touch_right" })
        val write = s.change(SettingChange.Choice("touch_double_right", "previous"))!!.single()
        assertEquals(NothingCommand.SET_KEY_CONFIGURATION, write.command)
        assertEquals("0103010208", hex(write.payload))
        assertEquals(NothingCommand.GET_KEY_CONFIGURATION, s.takeReadBacks().single().command)
        assertTrue(defaults.gestures.isNotEmpty())
        // Headphones: the whole product's own group.
        val hp = session("B164")
        hp.receive(reply(NothingCommand.GET_KEY_CONFIGURATION, "03060102090601030806010716"))
        assertNotNull(hp.groups.firstOrNull { it.key == "touch" })
    }

    @Test
    fun theHeadphonesButtonsRollerAndSlider() {
        // The Headphone (1)'s default key table from Nothing X: the roller's hold (the noise cycle), the control
        // button's press (voice assistant) and its hold (nothing).
        val s = session("B170")
        s.receive(reply(NothingCommand.GET_KEY_CONFIGURATION, "0306010716060a010b060a0701"))
        val touch = s.groups.first { it.key == "touch" }
        assertEquals(listOf("touch_single_button_whole", "touch_hold_button_whole", "touch_hold_roller_whole"), touch.settings.map { it.key })
        // Nothing's radio, news and platform-only actions (32, 31, 33) are left out.
        assertEquals(
            Setting.Choice("touch_single_button_whole", "voice_assistant", listOf("voice_assistant", "noise_control", "spatial_audio", "mic_mute", "eq_preset", "none")),
            setting(s, "touch_single_button_whole"),
        )
        assertEquals(Setting.Choice("touch_hold_roller_whole", "noise_control", listOf("noise_control", "none")), setting(s, "touch_hold_roller_whole"))
        assertEquals("01060a071b", hex(s.change(SettingChange.Choice("touch_hold_button_whole", "spatial_audio"))!!.single().payload))
        assertEquals("0106010701", hex(s.change(SettingChange.Choice("touch_hold_roller_whole", "none"))!!.single().payload))

        // The CMF Headphone Pro's slider: bass or treble.
        val cmf = session("B175")
        cmf.receive(reply(NothingCommand.GET_KEY_CONFIGURATION, "04060a0701060a010b0605012306010716"))
        assertEquals(Setting.Choice("touch_single_slider_whole", "bass_boost", listOf("bass_boost", "treble_boost")), setting(cmf, "touch_single_slider_whole"))
        assertEquals("0106050124", hex(cmf.change(SettingChange.Choice("touch_single_slider_whole", "treble_boost"))!!.single().payload))
    }

    /**
     * Issue #341: a CMF Buds Pro 2 that reports product B195, which Nothing X 3.10.5 does not list, answered the key table (its device
     * report's C018) and PairFree offered no touch controls. B195's table is B187's, as its 15 keys are.
     */
    @Test
    fun cmfBudsPro2WithProductB195HasTheTouchControlsAndTheCaseDial() {
        val s = session("B195", "1.0.1.59")
        assertEquals("CMF Buds Pro 2", s.model?.name)
        s.receive(reply(NothingCommand.GET_KEY_CONFIGURATION,
            "0f02010201020103010201070102010901030102010301030103010701030109010401010904010208040103010401070104010a010409020104090301"))
        assertTrue(s.groups.any { it.key == "touch_left" } && s.groups.any { it.key == "touch_right" })
        assertEquals(
            listOf("touch_single_dial", "touch_double_dial", "touch_double_call_dial", "touch_triple_dial", "touch_triple_call_dial", "touch_hold_dial", "touch_turn_dial"),
            s.groups.first { it.key == "touch_dial" }.settings.map { it.key },
        )
        assertEquals("0104010a17", hex(s.change(SettingChange.Choice("touch_turn_dial", "volume_control"))!!.single().payload))
    }

    @Test
    fun caseDial() {
        // The CMF Buds Pro 2's default key table from Nothing X: the earbuds, then the case dial (device 4), whose
        // double and triple press also have an entry for calls (button 9).
        val s = session("B172")
        s.receive(reply(NothingCommand.GET_KEY_CONFIGURATION,
            "0f03010209030103080301071603010901020102090201030802010716020109010401010104010201040103010401070104010a010409020104090301"))
        val dial = s.groups.first { it.key == "touch_dial" }
        assertEquals(SettingTab.CONTROLS, dial.tab)
        assertEquals(listOf("touch_single_dial", "touch_double_dial", "touch_double_call_dial", "touch_triple_dial", "touch_triple_call_dial", "touch_hold_dial", "touch_turn_dial"),
            dial.settings.map { it.key })
        // Nothing's news summary (31) is left out.
        assertEquals(Setting.Choice("touch_single_dial", "none", listOf("play_pause", "next", "previous", "voice_assistant", "game_mode", "none")),
            dial.settings.first { it.key == "touch_single_dial" })
        assertEquals(listOf("answer_call", "answer_mute", "none"), (dial.settings.first { it.key == "touch_double_call_dial" } as Setting.Choice).options)
        assertEquals(listOf("volume_control", "none"), (dial.settings.first { it.key == "touch_turn_dial" } as Setting.Choice).options)
        assertEquals("0104010a17", hex(s.change(SettingChange.Choice("touch_turn_dial", "volume_control"))!!.single().payload))
        assertEquals("0104090203", hex(s.change(SettingChange.Choice("touch_double_call_dial", "answer_call"))!!.single().payload))
        assertEquals("answer_call", (s.groups.first { it.key == "touch_dial" }.settings.first { it.key == "touch_double_call_dial" } as Setting.Choice).value)
        // The earbuds' own rows are unchanged.
        assertTrue(s.groups.any { it.key == "touch_left" } && s.groups.any { it.key == "touch_right" })
        // The Ear (3)'s case has a button, not a dial: its press and hold (double press has one action only).
        val ear3 = session("B173")
        ear3.receive(reply(NothingCommand.GET_KEY_CONFIGURATION, "010401070b"))
        assertEquals(listOf("touch_hold_case"), ear3.groups.first { it.key == "touch_case" }.settings.map { it.key })
    }

    @Test
    fun theModelTable() {
        val devices = load("devices.json").getValue("devices").jsonArray.map { it.jsonObject }
        assertEquals(devices.size, NothingModels.ALL.size)
        assertEquals(devices.size, NothingModels.ALL.map { it.productId }.toSet().size)
        assertEquals(Form.HEADPHONES, NothingModels.of("B170")?.form)
        assertEquals(Form.HEADPHONES, NothingModels.of("B164")?.form, "the neckband reports one battery")
        assertTrue(NothingModels.identify("CMF Buds Pro 2", emptyList()))
        assertTrue(NothingModels.identify("My buds", listOf(NothingWire.SERVICE_UUID.lowercase())))
        assertFalse(NothingModels.identify("CMF Watch Pro 2", emptyList()))
        assertFalse(NothingModels.identify("Galaxy Buds3", emptyList()))
        assertEquals("CMF Buds 2 Plus", NothingModels.model("B184")?.names?.single())
        assertEquals(true, NothingModels.model("B184")?.fastPair)
        // Nothing X's firmware ranges compare the last two fields.
        val stick = NothingModels.of("B157")!!
        assertEquals(listOf("high", "off"), stick.config("1.0.2.0").anc)
        assertEquals(emptyList<String>(), stick.config("1.0.1.79").anc)
        val commands = load("commands.json").getValue("commands").jsonArray.map { it.jsonObject }
        assertEquals(commands.size, NothingCommand.NAMES.size)
        assertTrue(NothingCommand.RESTORE_FACTORY_SETTING in NothingCommand.NEVER_SEND)
        assertTrue(NothingCommand.GET_REMOTE_CONFIGURATION in NothingCommand.PRIVATE)
    }

    private fun ancNumber(name: String): Int = Command.ANC_MODE.labels.entries.first { it.value == name }.key

    /** Every control shown from this brand's test states writes something (ShownControls.kt). */
    @Test
    fun everyShownControlWrites() {
        val dead = NothingModels.ALL.flatMap { m ->
            deadControls(m.name, { session(m.productId) }, { it.state }, { it.groups }, { s, c, v -> s.set(c, v) }, { s, c -> s.change(c) })
        }
        assertEquals(emptyList<String>(), dead)
    }
}
