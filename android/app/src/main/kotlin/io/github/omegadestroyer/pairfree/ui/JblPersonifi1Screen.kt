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
import io.github.omegadestroyer.pairfree.protocol.jbl.JblWarble
import io.github.omegadestroyer.pairfree.ui.theme.Look
import kotlinx.coroutines.delay

/** The media volume JBL's app sets for PersoniFi 1's test (`xs.o.n`). */
private const val MEDIA_VOLUME = 0.6

/**
 * JBL's PersoniFi 1 hearing test for the Club One (docs/jbl/PROTOCOL.md section 4.14): the headphones' own output is set for each tone, the user turns it down until it can
 * barely be heard. JBL's app also listens for room noise with the microphone first, which PairFree has no permission for.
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
            !started && !run.finished -> {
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
            }
            tone != null -> {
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
                val curve = run.curve()
                Text(stringResource(R.string.personifi_done), color = c.secondaryText)
                if (curve != null && curve.left.isEmpty()) Text(stringResource(R.string.personifi1_none), color = c.secondaryText)
                Panel {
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
                when (applied) {
                    true -> Text(stringResource(R.string.personifi_applied), color = c.accent)
                    false -> Text(stringResource(R.string.personifi_cannot), color = c.destructive)
                    null -> Unit
                }
                if (applied != true && curve != null) {
                    AppButton(stringResource(R.string.personifi_apply), { applied = host.apply(curve) }, Modifier.fillMaxWidth(), primary = true)
                }
                AppButton(stringResource(R.string.capture_close), ::leave, Modifier.fillMaxWidth())
            }
        }
    }
}
