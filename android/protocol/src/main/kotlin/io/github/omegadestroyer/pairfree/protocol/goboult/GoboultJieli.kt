package io.github.omegadestroyer.pairfree.protocol.goboult

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.qcy.RcspFrame
import io.github.omegadestroyer.pairfree.protocol.qcy.RcspParser
import kotlin.math.roundToInt

/**
 * Goboult Amp's "Quick Tune" knobs (`QuickTune`): each is a weighted average of the ten band gains, and turning it moves the bands by the weights until the average is the new value,
 * clamped to -8..+8 dB. The app computes in floats and rounds each band to a whole dB.
 */
public object GoboultQuickTune {
    public const val LIMIT: Int = 8

    public val BASS: List<Float> = listOf(0.5f, 1.0f, 0.33f, 0.16f, 0f, 0f, 0f, 0f, 0f, 0f)
    public val VOCAL: List<Float> = listOf(0f, 0f, 0f, 0f, 0.2f, 0.6f, 1.0f, 0.4f, 0f, 0f)
    public val TREBLE: List<Float> = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1.0f, 0.5f)

    private fun clamp(v: Float): Float = v.coerceIn(-LIMIT.toFloat(), LIMIT.toFloat())

    /** The knob's value for [gains]. */
    public fun value(gains: List<Int>, weights: List<Float>): Float {
        var sum = 0f
        var square = 0f
        for (i in gains.indices) {
            square += weights[i] * weights[i]
            sum += gains[i] * weights[i]
        }
        return if (square == 0f) 0f else clamp(sum / square)
    }

    /** The bands after the knob of [weights] is turned to [target]. */
    public fun turned(gains: List<Int>, weights: List<Float>, target: Int): List<Int> {
        val delta = target - value(gains, weights)
        return gains.mapIndexed { i, g -> clamp(g + weights[i] * delta).roundToInt() }
    }
}

/** The equalizer of Goboult Amp's JieLi screen (`NewEqFragment`): its five presets, the mode number each is written with and its gains; 6 is the user's own curve. */
public object GoboultJieliEq {
    public val BANDS: List<Int> = listOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    public const val RANGE: Int = 8
    public const val CUSTOM: Int = 6
    public val NAMES: List<String> = listOf("Default", "Rock", "Pop", "Jazz", "Classical")
    public val MODES: List<Int> = listOf(0, 1, 2, 4, 5)
    public val GAINS: List<List<Int>> = listOf(
        listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        listOf(-2, 0, 2, 4, -2, -2, 0, 0, 4, 4),
        listOf(3, 1, 0, -2, -4, -4, -2, 0, 1, 2),
        listOf(0, 0, 0, 4, 4, 4, 0, 2, 3, 4),
        listOf(0, 8, 8, 4, 0, 0, 0, 0, 2, 2),
    )
}

/**
 * Goboult Amp's JieLi earbuds, over RCSP on the serial service (or JieLi's GATT service): the target information, the public system information (battery, volume, equalizer, high and
 * bass, noise modes) and the settings attributes (name, buttons, light, microphone, game mode, noise modes of a held button). Never built: factory reset and clearing of the paired devices
 * (the app's own custom frames), the screen case's custom frames, firmware update and the file system. The restart (`E7`, 0) is sent only after a confirmation on screen.
 *
 * The app's library authenticates with a key in its native code before RCSP; PairFree sends the frames without it (data/completeness.json, goboult-jieli-authentication). Not tried on any
 * device.
 */
public class GoboultJieli : GoboultStack() {
    override val name: String = "JieLi RCSP"

    private val parser = RcspParser()
    private var sn = 0

    private var seenTarget = false
    private var searchSupported: Boolean? = null
    private var maxVolume = 0

    private var advBattery = false
    private var voice: Voice? = null
    private var voices: List<Voice> = emptyList()
    private var selected: List<Int>? = null
    private var keys: List<Triple<Int, Int, Int>> = emptyList()
    private var eqMode: Int? = null
    private var eqGains: List<Int>? = null
    private var deviceBands: List<Int> = emptyList()
    private var devicePresets: Map<Int, List<Int>> = emptyMap()
    private var high: Int? = null
    private var bass: Int? = null
    private var finding = -1

