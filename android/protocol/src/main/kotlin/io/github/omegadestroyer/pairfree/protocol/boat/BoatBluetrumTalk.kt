package io.github.omegadestroyer.pairfree.protocol.boat

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import kotlin.math.roundToInt

/** Bluetrum's ABmate frames as boAt's app builds them: `sequence, command, type, fragment, length, payload` (docs/boat/PROTOCOL.md section 5). */
public object BoatBluetrumFrame {
    public const val REQUEST: Int = 1
    public const val RESPONSE: Int = 2
    public const val NOTIFY: Int = 3

    /** A request with the sequence number [seq]; the payloads PairFree sends fit one frame. */
    public fun of(seq: Int, command: Int, payload: ByteArray): ByteArray =
        byteArrayOf((seq and 15).toByte(), command.toByte(), REQUEST.toByte(), 0, payload.size.toByte()) + payload

    public class Packet(public val command: Int, public val type: Int, public val payload: ByteArray)

    /** Cuts frames out of the stream and puts fragments together. */
    public class Reader {
        private fun u8(bytes: ByteArray, at: Int): Int = bytes[at].toInt() and 0xFF

        private companion object {
            const val FAST_PAIR_DEVICE = 3
            const val FAST_PAIR_BATTERY = 3
            const val DEVICE_INFO_COMMAND = 0x27
            const val POWER_TAG = 1
        }

        private var buffer = ByteArray(0)
        private val parts = HashMap<Int, ByteArray>()

        public fun push(bytes: ByteArray): List<Packet> {
            buffer += bytes
            val out = ArrayList<Packet>()
            while (buffer.size >= 4) {
                // Google Fast Pair's message stream on the same channel: group, code, length (two bytes). A frame of Bluetrum's own
                // has its type (1 to 3) in the third byte, never 0. Of these only the battery (group 3, code 3) is read.
                if (u8(buffer, 0) == FAST_PAIR_DEVICE && u8(buffer, 2) == 0) {
                    val length = u8(buffer, 3)
                    if (buffer.size < 4 + length) break
                    if (u8(buffer, 1) == FAST_PAIR_BATTERY) {
                        val data = buffer.copyOfRange(4, 4 + length)
                        out.add(Packet(DEVICE_INFO_COMMAND, RESPONSE, byteArrayOf(POWER_TAG.toByte(), length.toByte()) + data))
                    }
                    buffer = buffer.copyOfRange(4 + length, buffer.size)
                    continue
                }
                if (buffer.size < 5) break
                val type = buffer[2].toInt() and 0xFF
                if (type !in REQUEST..NOTIFY) {
                    buffer = buffer.copyOfRange(1, buffer.size)
                    continue
                }
                val length = buffer[4].toInt() and 0xFF
                if (buffer.size < 5 + length) break
                val command = buffer[1].toInt() and 0xFF
                val count = ((buffer[3].toInt() and 0xF0) shr 4) + 1
                val index = buffer[3].toInt() and 0x0F
                val data = buffer.copyOfRange(5, 5 + length)
                buffer = buffer.copyOfRange(5 + length, buffer.size)
                val key = command shl 8 or type
                val held = if (index == 0) data else (parts[key] ?: continue) + data
                if (index + 1 < count) {
                    parts[key] = held
                } else {
                    parts.remove(key)
                    out.add(Packet(command, type, held))
                }
            }
            return out
        }
    }

    /** `tag, length, value` entries. */
    public fun entries(payload: ByteArray): List<Pair<Int, ByteArray>> {
        val out = ArrayList<Pair<Int, ByteArray>>()
        var at = 0
        while (at + 2 <= payload.size) {
            val length = payload[at + 1].toInt() and 0xFF
            if (at + 2 + length > payload.size) break
            out.add((payload[at].toInt() and 0xFF) to payload.copyOfRange(at + 2, at + 2 + length))
            at += 2 + length
        }
        return out
    }
}

/**
 * boAt's Bluetrum models (the app's `BLUETRUM_SDK`, Bluetrum's ABmate library): one request for the device's information, then batteries, firmware, noise mode, equalizer, buttons, in-ear
 * detection, game mode, two devices and spatial audio, over the serial service (or Bluetrum's own serial UUID). The factory reset (`24`), clearing the pairing list (`2F`) and firmware
 * update are never built. Not tried on any device.
 */
