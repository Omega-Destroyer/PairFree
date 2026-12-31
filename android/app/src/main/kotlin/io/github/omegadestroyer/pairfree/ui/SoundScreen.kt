package io.github.omegadestroyer.pairfree.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.eq.EqActions
import io.github.omegadestroyer.pairfree.eq.EqProfile
import io.github.omegadestroyer.pairfree.eq.EqState
import io.github.omegadestroyer.pairfree.eq.Equalizer
import io.github.omegadestroyer.pairfree.eq.PitchAxis
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.SoundcoreBandEq
import io.github.omegadestroyer.pairfree.eq.SonyBandEq
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.ui.theme.Look
import java.io.IOException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The equalizer (docs/DESIGN.md, Sound): profiles, the curve, one band at a time, preamp,
 * and profile files. Gains are the user's, on top of the model's base curve; 0 dB on
 * every band is the earbuds' own tuning.
 */
@Composable
internal fun SoundScreen(
    eq: EqState?,
    actions: EqActions,
    onRecord: (() -> Unit)? = {},
    settings: List<SettingGroup> = emptyList(),
    onSetting: (SettingChange) -> Unit = {},
    unavailableNote: Int? = R.string.eq_unavailable,
    /** Opens the brand's hearing test, where PairFree has one for the model. */
    onHearingTest: (() -> Unit)? = null,
    /** Opens the A/B sound finder (PairFree's own), for earbuds with a custom curve. */
    onFinder: (() -> Unit)? = null,
) {
    val setup = settings.filter { it.eqSetup }
    if (eq == null) {
        TabContent {
            Text(stringResource(R.string.tab_sound), style = Look.type.title)
            if (setup.isEmpty()) {
                if (unavailableNote != null) Text(stringResource(unavailableNote), color = Look.colors.secondaryText)
                if (onRecord != null) AppButton(stringResource(R.string.capture_open), onRecord, Modifier.fillMaxWidth(), primary = true)
            }
            SettingGroups(settings, SettingTab.SOUND, onSetting)
        }
        return
    }
    var band by rememberSaveable { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<EqProfile?>(null) }
    var message by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val json = actions.exportJson()
            scope.launch {
                message = try {
                    withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(json.encodeToByteArray()) } }
                    R.string.eq_exported
                } catch (_: IOException) {
                    R.string.eq_export_failed
                }
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                message = try {
                    val text = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }
                    if (text != null && actions.importJson(text)) R.string.eq_imported else R.string.eq_import_wrong
                } catch (_: IOException) {
                    R.string.eq_import_wrong
                }
            }
        }
    }
    val lowest = eq.layout.userMinDb
    val highest = eq.layout.userMaxDb
    val gains = eq.setting.gains
    val selected = band.coerceIn(gains.indices)

    TabContent {
        Text(stringResource(R.string.tab_sound), style = Look.type.title)
        if (setup.isNotEmpty()) SettingGroups(setup, SettingTab.SOUND, onSetting)

        // Profiles: Stock, presets, saved, and New. The row opens at the one on the earbuds.
        val chips = rememberLazyListState()
        LaunchedEffect(Unit) {
            val on = eq.profiles.indexOf(eq.selected ?: eq.basis)
            if (on > 0) chips.scrollToItem(on)
        }
        LazyRow(state = chips, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(eq.profiles, key = { it.id }) { profile ->
                Chip(profileName(profile), eq.selected == profile) { actions.select(profile) }
            }
            if (eq.target.hasCustom) item { Chip(stringResource(R.string.eq_new), selected = false) { actions.startNew() } }
        }
        Label(stringResource(R.string.eq_on_earbuds, currentProfileName(eq)))
        if (onHearingTest != null) AppButton(stringResource(R.string.hearing_test), onHearingTest, Modifier.fillMaxWidth())
        if (onFinder != null) AppButton(stringResource(R.string.finder_open), onFinder, Modifier.fillMaxWidth())
        if (!eq.known) {
            val hint = if (eq.target.reportsEq) R.string.eq_reading else R.string.eq_unknown_hint
            Text(stringResource(hint), style = Look.type.small, color = Look.colors.secondaryText)
        }
        if (!eq.target.confirmed) {
            val message = if ((eq.target as? BandEqTarget)?.source is SoundcoreBandEq) R.string.eq_unconfirmed else R.string.eq_verification_pending
            Text(stringResource(message), style = Look.type.small, color = Look.colors.secondaryText)
            if (onRecord != null) AppButton(stringResource(R.string.capture_open), onRecord, Modifier.fillMaxWidth())
        }

        val editable = eq.preset == null && eq.target.hasCustom
        if (editable || eq.target.presetCurves) {
            // The curve and the band buttons run from low to high pitch going right in every language.
            Panel {
                Physical {
                    EqGraph(eq, selected, editable, onSelect = { band = it }) { b, g ->
                        band = b
                        actions.setGain(b, g)
                    }
                }
            }
        }

        if (editable) {
            // One button per band, with its gain.
            Physical {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    eq.bands.forEachIndexed { i, b -> BandButton(bandShort(b), gains[i], i == selected) { band = i } }
                }
            }

            Panel {
                val gain = gains[selected]
                val step = eq.target.gainStepDb
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // A moved band's frequency is rounded for the heading; the model's own are shown as always.
                    val heading = eq.bands[selected].let { if (eq.setting.tune != null && it.label == null) hzText(it.hz.toDouble()) else bandName(it) }
                    Text(heading, Modifier.weight(1f), style = Look.type.heading)
                    Text(dbText(gain), style = Look.type.number, color = Look.colors.accent)
                }
                Physical {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StepButton(plus = false, { actions.setGain(selected, gain - step) }, enabled = gain > lowest)
                        // The slider counts steps (whole dB, or half dB where the earbuds take them).
                        AppSlider((gain / step).roundToInt(), (lowest / step).roundToInt()..(highest / step).roundToInt(), { actions.setGain(selected, it * step) }, Modifier.weight(1f), bandName(eq.bands[selected]), origin = 0)
                        StepButton(plus = true, { actions.setGain(selected, gain + step) }, enabled = gain < highest)
                    }
                }
            }
            eq.target.tuning?.let { BandTuningPanel(eq, it, selected, actions) }
        } else {
            val fixed = when {
                !eq.target.presetCurves -> R.string.eq_preset_applied_by_earbuds
                eq.target.hasStock -> R.string.eq_preset_fixed
                else -> R.string.eq_preset_fixed_no_stock
            }
            Text(stringResource(fixed), style = Look.type.small, color = Look.colors.secondaryText)
        }

        if (eq.target.hasPreamp) Panel {
            val preamp = eq.setting.preampDb
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.preamp), Modifier.weight(1f))
                Physical {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StepButton(plus = false, { actions.setPreamp(preamp - 1) }, enabled = preamp > Equalizer.PREAMP_MIN_DB)
                        Text(dbText(preamp), Modifier.width(56.dp), style = Look.type.number, color = Look.colors.accent, textAlign = TextAlign.Center)
                        StepButton(plus = true, { actions.setPreamp(preamp + 1) }, enabled = preamp < 0)
                    }
                }
            }
        }

        if (editable) AppButton(stringResource(R.string.eq_save), { saving = true }, Modifier.fillMaxWidth(), primary = true)
        if (eq.target.hasCustom) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppButton(
                stringResource(R.string.eq_import),
                { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                Modifier.weight(1f),
            )
            if (editable) {
                val fileName = (eq.basis?.takeIf { !it.builtIn }?.name ?: "pairfree-eq") + ".json"
                AppButton(stringResource(R.string.eq_export), { exporter.launch(fileName) }, Modifier.weight(1f))
            }
        }
        eq.basis?.takeIf { !it.builtIn }?.let { profile ->
            AppButton(stringResource(R.string.eq_delete, profile.name), { deleting = profile }, Modifier.fillMaxWidth(), destructive = true)
        }
        message?.let { Text(stringResource(it), style = Look.type.small, color = Look.colors.secondaryText) }
        val note = when {
            (eq.target as? BandEqTarget)?.source is SonyBandEq -> R.string.eq_note_sony
            eq.target.reportsEq && !eq.target.reportsCustom && !eq.target.restoresOnConnect -> R.string.eq_note_preset_readback
            !eq.target.presetCurves && !eq.target.reportsCustom -> R.string.eq_note_samsung
            eq.target.reportsEq -> R.string.eq_note_reported
            else -> R.string.eq_note
        }
        Text(stringResource(note), style = Look.type.small, color = Look.colors.label)
        SettingGroups(settings.filterNot { it.eqSetup }, SettingTab.SOUND, onSetting)
    }

    if (saving) {
        SaveDialog(eq.basis?.takeIf { !it.builtIn }?.name.orEmpty(), onSave = actions::save, onDismiss = { saving = false })
    }
    deleting?.let { profile ->
        ConfirmDialog(
            title = stringResource(R.string.eq_delete_title, profile.name),
            body = stringResource(R.string.eq_delete_body),
            confirm = stringResource(R.string.delete),
            onConfirm = { actions.delete(profile) },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }
}

