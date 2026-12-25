package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.FitSoundKind
import io.github.omegadestroyer.pairfree.protocol.FitTest
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * TOZO's unified Bluetooth LE protocol (docs/tozo/PROTOCOL.md): frames of `cmd0 cmd1 length payload checksum` on the `b611` (write) and `b612` (notify) characteristics.
 * [model] is the product of the app's function table that the earbuds' advert named, or null when it is not known: then each feature shows once its read has been
 * answered. Every message is a frame (or a piece of one); [allowed] is a closed list that never holds power off, the voice button's setting, the charging case's
 * writes, firmware or the equalizer's reset.
 */
public class TozoSession(public val model: TozoModel?) : SessionTalk<ByteArray>(), BandEq, FitTest {
    private var current: EarbudState = EarbudState()
    private var fit: FitResult? = null
    override val state: EarbudState get() = current.copy(fit = fit, fitTest = hasFit, fitSound = hasFit, fitSoundKind = FitSoundKind.TOZO)
    override val fitTest: FitTest? get() = if (hasFit) this else null

    /** The ear fit test is a feature of the product's table (`fit`); an unknown product does not show it (the app's table names the products). */
    private val hasFit: Boolean get() = has("fit")

    /**
     * The ear fit test (`EarFitTestActivity`): `102D` with the sound's length in seconds, then `102E`, while the phone plays its sound ([TozoFitSound]); the earbuds
     * answer on `2027` with one byte for both earbuds or one each, 1 being a good fit. The app also measures the room's noise with the phone's microphone and sets the
     * media volume to half first; PairFree asks for neither.
     */
    override fun startFitTest(): List<ByteArray>? {
        if (!hasFit) return null
        fit = null
        return listOf(write(TozoCommands.SET_EAR_CANAL_FIT_TEST_PRE_START, TozoFitSound.SECONDS), write(TozoCommands.SET_EAR_CANAL_FIT_TEST_START))
    }
    override val pacing: Pacing = Pacing(replyMs = 500L, gapMs = 30L)

    private val stream = TozoFrame.Stream()
    private val outbox = mutableListOf<ByteArray>()
    private val readBacks = mutableListOf<ByteArray>()

    /** The pieces of a frame that went out in more than one write: all but the first (to be let through) and all but the last (after which the app waits). */
    private val continuations = mutableListOf<ByteArray>()
    private val waits = mutableListOf<ByteArray>()

    private var anc: Int? = null
    private var customLevel: Int? = null
    private var boot: Int? = null
    private var effect: Int? = null
    private var balance: Int? = null
    private var voiceWake: Boolean? = null
    private var headCall: Boolean? = null
    private var ldac: Boolean? = null

    /** The earbuds' neck monitoring (`002C`): whether it runs and its mode (the value 1, 5 or 10 of [NECK_MODES]); and the last head angle pushed, in 5 degree steps. */
    private var neckOn: Boolean? = null
    private var neckMode: Int? = null
    private var headAngles: Pair<Int, Int>? = null
    private var touch: IntArray? = null
    private var touchRight: IntArray? = null
    private var eq10: List<Int>? = null
    private var senior: List<IntArray>? = null

    /** What the device report holds: the bytes received, the last answer to each read and the first bytes of the last frames sent. */
    public var received: Int = 0
        private set
    public val answered: MutableMap<Int, ByteArray> = linkedMapOf()
    public val sentFrames: MutableList<String> = mutableListOf()

    private fun has(feature: String): Boolean = model?.features?.contains(feature) == true
    private val unknown: Boolean get() = model == null
    private val airoha: Boolean get() = model?.chip == "Airoha"

    // ---- what to send

    override fun start(): List<ByteArray> = buildList {
        add(read(TozoCommands.GET_DEVICE_FW_VERSION))
        add(read(TozoCommands.GET_DEVICE_BATTERY_LEVEL))
        add(read(TozoCommands.GET_DEVICE_ANC_MODE))
        if (unknown || has("anc1")) add(read(TozoCommands.GET_DSP_CUSTOM_ANC_LEVEL))
        if (unknown || has("remember")) add(read(TozoCommands.GET_DSP_BOOT_UP_ANC_MODE))
        if (unknown || has("touch")) add(read(TozoCommands.GET_DEVICE_BUTTON_CONFIG))
        if (unknown || !has("eq3")) add(read(TozoCommands.GET_DSP_EQ_10_BAND_GAIN))
        if (unknown || has("eq3")) add(read(TozoCommands.GET_DSP_SENIOR_EQ_GAIN))
        if (unknown || has("game") || has("low_latency")) add(read(TozoCommands.GET_DSP_GAMING_MODE_ONOFF))
        if (unknown || has("wear")) add(read(TozoCommands.GET_WEAR_DETECTION_STATUS))
        if (unknown || has("dual")) add(read(TozoCommands.GET_1_TO_2_ONOFF))
        if (unknown || has("ldac")) add(read(TozoCommands.GET_LDAC_ONOFF))
        if (unknown || has("effect3d")) add(read(TozoCommands.GET_SOUND_EFFECT_MODE))
        if (unknown || has("balance")) add(read(TozoCommands.GET_LR_SOUND_BALANCE))
        if (unknown || has("ai")) add(read(TozoCommands.GET_VOICE_WAKE_UP_ONOFF))
        if (unknown || has("gyroscope")) add(read(TozoCommands.GET_HEAD_ACTION_CONTROL))
        if (has("cervical")) add(read(TozoCommands.GET_CERVICAL_SPINE_MONITORING_SETTING))
    }

