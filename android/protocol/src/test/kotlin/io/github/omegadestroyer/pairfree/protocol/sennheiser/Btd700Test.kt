package io.github.omegadestroyer.pairfree.protocol.sennheiser

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

/** The BTD 700 dongle (docs/sennheiser/PROTOCOL.md section 8), on answers made up from the protocol notes; no dongle took part. */
class Btd700Test {
    private fun hex(text: String) = text.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    private fun Btd700Session.answer(command: String, data: String) = feed(hex("34 FF $command ${data.split(" ").size.toString(16)} $data").copyOf(64))

    private fun session(mode: String = "00 03 01", link: String = "03") = Btd700Session().apply {
        answer("01", mode)
        answer("06", link)
        answer("07", "01")
        answer("03", "07 00")
        answer("05", "04 00")
        answer("08", "02 02")
        answer("09", "01 01 01")
        answer("0d", "54 65 73 74 00")
        answer("12", "03 11 00")
    }

    private fun Btd700Session.row(key: String): Setting? = groups.flatMap { it.settings }.firstOrNull { it.key == key }

    private fun Btd700Session.sent(key: String, option: String) = change(SettingChange.Choice(key, option))

    @Test
    fun aPlayingConnectionIsRead() {
        val s = session()
        assertEquals("3.17.0", s.firmware)
        assertEquals(Setting.Information(Btd700Session.KEY_LINK, "audio"), s.row(Btd700Session.KEY_LINK))
        assertEquals(Setting.Choice(Btd700Session.KEY_MODE, "standard", listOf("standard", "gaming", "broadcast")), s.row(Btd700Session.KEY_MODE))
        assertEquals(Setting.Choice(Btd700Session.KEY_CODEC, "aptX Adaptive", listOf("SBC", "aptX", "aptX Adaptive")), s.row(Btd700Session.KEY_CODEC))
        assertEquals(Setting.Information(Btd700Session.KEY_QUALITY, "24 bit, 48 kHz"), s.row(Btd700Session.KEY_QUALITY))
        assertEquals(Setting.Text(Btd700Session.KEY_NAME, "Test", 32), s.row(Btd700Session.KEY_NAME))
    }

    @Test
    fun onlyFittingChangesAreOffered() {
        val away = session(link = "01")
        assertEquals(listOf("standard", "broadcast"), (away.row(Btd700Session.KEY_MODE) as Setting.Choice).options)
        assertNull(away.row(Btd700Session.KEY_CODEC))
        assertNull(away.sent(Btd700Session.KEY_MODE, "gaming"))
        assertNull(away.sent(Btd700Session.KEY_CODEC, "SBC"))
        assertTrue(session(mode = "01 03 01").row(Btd700Session.KEY_CODEC) is Setting.Information)
        assertNull(session().sent(Btd700Session.KEY_CODEC, "LC3"))
    }

    @Test
    fun changesBecomeTheDonglesCommands() {
        val s = session(mode = "00 01 01")
        assertArrayEquals(hex("34 FE 02 02 01 01"), s.sent(Btd700Session.KEY_MODE, "gaming")!!.single())
        assertArrayEquals(hex("34 FE 02 02 02 02"), s.sent(Btd700Session.KEY_MODE, "broadcast")!!.single())
        assertArrayEquals(hex("34 FE 04 02 02 00"), s.sent(Btd700Session.KEY_CODEC, "aptX")!!.single())
        assertArrayEquals(hex("34 FE 0A 03 01 02 01"), s.sent(Btd700Session.KEY_BROADCAST_QUALITY, "high")!!.single())
        assertArrayEquals(hex("34 FE 0A 03 01 01 00"), s.change(SettingChange.Toggle(Btd700Session.KEY_ENCRYPTED, false))!!.single())
        assertArrayEquals(hex("34 FE 0E 05 48 61 75 73 00"), s.sent(Btd700Session.KEY_NAME, "Haus")!!.single())
        assertArrayEquals(hex("34 FE 0C 04 61 62 63 64"), s.sent(Btd700Session.KEY_CODE, "abcd")!!.single())
        assertNull(s.sent(Btd700Session.KEY_NAME, "abc"))
        assertNull(s.sent(Btd700Session.KEY_CODE, "ä".repeat(9)))
        assertEquals(8, s.takeReadBacks().size)
    }

    /** Broadcast runs over LE Audio alone; going back to Standard restores the transports used before it. */
    @Test
    fun broadcastDoesNotReplaceTheTransportChoice() {
        val s = session(mode = "00 01 01")
        s.answer("01", "02 02 00")
        assertArrayEquals(hex("34 FE 02 02 00 01"), s.sent(Btd700Session.KEY_MODE, "standard")!!.single())
    }

    @Test
    fun severalReportedChangesMeanOneRoundOfReads() {
        val s = session()
        val event = hex("34 FC 06 01 03").copyOf(64)
        s.feed(event)
        assertEquals(8, s.takeOutbox().size)
        s.feed(event)
        assertEquals(0, s.takeOutbox().size)
        s.answer("0d", "54 65 73 74 00")
        s.feed(event)
        assertEquals(8, s.takeOutbox().size)
    }

    @Test
    fun brokenReportsAndForbiddenCommandsAreRefused() {
        val s = Btd700Session()
        assertTrue(s.feed(hex("34 FF 06 09 03")).answers.isEmpty())
        assertTrue(s.feed(hex("35 FF 06 01 03")).answers.isEmpty())
        assertTrue(s.groups.isEmpty())
        assertFalse(s.allowed(hex("34 FE 13 00")))
        assertTrue(s.start().all(s::allowed))
    }

    /** The stored code is never asked for, and neither it nor the broadcast's name is in the report. */
    @Test
    fun theReportHoldsNoNameAndNoCode() {
        assertTrue(session().start().none { it[2].toInt() == 0x0B })
        assertEquals(setOf("01", "03", "05", "06", "07", "08", "09", "12"), session().replies.keys)
    }
}
