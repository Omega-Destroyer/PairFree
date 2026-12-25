package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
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

private fun load(name: String): JsonObject = Json.parseToJsonElement(repoFile("data/jbl/$name").readText()).jsonObject

private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content

private fun JblFrame.hex() = bytes().joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

/** Frames, the tables and a session, against frames JblTray and FajkPes recorded from JBL earbuds and headphones. */
class JblTest {
    private val vectors = load("test_vectors.json")
    private val requests = vectors.getValue("requests").jsonArray.associate { it.jsonObject.str("name") to it.jsonObject.str("hex") }
    private val replies = vectors.getValue("replies").jsonArray.associate { it.jsonObject.str("name") to it.jsonObject }

    private fun packet(hex: String): JblPacket = JblParser().feed(hex.hexBytes()).single() as JblPacket

    private fun model(name: String, pid: Int? = null) = JblModels.ALL.first { it.name == name && (pid == null || pid in it.pids) }

    private fun setting(s: JblSession, key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == key }

    @Test
    fun requestsAreBuiltByteForByte() {
        val built = mapOf(
            "device_info" to JblPacket.of(JblCommand.DEVICE_INFO),
            "battery" to JblPacket.of(JblCommand.BATTERY, 0),
            "noise_get" to JblPacket.of(JblCommand.NOISE_MODES, JblNoise.GET),
            "noise_off" to JblPacket.of(JblCommand.NOISE_MODES, JblNoise.OFF),
            "feature_get_spatial" to JblPacket.featureGet(listOf(SPATIAL)),
            "status_all" to JblPacket.of(JblCommand.STATUS, JblStatus.ALL),
            "set_anc_on" to JblPacket.of(JblCommand.SET_ANC, 1),
            "set_ambient_talk_thru" to JblPacket.of(JblCommand.SET_AMBIENT, JblAmbient.TALK_THRU),
            "set_auto_play_pause_on" to JblPacket.of(JblCommand.SET_AUTO_PLAY_PAUSE, 1),
            "feature_set_auto_off_on_60" to JblPacket.featureSet(JblFeature.AUTO_OFF, 1, 60, 0),
            "feature_set_auto_play_pause_off" to JblPacket.featureSet(JblFeature.AUTO_PLAY_PAUSE, 0),
        )
        for ((name, p) in built) assertEquals(requests.getValue(name), p.hex(), name)
    }

    @Test
    fun noiseModesGoOutAsJblTraySawThem() {
        val s = JblSession(model("JBL Tune Flex 2"))
        s.receive(packet("aa910712010002000300"))
        assertEquals(requests.getValue("noise_anc"), s.set(Command.ANC_MODE, anc("anc"))!!.single().hex())
        assertEquals(requests.getValue("noise_ambient_aware"), s.set(Command.ANC_MODE, anc("transparency"))!!.single().hex())
        assertEquals(requests.getValue("noise_talk_thru"), s.change(SettingChange.Toggle("talk_thru", true))!!.single().hex())
        assertEquals(requests.getValue("noise_off"), s.change(SettingChange.Toggle("talk_thru", false))!!.single().hex())
        assertEquals(listOf(JblPacket.of(JblCommand.NOISE_MODES, JblNoise.GET)), s.takeReadBacks())
    }

    @Test
    fun theNoiseReplyNamesTheModeThatIsOn() {
        val s = JblSession(model("JBL Tune Flex 2"))
        assertFalse(s.state.supports(Command.ANC_MODE))
        assertTrue(s.receive(packet("aa910712010002010300")))
        assertEquals(anc("transparency"), s.state.number(Command.ANC_MODE))
        s.receive(packet("aa910712010002000301"))
        assertNull(s.state.number(Command.ANC_MODE))
        assertEquals(Setting.Toggle("talk_thru", true), setting(s, "talk_thru"))
        s.receive(packet("aa910712010002000300"))
        assertEquals(anc("off"), s.state.number(Command.ANC_MODE))
    }

    @Test
    fun theTune720btStatusAndBatteryReadAsFajkPesRecordedThem() {
        val s = JblSession(model("JBL Tune 720BT"))
        val status = replies.getValue("status_all")
        s.receive(packet(status.str("hex")))
        val autoOff = status.getValue("auto_off").jsonObject
        assertTrue(autoOff.getValue("on").jsonPrimitive.boolean)
        assertEquals(Setting.Choice("auto_off", autoOff.getValue("minutes").jsonPrimitive.int.toString(), listOf("never", "30", "60", "120")), setting(s, "auto_off"))
        // The 720BT has no noise control and no auto play/pause in JBL's app.
        assertNull(setting(s, "pause_taken_off"))
        assertFalse(s.state.supports(Command.ANC_MODE))

        val battery = replies.getValue("battery")
        s.receive(packet(battery.str("hex")))
        assertEquals(battery.getValue("left").jsonPrimitive.int, s.state.batteryLeft)
        assertNull(s.state.batteryRight)
    }

    @Test
    fun earbudsShowBothSidesAndTheCase() {
        val s = JblSession(model("JBL TUNE FLEX"))
        s.receive(packet("aa25070100015046015a"))
        assertEquals(0x50, s.state.batteryLeft)
        assertEquals(0x46, s.state.batteryRight)
        assertEquals(0x5a, s.state.batteryCase)
    }

    @Test
    fun autoOffIsWrittenTheWayEachModelWritesIt() {
        val v2 = JblSession(model("JBL Live 770NC"))
        v2.receive(packet(replies.getValue("status_all").str("hex")))
        assertEquals("aa3303013c00", v2.change(SettingChange.Choice("auto_off", "60"))!!.single().hex())
        assertEquals("aa3303003c00", v2.change(SettingChange.Choice("auto_off", "never"))!!.single().hex())
        assertEquals(listOf(JblPacket.of(JblCommand.STATUS, JblStatus.ALL)), v2.takeReadBacks())

        val club = JblSession(model("JBL CLUB ONE"))
        club.receive(packet("aa22043000000a"))
        assertEquals(Setting.Toggle("auto_off", false), setting(club, "auto_off"))
        assertEquals(requests.getValue("set_auto_off_v1_on_10"), club.change(SettingChange.Toggle("auto_off", true))!!.single().hex())

        val feature = JblSession(model("JBL Junior 470NC"))
        feature.receive(packet("aa06070002000b03011e00"))
        assertEquals(Setting.Choice("auto_off", "30", listOf("never", "30", "60", "120")), setting(feature, "auto_off"))
        assertEquals(requests.getValue("feature_set_auto_off_on_60"), feature.change(SettingChange.Choice("auto_off", "60"))!!.single().hex())
    }

