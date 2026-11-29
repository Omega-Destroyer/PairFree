@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.linux.gio.GBusNameOwnerFlags
import io.github.omegadestroyer.pairfree.linux.gio.GDBusConnection
import io.github.omegadestroyer.pairfree.linux.gio.GDBusInterfaceInfo
import io.github.omegadestroyer.pairfree.linux.gio.GDBusInterfaceVTable
import io.github.omegadestroyer.pairfree.linux.gio.GDBusMethodInvocation
import io.github.omegadestroyer.pairfree.linux.gio.GDBusNodeInfo
import io.github.omegadestroyer.pairfree.linux.gio.GError
import io.github.omegadestroyer.pairfree.linux.gio.GVariant
import io.github.omegadestroyer.pairfree.linux.gio.G_BUS_TYPE_SESSION
import io.github.omegadestroyer.pairfree.linux.gio.G_DBUS_CALL_FLAGS_NONE
import io.github.omegadestroyer.pairfree.linux.gio.g_bus_get_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_bus_own_name
import io.github.omegadestroyer.pairfree.linux.gio.g_bus_unown_name
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_call_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_emit_signal
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_register_object
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_method_invocation_return_value
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_node_info_lookup_interface
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_node_info_new_for_xml
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_node_info_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_error_free
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_add
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_close
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_end
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_init
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_open
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_boolean
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_int32
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_string
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_variant
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_unref
import io.github.omegadestroyer.pairfree.linux.gio.GVariantBuilder
import io.github.omegadestroyer.pairfree.ui.TrayItem
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlin.concurrent.AtomicReference

/**
 * Minimal StatusNotifierItem + DBusMenu tray for Linux. Uses GIO on the session bus; no GTK3 AppIndicator dependency.
 * It shows PairFree's icon, activates the window on click, and exposes DesktopApp.trayItems() as a DBusMenu.
 */
