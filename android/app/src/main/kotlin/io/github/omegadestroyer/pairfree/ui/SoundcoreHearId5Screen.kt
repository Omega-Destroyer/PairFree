package io.github.omegadestroyer.pairfree.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.brands.SoundcoreHearId5Host
import io.github.omegadestroyer.pairfree.protocol.soundcore.HearId5Choice
import io.github.omegadestroyer.pairfree.protocol.soundcore.HearId5Pair
import io.github.omegadestroyer.pairfree.protocol.soundcore.HearId5Tables
import io.github.omegadestroyer.pairfree.protocol.soundcore.HearId5Test
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreFilter
import io.github.omegadestroyer.pairfree.ui.theme.Look

/**
 * Soundcore's HearID 5 (docs/soundcore/PROTOCOL.md, HearID 5), run as its app runs it: seven rounds in which the listener hears two sound profiles over their own
 * music and says which they prefer, then the profile the rounds settled on, against the one the earbuds had, to keep or leave. The earbuds change profile when the
 * listener presses Listen; leaving the screen without keeping gives them back their own equalizer.
 */
@Composable
internal fun SoundcoreHearId5Screen(host: SoundcoreHearId5Host, onClose: () -> Unit) {
    var test by remember { mutableStateOf<HearId5Test?>(null) }
    var pair by remember { mutableStateOf<HearId5Pair?>(null) }
    var playing by remember { mutableStateOf<Boolean?>(null) }
    var heard by remember { mutableStateOf(setOf<Boolean>()) }
    var failed by remember { mutableStateOf(false) }
    var kept by remember { mutableStateOf<Boolean?>(null) }
    var trying by remember { mutableStateOf<Boolean?>(null) }
    // Bumped after every answer: the test is not state.
    var step by remember { mutableIntStateOf(0) }

    fun leave() {
        if (kept != true) host.leave()
        onClose()
    }
    BackHandler(onBack = ::leave)
    DisposableEffect(Unit) { onDispose { if (kept != true && test != null) host.leave() } }

    fun listen(first: Boolean, curve: List<SoundcoreFilter>) {
        failed = !host.preview(curve)
        if (!failed) {
            playing = first
            heard = heard + first
        }
    }

    val c = Look.colors
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.sc_hearid5_title), Modifier.weight(1f), style = Look.type.title)
            AppButton(stringResource(R.string.capture_close), ::leave)
        }
        val running = test
        when {
            running == null -> {
                Text(stringResource(R.string.sc_hearid5_intro), color = c.secondaryText)
                AppButton(
                    stringResource(R.string.hearing_test_start),
                    {
                        val t = HearId5Test(host.profile)
                        test = t
                        pair = t.next()
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                )
            }
            !running.finished -> {
                val shown = step.let { running.round }
                val now = pair
                Panel {
                    Text(stringResource(R.string.sc_preference_round, shown, HearId5Test.ROUNDS), style = Look.type.number)
                    LevelBar((shown - 1) * 100 / HearId5Test.ROUNDS)
                }
                Text(stringResource(R.string.sc_hearid5_round), color = c.secondaryText)
                if (now != null) {
                    AppButton(stringResource(R.string.sc_preference_a), { listen(true, now.first) }, Modifier.fillMaxWidth(), primary = playing == true)
                    AppButton(stringResource(R.string.sc_preference_b), { listen(false, now.second) }, Modifier.fillMaxWidth(), primary = playing == false)
                }
                if (failed) Text(stringResource(R.string.sc_hearing_failed), color = c.destructive)
                val both = heard.size == 2
                fun choose(choice: HearId5Choice) {
                    running.answer(choice)
                    playing = null
                    heard = emptySet()
                    pair = if (running.finished) null else running.next()
                    step++
                }
                AppButton(stringResource(R.string.sc_preference_prefer_a), { choose(HearId5Choice.FIRST) }, Modifier.fillMaxWidth(), enabled = both)
                AppButton(stringResource(R.string.sc_preference_prefer_b), { choose(HearId5Choice.SECOND) }, Modifier.fillMaxWidth(), enabled = both)
                AppButton(stringResource(R.string.sc_preference_same), { choose(HearId5Choice.SAME) }, Modifier.fillMaxWidth(), enabled = both)
                AppButton(stringResource(R.string.sc_preference_stop), ::leave, Modifier.fillMaxWidth())
            }
            else -> {
                val result = running.result()
                if (result == null) {
                    AppButton(stringResource(R.string.capture_close), ::leave, Modifier.fillMaxWidth())
                } else {
                    val name = HearId5Tables.nameOf(result)
                    Panel {
                        Text(stringResource(R.string.sc_hearid5_result), color = c.secondaryText)
                        Text(hearId5Label(name), style = Look.type.title)
                    }
                    Text(stringResource(R.string.sc_hearid5_compare), color = c.secondaryText)
                    AppButton(
                        stringResource(R.string.sc_hearid5_before),
                        {
                            failed = !host.preview(running.before())
                            if (!failed) trying = false
                        },
                        Modifier.fillMaxWidth(),
                        primary = trying == false,
                    )
                    AppButton(
                        stringResource(R.string.sc_hearid5_new),
                        {
                            failed = !host.preview(result)
                            if (!failed) trying = true
                        },
                        Modifier.fillMaxWidth(),
                        primary = trying == true,
                    )
                    if (failed) Text(stringResource(R.string.sc_hearing_failed), color = c.destructive)
                    when (kept) {
                        true -> Text(stringResource(R.string.sc_hearid5_kept), color = c.accent)
                        false -> Text(stringResource(R.string.sc_hearing_failed), color = c.destructive)
                        null -> Unit
                    }
                    if (kept != true) {
                        AppButton(
                            stringResource(R.string.sc_hearid5_keep),
                            { kept = host.keep(result, running.profile(System.currentTimeMillis() / 1000)) },
                            Modifier.fillMaxWidth(),
                            primary = true,
                        )
                    }
                    AppButton(stringResource(R.string.capture_close), ::leave, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** The app's name for a result (Flat, Bass3, Hi, Harman ...) in words: the family and, where the library numbers it, the variant. */
@Composable
private fun hearId5Label(name: String): String {
    val family = when {
        name == "Flat" -> R.string.sc_hearid5_name_flat
        name == "Harman" -> R.string.sc_hearid5_name_harman
        name.startsWith("Bass") -> R.string.sc_hearid5_name_bass
        name.startsWith("Mid") -> R.string.sc_hearid5_name_mid
        name.startsWith("Hi") -> R.string.sc_hearid5_name_hi
        else -> return stringResource(R.string.sc_hearid5_name_custom)
    }
    val variant = name.dropWhile { !it.isDigit() }.toIntOrNull()
    val text = stringResource(family)
    return if (variant == null) text else stringResource(R.string.sc_hearid5_name_variant, text, variant)
}
