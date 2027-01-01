@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.brands.GattChannel
import io.github.omegadestroyer.pairfree.brands.GattPairing
import io.github.omegadestroyer.pairfree.brands.GattSpec
import io.github.omegadestroyer.pairfree.brands.PropertyGattChannel
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.linux.gio.GDBusConnection
import io.github.omegadestroyer.pairfree.linux.gio.GUnixFDList
import io.github.omegadestroyer.pairfree.linux.gio.G_BUS_TYPE_SYSTEM
import io.github.omegadestroyer.pairfree.linux.gio.G_DBUS_CALL_FLAGS_NONE
import io.github.omegadestroyer.pairfree.linux.gio.GError
import io.github.omegadestroyer.pairfree.linux.gio.GVariant
import io.github.omegadestroyer.pairfree.linux.gio.g_bus_get_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_call_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_call_with_unix_fd_list_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_object_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_unix_fd_list_get
import io.github.omegadestroyer.pairfree.linux.gio.g_unix_fd_list_get_length
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_child_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_data
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_handle
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_size
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_string
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_uint16
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_n_children
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_free
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_next_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_lookup_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_array
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_fixed_array
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_tuple
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_type_free
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_type_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_unref
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.cstr
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlin.concurrent.AtomicReference
import kotlin.concurrent.atomics.AtomicInt
import kotlin.time.TimeSource
import platform.posix.EAGAIN
import platform.posix.EINTR
import platform.posix.EWOULDBLOCK
import platform.posix.POLLIN
import platform.posix.SHUT_RDWR
import platform.posix.errno
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.read as posixRead
import platform.posix.shutdown

/** The least ATT MTU, until the two sides agree on more. */
private const val MIN_MTU = 23

/**
 * A command service over Bluetooth LE through BlueZ, the counterpart of Android's `GattLink` and Windows'
 * `WinRtGattChannel`. BlueZ already holds the connection (`org.bluez.Device1.Connect`) and discovers the
 * service; the link takes the notify characteristic's file descriptor with `AcquireNotify` — a SOCK_SEQPACKET
 * socket, so one read is exactly one notification — and writes each frame to the write characteristic with
 * `WriteValue`.
 *
 * The earbuds must be paired for audio; PairFree does not bond over LE beyond Sennheiser's own steps.
 */
