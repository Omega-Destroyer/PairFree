package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.CodecInUse
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblEqBand
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceChip
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import io.github.omegadestroyer.pairfree.protocol.technics.TechnicsBroadcast

/**
 * Denon AH-C500W and AH-C840NCW. Airoha RACE has the same framing over serial and GATT.
 * The service is common to many brands. Ask the device for its model before using Denon's
 * settings, and offer a change only after the corresponding read. See docs/denon/PROTOCOL.md.
 */
public class DenonRaceSession(private val gatt: Boolean = false) : SessionTalk<RacePacket>() {
    private val reader = RaceParser()
    private val noise = DenonNoise()
    private var current = EarbudState()
    private val outbox = linkedSetOf<RacePacket>()
    private val readBacks = linkedSetOf<RacePacket>()
    private val switches = mutableMapOf<DenonCommand, Boolean>()
    private var codec: String? = null
    private var autoPause: String? = null
    private var right: Boolean? = null
    private var peerId: Byte? = null
    private var statusRequested = false
    private var roleChecked = !gatt
    private var memory: DenonMemory? = null
    private var memoryCancelled = false
    // The curve's write: the shared Airoha writer, what it may send next, and the curve asked for while the sender was busy.
    private var writer: JblAirohaEq? = null
    // Kept after the write ends, for the answer to its last message.
    private var written: Set<RacePacket> = emptySet()
    private val expected = mutableListOf<RacePacket>()
    private val curveEq = DenonAhEq({ staged ?: writing ?: memory?.held }, ::stageCurve)
    private var staged: List<JblEqBand>? = null
    private var hosts: List<String> = emptyList()
    // Auracast: the broadcast commands, and the ones it has asked for that are not sent yet.
    private var broadcast = TechnicsBroadcast(PREFIX)
    private val asked = mutableListOf<RacePacket>()
    private var writing: List<JblEqBand>? = null
    private var modern = false
    private val matched: Boolean get() = current.modelName != null
    private val hasTakeover get() = DenonCatalog.takeover(current.modelName, current.firmware?.version)
    private val hasCombined get() = current.firmware?.version.orEmpty() >= DenonWire.RACE_COMBINED_SINCE
    // The app shows Auracast from 3.3.3 on the AH-C500W and from 3.3.31 on the AH-C840NCW.
    private val hasBroadcast: Boolean get() {
        val since = if (current.modelName.orEmpty().endsWith("C500W")) DenonWire.RACE_AURACAST_C500 else DenonWire.RACE_AURACAST_C840
        return matched && current.firmware?.version?.let { atLeast(it, since) } == true
    }

    override val pacing: Pacing = Pacing(replyMs = 2_000, gapMs = 20)
    override val state: EarbudState get() = current

    /** The custom curve's editor: once the PEQ table is read, with both earbuds there and the equalizer not switched off. */
    public val bandEq: DenonAhEq?
        get() = curveEq.takeIf { matched && peerId != null && memory?.eqReady == true && switches[eqSwitch] != false }
    override val eq: Any? get() = bandEq?.let { it to it.eqReport }
    override val groups: List<SettingGroup> get() = buildList {
        if (!matched) return@buildList
        codec?.let { add(CodecInUse.group(it)) }
        if (peerId != null) autoPause?.let {
            add(SettingGroup("denon_playback", SettingTab.DEVICE, listOf(Setting.Choice("denon_pause", it, pauseOptions))))
        }
        switches[eqSwitch]?.let {
            add(SettingGroup("denon_sound", SettingTab.SOUND, listOf(Setting.Toggle("denon_eq", it))))
        }
        switches[touch]?.let {
            add(SettingGroup("denon_controls", SettingTab.CONTROLS, listOf(Setting.Toggle("denon_touch", it))))
        }
        val bluetooth = buildList {
            switches[multipoint]?.let { add(choice("denon_multipoint", it)) }
            if (hasTakeover && switches[multipoint] == true) switches[takeover]?.let { add(Setting.Toggle("denon_takeover", it)) }
            switches[leAudio]?.let { add(choice("denon_le_audio", it)) }
            add(Setting.Action("denon_pair"))
        }
        add(SettingGroup("denon_bluetooth", SettingTab.DEVICE, bluetooth))
        if (hosts.isNotEmpty()) add(SettingGroup("denon_hosts_group", SettingTab.DEVICE, listOf(Setting.Information("denon_hosts", hosts.joinToString("\n")))))
        if (hasBroadcast) broadcast.group()?.let { add(it) }
        memory?.let { m -> addAll(m.groups.filter { it.key != "denon_curve" || bandEq == null }) }
    }

