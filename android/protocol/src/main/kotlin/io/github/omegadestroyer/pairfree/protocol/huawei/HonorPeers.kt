package io.github.omegadestroyer.pairfree.protocol.huawei

import io.github.omegadestroyer.pairfree.protocol.Setting

/**
 * The hosts HONOR AI Space lists for the Earbuds 3 Pro (issue #443, the user's recording of the app). `2b33 01=` answers one tag 1 holding a tag 2 for each paired
 * device, and each of those holds the name (tag 3), the kind of device (4), an identifier of 32 bytes followed by the name (5) and whether it is connected (6).
 * `2b34` with that identifier in tag 1 and 1 (connect) or 0 (disconnect) in tag 2 acts on a device. The identifiers and names stay out of the device report; the
 * preferred device (`2b31`) and the push after a change (`2b35`, which shares its number with another model's local address) are not used.
 */
internal class HonorPeers {
    private class Host(val id: ByteArray, val name: String?, val connected: Boolean)

    private var hosts: List<Host> = emptyList()

    /** Takes the list's answer; true when it holds at least one device. */
    fun receive(packet: HuaweiPacket): Boolean {
        val entries = tlvs(packet.field(1) ?: return false) ?: return false
        hosts = entries.filter { it.tag == ENTRY }.mapNotNull { entry ->
            val fields = tlvs(entry.value) ?: return@mapNotNull null
            val id = fields.firstOrNull { it.tag == ID }?.value?.takeIf { it.size >= ID_BYTES } ?: return@mapNotNull null
            Host(
                id.copyOf(),
                fields.firstOrNull { it.tag == NAME }?.value?.decodeToString()?.substringBefore('\u0000')?.filterNot(Char::isISOControl)?.trim()?.take(48)?.ifEmpty { null },
                fields.firstOrNull { it.tag == CONNECTED }?.value?.firstOrNull()?.toInt() == 1,
            )
        }
        return hosts.isNotEmpty()
    }

    private fun tlvs(bytes: ByteArray): List<HuaweiTlv>? {
        var at = 0
        val out = mutableListOf<HuaweiTlv>()
        while (at < bytes.size) {
            if (at + 2 > bytes.size) return null
            val length = bytes[at + 1].toInt() and 0xff
            if (at + 2 + length > bytes.size) return null
            out += HuaweiTlv(bytes[at].toInt() and 0xff, bytes.copyOfRange(at + 2, at + 2 + length))
            at += 2 + length
        }
        return out
    }

    private fun label(host: Host, index: Int): String {
        val name = host.name ?: return "?? ${index + 1}"
        return if (hosts.count { it.name == name } > 1) "$name (${index + 1})" else name
    }

    fun rows(): List<Setting> = buildList {
        fun add(key: String, list: List<Pair<Int, Host>>) {
            if (list.isNotEmpty()) add(Setting.Choice(key, null, list.map { (i, h) -> label(h, i) }))
        }
        val indexed = hosts.withIndex().map { it.index to it.value }
        add(HuaweiPeers.CONNECT, indexed.filterNot { it.second.connected })
        add(HuaweiPeers.DISCONNECT, indexed.filter { it.second.connected })
    }

    /** The write for the device [name] names under [key], or null when that device is not offered there. */
    fun change(key: String, name: String): HuaweiPacket? {
        val connect = when (key) { HuaweiPeers.CONNECT -> true; HuaweiPeers.DISCONNECT -> false; else -> return null }
        val host = hosts.withIndex().firstOrNull { label(it.value, it.index) == name && it.value.connected != connect }?.value ?: return null
        return huaweiPacket(HuaweiCommand.HONOR_PEER_EXECUTE, listOf(HuaweiTlv(1, host.id.copyOf()), HuaweiTlv(2, byteArrayOf(if (connect) 1 else 0))))
    }

    /** Only the write above, to a listed device. */
    fun allows(packet: HuaweiPacket): Boolean =
        packet.op == HuaweiCommand.HONOR_PEER_EXECUTE && packet.fields.map(HuaweiTlv::tag) == listOf(1, 2) &&
            packet.scalar(2) in 0..1 && hosts.any { it.id.contentEquals(packet.field(1)) }

    private companion object {
        const val ENTRY = 2
        const val NAME = 3
        const val ID = 5
        const val CONNECTED = 6
        const val ID_BYTES = 32
    }
}
