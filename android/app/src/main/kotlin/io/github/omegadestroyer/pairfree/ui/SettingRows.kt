package io.github.omegadestroyer.pairfree.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.compose.ui.unit.dp
import android.content.ActivityNotFoundException
import android.content.Intent
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.ui.theme.Look
import kotlinx.coroutines.delay

/**
 * A brand's own settings for [tab] ([SettingGroup]), one panel per group: switches, choices that
 * open a picker, levels as steps or a slider, and buttons. Each change goes out through [onChange];
 * a slider's once it settles.
 */
@Composable
internal fun SettingGroups(groups: List<SettingGroup>, tab: SettingTab, onChange: (SettingChange) -> Unit) {
    var picking by remember { mutableStateOf<Setting.Choice?>(null) }
    var confirming by remember { mutableStateOf<String?>(null) }
    var typing by remember { mutableStateOf<Setting.Text?>(null) }
    var confirmingChoice by remember { mutableStateOf<SettingChange.Choice?>(null) }
    val context = LocalContext.current
    for (group in groups.filter { it.tab == tab }) {
        Panel {
            Label(groupTitle(group.key))
            group.settings.forEachIndexed { i, setting ->
                if (i > 0) Divider()
                when (setting) {
                    is Setting.Toggle -> SwitchRow(
                        settingTitle(setting.key),
                        setting.on,
                        { onChange(SettingChange.Toggle(setting.key, it)) },
                        note = settingNote(setting.key),
                        enabled = setting.enabled,
                    )
                    is Setting.Choice -> ValueRow(
                        settingTitle(setting.key),
                        setting.value?.let { optionName(setting.key, it) } ?: stringResource(R.string.unknown),
                        { picking = setting },
                        note = settingNote(setting.key),
                    )
                    is Setting.Text -> ValueRow(
                        settingTitle(setting.key),
                        setting.value.ifEmpty { stringResource(R.string.unknown) },
                        { typing = setting },
                        note = settingNote(setting.key),
                    )
                    is Setting.Level -> Box(Modifier.alpha(if (setting.enabled) 1f else 0.4f)) {
                        LevelRow(setting) { if (setting.enabled) onChange(it) }
                    }
                    is Setting.Action -> {
                    if (setting.key == "sh_fit_test") FitTone(setting.active)
                    if (setting.key == "find_phone") FindTone(setting.active, group)
                    val needsConfirmation = needsConfirmation(setting.key, setting.active)
                    AppButton(
                        if (setting.key.startsWith("baseus_alarm_edit_")) settingTitle(setting.key)
                        else stringResource(if (setting.active) actionStop(setting.key) else actionStart(setting.key)),
                        {
                            val link = LINKS[setting.key]
                            when {
                                link != null -> try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, link.toUri()))
                                } catch (_: ActivityNotFoundException) {
                                    // no browser and no Find Hub: nothing to open
                                }
                                needsConfirmation(setting.key, setting.active) -> confirming = setting.key
                                else -> onChange(SettingChange.Press(setting.key))
                            }
                        },
                        Modifier.fillMaxWidth(),
                        primary = setting.active,
                        destructive = needsConfirmation(setting.key, setting.active) && setting.key !in HARMLESS_CONFIRMS,
                    )
                    }
                    is Setting.Information -> Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(settingTitle(setting.key), Modifier.weight(1f))
                        Text(
                            when {
                                setting.key.startsWith("sh_wear") || setting.key.startsWith("sh_fit_") || setting.key.startsWith("sc_calibrate_") || setting.key == "sc_personal_anc_result" || setting.key == "hw_sleep_state" || setting.key in DELL_LOCALIZED_INFORMATION || setting.key == "codec_in_use" || setting.key == "tech_le_audio" || setting.key == "tech_codec_priority" || setting.key == "tech_eq_status" || setting.key == "jbl_canal_result" || setting.key == "jbl_seal_left" || setting.key == "jbl_seal_right" || setting.key == "jbl_noise_left" || setting.key == "jbl_noise_right" -> optionName(setting.key, setting.value)
                                setting.key == "sh_auracast_source" -> optionName(setting.key, setting.value.substringBefore(':')) + ": " + setting.value.substringAfter(':')
                                else -> setting.value
                            },
                            color = Look.colors.secondaryText,
                        )
                    }
                }
            }
            groupNote(group.key)?.let { Text(it, style = Look.type.small, color = Look.colors.secondaryText) }
        }
    }
    confirming?.let { key ->
        ConfirmDialog(
            title = stringResource(actionStart(key)),
            body = stringResource(if (key.startsWith("tech_peer_link_")) R.string.setting_tech_peer_link_confirm else if (key.startsWith("baseus_peer_forget_")) R.string.setting_baseus_peer_forget_body else when (key) { "tech_find" -> R.string.setting_dell_find_sound_warning; "tech_eq_save" -> R.string.setting_dell_save_eq_warning; "dell_find_sound" -> R.string.setting_dell_find_sound_warning; "fairbuds_find" -> R.string.setting_fairbuds_find_warning; "dell_save_eq" -> R.string.setting_dell_save_eq_warning; "dell_create_eq" -> R.string.setting_dell_create_eq_confirm; "power_off" -> R.string.setting_power_off_body; "baseus_tip_reset" -> R.string.setting_baseus_tip_reset_body; "sh_personalized_reset" -> R.string.setting_sh_personalized_reset_body; "jbl_case_saver_remove" -> R.string.setting_jbl_case_saver_remove_body; "sc_neck_clear" -> R.string.setting_sc_neck_clear_body; "sc_hear_id_delete" -> R.string.setting_sc_hear_id_delete_body; "hw_pair_new" -> R.string.setting_hw_pair_new_body; else -> R.string.setting_restart_body }),
            confirm = stringResource(actionStart(key)),
            onConfirm = { onChange(SettingChange.Press(key)) },
            onDismiss = { confirming = null },
            destructive = key !in HARMLESS_CONFIRMS,
        )
    }
    typing?.let { text ->
        TextEntryDialog(
            title = settingTitle(text.key),
            initial = if (text.key == "baseus_alarm_time") text.value else "",
            hint = if (text.key == "baseus_alarm_time") stringResource(R.string.setting_baseus_alarm_time_hint) else settingTitle(text.key),
            confirm = stringResource(if (text.key == "baseus_alarm_time") R.string.setting_baseus_alarm_save else R.string.setting_sh_auracast_code_send),
            maxLength = text.maxLength,
            onDone = { onChange(SettingChange.Choice(text.key, it)) },
            onDismiss = { typing = null },
        )
    }
    confirmingChoice?.let { change ->
        val sound = change.key == "hw_eq_delete"
        val codec = change.key == "tech_codec_priority"
        val leAudioWarning = TECH_LE_AUDIO_WARNINGS[change.key]
        ConfirmDialog(
            title = settingTitle(change.key),
            body = when {
                leAudioWarning != null -> stringResource(leAudioWarning)
                codec -> stringResource(R.string.setting_tech_codec_confirm)
                else -> stringResource(if (sound) R.string.setting_hw_eq_delete_body else R.string.setting_sh_peer_delete_body, change.option)
            },
            confirm = if (codec || leAudioWarning != null) stringResource(R.string.setting_tech_apply)
            else stringResource(if (sound) R.string.setting_hw_eq_delete_confirm else R.string.setting_sh_peer_delete_confirm),
            onConfirm = { onChange(change) },
            onDismiss = { confirmingChoice = null },
            destructive = !codec && change.key != "tech_le_audio_repair",
        )
    }
    picking?.let { choice ->
        PickerDialog(
            title = settingTitle(choice.key),
            options = choice.options,
            selected = choice.value,
            label = { optionName(choice.key, it) },
            onPick = {
                if (choice.key in TECH_LE_AUDIO_WARNINGS && it == choice.value) return@PickerDialog
                val change = SettingChange.Choice(choice.key, it)
                if (choice.key in CONFIRM_CHOICES) confirmingChoice = change else onChange(change)
            },
            onDismiss = { picking = null },
        )
    }
}

/** Sennheiser's fit test measures against a sound the phone plays, as the app's own clip does: a steady low tone, both ears, while the test runs. */
@Composable
private fun FitTone(active: Boolean) {
    val context = LocalContext.current
    val player = remember { io.github.omegadestroyer.pairfree.hearing.TonePlayer(context) }
    DisposableEffect(active) {
        if (active) player.playOnSide(FIT_TONE_HZ, FIT_TONE_DB, FIT_TONE_SECONDS, io.github.omegadestroyer.pairfree.hearing.TonePlayer.BOTH, loop = true) else player.stop()
        onDispose { player.stop() }
    }
}

/** Find my earbuds where the phone makes the sound (Soundcore's Space A40 and others): a loud tone through the earbuds at full media volume, in the ears not muted. */
@Composable
private fun FindTone(active: Boolean, group: SettingGroup) {
    val context = LocalContext.current
    val player = remember { io.github.omegadestroyer.pairfree.hearing.TonePlayer(context) }
    fun muted(key: String) = group.settings.filterIsInstance<Setting.Toggle>().any { it.key == key && it.on }
    val left = !muted("find_mute_left")
    val right = !muted("find_mute_right")
    DisposableEffect(active) {
        if (active) player.begin()
        onDispose { player.end() }
    }
    DisposableEffect(active, left, right) {
        val side = when {
            left && right -> io.github.omegadestroyer.pairfree.hearing.TonePlayer.BOTH
            left -> io.github.omegadestroyer.pairfree.hearing.TonePlayer.LEFT
            right -> io.github.omegadestroyer.pairfree.hearing.TonePlayer.RIGHT
            else -> null
        }
        if (active && side != null) player.playOnSide(FIND_TONE_HZ, FIND_TONE_DB, 1, side, loop = true) else player.stop()
        onDispose { }
    }
}

private const val FIND_TONE_HZ = 2700f
private const val FIND_TONE_DB = -3f

private const val FIT_TONE_HZ = 120f
private const val FIT_TONE_DB = -24f
private const val FIT_TONE_SECONDS = 30

/** A level: up to five steps as a segmented row, more as a slider with minus and plus that sends once it settles. */
@Composable
private fun LevelRow(setting: Setting.Level, onChange: (SettingChange) -> Unit) {
    val title = settingTitle(setting.key)
    val note = settingNote(setting.key)
    var open by remember { mutableStateOf(false) }
    val steps = (setting.min..setting.max).toList()
    if (steps.size <= 5) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title)
                if (note != null) InfoButton(open) { open = !open }
            }
            if (note != null && open) Text(note, style = Look.type.small, color = Look.colors.secondaryText)
            Segmented(steps, setting.value, { levelName(setting.key, it, setting.max) }, { onChange(SettingChange.Level(setting.key, it)) }, primary = false)
        }
        return
    }
    var pending by remember { mutableStateOf<Int?>(null) }
    val current = pending ?: setting.value
    LaunchedEffect(pending) {
        val value = pending ?: return@LaunchedEffect
        delay(SEND_AFTER_MS)
        onChange(SettingChange.Level(setting.key, value))
        pending = null
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f, fill = false))
            if (note != null) InfoButton(open) { open = !open }
            Spacer(Modifier.weight(1f))
            Text(levelName(setting.key, current, setting.max), style = Look.type.number, color = Look.colors.accent)
        }
        if (note != null && open) Text(note, style = Look.type.small, color = Look.colors.secondaryText)
        Physical {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StepButton(plus = false, { pending = (current - 1).coerceAtLeast(setting.min) }, enabled = current > setting.min)
                AppSlider(current, setting.min..setting.max, { pending = it }, Modifier.weight(1f), description = title, origin = levelOrigin(setting))
                StepButton(plus = true, { pending = (current + 1).coerceAtMost(setting.max) }, enabled = current < setting.max)
            }
        }
    }
}

/** The slider's centre for levels that run from one side to the other, such as balance. */
private fun levelOrigin(setting: Setting.Level): Int =
    if (setting.key in setOf("balance", "sc_volume_balance", "tech_balance", "clear_bass") || setting.key.startsWith("eq_")) (setting.min + setting.max) / 2 else setting.min

private const val SEND_AFTER_MS = 300L

private val TOUCH_SIDES = setOf("left", "right", "whole", "case", "dial")

/** Actions the user confirms first: restarting and powering off the earbuds (EarFun's). */
/** Choices whose pick the user confirms first: deleting a paired device from the earbuds' list. */
private val TECH_LE_AUDIO_WARNINGS = mapOf(
    "tech_le_audio" to R.string.setting_tech_le_audio_clear,
    "tech_le_audio_repair" to R.string.setting_tech_le_audio_repair,
)
private val CONFIRM_CHOICES = setOf("tech_codec_priority", "sh_peer_delete", "bose_peer_delete", "sc_peer_delete", "sc_dongle_remove", "hw_eq_delete") + TECH_LE_AUDIO_WARNINGS.keys

private val DELL_LOCALIZED_INFORMATION = setOf("dell_case_charging", "dell_conversation_focus", "dell_eq_custom", "dell_eq_save_status")
private fun needsConfirmation(key: String, active: Boolean) =
    key in CONFIRM_KEYS || key.startsWith("baseus_peer_forget_") || key.startsWith("tech_peer_link_") ||
        key in setOf("dell_find_sound", "fairbuds_find", "tech_find") && !active

/** Confirmed actions that change nothing the user could lose. */
private val HARMLESS_CONFIRMS = setOf("tech_find", "dell_create_eq", "dell_find_sound", "fairbuds_find")

private val CONFIRM_KEYS = setOf("tech_eq_save", "restart", "power_off", "sh_personalized_reset", "jbl_case_saver_remove", "sc_neck_clear", "sc_hear_id_delete", "hw_pair_new", "baseus_alarm_delete", "baseus_tip_reset", "dell_save_eq", "dell_create_eq")

/** Actions that open another app or a page instead of sending anything: Google's Find Hub for Pixel Buds. */
private val LINKS = mapOf("find_hub" to "https://www.google.com/android/find", "sk_tile" to "https://play.google.com/store/apps/details?id=com.thetileapp.tile")

@Composable
private fun groupTitle(key: String): String = if (key.startsWith("baseus_gesture_")) baseusGestureTitle(key) else stringResource(
    if (key.startsWith("jb_")) JabraLabels.GROUP[key.removePrefix("jb_")] ?: R.string.setting_group_other else when (key) {
        "dell_settings" -> R.string.setting_dell_settings
        "tech_noise" -> R.string.setting_tech_noise
        "tech_device" -> R.string.setting_tech_device
        "tech_controls" -> R.string.setting_tech_controls
        "tech_connection_group" -> R.string.setting_tech_connection_group
        "tech_announcement_group" -> R.string.setting_tech_announcement_group
        "tech_eq_group" -> R.string.setting_tech_eq_group
        "noise" -> R.string.setting_group_noise
        "nt_advanced_eq" -> R.string.setting_advanced_eq
        "codec_in_use" -> R.string.setting_group_codec
        "ef_cycle" -> R.string.setting_group_ef_cycle
        "sound" -> R.string.setting_group_sound
        "hw_pinch" -> R.string.setting_hw_pinch
        "hw_find" -> R.string.setting_group_find_hub
        "hw_voice" -> R.string.setting_hw_voice
        "hw_battery_health" -> R.string.setting_group_hw_battery_health
        "hw_scenario" -> R.string.setting_group_hw_scenario
        "touch" -> R.string.setting_group_touch
        "ambient_customize" -> R.string.setting_group_ambient_customize
        "calls" -> R.string.setting_group_calls
        "baseus_lamp" -> R.string.setting_baseus_lighting
        "baseus_peers" -> R.string.setting_baseus_peers
        "baseus_alarms" -> R.string.setting_baseus_alarms
        "baseus_alarm_editor" -> R.string.setting_baseus_alarm_editor
        "connection" -> R.string.connection
        "other" -> R.string.setting_group_other
        "sound_effects" -> R.string.setting_group_sound_effects
        "noise_adaptive" -> R.string.setting_group_noise_adaptive
        "find" -> R.string.find_earbuds
        "psap" -> R.string.setting_group_psap
        "personifi" -> R.string.setting_group_personifi
        "le_audio" -> R.string.setting_group_le_audio
        "noise_levels" -> R.string.setting_group_noise_levels
        "av_sound" -> R.string.setting_group_av_sound
        "av_device" -> R.string.setting_group_av_device
        "function_buttons" -> R.string.setting_group_function_buttons
        "dials" -> R.string.setting_group_dials
        "touch_sensitivity" -> R.string.setting_group_touch_sensitivity
        "auracast" -> R.string.setting_group_auracast
        "case" -> R.string.setting_group_case
        "case_pages" -> R.string.setting_group_case_pages
        "fit" -> R.string.setting_group_fit
        "find_hub" -> R.string.setting_group_find_hub
        "sk_tile" -> R.string.setting_group_sk_tile
        "light" -> R.string.setting_group_light
        "touch_left" -> R.string.setting_group_touch_left
        "touch_right" -> R.string.setting_group_touch_right
        "touch_case" -> R.string.setting_group_touch_case
        "touch_dial" -> R.string.setting_group_touch_dial
        "touch_buttons", "touch_default" -> R.string.touch_controls
        "sh_fit" -> R.string.setting_group_sh_fit
        "sh_auracast" -> R.string.setting_group_sh_auracast
        "sh_sensors" -> R.string.setting_group_sh_sensors
        "sleep" -> R.string.setting_group_sleep
        "sleep_sound" -> R.string.setting_group_sleep_sound
        "attention" -> R.string.setting_group_attention
        "ef_quality" -> R.string.setting_group_sound_quality
        "power" -> R.string.setting_group_power
        "ef_buttons", "sk_buttons" -> R.string.setting_group_buttons
        "sk_voice" -> R.string.setting_sk_voice_group
        "ca_eq" -> R.string.setting_ca_eq
        "ca_sound" -> R.string.setting_ca_sound
        "ca_case" -> R.string.setting_ca_case_group
        "sc_device" -> R.string.setting_sc_device
        "sc_neck" -> R.string.setting_sc_neck
        "sc_player" -> R.string.setting_sc_player
        "sc_health" -> R.string.setting_sc_health
        "sc_dongle" -> R.string.setting_sc_dongle
        "sc_tests" -> R.string.setting_sc_tests
        "sc_limit" -> R.string.setting_hearing_protection
        "sc_hear_id" -> R.string.setting_sc_hear_id
        "sc_life_nc" -> R.string.setting_eq_preset
        "sc_case" -> R.string.setting_sc_case
        "ca_touch" -> R.string.setting_ca_touch_actions
        "ca_connection" -> R.string.connection
        "oneplus_sound_switches" -> R.string.setting_group_sound
        "oneplus_head_motion" -> R.string.setting_group_head_motion
        "oneplus_peers", "sc_peers", "hw_peers" -> R.string.setting_group_peers
        "hw_saved_sounds" -> R.string.setting_hw_saved_sounds
        else -> R.string.setting_group_other
    },
)

@Composable
private fun groupNote(key: String): String? = when (key) {
    "baseus_peers" -> stringResource(R.string.setting_baseus_pair_note)
    "ef_cycle" -> stringResource(R.string.setting_group_ef_cycle_note)
    "find" -> stringResource(R.string.setting_find_note)
    "find_phone" -> stringResource(R.string.setting_find_phone_note)
    "sh_fit" -> stringResource(R.string.setting_sh_fit_note)
    "sh_auracast" -> stringResource(R.string.setting_sh_auracast_note)
    "find_hub" -> stringResource(R.string.setting_find_hub_note)
    "sk_tile" -> stringResource(R.string.setting_sk_tile_note)
    "touch_dial" -> stringResource(R.string.setting_group_touch_dial_note)
    "ef_quality" -> stringResource(R.string.setting_ef_quality_note)
    "ca_eq" -> stringResource(R.string.setting_ca_eq_note)
    "ca_connection" -> stringResource(R.string.setting_ca_codec_note)
    "ca_case" -> stringResource(R.string.setting_ca_case_note)
    "ca_sound" -> stringResource(R.string.setting_ca_balance_note)
    else -> null
}

@Composable
private fun ultButtonTitle(key: String): String? {
    if (!key.startsWith("ult_button_")) return null
    val effect = key.removePrefix("ult_button_")
    return stringResource(R.string.setting_ult_button, LocalContext.current.optionLabel("sound_effect", effect))
}

private val EF_CYCLE_MODES = listOf("off", "ambient", "anc", "wind", "adaptive")
private val EF_CYCLE_KEYS = EF_CYCLE_MODES.flatMap { listOf("ef_cycle_left_$it", "ef_cycle_right_$it") }.toSet()

/** "Left key: noise cancelling" and the like: which modes each key's noise control cycles through (EarFun's app, getKeyCustomNoiseCancelList). */
@Composable
private fun efCycleTitle(key: String): String {
    val rest = key.removePrefix("ef_cycle_")
    val side = if (rest.startsWith("left")) R.string.setting_ef_cycle_left else R.string.setting_ef_cycle_right
    val mode = when (rest.substringAfter('_')) {
        "ambient" -> R.string.setting_ef_cycle_ambient
        "anc" -> R.string.setting_ef_cycle_anc
        "wind" -> R.string.setting_ef_cycle_wind
        "adaptive" -> R.string.setting_ef_cycle_adaptive
        else -> R.string.action_off
    }
    return stringResource(R.string.setting_ef_cycle_row, stringResource(side), stringResource(mode))
}

