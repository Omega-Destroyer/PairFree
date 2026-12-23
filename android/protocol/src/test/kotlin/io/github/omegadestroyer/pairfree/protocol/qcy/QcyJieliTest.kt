package io.github.omegadestroyer.pairfree.protocol.qcy

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

/** The RCSP frame each message carries, taken apart. */
private fun frame(envelope: ByteArray): RcspFrame {
    val o = GattEnvelope.out(envelope)!!
    assertEquals(JieliWire.WRITE_SHORT, o.short)
    return RcspParser().feed(o.value).single()
}

/** An answer from the earbuds, as a notification. */
private fun answer(opcode: Int, payload: ByteArray, sn: Int = 0) =
    GattEnvelope.received(JieliWire.NOTIFY_SHORT, RcspFrame(command = false, wantsAnswer = false, opcode = opcode, sn = sn, payload = payload).bytes())

/** JieLi's RCSP framing and the session that carries QCY's items through it (docs/qcy/PROTOCOL.md section 6). */
class QcyJieliTest {
    /** An older JieLi model: game mode, sleep and balance among JieLi's attributes, noise in the custom command. */
    private val t13 = QcyModels.of(18294)!!

    /** A newer JieLi model, which takes QCY's items for its switches too. */
    private val ht16 = QcyModels.of(32883)!!

    @Test
    fun framesAsJieLisSdkPacksThem() {
        // Ask for the battery attribute: command with an answer wanted, opcode C1, length 5, sn 0, mask 1.
        // While no EQ has been reported, the EQ read goes with each battery read (issue #75).
        val polled = QcyJieliSession(t13).batteryRequests()
        assertEquals(2, polled.size)
        val battery = polled.first()
        assertEquals(JieliWire.GET_SYS_INFO, RcspParser().feed(GattEnvelope.out(polled.last())!!.value).single().opcode)
        assertEquals("fedcbac0c1000500" + "00000001" + "ef", hex(GattEnvelope.out(battery)!!.value))
        // An answer: status, then sn, then the payload; split across notifications and after stray bytes.
        val bytes = RcspFrame(command = false, wantsAnswer = false, opcode = JieliWire.ADV_GET, sn = 7, payload = "0400bc602b".hexBytes()).bytes()
        assertEquals("fedcba00c1000700070400bc602bef", hex(bytes))
        val p = RcspParser()
        assertTrue(p.feed(byteArrayOf(0x11) + bytes.copyOfRange(0, 5)).isEmpty())
        val f = p.feed(bytes.copyOfRange(5, bytes.size)).single()
        assertEquals(7, f.sn)
        assertEquals(0, f.status)
        assertFalse(f.command)
        assertEquals(mapOf(JieliWire.ADV_BATTERY to "bc602b"), RcspFrame.attributes(f.payload).mapValues { hex(it.value) })
        assertEquals("0305" + "1234", hex(RcspFrame.ltv(5, "1234".hexBytes())))
    }

