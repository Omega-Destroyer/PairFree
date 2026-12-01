package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.CodecInUse
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser

internal fun ByteArray.u8(at: Int): Int = getOrNull(at)?.toInt()?.and(255) ?: -1
internal fun ByteArray.le16(at: Int): Int = u8(at) or (u8(at + 1) shl 8)
internal fun techBytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

internal object TechId {
    const val MODEL = 0
    const val LANGUAGE = 4
    const val TIMER = 6
    const val ASSISTANT = 8
    const val OUTSIDE = 10
    const val A2DP = 16
    const val CODEC = 18
    const val LED = 19
    const val CYCLE = 21
    const val TOUCH = 23
    const val KEYS = 25
    const val AMBIENT = 33
    const val WEAR = 35
    const val VOICE_FOCUS = 46
    const val MULTIPOINT = 50
    const val NOISE_REDUCTION = 52
    const val DELAY = 58
    const val CASE = 64
    const val PROMPTS = 67
    const val WEAR3 = 77
    const val SWITCH_PLAYING = 85
    const val RINGTONE = 87
    const val LE_AUDIO = 89
    const val SAFE_VOLUME = 92
    const val SPATIAL = 99
    const val ADAPTIVE = 103
    const val BALANCE = 110
}

internal data class TechEdit(val write: RacePacket, val read: RacePacket?, val cache: ByteArray? = null)

public class TechnicsTalk(private val named: TechnicsProduct) : SessionTalk<RacePacket>(), BandEq {
    private val parser = RaceParser()
    private val outbox = mutableListOf<RacePacket>()
    private val readBacks = mutableListOf<RacePacket>()
    private val settings = mutableMapOf<Int, ByteArray>()
    private val keys = TechnicsKeys(named)
    private val batteries = mutableMapOf<Int, Int>()
    private var agentSide: Int? = null
    private val equalizer = TechnicsEq(named)
    private var code: Int? = null
    private var modelBytes = byteArrayOf()
    private val preparedWrites = mutableSetOf<RacePacket>()

    public var product: TechnicsProduct? = null
        private set
    public val modelId: Int? get() = code
    public val capabilityBytes: List<Int> get() = modelBytes.drop(3).map { it.toInt() and 255 }
    override var state: EarbudState = EarbudState()
        private set
    override val pacing: Pacing = Pacing(replyMs = 700, gapMs = 45)
    override val eq: Any? get() = eqReport
    override val eqConfirmed: Boolean get() = false
    override val eqRestoresOnConnect: Boolean get() = false

    override fun start(): List<RacePacket> = listOf(RacePacket.of(TechId.MODEL))
    override fun bytes(message: RacePacket): ByteArray {
        equalizer.sending(message)
        return message.bytes()
    }

    override fun unanswered(sent: RacePacket): Boolean {
        equalizer.unanswered(sent)
        return false
    }
    override fun takeOutbox(): List<RacePacket> = outbox.toList().also { outbox.clear() }
    override fun takeReadBacks(): List<RacePacket> = readBacks.toList().also { readBacks.clear() }

    private fun reads(model: TechnicsProduct): Set<Int> = buildSet {
        addAll(listOf(TechId.LANGUAGE, TechId.TIMER, TechId.ASSISTANT, TechId.OUTSIDE, TechId.A2DP, TechId.CODEC, TechId.AMBIENT))
        if (hasBit(3, 2)) add(TechId.LED)
        if (hasBit(3, 3)) add(TechId.CYCLE)
        if (hasBit(3, 4)) add(TechId.TOUCH)
        if (model.generation >= 2) addAll(listOf(TechId.MULTIPOINT, TechId.VOICE_FOCUS, TechId.NOISE_REDUCTION))
        if (hasBit(3, 7)) add(TechId.DELAY)
        if (model.generation == 2 && !model.earbuds) add(TechId.WEAR)
        if (model.generation >= 3) {
            addAll(listOf(TechId.PROMPTS, TechId.RINGTONE))
            if (hasBit(4, 6)) add(TechId.SWITCH_PLAYING)
            if (model.name in WEAR_MODELS) add(TechId.WEAR3)
            if (hasBit(4, 7)) add(TechId.LE_AUDIO)
            if (hasBit(5, 0)) add(TechId.SAFE_VOLUME)
            if (model.earbuds) add(TechId.CASE)
        }
        if (model.generation >= 4) addAll(listOf(TechId.SPATIAL, TechId.ADAPTIVE))
        if (model.generation == 5) add(TechId.BALANCE)
    }

    private fun hasBit(at: Int, bit: Int): Boolean = (modelBytes.getOrNull(at)?.toInt() ?: 0) and (1 shl bit) != 0
    private fun mayReadKeys(): Boolean = hasBit(3, 5)
    private fun readKeys(side: Int) = RacePacket.of(TechId.KEYS, side, 0)
    private fun eqRead() = RacePacket.mmiGet(0)

