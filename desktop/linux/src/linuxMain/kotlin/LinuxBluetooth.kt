@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.brands.Brands
import io.github.omegadestroyer.pairfree.linux.gio.G_BUS_TYPE_SYSTEM
import io.github.omegadestroyer.pairfree.linux.gio.G_DBUS_CALL_FLAGS_NONE
import io.github.omegadestroyer.pairfree.linux.gio.G_DBUS_SIGNAL_FLAGS_NONE
import io.github.omegadestroyer.pairfree.linux.gio.GDBusConnection
import io.github.omegadestroyer.pairfree.linux.gio.GError
import io.github.omegadestroyer.pairfree.linux.gio.GMainLoop
import io.github.omegadestroyer.pairfree.linux.gio.GVariant
import io.github.omegadestroyer.pairfree.linux.gio.g_bus_get_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_call_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_signal_subscribe
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_signal_unsubscribe
import io.github.omegadestroyer.pairfree.linux.gio.g_error_free
import io.github.omegadestroyer.pairfree.linux.gio.g_main_context_new
import io.github.omegadestroyer.pairfree.linux.gio.g_main_context_pop_thread_default
import io.github.omegadestroyer.pairfree.linux.gio.g_main_context_push_thread_default
import io.github.omegadestroyer.pairfree.linux.gio.g_main_context_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_main_loop_new
import io.github.omegadestroyer.pairfree.linux.gio.g_main_loop_run
import io.github.omegadestroyer.pairfree.linux.gio.g_main_loop_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_object_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_boolean
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_child_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_string
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_free
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_next_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_lookup_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_n_children
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_unref
import io.github.omegadestroyer.pairfree.protocol.Identify
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.io.IOException

internal data class BluezDeviceRecord(
    val address: String,
    val name: String,
    val paired: Boolean,
    val icon: String?,
    val uuids: List<String>,
)

/** What one BlueZ ObjectManager reply says: the devices it knows, and whether an adapter is powered on. */
internal data class BluezSnapshot(val devices: List<BluezDeviceRecord>, val powered: Boolean)

internal fun BluezDeviceRecord.toPaired(): Paired? {
    if (!paired) return null
    val audio = icon?.startsWith("audio-") == true || uuids.any { it.lowercase() in audioServiceUuids }
    if (!audio) return null
    val maker = Identify.maker(name, uuids) ?: return null
    return Brands[maker].paired(address, name, uuids)
}

class LinuxBluetooth {
    fun pairedEarbuds(): List<Paired> = readBluez().devices.mapNotNull(BluezDeviceRecord::toPaired).sortedBy { it.name }

    /**
     * Calls [onChange] whenever BlueZ's paired-device list or a device's properties change. Blocks the calling thread in
     * GLib's main loop until the process exits; run it on its own IO thread. The signal carries no device data, so the
     * caller re-reads the snapshot.
     *
     * This runs its own [GMainContext][io.github.omegadestroyer.pairfree.linux.gio.GMainContext] rather than the
     * implicit global-default one: AppWindow.kt's `g_application_run` already owns and iterates the default context for
     * GTK, and GLib does not let two threads iterate one context at once, so a connection and loop built against it here
     * would never actually dispatch. Pushing a fresh context as this thread's default before connecting to the bus makes
     * the new connection dispatch its signals on that context instead.
     */
    fun watch(onChange: () -> Unit) {
        val ref = StableRef.create(onChange)
        try {
            val context = g_main_context_new() ?: throw IOException("could not create a GLib main context")
            g_main_context_push_thread_default(context)
            try {
                memScoped {
                    val error = alloc<CPointerVar<GError>>()
                    error.value = null
                    val connection = g_bus_get_sync(G_BUS_TYPE_SYSTEM, null, error.ptr)
                        ?: throw dbusFailure(error.value, "could not connect to the system D-Bus")
                    try {
                        val loop = g_main_loop_new(context, 0)
                            ?: throw IOException("could not create a GLib main loop")
                        // Narrowed to what a paired-device list actually changes: the object manager's add/remove (a device
                        // appears or is removed) and a device's own PropertiesChanged (paired, connected, name, ...). The
                        // original, unfiltered subscribe to every "org.bluez" signal also fired on nearly every advertisement
                        // a concurrent LE scan sees (DuplicateData: true), which woke this far more than the poll it replaced.
                        val subscriptions = listOf(
                            g_dbus_connection_signal_subscribe(
                                connection,
                                "org.bluez".cstr,
                                "org.freedesktop.DBus.ObjectManager".cstr,
                                "InterfacesAdded".cstr,
                                "/".cstr,
                                null,
                                G_DBUS_SIGNAL_FLAGS_NONE,
                                staticCFunction(::onBluezSignal),
                                ref.asCPointer(),
                                null,
                            ),
                            g_dbus_connection_signal_subscribe(
                                connection,
                                "org.bluez".cstr,
                                "org.freedesktop.DBus.ObjectManager".cstr,
                                "InterfacesRemoved".cstr,
                                "/".cstr,
                                null,
                                G_DBUS_SIGNAL_FLAGS_NONE,
                                staticCFunction(::onBluezSignal),
                                ref.asCPointer(),
                                null,
                            ),
                            g_dbus_connection_signal_subscribe(
                                connection,
                                "org.bluez".cstr,
                                "org.freedesktop.DBus.Properties".cstr,
                                "PropertiesChanged".cstr,
                                null,
                                "org.bluez.Device1".cstr,
                                G_DBUS_SIGNAL_FLAGS_NONE,
                                staticCFunction(::onBluezSignal),
                                ref.asCPointer(),
                                null,
                            ),
                        )
                        try {
                            g_main_loop_run(loop)
                        } finally {
                            subscriptions.forEach { g_dbus_connection_signal_unsubscribe(connection, it) }
                            g_main_loop_unref(loop)
                        }
                    } finally {
                        g_object_unref(connection)
                    }
                }
            } finally {
                g_main_context_pop_thread_default(context)
                g_main_context_unref(context)
            }
        } finally {
            ref.dispose()
        }
    }
}

