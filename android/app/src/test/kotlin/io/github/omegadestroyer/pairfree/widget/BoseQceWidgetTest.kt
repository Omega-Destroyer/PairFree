package io.github.omegadestroyer.pairfree.widget

import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetCycle
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetGrid
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetSlot
import io.github.omegadestroyer.pairfree.tile.NoiseTile
import io.github.omegadestroyer.pairfree.ui.NoiseMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BoseQceWidgetTest {
    private val modes = NoiseMode.qceOrder.map { NoiseChoice(it.key) }
    private val options = WidgetChoices(modes, emptyList(), needsConnection = false)

    @Test
    fun qceNamesAreScopedButKeepTheSharedModeValues() {
        assertEquals(listOf("anc", "transparency", "off"), modes.map { it.mode })
        assertEquals(
            listOf(R.string.bose_qce_quiet, R.string.bose_qce_aware, R.string.anc_off),
            modes.map { NoiseTile.modeWord(it.modeValue, boseQce = true) },
        )
        assertEquals(
            listOf(R.string.anc_cancelling, R.string.anc_transparency, R.string.anc_off),
            modes.map { NoiseTile.modeWord(it.modeValue) },
        )
        assertEquals(R.string.unknown, NoiseTile.modeWord(-1, boseQce = true))
    }

    @Test
    fun defaultsOfferDirectButtonsAndACycleFromTheLiveMode() {
        val slots = options.defaultSlots(boseQce = true)
        assertEquals(modes.map { WidgetSlot.Noise(it) }, slots.drop(1))
        val cycle = slots.first() as WidgetSlot.NoiseCycle
        for ((i, mode) in modes.withIndex()) {
            val state = EarbudState(mapOf(Command.ANC_MODE to Value.Number(mode.modeValue)))
            assertEquals(modes[(i + 1) % modes.size], WidgetCycle.nextNoise(cycle.choices, state, emptyList()))
        }
        assertEquals(listOf(WidgetSlot.Empty), options.copy(noise = emptyList()).defaultSlots(boseQce = true))
    }

    @Test
    fun compactControlsKeepTheExpectedTapIdsAndCustomSlotsKeepTheirPositions() {
        assertEquals(listOf(0), slotIndices(1, 1, true))
        assertEquals(listOf(0, 1), slotIndices(2, 1, true))
        assertEquals(listOf(1, 2, 3), slotIndices(3, 1, true))
        assertEquals(listOf(0, 1, 2, 3), slotIndices(2, 2, true))
        assertEquals(listOf(0, 1, 2, 3), slotIndices(4, 1, true))
        for (cols in 1..4) for (rows in 1..2) {
            assertEquals(WidgetGrid.visibleSlots(cols, rows), slotIndices(cols, rows, false))
        }
        val old = options.copy(eq = listOf("one" to "One", "two" to "Two"))
        assertEquals(listOf(WidgetSlot.NoiseCycle(modes), WidgetSlot.EqCycle(listOf("one", "two"))), old.defaultSlots(boseQce = false))
    }
}
