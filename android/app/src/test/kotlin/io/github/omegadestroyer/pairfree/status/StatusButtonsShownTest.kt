package io.github.omegadestroyer.pairfree.status

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.widget.ToggleKeys
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What the Device tab shows for the notification's buttons (issue #513). */
class StatusButtonsShownTest {
    private val game = ToggleKeys.keyOf(Command.GAME_MODE)
    private val none = EarbudState(emptyMap())

    private fun shown(action: String, state: EarbudState = none, toggles: List<String> = emptyList(), hasNoise: Boolean = false) =
        StatusSettings.shown(action, state, toggles, hasNoise)

    @Test
    fun aDefaultTheEarbudsDoNotHaveIsNoButton() {
        assertEquals(StatusSettings.NONE, shown(game, hasNoise = true))
        assertEquals(StatusSettings.NONE, shown(StatusSettings.NOISE))
    }

    @Test
    fun gameModeShowsWhenTheEarbudsReportItOrOnceOfferedIt() {
        assertEquals(game, shown(game, EarbudState(mapOf(Command.GAME_MODE to Value.Switch(false)))))
        assertEquals(game, shown(game, toggles = listOf(game)))
    }

    @Test
    fun otherChoicesStay() {
        assertEquals(StatusSettings.NOISE, shown(StatusSettings.NOISE, hasNoise = true))
        assertEquals(StatusSettings.NONE, shown(StatusSettings.NONE, hasNoise = true))
        assertEquals("hn_wear", shown("hn_wear", toggles = listOf("hn_wear")))
    }
}