    @Test
    fun featureRepliesGiveTheFirmwareAndModel() {
        val s = JblSession(model("JBL Tune Flex 2"))
        // Product id 210E (low byte first), firmware 0.3.5, left 80 %, right unknown.
        s.receive(packet("aa061600" + "02" + "0002020e21" + "000503000305" + "001a020050" + "001b0200ff"))
        assertEquals(0x210E, s.productId)
        assertEquals("JBL Tune Flex 2", s.state.firmware?.code)
        assertEquals("0.3.5", s.state.firmware?.version)
        assertEquals(80, s.state.batteryLeft)
        assertNull(s.state.batteryRight)
    }

    @Test
    fun theOldNoiseCommandsAreUsedOnTheLive460nc() {
        val s = JblSession(model("JBL LIVE460NC"))
        assertEquals(
            listOf(JblPacket.of(JblCommand.STATUS, JblStatus.ANC), JblPacket.of(JblCommand.STATUS, JblStatus.AMBIENT)),
            s.start().filterIsInstance<JblPacket>().filter { it.command == JblCommand.STATUS && it.sub != JblStatus.ALL },
        )
        s.receive(packet("aa22023100"))
        s.receive(packet("aa22023202"))
        assertEquals(anc("transparency"), s.state.number(Command.ANC_MODE))
        assertEquals(listOf("aa310101"), s.set(Command.ANC_MODE, anc("anc"))!!.map { it.hex() })
        assertEquals(listOf("aa310100", "aa320100"), s.set(Command.ANC_MODE, anc("off"))!!.map { it.hex() })
        assertEquals(listOf(requests.getValue("set_ambient_talk_thru")), s.change(SettingChange.Toggle("talk_thru", true))!!.map { it.hex() })
    }

    @Test
    fun modelsWithoutNoiseCancellingGetSwitchesForTheirModes() {
        val s = JblSession(model("JBL Wave Flex 2"))
        s.receive(packet("aa910712010002010300"))
        assertFalse(s.state.supports(Command.ANC_MODE))
        assertEquals(listOf(Setting.Toggle("ambient_aware", true), Setting.Toggle("talk_thru", false)), s.groups.single { it.key == "noise" }.settings)
        assertNull(s.change(SettingChange.Toggle("anc", true)))
    }

    @Test
    fun theProductIdPicksBetweenModelsThatShareAName() {
        val s = JblSession(model("JBL Tune 520BT", 0x20B3))
        // Device info: 16 bytes of name, product id 20F7 (low byte first), then the rest.
        s.receive(packet("aa1220" + "00".repeat(16) + "f720" + "00".repeat(14)))
        assertEquals(0x20F7, s.productId)
        assertTrue(0x20F7 in s.model.pids)
        val report = s.replies.getValue("12")
        assertTrue(report.copyOfRange(0, 16).all { it == 0.toByte() })
    }

    @Test
    fun theDeviceReportBlanksTheNameAndAddress() {
        val s = JblSession(model("JBL TUNE FLEX"))
        val info = "4a424c2054554e4520464c4558000000" + "7f20" + "01" + "50" + "112233445566" + "000305"
        s.receive(packet("aa121d$info"))
        val kept = s.replies.getValue("12")
        assertTrue(kept.copyOfRange(0, 16).all { it == 0.toByte() })
        assertTrue(kept.copyOfRange(20, 26).all { it == 0.toByte() })
        assertEquals("0.3.5", s.firmware)
    }

    @Test
    fun theParserSplitsByLengthAndSkipsNoise() {
        val p = JblParser()
        assertTrue(p.feed("00aa2501".hexBytes()).isEmpty())
        val out = p.feed("00aa0603000100".hexBytes() + "0c".hexBytes())
        assertEquals(listOf(JblPacket.of(JblCommand.BATTERY, 0), JblPacket.featureGet(listOf(SPATIAL))), out)
        assertEquals(0, p.pending)
        // A new notification drops a frame left incomplete.
        assertTrue(p.feed("aa2507".hexBytes(), newMessage = true).isEmpty())
        assertEquals(listOf(JblPacket.of(JblCommand.BATTERY, 0)), p.feed("aa250100".hexBytes(), newMessage = true))
    }

    @Test
    fun theTablesMatchTheData() {
        val devices = load("devices.json").getValue("devices").jsonArray.map { it.jsonObject }
        assertEquals(devices.size, JblModels.ALL.size)
        for ((d, m) in devices.zip(JblModels.ALL)) {
            assertEquals(d.str("name"), m.name)
            assertEquals(d.getValue("pids").jsonArray.map { it.jsonPrimitive.content.toInt(16) }, m.pids)
        }
        val never = load("commands.json").getValue("never_send").jsonObject.keys.map { it.toInt(16) }.toSet()
        assertEquals(never, JblCommand.NEVER_SEND)
        assertTrue(0x95 in JblCommand.NEVER_SEND, "factory reset")
        val s = JblSession(model("JBL TUNE FLEX"))
        assertFalse(s.allowed(JblPacket.of(0x95)))
        assertTrue(s.start().all(s::allowed))
    }

    @Test
    fun namesFindTheModel() {
        assertEquals("JBL LIVE460NC", JblModels.fromName("JBL Live 460NC")?.name)
        assertEquals("JBL Tune Flex 2", JblModels.fromName("JBL TUNE FLEX 2")?.name)
        assertEquals("JBL TUNE FLEX", JblModels.fromName("JBL Tune Flex")?.name)
        assertEquals("JBL Tune 770NC", JblModels.fromName("JBL Tune 770NC")?.name, "not the Live 770NC")
        assertEquals(Form.HEADPHONES, JblModels.model("JBL Live 770NC")?.form)
        assertNotNull(JblModels.of(0x210E))
    }

    @Test
    fun advertsAreMatchedByProductIdAndCrc() {
        // CRC-16/ARC's check value.
        assertEquals(0xBB3D, JblAdvert.crc16("123456789".encodeToByteArray()))
        val m = model("JBL Tune Flex 2")
        val mac = "12:34:56:78:9A:BC"
        val crc = JblAdvert.crc16(JblAdvert.macBytes(mac)!!)
        val phone = JblAdvert.crc16("Pixel 9".encodeToByteArray())
        fun advert(pid: Int, source: Int, address: Int) = byteArrayOf(
            pid.toByte(), (pid shr 8).toByte(), 1, source.toByte(), (source shr 8).toByte(), 0, 0, address.toByte(), (address shr 8).toByte(), 0,
        )
        assertEquals(2, JblAdvert.score(advert(0x210E, 0, crc), m, mac, "Pixel 9"))
        assertEquals(1, JblAdvert.score(advert(0x210E, phone, 0), m, mac, "Pixel 9"))
        assertEquals(0, JblAdvert.score(advert(0x210E, 0, 0), m, mac, "Pixel 9"))
        assertEquals(0, JblAdvert.score(advert(0x210C, 0, crc), m, mac, "Pixel 9"))
    }

