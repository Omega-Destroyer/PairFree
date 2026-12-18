package io.github.omegadestroyer.pairfree.protocol.beyerdynamic

import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlin.math.roundToInt

/** The app 3.1's settings channel, over direct SPP or the GAIA vendor feature. */
public class BeyerModernTalk(private val route: BeyerRoute) : BeyerTalk() {
    override var product: BeyerProduct? = null
        private set
    public var wireModel: Int? = null
        private set
    public var featureVersion: Int? = null
        private set

    private val parser = BeyerStream()
    private val settings = mutableMapOf<Int, ByteArray>()
    private var version = if (route == BeyerRoute.SPP) 4 else 3
    private var bank: Int? = null
    private var gains: List<Double>? = null
    private val musicGains = mutableMapOf<Int, Double>()

    private fun command(id: Int, data: ByteArray = byteArrayOf()) =
        BeyerPacket.command(version, BeyerPacket.VENDOR, BeyerPacket.CONTROL, id, data)
    private fun music(id: Int, data: ByteArray) =
        BeyerPacket.command(version, BeyerPacket.QUALCOMM, BeyerPacket.MUSIC, id, data)
    private fun musicRead(): ByteArray = music(5, octets(0, (product?.hz?.size ?: 1) - 1))

    private fun read(id: Int): ByteArray = if (id == BeyerCmd.PROMPT_TYPES) command(id, octets(0)) else command(id)
    private fun eqRead(): ByteArray = if (product?.eq == BeyerEqFormat.MUSIC) musicRead() else read(BeyerCmd.EQ_CONTROL)

    override fun start(): List<ByteArray> = buildList {
        if (route != BeyerRoute.SPP) add(BeyerPacket.command(version, BeyerPacket.QUALCOMM, BeyerPacket.FRAMEWORK, 1))
        add(read(BeyerCmd.TYPE))
    }

    override fun replyMs(message: ByteArray): Long =
        if (BeyerPacket.keyOf(message)?.and(0xFFFF) == ((BeyerPacket.CONTROL shl 9) or BeyerCmd.TYPE)) 2000 else super.replyMs(message)

    override fun poll(): List<ByteArray> = if (product == null) emptyList() else listOf(read(BeyerCmd.BATTERY))
    override fun answers(sent: ByteArray, got: Any): Boolean = got == BeyerPacket.keyOf(sent)

    override fun allowed(message: ByteArray): Boolean {
        val packet = BeyerStream().feed(message).singleOrNull() ?: return false
        if (packet.type != 0) return false
        return when {
            packet.vendor == BeyerPacket.VENDOR && packet.feature == BeyerPacket.CONTROL ->
                packet.command !in NEVER_SEND && packet.command !in BLOCKED_WRITES &&
                    (packet.command == BeyerCmd.TYPE || product != null && packet.command in SAFE_COMMANDS)
            packet.vendor == BeyerPacket.QUALCOMM && packet.feature == BeyerPacket.FRAMEWORK ->
                route != BeyerRoute.SPP && packet.command == 1
            packet.vendor == BeyerPacket.QUALCOMM && packet.feature == BeyerPacket.MUSIC ->
                product?.eq == BeyerEqFormat.MUSIC && packet.command in 5..6
            else -> false
        }
    }

    override fun feed(bytes: ByteArray): Fed {
        var changed = false
        val answers = mutableListOf<Int>()
        for (packet in parser.feed(bytes)) guarded {
            if (packet.type == 2 || packet.type == 3) answers += packet.key
            if (packet.type !in 1..2) return@guarded
            if (packet.vendor == BeyerPacket.QUALCOMM && packet.feature == BeyerPacket.FRAMEWORK && route != BeyerRoute.SPP) {
                version = packet.version
                return@guarded
            }
            changed = when {
                packet.vendor == BeyerPacket.VENDOR && packet.feature == BeyerPacket.CONTROL ->
                    receive(packet.command, packet.data, packet.version) || changed
                packet.vendor == BeyerPacket.QUALCOMM && packet.feature == BeyerPacket.MUSIC && packet.command == 5 ->
                    receiveMusic(packet.data) || changed
                else -> changed
            }
        }
        return Fed(changed, answers)
    }