/** A profile's name: Stock and the presets in the app's language, saved profiles by the names the user gave them. */
@Composable
internal fun profileName(profile: EqProfile): String = when {
    profile.id == EqProfile.STOCK -> stringResource(R.string.eq_stock)
    profile.preset != null -> LocalContext.current.presetLabel(profile.name)
    else -> profile.name
}

/** What is on the earbuds, as a short name for Home. */
@Composable
internal fun currentProfileName(eq: EqState): String =
    if (!eq.known) stringResource(R.string.eq_unknown)
    else eq.selected?.let { profileName(it) }
        ?: eq.basis?.let { stringResource(R.string.eq_edited, profileName(it)) }
        ?: stringResource(R.string.eq_new_unsaved)

/** `50`, `1.6k`, `17k`: band labels under the curve. */
internal fun shortHz(hz: Int): String = when {
    hz < 1000 -> "$hz"
    hz % 1000 == 0 -> "${hz / 1000}k"
    else -> "${hz / 1000}.${hz % 1000 / 100}k"
}

@Composable
private fun bandName(band: EqBand): String {
    band.label?.let { return bandLabel(it, short = false) }
    val hz = band.hz
    return if (hz < 1000) stringResource(R.string.hz, "$hz") else stringResource(R.string.khz, shortHz(hz).removeSuffix("k"))
}

