package io.github.omegadestroyer.pairfree.tile

import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.protocol.Command
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The quick settings tile's words and on/off state, without Android's Quick Settings panel. */
class NoiseTileTest {
    private fun mode(name: String): Int = Command.ANC_MODE.labels.entries.first { it.value == name }.key

    @Test
    fun disconnectedAsksToOpenTheApp() {
        assertEquals(R.string.tile_noise_connect, NoiseTile.label(mode("off"), connected = false, supports = true))
        assertEquals(R.string.tile_noise_connect_description, NoiseTile.description(mode("off"), connected = false, supports = true))
        assertFalse(NoiseTile.active(mode("anc"), connected = false, supports = true))
    }

    @Test
    fun earbudsWithoutNoiseControlSaySo() {
        assertEquals(R.string.tile_noise_none, NoiseTile.label(mode("off"), connected = true, supports = false))
        assertEquals(R.string.tile_noise_none_description, NoiseTile.description(mode("off"), connected = true, supports = false))
        assertFalse(NoiseTile.active(mode("off"), connected = true, supports = false))
    }

    @Test
    fun theThreeModesAreNamedAndOnlyTheActiveOnesLightUp() {
        assertEquals(R.string.tile_noise_off, NoiseTile.label(mode("off"), connected = true, supports = true))
        assertEquals(R.string.tile_noise_cancelling, NoiseTile.label(mode("anc"), connected = true, supports = true))
        assertEquals(R.string.tile_noise_transparency, NoiseTile.label(mode("transparency"), connected = true, supports = true))
        assertFalse(NoiseTile.active(mode("off"), connected = true, supports = true))
        assertTrue(NoiseTile.active(mode("anc"), connected = true, supports = true))
        assertTrue(NoiseTile.active(mode("transparency"), connected = true, supports = true))
    }
}
