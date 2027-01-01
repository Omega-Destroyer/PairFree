@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.brands.TozoSighting
import io.github.omegadestroyer.pairfree.brands.LeTarget
import io.github.omegadestroyer.pairfree.brands.QcyFound
import io.github.omegadestroyer.pairfree.protocol.boat.BoatCaseAdvert
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAdvert
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModel
import io.github.omegadestroyer.pairfree.protocol.jbl.JblScan
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyAdvert
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoAdvert
import io.github.omegadestroyer.pairfree.linux.gio.GDBusConnection
import io.github.omegadestroyer.pairfree.linux.gio.GVariant
import io.github.omegadestroyer.pairfree.linux.gio.G_BUS_TYPE_SYSTEM
import io.github.omegadestroyer.pairfree.linux.gio.G_DBUS_CALL_FLAGS_NONE
import io.github.omegadestroyer.pairfree.linux.gio.GError
import io.github.omegadestroyer.pairfree.linux.gio.G_VARIANT_TYPE_VARDICT
import io.github.omegadestroyer.pairfree.linux.gio.G_VARIANT_TYPE_VARIANT
import io.github.omegadestroyer.pairfree.linux.gio.g_bus_get_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_dbus_connection_call_sync
import io.github.omegadestroyer.pairfree.linux.gio.g_object_unref
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_child_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_data
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_int16
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_size
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_string
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_uint16
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_get_variant
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_is_of_type
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_free
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_iter_next_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_lookup_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_boolean
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_dict_entry
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_string
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_tuple
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_new_variant
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_unref
import io.github.omegadestroyer.pairfree.linux.gio.GVariantBuilder
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_add_value
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_end
import io.github.omegadestroyer.pairfree.linux.gio.g_variant_builder_init
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cstr
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlin.time.TimeSource

/** One advertisement BlueZ saw: who sent it and what it carries. */
internal data class LeAdvert(
    val address: String,
    val name: String,
    /** Manufacturer data by company id. */
    val manufacturer: Map<Int, ByteArray>,
    val serviceUuids: List<String>,
    /** The data of 16-bit service data sections by the service's short UUID (4 hex digits). */
    val serviceData: Map<String, ByteArray>,
)

/**
 * BlueZ's LE discovery, used by the brands' finders: StartDiscovery on the first adapter, then the Device1 objects
 * BlueZ updates as adverts arrive. Android's scan and Windows' advertisement watcher do the same for the other builds.
 */
internal object LinuxLeScan {
    private const val SCAN_MS = 10_000L
    private const val POLL_MS = 250L
    private const val CALL_MS = 5_000
    private const val ADAPTER = "org.bluez.Adapter1"
    private const val DEVICE = "org.bluez.Device1"

    /**
     * Scans for up to [timeoutMs] and gives each advertisement to [onAdvert], which returns true to end the scan. Returns false when
     * the scan could not start (no adapter, or BlueZ refused).
     */
    suspend fun scan(timeoutMs: Long, log: (String) -> Unit, onAdvert: (LeAdvert) -> Boolean): Boolean = withContext(Dispatchers.IO) {
        val connection = connect()
        try {
            val adapter = adapterPath(connection)
            if (adapter == null) {
                log("scan failed: no Bluetooth adapter")
                return@withContext false
            }
            try {
                call(connection, adapter, ADAPTER, "SetDiscoveryFilter", discoveryFilter(), CALL_MS)
            } catch (e: IOException) {
                // The filter is an optimisation; an older BlueZ that refuses it can still discover.
                log("scan filter failed: ${e.message}")
            }
            try {
                call(connection, adapter, ADAPTER, "StartDiscovery", g_variant_new("()".cstr), CALL_MS)
            } catch (e: IOException) {
                log("scan failed: ${e.message}")
                return@withContext false
            }
            try {
                val started = TimeSource.Monotonic.markNow()
                val seen = mutableMapOf<String, String>()
                while (started.elapsedNow().inWholeMilliseconds < timeoutMs) {
                    for (advert in adverts(connection)) {
                        val signature = advert.signature()
                        if (seen[advert.address] == signature) continue
                        seen[advert.address] = signature
                        if (onAdvert(advert)) return@withContext true
                    }
                    delay(POLL_MS)
                }
                true
            } catch (e: IOException) {
                log("scan failed: ${e.message}")
                false
            } finally {
                runCatching { call(connection, adapter, ADAPTER, "StopDiscovery", g_variant_new("()".cstr), CALL_MS) }
            }
        } finally {
            g_object_unref(connection)
        }
    }

