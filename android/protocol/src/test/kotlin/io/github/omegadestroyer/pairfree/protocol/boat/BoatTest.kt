package io.github.omegadestroyer.pairfree.protocol.boat

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.hex
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BoatTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun model(name: String) = BoatModels.fromName(name)!!

    /** A WuQi answer with [payload] for the group and command. */
    private fun wuqiAnswer(group: Int, command: Int, vararg payload: Int): ByteArray {
        val out = BoatWuqiFrame.of(group, command, *payload)
        out[0] = 0x09
        out[1] = 0xFF.toByte()
        out[4] = 1
        out[out.size - 1] = BoatWuqiFrame.sum(out, out.size - 1).toByte()
        return out
    }

    @Test
    fun wuqiFramesAreTheAppsOwnBytes() {
        assertArrayEquals(hex("08EE00000001050A0006"), BoatWuqiFrame.of(1, 5))
        assertArrayEquals(hex("08EE00000002040B000108"), BoatWuqiFrame.of(2, 4, 1))
        assertArrayEquals(hex("08EE00000002060B00010A"), BoatWuqiFrame.of(2, 6, 1))
        assertArrayEquals(hex("08EE000000010C0A000D"), BoatWuqiFrame.of(1, 0x0C))
    }

    @Test
    fun wuqiReadsShowRowsAndEveryMessageIsAllowed() {
        val t = BoatWuqiTalk(model("Nirvana Iris"))
        for (m in t.start()) assertTrue(t.allowed(m), m.hex())
        t.feed(wuqiAnswer(1, 0x05, 80, 70, 60))
        t.feed(wuqiAnswer(1, 0x0C, 1))
        t.feed(wuqiAnswer(1, 0x09, 1))
        assertEquals(70, t.state.battery(Command.BATTERY_RIGHT)?.percent)
        val off = t.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == "off" }.key)!!
        for (m in off + t.takeReadBacks()) assertTrue(t.allowed(m))
        val inEar = t.change(SettingChange.Toggle(BoatRowsKeys.IN_EAR, false))!!
        assertArrayEquals(BoatWuqiFrame.of(2, 4, 0), inEar.single())
        // the factory reset is never let through
        assertFalse(t.allowed(BoatWuqiFrame.of(5, 1)))
    }

    @Test
    fun wuqiEqualizerWritesTheGainsPlus120() {
        val t = BoatWuqiTalk(model("Rockerz Trinity Grande"))
        t.feed(wuqiAnswer(1, 0x08, 120, 120, 120, 120, 120, 120, 120, 120))
        assertEquals("Default", t.eqReport?.preset)
        val frames = t.eqCustomFrames(listOf(1, -1, 0, 0, 0, 0, 0, 5))!!
        val frame = frames.single()
        assertTrue(t.allowed(frame))
        assertArrayEquals(intArrayOf(6, 3, 121, 119, 120, 120, 120, 120, 120, 125), IntArray(10) { frame[9 + it].toInt() and 0xFF })
    }

    @Test
    fun besFramesAndAnswers() {
        assertArrayEquals(hex("086301001 1".replace(" ", "")), BoatBesFrame.of(0x11))
        assertArrayEquals(hex("0863030012" + "0202"), BoatBesFrame.of(0x12, 2, 2))
        val parsed = BoatBesFrame.parse(hex("00000000" + "08630500" + "000004" + "0150" + "000000"))!!
        assertEquals(4, parsed.first)
        assertArrayEquals(hex("0150"), parsed.second)
        val t = BoatBesTalk(model("Airdopes 800"))
        for (m in t.start()) assertTrue(t.allowed(m))
        // nothing but the handshake goes out before the key is agreed, and the factory reset never does
        assertFalse(t.allowed(BoatBesFrame.of(0x04, 1)))
        assertFalse(t.allowed(BoatBesFrame.of(0x02)))
    }

    @Test
    fun bluetrumInformationMakesRows() {
        val t = BoatBluetrumTalk(model("Airdopes Plus 421 ANC"))
        for (m in t.start()) assertTrue(t.allowed(m), m.hex())
        val info = hex("01035A5046" + "02040100020 3".replace(" ", "") + "080101" + "0C0101" + "0503010109")
        t.feed(byteArrayOf(0, 0x27, 2, 0, info.size.toByte()) + info)
        assertEquals(90, t.state.battery(Command.BATTERY_LEFT)?.percent)
        val game = t.change(SettingChange.Toggle(BoatRowsKeys.GAME, false))!!
        assertTrue(t.allowed(game.single()))
        val button = t.change(SettingChange.Choice(BoatRowsKeys.key("left", "single"), "next"))!!
        assertTrue(t.allowed(button.single()))
        assertFalse(t.allowed(BoatBluetrumFrame.of(0, 0x24, ByteArray(0))))
    }

    @Test
    fun jieliNoiseAndEqualizer() {
        val t = BoatJieliTalk(model("Rockerz 551 ANC Pro"))
        for (m in t.start()) assertTrue(t.allowed(m), m.hex())
        // a custom command answer: status 0, sequence 1, then 17 03 01 02 01
        t.feed(hex("FEDCBA00FF0007" + "0001" + "1703010201" + "EF"))
        val frames = t.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == "transparency" }.key)!!
        for (m in frames) assertTrue(t.allowed(m))
        val standard = BoatJieliTalk(model("Rockerz 512 ANC"))
        for (m in standard.start()) assertTrue(standard.allowed(m), m.hex())
    }

    @Test
    fun airohaOpensWithReadsOnly() {
        val t = BoatAirohaTalk(model("Nirvana 525ANC"))
        for (m in t.start()) assertTrue(t.allowed(m), m.hex())
    }

    @Test
    fun buttonChoicesFollowTheAppsListsPerProduct() {
        assertEquals(listOf("assistant", "crest_ai"), BoatButtons.options("wuqi", "Nirvana Ion", "left", "long"))
        // headphones have single and double press only
        assertTrue(BoatButtons.options("wuqi", "Rockerz Trinity Grande", "left", "triple") == null)
        assertEquals(listOf("quick_switch"), BoatButtons.options("bluetrum", "Rockerz 351 ANC", "left", "double"))
        assertEquals(listOf("noise", "assistant", "dolby", "disabled"), BoatButtons.options("bes", "Nirvana Space 2", "left", "long"))
        assertTrue("noise" in BoatButtons.options("airoha", "Nirvana 525ANC", "left", "single")!!)
        assertTrue("play_pause" !in BoatButtons.options("airoha", "Nirvana Lucid", "left", "single")!!)
        // a product the app does not name gets the common list
        assertTrue(BoatButtons.options("bes", null, "left", "single")!!.isNotEmpty())
    }

    @Test
    fun twoProductsTakeTheServersButtonMapping() {
        assertEquals(listOf("previous"), BoatButtons.options("bluetrum", "Airdopes Harry Potter", "left", "triple"))
        assertEquals(listOf("next"), BoatButtons.options("bluetrum", "Airdopes Harry Potter", "right", "triple"))
        assertEquals(listOf("game_mode", "disabled"), BoatButtons.options("bluetrum", "Airdopes Harry Potter", "left", "long"))
        assertTrue("spatial" in BoatButtons.options("bluetrum", "Airdopes Plus Nova", "left", "long")!!)
        assertTrue("spatial" !in BoatButtons.options("bluetrum", "Airdopes Plus Nova", "left", "single")!!)
    }

    @Test
    fun caseFramesAdvertAndRows() {
        // CRC-8/MAXIM's check value over "123456789"
        assertEquals(0xA1.toByte(), BoatCaseTalk.crc("123456789".encodeToByteArray(), 9))
        assertEquals("11:22:33:44:55:66", BoatCaseAdvert.earbuds(0x0642, hex("010000" + "BB8899EEFFCC" + "00")))
        assertTrue(BoatCaseAdvert.earbuds(0x0643, hex("010000BB8899EEFFCC00")) == null)
        val t = BoatCaseTalk()
        for (m in t.start()) assertTrue(t.allowed(m))
        assertTrue(t.groups.isEmpty())
        val answer = BoatCaseTalk.frame(6, 0, 17, 1, 1)
        answer[4] = 2
        answer[answer.size - 1] = BoatCaseTalk.crc(answer, answer.size - 1)
        t.feed(answer)
        assertTrue(t.answering)
        val unlock = t.change(SettingChange.Toggle(BoatCaseTalk.LOCK, false))!!
        assertTrue(t.allowed(unlock.single()))
        val colour = t.change(SettingChange.Choice("boat_case_colour_call", "orange"))!!
        assertArrayEquals(BoatCaseTalk.frame(1, 3, 0xF4, 0x72, 0x16), colour.single())
        val tap = t.change(SettingChange.Choice(BoatCaseTalk.SINGLE, "next"))!!
        assertTrue(t.allowed(tap.single()))
        // the case's factory reset is never let through
        assertFalse(t.allowed(BoatCaseTalk.frame(7, 0, 0)))
    }

    @Test
    fun cevaReadsBatteryAndVersionAndOnlyCalibrates() {
        val t = BoatCevaTalk(model("Nirvana Eutopia"))
        val sent = t.start()
        assertArrayEquals(hex("01E0FC02DF0B"), sent.first())
        for (m in sent) assertTrue(t.allowed(m), m.hex())
        // 3950 mV is the table's seventy per cent; the frame may arrive in two reads
        t.feed(hex("01E0FC04DF"))
        t.feed(hex("0B0F6E" + "01E0FC06DF0601020304"))
        assertEquals(70, t.state.battery(Command.BATTERY_LEFT)?.percent)
        assertEquals("1.2.3.4", t.state.firmware?.text)
        assertEquals(0, BoatCevaTalk.percentOf(3400))
        assertEquals(100, BoatCevaTalk.percentOf(4300))
        val calibrate = t.change(SettingChange.Press(BoatRowsKeys.RECENTER))!!
        assertArrayEquals(hex("01E0FC03DF0820"), calibrate.single())
        assertTrue(t.allowed(calibrate.single()))
        // Beken's update commands share the opening and are never let through
        assertFalse(t.allowed(hex("01E0FC02DF0E")))
        assertFalse(t.allowed(hex("01E0FC02F800")))
    }

    @Test
    fun airohaSwitchesAreTheAppsRawFrames() {
        val t = BoatAirohaTalk(model("Nirvana Lucid"))
        val sent = t.start()
        assertTrue(sent.any { it.contentEquals(hex("055A0300210300")) })
        assertTrue(sent.any { it.contentEquals(hex("055A0300210301")) })
        t.feed(hex("055B040021030001"))
        t.feed(hex("055B040021030100"))
        val rows = t.groups.flatMap { it.settings }.associateBy { it.key }
        assertEquals(true, (rows[BoatRowsKeys.IN_EAR] as Setting.Toggle).on)
        assertEquals(false, (rows[BoatRowsKeys.MULTIPOINT] as Setting.Toggle).on)
        assertTrue((rows[BoatRowsKeys.SPEAKTHRU] as Setting.Choice).value == null)
        val on = t.change(SettingChange.Toggle(BoatRowsKeys.MULTIPOINT, true))!!
        assertArrayEquals(hex("055A040020030101"), on.single())
        val speak = t.change(SettingChange.Choice(BoatRowsKeys.SPEAKTHRU, "on"))!!
        assertArrayEquals(hex("055A040020030301"), speak.single())
    }

    @Test
    fun bluetrumPresetsFollowTheProduct() {
        assertEquals(listOf("Default", "Balanced", "Pop", "Rock", "Jazz", "Club"), BoatEq.bluetrumPresets("Airdopes Plus 221").map { it.name })
        assertEquals(listOf("Default", "Private Mode", "Bass Boost"), BoatEq.bluetrumPresets("Airdopes ProClip").map { it.name })
        assertEquals(listOf("Default", "Balanced", "Pop", "Rock", "Jazz"), BoatEq.bluetrumPresets("Airdopes Prime 513 ANC").map { it.name })
        assertEquals(listOf("Default", "Balanced", "Pop", "Jazz", "Club"), BoatEq.bluetrumPresets("Airdopes Harry Potter").map { it.name })
    }

    @Test
    fun findToneIsPlayedByThePhoneAndSendsNothing() {
        val t = BoatBluetrumTalk(model("Airdopes Plus 221"))
        t.start()
        val info = byteArrayOf(1, 3, 90, 90, 50)
        t.feed(byteArrayOf(0, 0x27, 2, 0, info.size.toByte()) + info)
        assertTrue(t.groups.flatMap { it.settings }.any { it.key == BoatRowsKeys.FIND })
        assertTrue(t.change(SettingChange.Press(BoatRowsKeys.FIND))!!.isEmpty())
        assertTrue(t.change(SettingChange.Toggle(BoatRowsKeys.FIND_MUTE_LEFT, true))!!.isEmpty())
        assertTrue(t.change(SettingChange.Press(BoatRowsKeys.FIND))!!.isEmpty())
        assertTrue(t.groups.flatMap { it.settings }.none { it.key == BoatRowsKeys.FIND_MUTE_LEFT })
    }

    @Test
    fun boatsNameInFrontStillFindsTheProduct() {
        assertEquals("Airdopes 800", BoatModels.fromName("boAt Airdopes 800")?.name)
        assertEquals("Airdopes Stride", BoatModels.fromName("boAt Airdopes Stride")?.name)
    }

    @Test
    fun fastPairMessagesAreToldFromBluetrumsOwnFrames() {
        val reader = BoatBluetrumFrame.Reader()
        fun push(vararg b: Int) = reader.push(ByteArray(b.size) { b[it].toByte() })
        // A model ID and an address are dropped; the battery is read.
        assertTrue(push(3, 1, 0, 3, 0x11, 0x22, 0x33).isEmpty())
        assertTrue(push(3, 2, 0, 6, 1, 2, 3, 4, 5, 6).isEmpty())
        assertEquals(0x27, push(3, 3, 0, 3, 80, 90, 65).single().command)
        // Bluetrum's own frame with sequence number 3 stays what it is.
        val own = push(3, 0x28, 3, 0, 3, 1, 1, 50).single()
        assertEquals(0x28, own.command)
        assertEquals(3, own.type)
    }

    @Test
    fun boatAirdopesStrideSupported() {
        val model = BoatModels.fromName("boAt Airdopes Stride")
        assertEquals("Airdopes Stride", model?.name)
        assertEquals("bluetrum", model?.transport)
        assertEquals("eq,game,spatial,find,multipoint", model?.chip)
        assertEquals("earbuds", model?.kind)

        val t = BoatBluetrumTalk(model)
        for (m in t.start()) assertTrue(t.allowed(m), m.hex())
    }

    @Test
    fun everyModelHasAFamilyAndOneName() {
        assertEquals(BoatModels.ALL.size, BoatModels.ALL.map { it.name.lowercase() }.toSet().size)
        for (m in BoatModels.ALL) assertTrue(m.transport in listOf("wuqi", "bes", "jieli", "airoha", "bluetrum", "ceva"), m.name)
    }
}