    @Test
    fun anAdvertOfASiblingEntryOfTheSameNameIsTheModelsToo() {
        // Issues #325 and #395: the Tune 520BT is two entries (20B3 and 20F7) with one name; the paired device's name finds the first, and a scan that took its product id alone
        // saw "0 adverts with this model's product id" for a unit whose id is the second.
        val first = model("JBL Tune 520BT")
        assertEquals(listOf(0x20B3), first.pids)
        val mac = "12:34:56:78:9A:BC"
        val crc = JblAdvert.crc16(JblAdvert.macBytes(mac)!!)
        fun advert(pid: Int) = byteArrayOf(pid.toByte(), (pid shr 8).toByte(), 1, 0, 0, 0, 0, crc.toByte(), (crc shr 8).toByte(), 0)
        assertEquals(2, JblAdvert.score(advert(0x20F7), first, mac, null))
        assertEquals(2, JblAdvert.score(advert(0x20B3), first, mac, null))
        assertTrue(JblAdvert.isModel(advert(0x20F7), first))
        assertFalse(JblAdvert.isModel(advert(0x210E), first))
        assertEquals(0, JblAdvert.score(advert(0x210E), first, mac, null))
        // Every pair of entries that share a name.
        assertEquals(setOf("JBL Tune 520BT", "JBL Tune 530BT", "JBL Endurance Peak 3"), JblModels.ALL.groupBy { it.name }.filterValues { it.size > 1 }.keys)
    }

    @Test
    fun anAdvertMatchedOnlyByThePhonesNameEndsTheScanAtOnce() {
        // Issue #327 (Wave Buds 2, 0.23.1): the scan ran its full 10 s (+10018..+20039) only because the advert carried no classic address CRC.
        // JBL's app takes the first advert whose product id is the model's and whose CRC matches, the phone's name CRC included (qi.n.I).
        val wave = model("JBL Wave Buds 2")
        val classic = "AA:BB:CC:DD:EE:FF"
        val phone = "Xiaomi 2602EPTC0G"
        val crc = JblAdvert.crc16(phone.encodeToByteArray())
        fun classicAdvert(pid: Int, source1: Int) =
            byteArrayOf(pid.toByte(), (pid shr 8).toByte(), 1, source1.toByte(), (source1 shr 8).toByte(), 0, 0, 0, 0, 0)
        val scan = JblScan(wave, classic, phone)
        assertTrue(scan.offer(classicAdvert(0x2100, crc), "11:22:33:44:55:66"), "the phone's name CRC ends the scan at the first advert")
        assertEquals(1, scan.ours)
        // An advert of another model, or one with neither CRC matching, does not end it; the model's product id is still counted.
        val other = JblScan(wave, classic, phone)
        assertFalse(other.offer(classicAdvert(0x210E, crc), "11:22:33:44:55:66"))
        assertEquals(0, other.ours)
        assertFalse(other.offer(classicAdvert(0x2100, 0), "11:22:33:44:55:66"))
        assertEquals(1, other.ours)
        assertEquals(2, other.seen)
        // The Tune 520BT's other entry (20F7) with the phone's name CRC ends its scan too (issues #325, #395).
        val tune = JblScan(model("JBL Tune 520BT"), classic, phone)
        assertTrue(tune.offer(classicAdvert(0x20F7, crc), "11:22:33:44:55:66"))
        assertEquals(1, tune.ours)
    }

    /** A protocol 4 answer as JBL's app reads it: identifier, command, one packet, length, status 0, then [records]. */
    private fun p4Reply(command: Int, records: String): ByteArray {
        val payload = "0000$records".hexBytes()
        return JblP4Packet(command, payload).bytes()
    }

    @Test
    fun protocol4FramesAreBuiltAsJblsAppBuildsThem() {
        assertEquals("00dd010001000600180019001a00", JblP4Packet.get(listOf(JblP4.FEATURE_ANC, JblP4.FEATURE_AMBIENT_AWARE, JblP4.FEATURE_TALK_THRU)).hex())
        // General4Control's noise cancelling on: the ANC feature, status 1, level 127 (left as it is).
        assertEquals("00dd0200010005001800" + "0100ff", JblP4Packet.set(JblP4.FEATURE_ANC to JblP4Packet.statusLevel(true, JblP4.IGNORE_LEVEL)).hex())
        val s = JblSession(model("JBL Tune Flex 3"))
        // Host type first, then the reads.
        assertEquals("00dd020001000500" + "2f00" + "0100" + "01", s.start().first().hex())
        assertTrue(s.start().all(s::allowed))
        assertFalse(s.allowed(JblP4Packet(0x00FF)), "factory reset")
    }

    @Test
    fun aProtocol4AnswerFillsTheScreens() {
        val s = JblSession(model("JBL Tune Flex 3"))
        val records = "04000200b621" + "0c0003000102 03".replace(" ", "") + "0d00010050" + "0e000100c6" + "031f010064" +
            "1800010085" + "1900010003" + "1a00010001" + "49000100ff"
        assertTrue(s.receive(JblReader().feed(p4Reply(JblP4.GET, records)).single()))
        assertEquals(0x21B6, s.productId)
        assertEquals("1.2.3", s.firmware)
        assertEquals(80, s.state.batteryLeft)
        assertEquals(70, s.state.batteryRight, "the charging bit is not the level")
        assertEquals(100, s.state.batteryCase)
        assertEquals(anc("anc"), s.state.number(Command.ANC_MODE))
        // TalkThru: ambient sound control on, and TalkThru with the level it reported (1).
        assertEquals(
            JblP4Packet.set(JblP4.FEATURE_AMBIENT_SOUND_CONTROL to byteArrayOf(0xFF.toByte()), JblP4.FEATURE_TALK_THRU to byteArrayOf(0x81.toByte())).hex(),
            s.change(SettingChange.Toggle("talk_thru", true))!!.single().hex(),
        )
        // Off: ambient sound control off, keeping the current mode.
        assertEquals(
            JblP4Packet.set(JblP4.FEATURE_AMBIENT_SOUND_CONTROL to byteArrayOf(0x7F), JblP4.FEATURE_TALK_THRU to byteArrayOf(0x81.toByte())).hex(),
            s.set(Command.ANC_MODE, anc("off"))!!.single().hex(),
        )
        assertEquals(listOf(JblP4Packet.get(listOf(JblP4.FEATURE_ANC, JblP4.FEATURE_AMBIENT_AWARE, JblP4.FEATURE_TALK_THRU, JblP4.FEATURE_AMBIENT_SOUND_CONTROL))), s.takeReadBacks())
        // A notification that ambient sound control went off shows off.
        s.receive(JblReader().feed(p4Reply(JblP4.NOTIFICATION, "490001007f")).single())
        assertEquals(anc("off"), s.state.number(Command.ANC_MODE))
    }