    private fun choice(key: String, on: Boolean) = Setting.Choice(key, if (on) "on" else "off", listOf("off", "on"))
    private fun stageCurve(curve: List<JblEqBand>): Boolean {
        if (bandEq == null) return false
        staged = curve
        return true
    }

    /** The first messages of the staged curve's write; empty while the storage is busy, and then it follows on its own. */
    public fun takeWrite(): List<RacePacket> {
        val curve = staged ?: return emptyList()
        val storage = memory ?: return emptyList()
        if (writer != null || !storage.idle || bandEq == null) return emptyList()
        staged = null
        val w = JblAirohaEq.of(
            if (modern) RaceChip.AB158X else RaceChip.AB1568, true, 1, DenonWire.EQ_CATEGORY, curve, 0f, AirohaPeq.Library.PEQ_Q,
            uiFields = JblAirohaEq.UiFields(
                DenonWire.RACE_EQ_PAYLOAD, DenonWire.RACE_EQ_RATES, autoRescale = false, bandTypes = true, twicePeak = true, floatBands = true,
            ),
        ) ?: return emptyList()
        val first = w.start()
        if (first.isEmpty()) return emptyList()
        writer = w
        written = w.sent
        writing = curve
        expected += first
        return first
    }

    private fun endWrite() {
        if (writer == null) return
        writer = null
        writing = null
        expected.clear()
        // Only the earbuds' own copy is shown from here on.
        memory?.rereadCurve()
        memory?.pending?.let { outbox += it }
    }

    override fun start(): List<RacePacket> = listOf(if (roleChecked) model.read() else role)
    override fun takeOutbox(): List<RacePacket> = outbox.toList().also { outbox.clear() }
    override fun takeReadBacks(): List<RacePacket> = readBacks.toList().also { readBacks.clear() }

    override fun poll(): List<RacePacket> = if (!matched) emptyList() else buildList {
        add(side)
        add(destinations)
        add(battery(DenonWire.RACE_AGENT))
        add(battery(DenonWire.RACE_CASE))
        add(codecType.read())
        add(connected)
        if (noise.supported) add(noise.read)
    }

    private fun individualReads() {
        for (setting in settings) if (setting !== takeover || hasTakeover) outbox += setting.read()
    }

    private fun readSettings() {
        if (statusRequested) return
        statusRequested = true
        outbox += connected
        if (hasBroadcast) ask(broadcastState)
        // BluetoothCommunicator compares the firmware as text, including on 3.3.31.
        if (hasCombined) outbox += combined.read()
        else individualReads()
    }

    private fun ask(packet: RacePacket) {
        asked += packet
        outbox += packet
    }

    override fun replyMs(message: RacePacket): Long = if (message.id in TechnicsBroadcast.IDS) broadcast.replyMs(message.id) else pacing.replyMs

    override fun unanswered(sent: RacePacket): Boolean {
        if (sent.id in TechnicsBroadcast.IDS) {
            val before = broadcast.group()
            broadcast.unanswered(sent).forEach(::ask)
            return before != broadcast.group()
        }
        if (sent == firmware) readSettings()
        if (sent == combined.read()) individualReads()
        if (sent.id == noise.writeId) noise.timeout()
        // The curve's sync has no answer; any other silence ends the write.
        if (sent.id != JblRace.PEQ_SYNC_UI && writer?.sent?.contains(sent) == true) endWrite()
        memory?.timeout(sent)
        return false
    }

