package io.github.omegadestroyer.pairfree


import io.github.omegadestroyer.pairfree.protocol.UnlistedReport
import android.bluetooth.BluetoothDevice
import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import io.github.omegadestroyer.pairfree.bluetooth.AudioLinks
import io.github.omegadestroyer.pairfree.brands.Brands
import io.github.omegadestroyer.pairfree.bluetooth.AndroidTransport
import io.github.omegadestroyer.pairfree.bluetooth.EarbudsConnection
import io.github.omegadestroyer.pairfree.bluetooth.androidPlatform
import io.github.omegadestroyer.pairfree.bluetooth.LinkStatus
import io.github.omegadestroyer.pairfree.bluetooth.Bond
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.bluetooth.isLeSide
import io.github.omegadestroyer.pairfree.bluetooth.withoutLeTwins
import io.github.omegadestroyer.pairfree.eq.EqOpener
import io.github.omegadestroyer.pairfree.eq.PrefsTextStore
import io.github.omegadestroyer.pairfree.eq.Equalizer
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Kind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import io.github.omegadestroyer.pairfree.widget.PairFreeWidget
import io.github.omegadestroyer.pairfree.widget.WidgetBattery
import io.github.omegadestroyer.pairfree.widget.WidgetCache
import io.github.omegadestroyer.pairfree.widget.WidgetNoise
import io.github.omegadestroyer.pairfree.widget.WidgetToggles
import io.github.omegadestroyer.pairfree.brands.modelOf
import io.github.omegadestroyer.pairfree.protocol.offers
import io.github.omegadestroyer.pairfree.protocol.widget.ToggleKeys
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import io.github.omegadestroyer.pairfree.bluetooth.AdvertScanner
import io.github.omegadestroyer.pairfree.bluetooth.UsbDongles
import io.github.omegadestroyer.pairfree.protocol.AdvertPlacement
import io.github.omegadestroyer.pairfree.protocol.AdvertScanSummary
import io.github.omegadestroyer.pairfree.protocol.Maker
import java.util.TimeZone

/** The app process; it holds the [Hub] the screens and the status notification share. */
class PairFreeApplication : Application() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Languages.wrap(base))

    val hub: Hub by lazy { Hub(this) }

    override fun onCreate() {
        super.onCreate()
        CrashRecord.install(this)
    }

    /** Dark mode or the wallpaper changed: a look that follows the phone's colours gets its widgets drawn again (widget/WidgetLook.kt). */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        io.github.omegadestroyer.pairfree.widget.PairFreeWidget.refreshAll(this)
    }
}

/** What the home screen widget follows: the channel, the earbuds' state and rows, and the EQ. */
private data class WidgetInputs(
    val status: LinkStatus,
    val state: EarbudState,
    val groups: List<io.github.omegadestroyer.pairfree.protocol.SettingGroup>,
    val eq: io.github.omegadestroyer.pairfree.eq.EqState?,
)

/** The state values the widget cache and its switches read; battery and other updates must not redraw it ([WidgetBattery] has its own way). */
private val WIDGET_COMMANDS: Set<Command> = buildSet {
    add(Command.FIRMWARE_VERSION)
    add(Command.BATTERY_RIGHT)
    add(Command.ANC_MODE)
    add(Command.ANC_LEVEL)
    add(Command.TRANSPARENCY_LEVEL)
    addAll(Command.entries.filter { it.kind == Kind.SWITCH })
}

/** Of the battery only whether there is a right one, which tells earbuds from headphones. */
private fun EarbudState.forWidgets(): EarbudState =
    copy(values = values.filterKeys { it in WIDGET_COMMANDS }.mapValues { (command, value) -> if (command == Command.BATTERY_RIGHT) Value.Number(null) else value })

/** The process's [Hub]. */
val Context.hub: Hub get() = (applicationContext as PairFreeApplication).hub

/**
 * What outlives the screens: the connection to the earbuds, the EQ this phone keeps for them,
 * and the notes of when PairFree's own channel was open. The screens and the status
 * notification share them. The channel stays open while either needs it and closes when
 * neither does (docs/DESIGN.md, Notification).
 */
