package io.github.omegadestroyer.pairfree.protocol.hoco

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.SettingChange

/** The equalizer of HOCO's device page, as the Bluetrum screens send it (docs/hoco/PROTOCOL.md section 6.1): the same ten bands and four preset curves the JieLi screen uses
 * (`bt_eq_normal`'s vector matches [HocoJieliEq]'s mode 0 exactly), with the custom slot at mode 32 instead of 9. There is no live product id on this chip (section 2.1), so the
 * game headsets' swapped labels cannot be told apart here (data/completeness.json, hoco-bluetrum-product-id): every Bluetrum model gets the plain names. */
public object HocoBluetrumEq {
    public val BANDS: List<Int> = HocoJieliEq.BANDS
    public const val RANGE: Int = HocoJieliEq.RANGE
    public const val CUSTOM: Int = 32
    public val NAMES: List<String> = HocoJieliEq.NAMES
    public val MODES: List<Int> = HocoJieliEq.MODES
    public val GAINS: List<List<Int>> = HocoJieliEq.GAINS
}

/**
 * HOCO's Bluetrum earbuds (ABmate), over the serial service: one information request gives battery, firmware, name, equalizer and buttons; each write is one command. HOCO's
 * own screens reach only a part of what the chip's SDK offers (docs/hoco/PROTOCOL.md section 5): no noise level slider (shown only on a product HOCO's list does not have), no
 * in-ear, auto-answer, light, language, spatial or multipoint control (their request classes exist but nothing in the app ever builds one), no game-mode switch of its own
 * (only as a button function). Never built: factory reset (`24`), clearing the paired devices (`2F`) and firmware update. Not tried on any device.
 */
public class HocoBluetrum : HocoStack() {
    override val name: String = "Bluetrum ABmate"

    private val reader = HocoBluetrumFrame.Reader()
    private var seq = 0
    private var maxPayload = HocoBluetrumFrame.DEFAULT_PAYLOAD

    private var mode: String? = null
    private var currentMode: Int? = null
    private var finding = false

    override val eqRangeDb: Int = HocoBluetrumEq.RANGE
    override val eqBandsHz: List<Int> = HocoBluetrumEq.BANDS
    override val eqPresetNames: List<String> get() = HocoBluetrumEq.NAMES
    override val eqPresetGains: Map<String, List<Double>>
        get() = HocoBluetrumEq.NAMES.indices.associate { i -> HocoBluetrumEq.NAMES[i] to HocoBluetrumEq.GAINS[i].map { it.toDouble() } }

    private fun nameOf(wireMode: Int): String = if (wireMode >= HocoBluetrumEq.CUSTOM) "Custom" else HocoBluetrumEq.NAMES.getOrNull(wireMode) ?: "Mode $wireMode"