    private fun write(command: DenonCommand, on: Boolean): RacePacket {
        val id = checkNotNull(command.set)
        if (command === leAudio) return RacePacket.of(id, if (on) DenonWire.RACE_LE_ON else DenonWire.RACE_LE_OFF, 0)
        val enabled = if (command === touch) DenonWire.RACE_TOUCH_ON else DenonWire.RACE_ENABLED
        return RacePacket.of(id, command.feature, 0, if (on) enabled else 1 - enabled)
    }

    override fun allowed(message: RacePacket): Boolean {
        if (!roleChecked) return message == role
        if (message == model.read()) return true
        if (!matched || message.type != JblRace.TYPE_COMMAND) return false
        if (writer != null && message == expected.firstOrNull()) return true
        if (message.id in broadcastIds) return hasBroadcast && message in asked
        if (message == connected) return true
        if (message.id in storageIds) return memory?.allowed(message) == true
        if (message == side || message == destinations || message == firmware || message == pair) return true
        if (message == noise.features) return modern
        if (message == noise.read) return noise.supported
        if (message.id == noise.writeId) return current.supports(Command.ANC_MODE) && noise.allowed(message)
        if (message == battery(DenonWire.RACE_AGENT) || message == battery(DenonWire.RACE_CASE)) return true
        if (message == battery(DenonWire.RACE_PARTNER)) return peerId != null
        if (message == combined.read()) return hasCombined
        if (message.id == pause.set && message.module == pause.feature) {
            return peerId != null && autoPause != null && pauseOptions.indices.any { message == RacePacket.configSet(pause.feature, it) }
        }
        if (settings.any { message == it.read() && (it !== takeover || hasTakeover) }) return true
        return switches.keys.any { cmd ->
            (cmd !== takeover || hasTakeover && switches[multipoint] == true) && (message == write(cmd, false) || message == write(cmd, true))
        }
    }

    override fun bytes(message: RacePacket): ByteArray {
        require(allowed(message))
        if (message.id == noise.writeId) noise.sending(message)
        memory?.sent(message)
        if (message == expected.firstOrNull()) expected.removeAt(0)
        asked.remove(message)
        return message.bytes()
    }

    override fun describe(message: RacePacket): String = "RACE ${message.id.toString(16)} module ${message.module}"

    override fun set(command: Command, value: Int): List<RacePacket>? {
        if (command != Command.ANC_MODE || !current.supports(command) || value !in noise.modes) return null
        readBacks += noise.read
        return noise.write(value)
    }

    override fun change(change: SettingChange): List<RacePacket>? {
        if (!matched) return null
        if (change.key.startsWith("denon_bc_")) {
            if (!hasBroadcast) return null
            return broadcast.change(change)?.also { asked += it }
        }
        if (change == SettingChange.Press("denon_pair")) return listOf(pair)
        if (change is SettingChange.Choice && change.key == "denon_pause") {
            val index = pauseOptions.indexOf(change.option)
            if (index < 0 || peerId == null || autoPause == null) return null
            readBacks += pause.read()
            return listOf(RacePacket.configSet(pause.feature, index))
        }
        if (change.key == "denon_rename" && change is SettingChange.Choice && peerId != null) {
            return memory?.rename(change.option)?.let { listOf(it) }
        }
        val command = when (change.key) {
            "denon_touch" -> touch
            "denon_eq" -> eqSwitch
            "denon_multipoint" -> multipoint
            "denon_takeover" -> takeover
            "denon_le_audio" -> leAudio
            else -> return null
        }
        val on = if (command === leAudio || command === multipoint) {
            when ((change as? SettingChange.Choice)?.option) {
                "on" -> true
                "off" -> false
                else -> return null
            }
        } else (change as? SettingChange.Toggle)?.on ?: return null
        val packet = write(command, on)
        if (!allowed(packet)) return null
        readBacks += command.read()
        if (command === multipoint && on && hasTakeover) readBacks += takeover.read()
        return listOf(packet)
    }

