package io.github.omegadestroyer.pairfree.protocol.fairbuds

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia2Packet
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia2Parser
import kotlin.math.abs
import kotlin.math.roundToInt

/** The two Fairbuds XL firmware families share the same GAIA v2 wire format. */
public class FairbudsXlTalk : SessionTalk<ByteArray>(), BandEq {
    private val parser = Gaia2Parser()
    private val parameters = mutableMapOf<Int, Int>()
    private var build: Int? = null
    private var preset: Int? = null

    override var state: EarbudState = EarbudState()
        private set
    /* The firmware handles these two standard GAIA settings, which Fairphone's app does not offer; each shows once the headphones answer its read. */
    private var led: Boolean? = null
    private var prompts: Boolean? = null

    override val groups: List<SettingGroup>
        get() {
            val rows = listOfNotNull(led?.let { Setting.Toggle(LED, it) }, prompts?.let { Setting.Toggle(PROMPTS, it) })
            return if (rows.isEmpty()) emptyList() else listOf(SettingGroup("fairbuds", SettingTab.DEVICE, rows))
        }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (change !is SettingChange.Toggle) return null
        val value = if (change.on) 1 else 0
        return when {
            change.key == LED && led != null -> listOf(packet(SET_LED, value), packet(GET_LED))
            change.key == PROMPTS && prompts != null -> listOf(packet(SET_PROMPTS, value), packet(GET_PROMPTS))
            else -> null
        }
    }

    override val eqBaseBands: List<EqBand> get() = eqBandsHz.map { EqBand(it, DEFAULT_Q, 0.0) }
    override val eqTuning: EqTuning get() = EqTuning()

    /** The headphones keep the bands last given, so every curve names each band's shape. */
    override val eqWritesBands: Boolean get() = true
    override val pacing: Pacing = Pacing(gapMs = 250)
    override val eqBandsHz: List<Int> = listOf(60, 250, 1000, 4000, 12000)
    override val eqRangeDb: Int = 12
    private val presets: Map<String, Int> get() = when (build) {
        null -> emptyMap()
        in 0..XL1_MAX_BUILD -> XL1_PRESETS
        else -> XL2_PRESETS
    }
    override val eqPresetNames: List<String> get() = presets.keys.toList()
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqConfirmed: Boolean get() = false
    override val eqReport: BandEqReport?
        get() {
            val active = preset ?: return null
            if (active != CUSTOM) return presets.entries.firstOrNull { it.value == active }?.let { BandEqReport(it.key, null) }
            val gains = eqBandsHz.indices.map { index ->
                val raw = parameters[parameter(index + 1, GAIN)] ?: return null
                (raw.toShort() / 60.0).roundToInt()
            }
            return BandEqReport(null, gains, tune = tuneHeld())
        }

    /** The frequencies and Qs the headphones hold; a band within rounding of the app's own is given as the app's. */
    private fun tuneHeld(): List<EqBandTune>? = eqBandsHz.mapIndexed { index, hz ->
        val frequency = parameters[parameter(index + 1, FREQUENCY)] ?: return null
        val quality = parameters[parameter(index + 1, QUALITY)] ?: return null
        val heldHz = if (abs(frequency - hz * 3) <= hz * 3 * 0.02) hz else (frequency / 3.0).roundToInt()
        val heldQ = if (abs(quality - DEFAULT_Q_RAW) <= 4096 * 0.05) DEFAULT_Q else (quality * 10 / 4096.0).roundToInt() / 10.0
        EqBandTune(heldHz, heldQ)
    }
    override val eq: Any? get() = build to eqReport

    override fun start(): List<ByteArray> =
        listOf(packet(VERSION), packet(BATTERY), packet(GET_PRESET), packet(GET_LED), packet(GET_PROMPTS)) + readParameters()
    override fun poll(): List<ByteArray> = if (build == null) listOf(packet(BATTERY), packet(VERSION)) else listOf(packet(BATTERY))
    override fun bytes(message: ByteArray): ByteArray = message

    override fun allowed(message: ByteArray): Boolean {
        val packet = Gaia2Parser().feed(message).singleOrNull() ?: return false
        if (packet.vendor != VENDOR || packet.isResponse || !packet.bytes().contentEquals(message)) return false
        val data = packet.payload
        return when (packet.command) {
            VERSION, BATTERY, GET_PRESET, GET_LED, GET_PROMPTS -> data.isEmpty()
            SET_LED -> led != null && data.size == 1 && data[0].u8() in 0..1
            SET_PROMPTS -> prompts != null && data.size == 1 && data[0].u8() in 0..1
            SET_PRESET -> data.size == 1 && data[0].u8() in setOf(0, 1, 2, 3, 4)
            ENABLE_EQ -> data.contentEquals(byteArrayOf(1))
            GET_PARAMETER -> data.size == 2 && data[0].u8() == 1 && validParameter(data[1].u8())
            SET_PARAMETER -> data.size == 5 && data[0].u8() == 1 && validParameter(data[1].u8()) && data[4].u8() == 1
            else -> false
        }
    }

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val eqBefore = eq
        val rowsBefore = groups
        for (packet in parser.feed(bytes)) {
            val data = packet.payload
            if (packet.vendor != VENDOR || !packet.isResponse || data.firstOrNull()?.u8() != 0) continue
            when (packet.command and 0x7FFF) {
                VERSION -> if (data.size == 17) {
                    build = data.last().u8()
                    setValue(Command.FIRMWARE_VERSION, Value.Text(build.toString()))
                }
                BATTERY -> if (data.size >= 3) {
                    setValue(Command.BATTERY_LEFT, Value.Number(batteryPercent(data.u16(1))))
                }
                GET_PRESET -> if (data.size >= 2) preset = data[1].u8()
                GET_LED -> if (data.size == 2 && data[1].u8() in 0..1) led = data[1].u8() == 1
                GET_PROMPTS -> if (data.size == 2 && data[1].u8() in 0..1) prompts = data[1].u8() == 1
                GET_PARAMETER -> if (data.size >= 5 && data[1].u8() == 1 && validParameter(data[2].u8())) {
                    parameters[data[2].u8()] = data.u16(3)
                }
            }
        }
        return Fed(before != state || eqBefore != eq || rowsBefore != groups)
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? =
        presets[name]?.let { listOf(packet(ENABLE_EQ, 1), packet(SET_PRESET, it), packet(GET_PRESET)) }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = curve(gains, null)

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? =
        if (preampDb != 0 || tune.size != eqBandsHz.size || tune.any { it.hz !in 20..20_000 || it.q !in 0.1..10.0 }) null
        else curve(gains.map(Double::roundToInt), tune)

    /** Only what differs from what the headphones hold is written, as the app does; [tune] null means the app's own shape. */
    private fun curve(gains: List<Int>, tune: List<EqBandTune>?): List<ByteArray>? {
        if (build == null || gains.size != eqBandsHz.size) return null
        return buildList {
            add(packet(ENABLE_EQ, 1))
            add(packet(SET_PRESET, CUSTOM))
            for ((index, hz) in eqBandsHz.withIndex()) {
                val band = index + 1
                val filter = when (index) {
                    0 -> 10
                    eqBandsHz.lastIndex -> 11
                    else -> 13
                }
                val own = tune?.get(index)?.takeUnless { it.hz == hz && it.q == DEFAULT_Q }
                val frequency = (own?.hz ?: hz) * 3
                val quality = own?.let { (it.q * 4096).roundToInt() } ?: DEFAULT_Q_RAW
                for ((kind, value) in listOf(FILTER to filter, FREQUENCY to frequency, QUALITY to quality, GAIN to gains[index].coerceIn(-12, 12) * 60)) {
                    val id = parameter(band, kind)
                    val tolerance = when {
                        own != null -> 0.0
                        kind == FREQUENCY -> value * 0.02
                        kind == QUALITY -> 4096 * 0.05
                        else -> 0.0
                    }
                    val actual = parameters[id]
                    if (actual == null || abs(actual - (value and 0xFFFF)) > tolerance) add(writeParameter(id, value))
                }
            }
            add(writeParameter(MASTER_GAIN, 0))
            add(packet(GET_PRESET))
            addAll(readParameters())
        }
    }

    private fun readParameters(): List<ByteArray> =
        (1..eqBandsHz.size).flatMap { band ->
            listOf(FREQUENCY, GAIN, FILTER, QUALITY).map {
                packet(GET_PARAMETER, 1, parameter(band, it))
            }
        }

    private fun writeParameter(id: Int, value: Int): ByteArray =
        packet(SET_PARAMETER, 1, id, value shr 8, value, 1)

    private fun setValue(command: Command, value: Value) {
        state = state.copy(values = state.values + (command to value))
    }

    private fun validParameter(id: Int): Boolean =
        id == MASTER_GAIN || ((id shr 4) in 1..eqBandsHz.size && (id and 15) in FILTER..QUALITY)

    public companion object {
        public const val SPP: String = "00001107-d102-11e1-9b23-00025b00a5a5"
        public const val XL1_MAX_BUILD: Int = 200
        private const val VENDOR = 0x000A
        private const val VERSION = 0x0304
        private const val BATTERY = 0x0302
        private const val GET_PRESET = 0x0294
        private const val SET_PRESET = 0x0214
        private const val GET_PARAMETER = 0x029A
        private const val SET_PARAMETER = 0x021A
        private const val ENABLE_EQ = 0x0220
        private const val SET_LED = 0x0207
        private const val GET_LED = 0x0287
        private const val SET_PROMPTS = 0x020A
        private const val GET_PROMPTS = 0x028A
        private const val LED = "fairbuds_led"
        private const val PROMPTS = "voice_guidance"
        private const val DEFAULT_Q = 0.7
        private const val DEFAULT_Q_RAW = 2867
        private const val CUSTOM = 1
        private const val MASTER_GAIN = 1
        private const val FILTER = 0
        private const val FREQUENCY = 1
        private const val GAIN = 2
        private const val QUALITY = 3
        private val XL1_PRESETS = linkedMapOf("Amsterdam" to 0, "Tokyo" to 2, "Boston" to 3, "Copenhagen" to 4)
        private val XL2_PRESETS = linkedMapOf("Default" to 0, "Bass Boost" to 2, "Podcast" to 3, "Detail Clarity" to 4)
        public val allPresetNames: List<String> get() = XL1_PRESETS.keys.toList() + XL2_PRESETS.keys

        private fun packet(id: Int, vararg values: Int): ByteArray =
            Gaia2Packet(VENDOR, id, ByteArray(values.size) { values[it].toByte() }).bytes()

        private fun parameter(band: Int, kind: Int): Int = (band shl 4) or kind
        private fun ByteArray.u16(offset: Int): Int = (this[offset].u8() shl 8) or this[offset + 1].u8()
        private fun batteryPercent(mv: Int): Int {
            val thresholds = listOf(3300, 3470, 3550, 3600, 3640, 3700, 3800, 3910, 4030, 4160)
            return (thresholds.count { mv >= it } * 10).coerceAtLeast(5)
        }
    }
}