    /** The LE side of paired JBL earbuds, when they do not answer over LE on their classic address (docs/jbl/PROTOCOL.md section 3). */
    suspend fun findJbl(model: JblModel, address: String, hostName: String?, log: (String) -> Unit): LeTarget? {
        val picker = JblScan(model, address, hostName)
        var found: String? = null
        log("scanning for ${model.name}")
        scan(SCAN_MS, log) { a ->
            val data = a.manufacturer[JblAdvert.COMPANY] ?: a.serviceData["fddf"] ?: return@scan false
            if (picker.offer(data, a.address)) {
                found = a.address
                true
            } else {
                false
            }
        }
        log("scan found ${if (found == null) "nothing" else "the earbuds"} (${picker.seen} Harman adverts seen, ${picker.ours} with this model's product id)")
        return found?.let(::LinuxLeTarget)
    }

    /**
     * The LE side of paired QCY earbuds: the advert under QCY's company id that carries the paired address (docs/qcy/PROTOCOL.md section 2).
     * As in QCY's app, an advert with the batteries wins; one without ([QcyAdvert.hasBattery]) is taken only when no other came.
     */
    suspend fun findQcy(company: Int, address: String, log: (String) -> Unit): QcyFound? {
        var found: QcyFound? = null
        var withoutBattery: QcyFound? = null
        val senders = mutableSetOf<String>()
        log("scanning for QCY earbuds")
        scan(SCAN_MS, log) { a ->
            val advert = a.manufacturer[company]?.let(QcyAdvert::parse) ?: return@scan false
            if (!advert.matches(address)) return@scan false
            if (senders.add(a.address) && !advert.hasBattery) log("advert without batteries (earbuds in their case?), looking for another")
            when {
                advert.hasBattery -> { found = QcyFound(LinuxLeTarget(a.address), advert); true }
                else -> { if (withoutBattery == null) withoutBattery = QcyFound(LinuxLeTarget(a.address), advert); false }
            }
        }
        val result = found ?: withoutBattery
        log(
            if (result == null) "scan found nothing"
            else "scan found vendor id ${result.advert.vendorId}, ${if (result.advert.hasBattery) "with" else "without"} batteries (${senders.size} sender${if (senders.size == 1) "" else "s"} of its adverts)",
        )
        return result
    }

    /**
     * The product mark of paired TOZO earbuds from their advert (docs/tozo/PROTOCOL.md section 2): the advert that carries the paired address. Earbuds that are
     * connected may not advertise, so the scan can end with nothing, as on Android; the session then works from the earbuds' answers.
     */
    suspend fun findTozoAdvert(address: String, log: (String) -> Unit): TozoSighting? {
        var mark: String? = null
        var sender: String? = null
        var heard = 0
        scan(SCAN_MS, log) { a ->
            for ((company, data) in a.manufacturer) {
                val advert = TozoAdvert.fromManufacturer(company, data) ?: continue
                heard++
                if (advert.address.equals(address, ignoreCase = true)) {
                    mark = advert.mark
                    sender = a.address
                    return@scan true
                }
            }
            false
        }
        log(if (mark == null) "scan heard $heard TOZO adverts, none of this pair" else "scan read the product mark of this pair's advert")
        return mark?.let { TozoSighting(it, LinuxLeTarget(sender!!)) }
    }