    override fun answers(sent: RacePacket, got: Any): Boolean {
        val reply = got as? RacePacket ?: return false
        if (reply.id != sent.id) return false
        if (sent in written) return true
        if (sent.id in TechnicsBroadcast.IDS) return broadcast.answers(sent, reply)
        return when (sent.id) {
            batteryId, firmware.id -> reply.payload.getOrNull(1) == sent.payload.firstOrNull() ||
                (reply.payload.size == 1 && reply.status != 0)
            JblRace.CONFIG_GET, JblRace.CONFIG_SET, noise.read.id -> reply.type == JblRace.TYPE_RESPONSE && reply.module == sent.module
            noise.writeId -> reply.type == JblRace.TYPE_RESPONSE && reply.payload.getOrNull(1) == sent.payload.getOrNull(1)
            JblRace.RELAY -> reply.type == JblRace.TYPE_INDICATION
            else -> reply.type == JblRace.TYPE_RESPONSE
        }
    }

    override fun feed(bytes: ByteArray): Fed {
        val before = current
        val rows = groups
        val answers = mutableListOf<RacePacket>()
        for (packet in reader.feed(bytes)) {
            if (!roleChecked) {
                if (packet.id == role.id && packet.type == JblRace.TYPE_RESPONSE && packet.status == 0 &&
                    packet.data.singleOrNull()?.toInt() == DenonWire.RACE_LE_AGENT) {
                    roleChecked = true
                    answers += RacePacket(packet.id, type = packet.type)
                    outbox += model.read()
                }
                continue
            }
            if (matched && event(packet)) continue
            if (packet.type != JblRace.TYPE_RESPONSE && packet.type != JblRace.TYPE_INDICATION) continue
            val w = writer
            if (w != null && w.receive(packet) { next -> expected += next; outbox += next }) {
                if (w.done || w.failed) endWrite()
                answers += RacePacket(packet.id, type = packet.type)
                continue
            }
            if (packet.id in TechnicsBroadcast.IDS) {
                if (!hasBroadcast) continue
                // Names and addresses stay in the broadcast list; the sender only needs the id, type and status.
                broadcast.receive(packet)?.forEach(::ask)
                answers += RacePacket(packet.id, packet.payload.copyOf(minOf(1, packet.payload.size)), packet.type)
                continue
            }
            if (matched && packet.id == destinations.id && packet.payload.size % 2 == 0) {
                // Recheck the actual destination before a pending job can advance to a write.
                val bytes = packet.payload
                val at = bytes.indices.step(2).singleOrNull { bytes[it].toInt() == DenonWire.RACE_PARTNER_TYPE }
                val id = at?.let { bytes[it + 1] }
                if (id != peerId) {
                    forgetMemory()
                    autoPause = null
                    peerId = id
                    if (id != null && statusRequested) outbox += pause.read()
                    right?.let { put(if (it) Command.BATTERY_LEFT else Command.BATTERY_RIGHT, null) }
                }
            }
            val storage = memory
            if (storage != null && storage.receive(packet)) {
                if (!modern && storage.modern == true) {
                    modern = true
                    outbox += noise.features
                }
                storage.pending?.let { outbox += it }
                // The NV job already checked the in-flight key and any relay envelope. Discard names and records.
                answers += RacePacket(packet.id, type = packet.type)
                continue
            }
            // An unrelated relay or stale NV response must never release the sender waiting for the current job.
            if (packet.id in storageIds) continue
            if (packet.id == JblRace.CONFIG_GET && packet.module == model.feature) {
                if (packet.type != JblRace.TYPE_RESPONSE || packet.status != 0) continue
                val data = packet.data
                if (data.size != DenonWire.RACE_MODEL_LENGTH) continue
                val found = DenonCatalog.fromModelNumber(data.decodeToString()) ?: continue
                if (!matched) {
                    current = current.copy(modelName = found.name)
                    outbox += side
                    outbox += destinations
                    outbox += firmware
                    outbox += battery(DenonWire.RACE_AGENT)
                    outbox += battery(DenonWire.RACE_CASE)
                }
            } else if (!matched) continue
            else if (packet.id == destinations.id) {
                // This reply is pairs of destination type and id, without a leading status.
                if (packet.payload.size % 2 != 0) continue
                if (peerId != null) outbox += battery(DenonWire.RACE_PARTNER)
                if (memory == null && !memoryCancelled) right?.let {
                    val initial = DenonMemory(it, peerId != null)
                    memory = initial
                    initial.pending?.let { request -> outbox += request }
                }
                if (packet.type == JblRace.TYPE_INDICATION) continue
            } else if (packet.status != 0) {
                if (packet.id == noise.writeId) noise.answered(packet)
                if (packet.id == firmware.id) readSettings()
                if (packet.id == JblRace.CONFIG_GET && packet.module == combined.feature && hasCombined) individualReads()
            } else if (!decode(packet)) continue
            // Match by id/module/role only. A combined read includes a serial; never retain it in the answer queue.
            val key = when (packet.id) {
                JblRace.CONFIG_GET, JblRace.CONFIG_SET, noise.read.id -> packet.payload.take(3)
                batteryId, firmware.id, noise.writeId -> packet.payload.take(2)
                else -> emptyList()
            }
            answers += RacePacket(packet.id, key.toByteArray(), packet.type)
        }
        // A curve asked for while the storage was busy starts once it is free.
        outbox += takeWrite()
        return Fed(before != current || rows != groups, answers)
    }