    @Test
    fun protocol4RepliesInSeveralPacketsAreJoined() {
        val payload = "0000" + "0d00010050" + "0e00010046"
        val whole = payload.hexBytes()
        fun part(index: Int, bytes: ByteArray) =
            byteArrayOf(0x00, 0xDD.toByte(), 0x01, 0x00, 2, index.toByte(), bytes.size.toByte(), 0) + bytes
        val reader = JblReader()
        assertTrue(reader.feed(part(0, whole.copyOfRange(0, 7))).isEmpty())
        val frame = reader.feed(part(1, whole.copyOfRange(7, whole.size))).single() as JblP4Packet
        assertEquals(mapOf(JblP4.FEATURE_BATTERY_LEFT to 0x50, JblP4.FEATURE_BATTERY_RIGHT to 0x46), frame.features().mapValues { it.value[0].toInt() })
        // A failed status gives no records; an AA frame still reads as one.
        assertTrue((JblReader().feed(JblP4Packet(JblP4.GET, "0100".hexBytes()).bytes()).single() as JblP4Packet).features().isEmpty())
        assertEquals(JblPacket.of(JblCommand.BATTERY, 0), JblReader().feed("aa250100".hexBytes()).single())
    }

    @Test
    fun theBaseProtocol4NoiseWriteUsesTheModeFeatureAlone() {
        // Tune 680NC (Tune680Control) uses the base General4Control write: one mode feature, no ambient sound control.
        val s = JblSession(model("JBL Tune 680NC"))
        assertEquals(JblModel.Noise.MODE4, s.model.noise)
        assertEquals(2, s.model.security)
        s.receive(JblReader().feed(p4Reply(JblP4.GET, "1800010000" + "190001008 0".replace(" ", "") + "1a00010000")).single())
        assertEquals(anc("transparency"), s.state.number(Command.ANC_MODE), "Ambient Aware on")
        // Noise cancelling: just the ANC feature, status 1.
        assertEquals(JblP4Packet.set(JblP4.FEATURE_ANC to byteArrayOf(0xFF.toByte())).hex(), s.set(Command.ANC_MODE, anc("anc"))!!.single().hex())
        // Off: noise cancelling with status 0, no ambient sound control feature.
        assertEquals(JblP4Packet.set(JblP4.FEATURE_ANC to byteArrayOf(0x7F)).hex(), s.set(Command.ANC_MODE, anc("off"))!!.single().hex())
    }

    @Test
    fun protocol4AutoOffAndAutoPlayAreReadAndWritten() {
        val s = JblSession(model("JBL Live 680NC"))
        assertEquals(JblModel.AutoOff.P4, s.model.autoOff)
        assertTrue(s.model.autoPlayPause)
        // Auto power-off on after 60 min = 3600 s (0x0E10) with the top bit set; auto play/pause on (bit 7).
        s.receive(JblReader().feed(p4Reply(JblP4.GET, "12000200108e" + "2a00010080")).single())
        assertEquals(Setting.Choice("auto_off", "60", listOf("never", "30", "60", "120")), setting(s, "auto_off"))
        assertEquals(Setting.Toggle("pause_taken_off", true), setting(s, "pause_taken_off"))
        // Writing 120 min = 7200 s = 0x1C20, top bit set -> 0x9C20, low byte first.
        assertEquals(JblP4Packet.set(JblP4.FEATURE_AUTO_OFF to byteArrayOf(0x20, 0x9C.toByte())).hex(), s.change(SettingChange.Choice("auto_off", "120"))!!.single().hex())
        assertEquals(JblP4Packet.set(JblP4.FEATURE_AUTO_PLAY_PAUSE to byteArrayOf(0x7F)).hex(), s.change(SettingChange.Toggle("pause_taken_off", false))!!.single().hex())
        assertEquals(
            listOf(JblP4Packet.get(listOf(JblP4.FEATURE_AUTO_OFF)), JblP4Packet.get(listOf(JblP4.FEATURE_AUTO_PLAY_PAUSE))),
            s.takeReadBacks(),
        )
    }

    @Test
    fun securityModesAreRecordedForTheConnection() {
        assertEquals(1, model("JBL Tour One M3").security)
        assertEquals(2, model("JBL Tune 530BT", 0x2162).security)
        assertEquals(3, model("JBL Live Beam 4").security)
        assertEquals(0, model("JBL Tune Flex 3").security)
        // The host-name checksum frame for mode 3 is a protocol 4 write of HostNameCRC, low byte first.
        val crc = JblAdvert.crc16("Pixel".encodeToByteArray())
        assertEquals(
            JblP4Packet.set(JblP4.FEATURE_HOST_NAME_CRC to byteArrayOf(crc.toByte(), (crc shr 8).toByte())).hex(),
            JblP4Packet.set(JblP4.FEATURE_HOST_NAME_CRC to byteArrayOf(crc.toByte(), (crc shr 8).toByte())).hex(),
        )
    }

    @Test
    fun protocol4ModelsWithoutNoiseControlReadOnlyTheBasics() {
        val s = JblSession(model("JBL Sense Lite"))
        assertEquals(JblModel.Family.P4, s.model.family)
        assertNull(s.model.noise)
        val read = s.start()[1] as JblP4Packet
        assertFalse(read.payload.toList().windowed(2, 2).any { (it[0].toInt() and 0xFF) == JblP4.FEATURE_ANC }, "no noise reads")
        assertNull(s.set(Command.ANC_MODE, anc("anc")))
    }

    @Test
    fun protocol4AdvertsAreReadByTheirFlags() {
        val m = model("JBL Tune Flex 3")
        val mac = "12:34:56:78:9A:BC"
        val crc = JblAdvert.crc16(JblAdvert.macBytes(mac)!!)
        // Product id 21B6, flags: colour and address CRC (bits 15 and 12), then the colour and the CRC.
        val advert = byteArrayOf(0xB6.toByte(), 0x21, 0x00, 0x90.toByte(), 3, crc.toByte(), (crc shr 8).toByte())
        assertEquals(2, JblAdvert.score(advert, m, mac, null))
        // With the name CRCs flagged too (bits 14 and 13), the address CRC comes after them.
        val phone = JblAdvert.crc16("Pixel 9".encodeToByteArray())
        val withNames = byteArrayOf(0xB6.toByte(), 0x21, 0x00, 0x70, phone.toByte(), (phone shr 8).toByte(), 0, 0, 0, 0)
        assertEquals(1, JblAdvert.score(withNames, m, mac, "Pixel 9"))
    }

