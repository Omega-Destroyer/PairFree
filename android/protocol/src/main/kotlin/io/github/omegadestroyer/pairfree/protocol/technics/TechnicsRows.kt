package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

internal class TechnicsRows(
    private val product: TechnicsProduct,
    private val values: Map<Int, ByteArray>,
    private val partnerPresent: Boolean,
    private val canChangeCodec: Boolean,
) {
    private data class Row(val setting: Setting, val tab: SettingTab, val write: (SettingChange) -> TechEdit?)

    private fun rows(): List<Row> = buildList {
        val home = SettingTab.HOME
        val device = SettingTab.DEVICE

        for ((index, title) in listOf(1 to "tech_anc_level", 2 to "tech_ambient_level")) {
            if (index == 1 && !product.anc) continue
            val data = values[TechId.OUTSIDE] ?: continue
            val level = data.u8(index).takeIf { it in 0..100 } ?: continue
            add(Row(Setting.Level(title, level.coerceAtLeast(1), 1, 100), home) { change ->
                val value = (change as? SettingChange.Level)?.value?.takeIf { it in 1..100 } ?: return@Row null
                val updated = techBytes(data.u8(0), data.u8(1).coerceAtLeast(1), data.u8(2).coerceAtLeast(1))
                updated[index] = value.toByte()
                update(TechId.OUTSIDE, updated)
            })
        }
        toggle(this, TechId.ADAPTIVE, "tech_adaptive", home)
        values[TechId.ANC_ADJUST]?.u8(0)?.let { value ->
            val current = if (value == 0) "db_0" else TECH_ADJUST_OPTIONS[value]
            if (current != null && (values[TechId.ADAPTIVE]?.u8(0) ?: 0) == 0) {
                add(Row(Setting.Choice("tech_anc_calibration", current, TECH_ADJUST_OPTIONS.values.toList()), home) { null })
            }
        }
        val ambient = values[TechId.AMBIENT]
        if (ambient != null && ambient.size == 2 && ambient.u8(0) in 0..1) {
            val styles = listOf("tech_transparent", "tech_attention")
            add(Row(Setting.Choice("tech_ambient_style", styles[ambient.u8(0)], styles), home) { change ->
                val style = styles.indexOf((change as? SettingChange.Choice)?.option).takeIf { it >= 0 } ?: return@Row null
                update(TechId.AMBIENT, techBytes(style, style))
            })
        }
        values[TechId.CYCLE]?.u8(0)?.takeIf { it in 1..7 }?.let { mask ->
            val modes = listOf(1 to "tech_cycle_off", 2 to "tech_cycle_anc", 4 to "tech_cycle_ambient")
            for ((bit, key) in modes) {
                if (bit == 2 && !product.anc) continue
                val enabled = mask and bit != 0
                add(Row(Setting.Toggle(key, enabled, !enabled || mask.countOneBits() > 2), home) { change ->
                    val on = (change as? SettingChange.Toggle)?.on ?: return@Row null
                    val next = if (on) mask or bit else mask and bit.inv()
                    if (next.countOneBits() < 2) null else update(TechId.CYCLE, techBytes(next))
                })
            }
        }

        toggle(this, TechId.LED, "tech_led", device)
        toggle(this, TechId.TOUCH, "tech_touch", SettingTab.CONTROLS)
        composite(this, TechId.VOICE_FOCUS, 45, 0, "tech_voice_focus", 1, device, 1)
        toggle(this, TechId.RINGTONE, "tech_ringtone", device)
        toggle(this, TechId.SWITCH_PLAYING, "tech_switch_playing", device)
        choice(this, TechId.NOISE_REDUCTION, "tech_call_noise", listOf("tech_normal", "tech_high"), device)
        choice(this, TechId.DELAY, "tech_delay", listOf("tech_auto", "tech_music", "tech_video"), device)
        val multi = if (product.generation >= 3) listOf("tech_off", "tech_two", "tech_three") else listOf("tech_off", "tech_two")
        choice(this, TechId.MULTIPOINT, "tech_multipoint", multi, device)
        choice(this, TechId.LANGUAGE, "tech_language", LANGUAGES, device)
        values[TechId.ASSISTANT]?.u8(0)?.let { value ->
            val options = mapOf(0 to "tech_default", 1 to "tech_google", 255 to "tech_off")
            val alexa = if (value == 2) "tech_alexa" else null
            if (value in options || alexa != null) {
                add(Row(Setting.Choice("tech_assistant", alexa ?: options[value], options.values.toList()), device) { change ->
                    val option = (change as? SettingChange.Choice)?.option
                    options.entries.firstOrNull { it.value == option }?.key?.let { update(TechId.ASSISTANT, techBytes(it)) }
                })
            }
        }
        values[TechId.TIMER]?.takeIf { it.size >= 2 && it.u8(0) in 0..1 }?.let { data ->
            val options = mapOf(0 to "tech_off", 5 to "tech_5_min", 10 to "tech_10_min", 30 to "tech_30_min", 60 to "tech_60_min")
            val current = if (data.u8(0) == 0) 0 else data.u8(1)
            add(Row(Setting.Choice("tech_timer", options[current], options.values.toList()), device) { change ->
                val option = (change as? SettingChange.Choice)?.option
                val minutes = options.entries.firstOrNull { it.value == option }?.key ?: return@Row null
                val payload = techBytes(if (minutes == 0) 0 else 1, if (minutes == 0) data.u8(1) else minutes)
                update(TechId.TIMER, payload)
            })
        }

        val wear = if (TechId.WEAR3 in values) TechId.WEAR3 else TechId.WEAR
        composite(this, wear, wear + 1, 0, "tech_wear", 1, device, if (wear == TechId.WEAR3) 4 else 3)
        composite(this, wear, wear + 1, 1, "tech_wear_pause", 1, device, if (wear == TechId.WEAR3) 4 else 3)
        composite(this, wear, wear + 1, 2, "tech_wear_touch", 1, device, if (wear == TechId.WEAR3) 4 else 3)
        if (wear == TechId.WEAR3) composite(this, wear, wear + 1, 3, "tech_wear_resume", 1, device, 4)
        composite(this, TechId.SPATIAL, 100, 0, "tech_spatial", 1, device, 2)
        composite(this, TechId.SPATIAL, 100, 1, "tech_tracking", 1, device, 2)
        values[TechId.PROMPTS]?.u8(0)?.takeIf { it in 1..15 }?.let { volume ->
            add(Row(Setting.Level("tech_prompt_volume", volume, 1, 15), device) { change ->
                val amount = (change as? SettingChange.Level)?.value?.takeIf { it in 1..15 } ?: return@Row null
                TechEdit(RacePacket.of(68, amount), RacePacket.of(TechId.PROMPTS), commit = 72)
            })
        }
        values[TechId.PROMPTS]?.u8(1)?.takeIf { it in 0..1 }?.let { mode ->
            add(Row(Setting.Toggle("tech_prompt_mode", mode == 1), device) { change ->
                (change as? SettingChange.Toggle)?.let {
                    TechEdit(RacePacket.of(69, if (it.on) 1 else 0), RacePacket.of(TechId.PROMPTS), commit = 72)
                }
            })
        }
        if ((values[TechId.PROMPTS]?.u8(0) ?: -1) in 1..15) {
            add(Row(Setting.Action("tech_play_prompt"), device) { change ->
                if (change is SettingChange.Press) TechEdit(RacePacket.of(71), null) else null
            })
        }
        values[TechId.PROMPTS2]?.u8(0)?.takeIf { it in 0..1 }?.let {
            add(Row(Setting.Toggle("tech_battery_prompt", it == 1), device) { null })
        }
        values[TechId.BALANCE]?.firstOrNull()?.toInt()?.takeIf { it in -16..16 }?.let { balance ->
            add(Row(Setting.Level("tech_balance", balance, -16, 16), device) { change ->
                val amount = (change as? SettingChange.Level)?.value?.takeIf { it in -16..16 } ?: return@Row null
                update(TechId.BALANCE, techBytes(amount))
            })
        }
        values[TechId.SAFE_VOLUME]?.u8(0)?.takeIf { it in 0..100 }?.let { limit ->
            add(Row(Setting.Level("tech_safe_volume", limit.coerceAtLeast(25), 25, 100), device) { change ->
                val amount = (change as? SettingChange.Level)?.value?.takeIf { it in 25..100 } ?: return@Row null
                update(TechId.SAFE_VOLUME, techBytes(amount))
            })
        }
        values[TechId.LE_AUDIO]?.singleOrNull()?.toInt()?.takeIf { it in 0..1 }?.let { mode ->
            val modes = listOf("tech_off", "tech_on")
            val key = if (product.name == "EAH-A1000") "tech_le_audio_repair" else "tech_le_audio"
            if (partnerPresent) {
                add(Row(Setting.Choice(key, modes[mode], modes), device) { change ->
                    val next = modes.indexOf((change as? SettingChange.Choice)?.option)
                    if (next < 0 || next == mode) return@Row null
                    TechEdit(RacePacket.of(TechId.SET_LE_AUDIO, next), RacePacket.of(TechId.LE_AUDIO))
                })
            } else {
                add(Row(Setting.Information(key, modes[mode]), device) { null })
            }
        }
        values[TechId.CASE_VERSION]?.decodeToString()?.trimEnd('\u0000')
            ?.takeIf { it.matches(Regex("[A-Za-z0-9 ._-]{1,32}")) }?.let {
                add(Row(Setting.Information("tech_case_version", it), device) { null })
            }
        values[TechId.A2DP]?.u8(0)?.takeIf { it in setOf(0, 1, 16, 17) }?.let { value ->
            val options = mapOf(0 to "tech_connection", 1 to "tech_quality", 16 to "tech_connection", 17 to "tech_ldac")
            val current = options.getValue(value)
            if (canChangeCodec) {
                val choices = mapOf("tech_connection" to (value and 16), "tech_quality" to 1) +
                    if (product.name in LDAC_MODELS) mapOf("tech_ldac" to 17) else emptyMap()
                add(Row(Setting.Choice("tech_codec_priority", current, choices.keys.toList()), device) { change ->
                    val next = choices[(change as? SettingChange.Choice)?.option] ?: return@Row null
                    update(TechId.A2DP, techBytes(next)).takeIf { next != value }
                })
            } else {
                add(Row(Setting.Information("tech_codec_priority", current), device) { null })
            }
        }
    }

    private fun toggle(out: MutableList<Row>, id: Int, key: String, tab: SettingTab) =
        composite(out, id, id + 1, 0, key, 1, tab, 1)

    private fun composite(out: MutableList<Row>, id: Int, write: Int, index: Int, key: String, on: Int, tab: SettingTab, width: Int) {
        val data = values[id]?.takeIf { it.size >= width }?.copyOf(width) ?: return
        val value = data.u8(index).takeIf { it in 0..1 } ?: return
        if (data.any { it.toInt() !in 0..1 }) return
        out += Row(Setting.Toggle(key, value == on), tab) { change ->
            val onValue = (change as? SettingChange.Toggle)?.on ?: return@Row null
            val payload = data.copyOf()
            payload[index] = (if (onValue) on else 1 - on).toByte()
            TechEdit(RacePacket(write, payload), RacePacket.of(id), payload)
        }
    }

    private fun choice(out: MutableList<Row>, id: Int, key: String, options: List<String>, tab: SettingTab) {
        val current = options.getOrNull(values[id]?.u8(0) ?: -1) ?: return
        out += Row(Setting.Choice(key, current, options), tab) { change ->
            val index = options.indexOf((change as? SettingChange.Choice)?.option).takeIf { it >= 0 }
            index?.let { update(id, techBytes(it)) }
        }
    }

    private fun update(id: Int, payload: ByteArray): TechEdit {
        val commit = when (id) {
            TechId.OUTSIDE -> 48
            TechId.BALANCE -> 112
            else -> null
        }
        return TechEdit(RacePacket(id + 1, payload), RacePacket.of(id), payload, commit)
    }

    val groups: List<SettingGroup> get() =
        rows().groupBy { it.tab }.map { (tab, records) ->
            SettingGroup(if (tab == SettingTab.HOME) "tech_noise" else if (tab == SettingTab.CONTROLS) "tech_controls" else "tech_device",
                tab, records.map { it.setting })
        }

    fun edit(change: SettingChange): TechEdit? = rows().firstOrNull { it.setting.key == change.key }?.write?.invoke(change)

    private companion object {
        val LDAC_MODELS = setOf("EAH-A800", "EAH-AZ60", "EAH-AZ80", "EAH-AZ60M2", "EAH-AZ40M2", "EAH-AZ100", "EAH-A1000")
        val LANGUAGES = listOf("tech_japanese", "tech_english", "tech_german", "tech_french", "tech_french_ca", "tech_spanish",
            "tech_italian", "tech_polish", "tech_russian", "tech_ukrainian", "tech_chinese", "tech_cantonese")
    }
}

internal val TECH_ADJUST_OPTIONS: Map<Int, String> = (20..40).associateWith {
    val halfSteps = it - 32
    if (halfSteps % 2 == 0) "db_${halfSteps / 2}" else "db_${halfSteps / 2.0}"
}