    /**
     * The smart charging case of TOZO earbuds whose id byte is [id] (a batch of 09 to 0C; docs/tozo/PROTOCOL.md section 11): the first such advert heard. The scanner here
     * does not give the signal strength, so with two cases about it is the first to be heard, and the case's own answer about its earbuds then settles whose it is.
     */
    suspend fun findTozoCase(id: String, log: (String) -> Unit): LeTarget? {
        var found: String? = null
        scan(SCAN_MS, log) { a ->
            for ((company, data) in a.manufacturer) {
                val advert = TozoAdvert.fromManufacturer(company, data) ?: continue
                if (advert.id.equals(id, ignoreCase = true) && advert.batch.toIntOrNull(16) in 9..12) {
                    found = a.address
                    return@scan true
                }
            }
            false
        }
        log(if (found == null) "scan heard no charging case of id $id" else "scan found a charging case of id $id")
        return found?.let { LinuxLeTarget(it) }
    }

    /** The charging case that names the earbuds at [address] (docs/boat/PROTOCOL.md section 10). */
    suspend fun findBoatCase(address: String, log: (String) -> Unit): LeTarget? {
        var found: String? = null
        scan(SCAN_MS, log) { a ->
            for ((company, data) in a.manufacturer) {
                if (BoatCaseAdvert.earbuds(company, data).equals(address, ignoreCase = true)) {
                    found = a.address
                    return@scan true
                }
            }
            false
        }
        log(if (found == null) "scan heard no charging case of these earbuds" else "scan found the charging case")
        return found?.let { LinuxLeTarget(it) }
    }

    private val SENNHEISER_SERVICES = setOf("0000fdce-0000-1000-8000-00805f9b34fb", "0000fcfe-0000-1000-8000-00805f9b34fb", "63331337-23c1-11e5-b696-feff819cdc9f")

    /** A Sennheiser product paired at [address]: the device with the classic address itself, else the one whose advertised name is one of the model's. */
    suspend fun findSennheiser(names: List<String>, address: String, log: (String) -> Unit): LeTarget? {
        var sure: String? = null
        val byName = mutableMapOf<String, String>()
        scan(SCAN_MS, log) { a ->
            if (a.serviceUuids.none { it.lowercase() in SENNHEISER_SERVICES }) return@scan false
            when {
                a.address.equals(address, ignoreCase = true) -> { sure = a.address; true }
                names.any { it.equals(a.name, ignoreCase = true) } -> { byName[a.address] = a.address; false }
                else -> false
            }
        }
        val found = sure ?: byName.values.singleOrNull()
        log("scan found ${if (found == null) "nothing" else "the product"}")
        return found?.let(::LinuxLeTarget)
    }

    /** The paired address, or the single device advertising one of the model's names. */
    suspend fun findNamedLe(names: List<String>, address: String, log: (String) -> Unit): LeTarget? {
        var sure: String? = null
        val byName = mutableMapOf<String, String>()
        scan(SCAN_MS, log) { a ->
            when {
                a.address.equals(address, ignoreCase = true) -> { sure = a.address; true }
                names.any { it.equals(a.name, ignoreCase = true) } -> { byName[a.address] = a.address; false }
                else -> false
            }
        }
        val found = sure ?: byName.values.singleOrNull()
        log("scan found ${if (found == null) "nothing" else "the product"}")
        return found?.let(::LinuxLeTarget)
    }

