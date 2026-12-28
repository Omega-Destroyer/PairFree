package io.github.omegadestroyer.pairfree.protocol.hoco

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.qcy.RcspFrame
import io.github.omegadestroyer.pairfree.protocol.qcy.RcspParser

/** HOCO's four device-page presets and its custom slot (docs/hoco/PROTOCOL.md section 6.1): the gains hoco.music 1.3.32 sends for `EqualizerBaseFragment`'s buttons, and the
 * swapped labels and gains of the game headsets' skin (E035, E036). The slider for a user's own curve runs -5..+5; the presets are sent exactly as the app holds them, which can
 * go beyond that. */
public object HocoJieliEq {
    public val BANDS: List<Int> = listOf(30, 60, 120, 250, 500, 1000, 2000, 4000, 8000, 16000)
    public const val RANGE: Int = 5
    public const val CUSTOM: Int = 9

    public val NAMES: List<String> = listOf("Normal", "Bass Boost", "Bass Reduction", "Classic")
    public val GAME_NAMES: List<String> = listOf("Music", "Game", "Bass Boost", "Bass Reduction")
    public val MODES: List<Int> = listOf(0, 1, 2, 3)

    private val GAINS_0: List<Int> = listOf(0, 8, 8, 4, 0, 0, 0, 0, 2, 2)
    private val GAINS_1: List<Int> = listOf(3, 1, 0, -2, -4, -4, -2, 0, 1, 2)
    private val GAINS_2: List<Int> = listOf(-2, 0, 2, 4, -2, -2, 0, 0, 4, 4)
    private val GAINS_3: List<Int> = listOf(0, 0, 0, 4, 4, 4, 0, 2, 3, 4)

    /** Mode 0 and 1 swap gains on the game headsets' skin; 2 and 3 stay (section 6.1's table). */
    public val GAINS: List<List<Int>> = listOf(GAINS_0, GAINS_1, GAINS_2, GAINS_3)
    public val GAME_GAINS: List<List<Int>> = listOf(GAINS_1, GAINS_0, GAINS_2, GAINS_3)
}

/**
 * HOCO's JieLi earbuds, over RCSP on the serial service (docs/hoco/PROTOCOL.md section 4): the target information, the public system information (battery, equalizer, noise
 * mode) and the settings attributes (name, buttons, product id). Never built: factory reset (`FF FD F5 01`, `FF F6 FA`), the restart the app sends after a rename (offered here
 * only as its own confirmed action), OTA and the screen case's frames. Choosing which of the earbuds' stored sleep sounds plays, and the microphone and game-mode writes the
 * app itself makes without a screen, are not built either (docs/hoco/PROTOCOL.md section 4, 6). Not tried on any device.
 */
public class HocoJieli : HocoStack() {
    override val name: String = "JieLi RCSP"

    private val parser = RcspParser()
    private var sn = 0

    private var seenTarget = false
    private var currentVid: Int? = null
    private var currentPid: Int? = null
    override val product: HocoProduct? get() = currentVid?.let { vid -> currentPid?.let { pid -> HocoProducts.byIds(vid, pid) } }

    private val isSleepModel: Boolean get() = "sleep" in (product?.flags.orEmpty())
    private val isGameSkin: Boolean get() = "game_skin" in (product?.flags.orEmpty())
    private val hidesNoise: Boolean get() = "hidden_noise_jieli" in (product?.flags.orEmpty())
    private val noTransparent: Boolean get() = "no_transparent" in (product?.flags.orEmpty())
    private val noRename: Boolean get() = "no_rename" in (product?.flags.orEmpty())

    private var voice: Voice? = null
    private var voices: List<Voice> = emptyList()
    private var keys: List<Triple<Int, Int, Int>> = emptyList()
    private var eqMode: Int? = null
    private var eqGains: List<Int>? = null
    private var findingWay = -1

