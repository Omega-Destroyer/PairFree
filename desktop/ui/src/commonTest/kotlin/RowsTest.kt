package io.github.omegadestroyer.pairfree.ui

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.shell.DesktopLook
import io.github.omegadestroyer.pairfree.shell.DesktopStrings
import io.github.omegadestroyer.pairfree.shell.PathCommand
import io.github.omegadestroyer.pairfree.shell.SettingWords
import io.github.omegadestroyer.pairfree.shell.SystemTones
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A canvas that only records the text it was asked to draw, with fixed-width letters. */
private class RecordingCanvas : Canvas {
    val texts = mutableListOf<String>()

    override fun fillRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, color: Int) = Unit
    override fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, color: Int, width: Float) = Unit
    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) = Unit
    override fun fillCircle(cx: Float, cy: Float, r: Float, color: Int) = Unit
    override fun text(text: String, x: Float, y: Float, font: Font, color: Int) { texts += text }
    override fun textWidth(text: String, font: Font) = text.length * font.size * 0.5f
    override fun lineHeight(font: Font) = font.size * 1.4f
    override fun path(commands: List<PathCommand>, x: Float, y: Float, scale: Float, mirror: Boolean, boxWidth: Float, fill: Int?, stroke: Int?, strokeWidth: Float) = Unit
    override fun pushClip(x: Float, y: Float, w: Float, h: Float) = Unit
    override fun popClip() = Unit
}

class RowsTest {
    private val strings = DesktopStrings("en")
    private val theme = Theme(DesktopLook.byId("studio"), true, SystemTones(0xFF0078D4.toInt()))
    private val changes = mutableListOf<SettingChange>()
    private val notices = mutableListOf<Pair<String, String>>()
    private val confirmations = mutableListOf<Pair<String, () -> Unit>>()
    private var masked = false
    private val call = RowCallbacks(
        change = { changes += it },
        confirm = { _, body, _, run -> confirmations += body to run },
        notice = { title, body -> notices += title to body },
        askText = { _, _, _, _, secret, done -> masked = secret; done("code") },
        openUrl = {},
        pickFile = { null },
        changed = {},
    )

    private fun layout(groups: List<SettingGroup>, state: RowState = RowState(), tab: SettingTab = SettingTab.DEVICE): Pair<List<Widget>, RecordingCanvas> {
        val panels = SettingRows(groups, tab, SettingWords(strings), strings, theme, state, call).panels()
        val canvas = RecordingCanvas()
        val ctx = Ctx(canvas, theme)
        var y = 0f
        for (p in panels) {
            p.place(ctx, 0f, y, 600f)
            p.draw(ctx)
            y += p.h + 16f
        }
        return panels to canvas
    }

    @Test
    fun everyKindOfRowLaysOutAndDrawsItsWords() {
        val groups = listOf(
            SettingGroup(
                "noise", SettingTab.DEVICE,
                listOf(
                    Setting.Toggle("find_hub", true),
                    Setting.Choice("sound_mode", "sleep_mode", listOf("sleep_mode", "normal_mode")),
                    Setting.Level("balance", 3, 0, 6),
                    Setting.Level("sensitivity", 2, 1, 3),
                    Setting.Action("restart"),
                    Setting.Information("some_reading", "42"),
                    Setting.Text("sh_auracast_code", "abc", 16),
                ),
            ),
        )
        val (panels, canvas) = layout(groups)
        assertEquals(1, panels.size)
        assertTrue(panels[0].h > 150f, "a panel with seven rows is tall: ${panels[0].h}")
        assertTrue(canvas.texts.any { it.equals("42") }, "the reading shows: ${canvas.texts}")
        assertTrue(canvas.texts.any { it.contains("abc") })
    }

    @Test
    fun deviceKeyIsNeverDrawnAndOpensAMaskedDialog() {
        val field = Setting.Text("denon_key", "private value", 64, secret = true)
        val setup = SettingGroup("denon_pro_eq", SettingTab.SOUND, listOf(field), eqSetup = true)
        val (panels, canvas) = layout(listOf(setup), tab = SettingTab.SOUND)
        assertTrue(canvas.texts.none { "private value" in it })
        val all = mutableListOf<Clickable>()
        panels.forEach { it.collect(all) }
        all.single { it.key == "row_denon_key" }.onClick()
        assertTrue(masked)
        assertEquals(SettingChange.Choice("denon_key", "code"), changes.single())
    }

