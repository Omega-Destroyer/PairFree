package io.github.omegadestroyer.pairfree.bluetooth

import io.github.omegadestroyer.pairfree.brands.BrandDriver
import io.github.omegadestroyer.pairfree.brands.Brands
import io.github.omegadestroyer.pairfree.brands.DriverHost
import io.github.omegadestroyer.pairfree.brands.LocalTime
import io.github.omegadestroyer.pairfree.brands.EqEvent
import io.github.omegadestroyer.pairfree.brands.NeedsNewerAndroid
import io.github.omegadestroyer.pairfree.brands.NotFound
import io.github.omegadestroyer.pairfree.brands.NotTalkable
import io.github.omegadestroyer.pairfree.brands.OpenEnv
import io.github.omegadestroyer.pairfree.brands.PlatformInfo
import io.github.omegadestroyer.pairfree.brands.ScanNotAllowed
import io.github.omegadestroyer.pairfree.brands.SoundpeatsDriver
import io.github.omegadestroyer.pairfree.brands.Transport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.ConnectionLog
import io.github.omegadestroyer.pairfree.protocol.ConnectionReport
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Maker
import io.github.omegadestroyer.pairfree.protocol.ReportDetail
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import kotlin.concurrent.Volatile
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.io.IOException
import kotlinx.coroutines.launch

/**
 * A brand PairFree can control: the one list [io.github.omegadestroyer.pairfree.protocol.Identify] tells the paired
 * devices apart by. Each has its own protocol (docs/<brand>/PROTOCOL.md) and its own file in `brands`.
 */
typealias Brand = Maker

/**
 * A pair of earbuds the phone is paired with, as its brand's [io.github.omegadestroyer.pairfree.brands.BrandSpec] made
 * it. [service] is the RFCOMM service UUID to open: null for the standard serial port, which SoundPEATS earbuds use.
 * [model] is what the brand knows the model by before the channel opens: the Soundcore model number, the Galaxy Buds
 * model number, the Sony or JBL model's name, the Nothing model's product id, the Pixel Buds model's device type (for
 * Pixel Buds [service] also picks the transport), the 1MORE or EarFun model's name.
 */
data class Paired(
    val address: String,
    val name: String,
    val brand: Brand = Brand.SOUNDPEATS,
    val service: String? = null,
    val model: String? = null,
    /** The model id Galaxy Buds2 and later publish in their service list, when it was there (for the device report). */
    val modelId: Int? = null,
    /** The brand the earbuds are sold as, when another brand's protocol runs them (SOUNDPEATS' QCY-built Capsule3 Pro). */
    val soldAs: Brand? = null,
    /** The control channel is on a USB cable. [address] is then an opaque local device key. */
    val wired: Boolean = false,
    /** The name the user gave the device in Android's Bluetooth settings, when it differs from [name] (issue #95). */
    val alias: String? = null,
) {
    /** What the screens call the device. Identification and reports keep [name], the device's own. */
    val shownName: String get() = alias ?: name
}

sealed interface LinkStatus {
    data object Idle : LinkStatus
    data class Connecting(val device: Paired) : LinkStatus
    data class Connected(val device: Paired) : LinkStatus

    /** The channel closed after being open; trying again, with the last state kept. */
    data class Reconnecting(val device: Paired) : LinkStatus
    /** [attempt] is what PairFree tried, for the connection report the user can copy (issue #3). */
    data class Failed(val device: Paired, val reason: Reason, val attempt: ConnectionReport.Attempt? = null) : LinkStatus

    /**
     * [NO_SCAN_PERMISSION]: JBL earbuds that did not answer on their classic address, or QCY earbuds, which
     * PairFree may not scan for. [NEEDS_NEWER_ANDROID]: AirPods whose channel this phone's Bluetooth stack
     * refuses ([AppleSupport]). [NOT_FOUND]: QCY earbuds whose advert a scan did not find.
     */
    enum class Reason { BLUETOOTH_OFF, COULD_NOT_OPEN, LOST, NO_PERMISSION, NO_SCAN_PERMISSION, NEEDS_NEWER_ANDROID, HIDDEN_BY_ANDROID, NOT_FOUND }
}

/**
 * One control connection to one pair of earbuds, of any brand. It opens the channel the way the brand's
 * [io.github.omegadestroyer.pairfree.brands.BrandSpec] says, keeps it open (a drop is followed by a few retries, with the
 * last state kept on screen), and hands it to the brand's [BrandDriver], which speaks the brand's protocol and turns
 * what the earbuds say into [state] and [settings]. Nothing here knows any one brand: the brands are in the `brands`
 * package. Nor any one system: [transport] is its Bluetooth and [platform] what the reports say about it. [log], when
 * set, gets a line for every frame and for the channel opening and closing.
 */
