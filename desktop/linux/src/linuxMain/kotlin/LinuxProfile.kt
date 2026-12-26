@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.linux.gio.GDBusConnection
import io.github.omegadestroyer.pairfree.linux.gio.GDBusInterfaceVTable
import io.github.omegadestroyer.pairfree.linux.gio.GDBusMethodInvocation
import io.github.omegadestroyer.pairfree.linux.gio.GError
import io.github.omegadestroyer.pairfree.linux.gio.GMainContext
import io.github.omegadestroyer.pairfree.linux.gio.GUnixFDList
import io.github.omegadestroyer.pairfree.linux.gio.GVariant
import io.github.omegadestroyer.pairfree.linux.gio.GVariantBuilder
import io.github.omegadestroyer.pairfree.linux.gio.G_BUS_TYPE_SYSTEM
import io.github.omegadestroyer.pairfree.linux.gio.G_DBUS_CALL_FLAGS_NONE
import io.github.omegadestroyer.pairfree.linux.gio.G_VARIANT_TYPE_VARDICT
import io.github.omegadestroyer.pairfree.linux.gio.g_bus_get_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_call_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_register_object
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_method_invocation_get_message
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_method_invocation_return_dbus_error
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_method_invocation_return_value
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_message_get_unix_fd_list
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_node_info_lookup_interface
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_node_info_new_for_xml
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_node_info_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_main_context_invoke
import io.github.omegadestroyer.pairfree.linux.gio.g_main_context_new
import io.github.omegadestroyer.pairfree.linux.gio.g_main_context_pop_thread_default
import io.github.omegadestroyer.pairfree.linux.gio.g_main_context_push_thread_default
import io.github.omegadestroyer.pairfree.linux.gio.g_main_context_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_main_loop_new
import io.github.omegadestroyer.pairfree.linux.gio.g_main_loop_run
import io.github.omegadestroyer.pairfree.linux.gio.g_main_loop_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_object_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_unix_fd_list_get
import io.github.omegadestroyer.pairfree.linux.gio.g_unix_fd_list_get_length
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_add_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_end
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_init
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_child_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_handle
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_string
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_free
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_next_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_lookup_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_dict_entry
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_object_path
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_string
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_tuple
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_variant
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_unref
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.cstr
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.set
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlin.concurrent.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException

/**
 * BlueZ's `org.bluez.Profile1` mechanism for classic serial (RFCOMM) channels: the counterpart, for the classic
 * side, of [LinuxGatt]'s `AcquireNotify`/`AcquireWrite` for Bluetooth LE. A raw `socket(AF_BLUETOOTH, SOCK_STREAM,
 * BTPROTO_RFCOMM)`, which [LinuxRfcommLink] opened directly before this, is refused outright by Flatpak's sandbox
 * (`flatpak/io.github.omegadestroyer.PairFree.yml`: `errno 97`, unaffected by `--device=all`, no finish-args token
 * lifts it). Registering as a profile lets BlueZ itself open the RFCOMM socket — resolving the service's channel
 * with its own SDP client, so [LinuxSdp]'s manual lookup is no longer needed on this path — and hand the
 * already-connected socket to PairFree as a Unix file descriptor over D-Bus, which needs no raw `AF_BLUETOOTH`
 * socket in the sandboxed process at all. This is not a Flatpak-only path: it is the same, better way to open the
 * channel outside Flatpak too, so there is only one connect path, not two.
 *
 * BlueZ addresses `NewConnection` back to the same D-Bus connection `RegisterProfile` was called on, so one
 * persistent connection holds the exported object and runs its own `GMainLoop`, forever, to dispatch it
 * (`runProfileLoop`, the same dedicated-thread-and-context shape [LinuxBluetooth.watch] uses for BlueZ's change
 * signals). Every other call — `RegisterProfile` itself, `ConnectProfile`, finding the device's object path — goes
 * out on its own one-shot connection (`onBus`, the same pattern [LinuxGatt] uses for `AcquireNotify` and the
 * rest), so a blocking synchronous call never runs on the thread that must stay free to dispatch the incoming
 * `NewConnection`. `GDBusConnection` is documented safe to call from any thread, so issuing `RegisterProfile` for a
 * UUID registered after the loop has already started is just another call on the same persistent connection,
 * made from whichever thread asked to connect.
 */
