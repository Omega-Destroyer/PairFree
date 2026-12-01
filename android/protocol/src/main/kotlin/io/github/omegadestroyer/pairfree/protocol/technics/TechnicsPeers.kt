package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** Names and addresses are held only for the current control connection. */
internal class TechnicsPeers {
    private data class Peer(val address: List<Byte>, val name: String, val value: Int)
    private val ids = mutableMapOf<List<Byte>, Int>()
    private var prompts = emptyList<Peer>()
    private var registered = emptyList<Peer>()
    private var connected = emptyList<String>()

    private fun id(peer: Peer): Int = ids.getOrPut(peer.address) { ids.size }

    fun read(command: Int, data: ByteArray): Boolean {
        val header = if (command == TechId.PROMPTS) 3 else 1
        val width = when (command) {
            TechId.PROMPTS -> 39
            TechId.REGISTERED -> 40
            else -> 32
        }
        val count = data.u8(header - 1)
        if (count < 0 || data.size != header + count * width) return false
        if (command == TechId.CONNECTED) {
            connected = List(count) { name(data, header + it * width) }.filter(String::isNotEmpty)
            return true
        }
        val records = List(count) {
            val offset = header + it * width
            Peer(data.copyOfRange(offset, offset + 6).toList(), name(data, offset + 6), data.u8(offset + 38))
        }.filter { it.name.isNotEmpty() && it.address.any { byte -> byte != 0.toByte() } }.distinctBy { it.address }
        if (command == TechId.PROMPTS) prompts = records.filter { it.value in LABELS }
        else registered = records.filter { it.value in 0..1 }
        return true
    }

    private fun name(data: ByteArray, offset: Int): String = data.copyOfRange(offset, offset + 32).decodeToString()
        .substringBefore('\u0000').filterNot(Char::isISOControl).trim()

    fun groups(additional: Boolean): List<SettingGroup> = buildList {
        if (connected.isNotEmpty()) add(SettingGroup("tech_connection_group", SettingTab.DEVICE,
            listOf(Setting.Information("tech_connected_devices", connected.joinToString()))))
        for (peer in registered) {
            val id = id(peer)
            add(SettingGroup("tech_connection_group", SettingTab.DEVICE, listOf(
                Setting.Information("tech_registered_$id", peer.name),
                Setting.Action("tech_peer_link_$id", peer.value == 1),
            )))
        }
        for (peer in prompts) {
            val id = id(peer)
            val options = LABELS.filterKeys { additional || it !in 5..7 }.values.toList()
            add(SettingGroup("tech_announcement_group", SettingTab.DEVICE, listOf(
                Setting.Information("tech_registered_$id", peer.name),
                Setting.Choice("tech_peer_prompt_$id", LABELS[peer.value], options),
            )))
        }
    }

    fun edit(change: SettingChange, additional: Boolean): TechEdit? {
        val id = change.key.substringAfterLast('_').toIntOrNull() ?: return null
        return when {
            change is SettingChange.Choice && change.key == "tech_peer_prompt_$id" -> {
                val peer = prompts.firstOrNull { this.id(it) == id } ?: return null
                val value = LABELS.entries.firstOrNull { it.value == change.option }?.key ?: return null
                if (!additional && value in 5..7) return null
                TechEdit(RacePacket(70, peer.address.toByteArray() + techBytes(value)), RacePacket.of(TechId.PROMPTS), commit = 72)
            }
            change is SettingChange.Press && change.key == "tech_peer_link_$id" -> {
                val peer = registered.firstOrNull { this.id(it) == id } ?: return null
                TechEdit(RacePacket(109, techBytes(1 - peer.value) + peer.address.toByteArray()), RacePacket.of(TechId.REGISTERED))
            }
            else -> null
        }
    }

    private companion object {
        val LABELS = mapOf(
            0 to "tech_prompt_connected", 1 to "tech_prompt_tone", 2 to "tech_prompt_phone",
            3 to "tech_prompt_computer", 4 to "tech_prompt_player", 5 to "tech_prompt_phone2",
            6 to "tech_prompt_tablet", 7 to "tech_prompt_device", 240 to "tech_none",
        )
    }
}
