package io.github.omegadestroyer.pairfree.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.CustomKeys
import io.github.omegadestroyer.pairfree.protocol.soundcore.TouchPress

// Words for the values in data/soundpeats/commands.json. The numbers come from the generated
// tables; only their names are matched here.

/** The value of [name] in [command]'s table, for example `anc` in ANC mode. */
fun numberOf(command: Command, name: String): Int = command.labels.entries.first { it.value == name }.key

/** Keep the shared ANC keys and use the QCE app's names and order for Brussels only. */
internal enum class NoiseMode(val key: String, @StringRes val title: Int, @StringRes val qceTitle: Int = title) {
    OFF("off", R.string.anc_off),
    CANCELLING("anc", R.string.anc_cancelling, R.string.bose_qce_quiet),
    TRANSPARENCY("transparency", R.string.anc_transparency, R.string.bose_qce_aware),
    ;

    val value: Int get() = numberOf(Command.ANC_MODE, key)

    @StringRes fun label(boseQce: Boolean): Int = if (boseQce) qceTitle else title

    companion object {
        val qceOrder = listOf(CANCELLING, TRANSPARENCY, OFF)
        fun of(key: String?): NoiseMode? = entries.firstOrNull { it.key == key }
    }
}

/** A noise-cancelling scene. The official app shows `normal` (0x11) with its adaptive label (docs/soundpeats/PROTOCOL.md 3.1). */
/**
 * An EQ preset's name in the app's language: its entry in the language file where it has one ([VendorNames]), else the
 * English wording, which stays the preset's name inside the app.
 */
fun Context.presetLabel(name: String): String = VendorNames.ID[name]?.let { getString(it) } ?: name

@Composable
fun sceneName(code: Int): String = LocalContext.current.sceneLabel(code)

@Composable
fun transparencyName(code: Int): String = LocalContext.current.transparencyLabel(code)

/** [sceneName] where no composition is at hand (the home screen widget). */
fun Context.sceneLabel(code: Int): String = when (val name = Command.ANC_LEVEL.labels[code]) {
    "normal", "adaptive" -> getString(R.string.scene_adaptive)
    "indoor" -> getString(R.string.scene_indoor)
    "outdoor" -> getString(R.string.scene_outdoor)
    "traffic" -> getString(R.string.scene_traffic)
    "anti_wind" -> getString(R.string.scene_wind)
    else -> if (name != null && name.startsWith("level_")) getString(R.string.scene_level, code) else unknownCodeLabel(code)
}

/** [transparencyName] where no composition is at hand. */
fun Context.transparencyLabel(code: Int): String = when (Command.TRANSPARENCY_LEVEL.labels[code]) {
    "voice_enhance" -> getString(R.string.transparency_voice)
    "standard" -> getString(R.string.transparency_standard)
    else -> unknownCodeLabel(code)
}

private fun Context.unknownCodeLabel(code: Int): String = getString(R.string.code_unknown, "0x" + code.toString(16).uppercase().padStart(2, '0'))

/** Tap, double tap, triple tap or press and hold, from a gesture name such as `double_left`. */
enum class GestureKind(val prefix: String) { TAP("tap"), DOUBLE("double"), TRIPLE("triple"), HOLD("hold") }

enum class Side(val suffix: String) { LEFT("left"), RIGHT("right") }

/** The gesture number for [kind] on [side], or null if the table has none. */
fun gesture(kind: GestureKind, side: Side): Int? =
    CustomKeys.GESTURES.entries.firstOrNull { it.value == "${kind.prefix}_${side.suffix}" }?.key

@Composable
fun gestureName(kind: GestureKind): String = stringResource(
    when (kind) {
        GestureKind.TAP -> R.string.gesture_tap
        GestureKind.DOUBLE -> R.string.gesture_double
        GestureKind.TRIPLE -> R.string.gesture_triple
        GestureKind.HOLD -> R.string.gesture_hold
    },
)

@Composable
fun sideName(side: Side): String = stringResource(if (side == Side.LEFT) R.string.left else R.string.right)

@Composable
fun actionName(action: Int): String = when (CustomKeys.ACTIONS[action]) {
    "none" -> stringResource(R.string.action_none)
    "volume_up" -> stringResource(R.string.action_volume_up)
    "volume_down" -> stringResource(R.string.action_volume_down)
    "play_pause" -> stringResource(R.string.action_play_pause)
    "game_mode" -> stringResource(R.string.action_game_mode)
    "previous" -> stringResource(R.string.action_previous)
    "next" -> stringResource(R.string.action_next)
    "anc_cycle" -> stringResource(R.string.action_anc_cycle)
    "voice_assistant" -> stringResource(R.string.action_voice_assistant)
    else -> unknownCode(action)
}

/** A Soundcore press (data/soundcore/devices.json buttons). */
@Composable
fun pressName(press: TouchPress): String = stringResource(
    when (press) {
        TouchPress.SINGLE -> R.string.gesture_tap
        TouchPress.DOUBLE -> R.string.gesture_double
        TouchPress.TRIPLE -> R.string.gesture_triple
        TouchPress.LONG -> R.string.gesture_hold
        TouchPress.SLIDE_UP -> R.string.gesture_slide_up
        TouchPress.SLIDE_DOWN -> R.string.gesture_slide_down
    },
)

/** A Soundcore touch action by its name in data/soundcore/button_actions.json. */
@Composable
fun soundcoreActionName(name: String): String = when (name) {
    "volume_up" -> stringResource(R.string.action_volume_up)
    "volume_down" -> stringResource(R.string.action_volume_down)
    "previous_song" -> stringResource(R.string.action_previous)
    "next_song" -> stringResource(R.string.action_next)
    "play_pause" -> stringResource(R.string.action_play_pause)
    "ambient_sound_mode" -> stringResource(R.string.action_anc_cycle)
    "voice_assistant" -> stringResource(R.string.action_voice_assistant)
    "gaming_mode" -> stringResource(R.string.action_game_mode)
    "answer_call" -> stringResource(R.string.action_answer_call)
    "decline_call" -> stringResource(R.string.action_decline_call)
    "bass_up" -> stringResource(R.string.action_bass_up)
    "lights" -> stringResource(R.string.action_lights)
    "noise_canceling" -> stringResource(R.string.action_noise_cancelling)
    "transparency" -> stringResource(R.string.anc_transparency)
    "change_mode" -> stringResource(R.string.action_change_mode)
    "white_noise" -> stringResource(R.string.action_white_noise)
    "translate" -> stringResource(R.string.action_translate)
    "recording" -> stringResource(R.string.action_recording)
    "ask_answer" -> stringResource(R.string.action_ask_answer)
    else -> name
}

/** Prompt languages in their own words. */
@Composable
fun languageName(code: Int): String = when (Command.VOICE_LANGUAGE.labels[code]) {
    "en" -> stringResource(R.string.language_en)
    "zh" -> stringResource(R.string.language_zh)
    "de" -> stringResource(R.string.language_de)
    "ja" -> stringResource(R.string.language_ja)
    "fr" -> stringResource(R.string.language_fr)
    "es" -> stringResource(R.string.language_es)
    "it" -> stringResource(R.string.language_it)
    else -> unknownCode(code)
}

@Composable
fun shutdownName(minutes: Int): String =
    if (minutes == 0) stringResource(R.string.shutdown_never) else stringResource(R.string.shutdown_minutes, minutes)

@Composable
private fun unknownCode(code: Int): String = stringResource(R.string.code_unknown, "0x" + code.toString(16).uppercase().padStart(2, '0'))