    /** JieLi's `VoiceMode`: the mode (0 off, 1 noise cancelling, 2 transparency) with each ear's largest and current level. */
    private data class Voice(val mode: Int, val leftMax: Int, val rightMax: Int, val leftCur: Int, val rightCur: Int) {
        fun bytes(): ByteArray = byteArrayOf(mode.toByte()) + u16(leftMax) + u16(rightMax) + u16(leftCur) + u16(rightCur)

        companion object {
            fun u16(v: Int): ByteArray = byteArrayOf((v shr 8).toByte(), v.toByte())

            fun read(b: ByteArray, at: Int): Voice? {
                if (at + 9 > b.size) return null
                fun two(i: Int) = ((b[at + i].toInt() and 0xFF) shl 8) or (b[at + i + 1].toInt() and 0xFF)
                return Voice(b[at].toInt() and 0xFF, two(1), two(3), two(5), two(7))
            }
        }
    }

    override val eqRangeDb: Int = GoboultJieliEq.RANGE

    /** The bands the earbuds say, else the app's; a curve is written only for ten. */
    override val eqBandsHz: List<Int> get() = deviceBands.ifEmpty { GoboultJieliEq.BANDS }

    override val eqPresetNames: List<String> get() = GoboultJieliEq.NAMES

    override val eqPresetGains: Map<String, List<Double>>
        get() = GoboultJieliEq.NAMES.indices.associate { i ->
            val m = GoboultJieliEq.MODES[i]
            GoboultJieliEq.NAMES[i] to (devicePresets[m] ?: GoboultJieliEq.GAINS[i]).map { it.toDouble() }
        }

    private fun frame(opcode: Int, payload: ByteArray): ByteArray = RcspFrame(command = true, wantsAnswer = true, opcode = opcode, sn = sn.also { sn = (sn + 1) and 0xFF }, payload = payload).bytes()

    private fun u32(v: Long): ByteArray = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

    private fun sysGet(mask: Int): ByteArray = frame(GET_SYS, byteArrayOf(PUBLIC.toByte()) + u32(mask.toLong()))

    private fun sysSet(type: Int, value: ByteArray): ByteArray = frame(SET_SYS, byteArrayOf(PUBLIC.toByte()) + RcspFrame.ltv(type, value))

    private fun advGet(mask: Long): ByteArray = frame(ADV_GET, u32(mask))

    private fun advSet(type: Int, value: ByteArray): ByteArray = frame(ADV_SET, RcspFrame.ltv(type, value))

