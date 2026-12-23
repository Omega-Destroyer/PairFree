package io.github.omegadestroyer.pairfree.protocol

import io.github.omegadestroyer.pairfree.protocol.earfun.EarfunModels
import io.github.omegadestroyer.pairfree.protocol.earfun.EarfunSession
import io.github.omegadestroyer.pairfree.protocol.jbl.JblEq
import io.github.omegadestroyer.pairfree.protocol.onemore.OneMoreModels
import io.github.omegadestroyer.pairfree.protocol.onemore.OneMoreSession
import io.github.omegadestroyer.pairfree.protocol.motorola.MotorolaModels
import io.github.omegadestroyer.pairfree.protocol.motorola.MotorolaSession
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreNormalizedEqualizer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/**
 * The user's own frequency and Q per band (docs/DESIGN.md, Sound). Each brand's tuned write, given the model's own bands, must be byte for byte the write
 * PairFree sent before bands could be moved, and moving a band must change it.
 */
class EqTuningTest {
    private fun hex(frames: List<ByteArray>) = frames.joinToString("|") { f -> f.joinToString("") { "%02x".format(it) } }

    private fun List<EqBand>.asTune() = map { EqBandTune(it.hz, it.q) }

    private fun List<EqBandTune>.moved() = mapIndexed { i, b -> if (i == 0) EqBandTune(b.hz + 7, b.q + 0.5) else b }

    @Test
    fun soundpeatsModelsOwnBandsGiveTheSameBytes() {
        for (model in Models.ALL) {
            val layout = model.eq ?: continue
            val eq = SoundpeatsBandEq(layout)
            val gains = List(layout.bands.size) { if (it % 2 == 0) 1.5 else -2.0 }
            val tune = layout.bands.asTune()
            assertEquals(hex(eq.eqCustomFramesDb(gains, -2)!!), hex(eq.eqTunedFrames(gains, tune, -2)!!), model.code)
            assertNotEquals(hex(eq.eqCustomFramesDb(gains, -2)!!), hex(eq.eqTunedFrames(gains, tune.moved(), -2)!!), model.code)
        }
    }

    @Test
    fun earfunsOwnBandsGiveTheSameBytes() {
        for (model in EarfunModels.ALL) {
            val spec = model.eq ?: continue
            val session = EarfunSession(model)
            val positions = List(spec.hz.size) { it % 3 }
            val tune = spec.hz.indices.map { EqBandTune(kotlin.math.round(spec.hz[it]).toInt(), spec.q[it]) }
            val plain = hex(session.eqFrames(positions)!!)
            assertEquals(plain, hex(session.eqFrames(positions, tune)!!), model.eq.toString())
            assertNotEquals(plain, hex(session.eqFrames(positions, tune.moved())!!))
        }
    }

    @Test
    fun oneMoresOwnBandsGiveTheSameBytes() {
        for (model in OneMoreModels.ALL) {
            val bands = model.eqBands ?: continue
            val gains = List(bands.hz.size) { 1 }
            val tune = bands.hz.indices.map { EqBandTune(bands.hz[it], bands.q[it] / 100.0) }
            // A new session each time, so the sequence numbers match.
            val plain = OneMoreSession(model).eqCustom(gains)!!.last().payload
            val tuned = OneMoreSession(model).eqCustom(gains, tune)!!.last().payload
            assertEquals(hex(listOf(plain)), hex(listOf(tuned)))
            assertNotEquals(hex(listOf(plain)), hex(listOf(OneMoreSession(model).eqCustom(gains, tune.moved())!!.last().payload)))
        }
    }