    private var wearOn: Boolean? = null
    private var sleepMode: Int? = null
    private var sleepTimerMin: Int? = null
    private var sleepPlaying: Boolean? = null

    /** JieLi's `VoiceMode`: the mode (0 off, 1 noise cancelling, 2 transparency) with each ear's largest and current level. HOCO hides the level slider on every model (section 4), so
     * only [mode] and whether a level is known at all matter here. */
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

    override val eqRangeDb: Int = HocoJieliEq.RANGE
    override val eqBandsHz: List<Int> = HocoJieliEq.BANDS
    override val eqPresetNames: List<String> get() = if (isGameSkin) HocoJieliEq.GAME_NAMES else HocoJieliEq.NAMES

    override val eqPresetGains: Map<String, List<Double>>
        get() {
            val gains = if (isGameSkin) HocoJieliEq.GAME_GAINS else HocoJieliEq.GAINS
            return eqPresetNames.indices.associate { i -> eqPresetNames[i] to gains[i].map { it.toDouble() } }
        }

    private fun frame(opcode: Int, payload: ByteArray): ByteArray = RcspFrame(command = true, wantsAnswer = true, opcode = opcode, sn = sn.also { sn = (sn + 1) and 0xFF }, payload = payload).bytes()

    private fun sysGet(mask: Int): ByteArray = frame(GET_SYS, byteArrayOf(PUBLIC.toByte()) + u32(mask.toLong()))

    private fun sysSet(type: Int, value: ByteArray): ByteArray = frame(SET_SYS, byteArrayOf(PUBLIC.toByte()) + RcspFrame.ltv(type, value))

    private fun advGet(mask: Long): ByteArray = frame(ADV_GET, u32(mask))

    private fun advSet(type: Int, value: ByteArray): ByteArray = frame(ADV_SET, RcspFrame.ltv(type, value))

    private fun vendor(vararg bytes: Int): ByteArray = frame(VENDOR, byteArrayOf(PUBLIC.toByte()) + ByteArray(bytes.size) { bytes[it].toByte() })

    private fun u32(v: Long): ByteArray = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