    /** A BlueZ device already known/paired by exact Name or Alias, without scanning for an advert. */
    suspend fun findKnownLe(names: List<String>, log: (String) -> Unit): LeTarget? = withContext(Dispatchers.IO) {
        val connection = connect()
        try {
            val reply = managedObjects(connection)
            try {
                val objects = g_variant_get_child_value(reply, 0u) ?: return@withContext null
                try {
                    val iterator = g_variant_iter_new(objects) ?: return@withContext null
                    try {
                        while (true) {
                            val entry = g_variant_iter_next_value(iterator) ?: break
                            try {
                                val interfaces = g_variant_get_child_value(entry, 1u)
                                try {
                                    val properties = interfaces?.let { g_variant_lookup_value(it, DEVICE.cstr, null) }
                                    try {
                                        if (properties != null) {
                                            val address = stringProperty(properties, "Address")
                                            val name = stringProperty(properties, "Name")?.takeIf(String::isNotBlank)
                                                ?: stringProperty(properties, "Alias")?.takeIf(String::isNotBlank)
                                            if (address != null && name != null && names.any { it.equals(name, ignoreCase = true) }) {
                                                log("known BlueZ device found: $name")
                                                return@withContext LinuxLeTarget(address)
                                            }
                                        }
                                    } finally {
                                        properties?.let(::g_variant_unref)
                                    }
                                } finally {
                                    interfaces?.let(::g_variant_unref)
                                }
                            } finally {
                                g_variant_unref(entry)
                            }
                        }
                    } finally {
                        g_variant_iter_free(iterator)
                    }
                } finally {
                    g_variant_unref(objects)
                }
            } finally {
                g_variant_unref(reply)
            }
            log("no known BlueZ device named $names")
            null
        } finally {
            g_object_unref(connection)
        }
    }

    /** Drops a stale/foreign LE connection to the BlueZ device at [address] before a fresh GATT connect. */
    fun disconnectLe(address: String) {
        val connection = connect()
        try {
            val reply = managedObjects(connection)
            try {
                val objects = g_variant_get_child_value(reply, 0u) ?: return
                try {
                    val iterator = g_variant_iter_new(objects) ?: return
                    try {
                        while (true) {
                            val entry = g_variant_iter_next_value(iterator) ?: break
                            try {
                                val path = g_variant_get_child_value(entry, 0u) ?: continue
                                val interfaces = g_variant_get_child_value(entry, 1u)
                                try {
                                    val properties = interfaces?.let { g_variant_lookup_value(it, DEVICE.cstr, null) }
                                    try {
                                        if (properties != null && stringProperty(properties, "Address")?.equals(address, ignoreCase = true) == true) {
                                            val devicePath = g_variant_get_string(path, null)?.toKString() ?: return
                                            runCatching { call(connection, devicePath, DEVICE, "Disconnect", g_variant_new("()".cstr), CALL_MS) }
                                            return
                                        }
                                    } finally { properties?.let(::g_variant_unref) }
                                } finally {
                                    g_variant_unref(path)
                                    interfaces?.let(::g_variant_unref)
                                }
                            } finally { g_variant_unref(entry) }
                        }
                    } finally { g_variant_iter_free(iterator) }
                } finally { g_variant_unref(objects) }
            } finally { g_variant_unref(reply) }
        } finally { g_object_unref(connection) }
    }

    /** Discovery filter: LE only, and repeat adverts so a name or manufacturer data that arrives later is seen. */
    private fun discoveryFilter(): CPointer<GVariant> = memScoped {
        val builder = alloc<GVariantBuilder>()
        g_variant_builder_init(builder.ptr, G_VARIANT_TYPE_VARDICT)
        fun add(key: String, value: CPointer<GVariant>?) {
            if (value != null) g_variant_builder_add_value(builder.ptr, g_variant_new_dict_entry(g_variant_new_string(key), g_variant_new_variant(value)))
        }
        add("Transport", g_variant_new_string("le"))
        add("DuplicateData", g_variant_new_boolean(1))
        // A D-Bus call takes its parameters as a tuple: SetDiscoveryFilter(a{sv}) is the one-element tuple "(a{sv})".
        val children = allocArray<CPointerVar<GVariant>>(1)
        children[0] = g_variant_builder_end(builder.ptr)
        g_variant_new_tuple(children, 1u)!!
    }