@Composable
private fun settingTitle(key: String): String = if (key.startsWith("baseus_alarm_switch_")) key.substringAfterLast('_')
else if (key.startsWith("baseus_alarm_edit_")) stringResource(R.string.setting_baseus_alarm_edit, key.substringAfterLast('_'))
else if (key.startsWith("tech_registered_")) stringResource(R.string.setting_tech_device_name)
else if (key.startsWith("tech_peer_prompt_")) stringResource(R.string.setting_tech_peer_prompt)
else if (key.startsWith("baseus_peer_link_")) stringResource(R.string.setting_baseus_peer_connection)
else if (key.startsWith("baseus_shutter_")) stringResource(R.string.setting_baseus_shutter)
else if (key.startsWith("baseus_anc_cycle_")) stringResource(when (key.substringAfterLast('_')) {
    "0" -> R.string.action_off
    "1" -> R.string.anc_cancelling
    else -> R.string.anc_transparency
})
else if (key.startsWith("baseus_gesture_")) baseusGestureTitle(key) else if (key.startsWith("jb_")) stringResource(JabraLabels.TITLE[key.removePrefix("jb_")] ?: JabraLabels.FIXED_TITLE[key] ?: R.string.unknown) else if (key.startsWith("jbl_av_band_")) stringResource(R.string.setting_jbl_av_band, key.removePrefix("jbl_av_band_").toInt() + 1) else when (key) {
    "tech_anc_calibration" -> stringResource(R.string.setting_tech_anc_calibration)
    "tech_connected_devices" -> stringResource(R.string.setting_tech_connected_devices)
    "tech_battery_prompt" -> stringResource(R.string.setting_tech_battery_prompt)
    "tech_case_version" -> stringResource(R.string.setting_tech_case_version)
    "tech_eq_status" -> stringResource(R.string.setting_tech_eq_status)
    "tech_anc_level" -> stringResource(R.string.setting_tech_anc_level)
    "tech_ambient_level" -> stringResource(R.string.setting_tech_ambient_level)
    "tech_adaptive" -> stringResource(R.string.setting_tech_adaptive)
    "tech_ambient_style" -> stringResource(R.string.setting_tech_ambient_style)
    "tech_cycle_off" -> stringResource(R.string.setting_tech_cycle_off)
    "tech_cycle_anc" -> stringResource(R.string.setting_tech_cycle_anc)
    "tech_cycle_ambient" -> stringResource(R.string.setting_tech_cycle_ambient)
    "tech_led" -> stringResource(R.string.setting_tech_led)
    "tech_touch" -> stringResource(R.string.setting_tech_touch)
    "tech_voice_focus" -> stringResource(R.string.setting_tech_voice_focus)
    "tech_leakage" -> stringResource(R.string.setting_tech_leakage)
    "tech_ringtone" -> stringResource(R.string.setting_tech_ringtone)
    "tech_switch_playing" -> stringResource(R.string.setting_tech_switch_playing)
    "tech_call_noise" -> stringResource(R.string.setting_tech_call_noise)
    "tech_delay" -> stringResource(R.string.setting_tech_delay)
    "tech_multipoint" -> stringResource(R.string.setting_tech_multipoint)
    "tech_language" -> stringResource(R.string.setting_tech_language)
    "tech_assistant" -> stringResource(R.string.setting_tech_assistant)
    "tech_timer" -> stringResource(R.string.setting_tech_timer)
    "tech_wear" -> stringResource(R.string.setting_tech_wear)
    "tech_wear_pause" -> stringResource(R.string.setting_tech_wear_pause)
    "tech_wear_touch" -> stringResource(R.string.setting_tech_wear_touch)
    "tech_wear_resume" -> stringResource(R.string.setting_tech_wear_resume)
    "tech_spatial" -> stringResource(R.string.setting_tech_spatial)
    "tech_tracking" -> stringResource(R.string.setting_tech_tracking)
    "tech_prompt_volume" -> stringResource(R.string.setting_tech_prompt_volume)
    "tech_prompt_mode" -> stringResource(R.string.setting_tech_prompt_mode)
    "tech_le_audio", "tech_le_audio_repair" -> stringResource(R.string.setting_tech_le_audio)
    "tech_codec_priority" -> stringResource(R.string.setting_tech_codec_priority)
    "tech_balance" -> stringResource(R.string.setting_tech_balance)
    "tech_safe_volume" -> stringResource(R.string.setting_tech_safe_volume)
    "tech_key_left_0" -> stringResource(R.string.setting_tech_key_left_0)
    "tech_key_left_1" -> stringResource(R.string.setting_tech_key_left_1)
    "tech_key_left_2" -> stringResource(R.string.setting_tech_key_left_2)
    "tech_key_left_3" -> stringResource(R.string.setting_tech_key_left_3)
    "tech_key_left_4" -> stringResource(R.string.setting_tech_key_left_4)
    "tech_key_left_7" -> stringResource(R.string.setting_tech_key_left_7)
    "tech_key_left_9" -> stringResource(R.string.setting_tech_key_left_9)
    "tech_key_left_10" -> stringResource(R.string.setting_tech_key_left_10)
    "tech_key_left_11" -> stringResource(R.string.setting_tech_key_left_11)
    "tech_key_right_0" -> stringResource(R.string.setting_tech_key_right_0)
    "tech_key_right_1" -> stringResource(R.string.setting_tech_key_right_1)
    "tech_key_right_2" -> stringResource(R.string.setting_tech_key_right_2)
    "tech_key_right_3" -> stringResource(R.string.setting_tech_key_right_3)
    "tech_key_right_4" -> stringResource(R.string.setting_tech_key_right_4)
    "tech_key_right_7" -> stringResource(R.string.setting_tech_key_right_7)
    "tech_key_right_9" -> stringResource(R.string.setting_tech_key_right_9)
    "tech_key_right_10" -> stringResource(R.string.setting_tech_key_right_10)
    "tech_key_right_11" -> stringResource(R.string.setting_tech_key_right_11)
    "tech_key_button_1" -> stringResource(R.string.setting_tech_key_button_1)
    "tech_key_button_2" -> stringResource(R.string.setting_tech_key_button_2)
    "tech_key_button_5" -> stringResource(R.string.setting_tech_key_button_5)
    "tech_key_button_6" -> stringResource(R.string.setting_tech_key_button_6)
    "tech_key_button_7" -> stringResource(R.string.setting_tech_key_button_7)
    "tech_key_button_9" -> stringResource(R.string.setting_tech_key_button_9)
    "tech_key_button_10" -> stringResource(R.string.setting_tech_key_button_10)
    "tech_key_button_11" -> stringResource(R.string.setting_tech_key_button_11)
    "dell_conversation_focus" -> stringResource(R.string.noise_control)
    "dell_case_charging" -> stringResource(R.string.setting_dell_case_charging)
    "dell_case_firmware" -> stringResource(R.string.setting_dell_case_firmware)
    "dell_connected" -> stringResource(R.string.setting_dell_connected)
    "dell_busy_light" -> stringResource(R.string.setting_dell_busy_light)
    "dell_answer_call" -> stringResource(R.string.setting_dell_answer_call)
    "dell_mic_noise" -> stringResource(R.string.setting_dell_mic_noise)
    "dell_incoming_audio" -> stringResource(R.string.setting_dell_incoming_audio)
    "dell_wear_detection" -> stringResource(R.string.setting_dell_wear_detection)
    "dell_sidetone" -> stringResource(R.string.setting_dell_sidetone)
    "dell_sidetone_level" -> stringResource(R.string.setting_dell_sidetone_level)
    "dell_quick_pause" -> stringResource(R.string.setting_dell_quick_pause)
    "dell_quick_pause_sensitivity" -> stringResource(R.string.setting_dell_quick_pause_sensitivity)
    "dell_wear_pause" -> stringResource(R.string.setting_dell_wear_pause)
    "dell_wear_mute" -> stringResource(R.string.setting_dell_wear_mute)
    "dell_wear_sensitivity" -> stringResource(R.string.setting_dell_wear_sensitivity)
    "dell_earbud_answer" -> stringResource(R.string.setting_dell_earbud_answer)
    "dell_auto_off" -> stringResource(R.string.setting_dell_auto_off)
    "dell_adaptive_anc" -> stringResource(R.string.setting_dell_adaptive_anc)
    "dell_transparency_level" -> stringResource(R.string.setting_dell_transparency_level)
    "dell_eq_save_slot" -> stringResource(R.string.setting_dell_eq_save_slot)
    "dell_eq_save_status" -> stringResource(R.string.setting_dell_eq_save_status)
    "dell_eq_custom" -> stringResource(R.string.setting_dell_eq_custom)
    "dell_gesture_left_tap" -> stringResource(R.string.setting_dell_touch_left_tap)
    "dell_gesture_left_double" -> stringResource(R.string.setting_dell_touch_left_double)
    "dell_gesture_left_triple" -> stringResource(R.string.setting_dell_touch_left_triple)
    "dell_gesture_left_hold" -> stringResource(R.string.setting_dell_touch_left_hold)
    "dell_gesture_right_tap" -> stringResource(R.string.setting_dell_touch_right_tap)
    "dell_gesture_right_double" -> stringResource(R.string.setting_dell_touch_right_double)
    "dell_gesture_right_triple" -> stringResource(R.string.setting_dell_touch_right_triple)
    "dell_gesture_right_hold" -> stringResource(R.string.setting_dell_touch_right_hold)
    "dell_gesture_left_tap_call" -> stringResource(R.string.setting_dell_touch_left_tap_call)
    "dell_gesture_left_double_call" -> stringResource(R.string.setting_dell_touch_left_double_call)
    "dell_gesture_left_triple_call" -> stringResource(R.string.setting_dell_touch_left_triple_call)
    "dell_gesture_left_hold_call" -> stringResource(R.string.setting_dell_touch_left_hold_call)
    "dell_gesture_right_tap_call" -> stringResource(R.string.setting_dell_touch_right_tap_call)
    "dell_gesture_right_double_call" -> stringResource(R.string.setting_dell_touch_right_double_call)
    "dell_gesture_right_triple_call" -> stringResource(R.string.setting_dell_touch_right_triple_call)
    "dell_gesture_right_hold_call" -> stringResource(R.string.setting_dell_touch_right_hold_call)
    "sk_transparency_level" -> stringResource(R.string.setting_sk_transparency_level)
    "sk_anc_level" -> stringResource(R.string.setting_sk_anc_level)
    "sk_gaming_mode" -> stringResource(R.string.setting_sk_gaming_mode)
    "sk_wear_detect" -> stringResource(R.string.setting_sk_wear_detect)
    "sk_sidetone" -> stringResource(R.string.setting_sk_sidetone)
    "sk_touch_control" -> stringResource(R.string.setting_sk_touch_control)
    "sk_anc_profile" -> stringResource(R.string.setting_sk_anc_profile)
    "sk_transparency_profile" -> stringResource(R.string.setting_sk_transparency_profile)
    "sk_sidetone_level" -> stringResource(R.string.setting_sk_sidetone_level)
    "sk_chat_mix" -> stringResource(R.string.setting_sk_chat_mix)
    "sk_mic_gain" -> stringResource(R.string.setting_sk_mic_gain)
    "sk_adaptive_anc" -> stringResource(R.string.setting_sk_adaptive_anc)
    "sk_wear_transparency" -> stringResource(R.string.setting_sk_wear_transparency)
    "sk_crusher_active" -> stringResource(R.string.setting_sk_crusher_active)
    "sk_crusher_intensity" -> stringResource(R.string.setting_sk_crusher_intensity)
    "sk_thx_spatial" -> stringResource(R.string.setting_sk_thx_spatial)
    "sk_thx_head" -> stringResource(R.string.setting_sk_thx_head)
    "sk_thx_intensity" -> stringResource(R.string.setting_sk_thx_intensity)
    "sk_led_mode" -> stringResource(R.string.setting_sk_led_mode)
    "sk_led_brightness" -> stringResource(R.string.setting_sk_led_brightness)
    "sk_led_color" -> stringResource(R.string.setting_sk_led_color)
    "sk_personal_sound" -> stringResource(R.string.setting_sk_personal_sound)
    "sk_personal_intensity" -> stringResource(R.string.setting_sk_personal_intensity)
    "sk_crusher_mode" -> stringResource(R.string.setting_sk_crusher_mode)
    "sk_spatial" -> stringResource(R.string.setting_sk_spatial)
    "sk_reduced_prompts" -> stringResource(R.string.setting_sk_reduced_prompts)
    "sk_battery_prompt" -> stringResource(R.string.setting_sk_battery_prompt)
    "sk_language" -> stringResource(R.string.setting_sk_language)
    "sk_rbutton_left_single" -> stringResource(R.string.setting_sk_rbutton_left_single)
    "sk_rbutton_left_double" -> stringResource(R.string.setting_sk_rbutton_left_double)
    "sk_rbutton_left_triple" -> stringResource(R.string.setting_sk_rbutton_left_triple)
    "sk_rbutton_left_hold" -> stringResource(R.string.setting_sk_rbutton_left_hold)
    "sk_rbutton_right_single" -> stringResource(R.string.setting_sk_rbutton_right_single)
    "sk_rbutton_right_double" -> stringResource(R.string.setting_sk_rbutton_right_double)
    "sk_rbutton_right_triple" -> stringResource(R.string.setting_sk_rbutton_right_triple)
    "sk_rbutton_right_hold" -> stringResource(R.string.setting_sk_rbutton_right_hold)
    "sk_voice_language" -> stringResource(R.string.setting_sk_voice_language)
    "sk_button_single" -> stringResource(R.string.setting_sk_button_single)
    "sk_button_double" -> stringResource(R.string.setting_sk_button_double)
    "sk_button_triple" -> stringResource(R.string.setting_sk_button_triple)
    "sk_button_hold" -> stringResource(R.string.setting_sk_button_hold)
    "op_eq_preset" -> stringResource(R.string.setting_op_eq_preset)
    "op_noise_level" -> stringResource(R.string.setting_op_noise_level)
    "op_custom_eq" -> stringResource(R.string.setting_op_custom_eq)
    "op_spatial" -> stringResource(R.string.setting_op_spatial)
    "op_sw_4" -> stringResource(R.string.setting_op_sw_4)
    "op_sw_9" -> stringResource(R.string.setting_op_sw_9)
    "op_sw_11" -> stringResource(R.string.setting_op_sw_11)
    "op_sw_17" -> stringResource(R.string.setting_op_sw_17)
    "op_sw_19" -> stringResource(R.string.setting_op_sw_19)
    "op_sw_24" -> stringResource(R.string.setting_op_sw_24)
    "op_sw_28" -> stringResource(R.string.setting_op_sw_28)
    "op_sw_29" -> stringResource(R.string.setting_op_sw_29)
    "op_sw_50" -> stringResource(R.string.setting_op_sw_50)
    "op_sw_53" -> stringResource(R.string.setting_op_sw_53)
    "op_sw_55" -> stringResource(R.string.setting_op_sw_55)
    "op_sw_58" -> stringResource(R.string.setting_op_sw_58)
    "op_sw_59" -> stringResource(R.string.setting_op_sw_59)
    "op_prompt_volume" -> stringResource(R.string.setting_op_prompt_volume)
    "op_tap_level" -> stringResource(R.string.setting_op_tap_level)
    "op_head_motion" -> stringResource(R.string.setting_op_head_answer)
    "op_peer_connect" -> stringResource(R.string.setting_op_peer_connect)
    "op_peer_disconnect" -> stringResource(R.string.setting_op_peer_disconnect)
    "op_eq_new" -> stringResource(R.string.setting_op_eq_new)
    "ca_noise" -> stringResource(R.string.setting_ca_noise)
    "sc_wearing_detection" -> stringResource(R.string.setting_sc_wearing_detection)
    "sc_smart_play" -> stringResource(R.string.setting_sc_smart_play)
    "sc_adaptive_noise" -> stringResource(R.string.setting_sc_adaptive_noise)
    "sc_super_hearing" -> stringResource(R.string.setting_sc_super_hearing)
    "sc_call_mix" -> stringResource(R.string.setting_sc_call_mix)
    "sc_microphone" -> stringResource(R.string.setting_sc_microphone)
    "sc_press_sensitivity" -> stringResource(R.string.setting_sc_press_sensitivity)
    "sc_side_tone" -> stringResource(R.string.setting_sc_side_tone)
    "sc_vibration" -> stringResource(R.string.setting_sc_vibration)
    "sc_max_volume_switch" -> stringResource(R.string.setting_sc_max_volume_switch)
    "sc_max_volume" -> stringResource(R.string.setting_sc_max_volume)
    "sc_hear_id" -> stringResource(R.string.setting_sc_hear_id)
    "sc_life_nc_eq" -> stringResource(R.string.setting_sc_life_nc_eq)
    "sc_case_firmware" -> stringResource(R.string.setting_sc_case_firmware)
    "sc_case_notifications" -> stringResource(R.string.setting_sc_case_notifications)
    "sc_case_low_battery" -> stringResource(R.string.setting_sc_case_low_battery)
    "sc_case_charging_reminder" -> stringResource(R.string.setting_sc_case_charging_reminder)
    "sc_case_data_sync" -> stringResource(R.string.setting_sc_case_data_sync)
    "sc_case_sleep_report" -> stringResource(R.string.setting_sc_case_sleep_report)
    "sc_case_noise_alert" -> stringResource(R.string.setting_sc_case_noise_alert)
    "sc_case_biosync" -> stringResource(R.string.setting_sc_case_biosync)
    "sc_case_sleep_check" -> stringResource(R.string.setting_sc_case_sleep_check)
    "sc_case_sound" -> stringResource(R.string.setting_sc_case_sound)
    "sc_a10_alarm" -> stringResource(R.string.setting_sc_a10_alarm)
    "sc_calibrate_in_ear_result" -> stringResource(R.string.setting_sc_calibrate_in_ear_result)
    "sc_calibrate_neck_result" -> stringResource(R.string.setting_sc_calibrate_neck_result)
    "sc_neck_report" -> stringResource(R.string.setting_sc_neck_report)
    "sc_neck_tilt_front" -> stringResource(R.string.setting_sc_neck_tilt_front)
    "sc_neck_tilt_side" -> stringResource(R.string.setting_sc_neck_tilt_side)
    "sc_neck_angle" -> stringResource(R.string.setting_sc_neck_angle)
    "sc_anc_sensor" -> stringResource(R.string.setting_sc_anc_sensor)
    "sc_voice_wake" -> stringResource(R.string.setting_sc_voice_wake)
    "sc_a10_volume" -> stringResource(R.string.setting_sc_a10_volume)
    "sc_a10_play_time" -> stringResource(R.string.setting_sc_a10_play_time)
    "sc_a10_countdown" -> stringResource(R.string.setting_sc_a10_countdown)
    "sc_heart_rate" -> stringResource(R.string.setting_sc_heart_rate)
    "sc_heart_rate_value" -> stringResource(R.string.setting_sc_heart_rate_value)
    "sc_blood_oxygen" -> stringResource(R.string.setting_sc_blood_oxygen)
    "sc_steps" -> stringResource(R.string.setting_sc_steps)
    "sc_sedentary" -> stringResource(R.string.setting_sc_sedentary)
    "sc_sitting_posture" -> stringResource(R.string.setting_sc_sitting_posture)
    "sc_dongle_connect" -> stringResource(R.string.setting_sc_dongle_connect)
    "sc_dongle_remove" -> stringResource(R.string.setting_sc_dongle_remove)
    "sc_dongle_type" -> stringResource(R.string.setting_sc_dongle_type)
    "sc_dongle_low_power" -> stringResource(R.string.setting_sc_dongle_low_power)
    "sc_calibrate_table_result" -> stringResource(R.string.setting_sc_calibrate_table_result)
    "sc_calibrate_worn_result" -> stringResource(R.string.setting_sc_calibrate_worn_result)
    "sc_personal_anc_result" -> stringResource(R.string.setting_sc_personal_anc_result)
    "sc_voice_language" -> stringResource(R.string.setting_sc_voice_language)
    "sc_open_surround" -> stringResource(R.string.setting_sc_open_surround)
    "sc_open_surround_level" -> stringResource(R.string.setting_sc_open_surround_level)
    "sc_voice_commands" -> stringResource(R.string.setting_sc_voice_commands)
    "sc_super_volume" -> stringResource(R.string.setting_sc_super_volume)
    "sc_manual_shutdown" -> stringResource(R.string.setting_sc_manual_shutdown)
    "sc_light_mode" -> stringResource(R.string.setting_sc_light_mode)
    "sc_light_colour" -> stringResource(R.string.setting_sc_light_colour)
    "sc_volume_limit" -> stringResource(R.string.setting_sc_volume_limit)
    "sc_volume_limit_db" -> stringResource(R.string.setting_sc_volume_limit_db)
    "sc_mode_voice_prompt", "sc_voice_prompt" -> stringResource(R.string.setting_sc_mode_voice_prompt)
    "sc_voice_tone" -> stringResource(R.string.setting_sc_voice_tone)
    "sc_battery_alert" -> stringResource(R.string.setting_sc_battery_alert)
    "sc_nc_double_press" -> stringResource(R.string.setting_sc_nc_double_press)
    "sc_mfb_hold" -> stringResource(R.string.setting_sc_mfb_hold)
    "sc_volume_balance" -> stringResource(R.string.setting_sc_volume_balance)
    "sc_power_off_tone" -> stringResource(R.string.setting_sc_power_off_tone)
    "sc_connect_tone" -> stringResource(R.string.setting_sc_connect_tone)
    "sc_easy_chat" -> stringResource(R.string.setting_sc_easy_chat)
    "sc_sound_field" -> stringResource(R.string.setting_sc_sound_field)
    "sc_call_noise" -> stringResource(R.string.setting_sc_call_noise)
    "sc_voice_pickup" -> stringResource(R.string.setting_sc_voice_pickup)
    "sc_in_ear_tone" -> stringResource(R.string.setting_sc_in_ear_tone)
    "sc_bass_up" -> stringResource(R.string.setting_sc_bass_up)
    "sc_spatial_audio" -> stringResource(R.string.setting_sc_spatial_audio)
    "sc_low_battery_prompt" -> stringResource(R.string.setting_sc_low_battery_prompt)
    "sc_ambient_sound_prompt" -> stringResource(R.string.setting_sc_ambient_sound_prompt)
    "sc_sound_leak_compensation" -> stringResource(R.string.setting_sc_sound_leak_compensation)
    "sc_auto_power_off" -> stringResource(R.string.setting_sc_auto_power_off)
    "ca_balance" -> stringResource(R.string.setting_ca_balance)
    "ca_peer_connect" -> stringResource(R.string.setting_ca_peer_connect)
    "ca_peer_disconnect" -> stringResource(R.string.setting_ca_peer_disconnect)
    "ca_tp_tap_left" -> stringResource(R.string.setting_ca_tp_tap_left)
    "ca_tp_tap_right" -> stringResource(R.string.setting_ca_tp_tap_right)
    "ca_tp_double_tap_left" -> stringResource(R.string.setting_ca_tp_double_tap_left)
    "ca_tp_double_tap_right" -> stringResource(R.string.setting_ca_tp_double_tap_right)
    "ca_tp_triple_tap_left" -> stringResource(R.string.setting_ca_tp_triple_tap_left)
    "ca_tp_triple_tap_right" -> stringResource(R.string.setting_ca_tp_triple_tap_right)
    "ca_tp_long_press_left" -> stringResource(R.string.setting_ca_tp_long_press_left)
    "ca_tp_long_press_right" -> stringResource(R.string.setting_ca_tp_long_press_right)
    "ca_gesture_pairing_mode" -> stringResource(R.string.setting_ca_pairing_mode_control)
    "ca_gesture_wear_detect" -> stringResource(R.string.setting_ca_wear_detect_control)
    "ca_case_power" -> stringResource(R.string.setting_ca_case_power)
    "ca_case_pairing" -> stringResource(R.string.setting_ca_case_pairing)
    "ca_case_reset" -> stringResource(R.string.setting_ca_case_reset)
    "ca_codec_sbc" -> "SBC"
    "ca_codec_aac" -> "AAC"
    "ca_codec_aptx" -> "aptX"
    "ca_codec_aptx_adaptive" -> "aptX Adaptive"
    "ca_codec_aptx_lossless" -> "aptX Lossless"
    "ca_codec_aptx_hd" -> "aptX HD"
    "ca_codec_aptx_ll" -> "aptX Low Latency"
    "ca_codec_ldac" -> "LDAC"
    "ca_codec_lhdc" -> "LHDC"
    "ca_codec_lc3" -> "LC3"
    "ca_toggle_normal" -> stringResource(R.string.setting_ca_toggle_normal)
    "ca_toggle_anc" -> stringResource(R.string.setting_ca_toggle_anc)
    "ca_toggle_transparency" -> stringResource(R.string.setting_ca_toggle_transparency)
    "ca_gaming" -> stringResource(R.string.setting_ca_gaming)
    "ca_mono" -> stringResource(R.string.setting_ca_mono)
    "ca_sleep" -> stringResource(R.string.setting_ca_sleep)
    "ca_loudness" -> stringResource(R.string.setting_ca_loudness)
    "ca_side_tone" -> stringResource(R.string.setting_ca_side_tone)
    "ca_spatial" -> stringResource(R.string.setting_ca_spatial)
    "ca_proximity" -> stringResource(R.string.setting_ca_proximity)
    "ca_find_alert" -> stringResource(R.string.setting_ca_find_alert)
    "ca_auto_off" -> stringResource(R.string.setting_ca_auto_off)
    "ca_gesture_play_pause" -> stringResource(R.string.setting_ca_play_pause)
    "ca_gesture_next" -> stringResource(R.string.setting_ca_next)
    "ca_gesture_previous" -> stringResource(R.string.setting_ca_previous)
    "ca_gesture_mic_mute" -> stringResource(R.string.setting_ca_mic_mute)
    "ca_gesture_volume_up" -> stringResource(R.string.setting_ca_volume_up)
    "ca_gesture_volume_down" -> stringResource(R.string.setting_ca_volume_down)
    "ca_gesture_accept_call" -> stringResource(R.string.setting_ca_accept_call)
    "ca_gesture_reject_call" -> stringResource(R.string.setting_ca_reject_call)
    "ca_gesture_end_call" -> stringResource(R.string.setting_ca_end_call)
    "ca_gesture_assistant" -> stringResource(R.string.setting_ca_assistant)
    "ca_gesture_transparency" -> stringResource(R.string.setting_ca_transparency_control)
    "ca_gesture_anc" -> stringResource(R.string.setting_ca_anc_control)
    "ca_gesture_ambient_modes" -> stringResource(R.string.setting_ca_ambient_modes_control)
    "ca_gesture_gaming" -> stringResource(R.string.setting_ca_gaming_control)
    "ca_ambient" -> stringResource(R.string.setting_ambient_sound)
    "ca_ambient_level" -> stringResource(R.string.setting_ca_ambient_level)
    "ca_preset" -> stringResource(R.string.setting_ca_preset)
    "ca_codec" -> stringResource(R.string.setting_ca_codec)
    "ca_language" -> stringResource(R.string.setting_ca_language)
    // The Melomania app labels its five sliders' ends and middle Bass, Mid-Range and Treble.
    "ca_band_1" -> stringResource(R.string.setting_ca_band_bass)
    "ca_band_2" -> stringResource(R.string.setting_ca_band, 2)
    "ca_band_3" -> stringResource(R.string.setting_ca_band_mid)
    "ca_band_4" -> stringResource(R.string.setting_ca_band, 4)
    "ca_band_5" -> stringResource(R.string.setting_ca_band_treble)
    "ca_control_play_pause" -> stringResource(R.string.setting_ca_play_pause)
    "ca_control_next" -> stringResource(R.string.setting_ca_next)
    "ca_control_previous" -> stringResource(R.string.setting_ca_previous)
    "ca_control_volume_up" -> stringResource(R.string.setting_ca_volume_up)
    "ca_control_volume_down" -> stringResource(R.string.setting_ca_volume_down)
    "ca_control_accept_call" -> stringResource(R.string.setting_ca_accept_call)
    "ca_control_reject_call" -> stringResource(R.string.setting_ca_reject_call)
    "ca_control_end_call" -> stringResource(R.string.setting_ca_end_call)
    "ca_control_assistant" -> stringResource(R.string.setting_ca_assistant)
    "ca_control_ambient" -> stringResource(R.string.setting_ca_ambient_control)
    "ambient_sound" -> stringResource(R.string.setting_ambient_sound)
    "anc" -> stringResource(R.string.setting_anc)
    "ambient_aware" -> stringResource(R.string.setting_ambient_aware)
    "talk_thru" -> stringResource(R.string.setting_talk_thru)
    "adaptive" -> stringResource(R.string.setting_adaptive_audio)
    "adaptive_level" -> stringResource(R.string.setting_adaptive_level)
    "conversation_awareness" -> stringResource(R.string.setting_conversation_awareness)
    "personalized_volume" -> stringResource(R.string.setting_personalized_volume)
    "press_speed" -> stringResource(R.string.setting_press_speed)
    "hold_duration" -> stringResource(R.string.setting_hold_duration)
    "volume_swipe" -> stringResource(R.string.setting_volume_swipe)
    "volume_swipe_length" -> stringResource(R.string.setting_volume_swipe_length)
    "ear_detection" -> stringResource(R.string.setting_ear_detection)
    "allow_off" -> stringResource(R.string.setting_allow_off)
    "microphone" -> stringResource(R.string.setting_microphone)
    "sleep_detection" -> stringResource(R.string.setting_sleep_detection)
    "in_case_tone" -> stringResource(R.string.setting_in_case_tone)
    "crown_reversed" -> stringResource(R.string.setting_crown_reversed)
    "chime_volume" -> stringResource(R.string.setting_chime_volume)
    "call_press_once" -> stringResource(R.string.setting_call_press_once)
    "cycle_off" -> stringResource(R.string.setting_cycle_mode, stringResource(R.string.action_off))
    "cycle_anc" -> stringResource(R.string.setting_cycle_mode, stringResource(R.string.setting_anc))
    "cycle_transparency" -> stringResource(R.string.setting_cycle_mode, stringResource(R.string.anc_transparency))
    "cycle_adaptive" -> stringResource(R.string.setting_cycle_mode, stringResource(R.string.scene_adaptive))
    "auto_off" -> stringResource(R.string.auto_shutdown)
    "sleep_timer" -> stringResource(R.string.setting_sleep_timer)
    "sleep_noise_canceling" -> stringResource(R.string.setting_sleep_noise_canceling)
    "sleep_listening_mode" -> stringResource(R.string.setting_sleep_listening_mode)
    "sleep_default_listening_mode" -> stringResource(R.string.setting_sleep_default_listening_mode)
    "sleep_noise_canceling_prompt" -> stringResource(R.string.setting_sleep_noise_canceling_prompt)
    "sleep_listening_mode_prompt" -> stringResource(R.string.setting_sleep_listening_mode_prompt)
    "sleep_auto_power_off_prompt" -> stringResource(R.string.setting_sleep_auto_power_off_prompt)
    "sleep_calls_during_bluetooth" -> stringResource(R.string.setting_sleep_calls_during_bluetooth)
    "power_off_timer" -> stringResource(R.string.setting_power_off_timer)
    "light_mode" -> stringResource(R.string.setting_light_mode)
    "light_colour" -> stringResource(R.string.setting_light_colour)
    "relieve_pressure" -> stringResource(R.string.setting_relieve_pressure)
    "ambient_volume" -> stringResource(R.string.setting_ambient_volume)
    "voice_focus" -> stringResource(R.string.setting_voice_focus)
    "extra_loud" -> stringResource(R.string.setting_extra_loud)
    "anc_level" -> stringResource(R.string.setting_anc_level)
    "noise_one_earbud" -> stringResource(R.string.setting_noise_one_earbud)
    "voice_detect" -> stringResource(R.string.setting_voice_detect)
    "voice_detect_wait" -> stringResource(R.string.setting_voice_detect_wait)
    "balance" -> stringResource(R.string.setting_balance)
    "ambient_custom" -> stringResource(R.string.setting_ambient_custom)
    "ambient_custom_left" -> stringResource(R.string.setting_ambient_custom_left)
    "ambient_custom_right" -> stringResource(R.string.setting_ambient_custom_right)
    "ambient_custom_tone" -> stringResource(R.string.setting_ambient_custom_tone)
    "touch_controls" -> stringResource(R.string.touch_controls)
    "touch_lock" -> stringResource(R.string.setting_touch_lock)
    "touch_single" -> stringResource(R.string.setting_touch_single)
    "touch_double" -> stringResource(R.string.setting_touch_double)
    "touch_triple" -> stringResource(R.string.setting_touch_triple)
    "touch_hold" -> stringResource(R.string.setting_touch_hold)
    "touch_double_call" -> stringResource(R.string.setting_touch_double_call)
    "touch_hold_call" -> stringResource(R.string.setting_touch_hold_call)
    "hold_left" -> stringResource(R.string.setting_hold_side, stringResource(R.string.left))
    "hold_right" -> stringResource(R.string.setting_hold_side, stringResource(R.string.right))
    "hold_cycle" -> stringResource(R.string.setting_hold_cycle)
    "hold_cycle_left" -> stringResource(R.string.setting_hold_cycle_side, stringResource(R.string.left))
    "hold_cycle_right" -> stringResource(R.string.setting_hold_cycle_side, stringResource(R.string.right))
    "edge_double_tap" -> stringResource(R.string.setting_edge_double_tap)
    "extra_clear_call" -> stringResource(R.string.setting_extra_clear_call)
    "sidetone" -> stringResource(R.string.setting_sidetone)
    "call_path" -> stringResource(R.string.setting_call_path)
    "seamless_connection" -> stringResource(R.string.setting_seamless_connection)
    "voice_wakeup" -> stringResource(R.string.setting_voice_wakeup)
    "auto_pause" -> stringResource(R.string.setting_auto_pause)
    "siren_detect" -> stringResource(R.string.setting_siren_detect)
    "adaptive_volume" -> stringResource(R.string.setting_adaptive_volume)
    "conversation_boost" -> stringResource(R.string.setting_conversation_boost)
    "wind_reduction" -> stringResource(R.string.setting_wind_reduction)
    "speak_to_chat" -> stringResource(R.string.setting_speak_to_chat)
    "clear_bass" -> stringResource(R.string.setting_clear_bass)
    "dsee" -> stringResource(R.string.setting_dsee)
    "pause_taken_off" -> stringResource(R.string.setting_pause_taken_off)
    "bose_conversation_mode" -> stringResource(R.string.setting_bose_conversation_mode)
    "bose_default_mode" -> stringResource(R.string.setting_bose_default_mode)
    "bose_modes_persist" -> stringResource(R.string.setting_bose_modes_persist)
    "bose_latency" -> stringResource(R.string.setting_bose_latency)
    "bose_volume" -> stringResource(R.string.setting_bose_volume)
    "bose_on_head" -> stringResource(R.string.setting_bose_on_head)
    "bose_on_head_play" -> stringResource(R.string.setting_bose_on_head_play)
    "bose_on_head_answer" -> stringResource(R.string.setting_bose_on_head_answer)
    "bose_on_head_transparency" -> stringResource(R.string.setting_bose_on_head_transparency)
    "bose_le_audio" -> stringResource(R.string.setting_bose_le_audio)
    "bose_volume_control" -> stringResource(R.string.setting_bose_volume_control)
    "bose_teams_button" -> stringResource(R.string.setting_bose_teams_button)
    "bose_auto_aware" -> stringResource(R.string.setting_bose_auto_aware)
    "bose_head_gesture" -> stringResource(R.string.setting_bose_head_gesture)
    "bose_flip_to_off" -> stringResource(R.string.setting_bose_flip_to_off)
    "bose_motion_auto_off" -> stringResource(R.string.setting_bose_motion_auto_off)
    "bose_disable_touch" -> stringResource(R.string.setting_bose_disable_touch)
    "bose_touch_controls" -> stringResource(R.string.touch_controls)
    "bose_auto_volume" -> stringResource(R.string.setting_bose_auto_volume)
    "bose_cnc_persistence" -> stringResource(R.string.setting_bose_cnc_persistence)
    "bose_anc" -> stringResource(R.string.setting_bose_anc)
    "bose_wind_block" -> stringResource(R.string.setting_bose_wind_block)
    "bose_alert_ringtone" -> stringResource(R.string.setting_bose_alert_ringtone)
    "bose_alert_haptics" -> stringResource(R.string.setting_bose_alert_haptics)
    "voice_guidance" -> stringResource(R.string.setting_voice_guidance)
    "connection_priority" -> stringResource(R.string.setting_sony_connection_priority)
    "assign_left" -> stringResource(R.string.setting_sony_assign_side, stringResource(R.string.left))
    "assign_right" -> stringResource(R.string.setting_sony_assign_side, stringResource(R.string.right))
    "assign_custom" -> stringResource(R.string.setting_sony_assign_custom)
    "assign_c" -> stringResource(R.string.setting_sony_assign_c)
    "assign_nc_amb" -> stringResource(R.string.setting_sony_assign_nc_amb)
    "spatial_audio_mode" -> stringResource(R.string.setting_bose_spatial_audio)
    "bose_button_0" -> stringResource(R.string.setting_bose_button_noise)
    "bose_button_2" -> stringResource(R.string.setting_bose_button_assistant)
    "bose_button_3" -> stringResource(R.string.setting_bose_button_shortcut_side, stringResource(R.string.right))
    "bose_button_4" -> stringResource(R.string.setting_bose_button_shortcut_side, stringResource(R.string.left))
    "bose_button_16" -> stringResource(R.string.setting_bose_button_action)
    "bose_button_128" -> stringResource(R.string.setting_bose_button_shortcut)
    "audio_mode" -> stringResource(R.string.setting_audio_mode)
    "anr" -> stringResource(R.string.setting_anr)
    "noise_level", "bose_anc_level" -> stringResource(R.string.setting_noise_level)
    "eq_bass" -> stringResource(R.string.setting_eq_bass)
    "eq_low_mid" -> stringResource(R.string.setting_eq_low_mid)
    "eq_mid" -> stringResource(R.string.setting_eq_mid)
    "eq_high_mid" -> stringResource(R.string.setting_eq_high_mid)
    "eq_treble" -> stringResource(R.string.setting_eq_treble)
    "hw_pinch_answer" -> stringResource(R.string.setting_hw_pinch_answer)
    "hw_pinch_reject" -> stringResource(R.string.setting_hw_pinch_reject)
    "hw_pinch_play" -> stringResource(R.string.setting_hw_pinch_play)
    "hw_pinch_next" -> stringResource(R.string.setting_hw_pinch_next)
    "hw_pinch_previous" -> stringResource(R.string.setting_hw_pinch_previous)
    "hw_pinch_hold_left" -> stringResource(R.string.setting_hw_pinch_hold_left)
    "hw_pinch_hold_right" -> stringResource(R.string.setting_hw_pinch_hold_right)
    "hw_glasses_double_left" -> stringResource(R.string.setting_hw_glasses_double_left)
    "hw_glasses_double_right" -> stringResource(R.string.setting_hw_glasses_double_right)
    "hw_touch_enabled" -> stringResource(R.string.setting_hw_touch_enabled)
    "hw_glasses_press" -> stringResource(R.string.setting_hw_glasses_press)
    "hw_glasses_hold" -> stringResource(R.string.setting_hw_glasses_hold)
    "hw_swipe_left" -> stringResource(R.string.setting_hw_swipe_left)
    "hw_swipe_right" -> stringResource(R.string.setting_hw_swipe_right)
    "hw_greeting" -> stringResource(R.string.setting_hw_greeting)
    "hw_saving" -> stringResource(R.string.setting_hw_saving)
    "hw_glasses_wear" -> stringResource(R.string.setting_hw_glasses_wear)
    "hw_nod" -> stringResource(R.string.setting_hw_nod)
    "hw_shake" -> stringResource(R.string.setting_hw_shake)
    "hw_awareness_level" -> stringResource(R.string.setting_hw_awareness_level)
    "hw_ring_left" -> stringResource(R.string.setting_hw_ring_left)
    "hw_ring_right" -> stringResource(R.string.setting_hw_ring_right)
    "hw_language" -> stringResource(R.string.setting_hw_language)
    "hw_double_left" -> stringResource(R.string.setting_hw_double_left)
    "hw_double_right" -> stringResource(R.string.setting_hw_double_right)
    "hw_triple_left" -> stringResource(R.string.setting_hw_triple_left)
    "hw_triple_right" -> stringResource(R.string.setting_hw_triple_right)
    "hw_hold_left" -> stringResource(R.string.setting_hw_hold_left)
    "hw_hold_right" -> stringResource(R.string.setting_hw_hold_right)
    "hw_hold_call" -> stringResource(R.string.setting_hw_hold_call)
    "hw_hold" -> stringResource(R.string.setting_hw_hold)
    "hw_cycle_left" -> stringResource(R.string.setting_hw_cycle_left)
    "hw_cycle_right" -> stringResource(R.string.setting_hw_cycle_right)
    "hw_power_tap" -> stringResource(R.string.setting_hw_power_tap)
    "hw_swipe" -> stringResource(R.string.setting_hw_swipe)
    "hw_auto_pause" -> stringResource(R.string.setting_hw_auto_pause)
    "hw_low_latency" -> stringResource(R.string.setting_hw_low_latency)
    "hw_anc_adjust" -> stringResource(R.string.setting_hw_anc_adjust)
    "hw_quality" -> stringResource(R.string.setting_hw_quality)
    "hw_single_anc" -> stringResource(R.string.setting_hw_single_anc)
    "hw_adaptive_volume" -> stringResource(R.string.setting_hw_adaptive_volume)
    "hw_conversation" -> stringResource(R.string.setting_hw_conversation)
    "hw_head_control" -> stringResource(R.string.setting_hw_head_control)
    "hw_case_sound" -> stringResource(R.string.setting_hw_case_sound)
    "hw_noisy_volume" -> stringResource(R.string.setting_hw_noisy_volume)
    "hw_voice_control" -> stringResource(R.string.setting_hw_voice_control)
    "hw_spatial" -> stringResource(R.string.setting_hw_spatial)
    "hw_spatial_off" -> stringResource(R.string.setting_hw_spatial_off)
    "hw_spatial_fixed" -> stringResource(R.string.setting_hw_spatial_fixed)
    "hw_spatial_tracking" -> stringResource(R.string.setting_hw_spatial_tracking)
    "hw_spatial_scene" -> stringResource(R.string.setting_hw_spatial_scene)
    "hw_scene_default" -> stringResource(R.string.setting_hw_scene_default)
    "hw_scene_theater" -> stringResource(R.string.setting_hw_scene_theater)
    "hw_scene_cinema" -> stringResource(R.string.setting_hw_scene_cinema)
    "hw_scene_hall" -> stringResource(R.string.setting_hw_scene_hall)
    "hw_wind_noise" -> stringResource(R.string.setting_hw_wind_noise)
    "hw_rest" -> stringResource(R.string.setting_hw_rest)
    "hw_hd_call" -> stringResource(R.string.setting_hw_hd_call)
    "hw_pickup" -> stringResource(R.string.setting_hw_pickup)
    "hw_pickup_voices" -> stringResource(R.string.setting_hw_pickup_voices)
    "hw_pickup_surroundings" -> stringResource(R.string.setting_hw_pickup_surroundings)
    "hw_ear_tip" -> stringResource(R.string.setting_hw_ear_tip)
    "hw_tips_silicone" -> stringResource(R.string.setting_hw_tips_silicone)
    "hw_tips_foam" -> stringResource(R.string.setting_hw_tips_foam)
    "hw_drop" -> stringResource(R.string.setting_hw_drop)
    "hw_swipe_side_left" -> stringResource(R.string.setting_hw_swipe_side_left)
    "hw_swipe_side_right" -> stringResource(R.string.setting_hw_swipe_side_right)
    "hw_voice_wake" -> stringResource(R.string.setting_hw_voice_wake)
    "hw_auto_lr" -> stringResource(R.string.setting_hw_auto_lr)
    "hw_smart_charge" -> stringResource(R.string.setting_hw_smart_charge)
    "hw_light_call" -> stringResource(R.string.setting_hw_light_call)
    "hw_light_media" -> stringResource(R.string.setting_hw_light_media)
    "hw_cycles_left" -> stringResource(R.string.setting_hw_cycles_left)
    "hw_cycles_right" -> stringResource(R.string.setting_hw_cycles_right)
    "hw_adaptive_sensitivity" -> stringResource(R.string.setting_hw_adaptive_sensitivity)
    "hw_pair_new" -> stringResource(R.string.setting_hw_pair_new)
    "hw_scene_detection" -> stringResource(R.string.setting_hw_scene_detection)
    "hw_game" -> stringResource(R.string.setting_hw_game)
    "hw_game_lock" -> stringResource(R.string.setting_hw_game_lock)
    "hw_game_latency" -> stringResource(R.string.setting_hw_game_latency)
    "hw_game_sound" -> stringResource(R.string.setting_hw_game_sound)
    "hw_sleep" -> stringResource(R.string.setting_hw_sleep)
    "hw_sleep_timer" -> stringResource(R.string.setting_hw_sleep_timer)
    "hw_sleep_mute" -> stringResource(R.string.setting_hw_sleep_mute)
    "hw_sleep_state" -> stringResource(R.string.setting_hw_sleep_state)
    "multipoint" -> stringResource(R.string.setting_multipoint)
    "bose_peer_connect", "sc_peer_connect", "hw_peer_connect" -> stringResource(R.string.setting_bose_peer_connect)
    "bose_peer_disconnect", "sc_peer_disconnect", "hw_peer_disconnect" -> stringResource(R.string.setting_bose_peer_disconnect)
    "hw_peer_preferred" -> stringResource(R.string.setting_hw_peer_preferred)
    "hw_eq_delete" -> stringResource(R.string.setting_hw_eq_delete)
    "hw_peer_auto_on" -> stringResource(R.string.setting_hw_peer_auto_on)
    "hw_peer_auto_off" -> stringResource(R.string.setting_hw_peer_auto_off)
    "bose_peer_delete", "sc_peer_delete" -> stringResource(R.string.setting_sh_peer_delete)
    "bose_pairing_mode", "sc_pairing_mode" -> stringResource(R.string.setting_bose_pairing_mode)
    "auto_answer" -> stringResource(R.string.setting_auto_answer)
    "voice_prompts" -> stringResource(R.string.setting_voice_prompts)
    "jbl_smart_audio_video" -> stringResource(R.string.setting_jbl_smart_audio_video)
    "jbl_voice_aware" -> stringResource(R.string.setting_jbl_voice_aware)
    "jbl_safe_sound" -> stringResource(R.string.setting_jbl_safe_sound)
    "jbl_psap" -> stringResource(R.string.setting_jbl_psap)
    "jbl_personifi" -> stringResource(R.string.setting_jbl_personifi)
    "jbl_le_audio" -> stringResource(R.string.setting_jbl_le_audio)
    "jbl_case_find" -> stringResource(R.string.setting_jbl_case_find)
    "jbl_anc_level" -> stringResource(R.string.setting_jbl_anc_level)
    "jbl_av_anc" -> stringResource(R.string.setting_jbl_av_anc)
    "jbl_av_ambient" -> stringResource(R.string.setting_jbl_av_ambient)
    "jbl_av_raw_left" -> stringResource(R.string.setting_jbl_av_raw_left)
    "jbl_av_raw_right" -> stringResource(R.string.setting_jbl_av_raw_right)
    "jbl_av_eq" -> stringResource(R.string.setting_jbl_av_eq)
    "jbl_av_auto_off" -> stringResource(R.string.setting_jbl_av_auto_off)
    "jbl_av_prompts" -> stringResource(R.string.setting_jbl_av_prompts)
    "jbl_av_smart_button" -> stringResource(R.string.setting_jbl_av_smart_button)
    "jbl_function_button" -> stringResource(R.string.setting_jbl_function_button)
    "jbl_sens_left" -> stringResource(R.string.setting_jbl_sens_left)
    "jbl_sens_right" -> stringResource(R.string.setting_jbl_sens_right)
    "jbl_touch_panel" -> stringResource(R.string.setting_jbl_touch_panel)
    "jbl_dial_1" -> stringResource(R.string.setting_jbl_dial_1)
    "jbl_dial_2" -> stringResource(R.string.setting_jbl_dial_2)
    "jbl_mic_button" -> stringResource(R.string.setting_jbl_mic_button)
    "jbl_leakage_comp" -> stringResource(R.string.setting_jbl_leakage_comp)
    "jbl_ear_canal_comp" -> stringResource(R.string.setting_jbl_ear_canal_comp)
    "jbl_aa_level" -> stringResource(R.string.setting_jbl_aa_level)
    "jbl_case_unlock" -> stringResource(R.string.setting_jbl_case_unlock)
    "jbl_case_saver" -> stringResource(R.string.setting_jbl_case_saver)
    "jbl_psap_balance" -> stringResource(R.string.setting_jbl_psap_balance)
    "jbl_psap_gain" -> stringResource(R.string.setting_jbl_psap_gain)
    "jbl_case_brightness" -> stringResource(R.string.setting_jbl_case_brightness)
    "jbl_case_notifications" -> stringResource(R.string.setting_jbl_case_notifications)
    "jbl_case_preview" -> stringResource(R.string.setting_jbl_case_preview)
    "jbl_case_screen_time" -> stringResource(R.string.setting_jbl_case_screen_time)
    "jbl_case_language" -> stringResource(R.string.setting_jbl_case_language)
    "jbl_case_wake" -> stringResource(R.string.setting_jbl_case_wake)
    "jbl_case_wake_tap" -> stringResource(R.string.setting_jbl_case_wake_tap)
    "jbl_case_version" -> stringResource(R.string.setting_jbl_case_version)
    "jbl_case_latest" -> stringResource(R.string.setting_jbl_case_latest)
    "jbl_fit_noise" -> stringResource(R.string.setting_jbl_fit_noise)
    "jbl_canal_result" -> stringResource(R.string.setting_jbl_canal_result)
    "jbl_ear_tips" -> stringResource(R.string.setting_jbl_ear_tips)
    "jbl_seal_left" -> stringResource(R.string.setting_jbl_seal_left)
    "jbl_psap_noise" -> stringResource(R.string.setting_jbl_psap_noise)
    "jbl_psap_voice" -> stringResource(R.string.setting_jbl_psap_voice)
    "jbl_case_24h" -> stringResource(R.string.setting_jbl_case_24h)
    "jbl_noise_left" -> stringResource(R.string.setting_jbl_noise_left)
    "jbl_noise_right" -> stringResource(R.string.setting_jbl_noise_right)
    "jbl_auracast_add" -> stringResource(R.string.setting_jbl_auracast_add)
    "jbl_auracast_code" -> stringResource(R.string.setting_jbl_auracast_code)
    "jbl_auracast_source" -> stringResource(R.string.setting_jbl_auracast_source)
    "jbl_auracast_subgroup" -> stringResource(R.string.setting_jbl_auracast_subgroup)
    "jbl_seal_right" -> stringResource(R.string.setting_jbl_seal_right)
    "jbl_case_page_ambient" -> stringResource(R.string.setting_jbl_case_page_ambient)
    "jbl_case_page_equalizer" -> stringResource(R.string.setting_jbl_case_page_equalizer)
    "jbl_case_page_speak_to_chat" -> stringResource(R.string.setting_jbl_case_page_speak_to_chat)
    "jbl_case_page_spatial" -> stringResource(R.string.setting_jbl_case_page_spatial)
    "jbl_case_page_low_eq" -> stringResource(R.string.setting_jbl_case_page_low_eq)
    "jbl_case_page_voice_aware" -> stringResource(R.string.setting_jbl_case_page_voice_aware)
    "jbl_case_page_auto_pause" -> stringResource(R.string.setting_jbl_case_page_auto_pause)
    "jbl_case_page_silent_now" -> stringResource(R.string.setting_jbl_case_page_silent_now)
    "jbl_case_page_in_case" -> stringResource(R.string.setting_jbl_case_page_in_case)
    "jbl_case_page_timer" -> stringResource(R.string.setting_jbl_case_page_timer)
    "jbl_case_page_wallpaper" -> stringResource(R.string.setting_jbl_case_page_wallpaper)
    "jbl_case_page_notification" -> stringResource(R.string.setting_jbl_case_page_notification)
    "jbl_case_page_find" -> stringResource(R.string.setting_jbl_case_page_find)
    "jbl_case_page_flashlight" -> stringResource(R.string.setting_jbl_case_page_flashlight)
    "jbl_case_page_music" -> stringResource(R.string.setting_jbl_case_page_music)
    "jbl_case_page_volume" -> stringResource(R.string.setting_jbl_case_page_volume)
    "jbl_case_page_brightness" -> stringResource(R.string.setting_jbl_case_page_brightness)
    "jbl_case_page_language" -> stringResource(R.string.setting_jbl_case_page_language)
    "jbl_case_page_time24" -> stringResource(R.string.setting_jbl_case_page_time24)
    "jbl_spatial" -> stringResource(R.string.setting_jbl_spatial)
    "jbl_call_effect" -> stringResource(R.string.setting_jbl_call_effect)
    "jbl_audio_limiter" -> stringResource(R.string.setting_jbl_audio_limiter)
    "jbl_speak_to_chat" -> stringResource(R.string.setting_jbl_speak_to_chat)
    "jbl_hi_res" -> stringResource(R.string.setting_jbl_hi_res)
    "jbl_touch_left", "jbl_touch_right" -> stringResource(R.string.touch_controls)
    "jbl_ui4_button" -> stringResource(R.string.setting_jbl_place_button)
    "jbl_ui4_panel" -> stringResource(R.string.setting_jbl_place_touch_panel)
    "jbl_adaptive_anc" -> stringResource(R.string.setting_jbl_adaptive_anc)
    "jbl_low_volume_eq" -> stringResource(R.string.setting_jbl_low_volume_eq)
    "jbl_auto_compensation" -> stringResource(R.string.setting_jbl_auto_compensation)
    "sidetone_level" -> stringResource(R.string.setting_sidetone)
    "find_mute_left" -> stringResource(R.string.setting_find_mute, stringResource(R.string.left))
    "find_mute_right" -> stringResource(R.string.setting_find_mute, stringResource(R.string.right))
    // SOUNDPEATS (SoundpeatsSettings)
    "sp_dynamic_eq" -> stringResource(R.string.setting_sp_dynamic_eq)
    "sp_dynamic_bass" -> stringResource(R.string.setting_dynamic_bass)
    "sp_movie_mode" -> stringResource(R.string.setting_movie_mode)
    "sp_spatial_audio" -> stringResource(R.string.setting_sp_spatial_audio)
    "sp_dolby" -> stringResource(R.string.setting_dolby)
    "sp_personal_volume" -> stringResource(R.string.setting_personalized_volume)
    "sp_panoramic_sound" -> stringResource(R.string.setting_panoramic_sound)
    "baseus_anc_scene" -> stringResource(R.string.setting_baseus_anc_scene)
    "baseus_double_press" -> stringResource(R.string.setting_baseus_double_press)
    "baseus_triple_press" -> stringResource(R.string.setting_baseus_triple_press)
    "baseus_hold" -> stringResource(R.string.setting_baseus_hold)
    "baseus_sleep_mode" -> stringResource(R.string.setting_sleep_mode)
    "baseus_desktop_mode" -> stringResource(R.string.setting_baseus_desktop_mode)
    "baseus_low_frequency" -> stringResource(R.string.setting_baseus_low_frequency)
    "baseus_enhanced_battery" -> stringResource(R.string.setting_baseus_enhanced_battery)
    "baseus_alarm_time" -> stringResource(R.string.setting_baseus_alarm_time)
    "baseus_alarm_enabled" -> stringResource(R.string.setting_baseus_alarm_enabled)
    "baseus_alarm_volume" -> stringResource(R.string.setting_baseus_alarm_volume)
    "baseus_alarm_snooze" -> stringResource(R.string.setting_baseus_alarm_snooze)
    "baseus_alarm_sound" -> stringResource(R.string.setting_baseus_alarm_sound)
    "baseus_alarm_monday" -> stringResource(R.string.setting_baseus_alarm_monday)
    "baseus_alarm_tuesday" -> stringResource(R.string.setting_baseus_alarm_tuesday)
    "baseus_alarm_wednesday" -> stringResource(R.string.setting_baseus_alarm_wednesday)
    "baseus_alarm_thursday" -> stringResource(R.string.setting_baseus_alarm_thursday)
    "baseus_alarm_friday" -> stringResource(R.string.setting_baseus_alarm_friday)
    "baseus_alarm_saturday" -> stringResource(R.string.setting_baseus_alarm_saturday)
    "baseus_alarm_sunday" -> stringResource(R.string.setting_baseus_alarm_sunday)
    "baseus_dynamic_sound" -> stringResource(R.string.setting_baseus_dynamic_sound)
    "baseus_dynamic_bass" -> stringResource(R.string.setting_baseus_dynamic_bass)
    "baseus_lamp_mode" -> stringResource(R.string.setting_light_mode)
    "baseus_lamp_flash" -> stringResource(R.string.setting_baseus_lamp_flash)
    "baseus_lamp_preset" -> stringResource(R.string.setting_baseus_lamp_preset)
    "baseus_lamp_color" -> stringResource(R.string.setting_baseus_lamp_color)
    "baseus_lamp_brightness" -> stringResource(R.string.setting_baseus_lamp_brightness)
    "baseus_peer_connected" -> stringResource(R.string.setting_baseus_peer_connected)
    "baseus_peer_saved" -> stringResource(R.string.setting_baseus_peer_saved)
    "baseus_peer_count" -> stringResource(R.string.setting_baseus_peer_count)
    "baseus_alarm_count" -> stringResource(R.string.setting_baseus_alarm_count)
    "baseus_auto_power_off_minutes" -> stringResource(R.string.setting_baseus_auto_power_off_minutes)
    "baseus_sound_fit" -> stringResource(R.string.setting_baseus_sound_fit)
    "baseus_sleep_volume" -> stringResource(R.string.setting_baseus_sleep_volume)
    "baseus_volume_limit" -> stringResource(R.string.setting_hearing_protection)
    "baseus_spatial_mode" -> stringResource(R.string.setting_spatial_audio)
    "sp_volume_balance" -> stringResource(R.string.setting_balance)
    "sp_hearing_protection" -> stringResource(R.string.setting_hearing_protection)
    "sp_anc_env_adaptive" -> stringResource(R.string.setting_anc_env_adaptive)
    "sp_privacy_mode" -> stringResource(R.string.setting_privacy_mode)
    "sp_fall_detection" -> stringResource(R.string.setting_fall_detection)
    "sp_light_effect" -> stringResource(R.string.setting_light_effect)
    "noise_strength" -> stringResource(R.string.setting_noise_strength)
    "ult_mode" -> stringResource(R.string.setting_ult_mode)
    "ebb" -> stringResource(R.string.setting_ebb)
    "sound_effect" -> stringResource(R.string.setting_sound_effect)
    "eq_preset" -> stringResource(R.string.setting_eq_preset)
    "bass_boost" -> stringResource(R.string.setting_bass_boost)
    "bass_level" -> stringResource(R.string.setting_bass_level)
    "spatial_audio" -> stringResource(R.string.setting_spatial_audio)
    "a3954_spatial_mode" -> stringResource(R.string.setting_a3954_spatial_mode)
    "sh_anti_wind" -> stringResource(R.string.setting_wind_reduction)
    "sh_adaptive_anc" -> stringResource(R.string.setting_sh_adaptive_anc)
    "sh_pause_transparent" -> stringResource(R.string.setting_sh_pause_transparent)
    "sh_auto_call" -> stringResource(R.string.setting_auto_answer)
    "sh_comfort_call" -> stringResource(R.string.setting_sh_comfort_call)
    "sh_on_head" -> stringResource(R.string.setting_sh_on_head)
    "sh_smart_pause" -> stringResource(R.string.setting_sh_smart_pause)
    "sh_low_latency" -> stringResource(R.string.setting_sh_low_latency)
    "sh_touch_lock" -> stringResource(R.string.setting_sh_touch_lock)
    "sh_eco_mode" -> stringResource(R.string.setting_sh_eco_mode)
    "sh_battery_protection" -> stringResource(R.string.setting_sh_battery_protection)
    "sh_prompts" -> stringResource(R.string.setting_sh_prompts)
    "sh_codec" -> stringResource(R.string.setting_sh_codec)
    "sh_bass_boost" -> stringResource(R.string.setting_sh_bass_boost)
    "sh_sidetone" -> stringResource(R.string.setting_sh_sidetone)
    "sh_touch_area" -> stringResource(R.string.setting_sh_touch_area)
    "sh_auto_off" -> stringResource(R.string.setting_sh_auto_off)
    "sh_bt_compat" -> stringResource(R.string.setting_sh_bt_compat)
    "sh_transparency_slider" -> stringResource(R.string.setting_sh_transparency_slider)
    "sh_transparency_level" -> stringResource(R.string.setting_sh_transparency_level)
    "sh_tap_sensitivity" -> stringResource(R.string.setting_sh_tap_sensitivity)
    "baseus_rapid_mode" -> stringResource(R.string.setting_baseus_rapid_mode)
    "baseus_auto_sides" -> stringResource(R.string.setting_baseus_auto_sides)
    "baseus_transparency_mode" -> stringResource(R.string.setting_baseus_transparency_mode)
    "baseus_personal_anc" -> stringResource(R.string.setting_baseus_personal_anc)
    "baseus_break_reminder" -> stringResource(R.string.setting_baseus_break_reminder)
    "baseus_quiet_hours" -> stringResource(R.string.setting_baseus_quiet_hours)
    "baseus_quiet_start" -> stringResource(R.string.setting_baseus_quiet_start)
    "baseus_quiet_end" -> stringResource(R.string.setting_baseus_quiet_end)
    "baseus_quick_call" -> stringResource(R.string.setting_baseus_quick_call)
    "baseus_quick_call_number" -> stringResource(R.string.setting_baseus_quick_call_number)
    "baseus_anc_test_state" -> stringResource(R.string.setting_baseus_anc_test_state)
    "baseus_tip_time" -> stringResource(R.string.setting_baseus_tip_time)
    "sh_open_eartip" -> stringResource(R.string.setting_sh_open_eartip)
    "sh_lossless" -> stringResource(R.string.setting_sh_lossless)
    "sh_sample_rate" -> stringResource(R.string.setting_sh_sample_rate)
    "sh_prompt_language" -> stringResource(R.string.setting_sh_prompt_language)
    "sh_wear" -> stringResource(R.string.setting_sh_wear)
    "sh_wear_left" -> stringResource(R.string.setting_sh_wear_left)
    "sh_wear_right" -> stringResource(R.string.setting_sh_wear_right)
    "sh_podcast" -> stringResource(R.string.setting_sh_podcast)
    "sh_high_end" -> stringResource(R.string.setting_sh_high_end)
    "sh_nautilus_anc_level" -> stringResource(R.string.setting_sh_nautilus_anc_level)
    "sh_assistant" -> stringResource(R.string.setting_sh_assistant)
    "sh_nautilus_boost" -> stringResource(R.string.setting_sh_nautilus_boost)
    "sh_nautilus_spatial" -> stringResource(R.string.setting_sh_nautilus_spatial)
    "sh_nautilus_reverb" -> stringResource(R.string.setting_sh_nautilus_reverb)
    "sh_nautilus_dlc" -> stringResource(R.string.setting_sh_nautilus_dlc)
    "sh_nautilus_anc" -> stringResource(R.string.setting_sh_nautilus_anc)
    "sh_nautilus_ambient" -> stringResource(R.string.setting_sh_nautilus_ambient)
    "sh_nautilus_anc_state" -> stringResource(R.string.setting_sh_nautilus_anc_state)
    "sh_nautilus_anc_middle" -> stringResource(R.string.setting_sh_nautilus_anc_middle)
    "sh_nautilus_preset" -> stringResource(R.string.setting_sh_nautilus_preset)
    "sh_call_enhancement" -> stringResource(R.string.setting_sh_call_enhancement)
    "sh_multi_function" -> stringResource(R.string.setting_sh_multi_function)
    "sh_personalized" -> stringResource(R.string.setting_sh_personalized)
    "sh_fit_test" -> stringResource(R.string.setting_sh_fit_test)
    "sh_fit_left" -> stringResource(R.string.setting_sh_fit_left)
    "sh_fit_right" -> stringResource(R.string.setting_sh_fit_right)
    "sh_peer_connect" -> stringResource(R.string.setting_sh_peer_connect)
    "sh_peer_disconnect" -> stringResource(R.string.setting_sh_peer_disconnect)
    "sh_peer_delete" -> stringResource(R.string.setting_sh_peer_delete)
    "sh_auracast_code" -> stringResource(R.string.setting_sh_auracast_code_title)
    "sh_sensors" -> stringResource(R.string.setting_sh_sensors)
    "sh_heart_rate" -> stringResource(R.string.setting_sh_heart_rate)
    "sh_body_temperature" -> stringResource(R.string.setting_sh_body_temperature)
    "sh_auracast_add" -> stringResource(R.string.setting_sh_auracast_add)
    "sh_auracast_remove" -> stringResource(R.string.setting_sh_auracast_remove)
    "sh_auracast_source" -> stringResource(R.string.setting_sh_auracast_source)
    "a3959_nc_mode" -> stringResource(R.string.setting_a3959_nc_mode)
    "a3959_manual_strength" -> stringResource(R.string.setting_anc_level)
    "a3959_adaptive_level" -> stringResource(R.string.setting_a3959_adaptive_level)
    "a3959_scene" -> stringResource(R.string.setting_a3959_scene)
    "a3959_wind_noise" -> stringResource(R.string.setting_wind_reduction)
    "sc_surround_sound" -> stringResource(R.string.setting_sc_surround_sound)
    "a3954_easy_chat" -> stringResource(R.string.setting_speak_to_chat)
    "a3954_easy_chat_wait" -> stringResource(R.string.setting_voice_detect_wait)
    "a3954_airplane_mode" -> stringResource(R.string.setting_audio_mode)
    "a3954_ambient_mode" -> stringResource(R.string.noise_control)
    "a3954_anc_strength" -> stringResource(R.string.setting_anc_level)
    "a3954_transparency_strength" -> stringResource(R.string.setting_ambient_volume)
    "a3954_wind_noise" -> stringResource(R.string.setting_wind_reduction)
    "a3954_case_atmospheric" -> stringResource(R.string.setting_adaptive_audio)
    "a3954_case_camera" -> stringResource(R.string.setting_group_other)
    "a3954_case_find" -> stringResource(R.string.find_earbuds)
    "a3954_case_spatial" -> stringResource(R.string.setting_spatial_audio)
    "a3954_case_language" -> stringResource(R.string.setting_ca_language)
    "a3954_air_pressure" -> stringResource(R.string.setting_a3954_air_pressure)
    "a3954_auto_power_off_duration" -> stringResource(R.string.setting_power_off_timer)
    "a3954_auto_power_off" -> stringResource(R.string.auto_shutdown)
    "a3954_volume_limit" -> stringResource(R.string.setting_hearing_protection)
    "a3954_volume_limit_db" -> stringResource(R.string.setting_hearing_protection)
    "head_tracking" -> stringResource(R.string.setting_head_tracking)
    "audio_360" -> stringResource(R.string.setting_audio_360)
    "adjust_sound_fit" -> stringResource(R.string.setting_adjust_sound_fit)
    "voice_boost" -> stringResource(R.string.setting_voice_boost)
    "volume_normalization" -> stringResource(R.string.setting_volume_normalization)
    "loud_noise_reduction" -> stringResource(R.string.setting_loud_noise_reduction)
    "neck_stretch" -> stringResource(R.string.setting_neck_stretch)
    "codec" -> stringResource(R.string.setting_codec)
    "custom_eq" -> stringResource(R.string.setting_custom_eq)
    // Google Pixel Buds (PixelSession)
    "adaptive_noise" -> stringResource(R.string.setting_adaptive_noise)
    "volume_eq" -> stringResource(R.string.setting_volume_eq)
    "conversation_detection" -> stringResource(R.string.setting_conversation_detection)
    "mono" -> stringResource(R.string.setting_mono)
    "volume_notifications" -> stringResource(R.string.setting_volume_notifications)
    "case_sounds" -> stringResource(R.string.setting_case_sounds)
    "bud_return_sound" -> stringResource(R.string.setting_bud_return_sound)
    "head_gestures" -> stringResource(R.string.setting_head_gestures)
    "call_mute" -> stringResource(R.string.setting_tap_mute)
    "translate_anc" -> stringResource(R.string.setting_translate_anc)
    "adaptive_sound" -> stringResource(R.string.setting_adaptive_sound)
    "shared_mode" -> stringResource(R.string.setting_shared_mode)
    "loudness_compensation" -> stringResource(R.string.setting_loudness_compensation)
    "attention_alerts" -> stringResource(R.string.setting_attention_alerts)
    "baby_cry" -> stringResource(R.string.setting_baby_cry)
    "dog_bark" -> stringResource(R.string.setting_dog_bark)
    "siren" -> stringResource(R.string.setting_siren)
    "anc_scene" -> stringResource(R.string.setting_anc_scene)
    "anc_scene_level" -> stringResource(R.string.setting_anc_scene_level)
    "transparency_strength" -> stringResource(R.string.setting_transparency_strength)
    "dynamic_eq" -> stringResource(R.string.setting_dynamic_eq)
    "sleep_mode" -> stringResource(R.string.setting_sleep_mode)
    "wind_detection" -> stringResource(R.string.setting_wind_detection)
    "fairbuds_environment" -> stringResource(R.string.setting_fairbuds_environment)
    "fairbuds_noise" -> stringResource(R.string.noise_control)
    "fairbuds_wear" -> stringResource(R.string.setting_fairbuds_wear)
    "fairbuds_led" -> stringResource(R.string.setting_fairbuds_led)
    "led" -> stringResource(R.string.setting_led)
    "transparency_mode" -> stringResource(R.string.setting_transparency_mode)
    "connection_mode" -> stringResource(R.string.setting_connection_mode)
    "smart_playback" -> stringResource(R.string.setting_smart_playback)
    "voice_command" -> stringResource(R.string.setting_voice_command)
    "ear_return" -> stringResource(R.string.setting_ear_return)
    "volume_limit" -> stringResource(R.string.setting_volume_limit)
    // Sony (SonySession, set 2)
    "power_saving" -> stringResource(R.string.setting_power_saving)
    in EF_CYCLE_KEYS -> efCycleTitle(key)
    "call_transparency" -> stringResource(R.string.setting_call_transparency)
    "advanced_eq" -> stringResource(R.string.setting_advanced_eq)
    "nt_eq_gain_1" -> stringResource(R.string.setting_nt_eq_gain, 1)
    "nt_eq_gain_2" -> stringResource(R.string.setting_nt_eq_gain, 2)
    "nt_eq_gain_3" -> stringResource(R.string.setting_nt_eq_gain, 3)
    "nt_eq_gain_4" -> stringResource(R.string.setting_nt_eq_gain, 4)
    "nt_eq_gain_5" -> stringResource(R.string.setting_nt_eq_gain, 5)
    "nt_eq_gain_6" -> stringResource(R.string.setting_nt_eq_gain, 6)
    "nt_eq_gain_7" -> stringResource(R.string.setting_nt_eq_gain, 7)
    "nt_eq_gain_8" -> stringResource(R.string.setting_nt_eq_gain, 8)
    "nt_eq_band" -> stringResource(R.string.setting_nt_eq_band)
    "nt_eq_hz" -> stringResource(R.string.setting_nt_eq_hz)
    "nt_eq_q" -> stringResource(R.string.setting_nt_eq_q)
    "power_off_time" -> stringResource(R.string.setting_power_off_time)
    "dirac_eq" -> stringResource(R.string.setting_dirac_eq)
    "le_audio" -> stringResource(R.string.setting_le_audio)
    "le_audio_mode" -> stringResource(R.string.setting_le_audio_mode)
    "upmix_series" -> stringResource(R.string.setting_upmix_series)
    "vibrator" -> stringResource(R.string.setting_vibrator)
    "lr_balance_correction" -> stringResource(R.string.setting_lr_balance_correction)
    "battery_safe_mode" -> stringResource(R.string.setting_battery_safe_mode)
    "dual_connection" -> stringResource(R.string.setting_dual_connection)
    "personalised_anc" -> stringResource(R.string.setting_personalised_anc)
    "qcy_music_mode" -> stringResource(R.string.setting_qcy_music_mode)
    "qcy_touch_sensitivity" -> stringResource(R.string.setting_qcy_touch_sensitivity)
    "auto_standby" -> stringResource(R.string.setting_auto_standby)
    "caring_charge_threshold" -> stringResource(R.string.setting_caring_charge_threshold)
    "caring_charge" -> stringResource(R.string.setting_caring_charge)
    "stamina" -> stringResource(R.string.setting_stamina)
    "touch_panel_backlight_off" -> stringResource(R.string.setting_touch_panel_backlight_off)
    "auto_play" -> stringResource(R.string.setting_auto_play)
    "auto_volume_optimizer" -> stringResource(R.string.setting_auto_volume_optimizer)
    "auto_volume_limited" -> stringResource(R.string.setting_auto_volume_limited)
    "max_volume_limit" -> stringResource(R.string.setting_max_volume_limit)
    "ef_extra_bass" -> stringResource(R.string.setting_ef_extra_bass)
    "ef_extra_manner" -> stringResource(R.string.setting_ef_extra_manner)
    "ef_extra_game_eq" -> stringResource(R.string.setting_ef_extra_game_eq)
    "ef_extra_dac" -> stringResource(R.string.setting_ef_extra_dac)
    "ef_extra_balance" -> stringResource(R.string.setting_ef_extra_balance)
    "ef_extra_usb_charge" -> stringResource(R.string.setting_ef_extra_usb_charge)
    "ef_extra_ambient_voice" -> stringResource(R.string.setting_ef_extra_ambient_voice)
    "ef_extra_call_env" -> stringResource(R.string.setting_ef_extra_call_env)
    "ef_extra_voice_tip" -> stringResource(R.string.setting_ef_extra_voice_tip)
    "ef_codec_in_use" -> stringResource(R.string.setting_ef_codec_in_use)
    "codec_in_use" -> stringResource(R.string.setting_ef_codec_in_use)
    "sound_mode" -> stringResource(R.string.setting_sound_mode)
    "voice_enhancement" -> stringResource(R.string.setting_voice_enhancement)
    "sound_leakage_reduction" -> stringResource(R.string.setting_sound_leakage_reduction)
    "voice_contents" -> stringResource(R.string.setting_voice_contents)
    "upmix_cinema" -> stringResource(R.string.setting_upmix_cinema)
    "battery_voice" -> stringResource(R.string.setting_battery_voice)
    "power_sound" -> stringResource(R.string.setting_power_sound)
    "ult_beep" -> stringResource(R.string.setting_ult_beep)
    "bgm_effect" -> stringResource(R.string.setting_bgm_effect)
    "voice_guidance_volume" -> stringResource(R.string.setting_voice_guidance_volume)
    // EarFun (EarfunSession)
    "ef_anc_mode" -> stringResource(R.string.setting_ef_anc_mode)
    "ef_anc_level" -> stringResource(R.string.setting_anc_scene_level)
    "ef_ambient_mode" -> stringResource(R.string.setting_transparency_mode)
    "ef_prompt_volume", "prompt_volume" -> stringResource(R.string.setting_ef_prompt_volume)
    "ef_hearing_protection" -> stringResource(R.string.setting_hearing_protection)
    "ef_touch_lock", "ef_touch_lock_left", "ef_touch_lock_right" -> stringResource(R.string.setting_ef_touch_lock)
    "ef_ldac" -> "LDAC"
    "ef_aptx" -> "aptX"
    "ef_aptx_adaptive" -> "aptX Adaptive"
    "ef_aptx_lossless" -> "aptX Lossless"
    "ef_voice_language" -> stringResource(R.string.setting_ef_voice_language)
    "restart" -> stringResource(R.string.setting_restart)
    "power_off" -> stringResource(R.string.setting_power_off)
    else -> eqBandTitle(key) ?: jblP5Title(key) ?: sonyGeneralTitle(key) ?: buttonTitle(key) ?: touchTitle(key) ?: ultButtonTitle(key) ?: if (key.startsWith("bose_button_")) stringResource(R.string.setting_bose_button_shortcut) else key
}