private fun onBluezSignal(
    _connection: CPointer<GDBusConnection>?,
    _sender: CPointer<ByteVar>?,
    _path: CPointer<ByteVar>?,
    _interface: CPointer<ByteVar>?,
    _signal: CPointer<ByteVar>?,
    _parameters: CPointer<GVariant>?,
    userData: COpaquePointer?,
) {
    userData?.asStableRef<() -> Unit>()?.get()?.invoke()
}

private val audioServiceUuids = setOf(
    "0000110a-0000-1000-8000-00805f9b34fb",
    "0000110b-0000-1000-8000-00805f9b34fb",
    "00001108-0000-1000-8000-00805f9b34fb",
    "0000111e-0000-1000-8000-00805f9b34fb",
)

private fun readBluez(): BluezSnapshot = memScoped {
    val error = alloc<CPointerVar<GError>>()
    error.value = null

    val connection = g_bus_get_sync(G_BUS_TYPE_SYSTEM, null, error.ptr)
        ?: throw dbusFailure(error.value, "could not connect to the system D-Bus")

    val objects = g_dbus_connection_call_sync(
        connection,
        "org.bluez".cstr,
        "/".cstr,
        "org.freedesktop.DBus.ObjectManager".cstr,
        "GetManagedObjects".cstr,
        g_variant_new("()".cstr),
        null,
        G_DBUS_CALL_FLAGS_NONE,
        5_000,
        null,
        error.ptr,
    ) ?: run {
        val failure = dbusFailure(error.value, "could not enumerate BlueZ objects")
        g_object_unref(connection)
        throw failure
    }

    try {
        val managedObjects = g_variant_get_child_value(objects, 0uL)
            ?: throw IOException("BlueZ returned an invalid ObjectManager reply")
        try {
            val iterator = g_variant_iter_new(managedObjects)
                ?: throw IOException("BlueZ returned an invalid object list")
            try {
                val devices = mutableListOf<BluezDeviceRecord>()
                var powered = false
                while (true) {
                    val entry = g_variant_iter_next_value(iterator) ?: break
                    try {
                        val interfaces = g_variant_get_child_value(entry, 1uL)
                        try {
                            g_variant_lookup_value(interfaces, "org.bluez.Device1".cstr, null)?.let { properties ->
                                try {
                                    deviceRecord(properties)?.let(devices::add)
                                } finally {
                                    g_variant_unref(properties)
                                }
                            }
                            g_variant_lookup_value(interfaces, "org.bluez.Adapter1".cstr, null)?.let { adapter ->
                                try {
                                    if (booleanProperty(adapter, "Powered")) powered = true
                                } finally {
                                    g_variant_unref(adapter)
                                }
                            }
                        } finally {
                            g_variant_unref(interfaces)
                        }
                    } finally {
                        g_variant_unref(entry)
                    }
                }
                BluezSnapshot(devices, powered)
            } finally {
                g_variant_iter_free(iterator)
            }
        } finally {
            g_variant_unref(managedObjects)
        }
    } finally {
        g_variant_unref(objects)
        g_object_unref(connection)
    }
}

/** True when a Bluetooth adapter is present and switched on; no adapter or an unreachable BlueZ reads as off. */
internal fun bluezPowered(): Boolean = try {
    readBluez().powered
} catch (_: IOException) {
    false
}

private fun deviceRecord(properties: CPointer<GVariant>): BluezDeviceRecord? {
    val address = stringProperty(properties, "Address") ?: return null
    val name = stringProperty(properties, "Name")?.takeIf(String::isNotBlank)
        ?: stringProperty(properties, "Alias")?.takeIf(String::isNotBlank)
        ?: address
    return BluezDeviceRecord(
        address = address,
        name = name,
        paired = booleanProperty(properties, "Paired"),
        icon = stringProperty(properties, "Icon"),
        uuids = stringArrayProperty(properties, "UUIDs"),
    )
}

internal fun stringProperty(properties: CPointer<GVariant>, name: String): String? {
    val value = g_variant_lookup_value(properties, name.cstr, null) ?: return null
    return try {
        g_variant_get_string(value, null)?.toKString()
    } finally {
        g_variant_unref(value)
    }
}

internal fun booleanProperty(properties: CPointer<GVariant>, name: String): Boolean {
    val value = g_variant_lookup_value(properties, name.cstr, null) ?: return false
    return try {
        g_variant_get_boolean(value) != 0
    } finally {
        g_variant_unref(value)
    }
}

private fun stringArrayProperty(properties: CPointer<GVariant>, name: String): List<String> {
    val value = g_variant_lookup_value(properties, name.cstr, null) ?: return emptyList()
    try {
        return buildList {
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

internal fun dbusFailure(error: CPointer<GError>?, fallback: String): IOException {
    val message = error?.pointed?.message?.toKString() ?: fallback
    error?.let(::g_error_free)
    return IOException(message)
}