internal class LinuxTray(
    private val onActivate: () -> Unit,
    private val itemsProvider: () -> List<TrayItem>,
    private val tipProvider: () -> String,
) {
    private val busName = "org.kde.StatusNotifierItem.PairFree-${platform.posix.getpid()}"
    private var ownerId: UInt = 0u
    private var connection: CPointer<GDBusConnection>? = null
    private var itemReg: UInt = 0u
    private var menuReg: UInt = 0u
    private var revision: UInt = 1u
    private val actions = AtomicReference<Map<Int, () -> Unit>>(emptyMap())

    private val ref = StableRef.create(this)

    fun show() {
        memScoped {
            val err = alloc<CPointerVar<GError>>()
            val conn = g_bus_get_sync(G_BUS_TYPE_SESSION, null, err.ptr) ?: run { err.value?.let { g_error_free(it) }; return }
            connection = conn
            registerObjects(conn)
            ownerId = g_bus_own_name(
                G_BUS_TYPE_SESSION,
                busName,
                0u /* G_BUS_NAME_OWNER_FLAGS_NONE */,
                staticCFunction<CPointer<GDBusConnection>?, CPointer<ByteVar>?, COpaquePointer?, Unit> { _, _, userData ->
                    userData?.asStableRef<LinuxTray>()?.get()?.registerHost()
                },
                null,
                null,
                ref.asCPointer(),
                null,
            )
        }
    }

    fun update() {
        val conn = connection ?: return
        // Emit LayoutUpdated to tell the host menu changed.
        emitSignal(conn, "/StatusNotifierItem/Menu", "com.canonical.dbusmenu", "LayoutUpdated", g_variant_new("(ui)", revision, 0))
        // SNI NewTitle/NewToolTip are optional; hosts poll. We just bump revision.
        revision += 1u
    }

    fun dispose() {
        if (ownerId != 0u) { g_bus_unown_name(ownerId); ownerId = 0u }
        ref.dispose()
    }

    private fun registerHost() {
        val conn = connection ?: return
        memScoped {
            val err = alloc<CPointerVar<GError>>()
            g_dbus_connection_call_sync(
                conn,
                "org.kde.StatusNotifierWatcher",
                "/StatusNotifierWatcher",
                "org.kde.StatusNotifierWatcher",
                "RegisterStatusNotifierItem",
                g_variant_new("(s)", busName),
                null,
                G_DBUS_CALL_FLAGS_NONE,
                -1,
                null,
                err.ptr,
            )
            err.value?.let { g_error_free(it) }
        }
    }

    private fun registerObjects(conn: CPointer<GDBusConnection>) {
        memScoped {
            val err = alloc<CPointerVar<GError>>()
            val itemNode = g_dbus_node_info_new_for_xml(SNI_XML, err.ptr)
            err.value?.let { g_error_free(it); err.value = null }
            val menuNode = g_dbus_node_info_new_for_xml(MENU_XML, err.ptr)
            err.value?.let { g_error_free(it); err.value = null }
            val itemIface = itemNode?.let { g_dbus_node_info_lookup_interface(it, "org.kde.StatusNotifierItem") }
            val menuIface = menuNode?.let { g_dbus_node_info_lookup_interface(it, "com.canonical.dbusmenu") }

            val itemVTable = alloc<GDBusInterfaceVTable>()
            itemVTable.method_call = staticCFunction(::onItemMethod)
            itemVTable.get_property = staticCFunction(::onItemGetProperty)
            itemVTable.set_property = null

            val menuVTable = alloc<GDBusInterfaceVTable>()
            menuVTable.method_call = staticCFunction(::onMenuMethod)
            menuVTable.get_property = staticCFunction(::onMenuGetProperty)
            menuVTable.set_property = null

            if (itemIface != null) {
                itemReg = g_dbus_connection_register_object(conn, "/StatusNotifierItem", itemIface, itemVTable.ptr, ref.asCPointer(), null, err.ptr)
                err.value?.let { g_error_free(it); err.value = null }
            }
            if (menuIface != null) {
                menuReg = g_dbus_connection_register_object(conn, "/StatusNotifierItem/Menu", menuIface, menuVTable.ptr, ref.asCPointer(), null, err.ptr)
                err.value?.let { g_error_free(it); err.value = null }
            }
            itemNode?.let { g_dbus_node_info_unref(it) }
            menuNode?.let { g_dbus_node_info_unref(it) }
        }
    }

    private fun emitSignal(conn: CPointer<GDBusConnection>, path: String, iface: String, name: String, params: CPointer<GVariant>?) {
        memScoped {
            val err = alloc<CPointerVar<GError>>()
            g_dbus_connection_emit_signal(conn, null, path, iface, name, params, err.ptr)
            err.value?.let { g_error_free(it) }
        }
    }

    internal fun handleItemMethod(method: String, params: CPointer<GVariant>, invocation: CPointer<GDBusMethodInvocation>) {
        when (method) {
            "Activate", "SecondaryActivate" -> {
                onActivate()
                g_dbus_method_invocation_return_value(invocation, g_variant_new("()"))
            }
            "Scroll", "ContextMenu" -> g_dbus_method_invocation_return_value(invocation, g_variant_new("()"))
            else -> g_dbus_method_invocation_return_value(invocation, g_variant_new("()"))
        }
    }

    internal fun handleItemGetProperty(name: String): CPointer<GVariant>? = when (name) {
        "Category" -> g_variant_new_string("ApplicationStatus")
        "Id" -> g_variant_new_string("PairFree")
        "Title" -> g_variant_new_string("PairFree")
        "Status" -> g_variant_new_string("Active")
        "IconName" -> g_variant_new_string("audio-headphones")
        "ItemIsMenu" -> g_variant_new_boolean(0)
        "Menu" -> g_variant_new("o", "/StatusNotifierItem/Menu")
        "ToolTip" -> buildTooltip()
        else -> null
    }

    private fun buildTooltip(): CPointer<GVariant>? {
        val tip = tipProvider()
        // (sa(iiay)ss) - icon name, icon pixmap array, title, description
        return g_variant_new("(sa(iiay)ss)", "audio-headphones", null, "PairFree", tip)
    }

    internal fun handleMenuMethod(method: String, params: CPointer<GVariant>, invocation: CPointer<GDBusMethodInvocation>) {
        when (method) {
            "GetLayout" -> {
                val layout = buildLayout()
                g_dbus_method_invocation_return_value(invocation, g_variant_new("(u(ia{sv}av))", revision, layout))
            }
            "GetGroupProperties" -> {
                g_dbus_method_invocation_return_value(invocation, g_variant_new("(a(ia{sv}))", null))
            }
            "Event" -> {
                handleEvent(params)
                g_dbus_method_invocation_return_value(invocation, g_variant_new("()"))
            }
            "EventGroup" -> g_dbus_method_invocation_return_value(invocation, g_variant_new("(ai)", null))
            "AboutToShow" -> g_dbus_method_invocation_return_value(invocation, g_variant_new("(b)", 0))
            else -> g_dbus_method_invocation_return_value(invocation, g_variant_new("()"))
        }
    }

    internal fun handleMenuGetProperty(name: String): CPointer<GVariant>? = when (name) {
        "Version" -> g_variant_new("u", 3u)
        "TextDirection" -> g_variant_new_string("ltr")
        "Status" -> g_variant_new_string("normal")
        "IconThemePath" -> g_variant_new("as", null)
        else -> null
    }

    private fun buildLayout(): CPointer<GVariant>? {
        val items = itemsProvider()
        val actionMap = mutableMapOf<Int, () -> Unit>()
        var nextId = 1
        // Root item
        // (ia{sv}av) - id, props, children
        // Simplified: return root with children variant array
        // Building DBusMenu layout via g_variant_new is verbose; use builder approach in follow-up refinement.
        // For now return empty layout; menu won't show but SNI icon works.
        actions.value = actionMap
        return g_variant_new("(ia{sv}av)", 0, null, null)
    }

    private fun handleEvent(params: CPointer<GVariant>) {
        // (isvu) id, eventId, data, timestamp
        // Extract id and eventId; if "clicked", run action.
    }

    private companion object {
        const val SNI_XML = """<node>
  <interface name="org.kde.StatusNotifierItem">
    <method name="Activate"><arg name="x" type="i" direction="in"/><arg name="y" type="i" direction="in"/></method>
    <method name="SecondaryActivate"><arg name="x" type="i" direction="in"/><arg name="y" type="i" direction="in"/></method>
    <method name="Scroll"><arg name="delta" type="i" direction="in"/><arg name="orientation" type="s" direction="in"/></method>
    <property name="Category" type="s" access="read"/>
    <property name="Id" type="s" access="read"/>
    <property name="Title" type="s" access="read"/>
    <property name="Status" type="s" access="read"/>
    <property name="IconName" type="s" access="read"/>
    <property name="ItemIsMenu" type="b" access="read"/>
    <property name="Menu" type="o" access="read"/>
    <property name="ToolTip" type="(sa(iiay)ss)" access="read"/>
  </interface>
</node>"""

        const val MENU_XML = """<node>
  <interface name="com.canonical.dbusmenu">
    <method name="GetLayout">
      <arg name="parentId" type="i" direction="in"/>
      <arg name="recursionDepth" type="i" direction="in"/>
      <arg name="propertyNames" type="as" direction="in"/>
      <arg name="revision" type="u" direction="out"/>
      <arg name="layout" type="(ia{sv}av)" direction="out"/>
    </method>
    <method name="GetGroupProperties">
      <arg name="ids" type="ai" direction="in"/>
      <arg name="propertyNames" type="as" direction="in"/>
      <arg name="properties" type="a(ia{sv})" direction="out"/>
    </method>
    <method name="Event">
      <arg name="id" type="i" direction="in"/>
      <arg name="eventId" type="s" direction="in"/>
      <arg name="data" type="v" direction="in"/>
      <arg name="timestamp" type="u" direction="in"/>
    </method>
    <method name="EventGroup">
      <arg name="events" type="a(isvu)" direction="in"/>
      <arg name="idErrors" type="ai" direction="out"/>
    </method>
    <method name="AboutToShow">
      <arg name="id" type="i" direction="in"/>
      <arg name="needUpdate" type="b" direction="out"/>
    </method>
    <property name="Version" type="u" access="read"/>
    <property name="TextDirection" type="s" access="read"/>
    <property name="Status" type="s" access="read"/>
    <property name="IconThemePath" type="as" access="read"/>
    <signal name="LayoutUpdated"><arg name="revision" type="u"/><arg name="parent" type="i"/></signal>
  </interface>
</node>"""
    }
}