/**
 * A gesture row of the form touch_<gesture>[_call]_<side> (Nothing's: left, right, whole, dial for the CMF Buds
 * Pro 2's case dial, which is pressed and turned rather than tapped, or case for the Ear (3)'s case button), by its
 * gesture; on headphones the gesture also names the button, roller or slider.
 */
@Composable
private fun touchTitle(key: String): String? {
    val side = key.substringAfterLast('_')
    if (!key.startsWith("touch_") || side !in TOUCH_SIDES) return null
    val gesture = key.removePrefix("touch_").removeSuffix("_$side")
    if (side == "case" || side == "dial") return when (gesture) {
        "single" -> stringResource(R.string.setting_dial_press)
        "double" -> stringResource(R.string.setting_dial_double)
        "triple" -> stringResource(R.string.setting_dial_triple)
        "hold" -> stringResource(R.string.setting_dial_hold)
        "turn" -> stringResource(R.string.setting_dial_turn)
        "double_call" -> stringResource(R.string.setting_dial_double_call)
        "triple_call" -> stringResource(R.string.setting_dial_triple_call)
        else -> null
    }
    return when (gesture) {
        "single" -> stringResource(R.string.setting_touch_single)
        "double" -> stringResource(R.string.setting_touch_double)
        "triple" -> stringResource(R.string.setting_touch_triple)
        "hold" -> stringResource(R.string.setting_touch_hold)
        "double_hold" -> stringResource(R.string.setting_touch_double_hold)
        "double_call" -> stringResource(R.string.setting_touch_double_call)
        "triple_call" -> stringResource(R.string.setting_touch_triple_call)
        "hold_call" -> stringResource(R.string.setting_touch_hold_call)
        // The headphones' control button, roller and slider (Nothing's).
        "single_button" -> stringResource(R.string.setting_button_press)
        "hold_button" -> stringResource(R.string.setting_button_hold)
        "single_roller" -> stringResource(R.string.setting_roller_press)
        "hold_roller" -> stringResource(R.string.setting_roller_hold)
        "single_slider" -> stringResource(R.string.setting_slider)
        else -> null
    }
}

