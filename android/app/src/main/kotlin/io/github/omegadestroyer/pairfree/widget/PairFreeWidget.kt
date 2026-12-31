package io.github.omegadestroyer.pairfree.widget

import io.github.omegadestroyer.pairfree.Languages
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.brands.BoseSpec
import io.github.omegadestroyer.pairfree.bluetooth.LinkStatus
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.hub
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.widget.BatteryNote
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.protocol.widget.Sub
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetGrid
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetSlot
import io.github.omegadestroyer.pairfree.status.BatteryTexts
import io.github.omegadestroyer.pairfree.ui.optionLabel
import io.github.omegadestroyer.pairfree.ui.NoiseMode
import io.github.omegadestroyer.pairfree.ui.sceneLabel
import io.github.omegadestroyer.pairfree.ui.transparencyLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The words on a widget button, for the widget and for its setup screen. */
object WidgetLabels {
    /**
     * The name of a switch ([io.github.omegadestroyer.pairfree.protocol.widget.ToggleKeys]): the app's own words where the key has them
     * (`setting_<key>`, or the shared switch's name), else the key made readable without its brand prefix.
     */
    fun toggle(context: Context, key: String): String {
        val command = io.github.omegadestroyer.pairfree.protocol.widget.ToggleKeys.commandOf(key)
        if (command == Command.FIND_LEFT) return context.getString(R.string.setting_sh_find_left)
        if (command == Command.FIND_RIGHT) return context.getString(R.string.setting_sh_find_right)
        val name = if (command != null) command.name.lowercase() else "setting_$key"
        val id = context.resources.getIdentifier(name, "string", context.packageName)
        if (id != 0) return context.getString(id)
        return humanize(if (command != null) command.name.lowercase() else key.substringAfter('_', key))
    }

    fun noise(context: Context, c: NoiseChoice, boseQce: Boolean = false): String {
        val mode = context.getString(NoiseMode.of(c.mode)?.label(boseQce) ?: R.string.unknown)
        val sub = when (val s = c.sub) {
            null -> return mode
            is Sub.Level -> if (s.command.name == "ANC_LEVEL") context.sceneLabel(s.code) else context.transparencyLabel(s.code)
            is Sub.Row -> context.optionLabel(s.key, s.option).takeIf { it != s.option } ?: humanize(s.option)
            is Sub.Step -> context.getString(R.string.scene_level, s.value)
        }
        return "$mode · $sub"
    }

