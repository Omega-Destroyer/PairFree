package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/**
 * The headphones as an Auracast receiver (AZ100 and A1000, with LE Audio on): Airoha's LE Audio broadcast commands 2200 to 2209, in the order Audio Connect's
 * Auracast screen uses them (docs/technics/PROTOCOL.md, Auracast). The headphones do the scanning; the phone names the source and the sub-group, and types the
 * broadcast code when they ask for one. The sources' names and addresses are held in memory for this connection only.
 */
internal class TechnicsBroadcast {
    private enum class State { IDLE, SCANNING, SELECTING, RECEIVING }
    private class Source(val address: ByteArray, val type: Int, val sid: Int, var name: String)

    private val sources = linkedMapOf<String, Source>()
    private var state = State.IDLE
    private var known = false
    private var selected: Source? = null
    private var subgroups = emptyList<Int>()
    private var subgroup: Int? = null
    private var encrypted = false
    private var asked = false
    private var code = ""
    private var plays = 0
    private var problem: String? = null

    private fun key(address: ByteArray) = address.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /** A name for the list: the broadcast's name, numbered when two have the same or none. */
    private fun labels(): Map<String, Source> {
        val out = linkedMapOf<String, Source>()
        sources.values.forEachIndexed { index, source ->
            val name = source.name.ifEmpty { "#${index + 1}" }
            out[if (name in out) "$name (${index + 1})" else name] = source
        }
        return out
    }

    fun group(): SettingGroup? {
        if (!known) return null
        val labels = labels()
        val chosen = labels.entries.firstOrNull { it.value === selected }?.key
        val rows = buildList {
            add(Setting.Action(SCAN, state == State.SCANNING))
            if (labels.isNotEmpty()) add(Setting.Choice(SOURCE, chosen, labels.keys.toList()))
            if (subgroups.size > 1) add(Setting.Choice(SUBGROUP, subgroup?.toString(), subgroups.map { it.toString() }))
            if (state == State.SELECTING && encrypted) add(Setting.Text(CODE, code, CODE_LENGTH))
            if (state == State.RECEIVING) {
                add(Setting.Information(RECEIVING_KEY, chosen ?: "tech_bc_on"))
                add(Setting.Action(STOP))
            }
            problem?.let { add(Setting.Information(STATUS, it)) }
        }
        return SettingGroup("tech_broadcast_group", SettingTab.DEVICE, rows)
    }

    private fun play(): List<RacePacket> {
        val id = subgroup ?: return emptyList()
        plays++
        return listOf(RacePacket.of(PLAY, id))
    }

    private fun codePacket(): RacePacket {
        val bytes = code.encodeToByteArray()
        return RacePacket(SET_CODE, ByteArray(CODE_LENGTH) { if (it < bytes.size) bytes[it] else 0 })
    }

    private fun startScan(): List<RacePacket> {
        sources.clear()
        selected = null
        subgroups = emptyList()
        subgroup = null
        problem = null
        state = State.SCANNING
        return listOf(RacePacket.of(SCAN_SOURCES, 3))
    }

    fun change(change: SettingChange): List<RacePacket>? = when {
        !known -> null
        change is SettingChange.Press && change.key == SCAN -> when (state) {
            State.SCANNING -> {
                state = State.IDLE
                listOf(RacePacket.of(SCAN_SOURCES, 0))
            }
            State.IDLE -> startScan()
            else -> listOf(RacePacket.of(RESET)) + startScan()
        }
        change is SettingChange.Press && change.key == STOP -> if (state == State.RECEIVING) listOf(RacePacket.of(STOP_PLAY)) else null
        change is SettingChange.Choice && change.key == SOURCE -> labels()[change.option]?.let { source ->
            selected = source
            subgroups = emptyList()
            subgroup = null
            encrypted = false
            asked = false
            plays = 0
            problem = null
            state = State.SELECTING
            listOf(RacePacket(SELECT, source.address + techBytes(source.type, source.sid)))
        }
        change is SettingChange.Choice && change.key == SUBGROUP -> change.option.toIntOrNull()?.takeIf { it in subgroups }?.let { id ->
            subgroup = id
            plays = 0
            state = State.SELECTING
            if (encrypted && code.isEmpty()) emptyList() else if (encrypted && !asked) listOf(codePacket()) else play()
        }
        change is SettingChange.Choice && change.key == CODE -> {
            code = change.option.take(CODE_LENGTH)
            if (state == State.SELECTING && encrypted && code.isNotEmpty()) {
                if (subgroup == null && subgroups.size == 1) subgroup = subgroups.first()
                asked = true
                listOf(codePacket())
            } else {
                emptyList()
            }
        }
        else -> null
    }

