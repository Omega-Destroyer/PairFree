package io.github.omegadestroyer.pairfree.protocol.beyerdynamic

import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.CodecInUse
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiField
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiProto
import io.github.omegadestroyer.pairfree.protocol.skullcandy.field
import io.github.omegadestroyer.pairfree.protocol.skullcandy.fields
import kotlin.math.floor
import kotlin.math.roundToInt

internal fun List<BragiField>.number(id: Int): Int? = field(id)?.int()
internal fun List<BragiField>.message(id: Int): List<BragiField>? = field(id)?.message()
internal fun protoInt(field: Int, value: Int): ByteArray = BragiProto.unsigned(field, value.toULong())
internal fun protoMessage(field: Int, value: ByteArray): ByteArray = BragiProto.bytes(field, value)
internal fun List<BragiField>.numbers(id: Int): List<Int> = buildList {
    for (value in fields(id)) {
        val unpacked = value.int()
        if (unpacked != null) {
            add(unpacked)
            continue
        }
        if (value.wireType != 2) continue
        var at = 0
        while (at < value.data.size) {
            val (decoded, end) = BragiProto.readVarint(value.data, at) ?: break
            add(decoded.toInt())
            at = end
        }
    }
}

/** MIY's protobuf control protocol, with the GAIA version selected by the CSR API reply. */
public class BeyerBhpTalk(private val named: BeyerProduct?) : BeyerTalk() {
    override var product: BeyerProduct? = null
        private set
    public var gaiaVersion: Int? = null
        private set
    private val stream = BeyerStream()
    private var supported = 0
    private var maxPayload = 255
    private val settings = mutableMapOf<Int, BragiField>()
    private var meta = emptyList<BragiField>()
    private var codec: Int? = null
    private var custom: List<Double>? = null
    private val buttons = BeyerBhpKeys()
    private val chunkReads = mutableMapOf<Int, MutableSet<Int>>()

    private fun frame(id: Int, data: ByteArray, version: Int = gaiaVersion ?: 3): ByteArray =
        if (version == 1) BeyerPacket.command(1, BeyerPacket.VENDOR, 0, id, data)
        else BeyerPacket.command(version, BeyerPacket.QUALCOMM, BeyerPacket.BHP, id, data)

    private fun read(id: Int, chunk: Int = 0, channel: Int? = null): ByteArray =
        frame(id, protoInt(3, chunk) + (channel?.let { protoMessage(1, protoInt(3, it)) } ?: byteArrayOf()))

    override fun start(): List<ByteArray> = listOf(BeyerPacket.command(1, BeyerPacket.CSR, 0, 0x0300))

    private fun supports(id: Int): Boolean = supported and (1 shl id) != 0
    override fun answers(sent: ByteArray, got: Any): Boolean = got == BeyerPacket.keyOf(sent)

    override fun poll(): List<ByteArray> {
        val model = product ?: return emptyList()
        if (!supports(BeyerCmd.BHP_STATUS)) return emptyList()
        return if (model.form == Form.EARBUDS) listOf(read(BeyerCmd.BHP_STATUS), read(BeyerCmd.BHP_STATUS, channel = 0), read(BeyerCmd.BHP_STATUS, channel = 1))
        else listOf(read(BeyerCmd.BHP_STATUS))
    }

    private fun isBhp(p: BeyerPacket): Boolean = if (p.version == 1) p.vendor == BeyerPacket.VENDOR
        else p.vendor == BeyerPacket.QUALCOMM && p.feature == BeyerPacket.BHP

    override fun allowed(message: ByteArray): Boolean {
        val p = BeyerStream().feed(message).singleOrNull() ?: return false
        if (p.type != 0) return false
        if (p.version == 1 && p.vendor == BeyerPacket.CSR && p.command == 0x0300) return true
        if (p.version != 1 && p.vendor == BeyerPacket.QUALCOMM && p.feature == 0 && p.command == 1) return gaiaVersion == p.version
        if (!isBhp(p) || gaiaVersion?.let { it != p.version } == true) return false
        if (p.command in NEVER_SEND) return false
        if (p.command == BeyerCmd.BHP_VERSION) return product == null
        return product != null && p.command in SAFE && supports(p.command) && p.payload.size <= maxPayload
    }

    override fun feed(bytes: ByteArray): Fed {
        val answers = mutableListOf<Int>()
        var changed = false
        for (packet in stream.feed(bytes)) guarded {
            if (packet.type in 2..3) answers += packet.key
            if (packet.type !in 1..2) return@guarded
            if (packet.version == 1 && packet.vendor == BeyerPacket.CSR && packet.command == 0x0300) {
                val negotiated = packet.data.u8(0)
                if (gaiaVersion == null && negotiated in setOf(1, 3, 4)) {
                    gaiaVersion = negotiated
                    if (negotiated >= 3) outbox += BeyerPacket.command(negotiated, BeyerPacket.QUALCOMM, 0, 1)
                    outbox += read(BeyerCmd.BHP_VERSION)
                }
            } else if (isBhp(packet) && gaiaVersion?.let { it != packet.version } != true) {
                val body = BragiProto.parse(packet.data) ?: return@guarded
                if (body.number(4)?.let { it != 0 } == true) return@guarded
                changed = receive(packet, body) || changed
            }
        }
        return Fed(changed, answers)
    }