class EarbudsConnection(
    private val scope: CoroutineScope,
    private val transport: Transport,
    /** The system PairFree runs on, for the brands and the reports. */
    val platform: PlatformInfo,
    private val log: ((String) -> Unit)? = null,
    private val assistantIsGoogle: () -> Boolean = { true },
) {
    private val _status = MutableStateFlow<LinkStatus>(LinkStatus.Idle)
    val status: StateFlow<LinkStatus> = _status.asStateFlow()

    private val _state = MutableStateFlow(EarbudState())
    val state: StateFlow<EarbudState> = _state.asStateFlow()

    private val _settings = MutableStateFlow<List<SettingGroup>>(emptyList())

    /** Settings beyond the shared ones, as generic rows for the screens; empty for brands without them. */
    val settings: StateFlow<List<SettingGroup>> = _settings.asStateFlow()

    private val _extra = MutableStateFlow<Any?>(null)

    /** Something of the brand's own for a screen of its own: Soundcore earbuds' last state, which their touch controls are read from. */
    val extra: StateFlow<Any?> = _extra.asStateFlow()

    private val _eqEvents = MutableSharedFlow<EqEvent>(extraBufferCapacity = 64)

    /** What the earbuds said about their EQ, as it changes; the Sound tab's opener follows it. */
    val eqEvents: SharedFlow<EqEvent> = _eqEvents.asSharedFlow()

    // All of this is touched only from the scope's (main) thread.
    private var session: CoroutineScope? = null   // everything one connection runs; cancelled on disconnect
    private var link: ControlLink? = null
    private var attempt: Any? = null      // the current connection attempt; null after disconnect()

    /** The brand's side of the current connection; null while there is none. */
    var driver: BrandDriver? = null
        private set

    // What the current attempt tried, for the connection report: the steps from [note], timed from [startedAt],
    // and the device it is for. The links' own lines count only while a channel is opening ([opening]).
    // The links add their lines from their own threads, so the list is replaced whole each time.
    private val steps = MutableStateFlow<List<String>>(emptyList())
    @Volatile private var startedAt: TimeMark = TimeSource.Monotonic.markNow()
    @Volatile private var opening = false

    // What the links and the conversation said, kept after opening so a device report can show why a channel stayed
    // silent (a release build has no logcat). Messages are kept as their direction and time only ([ConnectionLog]).
    // The links write from their own threads, so the log is replaced whole each time.
    private val diagnostics = MutableStateFlow(ConnectionLog())

    private fun record(line: String) {
        log?.invoke(line)
        val ms = startedAt.elapsedNow().inWholeMilliseconds
        diagnostics.update { it.add(ms, line) }
    }

    private fun note(step: String) {
        val line = "+${startedAt.elapsedNow().inWholeMilliseconds} $step"
        steps.update { it + line }
    }

    /** The last lines of the link and conversation for a device report, as [detail] allows; empty before a connection. */
    fun diagnosticsReport(detail: ReportDetail): String {
        val lines = diagnostics.value.lines(detail, MAX_REPORT_LINES)
        if (lines.isEmpty()) return ""
        return buildString {
            appendLine()
            appendLine("Connection log (last ${lines.size} lines, milliseconds since the attempt began; no message contents):")
            lines.forEach { appendLine("  $it") }
        }
    }

    /** What a driver may use of this connection. */
    private val host = object : DriverHost {
        override val log: ((String) -> Unit)? get() = this@EarbudsConnection::record
        override val state: MutableStateFlow<EarbudState> get() = _state
        override val settings: MutableStateFlow<List<SettingGroup>> get() = _settings
        override val extra: MutableStateFlow<Any?> get() = _extra
        override val connected: Boolean get() = _status.value is LinkStatus.Connected
        override val link: ControlLink? get() = this@EarbudsConnection.link
        override fun launch(block: suspend CoroutineScope.() -> Unit): Job? = session?.launch(block = block)
        override fun eq(event: EqEvent) {
            _eqEvents.tryEmit(event)
        }
        override fun assistantIsGoogle(): Boolean = this@EarbudsConnection.assistantIsGoogle()
        override fun localTime(): LocalTime? = transport.localTime()
        override val platform: PlatformInfo get() = this@EarbudsConnection.platform
        override val transport: Transport get() = this@EarbudsConnection.transport
    }

    /** What opening a channel may use of this connection. */
    private val env = object : OpenEnv {
        override val transport: Transport get() = this@EarbudsConnection.transport
        override val log: ((String) -> Unit)? get() = this@EarbudsConnection::record

        /** [record], and while a channel opens, the links' lines as steps of the failure report too. */
        override val linkLog: (String) -> Unit = { line ->
            this@EarbudsConnection.record(line)
            if (opening) this@EarbudsConnection.note(line)
        }
        override fun note(step: String) = this@EarbudsConnection.note(step)
        override fun <L : ControlLink> hold(link: L): L = link.also { this@EarbudsConnection.link = it }
    }

    /** The last raw reply to each of SOUNDPEATS' GETs, for the device report and a recording's own reads. Empty for other brands. */
    val lastReplies: Map<Command, ByteArray> get() = (driver as? SoundpeatsDriver)?.replies ?: emptyMap()

    /** Opens the control channel to [device]. On Android the caller holds the Bluetooth permission. */
    fun connect(device: Paired) {
        disconnect()
        _state.value = EarbudState()
        _settings.value = emptyList()
        _extra.value = null
        if (!device.wired && !transport.isOn) {
            _status.value = LinkStatus.Failed(device, LinkStatus.Reason.BLUETOOTH_OFF)
            return
        }
        val token = Any()
        attempt = token
        steps.value = emptyList()
        diagnostics.value = ConnectionLog()
        startedAt = TimeSource.Monotonic.markNow()
        val spec = Brands[device.brand]
        val driver = spec.driver(device, host)
        this.driver = driver
        _status.value = LinkStatus.Connecting(device)
        val s = CoroutineScope(scope.coroutineContext + Job(scope.coroutineContext[Job]))
        session = s
        s.launch {
            // Once the channel has been open, a drop is followed by a few retries: the H3
            // restarts its Bluetooth link after an LDAC or two-devices change
            // (docs/soundpeats/PROTOCOL.md section 11). The last state stays on screen meanwhile.
            var everOpen = false
            var retries = 0
            while (true) {
                opening = true
                val opened = try {
                    // Each link is [link] while it opens, so [disconnect] can abort it.
                    spec.open(env, device, driver)
                } catch (_: ScanNotAllowed) {
                    note("stopped: no permission to scan for it")
                    fail(token, device, LinkStatus.Reason.NO_SCAN_PERMISSION)
                    return@launch
                } catch (_: NotFound) {
                    note("stopped: the scan did not find its advert")
                    fail(token, device, LinkStatus.Reason.NOT_FOUND)
                    return@launch
                } catch (e: IOException) {
                    log?.invoke("could not open: ${e.message}")
                    note("failed: ${ConnectionReport.describe(e)}")
                    if (transport.hiddenBySystem(e) && !everOpen) {
                        fail(token, device, LinkStatus.Reason.HIDDEN_BY_ANDROID)
                        return@launch
                    }
                    if (e is NeedsNewerAndroid && !everOpen) {
                        fail(token, device, LinkStatus.Reason.NEEDS_NEWER_ANDROID)
                        return@launch
                    }
                    if (everOpen && retries < RECONNECT_DELAYS_MS.size) {
                        delay(RECONNECT_DELAYS_MS[retries++])
                        continue
                    }
                    fail(token, device, if (everOpen) LinkStatus.Reason.LOST else LinkStatus.Reason.COULD_NOT_OPEN)
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RuntimeException) {
                    if (transport.notPermitted(e)) {
                        note("failed: ${ConnectionReport.describe(e)}")
                        fail(token, device, LinkStatus.Reason.NO_PERMISSION)
                        return@launch
                    }
                    // A fault in one brand's opening is a channel that did not open, not a crash.
                    log?.invoke("could not open: $e")
                    note("failed: ${ConnectionReport.describe(e)}")
                    fail(token, device, if (everOpen) LinkStatus.Reason.LOST else LinkStatus.Reason.COULD_NOT_OPEN)
                    return@launch
                } finally {
                    opening = false
                }
                everOpen = true
                _status.value = LinkStatus.Connected(device)
                log?.invoke("open")
                note("open")
                val openedAt = TimeSource.Monotonic.markNow()
                var notTalkable = false
                try {
                    try {
                        driver.serve(opened)
                    } catch (e: NotTalkable) {
                        notTalkable = true
                        note("stopped: no talk for this model or firmware")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: RuntimeException) {
                        // A fault in one brand's driver ends this channel, which is then opened again; it never ends the app.
                        log?.invoke("stopped: $e")
                        note("stopped: ${ConnectionReport.describe(e)}")
                    }
                } finally {
                    // Always, even on cancellation: a channel [driver.serve] never got to close itself must not leak.
                    opened.close()
                }
                log?.invoke("closed")
                note("closed after ${openedAt.elapsedNow().inWholeSeconds} s" + (opened.traffic?.let { " ($it)" } ?: ""))
                if (notTalkable) {
                    // The channel opened fine; this device or firmware is simply not one the driver can talk to. Failing
                    // once with a clear reason, not retrying the open as if the earbuds themselves had dropped the link.
                    fail(token, device, LinkStatus.Reason.COULD_NOT_OPEN)
                    return@launch
                }
                // A channel that keeps closing straight away does not earn fresh retries.
                if (openedAt.elapsedNow().inWholeMilliseconds >= STABLE_MS) retries = 0
                if (attempt !== token) return@launch
                if (retries >= RECONNECT_DELAYS_MS.size) {
                    fail(token, device, LinkStatus.Reason.LOST)
                    return@launch
                }
                _status.value = LinkStatus.Reconnecting(device)
                delay(RECONNECT_DELAYS_MS[retries++])
            }
        }
    }

    /** True once a channel has opened and not yet failed or disconnected; a dead driver takes no more calls. */
    private val connected: Boolean get() = _status.value.let { it is LinkStatus.Connected || it is LinkStatus.Reconnecting }

    /** Changes one of the [settings]: it shows at once, and the earbuds' acknowledgement or next state confirms it. */
    fun changeSetting(change: SettingChange) {
        if (!connected) return
        driver?.changeSetting(change)
    }

    /**
     * Sets one of the shared settings. The change shows at once, and the earbuds' answer or a read-back
     * [READ_BACK_MS] later replaces the guess (docs/DESIGN.md); how it goes out is the brand's driver's.
     */
    fun set(command: Command, vararg payload: Int) {
        if (!connected) return
        driver?.set(command, payload)
    }

    /** Sends one EQ write, built by the Sound tab's target for these earbuds, as their brand sends it. */
    fun sendEq(frames: List<ByteArray>) {
        if (!connected) return
        driver?.sendEq(frames)
    }

    /** Starts the ear tip fit test where the earbuds have one; the result arrives in [state]. */
    fun startFitTest(keepAnc: Boolean) {
        if (!connected) return
        driver?.startFitTest(keepAnc)
    }

    /** Factory reset. Call only from a confirmation the user has just accepted on screen. */
    fun factoryResetConfirmedByUser() {
        if (!connected) return
        driver?.factoryResetConfirmedByUser()
    }

    /** Closes the channel. Safe to call at any time, including while connecting. */
    fun disconnect() {
        attempt = null
        link?.close()             // unblocks a pending connect or read
        link = null
        driver = null
        session?.cancel()
        session = null
        _status.value = LinkStatus.Idle
    }

    /** Reports a failure of [token]'s attempt, unless [disconnect] or a newer attempt replaced it. */
    private fun fail(token: Any, device: Paired, reason: LinkStatus.Reason) {
        if (attempt !== token) return
        attempt = null
        link?.close()
        link = null
        driver = null
        _status.value = LinkStatus.Failed(device, reason, attemptReport(device, reason))
    }

    /** What the failed attempt tried, with the facts that tell one phone and device from another (no serial, no full address). */
    private fun attemptReport(device: Paired, reason: LinkStatus.Reason): ConnectionReport.Attempt {
        val facts = listOf(
            "Brand" to device.brand.name.lowercase(),
            "Model" to (device.model ?: "not known before the channel opens"),
            "Service" to (device.service ?: "the brand's default"),
            "Failure" to reason.name.lowercase().replace('_', ' '),
        ) + transport.deviceFacts(device.address) + (platform.hostLabel to platform.host)
        return ConnectionReport.Attempt(device.name, facts, steps.value)
    }

    companion object {
        /** How often the brands that poll read the battery again. */
        const val BATTERY_POLL_MS = 30_000L

        /** The H3 sends the new state about 2 s after a SET (docs/soundpeats/PROTOCOL.md section 11). */
        const val READ_BACK_MS = 3_000L

        /** Waits before each try to reopen a channel that closed. The H3 took about 2 s to take one again. */
        val RECONNECT_DELAYS_MS = longArrayOf(1_000, 2_000, 3_000, 5_000, 8_000)

        /** A channel open this long counts as working, so the retries start over when it closes. */
        const val STABLE_MS = 10_000L

        /** The H3 confirms ANC off about 1.7 s after the SET; wait at most this long. */
        const val ANC_CONFIRM_MS = 5_000L

        /** Then this long before the fit test: started 0.3 s after, it failed; the official app waits about 1 s. */
        const val ANC_SETTLE_MS = 1_500L

        /** How long turning ANC off usually takes before the test starts, for the progress bar. */
        const val ANC_OFF_TYPICAL_MS = 3_200L

        /** Longest wait for a fit result before noise control goes back on regardless. */
        const val FIT_WAIT_MS = 20_000L

        /** How many lines of the connection log a device report shows. */
        const val MAX_REPORT_LINES = 150
    }
}