internal class LinuxGatt(
    private val address: String,
    private val spec: GattSpec,
    private val log: ((String) -> Unit)?,
) : GattChannel {
    private val writeLock = Mutex()
    private val state = AtomicInt(UNOPENED)
    private val notifyDescriptor = AtomicInt(NO_FD)
    private val rawDescriptor = AtomicInt(NO_FD)
    private val queryDescriptor = AtomicInt(NO_FD)
    private val sentBytes = AtomicInt(0)
    private val receivedBytes = AtomicInt(0)

    private var paired = false
    private var objects: GattObjects? = null
    private var writePath: String? = null
    private var rawPath: String? = null

    override var mtu: Int = MIN_MTU
        private set

    override val traffic: String
        get() = "${sentBytes.load()} bytes sent, ${receivedBytes.load()} received"

    override suspend fun connect() {
        if (!state.compareAndSet(UNOPENED, OPENING)) throw IOException("link is already closed or connected")
        try {
            withContext(Dispatchers.IO) {
                val device = onBus { findDevice(it, address) }
                    ?: throw IOException("BlueZ knows no device at $address")
                paired = device.paired
                onBus { connectDevice(it, device.path) }
                objects = awaitServices(device.path)
            }
            // Sennheiser's models bond over LE before the command channel opens (docs/sennheiser/PROTOCOL.md section 6).
            val pairing = spec.pairing
            if (pairing != null && !paired) withContext(Dispatchers.IO) { pair(pairing) }
            withContext(Dispatchers.IO) { onBus { subscribe(it) } }
            if (!state.compareAndSet(OPENING, OPENED)) throw IOException("closed")
        } catch (e: Throwable) {
            release()
            throw e
        }
    }

    override suspend fun send(frame: ByteArray): Unit = writeLock.withLock {
        if (state.load() != OPENED) throw IOException("not connected")
        val path = writePath ?: throw IOException("not connected")
        withContext(Dispatchers.IO) { onBus { writeValue(it, path, frame) } }
        sentBytes.fetchAndAdd(frame.size)
        log?.invoke("send ${frame.hex()}")
    }

    /** Each notification as it comes, read straight off the characteristic's descriptor. Ends with an IOException when the link drops. */
    override fun reads(): Flow<ByteArray> = flow {
        val descriptors = listOf(notifyDescriptor.load(), rawDescriptor.load(), queryDescriptor.load()).filter { it >= 0 }
        if (descriptors.isEmpty()) throw IOException("GATT channel closed")
        val flows = descriptors.map(::descriptorFlow)
        if (flows.size == 1) emitAll(flows.first()) else emitAll(flows.merge())
    }.flowOn(Dispatchers.IO)

    private fun descriptorFlow(descriptor: Int): Flow<ByteArray> = flow {
        // An ATT notification fits in the MTU BlueZ agreed to, and SEQPACKET keeps one read to one notification.
        val buffer = ByteArray(MAX_FRAME)
        while (true) {
            val count = awaitNotification(descriptor, buffer)
            if (count <= 0) throw IOException("GATT channel closed")
            receivedBytes.fetchAndAdd(count)
            emit(buffer.copyOf(count))
        }
    }

    /**
     * One notification's bytes: waits for the descriptor to hold one, then takes it. BlueZ hands the descriptor over
     * non-blocking, so a read that finds nothing waiting is not the end of the link — only one that finds it closed is.
     */
    private fun awaitNotification(descriptor: Int, buffer: ByteArray): Int = memScoped {
        val waiting = alloc<pollfd>()
        waiting.fd = descriptor
        waiting.events = POLLIN.convert()
        waiting.revents = 0
        var taken = -1
        while (taken <= 0) {
            if (state.load() == CLOSED) return@memScoped -1
            if (poll(waiting.ptr, 1.convert(), -1) < 0) {
                if (errno != EINTR) return@memScoped -1
            } else {
                val count = buffer.usePinned { posixRead(descriptor, it.addressOf(0), buffer.size.convert()) }
                when {
                    count > 0L -> taken = count.toInt()
                    count == 0L -> return@memScoped -1     // BlueZ closed its end
                    errno != EAGAIN && errno != EWOULDBLOCK && errno != EINTR -> return@memScoped -1
                }
            }
        }
        taken
    }

    override fun close() = release()

    /**
     * Closes the descriptors and forgets the link; safe to call more than once and while [connect] waits. Every call closes
     * what is held, so a descriptor [connect] takes after a close is closed when it then gives up.
     */
    private fun release() {
        state.store(CLOSED)
        listOf(notifyDescriptor, rawDescriptor, queryDescriptor).forEach { holder ->
            val descriptor = holder.exchange(NO_FD)
            if (descriptor >= 0) {
                shutdown(descriptor, SHUT_RDWR)
                closeDescriptor(descriptor)
            }
        }
        writePath = null
        rawPath = null
    }

    // --- BlueZ, over the system bus -------------------------------------------------------

    /** The bus connection for one operation: GDBus caches it, so this costs a reference and no connection setup. */
    private fun <T> onBus(block: (CPointer<GDBusConnection>) -> T): T = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        val connection = g_bus_get_sync(G_BUS_TYPE_SYSTEM, null, error.ptr)
            ?: throw dbusFailure(error.value, "could not connect to the system D-Bus")
        try {
            block(connection)
        } finally {
            g_object_unref(connection)
        }
    }

    /** The BlueZ object of the earbuds at [address]: its path and whether they are already paired. */
    private fun findDevice(connection: CPointer<GDBusConnection>, address: String): BluezDevice? {
        val reply = enumerate(connection)
        val map = g_variant_get_child_value(reply, 0u)
        if (map == null) {
            g_variant_unref(reply)
            return null
        }
        try {
            val iterator = g_variant_iter_new(map) ?: return null
            try {
                while (true) {
                    val entry = g_variant_iter_next_value(iterator) ?: break
                    try {
                        val path = g_variant_get_child_value(entry, 0u) ?: continue
                        val interfaces = g_variant_get_child_value(entry, 1u)
                        try {
                            val properties = interfaces?.let { lookup(it, DEVICE) }
                            try {
                                if (properties != null) {
                                    val itsAddress = stringProperty(properties, "Address")
                                    if (itsAddress != null && itsAddress.equals(address, ignoreCase = true)) {
                                        return BluezDevice(pathString(path), booleanProperty(properties, "Paired"))
                                    }
                                }
                            } finally {
                                properties?.let(::g_variant_unref)
                            }
                        } finally {
                            g_variant_unref(path)
                            interfaces?.let(::g_variant_unref)
                        }
                    } finally {
                        g_variant_unref(entry)
                    }
                }
            } finally {
                g_variant_iter_free(iterator)
            }
            return null
        } finally {
            g_variant_unref(map)
            g_variant_unref(reply)
        }
    }

    /** Asks BlueZ to connect; a device already connected answers at once, and one that refuses is only logged. */
    private fun connectDevice(connection: CPointer<GDBusConnection>, path: String) {
        try {
            val reply = call(connection, path, DEVICE, "Connect", g_variant_new("()".cstr), CONNECT_MS)
            g_variant_unref(reply)
        } catch (e: IOException) {
            log?.invoke("connect: ${e.message}")
        }
    }

    /** Waits for BlueZ to have discovered the earbuds' GATT services, and reads them. */
    private suspend fun awaitServices(path: String): GattObjects {
        val started = TimeSource.Monotonic.markNow()
        while (true) {
            if (state.load() == CLOSED) throw IOException("closed")
            val found = onBus { readGatt(it, path) }
            if (found.chars.any { sameUuid(it.uuid, spec.uuids.notify) }) return found
            if (started.elapsedNow().inWholeMilliseconds > RESOLVE_MS) {
                throw IOException("no command service over LE at $path")
            }
            delay(POLL_MS)
        }
    }

    /** Turns notifications on: the raw characteristic first where JBL's security modes 1 and 3 use it, then the main one. */
    private fun subscribe(connection: CPointer<GDBusConnection>) {
        val found = objects ?: throw IOException("not connected")
        val uuids = spec.uuids
        val notify = found.characteristic(uuids.service, uuids.notify) ?: throw IOException("no command service")
        val write = found.characteristic(uuids.service, uuids.write) ?: throw IOException("no command service")
        writePath = write.path

        // Modes 1 and 3 subscribe the raw characteristic first, as JBL's app does; the raw steps are best effort.
        if (spec.rawNotify) {
            found.chars.firstOrNull { sameUuid(it.uuid, RAW) }?.let { raw ->
                runCatching { rawDescriptor.store(acquireNotify(connection, raw.path)) }
                    .onSuccess { rawPath = raw.path }
                    .onFailure { log?.invoke("gatt: raw subscription refused: ${it.message}") }
            }
            if (rawPath != null) spec.rawPreamble?.let { preamble ->
                runCatching { writeValue(connection, rawPath!!, preamble) }
            }
        }
        notifyDescriptor.store(acquireNotify(connection, notify.path))
        log?.invoke("gatt: mtu $mtu")

        // The original Fairbuds tell their firmware version on a second characteristic; the link works without it.
        spec.startupQuery?.let { query ->
            val characteristic = found.characteristic(query.service, query.characteristic, onlyThere = true) ?: return@let
            runCatching {
                queryDescriptor.store(acquireNotify(connection, characteristic.path))
                writeValue(connection, characteristic.path, query.request)
            }.onFailure { log?.invoke("gatt: metadata query unavailable") }
        }
    }

    /** Sennheiser's steps: reset the earbuds' pairing state, ask for the user's action, then read the encrypted characteristic each second, which makes BlueZ bond. */
    private suspend fun pair(pairing: GattPairing) {
        val found = objects ?: throw IOException("not connected")
        val steps = found.chars.firstOrNull { sameUuid(it.uuid, pairing.characteristic) } ?: return
        val encrypted = found.chars.firstOrNull { sameUuid(it.uuid, pairing.encrypted) } ?: return
        if (readValue(encrypted.path) != null) return // already bonded
        log?.invoke("gatt: not bonded, starting Sennheiser's pairing steps")
        onBus { writeValue(it, steps.path, byteArrayOf(0)) }
        delay(200)
        onBus { writeValue(it, steps.path, byteArrayOf(1)) }
        val started = TimeSource.Monotonic.markNow()
        while (state.load() != CLOSED && started.elapsedNow().inWholeMilliseconds < BOND_MS) {
            if (readValue(encrypted.path) != null) return
            delay(1000)
        }
        throw IOException("not bonded after a minute: hold the earbuds' buttons as the app asks")
    }

    /** Reads one characteristic; null when the device refuses or does not answer, which for Sennheiser means "not bonded". */
    private fun readValue(path: String): ByteArray? = runCatching {
        onBus { connection ->
            val reply = call(connection, path, GATT_CHARACTERISTIC, "ReadValue", options(), CALL_MS)
            val value = g_variant_get_child_value(reply, 0u)
            try {
                if (value == null) return@onBus null
                val size = g_variant_get_size(value).toInt()
                val data = g_variant_get_data(value) ?: return@onBus null
                ByteArray(size) { data.reinterpret<ByteVar>()[it] }
            } finally {
                value?.let(::g_variant_unref)
                g_variant_unref(reply)
            }
        }
    }.getOrNull()

    // --- D-Bus plumbing ------------------------------------------------------------------

    private fun enumerate(connection: CPointer<GDBusConnection>): CPointer<GVariant> = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        g_dbus_connection_call_sync(
            connection,
            "org.bluez".cstr,
            "/".cstr,
            "org.freedesktop.DBus.ObjectManager".cstr,
            "GetManagedObjects".cstr,
            g_variant_new("()".cstr),
            null,
            G_DBUS_CALL_FLAGS_NONE,
            CALL_MS,
            null,
            error.ptr,
        ) ?: throw dbusFailure(error.value, "could not enumerate BlueZ objects")
    }

    private fun call(
        connection: CPointer<GDBusConnection>,
        path: String,
        iface: String,
        method: String,
        parameters: CPointer<GVariant>?,
        timeout: Int,
    ): CPointer<GVariant> = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        g_dbus_connection_call_sync(
            connection,
            "org.bluez".cstr,
            path.cstr,
            iface.cstr,
            method.cstr,
            parameters,
            null,
            G_DBUS_CALL_FLAGS_NONE,
            timeout,
            null,
            error.ptr,
        ) ?: throw dbusFailure(error.value, "$method failed")
    }

    /** Asks BlueZ for the descriptor the notify characteristic sends its notifications down. */
    private fun acquireNotify(connection: CPointer<GDBusConnection>, path: String): Int = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        val descriptors = alloc<CPointerVar<GUnixFDList>>()
        descriptors.value = null
        val reply = g_dbus_connection_call_with_unix_fd_list_sync(
            connection,
            "org.bluez".cstr,
            path.cstr,
            GATT_CHARACTERISTIC.cstr,
            "AcquireNotify".cstr,
            options(),
            null,
            G_DBUS_CALL_FLAGS_NONE,
            CALL_MS,
            null,
            descriptors.ptr,
            null,
            error.ptr,
        ) ?: throw dbusFailure(error.value, "could not subscribe on $path")
        try {
            val handle = g_variant_get_child_value(reply, 0u)
            val negotiated = g_variant_get_child_value(reply, 1u)
            try {
                if (handle == null || negotiated == null) throw IOException("BlueZ sent a bad subscription reply")
                mtu = g_variant_get_uint16(negotiated).toInt().coerceAtLeast(MIN_MTU)
                val index = g_variant_get_handle(handle)
                val list = descriptors.value ?: throw IOException("BlueZ sent no file descriptor")
                if (index < 0 || index >= g_unix_fd_list_get_length(list)) throw IOException("BlueZ sent a bad file descriptor")
                // g_unix_fd_list_get hands out a duplicate, so our copy outlives the reply and the list it came from.
                val fdError = alloc<CPointerVar<GError>>()
                fdError.value = null
                val descriptor = g_unix_fd_list_get(list, index, fdError.ptr)
                if (descriptor < 0) throw dbusFailure(fdError.value, "could not take the notification descriptor")
                descriptor
            } finally {
                g_variant_unref(handle)
                g_variant_unref(negotiated)
            }
        } finally {
            g_variant_unref(reply)
            descriptors.value?.let(::g_object_unref)
        }
    }

    private fun writeValue(connection: CPointer<GDBusConnection>, path: String, frame: ByteArray) = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        val byteType = g_variant_type_new("y".cstr)
        try {
            // g_variant_new_fixed_array holds the bytes rather than copying them, so the pinned array stays
            // alive for as long as the call takes to put the frame on the wire.
            frame.usePinned { pinned ->
                val value = if (frame.isEmpty()) {
                    g_variant_new_array(byteType, null, 0.convert())
                } else {
                    g_variant_new_fixed_array(byteType, pinned.addressOf(0), frame.size.convert(), 1.convert())
                }
                val children = allocArray<CPointerVar<GVariant>>(2)
                children[0] = value
                children[1] = emptyDictionary()
                val reply = g_dbus_connection_call_sync(
                    connection,
                    "org.bluez".cstr,
                    path.cstr,
                    GATT_CHARACTERISTIC.cstr,
                    "WriteValue".cstr,
                    g_variant_new_tuple(children, 2.convert()),
                    null,
                    G_DBUS_CALL_FLAGS_NONE,
                    CALL_MS,
                    null,
                    error.ptr,
                ) ?: throw dbusFailure(error.value, "write refused")
                g_variant_unref(reply)
            }
        } finally {
            g_variant_type_free(byteType)
        }
    }

    /** The services and characteristics of the device at [devicePath]; BlueZ lists every device's together. */
    private fun readGatt(connection: CPointer<GDBusConnection>, devicePath: String): GattObjects {
        val reply = enumerate(connection)
        val map = g_variant_get_child_value(reply, 0u)
        if (map == null) {
            g_variant_unref(reply)
            return GattObjects(emptyList(), emptyList())
        }
        try {
            val services = mutableListOf<BluezService>()
            val chars = mutableListOf<BluezCharacteristic>()
            val iterator = g_variant_iter_new(map) ?: return GattObjects(services, chars)
            try {
                while (true) {
                    val entry = g_variant_iter_next_value(iterator) ?: break
                    try {
                        val path = g_variant_get_child_value(entry, 0u) ?: continue
                        val interfaces = g_variant_get_child_value(entry, 1u)
                        try {
                            val text = pathString(path)
                            if (interfaces != null && text.startsWith("$devicePath/")) {
                                lookup(interfaces, GATT_SERVICE)?.let { properties ->
                                    stringProperty(properties, "UUID")?.let { services += BluezService(text, it) }
                                    g_variant_unref(properties)
                                }
                                lookup(interfaces, GATT_CHARACTERISTIC)?.let { properties ->
                                    val uuid = stringProperty(properties, "UUID")
                                    if (uuid != null) chars += BluezCharacteristic(text, uuid, mtuOf(properties), characteristicFlags(properties))
                                    g_variant_unref(properties)
                                }
                            }
                        } finally {
                            g_variant_unref(path)
                            interfaces?.let(::g_variant_unref)
                        }
                    } finally {
                        g_variant_unref(entry)
                    }
                }
            } finally {
                g_variant_iter_free(iterator)
            }
            return GattObjects(services, chars)
        } finally {
            g_variant_unref(map)
            g_variant_unref(reply)
        }
    }

    private companion object {
        const val DEVICE = "org.bluez.Device1"
        const val GATT_SERVICE = "org.bluez.GattService1"
        const val GATT_CHARACTERISTIC = "org.bluez.GattCharacteristic1"

        /** The raw characteristic JBL's security modes 1 and 3 use for their extra handshake steps. */
        const val RAW = "65786365-6c70-6f69-6e74-2e636f6d0003"

        const val UNOPENED = 0
        const val OPENING = 1
        const val OPENED = 2
        const val CLOSED = 3
        const val NO_FD = -1

        const val MAX_FRAME = 4096
        const val CALL_MS = 10_000
        const val CONNECT_MS = 15_000
        const val RESOLVE_MS = 10_000L
        const val POLL_MS = 250L
        const val BOND_MS = 60_000L

    }
}