    private fun receive(id: Int, data: ByteArray, frameVersion: Int): Boolean {
        if (id == BeyerCmd.TYPE) {
            if (product != null || data.isEmpty()) return false
            wireModel = data.u8(0)
            val identified = BeyerModels.byType(data.u8(0)) ?: return true
            val compatible = identified.route == route || route == BeyerRoute.SDK && identified.route == BeyerRoute.SDK_STANDARD
            if (!compatible) return true
            product = identified
            version = frameVersion
            state = state.copy(modelName = identified.name)
            outbox += command(BeyerCmd.NOTIFY, octets(0x11))
            outbox += INITIAL.map(::read)
            outbox += eqRead()
            outbox += FULL_READS.filter { (feature, _) -> feature in identified.features }.map { (_, key) -> read(key) }
            return true
        }
        val identified = product ?: return false
        if (data.isEmpty()) return false
        val first = data.u8(0)
        when (id) {
            BeyerCmd.BATTERY -> {
                val values = state.values.toMutableMap()
                val slots = listOf(Command.BATTERY_LEFT, Command.BATTERY_RIGHT, Command.BATTERY_CASE)
                for ((i, slot) in slots.withIndex()) {
                    val value = data.u8(i)
                    if (value in 0..100 && (i == 0 || identified.form == io.github.omegadestroyer.pairfree.protocol.Form.EARBUDS)) {
                        values[slot] = Value.Number(value)
                    } else values.remove(slot)
                }
                state = state.copy(values = values)
            }
            BeyerCmd.FIRMWARE -> {
                val fw = data.take(3).map { it.toInt() and 255 }
                if (fw.size == 3 && fw.any { it != 0 }) setValue(Command.FIRMWARE_VERSION, Value.Text(fw.joinToString(".")))
            }
            BeyerCmd.FEATURE -> {
                featureVersion = first
                if (identified.eq == BeyerEqFormat.MUSIC && first >= 2) {
                    outbox += listOf(read(BeyerCmd.DOLBY), read(BeyerCmd.REMAINING))
                }
            }
            BeyerCmd.ANC -> if ("anc" in identified.features) noise(first)
            BeyerCmd.EQ_MODE -> bank = first
            BeyerCmd.EQ_CONTROL -> if (identified.eq != BeyerEqFormat.MUSIC) {
                val count = identified.hz.size
                if (identified.eq == BeyerEqFormat.BYTE && data.size >= count) {
                    gains = data.take(count).map(Byte::toDouble)
                } else if (identified.eq == BeyerEqFormat.SHORT && data.size == count * 2) {
                    gains = List(count) { data.be16(it * 2).toShort() / 60.0 }
                }
            }
            else -> {
                val accepted = FULL_READS.any { (feature, key) -> key == id && feature in identified.features }
                if (!accepted) return false
                settings[id] = data
            }
        }
        return true
    }

    private fun receiveMusic(data: ByteArray): Boolean {
        val model = product?.takeIf { it.eq == BeyerEqFormat.MUSIC } ?: return false
        val first = data.u8(0)
        val last = data.u8(1)
        if (first !in model.hz.indices || last !in first until model.hz.size || data.size != 2 + (last - first + 1) * 7) return false
        for (i in first..last) musicGains[i] = data.be16(7 + (i - first) * 7).toShort() / 60.0
        if (musicGains.size == model.hz.size) gains = model.hz.indices.map { musicGains.getValue(it) }
        return true
    }