    @Test
    fun anOlderJieLiModel() {
        assertEquals(QcyProtocol.JIELI, t13.protocol)
        val s = QcyJieliSession(t13)
        assertEquals(JieliWire.SERVICE, s.service)
        val start = s.start().map(::frame)
        // The firmware alone first, so the earbuds' address stays out of the answer.
        assertEquals(JieliWire.GET_TARGET_INFO, start.first().opcode)
        assertEquals("0000002000", hex(start.first().payload))
        // Game mode and sleep are JieLi attributes on this model, asked for with the battery and balance in one read.
        val adv = start.last()
        assertEquals(JieliWire.ADV_GET, adv.opcode)
        // On this model the touch controls (attribute 2) and the noise mode (attribute 11) are JieLi's too.
        val mask = (1 shl JieliWire.ADV_BATTERY) or (1 shl JieliWire.ADV_WORK_MODE) or (1 shl JieliWire.ADV_SLEEP_MODE) or (1 shl JieliWire.ADV_BALANCE) or
            (1 shl JieliWire.ADV_KEY_SETTINGS) or (1 shl JieliWire.ADV_NOISE_MODE)
        assertEquals(mask, hex(adv.payload).toInt(16))
        assertTrue(start.all { s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, it.bytes())) })
        // The answer: left 60 % charging, right 96 %, case 43 %; game mode on (work mode 2), sleep on, balance centred.
        val attrs = RcspFrame.ltv(JieliWire.ADV_BATTERY, "bc602b".hexBytes()) + RcspFrame.ltv(JieliWire.ADV_WORK_MODE, byteArrayOf(2)) +
            RcspFrame.ltv(JieliWire.ADV_SLEEP_MODE, byteArrayOf(1)) + RcspFrame.ltv(JieliWire.ADV_BALANCE, byteArrayOf(50))
        assertTrue(s.receive(answer(JieliWire.ADV_GET, attrs)))
        assertEquals(listOf(60, 96, 43), listOf(s.state.batteryLeft, s.state.batteryRight, s.state.batteryCase))
        assertEquals(true, s.state.switch(Command.GAME_MODE))
        assertEquals(Setting.Toggle("sleep_mode", true), s.groups.flatMap { it.settings }.first { it.key == "sleep_mode" })
        // Game mode off goes back as JieLi's work mode 1.
        val off = frame(s.set(Command.GAME_MODE, 0)!!.single())
        assertEquals(JieliWire.ADV_SET, off.opcode)
        assertEquals("020501", hex(off.payload))
        // The firmware, as JieLi's SDK names it.
        s.receive(answer(JieliWire.GET_TARGET_INFO, RcspFrame.ltv(JieliWire.TARGET_FIRMWARE, "1234".hexBytes())))
        assertEquals("1.2.3.4", s.firmware)
        assertEquals("4776_1.2.3.4", (s.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        // When the earbuds ask (C4), the answer and the same read as on opening.
        val ask = RcspFrame(command = true, wantsAnswer = true, opcode = JieliWire.ADV_REQUEST_OPERATION, sn = 3, payload = byteArrayOf(0))
        s.receive(GattEnvelope.received(JieliWire.NOTIFY_SHORT, ask.bytes()))
        val outbox = s.takeOutbox().map(::frame)
        assertEquals(RcspFrame.answer(ask), outbox.first())
        assertEquals(mask, hex(outbox.last().payload).toInt(16))
    }

    @Test
    fun theButtonsAndTheNoiseModeOfAnOlderPanel() {
        // QCY's panel for the T13 ANC2 (issue #35) has the older button screen and noise screen. Buttons: JieLi's key settings attribute, triples of
        // earbud (1 left, 2 right), gesture (1 tap, 2 double, 3 triple, 5 hold) and action (127 none); noise: mode, then the length and three gains.
        val s = QcyJieliSession(t13)
        s.start()
        val keys = "01" + "01" + "01" + "02" + "01" + "7f" + "01" + "02" + "03" + "02" + "02" + "04"
        val noise = "01" + "06" + "0000" + "0064" + "0032"
        assertTrue(s.receive(answer(JieliWire.ADV_GET, RcspFrame.ltv(JieliWire.ADV_KEY_SETTINGS, keys.hexBytes()) + RcspFrame.ltv(JieliWire.ADV_NOISE_MODE, noise.hexBytes()))))
        val rows = s.groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>().associate { it.key to it.value }
        assertEquals("play_pause", rows["touch_single_left"])
        assertEquals("none", rows["touch_single_right"])
        assertEquals("next", rows["touch_double_left"])
        // One change is one key: earbud 2, gesture 2, action 2 (previous).
        val write = frame(s.change(SettingChange.Choice("touch_double_right", "previous"))!!.single())
        assertEquals(JieliWire.ADV_SET, write.opcode)
        assertEquals("0402020202", hex(write.payload))
        assertTrue(s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, write.bytes())))
        // Action none goes as 127.
        assertEquals("040201017f", hex(frame(s.change(SettingChange.Choice("touch_single_left", "none"))!!.single()).payload))
        // The noise: the earbuds report mode 1 (cancelling); off is mode 2, written with the gains they reported.
        assertEquals(Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key, s.state.number(Command.ANC_MODE))
        val off = frame(s.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == "off" }.key)!!.single())
        assertEquals(JieliWire.ADV_SET, off.opcode)
        assertEquals("090b" + "02" + "06" + "0000" + "0064" + "0032", hex(off.payload))
        assertTrue(s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, off.bytes())))
    }

    @Test
    fun theNoiseStrengthOfThePanelsThatListIt() {
        // The DT10's panel gives ANC on and transparency a strength slider (`progress` 100); QCY's app writes the gain as minimum + (maximum - minimum) * percent / 100
        // (setNoiseLevelPercent). The T13 ANC2's panel has none. Built from the panel and QCY's code, not recorded.
        val dt10 = QcyModels.of(18289)!!
        val s = QcyJieliSession(dt10)
        s.start()
        s.receive(answer(JieliWire.ADV_GET, RcspFrame.ltv(JieliWire.ADV_NOISE_MODE, ("01" + "06" + "0000" + "0064" + "0032").hexBytes())))
        val row = s.groups.flatMap { it.settings }.filterIsInstance<Setting.Level>().single { it.key == "anc_scene_level" }
        assertEquals(50, row.value)
        val write = frame(s.change(SettingChange.Level("anc_scene_level", 80))!!.single())
        assertEquals("090b" + "01" + "06" + "0000" + "0064" + "0050", hex(write.payload))
        assertTrue(s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, write.bytes())))
        assertEquals(80, s.groups.flatMap { it.settings }.filterIsInstance<Setting.Level>().single { it.key == "anc_scene_level" }.value)
        val none = QcyJieliSession(t13)
        none.start()
        none.receive(answer(JieliWire.ADV_GET, RcspFrame.ltv(JieliWire.ADV_NOISE_MODE, ("01" + "06" + "0000" + "0064" + "0032").hexBytes())))
        assertTrue(none.groups.flatMap { it.settings }.none { it.key == "anc_scene_level" })
        assertNull(none.change(SettingChange.Level("anc_scene_level", 80)))
    }

    @Test
    fun theButtonsOfANewerJieLiModelAreItsKeyItem() {
        // A newer model reads and writes one key at a time as QCY's item 2B (JLDeviceImpl.setBtnClickFunction): key, then action.
        val s = QcyJieliSession(ht16)
        assertTrue(s.start().map { hex(frame(it).payload) }.contains("fe012b"))
        assertTrue(s.receive(answer(JieliWire.CUSTOM, "2b0c010102010301040105010601".hexBytes())))
        val write = frame(s.change(SettingChange.Choice("touch_single_left", "next"))!!.single())
        assertEquals(JieliWire.CUSTOM, write.opcode)
        assertEquals("2b020103", hex(write.payload))
    }

    @Test
    fun aNewerModelReportsBatteryAndFirmwareAsQcyItems() {
        val s = QcyJieliSession(ht16)
        val start = s.start().map(::frame)
        // Target info, as JieLi's SDK reads it on connecting; the firmware and battery are QCY's items 30 and 2F.
        assertEquals(JieliWire.GET_TARGET_INFO, start.first().opcode)
        val custom = start.filter { it.opcode == JieliWire.CUSTOM }.map { hex(it.payload) }
        assertEquals(listOf("fe0130", "fe012f"), custom.take(2))
        // In-ear detection and balance stay JieLi attributes on these models too.
        val adv = start.single { it.opcode == JieliWire.ADV_GET }
        assertEquals((1 shl JieliWire.ADV_BALANCE), hex(adv.payload).toInt(16) and (1 shl JieliWire.ADV_BALANCE))
        assertEquals(0, hex(adv.payload).toInt(16) and (1 shl JieliWire.ADV_BATTERY))
        assertEquals(listOf("fe012f"), s.batteryRequests().map { hex(frame(it).payload) })
        // The answers: left 60 % charging, right 96 %, case 43 %; firmware 1.2.3 on the left, 1.2.4 on the right.
        s.receive(answer(JieliWire.CUSTOM, "2f03bc602b".hexBytes()))
        assertEquals(listOf(60, 96, 43), listOf(s.state.batteryLeft, s.state.batteryRight, s.state.batteryCase))
        s.receive(answer(JieliWire.CUSTOM, "3006010203010204".hexBytes()))
        s.receive(answer(JieliWire.GET_TARGET_INFO, RcspFrame.ltv(JieliWire.TARGET_FIRMWARE, "1234".hexBytes())))
        assertEquals("1.2.3", s.firmware)
        s.receive(answer(JieliWire.ADV_GET, RcspFrame.ltv(JieliWire.ADV_BALANCE, byteArrayOf(50))))
        val level = frame(s.change(SettingChange.Level("balance", 40))!!.single())
        assertEquals(JieliWire.ADV_SET, level.opcode)
        assertEquals("020c28", hex(level.payload))
    }

    @Test
    fun theN65sNewRowsGoInTheCustomCommand() {
        // The N65 is a newer JieLi model (`jieli_custom`): head control, AI noise cancelling, the matrix, spatial audio, game mode and
        // disconnect power all travel as QCY's items inside RCSP's custom command, not as JieLi attributes.
        val n65 = QcyModels.of(32891)!!
        val s = QcyJieliSession(n65)
        val frames = s.start().map(::frame)
        val asked = frames.filter { it.command && it.opcode == JieliWire.CUSTOM }
            .flatMap { QcyPacket.parse(it.payload).map { entry -> if (entry.item == QcyItem.REQUEST) entry.u8(0) else entry.item } }
        assertTrue(asked.containsAll(listOf(QcyItem.HEAD_ACTION, QcyItem.AI_ANC, QcyItem.AI_ANC_CONFIG, QcyItem.SPACE_AUDIO_MODE, QcyItem.GAME_CONFIG)), frames.joinToString { "${it.opcode}/${it.payload.size}" })
        s.receive(answer(JieliWire.CUSTOM, "500101".hexBytes()))
        val write = frame(s.change(SettingChange.Toggle("qcy_head_control", false))!!.single())
        assertEquals(JieliWire.CUSTOM, write.opcode)
        assertArrayEquals("500100".hexBytes(), write.payload)
    }

    @Test
    fun theN65TransparencyStrengthIsQcysItem17() {
        // The JieLi noise-mode attribute has a strength slider only on the models whose panel gives one; the N65's transparency
        // strength is QCY's item 17. The earbuds take 030103 to 030106 (four steps), so 030104 is level 2 and level 4 is 030106.
        val s = QcyJieliSession(QcyModels.of(32891))
        s.receive(answer(JieliWire.CUSTOM, "1703030104".hexBytes()))
        assertEquals(Setting.Level("transparency_strength", 2, 1, 4), s.groups.flatMap { it.settings }.first { it.key == "transparency_strength" })
        val write = frame(s.change(SettingChange.Level("transparency_strength", 4))!!.single())
        assertEquals(JieliWire.CUSTOM, write.opcode)
        assertArrayEquals("1703030106".hexBytes(), write.payload)
    }

    @Test
    fun noiseControlInTheCustomCommand() {
        val s = QcyJieliSession(ht16)
        assertEquals(QcyProtocol.JIELI_CUSTOM, ht16.protocol)
        // The earbuds answer the request for item 17 with QCY's three bytes: adaptive noise cancelling.
        s.receive(answer(JieliWire.CUSTOM, "1703010500".hexBytes()))
        assertEquals(Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key, s.state.number(Command.ANC_MODE))
        val write = frame(s.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == "off" }.key)!!.single())
        assertEquals(JieliWire.CUSTOM, write.opcode)
        assertEquals("1703020000", hex(write.payload))
        // The read-back asks for item 17 inside the custom command too.
        assertEquals("fe0117", hex(frame(s.takeReadBacks().single()).payload))
        // A newer model's game mode is QCY's item, not JieLi's attribute.
        s.receive(answer(JieliWire.CUSTOM, "090102".hexBytes(), sn = 99))   // the answer to a request, not to the write above
        assertEquals("090101", hex(frame(s.set(Command.GAME_MODE, 1)!!.single()).payload))
    }

    @Test
    fun anAnswerToAWriteIsNotReadAsTheEarbudsState() {
        // Issue #190: a MeloBuds N65 showed "right good, left bad" after every fit test. QCY's app does not read the answer to a custom command it writes
        // (JLDeviceImpl.sendCustomCMD), only the answers to its requests and the earbuds' own commands; PairFree took a write's answer as the result.
        val s = QcyJieliSession(QcyModels.of(32891))
        s.start()
        val start = frame(s.startFitTest()!!.single())
        assertEquals("1103010101", hex(start.payload))
        s.receive(answer(JieliWire.CUSTOM, "1103020103".hexBytes(), sn = start.sn))
        assertNull(s.state.fit, "the answer to the start is not a result")
        val pushed = RcspFrame(command = true, wantsAnswer = true, opcode = JieliWire.CUSTOM, sn = 40, payload = "1103020303".hexBytes())
        s.receive(GattEnvelope.received(JieliWire.NOTIFY_SHORT, pushed.bytes()))
        assertEquals(FitResult(FitResult.Fit.GOOD, FitResult.Fit.GOOD), s.state.fit)
        // A request's answer is read as before: the switch shows.
        val ask = frame(s.start().first { frame(it).opcode == JieliWire.CUSTOM && hex(frame(it).payload) == "fe0127" })
        s.receive(answer(JieliWire.CUSTOM, "270101".hexBytes(), sn = ask.sn))
        assertTrue(s.groups.flatMap { it.settings }.any { it.key == "dynamic_eq" && (it as Setting.Toggle).on })
    }

    @Test
    fun theEarbudsOwnCommandsAreAnswered() {
        val s = QcyJieliSession(ht16)
        // A change made on the earbuds, sent as a custom command that wants an answer.
        val pushed = RcspFrame(command = true, wantsAnswer = true, opcode = JieliWire.CUSTOM, sn = 9, payload = "1703030104".hexBytes())
        s.receive(GattEnvelope.received(JieliWire.NOTIFY_SHORT, pushed.bytes()))
        assertEquals(Command.ANC_MODE.labels.entries.first { it.value == "transparency" }.key, s.state.number(Command.ANC_MODE))
        val reply = frame(s.takeOutbox().single())
        assertEquals(RcspFrame.answer(pushed), reply)
        assertArrayEquals("fedcba00ff00020009ef".hexBytes(), reply.bytes())
    }

    @Test
    fun whatIsNeverSent() {
        val s = QcyJieliSession(t13)
        fun cmd(opcode: Int, payload: String) = GattEnvelope.write(JieliWire.WRITE_SHORT, RcspFrame(true, true, opcode, 0, payload.hexBytes()).bytes())
        assertFalse(s.allowed(cmd(JieliWire.REBOOT, "")))
        assertFalse(s.allowed(cmd(JieliWire.CUSTOM, "0300")), "QCY's factory reset inside the custom command")
        assertFalse(s.allowed(cmd(JieliWire.ADV_SET, "0501" + "41424344")), "renaming the earbuds")
        assertTrue(s.allowed(cmd(JieliWire.ADV_SET, "020801")))
        assertFalse(s.allowed(GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.request(QcyItem.GAME_MODE))), "QCY's own characteristic is not JieLi's")
    }

    /** The older JieLi models' EQ (issue #35): JieLi's own EQ setting, system information attribute 4, as QCY's app reads and writes it (JLDeviceImpl). */
    @Test
    fun theEqOfAnOlderJieLiModelIsJieLisSystemInformation() {
        val s = QcyJieliSession(t13)
        val start = s.start().map(::frame)
        // The read: the public function (FF) and the mask for attribute 4.
        val read = start.single { it.opcode == JieliWire.GET_SYS_INFO }
        assertEquals("ff00000010", hex(read.payload))
        assertTrue(s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, read.bytes())))
        assertEquals(null, s.eq, "nothing shown before the earbuds answer")
        // The answer: type 0xFF (a custom curve) and ten gains in whole dB.
        val gains = "00020300fe0100000000"
        s.receive(answer(JieliWire.GET_SYS_INFO, byteArrayOf(JieliWire.SYS_PUBLIC.toByte()) + RcspFrame.ltv(JieliWire.SYS_EQ, ("ff" + gains).hexBytes())))
        val eq = s.eq!!
        assertTrue(eq.custom)
        assertEquals(listOf(0, 2, 3, 0, -2, 1, 0, 0, 0, 0), eq.gains)
        // A curve of the user's own: type FF, the gains, padded to ten bands; and it is read back after.
        val write = frame(s.eqCustom(listOf(1, 2, 3, 4, 5, -1, -2, -3, -4, -5))!!.single())
        assertEquals(JieliWire.SET_SYS_INFO, write.opcode)
        assertEquals("ff" + "0c" + "04" + "ff" + "0102030405fffefdfcfb", hex(write.payload))
        assertTrue(s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, write.bytes())))
        assertEquals(JieliWire.GET_SYS_INFO, s.takeReadBacks().map(::frame).single().opcode)
        // The earbuds' own notice of a change shows too.
        val notice = RcspFrame(command = true, wantsAnswer = false, opcode = JieliWire.SYS_INFO_AUTO_UPDATE, sn = 9, payload = byteArrayOf(JieliWire.SYS_PUBLIC.toByte()) + RcspFrame.ltv(JieliWire.SYS_EQ, ("02" + "00".repeat(10)).hexBytes()))
        s.receive(GattEnvelope.received(JieliWire.NOTIFY_SHORT, notice.bytes()))
        assertFalse(s.eq!!.custom, "a preset's type is not a curve PairFree knows")
        // Nothing else of the system information goes out: another function, another attribute, or a different mask.
        fun allowed(opcode: Int, payload: String) = s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, RcspFrame(command = true, wantsAnswer = true, opcode = opcode, sn = 1, payload = payload.hexBytes()).bytes()))
        assertFalse(allowed(JieliWire.SET_SYS_INFO, "00" + "0c04ff" + "00".repeat(10)), "another function")
        assertFalse(allowed(JieliWire.SET_SYS_INFO, "ff" + "0c05ff" + "00".repeat(10)), "another attribute")
        assertFalse(allowed(JieliWire.GET_SYS_INFO, "ff" + "00000001"), "another mask")
        assertFalse(allowed(JieliWire.FUNCTION, "00"))
        // The newer models take no JieLi EQ setting: theirs is QCY's parametric item.
        val newer = QcyJieliSession(ht16)
        assertTrue(newer.start().map(::frame).none { it.opcode == JieliWire.GET_SYS_INFO })
    }

    /**
     * A preset that is a curve on an older JieLi model's own bands goes as QCY's app sends it (`QCYConnectManager.setEQData`, `JLDeviceImpl.setEQ`): the EQ setting with the
     * preset's id as the type and every gain 7F, not as the curve the panel draws. The T43 Buds' panel lists Default, Pop, Heavy Bass, Rock, Soft and Classic without ids, so the id is the place from 1.
     */
    @Test
    fun aPresetOfAnOlderJieLiModelGoesAsItsTypeWithGainsOf7F() {
        val t43 = QcyModels.of(6519)!!
        val s = QcyJieliSession(t43)
        s.start()
        s.receive(answer(JieliWire.GET_SYS_INFO, byteArrayOf(JieliWire.SYS_PUBLIC.toByte()) + RcspFrame.ltv(JieliWire.SYS_EQ, ("ff" + "00".repeat(10)).hexBytes())))
        assertTrue(s.eq!!.custom)
        val write = frame(s.eqPreset("Heavy Bass")!!.single())
        assertEquals(JieliWire.SET_SYS_INFO, write.opcode)
        assertEquals("ff" + "0c" + "04" + "03" + "7f".repeat(10), hex(write.payload))
        assertTrue(s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, write.bytes())))
        assertEquals("ff0c0401" + "7f".repeat(10), hex(frame(s.eqPreset("Default")!!.single()).payload))
        assertEquals("ff0c0406" + "7f".repeat(10), hex(frame(s.eqPreset("Classic")!!.single()).payload))
        // What the earbuds hold is now one of their presets, not a curve of the user's, and the EQ is read back.
        assertFalse(s.eq!!.custom)
        assertEquals(JieliWire.GET_SYS_INFO, s.takeReadBacks().map(::frame).first().opcode)
        assertNull(s.eqPreset("No such preset"))
        // A preset with bands of its own is the parametric EQ's, which these earbuds have not answered for: nothing goes out.
        assertNull(QcyJieliSession(QcyModels.of(6514)!!).eqPreset("Pop"))
        // The newer models have no JieLi EQ setting.
        assertNull(QcyJieliSession(ht16).eqPreset("Default"))
    }

    /**
     * Issues #35 and #75: the T13 ANC2's control panel is a multi-EQ model (top-level `q` and `freq`), so QCY's app reads its bands as QCY's item 20 (32), then
     * item 22 (34) (`JLDeviceImpl.getEQInfoFQG`). It writes a preset with bands of its own as item 20 under the preset's id from 1 (`analyseEQJSON`), the
     * panel's master gain, and only the preset's bands (no padding: `JLDeviceImpl.setEQWtihQFG`). Built from the panel (18294) and QCY's app 4.0.7, not recorded.
     */
    @Test
    fun theT13sMultiEqIsReadAndWrittenAsItem20() {
        val s = QcyJieliSession(t13)
        val start = s.start().map(::frame)
        val asks = start.filter { it.command && it.opcode == JieliWire.CUSTOM }.map { hex(it.payload) }
        val at20 = asks.indexOf("fe0120")
        val at22 = asks.indexOf("fe0122")
        assertTrue(at20 >= 0 && at22 > at20, "item 20 is asked before 22: $asks")
        assertTrue(asks.contains("fe0144"))
        assertTrue(start.all { s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, it.bytes())) })
        // The earbuds' answer to item 20: index 0, master 0, the panel's ten flat bands (frequency, gain 0, Q in hundredths).
        val flatBands = "1e0000006400" + "3c0000006400" + "c80000009600" + "2c0100009600" + "f40100009600" +
            "080700007800" + "280a00004600" + "641900004600" + "e02e00004600" + "803e00004600"
        s.receive(answer(JieliWire.CUSTOM, ("203f00" + "0000" + flatBands).hexBytes()))
        val eq = s.eq!!
        assertTrue(eq.custom)
        assertEquals(t13.eq!!.freqs, eq.freqs)
        assertEquals(List(10) { 0 }, eq.gains)
        assertEquals(t13.eq.defaultQs, eq.qs)
        // A curve of the user's own: item 20 under 255 with the earbuds' ten bands, master 0 and no padding.
        val custom = frame(s.eqCustom(List(10) { 0 })!!.single())
        assertEquals("203fff0000" + flatBands, hex(custom.payload))
        assertEquals("fe0120", hex(frame(s.takeReadBacks().single()).payload))
        // Heavy Bass: id 3 (third in the panel), master -4.8 dB (-480: 20 fe), four bands of six bytes each, no empty slots.
        val heavy = frame(s.eqPreset("Heavy Bass")!!.single())
        assertEquals(JieliWire.CUSTOM, heavy.opcode)
        assertEquals("201b0320fe" + "3c00f4011e00" + "c8003efe9600" + "2c0138ff9600" + "f4016aff9600", hex(heavy.payload))
        assertTrue(s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, heavy.bytes())))
        assertEquals("fe0120", hex(frame(s.takeReadBacks().single()).payload))
        // Default id 1, nine bands; Classic id 6, six bands: the length byte follows the preset's own band count.
        val default = hex(frame(s.eqPreset("Default")!!.single()).payload)
        assertTrue(default.startsWith("20390120fe"), default.take(12))
        val classic = hex(frame(s.eqPreset("Classic")!!.single()).payload)
        assertTrue(classic.startsWith("20270620fe"), classic.take(12))
        // Even if the earbuds answer item 22 too (typed bands), the panel without a top-level type list is written as item 20, without types (setEQData's iitType check).
        val both = QcyJieliSession(t13)
        both.start()
        val typed = flatBands.chunked(12).joinToString("") { it + "02" }
        both.receive(answer(JieliWire.CUSTOM, ("224900" + "0000" + typed).hexBytes()))
        assertEquals("20" + "1b" + "0320fe" + "3c00f4011e00" + "c8003efe9600" + "2c0138ff9600" + "f4016aff9600", hex(frame(both.eqPreset("Heavy Bass")!!.single()).payload))
        // A panel with top-level types (H3 Lite, 16758) still writes its typed item 22 with the bands' types.
        val typedPanel = QcyJieliSession(QcyModels.of(16758)!!)
        typedPanel.start()
        val h3Bands = flatBands.chunked(12).joinToString("") { it + "02" }
        typedPanel.receive(answer(JieliWire.CUSTOM, ("224900" + "0000" + h3Bands).hexBytes()))
        val h3 = hex(frame(typedPanel.eqPreset("Heavy Bass")!!.single()).payload)
        assertTrue(h3.startsWith("2249") && h3.endsWith("02"), h3.take(16))
        // The models whose panel has no multi-EQ keep JieLi's attribute 4 only; the newer JieLi models keep their item 22.
        assertTrue(QcyJieliSession(QcyModels.of(6519)!!).start().map(::frame).none { it.opcode == JieliWire.CUSTOM && hex(it.payload) == "fe0120" })
        assertTrue(QcyJieliSession(QcyModels.of(32891)!!).start().map(::frame).none { it.opcode == JieliWire.CUSTOM && hex(it.payload) == "fe0120" })
    }

    /** A hold the panel does not list is offered when the earbuds' own key table reports the hold keys (issue #35: the T13 ANC2's report holds keys 9 and 10). */
    @Test
    fun aHoldTheEarbudsReportIsOfferedEvenWhenThePanelDoesNotListIt() {
        assertFalse("hold" in t13.touch!!.gestures, "the T13 ANC2's panel lists three gestures")
        val s = QcyJieliSession(t13)
        s.start()
        // Triples of earbud, gesture (1 tap, 5 hold) and action: the report's hold keys are 07 on the left and 0a (noise control) on the right.
        val keys = "010101" + "020101" + "010507" + "02050a"
        s.receive(answer(JieliWire.ADV_GET, RcspFrame.ltv(JieliWire.ADV_KEY_SETTINGS, keys.hexBytes())))
        val rows = s.groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>().associate { it.key to it.value }
        assertTrue("touch_hold_left" in rows && "touch_hold_right" in rows, rows.keys.toString())
        assertEquals("noise_control", rows["touch_hold_right"])
        // The write is the key settings attribute with gesture 5, as for the other gestures.
        val write = frame(s.change(SettingChange.Choice("touch_hold_left", "play_pause"))!!.single())
        assertEquals(JieliWire.ADV_SET, write.opcode)
        assertEquals("0402" + "0105" + "01", hex(write.payload))
        assertTrue(s.allowed(GattEnvelope.write(JieliWire.WRITE_SHORT, write.bytes())))
        // Without hold keys in the earbuds' table, no hold row.
        val plain = QcyJieliSession(t13)
        plain.start()
        plain.receive(answer(JieliWire.ADV_GET, RcspFrame.ltv(JieliWire.ADV_KEY_SETTINGS, ("010101" + "020101").hexBytes())))
        assertTrue(plain.groups.flatMap { it.settings }.none { it.key.startsWith("touch_hold") })
    }

    /**
     * Issue #131: a QCY Crossky C50i advertises vendor id 0x9073, which the table lacks, and PairFree opened QCY's own service A001 on it ("no control service"). QCY Audio 1.2.2
     * (`QCYDeviceBean.isJLDevice` and `isNewJL`) tells JieLi's service from QCY's own by the id alone, and the id 0x9073 is the newer JieLi.
     */
    @Test
    fun anAdvertThatTheTableLacksIsToldByTheAppsRule() {
        val data = ByteArray(24)
        data[0] = 0x90.toByte()
        data[1] = 0x73
        data[5] = 80
        data[6] = 81
        val advert = QcyAdvert.parse(data)!!
        assertEquals(0x9073, advert.vendorId)
        assertNull(QcyModels.of(0x9073))
        assertEquals(QcyProtocol.JIELI_CUSTOM, QcyModels.protocolOf(0x9073))
        val control = QcyControl.of(null, advert)
        assertTrue(control is QcyJieliSession)
        assertEquals(JieliWire.SERVICE, control.service)
        // It asks for everything, as for any model it does not know, and in the newer JieLi's way: the settings are QCY's items in the custom command.
        val asked = control.start().map(::frame).filter { it.command && it.opcode == JieliWire.CUSTOM }
            .flatMap { QcyPacket.parse(it.payload).map { entry -> if (entry.item == QcyItem.REQUEST) entry.u8(0) else entry.item } }
        assertTrue(asked.containsAll(listOf(QcyItem.ANC_SETTING, QcyItem.PHONE_INFO, QcyItem.GAME_CONFIG)), asked.toString())
        // QCY's own service for an id of neither family, and the older JieLi's for 0x4Dx7x.
        assertEquals(QcyProtocol.QCY, QcyModels.protocolOf(0x5D40 + 0x1000))
        assertEquals(QcyProtocol.JIELI, QcyModels.protocolOf(0x1B73))
        assertEquals(QcyProtocol.JIELI, QcyModels.protocolOf(0x200))
        assertEquals(QcyProtocol.QCY, QcyModels.protocolOf(null))
    }

    /** Issue #131: the C50i's switches turned on but not off. QCY Audio writes every switch as 01 or 00 (ItemViewSwitch.sendSingleValue), not QCY's older 02, and item 10 is its touch control. */
    @Test
    fun anUnlistedQcyAudioModelWritesZeroForOffAndHasNoSleepMode() {
        val data = ByteArray(24)
        data[0] = 0x90.toByte()
        data[1] = 0x73
        data[5] = 80
        data[6] = 81
        val s = QcyControl.of(null, QcyAdvert.parse(data)!!) as QcyJieliSession
        val ask = frame(s.start().first { frame(it).opcode == JieliWire.CUSTOM && hex(frame(it).payload) == "fe0127" })
        s.receive(answer(JieliWire.CUSTOM, "270101".hexBytes(), sn = ask.sn))
        val sleep = frame(s.start().first { frame(it).opcode == JieliWire.CUSTOM && hex(frame(it).payload) == "fe0110" })
        s.receive(answer(JieliWire.CUSTOM, "100102".hexBytes(), sn = sleep.sn))
        assertTrue(s.groups.flatMap { it.settings }.none { it.key == "sleep_mode" })
        val off = s.change(SettingChange.Toggle("dynamic_eq", false))!!.map { hex(frame(it).payload) }
        assertTrue(off.any { it.endsWith("270100") }, off.toString())
    }

    /** The app's rule, written again here, gives every model of the table the protocol the table holds: the rule is the table's own source, so a model it lacks is told alike. */
    @Test
    fun theAppsRuleAgreesWithEveryModelOfTheTable() {
        for (m in QcyModels.ALL) {
            val id = m.vendorId
            val rule = when {
                (id and 0x8070) == 0x8070 -> QcyProtocol.JIELI_CUSTOM
                (id and 0xF0) == 0x70 || id == 0x200 -> QcyProtocol.JIELI
                else -> QcyProtocol.QCY
            }
            assertEquals(rule, m.protocol, "${m.name} ${m.code}")
        }
    }
}
