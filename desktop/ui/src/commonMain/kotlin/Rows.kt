package io.github.omegadestroyer.pairfree.ui

import io.github.omegadestroyer.pairfree.protocol.PickedFiles
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.rows.Rows
import io.github.omegadestroyer.pairfree.shell.DesktopStrings
import io.github.omegadestroyer.pairfree.shell.SettingWords

/** What the rows keep between frames: the row opened for choosing, the level being dragged, and a Setting.Presets slot being edited. */
internal class RowState {
    var expanded: String? = null
    val pending = HashMap<String, Int>()

    /** How to send a level that is being dragged, by the row's key. */
    val senders = HashMap<String, (Int) -> Unit>()

    /** The Setting.Presets slot the user is creating or editing now, at most one across every brand's rows. */
    var presetEdit: PresetEdit? = null
}

/** [key] names the [Setting.Presets] row; [id] is null while creating a new slot. [values] change as the user drags its sliders. */
internal class PresetEdit(val key: String, val id: String?, val values: MutableList<Int>)

private const val PRESET_NAME_MAX = 30

/** A row showing a value that opens, when pressed, the choices under it: a gesture's action, a prompt language, a timer. */
internal fun choiceRow(
    state: RowState,
    key: String,
    title: Widget,
    value: String,
    names: List<String>,
    selected: Int?,
    theme: Theme,
    changed: () -> Unit,
    onPick: (Int) -> Unit,
): Widget {
    val open = state.expanded == key
    val head = Tappable(Split(title, Label(value, theme.body, theme.accent, Align.END), 160f), "row_$key") {
        state.expanded = if (open) null else key
        changed()
    }
    if (!open) return head
    val chooser = segmented("opt_${key}_", names, selected, primary = false, perRow = 3) {
        state.expanded = null
        onPick(it)
        changed()
    }
    return Column(listOf(head, chooser), 6f)
}

/** A whole row with a switch at its end. */
internal fun switchRow(key: String, title: Widget, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit): Widget =
    Tappable(Split(title, SwitchMark(on, enabled), 44f), "row_$key", enabled) { onChange(!on) }

/** What the rows ask the app for. */
internal class RowCallbacks(
    val change: (SettingChange) -> Unit,
    val confirm: (title: String, body: String, confirm: String, onConfirm: () -> Unit) -> Unit,
    val notice: (title: String, body: String) -> Unit,
    val askText: (title: String, hint: String, maxLength: Int, confirm: String, secret: Boolean, onDone: (String) -> Unit) -> Unit,
    val openUrl: (String) -> Unit,
    val pickFile: (pattern: String) -> Pair<String, ByteArray>?,
    val changed: () -> Unit,
)

/**
 * A brand's own settings for one tab ([SettingGroup]s): one panel per group, with switches, choices, levels, buttons, text and readings.
 * The words come from [SettingWords], the Android screens' own mapping.
 */