/** A band's label under the curve and on its button: its frequency, or its name where the brand names its bands. */
@Composable
private fun bandShort(band: EqBand): String = band.label?.let { bandLabel(it, short = true) } ?: shortHz(band.hz)

/** The Pixel Buds' band names (data/pixel/commands.json, eq). */
@Composable
private fun bandLabel(key: String, short: Boolean): String = stringResource(
    when (key) {
        "low_bass" -> if (short) R.string.eq_band_low_bass_short else R.string.eq_band_low_bass
        "bass" -> R.string.eq_band_bass
        "mid" -> R.string.eq_band_mid
        "treble" -> R.string.eq_band_treble
        "upper_treble" -> if (short) R.string.eq_band_upper_treble_short else R.string.eq_band_upper_treble
        else -> R.string.unknown
    },
)

/** `+2 dB`, `0 dB`, `−3 dB`, with a true minus sign. */
@Composable
internal fun dbText(db: Int): String = dbText(db.toDouble())

/** A signed gain in dB, including the hundredths used by finer EQ steps. */
@Composable
internal fun dbText(db: Double): String {
    val n = kotlin.math.abs(db)
    val number = "%.2f".format(java.util.Locale.ROOT, n).trimEnd('0').trimEnd('.')
    return stringResource(
        R.string.db,
        when {
            db > 0 -> signed("+$number")
            db < 0 -> signed("−$number")
            else -> "0"
        },
    )
}

/**
 * The curve: each band's difference from stock, bands evenly spaced. When [editable], tap a
 * band to pick it and drag up or down to set its gain in whole dB; the picked band's point
 * is larger and its label amber. A preset is drawn the same way, on a wider scale if it needs one.
 */