    private fun event(packet: RacePacket): Boolean {
        if (packet.type == JblRace.TYPE_COMMAND && packet.id == handover && packet.payload.size == 4 &&
            packet.payload[0].toInt() == DenonWire.EVENT_HANDOVER && packet.payload[1].toInt() == 0 && packet.payload[2].toInt() == 0) {
            resetRoles()
            return true
        }
        if (packet.type != JblRace.TYPE_COMMAND_NO_RESPONSE && packet.type != JblRace.TYPE_INDICATION) return false
        if (packet.id != JblRace.MMI_GET) return false
        // On Denon, even 5C (normally command-without-response) has the MMI module and status prefix.
        val value = packet.payload.getOrNull(3) ?: return true
        if (packet.payload[2].toInt() != 0) return true
        when (packet.module) {
            DenonWire.EVENT_AGENT_BATTERY -> level(DenonWire.RACE_AGENT, value)
            DenonWire.EVENT_PARTNER_BATTERY -> level(DenonWire.RACE_PARTNER, value)
            DenonWire.EVENT_CASE_BATTERY -> level(DenonWire.RACE_CASE, value)
            DenonWire.EVENT_TWS -> resetRoles()
            noise.read.module -> if (noise.supported) outbox += noise.read
        }
        return true
    }

    private fun forgetMemory() {
        writer = null
        writing = null
        staged = null
        expected.clear()
        // NV replies lack a key. After cancelling an outstanding request there is no safe way to
        // distinguish its delayed response from the first one of a new discovery on the same link.
        if (memory?.awaitingReply == true) memoryCancelled = true
        memory = null
    }

    private fun clearAgent() {
        forgetMemory()
        right = null
        peerId = null
        autoPause = null
        modern = false
        noise.capabilities(byteArrayOf())
        current = current.copy(noiseModeValues = emptyList())
        put(Command.ANC_MODE, null)
        put(Command.BATTERY_LEFT, null)
        put(Command.BATTERY_RIGHT, null)
    }

    private fun resetRoles() {
        clearAgent()
        hosts = emptyList()
        broadcast = TechnicsBroadcast(PREFIX)
        asked.clear()
        switches.clear()
        codec = null
        put(Command.FIRMWARE_VERSION, null)
        current = current.copy(modelName = null)
        statusRequested = false
        roleChecked = !gatt
        outbox.clear()
        readBacks.clear()
        outbox += start()
    }

