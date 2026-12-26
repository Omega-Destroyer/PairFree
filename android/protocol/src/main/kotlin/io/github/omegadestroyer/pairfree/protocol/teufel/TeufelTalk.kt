package io.github.omegadestroyer.pairfree.protocol.teufel

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlin.math.roundToInt

/** One of the three Teufel conversations (GAIA v3, GAIA v1, RACE), with the rows, shared state and BandEq they share. */
public abstract class TeufelTalk(public val model: TeufelModel) : SessionTalk<ByteArray>(), BandEq {
    protected var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current

    /** What changed since the last feed; [put] marks it. */
    protected var dirty: Boolean = false

    protected val outbox: MutableList<ByteArray> = ArrayList()

    // Values read from the earbuds, each null until their read has answered.
    protected var noiseMode: Int? = null
    protected var adaptiveAnc: Boolean? = null
    protected var ancLevel: Int? = null
    protected var ancButtonTransparency: Boolean? = null
    protected var ancButtonLow: Boolean? = null
    protected var ancButtonMid: Boolean? = null
    protected var ancButtonHigh: Boolean? = null
    protected var autoOffSeconds: Int? = null
    protected var systemSounds: Boolean? = null
    protected var voiceAssistant: Boolean? = null
    protected var autoPlay: Boolean? = null
    protected var dynamicBass: Boolean? = null
    protected var dynamore: Boolean? = null
    protected var mimiEnabled: Boolean? = null
    protected var mimiIntensity: Int? = null
    protected var colorId: Int? = null
    protected var charging: Boolean? = null
    protected var padX: Int = 50
    protected var padY: Int = 50
    protected var firmwareText: String? = null
    protected var mcuVersion: String? = null
    protected var peerId: Int? = null
    protected var localSide: Int? = null

    /** Touch controls on/off and action per side; action maps are keyed by `(side shl 8) or gesture`. */
    protected val touchOn: MutableMap<Int, Boolean> = HashMap()
    protected val mediaAction: MutableMap<Int, Int> = HashMap()
    protected val callAction: MutableMap<Int, Int> = HashMap()

    /** What the earbuds hold in P2's three-band EQ (in tenths of a dB, Integer.MIN_VALUE when unread). */
    protected val p2ReadTenths: IntArray = intArrayOf(Int.MIN_VALUE, Int.MIN_VALUE, Int.MIN_VALUE)

    protected var eqReportValue: BandEqReport? = null
    override val eqReport: BandEqReport? get() = eqReportValue
    override val eq: Any? get() = eqReportValue

    protected fun has(feature: TeufelFeature): Boolean = feature in model.features

    protected fun markChanged() { dirty = true }

    protected fun put(command: Command, value: Value) {
        if (current.values[command] != value) {
            current = current.copy(values = current.values + (command to value))
            dirty = true
        }
    }

    protected fun putBattery(command: Command, percent: Int?) {
        put(command, Value.Number(percent?.coerceIn(0, 100)))
    }

    protected fun boolByte(flag: Boolean): Byte = if (flag) 1 else 0

    // ---- BandEq: the EQ pad presets on G3/G1/RACE pad models, and P2's three bands ----

    private val p2: Boolean get() = has(TeufelFeature.EQ_P2)

    override val eqBandsHz: List<Int> get() = if (p2) listOf(100, 1000, 10000) else emptyList()
    override val eqRangeDb: Int get() = if (p2) 6 else 12
    override val eqGainStepDb: Double get() = if (p2) 0.1 else 1.0
    override val eqBandLabels: List<String> get() = if (p2) listOf("bass", "mid", "treble") else emptyList()
    override val eqPresetNames: List<String>
        get() = if (p2) model.p2Presets.map { it.name } else TeufelTables.PAD_POINTS.map { it.name }
    override val eqPresetGains: Map<String, List<Double>>
        get() = if (p2) model.p2Presets.associate { it.name to it.gains } else emptyMap()
    override val eqHasStock: Boolean get() = false
    override val eqReportsCustom: Boolean get() = p2
    override val eqReportsState: Boolean get() = p2

    protected open fun padWriteFrames(curve: TeufelPadCurve): List<ByteArray>? = null

    /** The frames that put a pad point on the earbuds; null when its model has no pad or coefficient generation fails. */
    protected fun writePadPoint(pointName: String, x: Float, y: Float): List<ByteArray>? {
        val spec = model.pad ?: return null
        val curve = TeufelPad.curve(spec, x, y)
        val frames = padWriteFrames(curve) ?: return null
        padX = (x * 100f).roundToInt().coerceIn(0, 100)
        padY = (y * 100f).roundToInt().coerceIn(0, 100)
        eqReportValue = BandEqReport(pointName, null)
        return frames
    }

