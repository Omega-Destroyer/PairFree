package io.github.omegadestroyer.pairfree.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.core.net.toUri
import androidx.compose.ui.unit.dp
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import io.github.omegadestroyer.pairfree.protocol.PickedFiles
import java.io.IOException
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.rows.Rows
import io.github.omegadestroyer.pairfree.rows.Word
import io.github.omegadestroyer.pairfree.ui.theme.Look
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the file chooser offers for a [Setting.Pick]'s pattern: pictures (GIF where the pattern names it), else MP3. */
private fun chooserTypes(pattern: String): Array<String> = when {
    !pattern.startsWith("png") -> arrayOf("audio/mpeg", "application/octet-stream")
    "gif" in pattern -> arrayOf("image/png", "image/jpeg", "image/gif")
    else -> arrayOf("image/png", "image/jpeg")
}

/**
 * A brand's own settings for [tab] ([SettingGroup]), one panel per group: switches, choices that
 * open a picker, levels as steps or a slider, and buttons. Each change goes out through [onChange];
 * a slider's once it settles.
 */
@Composable
internal fun SettingGroups(groups: List<SettingGroup>, tab: SettingTab, onChange: (SettingChange) -> Unit) {
    // The open picker holds the row's key, not the row: the choice shown selected is the earbuds' current one, also when it changes while the picker is open (issue #106: the headphones' own button).
    var picking by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf<String?>(null) }
    // Drop unfinished secret input if the connection loses the row while its dialog is open.
    val secret = groups.firstNotNullOfOrNull { group -> group.settings.firstOrNull { it is Setting.Text && it.secret } }
    var typing by remember(secret) { mutableStateOf<Setting.Text?>(null) }
    var confirmingChoice by remember { mutableStateOf<SettingChange.Choice?>(null) }
    var confirmingToggle by remember { mutableStateOf<SettingChange.Toggle?>(null) }
    var blockedToggle by remember { mutableStateOf<Setting.Toggle?>(null) }
    // A Setting.DeviceList open for forgetting a device, and the one entry (its setting's key and the device's id) the user is confirming to forget.
    var deviceListOpen by remember { mutableStateOf<String?>(null) }
    var removingDevice by remember { mutableStateOf<Pair<String, String>?>(null) }
    // A Setting.Presets open for its slots, and the slot the user is editing (new while its id is null) or confirming to delete.
    var presetsOpen by remember { mutableStateOf<String?>(null) }
    var presetDraft by remember { mutableStateOf<PresetDraft?>(null) }
    var deletingPreset by remember { mutableStateOf<Pair<String, String>?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The row that opened the file chooser; the file is read here and handed to the session through [PickedFiles] (no file is larger than a transfer to earbuds could take).
    var choosing by remember { mutableStateOf<String?>(null) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val key = choosing
        choosing = null
        if (uri != null && key != null) {
            scope.launch {
                try {
                    val (name, bytes) = withContext(Dispatchers.IO) {
                        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        name to bytes
                    }
                    if (name != null && bytes != null) onChange(SettingChange.Choice(key, PickedFiles.hold(name, bytes)))
                } catch (_: IOException) {
                    // an unreadable file sends nothing
                }
            }
        }
    }
    val shown = remember(groups, tab) { groups.filter { it.tab == tab } }
    for (group in shown) {
        Panel {
            Label(groupTitle(group.key))
            group.settings.forEachIndexed { i, setting ->
                if (i > 0) Divider()
                when (setting) {
                    is Setting.Toggle -> SwitchRow(
                        settingTitle(setting.key),
                        setting.on,
                        {
                            if (setting.blocked) {
                                blockedToggle = setting
                            } else {
                                val change = SettingChange.Toggle(setting.key, it)
                                if (Rows.words.confirmsChoice(setting.key)) confirmingToggle = change else onChange(change)
                            }
                        },
                        note = settingNote(setting.key),
                        enabled = setting.enabled,
                    )
                    is Setting.Choice -> ValueRow(
                        settingTitle(setting.key),
                        setting.value?.let { optionName(setting.key, it) } ?: stringResource(R.string.unknown),
                        { picking = setting.key },
                        note = settingNote(setting.key),
                    )
                    is Setting.Text -> if (setting.secret) {
                        AppButton(settingTitle(setting.key), { typing = setting }, Modifier.fillMaxWidth(), primary = true)
                    } else ValueRow(
                        settingTitle(setting.key),
                        setting.value.ifEmpty { stringResource(R.string.unknown) },
                        { typing = setting },
                        note = settingNote(setting.key),
                    )
                    is Setting.Pick -> AppButton(
                        settingTitle(setting.key),
                        {
                            choosing = setting.key
                            chooser.launch(chooserTypes(setting.extension))
                        },
                        Modifier.fillMaxWidth(),
                        enabled = setting.enabled,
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
                    is Setting.DeviceList -> ValueRow(
                        settingTitle(setting.key),
                        pluralStringResource(R.plurals.setting_device_count, setting.entries.size, setting.entries.size),
                        { deviceListOpen = setting.key },
                        note = settingNote(setting.key),
                    )
                    is Setting.Presets -> ValueRow(
                        settingTitle(setting.key),
                        setting.slots.firstOrNull { it.id == setting.activeId }?.name ?: stringResource(R.string.unknown),
                        { presetsOpen = setting.key },
                        note = settingNote(setting.key),
                    )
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
            initial = if (!text.secret && Rows.words.textDialog(text.key)?.initialValue == true) text.value else "",
            secret = text.secret,
            hint = Rows.words.textDialog(text.key)?.hint?.let { rowText(Word(it)) } ?: settingTitle(text.key),
            confirm = Rows.words.textDialog(text.key)?.confirm?.let { rowText(Word(it)) } ?: stringResource(R.string.setting_sh_auracast_code_send),
            maxLength = text.maxLength,
            onDone = {
                val change = SettingChange.Choice(text.key, it)
                if (Rows.words.confirmsChoice(text.key)) confirmingChoice = change else onChange(change)
            },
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
    confirmingToggle?.let { change ->
        ConfirmDialog(
            title = settingTitle(change.key),
            body = Rows.words.choiceConfirmBody(change.key, if (change.on) "on" else "off")?.let { rowText(it) }
                ?: stringResource(R.string.setting_restart_body),
            confirm = Rows.words.choiceConfirmLabel(change.key)?.let { rowText(it) }
                ?: stringResource(R.string.setting_sh_peer_delete_confirm),
            onConfirm = { onChange(change) },
            onDismiss = { confirmingToggle = null },
            destructive = true,
        )
    }
    blockedToggle?.let { setting ->
        NoticeDialog(
            title = settingTitle(setting.key),
            body = Rows.words.blockedNote(setting.key)?.let { rowText(it) } ?: stringResource(R.string.needs_ldac_off),
            onDismiss = { blockedToggle = null },
        )
    }
    picking?.let { key -> groups.firstOrNull { g -> g.tab == tab && g.settings.any { it.key == key } }?.settings?.firstOrNull { it.key == key } as? Setting.Choice }?.let { choice ->
        PickerDialog(
            title = settingTitle(choice.key),
            options = choice.options,
            selected = choice.value,
            label = { optionName(choice.key, it) },
            onPick = { if (Rows.words.confirmsChoice(choice.key)) confirmingChoice = SettingChange.Choice(choice.key, it) else onChange(SettingChange.Choice(choice.key, it)) },
            onDismiss = { picking = null },
        )
    }
    deviceListOpen?.let { key ->
        val setting = groups.flatMap { it.settings }.filterIsInstance<Setting.DeviceList>().firstOrNull { it.key == key }
        if (setting == null) {
            deviceListOpen = null
        } else {
            AppDialog(settingTitle(key), { deviceListOpen = null }) {
                if (setting.entries.isEmpty()) Text(stringResource(R.string.setting_device_list_empty), color = Look.colors.secondaryText)
                setting.entries.forEach { entry ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(if (entry.id == setting.thisDeviceId) stringResource(R.string.setting_device_this_phone) else entry.name)
                            Text(
                                stringResource(if (entry.connected) R.string.setting_device_connected else R.string.setting_device_not_connected),
                                style = Look.type.small,
                                color = Look.colors.secondaryText,
                            )
                        }
                        if (entry.id != setting.thisDeviceId) {
                            AppButton(stringResource(R.string.setting_device_forget), { removingDevice = key to entry.id }, destructive = true)
                        }
                    }
                }
                AppButton(stringResource(R.string.close), { deviceListOpen = null }, Modifier.fillMaxWidth())
            }
        }
    }
    removingDevice?.let { (key, id) ->
        val entry = groups.flatMap { it.settings }.filterIsInstance<Setting.DeviceList>().firstOrNull { it.key == key }?.entries?.firstOrNull { it.id == id }
        if (entry == null) {
            removingDevice = null
        } else {
            ConfirmDialog(
                title = stringResource(R.string.setting_device_forget),
                body = stringResource(R.string.setting_device_forget_body, entry.name),
                confirm = stringResource(R.string.setting_device_forget),
                onConfirm = { onChange(SettingChange.Remove(key, id)); removingDevice = null },
                onDismiss = { removingDevice = null },
                destructive = true,
            )
        }
    }
    presetsOpen?.let { key ->
        val setting = groups.flatMap { it.settings }.filterIsInstance<Setting.Presets>().firstOrNull { it.key == key }
        if (setting == null) {
            presetsOpen = null
        } else {
            AppDialog(settingTitle(key), { presetsOpen = null }) {
                setting.slots.forEach { slot ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f).clickable(role = Role.Button) { presetDraft = PresetDraft(key, slot.id, slot.name, slot.values) }) {
                            Text(slot.name)
                            if (slot.id == setting.activeId) Text(stringResource(R.string.setting_preset_active), style = Look.type.small, color = Look.colors.accent)
                        }
                        if (slot.id != setting.activeId) {
                            AppButton(stringResource(R.string.setting_preset_apply), { onChange(SettingChange.Preset(key, slot.id, SettingChange.PresetAction.SELECT)) })
                        }
                        AppButton(stringResource(R.string.delete), { deletingPreset = key to slot.id }, destructive = true)
                    }
                }
                if (setting.slots.size < setting.maxSlots) {
                    AppButton(
                        stringResource(R.string.setting_preset_new),
                        { presetDraft = PresetDraft(key, null, "", List(setting.bandCount) { (setting.min + setting.max) / 2 }) },
                        Modifier.fillMaxWidth(),
                        primary = true,
                    )
                } else {
                    Text(stringResource(R.string.setting_preset_full, setting.maxSlots), style = Look.type.small, color = Look.colors.secondaryText)
                }
                AppButton(stringResource(R.string.close), { presetsOpen = null }, Modifier.fillMaxWidth())
            }
        }
    }
    deletingPreset?.let { (key, id) ->
        val slot = groups.flatMap { it.settings }.filterIsInstance<Setting.Presets>().firstOrNull { it.key == key }?.slots?.firstOrNull { it.id == id }
        if (slot == null) {
            deletingPreset = null
        } else {
            ConfirmDialog(
                title = stringResource(R.string.delete),
                body = stringResource(R.string.setting_preset_delete_body, slot.name),
                confirm = stringResource(R.string.delete),
                onConfirm = { onChange(SettingChange.Preset(key, id, SettingChange.PresetAction.DELETE)); deletingPreset = null },
                onDismiss = { deletingPreset = null },
                destructive = true,
            )
        }
    }
    presetDraft?.let { draft ->
        val setting = groups.flatMap { it.settings }.filterIsInstance<Setting.Presets>().firstOrNull { it.key == draft.key }
        if (setting == null) {
            presetDraft = null
        } else {
            PresetEditor(
                draft = draft,
                range = setting.min..setting.max,
                onChange = { presetDraft = it },
                onSave = {
                    onChange(SettingChange.Preset(draft.key, draft.id ?: "", if (draft.id == null) SettingChange.PresetAction.CREATE else SettingChange.PresetAction.SAVE, draft.name, draft.values))
                    presetDraft = null
                },
                onDismiss = { presetDraft = null },
            )
        }
    }
}