    /** True for the commands this class builds (and nothing else of the 22xx family). */
    fun allows(packet: RacePacket): Boolean = when (packet.id) {
        GET_STATE, STOP_PLAY, RESET -> packet.payload.isEmpty()
        SCAN_SOURCES -> packet.payload.size == 1 && packet.payload.u8(0) in setOf(0, 3)
        SELECT -> selected?.let { packet.payload.contentEquals(it.address + techBytes(it.type, it.sid)) } == true
        PLAY -> packet.payload.size == 1 && packet.payload.u8(0) in subgroups
        SET_CODE -> state == State.SELECTING && packet.payload.contentEquals(codePacket().payload)
        else -> false
    }

    /** True when [got] is what [sent] waits for: the select and the play also wait for the headphones' indication. */
    fun answers(sent: RacePacket, got: RacePacket): Boolean = when (sent.id) {
        SELECT, PLAY -> got.type == JblRace.TYPE_INDICATION || got.status > 0
        GET_STATE -> got.type == JblRace.TYPE_RESPONSE
        else -> true
    }

    fun replyMs(id: Int): Long = when (id) {
        SELECT -> 10_000
        PLAY -> 2_000
        else -> 1_000
    }

    /** The app asks to play again every two seconds, up to five times, while the headphones have not said they receive it. */
    fun unanswered(sent: RacePacket): List<RacePacket> {
        if (state != State.SELECTING) return emptyList()
        if (sent.id == PLAY && plays in 1 until PLAY_TRIES) return play()
        if (sent.id == SELECT && !encrypted || sent.id == PLAY) {
            state = State.IDLE
            selected = null
            problem = "tech_bc_failed"
            return listOf(RacePacket.of(RESET))
        }
        return emptyList()
    }

    /** A response or indication of the 22xx family; returns the messages it asks for. Null when it changes nothing. */
    fun receive(packet: RacePacket): List<RacePacket>? {
        val data = packet.data
        val indication = packet.type == JblRace.TYPE_INDICATION
        val ok = packet.status == 0
        return when {
            packet.id == GET_STATE && !indication -> {
                if (!ok || data.isEmpty()) return null
                known = true
                state = when (data.u8(0)) {
                    1 -> State.SCANNING
                    3 -> State.RECEIVING
                    else -> State.IDLE
                }
                emptyList()
            }
            packet.id == SCAN_SOURCES && !indication -> {
                if (ok || state != State.SCANNING) return null
                state = State.IDLE
                listOf(RacePacket.of(RESET))
            }
            packet.id == SCAN_SOURCES -> {
                if (!ok) {
                    if (state != State.SCANNING) return null
                    state = State.IDLE
                    emptyList()
                } else {
                    val source = parseSource(data) ?: return null
                    val old = sources[key(source.address)]
                    if (old == null) {
                        if (sources.size >= MAX_SOURCES) return null
                        sources[key(source.address)] = source
                    } else {
                        if (source.name.isEmpty() || source.name == old.name) return null
                        old.name = source.name
                    }
                    emptyList()
                }
            }
            packet.id == SELECT && indication -> {
                if (state != State.SELECTING || !ok) return null
                subgroups = parseSubgroups(data)
                subgroup = subgroups.singleOrNull()
                emptyList()
            }
            packet.id == SET_CODE && indication -> {
                if (state != State.SELECTING) return null
                encrypted = packet.status == 1
                if (encrypted) emptyList() else if (subgroup != null) play() else emptyList()
            }
            packet.id == SET_CODE -> {
                if (state != State.SELECTING || !asked || !ok) return null
                encrypted = false
                play()
            }
            packet.id == PLAY && indication -> {
                if (state != State.SELECTING || !ok) return null
                state = State.RECEIVING
                data.u8(0).takeIf { it >= 0 && it in subgroups }?.let { subgroup = it }
                emptyList()
            }
            packet.id == STOP_PLAY && indication -> {
                if (ok && state == State.RECEIVING) {
                    state = State.IDLE
                    selected = null
                    subgroups = emptyList()
                    listOf(RacePacket.of(RESET))
                } else if (packet.status == 1 && (state == State.SELECTING || state == State.RECEIVING)) {
                    state = State.IDLE
                    selected = null
                    subgroups = emptyList()
                    code = ""
                    problem = "tech_bc_wrong_code"
                    listOf(RacePacket.of(RESET))
                } else {
                    null
                }
            }
            else -> null
        }
    }

