package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.repoFile
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlinx.serialization.json.Json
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

/** TOZO's frames, the recorded replies of data/tozo/research/vectors.json, the session built on them and the lists the app's tables give. */
class TozoTest {
    private class Vector(val name: String, val cmd: Int?, val payload: String?, val bytes: String, val status: String)

    private val vectors: List<Vector> = Json.parseToJsonElement(repoFile("data/tozo/research/vectors.json").readText()).jsonObject["vectors"]!!.jsonArray.map {
        val o = it.jsonObject
        val input = o["input"]?.jsonObject
        val cmd = input?.get("cmd")?.jsonArray?.let { c -> (c[0].jsonPrimitive.content.toInt() shl 8) or c[1].jsonPrimitive.content.toInt() }
        val payload = input?.get("payload")?.jsonArray?.joinToString("") { b -> b.jsonPrimitive.content.toInt().toString(16).padStart(2, '0') }
        Vector(o["name"]!!.jsonPrimitive.content, cmd, payload, o["bytes"]!!.jsonPrimitive.content.replace(" ", ""), o["status"]!!.jsonPrimitive.content)
    }

    private fun vector(name: String): ByteArray = vectors.first { it.name == name }.bytes.hexBytes()

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun model(mark: String): TozoModel = TozoModels.fromMark(mark)!!

    private fun anc(label: String): Int = Command.ANC_MODE.labels.entries.first { it.value == label }.key