    override fun probe(): ByteArray = frame(TARGET_INFO, byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0))

    override fun initial(): List<ByteArray> = listOf(
        sysGet(MASK_BATTERY), sysGet(MASK_VOLUME), sysGet(MASK_EQ), sysGet(MASK_HIGH_BASS), sysGet(MASK_CURRENT_VOICE), sysGet(MASK_ALL_VOICE), advGet(ADV_ALL),
    )

    override fun poll(): List<ByteArray> = listOf(sysGet(MASK_BATTERY), advGet(1L))

    override fun allowed(message: ByteArray): Boolean {
        val f = RcspParser().feed(message).singleOrNull() ?: return false
        // An answer to a command of the earbuds: a success status with its sequence number.
        if (!f.command) return f.status == 0 && f.payload.isEmpty()
        val d = f.payload.map { it.toInt() and 0xFF }
        return when (f.opcode) {
            TARGET_INFO -> d == listOf(255, 255, 255, 255, 0)
            GET_SYS -> d.size == 5 && d[0] == PUBLIC && (d[1] shl 24 or (d[2] shl 16) or (d[3] shl 8) or d[4]) in MASKS
            SET_SYS -> d.size >= 3 && d[0] == PUBLIC && sysAllowed(f.payload.copyOfRange(1, f.payload.size))
            ADV_GET -> d.size == 4 && (d == listOf(255, 255, 255, 255) || d == listOf(0, 0, 0, 1) || d == listOf(0, 0, 4, 0))
            ADV_SET -> advAllowed(f.payload)
            SEARCH -> d == listOf(1, 0, 0, 0, 0, 0) || d.size == 6 && d[0] == 1 && d[1] == 1 && d[2] == 0 && d[3] == SEARCH_SECONDS && d[4] in 0..2 && d[5] == 1
            REBOOT -> d == listOf(0)
            else -> false
        }
    }

    private fun sysAllowed(data: ByteArray): Boolean {
        val entries = ltvs(data)
        if (entries.size != 1) return false
        val (type, v) = entries[0]
        return when (type) {
            SYS_VOLUME -> v.size == 1
            SYS_EQ -> v.size == 11 && u8(v, 0) <= GoboultJieliEq.CUSTOM
            SYS_HIGH_BASS -> v.size == 8
            SYS_CURRENT_VOICE -> v.size == 9 && u8(v, 0) <= 2
            else -> false
        }
    }

    private fun advAllowed(data: ByteArray): Boolean {
        val entries = ltvs(data)
        if (entries.size != 1) return false
        val (type, v) = entries[0]
        return when (type) {
            ADV_NAME -> v.size in 1..NAME_BYTES
            ADV_KEYS -> v.size == 3 && u8(v, 0) in 1..2 && u8(v, 1) in 1..4
            ADV_LED -> v.size == 2 && u8(v, 0) in 1..3 && u8(v, 1) <= 6
            ADV_MIC -> v.size == 1 && u8(v, 0) in 1..3
            ADV_WORK_MODE -> v.size == 1 && u8(v, 0) in 1..2
            ADV_MODES -> v.size == 4 && u8(v, 0) == 0 && u8(v, 1) == 0 && u8(v, 2) == 0 && u8(v, 3) <= 7
            else -> false
        }
    }

    /** Length-type-value records; the length counts the type byte. Stops at the first that does not fit. */
    private fun ltvs(data: ByteArray): List<Pair<Int, ByteArray>> {
        val out = ArrayList<Pair<Int, ByteArray>>()
        var at = 0
        while (at + 2 <= data.size) {
            val length = u8(data, at)
            if (length < 1 || at + 1 + length > data.size) break
            out.add(u8(data, at + 1) to data.copyOfRange(at + 2, at + 1 + length))
            at += 1 + length
        }
        return out
    }

    override fun feed(bytes: ByteArray): Fed {
        var changed = false
        val answers = ArrayList<Any>()
        for (f in parser.feed(bytes)) {
            try {
                if (f.command) {
                    if (f.wantsAnswer) outbox.add(RcspFrame.answer(f).bytes())
                    when (f.opcode) {
                        SYS_UPDATE -> changed = takeSys(f.payload) || changed
                        ADV_REQUEST -> outbox.add(advGet(ADV_ALL))
                    }
                    continue
                }
                answers.add(JIELI_TOKEN + f.opcode)
                if (f.status != 0) continue
                when (f.opcode) {
                    TARGET_INFO -> changed = takeTarget(f.payload) || changed
                    GET_SYS -> changed = takeSys(f.payload) || changed
                    ADV_GET -> changed = takeAdv(f.payload) || changed
                }
            } catch (e: Exception) {
                log?.invoke("dropped a frame: ${e.message}")
            }
        }
        return Fed(changed, answers)
    }

    private fun takeTarget(data: ByteArray): Boolean {
        var changed = !seenTarget
        seenTarget = true
        for ((type, v) in ltvs(data)) {
            when (type) {
                TARGET_VOLUME -> if (v.size >= 3 && u8(v, 2) > 0) {
                    maxVolume = u8(v, 2)
                    changed = level(GoboultKeys.VOLUME, u8(v, 1), 0, maxVolume) || changed
                }
                TARGET_FIRMWARE -> if (v.size >= 2) {
                    val code = (u8(v, 0) shl 8) or u8(v, 1)
                    changed = firmware("${code shr 12 and 0xF}.${code shr 8 and 0xF}.${code shr 4 and 0xF}.${code and 0xF}") || changed
                }
                TARGET_CAPABILITIES -> if (v.isNotEmpty()) {
                    searchSupported = u8(v, 0) and 0x04 != 0
                }
            }
        }
        answered["target"] = byteArrayOf()
        if (searchSupported != false) changed = findRows() || changed
        return action(GoboultKeys.RESTART) || changed
    }

    private fun findRows(): Boolean {
        var changed = action(GoboultKeys.FIND, finding == 0)
        changed = action(GoboultKeys.FIND_LEFT, finding == 1) || changed
        return action(GoboultKeys.FIND_RIGHT, finding == 2) || changed
    }

    /** `function, attributes`: the public system information. */
    private fun takeSys(data: ByteArray): Boolean {
        if (data.size < 2 || u8(data, 0) != PUBLIC) return false
        var changed = false
        for ((type, v) in ltvs(data.copyOfRange(1, data.size))) {
            answered["sys $type"] = v
            when (type) {
                SYS_BATTERY -> if (v.isNotEmpty() && !advBattery && u8(v, 0) in 1..100) changed = battery(Command.BATTERY_LEFT, u8(v, 0)) || changed
                SYS_VOLUME -> if (v.isNotEmpty() && maxVolume > 0) changed = level(GoboultKeys.VOLUME, u8(v, 0), 0, maxVolume) || changed
                SYS_EQ -> if (v.isNotEmpty()) changed = takeEq(v) || changed
                SYS_EQ_PRESETS -> changed = takePresets(v) || changed
                SYS_HIGH_BASS -> if (v.size >= 8) {
                    bass = i32(v, 0)
                    high = i32(v, 4)
                    changed = highBassRows() || changed
                }
                SYS_CURRENT_VOICE -> Voice.read(v, 0)?.let {
                    voice = it
                    changed = voiceRows() || changed
                }
                SYS_ALL_VOICE -> if (v.isNotEmpty()) {
                    val list = (0 until u8(v, 0)).mapNotNull { Voice.read(v, 1 + 9 * it) }
                    if (list.isNotEmpty()) {
                        voices = list
                        changed = voiceRows() || changed
                    }
                }
            }
        }
        return changed
    }

    private fun i32(v: ByteArray, at: Int): Int = (u8(v, at) shl 24) or (u8(v, at + 1) shl 16) or (u8(v, at + 2) shl 8) or u8(v, at + 3)

    private fun highBassRows(): Boolean {
        val h = high ?: return false
        val b = bass ?: return false
        val a = level(GoboultKeys.HIGH, h, -HIGH_BASS_LIMIT, HIGH_BASS_LIMIT)
        return level(GoboultKeys.LOW, b, -HIGH_BASS_LIMIT, HIGH_BASS_LIMIT) || a
    }

    /** `mode, ten gains`; a dynamic equalizer sets the top bit and says how many gains follow. */
    private fun takeEq(v: ByteArray): Boolean {
        val dynamic = u8(v, 0) and 0x80 != 0
        val m = u8(v, 0) and 0x7F
        val gains = if (dynamic && v.size >= 2) {
            (0 until u8(v, 1)).mapNotNull { v.getOrNull(2 + it)?.toInt() }
        } else {
            (1 until minOf(v.size, 11)).map { v[it].toInt() }
        }
        eqMode = m
        eqGains = gains.takeIf { it.size == eqBandsHz.size && it.all { g -> g in -eqRangeDb..eqRangeDb } }
        val i = GoboultJieliEq.MODES.indexOf(m)
        var changed = holdEq(GoboultJieliEq.NAMES.getOrNull(i), eqGains)
        changed = tuneRows() || changed
        return changed
    }

    /** `count, the frequencies, then seven (mode, count gains)`: the curves the earbuds hold. */
    private fun takePresets(v: ByteArray): Boolean {
        if (v.isEmpty()) return false
        val n = u8(v, 0)
        if (n !in 1..16 || v.size < 1 + 2 * n + 7 * (n + 1)) return false
        deviceBands = (0 until n).map { (u8(v, 1 + 2 * it) shl 8) or u8(v, 2 + 2 * it) }
        var at = 1 + 2 * n
        val out = LinkedHashMap<Int, List<Int>>()
        for (i in 0 until 7) {
            out[u8(v, at) and 0x7F] = (1..n).map { v[at + it].toInt() }
            at += 1 + n
        }
        devicePresets = out
        return true
    }

    /** The three knobs, from the bands the earbuds hold; shown only for ten bands. */
    private fun tuneRows(): Boolean {
        val gains = eqGains?.takeIf { it.size == 10 } ?: return listOf(GoboultKeys.TUNE_BASS, GoboultKeys.TUNE_VOCAL, GoboultKeys.TUNE_TREBLE).fold(false) { a, k -> drop(k) || a }
        var changed = false
        for ((key, weights) in TUNES) {
            changed = level(key, GoboultQuickTune.value(gains, weights).roundToInt(), -GoboultQuickTune.LIMIT, GoboultQuickTune.LIMIT) || changed
        }
        return changed
    }

    private fun takeAdv(data: ByteArray): Boolean {
        var changed = false
        for ((type, v) in ltvs(data)) {
            if (type != ADV_NAME) answered["adv $type"] = v
            if (v.isEmpty()) continue
            when (type) {
                ADV_BATTERY -> changed = takeAdvBattery(v) || changed
                ADV_NAME -> changed = text(GoboultKeys.NAME, v.decodeToString(), NAME_CHARS) || changed
                ADV_KEYS -> if (v.size % 3 == 0) {
                    keys = (0 until v.size / 3).map { Triple(u8(v, it * 3), u8(v, it * 3 + 1), u8(v, it * 3 + 2)) }
                    changed = keyRows() || changed
                }
                ADV_LED -> if (v.size % 2 == 0) {
                    for (i in 0 until v.size / 2) {
                        val scene = GoboultKeys.LIGHT_SCENES[u8(v, 2 * i)] ?: continue
                        val code = u8(v, 2 * i + 1)
                        val token = EFFECTS.getOrNull(code) ?: "effect_$code"
                        changed = choice(GoboultKeys.light(scene), token, if (token in EFFECTS) EFFECTS else EFFECTS + token) || changed
                    }
                }
                ADV_MIC -> changed = choice(GoboultKeys.MIC, MICS.getOrNull(u8(v, 0) - 1), MICS) || changed
                ADV_WORK_MODE -> if (u8(v, 0) in 1..2) changed = gameMode(u8(v, 0) == 2) || changed
                ADV_MODES -> if (v.size >= 4) {
                    val mask = i32(v, 0)
                    val list = (0..2).filter { mask and (1 shl it) != 0 }
                    if (list.size >= 2) {
                        selected = list
                        changed = voiceRows() || changed
                    }
                }
            }
        }
        return changed
    }

    /** Left, right and case, each a level with the top bit set while charging; a level of 0 is not shown. */
    private fun takeAdvBattery(v: ByteArray): Boolean {
        var changed = false
        val parts = listOf(Command.BATTERY_LEFT to GoboultKeys.CHARGING_LEFT, Command.BATTERY_RIGHT to GoboultKeys.CHARGING_RIGHT, Command.BATTERY_CASE to GoboultKeys.CHARGING_CASE)
        for ((i, part) in parts.withIndex()) {
            val byte = if (i < v.size) u8(v, i) else continue
            val percent = byte and 0x7F
            if (percent !in 1..100) continue
            advBattery = true
            changed = battery(part.first, percent) || changed
            changed = (if (byte and 0x80 != 0) info(part.second, "charging") else drop(part.second)) || changed
        }
        return changed
    }

    private fun voiceRows(): Boolean {
        val now = voice
        var changed = false
        if (now != null) {
            MODE_NAMES.getOrNull(now.mode)?.let { changed = noise(it) || changed }
            val max = if (now.leftMax > 0) now.leftMax else now.rightMax
            val level = if (now.leftMax > 0) now.leftCur else now.rightCur
            changed = if (now.mode == 1 && max > 0) level(GoboultKeys.ANC_LEVEL, level, 0, max) || changed else drop(GoboultKeys.ANC_LEVEL) || changed
            changed = if (now.mode == 2 && max > 0) level(GoboultKeys.TRANSPARENCY_LEVEL, level, 0, max) || changed else drop(GoboultKeys.TRANSPARENCY_LEVEL) || changed
        }
        val available = voices.map { it.mode }.distinct().mapNotNull { MODE_NAMES.getOrNull(it) }
        if (available.isNotEmpty()) changed = noiseValues(available) || changed
        val chosen = selected
        if (chosen != null && voices.isNotEmpty()) {
            for ((key, m) in MODE_TOGGLES) changed = toggle(key, m in chosen, enabled = m !in chosen || chosen.size > 2) || changed
        }
        return changed
    }

    private fun keyRows(): Boolean {
        var changed = false
        for ((side, action, function) in keys) {
            val sideName = GoboultKeys.SIDES.getOrNull(side - 1) ?: continue
            val press = ACTIONS.getOrNull(action - 1) ?: continue
            val token = FUNCTIONS.entries.firstOrNull { it.value == function }?.key ?: "function_$function"
            val options = FUNCTIONS.keys.toList().let { if (token in it) it else it + token }
            changed = choice(GoboultKeys.key(sideName, press), token, options) || changed
        }
        return changed
    }

    private fun sysBack(mask: Int) {
        reads.add(sysGet(mask))
    }

    private fun advBack() {
        reads.add(advGet(ADV_ALL))
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command == Command.GAME_MODE) {
            if (Command.GAME_MODE !in current.values) return null
            gameMode(value != 0)
            advBack()
            return listOf(advSet(ADV_WORK_MODE, byteArrayOf(if (value != 0) 2 else 1)))
        }
        if (command != Command.ANC_MODE || voice == null) return null
        val name = Command.ANC_MODE.labels[value] ?: return null
        val m = MODE_NAMES.indexOf(name)
        if (m < 0) return null
        val next = voices.firstOrNull { it.mode == m } ?: Voice(m, 0, 0, 0, 0)
        voice = next
        voiceRows()
        sysBack(MASK_CURRENT_VOICE)
        return listOf(sysSet(SYS_CURRENT_VOICE, next.bytes()))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        if (key !in rows) return null
        return when (change) {
            is SettingChange.Toggle -> {
                val m = MODE_TOGGLES[key] ?: return null
                val chosen = selected ?: return null
                val next = if (change.on) (chosen + m).distinct().sorted() else chosen.filter { it != m }
                if (next.size < 2) return null
                selected = next
                voiceRows()
                advBack()
                listOf(advSet(ADV_MODES, u32(next.fold(0L) { acc, mode -> acc or (1L shl mode) })))
            }
            is SettingChange.Level -> changeLevel(key, change.value)
            is SettingChange.Choice -> changeChoice(key, change.option)
            is SettingChange.Press -> press(key)
            is SettingChange.Remove, is SettingChange.Preset -> null
        }
    }

    private fun changeLevel(key: String, value: Int): List<ByteArray>? {
        when (key) {
            GoboultKeys.ANC_LEVEL, GoboultKeys.TRANSPARENCY_LEVEL -> {
                val now = voice ?: return null
                val max = if (now.leftMax > 0) now.leftMax else now.rightMax
                val level = value.coerceIn(0, max)
                val next = now.copy(leftCur = level, rightCur = level)
                voice = next
                voiceRows()
                sysBack(MASK_CURRENT_VOICE)
                return listOf(sysSet(SYS_CURRENT_VOICE, next.bytes()))
            }
            GoboultKeys.VOLUME -> {
                val v = value.coerceIn(0, maxVolume)
                level(key, v, 0, maxVolume)
                sysBack(MASK_VOLUME)
                return listOf(sysSet(SYS_VOLUME, byteArrayOf(v.toByte())))
            }
            GoboultKeys.HIGH, GoboultKeys.LOW -> {
                val v = value.coerceIn(-HIGH_BASS_LIMIT, HIGH_BASS_LIMIT)
                val h = if (key == GoboultKeys.HIGH) v else high ?: return null
                val b = if (key == GoboultKeys.LOW) v else bass ?: return null
                high = h
                bass = b
                highBassRows()
                sysBack(MASK_HIGH_BASS)
                return listOf(sysSet(SYS_HIGH_BASS, u32(b.toLong()) + u32(h.toLong())))
            }
            else -> {
                val weights = TUNES[key] ?: return null
                val gains = eqGains ?: return null
                return customFrames(GoboultQuickTune.turned(gains, weights, value.coerceIn(-GoboultQuickTune.LIMIT, GoboultQuickTune.LIMIT)))
            }
        }
    }

    private fun changeChoice(key: String, option: String): List<ByteArray>? {
        if (key == GoboultKeys.NAME) {
            var name = option.trim().take(NAME_CHARS)
            while (name.encodeToByteArray().size > NAME_BYTES) name = name.dropLast(1)
            if (name.isEmpty()) return null
            text(key, name, NAME_CHARS)
            advBack()
            return listOf(advSet(ADV_NAME, name.encodeToByteArray()))
        }
        if (key == GoboultKeys.MIC) {
            val wire = MICS.indexOf(option) + 1
            if (wire <= 0) return null
            choice(key, option, MICS)
            advBack()
            return listOf(advSet(ADV_MIC, byteArrayOf(wire.toByte())))
        }
        val scene = GoboultKeys.LIGHT_SCENES.entries.firstOrNull { GoboultKeys.light(it.value) == key }
        if (scene != null) {
            val effect = EFFECTS.indexOf(option)
            if (effect < 0) return null
            choice(key, option, EFFECTS)
            advBack()
            return listOf(advSet(ADV_LED, byteArrayOf(scene.key.toByte(), effect.toByte())))
        }
        for ((sideIndex, side) in GoboultKeys.SIDES.withIndex()) {
            for ((actionIndex, press) in ACTIONS.withIndex()) {
                if (GoboultKeys.key(side, press) != key) continue
                val function = FUNCTIONS[option] ?: return null
                choice(key, option, FUNCTIONS.keys.toList())
                advBack()
                return listOf(advSet(ADV_KEYS, byteArrayOf((sideIndex + 1).toByte(), (actionIndex + 1).toByte(), function.toByte())))
            }
        }
        return null
    }

    private fun press(key: String): List<ByteArray>? {
        if (key == GoboultKeys.RESTART) return listOf(frame(REBOOT, byteArrayOf(0)))
        val way = listOf(GoboultKeys.FIND, GoboultKeys.FIND_LEFT, GoboultKeys.FIND_RIGHT).indexOf(key)
        if (way < 0) return null
        val stop = finding == way
        finding = if (stop) -1 else way
        findRows()
        val data = if (stop) byteArrayOf(1, 0, 0, 0, 0, 0) else byteArrayOf(1, 1, 0, SEARCH_SECONDS.toByte(), way.toByte(), 1)
        return listOf(frame(SEARCH, data))
    }

    override fun presetFrames(name: String): List<ByteArray>? {
        val i = GoboultJieliEq.NAMES.indexOf(name)
        if (i < 0 || eqBandsHz.size != 10) return null
        val m = GoboultJieliEq.MODES[i]
        val gains = GoboultJieliEq.GAINS[i]
        eqMode = m
        eqGains = gains
        holdEq(name, gains)
        tuneRows()
        sysBack(MASK_EQ)
        return listOf(eqWrite(m, gains))
    }

    override fun customFrames(gains: List<Int>): List<ByteArray>? {
        if (gains.size != 10 || eqBandsHz.size != 10) return null
        eqMode = GoboultJieliEq.CUSTOM
        eqGains = gains
        holdEq(null, gains)
        tuneRows()
        sysBack(MASK_EQ)
        return listOf(eqWrite(GoboultJieliEq.CUSTOM, gains))
    }

    private fun eqWrite(mode: Int, gains: List<Int>): ByteArray = sysSet(SYS_EQ, byteArrayOf(mode.toByte()) + ByteArray(10) { gains[it].coerceIn(-128, 127).toByte() })

    public companion object {
        /** A reply's token for the conversation: the opcode above the Bluetrum command numbers. */
        public const val JIELI_TOKEN: Int = 0x100

        private const val TARGET_INFO = 0x03
        private const val GET_SYS = 0x07
        private const val SET_SYS = 0x08
        private const val SYS_UPDATE = 0x09
        private const val SEARCH = 0x19
        private const val ADV_SET = 0xC0
        private const val ADV_GET = 0xC1
        private const val ADV_REQUEST = 0xC4
        private const val REBOOT = 0xE7

        private const val PUBLIC = 0xFF
        private const val SYS_BATTERY = 0
        private const val SYS_VOLUME = 1
        private const val SYS_EQ = 4
        private const val SYS_HIGH_BASS = 11
        private const val SYS_EQ_PRESETS = 12
        private const val SYS_CURRENT_VOICE = 13
        private const val SYS_ALL_VOICE = 14

        private const val MASK_BATTERY = 1
        private const val MASK_VOLUME = 2
        private const val MASK_EQ = 0x1010
        private const val MASK_HIGH_BASS = 0x800
        private const val MASK_CURRENT_VOICE = 0x2000
        private const val MASK_ALL_VOICE = 0x4000
        private val MASKS = setOf(MASK_BATTERY, MASK_VOLUME, MASK_EQ, MASK_HIGH_BASS, MASK_CURRENT_VOICE, MASK_ALL_VOICE)

        private const val ADV_BATTERY = 0
        private const val ADV_NAME = 1
        private const val ADV_KEYS = 2
        private const val ADV_LED = 3
        private const val ADV_MIC = 4
        private const val ADV_WORK_MODE = 5
        private const val ADV_MODES = 10
        private const val ADV_ALL = 0xFFFFFFFFL

        private const val TARGET_VOLUME = 1
        private const val TARGET_FIRMWARE = 5
        private const val TARGET_CAPABILITIES = 19

        private const val SEARCH_SECONDS = 60
        private const val HIGH_BASS_LIMIT = 12
        private const val NAME_CHARS = 15   // the app's rename dialog
        private const val NAME_BYTES = 32

        private val MODE_NAMES = listOf("off", "anc", "transparency")
        private val MODE_TOGGLES = linkedMapOf(GoboultKeys.NOISE_CLOSE to 0, GoboultKeys.NOISE_ANC to 1, GoboultKeys.NOISE_TRANSPARENCY to 2)
        private val TUNES = linkedMapOf(GoboultKeys.TUNE_BASS to GoboultQuickTune.BASS, GoboultKeys.TUNE_VOCAL to GoboultQuickTune.VOCAL, GoboultKeys.TUNE_TREBLE to GoboultQuickTune.TREBLE)

        /** The presses by their number: the bundled tables name 1 and 2 (single, double tap); the maker's per-product settings tables (fetched 2026-12-24, 16 of the 17 products whose own
         * table names both agree) add 3 a long press and 4 a triple tap, which PairFree now exposes too. One product's own table (M82-5726F) has the two reversed; PairFree keeps the majority's numbering. */
        private val ACTIONS = listOf("single", "double", "long", "triple")
        private val MICS = listOf("auto", "left", "right")

        /** The light effects by their number (the app's bundled tables). */
        private val EFFECTS = listOf("all_off", "red", "blue", "red_flash", "blue_flash", "fast_flash", "slow_flash")

        /** The button functions of the app's bundled and default tables, by their number; 255 is the noise control toggle. */
        private val FUNCTIONS = linkedMapOf(
            "disabled" to 0, "previous" to 3, "next" to 4, "play_pause" to 5, "answer" to 6, "hang_up" to 7, "call_back" to 8,
            "volume_up" to 9, "volume_down" to 10, "photo" to 11, "assistant" to 12, "game_mode" to 13, "noise" to 255,
        )
    }
}
