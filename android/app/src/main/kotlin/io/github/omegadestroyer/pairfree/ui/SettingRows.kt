package io.github.omegadestroyer.pairfree.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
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
import io.github.omegadestroyer.pairfree.rows.Rows
import io.github.omegadestroyer.pairfree.rows.Word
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
    var matrixCell by remember { mutableStateOf<Setting.Choice?>(null) }
    val context = LocalContext.current
    for (group in groups.filter { it.tab == tab }) {
        if (group.key == "ai_matrix") {
            QcyAiMatrix(group, onChange) { matrixCell = it }
            continue
        }
        if (group.key == "phone_list") {
            PhoneListPanel(group, onChange)
            continue
        }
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
                    when (Rows.words.behaviour(setting.key)) {
                        "fit_tone" -> FitTone(setting.active)
                        "find_tone" -> FindTone(setting.active, group)
                    }
                    AppButton(
                        if (setting.active) actionStopText(setting.key) else actionStartText(setting.key),
                        {
                            val link = Rows.words.link(setting.key)
                            when {
                                link != null -> try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, link.toUri()))
                                } catch (_: ActivityNotFoundException) {
                                    // no browser and no Find Hub: nothing to open
                                }
                                Rows.words.confirmsAction(setting.key, setting.active) -> confirming = setting.key
                                else -> onChange(SettingChange.Press(setting.key))
                            }
                        },
                        Modifier.fillMaxWidth(),
                        primary = setting.active,
                        destructive = Rows.words.confirmsAction(setting.key, setting.active) && !Rows.words.harmless(setting.key),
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
                                Rows.words.informationInWords(setting.key) -> optionName(setting.key, setting.value)
                                Rows.words.behaviour(setting.key) == "information_pair" -> optionName(setting.key, setting.value.substringBefore(':')) + ": " + setting.value.substringAfter(':')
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
            title = actionStartText(key),
            body = Rows.words.actionConfirmBody(key)?.let { rowText(it) } ?: stringResource(R.string.setting_restart_body),
            confirm = actionStartText(key),
            onConfirm = { onChange(SettingChange.Press(key)) },
            onDismiss = { confirming = null },
            destructive = !Rows.words.harmless(key),
        )
    }
    typing?.let { text ->
        TextEntryDialog(
            title = settingTitle(text.key),
            initial = if (Rows.words.textDialog(text.key)?.initialValue == true) text.value else "",
            hint = Rows.words.textDialog(text.key)?.hint?.let { rowText(Word(it)) } ?: settingTitle(text.key),
            confirm = Rows.words.textDialog(text.key)?.confirm?.let { rowText(Word(it)) } ?: stringResource(R.string.setting_sh_auracast_code_send),
            maxLength = text.maxLength,
            onDone = { onChange(SettingChange.Choice(text.key, it)) },
            onDismiss = { typing = null },
        )
    }
    confirmingChoice?.let { change ->
        ConfirmDialog(
            title = settingTitle(change.key),
            body = Rows.words.choiceConfirmBody(change.key, change.option)?.let { rowText(it) } ?: change.option,
            confirm = Rows.words.choiceConfirmLabel(change.key)?.let { rowText(it) } ?: stringResource(R.string.setting_sh_peer_delete_confirm),
            onConfirm = { onChange(change) },
            onDismiss = { confirmingChoice = null },
            destructive = true,
        )
    }
    matrixCell?.let { cell ->
        QcyAiCellDialog(
            cell,
            onDismiss = { matrixCell = null },
            onApply = { option ->
                onChange(SettingChange.Choice(cell.key, option))
                matrixCell = null
            },
        )
    }
    picking?.let { choice ->
        PickerDialog(
            title = settingTitle(choice.key),
            options = choice.options,
            selected = choice.value,
            label = { optionName(choice.key, it) },
            onPick = { if (Rows.words.confirmsChoice(choice.key)) confirmingChoice = SettingChange.Choice(choice.key, it) else onChange(SettingChange.Choice(choice.key, it)) },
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

/**
 * QCY's AI noise cancelling matrix as a grid: the three activities down the side, the three noise levels across the top, and each cell
 * what the earbuds do there. A cell opens the same picker as the brand's other choices; the switch above it is the feature's own.
 */
@Composable
private fun QcyAiMatrix(group: SettingGroup, onChange: (SettingChange) -> Unit, onPick: (Setting.Choice) -> Unit) {
    val toggle = group.settings.filterIsInstance<Setting.Toggle>().firstOrNull()
    val rows = group.settings.filterIsInstance<Setting.Choice>().chunked(3)
    Panel {
        Label(groupTitle(group.key))
        if (toggle != null) {
            SwitchRow(settingTitle(toggle.key), toggle.on, { onChange(SettingChange.Toggle(toggle.key, it)) }, note = settingNote(toggle.key), enabled = toggle.enabled)
            Divider()
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Spacer(Modifier.weight(1.15f))
            for (noise in 0..2) {
                Text(stringResource(aiNoise(noise)), Modifier.weight(1f), style = Look.type.label, color = Look.colors.label, textAlign = TextAlign.Center)
            }
        }
        for (activity in 1..3) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(aiActivity(activity)), Modifier.weight(1.15f), style = Look.type.small, color = Look.colors.secondaryText)
                for (noise in 0..2) {
                    val setting = rows.getOrNull(activity - 1)?.getOrNull(noise)
                    if (setting == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Look.colors.raised).clickable { onPick(setting) }.padding(horizontal = 4.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(aiCellLabel(setting), style = Look.type.small, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/** One cell's picker: the mode, then the scene or transparency strength, as the normal noise control offers them. */
@Composable
private fun QcyAiCellDialog(cell: Setting.Choice, onDismiss: () -> Unit, onApply: (String) -> Unit) {
    val initial = parseAiOption(cell.value)
    val maxTransparency = cell.options.mapNotNull { it.removePrefix("transparency_").toIntOrNull() }.maxOrNull() ?: 6
    var mode by remember(cell.key, cell.value) { mutableStateOf(initial.mode) }
    var scene by remember(cell.key, cell.value) { mutableStateOf(initial.scene) }
    var level by remember(cell.key, cell.value) { mutableStateOf(initial.level) }
    AppDialog(settingTitle(cell.key), onDismiss) {
        Label(stringResource(R.string.setting_qcy_ai_mode))
        Segmented(listOf("off", "anc", "transparency", "adaptive"), mode, { stringResource(aiModeName(it)) }, { mode = it }, primary = false)
        if (mode == "anc") {
            Label(stringResource(R.string.setting_qcy_ai_scene))
            Segmented(AI_SCENES, scene, { stringResource(aiSceneName(it)) }, { scene = it; if (it == "anti_wind") level = 1 }, primary = false)
            if (scene != "anti_wind") {
                Label(stringResource(R.string.setting_qcy_ai_level))
                Segmented((1..3).toList(), level, { stringResource(R.string.scene_level, it) }, { level = it }, primary = false)
            }
        }
        if (mode == "transparency") {
            Label(stringResource(R.string.setting_qcy_ai_level))
            Segmented((1..maxTransparency).toList(), level.coerceIn(1, maxTransparency), { stringResource(R.string.scene_level, it) }, { level = it }, primary = false)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppButton(stringResource(R.string.cancel), onDismiss, Modifier.weight(1f))
            AppButton(stringResource(R.string.setting_qcy_ai_apply), { onApply(aiOptionToken(mode, scene, level)) }, Modifier.weight(1f), primary = true)
        }
    }
}

private val AI_SCENES = listOf("noisy", "commuting", "indoor", "anti_wind")

private data class AiOption(val mode: String, val scene: String, val level: Int)

private fun parseAiOption(option: String?): AiOption = when {
    option == "off" -> AiOption("off", "noisy", 1)
    option == "adaptive" -> AiOption("adaptive", "noisy", 1)
    option?.startsWith("transparency_") == true -> AiOption("transparency", "noisy", option.removePrefix("transparency_").toIntOrNull()?.coerceIn(1, 6) ?: 1)
    option?.startsWith("anc_") == true -> {
        val body = option.removePrefix("anc_")
        AiOption("anc", body.substringBeforeLast('_'), body.substringAfterLast('_').toIntOrNull()?.coerceIn(1, 3) ?: 1)
    }
    else -> AiOption("anc", "noisy", 1)
}

private fun aiOptionToken(mode: String, scene: String, level: Int): String = when (mode) {
    "off" -> "off"
    "adaptive" -> "adaptive"
    "transparency" -> "transparency_${level.coerceIn(1, 6)}"
    else -> "anc_${scene}_${level.coerceIn(1, 3)}"
}

private fun aiModeName(mode: String): Int = when (mode) {
    "off" -> R.string.action_off
    "transparency" -> R.string.anc_transparency
    "adaptive" -> R.string.scene_adaptive
    else -> R.string.anc_cancelling
}

private fun aiSceneName(scene: String): Int = when (scene) {
    "commuting" -> R.string.setting_scene_commuting
    "indoor" -> R.string.scene_indoor
    "anti_wind" -> R.string.scene_wind
    else -> R.string.setting_scene_noisy
}

/** The words of one cell, without the option token: off, adaptive, transparency with its level, or a scene with its level. */
@Composable
private fun aiCellLabel(setting: Setting.Choice): String {
    val option = setting.value ?: return stringResource(R.string.unknown)
    val parsed = parseAiOption(option)
    return when (parsed.mode) {
        "off" -> stringResource(R.string.action_off)
        "adaptive" -> stringResource(R.string.scene_adaptive)
        "transparency" -> stringResource(R.string.setting_qcy_ai_target, stringResource(R.string.anc_transparency), parsed.level)
        else -> if (parsed.scene == "anti_wind") stringResource(R.string.scene_wind) else stringResource(R.string.setting_qcy_ai_target, stringResource(aiSceneName(parsed.scene)), parsed.level)
    }
}

/** The paired phones as a vertical list: a pairing button, then the connected and the paired names on lines of their own. */
@Composable
private fun PhoneListPanel(group: SettingGroup, onChange: (SettingChange) -> Unit) {
    Panel {
        Label(groupTitle(group.key))
        group.settings.filterIsInstance<Setting.Action>().forEach { action ->
            AppButton(
                if (action.active) actionStopText(action.key) else actionStartText(action.key),
                { onChange(SettingChange.Press(action.key)) },
                Modifier.fillMaxWidth(),
                primary = action.active,
            )
        }
        group.settings.filterIsInstance<Setting.Information>().forEach { info ->
            Divider()
            Label(settingTitle(info.key))
            val names = if (info.value == "none") emptyList() else info.value.split(", ").filter { it.isNotBlank() }
            if (names.isEmpty()) {
                Text(stringResource(R.string.action_none), color = Look.colors.secondaryText)
            } else {
                names.forEach { name -> Text(name, Modifier.fillMaxWidth().padding(vertical = 4.dp)) }
            }
        }
    }
}

private fun aiActivity(activity: Int): Int = when (activity) {
    1 -> R.string.setting_qcy_ai_activity_1
    2 -> R.string.setting_qcy_ai_activity_2
    else -> R.string.setting_qcy_ai_activity_3
}

private fun aiNoise(noise: Int): Int = when (noise) {
    0 -> R.string.setting_level_low
    1 -> R.string.setting_level_medium
    else -> R.string.setting_level_high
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

/** The slider's centre for levels that run from one side to the other, such as balance (data/<brand>/rows.json says which). */
private fun levelOrigin(setting: Setting.Level): Int = if (Rows.words.levelFromMiddle(setting.key)) (setting.min + setting.max) / 2 else setting.min

private const val SEND_AFTER_MS = 300L

/*
 * The words of the rows. Which string names each group, row, option, level and button is data (data/<brand>/rows.json, read by `Rows.words` in android/core,
 * which the desktop apps use too); these only turn a chosen word into text in the app's language (RowText.kt).
 */

@Composable
private fun groupTitle(key: String): String = rowText(Rows.words.group(key) ?: Word("setting_group_other"))

@Composable
private fun groupNote(key: String): String? = Rows.words.groupNote(key)?.let { rowText(it) }

/** A row's title; a key no table names shows as it is, so a missing word is seen at once. */
@Composable
private fun settingTitle(key: String): String = Rows.words.title(key)?.let { rowText(it) } ?: key

@Composable
private fun settingNote(key: String): String? = Rows.words.note(key)?.let { rowText(it) }

@Composable
private fun optionName(key: String, option: String): String = LocalContext.current.optionLabel(key, option)

/** The screens' words for a brand row's [option], as a [Context] function so the home screen widget says the same. */
internal fun Context.optionLabel(key: String, option: String): String = Rows.words.option(key, option)?.joinToString(": ") { rowText(it) } ?: option

/** A level's value in words where it has some: balance from the middle, the tone from soft to clear. */
@Composable
private fun levelName(key: String, value: Int, max: Int): String = Rows.words.level(key, value, max)?.let { rowText(it) } ?: value.toString()

/** The button's words: the brand's own (data/<brand>/rows.json), else a plain start or stop. */
@Composable
private fun actionStartText(key: String): String = rowText(Rows.words.actionStart(key) ?: Word("setting_action_start"))

@Composable
private fun actionStopText(key: String): String = rowText(Rows.words.actionStop(key) ?: Word("setting_action_stop"))