    private fun receive(packet: BeyerPacket, body: List<BragiField>): Boolean {
        val id = packet.command
        if (id == BeyerCmd.BHP_VERSION) {
            if (product != null) return false
            val info = body.message(5) ?: return false
            val proto = info.message(1) ?: return false
            val mask = proto.number(1) ?: return false
            val variant = info.message(3)?.number(1)
            product = if (variant == null) named else BeyerModels.byVariant(variant)
            val model = product ?: return false
            gaiaVersion = packet.version
            supported = mask
            maxPayload = proto.number(2)?.takeIf { it > 0 }?.coerceAtMost(255) ?: 255
            state = state.copy(modelName = model.name)
            info.message(2)?.let { fw ->
                val parts = (1..3).map(fw::number)
                if (parts.all { it != null }) setValue(Command.FIRMWARE_VERSION, Value.Text(parts.joinToString(".")))
            }
            outbox += poll()
            outbox += SAFE_READS.filter { supports(it) && it != BeyerCmd.BHP_STATUS }.map { read(it) }
            return true
        }
        if (product == null || !supports(id)) return false
        when (id) {
            BeyerCmd.BHP_READ -> {
                val incoming = body.message(6) ?: return false
                for (f in incoming) settings[f.number] = f
                publishNoise()
            }
            BeyerCmd.BHP_META -> {
                meta = body.message(7) ?: return false
                publishNoise()
            }
            BeyerCmd.BHP_STATUS -> {
                val status = body.message(15) ?: return false
                val side = body.message(1)?.number(3)
                val battery = status.number(2)
                if (battery != null && (side != null || product?.form != Form.EARBUDS)) {
                    battery(if (side == 0) Command.BATTERY_RIGHT else Command.BATTERY_LEFT, battery)
                }
                codec = status.number(30) ?: codec
            }
            BeyerCmd.BHP_EQ -> {
                val gains = body.message(18)?.numbers(1) ?: return false
                if (gains.isNotEmpty()) custom = gains.map { it / 60.0 }
            }
            BeyerCmd.BHP_KEYS_META -> buttons.readMeta(body.message(17) ?: return false)
            BeyerCmd.BHP_KEYS -> buttons.read(body.message(16) ?: return false, body.message(2)?.number(1) == null)
            BeyerCmd.BHP_EARPATRON -> body.message(14)?.number(1)?.let { earPatron = it }
            else -> return false
        }
        if (id in CHUNKED) {
            val next = body.message(2)?.number(1)
            val seen = chunkReads.getOrPut(id) { mutableSetOf() }
            if (next == null) seen.clear()
            else if (next > 0 && seen.size < 32 && seen.add(next)) outbox += read(id, next)
        }
        return true
    }

    private fun modes(field: Int, candidates: IntRange): List<Int> {
        val mask = meta.message(field)?.number(1)
        return candidates.filter { mask == null || mask and (1 shl it) != 0 }
    }

    private fun publishNoise() {
        if (supports(BeyerCmd.BHP_WRITE)) settings[13]?.int()?.let { noise(it, modes(13, 0..2)) }
    }

    private fun settingWrite(inner: ByteArray): ByteArray =
        frame(BeyerCmd.BHP_WRITE, protoMessage(6, inner))