/** What the user is editing for a [Setting.Presets] slot: its setting's [key], its [id] (null for a new slot), [name] and band [values]. */
private data class PresetDraft(val key: String, val id: String?, val name: String, val values: List<Int>)

/** The dialog that edits one [Setting.Presets] slot's name and band sliders, then sends it as a [SettingChange.Preset] through [onSave]. */
@Composable
private fun PresetEditor(draft: PresetDraft, range: IntRange, onChange: (PresetDraft) -> Unit, onSave: () -> Unit, onDismiss: () -> Unit) {
    val c = Look.colors
    val shape = Look.shape.control
    AppDialog(stringResource(if (draft.id == null) R.string.setting_preset_new else R.string.setting_preset_edit), onDismiss) {
        BasicTextField(
            value = draft.name,
            onValueChange = { onChange(draft.copy(name = it.take(PRESET_NAME_MAX))) },
            modifier = Modifier
                .fillMaxWidth()
                .border(Look.shape.hairline, c.accent, shape)
                .padding(12.dp),
            textStyle = Look.type.body.copy(color = c.text),
            cursorBrush = SolidColor(c.accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            decorationBox = { field ->
                Box {
                    if (draft.name.isEmpty()) Text(stringResource(R.string.setting_preset_name_hint), color = c.label)
                    field()
                }
            },
        )
        draft.values.forEachIndexed { i, value ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.setting_preset_band, i + 1), Modifier.weight(1f))
                    Text(value.toString(), style = Look.type.number, color = c.accent)
                }
                AppSlider(value, range, { newValue -> onChange(draft.copy(values = draft.values.toMutableList().apply { this[i] = newValue })) }, Modifier.fillMaxWidth())
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppButton(stringResource(R.string.cancel), onDismiss, Modifier.weight(1f))
            AppButton(stringResource(R.string.save), onSave, Modifier.weight(1f), primary = true, enabled = draft.name.isNotBlank())
        }
    }
}

private const val PRESET_NAME_MAX = 30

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
        onDispose {} // stopping happens above on every change, and the effect above this one calls player.end() on leave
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
    val steps = remember(setting.min, setting.max) { (setting.min..setting.max).toList() }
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
