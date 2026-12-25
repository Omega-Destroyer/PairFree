package io.github.omegadestroyer.pairfree.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.status.CompanionLink
import io.github.omegadestroyer.pairfree.ui.theme.Look

/** Android's limit for a device alias, from Samsung's own rename dialog (51 characters; docs/samsung/PROTOCOL.md section 15). */
private const val MAX_ALIAS = 51

/** Whether this Android lets an app name a paired device (`BluetoothDevice.setAlias`, API 31). */
internal fun canRename(device: Paired): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !device.wired

/**
 * Sets the name the phone shows for the paired earbuds, as Android's Bluetooth settings do: only this phone sees it, the earbuds keep their own
 * (owner, 2026-12-02: the alias route, what Samsung's app does on a phone that is not Samsung's). Android allows it to an app linked to the
 * device as its companion ([CompanionLink]) with `BLUETOOTH_CONNECT`. Returns true when Android took it.
 */
@SuppressLint("MissingPermission", "NewApi")
internal fun renameDevice(context: Context, address: String, name: String): Boolean {
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
    return try {
        adapter.getRemoteDevice(address).setAlias(name) == BluetoothStatusCodes.SUCCESS
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}

/** The Device tab's name for the earbuds: what this phone calls them, with a way to change it (issue #100). */
@Composable
internal fun RenameSection(device: Paired, shownName: String, onRenamed: (String) -> Unit) {
    if (!canRename(device)) return
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<String?>(null) }
    val link = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        // The link was just asked for: try the name that waited for it.
        pending?.let { name ->
            pending = null
            if (renameDevice(context, device.address, name)) onRenamed(name) else failed = true
        }
    }
    Panel {
        ValueRow(stringResource(R.string.rename_title), shownName, { failed = false; open = true })
        Text(stringResource(R.string.rename_note), style = Look.type.small, color = Look.colors.secondaryText)
        if (failed) Text(stringResource(R.string.rename_failed), style = Look.type.small, color = Look.colors.secondaryText, modifier = Modifier.fillMaxWidth())
    }
    if (open) {
        TextEntryDialog(
            title = stringResource(R.string.rename_title),
            initial = shownName,
            hint = stringResource(R.string.rename_hint),
            confirm = stringResource(R.string.rename_confirm),
            maxLength = MAX_ALIAS,
            onDone = { name ->
                open = false
                when {
                    renameDevice(context, device.address, name) -> onRenamed(name)
                    !CompanionLink.isAssociated(context, device.address) -> {
                        pending = name
                        CompanionLink.associate(context, device.address, { link.launch(IntentSenderRequest.Builder(it).build()) }) { pending = null; failed = true }
                    }
                    else -> failed = true
                }
            },
            onDismiss = { open = false },
        )
    }
}