class Hub(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val prefs: SharedPreferences = app.getSharedPreferences("pairfree", Context.MODE_PRIVATE)
    val adapter: BluetoothAdapter? = app.getSystemService(BluetoothManager::class.java)?.adapter

    /** Debug builds log every frame to Logcat under the tag `PairFree`; release builds log nothing. */
    val connection = EarbudsConnection(
        scope,
        AndroidTransport(app, adapter),
        androidPlatform(),
        log = if (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { line -> Log.d(LOG_TAG, line) } else null,
        assistantIsGoogle = ::assistantIsGoogle,
    )

    /**
     * Whether the phone's digital assistant is Google's, as Samsung's plugin decides it for the Buds4
     * family's touch-and-hold option. Android may not let an app read the setting; Google is then assumed.
     */
    private fun assistantIsGoogle(): Boolean = try {
        val assistant = Settings.Secure.getString(app.contentResolver, "assistant").orEmpty()
        assistant.isEmpty() || assistant.substringBefore('/') == GOOGLE_ASSISTANT
    } catch (_: SecurityException) {
        true
    }

    /** Whether paired earbuds are connected to the phone for sound, for the status notification. */
    val audio = AudioLinks(app, adapter)

    /** The USB dongles plugged into the phone; the screens list them beside [pairedEarbuds]. */
    val dongles = UsbDongles(app)

    /** EQ profiles and the current EQ, kept on the phone; changes go out over [connection]. */
    init { io.github.omegadestroyer.pairfree.brands.WmKeys.store = PrefsTextStore(prefs) }
    init { io.github.omegadestroyer.pairfree.brands.WalkersPresets.store = PrefsTextStore(prefs) }
    init { io.github.omegadestroyer.pairfree.brands.HonorStrengths.store = PrefsTextStore(prefs) }
    init { io.github.omegadestroyer.pairfree.brands.BaseusSpec.store = PrefsTextStore(prefs) }
    init { io.github.omegadestroyer.pairfree.brands.DenonKeys.store = PrefsTextStore(prefs) }
    val equalizer = Equalizer(PrefsTextStore(prefs), scope, { frames -> connection.sendEq(frames) }, { app.getString(R.string.eq_imported_name) })

    /** Opens [equalizer] for the connected earbuds of any brand; the Sound tab and the home screen widget share it. */
    val eqOpener = EqOpener(connection, equalizer, scope)

    private var screensVisible = false
    private var notificationHolds = false
    private var widgetHolds = false

    /** The screens are on view, or not: they need the channel only while they are. */
    fun screens(visible: Boolean) {
        screensVisible = visible
        releaseIfUnused()
    }

    /** The status notification holds the channel, or lets it go. */
    fun notification(holds: Boolean) {
        notificationHolds = holds
        releaseIfUnused()
    }

    /** The home screen widget holds the channel while it applies a tap, or lets it go. */
    fun widget(holds: Boolean) {
        widgetHolds = holds
        releaseIfUnused()
    }

    private fun releaseIfUnused() {
        if (!screensVisible && !notificationHolds && !widgetHolds) connection.disconnect()
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /**
     * Paired earbuds PairFree can control, of every brand. Only earbuds the app can control, not every
     * bonded audio device; the AUDIO_VIDEO class also drops watches. The brand comes from [Identify]
     * (a brand's own service, else a brand word in the name, else an exact model name; data/identify.json),
     * then that brand's code picks the model and service (each brand's PROTOCOL.md). Empty without the
     * permission or with Bluetooth off.
     */
    @SuppressLint("MissingPermission") // checked first
    fun pairedEarbuds(): List<Paired> {
        if (!hasPermission() || adapter?.isEnabled != true) return emptyList()
        return adapter.bondedDevices
            .mapNotNull { d -> listing(d).first?.let { Bond(it, isLeSide(d.type == BluetoothDevice.DEVICE_TYPE_LE, d.uuids.orEmpty().map { u -> u.uuid.toString() })) } }
            .withoutLeTwins()
            .sortedBy { it.shownName }
    }

    /**
     * Devices a scan placed (docs/DESIGN.md, Finding the earbuds, "Renamed earbuds"): per address the brand and the model's name, kept
     * so later launches list them without scanning. Only a placement the user asked for is stored.
     */
    private fun placedOf(address: String): AdvertPlacement? = try {
        JSONObject(prefs.getString(KEY_PLACED, "{}")).optJSONObject(address.uppercase())
            ?.let { o -> Maker.entries.firstOrNull { it.name == o.getString("maker") }?.let { AdvertPlacement(it, o.getString("name")) } }
    } catch (_: JSONException) {
        null
    }

    private fun storePlaced(placed: Map<String, AdvertPlacement>) {
        val all = try {
            JSONObject(prefs.getString(KEY_PLACED, "{}"))
        } catch (_: JSONException) {
            JSONObject()
        }
        for ((address, p) in placed) all.put(address.uppercase(), JSONObject().put("maker", p.maker.name).put("name", p.name))
        prefs.edit { putString(KEY_PLACED, all.toString()) }
    }

    /** The last scan for renamed earbuds, summarised without addresses for the report; null before one ran. */
    var lastScan: AdvertScanSummary? = null
        private set

    /**
     * Scans for the adverts of the unlisted paired devices' brands and places each device an advert names; the result is stored. Needs
     * BLUETOOTH_SCAN, which the caller asked for. Returns how many devices were placed, or null when the scan could not run.
     */
    @SuppressLint("MissingPermission") // the caller checked both
    suspend fun scanForRenamed(): Int? {
        if (!hasPermission() || adapter?.isEnabled != true) return null
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) return null
        val unplaced = unlistedDevices().filter { it.verdict == NO_BRAND }.map { it.device.address }
        if (unplaced.isEmpty()) return 0
        val rules = Brands.ALL.mapNotNull { it.placeByAdvert }
        val log = if (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { line: String -> Log.d(LOG_TAG, line); Unit } else null
        val outcome = AdvertScanner(adapter, log).scan(rules, unplaced) ?: return null
        lastScan = outcome.summary
        storePlaced(outcome.placed)
        return outcome.placed.size
    }

    /** A paired device PairFree does not list, as the connect screen offers it and as Android describes it (issues #95 and #103). */
    data class Unlisted(val shownName: String, val device: UnlistedReport.Device, val verdict: String)

    @SuppressLint("MissingPermission") // checked first
    fun unlistedDevices(): List<Unlisted> {
        if (!hasPermission() || adapter?.isEnabled != true) return emptyList()
        return adapter.bondedDevices
            .mapNotNull { d ->
                val (paired, verdict) = listing(d)
                if (paired != null) return@mapNotNull null
                val type = when (d.type) {
                    BluetoothDevice.DEVICE_TYPE_CLASSIC -> "classic"
                    BluetoothDevice.DEVICE_TYPE_LE -> "LE"
                    BluetoothDevice.DEVICE_TYPE_DUAL -> "classic and LE"
                    else -> "unknown"
                }
                Unlisted(
                    d.alias?.takeIf { it.isNotBlank() } ?: d.name ?: d.address,
                    UnlistedReport.Device(
                        d.name, d.address, d.bluetoothClass?.majorDeviceClass, d.bluetoothClass?.deviceClass, type,
                        d.uuids.orEmpty().map { it.uuid.toString() },
                    ),
                    verdict,
                )
            }
            .sortedBy { it.shownName }
    }

    /** Android's major device class as a word, for the report of an unlisted device. */
    private fun classWord(major: Int?): String = when (major) {
        0x0100 -> "computer"
        0x0200 -> "phone"
        0x0300 -> "networking device"
        0x0500 -> "peripheral"
        0x0600 -> "imaging device"
        0x0700 -> "wearable"
        0x0800 -> "toy"
        0x0900 -> "health device"
        else -> "another kind of device"
    }

    /** [d] as earbuds PairFree can control, or else why it is not one (in English, for the report). */
    @SuppressLint("MissingPermission") // the callers checked
    private fun listing(d: BluetoothDevice): Pair<Paired?, String> {
        val name = d.name ?: d.address
        val uuids = d.uuids.orEmpty().map { it.uuid.toString() }
        // The brand first (Identify, data/identify.json), then that brand's own code picks the model and the
        // service to open ([io.github.omegadestroyer.pairfree.brands.BrandSpec.paired]); a brand's earbuds it cannot
        // control (Sony's LE side, 1MORE's Tuya models, EarFun's on other chips) drop out there.
        val spec = Identify.maker(name, uuids)?.let { Brands[it] } ?: return listPlaced(d, uuids)
        val major = d.bluetoothClass?.majorDeviceClass
        val brand = spec.brand.name.lowercase()
        if (!spec.listedForClass(major)) return null to "taken for $brand, but Android classes it as 0x%04x (${classWord(major)}), not as audio".format(major ?: 0)
        val paired = spec.paired(d.address, name, uuids) ?: return null to "taken for $brand, but PairFree cannot control this one"
        return paired.copy(alias = d.alias?.takeIf { it.isNotBlank() && it != name }) to ""
    }

    /**
     * A device its name and services do not place, placed earlier by a scan of the brands' adverts: its own name is replaced by the model's, which
     * the brand's code reads, and what Android shows for it (the name the user gave) is kept as the alias. Else it is not listed.
     */
    @SuppressLint("MissingPermission") // the callers checked
    private fun listPlaced(d: BluetoothDevice, uuids: List<String>): Pair<Paired?, String> {
        val placed = placedOf(d.address) ?: return null to NO_BRAND
        val spec = Brands[placed.maker]
        val major = d.bluetoothClass?.majorDeviceClass
        if (!spec.listedForClass(major)) return null to "placed as ${placed.maker.name.lowercase()} by a scan, but Android classes it as 0x%04x, not as audio".format(major ?: 0)
        val paired = spec.paired(d.address, placed.name, uuids) ?: return null to "placed as ${placed.maker.name.lowercase()} by a scan, but PairFree cannot control this one"
        return paired.copy(alias = (d.alias ?: d.name)?.takeIf { it.isNotBlank() && it != placed.name }) to ""
    }

    /** When the current channel opened, on [snoopClockMs]; null while none is open. */
    private var openSince: Long? = null

    /** Now, as a snoop log counts it: local wall-clock time read as UTC (SnoopScanner.Found). */
    fun snoopClockMs(): Long {
        val now = System.currentTimeMillis()
        return now + TimeZone.getDefault().getOffset(now)
    }

    /** PairFree's own channel sessions of the last days, the open one included, widened by [OWN_MARGIN_MS]. */
    fun ownSessions(): List<LongRange> {
        val open = openSince?.let { listOf(it..snoopClockMs()) }.orEmpty()
        return (storedSessions() + open).map { (it.first - OWN_MARGIN_MS)..(it.last + OWN_MARGIN_MS) }
    }

    private fun storedSessions(): List<LongRange> = try {
        val a = JSONArray(prefs.getString(KEY_OWN_SESSIONS, "[]"))
        List(a.length()) { a.getJSONArray(it).let { s -> s.getLong(0)..s.getLong(1) } }
    } catch (_: JSONException) {
        emptyList()
    }

    private fun storeOwnSession(start: Long, end: Long) {
        val keep = storedSessions().filter { it.last > end - OWN_SESSIONS_KEPT_MS } + listOf(start..end)
        val a = JSONArray()
        for (s in keep.takeLast(MAX_OWN_SESSIONS)) a.put(JSONArray().put(s.first).put(s.last))
        prefs.edit { putString(KEY_OWN_SESSIONS, a.toString()) }
    }

    init {
        // SoundPEATS earbuds cannot report their EQ, so each newly opened channel gets this phone's back.
        // It also notes when its channel is open, so a recording can leave out what it sent itself.
        scope.launch {
            connection.status.collect {
                if (it is LinkStatus.Connected) {
                    equalizer.channelOpened(it.device.address)
                    if (openSince == null) openSince = snoopClockMs()
                } else {
                    openSince?.let { start -> storeOwnSession(start, snoopClockMs()) }
                    openSince = null
                }
            }
        }
    }

    init {
        // The home screen widget follows the earbuds and their state, and remembers what connected earbuds show that the tables
        // do not give (docs/DESIGN.md, Widget).
        scope.launch {
            combine(connection.status, connection.state, connection.settings, equalizer.state) { status, state, groups, eq ->
                WidgetInputs(status, state.forWidgets(), groups, eq)
            }.distinctUntilChanged().collect { (status, state, groups, eq) ->
                if (status is LinkStatus.Connected) {
                    val device = status.device
                    WidgetCache.record(prefs, device, state, eq.takeIf { equalizer.openFor == device.address })
                    WidgetNoise.record(prefs, device.address, state, groups)
                    val model = modelOf(device, state)
                    WidgetToggles.record(prefs, device.address, ToggleKeys.offered(state, groups) { state.offers(it, model) })
                }
                PairFreeWidget.requestRefresh(app, scope)
            }
        }
        scope.launch {
            combine(connection.status, connection.state) { status, state -> (status as? LinkStatus.Connected)?.device?.address to state }.collect { (address, state) ->
                if (address != null && WidgetBattery.record(prefs, address, state) && PairFreeWidget.showsBattery(app, prefs)) PairFreeWidget.requestRefresh(app, scope)
            }
        }
    }

    companion object {
        const val LOG_TAG = "PairFree"
        private const val GOOGLE_ASSISTANT = "com.google.android.googlequicksearchbox"
        private const val KEY_OWN_SESSIONS = "own_sessions"
        private const val KEY_PLACED = "placed_by_advert"
        private const val NO_BRAND = "no brand recognised from its name or services"

        /** Frames this close to PairFree's own session count as its own. */
        private const val OWN_MARGIN_MS = 1_500L
        private const val OWN_SESSIONS_KEPT_MS = 7L * 24 * 60 * 60 * 1000
        private const val MAX_OWN_SESSIONS = 200
    }
}
