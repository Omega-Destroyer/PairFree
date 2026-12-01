@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.linux.gio.G_BUS_TYPE_SESSION
import io.github.omegadestroyer.pairfree.linux.gio.G_DBUS_CALL_FLAGS_NONE
import io.github.omegadestroyer.pairfree.linux.gio.G_VARIANT_TYPE_VARIANT
import io.github.omegadestroyer.pairfree.linux.gio.GError
import io.github.omegadestroyer.pairfree.linux.gio.GVariant
import io.github.omegadestroyer.pairfree.linux.gio.g_bus_get_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_call_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_error_free
import io.github.omegadestroyer.pairfree.linux.gio.g_object_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_boolean
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_child_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_uint32
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_variant
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_is_of_type
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_string
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_tuple
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_unref
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.set
import kotlinx.cinterop.value

private const val SESSION_CALL_MS = 500

/**
 * What a session service's method answers to two string arguments, taken out of its variants and handed to [read]; null
 * when nothing answers.
 */
private fun <T> ask(name: String, path: String, iface: String, method: String, first: String, second: String, read: (CPointer<GVariant>) -> T): T? = memScoped {
    val error = alloc<CPointerVar<GError>>()
    error.value = null
    val connection = g_bus_get_sync(G_BUS_TYPE_SESSION, null, error.ptr)
    if (connection == null) {
        error.value?.let { g_error_free(it) }
        return@memScoped null
    }
    val arguments = allocArray<CPointerVar<GVariant>>(2)
    arguments[0] = g_variant_new_string(first)
    arguments[1] = g_variant_new_string(second)
    val reply = g_dbus_connection_call_sync(
        connection, name, path, iface, method, g_variant_new_tuple(arguments, 2u), null,
        G_DBUS_CALL_FLAGS_NONE, SESSION_CALL_MS, null, error.ptr,
    )
    g_object_unref(connection)
    if (reply == null) {
        error.value?.let { g_error_free(it) }
        return@memScoped null
    }
    var value = g_variant_get_child_value(reply, 0u)
    g_variant_unref(reply)
    while (value != null && g_variant_is_of_type(value, G_VARIANT_TYPE_VARIANT) != 0) {
        val inner = g_variant_get_variant(value)
        g_variant_unref(value)
        value = inner
    }
    value?.let { found -> read(found).also { g_variant_unref(found) } }
}

/** True when something shows StatusNotifier icons. Stock GNOME does not without an extension. */
internal fun trayHostRegistered(): Boolean = ask(
    "org.kde.StatusNotifierWatcher", "/StatusNotifierWatcher", "org.freedesktop.DBus.Properties", "Get",
    "org.kde.StatusNotifierWatcher", "IsStatusNotifierHostRegistered",
) { g_variant_get_boolean(it) != 0 } == true

/** The desktop's preference through the portal: true for dark, false for light, null when it has none or there is no portal. */
internal fun portalPrefersDark(): Boolean? {
    // Read is the older call, which every portal has.
    val scheme = ask(
        "org.freedesktop.portal.Desktop", "/org/freedesktop/portal/desktop", "org.freedesktop.portal.Settings", "Read",
        "org.freedesktop.appearance", "color-scheme",
    ) { g_variant_get_uint32(it).toInt() }
    return when (scheme) {
        1 -> true
        2 -> false
        else -> null
    }
}
