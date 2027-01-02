package io.github.omegadestroyer.pairfree.ui

import io.github.omegadestroyer.pairfree.Hub
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.omegadestroyer.pairfree.AppViewModel
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.brands.Brands
import io.github.omegadestroyer.pairfree.bluetooth.LinkStatus
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.capture.Capture
import io.github.omegadestroyer.pairfree.ui.theme.Look

@Composable
fun PairFreeApp(vm: AppViewModel = viewModel()) {
    LifecycleStartEffect(vm) {
        vm.onStart()
        onStopOrDispose { vm.onStop() }
    }
    val hasPermission by vm.hasPermission.collectAsStateWithLifecycle()
    val status by vm.connection.status.collectAsStateWithLifecycle()
    val capture by vm.capture.collectAsStateWithLifecycle()
    val localSleep = rememberLocalSleepSelection()
    Box(
        Modifier
            .fillMaxSize()
            .background(Look.colors.background)
            .safeDrawingPadding(),
    ) {
        val current = status
        // One call site for both, so the open tab survives a reconnect.
        val shown = (current as? LinkStatus.Connected)?.device ?: (current as? LinkStatus.Reconnecting)?.device
        when {
            capture != Capture.Closed -> {
                // Read here, not above: battery updates must not recompose the rest of the app.
                val earbuds by vm.connection.state.collectAsStateWithLifecycle()
                CaptureScreen(capture, vm, earbuds.firmware?.code.takeIf { status is LinkStatus.Connected })
            }
            !hasPermission -> PermissionScreen(vm::onPermissionResult)
            shown != null -> ConnectedScreen(vm, shown, live = current is LinkStatus.Connected, localSleep = localSleep)
            else -> NotConnectedScreen(vm, current)
        }
    }
}

@Composable
private fun PermissionScreen(onResult: (Boolean) -> Unit) {
    var denied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        onResult(granted)
    }
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.permission_title), style = Look.type.title)
        Text(stringResource(R.string.permission_body), color = Look.colors.secondaryText)
        AppButton(
            stringResource(R.string.permission_allow),
            { launcher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
            Modifier.fillMaxWidth(),
            primary = true,
        )
        LanguageButton(Modifier.fillMaxWidth())
        LookButton(Modifier.fillMaxWidth())
        if (denied) {
            Text(stringResource(R.string.permission_denied), color = Look.colors.secondaryText)
            AppButton(
                stringResource(R.string.permission_settings),
                {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                },
                Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NotConnectedScreen(vm: AppViewModel, status: LinkStatus) {
    val paired by vm.paired.collectAsStateWithLifecycle()
    val bluetoothOn by vm.bluetoothOn.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // JBL's LE models may need a scan to be found (docs/jbl/PROTOCOL.md section 3), and QCY's always do
    // (docs/qcy/PROTOCOL.md section 2). The permission is asked for only here, when the user opens one, and
    // connecting goes ahead whatever the answer.
    var opening by remember { mutableStateOf<Paired?>(null) }
    val scan = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        opening?.let(vm::connect)
        opening = null
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Image(
            deviceArtPainter(R.drawable.device_h3_case),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .size(width = 150.dp, height = 120.dp),
        )
        Text(stringResource(R.string.connect_title), style = Look.type.title)
        Text(stringResource(R.string.connect_hint), style = Look.type.small, color = Look.colors.secondaryText)
        failure(status)?.let { message ->
            Panel {
                Text(message, color = Look.colors.destructive)
                // What PairFree tried, for any brand, so a failure can be looked into (issue #3).
                vm.connectionReport()?.let { report ->
                    var copied by remember(status) { mutableStateOf(false) }
                    val label = stringResource(R.string.copy_connection_report)
                    AppButton(
                        label,
                        {
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, report))
                            copied = true
                        },
                        Modifier.fillMaxWidth(),
                    )
                    if (copied) Text(stringResource(R.string.connection_report_copied), style = Look.type.small, color = Look.colors.secondaryText)
                }
            }
        }
        // A USB dongle is listed with Bluetooth off too.
        if (!bluetoothOn) Text(stringResource(R.string.bluetooth_off))
        when {
            paired.isEmpty() -> if (bluetoothOn) Text(stringResource(R.string.no_paired))
            else -> Panel {
                for (device in paired) {
                    PairedRow(device, connecting = (status as? LinkStatus.Connecting)?.device == device) {
                        val needsScan = Brands[device.brand].needsScan(device) &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED
                        if (needsScan) {
                            opening = device
                            scan.launch(Manifest.permission.BLUETOOTH_SCAN)
                        } else {
                            vm.connect(device)
                        }
                    }
                }
            }
        }
        if (bluetoothOn) MissingDevice(vm)
        LanguageButton(Modifier.fillMaxWidth())
        LookButton(Modifier.fillMaxWidth())
        AppButton(
            stringResource(R.string.bluetooth_settings),
            { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(R.string.privacy_line),
            Modifier.fillMaxWidth(),
            style = Look.type.small,
            color = Look.colors.label,
            textAlign = TextAlign.Center,
        )
    }
}

/** For a paired device that is not in the list: the user picks it, and what Android says about it goes on the clipboard (issues #95 and #103). */
@Composable
private fun MissingDevice(vm: AppViewModel) {
    val context = LocalContext.current
    var offered by remember { mutableStateOf<List<Hub.Unlisted>?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    val label = stringResource(R.string.missing_device)
    val copied = stringResource(R.string.missing_device_copied)
    val none = stringResource(R.string.missing_device_none)
    AppButton(
        label,
        {
            val devices = vm.unlistedDevices()
            result = if (devices.isEmpty()) none else null
            offered = devices.takeIf { it.isNotEmpty() }
        },
        Modifier.fillMaxWidth(),
    )
    result?.let { Text(it, style = Look.type.small, color = Look.colors.secondaryText) }
    // A pair whose name tells nothing is placed by the adverts its brand's own app reads (docs/DESIGN.md, Finding the earbuds). The permission is asked for
    // here, when the user chooses to scan, and nowhere else.
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(false) }
    var scanResult by remember { mutableStateOf<String?>(null) }
    val nothingFound = stringResource(R.string.scan_renamed_none)
    val failed = stringResource(R.string.scan_renamed_failed)
    val denied = stringResource(R.string.scan_renamed_denied)
    val found = stringResource(R.string.scan_renamed_found)
    fun run() {
        scanning = true
        scanResult = null
        scope.launch {
            val placed = vm.scanForRenamed()
            scanResult = when {
                placed == null -> failed
                placed == 0 -> nothingFound
                else -> found
            }
            scanning = false
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) run() else scanResult = denied
    }
    Text(stringResource(R.string.scan_renamed_hint), style = Look.type.small, color = Look.colors.secondaryText)
    AppButton(
        stringResource(if (scanning) R.string.scan_renamed_scanning else R.string.scan_renamed),
        {
            if (!scanning) {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED) run()
                else permission.launch(Manifest.permission.BLUETOOTH_SCAN)
            }
        },
        Modifier.fillMaxWidth(),
    )
    scanResult?.let { Text(it, style = Look.type.small, color = Look.colors.secondaryText) }
    offered?.let { devices ->
        PickerDialog(
            title = stringResource(R.string.missing_device_pick),
            options = devices,
            selected = null,
            label = { it.shownName },
            onPick = {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, vm.unlistedReport(it)))
                result = copied
            },
            onDismiss = { offered = null },
        )
    }
}