    override fun probe(): ByteArray = frame(TARGET_INFO, byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0))

    override fun initial(): List<ByteArray> = listOf(
        sysGet(MASK_EQ), sysGet(MASK_CURRENT_VOICE), sysGet(MASK_ALL_VOICE), advGet(ADV_ALL),
        vendor(0xFD, 0xF6, 0x00), vendor(0xF6, 0xF3, 0x01), vendor(0xF6, 0xF2, 0xFF), vendor(0xF6, 0xF5, 0x01),
    )

    override fun poll(): List<ByteArray> = listOf(advGet(1L))

    override fun allowed(message: ByteArray): Boolean {
        val f = RcspParser().feed(message).singleOrNull() ?: return false
        // An answer to a command of the earbuds: a success status with its sequence number.
        if (!f.command) return f.status == 0 && f.payload.isEmpty()
        val d = f.payload.map { it.toInt() and 0xFF }
        return when (f.opcode) {
            TARGET_INFO -> d == listOf(255, 255, 255, 255, 0)
            GET_SYS -> d.size == 5 && d[0] == PUBLIC && (d[1] shl 24 or (d[2] shl 16) or (d[3] shl 8) or d[4]) in MASKS
            SET_SYS -> d.size >= 3 && d[0] == PUBLIC && sysAllowed(f.payload.copyOfRange(1, f.payload.size))
            ADV_GET -> d.size == 4 && (d == listOf(255, 255, 255, 255) || d == listOf(0, 0, 0, 1))
            ADV_SET -> advAllowed(f.payload)
            SEARCH -> d == listOf(1, 0, 0, 0, 0, 0) || d.size == 6 && d[0] == 1 && d[1] == 1 && d[2] == 0 && d[3] == SEARCH_SECONDS && d[4] in 0..2 && d[5] == 1
            VENDOR -> d.size >= 1 && d[0] == PUBLIC
            REBOOT -> d == listOf(0)
            else -> false
        }
    }

    private fun sysAllowed(data: ByteArray): Boolean {
        val entries = ltvs(data)
        if (entries.size != 1) return false
        val (type, v) = entries[0]
        return when (type) {
            SYS_EQ -> v.size == 11 && u8(v, 0) <= HocoJieliEq.CUSTOM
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
                        VENDOR -> changed = takeVendor(f.payload) || changed
                    }
                    continue
                }
                answers.add(JIELI_TOKEN + f.opcode)
                if (f.status != 0) continue
                when (f.opcode) {
                    TARGET_INFO -> changed = takeTarget(f.payload) || changed
                    GET_SYS -> changed = takeSys(f.payload) || changed
                    ADV_GET -> changed = takeAdv(f.payload) || changed
                    VENDOR -> changed = takeVendor(f.payload) || changed
                }
            } catch (e: Exception) {
                log?.invoke("dropped a frame: ${e.message}")
            }
        }
        return Fed(changed, answers)
    }

    private fun takeTarget(data: ByteArray): Boolean {
        val changed = !seenTarget
        seenTarget = true
        answered["target"] = byteArrayOf()
        return findRows() || changed
    }

    private fun findRows(): Boolean {
        var changed = action(HocoKeys.FIND, findingWay == 0)
        changed = action(HocoKeys.FIND_LEFT, findingWay == 1) || changed
        return action(HocoKeys.FIND_RIGHT, findingWay == 2) || changed
    }

    /** `function, attributes`: the public system information. */
    private fun takeSys(data: ByteArray): Boolean {
        if (data.size < 2 || u8(data, 0) != PUBLIC) return false
        var changed = false
        for ((type, v) in ltvs(data.copyOfRange(1, data.size))) {
            answered["sys $type"] = v
            when (type) {
                SYS_EQ -> if (v.isNotEmpty()) changed = takeEq(v) || changed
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

    /** `mode, ten gains`; a dynamic equalizer sets the top bit and says how many gains follow (not used by any HOCO model the server lists, but read the same way as GOBOULT's). */
    private fun takeEq(v: ByteArray): Boolean {
        val dynamic = u8(v, 0) and 0x80 != 0
        val m = u8(v, 0) and 0x7F
        val gains = if (dynamic && v.size >= 2) {
            (0 until u8(v, 1)).mapNotNull { v.getOrNull(2 + it)?.toInt() }
        } else {
            (1 until minOf(v.size, 11)).map { v[it].toInt() }
        }
        eqMode = m
        eqGains = gains.takeIf { it.size == eqBandsHz.size }
        val i = HocoJieliEq.MODES.indexOf(m)
        return holdEq(eqPresetNames.getOrNull(i), eqGains)
    }

    private fun voiceRows(): Boolean {
        if (hidesNoise) {
            val changed = dropValue(Command.ANC_MODE)
            return noiseValues(emptyList()) || changed
        }
        var changed = false
        val now = voice
        if (now != null) {
            MODE_NAMES.getOrNull(now.mode)?.let { changed = noise(it) || changed }
        }
        val available = voices.map { it.mode }.distinct().mapNotNull { MODE_NAMES.getOrNull(it) }.let {
            if (noTransparent) it - "transparency" else it
        }
        changed = noiseValues(available) || changed
        return changed
    }

    private fun keyRows(): Boolean {
        var changed = false
        val functions = FUNCTIONS(isSleepModel)
        val presses = if (isSleepModel) HocoKeys.PRESSES - "single" else HocoKeys.PRESSES
        for ((side, press, function) in keys) {
            val sideName = HocoKeys.SIDES.getOrNull(side - 1) ?: continue
            val pressName = PRESSES_WIRE.getOrNull(press - 1) ?: continue
            if (pressName !in presses) continue
            val token = functions.entries.firstOrNull { it.value == function }?.key ?: "function_$function"
            val options = functions.keys.toList().let { if (token in it) it else it + token }
            changed = choice(HocoKeys.key(sideName, pressName), token, options) || changed
        }
        return changed
    }

    private fun takeAdv(data: ByteArray): Boolean {
        val entries = ltvs(data)
        var changed = false
        // The product id (attribute 6) decides whether some rows of the other attributes show at all (section 7's hide rules), so it is read first
        // regardless of where it sits in this answer.
        for ((type, v) in entries) {
            if (type == ADV_IDS && v.size >= 6) {
                currentVid = (u8(v, 0) shl 8) or u8(v, 1)
                currentPid = (u8(v, 4) shl 8) or u8(v, 5)
            }
        }
        for ((type, v) in entries) {
            if (type != ADV_NAME) answered["adv $type"] = v
            if (v.isEmpty()) continue
            when (type) {
                ADV_BATTERY -> changed = takeAdvBattery(v) || changed
                ADV_NAME -> changed = (if (noRename) drop(HocoKeys.NAME) else text(HocoKeys.NAME, v.decodeToString(), NAME_CHARS)) || changed
                ADV_KEYS -> if (v.size % 3 == 0) {
                    keys = (0 until v.size / 3).map { Triple(u8(v, it * 3), u8(v, it * 3 + 1), u8(v, it * 3 + 2)) }
                    changed = keyRows() || changed
                }
                ADV_IDS -> changed = keyRows() || voiceRows() || changed
            }
        }
        return changed
    }

    /** Left, right and case, each a level with the top bit set while charging; a level of 0 is not shown. */
    private fun takeAdvBattery(v: ByteArray): Boolean {
        var changed = false
        val parts = listOf(Command.BATTERY_LEFT to HocoKeys.CHARGING_LEFT, Command.BATTERY_RIGHT to HocoKeys.CHARGING_RIGHT, Command.BATTERY_CASE to HocoKeys.CHARGING_CASE)
        for ((i, part) in parts.withIndex()) {
            val byte = if (i < v.size) u8(v, i) else continue
            val percent = byte and 0x7F
            if (percent !in 1..100) continue
            changed = battery(part.first, percent) || changed
            changed = (if (byte and 0x80 != 0) info(part.second, "charging") else drop(part.second)) || changed
        }
        return changed
    }

    /** The vendor (`FF`) opcode's own little sub-protocol for wear detection and sleep (docs/hoco/PROTOCOL.md section 4): every reply starts with the same `FF` marker the app's own
     * requests carry. */
    private fun takeVendor(v: ByteArray): Boolean {
        if (v.size < 2 || u8(v, 0) != PUBLIC) return false
        val b = v.copyOfRange(1, v.size)
        if (b.size < 3) return false
        var changed = false
        when {
            u8(b, 0) == 0xFD && u8(b, 1) == 0xF6 -> {
                val value = b.getOrNull(2)?.toInt()?.and(0xFF)
                if (value == 1 || value == 2) {
                    wearOn = value == 2
                    changed = toggle(HocoKeys.WEAR_DETECTION, wearOn == true) || changed
                }
            }
            u8(b, 0) == 0xF6 && u8(b, 1) == 0xF3 -> {
                val value = b.getOrNull(2)?.toInt()?.and(0xFF)
                if (value in 0..2) {
                    sleepMode = value
                    changed = choice(HocoKeys.SLEEP_MODE, SLEEP_MODES[value!!], SLEEP_MODES) || changed
                }
            }
            u8(b, 0) == 0xF6 && u8(b, 1) == 0xF2 -> {
                val subtype = b.getOrNull(2)?.toInt()?.and(0xFF)
                if (subtype == 0xFC && b.size >= 5) {
                    sleepTimerMin = (u8(b, 3) shl 8) or u8(b, 4)
                    changed = level(HocoKeys.SLEEP_TIMER, sleepTimerMin!!, 0, SLEEP_TIMER_MAX) || changed
                } else if (subtype == 0xFD && b.size >= 4 && u8(b, 3) == 0) {
                    sleepTimerMin = 0
                    changed = level(HocoKeys.SLEEP_TIMER, 0, 0, SLEEP_TIMER_MAX) || changed
                }
            }
            u8(b, 0) == 0xF6 && u8(b, 1) == 0xF5 -> {
                val value = b.getOrNull(2)?.toInt()?.and(0xFF)
                if (value == 0 || value == 1) {
                    sleepPlaying = value == 0
                    changed = toggle(HocoKeys.SLEEP_PLAYING, sleepPlaying == true) || changed
                }
            }
        }
        return changed
    }

    private fun advBack() {
        reads.add(advGet(ADV_ALL))
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || hidesNoise) return null
        val name = Command.ANC_MODE.labels[value] ?: return null
        val m = MODE_NAMES.indexOf(name)
        if (m < 0) return null
        val known = voices.firstOrNull { it.mode == m }
        val max = known?.leftMax?.takeIf { it > 0 } ?: known?.rightMax ?: 0
        // The app sets both ears' current level to 90% of the largest while turning a mode on (i98.setAncModelById); off keeps the levels at 0.
        val nowLevel = if (m == 0) 0 else max * 9 / 10
        val next = Voice(m, max, max, nowLevel, nowLevel)
        voice = next
        voiceRows()
        reads.add(sysGet(MASK_CURRENT_VOICE))
        return listOf(sysSet(SYS_CURRENT_VOICE, next.bytes()))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        if (key !in rows) return null
        return when (change) {
            is SettingChange.Toggle -> when (key) {
                HocoKeys.WEAR_DETECTION -> {
                    wearOn = change.on
                    toggle(key, change.on)
                    reads.add(vendor(0xFD, 0xF6, 0x00))
                    listOf(vendor(0xFD, 0xF6, if (change.on) 0x02 else 0x01))
                }
                HocoKeys.SLEEP_PLAYING -> {
                    sleepPlaying = change.on
                    toggle(key, change.on)
                    reads.add(vendor(0xF6, 0xF5, 0x01))
                    listOf(vendor(0xF6, 0xF9, if (change.on) 0x00 else 0x01))
                }
                else -> null
            }
            is SettingChange.Level -> changeLevel(key, change.value)
            is SettingChange.Choice -> changeChoice(key, change.option)
            is SettingChange.Press -> press(key)
            is SettingChange.Remove, is SettingChange.Preset -> null
        }
    }

    private fun changeLevel(key: String, value: Int): List<ByteArray>? {
        if (key != HocoKeys.SLEEP_TIMER) return null
        val minutes = value.coerceIn(0, SLEEP_TIMER_MAX)
        sleepTimerMin = minutes
        level(key, minutes, 0, SLEEP_TIMER_MAX)
        reads.add(vendor(0xF6, 0xF2, 0xFF))
        return listOf(vendor(0xF6, 0xF2, 0xFC, (minutes shr 8) and 0xFF, minutes and 0xFF))
    }

    private fun changeChoice(key: String, option: String): List<ByteArray>? {
        if (key == HocoKeys.NAME) {
            var name = option.trim().take(NAME_CHARS)
            while (name.encodeToByteArray().size > NAME_BYTES) name = name.dropLast(1)
            if (name.isEmpty()) return null
            text(key, name, NAME_CHARS)
            advBack()
            return listOf(advSet(ADV_NAME, name.encodeToByteArray()))
        }
        if (key == HocoKeys.SLEEP_MODE) {
            val wire = SLEEP_MODES.indexOf(option)
            if (wire < 0) return null
            sleepMode = wire
            choice(key, option, SLEEP_MODES)
            reads.add(vendor(0xF6, 0xF3, 0x01))
            return listOf(vendor(0xF6, 0xF4, wire))
        }
        for (sideName in HocoKeys.SIDES) {
            for (pressName in HocoKeys.PRESSES) {
                if (HocoKeys.key(sideName, pressName) != key) continue
                val function = FUNCTIONS(isSleepModel)[option] ?: return null
                choice(key, option, FUNCTIONS(isSleepModel).keys.toList())
                advBack()
                val side = HocoKeys.SIDES.indexOf(sideName) + 1
                val press = PRESSES_WIRE.indexOf(pressName) + 1
                return listOf(advSet(ADV_KEYS, byteArrayOf(side.toByte(), press.toByte(), function.toByte())))
            }
        }
        return null
    }

    private fun press(key: String): List<ByteArray>? {
        if (key == HocoKeys.RESTART) return listOf(frame(REBOOT, byteArrayOf(0)))
        val way = listOf(HocoKeys.FIND, HocoKeys.FIND_LEFT, HocoKeys.FIND_RIGHT).indexOf(key)
        if (way < 0) return null
        val stop = findingWay == way
        findingWay = if (stop) -1 else way
        findRows()
        val data = if (stop) byteArrayOf(1, 0, 0, 0, 0, 0) else byteArrayOf(1, 1, 0, SEARCH_SECONDS.toByte(), way.toByte(), 1)
        return listOf(frame(SEARCH, data))
    }

    override fun presetFrames(name: String): List<ByteArray>? {
        val i = eqPresetNames.indexOf(name)
        if (i < 0) return null
        val m = HocoJieliEq.MODES[i]
        val gains = (if (isGameSkin) HocoJieliEq.GAME_GAINS else HocoJieliEq.GAINS)[i]
        eqMode = m
        eqGains = gains
        holdEq(name, gains)
        reads.add(sysGet(MASK_EQ))
        return listOf(eqWrite(m, gains))
    }

    override fun customFrames(gains: List<Int>): List<ByteArray>? {
        if (gains.size != 10) return null
        eqMode = HocoJieliEq.CUSTOM
        eqGains = gains
        holdEq(null, gains)
        reads.add(sysGet(MASK_EQ))
        return listOf(eqWrite(HocoJieliEq.CUSTOM, gains))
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
        private const val VENDOR = 0xFF
        private const val REBOOT = 0xE7

        private const val PUBLIC = 0xFF
        private const val SYS_EQ = 4
        private const val SYS_CURRENT_VOICE = 13
        private const val SYS_ALL_VOICE = 14

        private const val MASK_EQ = 0x10
        private const val MASK_CURRENT_VOICE = 0x2000
        private const val MASK_ALL_VOICE = 0x4000
        private val MASKS = setOf(MASK_EQ, MASK_CURRENT_VOICE, MASK_ALL_VOICE)

        private const val ADV_BATTERY = 0
        private const val ADV_NAME = 1
        private const val ADV_KEYS = 2
        private const val ADV_IDS = 6
        private const val ADV_ALL = 0xFFFFFFFFL

        private const val SEARCH_SECONDS = 60
        private const val NAME_CHARS = 15
        private const val NAME_BYTES = 32
        private const val SLEEP_TIMER_MAX = 120

        private val MODE_NAMES = listOf("off", "anc", "transparency")
        private val SLEEP_MODES = listOf("off", "light", "deep")

        /** JieLi's press numbers 1-4, in HOCO's own order (section 4.1). */
        private val PRESSES_WIRE = listOf("single", "double", "triple", "long")

        /** The button functions of the app's picker list (section 4.1), by their number; 255 (12 on sleep models) is the noise control toggle, 14 the sleep models' own sleep-mode shortcut. */
        private fun FUNCTIONS(sleepModel: Boolean): Map<String, Int> {
            val base = linkedMapOf(
                "disabled" to 0, "assistant" to 2, "previous" to 3, "next" to 4, "play_pause" to 5, "volume_up" to 9, "volume_down" to 10,
                "noise" to if (sleepModel) 12 else 255,
            )
            if (sleepModel) base["sleep"] = 14
            return base
        }
    }
}
