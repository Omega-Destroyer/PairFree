@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.linux.bluez.RFCOMM_UUID
import io.github.omegadestroyer.pairfree.linux.bluez.SDP_ATTR_PROTO_DESC_LIST
import io.github.omegadestroyer.pairfree.linux.bluez.SDP_ATTR_REQ_INDIVIDUAL
import io.github.omegadestroyer.pairfree.linux.bluez.bdaddr_t
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_close
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_connect
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_get_access_protos
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_get_proto_port
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_list_append
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_list_free
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_record_free
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_service_search_attr_req
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_uuid128_create
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_list_t
import io.github.omegadestroyer.pairfree.linux.bluez.sdp_record_t
import io.github.omegadestroyer.pairfree.linux.bluez.str2ba
import io.github.omegadestroyer.pairfree.linux.bluez.uuid_t
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.io.IOException

/**
 * [rfcommChannel] below does its own SDP lookup over a raw socket; [LinuxRfcommLink]'s connect path no longer calls it,
 * since [LinuxProfile] asks BlueZ to do that same SDP search itself when `ConnectProfile` is called with the service's
 * UUID. [serviceUuidBytes] and [normalizeBluetoothAddress] stay in general use ([LinuxProfile] canonicalizes a brand's
 * UUID with the former). [rfcommChannel] itself stays only for `pairfree-linux-diag channel` (`Diag.kt`), a standalone
 * check of what BlueZ's SDP server answers for a service, independent of opening the channel; it is a diagnostic, not
 * part of any brand's connect path, so it keeps its own raw `AF_BLUETOOTH`/L2CAP socket (BlueZ's `sdp_connect`) and does
 * not need to work inside Flatpak's sandbox the way the connect path does.
 */
internal fun serviceUuidBytes(service: String): ByteArray {
    val compact = service.replace("-", "")
    val canonical = service.length == 36 && service[8] == '-' && service[13] == '-' && service[18] == '-' && service[23] == '-'
    if ((!canonical && service.length != 32) || compact.length != 32 || compact.any { it.digitToIntOrNull(16) == null }) {
        throw IOException("not a 128-bit Bluetooth service UUID: $service")
    }
    return ByteArray(16) { index -> compact.substring(index * 2, index * 2 + 2).toInt(16).toByte() }
}

internal fun normalizeBluetoothAddress(address: String): String {
    val compact = address.replace(":", "")
    val canonical = address.length == 17 && address.indices.filter { it % 3 == 2 }.all { address[it] == ':' }
    if ((!canonical && address.length != 12) || compact.length != 12 || compact.any { it.digitToIntOrNull(16) == null }) {
        throw IOException("not a Bluetooth address: $address")
    }
    return compact.uppercase().chunked(2).joinToString(":")
}

internal fun rfcommChannel(address: String, service: String): Int {
    val normalizedAddress = normalizeBluetoothAddress(address)
    val uuidBytes = serviceUuidBytes(service)
    return memScoped {
        val source = alloc<bdaddr_t>()
        val destination = alloc<bdaddr_t>()
        if (str2ba("00:00:00:00:00:00".cstr, source.ptr) != 0 ||
            str2ba(normalizedAddress.cstr, destination.ptr) != 0
        ) {
            throw IOException("could not parse Bluetooth address: $address")
        }

        val session = sdp_connect(source.ptr, destination.ptr, 0u)
            ?: throw IOException("could not open an SDP session for $normalizedAddress")
        try {
            val serviceUuid = alloc<uuid_t>()
            val created = uuidBytes.usePinned { sdp_uuid128_create(serviceUuid.ptr, it.addressOf(0)) }
            if (created == null) throw IOException("could not prepare SDP service UUID: $service")

            val search = sdp_list_append(null, serviceUuid.ptr)
                ?: throw IOException("could not prepare SDP service search")
            try {
                val attributeId = alloc<UShortVar>()
                attributeId.value = SDP_ATTR_PROTO_DESC_LIST.toUShort()
                val attributes = sdp_list_append(null, attributeId.ptr)
                    ?: throw IOException("could not prepare SDP attribute search")
                try {
                    val records = alloc<CPointerVar<sdp_list_t>>()
                    records.value = null
                    val result = sdp_service_search_attr_req(session, search, SDP_ATTR_REQ_INDIVIDUAL, attributes, records.ptr)
                    val recordList = records.value
                    try {
                        if (result < 0) throw IOException("SDP service lookup failed for $service on $normalizedAddress")
                        var node = recordList
                        var channel: Int? = null
                        while (node != null && channel == null) {
                            val record = node.pointed.data?.reinterpret<sdp_record_t>()
                            if (record != null) {
                                val protocols = alloc<CPointerVar<sdp_list_t>>()
                                protocols.value = null
                                try {
                                    if (sdp_get_access_protos(record, protocols.ptr) == 0) {
                                        protocols.value?.let {
                                            channel = sdp_get_proto_port(it, RFCOMM_UUID).takeIf { port -> port in 1..30 }
                                        }
                                    }
                                } finally {
                                    freeAccessProtocols(protocols.value)
                                }
                            }
                            node = node.pointed.next
                        }
                        channel ?: throw IOException("service $service has no RFCOMM channel on $normalizedAddress")
                    } finally {
                        freeServiceRecords(recordList)
                    }
                } finally {
                    sdp_list_free(attributes, null)
                }
            } finally {
                sdp_list_free(search, null)
            }
        } finally {
            sdp_close(session)
        }
    }
}

private fun freeAccessProtocols(protocols: CPointer<sdp_list_t>?) {
    var node = protocols
    while (node != null) {
        node.pointed.data?.reinterpret<sdp_list_t>()?.let { sdp_list_free(it, null) }
        node = node.pointed.next
    }
    protocols?.let { sdp_list_free(it, null) }
}

private fun freeServiceRecords(records: CPointer<sdp_list_t>?) {
    var node = records
    while (node != null) {
        node.pointed.data?.reinterpret<sdp_record_t>()?.let { sdp_record_free(it) }
        node = node.pointed.next
    }
    records?.let { sdp_list_free(it, null) }
}
