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
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_add_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_clear
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_end
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_init
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_child_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_int32
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_string
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_n_children
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_array
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_type_free
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_type_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_boolean
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_dict_entry
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_int32
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_object_path
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_string
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_tuple
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_uint32
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_variant
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_unref
import io.github.omegadestroyer.pairfree.linux.gio.GVariantBuilder
import io.github.omegadestroyer.pairfree.linux.gio.G_VARIANT_TYPE_VARDICT
import io.github.omegadestroyer.pairfree.linux.gio.G_VARIANT_TYPE_VARIANT
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_type_new_array
import io.github.omegadestroyer.pairfree.ui.TrayItem
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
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
    private var shownKey: String? = null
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
                null, // bus acquired: wait until the well-known name is owned before registering the tray item
                staticCFunction<CPointer<GDBusConnection>?, CPointer<ByteVar>?, COpaquePointer?, Unit> { _, _, userData ->
                    userData?.asStableRef<LinuxTray>()?.get()?.registerHost()
                },
                null,
                ref.asCPointer(),
                null,
            )
        }
    }

    fun update() {
        val conn = connection ?: return
        val key = trayKey(itemsProvider(), tipProvider())
        if (key == shownKey) return
        shownKey = key
        memScoped {
            val params = allocArray<CPointerVar<GVariant>>(2)
            params[0] = g_variant_new_uint32(revision)
            params[1] = g_variant_new_int32(0)
            emitSignal(conn, "/StatusNotifierItem/Menu", "com.canonical.dbusmenu", "LayoutUpdated", g_variant_new_tuple(params, 2u))
        }
        revision += 1u
    }

    /** What the menu and tooltip show, without the callbacks: a new list with the same words needs no new layout. */
    private fun trayKey(items: List<TrayItem>, tip: String): String = buildString {
        append(tip)
        fun action(a: TrayItem.Action) {
            append('\u0001').append(a.text).append('\u0002').append(a.checked).append('\u0003').append(a.enabled)
        }
        fun item(i: TrayItem) {
            when (i) {
                is TrayItem.Action -> action(i)
                is TrayItem.Submenu -> {
                    append('\u0004').append(i.text)
                    i.items.forEach(::action)
                }
                is TrayItem.Info -> append('\u0005').append(i.text)
                TrayItem.Separator -> append('\u0006')
            }
        }
        items.forEach(::item)
    }

    fun dispose() {
        if (ownerId != 0u) { g_bus_unown_name(ownerId); ownerId = 0u }
        ref.dispose()
    }

    private fun registerHost() {
        val conn = connection ?: return
        memScoped {
            val err = alloc<CPointerVar<GError>>()
            val arg = allocArray<CPointerVar<GVariant>>(1)
            arg[0] = g_variant_new_string(busName)
            g_dbus_connection_call_sync(
                conn,
                "org.kde.StatusNotifierWatcher",
                "/StatusNotifierWatcher",
                "org.kde.StatusNotifierWatcher",
                "RegisterStatusNotifierItem",
                g_variant_new_tuple(arg, 1u),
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
                g_dbus_method_invocation_return_value(invocation, g_variant_new_tuple(null, 0u))
            }
            "Scroll", "ContextMenu" -> g_dbus_method_invocation_return_value(invocation, g_variant_new_tuple(null, 0u))
            else -> g_dbus_method_invocation_return_value(invocation, g_variant_new_tuple(null, 0u))
        }
    }

    internal fun handleItemGetProperty(name: String): CPointer<GVariant>? = when (name) {
        "Category" -> g_variant_new_string("ApplicationStatus")
        "Id" -> g_variant_new_string("PairFree")
        "Title" -> g_variant_new_string("PairFree")
        "Status" -> g_variant_new_string("Active")
        "IconName" -> g_variant_new_string("audio-headphones")
        "ItemIsMenu" -> g_variant_new_boolean(0)
        "Menu" -> g_variant_new_object_path("/StatusNotifierItem/Menu")
        "ToolTip" -> buildTooltip()
        else -> null
    }

    private fun buildTooltip(): CPointer<GVariant>? = memScoped {
        val tip = tipProvider()
        // (sa(iiay)ss) - icon name, icon pixmap array, title, description
        val pixmaps = emptyArrayOf("(iiay)")
        val items = allocArray<CPointerVar<GVariant>>(4)
        items[0] = g_variant_new_string("audio-headphones")
        items[1] = pixmaps!!
        items[2] = g_variant_new_string("PairFree")
        items[3] = g_variant_new_string(tip)
        g_variant_new_tuple(items, 4u)
    }

    internal fun handleMenuMethod(method: String, params: CPointer<GVariant>, invocation: CPointer<GDBusMethodInvocation>) {
        when (method) {
            "GetLayout" -> memScoped {
                val layout = buildLayout() ?: return@memScoped
                val out = allocArray<CPointerVar<GVariant>>(2)
                out[0] = g_variant_new_uint32(revision)
                out[1] = layout
                g_dbus_method_invocation_return_value(invocation, g_variant_new_tuple(out, 2u))
            }
            "GetGroupProperties" -> memScoped {
                val out = allocArray<CPointerVar<GVariant>>(1)
                out[0] = buildGroupProperties(intArray(params, 0uL), stringArray(params, 1uL)) ?: emptyArrayOf("(ia{sv})")
                g_dbus_method_invocation_return_value(invocation, g_variant_new_tuple(out, 1u))
            }
            "Event" -> {
                handleEvent(params)
                g_dbus_method_invocation_return_value(invocation, g_variant_new_tuple(null, 0u))
            }
            "EventGroup" -> {
                handleEventGroup(params)
                replyEmptyArray(invocation, "i")
            }
            "AboutToShow" -> memScoped {
                val out = allocArray<CPointerVar<GVariant>>(1)
                out[0] = g_variant_new_boolean(0)
                g_dbus_method_invocation_return_value(invocation, g_variant_new_tuple(out, 1u))
            }
            "AboutToShowGroup" -> memScoped {
                val out = allocArray<CPointerVar<GVariant>>(2)
                out[0] = emptyArrayOf("i")
                out[1] = emptyArrayOf("i")
                g_dbus_method_invocation_return_value(invocation, g_variant_new_tuple(out, 2u))
            }
            else -> g_dbus_method_invocation_return_value(invocation, g_variant_new_tuple(null, 0u))
        }
    }

    internal fun handleMenuGetProperty(name: String): CPointer<GVariant>? = when (name) {
        "Version" -> g_variant_new_uint32(3u)
        "TextDirection" -> g_variant_new_string("ltr")
        "Status" -> g_variant_new_string("normal")
        "IconThemePath" -> emptyArrayOf("s")
        else -> null
    }

    private fun replyEmptyArray(invocation: CPointer<GDBusMethodInvocation>, element: String) = memScoped {
        val out = allocArray<CPointerVar<GVariant>>(1)
        out[0] = emptyArrayOf(element)
        g_dbus_method_invocation_return_value(invocation, g_variant_new_tuple(out, 1u))
    }

    private class MenuRow(
        val id: Int,
        val label: String,
        val enabled: Boolean,
        val checked: Boolean,
        val toggle: Boolean,
        val separator: Boolean,
        val submenu: Boolean,
        val action: (() -> Unit)?,
        val children: List<MenuRow> = emptyList(),
    )

    /** One ID assignment for both Layout and GroupProperties, so the IDs the client gets back match the tree it asked for. */
    private fun menuRows(): MenuRow {
        val items = itemsProvider()
        var nextId = 1

        fun actionRow(a: TrayItem.Action): MenuRow {
            val id = nextId++
            return MenuRow(id, a.text, a.enabled, a.checked, a.checked, false, false, a.run)
        }

        val children = items.map { item ->
            when (item) {
                is TrayItem.Action -> actionRow(item)
                is TrayItem.Submenu -> {
                    val id = nextId++
                    val sub = item.items.map { actionRow(it) }
                    MenuRow(id, item.text, enabled = true, checked = false, toggle = false, separator = false, submenu = true, action = null, children = sub)
                }
                is TrayItem.Info -> MenuRow(nextId++, item.text, enabled = false, checked = false, toggle = false, separator = false, submenu = false, action = null)
                TrayItem.Separator -> MenuRow(nextId++, "", enabled = true, checked = false, toggle = false, separator = true, submenu = false, action = null)
            }
        }
        return MenuRow(0, "", enabled = true, checked = false, toggle = false, separator = false, submenu = false, action = null, children = children)
    }

    private fun flattenRows(row: MenuRow, out: MutableList<MenuRow>) {
        out += row
        row.children.forEach { flattenRows(it, out) }
    }

    private fun buildLayout(): CPointer<GVariant>? {
        val root = menuRows()
        val actionMap = mutableMapOf<Int, () -> Unit>()
        fun layout(row: MenuRow): CPointer<GVariant>? {
            row.action?.let { actionMap[row.id] = it }
            val children = if (row.children.isEmpty()) null else row.children.mapNotNull(::layout)
            return menuItem(row.id, menuProperties(row, emptySet()), children)
        }
        val result = layout(root)
        actions.value = actionMap
        return result
    }

    private fun buildGroupProperties(ids: List<Int>, names: Set<String>): CPointer<GVariant>? = memScoped {
        val all = mutableListOf<MenuRow>()
        flattenRows(menuRows(), all)
        val byId = all.associateBy { it.id }
        actions.value = all.mapNotNull { row -> row.action?.let { row.id to it } }.toMap()
        val chosen = if (ids.isEmpty()) all else ids.mapNotNull { byId[it] }
        val builder = alloc<GVariantBuilder>()
        val type = g_variant_type_new("a(ia{sv})")
        g_variant_builder_init(builder.ptr, type)
        for (row in chosen) {
            val tupleItems = allocArray<CPointerVar<GVariant>>(2)
            tupleItems[0] = g_variant_new_int32(row.id)
            tupleItems[1] = menuProperties(row, names)
            g_variant_builder_add_value(builder.ptr, g_variant_new_tuple(tupleItems, 2u))
        }
        val result = g_variant_builder_end(builder.ptr)
        g_variant_builder_clear(builder.ptr)
        g_variant_type_free(type)
        result
    }

    private fun menuProperties(row: MenuRow, names: Set<String>): CPointer<GVariant>? = memScoped {
        val bProps = alloc<GVariantBuilder>()
        g_variant_builder_init(bProps.ptr, G_VARIANT_TYPE_VARDICT)
        fun add(name: String, v: CPointer<GVariant>?) {
            if (v == null) return
            if (names.isNotEmpty() && name !in names) {
                g_variant_unref(v)
                return
            }
            g_variant_builder_add_value(bProps.ptr, g_variant_new_dict_entry(g_variant_new_string(name), g_variant_new_variant(v)))
        }
        if (row.label.isNotEmpty()) add("label", g_variant_new_string(row.label.replace("_", "__")))
        add("enabled", g_variant_new_boolean(if (row.enabled) 1 else 0))
        add("visible", g_variant_new_boolean(1))
        if (row.separator) add("type", g_variant_new_string("separator"))
        if (row.toggle) {
            add("toggle-type", g_variant_new_string("checkmark"))
            add("toggle-state", g_variant_new_int32(if (row.checked) 1 else 0))
        }
        if (row.submenu) add("children-display", g_variant_new_string("submenu"))
        val result = g_variant_builder_end(bProps.ptr)
        g_variant_builder_clear(bProps.ptr)
        result
    }

    private fun menuItem(id: Int, props: CPointer<GVariant>?, children: List<CPointer<GVariant>?>?): CPointer<GVariant>? = memScoped {
        if (props == null) return@memScoped null
        // children: av
        val bChildren = alloc<GVariantBuilder>()
        val childType = g_variant_type_new_array(G_VARIANT_TYPE_VARIANT)
        g_variant_builder_init(bChildren.ptr, childType)
        children?.forEach { child ->
            if (child != null) g_variant_builder_add_value(bChildren.ptr, g_variant_new_variant(child))
        }
        val childArray = g_variant_builder_end(bChildren.ptr)
        g_variant_builder_clear(bChildren.ptr)
        g_variant_type_free(childType)

        val tupleItems = allocArray<CPointerVar<GVariant>>(3)
        tupleItems[0] = g_variant_new_int32(id)
        tupleItems[1] = props
        tupleItems[2] = childArray
        g_variant_new_tuple(tupleItems, 3u)
    }

    private fun intArray(params: CPointer<GVariant>, index: ULong): List<Int> {
        val array = g_variant_get_child_value(params, index) ?: return emptyList()
        try {
            val count = g_variant_n_children(array)
            val out = ArrayList<Int>(count.toInt())
            var i = 0uL
            while (i < count) {
                val child = g_variant_get_child_value(array, i)
                if (child != null) {
                    try {
                        out += g_variant_get_int32(child)
                    } finally {
                        g_variant_unref(child)
                    }
                }
                i++
            }
            return out
        } finally {
            g_variant_unref(array)
        }
    }

    private fun stringArray(params: CPointer<GVariant>, index: ULong): Set<String> {
        val array = g_variant_get_child_value(params, index) ?: return emptySet()
        try {
            val count = g_variant_n_children(array)
            val out = HashSet<String>()
            var i = 0uL
            while (i < count) {
                val child = g_variant_get_child_value(array, i)
                if (child != null) {
                    try {
                        g_variant_get_string(child, null)?.toKString()?.let(out::add)
                    } finally {
                        g_variant_unref(child)
                    }
                }
                i++
            }
            return out
        } finally {
            g_variant_unref(array)
        }
    }

    private fun handleEvent(params: CPointer<GVariant>) {
        // (isvu) id, eventId, data, timestamp
        memScoped {
            val idV = g_variant_get_child_value(params, 0u) ?: return
            val eventV = g_variant_get_child_value(params, 1u) ?: run { g_variant_unref(idV); return }
            val id = io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_int32(idV)
            val event = g_variant_get_string(eventV, null)?.toKString() ?: ""
            g_variant_unref(idV)
            g_variant_unref(eventV)
            if (event == "clicked") {
                actions.value[id]?.invoke()
            }
        }
    }

    private fun handleEventGroup(params: CPointer<GVariant>) {
        // (a(isvu)): the same event structs as Event, in one call.
        val events = g_variant_get_child_value(params, 0u) ?: return
        try {
            val count = g_variant_n_children(events)
            var i = 0uL
            while (i < count) {
                val event = g_variant_get_child_value(events, i)
                if (event != null) {
                    try {
                        handleEvent(event)
                    } finally {
                        g_variant_unref(event)
                    }
                }
                i++
            }
        } finally {
            g_variant_unref(events)
        }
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
    <method name="AboutToShowGroup">
      <arg name="ids" type="ai" direction="in"/>
      <arg name="updatesNeeded" type="ai" direction="out"/>
      <arg name="idErrors" type="ai" direction="out"/>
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

/** An empty array of [element]s: GLib cannot make one without knowing their type. */
private fun emptyArrayOf(element: String): CPointer<GVariant>? {
    val type = g_variant_type_new(element)
    try {
        return g_variant_new_array(type, null, 0u)
    } finally {
        g_variant_type_free(type)
    }
}
