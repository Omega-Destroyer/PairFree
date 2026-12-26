package io.github.omegadestroyer.pairfree.protocol.goboult

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.SettingChange

/** The equalizer of Goboult Amp's Bluetrum screens: the ten slider labels, the six presets with their gains and the names by mode number. */
public object GoboultBluetrumEq {
    /** As the app labels its sliders (`LxEarbudsEqFragment`), in the order of the ten bytes. */
    public val BANDS: List<Int> = listOf(8, 31, 62, 125, 250, 500, 1000, 2000, 4000, 16000)

    /** `LxEarbudsEqFragment`'s slider runs over 0..24, which the app shows as -12..+12. */
    public const val RANGE: Int = 12

    /** A custom curve's mode number starts here (`RemoteEqSetting.CUSTOM_START_INDEX`). */
    public const val CUSTOM: Int = 32

    /** The names by mode number (`RemoteEqAdapter.presetEqName`). */
    public val NAMES: List<String> = listOf("Default", "Pop", "Rock", "Jazz", "Classic", "Country")

    /** `PresetEqSetting`'s gains, in the order of [NAMES]; the preset's mode number is its place in the list. */
    public val GAINS: List<List<Int>> = listOf(
        listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        listOf(3, 1, 0, -2, -4, -4, -2, 0, 1, 2),
        listOf(-2, 0, 2, 4, -2, -2, 0, 0, 4, 4),
        listOf(0, 0, 0, 4, 4, 4, 0, 2, 3, 4),
        listOf(0, 8, 8, 4, 0, 0, 0, 0, 2, 2),
        listOf(-2, 0, 0, 2, 2, 0, 0, 0, 4, 4),
    )
}

/**
 * Goboult Amp's Bluetrum earbuds ("lxearbuds": Bluetrum's ABmate library), over the serial service. One information request gives batteries, firmware, name, equalizer, buttons and switches;
 * each write is one command. Never built: factory reset (`24`), clearing the paired devices (`2F`), the power-off timer (`23`, whose zero powers the earbuds off) and firmware update.
 * Not tried on any device.
 */
public class GoboultBluetrum : GoboultStack() {
    override val name: String = "Bluetrum ABmate"

    private val reader = GoboultBluetrumFrame.Reader()
    private var seq = 0
    private var maxPayload = GoboultBluetrumFrame.DEFAULT_PAYLOAD

    private var ancNum = 0
    private var transparencyNum = 0
    private var ancGain: Int? = null
    private var transparencyGain: Int? = null
    private var mode: String? = null

    /** The presets the earbuds list, as (mode number, gains), when they list any. */
    private var listed: List<Pair<Int, List<Int>>> = emptyList()
    private var currentMode: Int? = null

    override val eqRangeDb: Int = GoboultBluetrumEq.RANGE
    override val eqBandsHz: List<Int> = GoboultBluetrumEq.BANDS

    override val eqPresetNames: List<String>
        get() = if (listed.isEmpty()) GoboultBluetrumEq.NAMES else listed.map { nameOf(it.first) }

    override val eqPresetGains: Map<String, List<Double>>
        get() = presets().associate { (m, gains) -> nameOf(m) to gains.map { it.toDouble() } }

    private fun presets(): List<Pair<Int, List<Int>>> = listed.ifEmpty { GoboultBluetrumEq.GAINS.mapIndexed { i, g -> i to g } }

    private fun nameOf(mode: Int): String = when {
        mode >= GoboultBluetrumEq.CUSTOM -> "Custom ${mode - GoboultBluetrumEq.CUSTOM + 1}"
        else -> GoboultBluetrumEq.NAMES.getOrNull(mode) ?: "Mode $mode"
    }

    private fun message(command: Int, payload: ByteArray): List<ByteArray> {
        val frames = GoboultBluetrumFrame.frames(seq, command, payload, maxPayload)
        seq = (seq + frames.size) and 15
        return frames
    }

    private fun message(command: Int, vararg payload: Int): List<ByteArray> = message(command, ByteArray(payload.size) { payload[it].toByte() })

    /** `tag, 0` for each of [tags]: the information request. */
    private fun infoRequest(vararg tags: Int): List<ByteArray> {
        val body = ByteArray(tags.size * 2) { if (it % 2 == 0) tags[it / 2].toByte() else 0 }
        return message(INFO, body)
    }

