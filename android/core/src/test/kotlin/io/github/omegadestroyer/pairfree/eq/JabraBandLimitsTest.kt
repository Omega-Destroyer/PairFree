package io.github.omegadestroyer.pairfree.eq

import io.github.omegadestroyer.pairfree.protocol.jabra.JabraEqSource
import io.github.omegadestroyer.pairfree.protocol.toLayout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Jabra's bands each have a maximum of their own (feature 7): the range is the largest and a band is held to its own. */
class JabraBandLimitsTest {
    private val source = object : JabraEqSource {
        override val eqKnown = true
        override val eqBandsHz = listOf(100, 1000, 8000)
        override val eqGains: List<Double>? = listOf(0.0, 0.0, 0.0)
        override val eqMaxDb = 4.0
        override val eqBandMaxDb = listOf(4.0, 6.5, 10.0)
        override val eqPresets: List<Pair<String, List<Double>>> = emptyList()
        override fun eqCurve(gains: List<Double>): List<ByteArray>? = null
    }

    @Test
    fun theRangeIsTheLargestAndEachBandKeepsItsOwnLimit() {
        val layout = JabraBandEq(source).toLayout()
        assertEquals(10, layout.userRangeDb)
        assertEquals(10, layout.userMaxDb)
        assertEquals(4.0, layout.highestFor(0), 0.0)
        assertEquals(-6.5, layout.lowestFor(1), 0.0)
        assertEquals(6.5, Equalizer.snapBand(layout, 1, 9.0, 0.5), 0.0)
        assertEquals(-4.0, Equalizer.snapBand(layout, 0, -9.0, 0.5), 0.0)
        assertEquals(9.5, Equalizer.snapBand(layout, 2, 9.5, 0.5), 0.0)
    }
}
