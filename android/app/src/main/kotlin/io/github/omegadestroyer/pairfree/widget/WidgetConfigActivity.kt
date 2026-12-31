package io.github.omegadestroyer.pairfree.widget

import io.github.omegadestroyer.pairfree.Languages
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.omegadestroyer.pairfree.MainActivity
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.brands.BoseSpec
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.hub
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetGrid
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetSlot
import io.github.omegadestroyer.pairfree.ui.Chip
import io.github.omegadestroyer.pairfree.ui.Label
import io.github.omegadestroyer.pairfree.ui.Panel
import io.github.omegadestroyer.pairfree.ui.AppButton
import io.github.omegadestroyer.pairfree.ui.AppDialog
import io.github.omegadestroyer.pairfree.ui.Text
import io.github.omegadestroyer.pairfree.ui.theme.Look
import io.github.omegadestroyer.pairfree.ui.theme.LookSystemBars
import io.github.omegadestroyer.pairfree.ui.theme.LookTheme

/**
 * Sets up a widget (docs/DESIGN.md, Widget): the paired earbuds PairFree can control, and for each the eight buttons. Nothing
 * connects; the choices come from [WidgetOptions]. The widget shows the buttons of whichever of these earbuds is connected.
 */
class WidgetConfigActivity : ComponentActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Cancelled until saved: Android then drops a widget that was never set up.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        enableEdgeToEdge()
        setContent {
            LookTheme {
                LookSystemBars()
                Column(Modifier.fillMaxSize().background(Look.colors.background).systemBarsPadding()) {
                    Setup(applicationContext, ::save, ::finish)
                }
            }
        }
    }

    private fun save(config: WidgetConfig) {
        WidgetStore.save(hub.prefs, widgetId, config)
        PairFreeWidget.refresh(this, intArrayOf(widgetId))
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }

    @Composable
    private fun Setup(context: Context, onSave: (WidgetConfig) -> Unit, onCancel: () -> Unit) {
        val hub = context.hub
        val devices = remember { if (hub.hasPermission()) hub.pairedEarbuds() else emptyList() }
        val saved = remember { WidgetStore.load(hub.prefs, widgetId) }
        val layouts = remember { mutableStateMapOf<String, List<WidgetSlot>>().apply { saved?.devices?.let(::putAll) } }
        var editing by remember { mutableStateOf<Paired?>(null) }
        var last by remember { mutableStateOf(saved?.last) }
        val open = editing
        BackHandler(open != null) { editing = null }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Label(stringResource(R.string.widget_title))
            when {
                !hub.hasPermission() -> NeedsPermission(context)
                devices.isEmpty() -> Text(stringResource(R.string.widget_no_earbuds), color = Look.colors.secondaryText)
                open != null -> Buttons(context, open, layouts[open.address] ?: emptyList(), { layouts[open.address] = it; last = open.address }, { editing = null })
                else -> {
                    Text(stringResource(R.string.widget_follows_hint), color = Look.colors.secondaryText)
                    Panel {
                        for (device in devices) {
                            val set = layouts[device.address].orEmpty().count { it != WidgetSlot.Empty }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(device.shownName, style = Look.type.heading)
                                    Label(if (set == 0) stringResource(R.string.widget_not_set_up) else stringResource(R.string.widget_buttons_set, set))
                                }
                                AppButton(stringResource(R.string.widget_title), { editing = device })
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppButton(stringResource(R.string.widget_cancel), onCancel, Modifier.weight(1f))
                        AppButton(
                            stringResource(R.string.widget_save),
                            { onSave(WidgetConfig(last ?: layouts.keys.firstOrNull(), layouts.toMap())) },
                            Modifier.weight(1f),
                            primary = true,
                            enabled = layouts.values.any { slots -> slots.any { it != WidgetSlot.Empty } },
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun NeedsPermission(context: Context) {
        Text(stringResource(R.string.widget_needs_permission), color = Look.colors.secondaryText)
        AppButton(stringResource(R.string.widget_open_app), { context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
    }

    /** One pair's eight buttons. A pair with none yet starts with a noise toggle and an EQ toggle where the earbuds have them. */
    @Composable
    private fun Buttons(context: Context, device: Paired, saved: List<WidgetSlot>, onChange: (List<WidgetSlot>) -> Unit, onBack: () -> Unit) {
        val boseQce = BoseSpec.isQce(device)
        val options = remember(device) {
            val choices = WidgetOptions.of(context, device)
            if (boseQce) choices.copy(needsConnection = choices.noise.isEmpty()) else choices
        }
        val slots = WidgetStore.padded(saved.ifEmpty { options.defaultSlots(boseQce) })
        var editing by remember { mutableStateOf<Int?>(null) }
        Text(device.shownName, style = Look.type.heading)
        if (options.needsConnection) Text(stringResource(R.string.widget_connect_once), color = Look.colors.secondaryText)
        if (options.noise.isEmpty() && options.eq.isEmpty() && !options.battery) {
            if (!options.needsConnection) Text(stringResource(R.string.widget_nothing_to_offer), color = Look.colors.secondaryText)
        } else {
            val defaults = boseQce && slots == WidgetStore.padded(options.defaultSlots(boseQce))
            Text(stringResource(if (defaults) R.string.bose_qce_widget_hint else R.string.widget_size_hint), color = Look.colors.secondaryText)
            for (row in 0 until 2) {
                Panel {
                    for (i in row * WidgetGrid.PER_ROW until (row + 1) * WidgetGrid.PER_ROW) {
                        val slot = slots[i]
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { editing = i },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Label("${i + 1}", Modifier.padding(end = 4.dp))
                            Column(Modifier.weight(1f)) {
                                Text(describe(context, slot, options, boseQce), color = if (slot == WidgetSlot.Empty) Look.colors.label else Look.colors.text)
                                kindName(slot)?.let { Label(stringResource(it)) }
                            }
                        }
                    }
                }
            }
        }
        AppButton(stringResource(R.string.widget_done), {
            if (boseQce && saved.isEmpty() && options.noise.isNotEmpty()) onChange(slots)
            onBack()
        }, Modifier.fillMaxWidth(), primary = true)
        editing?.let { index ->
            SlotDialog(context, options, boseQce, slots[index], onDismiss = { editing = null }) { slot ->
                onChange(slots.toMutableList().also { it[index] = slot })
                editing = null
            }
        }
    }

    private fun kindName(slot: WidgetSlot): Int? = when (slot) {
        WidgetSlot.Empty -> null
        is WidgetSlot.Noise -> R.string.widget_type_noise
        is WidgetSlot.NoiseCycle -> R.string.widget_type_noise_cycle
        is WidgetSlot.Eq -> R.string.widget_type_eq
        is WidgetSlot.EqCycle -> R.string.widget_type_eq_cycle
        WidgetSlot.UseForSound -> R.string.widget_type_use_for_sound
        WidgetSlot.Battery -> R.string.battery
        is WidgetSlot.Toggle -> R.string.widget_type_toggle
    }

    private fun describe(context: Context, slot: WidgetSlot, options: WidgetChoices, boseQce: Boolean): String {
        val eq = options.eq.toMap()
        fun profile(id: String) = eq[id] ?: context.getString(R.string.widget_profile_missing)
        return when (slot) {
            WidgetSlot.Empty -> context.getString(R.string.widget_empty_slot)
            is WidgetSlot.Noise -> WidgetLabels.noise(context, slot.choice, boseQce)
            is WidgetSlot.NoiseCycle -> slot.choices.joinToString(" → ") { WidgetLabels.noise(context, it, boseQce) }
            is WidgetSlot.Eq -> profile(slot.profileId)
            is WidgetSlot.EqCycle -> slot.profileIds.joinToString(" → ") { profile(it) }
            WidgetSlot.UseForSound -> context.getString(R.string.widget_type_use_for_sound)
            WidgetSlot.Battery -> context.getString(R.string.battery)
            is WidgetSlot.Toggle -> WidgetLabels.toggle(context, slot.key)
        }
    }

    private enum class Kind(val label: Int) {
        EMPTY(R.string.widget_type_empty),
        NOISE(R.string.widget_type_noise),
        NOISE_CYCLE(R.string.widget_type_noise_cycle),
        EQ(R.string.widget_type_eq),
        EQ_CYCLE(R.string.widget_type_eq_cycle),
        USE_FOR_SOUND(R.string.widget_type_use_for_sound),
        BATTERY(R.string.battery),
        TOGGLE(R.string.widget_type_toggle),
    }

    /** Edits one button: its kind, then the choice, or for a toggle the choices to step through in the order ticked. */
    @Composable
    private fun SlotDialog(context: Context, options: WidgetChoices, boseQce: Boolean, slot: WidgetSlot, onDismiss: () -> Unit, onPick: (WidgetSlot) -> Unit) {
        val kinds = Kind.entries.filter {
            when (it) {
                Kind.EMPTY, Kind.USE_FOR_SOUND, Kind.BATTERY -> true
                Kind.NOISE, Kind.NOISE_CYCLE -> options.noise.isNotEmpty()
                Kind.EQ, Kind.EQ_CYCLE -> options.eq.isNotEmpty()
                Kind.TOGGLE -> options.toggles.isNotEmpty()
            }
        }
        var kind by remember {
            mutableStateOf(
                when (slot) {
                    WidgetSlot.Empty -> Kind.EMPTY
                    is WidgetSlot.Noise -> Kind.NOISE
                    is WidgetSlot.NoiseCycle -> Kind.NOISE_CYCLE
                    is WidgetSlot.Eq -> Kind.EQ
                    is WidgetSlot.EqCycle -> Kind.EQ_CYCLE
                    WidgetSlot.UseForSound -> Kind.USE_FOR_SOUND
                    WidgetSlot.Battery -> Kind.BATTERY
                    is WidgetSlot.Toggle -> Kind.TOGGLE
                },
            )
        }
        val noiseLabels = options.noise.map { WidgetLabels.noise(context, it, boseQce) }
        val eqLabels = options.eq.map { it.second }
        // The ticked choices, as indices in the order they were ticked.
        var ticked by remember {
            mutableStateOf(
                when (slot) {
                    is WidgetSlot.Noise -> listOfNotNull(options.noise.indexOf(slot.choice).takeIf { it >= 0 })
                    is WidgetSlot.NoiseCycle -> slot.choices.mapNotNull { c -> options.noise.indexOf(c).takeIf { it >= 0 } }
                    is WidgetSlot.Eq -> listOfNotNull(options.eq.indexOfFirst { it.first == slot.profileId }.takeIf { it >= 0 })
                    is WidgetSlot.EqCycle -> slot.profileIds.mapNotNull { id -> options.eq.indexOfFirst { it.first == id }.takeIf { it >= 0 } }
                    is WidgetSlot.Toggle -> listOfNotNull(options.toggles.indexOf(slot.key).takeIf { it >= 0 })
                    WidgetSlot.Empty, WidgetSlot.UseForSound, WidgetSlot.Battery -> emptyList()
                },
            )
        }
        val cycle = kind == Kind.NOISE_CYCLE || kind == Kind.EQ_CYCLE
        val labels = when (kind) {
            Kind.NOISE, Kind.NOISE_CYCLE -> noiseLabels
            Kind.EQ, Kind.EQ_CYCLE -> eqLabels
            Kind.TOGGLE -> options.toggles.map { WidgetLabels.toggle(context, it) }
            Kind.EMPTY, Kind.USE_FOR_SOUND, Kind.BATTERY -> emptyList()
        }
        val valid = when (kind) {
            Kind.EMPTY, Kind.USE_FOR_SOUND, Kind.BATTERY -> true
            Kind.NOISE, Kind.EQ, Kind.TOGGLE -> ticked.size == 1
            else -> ticked.size >= 2
        }
        AppDialog(stringResource(R.string.widget_title), onDismiss) {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in kinds) Chip(stringResource(k.label), k == kind) {
                    if (k != kind) {
                        kind = k
                        ticked = emptyList()
                    }
                }
                if (cycle) Text(stringResource(R.string.widget_cycle_hint), color = Look.colors.secondaryText)
                labels.forEachIndexed { index, label ->
                    val position = ticked.indexOf(index)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp).selectable(position >= 0, role = if (cycle) Role.Checkbox else Role.RadioButton) {
                            ticked = when {
                                position >= 0 -> ticked - index
                                cycle -> ticked + index
                                else -> listOf(index)
                            }
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Label(if (position >= 0) (if (cycle) "${position + 1}" else "●") else "○", Modifier.padding(end = 4.dp), Look.colors.accent)
                        Text(label)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppButton(stringResource(R.string.widget_cancel), onDismiss, Modifier.weight(1f))
                AppButton(
                    stringResource(R.string.widget_done),
                    {
                        onPick(
                            when (kind) {
                                Kind.EMPTY -> WidgetSlot.Empty
                                Kind.USE_FOR_SOUND -> WidgetSlot.UseForSound
                                Kind.BATTERY -> WidgetSlot.Battery
                                Kind.NOISE -> WidgetSlot.Noise(options.noise[ticked.single()])
                                Kind.NOISE_CYCLE -> WidgetSlot.NoiseCycle(ticked.map { options.noise[it] })
                                Kind.EQ -> WidgetSlot.Eq(options.eq[ticked.single()].first)
                                Kind.EQ_CYCLE -> WidgetSlot.EqCycle(ticked.map { options.eq[it].first })
                                Kind.TOGGLE -> WidgetSlot.Toggle(options.toggles[ticked.single()])
                            },
                        )
                    },
                    Modifier.weight(1f),
                    primary = true,
                    enabled = valid,
                )
            }
        }
    }
}