    /** BlueZ gives service-data keys as full 128-bit UUIDs; the finders use the short form Windows gives (fddf). */
    internal fun shortUuid(uuid: String): String {
        val lower = uuid.lowercase()
        val head = lower.substringBefore('-')
        return if (lower.endsWith("-0000-1000-8000-00805f9b34fb") && head.length == 8 && head.startsWith("0000")) head.substring(4) else lower
    }

    /** What makes an advert new: its name, manufacturer data, service data and UUIDs, not its address or RSSI. */
    internal fun LeAdvert.signature(): String = buildString {
        append(name).append('|')
        manufacturer.entries.sortedBy { it.key }.forEach { (key, value) ->
            append(key).append('=').append(value.toHex()).append(';')
        }
        append('|').append(serviceUuids.joinToString(",")).append('|')
        serviceData.entries.sortedBy { it.key }.forEach { (key, value) ->
            append(key).append('=').append(value.toHex()).append(';')
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun adapterPath(connection: CPointer<GDBusConnection>): String? {
        val reply = managedObjects(connection)
        try {
            val objects = g_variant_get_child_value(reply, 0u) ?: return null
            try {
                val iterator = g_variant_iter_new(objects) ?: return null
                try {
                    while (true) {
                        val entry = g_variant_iter_next_value(iterator) ?: break
                        try {
                            val path = g_variant_get_child_value(entry, 0u) ?: continue
                            val interfaces = g_variant_get_child_value(entry, 1u)
                            try {
                                val adapter = interfaces?.let { g_variant_lookup_value(it, ADAPTER.cstr, null) }
                                if (adapter != null) {
                                    adapter.unref()
                                    return g_variant_get_string(path, null)?.toKString()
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
            } finally {
                g_variant_unref(objects)
            }
        } finally {
            g_variant_unref(reply)
        }
        return null
    }

    private fun adverts(connection: CPointer<GDBusConnection>): List<LeAdvert> {
        val reply = managedObjects(connection)
        try {
            val objects = g_variant_get_child_value(reply, 0u) ?: return emptyList()
            try {
                val iterator = g_variant_iter_new(objects) ?: return emptyList()
                try {
                    val found = mutableListOf<LeAdvert>()
                    while (true) {
                        val entry = g_variant_iter_next_value(iterator) ?: break
                        try {
                            val interfaces = g_variant_get_child_value(entry, 1u)
                            try {
                                val properties = interfaces?.let { g_variant_lookup_value(it, DEVICE.cstr, null) }
                                try {
                                    if (properties != null) advert(properties)?.let(found::add)
                                } finally {
                                    properties?.let(::g_variant_unref)
                                }
                            } finally {
                                interfaces?.let(::g_variant_unref)
                            }
                        } finally {
                            g_variant_unref(entry)
                        }
                    }
                    return found
                } finally {
                    g_variant_iter_free(iterator)
                }
            } finally {
                g_variant_unref(objects)
            }
        } finally {
            g_variant_unref(reply)
        }
    }

    private fun advert(properties: CPointer<GVariant>): LeAdvert? {
        val address = stringProperty(properties, "Address") ?: return null
        // Devices BlueZ knew before this scan have no fresh RSSI; they are not adverts seen now.
        if (int16Property(properties, "RSSI") == null) return null
        val name = stringProperty(properties, "Name")?.takeIf(String::isNotBlank)
            ?: stringProperty(properties, "Alias")?.takeIf(String::isNotBlank)
            ?: ""
        return LeAdvert(address, name, manufacturerData(properties), stringArray(properties, "UUIDs"), serviceData(properties))
    }

    private fun int16Property(properties: CPointer<GVariant>, name: String): Int? {
        val value = g_variant_lookup_value(properties, name.cstr, null) ?: return null
        return try {
            g_variant_get_int16(value).toInt()
        } finally {
            g_variant_unref(value)
        }
    }

    private fun stringArray(properties: CPointer<GVariant>, name: String): List<String> {
        val value = g_variant_lookup_value(properties, name.cstr, null) ?: return emptyList()
        return try {
            val iterator = g_variant_iter_new(value) ?: return emptyList()
            try {
                val items = mutableListOf<String>()
                while (true) {
                    val item = g_variant_iter_next_value(iterator) ?: break
                    try {
                        g_variant_get_string(item, null)?.toKString()?.let(items::add)
                    } finally {
                        g_variant_unref(item)
                    }
                }
                items
            } finally {
                g_variant_iter_free(iterator)
            }
        } finally {
            g_variant_unref(value)
        }
    }

    private fun manufacturerData(properties: CPointer<GVariant>): Map<Int, ByteArray> {
        val value = g_variant_lookup_value(properties, "ManufacturerData".cstr, null) ?: return emptyMap()
        return try {
            val iterator = g_variant_iter_new(value) ?: return emptyMap()
            try {
                val items = mutableMapOf<Int, ByteArray>()
                while (true) {
                    val entry = g_variant_iter_next_value(iterator) ?: break
                    try {
                        val key = g_variant_get_child_value(entry, 0u) ?: continue
                        val data = g_variant_get_child_value(entry, 1u) ?: continue
                        try {
                            items[g_variant_get_uint16(key).toInt()] = bytesOf(data)
                        } finally {
                            g_variant_unref(key)
                            g_variant_unref(data)
                        }
                    } finally {
                        g_variant_unref(entry)
                    }
                }
                items
            } finally {
                g_variant_iter_free(iterator)
            }
        } finally {
            g_variant_unref(value)
        }
    }

    private fun serviceData(properties: CPointer<GVariant>): Map<String, ByteArray> {
        val value = g_variant_lookup_value(properties, "ServiceData".cstr, null) ?: return emptyMap()
        return try {
            val iterator = g_variant_iter_new(value) ?: return emptyMap()
            try {
                val items = mutableMapOf<String, ByteArray>()
                while (true) {
                    val entry = g_variant_iter_next_value(iterator) ?: break
                    try {
                        val key = g_variant_get_child_value(entry, 0u) ?: continue
                        val data = g_variant_get_child_value(entry, 1u) ?: continue
                        try {
                            val uuid = g_variant_get_string(key, null)?.toKString() ?: continue
                            items[shortUuid(uuid)] = bytesOf(data)
                        } finally {
                            g_variant_unref(key)
                            g_variant_unref(data)
                        }
                    } finally {
                        g_variant_unref(entry)
                    }
                }
                items
            } finally {
                g_variant_iter_free(iterator)
            }
        } finally {
            g_variant_unref(value)
        }
    }

    /** The bytes of a `v` holding an `ay`; BlueZ wraps both manufacturer and service data in variants. */
    private fun bytesOf(value: CPointer<GVariant>): ByteArray {
        if (g_variant_is_of_type(value, G_VARIANT_TYPE_VARIANT) != 0) {
            val inner = g_variant_get_variant(value) ?: return ByteArray(0)
            return try {
                bytesOf(inner)
            } finally {
                g_variant_unref(inner)
            }
        }
        val size = g_variant_get_size(value).toInt()
        val data = g_variant_get_data(value) ?: return ByteArray(0)
        val bytes = data.reinterpret<ByteVar>()
        return ByteArray(size) { i -> bytes[i] }
    }

    private fun managedObjects(connection: CPointer<GDBusConnection>): CPointer<GVariant> =
        call(connection, "/", "org.freedesktop.DBus.ObjectManager", "GetManagedObjects", g_variant_new("()".cstr), CALL_MS)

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

    private fun connect(): CPointer<GDBusConnection> = memScoped {
        val error = alloc<CPointerVar<GError>>()
        error.value = null
        g_bus_get_sync(G_BUS_TYPE_SYSTEM, null, error.ptr)
            ?: throw dbusFailure(error.value, "could not connect to the system D-Bus")
    }

    private fun CPointer<GVariant>.unref() = g_variant_unref(this)
}