/**
 * A property GATT channel over BlueZ: a service whose characteristics are each read, written and notified on their own,
 * carried as [GattEnvelope] frames with the alias numbers in [aliases]. Every characteristic that notifies is subscribed;
 * reads answer through [reads] like notifications.
 */
internal class LinuxPropertyGatt(
    private val address: String,
    private val aliases: Map<Int, String>,
    private val log: ((String) -> Unit)?,
) : PropertyGattChannel {
    private val writeLock = Mutex()
    private val state = AtomicInt(UNOPENED)
    private val notifyDescriptors = AtomicReference<List<Pair<Int, Int>>>(emptyList())
    private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
    private val sentBytes = AtomicInt(0)
    private val receivedBytes = AtomicInt(0)
    private var scope: CoroutineScope? = null
    private var characteristics: Map<Int, BluezCharacteristic> = emptyMap()

    override val readable: Set<Int> get() = characteristics.filterValues { it.readable }.keys
    override val writable: Set<Int> get() = characteristics.filterValues { it.writable }.keys
    override val traffic: String get() = "${sentBytes.load()} bytes sent, ${receivedBytes.load()} received"

    override suspend fun connect() {
        if (!state.compareAndSet(UNOPENED, OPENING)) throw IOException("link is already closed or connected")
        try {
            withContext(Dispatchers.IO) {
                val device = onBus { findDevice(it, address) }
                    ?: throw IOException("BlueZ knows no device at $address")
                onBus { connectDevice(it, device.path) }
                val found = awaitCharacteristics(device.path)
                val map = propertyCharacteristics(found, aliases)
                if (map.isEmpty()) throw IOException("no compatible control characteristics")
                characteristics = map
                val fds = mutableListOf<Pair<Int, Int>>()
                onBus { connection ->
                    for ((id, characteristic) in map) {
                        if (!characteristic.notifying) continue
                        try {
                            fds += id to acquireNotify(connection, characteristic.path)
                        } catch (e: IOException) {
                            log?.invoke("gatt: subscribe ${id.toString(16)} refused: ${e.message}")
                        }
                    }
                }
                notifyDescriptors.value = fds
            }
            if (state.load() == CLOSED) throw IOException("closed")
            val active = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope = active
            for ((id, descriptor) in notifyDescriptors.value) {
                active.launch {
                    try {
                        descriptorFlow(descriptor).collect { value ->
                            receivedBytes.fetchAndAdd(value.size)
                            incoming.trySend(GattEnvelope.received(id, value))
                        }
                    } catch (e: Throwable) {
                        if (state.load() != CLOSED) {
                            log?.invoke("gatt: notification closed: ${e.message}")
                            incoming.close(IOException("gatt closed"))
                            close()
                        }
                    }
                }
            }
            if (!state.compareAndSet(OPENING, OPENED)) throw IOException("closed")
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    override suspend fun send(frame: ByteArray): Unit = writeLock.withLock {
        if (state.load() != OPENED) throw IOException("not connected")
        val out = GattEnvelope.out(frame) ?: throw IOException("not an envelope")
        val characteristic = characteristics[out.short]
            ?: throw IOException("no characteristic ${out.short.toString(16)}")
        if (out.operation == GattEnvelope.READ) {
            val value = withContext(Dispatchers.IO) {
                onBus { connection -> readCharacteristic(connection, characteristic.path) }
            }
            sentBytes.fetchAndAdd(frame.size)
            receivedBytes.fetchAndAdd(value.size)
            incoming.trySend(GattEnvelope.received(out.short, value))
            log?.invoke("read ${out.short.toString(16).padStart(4, '0')} ${value.hex()}")
        } else {
            withContext(Dispatchers.IO) {
                onBus { connection -> writeValue(connection, characteristic.path, out.value) }
            }
            sentBytes.fetchAndAdd(out.value.size)
            log?.invoke("send ${out.short.toString(16).padStart(4, '0')} ${out.value.hex()}")
        }
    }

    override fun reads(): Flow<ByteArray> = incoming.receiveAsFlow()

    override fun close() {
        state.store(CLOSED)
        scope?.cancel()
        scope = null
        val descriptors = notifyDescriptors.value
        notifyDescriptors.value = emptyList()
        for ((_, descriptor) in descriptors) {
            shutdown(descriptor, SHUT_RDWR)
            closeDescriptor(descriptor)
        }
        characteristics = emptyMap()
        incoming.close(IOException("closed"))
    }

    private suspend fun awaitCharacteristics(devicePath: String): GattObjects {
        val started = TimeSource.Monotonic.markNow()
        while (true) {
            if (state.load() == CLOSED) throw IOException("closed")
            val found = onBus { readGatt(it, devicePath) }
            if (found.chars.any { c -> aliases.values.any { sameUuid(c.uuid, it) } }) return found
            if (started.elapsedNow().inWholeMilliseconds > RESOLVE_MS) {
                throw IOException("no compatible control characteristic over LE at $devicePath")
            }
            delay(POLL_MS)
        }
    }

    private fun descriptorFlow(descriptor: Int): Flow<ByteArray> = flow {
        val buffer = ByteArray(MAX_FRAME)
        while (true) {
            val count = awaitNotification(descriptor, buffer)
            if (count <= 0) throw IOException("GATT channel closed")
            emit(buffer.copyOf(count))
        }
    }

    private fun awaitNotification(descriptor: Int, buffer: ByteArray): Int = memScoped {
        val waiting = alloc<pollfd>()
        waiting.fd = descriptor
        waiting.events = POLLIN.convert()
        waiting.revents = 0
        var taken = -1
        while (taken <= 0) {
            if (state.load() == CLOSED) return@memScoped -1
            if (poll(waiting.ptr, 1.convert(), -1) < 0) {
                if (errno != EINTR) return@memScoped -1
            } else {
                val count = buffer.usePinned { posixRead(descriptor, it.addressOf(0), buffer.size.convert()) }
                when {
                    count > 0L -> taken = count.toInt()
                    count == 0L -> return@memScoped -1
                    errno != EAGAIN && errno != EWOULDBLOCK && errno != EINTR -> return@memScoped -1
                }
            }
        }
        taken
    }

    private fun <T> onBus(block: (CPointer<GDBusConnection>) -> T): T = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        val connection = g_bus_get_sync(G_BUS_TYPE_SYSTEM, null, error.ptr)
            ?: throw dbusFailure(error.value, "could not connect to the system D-Bus")
        try {
            block(connection)
        } finally {
            g_object_unref(connection)
        }
    }

    private fun findDevice(connection: CPointer<GDBusConnection>, address: String): BluezDevice? {
        val reply = enumerate(connection)
        val map = g_variant_get_child_value(reply, 0u)
        if (map == null) {
            g_variant_unref(reply)
            return null
        }
        try {
            val iterator = g_variant_iter_new(map) ?: return null
            try {
                while (true) {
                    val entry = g_variant_iter_next_value(iterator) ?: break
                    try {
                        val path = g_variant_get_child_value(entry, 0u) ?: continue
                        val interfaces = g_variant_get_child_value(entry, 1u)
                        try {
                            val properties = interfaces?.let { lookup(it, DEVICE) }
                            try {
                                if (properties != null) {
                                    val itsAddress = stringProperty(properties, "Address")
                                    if (itsAddress != null && itsAddress.equals(address, ignoreCase = true)) {
                                        return BluezDevice(pathString(path), booleanProperty(properties, "Paired"))
                                    }
                                }
                            } finally {
                                properties?.let(::g_variant_unref)
                            }
                        } finally {
                            g_variant_unref(path)
                            interfaces?.let(::g_variant_unref)
                        }
                    } finally {
                        g_variant_unref(entry)
                    }
                }
            } finally {
                g_variant_iter_free(iterator)
            }
            return null
        } finally {
            g_variant_unref(map)
            g_variant_unref(reply)
        }
    }

    private fun connectDevice(connection: CPointer<GDBusConnection>, path: String) {
        try {
            val reply = call(connection, path, DEVICE, "Connect", g_variant_new("()".cstr), CONNECT_MS)
            g_variant_unref(reply)
        } catch (e: IOException) {
            log?.invoke("connect: ${e.message}")
        }
    }

    private fun enumerate(connection: CPointer<GDBusConnection>): CPointer<GVariant> = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        g_dbus_connection_call_sync(
            connection,
            "org.bluez".cstr,
            "/".cstr,
            "org.freedesktop.DBus.ObjectManager".cstr,
            "GetManagedObjects".cstr,
            g_variant_new("()".cstr),
            null,
            G_DBUS_CALL_FLAGS_NONE,
            CALL_MS,
            null,
            error.ptr,
        ) ?: throw dbusFailure(error.value, "could not enumerate BlueZ objects")
    }

    private fun call(
        connection: CPointer<GDBusConnection>,
        path: String,
        iface: String,
        method: String,
        parameters: CPointer<GVariant>?,
        timeout: Int,
    ): CPointer<GVariant> = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        g_dbus_connection_call_sync(
            connection,
            "org.bluez".cstr,
            path.cstr,
            iface.cstr,
            method.cstr,
            parameters,
            null,
            G_DBUS_CALL_FLAGS_NONE,
            timeout,
            null,
            error.ptr,
        ) ?: throw dbusFailure(error.value, "$method failed")
    }

    private fun readGatt(connection: CPointer<GDBusConnection>, devicePath: String): GattObjects {
        val reply = enumerate(connection)
        val map = g_variant_get_child_value(reply, 0u)
        if (map == null) {
            g_variant_unref(reply)
            return GattObjects(emptyList(), emptyList())
        }
        try {
            val services = mutableListOf<BluezService>()
            val chars = mutableListOf<BluezCharacteristic>()
            val iterator = g_variant_iter_new(map) ?: return GattObjects(services, chars)
            try {
                while (true) {
                    val entry = g_variant_iter_next_value(iterator) ?: break
                    try {
                        val path = g_variant_get_child_value(entry, 0u) ?: continue
                        val interfaces = g_variant_get_child_value(entry, 1u)
                        try {
                            val text = pathString(path)
                            if (interfaces != null && text.startsWith("$devicePath/")) {
                                lookup(interfaces, GATT_SERVICE)?.let { properties ->
                                    stringProperty(properties, "UUID")?.let { services += BluezService(text, it) }
                                    g_variant_unref(properties)
                                }
                                lookup(interfaces, GATT_CHARACTERISTIC)?.let { properties ->
                                    val uuid = stringProperty(properties, "UUID")
                                    if (uuid != null) chars += BluezCharacteristic(text, uuid, mtuOf(properties), characteristicFlags(properties))
                                    g_variant_unref(properties)
                                }
                            }
                        } finally {
                            g_variant_unref(path)
                            interfaces?.let(::g_variant_unref)
                        }
                    } finally {
                        g_variant_unref(entry)
                    }
                }
            } finally {
                g_variant_iter_free(iterator)
            }
            return GattObjects(services, chars)
        } finally {
            g_variant_unref(map)
            g_variant_unref(reply)
        }
    }

    private fun acquireNotify(connection: CPointer<GDBusConnection>, path: String): Int = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        val descriptors = alloc<CPointerVar<GUnixFDList>>()
        descriptors.value = null
        val reply = g_dbus_connection_call_with_unix_fd_list_sync(
            connection,
            "org.bluez".cstr,
            path.cstr,
            GATT_CHARACTERISTIC.cstr,
            "AcquireNotify".cstr,
            options(),
            null,
            G_DBUS_CALL_FLAGS_NONE,
            CALL_MS,
            null,
            descriptors.ptr,
            null,
            error.ptr,
        ) ?: throw dbusFailure(error.value, "could not subscribe on $path")
        try {
            val handle = g_variant_get_child_value(reply, 0u)
            val negotiated = g_variant_get_child_value(reply, 1u)
            try {
                if (handle == null || negotiated == null) throw IOException("BlueZ sent a bad subscription reply")
                val index = g_variant_get_handle(handle)
                val list = descriptors.value ?: throw IOException("BlueZ sent no file descriptor")
                if (index < 0 || index >= g_unix_fd_list_get_length(list)) throw IOException("BlueZ sent a bad file descriptor")
                val fdError = alloc<CPointerVar<GError>>()
                fdError.value = null
                val descriptor = g_unix_fd_list_get(list, index, fdError.ptr)
                if (descriptor < 0) throw dbusFailure(fdError.value, "could not take the notification descriptor")
                descriptor
            } finally {
                handle?.let(::g_variant_unref)
                negotiated?.let(::g_variant_unref)
            }
        } finally {
            g_variant_unref(reply)
            descriptors.value?.let(::g_object_unref)
        }
    }

    private fun readCharacteristic(connection: CPointer<GDBusConnection>, path: String): ByteArray {
        val reply = call(connection, path, GATT_CHARACTERISTIC, "ReadValue", options(), CALL_MS)
        val value = g_variant_get_child_value(reply, 0u)
        try {
            if (value == null) throw IOException("empty value")
            val size = g_variant_get_size(value).toInt()
            val data = g_variant_get_data(value) ?: throw IOException("empty value")
            return ByteArray(size) { data.reinterpret<ByteVar>()[it] }
        } finally {
            value?.let(::g_variant_unref)
            g_variant_unref(reply)
        }
    }

    private fun writeValue(connection: CPointer<GDBusConnection>, path: String, frame: ByteArray) = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        val byteType = g_variant_type_new("y".cstr)
        try {
            frame.usePinned { pinned ->
                val value = if (frame.isEmpty()) {
                    g_variant_new_array(byteType, null, 0.convert())
                } else {
                    g_variant_new_fixed_array(byteType, pinned.addressOf(0), frame.size.convert(), 1.convert())
                }
                val children = allocArray<CPointerVar<GVariant>>(2)
                children[0] = value
                children[1] = emptyDictionary()
                val reply = g_dbus_connection_call_sync(
                    connection,
                    "org.bluez".cstr,
                    path.cstr,
                    GATT_CHARACTERISTIC.cstr,
                    "WriteValue".cstr,
                    g_variant_new_tuple(children, 2.convert()),
                    null,
                    G_DBUS_CALL_FLAGS_NONE,
                    CALL_MS,
                    null,
                    error.ptr,
                ) ?: throw dbusFailure(error.value, "write refused")
                g_variant_unref(reply)
            }
        } finally {
            g_variant_type_free(byteType)
        }
    }

    private companion object {
        const val DEVICE = "org.bluez.Device1"
        const val GATT_SERVICE = "org.bluez.GattService1"
        const val GATT_CHARACTERISTIC = "org.bluez.GattCharacteristic1"
        const val UNOPENED = 0
        const val OPENING = 1
        const val OPENED = 2
        const val CLOSED = 3
        const val MAX_FRAME = 4096
        const val CALL_MS = 10_000
        const val CONNECT_MS = 15_000
        const val RESOLVE_MS = 10_000L
        const val POLL_MS = 250L
    }
}