public class BoatBluetrumTalk(model: BoatModel?) : BoatTalk(model) {
    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 60L, pollMs = 60_000L)

    private val reader = BoatBluetrumFrame.Reader()
    private var seq = 0

    /**
     * Airdopes Stride, as its owner tried it (pull request #557): it answers on Fast Pair's channel and did not take a write followed by a read, and
     * its rows are offered before it has reported them. No other model is treated so.
     */
    private val stride = model?.name == "Airdopes Stride"

    override val eqBandsHz: List<Int> = BoatEq.BLUETRUM_HZ
    override val eqRangeDb: Int = 6
    private val presets = BoatEq.bluetrumPresets(model?.name)

    /** Airdopes Clip and ProClip hold a user's curve in steps of -2 to 2, three of the screen's to one of theirs. */
    private val narrow = model?.name in BoatEq.BLUETRUM_CLIPS
    override val eqPresetNames: List<String> get() = presets.map { it.name }
    override val eqPresetGains: Map<String, List<Double>> get() = presets.associate { p -> p.name to p.gains.map { it.toDouble() } }

    private fun message(command: Int, vararg payload: Int): ByteArray =
        BoatBluetrumFrame.of(seq++, command, ByteArray(payload.size) { payload[it].toByte() })

    private fun infoRequest(): ByteArray = message(DEVICE_INFO, *TAGS.flatMap { listOf(it, 0) }.toIntArray())

    private fun offerDefaultKeys() {
        for ((press, side) in KEY_TYPES) {
            val key = BoatRowsKeys.key(side, press)
            val options = buttonOptions("bluetrum", side, press) ?: continue
            choice(key, null, options)
        }
    }

    override fun start(): List<ByteArray> {
        if (stride) {
            presets.firstOrNull()?.let { holdEq(it.name, it.gains) }
            offerDefaultKeys()
            toggle(BoatRowsKeys.GAME, false)
            toggle(BoatRowsKeys.SPATIAL, false)
        }
        return listOf(infoRequest())
    }

    override fun poll(): List<ByteArray> = listOf(message(DEVICE_INFO, TAG_POWER, 0))

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 5 || u8(message, 2) != BoatBluetrumFrame.REQUEST || u8(message, 3) != 0 || u8(message, 4) != message.size - 5) return false
        val d = (5 until message.size).map { u8(message, it) }
        return when (u8(message, 1)) {
            DEVICE_INFO -> d.size % 2 == 0 && d.chunked(2).all { it[0] in TAGS && it[1] == 0 }
            EQ -> d.size == 12 && d[0] == 10 && (d[1] == CUSTOM || d[1] in presets.indices)
            KEY -> d.size == 3 && d[0] in 1..8 && d[1] == 1 && d[2] <= 11
            WORK_MODE, IN_EAR, SPATIAL -> d.size == 1 && d[0] <= 1
            MULTIPOINT -> d.size == 3 && d[0] == 1 && d[1] == 1 && d[2] <= 1
            ANC -> d.size == 3 && d[1] == 1 && (d[0] == 1 && d[2] <= 5 || d[0] == 2 && d[2] in LEVELS.values)
            else -> false
        }
    }

    override fun answers(sent: ByteArray, got: Any): Boolean =
        got == u8(sent, 1) || stride && (got == DEVICE_INFO || got == NOTIFY_COMMAND)

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = ArrayList<Any>()
        for (packet in reader.push(bytes)) {
            guarded {
                if (packet.type == BoatBluetrumFrame.RESPONSE) answers.add(packet.command)
                val information = packet.command == DEVICE_INFO && packet.type == BoatBluetrumFrame.RESPONSE ||
                    packet.command == NOTIFY_COMMAND && packet.type == BoatBluetrumFrame.NOTIFY
                if (information) {
                    for ((tag, value) in BoatBluetrumFrame.entries(packet.payload)) {
                        answered[tag.toString(16)] = value
                        changed = take(tag, value) || changed
                    }
                }
            }
        }
        return Fed(changed, answers)
    }

    private fun take(tag: Int, v: ByteArray): Boolean {
        if (v.isEmpty()) return false
        val first = u8(v, 0)
        return when (tag) {
            TAG_POWER -> {
                var c = false
                if (single) {
                    c = battery(Command.BATTERY_LEFT, first and 0x7F)
                } else {
                    if (v.size < 3) return false
                    for ((i, command) in listOf(Command.BATTERY_LEFT, Command.BATTERY_RIGHT, Command.BATTERY_CASE).withIndex()) {
                        if (u8(v, i) and 0x7F != 0) c = battery(command, u8(v, i) and 0x7F) || c
                    }
                }
                c
            }
            TAG_FIRMWARE -> firmware((0 until v.size).joinToString(".") { u8(v, it).toString() })
            TAG_EQ -> takeEq(v)
            TAG_KEYS -> takeKeys(v)
            TAG_WORK_MODE -> toggle(BoatRowsKeys.GAME, first == 1)
            TAG_IN_EAR -> toggle(BoatRowsKeys.IN_EAR, first == 1)
            TAG_ANC -> takeAnc(first)
            TAG_ANC_LEVEL -> takeLevel(first)
            TAG_SPATIAL -> toggle(BoatRowsKeys.SPATIAL, first != 0)
            TAG_MULTIPOINT -> toggle(BoatRowsKeys.MULTIPOINT, first == 1)
            else -> false
        }
    }

    /** `bands, mode, gains`: the modes 0 to 6 are the presets, 32 and above the user's own curve. */
    private fun takeEq(v: ByteArray): Boolean {
        if (v.size < 2) return false
        val mode = u8(v, 1)
        val gains = if (v.size >= 12) (2 until 12).map { v[it].toInt() } else null
        if (mode < presets.size) return holdEq(presets[mode].name, presets[mode].gains)
        val shown = if (narrow) gains?.map { (it * NARROW_STEP).coerceIn(-6, 6) } else gains
        return holdEq(null, shown?.takeIf { list -> list.all { it in -6..6 } })
    }

    /** The app's screen shows profiles by what its server says a product has; PairFree shows them where the code names one, or where the earbuds report a profile. */
    private var profiles = model?.name == "Nirvana Eutopia 2 ANC"

    /** The app shows its three strengths for these two products only. */
    private val strengths = model == null || model.name == "Airdopes Prime 700 ANC" || model.name == "Airdopes Prime 702 ANC"

    private fun takeAnc(mode: Int): Boolean {
        var changed = noise(when (mode) { 0 -> "off"; 2 -> "transparency"; else -> "anc" })
        if (mode in 3..5 && !strengths) profiles = true
        if (profiles && (mode == 1 || mode in 3..5)) {
            changed = choice(BoatRowsKeys.ANC_PROFILE, PROFILE_OF[mode], PROFILES.keys.toList()) || changed
        }
        return changed
    }

    private fun takeLevel(value: Int): Boolean {
        val name = LEVELS.entries.firstOrNull { it.value == value }?.key ?: return false
        return strengths && has("anc") && choice(BoatRowsKeys.ANC_STRENGTH, name, LEVELS.keys.toList())
    }

    private fun takeKeys(v: ByteArray): Boolean {
        var changed = false
        for ((type, value) in BoatBluetrumFrame.entries(v)) {
            if (type !in 1..8 || value.size != 1) continue
            val (press, side) = KEY_TYPES[type - 1]
            val options = buttonOptions("bluetrum", side, press) ?: continue
            val code = u8(value, 0)
            val spatialIsRecall = code == FUNCTIONS.getValue("recall") && "spatial" in options && model?.name in BoatButtons.RECALL_IS_SPATIAL
            val name = when {
                spatialIsRecall -> "spatial"
                code == FUNCTIONS.getValue("spatial") && "dual_eq" in options -> "dual_eq"
                else -> FUNCTIONS.entries.firstOrNull { it.value == code }?.key ?: continue
            }
            changed = choice(BoatRowsKeys.key(side, press), name, options) || changed
        }
        return changed
    }

    override fun noiseFrames(name: String): List<ByteArray>? {
        val mode = when (name) { "off" -> 0; "anc" -> 1; "transparency" -> 2; else -> return null }
        readBack(message(DEVICE_INFO, TAG_ANC, 0))
        return listOf(message(ANC, 1, 1, mode))
    }

    override fun write(key: String, value: Any?): List<ByteArray>? {
        val on = if (value == true) 1 else 0
        fun back(tag: Int) {
            if (!stride) readBack(message(DEVICE_INFO, tag, 0))
        }
        return when (key) {
            BoatRowsKeys.ANC_STRENGTH -> {
                val level = LEVELS[value] ?: return null
                listOf(message(ANC, 2, 1, level)).also { back(TAG_ANC_LEVEL) }
            }
            BoatRowsKeys.ANC_PROFILE -> {
                val mode = PROFILES[value] ?: return null
                listOf(message(ANC, 1, 1, mode)).also { back(TAG_ANC) }
            }
            BoatRowsKeys.GAME -> listOf(message(WORK_MODE, on)).also { back(TAG_WORK_MODE) }
            BoatRowsKeys.IN_EAR -> listOf(message(IN_EAR, on)).also { back(TAG_IN_EAR) }
            BoatRowsKeys.MULTIPOINT -> listOf(message(MULTIPOINT, 1, 1, on)).also { back(TAG_MULTIPOINT) }
            BoatRowsKeys.SPATIAL -> listOf(message(SPATIAL, on)).also { back(TAG_SPATIAL) }
            else -> {
                val option = value as? String ?: return null
                val code = if (option == "spatial" && model?.name in BoatButtons.RECALL_IS_SPATIAL) FUNCTIONS.getValue("recall") else FUNCTIONS[option] ?: return null
                val type = KEY_TYPES.indices.firstOrNull { BoatRowsKeys.key(KEY_TYPES[it].second, KEY_TYPES[it].first) == key } ?: return null
                listOf(message(KEY, type + 1, 1, code)).also { back(TAG_KEYS) }
            }
        }
    }

    override fun presetFrames(name: String): List<ByteArray>? {
        val index = presets.indexOfFirst { it.name == name }
        if (index < 0) return null
        if (!stride) readBack(message(DEVICE_INFO, TAG_EQ, 0))
        return listOf(message(EQ, 10, index, *presets[index].gains.toIntArray()))
    }

    override fun customFrames(gains: List<Int>): List<ByteArray> {
        if (!stride) readBack(message(DEVICE_INFO, TAG_EQ, 0))
        val wire = if (narrow) gains.map { (it / NARROW_STEP.toDouble()).roundToInt().coerceIn(-2, 2) } else gains
        return listOf(message(EQ, 10, CUSTOM, *wire.toIntArray()))
    }

    private companion object {
        const val EQ = 0x20
        const val NARROW_STEP = 3
        const val KEY = 0x22
        const val WORK_MODE = 0x25
        const val IN_EAR = 0x26
        const val DEVICE_INFO = 0x27
        const val NOTIFY_COMMAND = 0x28
        const val SPATIAL = 0x32
        const val MULTIPOINT = 0x33
        const val ANC = 0x35
        const val CUSTOM = 32

        const val TAG_POWER = 1
        const val TAG_FIRMWARE = 2
        const val TAG_EQ = 4
        const val TAG_KEYS = 5
        const val TAG_WORK_MODE = 8
        const val TAG_IN_EAR = 9
        const val TAG_ANC = 12
        const val TAG_ANC_LEVEL = 17
        const val TAG_SPATIAL = 24
        const val TAG_MULTIPOINT = 25

        val TAGS = listOf(TAG_POWER, TAG_FIRMWARE, TAG_EQ, TAG_KEYS, TAG_WORK_MODE, TAG_IN_EAR, TAG_ANC, TAG_ANC_LEVEL, TAG_SPATIAL, TAG_MULTIPOINT)

        val FUNCTIONS = mapOf(
            "disabled" to 0, "recall" to 1, "assistant" to 2, "previous" to 3, "next" to 4, "volume_up" to 5, "volume_down" to 6, "play_pause" to 7,
            "game_mode" to 8, "noise" to 9, "spatial" to 10, "dual_eq" to 10, "quick_switch" to 11,
        )

        /** The key types 1 to 8 as (press, side). */
        val KEY_TYPES = listOf(
            "single" to "left", "single" to "right", "double" to "left", "double" to "right", "triple" to "left", "triple" to "right", "long" to "left", "long" to "right",
        )

        val PROFILES = linkedMapOf("noisy" to 1, "commute" to 3, "indoor" to 4, "adaptive" to 5)
        val PROFILE_OF = mapOf(1 to "noisy", 3 to "commute", 4 to "indoor", 5 to "adaptive")

        /** The app's three strengths and the bytes it sends for them. */
        val LEVELS = linkedMapOf("low" to 0, "mid" to 2, "high" to 4)
    }
}