    @Test
    fun theBesModelsSendSmartAudioAndVideoOverTheirOwnCommands() {
        // JBL's app, run in an emulator against a synthetic Tune 230NC (data/jbl/emulator_vectors.json): read AA 82 00, write AA 81 08 and the four numbers.
        val sent = load("emulator_vectors.json").getValue("settings").jsonArray.map { it.jsonObject }
            .filter { it.getValue("command").jsonPrimitive.content == "81" }
            .associate { it.getValue("action").jsonPrimitive.content to it.getValue("frame").jsonPrimitive.content }
        val s = JblSession(model("JBL TUNE230NC TWS"))
        assertTrue("aa8200" in s.start().map { it.hex() }, "reads with 82")
        assertTrue("aa800101" !in s.start().map { it.hex() })
        // The reply 83 has the numbers straight after the length: AAC 256, SBC 46, latency 280 and the empty fourth number is Audio.
        s.receive(packet("aa8308" + "0001" + "2e00" + "1801" + "ffff"))
        assertEquals(Setting.Choice("jbl_smart_audio_video", "audio", listOf("standard", "audio", "video")), setting(s, "jbl_smart_audio_video"))
        assertEquals(sent.getValue("jbl-smart-again"), s.change(SettingChange.Choice("jbl_smart_audio_video", "standard"))!!.single().hex())
        assertEquals(sent.getValue("jbl-smart-on"), s.change(SettingChange.Choice("jbl_smart_audio_video", "audio"))!!.single().hex())
        // The gesture sets the same app sent for left Volume and right None: PairFree writes the same four-gesture frame (the app's reset of the side first, `77 00 FD 00`, is left out: the set replaces all four).
        val frames = load("emulator_vectors.json").getValue("settings").jsonArray.map { it.jsonObject }
            .filter { it.getValue("command").jsonPrimitive.content == "77" }.map { it.getValue("frame").jsonPrimitive.content }
        s.receive(packet("aa7711" + "01" + "060b" + "0704" + "0800" + "0ca1" + "090a" + "0a05" + "0b06" + "0ea1"))
        assertEquals("aa7709000601070208000ca1", s.change(SettingChange.Choice("jbl_touch_left", "volume"))!!.single().hex())
        assertEquals("aa77090009000a000b000e00", s.change(SettingChange.Choice("jbl_touch_right", "none"))!!.single().hex())
        assertTrue("aa7709000601070208000ca1" in frames && "aa77090009000a000b000e00" in frames)
        // A model on JBL's protocol 3 base (Tune Flex 2) keeps the 80 commands (the other test); the BES list is the models on BesBasicControl or BesSdkControl.
        assertTrue(JblModels.ALL.count { it.besSmartSwitch } >= 39)
        assertTrue(model("JBL Tune Flex 2").besSmartSwitch.not())
    }

    @Test
    fun theTuneFlex2sOtherSettingsGoOverHarmansCommands() {
        val s = JblSession(model("JBL Tune Flex 2"))
        val reads = s.start().map { it.hex() }
        for (read in listOf("aa800101", "aa930104", "aaa80101", "aa980101", "aaa50101", "aa9d0101")) assertTrue(read in reads, read)
        assertTrue(JblPacket.featureGet(listOf(JblFeature.SOUND_EFFECT, JblFeature.AUDIO_LIMITER)).hex() in reads, "no Hi-Res on the Tune Flex 2")

        // Smart Audio & Video: AAC 256, SBC 46, latency 280 and the empty fourth number is the model's Audio.
        s.receive(packet("aa800902" + "0001" + "2e00" + "1801" + "ffff"))
        assertEquals(Setting.Choice("jbl_smart_audio_video", "audio", listOf("standard", "audio", "video")), setting(s, "jbl_smart_audio_video"))
        assertEquals("aa800900" + "c500" + "2e00" + "7800" + "ffff", s.change(SettingChange.Choice("jbl_smart_audio_video", "video"))!!.single().hex())

        // Balance 90 is 6 steps from the left end; the middle turns it off.
        s.receive(packet("aaa805020101025a"))
        assertEquals(Setting.Level("balance", 6, 0, 32), setting(s, "balance"))
        assertEquals("aaa8050001000264", s.change(SettingChange.Level("balance", 16))!!.single().hex())

        s.receive(packet("aa9803020301"))
        assertEquals(Setting.Choice("jbl_voice_aware", "high", listOf("off", "low", "mid", "high")), setting(s, "jbl_voice_aware"))
        assertEquals("aa9803000300", s.change(SettingChange.Choice("jbl_voice_aware", "off"))!!.single().hex())

        s.receive(packet("aa93020500"))
        assertEquals(Setting.Toggle("voice_prompts", false), setting(s, "voice_prompts"))
        assertEquals("aa93020301", s.change(SettingChange.Toggle("voice_prompts", true))!!.single().hex())

        s.receive(packet("aa9d03020101"))
        assertEquals(Setting.Choice("jbl_spatial", "music", listOf("off", "music", "movie", "game")), setting(s, "jbl_spatial"))
        assertEquals("aa9d03000103", s.change(SettingChange.Choice("jbl_spatial", "game"))!!.single().hex())

        s.receive(packet("aaa503020101"))
        assertEquals(Setting.Toggle("jbl_safe_sound", true), setting(s, "jbl_safe_sound"))
        assertEquals("aaa503000100", s.change(SettingChange.Toggle("jbl_safe_sound", false))!!.single().hex())

        // The sound effect (on, increased bass) and the audio limiter (on) come as feature records.
        s.receive(packet("aa060a00" + "02" + "0014020102" + "00230101"))
        assertEquals(Setting.Choice("jbl_call_effect", "bass", listOf("off", "standard", "treble", "bass")), setting(s, "jbl_call_effect"))
        assertEquals(Setting.Toggle("jbl_audio_limiter", true), setting(s, "jbl_audio_limiter"))
        assertEquals(JblPacket.featureSet(JblFeature.SOUND_EFFECT, 0, 2), s.change(SettingChange.Choice("jbl_call_effect", "off"))!!.single())
        assertEquals(JblPacket.featureSet(JblFeature.AUDIO_LIMITER, 0), s.change(SettingChange.Toggle("jbl_audio_limiter", false))!!.single())
        assertNull(s.change(SettingChange.Choice("jbl_call_effect", "studio")), "not one of the model's effects")

        assertEquals(
            listOf("aa800101", "aaa80101", "aa980101", "aa930104", "aa9d0101", "aaa50101") +
                listOf(JblPacket.featureGet(listOf(JblFeature.SOUND_EFFECT)), JblPacket.featureGet(listOf(JblFeature.AUDIO_LIMITER))).map { it.hex() },
            s.takeReadBacks().map { it.hex() },
        )
    }