    protected fun writePadLevels(x: Int, y: Int): List<ByteArray>? {
        if (!has(TeufelFeature.EQ_PAD)) return null
        if (x !in 0..100 || y !in 0..100) return null
        val spec = model.pad ?: return null
        val curve = TeufelPad.curve(spec, x / 100f, y / 100f)
        val frames = padWriteFrames(curve) ?: return null
        padX = x
        padY = y
        eqReportValue = BandEqReport(null, null)
        return frames
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        if (p2) {
            val preset = model.p2Presets.firstOrNull { it.name == name } ?: return null
            return p2Frames(preset.gains)
        }
        val point = TeufelPad.point(name) ?: return null
        return writePadPoint(point.name, point.x, point.y)
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        if (!p2) return null
        if (gains.size != 3) return null
        return p2Frames(gains.map { it.toDouble().coerceIn(-6.0, 6.0) })
    }

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? {
        if (!p2) return null
        if (gains.size != 3) return null
        return p2Frames(gains)
    }

    private fun p2Frames(gains: List<Double>): List<ByteArray> {
        val clamped = gains.map { it.coerceIn(-6.0, 6.0) }
        val out = ArrayList<ByteArray>()
        for (i in 0..2) out += TeufelPad.p2WriteFrame(i, clamped[i])
        for (i in 0..2) out += TeufelPad.p2ReadFrame(i)
        eqReportValue = BandEqReport(
            preset = model.p2Presets.firstOrNull { it.gains == clamped }?.name,
            gains = clamped.map { it.roundToInt() },
            gainsDb = clamped,
        )
        return out
    }

    protected fun updateP2Gains() {
        if (p2ReadTenths.any { it == Int.MIN_VALUE }) return
        val db = p2ReadTenths.map { it / 10.0 }
        eqReportValue = BandEqReport(
            preset = model.p2Presets.firstOrNull { p -> p.gains.indices.all { kotlin.math.abs(p.gains[it] - db[it]) < 0.001 } }?.name,
            gains = db.map { it.roundToInt() },
            gainsDb = db,
        )
        markChanged()
    }

    // ---- shared rows ----

    override val groups: List<SettingGroup>
        get() {
            val out = ArrayList<SettingGroup>()
            val noise = ArrayList<Setting>()
            if (has(TeufelFeature.NOISE_NC3) && noiseMode != null) {
                noise += Setting.Choice("teufel_noise_mode", noiseKey(noiseMode), listOf("off", "anc", "transparency", "conversation"))
            }
            adaptiveAnc?.let { noise += Setting.Toggle("teufel_adaptive_anc", it) }
            if (ancLevel != null) noise += Setting.Choice("teufel_anc_level", ancLevelKey(ancLevel), listOf("low", "mid", "high"))
            if (ancButtonTransparency != null) {
                val anyAnc = ancButtonLow == true || ancButtonMid == true || ancButtonHigh == true
                noise += Setting.Toggle("teufel_anc_button_transparency", ancButtonTransparency == true, enabled = ancButtonTransparency == true || anyAnc)
                noise += Setting.Toggle("teufel_anc_button_low", ancButtonLow == true, enabled = ancButtonLow == true || ancButtonMid == true || ancButtonHigh == true)
                noise += Setting.Toggle("teufel_anc_button_mid", ancButtonMid == true, enabled = ancButtonLow == true || ancButtonMid == true || ancButtonHigh == true)
                noise += Setting.Toggle("teufel_anc_button_high", ancButtonHigh == true, enabled = ancButtonLow == true || ancButtonMid == true || ancButtonHigh == true)
            }
            if (noise.isNotEmpty()) out += SettingGroup("teufel_noise", SettingTab.HOME, noise)

            val sound = ArrayList<Setting>()
            dynamicBass?.let { sound += Setting.Toggle("teufel_dynamic_bass", it) }
            dynamore?.let { sound += Setting.Toggle("teufel_dynamore", it) }
            if (has(TeufelFeature.EQ_PAD)) {
                sound += Setting.Level("teufel_pad_x", padX, 0, 100)
                sound += Setting.Level("teufel_pad_y", padY, 0, 100)
            }
            if (has(TeufelFeature.MIMI_G1) || has(TeufelFeature.MIMI_P2)) {
                mimiEnabled?.let { sound += Setting.Toggle("teufel_mimi_enabled", it) }
                mimiIntensity?.let { sound += Setting.Level("teufel_mimi_intensity", it, 0, 100) }
            }
            if (sound.isNotEmpty()) out += SettingGroup("teufel_sound", SettingTab.SOUND, sound)

            val device = ArrayList<Setting>()
            if (autoOffSeconds != null) {
                device += Setting.Choice("teufel_auto_off", autoOffKey(autoOffSeconds), autoOffOptions())
            }
            systemSounds?.let { device += Setting.Toggle("teufel_system_sounds", it) }
            voiceAssistant?.let { device += Setting.Toggle("teufel_voice_assistant", it) }
            autoPlay?.let { device += Setting.Toggle("teufel_auto_play", it) }
            charging?.let { device += Setting.Information("teufel_charging", if (it) "yes" else "no") }
            colorId?.let { device += Setting.Information("teufel_color", it.toString()) }
            if (device.isNotEmpty()) out += SettingGroup("teufel_device", SettingTab.DEVICE, device)

            touchGroup?.let { out += it }
            return out
        }