    /** The app's first question is how large a packet the earbuds take. */
    override fun probe(): ByteArray = infoRequest(TAG_MAX_PACKET).single()

    override fun initial(): List<ByteArray> = infoRequest(*TAGS.toIntArray())

    override fun poll(): List<ByteArray> = infoRequest(TAG_POWER)

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < GoboultBluetrumFrame.HEADER) return false
        if (u8(message, 0) > 15 || u8(message, 2) != GoboultBluetrumFrame.REQUEST) return false
        if (u8(message, 4) != message.size - GoboultBluetrumFrame.HEADER) return false
        val command = u8(message, 1)
        val total = (u8(message, 3) shr 4) + 1
        // A request split over several frames is only ever the information request, the equalizer or the name.
        if (total > 1) return command == INFO || command == EQ || command == NAME
        if (u8(message, 3) != 0) return false
        val d = (GoboultBluetrumFrame.HEADER until message.size).map { u8(message, it) }
        return when (command) {
            INFO -> d.isNotEmpty() && d.size % 2 == 0 && d.chunked(2).all { (it[0] in TAGS || it[0] == TAG_MAX_PACKET) && it[1] == 0 }
            EQ -> d.size == 12 && d[0] == BAND_COUNT && (d[1] < GoboultBluetrumEq.NAMES.size || d[1] >= GoboultBluetrumEq.CUSTOM) &&
                d.drop(2).all { it.toByte().toInt() in -GoboultBluetrumEq.RANGE..GoboultBluetrumEq.RANGE }
            KEY -> d.size == 3 && d[0] in 1..8 && d[1] == 1 && d[2] in FUNCTIONS.values
            WORK_MODE, IN_EAR, AUTO_ANSWER, LED, SPATIAL, FIND, LANGUAGE -> d.size == 1 && d[0] <= 1
            ANC -> d.size == 1 && d[0] <= 2
            ANC_GAIN, TRANSPARENCY_GAIN -> d.size == 1 && d[0] <= MAX_LEVEL
            NAME -> d.size in 1..NAME_BYTES
            else -> false
        }
    }

    override fun feed(bytes: ByteArray): Fed {
        var changed = false
        val answers = ArrayList<Any>()
        for (packet in reader.push(bytes)) {
            try {
                if (packet.type == GoboultBluetrumFrame.RESPONSE) answers.add(packet.command)
                when {
                    packet.command == INFO && packet.type == GoboultBluetrumFrame.RESPONSE ||
                        packet.command == NOTIFY_COMMAND && packet.type == GoboultBluetrumFrame.NOTIFY ->
                        for ((tag, value) in GoboultBluetrumFrame.entries(packet.payload)) changed = take(tag, value) || changed
                    // A change reported under its own number, as `processNotification` takes it.
                    packet.type == GoboultBluetrumFrame.NOTIFY -> changed = take(packet.command, packet.payload) || changed
                }
            } catch (e: Exception) {
                log?.invoke("dropped a packet: ${e.message}")
            }
        }
        return Fed(changed, answers)
    }

    private fun take(tag: Int, v: ByteArray): Boolean {
        if (v.isEmpty()) return false
        if (tag != TAG_NAME) answered["info ${tag.toString(16)}"] = v
        val first = u8(v, 0)
        return when (tag) {
            TAG_MAX_PACKET -> {
                if (first > GoboultBluetrumFrame.HEADER) maxPayload = first - GoboultBluetrumFrame.HEADER
                false
            }
            TAG_POWER -> takePower(v)
            TAG_FIRMWARE -> v.size == 4 && firmware((3 downTo 0).joinToString(".") { u8(v, it).toString() })
            TAG_NAME -> text(GoboultKeys.NAME, v.decodeToString(), NAME_CHARS)
            TAG_EQ -> takeEq(v)
            TAG_KEYS -> takeKeys(v)
            TAG_WORK_MODE -> first <= 1 && gameMode(first == 1)
            TAG_IN_EAR -> first <= 1 && toggle(GoboultKeys.IN_EAR, first == 1)
            TAG_LANGUAGE -> first <= 1 && choice(GoboultKeys.LANGUAGE, LANGUAGES[first], LANGUAGES)
            TAG_AUTO_ANSWER -> first <= 1 && toggle(GoboultKeys.AUTO_ANSWER, first == 1)
            TAG_ANC -> takeAnc(first)
            TAG_LED -> first <= 1 && toggle(GoboultKeys.LED, first == 1)
            TAG_ANC_GAIN -> {
                ancGain = v[0].toInt()
                levelRows()
            }
            TAG_TRANSPARENCY_GAIN -> {
                transparencyGain = v[0].toInt()
                levelRows()
            }
            TAG_ANC_GAIN_NUM -> {
                ancNum = v[0].toInt().coerceIn(0, MAX_LEVEL)
                levelRows()
            }
            TAG_TRANSPARENCY_GAIN_NUM -> {
                transparencyNum = v[0].toInt().coerceIn(0, MAX_LEVEL)
                levelRows()
            }
            TAG_ALL_EQ -> takeList(v)
            TAG_SPATIAL -> first <= 1 && toggle(GoboultKeys.SPATIAL, first == 1)
            else -> false
        }
    }

    /** Left, right and case, each a level with the top bit set while charging; a level of 0 is not shown. */
    private fun takePower(v: ByteArray): Boolean {
        var changed = false
        val parts = listOf(Command.BATTERY_LEFT to GoboultKeys.CHARGING_LEFT, Command.BATTERY_RIGHT to GoboultKeys.CHARGING_RIGHT, Command.BATTERY_CASE to GoboultKeys.CHARGING_CASE)
        for ((i, part) in parts.withIndex()) {
            val byte = if (i < v.size) u8(v, i) else continue
            val percent = byte and 0x7F
            if (percent == 0) continue
            changed = battery(part.first, percent) || changed
            changed = (if (byte and 0x80 != 0) info(part.second, "charging") else drop(part.second)) || changed
        }
        return changed
    }

    private fun takeAnc(value: Int): Boolean {
        val name = listOf("off", "anc", "transparency").getOrNull(value) ?: return false
        mode = name
        val changed = noise(name)
        noiseValues(listOf("off", "anc", "transparency"))
        return levelRows() || changed
    }

    /** The strength slider of the mode in use, as the app's home screen shows it: from 0 to the number of steps the earbuds say. */
    private fun levelRows(): Boolean {
        var changed = false
        val anc = ancGain
        changed = if (mode == "anc" && ancNum > 0 && anc != null) level(GoboultKeys.ANC_LEVEL, anc, 0, ancNum) || changed else drop(GoboultKeys.ANC_LEVEL) || changed
        val through = transparencyGain
        changed = if (mode == "transparency" && transparencyNum > 0 && through != null) {
            level(GoboultKeys.TRANSPARENCY_LEVEL, through, 0, transparencyNum) || changed
        } else {
            drop(GoboultKeys.TRANSPARENCY_LEVEL) || changed
        }
        return changed
    }

    /** `count, mode, gains`: the gains the earbuds play now. */
    private fun takeEq(v: ByteArray): Boolean {
        if (v.size < 3 || v.size != u8(v, 0) + 2) return false
        val m = u8(v, 1)
        currentMode = m
        val gains = if (u8(v, 0) == BAND_COUNT) (2 until v.size).map { v[it].toInt() }.takeIf { list -> list.all { it in -eqRangeDb..eqRangeDb } } else null
        val preset = if (m < GoboultBluetrumEq.CUSTOM) nameOf(m).takeIf { it in eqPresetNames } else null
        return holdEq(preset, gains)
    }

    /** `count, then (mode, count gains) for each preset the earbuds keep`. */
    private fun takeList(v: ByteArray): Boolean {
        if (v.size < 2) return false
        val n = u8(v, 0)
        if (n != BAND_COUNT) return false
        val out = ArrayList<Pair<Int, List<Int>>>()
        var at = 1
        while (at + n + 1 <= v.size) {
            out.add(u8(v, at) to (at + 1..at + n).map { v[it].toInt() })
            at += n + 1
        }
        val changed = out != listed
        listed = out
        if (out.isNotEmpty() && !eqKnown) return holdEq(null, null) || changed
        return changed
    }

    private fun takeKeys(v: ByteArray): Boolean {
        var changed = false
        for ((type, value) in GoboultBluetrumFrame.entries(v)) {
            if (type !in 1..8 || value.size != 1) continue
            val (press, side) = KEY_TYPES[type - 1]
            val code = u8(value, 0)
            val token = FUNCTIONS.entries.firstOrNull { it.value == code }?.key ?: "function_$code"
            val options = FUNCTIONS.keys.toList().let { if (token in it) it else it + token }
            changed = choice(GoboultKeys.key(side, press), token, options) || changed
        }
        return changed
    }

    private fun back(vararg tags: Int) {
        reads.addAll(infoRequest(*tags))
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command == Command.GAME_MODE) {
            if (Command.GAME_MODE !in current.values) return null
            gameMode(value != 0)
            back(TAG_WORK_MODE)
            return message(WORK_MODE, if (value != 0) 1 else 0)
        }
        if (command != Command.ANC_MODE || mode == null) return null
        val name = Command.ANC_MODE.labels[value] ?: return null
        val wire = listOf("off", "anc", "transparency").indexOf(name)
        if (wire < 0) return null
        takeAnc(wire)
        // The app asks for the strength of the mode it just picked.
        when (name) {
            "anc" -> back(TAG_ANC, TAG_ANC_GAIN_NUM, TAG_ANC_GAIN)
            "transparency" -> back(TAG_ANC, TAG_TRANSPARENCY_GAIN_NUM, TAG_TRANSPARENCY_GAIN)
            else -> back(TAG_ANC)
        }
        return message(ANC, wire)
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        if (key !in rows) return null
        return when (change) {
            is SettingChange.Toggle -> {
                val (command, tag) = TOGGLES[key] ?: return null
                toggle(key, change.on)
                back(tag)
                message(command, if (change.on) 1 else 0)
            }
            is SettingChange.Level -> {
                val (command, max, tag) = when (key) {
                    GoboultKeys.ANC_LEVEL -> Triple(ANC_GAIN, ancNum, TAG_ANC_GAIN)
                    GoboultKeys.TRANSPARENCY_LEVEL -> Triple(TRANSPARENCY_GAIN, transparencyNum, TAG_TRANSPARENCY_GAIN)
                    else -> return null
                }
                val v = change.value.coerceIn(0, max)
                if (key == GoboultKeys.ANC_LEVEL) ancGain = v else transparencyGain = v
                levelRows()
                back(tag)
                message(command, v)
            }
            is SettingChange.Choice -> changeChoice(key, change.option)
            is SettingChange.Press -> if (key == GoboultKeys.FIND) {
                finding = !finding
                action(GoboultKeys.FIND, finding)
                message(FIND, if (finding) 1 else 0)
            } else {
                null
            }
            is SettingChange.Remove, is SettingChange.Preset -> null
        }
    }

    private var finding = false

    private fun changeChoice(key: String, option: String): List<ByteArray>? {
        if (key == GoboultKeys.NAME) {
            var name = option.trim().take(NAME_CHARS)
            while (name.encodeToByteArray().size > NAME_BYTES) name = name.dropLast(1)
            if (name.isEmpty()) return null
            text(key, name, NAME_CHARS)
            back(TAG_NAME)
            return message(NAME, name.encodeToByteArray())
        }
        if (key == GoboultKeys.LANGUAGE) {
            val wire = LANGUAGES.indexOf(option).takeIf { it >= 0 } ?: return null
            choice(key, option, LANGUAGES)
            back(TAG_LANGUAGE)
            return message(LANGUAGE, wire)
        }
        val index = KEY_TYPES.indices.firstOrNull { GoboultKeys.key(KEY_TYPES[it].second, KEY_TYPES[it].first) == key } ?: return null
        val code = FUNCTIONS[option] ?: return null
        choice(key, option, FUNCTIONS.keys.toList())
        back(TAG_KEYS)
        return message(KEY, index + 1, 1, code)
    }

    /** The finder row appears once the earbuds have answered at all. */
    internal fun offerFind(): Boolean = if (GoboultKeys.FIND in rows) false else action(GoboultKeys.FIND)

    override fun presetFrames(name: String): List<ByteArray>? {
        val (m, gains) = presets().firstOrNull { nameOf(it.first) == name } ?: return null
        currentMode = m
        holdEq(name.takeIf { m < GoboultBluetrumEq.CUSTOM }, gains)
        back(TAG_EQ)
        return message(EQ, eqFrame(m, gains))
    }

    override fun customFrames(gains: List<Int>): List<ByteArray>? {
        if (gains.size != BAND_COUNT) return null
        // The app writes the curve to the slot in use; PairFree keeps the presets the earbuds hold as they are and uses a custom slot.
        val m = currentMode?.takeIf { it >= GoboultBluetrumEq.CUSTOM }
            ?: listed.firstOrNull { it.first >= GoboultBluetrumEq.CUSTOM }?.first
            ?: GoboultBluetrumEq.CUSTOM
        currentMode = m
        holdEq(null, gains)
        back(TAG_EQ)
        return message(EQ, eqFrame(m, gains))
    }

    private fun eqFrame(mode: Int, gains: List<Int>): ByteArray =
        byteArrayOf(BAND_COUNT.toByte(), mode.toByte()) + ByteArray(BAND_COUNT) { gains[it].coerceIn(-eqRangeDb, eqRangeDb).toByte() }

    private companion object {
        const val EQ = 0x20
        const val KEY = 0x22
        const val WORK_MODE = 0x25
        const val IN_EAR = 0x26
        const val INFO = 0x27
        const val NOTIFY_COMMAND = 0x28
        const val LANGUAGE = 0x29
        const val FIND = 0x2A
        const val AUTO_ANSWER = 0x2B
        const val ANC = 0x2C
        const val NAME = 0x2D
        const val LED = 0x2E
        const val ANC_GAIN = 0x30
        const val TRANSPARENCY_GAIN = 0x31
        const val SPATIAL = 0x32

        const val TAG_POWER = 1
        const val TAG_FIRMWARE = 2
        const val TAG_NAME = 3
        const val TAG_EQ = 4
        const val TAG_KEYS = 5
        const val TAG_WORK_MODE = 8
        const val TAG_IN_EAR = 9
        const val TAG_LANGUAGE = 10
        const val TAG_AUTO_ANSWER = 11
        const val TAG_ANC = 12
        const val TAG_LED = 15
        const val TAG_ANC_GAIN = 17
        const val TAG_TRANSPARENCY_GAIN = 18
        const val TAG_ANC_GAIN_NUM = 19
        const val TAG_TRANSPARENCY_GAIN_NUM = 20
        const val TAG_ALL_EQ = 21
        const val TAG_SPATIAL = 24
        const val TAG_CAPABILITIES = 0xFE
        const val TAG_MAX_PACKET = 0xFF

        val TAGS = listOf(
            TAG_POWER, TAG_FIRMWARE, TAG_NAME, TAG_EQ, TAG_KEYS, TAG_WORK_MODE, TAG_IN_EAR, TAG_LANGUAGE, TAG_AUTO_ANSWER, TAG_ANC, TAG_LED,
            TAG_ANC_GAIN, TAG_TRANSPARENCY_GAIN, TAG_ANC_GAIN_NUM, TAG_TRANSPARENCY_GAIN_NUM, TAG_ALL_EQ, TAG_SPATIAL, TAG_CAPABILITIES,
        )

        const val BAND_COUNT = 10
        const val MAX_LEVEL = 100
        const val NAME_CHARS = 10   // the app's rename dialog
        const val NAME_BYTES = 32

        val LANGUAGES = listOf("english", "chinese")

        val TOGGLES = mapOf(
            GoboultKeys.IN_EAR to (IN_EAR to TAG_IN_EAR),
            GoboultKeys.AUTO_ANSWER to (AUTO_ANSWER to TAG_AUTO_ANSWER),
            GoboultKeys.LED to (LED to TAG_LED),
            GoboultKeys.SPATIAL to (SPATIAL to TAG_SPATIAL),
        )

        /** The key functions in the order of the app's list (`LxEarbudsKeyFunctionFragment`), which is their number. */
        val FUNCTIONS = linkedMapOf(
            "disabled" to 0, "recall" to 1, "assistant" to 2, "previous" to 3, "next" to 4, "volume_up" to 5, "volume_down" to 6,
            "play_pause" to 7, "game_mode" to 8, "noise" to 9,
        )

        /** The key types 1 to 8 as (press, side). */
        val KEY_TYPES = listOf(
            "single" to "left", "single" to "right", "double" to "left", "double" to "right", "triple" to "left", "triple" to "right", "long" to "left", "long" to "right",
        )
    }
}