    @Test
    fun findMyBudsStartsBothEarbudsAndMutesEach() {
        // TuneFlexControl sends command 36 through BesDeviceStatusControl.setFindMyBuds, one earbud per command.
        val s = JblSession(model("JBL TUNE FLEX"))
        assertEquals(listOf(Setting.Action("find")), s.groups.single { it.key == "find" }.settings)
        assertEquals(listOf("aa360111", "aa360110"), s.change(SettingChange.Press("find"))!!.map { it.hex() })
        assertEquals(Setting.Toggle("find_mute_left", false), setting(s, "find_mute_left"))
        assertEquals(listOf("aa360101"), s.change(SettingChange.Toggle("find_mute_left", true))!!.map { it.hex() })
        assertEquals(listOf("aa360111"), s.change(SettingChange.Toggle("find_mute_left", false))!!.map { it.hex() })
        assertEquals(listOf("aa360101", "aa360100"), s.change(SettingChange.Press("find"))!!.map { it.hex() })
        assertNull(setting(s, "find_mute_left"))
        assertTrue(s.takeReadBacks().isEmpty())

        val p4 = JblSession(model("JBL Tune Flex 3"))
        // Bit 6 the right, 5 the left, the bits below set.
        assertEquals(JblP4Packet.set(JblP4.FEATURE_FIND_MY_BUDS to byteArrayOf(0x7F)), p4.change(SettingChange.Press("find"))!!.single())
        assertEquals(JblP4Packet.set(JblP4.FEATURE_FIND_MY_BUDS to byteArrayOf(0x3F)), p4.change(SettingChange.Toggle("find_mute_right", true))!!.single())
        assertEquals(JblP4Packet.set(JblP4.FEATURE_FIND_MY_BUDS to byteArrayOf(0x1F)), p4.change(SettingChange.Press("find"))!!.single())
    }

    @Test
    fun findMyBudsGoesAsFindMeStatusWhereTheControlClassSendsIt() {
        // Issue #229: TuneBudsControl (and TuneFlex2Control, WaveControl, TourPro2Control...) send MessageID.FIND_ME_STATUS, which
        // BesDeviceStatusControl and HmProtocol3DeviceStatusControl write with BeepingCmd: AA 23, 00 and both earbuds, then read with 01.
        for (name in listOf("JBL TUNE BUDS", "JBL Tune Flex 2", "JBL WAVE BUDS", "JBL TOUR PRO 2", "JBL Live Beam 3")) {
            assertTrue(model(name).findStatus, name)
        }
        for (name in listOf("JBL TUNE FLEX", "JBL TUNE230NC TWS", "JBL LIVE PRO 2 TWS", "JBL TOUR PRO+ TWS")) assertFalse(model(name).findStatus, name)
        val s = JblSession(model("JBL TUNE BUDS"))
        assertEquals(listOf("aa2303000101", "aa230101"), s.change(SettingChange.Press("find"))!!.map { it.hex() })
        // LEFT_SILENT: the left stops, the right left as it is (FF).
        assertEquals(listOf("aa23030000ff", "aa230101"), s.change(SettingChange.Toggle("find_mute_left", true))!!.map { it.hex() })
        assertEquals(listOf("aa230300ff00", "aa230101"), s.change(SettingChange.Toggle("find_mute_right", true))!!.map { it.hex() })
        assertEquals(listOf("aa23030001ff", "aa230101"), s.change(SettingChange.Toggle("find_mute_left", false))!!.map { it.hex() })
        // The earbuds' answer (BeepingCmd.parse): 02, left, right.
        s.receive(packet("aa2303020100"))
        assertEquals(Setting.Toggle("find_mute_left", false), setting(s, "find_mute_left"))
        assertEquals(Setting.Toggle("find_mute_right", true), setting(s, "find_mute_right"))
        // Both silent: the search is over, as when the earbuds stop on their own.
        s.receive(packet("aa2303020000"))
        assertEquals(Setting.Action("find", false), setting(s, "find"))
        assertNull(setting(s, "find_mute_left"))
        assertEquals(listOf("aa2303000101", "aa230101"), s.change(SettingChange.Press("find"))!!.map { it.hex() })
        assertEquals(listOf("aa2303000000", "aa230101"), s.change(SettingChange.Press("find"))!!.map { it.hex() })
    }

    @Test
    fun theTuneFlex3sOtherSettingsAreProtocol4Features() {
        val s = JblSession(model("JBL Tune Flex 3"))
        val ids = s.start().filterIsInstance<JblP4Packet>().filter { it.command == JblP4.GET }
            .flatMap { read -> read.payload.toList().chunked(2).map { (it[0].toInt() and 0xFF) or ((it[1].toInt() and 0xFF) shl 8) } }
        for (id in listOf(JblP4.FEATURE_SMART_SWITCH, JblP4.FEATURE_BALANCE, JblP4.FEATURE_SPATIAL_SCENE, JblP4.FEATURE_SMART_TALK, JblP4.FEATURE_SOUND_EFFECT)) {
            assertTrue(id in ids, id.toString())
        }
        assertFalse(JblP4.FEATURE_VOICE_PROMPT in ids, "no voice prompts on the Tune Flex 3")
        assertFalse(JblP4.FEATURE_FIND_MY_BUDS in ids, "Find My Buds is only written")

        // Smart switch 197, 46, 280, 270 (normal); balance off at 84 (34 on the wire, 50 lower); spatial on, protocol 4's 1 (movie); speak to chat on, 15 s.
        val records = "0f100800" + "c5002e0018010e01" + "1500010022" + "2200010081" + "2b0001008f"
        s.receive(JblReader().feed(p4Reply(JblP4.GET, records)).single())
        assertEquals("standard", (setting(s, "jbl_smart_audio_video") as Setting.Choice).value)
        assertEquals(Setting.Level("balance", 16, 0, 32), setting(s, "balance"), "off shows the middle")
        // On at 40 on the wire is 90 in JBL's app, 6 steps from the left end.
        s.receive(JblReader().feed(p4Reply(JblP4.NOTIFICATION, "15000100a8")).single())
        assertEquals(Setting.Level("balance", 6, 0, 32), setting(s, "balance"))
        assertEquals(Setting.Choice("jbl_spatial", "movie", listOf("off", "music", "movie", "game")), setting(s, "jbl_spatial"))
        assertEquals(Setting.Choice("jbl_speak_to_chat", "15", listOf("off", "5", "15", "20")), setting(s, "jbl_speak_to_chat"))

        // Music is protocol 4's 2; the right end of the balance is 116, 66 on the wire; Audio is four numbers, low byte first.
        assertEquals(JblP4Packet.set(JblP4.FEATURE_SPATIAL_SCENE to byteArrayOf(0x82.toByte())), s.change(SettingChange.Choice("jbl_spatial", "music"))!!.single())
        assertEquals(JblP4Packet.set(JblP4.FEATURE_BALANCE to byteArrayOf(0xC2.toByte())), s.change(SettingChange.Level("balance", 32))!!.single())
        assertEquals(JblP4Packet.set(JblP4.FEATURE_SMART_TALK to byteArrayOf(0x0F)), s.change(SettingChange.Choice("jbl_speak_to_chat", "off"))!!.single())
        assertEquals(
            JblP4Packet.set(JblP4.FEATURE_SMART_SWITCH to "00012e001801ae01".hexBytes()),
            s.change(SettingChange.Choice("jbl_smart_audio_video", "audio"))!!.single(),
        )
        assertEquals(
            listOf(JblP4.FEATURE_SPATIAL_SCENE, JblP4.FEATURE_BALANCE, JblP4.FEATURE_SMART_TALK, JblP4.FEATURE_SMART_SWITCH).map { JblP4Packet.get(listOf(it)) },
            s.takeReadBacks(),
        )
    }