/** The earbuds BlueZ knows: which object they are, and whether they are paired already. */
private class BluezDevice(val path: String, val paired: Boolean)

/** One BlueZ GATT object: its path and what it is. */
internal class BluezService(val path: String, val uuid: String)

internal class BluezCharacteristic(val path: String, val uuid: String, val mtu: Int, val flags: Set<String> = emptySet()) {
    fun inService(service: String): Boolean = path.startsWith("$service/")
    val readable: Boolean get() = "read" in flags
    val writable: Boolean get() = "write" in flags || "write-without-response" in flags
    val notifying: Boolean get() = "notify" in flags || "indicate" in flags
}

internal fun characteristicFlags(properties: CPointer<GVariant>): Set<String> {
    val value = g_variant_lookup_value(properties, "Flags".cstr, null) ?: return emptySet()
    return try {
        buildSet {
            var index = 0uL
            val count = g_variant_n_children(value)
            while (index < count) {
                val child = g_variant_get_child_value(value, index)
                try {
                    g_variant_get_string(child, null)?.toKString()?.let(::add)
                } finally {
                    g_variant_unref(child)
                }
                index++
            }
        }
    } finally {
        g_variant_unref(value)
    }
}

/** The services and characteristics BlueZ has discovered for one device. */
internal class GattObjects(val services: List<BluezService>, val chars: List<BluezCharacteristic>) {
    /** The characteristic [uuid] in the service [service]; where it is not there, any of the device's, unless [onlyThere]. */
    fun characteristic(service: String, uuid: String, onlyThere: Boolean = false): BluezCharacteristic? {
        val paths = services.filter { sameUuid(it.uuid, service) }.map { it.path }
        val matching = chars.filter { sameUuid(it.uuid, uuid) }
        return matching.firstOrNull { c -> paths.any(c::inService) } ?: if (onlyThere) null else matching.firstOrNull()
    }
}