internal object LinuxProfile {
    private val startLock = Mutex()
    private var loopLaunched = false
    private val registeredUuids = mutableSetOf<String>()
    private val connectionDeferred = CompletableDeferred<CPointer<GDBusConnection>>()
    private val contextDeferred = CompletableDeferred<CPointer<GMainContext>>()

    /** The pending device connections, keyed by the BlueZ device object path: completed from the GLib thread's `NewConnection` callback. */
    private val pending = AtomicReference<Map<String, CompletableDeferred<Int>>>(emptyMap())

    // Shared mutable state across threads needs no explicit visibility annotation under Kotlin/Native's current
    // memory model (the same way LinuxTray's connection/registration fields are plain `var`s); this is the most
    // recent connect() call's logger, read from the GLib dispatch thread's NewConnection/RequestDisconnection callbacks.
    private var log: ((String) -> Unit)? = null

    /** Opens service [uuid] on [address] through BlueZ's Profile1 mechanism and returns the connected RFCOMM socket's file descriptor. */
    suspend fun connect(address: String, uuid: String, log: ((String) -> Unit)?): Int {
        this.log = log
        val normalizedAddress = normalizeBluetoothAddress(address)
        val canonical = canonicalUuid(uuid)
        ensureStarted()
        val connection = connectionDeferred.await()
        ensureRegistered(connection, canonical)

        val devicePath = withContext(Dispatchers.IO) { onBus { findDevicePath(it, normalizedAddress) } }
            ?: throw IOException("BlueZ knows no device at $normalizedAddress")
        val deferred = CompletableDeferred<Int>()
        addPending(devicePath, deferred)
        try {
            try {
                withContext(Dispatchers.IO) { onBus { connectProfile(it, devicePath, canonical) } }
                return withTimeout(CONNECT_TIMEOUT_MS) { deferred.await() }
            } catch (e: CancellationException) {
                // withTimeout (or an outer cancellation) can give up on deferred's await in the same instant BlueZ's
                // NewConnection has already completed it with a descriptor; nobody else will ever see that one, so
                // it must not leak (it never reaches handleNewConnection's own close: pending still held it then).
                if (deferred.isCompleted && !deferred.isCancelled) {
                    try {
                        platform.posix.close(deferred.getCompleted())
                    } catch (_: Throwable) {
                    }
                }
                throw e
            }
        } finally {
            removePending(devicePath)
        }
    }

    /** Starts the persistent connection and its dispatch loop, once, the first time any brand needs the classic channel. */
    private suspend fun ensureStarted() {
        if (loopLaunched) return
        startLock.withLock {
            if (loopLaunched) return@withLock
            loopLaunched = true
            CoroutineScope(Dispatchers.IO + SupervisorJob()).launch { runProfileLoop() }
        }
    }

    /**
     * Registers the profile for [uuid] on the persistent [connection], once; a later call for the same UUID is a no-op.
     * `g_dbus_connection_register_object` binds the exported object's dispatch to whichever `GMainContext` is
     * thread-default *at the moment it is called*, not to whatever context the connection itself was created under
     * (the bug this codebase's first attempt at this hit: calling it from an arbitrary `Dispatchers.IO` worker thread
     * bound dispatch to that thread's context, which nothing ever iterates, so `NewConnection` never arrived). So the
     * registration itself must run on the profile thread, where [runProfileLoop] already pushed its context; a call
     * arriving on any other thread crosses over with `g_main_context_invoke`, the thread-safe way to run code on the
     * thread that owns a `GMainContext`, used here as a one-shot "call and wait for the result" bridge.
     */
    private suspend fun ensureRegistered(connection: CPointer<GDBusConnection>, uuid: String) {
        if (uuid in registeredUuids) return
        startLock.withLock {
            if (uuid in registeredUuids) return@withLock
            val context = contextDeferred.await()
            invokeOnProfileThread(context) { registerProfile(connection, uuid) }
            registeredUuids += uuid
        }
    }

    /** Runs [block] on the thread that iterates [context] (the profile thread's loop) and suspends until it has, propagating any failure. */
    private suspend fun invokeOnProfileThread(context: CPointer<GMainContext>, block: () -> Unit) {
        val done = CompletableDeferred<Unit>()
        val ref = StableRef.create {
            try {
                block()
                done.complete(Unit)
            } catch (failure: Throwable) {
                done.completeExceptionally(failure)
            }
        }
        try {
            g_main_context_invoke(context, staticCFunction(::runInvokedOnce), ref.asCPointer())
            done.await()
        } finally {
            ref.dispose()
        }
    }