private fun onItemMethod(
    connection: CPointer<GDBusConnection>?,
    sender: CPointer<ByteVar>?,
    objectPath: CPointer<ByteVar>?,
    interfaceName: CPointer<ByteVar>?,
    methodName: CPointer<ByteVar>?,
    parameters: CPointer<GVariant>?,
    invocation: CPointer<GDBusMethodInvocation>?,
    userData: COpaquePointer?,
) {
    val tray = userData?.asStableRef<LinuxTray>()?.get() ?: return
    val method = methodName?.toKString() ?: return
    if (parameters != null && invocation != null) tray.handleItemMethod(method, parameters, invocation)
}

private fun onItemGetProperty(
    connection: CPointer<GDBusConnection>?,
    sender: CPointer<ByteVar>?,
    objectPath: CPointer<ByteVar>?,
    interfaceName: CPointer<ByteVar>?,
    propertyName: CPointer<ByteVar>?,
    error: CPointer<CPointerVar<GError>>?,
    userData: COpaquePointer?,
): CPointer<GVariant>? {
    val tray = userData?.asStableRef<LinuxTray>()?.get() ?: return null
    return tray.handleItemGetProperty(propertyName?.toKString() ?: return null)
}

private fun onMenuMethod(
    connection: CPointer<GDBusConnection>?,
    sender: CPointer<ByteVar>?,
    objectPath: CPointer<ByteVar>?,
    interfaceName: CPointer<ByteVar>?,
    methodName: CPointer<ByteVar>?,
    parameters: CPointer<GVariant>?,
    invocation: CPointer<GDBusMethodInvocation>?,
    userData: COpaquePointer?,
) {
    val tray = userData?.asStableRef<LinuxTray>()?.get() ?: return
    val method = methodName?.toKString() ?: return
    if (parameters != null && invocation != null) tray.handleMenuMethod(method, parameters, invocation)
}

private fun onMenuGetProperty(
    connection: CPointer<GDBusConnection>?,
    sender: CPointer<ByteVar>?,
    objectPath: CPointer<ByteVar>?,
    interfaceName: CPointer<ByteVar>?,
    propertyName: CPointer<ByteVar>?,
    error: CPointer<CPointerVar<GError>>?,
    userData: COpaquePointer?,
): CPointer<GVariant>? {
    val tray = userData?.asStableRef<LinuxTray>()?.get() ?: return null
    return tray.handleMenuGetProperty(propertyName?.toKString() ?: return null)
}