    protected open val touchGroup: SettingGroup? get() = null

    private fun noiseKey(v: Int?): String? = when (v) {
        0 -> "off"
        1 -> "anc"
        2 -> "transparency"
        3 -> "conversation"
        else -> null
    }

    private fun ancLevelKey(v: Int?): String? = when (v) {
        0 -> "low"
        1 -> "mid"
        2 -> "high"
        else -> null
    }

    private fun autoOffKey(seconds: Int?): String? =
        TeufelTables.AUTO_OFF.firstOrNull { it.second == seconds }?.first

    private fun autoOffOptions(): List<String> =
        TeufelTables.AUTO_OFF.filter { has(TeufelFeature.AUTO_OFF_CAN_DISABLE) || it.first != "never" }.map { it.first }

    protected fun autoOffSeconds(option: String): Int? =
        TeufelTables.AUTO_OFF.firstOrNull { it.first == option }?.second

    protected fun touchKey(side: String, gesture: String): String = "teufel_touch_${side}_${gesture}"
    protected fun callKey(side: String, gesture: String): String = "teufel_call_${side}_${gesture}"

    protected fun sideKey(side: Int): String = if (side == 0) "left" else "right"
    protected fun sideFromToken(token: String): Int? = when (token) {
        "left" -> 0
        "right" -> 1
        "both" -> 2
        else -> null
    }

    protected fun mediaChoiceKey(side: Int, gesture: Int): String? =
        if (mediaAction[(side shl 8) or gesture] == null) null else touchKey(sideKey(side), gestureToken(gesture, false))

    protected fun gestureToken(gesture: Int, holdIsHold: Boolean): String = when (gesture) {
        0 -> "single"
        1 -> "double"
        2 -> "triple"
        3 -> if (holdIsHold) "hold" else "triple"
        else -> gesture.toString()
    }

    protected fun actionWire(table: Map<Int, String>, key: String): Int? =
        table.entries.firstOrNull { it.value == key }?.key

    protected fun actionKey(table: Map<Int, String>, wire: Int?): String? = wire?.let { table[it] }

    protected fun optionList(table: Map<Int, String>): List<String> =
        table.entries.sortedBy { it.key }.map { it.value }

    /** Adds the outbox frames in order. */
    protected fun takeOutboxFrames(): List<ByteArray> {
        if (outbox.isEmpty()) return emptyList()
        val out = outbox.toList()
        outbox.clear()
        return out
    }

    override fun takeOutbox(): List<ByteArray> = takeOutboxFrames()

    override fun bytes(message: ByteArray): ByteArray = message

    override fun describe(message: ByteArray): String? = "Teufel " + message.hexLine()

    override fun set(command: Command, value: Int): List<ByteArray>? = when (command) {
        Command.ANC_MODE -> setNoise(value)
        Command.MULTIPOINT -> setMultipoint(value != 0)
        Command.IN_EAR_DETECTION -> setSmartPause(value != 0)
        Command.DYNAMIC_BASS -> setDynamicBass(value != 0)
        else -> null
    }

    protected open fun setNoise(value: Int): List<ByteArray>? = null
    protected open fun setMultipoint(on: Boolean): List<ByteArray>? = null
    protected open fun setSmartPause(on: Boolean): List<ByteArray>? = null
    protected open fun setDynamicBass(on: Boolean): List<ByteArray>? = null

    override fun change(change: SettingChange): List<ByteArray>? = when (change) {
        is SettingChange.Toggle -> changeToggle(change.key, change.on)
        is SettingChange.Choice -> changeChoice(change.key, change.option)
        is SettingChange.Level -> changeLevel(change.key, change.value)
        is SettingChange.Press -> null
        is SettingChange.Remove, is SettingChange.Preset -> null
    }

    protected open fun changeToggle(key: String, on: Boolean): List<ByteArray>? = null
    protected open fun changeChoice(key: String, option: String): List<ByteArray>? = null
    protected open fun changeLevel(key: String, value: Int): List<ByteArray>? = null
}

/** Picks the conversation for the model's family; null for the speakers that are recorded and not built. */
public fun teufelTalk(model: TeufelModel?): TeufelTalk? {
    if (model == null || !model.built) return null
    return when (model.family) {
        TeufelFamily.GAIA3 -> TeufelGaia3Talk(model)
        TeufelFamily.GAIA1 -> TeufelGaia1Talk(model)
        TeufelFamily.RACE -> TeufelRaceTalk(model)
        TeufelFamily.ACTIONS -> null
    }
}