    /**
     * Runs forever on its own `GMainContext` and `GMainLoop`, the same reason [LinuxBluetooth.watch] does: `AppWindow.kt`'s
     * `g_application_run` already owns and iterates the default context for GTK, and a connection and loop built against it
     * here would never actually dispatch the exported object's incoming calls. The exported Profile1 object, and so the
     * ability to open any classic-serial brand, lives only as long as this loop runs.
     */
    private suspend fun runProfileLoop(): Unit = withContext(Dispatchers.IO) {
        try {
            memScoped {
                val error = alloc<CPointerVar<GError>>()
                error.value = null
                val context = g_main_context_new() ?: throw IOException("could not create a GLib main context")
                g_main_context_push_thread_default(context)
                contextDeferred.complete(context)
                try {
                    val connection = g_bus_get_sync(G_BUS_TYPE_SYSTEM, null, error.ptr)
                        ?: throw dbusFailure(error.value, "could not connect to the system D-Bus")
                    try {
                        connectionDeferred.complete(connection)
                        val loop = g_main_loop_new(context, 0)
                            ?: throw IOException("could not create a GLib main loop")
                        try {
                            g_main_loop_run(loop) // forever: every brand's classic channel needs this object exported
                        } finally {
                            g_main_loop_unref(loop)
                        }
                    } finally {
                        g_object_unref(connection)
                    }
                } finally {
                    g_main_context_pop_thread_default(context)
                    g_main_context_unref(context)
                }
            }
        } catch (failure: Throwable) {
            contextDeferred.completeExceptionally(failure)
            connectionDeferred.completeExceptionally(failure)
            log?.invoke("profile: could not start: ${failure.message}")
        }
    }

    /** Exports the Profile1 object for [uuid] and registers it with BlueZ's ProfileManager1, client role only (PairFree never accepts an inbound connection). */
    private fun registerProfile(connection: CPointer<GDBusConnection>, uuid: String) = memScoped {
        val path = profilePath(uuid)
        val parseError = alloc<CPointerVar<GError>>()
        parseError.value = null
        val nodeInfo = g_dbus_node_info_new_for_xml(PROFILE_XML, parseError.ptr)
            ?: throw dbusFailure(parseError.value, "could not parse the Profile1 introspection XML")
        try {
            val iface = g_dbus_node_info_lookup_interface(nodeInfo, "org.bluez.Profile1")
                ?: throw IOException("Profile1 interface missing from its own introspection XML")
            val vtable = alloc<GDBusInterfaceVTable>()
            vtable.method_call = staticCFunction(::onProfileMethod)
            vtable.get_property = null
            vtable.set_property = null
            val regError = alloc<CPointerVar<GError>>()
            regError.value = null
            val registrationId = g_dbus_connection_register_object(connection, path.cstr, iface, vtable.ptr, null, null, regError.ptr)
            if (registrationId == 0u) throw dbusFailure(regError.value, "could not export the profile object at $path")

            val builder = alloc<GVariantBuilder>()
            g_variant_builder_init(builder.ptr, G_VARIANT_TYPE_VARDICT)
            g_variant_builder_add_value(
                builder.ptr,
                g_variant_new_dict_entry(g_variant_new_string("Role"), g_variant_new_variant(g_variant_new_string("client"))),
            )
            val options = g_variant_builder_end(builder.ptr)

            val args = allocArray<CPointerVar<GVariant>>(3)
            args[0] = g_variant_new_object_path(path)
            args[1] = g_variant_new_string(uuid)
            args[2] = options
            val callError = alloc<CPointerVar<GError>>()
            callError.value = null
            val reply = g_dbus_connection_call_sync(
                connection,
                "org.bluez".cstr,
                "/org/bluez".cstr,
                "org.bluez.ProfileManager1".cstr,
                "RegisterProfile".cstr,
                g_variant_new_tuple(args, 3u),
                null,
                G_DBUS_CALL_FLAGS_NONE,
                CALL_MS,
                null,
                callError.ptr,
            ) ?: throw dbusFailure(callError.value, "RegisterProfile failed for $uuid")
            g_variant_unref(reply)
        } finally {
            g_dbus_node_info_unref(nodeInfo)
        }
    }

