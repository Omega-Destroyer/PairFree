package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** Names and addresses are held only for the current control connection. [none] offers "no announcement", which only the A1000's screen has. */
internal class TechnicsPeers(private val none: Boolean) {
    private data class Peer(val address: List<Byte>, val name: String, val value: Int)
    private val ids = mutableMapOf<List<Byte>, Int>()
    private var prompts = emptyList<Peer>()
    private var registered = emptyList<Peer>()
    private var connected = emptyList<String>()

    private fun id(peer: Peer): Int = ids.getOrPut(peer.address) { ids.size }

    fun read(command: Int, data: ByteArray): Boolean {
        val header = if (command == TechnicsCommand.GET_VP_SETTINGS) 3 else 1
        val width = when (command) {
            TechnicsCommand.GET_VP_SETTINGS -> 39
            TechnicsCommand.GET_REGISTERED_DEVICE -> 40
            else -> 32
        }
        val count = data.u8(header - 1)
        if (count < 0 || data.size != header + count * width) return false
        if (command == TechnicsCommand.GET_CONNECTED_DEVICES) {
            connected = List(count) { name(data, header + it * width) }.filter(String::isNotEmpty)
            return true
        }
        val records = List(count) {
            val offset = header + it * width
            Peer(data.copyOfRange(offset, offset + 6).toList(), name(data, offset + 6), data.u8(offset + 38))
        }.filter { it.name.isNotEmpty() && it.address.any { byte -> byte != 0.toByte() } }.distinctBy { it.address }
        if (command == TechnicsCommand.GET_VP_SETTINGS) prompts = records.filter { it.value in LABELS }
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
            val options = LABELS.filterKeys { offered(it, additional) }.values.toList()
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
                if (!offered(value, additional)) return null
                TechEdit(RacePacket(TechnicsCommand.SET_VP_CONNECTED, peer.address.toByteArray() + techBytes(value)), RacePacket.of(TechnicsCommand.GET_VP_SETTINGS), commit = TechnicsCommand.FIX_VP_SETTINGS)
            }
            change is SettingChange.Press && change.key == "tech_peer_link_$id" -> {
                val peer = registered.firstOrNull { this.id(it) == id } ?: return null
                TechEdit(RacePacket(TechnicsCommand.REQ_DEVICE_STATUS, techBytes(1 - peer.value) + peer.address.toByteArray()), RacePacket.of(TechnicsCommand.GET_REGISTERED_DEVICE))
            }
            else -> null
        }
    }

    /** The extra device kinds need the capability, "none" the A1000. */
    private fun offered(value: Int, additional: Boolean): Boolean = (additional || value !in 5..7) && (none || value != 240)

    private companion object {
        val LABELS = mapOf(
            0 to "tech_prompt_connected", 1 to "tech_prompt_tone", 2 to "tech_prompt_phone",
            3 to "tech_prompt_computer", 4 to "tech_prompt_player", 5 to "tech_prompt_phone2",
            6 to "tech_prompt_tablet", 7 to "tech_prompt_device", 240 to "tech_none",
        )
    }
}
