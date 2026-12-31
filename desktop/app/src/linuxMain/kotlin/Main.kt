@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.coroutines.DelicateCoroutinesApi::class,
    kotlinx.coroutines.ExperimentalCoroutinesApi::class,
)

package io.github.omegadestroyer.pairfree.app

import io.github.omegadestroyer.pairfree.bluetooth.EarbudsConnection
import io.github.omegadestroyer.pairfree.bluetooth.LinkStatus
import io.github.omegadestroyer.pairfree.brands.modelOf
import io.github.omegadestroyer.pairfree.eq.EqOpener
import io.github.omegadestroyer.pairfree.eq.Equalizer
import io.github.omegadestroyer.pairfree.linux.LinuxTransport
import io.github.omegadestroyer.pairfree.linux.linuxSystemColors
import io.github.omegadestroyer.pairfree.linux.runAppWindow
import io.github.omegadestroyer.pairfree.shell.DesktopSettings
import io.github.omegadestroyer.pairfree.shell.DesktopStrings
import io.github.omegadestroyer.pairfree.ui.DesktopApp
import kotlinx.cinterop.toKString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.io.IOException
import kotlinx.io.files.Path
import platform.posix.getenv

/** The folder settings live in: XDG_CONFIG_HOME/pairfree or ~/.config/pairfree. */
private fun settingsFolder(): String {
    val home = getenv("XDG_CONFIG_HOME")?.toKString()?.takeIf(String::isNotBlank)
        ?: getenv("HOME")?.toKString()?.takeIf(String::isNotBlank)?.let { "$it/.config" }
        ?: "."
    return "$home/pairfree"
}

fun main(args: Array<String>) {
    io.github.omegadestroyer.pairfree.linux.afterUpdateCleanUp("--restarted" in args)
    val folder = settingsFolder()
    platform.posix.mkdir(folder, 0x1C0u /* 0700 */)
    val settingsPath = Path(folder, DesktopSettings.FILE_NAME)
    val settings = DesktopSettings(settingsPath)
    runAppWindow(settings, settingsPath.toString()) { host, invalidate ->
        // One thread for the connection, as on Android where it is the main thread's: EarbudsConnection and Equalizer are not thread safe.
        val scope = CoroutineScope(newSingleThreadContext("pairfree") + SupervisorJob())
        val transport = LinuxTransport()
        val connection = EarbudsConnection(scope, transport, LinuxTransport.platform)
        io.github.omegadestroyer.pairfree.brands.WmKeys.store = settings
        io.github.omegadestroyer.pairfree.brands.WalkersPresets.store = settings
        io.github.omegadestroyer.pairfree.brands.HonorStrengths.store = settings
        io.github.omegadestroyer.pairfree.brands.BaseusSpec.store = settings
        io.github.omegadestroyer.pairfree.brands.DenonKeys.store = settings
        val equalizer = Equalizer(settings, scope, { frames -> connection.sendEq(frames) }, { DesktopStrings(settings.language).text("eq_imported_name") })
        val opener = EqOpener(connection, equalizer, scope)
        val app = DesktopApp(connection, equalizer, settings, host, ::linuxSystemColors, invalidate) { block -> scope.launch { block() } }
        scope.launch {
            combine(connection.status, connection.state) { s, e -> s to e }.collect { (status, state) ->
                // The equalizer opens for the connected earbuds as Android's screens open it, and a new channel gets the curve this computer last set.
                val device = (status as? LinkStatus.Connected)?.device
                if (device != null) opener.open(device, modelOf(device, state))
                invalidate()
            }
        }
        scope.launch { connection.status.collect { if (it is LinkStatus.Connected) equalizer.channelOpened(it.device.address) } }
        scope.launch { equalizer.state.collect { invalidate() } }
        // Unlock status and confirmed setting changes can arrive without a state or EQ change.
        scope.launch { connection.settings.collect { invalidate() } }
        // BlueZ tells us when a pairing appears, changes or goes away; no ten-second poll. The callback only wakes this reader:
        // it runs in GLib's main loop and must not make a synchronous D-Bus call there.
        val deviceChanges = Channel<Unit>(Channel.CONFLATED)
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            while (true) {
                try {
                    transport.watchDevices { deviceChanges.trySend(Unit) }
                    break
                } catch (_: IOException) {
                    delay(30_000)
                }
            }
        }
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            app.setDevices(transport.devices())
            while (true) {
                deviceChanges.receive()
                app.setDevices(transport.devices())
            }
        }
        app
    }
    if (io.github.omegadestroyer.pairfree.linux.takeRestartAfterUpdate()) {
        io.github.omegadestroyer.pairfree.linux.restartUpdatedProgram()
    }
}
