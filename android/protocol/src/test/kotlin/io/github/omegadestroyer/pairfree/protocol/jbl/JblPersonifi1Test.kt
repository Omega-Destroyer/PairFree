package io.github.omegadestroyer.pairfree.protocol.jbl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * PersoniFi 1, the Club One's test (docs/jbl/PROTOCOL.md section 4.14): the steps, the bands (worked by hand from `nt/a.java` and `xu/p.java`) and the messages (from
 * `CmdGen`). No Club One has answered any of this.
 */
class JblPersonifi1Test {
    private fun all(level: Float) = JblPersonifi1.TEST_FREQS.associateWith { level }

    private fun JblFrame.text() = bytes().joinToString("") { "%02x".format(it) }

    @Test
    fun theStepsAreTenDbDownThenFiveAfterTheFirstStepUp() {
        val run = JblPersonifi1.Run()
        assertEquals(40f, run.db)
        assertEquals(0.105925372517729, run.volume, 1e-12)
        assertFalse(run.answered)
        assertTrue(run.softer())
        assertEquals(30f, run.db)
        assertEquals(0.105925372517729 * Math.pow(10.0, -0.5), run.volume, 1e-12)
        assertTrue(run.louder())
        assertEquals(35f, run.db)
        assertTrue(run.softer())
        assertEquals(30f, run.db)
        assertTrue(run.answered)
    }

    @Test
    fun theLevelStopsAtMinus20AndTheVolumeAtTheTop() {
        val run = JblPersonifi1.Run()
        repeat(6) { assertTrue(run.softer()) }
        assertEquals(-20f, run.db)
        assertFalse(run.softer())
        assertEquals(-20f, run.db)
        val loud = JblPersonifi1.Run()
        repeat(3) { assertTrue(loud.louder()) }
        assertFalse(loud.louder())
        assertTrue(loud.volume <= 1.0)
    }

    @Test
    fun theRunGoesLeftThenRightAndBackRestoresTheAnswer() {
        val run = JblPersonifi1.Run()
        assertEquals(listOf(1000, 500, 250, 2000, 4000, 6000, 8000, 10000, 12000), run.tones.take(9).map { it.hz })
        assertTrue(run.tones.take(9).all { it.left })
        run.softer()
        run.next()
        assertEquals(500, run.current!!.hz)
        assertEquals(40f, run.db)
        run.back()
        assertEquals(30f, run.db)
        assertTrue(run.answered)
        assertNull(run.curve())
    }

    @Test
    fun aboveThirtyDbNothingIsRaised() {
        assertEquals(0, JblPersonifi1.curve(all(40f), all(40f)).left.size)
    }

    @Test
    fun theFourLargestAreTakenAndEachHalfIsHeldToEightDb() {
        // 20 dB everywhere: 6.8 dB for 1, 2, 4, 6, 8, 10 and 12 kHz; ties go to the higher frequency, so the four are 12, 10, 8 and 6 kHz, 27.2 dB in all, scaled to 8.
        val c = JblPersonifi1.curve(all(20f), all(20f))
        assertEquals(listOf(12000.0, 10000.0, 8000.0, 6000.0), c.left.map { it.freq })
        c.left.forEach {
            assertEquals(2.0, it.gain, 1e-5)
            assertEquals(1, it.type)
            assertEquals(1.0, it.q, 0.0)
        }
        assertTrue(c.right.isEmpty())
        assertEquals(0.0, c.master, 0.0)
    }

    @Test
    fun theLowerEarCountsAndTheLowHalfGoesFirst() {
        val left = all(0f) + mapOf(1000 to 30f, 2000 to 10f, 12000 to 20f)
        val right = all(0f) + mapOf(1000 to 30f, 2000 to 25f, 12000 to 20f, 8000 to 30f)
        val c = JblPersonifi1.curve(left, right)
        // 1 kHz 10.2 and 2 kHz 3.4 (the left ear's lower level) add to 13.6 and are scaled by 8 / 13.6; 12 kHz 6.8 stays under 8. 8 kHz is heard at 0 by the left.
        assertEquals(listOf(1000.0, 2000.0, 12000.0), c.left.map { it.freq })
        assertEquals(6.0, c.left[0].gain, 1e-5)
        assertEquals(2.0, c.left[1].gain, 1e-5)
        assertEquals(6.0, c.left[2].gain, 1e-5)
    }

    @Test
    fun theClubOnesMessagesAreTheTestModesAndTheOutputLevel() {
        val model = JblModels.ALL.first { it.name == "JBL CLUB ONE" }
        val s = JblSession(model)
        assertTrue(s.personifiVersion1)
        s.personifiBegin()
        assertEquals(listOf("aa4703010100"), s.takeEqWrite().map { it.text() })
        s.personifiVolume(true, 0.5f)
        assertEquals(listOf("aa4a0a010000003f0000000000"), s.takeEqWrite().map { it.text() })
        s.personifiVolume(false, 1f)
        assertEquals(listOf("aa4a0a0000000000010000803f"), s.takeEqWrite().map { it.text() })
        s.personifiEnd()
        assertEquals(listOf("aa4703000000"), s.takeEqWrite().map { it.text() })
    }

    @Test
    fun theResultGoesAsTheClubOnesEqInPersoniFisCategoryAndTurnsItOn() {
        val s = JblSession(JblModels.ALL.first { it.name == "JBL CLUB ONE" })
        assertTrue(s.personifiApply(JblPersonifi1.curve(all(20f), all(20f))))
        val frames = s.takeEqWrite().map { it.text() }
        assertEquals("aa4703010200", frames.last())
        assertTrue(frames.size > 2)
    }

    @Test
    fun aTuningGoesBeforeTheTestsBandsAndEveryGainIsHeldToSixDb() {
        val test = JblPersonifi1.curve(all(20f), all(20f))
        val tuned = JblPersonifi1.tuned(test, JblPersonifi1Tuning.Preference.MARTIN_GARRIX)
        assertEquals(6 + test.left.size, tuned.left.size)
        assertEquals(124.5, tuned.left.first().freq)
        // Martin Garrix's 11817 Hz band is -9.9 dB in the app's table.
        assertEquals(-6.0, tuned.left[5].gain)
        assertEquals(test.left.map { it.freq }, tuned.left.drop(6).map { it.freq })
        assertEquals(test.left.size, JblPersonifi1.tuned(test, JblPersonifi1Tuning.Preference.NONE).left.size)
        // Flat sliders are no tuning; any one of them brings all six.
        assertEquals(test.left.size, JblPersonifi1.tuned(test, JblPersonifi1Tuning.Preference.OWN, List(6) { 0f }).left.size)
        val own = JblPersonifi1.tuned(test, JblPersonifi1Tuning.Preference.OWN, listOf(2f, 0f, 0f, 0f, 0f, 0f)).left.take(6)
        assertEquals(listOf(64.0, 200.0, 600.0, 1800.0, 5600.0, 12000.0), own.map { it.freq })
        assertEquals(listOf(0.45, 0.5, 0.5, 0.5, 0.5, 0.5), own.map { it.q })
    }

    @Test
    fun theAgeAndGenderGiveOneBandWithinTheTablesAges() {
        val young = JblPersonifi1.profile(5, false).left.single()
        assertEquals(12000.0, young.freq)
        assertEquals(0.038947, young.gain)
        val old = JblPersonifi1.profile(99, false).left.single()
        assertEquals(2000.0, old.freq)
        assertEquals(8.0, old.gain)
    }
}