    @Test
    fun protocol4FeaturesAreReadInSmallGroups() {
        val s = JblSession(model("JBL Tour One M3"))
        val reads = s.start().filterIsInstance<JblP4Packet>().filter { it.command == JblP4.GET }
        assertTrue(reads.size > 1, "the features are read in groups")
        assertTrue(reads.all { it.payload.size <= 20 }, "each group holds at most 10 features")
        val first = reads.first().payload.toList().chunked(2).map { (lo, hi) -> (lo.toInt() and 0xFF) or ((hi.toInt() and 0xFF) shl 8) }
        assertTrue(JblP4.FEATURE_PAIRING_STATUS !in first, "mode 1 does not ask the mode 2 pairing status")
        assertTrue("p4.0004" in s.askedFeatures, "the report lists what was asked")
    }

    @Test
    fun protocol4Mode2WaitsForPairingStatusBeforeReading() {
        val s = JblSession(model("JBL Endurance Peak 4"))
        val first = s.start().filterIsInstance<JblP4Packet>()
        assertEquals(listOf(JblP4.SET, JblP4.GET), first.map { it.command })
        assertEquals(listOf(JblP4.FEATURE_PAIRING_STATUS), first[1].payload.toList().chunked(2).map { (lo, hi) -> (lo.toInt() and 0xFF) or ((hi.toInt() and 0xFF) shl 8) })
        // PairingStatus 1 opens the rest of the reads through the outbox.
        s.receive(JblReader().feed(JblP4Packet(JblP4.NOTIFICATION, byteArrayOf(0, 0, 0x2e, 0, 1, 0, 1)).bytes()).single())
        assertEquals(1, s.pairingStatus)
        val opened = s.takeOutbox().filterIsInstance<JblP4Packet>().filter { it.command == JblP4.GET }
        assertTrue(opened.isNotEmpty())
        val firstIds = opened.first().payload.toList().chunked(2).map { (lo, hi) -> (lo.toInt() and 0xFF) or ((hi.toInt() and 0xFF) shl 8) }
        for (id in listOf(JblP4.FEATURE_PRODUCT_ID, JblP4.FEATURE_FIRMWARE, JblP4.FEATURE_BATTERY_LEFT, JblP4.FEATURE_ANC)) {
            assertTrue(id in firstIds, "the first group keeps the product, firmware, battery and noise ($id)")
        }
        assertTrue(JblP4.FEATURE_AMBIENT_SOUND_CONTROL !in firstIds, "the unsupported Ambient Sound Control stays out of the core group")
        assertTrue(0x0F04 !in firstIds, "the UI4 gestures stay out of the core group")
        assertTrue(JblP4.FEATURE_LE_AUDIO_UNICAST !in firstIds, "LE Audio stays out of the core group")
        val allIds = opened.flatMap { it.payload.toList().chunked(2).map { (lo, hi) -> (lo.toInt() and 0xFF) or ((hi.toInt() and 0xFF) shl 8) } }
        assertTrue(allIds.indexOf(0x0F04) > allIds.indexOf(JblP4.FEATURE_AUDIO_LIMITER), "the newer gesture page is read after the known settings")
        // The fallback start has nothing left to send once the reply opened the reads.
        assertTrue(s.start().isEmpty())
    }

    @Test
    fun peak4FindsItsAdvertBeforeTryingTheClassicAddress() {
        assertTrue(model("JBL Endurance Peak 4").scanFirst, "the classic address can take nine seconds to refuse the LE link")
        assertFalse(model("JBL Tune Flex 2").scanFirst, "the Tune Flex 2 answers on the classic address")
    }

    @Test
    fun protocol4PacketsAreSplitToTheLinkMtu() {
        val talk = JblTalk(model("JBL Endurance Peak 4"), notifications = true, mtu = 23)
        assertTrue(talk.start().none { it is JblP4Part }, "the first mode 2 start only asks the host type and PairingStatus")
        val parts = talk.start().filterIsInstance<JblP4Part>()
        assertTrue(parts.isNotEmpty(), "the 26-byte core read is split at mtu 23")
        assertTrue(parts.all { it.bytes().size <= 20 }, "each part fits an ATT payload of mtu 23")
        assertTrue(parts.all { it.count > 1 })
        assertTrue(parts.filter { !it.last }.all { talk.replyMs(it) == 0L }, "only the last part waits for the answer")
        assertTrue(parts.filter { it.last }.all { talk.replyMs(it) == 1000L })
        val parser = JblP4Parser()
        val joined = parts.flatMap { parser.feed(it.bytes()) }
        val core = listOf(0x0004, 0x000C, 0x000D, 0x000E, 0x1F03, 0x0018, 0x0019, 0x001A, 0x0012)
        assertTrue(joined.any { it.command == JblP4.GET && it.payload.contentEquals(JblP4Packet.get(core).payload) }, "the parts rejoin the core read")
    }