@Composable
private fun EqGraph(eq: EqState, selected: Int, editable: Boolean, onSelect: (Int) -> Unit, onGain: (Int, Double) -> Unit) {
    val c = Look.colors
    val measurer = rememberTextMeasurer()
    val axis = Look.type.label.copy(letterSpacing = 0.sp, color = c.label)
    val gains = eq.curve
    val r = scaleFor(eq)
    val lowest = eq.layout.userMinDb.toDouble()
    val highest = eq.layout.userMaxDb.toDouble()
    val stepDb = eq.target.gainStepDb
    val n = gains.size
    val labels = eq.curveBands.map { bandShort(it) }
    val axisHz = PitchAxis.of(eq)
    val frequencies = eq.curveHz
    val picked = if (editable && axisHz != null) eq.bands.getOrNull(selected)?.let { EqBandTune(it.hz, it.q).edges() } else null
    val select by rememberUpdatedState(onSelect)
    val gain by rememberUpdatedState(onGain)
    val description = stringResource(R.string.eq_graph_description)

    // Plot area inside the canvas: a gutter on the left for dB, one below for frequencies.
    class Geo(val width: Float, val height: Float, val left: Float, val top: Float, val bottom: Float) {
        val column = (width - left) / n
        // Bands evenly spaced, or at their pitch where they can be moved (with a little room either side for the end points).
        private val inset = if (axisHz == null) 0f else height * 0.04f
        fun hzX(hz: Double) = left + inset + (width - left - 2 * inset) * (axisHz?.at(hz) ?: 0f)
        fun x(i: Int) = if (axisHz == null) left + column * (i + 0.5f) else hzX(frequencies[i].toDouble())
        fun y(db: Double) = top + ((r - db) / (2.0 * r)).toFloat() * (bottom - top)
        fun band(x: Float) = (0 until n).minByOrNull { abs(x(it) - x) } ?: 0
        fun db(y: Float): Double = ((r - (y - top) / (bottom - top) * 2 * r) / stepDb).roundToInt() * stepDb
    }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(200.dp)
            .semantics { contentDescription = description }
            .pointerInput(n, r, editable, frequencies) {
                if (!editable) return@pointerInput
                val geo = Geo(size.width.toFloat(), size.height.toFloat(), 28.dp.toPx(), 10.dp.toPx(), size.height - 24.dp.toPx())
                detectTapGestures { select(geo.band(it.x)) }
            }
            .pointerInput(n, r, editable, frequencies) {
                if (!editable) return@pointerInput
                val geo = Geo(size.width.toFloat(), size.height.toFloat(), 28.dp.toPx(), 10.dp.toPx(), size.height - 24.dp.toPx())
                var dragged = 0
                detectDragGestures(onDragStart = { dragged = geo.band(it.x); select(dragged) }) { change, _ ->
                    change.consume()
                    gain(dragged, geo.db(change.position.y).coerceIn(lowest, highest))
                }
            },
    ) {
        val geo = Geo(size.width, size.height, 28.dp.toPx(), 10.dp.toPx(), size.height - 24.dp.toPx())
        val hairline = 1.dp.toPx()

        // The picked band's column, or the stretch of pitch it mostly acts on at its Q.
        if (picked != null) {
            val from = geo.hzX(picked.first).coerceAtLeast(geo.left)
            val to = geo.hzX(picked.second).coerceAtMost(size.width)
            drawRect(c.raised, Offset(from, geo.top), Size((to - from).coerceAtLeast(2.dp.toPx()), geo.bottom - geo.top))
            for (edge in listOf(from, to)) drawLine(c.accent, Offset(edge, geo.top), Offset(edge, geo.bottom), hairline)
        } else if (editable) {
            drawRect(c.raised, Offset(geo.left + geo.column * selected, geo.top), Size(geo.column, geo.bottom - geo.top))
        }

        // dB lines and labels: the range, half of it, and 0.
        for (db in listOf(r, r / 2, 0, -r / 2, -r)) {
            val y = geo.y(db.toDouble())
            drawLine(if (db == 0) c.label else c.hairline, Offset(geo.left, y), Offset(size.width, y), hairline)
            val text = when {
                db > 0 -> signed("+$db")
                db < 0 -> signed("−${-db}")
                else -> "0"
            }
            val t = measurer.measure(text, axis)
            drawText(t, topLeft = Offset(geo.left - 6.dp.toPx() - t.size.width, y - t.size.height / 2f))
        }

        // The curve and its points.
        for (i in 0 until n - 1) {
            drawLine(c.accent, Offset(geo.x(i), geo.y(gains[i])), Offset(geo.x(i + 1), geo.y(gains[i + 1])), 2.dp.toPx(), StrokeCap.Round)
        }
        for (i in 0 until n) {
            val at = Offset(geo.x(i), geo.y(gains[i]))
            if (editable && i == selected) {
                drawCircle(c.accent, 8.dp.toPx(), at)
                drawCircle(c.onAccent, 3.dp.toPx(), at)
            } else {
                drawCircle(c.panel, 4.dp.toPx(), at)
                drawCircle(c.accent, 4.dp.toPx(), at, style = Stroke(1.5.dp.toPx()))
            }
        }

        // Band frequencies along the bottom; the picked one in amber and heavier.
        // On a pitch axis bands can crowd together: the picked one's label comes first, and a label that would run into another is left out.
        val taken = mutableListOf<ClosedFloatingPointRange<Float>>()
        val order = if (editable) listOf(selected) + labels.indices.filter { it != selected } else labels.indices.toList()
        for (i in order) {
            val style = if (editable && i == selected) axis.copy(color = c.accent, fontWeight = FontWeight.SemiBold) else axis
            val t = measurer.measure(labels[i], style)
            val at = (geo.x(i) - t.size.width / 2f).coerceIn(0f, size.width - t.size.width)
            val span = at..(at + t.size.width + 2.dp.toPx())
            if (axisHz != null && taken.any { span.start < it.endInclusive && it.start < span.endInclusive }) continue
            taken += span
            drawText(t, topLeft = Offset(at, size.height - t.size.height.toFloat()))
        }
    }
}