    private fun message(command: Int, payload: ByteArray): List<ByteArray> {
        val frames = HocoBluetrumFrame.frames(seq, command, payload, maxPayload)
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

    /** The app requests tags 1 to 24 and the capability tag on opening (section 5); HOCO's own screens use only a part of them. */
    override fun initial(): List<ByteArray> = infoRequest(*(1..24).toList().toIntArray(), TAG_CAPABILITIES)

    override fun poll(): List<ByteArray> = infoRequest(TAG_POWER)

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < HocoBluetrumFrame.HEADER) return false
        if (u8(message, 0) > 15 || u8(message, 2) != HocoBluetrumFrame.REQUEST) return false
        if (u8(message, 4) != message.size - HocoBluetrumFrame.HEADER) return false
        val command = u8(message, 1)
        val total = (u8(message, 3) shr 4) + 1
        // A request split over several frames is only ever the information request, the equalizer or the name.
        if (total > 1) return command == INFO || command == EQ || command == NAME
        if (u8(message, 3) != 0) return false
        val d = (HocoBluetrumFrame.HEADER until message.size).map { u8(message, it) }
        return when (command) {
            INFO -> d.isNotEmpty() && d.size % 2 == 0 && d.chunked(2).all { it[1] == 0 }
            EQ -> d.size == 12 && d[0] == BAND_COUNT && (d[1] < HocoBluetrumEq.NAMES.size || d[1] >= HocoBluetrumEq.CUSTOM) &&
                d.drop(2).all { it.toByte().toInt() in -128..127 }
            KEY -> d.size == 3 && d[0] in 1..8 && d[1] == 1 && d[2] in FUNCTIONS.values
            FIND -> d.size == 1 && d[0] <= 5
            ANC -> d.size == 1 && d[0] <= 2
            NAME -> d.size in 1..NAME_BYTES
            else -> false
        }
    }

    override fun feed(bytes: ByteArray): Fed {
        var changed = false
        val answers = ArrayList<Any>()
        for (packet in reader.push(bytes)) {
            try {
                if (packet.type == HocoBluetrumFrame.RESPONSE) answers.add(packet.command)
                val information = packet.command == INFO && packet.type == HocoBluetrumFrame.RESPONSE ||
                    packet.command == NOTIFY_COMMAND && packet.type == HocoBluetrumFrame.NOTIFY
                if (information) {
                    for ((tag, value) in HocoBluetrumFrame.entries(packet.payload)) changed = take(tag, value) || changed
                } else if (packet.type == HocoBluetrumFrame.NOTIFY) {
                    // A change reported under its own command number.
                    changed = take(packet.command, packet.payload) || changed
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
                if (first > HocoBluetrumFrame.HEADER) maxPayload = first - HocoBluetrumFrame.HEADER
                false
            }
            TAG_POWER -> takePower(v)
            TAG_FIRMWARE -> v.size == 4 && firmware((3 downTo 0).joinToString(".") { u8(v, it).toString() })
            TAG_NAME -> text(HocoKeys.NAME, v.decodeToString(), NAME_CHARS)
            TAG_EQ -> takeEq(v)
            TAG_KEYS -> takeKeys(v)
            TAG_ANC -> takeAnc(first)
            else -> false
        }
    }

    /** Left, right and case, each a level with the top bit set while charging; a level of 0 is not shown. */
    private fun takePower(v: ByteArray): Boolean {
        var changed = false
        val parts = listOf(Command.BATTERY_LEFT to HocoKeys.CHARGING_LEFT, Command.BATTERY_RIGHT to HocoKeys.CHARGING_RIGHT, Command.BATTERY_CASE to HocoKeys.CHARGING_CASE)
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
        return noiseValues(listOf("off", "anc", "transparency")) || changed
    }

    /** `count, mode, gains`: the gains the earbuds play now. */
    private fun takeEq(v: ByteArray): Boolean {
        if (v.size < 3 || v.size != u8(v, 0) + 2) return false
        val m = u8(v, 1)
        currentMode = m
        val gains = if (u8(v, 0) == BAND_COUNT) (2 until v.size).map { v[it].toInt() } else null
        val preset = if (m < HocoBluetrumEq.CUSTOM) nameOf(m).takeIf { it in eqPresetNames } else null
        return holdEq(preset, gains)
    }

    private fun takeKeys(v: ByteArray): Boolean {
        var changed = false
        for ((type, value) in HocoBluetrumFrame.entries(v)) {
            if (type !in 1..8 || value.size != 1) continue
            val (press, side) = KEY_TYPES[type - 1]
            val code = u8(value, 0)
            val token = FUNCTIONS.entries.firstOrNull { it.value == code }?.key ?: "function_$code"
            val options = FUNCTIONS.keys.toList().let { if (token in it) it else it + token }
            changed = choice(HocoKeys.key(side, press), token, options) || changed
        }
        return changed
    }

    private fun back(vararg tags: Int) {
        reads.addAll(infoRequest(*tags))
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || mode == null) return null
        val name = Command.ANC_MODE.labels[value] ?: return null
        val wire = listOf("off", "anc", "transparency").indexOf(name)
        if (wire < 0) return null
        takeAnc(wire)
        back(TAG_ANC)
        return message(ANC, wire)
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        if (key !in rows) return null
        return when (change) {
            is SettingChange.Choice -> changeChoice(key, change.option)
            is SettingChange.Press -> if (key == HocoKeys.FIND) {
                finding = !finding
                action(HocoKeys.FIND, finding)
                message(FIND, if (finding) 1 else 0)
            } else {
                null
            }
            else -> null
        }
    }

    private fun changeChoice(key: String, option: String): List<ByteArray>? {
        if (key == HocoKeys.NAME) {
            var name = option.trim().take(NAME_CHARS)
            while (name.encodeToByteArray().size > NAME_BYTES) name = name.dropLast(1)
            if (name.isEmpty()) return null
            text(key, name, NAME_CHARS)
            back(TAG_NAME)
            return message(NAME, name.encodeToByteArray())
        }
        val index = KEY_TYPES.indices.firstOrNull { HocoKeys.key(KEY_TYPES[it].second, KEY_TYPES[it].first) == key } ?: return null
        val code = FUNCTIONS[option] ?: return null
        choice(key, option, FUNCTIONS.keys.toList())
        back(TAG_KEYS)
        return message(KEY, index + 1, 1, code)
    }

    /** The finder row appears once the earbuds have answered at all. */
    internal fun offerFind(): Boolean = if (HocoKeys.FIND in rows) false else action(HocoKeys.FIND)

    override fun presetFrames(name: String): List<ByteArray>? {
        val i = HocoBluetrumEq.NAMES.indexOf(name)
        if (i < 0) return null
        val m = HocoBluetrumEq.MODES[i]
        val gains = HocoBluetrumEq.GAINS[i]
        currentMode = m
        holdEq(name, gains)
        back(TAG_EQ)
        return message(EQ, eqFrame(m, gains))
    }

    override fun customFrames(gains: List<Int>): List<ByteArray>? {
        if (gains.size != BAND_COUNT) return null
        currentMode = HocoBluetrumEq.CUSTOM
        holdEq(null, gains)
        back(TAG_EQ)
        return message(EQ, eqFrame(HocoBluetrumEq.CUSTOM, gains))
    }

    private fun eqFrame(mode: Int, gains: List<Int>): ByteArray =
        byteArrayOf(BAND_COUNT.toByte(), mode.toByte()) + ByteArray(BAND_COUNT) { gains[it].coerceIn(-eqRangeDb, eqRangeDb).toByte() }

    private companion object {
        const val EQ = 0x20
        const val KEY = 0x22
        const val INFO = 0x27
        const val NOTIFY_COMMAND = 0x28
        const val FIND = 0x2A
        const val ANC = 0x2C
        const val NAME = 0x2D

        const val TAG_POWER = 1
        const val TAG_FIRMWARE = 2
        const val TAG_NAME = 3
        const val TAG_EQ = 4
        const val TAG_KEYS = 5
        const val TAG_ANC = 12
        const val TAG_CAPABILITIES = 0xFE
        const val TAG_MAX_PACKET = 0xFF

        const val BAND_COUNT = 10
        const val NAME_CHARS = 10   // the app's rename dialog
        const val NAME_BYTES = 32

        /** The key functions by their number (`nk8.getKeyFunctionList`); 9 (noise control) has no row on HOCO's true-wireless screen (section 5). */
        val FUNCTIONS = linkedMapOf(
            "disabled" to 0, "recall" to 1, "assistant" to 2, "previous" to 3, "next" to 4, "volume_up" to 5, "volume_down" to 6,
            "play_pause" to 7, "game_mode" to 8,
        )

        /** The key types 1 to 8 as (press, side). */
        val KEY_TYPES = listOf(
            "single" to "left", "single" to "right", "double" to "left", "double" to "right", "triple" to "left", "triple" to "right", "long" to "left", "long" to "right",
        )
    }
}