    @Test
    fun touchSetsAreReadAndWrittenAsJblsGesturePageDoes() {
        val s = JblSession(model("JBL Tune Flex 2"))
        assertTrue("aa770201ff" in s.start().map { it.hex() })
        assertNull(setting(s, "jbl_touch_left"), "nothing before the read")
        // Left: noise cycle, TalkThru, nothing, assistant; right: play/pause, next, previous, assistant.
        s.receive(packet("aa7711" + "01" + "060b" + "0704" + "0800" + "0ca1" + "090a" + "0a05" + "0b06" + "0ea1"))
        val sets = listOf("playback", "ambient", "volume", "none")
        assertEquals(Setting.Choice("jbl_touch_left", "ambient", sets), setting(s, "jbl_touch_left"))
        assertEquals(Setting.Choice("jbl_touch_right", "playback", sets), setting(s, "jbl_touch_right"))
        assertEquals("aa770900" + "0601" + "0702" + "0800" + "0ca1", s.change(SettingChange.Choice("jbl_touch_left", "volume"))!!.single().hex())
        // The right tap had play/pause, so the noise set starts with the model's cycle (11).
        assertEquals("aa770900" + "090b" + "0a04" + "0b00" + "0ea1", s.change(SettingChange.Choice("jbl_touch_right", "ambient"))!!.single().hex())
        assertEquals("aa770900" + "0600" + "0700" + "0800" + "0c00", s.change(SettingChange.Choice("jbl_touch_left", "none"))!!.single().hex())
        assertEquals(Setting.Choice("jbl_touch_left", "none", sets), setting(s, "jbl_touch_left"))
        assertEquals(listOf("aa770201ff"), s.takeReadBacks().map { it.hex() })

        // The Endurance Peak 3 cycles Ambient Aware and off (13); a cycle the earbud already has is kept.
        val peak = JblSession(model("JBL Endurance Peak 3"))
        peak.receive(packet("aa7711" + "01" + "060a" + "0705" + "0806" + "0ca1" + "090c" + "0a04" + "0b00" + "0ea1"))
        assertEquals("aa770900" + "060d" + "0704" + "0800" + "0ca1", peak.change(SettingChange.Choice("jbl_touch_left", "ambient"))!!.single().hex())
        assertEquals("aa770900" + "090c" + "0a04" + "0b00" + "0ea1", peak.change(SettingChange.Choice("jbl_touch_right", "ambient"))!!.single().hex())
    }

    @Test
    fun thePowerSavingPageGivesAutoPowerOff() {
        // The Tune Flex 2 has auto power-off on JBL's power saving page alone: 30, 60 or 120 minutes, as a feature record.
        val s = JblSession(model("JBL Tune Flex 2"))
        assertEquals(JblModel.AutoOff.FEATURE, s.model.autoOff)
        s.receive(packet("aa060700" + "02" + "000b03011e00"))
        assertEquals(Setting.Choice("auto_off", "30", listOf("never", "30", "60", "120")), setting(s, "auto_off"))
        assertEquals(JblPacket.featureSet(JblFeature.AUTO_OFF, 1, 120, 0), s.change(SettingChange.Choice("auto_off", "120"))!!.single())
        // The Tune Flex (direct) writes the three-byte command.
        assertEquals(JblModel.AutoOff.V2, model("JBL TUNE FLEX").autoOff)
    }

    @Test
    fun adaptiveNoiseCancellingSharesTheNoiseCommand() {
        val s = JblSession(model("JBL Tune Flex 2"))
        assertTrue("aa910121" in s.start().map { it.hex() })
        // 22, then adaptive noise cancelling on and auto compensation off; the noise modes stay unread.
        s.receive(packet("aa9105" + "22" + "0101" + "0800"))
        assertEquals(listOf(Setting.Toggle("jbl_adaptive_anc", true), Setting.Toggle("jbl_auto_compensation", false)), s.groups.single { it.key == "noise_adaptive" }.settings)
        assertFalse(s.state.supports(Command.ANC_MODE))
        assertEquals("aa9103200100", s.change(SettingChange.Toggle("jbl_adaptive_anc", false))!!.single().hex())
        assertEquals("aa9103200801", s.change(SettingChange.Toggle("jbl_auto_compensation", true))!!.single().hex())
        assertEquals(listOf("aa910121"), s.takeReadBacks().map { it.hex() })

        val p4 = JblSession(model("JBL Live 680NC"))
        p4.receive(JblReader().feed(p4Reply(JblP4.GET, "1b00010080" + "2000010000")).single())
        assertEquals(Setting.Toggle("jbl_auto_compensation", false), setting(p4, "jbl_auto_compensation"))
        assertEquals(JblP4Packet.set(JblP4.FEATURE_AUTO_COMPENSATION to byteArrayOf(0xFF.toByte())), p4.change(SettingChange.Toggle("jbl_auto_compensation", true))!!.single())
        assertEquals(JblP4Packet.set(JblP4.FEATURE_ADAPTIVE_ANC to byteArrayOf(0x7F)), p4.change(SettingChange.Toggle("jbl_adaptive_anc", false))!!.single())
    }

    @Test
    fun lowVolumeEqGoesEachFamilysWay() {
        val direct = JblSession(model("JBL Live 670NC"))
        assertTrue("aa9e0101" in direct.start().map { it.hex() })
        direct.receive(packet("aa9e020201"))
        assertEquals(Setting.Toggle("jbl_low_volume_eq", true), setting(direct, "jbl_low_volume_eq"))
        assertEquals("aa9e020000", direct.change(SettingChange.Toggle("jbl_low_volume_eq", false))!!.single().hex())

        val feature = JblSession(model("JBL Live Beam 3"))
        feature.receive(packet("aa060500" + "02" + "00180100"))
        assertEquals(JblPacket.featureSet(JblFeature.LOW_VOLUME_EQ, 1), feature.change(SettingChange.Toggle("jbl_low_volume_eq", true))!!.single())

        val p4 = JblSession(model("JBL Live 780NC"))
        p4.receive(JblReader().feed(p4Reply(JblP4.GET, "2400010080")).single())
        assertEquals(JblP4Packet.set(JblP4.FEATURE_LOW_VOLUME_EQ to byteArrayOf(0x7F)), p4.change(SettingChange.Toggle("jbl_low_volume_eq", false))!!.single())
    }

    @Test
    fun thePeak4ScansBeforeTryingTheClassicAddress() {
        assertTrue(model("JBL Endurance Peak 4").scanFirst, "its classic address can take nine seconds to refuse the LE link")
        assertFalse(model("JBL Tune Flex 2").scanFirst, "the Tune Flex 2 answers on the classic address")
    }

    private fun anc(name: String): Int = Command.ANC_MODE.labels.entries.first { it.value == name }.key

    private companion object {
        /** Spatial sound's feature id, as JblTray captured it. */
        const val SPATIAL = 0x0C
    }
}