    override fun poll(): List<ByteArray> = listOf(read(TozoCommands.GET_DEVICE_BATTERY_LEVEL))

    private fun read(cmd: Int): ByteArray = TozoFrame.encode(cmd)

    private fun write(cmd: Int, vararg payload: Int): ByteArray = TozoFrame.encode(cmd, ByteArray(payload.size) { payload[it].toByte() })

    /** One frame as the app writes it: over 170 bytes it goes out in pieces of that size with a wait after each (the app's `BleManagerImpl`). */
    private fun pieces(frame: ByteArray): List<ByteArray> {
        if (frame.size <= SUB_PACKET) return listOf(frame)
        val list = frame.toList().chunked(SUB_PACKET).map { it.toByteArray() }
        continuations += list.drop(1)
        waits += list.dropLast(1)
        return list
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun replyMs(message: ByteArray): Long = if (waits.any { it === message }) WAIT_MS else pacing.replyMs

    /** A piece of a longer frame is never answered on its own: the app just waits. */
    override fun answers(sent: ByteArray, got: Any): Boolean =
        waits.none { it === sent } && sent.size >= 2 && got == TozoFrame.cmdOf(sent)

    override fun allowed(message: ByteArray): Boolean {
        if (continuations.any { it === message }) return true
        if (message.size < 4) return false
        val cmd = TozoFrame.cmdOf(message)
        sentFrames += message.take(3).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        if (sentFrames.size > 12) sentFrames.removeAt(0)
        return cmd in READS || cmd in WRITES
    }

    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }

    /**
     * Tells the earbuds that the app holds the charging case's link ([TozoCaseSession]) or has lost it, as the app does once the case has answered and when its link fails
     * (`SET_EARBUDS_FOR_CB_CONNECT_STATUS`, `FunctionScreenViewModel.cbMacAddressObserver`). The earbuds are not told anything else about the case.
     */
    public fun caseLinked(on: Boolean): List<ByteArray> = pieces(write(TozoCommands.SET_EARBUDS_FOR_CB_CONNECT_STATUS, if (on) 1 else 0))

    override fun takeReadBacks(): List<ByteArray> = readBacks.toList().also { readBacks.clear() }

