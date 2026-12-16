package io.github.omegadestroyer.pairfree.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.sleep.LocalSleepPlayback
import io.github.omegadestroyer.pairfree.ui.theme.Look

internal data class LocalSleepSelection(val file: Uri?, val name: String?, val choose: () -> Unit)

@Composable
internal fun rememberLocalSleepSelection(): LocalSleepSelection {
    val context = LocalContext.current
    var file by rememberSaveable { mutableStateOf<Uri?>(null) }
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri?.scheme == "content") {
            file = uri
            name = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }.getOrNull()
        }
    }
    return LocalSleepSelection(file, name) { pick.launch(arrayOf("audio/*")) }
}

@Composable
internal fun LocalSleepSound(selection: LocalSleepSelection) {
    val context = LocalContext.current
    val state by LocalSleepPlayback.state.collectAsStateWithLifecycle()
    val busy = state == LocalSleepPlayback.State.PLAYING || state == LocalSleepPlayback.State.PREPARING
    var minutes by rememberSaveable { mutableIntStateOf(30) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    Panel {
        Label(stringResource(R.string.baseus_sleep_player_title))
        Text(stringResource(R.string.baseus_sleep_player_about), style = Look.type.small, color = Look.colors.secondaryText)
        if (busy) {
            val label = if (state == LocalSleepPlayback.State.PREPARING) R.string.baseus_sleep_player_loading else R.string.baseus_sleep_player_playing
            Text(stringResource(label))
            AppButton(stringResource(R.string.baseus_sleep_player_stop), { LocalSleepPlayback.stop(context) }, Modifier.fillMaxWidth())
        } else {
            AppButton(stringResource(R.string.sleep_upload_pick), selection.choose, Modifier.fillMaxWidth())
            selection.name?.let { Text(it) }
            ValueRow(stringResource(R.string.baseus_sleep_player_timer), sleepTimerName(minutes), { pickingTime = true })
            AppButton(
                stringResource(R.string.baseus_sleep_player_play),
                { selection.file?.let { LocalSleepPlayback.play(context, it, minutes) } },
                Modifier.fillMaxWidth(),
                enabled = selection.file != null,
            )
            if (state == LocalSleepPlayback.State.ERROR) {
                Text(stringResource(R.string.baseus_sleep_player_error), color = Look.colors.destructive)
            }
        }
    }
    if (pickingTime) PickerDialog(
        stringResource(R.string.baseus_sleep_player_timer), LocalSleepPlayback.TIMER_OPTIONS, minutes,
        { sleepTimerName(it) }, { minutes = it }, { pickingTime = false },
    )
}

@Composable
private fun sleepTimerName(minutes: Int): String =
    if (minutes == 0) stringResource(R.string.action_off) else stringResource(R.string.jb_fixed_min, minutes)
