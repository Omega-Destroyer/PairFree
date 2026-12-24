package io.github.omegadestroyer.pairfree.protocol.motorola

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.repoFile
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

class MotorolaTest {
    private fun model(name: String): MotorolaModel = MotorolaModels.ALL.first { it.name == name }

    private fun hex(value: String): ByteArray {
        val clean = value.filter { !it.isWhitespace() }
        return ByteArray(clean.length / 2) { clean.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
    }

    private fun vectors(): Map<String, ByteArray> {
        val root = Json.parseToJsonElement(repoFile("data/motorola/research/vectors.json").readText()).jsonObject
        return root.getValue("vectors").jsonArray.associate {
            val o = it.jsonObject
            o.getValue("name").jsonPrimitive.content to hex(o.getValue("bytes").jsonPrimitive.content)
        }
    }

    private fun frame(opcode: Int, payload: ByteArray = ByteArray(0), type: Int = 160, result: Int = 0): ByteArray =
        MotorolaCodec.encode(opcode, payload, seq = 0, type = type, result = result)

    private fun notify(opcode: Int, payload: ByteArray = ByteArray(0)): ByteArray =
        frame(opcode, payload, type = 192)

    private fun featuresPayload(vararg features: Pair<Int, List<Int>>): ByteArray {
        val out = ArrayList<Byte>()
        out += features.size.toByte()
        for ((id, actions) in features) {
            out += id.toByte()
            out += 0
            out += 0
            out += actions.size.toByte()
            for (a in actions) out += a.toByte()
        }
        return out.toByteArray()
    }

    private fun configList(vararg records: Triple<Int, Int, Int>): ByteArray {
        val out = ArrayList<Byte>()
        out += records.size.toByte()
        for ((type, support, state) in records) {
            out += type.toByte(); out += support.toByte(); out += state.toByte()
        }
        return out.toByteArray()
    }

    private fun userEqPayload(hz: List<Int>, gains: List<Float>, q: Float = 0.75f): ByteArray {
        val n = hz.size
        val p = ByteArray(13 + 16 * n)
        p[0] = 63
        MotorolaCodec.writeF32le(p, 1, -8f)
        MotorolaCodec.writeF32le(p, 5, -8f)
        MotorolaCodec.writeI32le(p, 9, n)
        for (i in 0 until n) {
            val at = 13 + 16 * i
            MotorolaCodec.writeI32le(p, at, MotorolaWire.EQ_DEFAULT_TYPE)
            MotorolaCodec.writeF32le(p, at + 4, gains[i])
            MotorolaCodec.writeF32le(p, at + 8, hz[i].toFloat())
            MotorolaCodec.writeF32le(p, at + 12, q)
        }
        return p
    }

    private fun hardwarePayload(modelId: String, fw: ByteArray, hw: String): ByteArray {
        val p = ByteArray(94)
        val m = modelId.encodeToByteArray()
        m.copyInto(p, 0, 0, minOf(m.size, 29))
        fw.copyInto(p, 87, 0, minOf(fw.size, 4))
        val h = hw.encodeToByteArray()
        h.copyInto(p, 91, 0, minOf(h.size, 3))
        return p
    }

    private fun settings(talk: MotorolaSession): Map<String, Setting> =
        talk.groups.flatMap { it.settings }.associateBy { it.key }

    @Test
    fun wireVectorsMatchTheCodec() {
        val v = vectors()
        var frames = 0
        for ((name, bytes) in v) {
            val parsed = MotorolaCodec.parse(bytes) ?: continue
            frames++
            assertArrayEquals(bytes, MotorolaCodec.encode(parsed.opcode, parsed.payload, parsed.seq, parsed.type, parsed.result), name)
        }
        assertTrue(frames >= 30)
        assertArrayEquals(v.getValue("get_battery_request"), MotorolaCodec.encode(5))
        assertArrayEquals(v.getValue("get_profile_version_request"), MotorolaCodec.encode(0))
        assertArrayEquals(v.getValue("get_support_features_request"), MotorolaCodec.encode(1))
        assertArrayEquals(v.getValue("get_hardware_info_request"), MotorolaCodec.encode(4))
        assertArrayEquals(v.getValue("get_device_name_request"), MotorolaCodec.encode(3))
        // Decoder reassembles frames split across reads and skips junk.
        val one = v.getValue("get_battery_request")
        val decoder = MotorolaCodec.Decoder()
        val junk = byteArrayOf(1, 2, 3)
        assertTrue(decoder.feed(junk + one.copyOfRange(0, 7)).isEmpty())
        val got = decoder.feed(one.copyOfRange(7, one.size) + one)
        assertEquals(2, got.size)
        assertEquals(5, got[0].opcode)
        assertEquals(5, got[1].opcode)
    }

    @Test
    fun builderSequenceMatchesTheApp() {
        val b = MotorolaBuilder()
        assertEquals(0, MotorolaCodec.parse(b.frame(0))!!.seq)
        assertEquals(0, MotorolaCodec.parse(b.frame(1))!!.seq)
        assertEquals(0, MotorolaCodec.parse(b.frame(513, 1, 1))!!.seq)
        assertEquals(1, MotorolaCodec.parse(b.frame(513, 1, 3))!!.seq)
        assertEquals(2, MotorolaCodec.parse(b.frame(11, 0xFC, 0xFF, 0x05, 0x00))!!.seq)
        b.reset()
        assertEquals(0, MotorolaCodec.parse(b.frame(512))!!.seq)
    }

    @Test
    fun openingFramesAndPollAreAllowedForEveryModel() {
        for (m in MotorolaModels.ALL + listOf(null)) {
            val talk = MotorolaSession(m)
            assertEquals(listOf(0, 1), talk.start().map { MotorolaCodec.parse(it)!!.opcode }, m?.name)
            assertTrue(talk.start().all(talk::allowed), m?.name)
            assertEquals(listOf(5), talk.poll().map { MotorolaCodec.parse(it)!!.opcode })
            assertTrue(talk.poll().all(talk::allowed), m?.name)
            assertEquals(3_000L, talk.replyMs(talk.start().first()))
        }
    }

    @Test
    fun initSendsListSupportInfoWhenProfile18AndFeature0HasAction11() {
        val talk = MotorolaSession(null)
        talk.start()
        val features = featuresPayload(
            0 to (0..11).toList(),
            104 to listOf(0),
            117 to listOf(0),
            118 to listOf(0),
            125 to listOf(0),
            126 to listOf(0),
        )
        val profileReply = frame(0, byteArrayOf(1, 8))
        val featuresReply = frame(1, features)
        assertFalse(talk.feed(profileReply).changed)
        assertTrue(talk.takeOutbox().isEmpty())
        val fed = talk.feed(featuresReply)
        assertTrue(fed.changed)
        assertTrue(fed.answers.size == 1)
        val out = talk.takeOutbox()
        assertEquals(1, out.size)
        val pdu = MotorolaCodec.parse(out.single())!!
        assertEquals(11, pdu.opcode)
        assertArrayEquals(byteArrayOf(0xFC.toByte(), 0xFF.toByte(), 0x05, 0x00), pdu.payload)
        assertTrue(talk.allowed(out.single()))
        // The config list reply then leaves out opcode 2, which it already carries.
        val listReply = frame(11, configList(Triple(26, 1, 0), Triple(13, 1, 0)))
        talk.feed(listReply)
        val batch = talk.takeOutbox().map { MotorolaCodec.parse(it)!!.opcode }
        assertEquals(listOf(3, 4, 5, 6, 12, 10, 256, 512, 514, 768, 769, 770, 772), batch)
        // Hardware info marks the features ready and queues the feature-gated reads, without duplicates.
        val hw = hardwarePayload("XT2645-1", byteArrayOf(49, 100, 51, 52), "1.0")
        assertTrue(talk.feed(frame(4, hw)).changed)
        assertEquals("15234", (talk.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        val readyReads = talk.takeOutbox().map { MotorolaCodec.parse(it)!!.opcode }
        assertTrue(520 in readyReads)
        assertTrue(523 in readyReads)
        assertTrue(526 in readyReads)
        assertTrue(529 in readyReads, "config support type 26 makes conversation awareness available")
        assertTrue(1024 !in readyReads)
        assertTrue(readyReads.none { it in batch }, "nothing read in the opening batches is asked again")
        // Channel id 1 lets volume boost be read when feature 113 is reported.
        val f2 = MotorolaSession(null)
        f2.feed(frame(0, byteArrayOf(1, 8)))
        f2.feed(frame(1, featuresPayload(0 to (0..10).toList(), 113 to listOf(0))))
        f2.takeOutbox()
        f2.feed(frame(4, hw))
        f2.takeOutbox()
        f2.feed(frame(12, byteArrayOf(1)))
        assertTrue(787 in f2.takeOutbox().map { MotorolaCodec.parse(it)!!.opcode })
    }

    @Test
    fun initSendsTheThreeReadBatchesForOlderFirmwareOrNoAction11() {
        val talk = MotorolaSession(null)
        talk.start()
        talk.feed(frame(0, byteArrayOf(1, 7)))
        talk.feed(frame(1, featuresPayload(0 to (0..10).toList())))
        val out = talk.takeOutbox().map { MotorolaCodec.parse(it)!!.opcode }
        assertEquals(listOf(3, 4, 5, 6, 12, 10, 2, 256, 512, 514, 768, 769, 770, 772), out)
        assertTrue(talk.allowed(MotorolaCodec.encode(3)))
        // A channel with no answers at all falls back to the batches after the two opening reads time out.
        val silent = MotorolaSession(null)
        val start = silent.start()
        assertFalse(silent.unanswered(start[0]))
        assertFalse(silent.unanswered(start[1]))
        assertEquals(listOf(3, 4, 5, 6, 12, 10, 2, 256, 512, 514, 768, 769, 770, 772), silent.takeOutbox().map { MotorolaCodec.parse(it)!!.opcode })
        // The list-support request timing out also falls back.
        val timed = MotorolaSession(null)
        timed.start()
        timed.feed(frame(0, byteArrayOf(1, 8)))
        timed.feed(frame(1, featuresPayload(0 to (0..11).toList())))
        val eleven = timed.takeOutbox().single()
        assertFalse(timed.unanswered(eleven))
        assertEquals(14, timed.takeOutbox().size)
    }

    @Test
    fun batteryAndDeviceInfoParse() {
        val talk = MotorolaSession(model("moto buds 2 ultra"))
        val f = talk.feed(notify(9, byteArrayOf(80, 0xFF.toByte(), 0xE0.toByte())))
        assertTrue(f.changed)
        assertEquals(80, talk.state.number(Command.BATTERY_LEFT))
        assertNull(talk.state.number(Command.BATTERY_RIGHT))
        assertEquals(96, talk.state.number(Command.BATTERY_CASE))
        talk.feed(frame(3, "Moto Buds\u0000junk".encodeToByteArray()))
        assertTrue(settings(talk)["motorola_device_name"] is Setting.Text)
        assertEquals("Moto Buds", (settings(talk)["motorola_device_name"] as Setting.Text).value)
        talk.feed(frame(6, byteArrayOf(1)))
        val hw = hardwarePayload("XT2645-1", byteArrayOf(0x31, 0x32, 0x33, 0x34), "2.0")
        talk.feed(frame(4, hw))
        assertEquals("1234", (talk.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        talk.feed(frame(10, byteArrayOf(4)))
        talk.feed(frame(12, byteArrayOf(1)))
        // A text device name writes opcode 7 without a terminator and matches the vector.
        val v = vectors()
        val out = talk.change(SettingChange.Choice("motorola_device_name", "Moto Buds"))!!
        assertArrayEquals(MotorolaCodec.parse(v.getValue("set_device_name_example"))!!.payload, MotorolaCodec.parse(out.single())!!.payload)
        assertTrue(talk.allowed(out.single()))
        assertNull(talk.change(SettingChange.Choice("motorola_device_name", "")))
        assertNull(talk.change(SettingChange.Choice("motorola_device_name", "x".repeat(64))))
    }

    @Test
    fun allSettingsRowsShowFromEarbudReplies() {
        val talk = MotorolaSession(model("moto buds 2 ultra"))
        talk.feed(frame(2, configList(Triple(26, 1, 0))))
        talk.feed(frame(3, "Moto Buds\u0000".encodeToByteArray()))
        talk.feed(frame(6, byteArrayOf(0)))
        talk.feed(frame(12, byteArrayOf(1)))
        talk.feed(frame(512, byteArrayOf(2, 4)))
        talk.feed(frame(514, byteArrayOf(1, 1)))
        talk.feed(frame(520, byteArrayOf(1)))
        talk.feed(frame(523, byteArrayOf(1)))
        talk.feed(frame(526, byteArrayOf(1)))
        talk.feed(frame(529, byteArrayOf(1, 6, 2)))
        talk.feed(frame(778, byteArrayOf(1, 1)))
        talk.feed(frame(780, byteArrayOf(1, 1)))
        talk.feed(frame(782, byteArrayOf(1)))
        talk.feed(frame(787, byteArrayOf(1)))
        talk.feed(frame(796, byteArrayOf(1)))
        talk.feed(frame(799, byteArrayOf(1)))
        talk.feed(frame(1026, byteArrayOf(1)))
        talk.feed(frame(1030, byteArrayOf(1, 1)))
        talk.feed(frame(1034, byteArrayOf(1, 1)))
        talk.feed(frame(1038, byteArrayOf(1, 0)))
        val rows = settings(talk)
        assertEquals("transparency", (rows["motorola_noise_mode"] as Setting.Choice).value)
        assertEquals(listOf("off", "transparency", "adaptive", "anc"), (rows["motorola_noise_mode"] as Setting.Choice).options)
        assertEquals("head_tracking", (rows["motorola_spatial_audio"] as Setting.Choice).value)
        assertTrue((rows["motorola_hi_res"] as Setting.Toggle).on)
        assertTrue((rows["motorola_low_latency"] as Setting.Toggle).on)
        assertTrue((rows["motorola_volume_boost"] as Setting.Toggle).on)
        assertTrue((rows["motorola_bass_enhancement"] as Setting.Toggle).on)
        assertTrue((rows["motorola_leakage_compensation"] as Setting.Toggle).on)
        assertTrue((rows["motorola_dual_connection"] as Setting.Toggle).on)
        assertTrue((rows["motorola_le_audio"] as Setting.Toggle).on)
        assertTrue((rows["motorola_in_ear_detection"] as Setting.Toggle).on)
        assertTrue((rows["motorola_sound_recognition"] as Setting.Toggle).on)
        assertTrue((rows["motorola_max_volume_protection"] as Setting.Toggle).on)
        assertTrue((rows["motorola_boost_voice"] as Setting.Toggle).on)
        assertTrue((rows["motorola_conversation_awareness"] as Setting.Toggle).on)
        val timeout = rows["motorola_conversation_timeout"] as Setting.Level
        assertEquals(6, timeout.value)
        assertEquals(6, timeout.min)
        assertEquals(9, timeout.max)
        assertTrue((rows["motorola_find_left"] as Setting.Action).active)
        assertFalse((rows["motorola_find_right"] as Setting.Action).active)
        // The loop offers Auto Volume and Case recording; Moto Buds offers Adaptive hearing.
        val loop = MotorolaSession(model("moto buds loop"))
        loop.feed(frame(790, byteArrayOf(1)))
        loop.feed(frame(792, byteArrayOf(1)))
        assertTrue((settings(loop)["motorola_auto_volume"] as Setting.Toggle).on)
        assertTrue((settings(loop)["motorola_case_recording"] as Setting.Toggle).on)
        val guitar = MotorolaSession(model("Moto Buds"))
        guitar.feed(frame(514, byteArrayOf(1, 1)))
        assertTrue((settings(guitar)["motorola_adaptive_hearing"] as Setting.Action).active)
        // Rows not offered by this model's features stay hidden.
        val bare = MotorolaSession(model("moto buds 2"))
        bare.feed(frame(512, byteArrayOf(0, 0)))
        bare.feed(frame(782, byteArrayOf(0)))
        val bareRows = settings(bare)
        assertTrue("motorola_noise_mode" in bareRows)
        assertTrue("motorola_low_latency" in bareRows)
        assertFalse("motorola_spatial_audio" in bareRows)
        assertFalse("motorola_le_audio" in bareRows)
        assertFalse("motorola_volume_boost" in bareRows) // channel id not known
    }

    @Test
    fun messagesAreWritesWithTheAppsExactBytes() {
        val v = vectors()
        fun ultra() = MotorolaSession(model("moto buds 2 ultra"))
        assertEquals(listOf("off", "transparency", "adaptive", "anc"), (settings(ultra().also { it.feed(frame(512, byteArrayOf(0, 0))) })["motorola_noise_mode"] as Setting.Choice).options)
        assertArrayEquals(v.getValue("set_anc_off"), ultra().change(SettingChange.Choice("motorola_noise_mode", "off"))!!.single())
        assertArrayEquals(v.getValue("set_anc_adaptive"), ultra().change(SettingChange.Choice("motorola_noise_mode", "adaptive"))!!.single())
        assertArrayEquals(v.getValue("set_anc_noise_cancellation"), ultra().change(SettingChange.Choice("motorola_noise_mode", "anc"))!!.single())
        assertArrayEquals(v.getValue("set_anc_transparency"), ultra().change(SettingChange.Choice("motorola_noise_mode", "transparency"))!!.single())
        assertArrayEquals(v.getValue("set_spatial_audio_on"), ultra().change(SettingChange.Choice("motorola_spatial_audio", "on"))!!.single())
        assertArrayEquals(v.getValue("set_spatial_audio_head_tracking"), ultra().change(SettingChange.Choice("motorola_spatial_audio", "head_tracking"))!!.single())
        assertArrayEquals(v.getValue("set_hi_res_on"), ultra().change(SettingChange.Toggle("motorola_hi_res", true))!!.single())
        assertArrayEquals(v.getValue("set_low_latency_on"), ultra().change(SettingChange.Toggle("motorola_low_latency", true))!!.single())
        assertArrayEquals(v.getValue("set_volume_boost_on"), ultra().change(SettingChange.Toggle("motorola_volume_boost", true))!!.single())
        assertArrayEquals(v.getValue("set_auto_volume_on"), MotorolaSession(model("moto buds loop")).change(SettingChange.Toggle("motorola_auto_volume", true))!!.single())
        assertArrayEquals(v.getValue("set_case_recording_on"), MotorolaSession(model("moto buds loop")).change(SettingChange.Toggle("motorola_case_recording", true))!!.single())
        assertArrayEquals(v.getValue("set_bass_enhancement_on"), ultra().change(SettingChange.Toggle("motorola_bass_enhancement", true))!!.single())
        assertArrayEquals(v.getValue("set_leakage_compensation_on"), ultra().change(SettingChange.Toggle("motorola_leakage_compensation", true))!!.single())
        assertArrayEquals(v.getValue("set_sound_recognition_on"), ultra().change(SettingChange.Toggle("motorola_sound_recognition", true))!!.single())
        assertArrayEquals(v.getValue("set_max_volume_protection_on"), ultra().change(SettingChange.Toggle("motorola_max_volume_protection", true))!!.single())
        assertArrayEquals(v.getValue("set_boost_voice_on"), ultra().change(SettingChange.Toggle("motorola_boost_voice", true))!!.single())
        assertArrayEquals(v.getValue("set_adaptive_hearing_start"), MotorolaSession(model("Moto Buds")).change(SettingChange.Press("motorola_adaptive_hearing"))!!.single())
        val conv = ultra().also { it.feed(frame(2, configList(Triple(26, 1, 0)))); it.feed(frame(529, byteArrayOf(0, 6))) }
        assertArrayEquals(v.getValue("set_conversation_awareness_on_6s"), conv.change(SettingChange.Toggle("motorola_conversation_awareness", true))!!.single())
        assertArrayEquals(v.getValue("set_fit_test_start"), ultra().startFitTest()!!.single())
        assertArrayEquals(v.getValue("set_fit_test_cancel"), MotorolaCodec.encode(1024, byteArrayOf(0)))
        assertArrayEquals(v.getValue("set_in_ear_detection_on"), ultra().change(SettingChange.Toggle("motorola_in_ear_detection", true))!!.single())
        assertArrayEquals(v.getValue("ring_left_earbud"), ultra().change(SettingChange.Press("motorola_find_left"))!!.single())
        assertArrayEquals(v.getValue("ring_right_earbud"), ultra().change(SettingChange.Press("motorola_find_right"))!!.single())
        val ringing = ultra()
        ringing.change(SettingChange.Press("motorola_find_left"))
        val stop = ringing.change(SettingChange.Press("motorola_find_left"))!!.single()
        assertArrayEquals(MotorolaCodec.parse(v.getValue("stop_ringing"))!!.payload, MotorolaCodec.parse(stop)!!.payload)
        assertEquals(1029, MotorolaCodec.parse(stop)!!.opcode)
        assertArrayEquals(v.getValue("set_dual_connection_on"), ultra().change(SettingChange.Toggle("motorola_dual_connection", true))!!.single())
        assertArrayEquals(v.getValue("set_dual_connection_off"), ultra().change(SettingChange.Toggle("motorola_dual_connection", false))!!.single())
        assertArrayEquals(v.getValue("set_le_audio_on"), ultra().change(SettingChange.Toggle("motorola_le_audio", true))!!.single())
        val named = ultra().also { it.feed(frame(3, "old\u0000".encodeToByteArray())) }
        assertArrayEquals(MotorolaCodec.parse(v.getValue("set_device_name_example"))!!.payload, MotorolaCodec.parse(named.change(SettingChange.Choice("motorola_device_name", "Moto Buds"))!!.single())!!.payload)
        assertArrayEquals(v.getValue("set_toggle_left_single_press_play_pause"), ultra().change(SettingChange.Choice("motorola_gesture_left_single_press", "play_pause"))!!.single())
        assertArrayEquals(v.getValue("set_toggle_right_double_press_next"), ultra().change(SettingChange.Choice("motorola_gesture_right_double_press", "next"))!!.single())
        val reset = ultra().change(SettingChange.Press("motorola_gesture_reset"))!!
        assertEquals(2, reset.size)
        assertArrayEquals(v.getValue("gesture_reset_nod_sentinel"), reset[0])
        assertEquals(MotorolaCodec.parse(reset[0])!!.payload.toList(), MotorolaCodec.parse(reset[1])!!.payload.toList())
        assertArrayEquals(v.getValue("set_demo_mode_start"), ultra().change(SettingChange.Press("motorola_gesture_tutorial"))!!.single())
        assertArrayEquals(v.getValue("set_eq_preset_balanced"), ultra().eqPresetFrames("Balanced")!!.single())
        assertArrayEquals(v.getValue("set_eq_user_config_5_band_flat"), ultra().eqCustomFramesDb(List(5) { 0.0 }, 0)!!.single())
        assertArrayEquals(v.getValue("set_eq_user_config_10_band_flat"), MotorolaSession(model("Moto Buds")).eqCustomFramesDb(List(10) { 0.0 }, 0)!!.single())
        // All generated frames pass the closed allowed list.
        val writes = listOf(
            ultra().change(SettingChange.Toggle("motorola_hi_res", true))!!,
            ultra().change(SettingChange.Toggle("motorola_low_latency", true))!!,
            ultra().change(SettingChange.Choice("motorola_spatial_audio", "on"))!!,
            ultra().change(SettingChange.Press("motorola_gesture_reset"))!!,
        ).flatten()
        assertTrue(writes.all(ultra()::allowed))
    }

    @Test
    fun conflictingSwitchesWriteTheOtherOffFirst() {
        val talk = MotorolaSession(model("moto buds 2 ultra"))
        talk.feed(frame(782, byteArrayOf(1)))
        val hi = talk.change(SettingChange.Toggle("motorola_hi_res", true))!!
        assertEquals(listOf(783 to listOf(0), 781 to listOf(1)), hi.map { MotorolaCodec.parse(it)!!.let { f -> f.opcode to f.payload.map { b -> b.toInt() and 0xFF } } })
        assertTrue(hi.all(talk::allowed))
        val low = talk.change(SettingChange.Toggle("motorola_low_latency", true))!!
        assertEquals(listOf(781 to listOf(0), 783 to listOf(1)), low.map { MotorolaCodec.parse(it)!!.let { f -> f.opcode to f.payload.map { b -> b.toInt() and 0xFF } } })
        assertTrue(low.all(talk::allowed))

        val dual = MotorolaSession(model("moto buds loop"))
        dual.feed(frame(1030, byteArrayOf(1, 1)))
        val case = dual.change(SettingChange.Toggle("motorola_case_recording", true))!!
        assertEquals(listOf(1031 to listOf(1, 0), 793 to listOf(1)), case.map { MotorolaCodec.parse(it)!!.let { f -> f.opcode to f.payload.map { b -> b.toInt() and 0xFF } } })
        assertTrue(case.all(dual::allowed))
        val dual2 = MotorolaSession(model("moto buds 2 ultra")).also { it.feed(frame(1030, byteArrayOf(1, 1))) }
        val le = dual2.change(SettingChange.Toggle("motorola_le_audio", true))!!
        assertEquals(listOf(1031 to listOf(1, 0), 1035 to listOf(1)), le.map { MotorolaCodec.parse(it)!!.let { f -> f.opcode to f.payload.map { b -> b.toInt() and 0xFF } } })
        assertTrue(le.all(dual2::allowed))
        val fromLe = MotorolaSession(model("moto buds 2 ultra"))
        fromLe.feed(frame(1034, byteArrayOf(1, 1)))
        fromLe.feed(frame(792, byteArrayOf(1)))
        val on = fromLe.change(SettingChange.Toggle("motorola_dual_connection", true))!!
        assertEquals(listOf(793 to listOf(0), 1035 to listOf(0), 1031 to listOf(1, 1)), on.map { MotorolaCodec.parse(it)!!.let { f -> f.opcode to f.payload.map { b -> b.toInt() and 0xFF } } })
        assertTrue(on.all(fromLe::allowed))
    }

    @Test
    fun conversationAwarenessCarriesTimeoutAndOtherVoiceDurations() {
        val talk = MotorolaSession(model("moto buds 2 ultra"))
        talk.feed(frame(2, configList(Triple(26, 1, 0))))
        talk.feed(frame(529, byteArrayOf(1, 6, 2)))
        val change = talk.change(SettingChange.Level("motorola_conversation_timeout", 9))!!
        val p = MotorolaCodec.parse(change.single())!!
        assertEquals(530, p.opcode)
        assertArrayEquals(byteArrayOf(1, 9, 2), p.payload)
        assertTrue(talk.allowed(change.single()))
        assertNull(talk.change(SettingChange.Level("motorola_conversation_timeout", 5)))
        // With no other-voice timeout known the write carries only state and own duration; with no own duration only state.
        val ownOnly = MotorolaSession(model("moto buds 2 ultra"))
        ownOnly.feed(frame(2, configList(Triple(26, 1, 0))))
        ownOnly.feed(frame(529, byteArrayOf(0, 9)))
        assertArrayEquals(byteArrayOf(1, 9), MotorolaCodec.parse(ownOnly.change(SettingChange.Toggle("motorola_conversation_awareness", true))!!.single())!!.payload)
        val stateOnly = MotorolaSession(model("moto buds 2 ultra"))
        stateOnly.feed(frame(2, configList(Triple(26, 1, 0))))
        stateOnly.feed(frame(529, byteArrayOf(0)))
        assertArrayEquals(byteArrayOf(1), MotorolaCodec.parse(stateOnly.change(SettingChange.Toggle("motorola_conversation_awareness", true))!!.single())!!.payload)
    }

    @Test
    fun gesturesRowsFollowEachModelsVariants() {
        val v = vectors()
        val config = notify(256, v.getValue("toggle_configs_read_payload_example"))
        val ultra = MotorolaSession(model("moto buds 2 ultra")).also { it.feed(config) }
        ultra.feed(notify(261, byteArrayOf(1, 2, 3)))
        ultra.feed(notify(261, byteArrayOf(0, 6, 17)))
        ultra.feed(notify(261, byteArrayOf(0, 4, 6)))
        val urows = settings(ultra)
        for (side in listOf("left", "right")) for (slot in listOf("single_press", "double_press", "triple_press", "long_press")) {
            assertTrue("motorola_gesture_${side}_$slot" in urows, "$side $slot")
        }
        assertEquals("play_pause", (urows["motorola_gesture_left_single_press"] as Setting.Choice).value)
        assertEquals("next", (urows["motorola_gesture_left_double_press"] as Setting.Choice).value)
        assertEquals("next", (urows["motorola_gesture_right_triple_press"] as Setting.Choice).value)
        val both = urows["motorola_gesture_both_long"] as Setting.Choice
        assertEquals("audio_share", both.value)
        assertTrue("live_translation" in both.options)
        assertTrue("motorola_gesture_tutorial" in urows)
        val up = urows["motorola_head_up_down"] as Setting.Choice
        assertEquals("decline_call", up.value)
        assertEquals(listOf("off", "accept_call", "decline_call"), up.options)
        assertTrue("motorola_head_side_to_side" in urows)
        assertTrue("motorola_gesture_reset" in urows)
        // A tap-variant model (Moto Buds) has Double / Triple / Press and hold, no single tap and no head gestures.
        val buds = MotorolaSession(model("Moto Buds")).also { it.feed(config) }
        buds.feed(notify(261, byteArrayOf(0, 3, 4)))
        val brows = settings(buds)
        assertTrue("motorola_gesture_left_double_tap" in brows)
        assertTrue("motorola_gesture_right_long_press" in brows)
        assertFalse("motorola_gesture_left_single_tap" in brows)
        assertFalse("motorola_head_up_down" in brows)
        assertFalse("motorola_gesture_reset" in brows)
        val rightLong = brows["motorola_gesture_right_long_press"] as Setting.Choice
        assertEquals(listOf("noise_anc_toggle", "noise_transparency_toggle", "noise_anc_transparency", "noise_all", "off"), rightLong.options)
        val leftLong = brows["motorola_gesture_left_long_press"] as Setting.Choice
        assertEquals("voice_assistant", leftLong.value)
        assertEquals(listOf("voice_assistant", "off"), leftLong.options)
        // Moto Buds supports None on double press.
        assertTrue("none" in (brows["motorola_gesture_left_double_tap"] as Setting.Choice).options)
        val loop = MotorolaSession(model("moto buds loop")).also { it.feed(config) }
        val loopRows = settings(loop)
        val loopLong = loopRows["motorola_gesture_right_long_press"] as Setting.Choice
        assertEquals(listOf("voice_assistant", "off"), loopLong.options) // OWS: assistant; Moto AI only where already set (issue #482)
        assertTrue("motorola_head_up_down" in loopRows)
        assertTrue("motorola_gesture_reset" in loopRows)
        // Both-long writes both units; head gestures use the primary earbud's unit.
        val ultra2 = MotorolaSession(model("moto buds 2 ultra")).also { it.feed(config) }
        val bothFrames = ultra2.change(SettingChange.Choice("motorola_gesture_both_long", "live_translation"))!!
        assertEquals(listOf(0 to 6 to 18, 1 to 6 to 18), bothFrames.map { MotorolaCodec.parse(it)!!.let { f -> (f.payload[0].toInt() and 0xFF) to (f.payload[1].toInt() and 0xFF) to (f.payload[2].toInt() and 0xFF) } })
        assertTrue(bothFrames.all(ultra2::allowed))
        val head = MotorolaSession(model("moto buds 2 ultra")).also { it.feed(config); it.feed(frame(6, byteArrayOf(1))) }
        val headFrame = head.change(SettingChange.Choice("motorola_head_up_down", "accept_call"))!!
        assertArrayEquals(byteArrayOf(1, 4, 5), MotorolaCodec.parse(headFrame.single())!!.payload)
        assertTrue(head.allowed(headFrame.single()))
        // The tutorial demo toggles opcode 260.
        val demo = ultra2.change(SettingChange.Press("motorola_gesture_tutorial"))!!
        assertArrayEquals(byteArrayOf(1), MotorolaCodec.parse(demo.single())!!.payload)
        assertNull(ultra2.change(SettingChange.Choice("motorola_gesture_left_single_press", "audio_share")))
    }

    @Test
    fun equalizerPresetsCustomCurveAndNews() {
        val v = vectors()
        val ultra = MotorolaSession(model("moto buds 2 ultra"))
        assertEquals(listOf(100, 300, 1000, 3000, 10000), ultra.eqBandsHz)
        assertEquals(10, ultra.eqRangeDb)
        assertEquals(listOf("Brilliant treble", "Bass boost", "Vocal boost", "Balanced"), ultra.eqPresetNames)
        assertTrue(ultra.eqRestoresOnConnect == false)
        assertNotNull(ultra.eqTuning)
        assertTrue(ultra.eqWritesBands)
        assertEquals(0.75, ultra.eqBaseBands.first().q)
        val ten = MotorolaSession(model("Moto Buds"))
        assertEquals(listOf(47, 234, 469, 844, 1313, 2250, 3750, 5813, 9000, 13875), ten.eqBandsHz)
        assertEquals(3, ten.eqRangeDb)
        // Reset writes preset 4 then the flat 5-band user curve.
        val reset = ultra.change(SettingChange.Press("motorola_eq_reset"))!!
        assertEquals(2, reset.size)
        val first = MotorolaCodec.parse(reset[0])!!
        val second = MotorolaCodec.parse(reset[1])!!
        assertEquals(771, first.opcode)
        assertArrayEquals(byteArrayOf(4), first.payload)
        assertEquals(774, second.opcode)
        val flat = v.getValue("set_eq_user_config_5_band_flat")
        assertArrayEquals(MotorolaCodec.parse(flat)!!.payload, second.payload)
        assertTrue(reset.all(ultra::allowed))
        assertEquals("Balanced", ultra.eqReport?.preset)
        // A custom curve reports its gains and tuning.
        val gains = listOf(1.0, -2.0, 0.0, 3.0, -10.0)
        val tune = ultra.eqBaseBands.mapIndexed { i, b -> io.github.omegadestroyer.pairfree.protocol.EqBandTune(b.hz, 0.75 + i * 0.1) }
        val custom = ultra.eqTunedFrames(gains, tune, 0)!!
        assertTrue(ultra.allowed(custom.single()))
        val report = ultra.eqReport!!
        assertNull(report.preset)
        assertEquals(listOf(1.0, -2.0, 0.0, 3.0, -10.0), report.gainsDb)
        assertEquals(tune, report.tune)
        // Gains outside the range clamp.
        val out = ultra.eqCustomFramesDb(listOf(50.0, -50.0, 0.0, 0.0, 0.0), 0)!!
        val payload = MotorolaCodec.parse(out.single())!!.payload
        assertEquals(10f, MotorolaCodec.f32le(payload, 13 + 4))
        assertEquals(-10f, MotorolaCodec.f32le(payload, 13 + 16 + 4))
        assertNull(ultra.eqCustomFrames(List(4) { 0 }))
        // Replies: the preset, the available sets (which asks for the user curve), and the user curve.
        val talk = MotorolaSession(model("moto buds 2 ultra")).also { it.start() }
        talk.feed(notify(776, byteArrayOf(2)))
        assertEquals("Bass boost", talk.eqReport?.preset)
        talk.feed(frame(769, byteArrayOf(2, 0, 4, 63)))
        val outbox = talk.takeOutbox()
        assertEquals(1, outbox.size)
        assertEquals(773, MotorolaCodec.parse(outbox.single())!!.opcode)
        assertTrue(talk.allowed(outbox.single()))
        val curve = userEqPayload(ultra.eqBandsHz, listOf(1f, 2f, 3f, 4f, 5f))
        talk.feed(frame(777, curve))
        talk.feed(notify(770, byteArrayOf(63)))
        val customReport = talk.eqReport!!
        assertNull(customReport.preset)
        assertEquals(listOf(1.0, 2.0, 3.0, 4.0, 5.0), customReport.gainsDb)
        assertEquals(ultra.eqBandsHz, customReport.tune!!.map { it.hz })
        assertEquals(0.75, customReport.tune!!.first().q, 1e-6)
        // Reading the curve directly also works and leaves a preset alone.
        val fromRead = MotorolaSession(model("Moto Buds"))
        fromRead.feed(notify(776, byteArrayOf(4)))
        fromRead.feed(frame(773, userEqPayload(ten.eqBandsHz, List(10) { 0f })))
        assertEquals("Balanced", fromRead.eqReport?.preset)
    }

    @Test
    fun fitTestParsesEachEarbud() {
        val talk = MotorolaSession(model("moto buds 2 ultra"))
        assertNotNull(talk.fitTest)
        assertNull(MotorolaSession(model("moto buds loop")).fitTest)
        val start = talk.startFitTest()!!
        assertTrue(talk.allowed(start.single()))
        talk.feed(notify(1025, byteArrayOf(1, 0)))
        assertEquals(FitResult(FitResult.Fit.GOOD, FitResult.Fit.NOT_FIT), talk.state.fit)
        assertTrue(talk.state.fitTest)
        // The feature list from the earbuds sets the fit test flag when the model is unknown.
        val unknown = MotorolaSession(null)
        unknown.feed(frame(1, featuresPayload(117 to listOf(0))))
        assertTrue(unknown.state.fitTest)
        assertNotNull(unknown.fitTest)
    }

    @Test
    fun allowedListIsClosed() {
        val talk = MotorolaSession(model("moto buds 2 ultra"))
        // Never-send and unknown opcodes, wrong type or result, bad CRC.
        assertFalse(talk.allowed(MotorolaCodec.encode(13, seq = 0)))
        assertFalse(talk.allowed(MotorolaCodec.encode(15, seq = 0)))
        assertFalse(talk.allowed(MotorolaCodec.encode(16, seq = 0)))
        assertFalse(talk.allowed(MotorolaCodec.encode(1280, byteArrayOf(1), seq = 0)))
        assertFalse(talk.allowed(MotorolaCodec.encode(1537, byteArrayOf(1), seq = 0)))
        assertFalse(talk.allowed(MotorolaCodec.encode(1792, seq = 0)))
        assertFalse(talk.allowed(MotorolaCodec.encode(2560, byteArrayOf(1), seq = 0)))
        assertFalse(talk.allowed(MotorolaCodec.encode(513, byteArrayOf(1, 1), seq = 0, type = 192)))
        assertFalse(talk.allowed(MotorolaCodec.encode(513, byteArrayOf(1, 1), seq = 0, result = 1)))
        val bad = MotorolaCodec.encode(513, byteArrayOf(1, 1))
        bad[20] = (bad[20].toInt() xor 1).toByte()
        assertFalse(talk.allowed(bad))
        // Invalid payloads for allowed opcodes.
        assertFalse(talk.allowed(MotorolaCodec.encode(513, byteArrayOf(2, 4))))
        assertFalse(talk.allowed(MotorolaCodec.encode(513, byteArrayOf(1))))
        assertFalse(talk.allowed(MotorolaCodec.encode(779, byteArrayOf(0, 1))))
        assertFalse(talk.allowed(MotorolaCodec.encode(515, byteArrayOf(2))))
        assertFalse(talk.allowed(MotorolaCodec.encode(771, byteArrayOf(5))))
        assertFalse(talk.allowed(MotorolaCodec.encode(11, byteArrayOf(1, 2, 3, 4))))
        assertFalse(talk.allowed(MotorolaCodec.encode(774, ByteArray(13))))
        assertFalse(talk.allowed(MotorolaCodec.encode(530, byteArrayOf(2))))
        assertFalse(talk.allowed(MotorolaCodec.encode(530, byteArrayOf(1, 2, 3, 4))))
        assertFalse(talk.allowed(MotorolaCodec.encode(258, byteArrayOf(2, 0, 1))))
        assertFalse(talk.allowed(MotorolaCodec.encode(258, byteArrayOf(0, 7, 1))))
        assertFalse(talk.allowed(MotorolaCodec.encode(258, byteArrayOf(253.toByte(), 4, 4))))
        assertFalse(talk.allowed(MotorolaCodec.encode(7, byteArrayOf(0))))
        assertFalse(talk.allowed(MotorolaCodec.encode(7, ByteArray(64) { 65.toByte() })))
        assertFalse(talk.allowed(MotorolaCodec.encode(1029, byteArrayOf(2, 0))))
        assertFalse(talk.allowed(MotorolaCodec.encode(1031, byteArrayOf(1))))
        // Every response with the right shape is accepted.
        assertTrue(talk.allowed(MotorolaCodec.encode(513, byteArrayOf(1, 3))))
        assertTrue(talk.allowed(MotorolaCodec.encode(11, byteArrayOf(0xFC.toByte(), 0xFF.toByte(), 5, 0))))
        assertTrue(talk.allowed(MotorolaCodec.encode(258, byteArrayOf(253.toByte(), 4, 253.toByte()))))
        assertTrue(talk.allowed(MotorolaCodec.encode(1024, byteArrayOf(1))))
    }

    @Test
    fun unknownModelStillGetsFeaturesAndReportOnlyState() {
        val talk = MotorolaSession(null)
        talk.feed(frame(0, byteArrayOf(1, 8)))
        talk.feed(frame(1, featuresPayload(0 to emptyList(), 104 to listOf(0), 110 to listOf(0))))
        talk.feed(frame(4, hardwarePayload("XT9999-1", byteArrayOf(49, 50, 51, 52), "1.0")))
        val reads = talk.takeOutbox().map { MotorolaCodec.parse(it)!!.opcode }
        assertTrue(782 in reads)
        assertTrue(787 !in reads)
        talk.feed(frame(512, byteArrayOf(1, 3)))
        talk.feed(frame(782, byteArrayOf(0)))
        val rows = settings(talk)
        assertEquals("anc", (rows["motorola_noise_mode"] as Setting.Choice).value)
        assertFalse((rows["motorola_low_latency"] as Setting.Toggle).on)
        // No gestures without a model's variant, so no empty group.
        assertTrue(talk.groups.none { it.key == "motorola_gestures" })
        assertTrue(talk.allowed(talk.change(SettingChange.Choice("motorola_noise_mode", "off"))!!.single()))
    }

    /** Issue #482: the reply's first byte says whether the earbuds can, the second whether it is on; and the Fusion's own differences. */
    @Test
    fun theFusionsSwitchesFollowItsOwnReplies() {
        val talk = MotorolaSession(model("moto buds 2 fusion"))
        talk.feed(frame(1030, byteArrayOf(1, 0)))
        assertFalse((settings(talk)["motorola_dual_connection"] as Setting.Toggle).on)
        assertTrue(talk.fitTest != null)
        assertEquals("Warm bass", talk.eqPresetNames.first())
    }
}
