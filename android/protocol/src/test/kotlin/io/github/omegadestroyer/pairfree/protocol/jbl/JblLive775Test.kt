package io.github.omegadestroyer.pairfree.protocol.jbl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * PersoniFi 2.0 (docs/jbl/PROTOCOL.md section 4.14): the Live 775NC's hearing test, from issues #401 and #402 (a Live 775NC on firmware 1.4.0, PairFree 0.24.1 against JBL Headphones 5.38.2)
 * and the 5.37.10 wizard `uj.k`, which tests with a file number (A1 id 4) and never writes a side or a frequency.
 */
class JblLive775Test {
    private fun v2() = JblPersonifiMode(p4 = false, fileTones = true)
    private fun v3() = JblPersonifiMode(p4 = false)
    private fun List<JblFrame>.wire() = joinToString(" ") { f -> f.bytes().joinToString("") { "%02x".format(it) } }

    /** The payload of a received A1 frame from the user's trace (`aaa1`, the length, the payload). */
    private fun rx(hex: String): ByteArray = hex.removePrefix("aaa1").drop(2).chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun theLive775IsPersoniFi2() {
        val model = JblModels.ALL.first { 0x2124 in it.pids }
        assertEquals(2, model.personifiVersion)
        val v2 = JblModels.ALL.filter { it.personifiVersion == 2 }
        assertEquals(
            setOf("JBL TOUR ONE M2", "JBL LIVE FLEX", "JBL TOUR PRO 2", "JBL Live 670NC", "JBL Live 770NC", "JBL Live 675NC", "JBL Live 775NC"),
            v2.map { it.name }.toSet(),
        )
        assertTrue(v2.all { it.family == JblModel.Family.DIRECT })
        // The Club One is a PersoniFi 1 product (its card opens gn.i0.J, not the 2.0 or 3.0 wizard).
        assertEquals(1, JblModels.ALL.first { it.name == "JBL CLUB ONE" }.personifiVersion)
    }

    @Test fun theTestStartsAsTheOfficialAppStartsIt() {
        // The official trace: `aaa103000201` only (no setup flow), the answer `aaa103020201`.
        val mode = v2()
        assertEquals("aaa103000201", mode.begin().wire())
        mode.reply(rx("aaa103020201"))
        assertEquals(1, mode.testStatus)
        assertNull(mode.confirmedHz)
    }

    @Test fun aToneIsAFileNumberNotASideAndAFrequency() {
        val mode = v2()
        mode.begin()
        // 1 kHz is the third file, followed by a status read. PairFree 0.24.1 sent `aaa10800050106e8030000` here, and the headset answered with its flow at 0 (the trace of #401).
        assertEquals("aaa103000403 aaa10101", mode.tone(true, 1000).wire())
        assertEquals("aaa103000401 aaa10101", mode.tone(false, 250).wire())
        assertEquals("aaa103000409 aaa10101", mode.tone(true, 12000).wire())
    }

    @Test fun theFileNumberInTheAnswerMakesTheToneReady() {
        val mode = v2()
        mode.begin()
        mode.tone(true, 1000)
        assertNull(mode.confirmedHz)
        mode.reply(rx("aaa10302 0403".replace(" ", "")))
        assertEquals(1000, mode.confirmedHz)
        mode.tone(true, 500)
        assertNull(mode.confirmedHz)
    }

    @Test fun theStatusAnswerAfterTheWriteMakesTheToneReadyWhenNoFileComes() {
        // The user's trace: the headset answered with its flow (`aaa103020300`), the test status (`aaa103020201`) and the profile (`aaa1050201010201`), and never a frequency or a file.
        val mode = v2()
        mode.begin()
        mode.reply(rx("aaa103020201"))
        mode.tone(true, 1000)
        mode.reply(rx("aaa103020300"))
        assertNull(mode.confirmedHz)
        mode.reply(rx("aaa1050201010201"))
        assertEquals(1000, mode.confirmedHz)
    }

    @Test fun anEndedTestIsNotReady() {
        for (status in listOf(0, 3, 4)) {
            val mode = v2()
            mode.begin()
            mode.tone(true, 1000)
            mode.reply(byteArrayOf(2, 2, status.toByte()))
            assertEquals(status, mode.testStatus)
            assertNull(mode.confirmedHz)
            // A late answer does not count for a tone that was not asked for again.
            mode.reply(rx("aaa103020201"))
            assertNull(mode.confirmedHz)
        }
    }

    @Test fun aFrequencyEchoIsNotWaitedFor() {
        val mode = v2()
        mode.begin()
        mode.tone(true, 1000)
        mode.reply(byteArrayOf(2, 6, -24, 3, 0, 0))
        assertNull(mode.confirmedHz)
    }

    @Test fun theEndWritesOnlyTheTestMode() {
        assertEquals("aaa103000200", v2().end().wire())
    }

    @Test fun protocolThreeStillWaitsForTheFrequency() {
        val mode = v3()
        assertEquals("aaa1050002010301", mode.begin().wire())
        assertEquals("aaa10800050106e8030000", mode.tone(true, 1000).wire())
        mode.reply(rx("aaa103020201"))
        assertNull(mode.confirmedHz)
        mode.reply(byteArrayOf(2, 6, -24, 3, 0, 0))
        assertEquals(1000, mode.confirmedHz)
        assertEquals("aaa1050002000300", mode.end().wire())
    }

    @Test fun thePersoniFi2WizardHasNoExtraTones() {
        val run = JblPersonifiRun(openFit = false, extraTones = false)
        // 1 kHz heard to the end and 500 Hz at once are more than 20 dB apart, which the 3.0 wizard answers with a 750 Hz tone.
        repeat(2) { run.heard(14); run.heard(1) }
        assertFalse(run.tones.any { it.hz == 750 })
        val v3 = JblPersonifiRun()
        v3.heard(14)
        v3.heard(1)
        assertTrue(v3.tones.any { it.hz == 750 })
    }
}
