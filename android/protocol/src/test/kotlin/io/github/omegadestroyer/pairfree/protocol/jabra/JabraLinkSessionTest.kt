package io.github.omegadestroyer.pairfree.protocol.jabra

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Link 390 dongle (docs/jabra/PROTOCOL.md). The replies are those a Link 390 (3.3.16) with an Evolve2 55 (1.6.3) gave. */
class JabraLinkSessionTest {
    private fun hex(text: String) = text.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    /** What each read is answered with, by address, main and subcommand (and the ambience selector): the bytes after the subcommand. */
    private val dongle = mapOf(
        "01 02 03" to "06 33 2e 33 2e 31 36", "04 02 11" to "f5 24", "04 02 03" to "05 31 2e 36 2e 33", "04 12 02" to "14 31 0e df",
        "04 13 be 00" to "05 00 00 01 01 00", "04 13 be 01" to "01", "04 13 be 02" to "00", "04 13 be 03" to "00", "04 13 be 04" to "01", "04 13 bf" to "02 02 00",
        "04 13 7d 00" to "05 00 00 1e 00 b4 00 00 06 c2 18 02 ee 00 00 06 76 18 0b b8 00 00 06 29 18 2e e0 00 00 06 3d 28 59 10 00 00 08 28", "04 13 7e" to "00",
    )

    private fun hexOf(bytes: ByteArray) = bytes.joinToString(" ") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /** The report the dongle sends back for [report]: the answer, or the refusal it gave to what it does not know. */
    private fun reply(report: ByteArray, answers: Map<String, String> = dongle): ByteArray {
        val r = hexOf(report.copyOfRange(5, report.size))
        val address = hexOf(report.copyOfRange(1, 2))
        val body = answers["$address $r"]
        val tail = if (body != null) hex(r.take(5) + " " + body) else hex("fe f5 " + hexOf(report.copyOfRange(1, 7)))
        return (byteArrayOf(5, report[2], report[1], report[3], (0xC0 or (4 + tail.size)).toByte()) + tail).copyOf(64)
    }

    /** Sends everything the talk wants out and answers it, as the conversation does. Returns what went out. */
    private fun JabraLinkSession.talk(first: List<JabraPacket>, answers: Map<String, String> = dongle): List<JabraPacket> {
        val queue = ArrayDeque(first)
        val sent = mutableListOf<JabraPacket>()
        while (queue.isNotEmpty()) {
            val p = queue.removeFirst()
            if (!allowed(p)) continue
            sent += p
            val got = feed(reply(bytes(p), answers))
            assertTrue(got.answers.any { answers(p, it) }, "$p")
            queue += takeOutbox()
        }
        return sent
    }

    private fun JabraLinkSession.headsetRow() = (groups.first().settings.first() as Setting.Information).value

    private val silent = dongle.filterKeys { it.startsWith("01") }

    @Test
    fun theHeadsetBehindTheDongleGetsItsOwnSettings() {
        val s = JabraLinkSession()
        val sent = s.talk(s.start())
        assertEquals("Jabra Evolve2 55", s.headset?.model?.name)
        assertEquals("Jabra Evolve2 55", s.headsetRow())
        assertEquals("3.3.16", s.state.firmware?.version)
        assertEquals("1.6.3", s.headset?.firmware)
        assertEquals(49, s.state.battery(Command.BATTERY_LEFT)?.percent)
        assertEquals("off", Command.ANC_MODE.labels[s.state.number(Command.ANC_MODE)])
        assertEquals(listOf(60, 250, 1000, 4000, 7600), s.headset?.eqBandsHz)
        assertTrue(sent.none { it.isWrite })
    }

    /** The dongle refused packets from the phone's address 9, and took those from 0. */
    @Test
    fun aReportIsOnePacketFromTheComputersAddress() {
        assertArrayEquals(hex("05 01 00 fc 46 02 03"), JabraLinkSession().run { bytes(start().first()) })
        val s = JabraLinkSession()
        s.talk(s.start())
        val anc = s.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key)!!.single()
        assertTrue(s.allowed(anc))
        val report = s.bytes(anc)
        assertEquals("05 04 00", hexOf(report.copyOf(3)))
        assertEquals("88 13 be 01 04", hexOf(report.copyOfRange(4, 9)))
    }

    @Test
    fun answersToOtherProgramsDoNotCount() {
        val s = JabraLinkSession()
        s.talk(s.start())
        // Jabra Direct, say, asks the same dongle, and every program sees the answers.
        assertFalse(s.feed(hex("05 00 04 f0 ca 12 02 14 05 0e df").copyOf(64)).changed)
        assertEquals(49, s.state.battery(Command.BATTERY_LEFT)?.percent)
    }

    @Test
    fun aHeadsetComesGoesAndChanges() {
        val s = JabraLinkSession()
        s.talk(s.start(), silent)
        assertNull(s.headset)
        assertEquals("none", s.headsetRow())
        assertNull(s.set(Command.ANC_MODE, 1))

        s.talk(s.poll())
        assertNotNull(s.headset)

        // One silent poll asks again, the second says the headset is gone; what it still had waiting is not sent.
        val look = s.poll().first()
        s.bytes(look)
        assertFalse(s.unanswered(look))
        val again = s.takeOutbox().single()
        s.bytes(again)
        val battery = s.headset!!.poll().single()
        assertTrue(s.unanswered(again))
        assertEquals("none", s.headsetRow())
        assertFalse(s.allowed(battery))
        assertNull(s.state.battery(Command.BATTERY_LEFT))

        s.talk(s.poll(), dongle + ("04 02 11" to "ff 7f"))
        assertNull(s.headset)
        assertEquals("unknown", s.headsetRow())
    }

    @Test
    fun brokenReportsAreDropped() {
        val s = JabraLinkSession()
        for (bad in listOf("05", "04 00 01 fc cd 02 03 06", "05 00 01 fc ff 02 03 06", "05 00 01 fc c0 02 03 06")) assertFalse(s.feed(hex(bad)).changed, bad)
    }
}
