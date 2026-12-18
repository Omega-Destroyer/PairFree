package io.github.omegadestroyer.pairfree.protocol.xiaomi

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun <T : Any> assertNotNull(value: T?): T = checkNotNull(value)

/**
 * The frames and answers are the research package's vectors (pull request #296: hardware captures published in creeperkafasi/redmi-buds-linux, MIT, and the app's own
 * builders), the handshake answers are three recorded by that project from real Redmi Buds.
 */
class XiaomiTest {
    private fun hex(text: String): ByteArray = text.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun theHandshakeAnswersMatchTheOnesRecordedFromRealEarbuds() {
        val recorded = listOf(
            "385c2aecb03bfb32af3c54ec18db5c02" to "99a16782b8e05df000099bc2cb3417bf",
            "1afe43fbfaaa3afb29d1e6053c7c9475" to "f011ccd271c9d429d14bd4887d825611",
            "acbb8a57b2d58c8aa24d2fb232cbddb7" to "e696a4c36f460b55ca6f5b8fb0a4c7f8",
        )
        for ((challenge, answer) in recorded) assertArrayEquals(hex(answer), XiaomiAuth.response(hex(challenge)), challenge)
    }

    @Test
    fun framesAreBuiltAsTheAppBuildsThem() {
        assertArrayEquals(hex("fedcbac402000501ffffffffef"), XiaomiFrame.command(4, 0x02, 1, hex("ffffffff")).bytes())
        assertArrayEquals(hex("fedcbac4f30007010007000a000bef"), XiaomiFrame.command(4, 0xF3, 1, hex("0007000a000b")).bytes())
        assertArrayEquals(hex("fedcbac4f200050103000705ef"), XiaomiFrame.command(4, 0xF2, 1, XiaomiItem(7, hex("05")).bytes()).bytes())
        assertArrayEquals(hex("fedcbac408000401020401ef"), XiaomiFrame.command(4, 0x08, 1, hex("020401")).bytes())
        assertArrayEquals(hex("fedcbac15000120101385c2aecb03bfb32af3c54ec18db5c02ef"), XiaomiFrame.command(1, 0x50, 1, hex("01") + hex("385c2aecb03bfb32af3c54ec18db5c02")).bytes())
        assertArrayEquals(hex("fedcbac1510003010100ef"), XiaomiFrame.command(1, 0x51, 1, hex("0100")).bytes())
    }

    @Test
    fun theTargetInfoAnswerGivesNameVersionAndBatteries() {
        val frame = assertNotNull(XiaomiFrame.parse(hex("fedcba04020020000112005265646d692042756473203620506c61790501202220220407e4e432ef")))
        assertEquals(0, frame.status)
        assertEquals(1, frame.sequence)
        val info = XiaomiTargetInfo.parse(frame.body)
        assertEquals("Redmi Buds 6 Play", info.name)
        assertEquals("2.0.2.2.2.0.2.2", info.version)
        val batteries = info.batteries
        assertEquals(100, batteries[0]?.percent)
        assertTrue(batteries[0]?.charging == true)
        assertEquals(100, batteries[1]?.percent)
        assertEquals(50, batteries[2]?.percent)
        assertFalse(batteries[2]?.charging == true)
    }

    @Test
    fun aReadMayArriveInPiecesAndSeveralFramesInOne() {
        val parser = XiaomiParser()
        val whole = hex("fedcba04f30006000103000705ef")
        assertEquals(0, parser.feed(whole.copyOfRange(0, 5)).size)
        val frames = parser.feed(whole.copyOfRange(5, whole.size) + whole)
        assertEquals(2, frames.size)
        val item = XiaomiItem.parse(frames[0].body).single()
        assertEquals(7, item.id)
        assertArrayEquals(hex("05"), item.value)
    }

    @Test
    fun anItemWithoutAValueSaysNothing() {
        assertEquals(0, XiaomiItem.parse(hex("0200 0b")).size)
        assertEquals(listOf(11), XiaomiItem.parse(hex("02000b 04000b0102")).map { it.id })
    }

    private fun answerTo(request: ByteArray, params: ByteArray): ByteArray {
        val frame = assertNotNull(XiaomiFrame.parse(request))
        return XiaomiFrame.answer(frame, params).bytes()
    }

    private fun readyWith(noise: String): XiaomiSession {
        val session = XiaomiSession(XiaomiModels.fromName("Redmi Buds 6"))
        val start = session.start()
        assertEquals(listOf(0x50, 0x51, 0x02, 0xF3), start.map { XiaomiFrame.parse(it)!!.opcode })
        assertTrue(start.all(session::allowed))
        session.feed(answerTo(start[2], hex("0d00 5265646d69 20427564 7320 36") + hex("0407e4e432")))
        val items = XiaomiItem(11, hex(noise)).bytes() + XiaomiItem(37, hex("01")).bytes() + XiaomiItem(47, hex("00")).bytes()
        session.feed(answerTo(start[3], items))
        return session
    }