    private val presets: List<BeyerPreset> get() = product?.let {
        if (featureVersion == 3 && it.presetsV3.isNotEmpty()) it.presetsV3 else it.presets
    }.orEmpty()
    override val eqBandsHz: List<Int> get() = product?.hz?.takeIf { gains?.size == it.size }.orEmpty()
    override val eqRangeDb: Int get() = product?.range ?: 6
    override val eqGainStepDb: Double get() = product?.step ?: 1.0
    override val eqPresetNames: List<String> get() = if (bank != null) presets.map { it.name } else emptyList()
    override val eqPresetGains: Map<String, List<Double>> get() =
        presets.filter { it.gains.size == eqBandsHz.size && it.gains.isNotEmpty() }.associate { it.name to it.gains }
    override val eqPresetOnlyBandsHz: List<Int> get() = product?.hz ?: super.eqPresetOnlyBandsHz
    override val eqReport: BandEqReport? get() {
        val active = bank ?: return null
        val p = presets.firstOrNull { it.id == active }
        return if (active == 5) gains?.let { BandEqReport(null, null, it) }
        else p?.let { BandEqReport(it.name, null, it.gains.takeIf(List<Double>::isNotEmpty)) }
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        if (bank == null) return null
        val preset = presets.firstOrNull { it.name == name } ?: return null
        return listOf(command(BeyerCmd.EQ_MODE + 1, octets(preset.id)), read(BeyerCmd.EQ_MODE))
    }

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? {
        val model = product ?: return null
        if (bank == null || eqBandsHz.isEmpty() || gains.size != eqBandsHz.size || gains.any { !it.isFinite() }) return null
        val values = gains.map { it.coerceIn(-eqRangeDb.toDouble(), eqRangeDb.toDouble()) }
        val edits = when (model.eq) {
            BeyerEqFormat.BYTE -> listOf(command(BeyerCmd.EQ_CONTROL + 1, octets(*values.map { it.roundToInt() }.toIntArray())))
            BeyerEqFormat.SHORT -> listOf(command(BeyerCmd.EQ_CONTROL + 1, values.fold(byteArrayOf()) { result, v -> result + be16((v * 60).roundToInt()) }))
            BeyerEqFormat.MUSIC -> values.mapIndexed { index, v -> music(6, octets(index, index) + be16((v * 60).roundToInt())) }
        }
        return edits + command(BeyerCmd.EQ_MODE + 1, octets(5)) + read(BeyerCmd.EQ_MODE) + eqRead()
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || !state.supports(command)) return null
        return edit(BeyerCmd.ANC, octets(wireNoise(value) ?: return null))
    }

    private fun edit(id: Int, payload: ByteArray): List<ByteArray> {
        reads += read(id)
        return listOf(command(id + 1, payload))
    }

    private fun rows(): BeyerModernRows? = product?.let { BeyerModernRows(it, settings) }
    override val groups: List<SettingGroup> get() = rows()?.groups.orEmpty()
    override fun change(change: SettingChange): List<ByteArray>? {
        val (id, value) = rows()?.write(change) ?: return null
        // These commands replace the complete value. Keep consecutive UI edits cumulative.
        if (id in COMPLETE_WRITES) settings[id] = value
        return edit(id, value)
    }

    private companion object {
        val INITIAL = listOf(BeyerCmd.FEATURE, BeyerCmd.FIRMWARE, BeyerCmd.BATTERY, BeyerCmd.EQ_MODE)
        val FULL_READS = listOf(
            "led" to BeyerCmd.LED, "le" to BeyerCmd.LE, "ancLevel" to BeyerCmd.ANC_LEVEL, "transparency" to BeyerCmd.TRANSPARENCY,
            "wind" to BeyerCmd.WIND, "adaptiveLevel" to BeyerCmd.ADAPTIVE_LEVEL, "adaptive" to BeyerCmd.ADAPTIVE,
            "name" to BeyerCmd.NAME, "timer" to BeyerCmd.TIMER, "assistant" to BeyerCmd.ASSISTANT,
            "promptVolume" to BeyerCmd.PROMPT_VOLUME, "keys" to BeyerCmd.KEYS, "language" to BeyerCmd.LANGUAGE,
            "prompt" to BeyerCmd.PROMPT, "anc" to BeyerCmd.ANC, "latency" to BeyerCmd.LATENCY, "wear" to BeyerCmd.WEAR,
            "promptTypes" to BeyerCmd.PROMPT_TYPES, "brightness" to BeyerCmd.BRIGHTNESS, "sidetone" to BeyerCmd.SIDETONE,
            "sidetoneGain" to BeyerCmd.SIDETONE_GAIN, "dolby" to BeyerCmd.DOLBY, "remaining" to BeyerCmd.REMAINING, "codec" to BeyerCmd.CODEC,
            "dongle" to BeyerCmd.DONGLE,
        )
        val COMPLETE_WRITES = setOf(BeyerCmd.KEYS, BeyerCmd.LE, BeyerCmd.PROMPT_TYPES, BeyerCmd.DOLBY)
        val NEVER_SEND = setOf(BeyerCmd.MODERN_RESET_STATS, BeyerCmd.MODERN_FACTORY_RESET)
        val BLOCKED_WRITES = setOf(BeyerCmd.ANC_LEVEL + 1, BeyerCmd.TRANSPARENCY + 1, BeyerCmd.WIND + 1)
        val SAFE_COMMANDS = (INITIAL + listOf(BeyerCmd.EQ_CONTROL) + FULL_READS.map { it.second } + listOf(
            BeyerCmd.NOTIFY, BeyerCmd.LED + 1, BeyerCmd.LE + 1, BeyerCmd.ADAPTIVE + 1, BeyerCmd.NAME + 1, BeyerCmd.TIMER + 1,
            BeyerCmd.ASSISTANT + 1, BeyerCmd.PROMPT_VOLUME + 1, BeyerCmd.KEYS + 1, BeyerCmd.LANGUAGE + 1, BeyerCmd.PROMPT + 1,
            BeyerCmd.ANC + 1, BeyerCmd.LATENCY + 1, BeyerCmd.WEAR + 1, BeyerCmd.PROMPT_TYPES + 1, BeyerCmd.BRIGHTNESS + 1,
            BeyerCmd.SIDETONE + 1, BeyerCmd.SIDETONE_GAIN + 1, BeyerCmd.DOLBY + 1, BeyerCmd.CODEC + 1,
            BeyerCmd.EQ_MODE + 1, BeyerCmd.EQ_CONTROL + 1,
        )).toSet() - NEVER_SEND - BLOCKED_WRITES
    }
}
