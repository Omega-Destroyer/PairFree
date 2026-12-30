package io.github.omegadestroyer.pairfree.protocol.ugreen

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.qcy.RcspFrame
import io.github.omegadestroyer.pairfree.protocol.qcy.RcspParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Frames checked against the Studio Max2 (HP205) hardware probes recorded in docs/ugreen/PROTOCOL.md section 2. */
class UgreenLegacySoundControlsTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun bytes(text: String): ByteArray =
        text.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun frame(data: ByteArray): RcspFrame = RcspParser().feed(data).single()

    private fun answer(opcode: Int, payload: ByteArray = ByteArray(0), sn: Int = 0, status: Int = 0): ByteArray =
        RcspFrame(command = false, wantsAnswer = false, opcode = opcode, sn = sn, payload = payload, status = status).bytes()

    private fun eqPayload(mode: Int, gains: List<Int>): ByteArray =
        byteArrayOf(0xFF.toByte()) + RcspFrame.ltv(4, byteArrayOf(mode.toByte()) + gains.map { it.toByte() }.toByteArray())

    private fun session(model: String = "UGREEN Studio Max2") = UgreenLegacyJieliSession(model)

    private fun UgreenLegacyJieliSession.receive(data: ByteArray): Boolean = feed(data).changed

    private fun allRows(session: UgreenLegacyJieliSession): Map<String, Setting> =
        session.groups.flatMap { it.settings }.associateBy { it.key }

    @Test
    fun theStartAndPollReads() {
        val talk = session()
        val start = talk.start().map(::frame)
        assertEquals(4, start.size)
        assertEquals(0x03, start[0].opcode)
        assertEquals("0000002000", hex(start[0].payload))
        assertEquals(0x07, start[1].opcode)
        assertEquals("ff00000010", hex(start[1].payload))
        assertEquals(0xC1, start[2].opcode)
        assertEquals("00000001", hex(start[2].payload))
        assertEquals(0xC1, start[3].opcode)
        assertEquals("00000004", hex(start[3].payload))
        assertTrue(start.all { talk.allowed(it.bytes()) })
        val poll = talk.poll().map(::frame).single()
        assertEquals(0xC1, poll.opcode)
        assertEquals("00000001", hex(poll.payload))
        assertTrue(talk.allowed(poll.bytes()))
        assertFalse(talk.eqKnown)
        assertNull(talk.eqReport)
    }

    @Test
    fun theEqIsReadAndNotified() {
        val talk = session()
        val natural = List(10) { 0 }
        assertTrue(talk.receive(answer(0x07, eqPayload(0, natural))))
        assertTrue(talk.eqKnown)
        assertEquals(listOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000), talk.eqBandsHz)
        assertEquals(12, talk.eqRangeDb)
        assertEquals(listOf("Natural", "Rock", "Pop", "Classical", "Jazz", "Country"), talk.eqPresetNames)
        val report = talk.eqReport!!
        assertEquals("Natural", report.preset)
        assertEquals(natural, report.gains)
        assertEquals(natural.map(Int::toDouble), report.gainsDb)
        assertEquals(natural.map(Int::toDouble), talk.eqPresetGains["Natural"])
        assertTrue(talk.eqConfirmed)
        assertFalse(session("UGREEN HiTune Max2").eqConfirmed)
        assertFalse(talk.eqRestoresOnConnect)
        assertTrue(talk.eqReportsCustom)
        assertTrue(talk.eqReportsState)

        // Attribute 4 as the earbuds' SYS_INFO_AUTO_UPDATE notification (opcode 09), flags 0x80, wants no answer.
        val rock = listOf(-2, 0, 2, 4, -2, -2, 0, 0, 4, 4)
        val notify = RcspFrame(command = true, wantsAnswer = false, opcode = 0x09, sn = 1, payload = eqPayload(1, rock))
        val fed = talk.feed(notify.bytes())
        assertTrue(fed.changed)
        assertEquals("Rock", talk.eqReport!!.preset)
        assertEquals(rock, talk.eqReport!!.gains)
        assertEquals(rock.map(Int::toDouble), talk.eqPresetGains["Rock"])

        // A dynamic curve, an unknown mode and a wrong length are ignored.
        assertFalse(talk.feed(answer(0x07, eqPayload(0x80, natural))).changed)
        assertEquals("Rock", talk.eqReport!!.preset)
        assertFalse(talk.feed(answer(0x07, eqPayload(7, natural))).changed)
        val short = byteArrayOf(0xFF.toByte()) + RcspFrame.ltv(4, byteArrayOf(0) + ByteArray(9))
        assertFalse(talk.feed(answer(0x07, short)).changed)
        assertEquals(rock, talk.eqReport!!.gains)
    }

    @Test
    fun presetsAndTheCustomCurveAreWritten() {
        val talk = session()
        talk.receive(answer(0x07, eqPayload(0, List(10) { 0 })))
        val pop = listOf(3, 1, 0, -2, -4, -4, -2, 0, 1, 2)
        val preset = frame(talk.eqPresetFrames("Pop")!!.single())
        assertEquals(0x08, preset.opcode)
        assertEquals("ff0c0402" + "030100fefcfcfe000102", hex(preset.payload))
        assertTrue(talk.allowed(preset.bytes()))
        assertEquals("Pop", talk.eqReport!!.preset)
        assertEquals(pop, talk.eqReport!!.gains)
        // The read-back goes out after the write.
        val back = frame(talk.takeReadBacks().single())
        assertEquals(0x07, back.opcode)
        assertEquals("ff00000010", hex(back.payload))
        assertTrue(talk.allowed(back.bytes()))
        assertTrue(talk.takeReadBacks().isEmpty())

        // Mode 6 is the custom curve; the preset list keeps the six named modes only and the report carries no preset name.
        val own = listOf(6, 6, 4, 2, 0, 0, 0, -1, -2, -3)
        val custom = frame(talk.eqCustomFrames(own)!!.single())
        assertEquals(0x08, custom.opcode)
        assertEquals("ff0c0406" + "06060402000000fffefd", hex(custom.payload))
        assertTrue(talk.allowed(custom.bytes()))
        assertNull(talk.eqReport!!.preset)
        assertEquals(own, talk.eqReport!!.gains)
        assertTrue(talk.eqPresetNames.none { it == "Custom" })
        assertEquals("ff00000010", hex(frame(talk.takeReadBacks().single()).payload))

        // Whole signed bytes on the wire; values past the wire range are clipped.
        val clipped = talk.eqCustomFrames(listOf(200, -200, 0, 0, 0, 0, 0, 0, 0, 13))!!.single()
        assertEquals(listOf(127, -128, 0, 0, 0, 0, 0, 0, 0, 13), talk.eqReport!!.gains)
        assertTrue(talk.allowed(clipped))
        assertEquals("7f80", hex(frame(clipped).payload).substring(8, 12))
        assertNull(talk.eqCustomFrames(List(9) { 0 }))
        assertNull(talk.eqPresetFrames("Custom"))
        assertNull(talk.eqPresetFrames("Loud"))
    }

    @Test
    fun buttonsAreReadWrittenAndBackedUp() {
        val talk = session()
        val attrs = RcspFrame.ltv(2, "010105020105010206020206".toBytes())
        assertTrue(talk.receive(answer(0xC1, attrs)))
        val group = talk.groups.single()
        assertEquals("ugreen_physical_keys", group.key)
        assertEquals(SettingTab.CONTROLS, group.tab)
        val found = allRows(talk)
        assertEquals(4, found.size)
        fun value(key: String) = (found[key] as Setting.Choice).value
        assertEquals("play_pause", value("ugreen_jieli_key_1_single"))
        assertEquals("answer", value("ugreen_jieli_key_1_double"))
        assertEquals("play_pause", value("ugreen_jieli_key_2_single"))
        assertEquals("answer", value("ugreen_jieli_key_2_double"))
        assertEquals(
            listOf("none", "previous", "next", "play_pause", "answer", "hang_up", "call_back", "volume_up", "volume_down", "take_photo"),
            (found["ugreen_jieli_key_1_single"] as Setting.Choice).options,
        )

        val write = frame(talk.change(SettingChange.Choice("ugreen_jieli_key_1_single", "hang_up"))!!.single())
        assertEquals(0xC0, write.opcode)
        assertEquals("0402010107", hex(write.payload))
        assertTrue(talk.allowed(write.bytes()))
        assertEquals("hang_up", (allRows(talk)["ugreen_jieli_key_1_single"] as Setting.Choice).value)
        val back = frame(talk.takeReadBacks().single())
        assertEquals(0xC1, back.opcode)
        assertEquals("00000004", hex(back.payload))
        assertTrue(talk.allowed(back.bytes()))

        assertNull(talk.change(SettingChange.Choice("ugreen_jieli_key_1_single", "bogus")))
        assertNull(talk.change(SettingChange.Choice("ugreen_touch_1_single", "hang_up")))
        assertNull(talk.change(SettingChange.Toggle("ugreen_jieli_key_1_single", true)))
    }

    @Test
    fun theEarbudsButtonNotificationIsAnsweredAndReRead() {
        val talk = session()
        val ask = RcspFrame(command = true, wantsAnswer = true, opcode = 0xC4, sn = 7, payload = byteArrayOf(0))
        val fed = talk.feed(ask.bytes())
        val out = talk.takeOutbox().map(::frame)
        assertEquals(2, out.size)
        assertEquals(0xC4, out[0].opcode)
        assertFalse(out[0].command)
        assertEquals(0, out[0].status)
        assertEquals(7, out[0].sn)
        assertEquals(hex(RcspFrame.answer(ask).bytes()), hex(out[0].bytes()))
        assertEquals(0xC1, out[1].opcode)
        assertEquals("00000004", hex(out[1].payload))
        assertTrue(talk.allowed(out[0].bytes()))
        assertTrue(talk.allowed(out[1].bytes()))
        // A notification that wants no answer still asks for the key settings again.
        val silent = RcspFrame(command = true, wantsAnswer = false, opcode = 0xC4, sn = 8)
        talk.feed(silent.bytes())
        val again = talk.takeOutbox().map(::frame)
        assertEquals(1, again.size)
        assertEquals(0xC1, again[0].opcode)
    }

    @Test
    fun onlyTheKnownReadsWritesAndAnswersPass() {
        val talk = session()
        assertTrue(talk.allowed(answer(0x03)))
        assertFalse(talk.allowed(answer(0x03, byteArrayOf(1))))
        assertFalse(talk.allowed(answer(0x03, status = 1)))
        assertFalse(talk.allowed(RcspFrame(false, true, 0x03, 0).bytes()))

        assertFalse(talk.allowed(RcspFrame(true, true, 0x03, 0, byteArrayOf(1)).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0x07, 0, bytes("ff00000001")).bytes()))
        assertTrue(talk.allowed(RcspFrame(true, true, 0x07, 0, bytes("ff00000010")).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0x07, 0, bytes("ff00000011")).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0xC1, 0, bytes("00000002")).bytes()))

        val good = RcspFrame(true, true, 0x08, 0, eqPayload(6, List(10) { 0 })).bytes()
        assertTrue(talk.allowed(good))
        assertFalse(talk.allowed(RcspFrame(true, true, 0x08, 0, eqPayload(7, List(10) { 0 })).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0x08, 0, eqPayload(0x80, List(10) { 0 })).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0x08, 0, byteArrayOf(0xFF.toByte()) + RcspFrame.ltv(4, ByteArray(10))).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0x08, 0, bytes("ff") + RcspFrame.ltv(4, ByteArray(11)) + RcspFrame.ltv(5, ByteArray(1))).bytes()))

        val key = RcspFrame(true, true, 0xC0, 0, bytes("0402010105")).bytes()
        assertTrue(talk.allowed(key))
        assertFalse(talk.allowed(RcspFrame(true, true, 0xC0, 0, bytes("0402010105") + bytes("0402010106")).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0xC0, 0, bytes("0402030105")).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0xC0, 0, bytes("0402010505")).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0xC0, 0, bytes("0402010163")).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0xC0, 0, bytes("03020105")).bytes()))
        assertFalse(talk.allowed(RcspFrame(true, true, 0xEE, 0).bytes()))
    }
}

private fun String.toBytes(): ByteArray =
    replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
