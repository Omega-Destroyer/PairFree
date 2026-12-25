package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.epos.EposCommands
import io.github.omegadestroyer.pairfree.protocol.epos.EposFrame
import io.github.omegadestroyer.pairfree.protocol.epos.EposModels
import io.github.omegadestroyer.pairfree.protocol.epos.EposSession
import io.github.omegadestroyer.pairfree.protocol.epos.EposWire
import io.github.omegadestroyer.pairfree.rows.Rows
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** EPOS' spec: which paired devices it takes and that every row and choice its sessions can show has words. */
class EposSpecTest {
    @Test
    fun productsAreTakenByNameAndOthersByTheBrandWord() {
        val impact = EposSpec.paired("00", "EPOS IMPACT 1060 ANC", emptyList())!!
        assertEquals("IMPACT 1060 ANC", impact.model)
        assertEquals(EposWire.SPP_UUID, impact.service)
        assertEquals(Form.HEADPHONES, EposSpec.model(impact, EarbudState()).form)
        assertEquals(3, EposSpec.noiseOffline(impact)!!.size)
        val e1 = EposSpec.paired("00", "EPOS ADAPT E1", emptyList())!!
        assertEquals(Form.EARBUDS, EposSpec.model(e1, EarbudState()).form)
        val unknown = EposSpec.paired("00", "EPOS H3PRO", emptyList())!!
        assertNull(unknown.model)
        assertNull(EposSpec.noiseOffline(unknown))
        assertNull(EposSpec.paired("00", "Some Headphones", emptyList()))
    }

    /** Every read answered, with each value in turn, shows rows whose titles and options all have words. */
    @Test
    fun everyRowAndChoiceHasWords() {
        val words = Rows.words
        val keys = listOf(
            EposCommands.GET_ADAPTIVE_NOISE_CANCELATION_STATE, EposCommands.GET_ADAPTIVE_NOISE_CANCELATION_LEVEL, EposCommands.ANC_GET_MODE_EX,
            EposCommands.GET_ADAPTIVE_ANC_STATUS, EposCommands.ANC_GET_ADJUSTABLE_ANC_LEVEL, EposCommands.GET_ADJUSTABLE_HEAR_THROUGH_LEVEL,
            EposCommands.GET_DISABLE_HEAR_THROUGH_IN_CALL_STATUS, EposCommands.GET_PRESET, EposCommands.GET_EQ_MODE,
            EposCommands.GET_VIRTUAL_SPEAKER_POSITION, EposCommands.GET_REVERB, EposCommands.GET_DLC, EposCommands.GET_SIDE_TONE_GAIN,
            EposCommands.GET_EXTERNALISATION, EposCommands.GET_SPEECH_ENHANCEMENT, EposCommands.GET_NORMALIZER, EposCommands.GET_INTERRUPT_MUSIC_STATE,
            EposCommands.GET_AUDIO_PROMPTS_MODE, EposCommands.GET_VP_LANGUAGE, EposCommands.GET_PRODUCT_SOUNDS_DURING_CALL_STATUS,
            EposCommands.GET_PRE_LINKLOSS_NOTIFICATION_SUPPORT, EposCommands.GET_TALK_WHILE_MUTE_LED_INDICATION, EposCommands.OUTPUT_GET_BUSY_LIGHT_CONTROL,
            EposCommands.GET_BOOM_ARM_MMI_ACTION_STATE, EposCommands.CONFIGURE_MMI, EposCommands.GET_BOOM_ARM_PLACEMENT,
            EposCommands.GET_MULTIPOINT_CONNECTION_IN_SCO, EposCommands.GET_VOICE_ASSISTANT_MODE, EposCommands.GET_AUTO_POWER_OFF_TIMER_STATUS,
            EposCommands.GET_AUTO_POWER_OFF_TIMER_VALUE, EposCommands.GET_DEVICE_STATE,
        )
        val values = listOf(0, 1, 2, 3, 4, 5, 6, 7, 30, 60, 120, 360, 32768)
        val seen = mutableSetOf<String>()
        for (model in EposModels.ALL + listOf(null)) {
            for (value in values) {
                val s = EposSession(model)
                val reads = s.start()
                for (key in keys) {
                    for (m in reads) {
                        val body = io.github.omegadestroyer.pairfree.protocol.epos.EposParser().feed(m).single()
                        val head = EposFrame.header(key)
                        if (body.size >= head.size && head.indices.all { body[it] == head[it] }) {
                            s.bytes(m)
                            val words2 = if (key == EposCommands.GET_AUTO_POWER_OFF_TIMER_STATUS) intArrayOf(minOf(value, 1)) else intArrayOf(value)
                            s.feed(EposFrame.of(key, *words2))
                        }
                    }
                }
                s.feed(EposFrame.of(EposCommands.GET_BATTERY_PERCENT, 50))
                for (read in reads) {
                    s.bytes(read)
                }
                // Noise cancelling with adaptive off, and TalkThrough, so both sets of level rows are reached.
                if (value == 1) {
                    for (m in reads) {
                        s.bytes(m)
                    }
                    s.feed(EposFrame.of(EposCommands.GET_ADAPTIVE_ANC_STATUS, 0))
                    for (row in s.groups.flatMap { it.settings }) seen.add(row.key)
                    s.feed(EposFrame.of(EposCommands.ANC_GET_MODE_EX, 2))
                    for (row in s.groups.flatMap { it.settings }) seen.add(row.key)
                }
                s.feed(EposFrame.of(EposCommands.GET_VOLUME_LIMITER, 1, value))
                s.feed(EposFrame.of(EposCommands.GET_LEVEL_AND_STATE, 4, 1, value, 50, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0))
                for (group in s.groups) {
                    assertNotNull(words.group(group.key), group.key)
                    for (row in group.settings) {
                        assertNotNull(words.title(row.key), row.key)
                        seen.add(row.key)
                        if (row is Setting.Choice) for (option in row.options) assertNotNull(words.option(row.key, option), "${row.key} $option")
                        if (row is Setting.Information) assertNotNull(words.option(row.key, row.value), "${row.key} ${row.value}")
                        if (row is Setting.Level) words.level(row.key, row.value, row.max)
                    }
                }
            }
        }
        // Every row the session has is reached by one product or another.
        assertEquals(35, seen.size, "shown: ${seen.sorted()}")
    }
}
