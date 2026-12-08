package io.github.omegadestroyer.pairfree.tile

import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.widget.WidgetNoise
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The quick settings tile's words and on/off state, without Android's Quick Settings panel. */
class NoiseTileTest {
    private fun mode(name: String): Int = Command.ANC_MODE.labels.entries.first { it.value == name }.key

    private fun cached(mode: Int) = WidgetNoise(mode, null, null, emptyList(), emptyList())

    @Test
    fun noTargetAsksToOpenTheApp() {
        val state = NoiseTile.state(target = false, live = null, cached = cached(mode("anc")), choices = emptyList())
        assertEquals(R.string.widget_open_app, NoiseTile.label(state.mode, state.target, state.supports))
        assertEquals(R.string.tile_noise_connect_description, NoiseTile.description(state.mode, state.target, state.supports))
        assertFalse(NoiseTile.active(state.mode, state.target, state.supports))
    }

    @Test
    fun earbudsWithoutNoiseControlSaySo() {
        val state = NoiseTile.state(target = true, live = null, cached = null, choices = emptyList())
        assertEquals(R.string.tile_noise_none, NoiseTile.label(state.mode, state.target, state.supports))
        assertEquals(R.string.tile_noise_none_description, NoiseTile.description(state.mode, state.target, state.supports))
        assertFalse(NoiseTile.active(state.mode, state.target, state.supports))
    }

    @Test
    fun theLastModeIsShownWhileTheChannelIsClosed() {
        val state = NoiseTile.state(target = true, live = null, cached = cached(mode("transparency")), choices = listOf(NoiseChoice("off"), NoiseChoice("transparency")))
        assertEquals(mode("transparency"), state.mode)
        assertTrue(state.supports)
        assertEquals(R.string.status_noise_button, NoiseTile.label(state.mode, state.target, state.supports))
        assertEquals(R.string.anc_transparency, NoiseTile.modeWord(state.mode))
        assertTrue(NoiseTile.active(state.mode, state.target, state.supports))
    }

    @Test
    fun theLiveStateWinsOverTheCache() {
        val live = EarbudState(mapOf(Command.ANC_MODE to Value.Number(mode("anc"))))
        val state = NoiseTile.state(target = true, live = live, cached = cached(mode("off")), choices = null)
        assertEquals(mode("anc"), state.mode)
        assertTrue(state.supports)
        assertEquals(R.string.anc_cancelling, NoiseTile.modeWord(state.mode))
    }

    @Test
    fun onlyBareModesWithTwoChoicesCanCycle() {
        assertTrue(NoiseTile.canCycle(listOf(NoiseChoice("off"), NoiseChoice("anc"))))
        assertFalse(NoiseTile.canCycle(listOf(NoiseChoice("off"))))
        assertFalse(NoiseTile.canCycle(emptyList()))
        assertFalse(NoiseTile.canCycle(null))
    }
}