internal class SettingRows(
    private val groups: List<SettingGroup>,
    private val tab: SettingTab,
    private val words: SettingWords,
    private val s: DesktopStrings,
    private val theme: Theme,
    private val state: RowState,
    private val call: RowCallbacks,
) {
    fun panels(): List<Widget> {
        // Where the phone makes the find sound (Soundcore's Space A40 and others), only Android plays it for now.
        val mine = groups.filter { it.tab == tab && it.settings.none { s -> Rows.words.behaviour(s.key) == "find_tone" } }
        val out = mutableListOf<Widget>()
        var i = 0
        while (i < mine.size) {
            val group = mine[i]
            val next = mine.getOrNull(i + 1)
            // A group for the left earbud followed by the right one's sits beside it on a wide window.
            if (next != null && group.key.endsWith("_left") && next.key == group.key.removeSuffix("_left") + "_right") {
                out += Beside(panel(group), panel(next))
                i += 2
            } else {
                out += panel(group)
                i++
            }
        }
        return out
    }

    private fun panel(group: SettingGroup): Widget {
        val rows = mutableListOf<Widget>(Label(words.groupTitle(group.key), theme.labelFont, theme.label, caps = true))
        group.settings.forEachIndexed { i, setting ->
            if (i > 0) rows += Divider()
            rows += row(setting)
        }
        words.groupNote(group.key)?.let { rows += Label(it, theme.small, theme.secondaryText) }
        return Panel(Column(rows, 8f))
    }

    private fun titleWithNote(key: String, color: Int? = null): Widget {
        val note = words.settingNote(key)
        val title = Label(words.settingTitle(key), theme.body, color)
        return if (note == null) title else Column(listOf(title, Label(note, theme.small, theme.secondaryText)), 2f)
    }

    private fun row(setting: Setting): Widget = when (setting) {
        is Setting.Toggle -> Tappable(
            Split(titleWithNote(setting.key, if (setting.enabled) null else theme.secondaryText), SwitchMark(setting.on, setting.enabled), 44f),
            "row_${setting.key}", setting.enabled,
        ) {
            if (setting.blocked) {
                val body = Rows.words.blockedNote(setting.key)?.let { words.rowText(it) } ?: s.text("needs_ldac_off")
                call.notice(words.settingTitle(setting.key), body)
            } else {
                val change = SettingChange.Toggle(setting.key, !setting.on)
                if (!Rows.words.confirmsChoice(setting.key)) call.change(change)
                else {
                    val body = Rows.words.choiceConfirmBody(setting.key, if (change.on) "on" else "off")?.let { words.rowText(it) } ?: s.text("setting_restart_body")
                    call.confirm(words.settingTitle(setting.key), body,
                        Rows.words.choiceConfirmLabel(setting.key)?.let { words.rowText(it) } ?: s.text("setting_sh_peer_delete_confirm")) { call.change(change) }
                }
            }
        }
        is Setting.Choice -> choice(setting)
        is Setting.Text -> Tappable(
            if (setting.secret) titleWithNote(setting.key, theme.accent)
            else Split(titleWithNote(setting.key), Label(setting.value.ifEmpty { s.text("unknown") }, theme.body, theme.accent, Align.END), 140f),
            "row_${setting.key}",
        ) {
            val dialog = Rows.words.textDialog(setting.key)
            val title = words.settingTitle(setting.key)
            val hint = dialog?.hint?.let { s.text(it) } ?: title
            val confirm = s.text(dialog?.confirm ?: "setting_sh_auracast_code_send")
            call.askText(title, hint, setting.maxLength, confirm, setting.secret) { call.change(SettingChange.Choice(setting.key, it)) }
        }
        is Setting.Pick -> Tappable(titleWithNote(setting.key, if (setting.enabled) theme.accent else theme.secondaryText), "row_${setting.key}", setting.enabled) {
            call.pickFile("*." + setting.extension)?.let { (name, bytes) -> call.change(SettingChange.Choice(setting.key, PickedFiles.hold(name, bytes))) }
        }
        is Setting.Level -> level(setting)
        is Setting.Action -> action(setting)
        is Setting.Information -> Split(
            Label(words.settingTitle(setting.key), theme.body),
            Label(information(setting), theme.body, theme.secondaryText, Align.END),
            160f,
        )
        is Setting.DeviceList -> deviceList(setting)
        is Setting.Presets -> presets(setting)
    }

    /** Other devices sharing [setting]'s multipoint channel: a count that opens to each device's name and connected state, with a way to forget it (vivo's dual connection). */
    private fun deviceList(setting: Setting.DeviceList): Widget {
        val key = setting.key
        val open = state.expanded == key
        val head = Tappable(Split(titleWithNote(key), Label(s.plural("setting_device_count", setting.entries.size), theme.body, theme.accent, Align.END), 160f), "row_$key") {
            state.expanded = if (open) null else key
            call.changed()
        }
        if (!open) return head
        val rows = mutableListOf<Widget>(head)
        if (setting.entries.isEmpty()) rows += Label(s.text("setting_device_list_empty"), theme.small, theme.secondaryText)
        for (entry in setting.entries) {
            val name = if (entry.id == setting.thisDeviceId) s.text("setting_device_this_phone") else entry.name
            val status = s.text(if (entry.connected) "setting_device_connected" else "setting_device_not_connected")
            val info = Column(listOf(Label(name, theme.body), Label(status, theme.small, theme.secondaryText)), 2f)
            rows += if (entry.id == setting.thisDeviceId) info else Split(
                info,
                Button(s.text("setting_device_forget"), "forget_${key}_${entry.id}") {
                    call.confirm(s.text("setting_device_forget"), s.text("setting_device_forget_body", name), s.text("setting_device_forget")) {
                        call.change(SettingChange.Remove(key, entry.id))
                    }
                },
                90f,
            )
        }
        return Column(rows, 8f)
    }

    /** Up to [Setting.Presets.maxSlots] named band profiles kept on the earbuds (vivo's ten-band DeepX sound effect): a count that opens to each slot, with apply,
     * delete and a sliders editor to create or rename one. */
    private fun presets(setting: Setting.Presets): Widget {
        val key = setting.key
        state.presetEdit?.takeIf { it.key == key }?.let { return presetEditor(setting, it) }
        val open = state.expanded == key
        val activeName = setting.slots.firstOrNull { it.id == setting.activeId }?.name ?: s.text("unknown")
        val head = Tappable(Split(titleWithNote(key), Label(activeName, theme.body, theme.accent, Align.END), 160f), "row_$key") {
            state.expanded = if (open) null else key
            call.changed()
        }
        if (!open) return head
        val rows = mutableListOf<Widget>(head)
        for (slot in setting.slots) {
            val applyOrActive: Widget = if (slot.id == setting.activeId) Label(s.text("setting_preset_active"), theme.small, theme.accent) else Button(
                s.text("setting_preset_apply"),
                "apply_${key}_${slot.id}",
            ) { call.change(SettingChange.Preset(key, slot.id, SettingChange.PresetAction.SELECT)) }
            rows += Row(
                listOf(
                    Tappable(Label(slot.name, theme.body), "editslot_${key}_${slot.id}") {
                        state.presetEdit = PresetEdit(key, slot.id, slot.values.toMutableList())
                        call.changed()
                    },
                    applyOrActive,
                    Button(s.text("delete"), "del_${key}_${slot.id}") {
                        call.confirm(s.text("delete"), s.text("setting_preset_delete_body", slot.name), s.text("delete")) {
                            call.change(SettingChange.Preset(key, slot.id, SettingChange.PresetAction.DELETE))
                        }
                    },
                ),
                8f,
                listOf(0.5f, 0.25f, 0.25f),
            )
        }
        rows += if (setting.slots.size < setting.maxSlots) {
            Button(s.text("setting_preset_new"), "newpreset_$key", primary = true) {
                state.presetEdit = PresetEdit(key, null, MutableList(setting.bandCount) { (setting.min + setting.max) / 2 })
                call.changed()
            }
        } else {
            Label(s.text("setting_preset_full", setting.maxSlots), theme.small, theme.secondaryText)
        }
        return Column(rows, 8f)
    }

    private fun presetEditor(setting: Setting.Presets, editing: PresetEdit): Widget {
        val rows = mutableListOf<Widget>(
            Label(s.text(if (editing.id == null) "setting_preset_new" else "setting_preset_edit"), theme.labelFont, theme.label, caps = true),
        )
        editing.values.forEachIndexed { i, value ->
            rows += Column(
                listOf(
                    Split(Label(s.text("setting_preset_band", i + 1), theme.body), Label(value.toString(), theme.bigNumber.copy(size = 14f), theme.accent, Align.END), 60f),
                    Slider(value, setting.min, setting.max, "band_${editing.key}_${editing.id}_$i") { v -> editing.values[i] = v; call.changed() },
                ),
                4f,
            )
        }
        rows += Row(
            listOf(
                Button(s.text("cancel"), "presetcancel_${editing.key}") { state.presetEdit = null; call.changed() },
                Button(s.text("save"), "presetsave_${editing.key}", primary = true) {
                    call.askText(
                        s.text(if (editing.id == null) "setting_preset_new" else "setting_preset_edit"),
                        s.text("setting_preset_name_hint"),
                        PRESET_NAME_MAX,
                        s.text("save"),
                        false,
                    ) { name ->
                        if (name.isNotBlank()) {
                            val action = if (editing.id == null) SettingChange.PresetAction.CREATE else SettingChange.PresetAction.SAVE
                            call.change(SettingChange.Preset(editing.key, editing.id ?: "", action, name, editing.values))
                        }
                        state.presetEdit = null
                    }
                },
            ),
            10f,
        )
        return Panel(Column(rows, 8f))
    }

    private fun information(setting: Setting.Information): String = when {
        Rows.words.informationInWords(setting.key) -> words.optionLabel(setting.key, setting.value)
        Rows.words.behaviour(setting.key) == "information_pair" -> words.optionLabel(setting.key, setting.value.substringBefore(':')) + ": " + setting.value.substringAfter(':')
        else -> setting.value
    }

    private fun choice(setting: Setting.Choice): Widget {
        val current = setting.value?.let { words.optionLabel(setting.key, it) } ?: s.text("unknown")
        val names = setting.options.map { words.optionLabel(setting.key, it) }
        // A few short choices are all shown at once as one segmented control; a long list opens under its row.
        if (setting.options.size in 2..4 && names.all { it.length <= 18 } && !Rows.words.confirmsChoice(setting.key)) {
            return Column(
                listOf(
                    titleWithNote(setting.key),
                    segmented("seg_${setting.key}_", names, setting.options.indexOf(setting.value).takeIf { it >= 0 }, primary = false) { i ->
                        call.change(SettingChange.Choice(setting.key, setting.options[i]))
                    },
                ),
                6f,
            )
        }
        return choiceRow(state, setting.key, titleWithNote(setting.key), current, names, setting.options.indexOf(setting.value).takeIf { it >= 0 }, theme, call.changed) { i ->
            val option = setting.options[i]
            val send = { call.change(SettingChange.Choice(setting.key, option)) }
            if (Rows.words.confirmsChoice(setting.key)) call.confirm(words.settingTitle(setting.key), Rows.words.choiceConfirmBody(setting.key, option)?.let { words.rowText(it) } ?: option,
                Rows.words.choiceConfirmLabel(setting.key)?.let { words.rowText(it) } ?: s.text("setting_sh_peer_delete_confirm")) { send() } else send()
        }
    }

    private fun level(setting: Setting.Level): Widget {
        val steps = (setting.min..setting.max).toList()
        val key = setting.key
        val title = titleWithNote(key, if (setting.enabled) null else theme.secondaryText)
        if (steps.size <= 5) {
            val chooser = segmented("lvl_${key}_", steps.map { words.levelName(key, it, setting.max) }, steps.indexOf(setting.value).takeIf { it >= 0 }, primary = false) {
                if (setting.enabled) call.change(SettingChange.Level(key, steps[it]))
            }
            return Column(listOf(title, chooser), 6f)
        }
        val current = state.pending[key] ?: setting.value
        state.senders[key] = { v -> call.change(SettingChange.Level(key, v)) }
        val send = { v: Int -> if (setting.enabled) { state.pending[key] = v; call.changed() } }
        return Column(
            listOf(
                Split(title, Label(words.levelName(key, current, setting.max), theme.bigNumber.copy(size = 14f), theme.accent, Align.END), 80f),
                Row(
                    listOf(
                        StepButton("−", "lm_$key", setting.enabled && current > setting.min) { call.change(SettingChange.Level(key, current - 1)) },
                        Slider(current, setting.min, setting.max, "ls_$key") { send(it) },
                        StepButton("+", "lp_$key", setting.enabled && current < setting.max) { call.change(SettingChange.Level(key, current + 1)) },
                    ),
                    10f,
                    listOf(0.1f, 1f, 0.1f),
                ),
            ),
            6f,
        )
    }

    private fun action(setting: Setting.Action): Widget {
        val key = setting.key
        val text = if (setting.active) words.actionStopText(key) else words.actionStartText(key)
        return Button(text, "act_$key", primary = setting.active) {
            val link = Rows.words.link(key)
            when {
                link != null -> call.openUrl(link)
                Rows.words.confirmsAction(key, setting.active) -> {
                    val body = Rows.words.actionConfirmBody(key)?.let { words.rowText(it) } ?: s.text("setting_restart_body")
                    call.confirm(words.actionStartText(key), body, words.actionStartText(key)) { call.change(SettingChange.Press(key)) }
                }
                else -> call.change(SettingChange.Press(key))
            }
        }
    }
}