    private fun settingChange(field: Int, inner: ByteArray): List<ByteArray>? {
        if (!supports(BeyerCmd.BHP_WRITE) || field !in settings) return null
        reads += read(BeyerCmd.BHP_READ)
        return listOf(settingWrite(inner))
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || !state.supports(command) || !supports(BeyerCmd.BHP_WRITE)) return null
        val mode = wireNoise(value)?.takeIf { it in modes(13, 0..2) } ?: return null
        return settingChange(13, protoInt(13, mode))
    }

    private val eqMeta: List<BragiField>? get() = meta.message(26)
    private val limits: List<BragiField>? get() = eqMeta?.message(1)
    override val eqBandsHz: List<Int> get() {
        if (!supports(BeyerCmd.BHP_WRITE_EQ) || !supports(BeyerCmd.BHP_WRITE)) return emptyList()
        val hz = eqMeta?.numbers(3).orEmpty()
        return hz.takeIf { it.size in 1..16 && it.size == custom?.size && it.all { n -> n in 10..40000 } }.orEmpty()
    }
    override val eqGainStepDb: Double get() = (eqMeta?.number(2)?.takeIf { it > 0 } ?: 60) / 60.0
    override val eqRangeDb: Int get() {
        val min = limits?.number(1)?.takeIf { it < 0 } ?: -360
        val max = limits?.number(2)?.takeIf { it > 0 } ?: 360
        return floor(minOf(-min.toDouble(), max.toDouble()) / 60.0).toInt().coerceIn(1, 24)
    }

    override val eqPresetNames: List<String> get() = if (10 in settings && supports(BeyerCmd.BHP_WRITE)) modes(10, PRESETS.indices).map(PRESETS::get) else emptyList()
    override val eqReport: BandEqReport? get() =
        if (settings[25]?.bool() == true) custom?.let { BandEqReport(null, null, it) }
        else settings[10]?.int()?.let { PRESETS.getOrNull(it) }?.let { BandEqReport(it, null) }

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        if (name !in eqPresetNames) return null
        val disableCustom = if (25 in settings) protoInt(25, 0) else byteArrayOf()
        return listOf(frame(BeyerCmd.BHP_WRITE, protoMessage(6, protoInt(10, PRESETS.indexOf(name)) + disableCustom)), read(BeyerCmd.BHP_READ))
    }

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? {
        if (25 !in settings || eqBandsHz.isEmpty() || gains.size != eqBandsHz.size || gains.any { !it.isFinite() }) return null
        val step = eqMeta?.number(2)?.takeIf { it in 1..1440 } ?: 60
        val min = limits?.number(1)?.coerceAtLeast(-1440) ?: -360
        val max = limits?.number(2)?.coerceAtMost(1440) ?: 360
        if (min > 0 || max < 0) return null
        val packed = gains.fold(byteArrayOf()) { acc, gain ->
            val raw = ((gain.coerceIn(min / 60.0, max / 60.0) * 60 / step).roundToInt() * step).coerceIn(min, max)
            acc + protoInt(1, raw).drop(1).toByteArray()
        }
        val message = protoMessage(18, protoMessage(1, packed))
        if (message.size > maxPayload) return null
        return listOf(frame(BeyerCmd.BHP_WRITE_EQ, message), settingWrite(protoInt(25, 1)), read(BeyerCmd.BHP_EQ), read(BeyerCmd.BHP_READ))
    }

    private var earPatron: Int? = null

    private fun rows(): BeyerBhpRows = BeyerBhpRows(settings, meta, earPatron, supports(BeyerCmd.BHP_WRITE))
    override val groups: List<SettingGroup> get() = buildList {
        addAll(rows().groups)
        if (supports(BeyerCmd.BHP_WRITE_KEYS)) buttons.group?.let(::add)
        codec?.let { CODECS.getOrNull(it) }?.let { add(CodecInUse.group(it)) }
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        rows().write(change)?.let { (field, inner) -> return settingChange(field, inner) }
        if (!supports(BeyerCmd.BHP_WRITE_KEYS)) return null
        val edits = buttons.write(change, maxPayload) ?: return null
        reads += read(BeyerCmd.BHP_KEYS)
        return edits.map { frame(BeyerCmd.BHP_WRITE_KEYS, it) }
    }

    private companion object {
        val SAFE_READS = listOf(BeyerCmd.BHP_META, BeyerCmd.BHP_READ, BeyerCmd.BHP_STATUS, BeyerCmd.BHP_EARPATRON, BeyerCmd.BHP_KEYS_META, BeyerCmd.BHP_KEYS, BeyerCmd.BHP_EQ)
        val SAFE = SAFE_READS + listOf(BeyerCmd.BHP_WRITE, BeyerCmd.BHP_WRITE_EQ, BeyerCmd.BHP_WRITE_KEYS)
        val CHUNKED = setOf(BeyerCmd.BHP_META, BeyerCmd.BHP_KEYS_META, BeyerCmd.BHP_KEYS, BeyerCmd.BHP_EQ)
        val NEVER_SEND = setOf(BeyerCmd.BHP_FACTORY_RESET, BeyerCmd.BHP_POWEROFF, BeyerCmd.BHP_MIMI, BeyerCmd.BHP_MIMI_START,
            BeyerCmd.BHP_MIMI_STOP, BeyerCmd.BHP_MIMI_UPLOAD, BeyerCmd.BHP_MIMI_COMMIT, BeyerCmd.BHP_MIMI_INVALIDATE,
            BeyerCmd.BHP_EARPATRON_RESET, BeyerCmd.BHP_RESET_INPUT_PATTERN)
        val PRESETS = listOf("Original", "Bass boost", "Warm", "Smooth treble", "V-shape", "Speech", "Brilliance")
        val CODECS = listOf(null, "SBC", "AAC", "aptX", "aptX HD", "aptX Adaptive", "aptX LL", "LHDC")
    }
}