    /** `anti_wind` as "Anti wind": for an option the app has no words for. */
    fun humanize(option: String): String = option.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/**
 * PairFree's home screen widget (docs/DESIGN.md, Widget): up to eight buttons that set a noise control choice, step through
 * some, select an EQ profile or step through some, for whichever of the user's earbuds is connected. A launcher gives
 * a size from 1x1 to 4x2 cells; each size shows its first buttons. Taps go to [WidgetService].
 */
class PairFreeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context, ids)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: android.os.Bundle) =
        refresh(context, intArrayOf(id))

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) WidgetStore.delete(context.hub.prefs, id)
    }

    companion object {
        private var pending: Job? = null
        private var lastRetry = 0L
        private const val RETRY_GAP_MS = 10_000L

        /**
         * Draws every widget again shortly: many changes arrive together, so they draw once. The Hub passes its own [scope]
         * while it is being built, when asking it for the Hub would start it a second time.
         */
        fun requestRefresh(context: Context, scope: CoroutineScope = context.applicationContext.hub.scope) {
            val app = context.applicationContext
            pending?.cancel()
            pending = scope.launch {
                delay(REFRESH_DELAY_MS)
                refreshAll(app)
            }
        }

        /** True when some widget has buttons set for the earbuds at [address]. */
        fun hasButtonsFor(context: Context, address: String): Boolean {
            val ids = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, PairFreeWidget::class.java))
            return ids.any { id -> WidgetStore.load(context.hub.prefs, id)?.devices?.get(address)?.any { it != WidgetSlot.Empty } == true }
        }

        /** True when some widget has a battery button. */
        fun showsBattery(context: Context, prefs: SharedPreferences): Boolean {
            val ids = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, PairFreeWidget::class.java))
            return ids.any { id -> WidgetStore.load(prefs, id)?.devices?.values?.any { WidgetSlot.Battery in it } == true }
        }

        /** The kept levels for a button, one part a line and the case smaller, as its name is the longest; a dash when none was ever reported. */
        internal fun battery(texts: BatteryTexts): CharSequence {
            if (texts.right == null && texts.case == null) return texts.only ?: "-"
            val lines = listOfNotNull(texts.left, texts.right, texts.case).joinToString("\n") { it.replace(' ', '\u00A0') }
            val case = texts.case ?: return lines
            return SpannableString(lines).apply { setSpan(RelativeSizeSpan(CASE_SIZE), length - case.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }

        private const val CASE_SIZE = 0.8f

        /**
         * Draws the widgets again a few times over the next seconds. When earbuds connect, the Bluetooth link comes first and
         * Android's sound connection (what the widget calls connected) some seconds later, with no broadcast PairFree
         * hears; one draw at the link would leave the widget dimmed.
         */
        fun refreshSoon(context: Context) {
            val app = context.applicationContext
            for (wait in REFRESH_STEPS_MS) app.hub.scope.launch {
                delay(wait)
                refreshAll(app)
            }
        }

        private val REFRESH_STEPS_MS = listOf(2_000L, 5_000L, 9_000L, 15_000L, 25_000L)

        fun refreshAll(context: Context) {
            val ids = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, PairFreeWidget::class.java))
            if (ids.isNotEmpty()) refresh(context, ids)
        }

        fun refresh(context: Context, ids: IntArray) {
            @Suppress("NAME_SHADOWING") val context = Languages.wrap(context)
            val manager = AppWidgetManager.getInstance(context)
            val hub = context.hub
            val devices = if (hub.hasPermission()) hub.pairedEarbuds() else emptyList()
            for (id in ids) {
                val sizes = buildSizes(context, id, devices)
                manager.updateAppWidget(id, if (sizes == null) setupViews(context, id) else RemoteViews(sizes))
            }
        }

        private const val REFRESH_DELAY_MS = 300L
        private const val DIMMED = 0.45f

        private fun buildSizes(context: Context, id: Int, devices: List<Paired>): Map<SizeF, RemoteViews>? {
            val hub = context.hub
            val config = WidgetStore.load(hub.prefs, id)
            val shown = config?.let { shownDevice(context, it) }
            if (config == null || shown == null) return null
            val (address, live) = shown
            val device = devices.firstOrNull { it.address == address }
            val slots = WidgetStore.padded(config.devices[address].orEmpty())
            val choices = device?.let { WidgetOptions.of(context, it) }
            val names = choices?.eq?.toMap().orEmpty()
            // What the earbuds last showed, kept while connected: the channel is closed most of the time, and a live state is
            // empty or half known for a moment after it opens.
            val (state, rows) = WidgetNoise.load(hub.prefs, address)?.asState() ?: (EarbudState() to emptyList())
            val selectedEq = hub.equalizer.profileOf(address)
            val toggles = WidgetToggles.load(hub.prefs, address).toMap()
            val boseQce = device?.let(BoseSpec::isQce) == true
            val qceDefaults = boseQce && choices != null && slots == WidgetStore.padded(choices.defaultSlots(boseQce))
            return buildMap {
                for (c in 1..WidgetGrid.PER_ROW) for (r in 1..2) {
                    put(
                        SizeF(WidgetGrid.minWidthDp(c), WidgetGrid.minHeightDp(r)),
                        sizeViews(context, id, address, slots, c, r, live, rows, state, selectedEq, names, toggles, boseQce, qceDefaults),
                    )
                }
            }
        }

        /** Which earbuds' buttons to show: the connected pair, else one the phone has connected for sound, else the last one shown. */
        private fun shownDevice(context: Context, config: WidgetConfig): Pair<String, Boolean>? {
            val hub = context.hub
            val addresses = config.devices.filterValues { slots -> slots.any { it != WidgetSlot.Empty } }.keys
            if (addresses.isEmpty()) return null
            val channel = (hub.connection.status.value as? LinkStatus.Connected)?.device?.address
            if (channel != null && channel in addresses) return channel to true
            addresses.firstOrNull { hub.audio.connected(it) == true }?.let { return it to true }
            // Android's sound profiles may not have answered yet: look again once, not in a loop.
            val now = System.currentTimeMillis()
            if (hub.hasPermission() && now - lastRetry > RETRY_GAP_MS) {
                lastRetry = now
                hub.scope.launch { delay(1_000); requestRefresh(context) }
            }
            return (config.last?.takeIf { it in addresses } ?: addresses.first()) to false
        }

        private fun setupViews(context: Context, id: Int): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget)
            val look = WidgetLook(context)
            look.fill(views, R.id.widget_root) { it.panel }
            look.text(views, R.id.widget_setup) { it.text }
            views.setViewVisibility(R.id.widget_row_1, View.GONE)
            views.setViewVisibility(R.id.widget_row_2, View.GONE)
            views.setViewVisibility(R.id.widget_setup, View.VISIBLE)
            // Set here, not only in the layout: the home screen reads the layout's text in the phone's language, not the app's.
            views.setTextViewText(R.id.widget_setup, context.getString(R.string.widget_set_up))
            val configure = Intent(context, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, id, configure, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return views
        }

        private fun sizeViews(
            context: Context,
            id: Int,
            address: String,
            slots: List<WidgetSlot>,
            cols: Int,
            rows: Int,
            live: Boolean,
            settings: List<Setting>,
            state: io.github.omegadestroyer.pairfree.protocol.EarbudState,
            selectedEq: String?,
            eqNames: Map<String, String>,
            toggles: Map<String, Boolean>,
            boseQce: Boolean,
            qceDefaults: Boolean,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget)
            val look = WidgetLook(context)
            look.fill(views, R.id.widget_root) { it.panel }
            views.setViewVisibility(R.id.widget_setup, View.GONE)
            views.setViewVisibility(R.id.widget_row_1, View.VISIBLE)
            views.setViewVisibility(R.id.widget_row_2, if (rows >= 2) View.VISIBLE else View.GONE)
            val visible = WidgetGrid.visibleSlots(cols, rows)
            val indices = slotIndices(cols, rows, qceDefaults)
            for (i in 0 until WidgetGrid.SLOTS) {
                val cell = CELLS[i]
                if (i !in visible) {
                    views.setViewVisibility(cell[0], View.GONE)
                    continue
                }
                val source = indices[visible.indexOf(i)]
                val slot = slots[source]
                views.setViewVisibility(cell[0], View.VISIBLE)
                var caption = ""
                var label: CharSequence = ""
                var active = false
                when (slot) {
                    WidgetSlot.Empty -> Unit
                    is WidgetSlot.Noise -> {
                        caption = context.getString(R.string.widget_caption_noise)
                        label = WidgetLabels.noise(context, slot.choice, boseQce)
                        active = slot.choice.isActive(state, settings)
                    }
                    is WidgetSlot.NoiseCycle -> {
                        caption = context.getString(if (boseQce) R.string.bose_qce_cycle else R.string.widget_caption_noise)
                        val now = slot.choices.firstOrNull { it.sub != null && it.isActive(state, settings) } ?: slot.choices.firstOrNull { it.isActive(state, settings) }
                        label = if (boseQce && now == null) context.getString(R.string.unknown)
                            else WidgetLabels.noise(context, now ?: slot.choices.first(), boseQce)
                        active = now != null
                    }
                    is WidgetSlot.Eq -> {
                        caption = context.getString(R.string.widget_caption_eq)
                        label = eqNames[slot.profileId] ?: context.getString(R.string.widget_profile_missing)
                        active = selectedEq == slot.profileId
                    }
                    WidgetSlot.UseForSound -> {
                        caption = context.getString(R.string.widget_caption_sound)
                        label = context.getString(R.string.widget_type_use_for_sound)
                    }
                    WidgetSlot.Battery -> {
                        caption = context.getString(if (live) R.string.battery else R.string.disconnected)
                        label = battery(BatteryTexts.of(context, BatteryNote.state(WidgetBattery.load(context.hub.prefs, address))))
                    }
                    is WidgetSlot.Toggle -> {
                        caption = context.getString(R.string.widget_caption_toggle)
                        label = WidgetLabels.toggle(context, slot.key)
                        active = toggles[slot.key] == true
                    }
                    is WidgetSlot.EqCycle -> {
                        caption = context.getString(R.string.widget_caption_eq)
                        val now = slot.profileIds.firstOrNull { it == selectedEq }
                        label = eqNames[now ?: slot.profileIds.first()] ?: context.getString(R.string.widget_profile_missing)
                        active = now != null
                    }
                }
                val text = RemoteViews(context.packageName, R.layout.widget_text)
                text.setTextViewText(R.id.widget_caption, caption)
                text.setTextViewText(R.id.widget_label, label)
                if (slot == WidgetSlot.Battery) text.setInt(R.id.widget_label, "setMaxLines", label.lines().size)
                // The chosen button is filled with the accent; the others are a raised fill inside a hairline edge.
                look.fill(views, cell[0]) { if (active) it.accent else it.outline }
                look.fill(views, cell[1]) { if (active) it.accent else it.raised }
                look.text(text, R.id.widget_label) { if (active) it.onAccent else it.text }
                look.text(text, R.id.widget_caption) { if (active) it.onAccent else it.secondaryText }
                views.removeAllViews(cell[1])
                views.addView(cell[1], text)
                views.setFloat(cell[0], "setAlpha", if (live || slot == WidgetSlot.Empty || slot == WidgetSlot.UseForSound) 1f else DIMMED)
                if (slot != WidgetSlot.Empty) {
                    val description = if (slot == WidgetSlot.Battery) {
                        listOfNotNull(context.getString(R.string.battery), caption.takeUnless { live }, label.lines().joinToString(" ")).joinToString(", ")
                    } else {
                        context.getString(R.string.widget_slot_description, caption, label)
                    }
                    views.setContentDescription(cell[0], description)
                    // Earbuds that are not connected: the button is dimmed, and a tap does nothing but redraw (WidgetService checks).
                    // It keeps its tap: a dimmed widget that cannot be tapped has no way to wake once Android says the earbuds are back.
                    views.setOnClickPendingIntent(cell[0], WidgetService.tapIntent(context, id, source, address))
                }
            }
            return views
        }

        /** The ids of each slot's cell (its edge) and fill in the layout. */
        private val CELLS = listOf(
            intArrayOf(R.id.widget_slot_0, R.id.widget_fill_0),
            intArrayOf(R.id.widget_slot_1, R.id.widget_fill_1),
            intArrayOf(R.id.widget_slot_2, R.id.widget_fill_2),
            intArrayOf(R.id.widget_slot_3, R.id.widget_fill_3),
            intArrayOf(R.id.widget_slot_4, R.id.widget_fill_4),
            intArrayOf(R.id.widget_slot_5, R.id.widget_fill_5),
            intArrayOf(R.id.widget_slot_6, R.id.widget_fill_6),
            intArrayOf(R.id.widget_slot_7, R.id.widget_fill_7),
        )
    }
}