    private fun level(role: Int, reading: Byte) {
        val command = when (role) {
            DenonWire.RACE_AGENT -> right?.let { if (it) Command.BATTERY_RIGHT else Command.BATTERY_LEFT }
            DenonWire.RACE_PARTNER -> right?.takeIf { peerId != null }?.let { if (it) Command.BATTERY_LEFT else Command.BATTERY_RIGHT }
            DenonWire.RACE_CASE -> Command.BATTERY_CASE
            else -> null
        } ?: return
        val level = reading.toInt() and DenonWire.RACE_BATTERY_MASK
        put(command, if (level <= 100) Value.Number(level) else null)
    }

    private fun decode(packet: RacePacket): Boolean {
        val data = packet.data
        when (packet.id) {
            noise.features.id -> {
                if (!modern || packet.type != JblRace.TYPE_RESPONSE) return false
                noise.capabilities(packet.payload)
                current = current.copy(noiseModeValues = noise.modes)
                put(Command.ANC_MODE, null)
                if (noise.supported) outbox += noise.read
            }
            noise.read.id -> {
                if (!noise.supported || packet.module != noise.read.module || data.isEmpty()) return false
                val mode = noise.decode(data[0].toInt())?.takeIf { it in noise.modes }
                put(Command.ANC_MODE, mode?.let(Value::Number))
            }
            side.id -> {
                if (packet.type != JblRace.TYPE_RESPONSE) return false
                val value = data.singleOrNull()?.toInt()?.takeIf { it in 0..1 } ?: return false
                val now = value == DenonWire.RACE_RIGHT
                if (right != null && right != now) clearAgent()
                right = now
            }
            firmware.id -> {
                if (packet.type != JblRace.TYPE_INDICATION || data.size < 3 || data[0].toInt() != DenonWire.RACE_AGENT ||
                    (data[1].toInt() and 255) != data.size - 2) return false
                val version = data.decodeToString(2).trimEnd('\u0000', ' ')
                if (versionFormat.matches(version)) put(Command.FIRMWARE_VERSION, Value.Text("${current.modelName}_$version"))
                readSettings()
            }
            batteryId -> {
                if (data.size != 2) return false // A status-only response precedes the reading.
                level(data[0].toInt(), data[1])
            }
            JblRace.CONFIG_GET -> {
                if (packet.type != JblRace.TYPE_RESPONSE) return false
                if (packet.module == combined.feature) {
                    if (!hasCombined) return false
                    if (data.size < 20) {
                        individualReads()
                        return true
                    }
                    // Skip the 13-byte serial.
                    update(touch, data[13].toInt())
                    update(codecType, data[14].toInt())
                    update(pause, data[15].toInt())
                    update(eqSwitch, data[16].toInt())
                    update(multipoint, data[17].toInt())
                    update(takeover, data[18].toInt())
                    update(leAudio, data[19].toInt(), combinedReply = true)
                } else {
                    val setting = settings.firstOrNull { it.feature == packet.module } ?: return false
                    update(setting, data.singleOrNull()?.toInt() ?: return false)
                }
            }
            connected.id -> {
                if (packet.type != JblRace.TYPE_RESPONSE) return false
                hosts = hostNames(data) ?: return false
            }
            noise.writeId -> noise.answered(packet)
            JblRace.CONFIG_SET, pair.id -> Unit // Wait for the read-back before changing the row.
            else -> return false
        }
        return true
    }

    /** The connected hosts: a count, then each name's length and UTF-8 bytes; an empty name keeps its place. */
    private fun hostNames(data: ByteArray): List<String>? {
        var at = 1
        return List(data.getOrNull(0)?.toInt()?.and(255) ?: return null) { i ->
            val length = data.getOrNull(at)?.toInt()?.and(255) ?: return null
            if (at + 1 + length > data.size) return null
            val name = data.copyOfRange(at + 1, at + 1 + length).decodeToString().filterNot(Char::isISOControl).trim()
            at += 1 + length
            name.ifEmpty { "#${i + 1}" }
        }
    }

