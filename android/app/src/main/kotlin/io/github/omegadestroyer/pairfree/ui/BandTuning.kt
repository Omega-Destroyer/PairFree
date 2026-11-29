package io.github.omegadestroyer.pairfree.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.eq.EqActions
import io.github.omegadestroyer.pairfree.eq.EqState
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.ui.theme.Look
import java.util.Locale
import kotlin.math.roundToInt

/** A Q as it is shown: up to two decimals, without trailing zeros. */
internal fun qText(q: Double): String = "%.2f".format(Locale.ROOT, q).trimEnd('0').trimEnd('.')

/** `850 Hz`, `1.25 kHz`: a frequency for a sentence. */
@Composable
internal fun hzText(hz: Double): String =
    if (hz < 1000) stringResource(R.string.hz, "${hz.roundToInt()}")
    else stringResource(R.string.khz, "%.2f".format(Locale.ROOT, hz / 1000).trimEnd('0').trimEnd('.'))

/**
 * The picked band's frequency and Q, for earbuds whose equalizer write carries them: the frequency in a box to type in, held between the
 * neighbouring bands, and Q on a slider with a note on what it does.
 */
@Composable
internal fun BandTuningPanel(eq: EqState, tuning: EqTuning, selected: Int, actions: EqActions) {
    val c = Look.colors
    val band = eq.bands[selected]
    // The model's own, or for earbuds with their own bands the ones first read.
    val own = eq.layout.bands[selected]
    val range = eq.hzRange(selected)
    var about by rememberSaveable { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.eq_frequency), Modifier.weight(1f))
            FrequencyBox(selected, band.hz, range) { actions.setBand(selected, it, band.q) }
        }
        Text(stringResource(R.string.eq_frequency_range, range.first, range.last), style = Look.type.small, color = c.secondaryText)
        // Not offered where a moved neighbour is in the way; Reset below puts every band back.
        DefaultRow(stringResource(R.string.hz, "${own.hz}"), enabled = band.hz != own.hz && own.hz in range) { actions.setBand(selected, own.hz, band.q) }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.eq_q))
            InfoButton(about) { about = !about }
            Text(qText(band.q), Modifier.weight(1f), style = Look.type.number, color = c.accent, textAlign = TextAlign.End)
        }
        if (about) {
            Text(stringResource(R.string.eq_q_about), style = Look.type.small, color = c.secondaryText)
            if (eq.target.deviceBands != null) Text(stringResource(R.string.eq_reset_first_read), style = Look.type.small, color = c.secondaryText)
        }
        Physical {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StepButton(plus = false, { actions.setBand(selected, band.hz, band.q - tuning.qStep) }, enabled = band.q > tuning.minQ)
                AppSlider(
                    tuning.sliderAt(band.q),
                    0..EqTuning.SLIDER_STEPS,
                    { actions.setBand(selected, band.hz, tuning.qAt(it)) },
                    Modifier.weight(1f),
                    stringResource(R.string.eq_q),
                )
                StepButton(plus = true, { actions.setBand(selected, band.hz, band.q + tuning.qStep) }, enabled = band.q < tuning.maxQ)
            }
        }
        DefaultRow(qText(own.q), enabled = qText(band.q) != qText(own.q)) { actions.setBand(selected, band.hz, own.q) }
        val (low, high) = EqBandTune(band.hz, band.q).edges()
        Text(
            stringResource(R.string.eq_band_covers, hzText(low.coerceAtLeast(tuning.minHz.toDouble())), hzText(high.coerceAtMost(tuning.maxHz.toDouble()))),
            style = Look.type.small,
            color = c.secondaryText,
        )
        if (eq.setting.tune != null) AppButton(stringResource(R.string.eq_reset_bands), actions::resetBands)
    }
}

/** What a value is before anyone changes it, and a button that puts it back. */
@Composable
private fun DefaultRow(value: String, enabled: Boolean, onUse: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.eq_default_value, value), Modifier.weight(1f), style = Look.type.small, color = Look.colors.secondaryText)
        AppButton(stringResource(R.string.eq_use_default), onUse, enabled = enabled)
    }
}

/** The frequency in Hz, typed. It is taken on Done or when the box loses focus, brought into [range] by the equalizer. */
@Composable
private fun FrequencyBox(band: Int, hz: Int, range: IntRange, onDone: (Int) -> Unit) {
    val c = Look.colors
    var text by remember(band, hz) { mutableStateOf("$hz") }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val description = stringResource(R.string.eq_frequency)
    fun commit() {
        val typed = text.toIntOrNull()
        // What does not change the band leaves the box showing the band again.
        val value = typed?.coerceIn(range.first, range.last) ?: hz
        text = "$value"
        if (value != hz) onDone(value)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicTextField(
            value = text,
            onValueChange = { new -> text = new.filter(Char::isDigit).take(5) },
            modifier = Modifier
                .width(96.dp)
                .heightIn(min = Look.shape.touch)
                .border(Look.shape.hairline, if (focused) c.accent else c.outline, Look.shape.control)
                .padding(12.dp)
                .semantics { contentDescription = description }
                .onFocusChanged {
                    if (focused && !it.isFocused) commit()
                    focused = it.isFocused
                },
            textStyle = Look.type.number.copy(color = c.text, textAlign = TextAlign.End),
            cursorBrush = SolidColor(c.accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                commit()
                focus.clearFocus()
            }),
        )
        Text(stringResource(R.string.eq_hz_unit), color = c.secondaryText)
    }
}