/** A Sony general setting's row, by the title the earbuds gave: one of Sony's names, or their own text (SonySession). */
@Composable
private fun sonyGeneralTitle(key: String): String? {
    if (!key.startsWith("sony_gs_")) return null
    val title = key.removePrefix("sony_gs_")
    if (title.startsWith("raw:")) return title.removePrefix("raw:")
    return when (title) {
        "TOUCH_PANEL_SETTING" -> stringResource(R.string.setting_touch_panel)
        "FACETAP_SETTING", "SELECTABLE_FACETAP_SETTING" -> stringResource(R.string.setting_wide_area_tap)
        "SIDETONE_SETTING" -> stringResource(R.string.setting_sidetone)
        "TWS_ONE_SIDE_USE_NCASM_SETTING" -> stringResource(R.string.setting_noise_one_earbud)
        "TAP_SENSITIVITY_SETTING" -> stringResource(R.string.setting_tap_sensitivity)
        "VOICE_GUIDANCE_SETTING" -> stringResource(R.string.setting_voice_guidance)
        else -> title.lowercase().removeSuffix("_setting").replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}

/** One of the headphones' buttons and a gesture on it, from a key such as `ef_button_nc_hold_call` (EarFun's). */
@Composable
private fun buttonTitle(key: String): String? {
    if (!key.startsWith("ef_button_")) return null
    val rest = key.removePrefix("ef_button_")
    val button = when (rest.substringBefore('_')) {
        "plus" -> R.string.setting_ef_button_plus
        "minus" -> R.string.setting_ef_button_minus
        else -> R.string.setting_ef_button_nc
    }
    val gesture = when (rest.substringAfter('_')) {
        "double" -> R.string.setting_ef_press_double
        "hold" -> R.string.setting_ef_press_hold
        "single_call" -> R.string.setting_ef_press_call
        "hold_call" -> R.string.setting_ef_hold_call
        else -> R.string.setting_ef_press
    }
    return stringResource(R.string.setting_ef_button, stringResource(button), stringResource(gesture))
}

@Composable
private fun settingNote(key: String): String? = when (key) {
    "sc_easy_chat" -> stringResource(R.string.setting_sc_easy_chat_note)
    "sc_voice_wake" -> stringResource(R.string.setting_sc_voice_wake_note)
    "sc_hear_id" -> stringResource(R.string.setting_sc_hear_id_note)
    "sc_a10_alarm" -> stringResource(R.string.setting_sc_a10_alarm_note)
    "sc_call_noise" -> stringResource(R.string.setting_sc_call_noise_note)
    "bose_default_mode" -> stringResource(R.string.setting_bose_default_mode_note)
    "bose_modes_persist" -> stringResource(R.string.setting_bose_modes_persist_note)
    "bose_latency" -> stringResource(R.string.setting_bose_latency_note)
    "bose_volume" -> stringResource(R.string.setting_bose_volume_note)
    "bose_on_head" -> stringResource(R.string.setting_bose_on_head_note)
    "bose_le_audio" -> stringResource(R.string.setting_bose_le_audio_note)
    "bose_volume_control" -> stringResource(R.string.setting_bose_volume_control_note)
    "bose_teams_button" -> stringResource(R.string.setting_bose_teams_button_note)
    "call_transparency" -> stringResource(R.string.setting_call_transparency_note)
    "advanced_eq" -> stringResource(R.string.setting_advanced_eq_note)
    "nt_eq_band" -> stringResource(R.string.setting_nt_eq_band_note)
    "power_off_time" -> stringResource(R.string.setting_power_off_time_note)
    "dirac_eq" -> stringResource(R.string.setting_dirac_eq_note)
    "le_audio" -> stringResource(R.string.setting_le_audio_note)
    "le_audio_mode" -> stringResource(R.string.setting_le_audio_mode_note)
    "upmix_series" -> stringResource(R.string.setting_upmix_series_note)
    "vibrator" -> stringResource(R.string.setting_vibrator_note)
    "lr_balance_correction" -> stringResource(R.string.setting_lr_balance_correction_note)
    "battery_safe_mode" -> stringResource(R.string.setting_battery_safe_mode_note)
    "caring_charge" -> stringResource(R.string.setting_caring_charge_note)
    "caring_charge_threshold" -> stringResource(R.string.setting_caring_charge_threshold_note)
    "stamina" -> stringResource(R.string.setting_stamina_note)
    "touch_panel_backlight_off" -> stringResource(R.string.setting_touch_panel_backlight_off_note)
    "auto_play" -> stringResource(R.string.setting_auto_play_note)
    "auto_standby" -> stringResource(R.string.setting_auto_standby_note)
    "auto_volume_optimizer" -> stringResource(R.string.setting_auto_volume_optimizer_note)
    "auto_volume_limited" -> stringResource(R.string.setting_auto_volume_limited_note)
    "max_volume_limit" -> stringResource(R.string.setting_max_volume_limit_note)
    "ef_extra_bass" -> stringResource(R.string.setting_ef_extra_bass_note)
    "ef_extra_manner" -> stringResource(R.string.setting_ef_extra_manner_note)
    "ef_extra_game_eq" -> stringResource(R.string.setting_ef_extra_game_eq_note)
    "ef_extra_dac" -> stringResource(R.string.setting_ef_extra_dac_note)
    "ef_extra_balance" -> stringResource(R.string.setting_ef_extra_balance_note)
    "ef_extra_usb_charge" -> stringResource(R.string.setting_ef_extra_usb_charge_note)
    "ef_extra_ambient_voice" -> stringResource(R.string.setting_ef_extra_ambient_voice_note)
    "ef_extra_call_env" -> stringResource(R.string.setting_ef_extra_call_env_note)
    "ef_extra_voice_tip" -> stringResource(R.string.setting_ef_extra_voice_tip_note)
    "ef_codec_in_use" -> stringResource(R.string.setting_ef_codec_in_use_note)
    "codec_in_use" -> stringResource(R.string.setting_ef_codec_in_use_note)
    "sound_mode" -> stringResource(R.string.setting_sound_mode_note)
    "voice_enhancement" -> stringResource(R.string.setting_voice_enhancement_note)
    "qcy_music_mode" -> stringResource(R.string.setting_qcy_music_mode_note)
    "qcy_touch_sensitivity" -> stringResource(R.string.setting_qcy_touch_sensitivity_note)
    "dual_connection" -> stringResource(R.string.setting_dual_connection_note)
    "personalised_anc" -> stringResource(R.string.setting_personalised_anc_note)
    "relieve_pressure" -> stringResource(R.string.setting_relieve_pressure_note)
    "voice_focus" -> stringResource(R.string.setting_voice_focus_note)
    "extra_loud" -> stringResource(R.string.setting_extra_loud_note)
    "noise_one_earbud" -> stringResource(R.string.setting_noise_one_earbud_note)
    "voice_detect" -> stringResource(R.string.setting_voice_detect_note)
    "touch_controls" -> stringResource(R.string.touch_controls_note)
    "edge_double_tap" -> stringResource(R.string.setting_edge_double_tap_note)
    "sidetone" -> stringResource(R.string.setting_sidetone_note)
    "call_path" -> stringResource(R.string.setting_call_path_note)
    "seamless_connection" -> stringResource(R.string.setting_seamless_connection_note)
    "wind_reduction" -> stringResource(R.string.setting_wind_reduction_note)
    "speak_to_chat" -> stringResource(R.string.setting_speak_to_chat_note)
    "dsee" -> stringResource(R.string.setting_dsee_note)
    "connection_priority" -> stringResource(R.string.setting_sony_connection_priority_note)
    "noise_level" -> stringResource(R.string.setting_noise_level_note)
    "bose_anc_level" -> stringResource(R.string.setting_bose_anc_level_note)
    "talk_thru" -> stringResource(R.string.setting_talk_thru_note)
    "adaptive" -> stringResource(R.string.setting_adaptive_audio_note)
    "adaptive_level" -> stringResource(R.string.setting_adaptive_level_note)
    "conversation_awareness" -> stringResource(R.string.setting_conversation_awareness_note)
    "personalized_volume" -> stringResource(R.string.setting_personalized_volume_note)
    "allow_off" -> stringResource(R.string.setting_allow_off_note)
    "spatial_audio" -> stringResource(R.string.setting_spatial_audio_note)
    "sleep_timer" -> stringResource(R.string.setting_sleep_timer_note)
    "sleep_listening_mode" -> stringResource(R.string.setting_sleep_listening_mode_note)
    "jbl_smart_audio_video" -> stringResource(R.string.setting_jbl_smart_audio_video_note)
    "jbl_voice_aware" -> stringResource(R.string.setting_jbl_voice_aware_note)
    "jbl_safe_sound" -> stringResource(R.string.setting_jbl_safe_sound_note)
    "jbl_psap" -> stringResource(R.string.setting_jbl_psap_note)
    "jbl_personifi" -> stringResource(R.string.setting_jbl_personifi_note)
    "jbl_le_audio" -> stringResource(R.string.setting_jbl_le_audio_note)
    "jbl_case_find" -> stringResource(R.string.setting_jbl_case_find_note)
    "jbl_case_unlock" -> stringResource(R.string.setting_jbl_case_unlock_note)
    "jbl_case_wake" -> stringResource(R.string.setting_jbl_case_wake_note)
    "jbl_ear_tips" -> stringResource(R.string.setting_jbl_ear_tips_note)
    "jbl_speak_to_chat" -> stringResource(R.string.setting_jbl_speak_to_chat_note)
    "jbl_touch_left", "jbl_touch_right", "jbl_ui4_button", "jbl_ui4_panel" -> stringResource(R.string.setting_jbl_touch_note)
    "jbl_adaptive_anc" -> stringResource(R.string.setting_jbl_adaptive_anc_note)
    "jbl_low_volume_eq" -> stringResource(R.string.setting_jbl_low_volume_eq_note)
    "jbl_auto_compensation" -> stringResource(R.string.setting_jbl_auto_compensation_note)
    "sleep_detection" -> stringResource(R.string.setting_sleep_detection_note)
    "call_press_once" -> stringResource(R.string.setting_call_press_once_note)
    "adjust_sound_fit" -> stringResource(R.string.setting_adjust_sound_fit_note)
    "voice_boost" -> stringResource(R.string.setting_voice_boost_note)
    "volume_normalization" -> stringResource(R.string.setting_volume_normalization_note)
    "loud_noise_reduction" -> stringResource(R.string.setting_loud_noise_reduction_note)
    "neck_stretch" -> stringResource(R.string.setting_neck_stretch_note)
    "codec" -> stringResource(R.string.setting_codec_note)
    "custom_eq" -> stringResource(R.string.setting_custom_eq_note)
    "adaptive_noise" -> stringResource(R.string.setting_adaptive_noise_note)
    "volume_eq" -> stringResource(R.string.setting_volume_eq_note)
    "conversation_detection" -> stringResource(R.string.setting_conversation_detection_note)
    "volume_notifications" -> stringResource(R.string.setting_volume_notifications_note)
    "case_sounds" -> stringResource(R.string.setting_case_sounds_note)
    "bud_return_sound" -> stringResource(R.string.setting_bud_return_sound_note)
    "head_gestures" -> stringResource(R.string.setting_head_gestures_note)
    "translate_anc" -> stringResource(R.string.setting_translate_anc_note)
    "adaptive_sound" -> stringResource(R.string.setting_adaptive_sound_note)
    "shared_mode" -> stringResource(R.string.setting_shared_mode_note)
    "loudness_compensation" -> stringResource(R.string.setting_loudness_compensation_note)
    "attention_alerts" -> stringResource(R.string.setting_attention_alerts_note)
    "sleep_mode" -> stringResource(R.string.setting_sleep_mode_note)
    "connection_mode" -> stringResource(R.string.setting_connection_mode_note)
    "ear_return" -> stringResource(R.string.setting_ear_return_note)
    "power_off_timer" -> stringResource(R.string.setting_power_off_timer_note)
    "ef_hearing_protection" -> stringResource(R.string.setting_ef_hearing_protection_note)
    "ef_touch_lock", "ef_touch_lock_left", "ef_touch_lock_right" -> stringResource(R.string.setting_ef_touch_lock_note)
    "ef_voice_language" -> stringResource(R.string.setting_ef_voice_language_note)
    "power_off" -> stringResource(R.string.setting_power_off_note)
    else -> null
}

/** A JBL customized button page gesture ("jbl_p5_<place>_<gesture>"): where it is and the gesture. */
@Composable
private fun jblP5Title(key: String): String? {
    if (!key.startsWith("jbl_p5_")) return null
    val (place, gesture) = key.removePrefix("jbl_p5_").split("_", limit = 2).takeIf { it.size == 2 } ?: return null
    val where = when (place) {
        "left" -> R.string.setting_jbl_place_left
        "right" -> R.string.setting_jbl_place_right
        "multiFunctionalButton" -> R.string.setting_jbl_place_button
        "ancButton" -> R.string.setting_jbl_place_anc_button
        "touchPanel" -> R.string.setting_jbl_place_touch_panel
        else -> return null
    }
    val what = when (gesture) {
        "tap" -> R.string.setting_jbl_gesture_tap
        "doubleTap" -> R.string.setting_jbl_gesture_double_tap
        "tripleTap" -> R.string.setting_jbl_gesture_triple_tap
        "tapAndHold" -> R.string.setting_jbl_gesture_tap_hold
        "press" -> R.string.setting_jbl_gesture_press
        "doublePress" -> R.string.setting_jbl_gesture_double_press
        "triplePress" -> R.string.setting_jbl_gesture_triple_press
        "pressAndHold" -> R.string.setting_jbl_gesture_press_hold
        else -> return null
    }
    return stringResource(R.string.setting_jbl_place_gesture, stringResource(where), stringResource(what))
}

@Composable
private fun optionName(key: String, option: String): String = LocalContext.current.optionLabel(key, option)

private val DIAL_GESTURES = setOf("single", "double", "triple", "hold", "turn", "double_call", "triple_call")
private val TOUCH_GESTURES = setOf(
    "single", "double", "triple", "hold", "double_hold", "double_call", "triple_call", "hold_call",
    "single_button", "hold_button", "single_roller", "hold_roller", "single_slider",
)

/** True when [touchTitle] has words for the row: a touch row of a known side and gesture, decided without a composition. */
private fun isTouchRow(key: String): Boolean {
    val side = key.substringAfterLast('_')
    if (!key.startsWith("touch_") || side !in TOUCH_SIDES) return false
    val gesture = key.removePrefix("touch_").removeSuffix("_$side")
    return gesture in if (side == "case" || side == "dial") DIAL_GESTURES else TOUCH_GESTURES
}

@Composable
private fun baseusGestureTitle(key: String): String {
    val suffix = key.removePrefix("baseus_gesture_")
    val press = stringResource(when (suffix.substringAfter('_')) {
        "0" -> R.string.setting_baseus_double_press
        "1" -> R.string.setting_baseus_triple_press
        "2" -> R.string.setting_baseus_hold
        else -> R.string.gesture_tap
    })
    val button = when (suffix.substringBefore('_')) {
        "0" -> R.string.left
        "1" -> R.string.right
        "3" -> R.string.setting_baseus_power_button
        "4" -> R.string.setting_baseus_volume_button
        "5" -> R.string.setting_ef_button_nc
        else -> null
    }
    return if (button == null) press else stringResource(R.string.setting_ef_button, stringResource(button), press)
}

/** The screens' words for a brand row's [option], as a [Context] function so the home screen widget says the same. */
internal fun Context.optionLabel(key: String, option: String): String = when {
    key == "tech_anc_calibration" && option.startsWith("db_") -> getString(R.string.jb_fixed_db, option.removePrefix("db_"))
    option.startsWith("tech_") -> when (option) {
        "tech_transparent" -> getString(R.string.option_tech_transparent)
        "tech_attention" -> getString(R.string.option_tech_attention)
        "tech_normal" -> getString(R.string.option_tech_normal)
        "tech_high" -> getString(R.string.option_tech_high)
        "tech_auto" -> getString(R.string.option_tech_auto)
        "tech_music" -> getString(R.string.option_tech_music)
        "tech_video" -> getString(R.string.option_tech_video)
        "tech_off" -> getString(R.string.option_tech_off)
        "tech_on" -> getString(R.string.option_tech_on)
        "tech_two" -> getString(R.string.option_tech_two)
        "tech_three" -> getString(R.string.option_tech_three)
        "tech_default" -> getString(R.string.option_tech_default)
        "tech_google" -> getString(R.string.option_tech_google)
        "tech_alexa" -> getString(R.string.option_tech_alexa)
        "tech_5_min" -> getString(R.string.option_tech_5_min)
        "tech_10_min" -> getString(R.string.option_tech_10_min)
        "tech_30_min" -> getString(R.string.option_tech_30_min)
        "tech_60_min" -> getString(R.string.option_tech_60_min)
        "tech_connection" -> getString(R.string.option_tech_connection)
        "tech_quality" -> getString(R.string.option_tech_quality)
        "tech_ldac" -> getString(R.string.option_tech_ldac)
        "tech_japanese" -> getString(R.string.option_tech_japanese)
        "tech_english" -> getString(R.string.option_tech_english)
        "tech_german" -> getString(R.string.option_tech_german)
        "tech_french" -> getString(R.string.option_tech_french)
        "tech_french_ca" -> getString(R.string.option_tech_french_ca)
        "tech_spanish" -> getString(R.string.option_tech_spanish)
        "tech_italian" -> getString(R.string.option_tech_italian)
        "tech_polish" -> getString(R.string.option_tech_polish)
        "tech_russian" -> getString(R.string.option_tech_russian)
        "tech_ukrainian" -> getString(R.string.option_tech_ukrainian)
        "tech_chinese" -> getString(R.string.option_tech_chinese)
        "tech_cantonese" -> getString(R.string.option_tech_cantonese)
        "tech_none" -> getString(R.string.option_tech_none)
        "tech_play" -> getString(R.string.option_tech_play)
        "tech_previous" -> getString(R.string.option_tech_previous)
        "tech_next" -> getString(R.string.option_tech_next)
        "tech_volume_down" -> getString(R.string.option_tech_volume_down)
        "tech_volume_up" -> getString(R.string.option_tech_volume_up)
        "tech_anc" -> getString(R.string.option_tech_anc)
        "tech_ambient" -> getString(R.string.option_tech_ambient)
        "tech_cycle" -> getString(R.string.option_tech_cycle)
        "tech_power_action" -> getString(R.string.option_tech_power_action)
        "tech_assistant" -> getString(R.string.option_tech_assistant)
        "tech_spatial" -> getString(R.string.option_tech_spatial)
        "tech_leakage" -> getString(R.string.option_tech_leakage)
        "tech_answer" -> getString(R.string.option_tech_answer)
        "tech_reject" -> getString(R.string.option_tech_reject)
        "tech_end" -> getString(R.string.option_tech_end)
        "tech_mute" -> getString(R.string.option_tech_mute)
        "tech_call_noise" -> getString(R.string.option_tech_call_noise)
        "tech_prompt_connected" -> getString(R.string.option_tech_prompt_connected)
        "tech_prompt_tone" -> getString(R.string.option_tech_prompt_tone)
        "tech_prompt_phone" -> getString(R.string.option_tech_prompt_phone)
        "tech_prompt_computer" -> getString(R.string.option_tech_prompt_computer)
        "tech_prompt_player" -> getString(R.string.option_tech_prompt_player)
        "tech_prompt_phone2" -> getString(R.string.option_tech_prompt_phone2)
        "tech_prompt_tablet" -> getString(R.string.option_tech_prompt_tablet)
        "tech_prompt_device" -> getString(R.string.option_tech_prompt_device)
        "tech_eq_saving" -> getString(R.string.option_tech_eq_saving)
        "tech_eq_saved" -> getString(R.string.option_tech_eq_saved)
        "tech_eq_failed" -> getString(R.string.option_tech_eq_failed)
        else -> option
    }
    key == "fairbuds_noise" -> getString(when (option) {
        "anc" -> R.string.anc_cancelling
        "transparency" -> R.string.anc_transparency
        else -> R.string.action_off
    })
    key == "fairbuds_wear" -> getString(if (option == "on") R.string.on else R.string.action_off)
    key == "dell_conversation_focus" -> getString(R.string.setting_dell_conversation_focus)
    key == "dell_eq_custom" -> getString(R.string.setting_dell_eq_preview_note)
    key == "dell_eq_save_status" -> getString(when (option) {
        "saving" -> R.string.setting_dell_eq_saving
        "saved" -> R.string.setting_dell_eq_saved
        else -> R.string.setting_dell_eq_save_failed
    })
    key == "dell_case_charging" -> getString(if (option == "charging") R.string.setting_dell_charging else R.string.setting_dell_charge_idle)
    key == "dell_auto_off" -> if (option == "0") getString(R.string.action_off)
        else option.toIntOrNull()?.let { getString(R.string.setting_dell_auto_off_time, it) } ?: option
    key.startsWith("dell_gesture_") -> getString(when (option) {
        "mic_toggle" -> R.string.setting_dell_touch_mic_toggle
        "answer" -> R.string.setting_dell_touch_answer
        "reject_end" -> R.string.setting_dell_touch_reject_end
        "play_pause" -> R.string.action_play_pause
        "next" -> R.string.action_next
        "previous" -> R.string.action_previous
        "cycle_noise" -> R.string.setting_dell_touch_cycle
        else -> R.string.action_none
    })
    key == "baseus_dynamic_sound" -> getString(when (option) {
        "bass" -> R.string.setting_baseus_dynamic_bass
        "dynamic" -> R.string.setting_baseus_dynamic_mode
        else -> R.string.action_off
    })
    key == "baseus_lamp_mode" -> getString(when (option) {
        "off" -> R.string.action_off
        "on" -> R.string.on
        "default" -> R.string.setting_option_default
        "custom" -> R.string.setting_effect_custom
        else -> R.string.setting_baseus_lamp_smart
    })
    key == "baseus_lamp_flash" -> getString(if (option == "1") R.string.setting_sk_led_breathing else R.string.setting_sk_led_solid)
    key == "baseus_lamp_preset" -> getString(when (option) {
        "0" -> R.string.setting_baseus_lamp_blue_breathing
        "1" -> R.string.setting_baseus_lamp_blue_solid
        "2" -> R.string.setting_baseus_lamp_orange_breathing
        else -> R.string.setting_baseus_lamp_orange_solid
    })
    key == "baseus_lamp_color" -> getString(R.string.setting_baseus_lamp_color_id, option.toInt() + 1)
    key.startsWith("baseus_shutter_") -> getString(if (option == "0") R.string.setting_baseus_shutter_immediate else R.string.setting_baseus_shutter_delayed)
    key == "baseus_alarm_snooze" -> if (option == "0") getString(R.string.action_off) else getString(R.string.jb_fixed_min, option.toInt())
    key == "baseus_sound_fit" -> getString(if (option == "on") R.string.on else R.string.action_off)
    key == "baseus_alarm_sound" -> if (option == "0") getString(R.string.setting_baseus_alarm_sound_default) else getString(R.string.setting_baseus_alarm_sound_id, option.toInt())
    key.startsWith("baseus_gesture_") -> getString(when (option) {
        "none" -> R.string.action_none
        "play_pause" -> R.string.action_play_pause
        "previous_track" -> R.string.action_previous
        "next_track" -> R.string.action_next
        "assistant" -> R.string.action_voice_assistant
        "low_latency" -> R.string.setting_sh_low_latency
        "noise_control" -> R.string.action_anc_cycle
        "spatial_audio" -> R.string.action_spatial_audio
        "gaming" -> R.string.action_game_mode
        "rapid_mode" -> R.string.setting_baseus_rapid_mode
        "lighting" -> R.string.setting_baseus_lighting
        "volume_up" -> R.string.action_volume_up
        "volume_down" -> R.string.action_volume_down
        "bass_boost" -> R.string.action_bass_boost
        "sleep_mode" -> R.string.setting_sleep_mode
        else -> R.string.unknown
    })
    key == "baseus_volume_limit" -> if (option == "0") getString(R.string.action_off) else getString(R.string.jb_fixed_db, option)
    key == "baseus_spatial_mode" -> getString(when (option) {
        "music" -> R.string.setting_sound_mode_music
        "cinema" -> R.string.setting_upmix_option_cinema
        "gaming" -> R.string.action_game_mode
        else -> R.string.action_off
    })
    key == "baseus_transparency_mode" -> getString(if (option == "voice") R.string.setting_baseus_transparency_voice else R.string.setting_baseus_transparency_full)
    key == "baseus_sleep_volume" -> getString(if (option == "enhanced") R.string.setting_baseus_volume_enhanced else R.string.op_level_standard)
    key == "baseus_anc_scene" -> getString(when (option) {
        "adaptive" -> R.string.scene_adaptive
        "mild" -> R.string.setting_baseus_scene_mild
        "deep" -> R.string.setting_baseus_scene_deep
        "normal" -> R.string.setting_baseus_scene_normal
        "indoor" -> R.string.setting_baseus_scene_indoor
        "outdoor" -> R.string.setting_baseus_scene_outdoor
        "commute" -> R.string.setting_baseus_scene_commute
        "travel" -> R.string.setting_baseus_scene_travel
        else -> R.string.setting_effect_custom
    })
    key in setOf("baseus_double_press", "baseus_triple_press", "baseus_hold") -> getString(when (option) {
        "voice_assistant" -> R.string.action_voice_assistant
        "low_latency" -> R.string.setting_sh_low_latency
        "bass_boost" -> R.string.action_bass_boost
        "spatial_audio" -> R.string.action_spatial_audio
        else -> R.string.unknown
    })
    key == "codec_in_use" -> if (option == "other") getString(R.string.option_codec_other) else option
    key == "nt_eq_band" -> getString(R.string.setting_nt_eq_band_number, option.removePrefix("band").toInt())
    option == "hw_gesture_off" -> getString(R.string.setting_hw_gesture_off)
    option == "hw_play_pause" -> getString(R.string.setting_hw_play_pause)
    option == "hw_next_track" -> getString(R.string.setting_hw_next_track)
    option == "hw_previous_track" -> getString(R.string.setting_hw_previous_track)
    option == "hw_assistant" -> getString(R.string.setting_hw_assistant)
    option == "hw_change_track" -> getString(R.string.setting_hw_change_track)
    option == "hw_game_mode" -> getString(R.string.setting_hw_game_mode)
    option == "hw_sleep_15" -> getString(R.string.setting_hw_sleep_15)
    option == "hw_sleep_30" -> getString(R.string.setting_hw_sleep_30)
    option == "hw_sleep_60" -> getString(R.string.setting_hw_sleep_60)
    option == "hw_sleep_90" -> getString(R.string.setting_hw_sleep_90)
    option == "hw_sleep_always" -> getString(R.string.setting_hw_sleep_always)
    option == "hw_sleep_elsewhere" -> getString(R.string.setting_hw_sleep_elsewhere)
    option == "hw_sensitivity_low" -> getString(R.string.setting_hw_sensitivity_low)
    option == "hw_sensitivity_medium" -> getString(R.string.setting_hw_sensitivity_medium)
    option == "hw_sensitivity_high" -> getString(R.string.setting_hw_sensitivity_high)
    option == "hw_face_translate" -> getString(R.string.setting_hw_face_translate)
    option == "hw_voice_memo" -> getString(R.string.setting_hw_voice_memo)
    option == "hw_pair_glasses" -> getString(R.string.setting_hw_pair_glasses)
    option == "hw_cycle_noise" -> getString(R.string.setting_hw_cycle_noise)
    option == "hw_reject_call" -> getString(R.string.setting_hw_reject_call)
    option == "hw_answer_call" -> getString(R.string.setting_hw_answer_call)
    option == "hw_volume_up" -> getString(R.string.setting_hw_volume_up)
    option == "hw_volume_down" -> getString(R.string.setting_hw_volume_down)
    option == "hw_change_volume" -> getString(R.string.setting_hw_change_volume)
    option == "hw_off_anc" -> getString(R.string.setting_hw_off_anc)
    option == "hw_off_anc_aware" -> getString(R.string.setting_hw_off_anc_aware)
    option == "hw_anc_aware" -> getString(R.string.setting_hw_anc_aware)
    option == "hw_off_aware" -> getString(R.string.setting_hw_off_aware)
    option == "hw_switch_device" -> getString(R.string.setting_hw_switch_device)
    option == "hw_cozy" -> getString(R.string.setting_hw_cozy)
    option == "hw_general" -> getString(R.string.setting_hw_general)
    option == "hw_ultra" -> getString(R.string.setting_hw_ultra)
    option == "hw_dynamic" -> getString(R.string.setting_hw_dynamic)
    option == "hw_adaptive_awareness" -> getString(R.string.setting_hw_adaptive_awareness)
    option == "hw_voice_boost" -> getString(R.string.setting_hw_voice_boost)
    option == "hw_dual_engine" -> getString(R.string.setting_hw_dual_engine)
    key == "hw_language" -> option
    key.startsWith("jb_") -> when {
        option == "off" -> getString(R.string.action_off)
        option.startsWith("min_") -> getString(R.string.setting_power_off_timer_minutes, option.removePrefix("min_").toInt())
        option.startsWith("db_") -> getString(R.string.jb_fixed_db, option.removePrefix("db_"))
        else -> JabraLabels.OPTION[option]?.let { getString(it) } ?: option.replace('_', ' ')
    }
    key == "sh_nautilus_anc" -> getString(when (option) { "off" -> R.string.action_off; "airplane" -> R.string.setting_sh_nautilus_airplane; "outdoor" -> R.string.setting_sh_nautilus_outdoor; else -> R.string.setting_sh_nautilus_home })
    key == "sh_nautilus_anc_state" -> getString(when (option) { "off" -> R.string.action_off; "on" -> R.string.setting_anc; else -> R.string.setting_sh_adaptive_anc })
    key == "sh_multi_function" -> getString(if (option == "EQModes") R.string.setting_sh_multi_eq else R.string.action_voice_assistant)
    key.startsWith("sh_nautilus_") && key != "sh_nautilus_anc" && key != "sh_nautilus_anc_state" && key != "sh_nautilus_preset" && key != "sh_nautilus_anc_middle" -> getString(when (option) {
        "off" -> R.string.action_off; "on" -> R.string.setting_sh_nautilus_on; "low" -> R.string.setting_level_low; "medium" -> R.string.setting_level_medium; "high" -> R.string.setting_level_high
        "near" -> R.string.setting_sh_nautilus_near; "far" -> R.string.setting_sh_nautilus_far; "rumble" -> R.string.setting_sh_nautilus_rumble; "thump" -> R.string.setting_sh_nautilus_thump; else -> R.string.setting_sh_nautilus_voice
    })
    key == "sk_led_mode" -> getString(when (option) { "off" -> R.string.action_off; "breathing" -> R.string.setting_sk_led_breathing; "solid" -> R.string.setting_sk_led_solid; else -> R.string.setting_sk_led_random })
    key == "sk_led_color" -> getString(when (option) { "red" -> R.string.setting_sk_color_red; "orange" -> R.string.setting_sk_color_orange; "yellow" -> R.string.setting_sk_color_yellow; "green" -> R.string.setting_sk_color_green; "cyan" -> R.string.setting_sk_color_cyan; "blue" -> R.string.setting_sk_color_blue; "purple" -> R.string.setting_sk_color_purple; "pink" -> R.string.setting_sk_color_pink; else -> R.string.setting_sk_color_white })
    key == "sk_crusher_mode" -> getString(when (option) { "high" -> R.string.setting_level_high; "medium" -> R.string.setting_level_medium; else -> R.string.setting_level_low })
    key == "sk_spatial" -> getString(when (option) { "off" -> R.string.action_off; "fixed_to_head" -> R.string.setting_sk_spatial_head; else -> R.string.setting_sk_spatial_room })
    key == "sk_language" -> option
    key.startsWith("sk_button_") || key.startsWith("sk_rbutton_") -> getString(when (option) {
        "stay_aware" -> R.string.setting_sk_action_stay_aware
        "spotify" -> R.string.setting_sk_action_spotify
        "none" -> R.string.setting_sk_action_none
        "spatial" -> R.string.setting_sk_action_spatial
        "cycle_eq" -> R.string.setting_sk_action_cycle_eq
        "head_tracking" -> R.string.setting_sk_action_head_tracking
        "play_pause" -> R.string.setting_sk_action_play_pause
        "track_back" -> R.string.setting_sk_action_track_back
        "track_forward" -> R.string.setting_sk_action_track_forward
        "volume_down" -> R.string.setting_sk_action_volume_down
        "volume_up" -> R.string.setting_sk_action_volume_up
        "take_photo" -> R.string.setting_sk_action_take_photo
        else -> R.string.setting_sk_action_voice_assistant
    })
    key == "sh_auto_off" -> if (option == "0") getString(R.string.action_off) else getString(R.string.setting_power_off_timer_minutes, option.toInt())
    key == "sh_tap_sensitivity" || key == "sh_transparency_level" -> getString(when (option) { "low" -> R.string.setting_level_low; "mid", "medium" -> R.string.setting_level_medium; else -> R.string.setting_level_high })
    key == "sh_auracast_source" -> getString(when (option) { "receiving" -> R.string.setting_sh_auracast_receiving; "synced" -> R.string.setting_sh_auracast_synced; "code_required" -> R.string.setting_sh_auracast_code; "bad_code" -> R.string.setting_sh_auracast_bad_code; "failed" -> R.string.setting_sh_auracast_failed; else -> R.string.setting_sh_auracast_not_synced })
    key.startsWith("sh_fit_") -> getString(when (option) { "bad" -> R.string.setting_sh_fit_bad; "acceptable" -> R.string.setting_sh_fit_acceptable; "good" -> R.string.setting_sh_fit_good; "invalid" -> R.string.setting_sh_fit_invalid; "not_ready" -> R.string.setting_sh_fit_not_ready; else -> R.string.unknown })
    key.startsWith("sh_wear") -> getString(when (option) { "in_case" -> R.string.setting_sh_wear_in_case; "not_on_head" -> R.string.setting_sh_wear_off; "on_head" -> R.string.setting_sh_wear_on; else -> R.string.unknown })
    key == "sh_prompts" -> getString(when (option) { "tone_voice_off" -> R.string.action_off; "tone_on" -> R.string.setting_sh_prompts_tones; else -> R.string.setting_sh_prompts_voice })
    key == "a3959_nc_mode" -> getString(when (option) { "manual" -> R.string.a3959_manual; "adaptive" -> R.string.a3959_adaptive; else -> R.string.a3959_multi_scene })
    key == "a3959_scene" -> getString(when (option) { "transport" -> R.string.a3959_transport; "outdoor" -> R.string.a3959_outdoor; else -> R.string.a3959_indoor })
    key == "a3954_spatial_mode" -> option.replace('_', ' ').replaceFirstChar { it.uppercase() }
    key == "a3954_ambient_mode" -> getString(when (option) {
        "transparency" -> R.string.anc_transparency
        "normal" -> R.string.anc_off
        "anc" -> R.string.setting_anc
        else -> R.string.setting_a3954_airplane_mode
    })
    key == "a3954_auto_power_off_duration" -> if (option == "off") getString(R.string.action_off) else getString(R.string.setting_power_off_timer_minutes, option.toInt())
    key == "op_head_motion" -> getString(if (option == "nod") R.string.op_head_nod else R.string.op_head_shake)
    key == "op_peer_connect" || key == "op_peer_disconnect" || key == "ca_peer_connect" || key == "ca_peer_disconnect" || key == "ef_codec_in_use" -> option
    key == "op_spatial" -> getString(when (option) {
        "fixed" -> R.string.op_spatial_fixed
        "head_tracking" -> R.string.op_spatial_head
        else -> R.string.action_off
    })
    key == "op_noise_level" -> getString(when (option) {
        "smart" -> R.string.op_level_smart
        "light" -> R.string.op_level_light
        "moderate" -> R.string.op_level_moderate
        "strong" -> R.string.op_level_strong
        "less_noise" -> R.string.op_level_less
        "standard_noise" -> R.string.op_level_standard
        else -> R.string.op_level_more
    })
    key == "ca_noise" -> getString(when (option) {
        "off" -> R.string.action_off
        "anc_high" -> R.string.setting_ca_noise_anc_high
        "anc_med" -> R.string.setting_ca_noise_anc_med
        "anc_low" -> R.string.setting_ca_noise_anc_low
        "transparency_low" -> R.string.setting_ca_transparency_low
        "transparency_high" -> R.string.setting_ca_transparency_high
        else -> R.string.setting_ca_voice_focus
    })
    key.startsWith("ca_tp_") -> getString(when (option) {
        "play_pause" -> R.string.setting_ca_play_pause
        "next" -> R.string.setting_ca_next
        "previous" -> R.string.setting_ca_previous
        "volume_up" -> R.string.setting_ca_volume_up
        "volume_down" -> R.string.setting_ca_volume_down
        "anc_mode" -> R.string.setting_ca_ambient_modes_control
        "assistant" -> R.string.setting_ca_assistant
        else -> R.string.action_none
    })
    key.startsWith("sc_calibrate_") || key == "sc_personal_anc_result" -> getString(if (option == "passed") R.string.setting_sc_passed else R.string.setting_sc_failed)
    key == "sc_neck_report" -> getString(if (option == "on") R.string.on else R.string.action_off)
    key == "sc_dongle_type" -> getString(when (option) {
        "oculus" -> R.string.setting_sc_dongle_oculus
        "playstation" -> R.string.setting_sc_dongle_playstation
        "pc" -> R.string.setting_sc_dongle_pc
        "switch" -> R.string.setting_sc_dongle_switch
        "phone" -> R.string.setting_sc_dongle_phone
        else -> R.string.setting_sc_dongle_other
    })
    key == "sc_voice_language" -> getString(if (option == "chinese") R.string.setting_sc_language_chinese else R.string.setting_sc_language_english)
    key == "sc_light_mode" -> getString(when (option) {
        "breathing" -> R.string.setting_sc_light_breathing
        "on" -> R.string.setting_sc_light_on
        else -> R.string.setting_sc_light_saving
    })
    key == "sc_light_colour" -> getString(when (option) {
        "violet" -> R.string.setting_sc_colour_violet
        "coral" -> R.string.setting_sc_colour_coral
        "pink" -> R.string.setting_sc_colour_pink
        "blue" -> R.string.setting_sc_colour_blue
        else -> R.string.setting_sc_colour_purple
    })
    key == "sc_nc_double_press" || key == "sc_mfb_hold" -> getString(when (option) {
        "bass" -> R.string.setting_sc_action_bass
        "assistant" -> R.string.setting_ca_assistant
        "nap" -> R.string.setting_sc_action_nap
        else -> R.string.action_none
    })
    key == "sc_life_nc_eq" -> getString(when (option) {
        "sc_life_nc_bass" -> R.string.setting_sc_life_nc_bass
        "sc_life_nc_office" -> R.string.setting_sc_life_nc_office
        else -> R.string.setting_sc_life_nc_original
    })
    key == "sc_press_sensitivity" -> getString(when (option) {
        "low" -> R.string.setting_sc_press_low
        "medium" -> R.string.setting_sc_press_medium
        "high" -> R.string.setting_sc_press_high
        "softest" -> R.string.setting_sc_press_softest
        "soft" -> R.string.setting_sc_press_soft
        "normal" -> R.string.setting_sc_press_normal
        "firm" -> R.string.setting_sc_press_firm
        else -> R.string.setting_sc_press_firmest
    })
    key.startsWith("ca_case_") -> getString(if (option == "on") R.string.on else R.string.action_off)
    key == "ca_auto_off" -> if (option == "never") getString(R.string.setting_ca_never) else option
    key == "ca_language" -> getString(when (option) {
        "yue" -> R.string.setting_ca_cantonese
        "tones" -> R.string.setting_ca_tones
        "celebrity" -> R.string.setting_ca_celebrity
        "off" -> R.string.action_off
        "ko" -> R.string.language_ko
        "zh" -> R.string.language_zh
        "fr" -> R.string.language_fr
        "de" -> R.string.language_de
        "it" -> R.string.language_it
        "ja" -> R.string.language_ja
        "es" -> R.string.language_es
        else -> R.string.language_en
    })
    key == "ca_codec" -> when (option) {
        "sbc" -> "SBC"
        "aac" -> "AAC"
        "aptx" -> "aptX"
        else -> "AAC + aptX"
    }
    key == "ca_preset" -> getString(when (option) {
        "neutral" -> R.string.setting_ca_neutral
        "immersive" -> R.string.setting_ca_immersive
        "rnb" -> R.string.setting_ca_rnb
        "electronic" -> R.string.setting_ca_electronic
        "rock" -> R.string.setting_ca_rock
        else -> R.string.setting_ca_voice
    })
    key.startsWith("jbl_p5_") -> getString(
        when (option) {
            "ambientSound" -> R.string.setting_jbl_fn_noise
            "talkThruOnOff" -> R.string.setting_jbl_fn_talk_thru
            "volumeUp" -> R.string.setting_jbl_fn_volume_up
            "volumeDown" -> R.string.setting_jbl_fn_volume_down
            "playPause" -> R.string.setting_jbl_fn_play_pause
            "nextTrack" -> R.string.setting_jbl_fn_next
            "previousTrack" -> R.string.setting_jbl_fn_previous
            "eQOnOff" -> R.string.setting_jbl_fn_eq
            "spatialSoundOnOff", "spatialSoundControl" -> R.string.setting_jbl_fn_spatial
            "voiceAwareOnOff" -> R.string.setting_jbl_fn_voice_aware
            "activateNativeVoiceAssistant" -> R.string.setting_jbl_fn_assistant
            "none" -> R.string.action_none
            else -> R.string.action_other
        },
    )
    key == "sp_panoramic_sound" -> getString(
        when (option) {
            "music" -> R.string.setting_panoramic_music
            "movie" -> R.string.setting_panoramic_movie
            else -> R.string.setting_panoramic_normal
        },
    )
    key == "sound_effect" -> getString(when (option) {
        "ult" -> R.string.setting_effect_ult
        "ult_1" -> R.string.setting_ult_1
        "ult_2" -> R.string.setting_ult_2
        "custom" -> R.string.setting_effect_custom
        "flat" -> R.string.setting_effect_flat
        "live" -> R.string.setting_effect_live
        else -> R.string.action_off
    })
    key == "ult_mode" -> getString(when (option) {
        "ult_1" -> R.string.setting_ult_1
        "ult_2" -> R.string.setting_ult_2
        else -> R.string.action_off
    })
    key == "anc_level" -> getString(if (option == "high") R.string.setting_anc_level_high else R.string.setting_anc_level_low)
    key == "noise_strength" -> getString(
        when (option) {
            "adaptive" -> R.string.scene_adaptive
            "high" -> R.string.setting_level_high
            "mid" -> R.string.setting_level_mid
            "wind" -> R.string.scene_wind
            else -> R.string.setting_level_low
        },
    )
    key == "eq_preset" -> getString(
        when (option) {
            "bass" -> R.string.setting_eq_more_bass
            "treble" -> R.string.setting_eq_more_treble
            "voice" -> R.string.setting_eq_voice
            "custom" -> R.string.setting_eq_custom
            "dirac" -> R.string.setting_eq_dirac
            else -> R.string.setting_eq_balanced
        },
    )
    key == "anc_scene" -> getString(
        when (option) {
            "adaptive" -> R.string.scene_adaptive
            "indoor" -> R.string.scene_indoor
            "commuting" -> R.string.setting_scene_commuting
            "noisy" -> R.string.setting_scene_noisy
            else -> R.string.scene_wind
        },
    )
    key == "transparency_mode" -> getString(
        when (option) {
            "pass_through" -> R.string.setting_transparency_pass_through
            "voice" -> R.string.setting_transparency_voice
            else -> R.string.setting_transparency_normal
        },
    )
    key == "connection_mode" -> when (option) {
        "ldac" -> "LDAC"
        "game" -> getString(R.string.action_game_mode)
        else -> getString(R.string.setting_connection_standard)
    }
    key == "qcy_music_mode" -> getString(
        when (option) {
            "gaming" -> R.string.action_game_mode
            "movie" -> R.string.setting_qcy_mode_movie
            else -> R.string.setting_qcy_mode_music
        },
    )
    key == "qcy_touch_sensitivity" -> getString(
        when (option) {
            "high" -> R.string.setting_level_high
            "medium" -> R.string.setting_level_medium
            else -> R.string.setting_qcy_sensitivity_normal
        },
    )
    key == "upmix_series" -> getString(
        when (option) {
            "upmix_cinema" -> R.string.setting_upmix_option_cinema
            "upmix_game" -> R.string.setting_upmix_option_game
            "upmix_music" -> R.string.setting_upmix_option_music
            else -> R.string.action_off
        },
    )
    key == "le_audio_mode" -> getString(
        when (option) {
            "le_low_latency" -> R.string.setting_le_low_latency
            "le_low_latency_eq" -> R.string.setting_le_low_latency_eq
            else -> R.string.setting_le_high_reliability
        },
    )
    key == "dirac_eq" -> getString(
        when (option) {
            "dirac_rock" -> R.string.setting_dirac_rock
            "dirac_electronic" -> R.string.setting_dirac_electronic
            "dirac_pop" -> R.string.setting_dirac_pop
            "dirac_vocals" -> R.string.setting_dirac_vocals
            "dirac_classical" -> R.string.setting_dirac_classical
            "custom" -> R.string.setting_dirac_custom
            else -> R.string.setting_dirac_opteo
        },
    )
    key == "power_off_time" -> option.toIntOrNull()?.let { getString(R.string.shutdown_minutes, it) } ?: option
    key == "bose_volume_control" -> getString(
        when (option) {
            "bose_volume_buttons" -> R.string.setting_bose_volume_buttons
            "bose_volume_touch" -> R.string.setting_bose_volume_touch
            "bose_volume_motion" -> R.string.setting_bose_volume_motion
            else -> R.string.action_off
        },
    )
    key == "bose_teams_button" -> getString(if (option == "bose_teams_dedicated") R.string.setting_bose_teams_dedicated else R.string.setting_bose_teams_combination)
    key == "sound_mode" -> getString(if (option == "sleep_mode") R.string.setting_sound_mode_sleep else R.string.setting_sound_mode_music)
    key == "smart_playback" -> getString(
        when (option) {
            "pause_play" -> R.string.setting_playback_pause_play
            "pause" -> R.string.setting_playback_pause
            else -> R.string.setting_level_off
        },
    )
    key == "ear_return" || key == "volume_limit" -> getString(
        when (option) {
            "off" -> R.string.setting_level_off
            "low" -> R.string.setting_level_low
            "medium" -> R.string.setting_level_medium
            else -> R.string.setting_level_high
        },
    )
    key == "codec" -> when (option) {
        "ldac" -> "LDAC"
        "lhdc" -> "LHDC"
        else -> getString(R.string.setting_codec_standard)
    }
    key == "ef_voice_language" -> getString(
        when (option) {
            "japanese" -> R.string.language_ja
            "chinese" -> R.string.language_zh
            "german" -> R.string.language_de
            else -> R.string.language_en
        },
    )
    (key.startsWith("touch_") && isTouchRow(key)) || key.startsWith("ef_button_") -> getString(
        when (option) {
            "none" -> R.string.action_none
            "sh_anc" -> R.string.setting_anc
            "sh_transparency" -> R.string.anc_transparency
            "sh_lock" -> R.string.setting_sh_touch_lock
            "sh_open_ear_tip" -> R.string.setting_sh_open_eartip
            "sh_anc_transparency" -> R.string.setting_sh_anc_transparency
            "sh_sound_mode" -> R.string.setting_sh_sound_mode
            "play_pause" -> R.string.action_play_pause
            "previous" -> R.string.action_previous
            "next" -> R.string.action_next
            "noise_control" -> R.string.action_anc_cycle
            "voice_assistant" -> R.string.action_voice_assistant
            "game_mode" -> R.string.action_game_mode
            "take_picture" -> R.string.action_take_picture
            "volume_up" -> R.string.action_volume_up
            "volume_down" -> R.string.action_volume_down
            "spatial_audio" -> R.string.action_spatial_audio
            "mic_mute" -> R.string.action_mic_mute
            "answer_call" -> R.string.action_answer_call
            "answer_mute" -> R.string.action_answer_mute
            "hang_up" -> R.string.action_hang_up
            "volume_control" -> R.string.action_volume_control
            "eq_preset" -> R.string.action_eq_preset
            "bass_boost" -> R.string.action_bass_boost
            "treble_boost" -> R.string.action_treble_boost
            "previous_next" -> R.string.action_previous_next
            "volume" -> R.string.action_volume
            // EarFun's
            "anc_off" -> R.string.setting_cycle_anc_off
            "call_repeat" -> R.string.action_call_repeat
            "power_off" -> R.string.setting_power_off
            "privacy_mode" -> R.string.action_privacy_mode
            "multipoint" -> R.string.setting_multipoint
            "answer_hang_up" -> R.string.action_answer_hang_up
            "decline_call", "reject_call" -> R.string.action_decline_call
            "adjust_volume" -> R.string.action_volume_control
            "switch_device" -> R.string.setting_op_switch_device
            "switch_song" -> R.string.action_previous_next
            "switch_calls" -> R.string.action_switch_calls
            // 1MORE's touch and hold: the noise mode it switches to
            "high" -> R.string.setting_level_high
            "low" -> R.string.setting_level_low
            "wind" -> R.string.scene_wind
            else -> R.string.action_other
        },
    )
    key == "voice_detect_wait" -> getString(R.string.setting_seconds, option.toIntOrNull() ?: 0)
    key == "ef_anc_level" || key == "ef_anc_mode" -> when (option) {
        "manual" -> getString(R.string.setting_ef_manual)
        "level1", "level2", "level3", "level4" -> getString(R.string.scene_level, option.last().digitToInt())
        "anc1" -> getString(R.string.setting_ef_anc_number, 1)
        "anc2" -> getString(R.string.setting_ef_anc_number, 2)
        else -> getString(
            when (option) {
                "adaptive" -> R.string.scene_adaptive
                "ear_adaptive" -> R.string.setting_ef_ear_adaptive
                "wind" -> R.string.scene_wind
                "balance" -> R.string.setting_ef_balanced
                else -> R.string.setting_ef_standard
            },
        )
    }
    key == "ef_ambient_mode" -> getString(
        when (option) {
            "total" -> R.string.setting_ef_ambient_full
            "natural" -> R.string.setting_ef_ambient_natural
            else -> R.string.setting_transparency_normal
        },
    )
    key == "bgm_effect" -> getString(
        when (option) {
            "small" -> R.string.setting_bgm_small
            "medium" -> R.string.setting_bgm_medium
            "large" -> R.string.setting_bgm_large
            else -> R.string.action_off
        },
    )
    key == "ef_prompt_volume" -> getString(R.string.setting_percent, option.toIntOrNull() ?: 0)
    key == "ef_hearing_protection" -> option.toIntOrNull()?.let { getString(R.string.setting_ef_db, it) } ?: getString(R.string.action_off)
    option == "off" && key.startsWith("jbl_") -> getString(R.string.action_off)
    key == "jbl_speak_to_chat" -> getString(R.string.setting_jbl_after_seconds, option.toIntOrNull() ?: 0)
    key == "jbl_voice_aware" -> getString(
        when (option) {
            "low" -> R.string.setting_level_low
            "mid" -> R.string.setting_level_mid
            else -> R.string.setting_level_high
        },
    )
    key == "jbl_smart_audio_video" -> getString(
        when (option) {
            "audio" -> R.string.setting_jbl_audio
            "video" -> R.string.setting_jbl_video
            else -> R.string.action_off
        },
    )
    key == "jbl_case_language" -> JBL_CASE_LANGUAGES[option]?.let { getString(it) } ?: option
    key == "jbl_case_wake_tap" -> getString(when (option) { "single_tap" -> R.string.setting_jbl_tap_single; "double_tap" -> R.string.setting_jbl_tap_double; else -> R.string.setting_jbl_tap_triple })
    key == "jbl_ear_tips" -> getString(if (option == "open") R.string.setting_jbl_tips_open else R.string.setting_jbl_tips_sealing)
    key == "jbl_seal_left" || key == "jbl_seal_right" -> getString(if (option == "sealed") R.string.setting_jbl_sealed else R.string.setting_jbl_not_sealed)
    key == "jbl_noise_left" || key == "jbl_noise_right" -> getString(if (option == "quiet") R.string.setting_jbl_quiet else R.string.setting_jbl_noisy)
    key == "jbl_psap_voice" -> getString(when (option) { "medium" -> R.string.setting_level_medium; "high" -> R.string.setting_level_high; else -> R.string.action_off })
    key == "jbl_canal_result" -> getString(if (option == "done") R.string.setting_jbl_canal_done else R.string.setting_jbl_canal_failed)
    key == "jbl_spatial" -> getString(
        when (option) {
            "music" -> R.string.setting_jbl_music
            "game" -> R.string.setting_jbl_game
            else -> R.string.setting_jbl_movie
        },
    )
    key == "jbl_touch_left" || key == "jbl_touch_right" || key == "jbl_ui4_button" || key == "jbl_ui4_panel" -> getString(
        when (option) {
            "playback" -> R.string.setting_jbl_touch_playback
            "ambient" -> R.string.setting_jbl_touch_ambient
            "volume" -> R.string.setting_jbl_touch_volume
            "voice_assistant" -> R.string.setting_jbl_touch_assistant
            "none" -> R.string.action_none
            else -> R.string.action_other
        },
    )
    key == "jbl_av_ambient" || key == "jbl_av_eq" -> getString(
        when (option) {
            "low" -> R.string.setting_jbl_av_low
            "medium" -> R.string.setting_jbl_av_medium
            "high" -> R.string.setting_jbl_av_high
            "jazz" -> R.string.setting_jbl_av_jazz
            "vocal" -> R.string.setting_jbl_av_vocal
            "bass" -> R.string.setting_jbl_av_bass
            "user" -> R.string.setting_jbl_av_user
            else -> R.string.action_off
        },
    )
    key == "jbl_function_button" || key == "jbl_touch_panel" || key == "jbl_dial_1" || key == "jbl_dial_2" || key == "jbl_mic_button" -> getString(
        when (option) {
            "voice_assistant" -> R.string.setting_jbl_btn_assistant
            "ambient_sound" -> R.string.setting_jbl_btn_ambient
            "active_mode" -> R.string.setting_jbl_btn_active
            "talk_thru" -> R.string.setting_jbl_fn_talk_thru
            "volume" -> R.string.setting_jbl_btn_volume
            "game_chat" -> R.string.setting_jbl_btn_game_chat
            "mic_mute" -> R.string.setting_jbl_btn_mic_mute
            "led" -> R.string.setting_jbl_btn_led
            else -> R.string.action_none
        },
    )
    key == "jbl_call_effect" -> when (option) {
        "standard" -> getString(R.string.setting_jbl_natural)
        "treble" -> getString(R.string.setting_eq_more_treble)
        "bass" -> getString(R.string.setting_eq_more_bass)
        else -> option
    }
    key == "microphone" -> getString(
        when (option) {
            "right" -> R.string.setting_microphone_right
            "left" -> R.string.setting_microphone_left
            else -> R.string.setting_microphone_automatic
        },
    )
    key == "call_press_once" -> getString(if (option == "hang_up") R.string.setting_call_hang_up else R.string.setting_call_mute)
    key == "press_speed" || key == "hold_duration" || key == "volume_swipe_length" -> getString(
        when (option) {
            "slower" -> R.string.setting_option_slower
            "slowest" -> R.string.setting_option_slowest
            "shorter" -> R.string.setting_option_shorter
            "shortest" -> R.string.setting_option_shortest
            "longer" -> R.string.setting_option_longer
            "longest" -> R.string.setting_option_longest
            else -> R.string.setting_option_default
        },
    )
    key == "sleep_listening_mode" || key == "sleep_default_listening_mode" ->
        getString(if (option == "local") R.string.setting_sleep_mode_local else R.string.setting_sleep_mode_bluetooth)
    (key == "sc_a10_play_time" || key == "sc_a10_countdown") && option == "keep" -> getString(R.string.setting_sc_keep_playing)
    key == "sleep_timer" || key == "sc_a10_play_time" || key == "sc_a10_countdown" -> option.toIntOrNull()?.let { getString(R.string.shutdown_minutes, it) } ?: getString(R.string.action_off)
    key == "auto_off" && option == "when_taken_off" -> getString(R.string.shutdown_when_taken_off)
    key == "auto_off" -> option.toIntOrNull()?.let { getString(R.string.shutdown_minutes, it) } ?: getString(R.string.shutdown_never)
    key == "connection_priority" -> getString(
        when (option) {
            "sound_quality" -> R.string.setting_sony_sound_quality
            "low_latency" -> R.string.setting_sony_low_latency
            else -> R.string.setting_sony_stable
        },
    )
    key.startsWith("assign_") -> getString(
        when (option) {
            "noise_control" -> R.string.action_anc_cycle
            "noise_control_mic" -> R.string.setting_sony_noise_control_mic
            "noise_control_listening_mode" -> R.string.setting_sony_noise_control_listening_mode
            "volume" -> R.string.setting_hold_volume
            "playback", "playback_limited" -> R.string.setting_sony_playback
            "track" -> R.string.setting_sony_track
            "voice_assistant" -> R.string.action_voice_assistant
            "google_assistant" -> R.string.setting_sony_google_assistant
            "alexa" -> R.string.setting_sony_alexa
            "quick_access", "noise_control_quick_access", "listening_mode_quick_access" -> R.string.setting_sony_quick_access
            "none" -> R.string.setting_sony_no_function
            else -> R.string.setting_sony_other_function
        },
    )
    key == "spatial_audio_mode" -> getString(
        when (option) {
            "room" -> R.string.setting_bose_spatial_room
            "head" -> R.string.setting_bose_spatial_head
            else -> R.string.action_off
        },
    )
    key.startsWith("bose_button_") -> getString(
        when (option) {
            "voice_assistant" -> R.string.action_voice_assistant
            "noise_cycle" -> R.string.action_anc_cycle
            "battery_level" -> R.string.setting_bose_action_battery
            "play_pause" -> R.string.action_play_pause
            "cnc_up" -> R.string.setting_bose_action_cnc_up
            "cnc_down" -> R.string.setting_bose_action_cnc_down
            "switch_device" -> R.string.setting_bose_action_switch_device
            "conversation_mode" -> R.string.setting_bose_action_conversation
            "track_forward" -> R.string.action_next
            "track_back" -> R.string.action_previous
            "wind_mode" -> R.string.setting_bose_action_wind
            "disabled" -> R.string.action_none
            "modes_carousel" -> R.string.action_change_mode
            "volume_presets" -> R.string.setting_bose_action_volume_presets
            "spatial_audio" -> R.string.setting_bose_spatial_audio
            else -> R.string.setting_bose_action_other
        },
    )
    key == "light_mode" || key == "light_colour" -> getString(
        when (option) {
            "monochrome" -> R.string.setting_light_monochrome
            "breathe" -> R.string.setting_light_breathe
            "rgb" -> R.string.setting_light_rgb
            "ice_blue" -> R.string.setting_light_ice_blue
            "white" -> R.string.setting_light_white
            "green" -> R.string.setting_light_green
            "red" -> R.string.setting_light_red
            "yellow" -> R.string.setting_light_yellow
            else -> R.string.action_off
        },
    )
    key == "power_off_timer" -> option.toIntOrNull()?.let { getString(R.string.setting_power_off_timer_minutes, it) } ?: getString(R.string.action_off)
    key == "anr" || key == "sidetone_level" -> getString(
        when (option) {
            "off" -> R.string.setting_level_off
            "low" -> R.string.setting_level_low
            "medium" -> R.string.setting_level_medium
            "wind" -> R.string.setting_anr_wind
            else -> R.string.setting_level_high
        },
    )
    key.startsWith("hold_cycle") -> getString(
        when (option) {
            "anc_ambient" -> R.string.setting_cycle_anc_ambient
            "anc_off" -> R.string.setting_cycle_anc_off
            else -> R.string.setting_cycle_ambient_off
        },
    )
    key.startsWith("hold_") -> getString(
        when (option) {
            "voice_assistant" -> R.string.action_voice_assistant
            "bixby" -> R.string.setting_hold_bixby
            "digital_assistant" -> R.string.setting_hold_digital_assistant
            "noise_control" -> R.string.action_anc_cycle
            "volume" -> R.string.setting_hold_volume
            "spotify" -> R.string.setting_hold_spotify
            "ambient_sound" -> R.string.setting_ambient_sound
            "anc" -> R.string.setting_anc
            "quick_ambient_sound" -> R.string.setting_hold_quick_ambient
            // Google Pixel Buds' press and hold.
            "live_translate" -> R.string.setting_hold_live_translate
            "check_notifications" -> R.string.setting_hold_check_notifications
            "previous" -> R.string.action_previous
            "next" -> R.string.action_next
            "play_pause" -> R.string.action_play_pause
            "set_in_google_app" -> R.string.setting_hold_google_app
            else -> R.string.setting_hold_custom
        },
    )
    key.startsWith("a3954_") -> option.replace('_', ' ').replaceFirstChar { it.uppercase() }
    else -> option
}

/** The smart case's languages, each named in itself. */
private val JBL_CASE_LANGUAGES = mapOf(
    "english" to R.string.setting_jbl_lang_english,
    "dutch" to R.string.setting_jbl_lang_dutch,
    "french" to R.string.setting_jbl_lang_french,
    "german" to R.string.setting_jbl_lang_german,
    "italian" to R.string.setting_jbl_lang_italian,
    "japanese" to R.string.setting_jbl_lang_japanese,
    "korean" to R.string.setting_jbl_lang_korean,
    "portuguese" to R.string.setting_jbl_lang_portuguese,
    "russian" to R.string.setting_jbl_lang_russian,
    "chinese_simplified" to R.string.setting_jbl_lang_chinese_simplified,
    "spanish" to R.string.setting_jbl_lang_spanish,
    "thai" to R.string.setting_jbl_lang_thai,
    "vietnamese" to R.string.setting_jbl_lang_vietnamese,
)

/** A level's value in words where it has some: balance from the middle, the tone from soft to clear. */
@Composable
private fun levelName(key: String, value: Int, max: Int): String = when (key) {
    "jbl_case_screen_time" -> if (value == 0) stringResource(R.string.setting_jbl_case_never) else stringResource(R.string.setting_jbl_case_seconds, value * 5)
    "jbl_psap_balance" -> {
        val middle = max / 2
        when {
            value < middle -> stringResource(R.string.setting_balance_left, middle - value)
            value > middle -> stringResource(R.string.setting_balance_right, value - middle)
            else -> stringResource(R.string.setting_balance_middle)
        }
    }
    "sc_volume_limit_db", "a3954_volume_limit_db" -> stringResource(R.string.db, value.toString())
    "sc_volume_balance", "tech_balance" -> when {
        value < 0 -> stringResource(R.string.setting_balance_left, -value)
        value > 0 -> stringResource(R.string.setting_balance_right, value)
        else -> stringResource(R.string.setting_balance_middle)
    }
    "balance" -> {
        val middle = max / 2
        when {
            value < middle -> stringResource(R.string.setting_balance_left, middle - value)
            value > middle -> stringResource(R.string.setting_balance_right, value - middle)
            else -> stringResource(R.string.setting_balance_middle)
        }
    }
    "nt_eq_gain_1", "nt_eq_gain_2", "nt_eq_gain_3", "nt_eq_gain_4", "nt_eq_gain_5", "nt_eq_gain_6", "nt_eq_gain_7", "nt_eq_gain_8" -> {
        // Half dB steps, with the sign.
        val half = if (value % 2 == 0) "" else ".5"
        val size = "${kotlin.math.abs(value) / 2}$half"
        stringResource(R.string.db, if (value > 0) signed("+$size") else if (value < 0) signed("-$size") else size)
    }
    "nt_eq_hz" -> stringResource(R.string.hz, value.toString())
    "nt_eq_q" -> "${value / 10}.${value % 10}"
    "clear_bass", "eq_bass", "eq_low_mid", "eq_mid", "eq_high_mid", "eq_treble" -> if (value > 0) signed("+$value") else if (value < 0) signed(value.toString()) else value.toString()
    "ambient_custom_tone" -> when (value - max / 2) {
        -2 -> stringResource(R.string.setting_tone_softer)
        -1 -> stringResource(R.string.setting_tone_soft)
        0 -> stringResource(R.string.setting_tone_neutral)
        1 -> stringResource(R.string.setting_tone_clear)
        2 -> stringResource(R.string.setting_tone_clearer)
        else -> value.toString()
    }
    else -> value.toString()
}

/** A band of a custom equalizer, named by its frequency (key "eq_62", "eq_16000"): HeyMelody's earbuds. */
private fun eqBandTitle(key: String): String? {
    val hz = key.takeIf { it.startsWith("eq_") }?.removePrefix("eq_")?.toIntOrNull() ?: return null
    return if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"
}

private fun actionStart(key: String): Int = if (key.startsWith("tech_peer_link_")) R.string.setting_tech_connect else when (key) {
    "tech_find" -> R.string.setting_dell_find_sound_start
    "tech_eq_save" -> R.string.setting_tech_eq_save
    "tech_play_prompt" -> R.string.setting_tech_play_prompt
    "dell_save_eq" -> R.string.setting_dell_save_eq
    "dell_create_eq" -> R.string.setting_dell_create_eq
    "dell_find_sound" -> R.string.setting_dell_find_sound_start
    "baseus_pair_device" -> R.string.setting_baseus_pair_device
    "baseus_tip_reset" -> R.string.setting_baseus_tip_reset
    "baseus_anc_test" -> R.string.setting_baseus_anc_test
    "baseus_alarm_preview" -> R.string.setting_baseus_alarm_preview
    "baseus_alarm_new" -> R.string.setting_baseus_alarm_new
    "baseus_alarm_save" -> R.string.setting_baseus_alarm_save
    "baseus_alarm_delete" -> R.string.setting_baseus_alarm_delete
    "baseus_alarm_cancel" -> R.string.cancel
    "hw_ring_left", "hw_ring_right" -> R.string.setting_find_start
    "hw_pair_new" -> R.string.setting_hw_pair_new_start
    "op_eq_new" -> R.string.setting_op_eq_new
    "find", "find_phone" -> R.string.setting_find_start
    "nt_eq_reset" -> R.string.setting_nt_eq_reset
    "find_hub" -> R.string.setting_find_hub_open
    "sk_tile" -> R.string.setting_sk_tile_open
    "nc_optimizer" -> R.string.setting_nc_optimizer_start
    "restart" -> R.string.setting_restart
    "power_off" -> R.string.setting_power_off
    "sh_touch_default" -> R.string.setting_sh_touch_default
    "sh_personalized_reset" -> R.string.setting_sh_personalized_reset
    "sh_find_left" -> R.string.setting_sh_find_left
    "sh_find_right" -> R.string.setting_sh_find_right
    "fairbuds_find_both", "fairbuds_find" -> R.string.setting_fairbuds_find_both
    "sh_fit_test" -> R.string.setting_sh_fit_start
    "sc_calibrate_table" -> R.string.setting_sc_calibrate_table
    "sc_calibrate_worn" -> R.string.setting_sc_calibrate_worn
    "sc_personal_anc" -> R.string.setting_sc_personal_anc
    "sc_personal_anc_reset" -> R.string.setting_sc_personal_anc_reset
    "sc_calibrate_in_ear" -> R.string.setting_sc_calibrate_in_ear
    "sc_calibrate_neck" -> R.string.setting_sc_calibrate_neck
    "sc_neck_history" -> R.string.setting_sc_neck_history
    "sc_neck_clear" -> R.string.setting_sc_neck_clear
    "sc_hear_id_delete" -> R.string.setting_sc_hear_id_delete
    "sc_a10_play" -> R.string.setting_sc_a10_play
    "sc_a10_pause" -> R.string.setting_sc_a10_pause
    "sc_a10_alarm_clear" -> R.string.setting_sc_a10_alarm_clear
    "sc_dongle_disconnect" -> R.string.setting_sc_dongle_disconnect
    "jbl_seal_check" -> R.string.setting_jbl_seal_check
    "jbl_case_saver_remove" -> R.string.setting_jbl_case_saver_remove
    "jbl_auracast_scan" -> R.string.setting_jbl_auracast_scan
    "jbl_auracast_stop" -> R.string.setting_jbl_auracast_stop
    "jbl_noise_check" -> R.string.setting_jbl_noise_check
    "jbl_canal_test" -> R.string.setting_jbl_canal_test
    "sh_auracast_scan" -> R.string.setting_sh_auracast_scan
    "sk_voice_on" -> R.string.setting_sk_voice_on
    "sk_voice_off" -> R.string.setting_sk_voice_off
    else -> if (key.startsWith("baseus_peer_forget_")) R.string.setting_baseus_peer_forget else R.string.setting_action_start
}

private fun actionStop(key: String): Int = if (key.startsWith("tech_peer_link_")) R.string.setting_tech_disconnect else when (key) {
    "tech_find" -> R.string.setting_dell_find_sound_stop
    "dell_find_sound" -> R.string.setting_dell_find_sound_stop
    "baseus_pair_device" -> R.string.setting_baseus_pair_stop
    "baseus_alarm_preview" -> R.string.setting_baseus_alarm_preview_stop
    "hw_ring_left", "hw_ring_right" -> R.string.setting_find_stop
    "find", "find_phone" -> R.string.setting_find_stop
    "nc_optimizer" -> R.string.setting_nc_optimizer_stop
    "sh_find_left", "sh_find_right", "fairbuds_find_both", "fairbuds_find" -> R.string.setting_find_stop
    "sh_fit_test" -> R.string.setting_sh_fit_cancel
    "sc_calibrate_table", "sc_calibrate_worn", "sc_calibrate_in_ear", "sc_calibrate_neck" -> R.string.setting_sc_calibrating
    "sc_personal_anc" -> R.string.setting_sc_personal_anc_cancel
    "jbl_seal_check", "jbl_noise_check", "jbl_canal_test" -> R.string.setting_jbl_testing
    "jbl_auracast_scan" -> R.string.setting_jbl_auracast_scanning
    else -> R.string.setting_action_stop
}
