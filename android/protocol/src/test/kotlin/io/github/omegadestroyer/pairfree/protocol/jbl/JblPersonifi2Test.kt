package io.github.omegadestroyer.pairfree.protocol.jbl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * PersoniFi 2.0's own curve (docs/jbl/PROTOCOL.md section 4.14), worked by hand from the tables and formulas of JBL Headphones 5.37.10 (`gj/a.java`, `gj/b.java`, `fj/b.java`,
 * `uj/k.java` `k2`). No JBL earbuds have answered it.
 */
class JblPersonifi2Test {
    private fun all(level: Float) = JblPersonifi2.TEST_FREQS.associateWith { level }

    private fun JblPersonifi.Band.same(type: Int, gain: Double, freq: Int, q: Double) {
        assertEquals(type, this.type)
        assertEquals(gain, this.gain, 1e-5)
        assertEquals(freq.toDouble(), this.freq, 0.0)
        assertEquals(q, this.q, 0.0)
    }

    @Test
    fun aQuietEarGainsOnlyWhereTheLevelIsAboveTheReference() {
        val c = JblPersonifi2.curve(all(10f), all(10f))
        assertEquals(9, c.left.size)
        assertEquals(9, c.right.size)
        // Only 12 kHz (reference 5) is above its reference: (10 - 5) x 0.6 = 3, a high shelf with Q 1.
        for (ear in listOf(c.left, c.right)) {
            ear.take(8).forEach { assertEquals(0.0, it.gain, 1e-9) }
            ear[8].same(2, 3.0, 12000, 1.0)
        }
    }

    @Test
    fun theSmallestMarginOverBothEarsIsTakenOffExceptAt6And8kHz() {
        val c = JblPersonifi2.curve(all(40f), all(40f))
        // Margins 20, 30, 30, 25, 30, 20, 20, 30, 35: the smallest, 20, comes off every band but 6 and 8 kHz.
        val gains = listOf(0.0, 6.0, 6.0, 3.0, 6.0, 9.0, 9.0, 6.0, 9.0)
        val qs = listOf(1.0, 2.0, 2.0, 2.0, 3.0, 4.0, 5.0, 6.0, 1.0)
        val types = listOf(0, 1, 1, 1, 1, 1, 1, 1, 2)
        for (ear in listOf(c.left, c.right)) {
            for (i in 0 until 9) ear[i].same(types[i], gains[i], JblPersonifi2.TEST_FREQS[i], qs[i])
        }
        assertEquals(0.0, c.master, 0.0)
    }

    @Test
    fun noGainAnywhereMakesA2dBShelfAt8kHzInEachEar() {
        val c = JblPersonifi2.curve(all(0f), all(0f))
        for (ear in listOf(c.left, c.right)) {
            ear.forEachIndexed { i, b -> if (i == 6) b.same(2, 2.0, 8000, 1.0) else assertEquals(0.0, b.gain, 0.0) }
        }
    }

    @Test
    fun theTwoFlatestBandsKeepNoGainAt250Hz() {
        // 250 Hz at 40 dB against 20 would give a gain with no minimum taken off; the wizard zeroes both ears' 250 Hz bands.
        val loud = all(10f) + (250 to 40f)
        val c = JblPersonifi2.curve(loud, loud)
        assertEquals(0.0, c.left[0].gain, 0.0)
        assertEquals(0.0, c.right[0].gain, 0.0)
        assertEquals(0, c.left[0].type)
    }

    @Test
    fun aLevelBelowZeroCountsAsZeroAndAMissingToneLeavesItsBandOut() {
        val left = all(10f) - 500
        val c = JblPersonifi2.curve(left.mapValues { -5f }, all(10f))
        assertEquals(8, c.left.size)
        assertEquals(9, c.right.size)
        // The left ear has no gain, so its 8 kHz band (index 5 now) is the shelf.
        c.left[5].same(2, 2.0, 8000, 1.0)
    }

    @Test
    fun theCurveGoesOutAsEighteenBandsInCategory201WithNoMasterGain() {
        val eq = JblPersonifi2.curve(all(31f), all(25f)).eq()
        assertEquals(JblEqWire.PERSONIFI, eq.category)
        assertEquals(18, eq.bands.size)
        assertEquals(0f, eq.leftGain)
        assertEquals(0f, eq.rightGain)
        assertTrue(eq.bands.take(9).map { it.hz } == eq.bands.drop(9).map { it.hz })
    }

    @Test
    fun theRunOfAnVersion2ModelGoesLowToHighAndMakesThisCurve() {
        val run = JblPersonifiRun(extraTones = false)
        assertEquals(JblPersonifi2.TEST_FREQS, run.tones.take(9).map { it.hz })
        repeat(18) { run.heard(11) }
        val c = run.curve()!!
        assertEquals(9, c.left.size)
        c.left[8].same(2, 3.0, 12000, 1.0)
    }
}
