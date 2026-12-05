package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqProfile
import io.github.omegadestroyer.pairfree.eq.EqSetting
import io.github.omegadestroyer.pairfree.eq.EqState
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqLayout
import io.github.omegadestroyer.pairfree.protocol.EqPreset
import io.github.omegadestroyer.pairfree.protocol.Models
import io.github.omegadestroyer.pairfree.protocol.SoundpeatsBandEq
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What the Sound tab's graph draws for a preset (issue #127: the Clip1's presets left it flat). */
class EqualizerPresetCurveTest {
    private val fixed = listOf(EqBand(40, 1.0, 0.0), EqBand(80, 1.0, 2.0))
    private val own = listOf(31, 62, 125, 250, 500).map { EqBand(it, 1.8, 0.1) }
    private val layout = EqLayout(command = 0x0E02, masterGainDb = 0.0, userRangeDb = 6, bands = own, fixedBands = fixed)
    private val target = BandEqTarget(SoundpeatsBandEq(layout))
    private val model = Models.ALL.first { it.eq != null }

    private fun state(preset: EqPreset) = EqState(
        model, layout, listOf(EqProfile("preset:${preset.name}", preset.name, List(own.size) { 0.0 }, preset)),
        EqSetting("preset:${preset.name}", List(own.size) { 0.0 }), true, target,
    )

    @Test
    fun aPresetWithAsManyBandsIsComparedBandByBand() {
        val preset = EqPreset("Bass", fixed + own.mapIndexed { i, b -> b.copy(gainDb = 2.1 - i) })
        val s = state(preset)
        assertEquals(listOf(2.0, 1.0, 0.0, -1.0, -2.0), s.curve.map { Math.round(it * 10) / 10.0 })
        assertEquals(own.map { it.hz }, s.curveHz)
    }

    @Test
    fun aPresetWithFewerBandsIsDrawnAtItsOwnPitchesNotFlat() {
        // The Clip1's presets hold 8 bands of their own, the earbuds' curve 10: the graph used to fall back to the user's zeros.
        val preset = EqPreset("Bass", fixed + listOf(EqBand(62, 1.8, 2.1), EqBand(125, 1.8, 2.1), EqBand(250, 1.8, -1.9)))
        val s = state(preset)
        assertEquals(listOf(62, 125, 250), s.curveHz)
        assertEquals(listOf(2.0, 2.0, -2.0), s.curve.map { Math.round(it * 10) / 10.0 })
    }
}
