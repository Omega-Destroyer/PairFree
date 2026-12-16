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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.protocol.oneplus.OneplusHearingTest
import io.github.omegadestroyer.pairfree.ui.theme.Look
import kotlinx.coroutines.delay

private enum class Stage { INTRO, SCAN, TEST, RESULT, SAVED }

private const val SCAN_POLL_MS = 300L

/**
 * The hearing enhancement test on OnePlus, OPPO and realme earbuds (docs/oneplus/PROTOCOL.md sections 12 and 14): an ear scan where the model has one, then
 * 12 points (six pitches per earbud) asked with a slider or with "heard or not" ([OneplusHearingTest]). At the end the result can be listened to with and
 * without before it is saved and switched on.
 */
@Composable
internal fun OneplusHearingTestScreen(test: OneplusHearingTest, send: (List<ByteArray>) -> Unit, onClose: () -> Unit) {
    var stage by remember { mutableStateOf(Stage.INTRO) }
    var listening by remember { mutableStateOf(false) }
    // Read after every change so the screen follows the test, which holds its own state.
    var tick by remember { mutableIntStateOf(0) }
    val asks = test.kind == OneplusHearingTest.Kind.ASK
    // What leaving has to undo at each stage: a running scan or test, or a result still being listened to.
    fun leave() {
        when (stage) {
            Stage.SCAN -> send(test.stopScan())
            Stage.TEST -> send(test.cancel())
            Stage.RESULT -> if (listening) send(test.audition(false))
            else -> {}
        }
        stage = Stage.INTRO
        listening = false
    }
    val close = {
        leave()
        onClose()
    }
    fun begin() {
        send(test.start() + test.tone())
        stage = Stage.TEST
    }
    BackHandler(onBack = close)
    DisposableEffect(Unit) { onDispose { leave() } }
    if (stage == Stage.SCAN) {
        LaunchedEffect(Unit) {
            while (test.scanned == null) delay(SCAN_POLL_MS)
            send(test.stopScan())
            begin()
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
            Text(stringResource(R.string.hearing_test), Modifier.weight(1f), style = Look.type.title)
            AppButton(stringResource(R.string.capture_close), close)
        }
        when (stage) {
            Stage.INTRO -> {
                Text(stringResource(if (asks) R.string.oneplus_hearing_ask_intro else R.string.oneplus_hearing_slider_intro), color = c.secondaryText)
                AppButton(
                    stringResource(R.string.hearing_test_start),
                    {
                        if (test.earScan) {
                            send(test.startScan())
                            stage = Stage.SCAN
                        } else {
                            begin()
                        }
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                )
            }
            Stage.SCAN -> {
                Text(stringResource(R.string.oneplus_hearing_scan), color = c.secondaryText)
                AppButton(
                    stringResource(R.string.oneplus_hearing_skip_scan),
                    {
                        send(test.stopScan())
                        begin()
                    },
                    Modifier.fillMaxWidth(),
                )
            }
            Stage.TEST -> {
                // `tick` makes this recompose after the slider or a button changed the test's state.
                tick.let {
                    val point = test.current
                    val last = test.points.indexOf(point) == test.points.size - 1
                    Panel {
                        val side = if (point?.left == true) R.string.samsung_hearing_left else R.string.samsung_hearing_right
                        Text(stringResource(R.string.oneplus_hearing_point, stringResource(side), point?.type ?: 0, OneplusHearingTest.TYPES), style = Look.type.heading)
                        LevelBar((test.progress * 100).toInt())
                        Text(
                            stringResource(if (asks) R.string.oneplus_hearing_ask_listen else R.string.oneplus_hearing_listen),
                            style = Look.type.small,
                            color = c.secondaryText,
                        )
                        if (!asks) {
                            AppSlider(
                                test.level,
                                0..test.steps.size - 1,
                                { send(test.setLevel(it)); tick++ },
                                Modifier.fillMaxWidth(),
                                stringResource(R.string.db, signed("%+d".format(test.db))),
                            )
                        }
                    }
                    fun after() {
                        if (test.finished) {
                            send(test.finish())
                            stage = Stage.RESULT
                        }
                        tick++
                    }
                    if (asks) {
                        AppButton(stringResource(R.string.oneplus_hearing_heard), { send(test.answer(true)); after() }, Modifier.fillMaxWidth(), primary = true)
                        AppButton(stringResource(R.string.oneplus_hearing_not_heard), { send(test.answer(false)); after() }, Modifier.fillMaxWidth())
                    } else {
                        AppButton(
                            stringResource(if (last) R.string.oneplus_hearing_end else R.string.oneplus_hearing_next),
                            { send(test.next()); after() },
                            Modifier.fillMaxWidth(),
                            primary = true,
                        )
                    }
                }
            }
            Stage.RESULT -> {
                Text(stringResource(R.string.oneplus_hearing_result), color = c.secondaryText)
                AppButton(
                    stringResource(if (listening) R.string.oneplus_hearing_without else R.string.oneplus_hearing_with),
                    {
                        listening = !listening
                        send(test.audition(listening))
                    },
                    Modifier.fillMaxWidth(),
                )
                AppButton(
                    stringResource(R.string.oneplus_hearing_save),
                    {
                        if (listening) send(test.audition(false))
                        send(test.save())
                        listening = false
                        stage = Stage.SAVED
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                )
                AppButton(stringResource(R.string.oneplus_hearing_discard), close, Modifier.fillMaxWidth())
            }
            Stage.SAVED -> {
                Text(stringResource(R.string.oneplus_hearing_done), color = c.secondaryText)
                AppButton(stringResource(R.string.capture_close), close, Modifier.fillMaxWidth(), primary = true)
            }
        }
    }
}