    @Test
    fun motorolasOwnBandsGiveTheSameBytes() {
        for (model in MotorolaModels.ALL) {
            val bands = MotorolaSession(model).eqBandsHz
            val gains = List(bands.size) { if (it % 2 == 0) 1.0 else -2.0 }
            val tune = MotorolaSession(model).eqBaseBands.map { EqBandTune(it.hz, it.q) }
            val plain = hex(MotorolaSession(model).eqCustomFramesDb(gains, 0)!!)
            assertEquals(plain, hex(MotorolaSession(model).eqTunedFrames(gains, tune, 0)!!), model.name)
            assertNotEquals(plain, hex(MotorolaSession(model).eqTunedFrames(gains, tune.moved(), 0)!!), model.name)
        }
    }

    @Test
    fun jblsOwnBandsAreTheCurveItsAppWrites() {
        val gains = List(JblEq.BANDS_HZ.size) { it.toFloat() / 2 }
        assertEquals(JblEq.custom(gains), JblEq.custom(gains, tune = JblEq.BANDS_HZ.map { EqBandTune(it, 1.0) }))
        assertEquals(1007f, JblEq.custom(gains, tune = JblEq.BANDS_HZ.map { EqBandTune(it + 7, 2.5) })[5].hz)
    }

    /** The earbuds' own bands give the bytes the app writes; moved bands change them (issue #342, restored after 0.24.2). */
    @Test
    fun soundcoresParametricOwnBandsGiveTheSameBytes() {
        val gains = List(SoundcoreNormalizedEqualizer.CUSTOM_HZ.size) { 0.5 }
        val tune = SoundcoreNormalizedEqualizer.CUSTOM_HZ.map { EqBandTune(it, SoundcoreNormalizedEqualizer.CUSTOM_Q) }
        val plain = SoundcoreNormalizedEqualizer.custom(gains, null).body
        assertEquals(hex(listOf(plain)), hex(listOf(SoundcoreNormalizedEqualizer.custom(gains, null, tune).body)))
        assertNotEquals(hex(listOf(plain)), hex(listOf(SoundcoreNormalizedEqualizer.custom(gains, null, tune.moved()).body)))
    }

    /**
     * Soundcore's parametric write carries a frequency and a Q per filter, but the app's custom curve is always the eight bands at Q 0.7 and the Space 2 Pro's
     * headphones ignore other frequencies (issue #276), so the custom curve's bands are fixed: every filter is at its own frequency and Q.
     */
    @Test
    fun soundcoresParametricCustomCurveKeepsItsFixedBands() {
        val body = SoundcoreNormalizedEqualizer.custom(List(SoundcoreNormalizedEqualizer.CUSTOM_HZ.size) { 0.5 }, null).body
        SoundcoreNormalizedEqualizer.CUSTOM_HZ.forEachIndexed { i, hz ->
            val at = 9 + 13 * i
            val bits = fun(from: Int) = (0 until 4).fold(0) { acc, k -> acc or ((body[from + k].toInt() and 0xFF) shl (8 * k)) }
            assertEquals(hz.toFloat(), Float.fromBits(bits(at + 5)))
            assertEquals(SoundcoreNormalizedEqualizer.CUSTOM_Q.toFloat(), Float.fromBits(bits(at + 9)))
        }
    }

    @Test
    fun aBandsEdgesAreEvenAboutItInOctavesAndNarrowAsQRises() {
        val (low, high) = EqBandTune(1000, 1.0).edges()
        assertEquals(1000.0, kotlin.math.sqrt(low * high), 1e-6)
        assertEquals(1000.0, high - low, 1e-6) // the bandwidth is the frequency over Q
        val (a, b) = EqBandTune(1000, 4.0).edges()
        assertEquals(250.0, b - a, 1e-6)
    }

    @Test
    fun qSnapsToTheGridWithoutStrayDigits() {
        assertEquals(0.7, EqTuning().snapQ(0.70000001))
        assertEquals(10.0, EqTuning().snapQ(50.0))
        assertEquals(0.1, EqTuning().snapQ(0.0))
        assertEquals(3.0, EqTuning(minQ = 1.0, qStep = 1.0).snapQ(2.6))
    }
}