    // ---- what arrives

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = mutableListOf<Any>()
        for (frame in stream.feed(bytes)) guarded {
            answers += frame.cmd
            answered[frame.cmd] = frame.payload
            if (receive(frame.cmd, frame.payload)) changed = true
        }
        return Fed(changed, answers)
    }

    private fun le(p: ByteArray): Int {
        var v = 0
        for (i in p.indices.take(4)) v = v or ((p[i].toInt() and 0xFF) shl (8 * i))
        return v
    }

    private fun u8(p: ByteArray, i: Int): Int = p[i].toInt() and 0xFF

    private fun put(command: Command, value: Value) {
        current = current.copy(values = current.values + (command to value))
    }

    private fun battery(command: Command, value: Int) {
        if (value in 0..100) put(command, Value.Number(value))
    }

    private fun receive(id: Int, p: ByteArray): Boolean {
        when (id) {
            TozoCommands.GET_DEVICE_FW_VERSION -> {
                val text = when (p.size) {
                    3 -> "${u8(p, 0)}.${u8(p, 1)}.${u8(p, 2)}"
                    6 -> {
                        val l = "${u8(p, 0)}.${u8(p, 1)}.${u8(p, 2)}"
                        val r = "${u8(p, 3)}.${u8(p, 4)}.${u8(p, 5)}"
                        if (l == r) l else "$l / $r"
                    }
                    else -> return false
                }
                put(Command.FIRMWARE_VERSION, Value.Text(text))
            }
            TozoCommands.GET_DEVICE_BATTERY_LEVEL, TozoCommands.DEVICE_BATTERY_LEVEL_CHANGE -> {
                if (p.isEmpty()) return false
                battery(Command.BATTERY_LEFT, u8(p, 0))
                if (p.size >= 2) battery(Command.BATTERY_RIGHT, u8(p, 1))
            }
            TozoCommands.GET_DEVICE_ANC_MODE, TozoCommands.DEVICE_ANC_MODE_CHANGE -> {
                if (p.isEmpty()) return false
                anc = u8(p, 0)
                noise()
            }
            TozoCommands.GET_DSP_CUSTOM_ANC_LEVEL -> {
                if (p.isEmpty()) return false
                customLevel = fromRaw(u8(p, 0))
            }
            TozoCommands.DEVICE_CUSTOM_ANC_CHANGE -> {
                if (p.size < 2) return false
                customLevel = fromRaw(u8(p, 1))
            }
            TozoCommands.DEVICE_EAR_CANAL_FIT_STATUS -> {
                if (p.isEmpty() || p.size > 2) return false
                fun good(b: Byte) = if (b.toInt() == 1) FitResult.Fit.GOOD else FitResult.Fit.NOT_FIT
                fit = FitResult(good(p[0]), good(p[p.size - 1]))
            }
            TozoCommands.GET_DSP_BOOT_UP_ANC_MODE, TozoCommands.NOTIFY_ANC_CHANGE -> {
                if (p.isEmpty()) return false
                boot = u8(p, 0)
            }
            TozoCommands.GET_DEVICE_BUTTON_CONFIG -> {
                if (p.size == 5) {
                    touch = IntArray(5) { u8(p, it) }
                    touchRight = null
                } else if (p.size >= 10) {
                    touch = IntArray(5) { u8(p, it) }
                    touchRight = IntArray(5) { u8(p, 5 + it) }
                } else return false
            }
            TozoCommands.GET_DSP_EQ_10_BAND_GAIN, TozoCommands.DEVICE_DSP_EQ_10_BAND_CHANGE -> {
                if (p.size < 20) return false
                eq10 = List(10) { p[it].toInt() }
            }
            TozoCommands.GET_DSP_SENIOR_EQ_GAIN, TozoCommands.SUBSCRIBE_DSP_SENIOR_EQ_GAIN -> {
                if (p.isEmpty() || p.size % 4 != 0) return false
                senior = List(p.size / 4) { intArrayOf(u8(p, it * 4) or (u8(p, it * 4 + 1) shl 8), p[it * 4 + 2].toInt(), u8(p, it * 4 + 3)) }
            }
            TozoCommands.GET_DSP_GAMING_MODE_ONOFF, TozoCommands.DEVICE_GAMING_MODE_CHANGE -> {
                if (p.isEmpty()) return false
                put(Command.GAME_MODE, Value.Switch(u8(p, 0) != 0))
            }
            TozoCommands.GET_WEAR_DETECTION_STATUS, TozoCommands.DEVICE_WEAR_STATE_CHANGE -> if (p.isEmpty() || le(p) > 1) return false else put(Command.IN_EAR_DETECTION, Value.Switch(le(p) == 1))
            TozoCommands.GET_1_TO_2_ONOFF, TozoCommands.NOTIFY_1_TO_2_ONOFF -> if (p.isEmpty() || le(p) > 1) return false else put(Command.MULTIPOINT, Value.Switch(le(p) == 1))
            TozoCommands.GET_CERVICAL_SPINE_MONITORING_SETTING, TozoCommands.DEVICE_CERVICAL_SPINE_MONITORING_SETTING_CHANGE -> {
                if (p.size < 3 || u8(p, 0) > 1 || (u8(p, 1) or (u8(p, 2) shl 8)) !in NECK_MODES.keys) return false
                neckOn = u8(p, 0) == 1
                neckMode = u8(p, 1) or (u8(p, 2) shl 8)
                if (neckOn == false) headAngles = null
            }
            // The head angle the earbuds push while monitoring is on: the horizontal angle is 180 minus the first little-endian pair, the vertical angle the second minus 180
            // (`NeckPostureViewModel`). Shown in 5 degree steps so that a push every few
            // hundredths of a second does not redraw the screen each time.
            TozoCommands.DEVICE_CERVICAL_SPINE_ANGLE_CHANGE -> {
                if (p.size != 5 || neckOn != true) return false
                fun step(v: Int) = (v.coerceIn(-90, 90) / 5.0).roundToInt() * 5
                val now = step(180 - (u8(p, 0) or (u8(p, 1) shl 8))) to step((u8(p, 2) or (u8(p, 3) shl 8)) - 180)
                if (now == headAngles) return false
                headAngles = now
            }
            TozoCommands.GET_LDAC_ONOFF, TozoCommands.NOTIFY_LDAC_ONOFF -> if (p.isEmpty() || le(p) > 1) return false else ldac = le(p) == 1
            TozoCommands.GET_SOUND_EFFECT_MODE, TozoCommands.DEVICE_SOUND_EFFECT_CHANGE -> {
                if (p.isEmpty() || u8(p, 0) !in EFFECT_KEYS) return false
                effect = u8(p, 0)
            }
            TozoCommands.GET_LR_SOUND_BALANCE, TozoCommands.DEVICE_LR_SOUND_BALANCE_CHANGE -> {
                if (p.isEmpty() || le(p) !in 0..BALANCE_MAX) return false
                balance = le(p)
            }
            TozoCommands.GET_VOICE_WAKE_UP_ONOFF, TozoCommands.DEVICE_VOICE_WAKE_UP_ONOFF_CHANGE -> {
                if (p.isEmpty() || u8(p, 0) > 1) return false
                voiceWake = u8(p, 0) == 1
            }
            TozoCommands.GET_HEAD_ACTION_CONTROL, TozoCommands.DEVICE_HEAD_ACTION_CONTROL_CHANGE -> {
                // The app reads the first of the four bytes (`parseHeadActionControl`: none under four bytes, the nod and shake switch when the first is 1).
                if (p.size < 4 || u8(p, 0) > 1) return false
                headCall = u8(p, 0) == 1
            }
            // The single-mode notifications and the replies to the single-mode reads (the app has both for each mode): the mode they name is the one `0030` reports, so
            // the session reads that again rather than keep six switches in step.
            TozoCommands.DEVICE_ANC_ONOFF_CHANGE, TozoCommands.DEVICE_HT_ONOFF_CHANGE, TozoCommands.DEVICE_WIND_NOISE_ONOFF_CHANGE,
            TozoCommands.DEVICE_LEISURE_ONOFF_CHANGE, TozoCommands.DEVICE_ADAPTIVE_ONOFF_CHANGE, TozoCommands.GET_DEVICE_ANC_ONOFF, TozoCommands.GET_DSP_HT_ONOFF,
            TozoCommands.GET_DSP_REDUCE_WIND_NOISE_ONOFF, TozoCommands.GET_DSP_LEISURE_MODE_ONOFF, TozoCommands.GET_DSP_ADAPTIVE_MODE_ONOFF,
            TozoCommands.GET_DSP_CUSTOM_ANC_ONOFF -> {
                outbox += read(TozoCommands.GET_DEVICE_ANC_MODE)
                return false
            }
            else -> return false
        }
        return true
    }

    /** The shared noise control shows the modes of the earbuds' own list that are off, noise cancelling, transparency or adaptive. */
    private fun noise() {
        val modes = modes()
        val offered = SHARED.filter { (_, tozo) -> tozo in modes }
        val now = SHARED.firstOrNull { it.second == anc }?.first
        val keep = current.values - Command.ANC_MODE
        current = current.copy(values = if (now != null) keep + (Command.ANC_MODE to Value.Number(now)) else keep, noiseModeValues = offered.map { it.first })
    }

    /** The modes of the earbuds' noise control, from the app's three lists (`CommonAncBean`), in its order; the longest list while the product is not known. */
    private fun modes(): List<Int> = when {
        has("anc1") -> TozoTables.anc_v1_modes
        has("anc2") -> TozoTables.anc_v2_modes
        has("anc3") -> TozoTables.anc_v3_modes
        unknown -> TozoTables.anc_v1_modes
        else -> emptyList()
    }

    // ---- what the user changes

    override fun set(command: Command, value: Int): List<ByteArray>? = when (command) {
        Command.ANC_MODE -> SHARED.firstOrNull { it.first == value }?.second?.takeIf { it in modes() }?.let(::modeFrames)
        Command.GAME_MODE -> edit(write(TozoCommands.SET_DSP_GAMING_MODE_ONOFF, value), TozoCommands.GET_DSP_GAMING_MODE_ONOFF)
        Command.MULTIPOINT -> edit(write(TozoCommands.SET_1_TO_2_ONOFF, value), TozoCommands.GET_1_TO_2_ONOFF)
        Command.IN_EAR_DETECTION -> edit(write(TozoCommands.SET_WEAR_DETECTION_STATUS, value), TozoCommands.GET_WEAR_DETECTION_STATUS)
        else -> null
    }

    private fun modeFrames(tozo: Int): List<ByteArray> {
        val frame = when (tozo) {
            0 -> write(TozoCommands.SET_DEVICE_ANC_ONOFF, 0)
            1 -> write(TozoCommands.SET_DEVICE_ANC_ONOFF, 1)
            2 -> write(TozoCommands.SET_DSP_HT_ONOFF, 1)
            3 -> write(TozoCommands.SET_DSP_REDUCE_WIND_NOISE_ONOFF, 1)
            4 -> write(TozoCommands.SET_DSP_LEISURE_MODE_ONOFF, 1)
            5 -> write(TozoCommands.SET_DSP_CUSTOM_ANC_ONOFF, 1)
            else -> write(TozoCommands.SET_DSP_ADAPTIVE_MODE_ONOFF, 1)
        }
        anc = tozo
        noise()
        return edit(frame, TozoCommands.GET_DEVICE_ANC_MODE)
    }

    private fun edit(frame: ByteArray, readBack: Int): List<ByteArray> {
        readBacks += read(readBack)
        return pieces(frame)
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        return when {
            key == K_MORE && change is SettingChange.Choice ->
                MORE.entries.firstOrNull { it.value == change.option }?.key?.takeIf { it in modes() }?.let(::modeFrames)
            key == K_LEVEL && change is SettingChange.Level -> {
                if (change.value !in LEVELS) return null
                customLevel = change.value
                edit(write(TozoCommands.SET_DSP_CUSTOM_ANC_LEVEL, toRaw(change.value)), TozoCommands.GET_DSP_CUSTOM_ANC_LEVEL)
            }
            key == K_BOOT && change is SettingChange.Choice -> {
                val tozo = BOOT.entries.firstOrNull { it.value == change.option }?.key?.takeIf { it in modes() } ?: return null
                boot = tozo
                edit(write(TozoCommands.SET_DSP_BOOT_UP_ANC_MODE, tozo), TozoCommands.GET_DSP_BOOT_UP_ANC_MODE)
            }
            key == K_EFFECT && change is SettingChange.Choice -> {
                val value = EFFECT_KEYS.entries.firstOrNull { it.value == change.option }?.key ?: return null
                if (value == 3 && !has("head_track")) return null
                effect = value
                edit(write(TozoCommands.SET_SOUND_EFFECT_MODE, value), TozoCommands.GET_SOUND_EFFECT_MODE)
            }
            key == K_BALANCE && change is SettingChange.Level -> {
                if (change.value !in 0..BALANCE_MAX) return null
                balance = change.value
                edit(write(TozoCommands.SET_LR_SOUND_BALANCE, change.value), TozoCommands.GET_LR_SOUND_BALANCE)
            }
            key == K_NECK_MODE && change is SettingChange.Choice && has("cervical") -> {
                val mode = NECK_MODES.entries.firstOrNull { it.value == change.option }?.key ?: return null
                neckMode = mode
                edit(write(TozoCommands.SET_CERVICAL_SPINE_MONITORING_SETTING, if (neckOn == true) 1 else 0, mode and 0xFF, mode shr 8), TozoCommands.GET_CERVICAL_SPINE_MONITORING_SETTING)
            }
            // The monitoring switch is the first byte of the same write as the mode: the app writes 1 when its neck posture screen starts monitoring and 0 when the user picks a mode.
            key == K_NECK_ON && change is SettingChange.Toggle && has("cervical") -> {
                val b = if (change.on) 1 else 0
                val mode = neckMode ?: 1
                neckOn = change.on
                if (!change.on) headAngles = null
                readBacks += read(TozoCommands.GET_CERVICAL_SPINE_MONITORING_SETTING)
                pieces(write(TozoCommands.SET_CERVICAL_SPINE_MONITORING_SETTING, b, mode and 0xFF, mode shr 8))
            }
            key == K_LDAC && change is SettingChange.Toggle -> {
                ldac = change.on
                edit(write(TozoCommands.SET_LDAC_ONOFF, if (change.on) 1 else 0), TozoCommands.GET_LDAC_ONOFF)
            }
            key == K_CALIBRATE && change is SettingChange.Press && has("head_track") -> pieces(write(TozoCommands.SET_HEAD_POSITION_CALIBRATION))
            key == K_HEAD_CALL && change is SettingChange.Toggle -> {
                headCall = change.on
                val b = if (change.on) 1 else 0
                edit(write(TozoCommands.SET_HEAD_ACTION_CONTROL, b, b, 0, 0), TozoCommands.GET_HEAD_ACTION_CONTROL)
            }
            key == K_WAKE && change is SettingChange.Toggle -> {
                voiceWake = change.on
                edit(write(TozoCommands.SET_VOICE_WAKE_UP_ONOFF, if (change.on) 1 else 0), TozoCommands.GET_VOICE_WAKE_UP_ONOFF)
            }
            key.startsWith(K_TOUCH) && change is SettingChange.Choice -> touchChange(key.removePrefix(K_TOUCH), change.option)
            else -> null
        }
    }

    // ---- touch controls

    private fun touchVersion(): Int = model?.touch ?: 0

    private fun clickList(): List<Int> = if (touchVersion() > 0) TozoTables.touch_click[touchVersion()] else COMMON_CLICK

    private fun longList(): List<Int> = if (touchVersion() > 0) TozoTables.touch_long[touchVersion()] else COMMON_LONG

    private fun ancModel(): Boolean = has("anc1") || has("anc2") || has("anc3") || (unknown && state.supports(Command.ANC_MODE))

    /**
     * Whether the app lets the user pick this gesture (its touch screen's arrows, `TouchControlSettingActivity`): the single tap of a noise cancelling model's left
     * earbud is the mode key unless its version is one of the later ones, version 4's triple tap and version 10's single and long are fixed, and version 5 has no single
     * tap. While the product is not known only what every version lets: the double tap and the long press, and the taps of earbuds that have no noise control.
     */
    private fun editable(gesture: Int, left: Boolean): Boolean {
        val version = touchVersion()
        val later = version in setOf(7, 11, 12, 13, 14, 15)
        return when (gesture) {
            SINGLE -> when {
                version == 10 || version == 5 -> false
                unknown -> !ancModel()
                ancModel() && left && !later -> false
                else -> true
            }
            DOUBLE -> true
            TRIPLE -> version != 4 && !(unknown && ancModel())
            else -> version != 10
        }
    }

    private fun touchChange(rest: String, option: String): List<ByteArray>? {
        val left = rest.startsWith("left_")
        val gesture = GESTURES.indexOf(rest.removePrefix("left_").removePrefix("right_")).takeIf { it >= 0 } ?: return null
        val code = ACTIONS.entries.firstOrNull { it.value == option }?.key ?: return null
        val l = touch?.copyOf() ?: return null
        val r = touchRight?.copyOf() ?: return null
        if (!editable(gesture, left)) return null
        if (code !in (if (gesture == LONG) longList() else clickList())) return null
        (if (left) l else r)[gesture] = code
        // Before version 5 the two earbuds' volume keys are kept opposite (`TouchControlSettingActivity`), so one hold cannot lower both.
        if (gesture == LONG && touchVersion() in 1..4 && (code == 5 || code == 6)) (if (left) r else l)[gesture] = if (code == 5) 6 else 5
        touch = l
        touchRight = r
        val payload = ByteArray(10) { (if (it < 5) l[it] else r[it - 5]).toByte() }
        return edit(TozoFrame.encode(TozoCommands.SET_DEVICE_BUTTON_CONFIG, payload), TozoCommands.GET_DEVICE_BUTTON_CONFIG)
    }

    // ---- rows

    override val groups: List<SettingGroup>
        get() = buildList {
            val modes = modes()
            val noise = buildList {
                val more = MORE.filterKeys { it in modes }
                if (more.isNotEmpty() && anc != null && (!unknown || customLevel != null)) add(Setting.Choice(K_MORE, MORE[anc], more.values.toList()))
                customLevel?.let { if (5 in modes) add(Setting.Level(K_LEVEL, it, LEVELS.first, LEVELS.last, anc == 5)) }
                boot?.let { if (modes.isNotEmpty()) add(Setting.Choice(K_BOOT, BOOT[it], modes.mapNotNull { m -> BOOT[m] })) }
            }
            if (noise.isNotEmpty()) add(SettingGroup("tozo_noise", SettingTab.HOME, noise))
            val sound = buildList {
                effect?.let { e -> add(Setting.Choice(K_EFFECT, EFFECT_KEYS[e], EFFECT_KEYS.filterKeys { it != 3 || has("head_track") }.values.toList())) }
                balance?.let { add(Setting.Level(K_BALANCE, it, 0, BALANCE_MAX)) }
                if (has("head_track")) add(Setting.Action(K_CALIBRATE))
            }
            if (sound.isNotEmpty()) add(SettingGroup("tozo_sound", SettingTab.SOUND, sound))
            val device = buildList {
                ldac?.let { add(Setting.Toggle(K_LDAC, it)) }
                voiceWake?.let { add(Setting.Toggle(K_WAKE, it)) }
                headCall?.let { add(Setting.Toggle(K_HEAD_CALL, it)) }
                if (has("cervical")) {
                    neckMode?.let { add(Setting.Choice(K_NECK_MODE, NECK_MODES[it], NECK_MODES.values.toList())) }
                    neckOn?.let { add(Setting.Toggle(K_NECK_ON, it)) }
                    headAngles?.let { (h, v) -> add(Setting.Information(K_NECK_ANGLE, "$v° ↕  $h° ↔")) }
                }
            }
            if (device.isNotEmpty()) add(SettingGroup("tozo_device", SettingTab.DEVICE, device))
            val keys = touchRows()
            if (keys.isNotEmpty()) add(SettingGroup("tozo_touch", SettingTab.CONTROLS, keys))
        }

    private fun touchRows(): List<Setting> {
        val l = touch ?: return emptyList()
        val r = touchRight
        return buildList {
            for ((left, config) in listOf(true to l, false to r)) {
                if (config == null) continue
                for ((gesture, name) in GESTURES.withIndex()) {
                    if (gesture == SINGLE && touchVersion() == 5) continue
                    val key = K_TOUCH + (if (left) "left_" else "right_") + name
                    val value = ACTIONS[config[gesture]]
                    val options = (if (gesture == LONG) longList() else clickList()).mapNotNull { ACTIONS[it] }
                    if (editable(gesture, left) && r != null) add(Setting.Choice(key, value, options)) else add(Setting.Information(key, value ?: "none"))
                }
            }
        }
    }

    /** The custom noise level the app shows (1 to 10) and the byte it writes: twice the level, or for the X1 `|2 * level - 22|` (`AncConvertAdapter`). */
    private fun toRaw(level: Int): Int = if (model?.mark == "45") abs(2 * level - 22) else level * 2

    private fun fromRaw(raw: Int): Int =
        if (model?.mark == "45") (if (raw == 0) 1 else abs(raw - 22) / 2).coerceIn(LEVELS) else (raw / 2).coerceAtLeast(1).coerceIn(LEVELS)

    // ---- equalizer

    /** The ten-band curve of the earbuds that take the senior (parametric) one: every model the app lists as version 3, and, where the model is not known, the earbuds that answer its read: an AeroSound6 Pro answered both `000b` (flat filler) and `0018` (its curve), PR #479's report. */
    private val readsSenior: Boolean get() = has("eq3") || (unknown && senior != null)
    private val seniorEq: Boolean get() = readsSenior && !airoha
    private val presetOnly: Boolean get() = has("eq1")

    override val eqBandsHz: List<Int> get() = if (presetOnly || !hasEq()) emptyList() else TozoEq.BASE_HZ
    override val eqRangeDb: Int get() = 5
    override val eqGainStepDb: Double get() = 0.5
    override val eqPresetNames: List<String> get() =
        if (!hasEq()) emptyList() else if (presetOnly) TozoTables.eq_v1_presets.map { TozoTables.eq_preset_names[it] } else TozoTables.eq_preset_names
    override val eqPresetGains: Map<String, List<Double>> get() = eqPresetNames.associateWith { name -> tenths(name).map { it / 10.0 } }
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqConfirmed: Boolean get() = false

    private fun hasEq(): Boolean = eq10 != null || senior != null

    private fun tenths(name: String): List<Int> = TozoTables.eq_preset_gains[TozoTables.eq_preset_names.indexOf(name)]

    override val eq: Any? get() = if (!hasEq()) null else listOf(eqReport, eqBandsHz, eqPresetNames)

    override val eqReport: BandEqReport? get() {
        val gains = (if (readsSenior) senior?.map { it[1] } else eq10) ?: return null
        if (gains.size != 10) return null
        val preset = eqPresetNames.firstOrNull { tenths(it) == gains }
        val tune = if (seniorEq && senior?.size == 10) senior!!.map { EqBandTune(it[0], it[2].toDouble()) } else null
        return BandEqReport(preset, null, gains.map { it / 10.0 }, tune)
    }

    /**
     * The senior curve's points: the app's screen moves each one's frequency over [TozoEq.SENIOR_GRID] and offers no Q (a new point gets 0 and the others keep what the earbuds
     * reported), so the user tunes the frequency only and the Q byte goes back as it came (`SeniorEQView`, `HomeViewModel.compileArray`).
     */
    override val eqTuning: EqTuning? get() =
        if (seniorEq && !presetOnly && hasEq()) EqTuning(minHz = TozoEq.SENIOR_GRID.first(), maxHz = TozoEq.SENIOR_GRID.last(), minQ = 0.0, maxQ = 255.0, qStep = 1.0, qFixed = true) else null

    /** The senior curve's defaults are the app's: its base frequencies and a Q of 0 on every band (`DeviceValueContainer.base_q_senior`). */
    override val eqBaseBands: List<EqBand> get() = if (seniorEq) TozoEq.BASE_HZ.map { EqBand(it, 0.0, 0.0) } else emptyList()

    override val eqWritesBands: Boolean get() = seniorEq

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? {
        if (!seniorEq || presetOnly || gains.size != 10 || tune.size != 10 || preampDb != 0 || gains.any { !it.isFinite() }) return null
        val tenths = gains.map { (it.coerceIn(-5.0, 5.0) * 2).roundToInt() * 5 }
        val freqs = tune.map { TozoEq.snapToGrid(it.hz) }
        val qs = tune.map { it.q.roundToInt().coerceIn(0, 255) }
        senior = List(10) { intArrayOf(freqs[it], tenths[it], qs[it]) }
        return edit(TozoFrame.encode(TozoCommands.SET_DSP_SENIOR_EQ_GAIN, TozoEq.senior(freqs, tenths, qs)), TozoCommands.GET_DSP_SENIOR_EQ_GAIN)
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? = if (name in eqPresetNames) curve(tenths(name), keepBands = false) else null

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqCustomFramesDb(gains.map { it.toDouble() }, 0)

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? {
        if (presetOnly || gains.size != 10 || preampDb != 0 || gains.any { !it.isFinite() }) return null
        return curve(gains.map { (it.coerceIn(-5.0, 5.0) * 2).roundToInt() * 5 })
    }

    /** A preset is written on the app's base bands; a curve the user drew keeps each band's frequency and Q as the earbuds last reported them (the app's own write does). */
    private fun curve(gainsTenths: List<Int>, keepBands: Boolean = true): List<ByteArray>? {
        if (!hasEq() || gainsTenths.size != 10) return null
        val frame: ByteArray = when {
            seniorEq -> {
                val held = senior?.takeIf { keepBands && it.size == 10 }
                val freqs = held?.map { it[0] } ?: TozoEq.BASE_HZ
                val qs = held?.map { it[2] } ?: List(10) { 0 }
                senior = List(10) { intArrayOf(freqs[it], gainsTenths[it], qs[it]) }
                TozoFrame.encode(TozoCommands.SET_DSP_SENIOR_EQ_GAIN, TozoEq.senior(freqs, gainsTenths, qs))
            }
            // On an Airoha chip the senior curve goes out on `1019` in the same layout as the ten-band one (the app's `setSeniorEQ10BandGainForAIROHA` builds it with
            // `dealEqDataFor_AIROHA`, which takes the gains and Qs only), on the base bands.
            airoha -> {
                val cmd = if (readsSenior) TozoCommands.SET_DSP_SENIOR_EQ_GAIN_FOR_AIROHA else TozoCommands.SET_DSP_EQ_10_BAND_GAIN_FOR_AIROHA
                if (readsSenior) senior = List(10) { intArrayOf(TozoEq.BASE_HZ[it], gainsTenths[it], 0) }
                TozoFrame.encode(cmd, TozoEq.airoha(gainsTenths, TozoEq.BASE_Q_TENTHS, true, model?.mark == "45") ?: return null)
            }
            else -> TozoFrame.encode(TozoCommands.SET_DSP_EQ_10_BAND_GAIN, TozoEq.standard(gainsTenths))
        }
        if (!readsSenior) eq10 = gainsTenths
        return edit(frame, if (readsSenior) TozoCommands.GET_DSP_SENIOR_EQ_GAIN else TozoCommands.GET_DSP_EQ_10_BAND_GAIN)
    }

    public companion object {
        public const val K_MORE: String = "tozo_noise_more"
        public const val K_LEVEL: String = "tozo_custom_level"
        public const val K_BOOT: String = "tozo_boot_mode"
        public const val K_EFFECT: String = "tozo_spatial"
        public const val K_BALANCE: String = "tozo_balance"
        public const val K_LDAC: String = "tozo_ldac"
        public const val K_WAKE: String = "tozo_voice_wake_up"
        public const val K_HEAD_CALL: String = "tozo_head_call"
        public const val K_NECK_MODE: String = "tozo_neck_mode"
        public const val K_NECK_ON: String = "tozo_neck_monitor"
        public const val K_NECK_ANGLE: String = "tozo_neck_angle"

        /** The neck monitoring's modes by the value the app writes for them (`CervicalSettingActivity`: Accurate 1, Smart 5, Power-Saving 10). */
        private val NECK_MODES = mapOf(1 to "accurate", 5 to "smart", 10 to "power_saving")
        public const val K_CALIBRATE: String = "tozo_calibrate_head"
        public const val K_TOUCH: String = "tozo_touch_"

        /** The app's sub-packet size (`BleManagerImpl`) and its wait after each piece. */
        public const val SUB_PACKET: Int = 170
        public const val WAIT_MS: Long = 300L
        public const val BALANCE_MAX: Int = 11
        public val LEVELS: IntRange = 1..10

        private const val SINGLE = 0
        private const val DOUBLE = 1
        private const val TRIPLE = 2
        private const val LONG = 3
        private val GESTURES = listOf("single", "double", "triple", "long")

        /** The shared noise control's four modes and the earbuds' mode numbers: off 0, noise cancelling 1, transparency 2, adaptive 6. */
        private val SHARED: List<Pair<Int, Int>> = listOf("off" to 0, "anc" to 1, "transparency" to 2, "adaptive" to 6).map { (label, tozo) ->
            Command.ANC_MODE.labels.entries.first { it.value == label }.key to tozo
        }
        private val MORE = mapOf(3 to "wind", 4 to "leisure", 5 to "custom")
        private val BOOT = mapOf(0 to "off", 1 to "anc", 2 to "transparency", 3 to "wind", 4 to "leisure", 5 to "custom", 6 to "adaptive")
        private val EFFECT_KEYS = mapOf(0 to "ordinary", 1 to "spatial", 3 to "head_tracking")

        /** The touch actions' numbers and the keys of their words (`TouchControlSettingActivity.getTouchStrs`). */
        public val ACTIONS: Map<Int, String> = mapOf(
            0 to "none", 1 to "play_pause", 2 to "next", 3 to "previous", 4 to "assistant", 5 to "volume_up", 6 to "volume_down", 7 to "game_mode",
            8 to "switch_modes", 9 to "pass_through", 10 to "anc_off", 11 to "chat_ai", 12 to "bragi_ai",
        )

        /** What every version lets the user pick (the first version's lists), used while the product is not known. */
        private val COMMON_CLICK = listOf(1, 3, 2, 4, 0)
        private val COMMON_LONG = listOf(6, 5, 0)

        private val READS: Set<Int> = setOf(
            TozoCommands.GET_DEVICE_FW_VERSION, TozoCommands.GET_DEVICE_BATTERY_LEVEL, TozoCommands.GET_DEVICE_ANC_MODE, TozoCommands.GET_DSP_CUSTOM_ANC_LEVEL,
            TozoCommands.GET_DSP_BOOT_UP_ANC_MODE, TozoCommands.GET_DEVICE_BUTTON_CONFIG, TozoCommands.GET_DSP_EQ_10_BAND_GAIN, TozoCommands.GET_DSP_SENIOR_EQ_GAIN,
            TozoCommands.GET_DSP_GAMING_MODE_ONOFF, TozoCommands.GET_WEAR_DETECTION_STATUS, TozoCommands.GET_1_TO_2_ONOFF, TozoCommands.GET_LDAC_ONOFF,
            TozoCommands.GET_SOUND_EFFECT_MODE, TozoCommands.GET_LR_SOUND_BALANCE, TozoCommands.GET_VOICE_WAKE_UP_ONOFF, TozoCommands.GET_HEAD_ACTION_CONTROL,
            TozoCommands.GET_CERVICAL_SPINE_MONITORING_SETTING,
        )

        /**
         * The writes PairFree sends. Never: power off (`1010`, only the speakers' table has it), the voice button's cloud setting (`1023`), the charging case's relay and wallpaper writes (`11xx`), the
         * OTA characteristics (`b511`, `b512`) and the equalizer's reset (`100C`).
         */
        private val WRITES: Set<Int> = setOf(
            TozoCommands.SET_CERVICAL_SPINE_MONITORING_SETTING, TozoCommands.SET_EARBUDS_FOR_CB_CONNECT_STATUS, TozoCommands.SET_EAR_CANAL_FIT_TEST_PRE_START, TozoCommands.SET_EAR_CANAL_FIT_TEST_START, TozoCommands.SET_DEVICE_BUTTON_CONFIG, TozoCommands.SET_DEVICE_ANC_ONOFF, TozoCommands.SET_DSP_HT_ONOFF, TozoCommands.SET_DSP_REDUCE_WIND_NOISE_ONOFF,
            TozoCommands.SET_DSP_LEISURE_MODE_ONOFF, TozoCommands.SET_DSP_CUSTOM_ANC_ONOFF, TozoCommands.SET_DSP_CUSTOM_ANC_LEVEL, TozoCommands.SET_DSP_ADAPTIVE_MODE_ONOFF,
            TozoCommands.SET_DSP_BOOT_UP_ANC_MODE, TozoCommands.SET_DSP_EQ_10_BAND_GAIN, TozoCommands.SET_DSP_EQ_10_BAND_GAIN_FOR_AIROHA, TozoCommands.SET_DSP_SENIOR_EQ_GAIN, TozoCommands.SET_DSP_SENIOR_EQ_GAIN_FOR_AIROHA,
            TozoCommands.SET_DSP_GAMING_MODE_ONOFF, TozoCommands.SET_WEAR_DETECTION_STATUS, TozoCommands.SET_1_TO_2_ONOFF, TozoCommands.SET_LDAC_ONOFF,
            TozoCommands.SET_SOUND_EFFECT_MODE, TozoCommands.SET_LR_SOUND_BALANCE, TozoCommands.SET_VOICE_WAKE_UP_ONOFF, TozoCommands.SET_HEAD_ACTION_CONTROL, TozoCommands.SET_HEAD_POSITION_CALIBRATION,
        )
    }
}