    @Test
    fun theSessionShowsNoiseControlAndTheSwitchesTheEarbudsAnswer() {
        val session = readyWith("0100")
        assertEquals(1, session.state.number(Command.ANC_MODE))
        val rows = session.groups.flatMap { it.settings }
        assertTrue(rows.any { it is Setting.Choice && it.key == "xiaomi_noise_level" && it.value == "0" })
        assertTrue(rows.any { it is Setting.Toggle && it.key == "xiaomi_auto_noise" && it.on })
        assertTrue(rows.any { it is Setting.Toggle && it.key == "xiaomi_low_latency" && !it.on })
    }

    @Test
    fun aModelWithoutNoiseControlShowsNone() {
        // A model without the item answers with one byte.
        val session = readyWith("00")
        assertNull(session.state.number(Command.ANC_MODE))
        assertTrue(session.groups.flatMap { it.settings }.none { it.key.startsWith("xiaomi_noise") || it.key.startsWith("xiaomi_transparency") })
    }

    @Test
    fun theNoiseModeGoesOutAsTheAppSendsIt() {
        val session = readyWith("0100")
        val out = assertNotNull(session.set(Command.ANC_MODE, 2)).single()
        val frame = assertNotNull(XiaomiFrame.parse(out))
        assertEquals(0x08, frame.opcode)
        assertArrayEquals(hex("020402"), frame.body)
        assertEquals(2, session.state.number(Command.ANC_MODE))
        assertEquals(1, session.takeReadBacks().size)
        assertNull(session.set(Command.ANC_MODE, 3))
    }

    @Test
    fun aLevelIsWrittenOnlyInsideItsMode() {
        val session = readyWith("0100")
        val level = assertNotNull(session.change(SettingChange.Choice("xiaomi_noise_level", "2"))).single()
        assertArrayEquals(XiaomiItem(11, hex("0102")).bytes(), XiaomiFrame.parse(level)!!.body)
        assertNull(session.change(SettingChange.Choice("xiaomi_transparency_level", "1")))
        assertNull(session.change(SettingChange.Choice("xiaomi_noise_level", "3")))
    }

    @Test
    fun aSwitchIsWrittenAsOneByte() {
        val session = readyWith("0100")
        val out = assertNotNull(session.change(SettingChange.Toggle("xiaomi_low_latency", true))).single()
        assertArrayEquals(XiaomiItem(47, hex("01")).bytes(), XiaomiFrame.parse(out)!!.body)
        assertNull(session.change(SettingChange.Toggle("xiaomi_unknown", true)))
    }

    @Test
    fun rebootAndFirmwareUpdateAreNeverAllowed() {
        val session = readyWith("0100")
        for (opcode in listOf(0x03, 0xE1, 0xE2, 0xE3, 0xE4, 0xE5, 0xE6, 0xE7, 0x0A, 0x42)) {
            assertFalse(session.allowed(XiaomiFrame.command(4, opcode, 9).bytes()), "opcode $opcode")
        }
        // An item the session does not know, or a value out of range, does not go out.
        assertFalse(session.allowed(XiaomiFrame.command(4, 0xF2, 9, XiaomiItem(40, hex("00000000")).bytes()).bytes()))
        assertFalse(session.allowed(XiaomiFrame.command(4, 0xF2, 9, XiaomiItem(47, hex("02")).bytes()).bytes()))
        assertFalse(session.allowed(XiaomiFrame.command(4, 0x08, 9, hex("020409")).bytes()))
    }

    @Test
    fun theEarbudsOwnChallengeIsAnsweredAndFollowedByThePairResult() {
        val session = XiaomiSession(null)
        val challenge = hex("385c2aecb03bfb32af3c54ec18db5c02")
        val theirs = XiaomiFrame(0xC1, 0x50, byteArrayOf(7, 1) + challenge).bytes()
        val fed = session.feed(theirs)
        assertEquals(2, fed.now.size)
        val answer = assertNotNull(XiaomiFrame.parse(fed.now[0]))
        assertFalse(answer.isCommand)
        assertEquals(7, answer.sequence)
        assertArrayEquals(hex("01 99a16782b8e05df000099bc2cb3417bf"), answer.body)
        val result = assertNotNull(XiaomiFrame.parse(fed.now[1]))
        assertEquals(0x51, result.opcode)
        assertArrayEquals(hex("0100"), result.body)
    }

    @Test
    fun aChangeTheEarbudsAnnounceIsTakenAndAcknowledged() {
        val session = readyWith("0100")
        val notice = XiaomiFrame(0xC4, 0xF4, byteArrayOf(3) + XiaomiItem(11, hex("0201")).bytes()).bytes()
        val fed = session.feed(notice)
        assertTrue(fed.changed)
        assertEquals(2, session.state.number(Command.ANC_MODE))
        assertEquals(1, fed.now.size)
        assertEquals(0, XiaomiFrame.parse(fed.now[0])!!.status)
    }
}