    /** A scan report after its status: address type, six address bytes, advertising set id, two bytes, then the advertising data. */
    private fun parseSource(data: ByteArray): Source? {
        if (data.size < 10) return null
        var at = 10
        var broadcast = ""
        var local = ""
        while (at + 1 < data.size) {
            val length = data.u8(at)
            val type = data.u8(at + 1)
            if (length < 1 || at + 1 + length > data.size) break
            val text = data.copyOfRange(at + 2, at + 1 + length).decodeToString().filterNot(Char::isISOControl).trim().take(MAX_NAME)
            if (type == 0x30) broadcast = text else if (type == 8 || type == 9) local = text
            at += length + 1
        }
        return Source(data.copyOfRange(1, 7), data.u8(0), data.u8(7), broadcast.ifEmpty { local })
    }

    /** A sub-group list after its status: a count, then for each an id, five bytes, a length and that many bytes, a second length and that many bytes. */
    private fun parseSubgroups(data: ByteArray): List<Int> {
        val count = data.u8(0)
        if (count !in 1..MAX_SUBGROUPS) return emptyList()
        val out = mutableListOf<Int>()
        var at = 1
        repeat(count) {
            val first = data.u8(at + 6)
            val second = data.u8(at + first + 7)
            if (first < 0 || second < 0) return out
            out += data.u8(at)
            at += first + second + 8
        }
        return out
    }

    companion object {
        const val SCAN = "tech_bc_scan"
        const val SOURCE = "tech_bc_source"
        const val SUBGROUP = "tech_bc_subgroup"
        const val CODE = "tech_bc_code"
        const val RECEIVING_KEY = "tech_bc_receiving"
        const val STOP = "tech_bc_stop"
        const val STATUS = "tech_bc_status"

        const val SCAN_SOURCES = TechnicsCommand.LEAUDIO_SCAN_BROADCAST_SOURCE
        const val SELECT = TechnicsCommand.LEAUDIO_SELECT_BROADCAST_SOURCE
        const val PLAY = TechnicsCommand.LEAUDIO_PLAY_BIS
        const val STOP_PLAY = TechnicsCommand.LEAUDIO_STOP_BIS
        const val RESET = TechnicsCommand.LEAUDIO_CLEAR_BIS_SESSION
        const val GET_STATE = TechnicsCommand.LEAUDIO_GET_BIS_STATE
        const val SET_CODE = TechnicsCommand.LEAUDIO_SET_BROADCAST_CODE
        val IDS = setOf(SCAN_SOURCES, SELECT, PLAY, STOP_PLAY, RESET, GET_STATE, SET_CODE)

        private const val CODE_LENGTH = 16
        private const val PLAY_TRIES = 5
        private const val MAX_SOURCES = 24
        private const val MAX_NAME = 40
        private const val MAX_SUBGROUPS = 4
    }
}