    private fun batteryReads(model: TechnicsProduct): List<RacePacket> = buildList {
        if (model.earbuds) add(RacePacket.of(JblRace.AGENT_CHANNEL))
        add(RacePacket.of(JblRace.BATTERY, 0))
        if (model.earbuds) {
            add(RacePacket.of(JblRace.BATTERY, 1))
            if (model.generation >= 3) add(RacePacket.of(TechId.CASE))
        }
    }

    override fun poll(): List<RacePacket> = product?.let { batteryReads(it) + RacePacket.of(TechId.OUTSIDE) }.orEmpty()

    override fun allowed(message: RacePacket): Boolean {
        if (message.type != JblRace.TYPE_COMMAND) return false
        if (message.id == TechId.MODEL) return message.payload.isEmpty()
        val model = product ?: return false
        if (message in preparedWrites) {
            preparedWrites.remove(message)
            return true
        }
        if (equalizer.allows(message) || message == eqRead() || message in batteryReads(model)) return true
        if (message.id == JblRace.FIRMWARE) return message.payload.contentEquals(techBytes(0))
        if (message.id == TechId.KEYS) return mayReadKeys() && (message == readKeys(0) || model.earbuds && message == readKeys(1))
        return message.payload.isEmpty() && message.id in reads(model)
    }

    override fun replyMs(message: RacePacket): Long = if (message.id == TechId.MODEL) 2000 else pacing.replyMs

    override fun answers(sent: RacePacket, got: Any): Boolean {
        val reply = got as? RacePacket ?: return false
        if (reply.id != sent.id) return false
        return when (sent.id) {
            TechId.KEYS -> reply.type == JblRace.TYPE_INDICATION && reply.data.u8(0) == sent.payload.u8(0) ||
                reply.type == JblRace.TYPE_RESPONSE && reply.status > 0
            26 -> reply.type == JblRace.TYPE_INDICATION && reply.data.u8(0) == sent.payload.u8(0) ||
                reply.type == JblRace.TYPE_RESPONSE && reply.status > 0
            JblRace.MMI_GET, JblRace.MMI_SET -> reply.type == JblRace.TYPE_RESPONSE && reply.module == 0
            JblRace.BATTERY, JblRace.FIRMWARE -> reply.data.u8(0) == sent.payload.u8(0) && reply.data.size >= 2 ||
                reply.type == JblRace.TYPE_RESPONSE && reply.status > 0
            else -> true
        }
    }

    override fun feed(bytes: ByteArray): Fed {
        val packets = parser.feed(bytes).filter { it.type == JblRace.TYPE_RESPONSE || it.type == JblRace.TYPE_INDICATION }
        var changed = false
        for (packet in packets) guarded {
            if (product != null && packet.id in setOf(JblRace.NV_READ, JblRace.PEQ_REALTIME)) {
                changed = equalizer.receive(packet) || changed
            } else if (packet.status == 0) {
                changed = receive(packet) || changed
            }
        }
        return Fed(changed, packets)
    }

    private fun receive(packet: RacePacket): Boolean {
        val data = packet.data
        val id = packet.id
        if (id == TechId.MODEL) {
            if (product != null || data.size < 2) return false
            val raw = data.le16(0)
            code = raw
            val model = TechnicsModels.byId(raw) ?: return false
            if (model != named) return false
            product = model
            modelBytes = data
            keys.overEarCallEdit = hasBit(4, 1)
            keys.inCallNoise = hasBit(3, 6)
            outbox += batteryReads(model)
            outbox += RacePacket.of(JblRace.FIRMWARE, 0)
            outbox += RacePacket.of(TechId.OUTSIDE)
            outbox += eqRead()
            outbox += reads(model).filterNot { it == TechId.OUTSIDE || it == TechId.CASE }.map { RacePacket.of(it) }
            if (mayReadKeys()) {
                outbox += readKeys(0)
                if (model.earbuds) outbox += readKeys(1)
            }
            return true
        }
        val model = product ?: return false
        when (id) {
            JblRace.AGENT_CHANNEL -> {
                agentSide = data.u8(0).takeIf { it in 0..1 } ?: return false
                publishBattery()
            }
            JblRace.BATTERY -> {
                val role = data.u8(0)
                val value = data.u8(1)
                if (role !in 0..1 || value < 0) return false
                batteries[role] = value
                publishBattery()
            }
            JblRace.FIRMWARE -> {
                val size = data.u8(1)
                if (data.u8(0) != 0 || size !in 1..64 || data.size < size + 2) return false
                val fw = data.copyOfRange(2, 2 + size).decodeToString().trimEnd('\u0000')
                if (!fw.matches(Regex("[A-Za-z0-9 ._-]{1,64}"))) return false
                put(Command.FIRMWARE_VERSION, Value.Text(fw))
            }
            JblRace.MMI_GET -> {
                if (packet.module != 0 || data.isEmpty()) return false
                equalizer.select(data.u8(0))?.let(outbox::add)
            }
            TechId.CASE -> {
                val value = data.u8(0)
                if (value < 0) return false
                put(Command.BATTERY_CASE, Value.Number(value.takeIf { it <= 100 }))
            }
            TechId.KEYS -> {
                if (!mayReadKeys() || packet.type != JblRace.TYPE_INDICATION || !keys.read(data)) return false
            }
            TechId.OUTSIDE -> {
                val mode = data.u8(0)
                val supported = if (model.anc) (0..2).toList() else listOf(0, 2)
                if (data.size != 3 || mode !in supported || data.u8(1) > 100 || data.u8(2) > 100) return false
                settings[id] = data
                state = state.copy(noiseModeValues = supported.map(NOISE::getValue))
                put(Command.ANC_MODE, Value.Number(NOISE.getValue(mode)))
            }
            else -> {
                if (data.isEmpty() || id !in reads(model)) return false
                settings[id] = data
            }
        }
        return true
    }

