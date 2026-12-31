package io.github.omegadestroyer.pairfree.status

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusModels
import io.github.omegadestroyer.pairfree.protocol.baseus.BaseusTalk
import io.github.omegadestroyer.pairfree.protocol.widget.ToggleKeys
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StatusButtonsTest {
    private val bc1 = Paired("test", "Bass BC1", Brand.BASEUS)
    private val game = ToggleKeys.keyOf(Command.GAME_MODE)
    private val noise = StatusSettings.NOISE
    private val none = StatusSettings.NONE
    private val latency = "sh_low_latency"
    private val bass = "bass_boost"
    private val left = ToggleKeys.keyOf(Command.FIND_LEFT)
    private val right = ToggleKeys.keyOf(Command.FIND_RIGHT)

    @Test fun sameOptionsInBothSlotsBeforeAndAfterChangingDefaults() {
        val keys = linkedSetOf(left, right, latency)
        for ((first, second) in listOf(null to null, noise to game, game to noise, left to right, none to latency)) {
            val buttons = resolveStatusButtons(bc1, keys, first, second)
            val ui = StatusUi("test", listOf(StatusChoice.PAIRFREE), StatusChoice.PAIRFREE, false, true, true,
                buttons, keys.toList(), isBassBc1 = true)
            for (button in buttons) assertEquals(listOf(none, left, right, latency), ui.buttonOptions(button))
        }
    }

    @Test fun liveBc1LatencyRoutesToTheActualToggle() {
        val talk = BaseusTalk(requireNotNull(BaseusModels.fromName(bc1.name)))
        fun switches() = ToggleKeys.offered(talk.state, talk.groups) { true }.toMap()
        fun buttons() = resolveStatusButtons(bc1, switches().keys, noise, game)
        talk.feed("aa024b004601".hexToByteArray())
        assertEquals(listOf(none, none), buttons())
        talk.feed("aa2300".hexToByteArray())
        assertEquals(listOf(latency, none), buttons())
        val key = buttons().first()
        val frames = talk.change(SettingChange.Toggle(key, !switches().getValue(key)))!!
        assertEquals(listOf("ba2401", "ba23"), frames.map { it.toHexString() })
        assertTrue(frames.all(talk::allowed))
        talk.feed("aa2301".hexToByteArray())
        assertTrue(switches().getValue(key))
        talk.unanswered("ba23".hexToByteArray())
        assertEquals(listOf(none, none), buttons())
    }

    @Test fun firmware3015MakesBothShortcutsAvailableWithoutSavedSamples() {
        val talk = BaseusTalk(requireNotNull(BaseusModels.fromName(bc1.name)))
        talk.feed("aa1900300f300faa2300aa4200aa5301".hexToByteArray())
        val live = ToggleKeys.offered(talk.state, talk.groups) { true }.toMap()
        assertEquals(listOf(latency, bass), resolveStatusButtons(bc1, live.keys, noise, game))
        assertEquals(true, live[bass])
        val frames = talk.change(SettingChange.Toggle(bass, false))!!
        assertEquals(listOf("ba5400", "ba53", "ba42", "ba30"), frames.map { it.toHexString() })
        assertTrue(frames.all(talk::allowed))
    }

    @Test fun calibratedBassIsOptionalAndOtherSwitchesAreNeverAutoAssigned() {
        val live = setOf(left, right, "multipoint", latency, bass)
        assertEquals(listOf(latency, bass), resolveStatusButtons(bc1, live, null, null))
        assertEquals(listOf(latency, bass), resolveStatusButtons(bc1, live, noise, game))
        assertEquals(listOf(none, none), resolveStatusButtons(bc1, live - latency - bass, null, null))
        assertEquals(listOf(latency, none), resolveStatusButtons(bc1, live - bass, null, null))
    }

    @Test fun explicitChoicesAndNoneSurviveReconnectWithoutDuplicatingDefaults() {
        val live = setOf(left, right, latency, bass)
        assertEquals(listOf(none, none), resolveStatusButtons(bc1, live, none, none))
        assertEquals(listOf(left, right), resolveStatusButtons(bc1, live, left, right))
        assertEquals(listOf(bass, latency), resolveStatusButtons(bc1, live, null, latency))
        assertEquals(listOf(none, right), resolveStatusButtons(bc1, live - bass, bass, right))
        assertEquals(listOf(bass, right), resolveStatusButtons(bc1, live, bass, right))
    }

    @Test fun modelAliasesAndUnrelatedDefaults() {
        val keys = setOf(latency, bass)
        assertEquals(listOf(latency, bass), resolveStatusButtons(bc1.copy(name = "renamed", model = "Baseus Bass BC1"), keys, null, null))
        for (other in listOf(bc1.copy(name = "Bass BC1 Lite"), bc1.copy(name = "BC1 星光版"),
            bc1.copy(name = "Baseus Bowie MH1"), bc1.copy(brand = Brand.SOUNDPEATS))) {
            assertEquals(listOf(noise, game), resolveStatusButtons(other, keys, null, null))
            assertEquals(listOf(right, none), resolveStatusButtons(other, keys, right, none))
        }
    }
}
