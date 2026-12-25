package io.github.omegadestroyer.pairfree.protocol.honor

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiTlv

/**
 * The paired devices HONOR AI Space lists (`2B 33`): one tag 1 holding a tag 2 for each, with the name (tag 3), the kind (4), an identifier (5), whether it
 * is connected (6) and whether it connects on its own (7). `2B 34` with the identifier in tag 1 and 1 or 0 in tag 2 connects or disconnects; `2B 36`
 * the same way turns its automatic connection on or off. The app's unpairing (action 2) is never sent. Names and identifiers stay out of the device report.
 */
internal class HonorPeers {
    private class Host(val id: ByteArray, val name: String?, val connected: Boolean, val auto: Boolean?)

    private var hosts: List<Host> = emptyList()

    /** Takes the list's answer; true when it holds at least one device. */
    fun receive(fields: List<HuaweiTlv>): Boolean {
        val entries = honorFields(fields.value(1) ?: return false) ?: return false
        hosts = entries.filter { it.tag == ENTRY }.mapNotNull { entry ->
            val inner = honorFields(entry.value) ?: return@mapNotNull null
            val id = inner.value(ID)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            Host(
                id.copyOf(),
                inner.value(NAME)?.decodeToString()?.substringBefore('\u0000')?.filterNot(Char::isISOControl)?.trim()?.take(48)?.ifEmpty { null },
                inner.byte(CONNECTED) == 1,
                inner.byte(AUTO)?.let { it == 1 },
            )
        }
        return hosts.isNotEmpty()
    }

    private fun label(host: Host, index: Int): String {
        val name = host.name ?: return "?? ${index + 1}"
        return if (hosts.count { it.name == name } > 1) "$name (${index + 1})" else name
    }

    fun names(): List<String> = hosts.mapIndexed { i, host -> label(host, i) }

    fun idOf(name: String): ByteArray? = hosts.withIndex().firstOrNull { label(it.value, it.index) == name }?.value?.id

    fun nameOf(id: ByteArray): String? = hosts.withIndex().firstOrNull { it.value.id.contentEquals(id) }?.let { label(it.value, it.index) }

    fun knows(id: ByteArray?): Boolean = id != null && hosts.any { it.id.contentEquals(id) }

    private fun offered(key: String): List<Pair<Int, Host>> {
        val all = hosts.withIndex().map { it.index to it.value }
        return when (key) {
            CONNECT -> all.filterNot { it.second.connected }
            DISCONNECT -> all.filter { it.second.connected }
            AUTO_ON -> all.filter { it.second.auto == false }
            AUTO_OFF -> all.filter { it.second.auto == true }
            else -> emptyList()
        }
    }

    fun rows(autoConnect: Boolean): List<Setting> = buildList {
        for (key in if (autoConnect) listOf(CONNECT, DISCONNECT, AUTO_ON, AUTO_OFF) else listOf(CONNECT, DISCONNECT)) {
            val list = offered(key)
            if (list.isNotEmpty()) add(Setting.Choice(key, null, list.map { (i, host) -> label(host, i) }))
        }
    }

    /** The write for the device [name] names under [key], or null when that device is not offered there. */
    fun change(key: String, name: String): HonorMessage? {
        val host = offered(key).firstOrNull { label(it.second, it.first) == name }?.second ?: return null
        val op = if (key == CONNECT || key == DISCONNECT) HonorCommand.PEER_EXECUTE else HonorCommand.PEER_AUTO_CONNECT
        val value = if (key == CONNECT || key == AUTO_ON) 1 else 0
        return HonorMessage(op, tlv(1, host.id) + tlv(2, value))
    }

    /** Only the writes above, to a listed device, and never the unpairing action. */
    fun allows(message: HonorMessage): Boolean {
        val fields = message.fields() ?: return false
        return fields.map(HuaweiTlv::tag) == listOf(1, 2) && fields.byte(2) in 0..1 && knows(fields.value(1))
    }

    companion object {
        const val CONNECT = "hn_peer_connect"
        const val DISCONNECT = "hn_peer_disconnect"
        const val AUTO_ON = "hn_peer_auto_on"
        const val AUTO_OFF = "hn_peer_auto_off"
        private const val ENTRY = 2
        private const val NAME = 3
        private const val ID = 5
        private const val CONNECTED = 6
        private const val AUTO = 7
    }
}