@Composable
private fun PairedRow(device: Paired, connecting: Boolean, onConnect: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(device.shownName, Modifier.weight(1f), style = Look.type.heading)
        if (connecting) {
            Label(stringResource(R.string.connecting))
        } else {
            AppButton(stringResource(R.string.connect), onConnect)
        }
    }
}

@Composable
private fun failure(status: LinkStatus): String? {
    if (status !is LinkStatus.Failed) return null
    val name = status.device.shownName
    return when (status.reason) {
        LinkStatus.Reason.COULD_NOT_OPEN -> {
            // The brand's own app holds the channel while it is open; AirPods have none on Android to close (issue #3).
            val officialApp = Brands[status.device.soldAs ?: status.device.brand].officialApp
            if (Brands[status.device.brand].officialApp.isEmpty()) stringResource(R.string.failed_could_not_open_airpods, name)
            else stringResource(R.string.failed_could_not_open, name, officialApp)
        }
        LinkStatus.Reason.LOST -> stringResource(R.string.failed_lost, name)
        LinkStatus.Reason.BLUETOOTH_OFF -> stringResource(R.string.failed_bluetooth_off)
        LinkStatus.Reason.NO_PERMISSION -> stringResource(R.string.failed_no_permission)
        LinkStatus.Reason.NO_SCAN_PERMISSION -> stringResource(R.string.failed_no_scan_permission, name)
        LinkStatus.Reason.NEEDS_NEWER_ANDROID -> stringResource(R.string.failed_needs_newer_android, name)
        LinkStatus.Reason.HIDDEN_BY_ANDROID -> stringResource(R.string.failed_hidden_by_android, name)
        LinkStatus.Reason.NOT_FOUND -> stringResource(R.string.failed_not_found, name)
    }
}