/** BlueZ writes UUIDs in lowercase; some brands' tables write theirs in capitals. */
internal fun sameUuid(a: String, b: String): Boolean = a.equals(b, ignoreCase = true)

/** The characteristics of [found] matching the aliases, by alias number. */
internal fun propertyCharacteristics(found: GattObjects, aliases: Map<Int, String>): Map<Int, BluezCharacteristic> =
    aliases.mapNotNull { (id, uuid) -> found.chars.firstOrNull { sameUuid(it.uuid, uuid) }?.let { id to it } }.toMap()

private fun closeDescriptor(descriptor: Int) {
    platform.posix.close(descriptor)
}

private fun pathString(path: CPointer<GVariant>): String = g_variant_get_string(path, null)?.toKString() ?: ""

/** One interface's properties out of an object's interface dictionary. */
private fun lookup(interfaces: CPointer<GVariant>, iface: String): CPointer<GVariant>? =
    g_variant_lookup_value(interfaces, iface.cstr, null)

/** The MTU BlueZ reports for a characteristic, or the least one where it does not say. */
private fun mtuOf(properties: CPointer<GVariant>): Int {
    val value = g_variant_lookup_value(properties, "MTU".cstr, null) ?: return MIN_MTU
    return try {
        g_variant_get_uint16(value).toInt().coerceAtLeast(MIN_MTU)
    } finally {
        g_variant_unref(value)
    }
}

/** An empty options dictionary, which every BlueZ GATT method takes as its last argument. */
private fun emptyDictionary(): CPointer<GVariant>? = memScoped {
    val type = g_variant_type_new("{sv}".cstr)
    try {
        g_variant_new_array(type, null, 0.convert())
    } finally {
        g_variant_type_free(type)
    }
}

/** The `(a{sv})` every option-taking BlueZ GATT method expects, with nothing asked for. */
private fun options(): CPointer<GVariant>? = memScoped {
    val children = allocArray<CPointerVar<GVariant>>(1)
    children[0] = emptyDictionary()
    g_variant_new_tuple(children, 1.convert())
}

private fun ByteArray.hex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
