package io.github.omegadestroyer.pairfree.eq

import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreEqSpec
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreNormalizedSpec
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreLayout
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What the Sound tab makes of the state replies of real Soundcore earbuds (the tab shows "Reading the earbuds" until it has one). */
class SoundcoreReportTest {
    private fun bytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** GitHub issue #337: the H30i's own reply, serial zeroed. */
    @Test
    fun theH30isStateReplyGivesTheSoundTabItsEqualizer() {
        val spec = SoundcoreEqSpec.of("A3012")!!
        val state = SoundcoreState.parse(SoundcoreLayout.of("A3012")!!, bytes("070030312e323400000000000000000000000000000000" + "00007878787878787878780031" + "0001" + "ff".repeat(17)))!!
        val band = SoundcoreBandEq(spec, { state }, true)
        val target = BandEqTarget(band)
        val report = band.report(state)!!
        // The Signature preset, whose tenth band is stored at -12 dB (raw 00): the eight bands the screen draws are flat.
        assertEquals("Soundcore Signature", report.preset)
        val reported = target.reportedAs(report, emptyList())!!
        assertEquals(target.layout.bands.size, reported.gains.size)
        assertEquals(List(8) { 0.0 }, reported.gains)
    }

    /** Issues #276 and #342: the Space 2 Pro's headphones ignore a band's frequency and Q, so those stay fixed; every other parametric model is tuned until a report says otherwise. */
    @Test
    fun onlyTheSpace2ProHasFixedParametricBands() {
        for (spec in SoundcoreNormalizedSpec.ALL) {
            val tuning = SoundcoreNormalizedBandEq(spec, { null }, true).eqTuning
            if (spec.model in listOf("D1406")) assertNull(tuning, spec.model) else assertNotNull(tuning, spec.model)
        }
    }
}
