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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.brands.PersonifiHost
import io.github.omegadestroyer.pairfree.hearing.TonePlayer
import io.github.omegadestroyer.pairfree.protocol.jbl.JblPersonifi1
import io.github.omegadestroyer.pairfree.protocol.jbl.JblPersonifi1Tuning
import io.github.omegadestroyer.pairfree.protocol.jbl.JblPersonifi1Tuning.Preference
import io.github.omegadestroyer.pairfree.protocol.jbl.JblWarble
import io.github.omegadestroyer.pairfree.ui.theme.Look
import kotlinx.coroutines.delay

/** The media volume JBL's app sets for PersoniFi 1's test (`xs.o.n`). */
private const val MEDIA_VOLUME = 0.6

/** The custom equalizer's sliders go as far as the Club One's gains do, in dB. */
private const val OWN_RANGE = 6

/**
 * JBL's PersoniFi 1 hearing test for the Club One (docs/jbl/PROTOCOL.md section 4.14): the headphones' own output is set for each tone, the user turns it down until it can
 * barely be heard. As in JBL's app, the age and gender can take the test's place, and a tuning can be added to either before it is applied.
 * JBL's app also listens for room noise with the microphone first, which PairFree has no permission for.
 */
@Composable
internal fun JblPersonifi1Screen(host: PersonifiHost, onClose: () -> Unit) {
    val context = LocalContext.current
    val run = remember { JblPersonifi1.Run() }
    val player = remember { TonePlayer(context) }
    var started by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var applied by remember { mutableStateOf<Boolean?>(null) }
    var step by remember { mutableIntStateOf(0) }
    // Bumped after every press of a level button, so the earbuds are sent the new level.
    var level by remember { mutableIntStateOf(0) }
    // The age and gender instead of the test, and the tuning added to whichever was taken.
    var profile by remember { mutableStateOf(false) }
    var age by remember { mutableIntStateOf(30) }
    var female by remember { mutableStateOf(false) }
    var preference by remember { mutableStateOf(Preference.NONE) }
    var own by remember { mutableStateOf(List(JblPersonifi1Tuning.OWN_FREQS.size) { 0 }) }

    fun finish() {
        if (started) {
            player.end()
            host.end()
            started = false
        }
    }
    fun leave() {
        finish()
        onClose()
    }
    BackHandler(onBack = ::leave)
    DisposableEffect(Unit) { onDispose { finish() } }

    val tone = step.let { run.current }
    // A new tone: the test modes are already on; the app waits a moment, sends the level and starts the loop.
    LaunchedEffect(started, tone) {
        if (!started) return@LaunchedEffect
        player.stop()
        if (tone == null) {
            finish()
            return@LaunchedEffect
        }
        delay(250)
        host.volume(tone.left, run.volume.toFloat())
        player.playWarbleLoop(JblWarble.loop(tone.hz, TonePlayer.WARBLE_RATE), tone.left)
    }
    LaunchedEffect(level) {
        val now = run.current
        if (started && level > 0 && now != null) host.volume(now.left, run.volume.toFloat())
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
            Text(stringResource(R.string.personifi_test), Modifier.weight(1f), style = Look.type.title)
            AppButton(stringResource(R.string.capture_close), ::leave)
        }
        val shown = level.let { run.db }
        when {
            !started && !run.finished && !profile -> {
                Text(stringResource(R.string.personifi1_intro), color = c.secondaryText)
                if (busy) Text(stringResource(R.string.hearing_test_music), color = c.destructive)
                AppButton(
                    stringResource(R.string.hearing_test_start),
                    {
                        if (player.musicActive) {
                            busy = true
                        } else {
                            busy = false
                            player.beginAt(MEDIA_VOLUME)
                            host.begin()
                            started = true
                        }
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                )
                Text(stringResource(R.string.personifi1_profile_intro), color = c.secondaryText)
                AppButton(stringResource(R.string.personifi1_profile), { profile = true }, Modifier.fillMaxWidth())
            }
            !profile && tone != null -> {
                val ear = stringResource(if (tone.left) R.string.personifi_left else R.string.personifi_right)
                Panel {
                    Text(stringResource(R.string.personifi_tone_of, run.tones.indexOf(tone) + 1, run.tones.size, ear), style = Look.type.number)
                    Text(stringResource(R.string.hearing_test_tone, tone.hz), color = c.secondaryText)
                    Text(stringResource(R.string.personifi1_level, shown.toInt()), style = Look.type.number, color = c.accent)
                    LevelBar(run.tones.indexOf(tone) * 100 / run.tones.size)
                }
                Text(stringResource(R.string.personifi1_adjust), color = c.secondaryText)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppButton(stringResource(R.string.personifi1_softer), { run.softer(); level++ }, Modifier.weight(1f))
                    AppButton(stringResource(R.string.personifi1_louder), { run.louder(); level++ }, Modifier.weight(1f))
                }
                AppButton(stringResource(R.string.personifi1_next), { run.next(); step++ }, Modifier.fillMaxWidth(), primary = true, enabled = level.let { run.answered })
                AppButton(stringResource(R.string.personifi_back), { run.back(); step++ }, Modifier.fillMaxWidth(), enabled = run.tones.indexOf(tone) > 0)
            }
            else -> {
                val curve = if (profile) JblPersonifi1.profile(age, female) else run.curve()
                if (profile) {
                    Panel {
                        Text(stringResource(R.string.personifi1_age, age), style = Look.type.heading)
                        AppSlider(age, JblPersonifi1Tuning.MIN_AGE..JblPersonifi1Tuning.MAX_AGE, { age = it; applied = null }, Modifier.fillMaxWidth(), age.toString())
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Chip(stringResource(R.string.personifi1_male), !female, { female = false; applied = null })
                            Chip(stringResource(R.string.personifi1_female), female, { female = true; applied = null })
                        }
                    }
                } else {
                    Text(stringResource(R.string.personifi_done), color = c.secondaryText)
                    if (curve != null && curve.left.isEmpty()) Text(stringResource(R.string.personifi1_none), color = c.secondaryText)
                }
                if (!profile) Panel {
                    for (left in listOf(true, false)) {
                        Text(stringResource(if (left) R.string.personifi_left_levels else R.string.personifi_right_levels), color = c.secondaryText)
                        for (t in run.tones.filter { it.left == left }) {
                            Row {
                                Text(stringResource(R.string.hearing_test_tone, t.hz), Modifier.weight(1f))
                                Text("${t.level?.toInt() ?: 0} dB", style = Look.type.number, color = c.accent)
                            }
                        }
                    }
                }
                Panel {
                    Text(stringResource(R.string.personifi1_tuning), style = Look.type.heading)
                    Text(stringResource(R.string.personifi1_tuning_note), style = Look.type.small, color = c.secondaryText)
                    for (choice in Preference.entries) {
                        val name = when (choice) {
                            Preference.NONE -> R.string.personifi1_tuning_none
                            Preference.MARTIN_GARRIX -> R.string.personifi1_tuning_garrix
                            Preference.VINTAGE_CULTURE -> R.string.personifi1_tuning_culture
                            Preference.TIGERLILY -> R.string.personifi1_tuning_tigerlily
                            Preference.OWN -> R.string.personifi1_tuning_own
                        }
                        Chip(stringResource(name), preference == choice, { preference = choice; applied = null })
                    }
                    if (preference == Preference.OWN) {
                        JblPersonifi1Tuning.OWN_FREQS.forEachIndexed { i, hz ->
                            Text(stringResource(R.string.hearing_test_tone, hz), color = c.secondaryText)
                            AppSlider(
                                own[i],
                                -OWN_RANGE..OWN_RANGE,
                                { gain -> own = own.toMutableList().also { it[i] = gain }; applied = null },
                                Modifier.fillMaxWidth(),
                                stringResource(R.string.db, signed("%+d".format(own[i]))),
                            )
                        }
                    }
                }
                when (applied) {
                    true -> Text(stringResource(R.string.personifi_applied), color = c.accent)
                    false -> Text(stringResource(R.string.personifi_cannot), color = c.destructive)
                    null -> Unit
                }
                if (applied != true && curve != null) {
                    AppButton(
                        stringResource(R.string.personifi_apply),
                        { applied = host.apply(JblPersonifi1.tuned(curve, preference, own.map { it.toFloat() })) },
                        Modifier.fillMaxWidth(),
                        primary = true,
                    )
                }
                AppButton(stringResource(R.string.capture_close), ::leave, Modifier.fillMaxWidth())
            }
        }
    }
}