    private fun atLeast(version: String, since: String): Boolean {
        val have = version.split('.').map { it.toIntOrNull() ?: 0 }
        val want = since.split('.').map(String::toInt)
        for (i in 0 until maxOf(have.size, want.size)) {
            val d = have.getOrElse(i) { 0 } - want.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return true
    }

    private fun put(command: Command, value: Value?) {
        current = current.copy(values = if (value == null) current.values - command else current.values + (command to value))
    }

    private fun update(setting: DenonCommand, value: Int, combinedReply: Boolean = false) {
        if (setting === pause) {
            autoPause = pauseOptions.getOrNull(value).takeIf { peerId != null }
        } else if (setting === codecType) {
            codec = when (value) {
                DenonWire.CODEC_SBC -> "SBC"
                DenonWire.CODEC_LC3 -> "LC3"
                DenonWire.CODEC_AAC -> "AAC"
                else -> null
            }
        } else if (setting === leAudio && value in 0..DenonWire.RACE_LE_ACTIVE) {
            switches[setting] = if (combinedReply) value == DenonWire.RACE_LE_ACTIVE else value != 0
        } else if (value in 0..1) {
            switches[setting] = value == (if (setting === touch) DenonWire.RACE_TOUCH_ON else DenonWire.RACE_ENABLED)
        } else switches.remove(setting)
    }

    private companion object {
        const val PREFIX = "denon_"
        val connected get() = RacePacket(denonCommand(DenonCommands.RACE_HOSTS).get)
        val broadcastState get() = RacePacket(TechnicsBroadcast.GET_STATE)

        /** Denon's own table of the broadcast messages; [TechnicsBroadcast] builds no other. */
        val broadcastIds = listOf(
            DenonCommands.RACE_BC_SCAN, DenonCommands.RACE_BC_SELECT, DenonCommands.RACE_BC_PLAY, DenonCommands.RACE_BC_STOP,
            DenonCommands.RACE_BC_RESET, DenonCommands.RACE_BC_STATE, DenonCommands.RACE_BC_CODE,
        ).map { denonCommand(it).get }.toSet()
        val model = denonCommand(DenonCommands.RACE_MODEL)
        val combined = denonCommand(DenonCommands.RACE_STATUS)
        val pause = denonCommand(DenonCommands.RACE_PAUSE)
        val pauseOptions = listOf("never", "one", "both")
        val touch = denonCommand(DenonCommands.RACE_TOUCH)
        val codecType = denonCommand(DenonCommands.RACE_CODEC)
        val multipoint = denonCommand(DenonCommands.RACE_MULTIPOINT)
        val takeover = denonCommand(DenonCommands.RACE_TAKEOVER)
        val eqSwitch = denonCommand(DenonCommands.RACE_EQ)
        val leAudio = denonCommand(DenonCommands.RACE_LE_AUDIO)
        val settings = listOf(multipoint, takeover, leAudio, touch, eqSwitch, codecType, pause)
        val side = RacePacket(denonCommand(DenonCommands.RACE_SIDE).get)
        val destinations = RacePacket(denonCommand(DenonCommands.RACE_DESTINATIONS).get)
        val role = RacePacket(denonCommand(DenonCommands.RACE_ROLE).get)
        val handover = denonCommand(DenonCommands.RACE_HANDOVER).get
        val storageIds = setOf(denonCommand(DenonCommands.RACE_NV).get, denonCommand(DenonCommands.RACE_NAME).set, JblRace.RELAY)
        val firmware get() = RacePacket.of(denonCommand(DenonCommands.RACE_FIRMWARE).get, DenonWire.RACE_AGENT)
        val pair get() = RacePacket.of(denonCommand(DenonCommands.RACE_PAIR).get, DenonWire.RACE_PAIRING, 0)
        val batteryId = denonCommand(DenonCommands.RACE_BATTERY).get
        val versionFormat = Regex("""[0-9]+(?:\.[0-9]+){1,4}""")
        fun battery(role: Int) = RacePacket.of(batteryId, role)
        fun DenonCommand.read() = RacePacket.of(get, feature, 0)
    }
}