    /** Asks BlueZ to open the channel; BlueZ does its own SDP search for [uuid] and this call does not return until `NewConnection` has. */
    private fun connectProfile(connection: CPointer<GDBusConnection>, devicePath: String, uuid: String) = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        val args = allocArray<CPointerVar<GVariant>>(1)
        args[0] = g_variant_new_string(uuid)
        val reply = g_dbus_connection_call_sync(
            connection,
            "org.bluez".cstr,
            devicePath.cstr,
            "org.bluez.Device1".cstr,
            "ConnectProfile".cstr,
            g_variant_new_tuple(args, 1u),
            null,
            G_DBUS_CALL_FLAGS_NONE,
            CONNECT_PROFILE_MS,
            null,
            error.ptr,
        ) ?: throw dbusFailure(error.value, "ConnectProfile failed for $uuid on $devicePath")
        g_variant_unref(reply)
    }

    /** The BlueZ object path of the device at [address], the same lookup [LinuxGatt.findDevice] makes for the LE side. */
    private fun findDevicePath(connection: CPointer<GDBusConnection>, address: String): String? {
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
                        val pathValue = g_variant_get_child_value(entry, 0u) ?: continue
                        val interfaces = g_variant_get_child_value(entry, 1u)
                        try {
                            val properties = interfaces?.let { g_variant_lookup_value(it, "org.bluez.Device1".cstr, null) }
                            try {
                                if (properties != null) {
                                    val itsAddress = stringProperty(properties, "Address")
                                    if (itsAddress != null && itsAddress.equals(address, ignoreCase = true)) {
                                        return g_variant_get_string(pathValue, null)?.toKString()
                                    }
                                }
                            } finally {
                                properties?.let(::g_variant_unref)
                            }
                        } finally {
                            g_variant_unref(pathValue)
                            interfaces?.let(::g_variant_unref)
                        }
                    } finally {
                        g_variant_unref(entry)
                    }
                }
                return null
            } finally {
                g_variant_iter_free(iterator)
            }
        } finally {
            g_variant_unref(map)
            g_variant_unref(reply)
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

    /** The bus connection for one operation: GDBus caches it, so this costs a reference and no connection setup (the same `onBus` [LinuxGatt] uses). */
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

    /** Fails fast rather than clobbering an older, still-waiting connect for the same device: BlueZ's `NewConnection`
     * would otherwise be free to hand the new descriptor to whichever deferred [path] maps to last, stranding the other. */
    private fun addPending(path: String, deferred: CompletableDeferred<Int>) {
        while (true) {
            val current = pending.value
            if (path in current) throw IOException("already connecting to $path")
            if (pending.compareAndSet(current, current + (path to deferred))) return
        }
    }

    private fun removePending(path: String) {
        while (true) {
            val current = pending.value
            if (pending.compareAndSet(current, current - path)) return
        }
    }

    /**
     * BlueZ's `NewConnection(device, fd, fd_properties)`: the handle is the index of the already-dup'd descriptor in the
     * call message's fd list (the same `GUnixFDList` indexing [LinuxGatt.acquireNotify] reads for `AcquireNotify`'s reply,
     * here read off the *incoming* message instead of a reply). Refuses the connection, closing the descriptor, when
     * nothing is waiting for this device: that should not happen, since PairFree only ever calls `ConnectProfile` right
     * before waiting, but a stray call must not leak a file descriptor.
     */
    internal fun handleNewConnection(parameters: CPointer<GVariant>?, invocation: CPointer<GDBusMethodInvocation>) {
        val params = parameters
        if (params == null) {
            failNewConnection(invocation, "NewConnection with no parameters")
            return
        }
        val deviceValue = g_variant_get_child_value(params, 0u)
        val handleValue = g_variant_get_child_value(params, 1u)
        try {
            val devicePath = deviceValue?.let { g_variant_get_string(it, null)?.toKString() }
            if (devicePath == null || handleValue == null) {
                failNewConnection(invocation, "bad NewConnection parameters")
                return
            }
            val message = g_dbus_method_invocation_get_message(invocation)
            val fdList = message?.let { g_dbus_message_get_unix_fd_list(it) }
            val index = g_variant_get_handle(handleValue)
            if (fdList == null || index < 0 || index >= g_unix_fd_list_get_length(fdList)) {
                failNewConnection(invocation, "BlueZ sent no file descriptor")
                return
            }
            val descriptor = memScoped {
                val error = alloc<CPointerVar<GError>>()
                error.value = null
                // g_unix_fd_list_get hands out a duplicate, so our copy outlives this call and the list it came from.
                val fd = g_unix_fd_list_get(fdList, index, error.ptr)
                if (fd < 0) throw dbusFailure(error.value, "could not take the RFCOMM descriptor")
                fd
            }
            val deferred = pending.value[devicePath]
            if (deferred == null || !deferred.complete(descriptor)) {
                platform.posix.close(descriptor)
                failNewConnection(invocation, "no pending connect for $devicePath")
                return
            }
            g_dbus_method_invocation_return_value(invocation, null)
        } catch (failure: IOException) {
            failNewConnection(invocation, failure.message ?: "NewConnection failed")
        } finally {
            deviceValue?.let(::g_variant_unref)
            handleValue?.let(::g_variant_unref)
        }
    }

    /** `RequestDisconnection(device)`: informational only. The socket itself reads end-of-file once BlueZ or the peer actually closes it. */
    internal fun logDisconnection(parameters: CPointer<GVariant>?) {
        val deviceValue = parameters?.let { g_variant_get_child_value(it, 0u) }
        try {
            val devicePath = deviceValue?.let { g_variant_get_string(it, null)?.toKString() }
            log?.invoke("profile: BlueZ asked to disconnect $devicePath")
        } finally {
            deviceValue?.let(::g_variant_unref)
        }
    }

    private fun failNewConnection(invocation: CPointer<GDBusMethodInvocation>, reason: String) {
        log?.invoke("profile: refusing NewConnection: $reason")
        g_dbus_method_invocation_return_dbus_error(invocation, "org.bluez.Error.Rejected", reason)
    }

    /** The service UUID in BlueZ's canonical lowercase, dashed form, whatever form the brand's table wrote it in. */
    internal fun canonicalUuid(uuid: String): String {
        val hex = serviceUuidBytes(uuid).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20, 32)}"
    }

    /** One object path per UUID, since a brand with its own service (not the standard SPP UUID) needs its own registration. */
    internal fun profilePath(uuid: String): String {
        val hex = serviceUuidBytes(uuid).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return "/io/github/omegadestroyer/pairfree/profile/$hex"
    }

    private const val CALL_MS = 10_000
    private const val CONNECT_PROFILE_MS = 30_000
    private const val CONNECT_TIMEOUT_MS = 35_000L

    private const val PROFILE_XML = """<node>
  <interface name="org.bluez.Profile1">
    <method name="Release"/>
    <method name="NewConnection">
      <arg name="device" type="o" direction="in"/>
      <arg name="fd" type="h" direction="in"/>
      <arg name="fd_properties" type="a{sv}" direction="in"/>
    </method>
    <method name="RequestDisconnection">
      <arg name="device" type="o" direction="in"/>
    </method>
  </interface>
</node>"""
}

/** `GSourceFunc`: runs the closure [invokeOnProfileThread] stashed behind [data] once, on whatever thread is iterating the target context. */
private fun runInvokedOnce(data: COpaquePointer?): Int {
    data?.asStableRef<() -> Unit>()?.get()?.invoke()
    return 0 // G_SOURCE_REMOVE
}

private fun onProfileMethod(
    connection: CPointer<GDBusConnection>?,
    sender: CPointer<ByteVar>?,
    objectPath: CPointer<ByteVar>?,
    interfaceName: CPointer<ByteVar>?,
    methodName: CPointer<ByteVar>?,
    parameters: CPointer<GVariant>?,
    invocation: CPointer<GDBusMethodInvocation>?,
    userData: COpaquePointer?,
) {
    val invoked = invocation ?: return
    when (methodName?.toKString()) {
        "NewConnection" -> LinuxProfile.handleNewConnection(parameters, invoked)
        "RequestDisconnection" -> {
            LinuxProfile.logDisconnection(parameters)
            g_dbus_method_invocation_return_value(invoked, null)
        }
        // "Release" and anything else BlueZ might call: nothing to clean up, just acknowledge.
        else -> g_dbus_method_invocation_return_value(invoked, null)
    }
}
