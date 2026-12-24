package io.github.omegadestroyer.pairfree.bluetooth

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresPermission
import io.github.omegadestroyer.pairfree.brands.GattChannel
import io.github.omegadestroyer.pairfree.brands.GattStartupQuery
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * JBL's control channel: Harman's command service over Bluetooth LE GATT (docs/jbl/PROTOCOL.md section
 * 3), or on JBL's Airoha models Airoha's ([AIROHA], section 10). As JBL's app does, it asks for a large
 * MTU, subscribes to the notify characteristic and writes each frame, with a response, to the write
 * characteristic. Each notification is one frame.
 *
 * The earbuds must be paired for audio; PairFree does not bond over LE. [device] is the earbuds' LE
 * side: the classic address itself where they share it, else the device an LE scan found ([JblFinder]).
 */
class GattLink(
    private val context: Context,
    private val device: BluetoothDevice,
    private val log: ((String) -> Unit)? = null,
    /** JBL's protocol 4 security modes 1 and 3 also subscribe the raw characteristic (docs/jbl/PROTOCOL.md section 7). */
    private val rawNotify: Boolean = false,
    /** Mode 3 writes this frame (the host name's checksum) to the raw characteristic before the main subscription. */
    private val rawPreamble: ByteArray? = null,
    /** The service and its characteristics: Harman's, or [AIROHA]'s. */
    private var uuids: Uuids = HARMAN,
    /** Sennheiser's Bluetooth LE bonding (docs/sennheiser/PROTOCOL.md section 6), for a device that is not bonded yet: null for every other brand. */
    private val pairing: Pairing? = null,
    private val startupQuery: GattStartupQuery? = null,
    /** Skullcandy's Qualcomm app's timing and retries ([io.github.omegadestroyer.pairfree.brands.GattSpec.settle]). */
    private val settle: Boolean = false,
    /** Also subscribe and read the standard Battery Level characteristic ([io.github.omegadestroyer.pairfree.brands.GattSpec.batteryLevel]). */
    private val batteryLevel: Boolean = false,
    /** Write without a response ([io.github.omegadestroyer.pairfree.brands.GattSpec.writeNoResponse]). */
    private val writeNoResponse: Boolean = false,
    /** Write with the characteristic's own write type ([io.github.omegadestroyer.pairfree.brands.GattSpec.writeByProperty]). */
    private val writeByProperty: Boolean = false,
    /** The characteristic that says how long one write may be ([io.github.omegadestroyer.pairfree.brands.GattSpec.lengthCharacteristic]). */
    private val lengthCharacteristic: UUID? = null,
    /** How long to wait before asking for the MTU: after link up, or after service discovery when [discoverFirst] is set. */
    private val mtuDelayMs: Long = 0,
    /**
     * Discover the services as soon as the link is up, then ask for the high connection priority and the MTU, as JBL's app does
     * ([io.github.omegadestroyer.pairfree.brands.GattSpec.discoverFirst]); otherwise the MTU first.
     */
    private val discoverFirst: Boolean = false,
    /** Connect on the classic radio ([io.github.omegadestroyer.pairfree.brands.GattSpec.classic]) instead of over Bluetooth LE. */
    private val classic: Boolean = false,
) : GattChannel {
    /** The characteristic Sennheiser's pairing steps are written to, and the encrypted one whose read provokes the bond. */
    class Pairing(val characteristic: UUID, val encrypted: UUID)

    /** A command service: its UUID, the characteristic the device notifies on, the one PairFree writes to, and the MTU asked for. */
    class Uuids(val service: UUID, val notify: UUID, val write: UUID, val mtu: Int)

    private val transport: Int get() = if (classic) BluetoothDevice.TRANSPORT_BREDR else BluetoothDevice.TRANSPORT_LE

    private var gatt: BluetoothGatt? = null
    @Volatile private var attemptGen = 0
    @Volatile private var connecting = false
    @Volatile private var lastClosedGatt: BluetoothGatt? = null
    private var write: BluetoothGattCharacteristic? = null
    private var raw: BluetoothGattCharacteristic? = null
    private var metadata: BluetoothGattCharacteristic? = null
    private var level: BluetoothGattCharacteristic? = null

    /** The bytes one write may hold, once read from [lengthCharacteristic]; 17 until then (Sony's default), and unused without that characteristic. */
    @Volatile private var chunk = DEFAULT_CHUNK
    private val ready = CompletableDeferred<Unit>()
    private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
    private val written = Channel<Int>(Channel.CONFLATED)
    private val writeLock = Mutex()
    @Volatile private var closed = false

    /** What went each way, for the connection report's closing line: it tells a link that stayed silent from one that answered (issues #104, #239). */
    @Volatile private var sentBytes = 0L
    @Volatile private var receivedBytes = 0L
    override val traffic: String get() = "$sentBytes bytes sent, $receivedBytes received"

    /** The MTU the phone and device agreed on; 23 (the least) until they do. */
    @Volatile override var mtu: Int = MIN_MTU
        private set

    /** Where the opening sequence is: through the raw characteristic's extra steps, or the main subscription. */
    private enum class Phase { RAW_SUBSCRIBE, RAW_WRITE, LENGTH_READ, NOTIFY_SUBSCRIBE, BATTERY_SUBSCRIBE, BATTERY_READ, METADATA_SUBSCRIBE, METADATA_WRITE, PAIR_RESET, PAIR_USER, PAIR_WAIT }
    private var commandService: android.bluetooth.BluetoothGattService? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var phase = Phase.NOTIFY_SUBSCRIBE

    /** True once service discovery has started: after the MTU answer, or without it ([mtuSilent]). */
    @Volatile private var discovering = false
    private var mtuSilent: Runnable? = null
    private var postDiscoverMtu: Runnable? = null
    private var retryConnect: Runnable? = null
    private var preMtuDelay: Runnable? = null
    private var settleDiscover: Runnable? = null
    private var settleSubscribe: Runnable? = null

    /** How many status 133 disconnects were retried, and whether the cache was refreshed for a discovery that found no command service. */
    private var retries = 0
    private var refreshed = false

    /** The link came up (the first time): the budget for the rest of the opening starts here. */
    private val linkUp = CompletableDeferred<Unit>()

    /** True once Android answered the discovery, whatever it found. */
    @Volatile private var servicesSeen = false
    private var discoverWatch: Runnable? = null

    /** What goes on after the MTU answer where the services were discovered first ([discoverFirst]). */
    private val afterMtu = AtomicReference<(() -> Unit)?>(null)

    private fun isStale(g: BluetoothGatt): Boolean {
        if (closed) return true
        val current = gatt
        return if (current != null) g !== current else (g === lastClosedGatt || !connecting)
    }

    private fun cancelPendingTasks() {
        mtuSilent?.let(main::removeCallbacks); mtuSilent = null
        discoverWatch?.let(main::removeCallbacks); discoverWatch = null
        postDiscoverMtu?.let(main::removeCallbacks); postDiscoverMtu = null
        retryConnect?.let(main::removeCallbacks); retryConnect = null
        preMtuDelay?.let(main::removeCallbacks); preMtuDelay = null
        settleDiscover?.let(main::removeCallbacks); settleDiscover = null
        settleSubscribe?.let(main::removeCallbacks); settleSubscribe = null
    }

    private fun resetAttemptState(old: BluetoothGatt) {
        attemptGen++
        cancelPendingTasks()
        afterMtu.set(null)
        lastClosedGatt = old
        if (gatt === old) gatt = null
        discovering = false
        servicesSeen = false
        commandService = null
        write = null
        raw = null
        metadata = null
        level = null
        phase = Phase.NOTIFY_SUBSCRIBE
    }

    @Suppress("MissingPermission")
    private fun discover(gatt: BluetoothGatt): Boolean {
        if (!discovering) {
            if (settle) {
                // The app waits 2 s on a bonded device, 0.8 s otherwise, before it discovers (z4, the plugin's `s4`); discovering at once never answered on a Crusher Evo.
                discovering = true
                val gen = attemptGen
                val wait = if (device.bondState == BluetoothDevice.BOND_BONDED) SETTLE_BONDED_MS else SETTLE_MS
                val task = Runnable {
                    settleDiscover = null
                    if (!closed && gen == attemptGen && !isStale(gatt)) startDiscovery(gatt)
                }
                settleDiscover = task
                main.postDelayed(task, wait)
            } else {
                discovering = gatt.discoverServices()
                if (discovering) watchDiscovery(gatt, 0)
            }
        }
        return discovering
    }

    @Suppress("MissingPermission")
    private fun startDiscovery(gatt: BluetoothGatt) {
        if (gatt.discoverServices()) watchDiscovery(gatt, 0) else fail("could not discover services")
    }

    /**
     * Android never called back after the discovery on some phones (issues #96, #140, #327: the link up, then silence until PairFree's own
     * timeout). Airoha's SDK in JBL's app times each GATT task out after 5 s and repeats it twice (`GattTask`), and Skullcandy's app
     * refreshes Android's cache: after [DISCOVER_MS] without an answer the discovery is asked again, the second time after a cache refresh.
     */
    @Suppress("MissingPermission")
    private fun watchDiscovery(gatt: BluetoothGatt, attempt: Int) {
        discoverWatch?.let(main::removeCallbacks)
        val check = Runnable {
            if (closed || servicesSeen) return@Runnable
            if (attempt >= DISCOVER_RETRIES) {
                log?.invoke("gatt: no answer to the service discovery")
                return@Runnable
            }
            log?.invoke("gatt: no services after ${DISCOVER_MS / 1000} s, discovering again (${attempt + 1})")
            if (attempt == DISCOVER_RETRIES - 1 && !refreshed && refreshCache(gatt)) {
                refreshed = true
                log?.invoke("gatt: cache refreshed")
            }
            if (!gatt.discoverServices()) fail("could not discover services") else watchDiscovery(gatt, attempt + 1)
        }
        discoverWatch = check
        main.postDelayed(check, DISCOVER_MS)
    }

    @Suppress("MissingPermission")
    private fun askMtu(gatt: BluetoothGatt) {
        if (!gatt.requestMtu(uuids.mtu)) {
            log?.invoke("gatt: mtu request refused")
            discover(gatt)
        } else {
            // Where Android never answers the request, go on with the least MTU instead of waiting out the whole connection.
            val silent = Runnable {
                if (!closed && !discovering) {
                    log?.invoke("gatt: no mtu answer, discovering services")
                    discover(gatt)
                }
            }
            mtuSilent = silent
            main.postDelayed(silent, MTU_MS)
        }
    }

    private fun bondName(): String = try {
        when (device.bondState) {
            BluetoothDevice.BOND_BONDED -> "bonded"
            BluetoothDevice.BOND_BONDING -> "bonding"
            else -> "not bonded"
        }
    } catch (_: SecurityException) {
        "unknown"
    }

    /** Android's own GATT cache of the device, refreshed by reflection as the app's `resetGATT` does; false when this system has no such call. */
    private fun refreshCache(gatt: BluetoothGatt): Boolean = try {
        gatt.javaClass.getMethod("refresh").invoke(gatt) as? Boolean ?: false
    } catch (_: Throwable) {
        false
    }

    private val callback = object : BluetoothGattCallback() {
        @Suppress("MissingPermission") // the link is only made with the permission
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (isStale(gatt)) return
            when {
                newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS -> {
                    // Logged so that a connection report tells a link that never came up from one that came up and went quiet (issue #96).
                    log?.invoke("gatt: link up (bond state ${bondName()})")
                    linkUp.complete(Unit)
                    if (discoverFirst) {
                        discover(gatt)
                    } else if (mtuDelayMs > 0) {
                        // Sony's app sleeps before it asks for the MTU.
                        discovering = true
                        val gen = attemptGen
                        val task = Runnable {
                            preMtuDelay = null
                            if (closed || gen != attemptGen || isStale(gatt)) return@Runnable
                            discovering = false
                            askMtu(gatt)
                        }
                        preMtuDelay = task
                        main.postDelayed(task, mtuDelayMs)
                    } else {
                        askMtu(gatt)
                    }
                }
                // Both vendors' apps retry a status 133 (Android's generic connection failure) up to three times before they give up (Skullcandy's `n3`, Airoha's tasks).
                status == GATT_ERROR_133 && retries < SETTLE_RETRIES && !closed && !ready.isCompleted -> {
                    retries++
                    log?.invoke("gatt: status 133, retry $retries")
                    resetAttemptState(gatt)
                    gatt.close()
                    val retryGen = attemptGen
                    val task = Runnable {
                        retryConnect = null
                        if (closed || retryGen != attemptGen) return@Runnable
                        // As above: `gatt` is set before `connecting` goes down.
                        val next = try {
                            connecting = true
                            device.connectGatt(context, false, this, transport).also { this@GattLink.gatt = it }
                        } finally {
                            connecting = false
                        }
                        if (next == null) {
                            fail("connectGatt failed")
                        } else if (closed || retryGen != attemptGen) {
                            this@GattLink.gatt = null
                            try {
                                next.disconnect()
                                next.close()
                            } catch (_: SecurityException) {
                            }
                        }
                    }
                    retryConnect = task
                    main.postDelayed(task, SETTLE_MS)
                }
                newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS -> fail("disconnected (status $status)")
            }
        }

        @Suppress("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (isStale(gatt)) return
            log?.invoke("mtu $mtu (status $status)")
            if (status == BluetoothGatt.GATT_SUCCESS) this@GattLink.mtu = mtu
            mtuSilent?.let(main::removeCallbacks)
            mtuSilent = null
            if (discoverFirst) {
                afterMtu.getAndSet(null)?.invoke()
                return
            }
            if (!discover(gatt)) fail("could not discover services")
        }

        @Suppress("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (isStale(gatt)) return
            if (write != null) return
            servicesSeen = status == BluetoothGatt.GATT_SUCCESS && gatt.services.isNotEmpty()
            discoverWatch?.let(main::removeCallbacks)
            log?.invoke("gatt: ${gatt.services.size} services (status $status)")
            // Baseus' app takes some models' channel as the first service's first two characteristics (GattUuids.FIRST_SERVICE).
            if (uuids.service == FIRST) {
                val first = gatt.services.firstOrNull()
                val found = first?.characteristics
                if (first != null && found != null && found.size >= 2) uuids = Uuids(first.uuid, found[0].uuid, found[1].uuid, uuids.mtu)
            }
            // The product's service holds the command characteristics; Sennheiser's models list more than one service that may.
            val service = gatt.getService(uuids.service)?.takeIf { it.getCharacteristic(uuids.notify) != null } ?: gatt.services.firstOrNull { it.getCharacteristic(uuids.notify) != null && it.getCharacteristic(uuids.write) != null }
            commandService = service
            val notify = service?.getCharacteristic(uuids.notify)
            val w = service?.getCharacteristic(uuids.write)
            if (status != BluetoothGatt.GATT_SUCCESS || notify == null || w == null) {
                // The app refreshes the cache and discovers again once; a stale cache of an earlier firmware hides the service.
                if (settle && !refreshed) {
                    refreshed = true
                    log?.invoke("gatt: no command service, refreshing the cache and discovering again")
                    if (refreshCache(gatt)) {
                        main.postDelayed({ if (!closed && !gatt.discoverServices()) fail("could not discover services") }, SETTLE_MS)
                        return
                    }
                }
                fail("no command service (status $status)")
                return
            }
            write = w
            log?.invoke("gatt: service ${service?.uuid}, notify ${notify.uuid}, write ${w.uuid} (properties ${w.properties}), mtu $mtu")
            raw = service.getCharacteristic(RAW)
            level = if (batteryLevel) gatt.getService(BATTERY_SERVICE)?.getCharacteristic(BATTERY_LEVEL) else null
            metadata = startupQuery?.let {
                gatt.getService(UUID.fromString(it.service))?.getCharacteristic(UUID.fromString(it.characteristic))
            }
            if (!discoverFirst) return continueOpening(gatt)
            val gen = attemptGen
            if (mtuDelayMs > 0) {
                // Keep afterMtu null during the settle window so an unsolicited MTU callback does not
                // start subscribing while our own requestMtu is about to run.
                val task = Runnable {
                    postDiscoverMtu = null
                    requestMtuAfterDiscovery(gatt, gen)
                }
                postDiscoverMtu = task
                main.postDelayed(task, mtuDelayMs)
                return
            }
            requestMtuAfterDiscovery(gatt, gen)
        }

        @Suppress("MissingPermission")
        private fun requestMtuAfterDiscovery(gatt: BluetoothGatt, gen: Int) {
            if (closed || gen != attemptGen || isStale(gatt)) return
            // JBL's app: the high connection priority, then the MTU, once the services are there; the MTU's answer goes on.
            gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
            afterMtu.set { continueOpening(gatt) }
            if (!gatt.requestMtu(uuids.mtu)) {
                log?.invoke("gatt: mtu request refused")
                afterMtu.set(null)
                continueOpening(gatt)
            } else {
                val silent = Runnable {
                    if (!closed && gen == attemptGen && !isStale(gatt)) {
                        log?.invoke("gatt: no mtu answer, going on")
                        afterMtu.getAndSet(null)?.invoke()
                    }
                }
                mtuSilent = silent
                main.postDelayed(silent, MTU_MS)
            }
        }

        @Suppress("MissingPermission")
        private fun continueOpening(gatt: BluetoothGatt) {
            // Sony reads how long a write may be before it subscribes.
            val lengthChar = lengthCharacteristic?.let { commandService?.getCharacteristic(it) }
            if (lengthChar != null) {
                phase = Phase.LENGTH_READ
                if (gatt.readCharacteristic(lengthChar)) return
                log?.invoke("gatt: write length could not be read, using $chunk")
            }
            startSubscribing(gatt)
        }

        @Suppress("MissingPermission")
        private fun lengthRead(gatt: BluetoothGatt, value: ByteArray, status: Int) {
            // two bytes, big-endian: how many bytes one write may hold (Sony's WRITABLE_VALUE_LENGTH); anything else leaves the default
            if (status == BluetoothGatt.GATT_SUCCESS && value.size >= 2) {
                val n = ((value[0].toInt() and 0xFF) shl 8) or (value[1].toInt() and 0xFF)
                if (n in 1..MAX_CHUNK) chunk = n
            }
            log?.invoke("gatt: writes of up to $chunk bytes (status $status)")
            startSubscribing(gatt)
        }

        @Suppress("MissingPermission")
        private fun startSubscribing(gatt: BluetoothGatt) {
            // Modes 1 and 3 subscribe the raw characteristic first, as JBL's app does; without it, go straight to notify.
            if (rawNotify && raw != null) {
                phase = Phase.RAW_SUBSCRIBE
                if (!subscribe(gatt, raw!!)) subscribeNotify(gatt)
            } else if (pairing != null && device.bondState != BluetoothDevice.BOND_BONDED) {
                startPairing(gatt)
            } else {
                subscribeNotify(gatt)
            }
        }

        @Suppress("MissingPermission")
        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (isStale(gatt)) return
            when (phase) {
                // The raw steps are best-effort: carry on even if they are refused, so the main channel still opens.
                Phase.RAW_SUBSCRIBE -> if (rawPreamble != null && raw != null && writeRaw(gatt)) phase = Phase.RAW_WRITE else subscribeNotify(gatt)
                Phase.NOTIFY_SUBSCRIBE -> if (status == BluetoothGatt.GATT_SUCCESS) afterNotify(gatt) else fail("subscribe refused (status $status)")
                // The battery steps are best-effort, like the raw ones: a refusal leaves the main channel as it is.
                Phase.BATTERY_SUBSCRIBE -> {
                    phase = Phase.BATTERY_READ
                    val c = level
                    if (c == null || !gatt.readCharacteristic(c)) subscribeMetadata(gatt)
                }
                Phase.BATTERY_READ, Phase.LENGTH_READ -> Unit
                Phase.METADATA_SUBSCRIBE -> {
                    val c = metadata
                    val frame = startupQuery?.request
                    phase = Phase.METADATA_WRITE
                    if (status != BluetoothGatt.GATT_SUCCESS || c == null || frame == null || !writeWithResponse(gatt, c, frame)) {
                        log?.invoke("gatt: metadata query unavailable")
                        ready.complete(Unit)
                    }
                }
                Phase.RAW_WRITE, Phase.METADATA_WRITE, Phase.PAIR_RESET, Phase.PAIR_USER, Phase.PAIR_WAIT -> Unit
            }
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (isStale(gatt)) return
            when {
                characteristic.uuid == RAW && phase == Phase.RAW_WRITE -> subscribeNotify(gatt)
                // Sennheiser's steps: reset the earbuds' pairing state, then ask for the user's action (the buttons), then wait for the bond.
                phase == Phase.PAIR_RESET && characteristic.uuid == pairing?.characteristic -> {
                    phase = Phase.PAIR_USER
                    main.postDelayed({ if (!closed) writePairing(gatt, PAIRING_USER_ACTION) }, 200)
                }
                phase == Phase.PAIR_USER && characteristic.uuid == pairing?.characteristic -> {
                    phase = Phase.PAIR_WAIT
                    waitForBond(gatt, System.currentTimeMillis())
                }
                phase == Phase.METADATA_WRITE && characteristic.uuid == metadata?.uuid -> ready.complete(Unit)
                else -> written.trySend(status)
            }
        }

        @Suppress("MissingPermission")
        private fun writeRaw(gatt: BluetoothGatt): Boolean {
            val c = raw ?: return false
            val frame = rawPreamble ?: return false
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(c, frame, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                (c.setValue(frame) && gatt.writeCharacteristic(c))
            }
        }

        // The one read of the battery level: its byte goes to the channel like a notification, then the opening goes on.
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            if (isStale(gatt)) return
            if (phase == Phase.LENGTH_READ && characteristic.uuid == lengthCharacteristic) return lengthRead(gatt, value, status)
            if (phase != Phase.BATTERY_READ || characteristic.uuid != BATTERY_LEVEL) return
            if (status == BluetoothGatt.GATT_SUCCESS) incoming.trySend(value.copyOf())
            subscribeMetadata(gatt)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (isStale(gatt) || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            if (phase == Phase.LENGTH_READ && characteristic.uuid == lengthCharacteristic) {
                @Suppress("DEPRECATION")
                return lengthRead(gatt, characteristic.value ?: ByteArray(0), status)
            }
            if (phase != Phase.BATTERY_READ || characteristic.uuid != BATTERY_LEVEL) return
            @Suppress("DEPRECATION")
            if (status == BluetoothGatt.GATT_SUCCESS) characteristic.value?.let { incoming.trySend(it.copyOf()) }
            subscribeMetadata(gatt)
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (isStale(gatt)) return
            if (receives(characteristic.uuid)) {
                receivedBytes += value.size
                incoming.trySend(value.copyOf())
            }
        }

        // Android 13 and later call both forms; before 13 only this one.
        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (isStale(gatt) || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU || !receives(characteristic.uuid)) return
            @Suppress("DEPRECATION")
            characteristic.value?.let {
                receivedBytes += it.size
                incoming.trySend(it.copyOf())
            }
        }
    }

    private fun receives(uuid: UUID): Boolean = uuid == uuids.notify || uuid == RAW || uuid == metadata?.uuid || (level != null && uuid == BATTERY_LEVEL)

    /** After the main subscription: the battery level (the app waits 0.6 s between its subscriptions), then the metadata steps. */
    @Suppress("MissingPermission")
    private fun afterNotify(gatt: BluetoothGatt) {
        val c = level
        if (c == null) return subscribeMetadata(gatt)
        phase = Phase.BATTERY_SUBSCRIBE
        val go = Runnable {
            if (!closed && !subscribe(gatt, c)) {
                log?.invoke("gatt: battery level could not subscribe")
                subscribeMetadata(gatt)
            }
        }
        if (settle) main.postDelayed(go, SETTLE_NOTIFY_MS) else go.run()
    }

    @Suppress("MissingPermission")
    private fun subscribeMetadata(gatt: BluetoothGatt) {
        val c = metadata
        if (c == null) {
            ready.complete(Unit)
            return
        }
        phase = Phase.METADATA_SUBSCRIBE
        if (!subscribe(gatt, c)) {
            log?.invoke("gatt: metadata characteristic could not subscribe")
            ready.complete(Unit)
        }
    }

    @Suppress("MissingPermission")
    private fun subscribeNotify(gatt: BluetoothGatt) {
        phase = Phase.NOTIFY_SUBSCRIBE
        val notify = commandService?.getCharacteristic(uuids.notify)
        if (settle) {
            // The app waits 1 s before it writes the descriptor.
            val gen = attemptGen
            val task = Runnable {
                settleSubscribe = null
                if (!closed && gen == attemptGen && !isStale(gatt) && (notify == null || !subscribe(gatt, notify))) fail("could not subscribe")
            }
            settleSubscribe = task
            main.postDelayed(task, SETTLE_SUBSCRIBE_MS)
            return
        }
        if (notify == null || !subscribe(gatt, notify)) fail("could not subscribe")
    }

    @Suppress("MissingPermission")
    private fun startPairing(gatt: BluetoothGatt) {
        val p = pairing ?: return subscribeNotify(gatt)
        log?.invoke("gatt: not bonded, starting Sennheiser's pairing steps")
        phase = Phase.PAIR_RESET
        if (!writePairing(gatt, PAIRING_RESET)) subscribeNotify(gatt)
    }

    @Suppress("MissingPermission")
    private fun writePairing(gatt: BluetoothGatt, code: Int): Boolean {
        val p = pairing ?: return false
        val c = gatt.services.firstNotNullOfOrNull { it.getCharacteristic(p.characteristic) } ?: return false
        val frame = byteArrayOf(code.toByte())
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(c, frame, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            (c.setValue(frame) && gatt.writeCharacteristic(c))
        }
    }

    /** Reads the encrypted characteristic every second, as the app does, which makes Android pair; carries on once the device is bonded, or fails after a minute. */
    @Suppress("MissingPermission")
    private fun waitForBond(gatt: BluetoothGatt, since: Long) {
        if (closed) return
        when {
            device.bondState == BluetoothDevice.BOND_BONDED -> subscribeNotify(gatt)
            System.currentTimeMillis() - since > BOND_MS -> fail("not bonded after a minute: hold the earbuds' buttons as the app asks")
            else -> {
                pairing?.let { p -> gatt.services.firstNotNullOfOrNull { it.getCharacteristic(p.encrypted) }?.let { gatt.readCharacteristic(it) } }
                main.postDelayed({ waitForBond(gatt, since) }, 1000)
            }
        }
    }

    /** Turns on notifications for [characteristic] and writes its client-config descriptor. */
    @Suppress("MissingPermission")
    private fun subscribe(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic): Boolean {
        val cccd = characteristic.getDescriptor(CCCD) ?: return false
        if (!gatt.setCharacteristicNotification(characteristic, true)) return false
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(cccd, value) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            (cccd.setValue(value) && gatt.writeDescriptor(cccd))
        }
    }

    private fun fail(reason: String) {
        log?.invoke("gatt: $reason")
        val e = IOException(reason)
        ready.completeExceptionally(e)
        incoming.close(e)
    }

    /**
     * Connects over LE and subscribes; throws an IOException when that does not happen within [CONNECT_MS].
     * A link that does not open closes itself, so no half-open connection is left behind.
     */
    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    override suspend fun connect() {
        try {
            if (closed) throw IOException("closed")
            // Skullcandy's app waits half a second before it connects (`z4.o`, `connectGattWithDevice`).
            if (settle) delay(SETTLE_CONNECT_MS)
            if (closed) throw IOException("closed")
            // `gatt` is set before `connecting` goes down, so a callback that arrives at once is never taken for a stale one.
            try {
                connecting = true
                gatt = device.connectGatt(context, false, callback, transport)
            } finally {
                connecting = false
            }
            if (gatt == null) throw IOException("connectGatt failed")
            // The link gets its own budget, and what follows (discovery, the MTU, the subscription) another from the moment it is up: a link that took
            // seconds to come up on a slow phone no longer leaves the rest almost no time (issues #140, #327).
            withTimeoutOrNull(CONNECT_MS) { select<Unit> { linkUp.onAwait { }; ready.onAwait { } } } ?: throw IOException("no answer over LE")
            withTimeoutOrNull(if (pairing != null) SETUP_MS + BOND_MS else SETUP_MS) { ready.await() } ?: run {
                log?.invoke("gatt: link up, but the channel did not open within ${SETUP_MS / 1000} s")
                throw IOException("no answer over LE")
            }
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    /** Writes one frame and waits for the write's response. */
    @Suppress("MissingPermission")
    override suspend fun send(frame: ByteArray): Unit = writeLock.withLock {
        val g = gatt ?: throw IOException("not connected")
        val w = write ?: throw IOException("not connected")
        // With a length characteristic a frame goes out in pieces of that length, one write at a time and in order (Sony's app).
        val pieces = if (lengthCharacteristic != null && frame.size > chunk) frame.toList().chunked(chunk).map { it.toByteArray() } else listOf(frame)
        for (piece in pieces) {
            while (written.tryReceive().isSuccess) Unit
            if (!writeWithResponse(g, w, piece)) throw IOException("write refused")
            val status = withTimeoutOrNull(WRITE_MS) { written.receive() } ?: throw IOException("write not acknowledged")
            if (status != BluetoothGatt.GATT_SUCCESS) throw IOException("write failed (status $status)")
        }
        sentBytes += frame.size
        log?.invoke("send ${frame.joinToString("") { "%02x".format(it) }} (${frame.size} bytes, mtu $mtu)")
        Unit
    }

    @Suppress("MissingPermission")
    private fun writeWithResponse(g: BluetoothGatt, w: BluetoothGattCharacteristic, frame: ByteArray): Boolean {
        // By property: what Android itself picks for a characteristic, without a response where it offers that.
        val noResponse = writeNoResponse || (writeByProperty && w.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
        val type = if (noResponse) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        return writeAs(g, w, frame, type)
    }

    @Suppress("MissingPermission")
    private fun writeAs(g: BluetoothGatt, w: BluetoothGattCharacteristic, frame: ByteArray, type: Int): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(w, frame, type) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            w.writeType = type
            @Suppress("DEPRECATION")
            w.setValue(frame) && g.writeCharacteristic(w)
        }

    /** Each notification as it comes. Ends with an IOException when the link drops. */
    override fun reads(): Flow<ByteArray> = incoming.receiveAsFlow()

    @Suppress("MissingPermission")
    override fun close() {
        closed = true
        attemptGen++
        cancelPendingTasks()
        afterMtu.set(null)
        val g = gatt
        lastClosedGatt = g
        gatt = null
        try {
            g?.disconnect()
            g?.close()
        } catch (_: SecurityException) {
        }
        fail("closed")
    }

    companion object {
        /** Harman's command service ("excelpoint.com" in ASCII) and its characteristics, from JBL's app (Constants), with the MTU it asks for. */
        val HARMAN = Uuids(
            UUID.fromString("65786365-6c70-6f69-6e74-2e636f6d0000"),
            UUID.fromString("65786365-6c70-6f69-6e74-2e636f6d0001"),
            UUID.fromString("65786365-6c70-6f69-6e74-2e636f6d0002"),
            512,
        )

        /** Airoha's service on JBL's Airoha models (data/jbl/commands.json), with the MTU Airoha's SDK asks for (GattLinkParam). */
        val AIROHA = Uuids(UUID.fromString(JblRace.GATT_SERVICE), UUID.fromString(JblRace.GATT_NOTIFY), UUID.fromString(JblRace.GATT_WRITE), 517)

        /** The raw characteristic JBL's security modes 1 and 3 use for their extra handshake steps. */
        /** The service id that stands for "whatever the device lists first". */
        private val FIRST: UUID = UUID.fromString("00000000-0000-0000-0000-000000000000")
        val RAW: UUID = UUID.fromString("65786365-6c70-6f69-6e74-2e636f6d0003")
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val BATTERY_SERVICE: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        private val BATTERY_LEVEL: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

        /** How long an LE connection may take before PairFree gives up on it. */
        const val CONNECT_MS = 10_000L

        /** How long the rest of the opening may take once the link is up. */
        const val SETUP_MS = 15_000L

        /** How long the MTU request may go unanswered before service discovery starts without it. */
        private const val MTU_MS = 3_000L

        /** How long a service discovery may go unanswered before it is asked again, and how many times (Airoha's `GattTask`: 5 s, two repeats). */
        private const val DISCOVER_MS = 5_000L
        private const val DISCOVER_RETRIES = 2

        /** Sennheiser's pairing steps (the app's `RESET_REQ` and `USER_ACTION_REQUIRED_REQ`) and how long the bonding may take. */
        private const val PAIRING_RESET = 0
        private const val PAIRING_USER_ACTION = 1
        private const val BOND_MS = 60_000L

        /** Skullcandy's app: the wait before discovery (bonded, not bonded), before the descriptor write, and the status 133 retries. */
        private const val SETTLE_BONDED_MS = 2_000L
        private const val SETTLE_MS = 800L
        private const val SETTLE_SUBSCRIBE_MS = 1_000L
        private const val SETTLE_NOTIFY_MS = 600L
        private const val SETTLE_RETRIES = 3
        private const val SETTLE_CONNECT_MS = 500L
        private const val GATT_ERROR_133 = 133

        private const val DEFAULT_CHUNK = 17
        private const val MAX_CHUNK = 512

        private const val WRITE_MS = 3_000L
        private const val MIN_MTU = 23
    }
}
