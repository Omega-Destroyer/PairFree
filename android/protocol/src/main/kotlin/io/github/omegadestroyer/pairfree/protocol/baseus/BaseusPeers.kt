package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** Smart connection peer records, as parsed by SmartConnectionViewModel. */
internal class BaseusPeers {
    private var supported = false
    private var pairing = false
    private var pairingRequest: Boolean? = null
    private var peers: List<Peer>? = null
    private val collecting = mutableListOf<Peer>()
    private var count = 0
    private val ids = mutableMapOf<List<Byte>, Int>()

    fun read(opcode: Int, payload: ByteArray, multipoint: Boolean, outbox: MutableList<ByteArray>) {
        when (opcode) {
            0x3b -> if (payload.size == 2 && payload[0].u8() in 0..1) {
                val enabled = payload[0].u8() == 1
                if (enabled && !supported && multipoint) outbox.add(ba(0x3e))
                if (!enabled) multipointChanged(false, outbox)
                supported = enabled
            }
            0x3c -> if (payload.size == 1) {
                val requested = pairingRequest
                pairingRequest = null
                if (requested != null && payload[0].u8() == 1) {
                    pairing = requested && supported && multipoint
                    outbox.add(ba(0x3e))
                }
            }
            0x3e -> if (supported && multipoint) readPeer(payload)
        }
    }

    fun multipointChanged(enabled: Boolean, outbox: MutableList<ByteArray>) {
        if (enabled && supported) outbox.add(ba(0x3e))
        if (!enabled) {
            pairing = false
            pairingRequest = null
            clear()
        }
    }

    private fun clear() {
        peers = null
        collecting.clear()
        count = 0
    }

    private fun readPeer(payload: ByteArray) {
        if (payload.size < 2) return
        val total = payload[1].u8()
        if (total == 0 && payload.size == 2) {
            clear()
            peers = emptyList()
            return
        }
        if (payload.size < 12 || payload.size != 12 + payload[11].u8()) return
        val index = payload[2].u8()
        if (index == 1) {
            collecting.clear()
            count = total
        }
        if (total != count || index !in 1..count || index != collecting.size + 1) return
        val address = payload.slice(5..10)
        if (address.all { it.u8() == 0 || it.u8() == 255 } || collecting.any { it.address == address }) {
            collecting.clear()
            count = 0
            return
        }
        val name = payload.decodeToString(12).filterNot(Char::isISOControl).trim().take(96)
        val id = ids.getOrPut(address) { ids.size + 1 }
        collecting.add(Peer(id, address, name, payload[3].u8() == 1))
        if (index == total) {
            peers = collecting.toList()
            collecting.clear()
            count = 0
        }
    }

    fun group(multipoint: Boolean): SettingGroup? {
        val list = peers ?: return null
        if (!multipoint || !supported) return null
        val connected = list.count { it.connected }
        val rows = buildList {
            if (pairingRequest == null && (pairing || connected < 2)) add(Setting.Action(PAIRING, pairing))
            if (list.isEmpty()) add(Setting.Information("baseus_peer_count", "0"))
            for (peer in list) {
                add(Setting.Information(if (peer.connected) "baseus_peer_connected" else "baseus_peer_saved", peer.name.ifEmpty { "\u2014" }))
                if (peer.connected || connected < 2) add(Setting.Toggle("baseus_peer_link_${peer.id}", peer.connected))
                if (!peer.connected) add(Setting.Action("baseus_peer_forget_${peer.id}"))
            }
        }
        return SettingGroup("baseus_peers", SettingTab.DEVICE, rows)
    }

    fun change(change: SettingChange, multipoint: Boolean): List<ByteArray>? {
        if (!multipoint || !supported) return null
        val list = peers ?: return null
        if (change is SettingChange.Press && change.key == PAIRING) {
            if (pairingRequest != null || !pairing && list.count { it.connected } >= 2) return null
            return listOf(ba(0x3c, if (pairing) 0 else 1))
        }
        val id = change.key.substringAfterLast('_').toIntOrNull() ?: return null
        val peer = list.firstOrNull { it.id == id } ?: return null
        val operation = when {
            change is SettingChange.Toggle && change.key == "baseus_peer_link_$id" && change.on != peer.connected ->
                if (!change.on) 2 else if (list.count { it.connected } < 2) 1 else return null
            change is SettingChange.Press && change.key == "baseus_peer_forget_$id" && !peer.connected -> 3
            else -> return null
        }
        return listOf(ba(0x3d, operation) + peer.address.toByteArray(), ba(0x3e))
    }

    fun allowed(message: ByteArray, multipoint: Boolean): Boolean {
        return when (message[1].u8()) {
            0x3b -> message.size == 2
            0x3c -> change(SettingChange.Press(PAIRING), multipoint)?.single()?.contentEquals(message) == true
            0x3e -> message.size == 2 && supported && multipoint
            0x3d -> {
                if (message.size != 9 || !multipoint || !supported) return false
                val peer = peers?.firstOrNull { it.address == message.slice(3..8) } ?: return false
                val change = if (message[2].u8() == 3) SettingChange.Press("baseus_peer_forget_${peer.id}")
                else SettingChange.Toggle("baseus_peer_link_${peer.id}", message[2].u8() == 1)
                change(change, multipoint)?.first()?.contentEquals(message) == true
            }
            else -> false
        }
    }

    fun sent(message: ByteArray) {
        if (message[1].u8() == 0x3c) pairingRequest = message[2].u8() == 1
    }

    fun unanswered(message: ByteArray): Boolean {
        if (message[1].u8() != 0x3c || pairingRequest == null) return false
        pairingRequest = null
        return true
    }

    private data class Peer(val id: Int, val address: List<Byte>, val name: String, val connected: Boolean)

    companion object {
        private const val PAIRING = "baseus_pair_device"

        fun answer(payload: ByteArray): List<Byte>? =
            if (payload.size == 9 && (payload[7].u8() != 1 || payload[8].u8() != 1)) payload.take(7) else null

        fun replySize(bytes: ByteArray, offset: Int, opcode: Int): Int? = when (opcode) {
            0x3b -> 2
            0x3c -> 1
            0x3d -> 9
            0x3e -> when {
                bytes.size - offset < 2 -> 2
                bytes[offset + 1].u8() == 0 -> 2
                bytes.size - offset < 12 -> 12
                else -> 12 + bytes[offset + 11].u8()
            }
            else -> null
        }
    }
}
