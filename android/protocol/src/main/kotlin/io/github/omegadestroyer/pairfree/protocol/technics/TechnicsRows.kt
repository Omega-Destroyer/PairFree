package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** What the capability bytes of command 0 allow, by the bit the app reads (docs/technics/PROTOCOL.md, Identification). */
internal data class TechCaps(
    val led: Boolean = false,
    val cycle: Boolean = false,
    val touch: Boolean = false,
    val delay: Boolean = false,
    val ancCustomised: Boolean = false,
    val fitTest: Boolean = false,
    val chargeError: Boolean = false,
    val morePrompts: Boolean = false,
    val multipointBehaviour: Boolean = false,
    val leAudio: Boolean = false,
    val safeVolume: Boolean = false,
)

/**
 * The settings rows of one reply set: each model's rows are the app's own screens (`SettingsPreferenceFragmentZui` and the screens it opens, `MainFragmentZui`,
 * `OutsideControlFragmentZui`), with the app's per-model tests from [TechnicsProduct].
 */
internal class TechnicsRows(
    private val product: TechnicsProduct,
    private val values: Map<Int, ByteArray>,
    private val caps: TechCaps,
    /** True for headphones, and for earbuds while both answer for their battery. */
    private val partnerPresent: Boolean,
) {
    private data class Row(val setting: Setting, val tab: SettingTab, val write: (SettingChange) -> TechEdit?)

    /** 1 when the LE Audio setting is on, 0 when off, null when the product has none. */
    private val leAudio: Int? get() = if (caps.leAudio && product.hasPrompts) values[TechnicsCommand.GET_LE_AUDIO]?.singleOrNull()?.toInt()?.takeIf { it in 0..1 } else null

    private fun rows(): List<Row> = buildList {
        noise()
        sound()
        controls()
        device()
    }

    private fun MutableList<Row>.noise() {
        val home = SettingTab.HOME
        val adaptive = product.hasAdaptive && values[TechnicsCommand.GET_ADAPTIVE_ANC]?.u8(0) == 1
        val outside = values[TechnicsCommand.GET_OUTSIDE_CTRL]
        for ((index, title) in listOf(1 to "tech_anc_level", 2 to "tech_ambient_level")) {
            if (index == 1 && !product.ancLevel || index == 2 && !product.ambientLevel) continue
            val data = outside ?: continue
            val level = data.u8(index).takeIf { it in 0..100 } ?: continue
            add(Row(Setting.Level(title, level.coerceAtLeast(1), 1, 100, enabled = index != 1 || !adaptive), home) { change ->
                val value = (change as? SettingChange.Level)?.value?.takeIf { it in 1..100 } ?: return@Row null
                val updated = techBytes(data.u8(0), data.u8(1).coerceAtLeast(1), data.u8(2).coerceAtLeast(1))
                updated[index] = value.toByte()
                update(TechnicsCommand.GET_OUTSIDE_CTRL, updated)
            })
        }
        if (product.hasAdaptive) toggle(TechnicsCommand.GET_ADAPTIVE_ANC, "tech_adaptive", home)
        product.ancAdjust(caps.ancCustomised)?.let { range ->
            val value = values[TechnicsCommand.GET_NOISE_CANCELING_ADJUST]?.u8(0) ?: return@let
            val options = range.map(::adjustOption)
            val current = adjustOption(if (value == 0) 32 else value).takeIf { it in options }
            add(Row(Setting.Choice("tech_anc_calibration", current, options), home) { null })
        }
        val ambient = values[TechnicsCommand.GET_AMBIENT_MODE]
        if (product.generation >= 2 && ambient != null && ambient.size == 2 && ambient.u8(0) in 0..1) {
            val styles = listOf("tech_transparent", "tech_attention")
            add(Row(Setting.Choice("tech_ambient_style", styles[ambient.u8(0)], styles), home) { change ->
                val style = styles.indexOf((change as? SettingChange.Choice)?.option).takeIf { it >= 0 } ?: return@Row null
                update(TechnicsCommand.GET_AMBIENT_MODE, techBytes(style, style))
            })
        }
        if (caps.cycle && product.name != "EAH-AZ40") values[TechnicsCommand.GET_OUTSIDE_TOGGLE]?.u8(0)?.takeIf { it in 1..7 }?.let { mask ->
            val modes = listOf(1 to "tech_cycle_off", 2 to "tech_cycle_anc", 4 to "tech_cycle_ambient")
            for ((bit, key) in modes) {
                if (bit == 2 && !product.anc) continue
                val enabled = mask and bit != 0
                add(Row(Setting.Toggle(key, enabled, !enabled || mask.countOneBits() > 2), home) { change ->
                    val on = (change as? SettingChange.Toggle)?.on ?: return@Row null
                    val next = if (on) mask or bit else mask and bit.inv()
                    if (next.countOneBits() < 2) null else update(TechnicsCommand.GET_OUTSIDE_TOGGLE, techBytes(next))
                })
            }
        }
    }

    private fun MutableList<Row>.sound() {
        val device = SettingTab.DEVICE
        if (product.hasSpatial && leAudio != 1) {
            values[TechnicsCommand.GET_SPATIAL_AUDIO]?.takeIf { it.size >= 2 && it.u8(0) in 0..1 && it.u8(1) in 0..1 }?.let { data ->
                onOffChoice("tech_spatial", data.u8(0), device) { next -> update(TechnicsCommand.GET_SPATIAL_AUDIO, techBytes(next, data.u8(1))) }
                add(Row(Setting.Toggle("tech_tracking", data.u8(1) == 1, data.u8(0) == 1), device) { change ->
                    val on = (change as? SettingChange.Toggle)?.on ?: return@Row null
                    update(TechnicsCommand.GET_SPATIAL_AUDIO, techBytes(data.u8(0), if (on) 1 else 0))
                })
            }
        }
        if (product.hasBalance) values[TechnicsCommand.GET_VOLUME_BALANCE]?.firstOrNull()?.toInt()?.takeIf { it in -16..16 }?.let { balance ->
            add(Row(Setting.Level("tech_balance", balance, -16, 16), device) { change ->
                val amount = (change as? SettingChange.Level)?.value?.takeIf { it in -16..16 } ?: return@Row null
                update(TechnicsCommand.GET_VOLUME_BALANCE, techBytes(amount))
            })
        }
        if (caps.safeVolume && product.hasPrompts) values[TechnicsCommand.GET_SAFE_MAX_VOL]?.u8(0)?.takeIf { it in 0..100 }?.let { limit ->
            add(Row(Setting.Level("tech_safe_volume", limit.coerceAtLeast(25), 25, 100), device) { change ->
                val amount = (change as? SettingChange.Level)?.value?.takeIf { it in 25..100 } ?: return@Row null
                update(TechnicsCommand.GET_SAFE_MAX_VOL, techBytes(amount))
            })
        }
        codec()
        if (caps.delay) choice(TechnicsCommand.GET_MUSICVIDEO_BUFFER, "tech_delay", listOf("tech_auto", "tech_music", "tech_video"), device)
    }

    /** "Connection mode" (priority on connection or sound quality) with its LDAC switch, or the A1000's LDAC screen. LE Audio turns both off. */
    private fun MutableList<Row>.codec() {
        val value = values[TechnicsCommand.GET_A2DP_OPTION]?.u8(0)?.takeIf { it in setOf(0, 1, 16, 17) } ?: return
        val device = SettingTab.DEVICE
        val ldac = value == 17
        val usable = partnerPresent && leAudio != 1
        if (product.ldacMenu) {
            if (!usable) add(Row(Setting.Information("tech_ldac", if (ldac) "tech_on" else "tech_off"), device) { null })
            else onOffChoice("tech_ldac", if (ldac) 1 else 0, device) { next -> update(TechnicsCommand.GET_A2DP_OPTION, techBytes(if (next == 1) 17 else 1)) }
            return
        }
        val quality = value == 1 || value == 17
        val current = if (quality) "tech_quality" else "tech_connection"
        if (!usable) {
            add(Row(Setting.Information("tech_codec_priority", current), device) { null })
            return
        }
        // The LDAC switch keeps its bit (16) across the two modes, and can be changed only while sound quality comes first.
        val bit = value and 16
        add(Row(Setting.Choice("tech_codec_priority", current, listOf("tech_connection", "tech_quality")), device) { change ->
            val next = when ((change as? SettingChange.Choice)?.option) {
                "tech_connection" -> bit
                "tech_quality" -> if (bit != 0) 17 else 1
                else -> return@Row null
            }
            if (next == value) null else update(TechnicsCommand.GET_A2DP_OPTION, techBytes(next))
        })
        if (product.hasLdac && quality) onOffChoice("tech_ldac", if (ldac) 1 else 0, device) { next -> update(TechnicsCommand.GET_A2DP_OPTION, techBytes(if (next == 1) 17 else 1)) }
    }

    private fun MutableList<Row>.controls() {
        if (caps.touch && product.hasTouchCustomise) toggle(TechnicsCommand.GET_KEY_ENABLE, "tech_touch", SettingTab.CONTROLS)
    }

    private fun MutableList<Row>.device() {
        val device = SettingTab.DEVICE
        if (product.hasLed && caps.led) toggle(TechnicsCommand.GET_LED_FLASH, "tech_led", device)
        if (product.hasJustMyVoice) {
            composite(TechnicsCommand.GET_JUSTMYVOICE, TechnicsCommand.SET_JUSTMYVOICE, 0, if (product.hasVoiceFocus) "tech_jmv_suppress" else "tech_voice_focus", 1, device, 1)
        }
        if (product.hasNoiseReduction) {
            if (product.hasVoiceFocus) {
                composite(TechnicsCommand.GET_NOISE_REDUCTION, TechnicsCommand.SET_NOISE_REDUCTION, 0, "tech_call_focus", 1, device, 1)
            } else {
                choice(TechnicsCommand.GET_NOISE_REDUCTION, "tech_call_noise", listOf("tech_normal", "tech_high"), device)
            }
        }
        if (caps.multipointBehaviour && product.hasRingtone) values[TechnicsCommand.GET_RINGTONE_WHILE_TALKING]?.u8(0)?.takeIf { it in 0..1 }?.let { on ->
            onOffChoice("tech_ringtone", on, device) { update(TechnicsCommand.GET_RINGTONE_WHILE_TALKING, techBytes(it)) }
        }
        if (caps.multipointBehaviour && product.hasPrompts) values[TechnicsCommand.GET_SWITCH_WHILE_PLAYING]?.u8(0)?.takeIf { it in 0..1 }?.let { on ->
            onOffChoice("tech_switch_playing", on, device) { update(TechnicsCommand.GET_SWITCH_WHILE_PLAYING, techBytes(it)) }
        }
        multipoint()
        language()
        assistant()
        timer()
        wear()
        prompts()
        leAudioRow()
        values[TechnicsCommand.GET_CRADLE_VERSION]?.decodeToString()?.trimEnd('\u0000')?.takeIf { it.matches(VERSION_TEXT) }?.let {
            information("tech_case_version", it, device)
        }
        if (product.hasColour) values[TechnicsCommand.GET_COLOR]?.u8(0)?.let { COLOURS[it] }?.let { information("tech_colour", it, device) }
    }

    private fun MutableList<Row>.multipoint() {
        if (product.multipointCount < 2) return
        val all = if (product.multipointCount == 3) listOf("tech_off", "tech_two", "tech_three") else listOf("tech_off", "tech_two")
        val current = all.getOrNull(values[TechnicsCommand.GET_MULTI_POINT]?.u8(0) ?: -1) ?: return
        // LE Audio allows one device only: the app turns two and three devices back down.
        val options = if (leAudio == 1) listOf("tech_off") else all
        add(Row(Setting.Choice("tech_multipoint", current, options), SettingTab.DEVICE) { change ->
            val option = (change as? SettingChange.Choice)?.option ?: return@Row null
            val index = all.indexOf(option).takeIf { it >= 0 && option in options && option != current }
            index?.let { update(TechnicsCommand.GET_MULTI_POINT, techBytes(it)) }
        })
    }

    private fun MutableList<Row>.language() {
        val current = values[TechnicsCommand.GET_LANG]?.u8(0)?.let { LANGUAGES.getOrNull(it) } ?: return
        if (!product.writesLanguage) {
            information("tech_language_info", current, SettingTab.DEVICE)
            return
        }
        val options = LANGUAGES.take(5)
        add(Row(Setting.Choice("tech_language", current.takeIf { it in options }, options), SettingTab.DEVICE) { change ->
            val index = options.indexOf((change as? SettingChange.Choice)?.option).takeIf { it >= 0 }
            index?.let { update(TechnicsCommand.GET_LANG, techBytes(it)) }
        })
    }

    private fun MutableList<Row>.assistant() {
        val value = values[TechnicsCommand.GET_ASSISTANT]?.u8(0) ?: return
        val names = mapOf(0 to "tech_default", 1 to "tech_google", 2 to "tech_alexa", 255 to "tech_off")
        val current = names[value] ?: return
        if (leAudio == 1) {
            information("tech_assistant_info", current, SettingTab.DEVICE)
            return
        }
        // The app writes the phone's own assistant, off, and on the older models Alexa (set up in the Alexa app first); it never writes Google.
        val options = linkedMapOf(0 to "tech_default", 255 to "tech_off")
        if (product.hasAlexa) options[2] = "tech_alexa"
        add(Row(Setting.Choice("tech_assistant", current, options.values.toList()), SettingTab.DEVICE) { change ->
            val option = (change as? SettingChange.Choice)?.option
            options.entries.firstOrNull { it.value == option }?.key?.let { update(TechnicsCommand.GET_ASSISTANT, techBytes(it)) }
        })
        if (product.hasWakeWord && value == 2) values[TechnicsCommand.GET_VTRIGGER_LANG]?.u8(0)?.takeIf { it in 0..1 }?.let { on ->
            add(Row(Setting.Toggle("tech_wake_word", on == 1), SettingTab.DEVICE) { change ->
                val next = (change as? SettingChange.Toggle)?.on ?: return@Row null
                // Command 27: enable, then "reset" (off; only a change of assistant asks for one).
                val packet = RacePacket.of(TechnicsCommand.SET_VTRIGGER_LANG, if (next) 1 else 0, 0)
                TechEdit(packet, RacePacket.of(TechnicsCommand.GET_VTRIGGER_LANG), techBytes(if (next) 1 else 0))
            })
        }
    }

    private fun MutableList<Row>.timer() {
        val data = values[TechnicsCommand.GET_AUTO_PWROFF]?.takeIf { it.size >= 2 && it.u8(0) in 0..1 } ?: return
        val options = mapOf(0 to "tech_off", 5 to "tech_5_min", 10 to "tech_10_min", 30 to "tech_30_min", 60 to "tech_60_min")
        val current = if (data.u8(0) == 0) 0 else data.u8(1)
        add(Row(Setting.Choice("tech_timer", options[current], options.values.toList()), SettingTab.DEVICE) { change ->
            val option = (change as? SettingChange.Choice)?.option
            val minutes = options.entries.firstOrNull { it.value == option }?.key ?: return@Row null
            // The app sends 5 minutes with "off".
            update(TechnicsCommand.GET_AUTO_PWROFF, techBytes(if (minutes == 0) 0 else 1, if (minutes == 0) 5 else minutes))
        })
    }

    private fun MutableList<Row>.wear() {
        val device = SettingTab.DEVICE
        when (product.wearType) {
            TechnicsProduct.Wear.NONE -> {}
            TechnicsProduct.Wear.SWITCH -> {
                // Command 35/36: wearing detection, pause on removal, touch while removed.
                composite(TechnicsCommand.GET_WEARING_DETECTION, TechnicsCommand.SET_WEARING_DETECTION, 0, "tech_wear", 1, device, 3)
                composite(TechnicsCommand.GET_WEARING_DETECTION, TechnicsCommand.SET_WEARING_DETECTION, 1, "tech_wear_pause", 1, device, 3)
                composite(TechnicsCommand.GET_WEARING_DETECTION, TechnicsCommand.SET_WEARING_DETECTION, 2, "tech_wear_touch", 1, device, 3)
            }
            else -> {
                // Command 77/78: (always on), pause on removal, touch while removed, resume within a minute. Resume needs pause.
                composite(TechnicsCommand.GET_WEARING_DETECTION3, TechnicsCommand.SET_WEARING_DETECTION3, 1, "tech_wear_pause", 1, device, 4)
                if (product.wearType == TechnicsProduct.Wear.ALWAYS) composite(TechnicsCommand.GET_WEARING_DETECTION3, TechnicsCommand.SET_WEARING_DETECTION3, 2, "tech_wear_touch", 1, device, 4)
                val data = values[TechnicsCommand.GET_WEARING_DETECTION3]?.takeIf { it.size >= 4 && it.u8(1) in 0..1 && it.u8(3) in 0..1 }?.copyOf(4) ?: return
                add(Row(Setting.Toggle("tech_wear_resume", data.u8(3) == 1, data.u8(1) == 1), device) { change ->
                    val on = (change as? SettingChange.Toggle)?.on ?: return@Row null
                    val payload = data.copyOf()
                    payload[3] = (if (on) 1 else 0).toByte()
                    TechEdit(RacePacket(TechnicsCommand.SET_WEARING_DETECTION3, payload), RacePacket.of(TechnicsCommand.GET_WEARING_DETECTION3), payload)
                })
            }
        }
    }

    private fun MutableList<Row>.prompts() {
        if (!product.hasPrompts) return
        val device = SettingTab.DEVICE
        val data = values[TechnicsCommand.GET_VP_SETTINGS]
        data?.u8(0)?.takeIf { it in 1..15 }?.let { volume ->
            add(Row(Setting.Level("tech_prompt_volume", volume, 1, 15), device) { change ->
                val amount = (change as? SettingChange.Level)?.value?.takeIf { it in 1..15 } ?: return@Row null
                TechEdit(RacePacket.of(TechnicsCommand.SET_VP_VOLUME, amount), RacePacket.of(TechnicsCommand.GET_VP_SETTINGS), commit = TechnicsCommand.FIX_VP_SETTINGS)
            })
        }
        data?.u8(1)?.takeIf { it in 0..1 }?.let { mode ->
            add(Row(Setting.Toggle("tech_prompt_mode", mode == 1), device) { change ->
                (change as? SettingChange.Toggle)?.let {
                    TechEdit(RacePacket.of(TechnicsCommand.SET_VP_OUTSIDE_CTRL, if (it.on) 1 else 0), RacePacket.of(TechnicsCommand.GET_VP_SETTINGS), commit = TechnicsCommand.FIX_VP_SETTINGS)
                }
            })
        }
        if ((data?.u8(0) ?: -1) in 1..15) {
            add(Row(Setting.Action("tech_play_prompt"), device) { change ->
                if (change is SettingChange.Press) TechEdit(RacePacket.of(TechnicsCommand.REQUEST_VP_PLAY), null) else null
            })
        }
        if (product.ldacMenu) values[TechnicsCommand.GET_VP_SETTINGS2]?.u8(0)?.takeIf { it in 0..1 }?.let {
            add(Row(Setting.Toggle("tech_battery_prompt", it == 1), device) { null })
        }
    }

    private fun MutableList<Row>.leAudioRow() {
        val mode = leAudio ?: return
        val modes = listOf("tech_off", "tech_on")
        val key = if (product.name == "EAH-A1000") "tech_le_audio_repair" else "tech_le_audio"
        if (partnerPresent) {
            add(Row(Setting.Choice(key, modes[mode], modes), SettingTab.DEVICE) { change ->
                val next = modes.indexOf((change as? SettingChange.Choice)?.option)
                if (next < 0 || next == mode) return@Row null
                TechEdit(RacePacket.of(TechnicsCommand.SET_LE_AUDIO, next), RacePacket.of(TechnicsCommand.GET_LE_AUDIO))
            })
        } else {
            information(key, modes[mode], SettingTab.DEVICE)
        }
    }

    private fun MutableList<Row>.information(key: String, value: String, tab: SettingTab) {
        add(Row(Setting.Information(key, value), tab) { null })
    }

    /** An off/on setting that asks first (a Choice, since the screens confirm choices), as the app's screens do where the headphones restart or reconnect. */
    private fun MutableList<Row>.onOffChoice(key: String, current: Int, tab: SettingTab, write: (Int) -> TechEdit) {
        val options = listOf("tech_off", "tech_on")
        add(Row(Setting.Choice(key, options[current], options), tab) { change ->
            val next = options.indexOf((change as? SettingChange.Choice)?.option)
            if (next < 0 || next == current) null else write(next)
        })
    }

    private fun MutableList<Row>.toggle(id: Int, key: String, tab: SettingTab) = composite(id, SETTERS.getValue(id), 0, key, 1, tab, 1)

    private fun MutableList<Row>.composite(id: Int, write: Int, index: Int, key: String, on: Int, tab: SettingTab, width: Int) {
        val data = values[id]?.takeIf { it.size >= width }?.copyOf(width) ?: return
        val value = data.u8(index).takeIf { it in 0..1 } ?: return
        if (data.any { it.toInt() !in 0..1 }) return
        add(Row(Setting.Toggle(key, value == on), tab) { change ->
            val onValue = (change as? SettingChange.Toggle)?.on ?: return@Row null
            val payload = data.copyOf()
            payload[index] = (if (onValue) on else 1 - on).toByte()
            TechEdit(RacePacket(write, payload), RacePacket.of(id), payload)
        })
    }

    private fun MutableList<Row>.choice(id: Int, key: String, options: List<String>, tab: SettingTab) {
        val current = options.getOrNull(values[id]?.u8(0) ?: -1) ?: return
        add(Row(Setting.Choice(key, current, options), tab) { change ->
            val index = options.indexOf((change as? SettingChange.Choice)?.option).takeIf { it >= 0 }
            index?.let { update(id, techBytes(it)) }
        })
    }

    private fun update(id: Int, payload: ByteArray): TechEdit {
        val commit = when (id) {
            TechnicsCommand.GET_OUTSIDE_CTRL -> TechnicsCommand.FIX_OUTSIDECTRL
            TechnicsCommand.GET_VOLUME_BALANCE -> TechnicsCommand.FIX_VOLUME_BALANCE
            else -> null
        }
        return TechEdit(RacePacket(SETTERS.getValue(id), payload), RacePacket.of(id), payload, commit)
    }

    val groups: List<SettingGroup> get() =
        rows().groupBy { it.tab }.map { (tab, records) ->
            SettingGroup(if (tab == SettingTab.HOME) "tech_noise" else if (tab == SettingTab.CONTROLS) "tech_controls" else "tech_device",
                tab, records.map { it.setting })
        }

    fun edit(change: SettingChange): TechEdit? = rows().firstOrNull { it.setting.key == change.key }?.write?.invoke(change)

    internal companion object {
        /** The write that goes with each read, for the settings written as their value. */
        private val SETTERS = mapOf(
            TechnicsCommand.GET_OUTSIDE_CTRL to TechnicsCommand.SET_OUTSIDE_CTRL,
            TechnicsCommand.GET_AMBIENT_MODE to TechnicsCommand.SET_AMBIENT_MODE,
            TechnicsCommand.GET_OUTSIDE_TOGGLE to TechnicsCommand.SET_OUTSIDE_TOGGLE,
            TechnicsCommand.GET_SPATIAL_AUDIO to TechnicsCommand.SET_SPATIAL_AUDIO,
            TechnicsCommand.GET_VOLUME_BALANCE to TechnicsCommand.SET_VOLUME_BALANCE,
            TechnicsCommand.GET_SAFE_MAX_VOL to TechnicsCommand.SET_SAFE_MAX_VOL,
            TechnicsCommand.GET_A2DP_OPTION to TechnicsCommand.SET_A2DP_OPTION,
            TechnicsCommand.GET_RINGTONE_WHILE_TALKING to TechnicsCommand.SET_RINGTONE_WHILE_TALKING,
            TechnicsCommand.GET_SWITCH_WHILE_PLAYING to TechnicsCommand.SET_SWITCH_WHILE_PLAYING,
            TechnicsCommand.GET_MULTI_POINT to TechnicsCommand.SET_MULTI_POINT,
            TechnicsCommand.GET_MUSICVIDEO_BUFFER to TechnicsCommand.SET_MUSICVIDEO_BUFFER,
            TechnicsCommand.GET_NOISE_REDUCTION to TechnicsCommand.SET_NOISE_REDUCTION,
            TechnicsCommand.GET_ASSISTANT to TechnicsCommand.SET_ASSISTANT,
            TechnicsCommand.GET_AUTO_PWROFF to TechnicsCommand.SET_AUTO_PWROFF,
            TechnicsCommand.GET_ADAPTIVE_ANC to TechnicsCommand.SET_ADAPTIVE_ANC,
            TechnicsCommand.GET_KEY_ENABLE to TechnicsCommand.SET_KEY_ENABLE,
            TechnicsCommand.GET_LED_FLASH to TechnicsCommand.SET_LED_FLASH,
            TechnicsCommand.GET_LANG to TechnicsCommand.SET_LANG,
        )
        val VERSION_TEXT = Regex("[A-Za-z0-9 ._-]{1,32}")
        val LANGUAGES = listOf("tech_japanese", "tech_english", "tech_german", "tech_french", "tech_french_ca", "tech_spanish",
            "tech_italian", "tech_polish", "tech_russian", "tech_ukrainian", "tech_chinese", "tech_cantonese")
        /** `MODEL_COLOR_*` as command 2 returns them. */
        val COLOURS = mapOf(
            1 to "tech_colour_blue", 2 to "tech_colour_navy", 4 to "tech_colour_orange", 7 to "tech_colour_green", 8 to "tech_colour_grey",
            11 to "tech_colour_black", 14 to "tech_colour_gold", 16 to "tech_colour_pink", 18 to "tech_colour_red", 19 to "tech_colour_silver",
            20 to "tech_colour_brown", 22 to "tech_colour_violet", 23 to "tech_colour_white", 25 to "tech_colour_yellow", 26 to "tech_colour_other",
        )

        /** The calibration option for a raw code: 32 is 0 dB and each code is half a decibel. */
        fun adjustOption(code: Int): String {
            val halves = code - 32
            return if (halves % 2 == 0) "db_${halves / 2}" else "db_${halves / 2.0}"
        }
    }
}