/** A band's button: frequency over gain. The picked one is filled amber. */
@Composable
private fun BandButton(label: String, gain: Double, selected: Boolean, onClick: () -> Unit) {
    val c = Look.colors
    val shape = Look.shape.control
    Column(
        Modifier
            .width(56.dp)
            .heightIn(min = Look.shape.touch)
            .surface(shape, if (selected) c.accent else c.panel, if (selected) c.accent else c.outline, raised = false)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val ink = if (selected) c.onAccent else c.secondaryText
        Text(label, style = Look.type.label.copy(letterSpacing = 0.sp), color = ink)
        Text(dbText(gain).removeSuffix(" dB"), style = Look.type.number, color = if (selected) c.onAccent else c.text)
    }
}

/** Names the current gains. Saving under an existing name replaces that profile. */
@Composable
private fun SaveDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    TextEntryDialog(
        title = stringResource(R.string.eq_save),
        initial = initial,
        hint = stringResource(R.string.eq_name_hint),
        confirm = stringResource(R.string.save),
        maxLength = 24,
        onDone = onSave,
        onDismiss = onDismiss,
    )
}

/**
 * The dB scale for [eq]: the user range, widened in steps of 6 dB when a preset reaches
 * further from stock, so the grid at half the scale stays on whole steps.
 */
internal fun scaleFor(eq: EqState): Int {
    val reach = eq.curve.maxOfOrNull { abs(it) } ?: 0.0
    return maxOf(eq.layout.userRangeDb, (ceil(reach / 6) * 6).toInt())
}

/** The current curve as a small line, for Home. */
@Composable
internal fun MiniCurve(eq: EqState, modifier: Modifier = Modifier) {
    val c = Look.colors
    val r = scaleFor(eq).toFloat()
    val gains = eq.curve
    Canvas(modifier) {
        val step = size.width / (gains.size - 1).coerceAtLeast(1)
        fun y(db: Double) = size.height / 2 - db.toFloat() / r * (size.height / 2 - 2.dp.toPx())
        drawLine(c.hairline, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
        for (i in 0 until gains.size - 1) {
            drawLine(c.accent, Offset(step * i, y(gains[i])), Offset(step * (i + 1), y(gains[i + 1])), 1.5.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Home's sound line: the profile on the earbuds and its curve. Opens the equalizer. */
@Composable
internal fun SoundCard(eq: EqState, onOpen: () -> Unit) {
    Panel(Modifier.clickable(role = Role.Button, onClick = onOpen)) {
        Label(stringResource(R.string.sound_profile))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(currentProfileName(eq), Modifier.weight(1f), style = Look.type.heading)
            MiniCurve(eq, Modifier.width(96.dp).height(28.dp))
            Chevron()
        }
    }
}

/** Does nothing. For previews. */
internal object NoEqActions : EqActions {
    override fun select(profile: EqProfile) = Unit
    override fun startNew() = Unit
    override fun setGain(band: Int, db: Double) = Unit
    override fun setPreamp(db: Int) = Unit
    override fun setBand(band: Int, hz: Int, q: Double) = Unit
    override fun resetBands() = Unit
    override fun save(name: String) = Unit
    override fun applyCurve(name: String, gains: List<Int>) = Unit
    override fun preview(gains: List<Int>) = Unit
    override fun previewDb(gains: List<Double>, tune: List<EqBandTune>?) = Unit
    override fun delete(profile: EqProfile) = Unit
    override fun exportJson(): String = ""
    override fun importJson(text: String): Boolean = false
}