    @Test
    fun theFramesAreBuiltAsTheAppBuildsThem() {
        assertEquals(19, vectors.size)
        for (v in vectors) {
            val bytes = v.bytes.hexBytes()
            val frame = TozoFrame.Stream().feed(bytes).single()
            assertEquals(((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF), frame.cmd, v.name)
            // Encoding the parsed command and payload gives back the recorded bytes, so the checksum (the payload's sum, the header left out) is the app's.
            assertArrayEquals(bytes, TozoFrame.encode(frame.cmd, frame.payload), v.name)
            if (v.cmd != null) assertEquals(v.cmd, frame.cmd, v.name)
        }
        assertArrayEquals(vector("get_battery_level"), TozoFrame.encode(TozoCommands.GET_DEVICE_BATTERY_LEVEL))
        assertArrayEquals(vector("get_anc_mode"), TozoFrame.encode(TozoCommands.GET_DEVICE_ANC_MODE))
    }

    @Test
    fun aFrameBrokenAcrossReadsIsPutTogetherAndNoiseIsSkipped() {
        val stream = TozoFrame.Stream()
        val reply = vector("recorded_aerosound6pro_button_config_reply")
        assertTrue(stream.feed(byteArrayOf(0x55, 0x66) + reply.copyOfRange(0, 5)).isEmpty())
        val frames = stream.feed(reply.copyOfRange(5, reply.size))
        assertEquals(TozoCommands.GET_DEVICE_BUTTON_CONFIG, frames.single().cmd)
        // A frame whose checksum does not add up is dropped.
        val bad = reply.copyOf().also { it[it.size - 1] = 0 }
        assertTrue(TozoFrame.Stream().feed(bad).isEmpty())
    }

    @Test
    fun aScannerThatSplitsTheCompanyIdOffReadsTheSameAdvert() {
        // Windows and BlueZ give the first two bytes as a company id (little endian) and the rest as its data.
        val advert = TozoAdvert.fromManufacturer(0xBBAA, "CCDDEEFF0D57520E".hexBytes())!!
        assertEquals("AA:BB:CC:DD:EE:FF", advert.address)
        assertEquals("0D0E", advert.mark)
        // Without a batch byte the field is nine bytes after the 0xFF, and the batch is not read.
        assertEquals("0D", TozoAdvert.fromManufacturer(0xBBAA, "CCDDEEFF0D5752".hexBytes())!!.mark)
        assertNull(TozoAdvert.fromManufacturer(0x004C, "1006".hexBytes()))
    }

    @Test
    fun theAdvertNamesTheProduct() {
        // A record as the app's scanner reads it: the manufacturer field holds the classic address, the id byte, "WR" and the batch.
        val record = "020106" + "0DFF" + "AABBCCDDEEFF" + "0D" + "5752" + "0E"
        val advert = TozoAdvert.parse(record.hexBytes())!!
        assertEquals("AA:BB:CC:DD:EE:FF", advert.address)
        assertEquals("0D0E", advert.mark)
        assertNotNull(TozoModels.fromMark(advert.mark))
        // A batch of 00 is left out of the mark.
        assertEquals("0D", TozoAdvert.parse(("020106" + "0DFF" + "AABBCCDDEEFF" + "0D" + "5752" + "00").hexBytes())!!.mark)
        // "WOER" carries no batch.
        assertEquals("45", TozoAdvert.parse(("020106" + "0DFF" + "AABBCCDDEEFF" + "45" + "574F4552").hexBytes())!!.mark)
        assertNull(TozoAdvert.parse("0201060303E0FE".hexBytes()))
    }

    @Test
    fun theTablesAgreeWithTheApp() {
        assertEquals(214, TozoModels.ALL.size)
        assertEquals(TozoModels.ALL.size, TozoModels.ALL.map { it.mark }.toSet().size)
        assertEquals(8, TozoModels.ALL.count { it.kind == "speaker" })
        // The command table: the ids the vectors name.
        assertEquals(0x1004, TozoCommands.SET_DEVICE_ANC_ONOFF)
        assertEquals(0x100F, TozoCommands.SET_DSP_CUSTOM_ANC_LEVEL)
        assertEquals(0x1003, TozoCommands.SET_DEVICE_BUTTON_CONFIG)
        assertEquals(0x1018, TozoCommands.SET_DSP_SENIOR_EQ_GAIN)
        // Every version of the touch lists has a list for its clicks and its long press, and the version of each model is one of them.
        assertEquals(17, TozoTables.touch_click.size)
        assertTrue(TozoModels.ALL.all { it.touch in 0..16 })
        assertEquals(32, TozoTables.eq_preset_names.size)
        assertTrue(TozoTables.eq_preset_gains.all { it.size == 10 })
        assertEquals(listOf(1, 2, 3, 4, 0, 5), TozoTables.anc_v1_modes)
        assertEquals(listOf(1, 2, 3, 4, 0, 6), TozoTables.anc_v2_modes)
        assertEquals(listOf(1, 2, 0), TozoTables.anc_v3_modes)
    }

    @Test
    fun theSessionReadsAndNothingElseIsSent() {
        for (known in listOf<TozoModel?>(null, model("0D0E"), model("45"), model("01"))) {
            val session = TozoSession(known)
            val start = session.start()
            assertTrue(start.all(session::allowed))
            assertTrue(session.poll().all(session::allowed))
            // Every read is a frame with no payload.
            assertTrue(start.all { it.size == 4 && (it[0].toInt() and 0xFF) == 0 })
        }
        // Never sent: power off (1010, only the speakers have it), the voice button's cloud setting (1023), the charging case's writes, the equalizer's reset, an unknown write, a short or empty message.
        val session = TozoSession(null)
        for (cmd in listOf(0x1010, 0x1023, 0x100C, 0x1101, 0x1105, 0x110D, 0x2001, 0x10A5)) assertFalse(session.allowed(TozoFrame.encode(cmd, byteArrayOf(1))), cmd.toString(16))
        assertFalse(session.allowed(byteArrayOf()))
        assertFalse(session.allowed(byteArrayOf(0, 1)))
        assertTrue(session.allowed(TozoFrame.encode(TozoCommands.GET_DEVICE_BATTERY_LEVEL)))
    }

    @Test
    fun theRecordedAnswersFillTheState() {
        val session = TozoSession(model("0D0E"))
        for (name in listOf("recorded_aerosound6pro_fw_reply", "recorded_aerosound6pro_battery_reply", "recorded_aerosound6pro_anc_mode_reply")) {
            val fed = session.feed(vector(name))
            assertTrue(fed.changed, name)
        }
        assertEquals("0.0.69", session.state.firmware?.text)
        assertEquals(Value.Number(100), session.state.values[Command.BATTERY_LEFT])
        assertEquals(Value.Number(99), session.state.values[Command.BATTERY_RIGHT])
        // The recorded mode is 1, noise cancelling: the shared control offers the modes of this model's list that it has (version 2: noise cancelling, transparency and adaptive after off).
        assertEquals(Value.Number(anc("anc")), session.state.values[Command.ANC_MODE])
        assertEquals(listOf(anc("off"), anc("anc"), anc("transparency"), anc("adaptive")).toSet(), session.state.noiseModeValues!!.toSet())
    }

    @Test
    fun noiseModesAreWrittenAsTheAppWritesThem() {
        val session = TozoSession(model("0D0E"))
        session.feed(vector("recorded_aerosound6pro_anc_mode_reply"))
        assertArrayEquals(vector("set_anc_on"), session.set(Command.ANC_MODE, anc("anc"))!!.single())
        // Adaptive on a list that has none is refused; the version 3 list has no adaptive and no wind.
        val v3 = TozoSession(TozoModels.ALL.first { it.features.contains("anc3") })
        assertNull(v3.set(Command.ANC_MODE, anc("adaptive")))
        assertNotNull(v3.set(Command.ANC_MODE, anc("anc")))
    }

    @Test
    fun theModeFramesCarryTheirOwnCommand() {
        val session = TozoSession(model("0D0E"))
        session.feed(vector("recorded_aerosound6pro_anc_mode_reply"))
        val cmds = listOf("off" to TozoCommands.SET_DEVICE_ANC_ONOFF, "anc" to TozoCommands.SET_DEVICE_ANC_ONOFF, "transparency" to TozoCommands.SET_DSP_HT_ONOFF, "adaptive" to TozoCommands.SET_DSP_ADAPTIVE_MODE_ONOFF)
        for ((label, cmd) in cmds) {
            val frame = session.set(Command.ANC_MODE, anc(label))!!.single()
            assertEquals(cmd, TozoFrame.cmdOf(frame), label)
            assertTrue(session.allowed(frame))
            // A read of the mode follows the write.
            assertEquals(TozoCommands.GET_DEVICE_ANC_MODE, TozoFrame.cmdOf(session.takeReadBacks().single()), label)
        }
        assertEquals(0, session.set(Command.ANC_MODE, anc("off"))!!.single()[3].toInt())
        assertEquals(1, session.set(Command.ANC_MODE, anc("anc"))!!.single()[3].toInt())
    }

    @Test
    fun theCustomLevelIsTwiceTheLevelAndTheX1HasItsOwn() {
        val first = TozoModels.ALL.first { it.features.contains("anc1") && it.mark != "45" }
        val session = TozoSession(first)
        session.feed(TozoFrame.encode(TozoCommands.GET_DSP_CUSTOM_ANC_LEVEL, byteArrayOf(10)))
        session.feed(vector("recorded_aerosound6pro_anc_mode_reply"))
        assertArrayEquals(vector("set_custom_anc_level_5"), session.change(SettingChange.Level(TozoSession.K_LEVEL, 5))!!.single())
        assertNull(session.change(SettingChange.Level(TozoSession.K_LEVEL, 11)))
        val level = session.groups.flatMap { it.settings }.filterIsInstance<Setting.Level>().first { it.key == TozoSession.K_LEVEL }
        assertEquals(5, level.value)
        // The X1 (mark 45) writes |2 * level - 22|: level 3 is 16, level 10 is 2.
        val x1 = TozoSession(model("45"))
        assertEquals(16, x1.change(SettingChange.Level(TozoSession.K_LEVEL, 3))!!.single()[3].toInt())
        assertEquals(2, x1.change(SettingChange.Level(TozoSession.K_LEVEL, 10))!!.single()[3].toInt())
    }

    @Test
    fun theTouchControlsAreWrittenWhole() {
        val session = TozoSession(model("0D0E"))
        session.feed(vector("recorded_aerosound6pro_button_config_reply"))
        val rows = session.groups.single { it.key == "tozo_touch" }.settings
        val rightDouble = rows.first { it.key == "tozo_touch_right_double" } as Setting.Choice
        assertEquals("next", rightDouble.value)
        // Version 7: a double tap may be any of the click actions; the write is the ten bytes, left then right, with the one gesture changed.
        val frame = session.change(SettingChange.Choice("tozo_touch_right_double", "previous"))!!.single()
        assertEquals(TozoCommands.SET_DEVICE_BUTTON_CONFIG, TozoFrame.cmdOf(frame))
        assertEquals("00030a0600" + "0103000500", hex(frame.copyOfRange(3, 13)))
        assertEquals(10, frame.size - 4)
        // An action the version does not list is refused.
        val unlisted = TozoSession.ACTIONS.entries.first { it.key !in TozoTables.touch_click[7] }.value
        assertNull(session.change(SettingChange.Choice("tozo_touch_right_double", unlisted)))
    }

    @Test
    fun theTouchEditsFollowTheApp() {
        // Version 10 keeps its single tap and its long press; version 4 keeps its triple tap.
        val ten = TozoSession(TozoModels.ALL.first { it.touch == 10 })
        ten.feed(TozoFrame.encode(TozoCommands.GET_DEVICE_BUTTON_CONFIG, ByteArray(10) { 1 }))
        val tenRows = ten.groups.single { it.key == "tozo_touch" }.settings.associateBy { it.key }
        assertTrue(tenRows.getValue("tozo_touch_left_single") is Setting.Information)
        assertTrue(tenRows.getValue("tozo_touch_left_long") is Setting.Information)
        assertTrue(tenRows.getValue("tozo_touch_left_double") is Setting.Choice)
        assertNull(ten.change(SettingChange.Choice("tozo_touch_left_long", "none")))
        val four = TozoSession(TozoModels.ALL.first { it.touch == 4 })
        four.feed(TozoFrame.encode(TozoCommands.GET_DEVICE_BUTTON_CONFIG, ByteArray(10) { 1 }))
        assertTrue(four.groups.single { it.key == "tozo_touch" }.settings.first { it.key == "tozo_touch_left_triple" } is Setting.Information)
    }

    @Test
    fun theStandardEqualizerIsTheRecordedFrame() {
        val flat = ByteArray(10)
        val session = TozoSession(model("01"))
        // The earbuds' ten gains and ten Qs, as the read answers them.
        session.feed(TozoFrame.encode(TozoCommands.GET_DSP_EQ_10_BAND_GAIN, flat + byteArrayOf(5, 6, 7, 8, 10, 12, 14, 16, 18, 20)))
        assertEquals(TozoEq.BASE_HZ, session.eqBandsHz)
        assertEquals(5, session.eqRangeDb)
        // Airoha earbuds carry the coefficients too: the frame starts with the same 21 bytes the recorded standard frame holds.
        val recorded = vector("set_eq_10band_standard_save")
        assertArrayEquals(recorded, TozoFrame.encode(TozoCommands.SET_DSP_EQ_10_BAND_GAIN, TozoEq.standard(List(10) { 0 })))
        val plain = TozoSession(model("000E"))
        plain.feed(TozoFrame.encode(TozoCommands.GET_DSP_EQ_10_BAND_GAIN, flat + byteArrayOf(5, 6, 7, 8, 10, 12, 14, 16, 18, 20)))
        assertArrayEquals(recorded, plain.eqCustomFramesDb(List(10) { 0.0 }, 0)!!.single())
        val tilted = plain.eqCustomFramesDb(List(10) { if (it < 5) 2.5 else -5.0 }, 0)!!.single()
        assertEquals("19".repeat(5) + "ce".repeat(5), hex(tilted.copyOfRange(3, 13)))
        assertEquals(21, tilted.size - 4)
        assertNull(plain.eqCustomFramesDb(List(9) { 0.0 }, 0))
        assertNull(plain.eqCustomFramesDb(List(10) { 0.0 }, 3))
    }

    @Test
    fun theSeniorEqualizerKeepsTheBandsTheEarbudsReported() {
        val reply = vector("recorded_aerosound6pro_senior_eq_reply")
        val session = TozoSession(model("0D0E"))
        session.feed(reply)
        assertEquals(10, session.eqReport!!.gainsDb!!.size)
        assertEquals(2.9, session.eqReport!!.gainsDb!![0], 1e-9)
        // The recorded write: save flag, then frequency, gain in tenths and Q byte of every band. Built from the reported bands it is the same bytes.
        val written = vector("recorded_aerosound6pro_set_senior_eq_save")
        val frame = TozoFrame.Stream().feed(written).single()
        val payload = frame.payload
        val freqs = List(10) { (payload[1 + it * 4].toInt() and 0xFF) or ((payload[2 + it * 4].toInt() and 0xFF) shl 8) }
        val gains = List(10) { payload[3 + it * 4].toInt() }
        val qs = List(10) { payload[4 + it * 4].toInt() and 0xFF }
        assertArrayEquals(payload, TozoEq.senior(freqs, gains, qs))
        assertEquals(listOf(20, 50, 100, 200, 400, 800, 1600, 3200, 6400, 12800), freqs)
        // A gain edit sends the bands' own frequencies and Qs with the new gains; a preset sends the base bands with Q 0.
        val edited = session.eqCustomFramesDb(List(10) { 1.5 }, 0)!!.single()
        val body = TozoFrame.Stream().feed(edited).single()
        assertEquals(TozoCommands.SET_DSP_SENIOR_EQ_GAIN, body.cmd)
        assertEquals(41, body.payload.size)
        assertEquals(1, body.payload[0].toInt())
        assertEquals(15, body.payload[3].toInt())
        assertEquals(2, body.payload[40].toInt() and 0xFF)
        val preset = TozoSession(model("0D0E")).also { it.feed(reply) }.eqPresetFrames(TozoTables.eq_preset_names[1])!!.single()
        val presetBody = TozoFrame.Stream().feed(preset).single().payload
        assertEquals(0, presetBody[4].toInt())
        assertEquals(0, presetBody[40].toInt())
    }

    @Test
    fun theFitTestSendsItsLengthThenStartsAndReadsOneByteForBothOrOneEach() {
        val session = TozoSession(model("160E"))
        assertTrue(session.state.fitTest)
        assertTrue(session.state.fitSound)
        assertEquals(io.github.omegadestroyer.pairfree.protocol.FitSoundKind.TOZO, session.state.fitSoundKind)
        val frames = session.startFitTest()!!
        assertEquals(listOf(TozoCommands.SET_EAR_CANAL_FIT_TEST_PRE_START, TozoCommands.SET_EAR_CANAL_FIT_TEST_START), frames.map { TozoFrame.cmdOf(it) })
        assertEquals(10, TozoFrame.Stream().feed(frames[0]).single().payload.single().toInt())
        assertTrue(frames.all { session.allowed(it) })
        session.feed(TozoFrame.encode(TozoCommands.DEVICE_EAR_CANAL_FIT_STATUS, byteArrayOf(1, 2)))
        assertEquals(FitResult(FitResult.Fit.GOOD, FitResult.Fit.NOT_FIT), session.state.fit)
        session.feed(TozoFrame.encode(TozoCommands.DEVICE_EAR_CANAL_FIT_STATUS, byteArrayOf(1)))
        assertEquals(FitResult(FitResult.Fit.GOOD, FitResult.Fit.GOOD), session.state.fit)
        session.startFitTest()
        assertNull(session.state.fit)
        // a product without the feature, and one not known, show no test
        assertFalse(TozoSession(model("0D0E")).state.fitTest)
        assertNull(TozoSession(null).startFitTest())
    }

    @Test
    fun theFitSoundIsTheSameEveryTimeAtTheClipsLevel() {
        val a = TozoFitSound.make(16_000, 2)
        assertTrue(a.contentEquals(TozoFitSound.make(16_000, 2)))
        val rms = Math.sqrt(a.sumOf { it.toDouble() * it } / a.size)
        assertEquals(TozoFitSound.RMS, rms, 0.005)
        assertTrue(a.all { Math.abs(it) <= TozoFitSound.PEAK + 1e-6 })
    }

    @Test
    fun anUnknownProductThatAnswersBothEqualizerReadsShowsTheSeniorCurve() {
        val session = TozoSession(null)
        session.feed(TozoFrame.encode(TozoCommands.GET_DSP_EQ_10_BAND_GAIN, "000000000000000000000a0a0a0a0a0a0a0a0a0a".hexBytes()))
        session.feed(vector("recorded_aerosound6pro_senior_eq_reply"))
        assertEquals(2.9, session.eqReport!!.gainsDb!![0], 1e-9)
    }

    @Test
    fun theSeniorEqualizerTunesFrequencyOnTheAppsGridAndKeepsTheReportedQ() {
        val session = TozoSession(model("0D0E"))
        session.feed(vector("recorded_aerosound6pro_senior_eq_reply"))
        val tuning = session.eqTuning!!
        assertTrue(tuning.qFixed)
        assertEquals(91, TozoEq.SENIOR_GRID.size)
        assertEquals(20, TozoEq.SENIOR_GRID.first())
        assertEquals(12800, TozoEq.SENIOR_GRID.last())
        assertEquals(TozoEq.SENIOR_GRID.sorted(), TozoEq.SENIOR_GRID)
        assertTrue(TozoEq.BASE_HZ.all { it in TozoEq.SENIOR_GRID })
        val tune = session.eqReport!!.tune!!
        assertEquals(listOf(20, 50, 100, 200, 400, 800, 1600, 3200, 6400, 12800), tune.map { it.hz })
        assertEquals(listOf(0, 0, 0, 0, 1, 1, 1, 1, 1, 2), tune.map { it.q.toInt() })
        val moved = tune.toMutableList().also { it[2] = it[2].copy(hz = 123) }
        val body = TozoFrame.Stream().feed(session.eqTunedFrames(List(10) { 1.5 }, moved, 0)!!.single()).single()
        assertEquals(TozoCommands.SET_DSP_SENIOR_EQ_GAIN, body.cmd)
        // 123 Hz lies between the grid's 120 and 130 and goes to the nearer, 120; the gain and the other bands' Qs are as before.
        assertEquals(120, (body.payload[1 + 2 * 4].toInt() and 0xFF) or ((body.payload[2 + 2 * 4].toInt() and 0xFF) shl 8))
        assertEquals(15, body.payload[3].toInt())
        assertEquals(2, body.payload[40].toInt() and 0xFF)
        // A tune that leaves every band where it was is the bytes of a gain edit alone.
        val same = TozoFrame.Stream().feed(TozoSession(model("0D0E")).also { it.feed(vector("recorded_aerosound6pro_senior_eq_reply")) }.eqTunedFrames(List(10) { 1.5 }, tune, 0)!!.single()).single()
        val edited = TozoFrame.Stream().feed(TozoSession(model("0D0E")).also { it.feed(vector("recorded_aerosound6pro_senior_eq_reply")) }.eqCustomFramesDb(List(10) { 1.5 }, 0)!!.single()).single()
        assertArrayEquals(edited.payload, same.payload)
        assertNull(TozoSession(model("0D0E")).eqTuning)
    }

    @Test
    fun anAirohaChipGetsTheCoefficientsToo() {
        val gains = List(10) { 0 }
        val q = TozoEq.BASE_Q_TENTHS
        val two = TozoEq.airoha(gains, q, true, fourRates = false)!!
        assertArrayEquals(TozoEq.standard(gains, q, true), two.copyOfRange(0, 21))
        // The container: the number of rates, then per rate its id, the count of 16-bit values and the values.
        assertEquals(2, two[21].toInt())
        assertEquals(1, two[25].toInt())
        val four = TozoEq.airoha(gains, q, true, fourRates = true)!!
        assertEquals(4, four[21].toInt())
        assertTrue(four.size > two.size)
        // The frame is longer than the app's 170-byte pieces, so it goes out in pieces, each one allowed, with a wait after all but the last.
        val session = TozoSession(model("01"))
        session.feed(TozoFrame.encode(TozoCommands.GET_DSP_EQ_10_BAND_GAIN, ByteArray(10) + byteArrayOf(5, 6, 7, 8, 10, 12, 14, 16, 18, 20)))
        val pieces = session.eqCustomFramesDb(List(10) { 0.0 }, 0)!!
        assertTrue(pieces.size > 1)
        assertTrue(pieces.all { it.size <= TozoSession.SUB_PACKET })
        assertTrue(pieces.all(session::allowed))
        assertEquals(TozoCommands.SET_DSP_EQ_10_BAND_GAIN_FOR_AIROHA, TozoFrame.cmdOf(pieces.first()))
        assertEquals(TozoSession.WAIT_MS, session.replyMs(pieces.first()))
        assertEquals(session.pacing.replyMs, session.replyMs(pieces.last()))
        // The Airoha chip's senior curve (mark 9C) goes out on 1019 in the same layout, on the base bands.
        val senior = TozoSession(model("9C"))
        senior.feed(vector("recorded_aerosound6pro_senior_eq_reply"))
        assertEquals(TozoEq.BASE_HZ, senior.eqBandsHz)
        val written = senior.eqCustomFramesDb(List(10) { 0.0 }, 0)!!
        assertEquals(TozoCommands.SET_DSP_SENIOR_EQ_GAIN_FOR_AIROHA, TozoFrame.cmdOf(written.first()))
        assertEquals(TozoFrame.cmdOf(pieces.first()) + 0x000C, TozoFrame.cmdOf(written.first()))
        assertEquals(TozoCommands.GET_DSP_SENIOR_EQ_GAIN, TozoFrame.cmdOf(senior.takeReadBacks().single()))
    }

    @Test
    fun theSwitchesAreReadAndWritten() {
        val session = TozoSession(null)
        session.feed(TozoFrame.encode(TozoCommands.GET_DSP_GAMING_MODE_ONOFF, byteArrayOf(1)))
        session.feed(TozoFrame.encode(TozoCommands.GET_LDAC_ONOFF, byteArrayOf(0)))
        session.feed(TozoFrame.encode(TozoCommands.GET_VOICE_WAKE_UP_ONOFF, byteArrayOf(1)))
        session.feed(TozoFrame.encode(TozoCommands.GET_LR_SOUND_BALANCE, byteArrayOf(6)))
        session.feed(TozoFrame.encode(TozoCommands.GET_SOUND_EFFECT_MODE, byteArrayOf(1)))
        assertEquals(Value.Switch(true), session.state.values[Command.GAME_MODE])
        val rows = session.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(Setting.Toggle(TozoSession.K_LDAC, false), rows[TozoSession.K_LDAC])
        assertEquals(Setting.Toggle(TozoSession.K_WAKE, true), rows[TozoSession.K_WAKE])
        assertEquals(Setting.Level(TozoSession.K_BALANCE, 6, 0, 11), rows[TozoSession.K_BALANCE])
        assertEquals("spatial", (rows[TozoSession.K_EFFECT] as Setting.Choice).value)
        val ldac = session.change(SettingChange.Toggle(TozoSession.K_LDAC, true))!!.single()
        assertEquals(TozoCommands.SET_LDAC_ONOFF, TozoFrame.cmdOf(ldac))
        assertEquals(1, ldac[3].toInt())
        assertEquals(TozoCommands.SET_DSP_GAMING_MODE_ONOFF, TozoFrame.cmdOf(session.set(Command.GAME_MODE, 0)!!.single()))
        assertNull(session.change(SettingChange.Level(TozoSession.K_BALANCE, 12)))
        // Head tracking is only for the products the app's table gives it.
        assertNull(TozoSession(model("01")).change(SettingChange.Choice(TozoSession.K_EFFECT, "head_tracking")))
    }

    @Test
    fun theEarbudsAreToldWhenTheAppHoldsTheCasesLink() {
        val session = TozoSession(TozoModels.fromMark("180E"))
        assertEquals("10220101", hex(session.caseLinked(true).single()).take(8))
        assertEquals("10220100", hex(session.caseLinked(false).single()).take(8))
        assertTrue(session.allowed(session.caseLinked(true).single()))
    }

    @Test
    fun theNeckMonitoringIsReadWrittenAndShowsTheAngle() {
        val session = TozoSession(TozoModels.ALL.first { it.features.contains("cervical") })
        assertTrue(session.start().any { TozoFrame.cmdOf(it) == TozoCommands.GET_CERVICAL_SPINE_MONITORING_SETTING })
        assertFalse(TozoSession(TozoModels.ALL.first { !it.features.contains("cervical") }).start().any { TozoFrame.cmdOf(it) == TozoCommands.GET_CERVICAL_SPINE_MONITORING_SETTING })
        fun rows() = session.groups.flatMap { it.settings }.associateBy { it.key }
        assertNull(rows()[TozoSession.K_NECK_MODE])
        // A mode the app does not list is not taken.
        assertFalse(session.feed(TozoFrame.encode(TozoCommands.GET_CERVICAL_SPINE_MONITORING_SETTING, byteArrayOf(0, 7, 0))).changed)
        session.feed(TozoFrame.encode(TozoCommands.GET_CERVICAL_SPINE_MONITORING_SETTING, byteArrayOf(0, 5, 0)))
        assertEquals("smart", (rows()[TozoSession.K_NECK_MODE] as Setting.Choice).value)
        assertEquals(Setting.Toggle(TozoSession.K_NECK_ON, false), rows()[TozoSession.K_NECK_ON])
        // Angles pushed while monitoring is off are ignored; once it is on they show, 180 minus the first and the second minus 180.
        assertFalse(session.feed(TozoFrame.encode(TozoCommands.DEVICE_CERVICAL_SPINE_ANGLE_CHANGE, byteArrayOf(0, 0, 0, 0, 0))).changed)
        val on = session.change(SettingChange.Toggle(TozoSession.K_NECK_ON, true))!!
        assertEquals("102c" + "03" + "010500", hex(on.single()).substring(0, 12).lowercase())
        assertTrue(session.feed(TozoFrame.encode(TozoCommands.DEVICE_CERVICAL_SPINE_ANGLE_CHANGE, byteArrayOf(168.toByte(), 0, 192.toByte(), 0, 90))).changed)
        assertEquals(Setting.Information(TozoSession.K_NECK_ANGLE, "10° ↕  10° ↔"), rows()[TozoSession.K_NECK_ANGLE])
        val mode = session.change(SettingChange.Choice(TozoSession.K_NECK_MODE, "power_saving"))!!.single()
        assertEquals("102c" + "03" + "010a00", hex(mode).substring(0, 12).lowercase())
        assertNull(TozoSession(model("01")).change(SettingChange.Choice(TozoSession.K_NECK_MODE, "smart")))
    }

    @Test
    fun theHeadMovementSwitchIsReadAndWritten() {
        val session = TozoSession(TozoModels.ALL.first { it.features.contains("gyroscope") })
        session.feed(TozoFrame.encode(TozoCommands.GET_HEAD_ACTION_CONTROL, byteArrayOf(1, 1, 0, 0)))
        assertEquals(Setting.Toggle(TozoSession.K_HEAD_CALL, true), session.groups.flatMap { it.settings }.first { it.key == TozoSession.K_HEAD_CALL })
        val off = session.change(SettingChange.Toggle(TozoSession.K_HEAD_CALL, false))!!.single()
        assertEquals("1015" + "04" + "00000000" + "00", hex(off))
        // Head tracking models have the calibration action; the write has no payload.
        val tracking = TozoSession(TozoModels.ALL.first { it.features.contains("head_track") })
        tracking.feed(TozoFrame.encode(TozoCommands.GET_SOUND_EFFECT_MODE, byteArrayOf(0)))
        assertTrue(tracking.groups.flatMap { it.settings }.any { it.key == TozoSession.K_CALIBRATE })
        assertEquals("10140000", hex(tracking.change(SettingChange.Press(TozoSession.K_CALIBRATE))!!.single()))
        assertNull(TozoSession(model("01")).change(SettingChange.Press(TozoSession.K_CALIBRATE)))
        // A short answer is not taken.
        assertFalse(TozoSession(null).feed(TozoFrame.encode(TozoCommands.GET_HEAD_ACTION_CONTROL, byteArrayOf(1))).changed)
        // The single mode notifications make the session read the mode again.
        val noisy = TozoSession(null)
        noisy.feed(TozoFrame.encode(TozoCommands.DEVICE_HT_ONOFF_CHANGE, byteArrayOf(1)))
        assertEquals(TozoCommands.GET_DEVICE_ANC_MODE, TozoFrame.cmdOf(noisy.takeOutbox().single()))
    }

    @Test
    fun theReportKeepsWhatWasAsked() {
        val session = TozoSession(null)
        for (frame in session.start()) session.allowed(frame)
        session.feed(vector("recorded_aerosound6pro_battery_reply"))
        assertEquals(setOf(TozoCommands.GET_DEVICE_BATTERY_LEVEL), session.answered.keys)
        assertTrue(session.received > 0)
        assertTrue(session.sentFrames.isNotEmpty())
    }
}