    private fun put(command: Command, value: Value) {
        state = state.copy(values = state.values + (command to value))
    }

    private fun publishBattery() {
        val model = product ?: return
        if (!model.earbuds) {
            batteries[0]?.let { put(Command.BATTERY_LEFT, Value.Number(it.takeIf { value -> value <= 100 })) }
            return
        }
        val agent = agentSide ?: return
        for ((role, value) in batteries) {
            val command = if ((agent xor role) == 0) Command.BATTERY_LEFT else Command.BATTERY_RIGHT
            put(command, Value.Number(value.takeIf { it <= 100 }))
        }
    }

    private fun send(edit: TechEdit): List<RacePacket> {
        if (edit.read != null) {
            readBacks += edit.read
            edit.cache?.let { settings[edit.read.id] = it }
        }
        return prepare(edit.write)
    }

    private fun prepare(write: RacePacket): List<RacePacket> {
        preparedWrites += write
        if (preparedWrites.size > 16) preparedWrites.remove(preparedWrites.first())
        return listOf(write)
    }

    override fun set(command: Command, value: Int): List<RacePacket>? {
        val read = settings[TechId.OUTSIDE] ?: return null
        if (command != Command.ANC_MODE || !state.supports(command)) return null
        val mode = NOISE.entries.firstOrNull { it.value == value }?.key ?: return null
        if (mode == 1 && product?.anc != true) return null
        val data = techBytes(mode, read.u8(1).coerceAtLeast(1), read.u8(2).coerceAtLeast(1))
        return send(TechEdit(RacePacket(11, data), RacePacket.of(TechId.OUTSIDE), data))
    }

    private fun rows(): TechnicsRows? = product?.let { TechnicsRows(it, settings) }
    override val groups: List<SettingGroup> get() {
        val groups = rows()?.groups.orEmpty() + listOfNotNull(
            keys.group(),
            CODECS[settings[TechId.CODEC]?.u8(0)]?.let(CodecInUse::group),
        )
        return groups.groupBy { it.key to it.tab }.map { (section, parts) ->
            SettingGroup(section.first, section.second, parts.flatMap { it.settings })
        }
    }

    override fun change(change: SettingChange): List<RacePacket>? {
        val edit = rows()?.edit(change) ?: keys.edit(change) ?: return null
        return send(edit)
    }

    override val eqBandsHz: List<Int> get() = if (equalizer.editable) equalizer.bands else emptyList()
    override val eqRangeDb: Int get() = equalizer.range
    override val eqPresetOnlyBandsHz: List<Int> get() = equalizer.bands
    override val eqPresetNames: List<String> get() = equalizer.names
    override val eqReport: BandEqReport? get() = equalizer.report

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val write = equalizer.pick(name) ?: return null
        return (prepare(write) + eqRead()).map(RacePacket::bytes)
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqCustomFramesDb(gains.map(Int::toDouble), 0)
    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? =
        equalizer.stage(gains, preampDb)?.let { listOf(it.bytes()) }

    private companion object {
        val WEAR_MODELS = setOf("EAH-AZ80", "EAH-AZ60M2", "EAH-AZ100", "EAH-A1000")
        val NOISE = listOf("off", "anc", "transparency").mapIndexed { index, name ->
            index to Command.ANC_MODE.labels.entries.first { it.value == name }.key
        }.toMap()
        val CODECS = mapOf(1 to "SBC", 2 to "AAC", 3 to "aptX", 4 to "aptX LL", 5 to "aptX HD", 6 to "LDAC", 32 to "USB Audio", 33 to "Analog Audio")
    }
}