    @Test
    fun denonGainAndPairingWaitForConfirmation() {
        val gain = Setting.Choice("denon_output", "normal", listOf("limited", "normal", "high"))
        val sound = SettingGroup("denon_sound", SettingTab.SOUND, listOf(gain))
        val device = SettingGroup("denon_bluetooth", SettingTab.DEVICE, listOf(Setting.Action("denon_pair")))
        val groups = listOf(sound, device)
        val state = RowState().apply { expanded = gain.key }
        val clicks = mutableListOf<Clickable>()
        layout(groups, state, SettingTab.SOUND).first.forEach { it.collect(clicks) }
        clicks.filter { it.key.startsWith("opt_denon_output_") }.last().onClick()
        assertTrue(changes.isEmpty())
        val (warning, apply) = confirmations.single()
        assertTrue("hearing damage" in warning)
        apply()
        assertEquals(SettingChange.Choice(gain.key, "high"), changes.single())

        val (devicePanels, canvas) = layout(groups)
        assertTrue("Enter discoverable mode" in canvas.texts)
        devicePanels.forEach { it.collect(clicks) }
        clicks.single { it.key == "act_denon_pair" }.onClick()
        assertEquals(1, changes.size)
        assertEquals(2, confirmations.size)
        val (notice, start) = confirmations.last()
        assertTrue("two minutes" in notice)
        start()
        assertEquals(SettingChange.Press("denon_pair"), changes.last())
    }

    @Test
    fun aTabWithNoGroupsHasNoPanels() {
        assertTrue(SettingRows(emptyList(), SettingTab.DEVICE, SettingWords(strings), strings, theme, RowState(), call).panels().isEmpty())
    }

    @Test
    fun aBlockedToggleShowsItsNoticeInsteadOfChanging() {
        val groups = listOf(SettingGroup("ef_quality", SettingTab.DEVICE, listOf(Setting.Toggle("ef_ldac", false, blocked = true))))
        val (panels, _) = layout(groups)
        val all = mutableListOf<Clickable>()
        panels.forEach { it.collect(all) }
        all.first { it.key == "row_ef_ldac" }.onClick()
        assertEquals(emptyList<SettingChange>(), changes)
        assertEquals(listOf("LDAC" to "Turn Two devices off before turning on LDAC."), notices)
    }

    @Test
    fun anOpenChoiceShowsItsOptionsAndPickingOneSendsIt() {
        val state = RowState()
        val groups = listOf(
            SettingGroup(
                "noise",
                SettingTab.DEVICE,
                listOf(Setting.Choice("sound_mode", "sleep_mode", listOf("sleep_mode", "normal_mode", "noise_mode", "transparency", "cinema_mode"))),
            ),
        )
        state.expanded = "sound_mode"
        val (panels, _) = layout(groups, state)
        val all = mutableListOf<Clickable>()
        panels.forEach { it.collect(all) }
        val options = all.filter { it.key.startsWith("opt_sound_mode_") }
        assertEquals(5, options.size)
        options.last().onClick()
        assertEquals(listOf<SettingChange>(SettingChange.Choice("sound_mode", "cinema_mode")), changes)
    }

    @Test
    fun aLevelWithManyStepsKeepsTheDraggedValueUntilItIsLetGo() {
        val state = RowState()
        val groups = listOf(SettingGroup("sound", SettingTab.DEVICE, listOf(Setting.Level("balance", 3, 0, 6))))
        val (panels, _) = layout(groups, state)
        val all = mutableListOf<Clickable>()
        panels.forEach { it.collect(all) }
        val slider = all.first { it.key == "ls_balance" }
        slider.press(slider.x + slider.w, slider.y)
        assertEquals(6, state.pending["balance"])
        state.senders.getValue("balance")(6)
        assertEquals(listOf<SettingChange>(SettingChange.Level("balance", 6)), changes)
    }
}
