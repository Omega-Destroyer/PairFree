package io.github.omegadestroyer.pairfree.protocol.boat

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing

/** The frames of boAt's WuQi models: `08 EE 00 00 00 group command length(2) payload sum` out, `09 FF 00 00 01 ...` back (docs/boat/PROTOCOL.md section 3). */
public object BoatWuqiFrame {
    public fun of(group: Int, command: Int, vararg payload: Int): ByteArray {
        val out = ByteArray(10 + payload.size)
        val head = intArrayOf(0x08, 0xEE, 0, 0, 0, group, command, out.size and 0xFF, out.size shr 8)
        for ((i, b) in head.withIndex()) out[i] = b.toByte()
        for ((i, b) in payload.withIndex()) out[9 + i] = b.toByte()
        out[out.size - 1] = sum(out, out.size - 1).toByte()
        return out
    }

    public fun sum(bytes: ByteArray, end: Int): Int {
        var s = 0
        for (i in 0 until end) s += bytes[i].toInt() and 0xFF
        return s and 0xFF
    }

    /** Cuts the answers out of the stream; [push] gives each whole `09 FF` frame. */
    public class Reader {
        private var buffer = ByteArray(0)

        public fun push(bytes: ByteArray): List<ByteArray> {
            buffer += bytes
            val out = ArrayList<ByteArray>()
            while (buffer.size >= 2) {
                if (buffer[0] != 0x09.toByte() || buffer[1] != 0xFF.toByte()) {
                    buffer = buffer.copyOfRange(1, buffer.size)
                    continue
                }
                if (buffer.size < 9) break
                val length = (buffer[7].toInt() and 0xFF) or ((buffer[8].toInt() and 0xFF) shl 8)
                if (length < 10 || length > 512) {
                    buffer = buffer.copyOfRange(1, buffer.size)
                    continue
                }
                if (buffer.size < length) break
                out.add(buffer.copyOfRange(0, length))
                buffer = buffer.copyOfRange(length, buffer.size)
            }
            return out
        }
    }
}

/**
 * boAt's WuQi models (the app's `WUQI_SDK`, class `doe`): battery, firmware, noise mode, equalizer, buttons, in-ear detection, two devices, spatial audio, Mimi's switch and the codec,
 * over the serial service `00007034-...`. The factory reset (`05 01`) and the Beken firmware commands are never built.
 */
public class BoatWuqiTalk(model: BoatModel?) : BoatTalk(model) {
    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 50L, pollMs = 30_000L)

    private val reader = BoatWuqiFrame.Reader()

    private val trinity = model?.name?.startsWith("Rockerz Trinity") == true
    private val signature = model?.name == "Rockerz 150 Pro"

    /** Nirvana Crystl and Iris switch spatial audio with `02 07`, the others with `02 06`. */
    private val spatialCommand = if (model?.name == "Nirvana Crystl" || model?.name == "Nirvana Iris") 0x07 else 0x06

    /** Earbuds write ten bands twice (left and right); headphones and neckbands eight. */
    private val stereo = !single

    override val eqBandsHz: List<Int> = BoatEq.WUQI_HZ
    override val eqRangeDb: Int = if (trinity) 5 else 8

    private val presets: List<BoatEq.Preset> = when {
        model?.name == "Nirvana Ion" -> BoatEq.WUQI_ION
        model?.name in listOf("Nirvana Ion ANC", "Nirvana Ion ANC Pro", "Nirvana Iris") -> BoatEq.WUQI_ION_ANC
        model?.name == "Rockerz 150 Pro" -> BoatEq.WUQI_150
        trinity -> BoatEq.WUQI_TRINITY
        model?.name == "Rockerz 255 ANC" -> BoatEq.WUQI_255
        else -> BoatEq.WUQI_DEFAULT
    }

    override val eqPresetNames: List<String> get() = presets.map { it.name }
    override val eqPresetGains: Map<String, List<Double>> get() = presets.associate { p -> p.name to p.gains.take(BoatEq.WUQI_HZ.size).map { it.toDouble() } }

    private fun read(group: Int, command: Int) = BoatWuqiFrame.of(group, command)

    override fun start(): List<ByteArray> = buildList {
        add(read(1, BATTERY))
        add(read(1, FIRMWARE))
        add(read(1, EQ))
        add(read(1, BUTTONS))
        add(read(1, IN_EAR))
        if (has("anc")) add(read(1, ANC))
        if (has("multipoint")) add(read(1, MULTIPOINT))
        if (has("spatial")) add(read(1, SPATIAL))
        add(read(1, CODEC))
        if (has("mimi")) add(read(6, MIMI_GET))
    }

    override fun poll(): List<ByteArray> = listOf(read(1, BATTERY))

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 10 || message[0] != 0x08.toByte() || message[1] != 0xEE.toByte()) return false
        if (u8(message, 7) != message.size || u8(message, 8) != 0) return false
        if (BoatWuqiFrame.sum(message, message.size - 1) != u8(message, message.size - 1)) return false
        val group = u8(message, 5)
        val command = u8(message, 6)
        val data = (9 until message.size - 1).map { u8(message, it) }
        return when (group) {
            1 -> data.isEmpty() && command in READS
            2 -> when (command) {
                SET_ANC -> data.size == 1 && data[0] <= 2
                SET_IN_EAR, SET_MULTIPOINT, 0x06, 0x07 -> data.size == 1 && data[0] <= 1
                SET_BUTTON -> data.size == 3 && data[0] <= 1 && data[1] <= 4 && (data[2] <= 10 || data[2] == 0xFF)
                else -> false
            }
            3 -> command == SET_EQ && (data.size == 10 || data.size == 22) && data[1] == 3 && data.drop(2).all { it in 112..128 }
            6 -> (command == MIMI_GET && data.isEmpty()) || (command == MIMI_SET && data.size == 1 && data[0] <= 1)
            else -> false
        }
    }

    override fun answers(sent: ByteArray, got: Any): Boolean = got == (u8(sent, 5) shl 8 or u8(sent, 6))

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = ArrayList<Any>()
        for (frame in reader.push(bytes)) {
            guarded {
                val group = u8(frame, 5)
                val command = u8(frame, 6)
                answers.add(group shl 8 or command)
                answered["${group.toString(16)} ${command.toString(16)}"] = frame
                val data = frame.copyOfRange(9, frame.size - 1)
                changed = take(group, command, data) || changed
            }
        }
        return Fed(changed, answers)
    }

    private fun take(group: Int, command: Int, d: ByteArray): Boolean {
        if (d.isEmpty()) return false
        val last = d[d.size - 1].toInt() and 0xFF
        if (group == 6 && command == MIMI_GET) return toggle(BoatRowsKeys.MIMI, last == 1)
        if (group != 1) return false
        return when (command) {
            BATTERY -> {
                if (single) {
                    battery(Command.BATTERY_LEFT, u8(d, 0))
                } else {
                    if (d.size < 2) return false
                    var c = battery(Command.BATTERY_LEFT, u8(d, 0))
                    c = battery(Command.BATTERY_RIGHT, u8(d, 1)) || c
                    if (d.size >= 3) c = battery(Command.BATTERY_CASE, u8(d, 2)) || c
                    c
                }
            }
            FIRMWARE -> if (d.size >= 4) firmware(version(d)) else false
            ANC -> noise(when (last) { 1 -> "anc"; 2 -> "transparency"; else -> "off" })
            CODEC -> info(BoatRowsKeys.CODEC, when (last) { 1 -> "AAC"; 2 -> "LDAC"; else -> "SBC" })
            IN_EAR -> toggle(BoatRowsKeys.IN_EAR, last != 0)
            MULTIPOINT -> toggle(BoatRowsKeys.MULTIPOINT, last == 1)
            SPATIAL -> if (!signature) toggle(BoatRowsKeys.SPATIAL, last == 1) else false
            EQ -> takeEq(d)
            BUTTONS -> takeButtons(d)
            else -> false
        }
    }

    /** The four bytes as the app writes a version: each byte in hex without its leading zero, joined with dots. */
    private fun version(d: ByteArray): String = (0 until 4).joinToString(".") { u8(d, it).toString(16) }

    private fun takeEq(d: ByteArray): Boolean {
        val count = if (stereo) 10 else 8
        if (d.size < count) return false
        val gains = (0 until 8).map { u8(d, it) - 120 }
        if (gains.any { it < -8 || it > 8 }) return false
        val preset = presets.firstOrNull { it.gains.take(8) == gains }?.name
        return holdEq(preset, gains)
    }

    private fun takeButtons(d: ByteArray): Boolean {
        if (d.size < 3) return false
        val rest = d.copyOfRange(1, d.size)
        val sides = if (d.size <= 10) listOf(rest) else listOf(rest.copyOfRange(0, rest.size / 2), rest.copyOfRange(rest.size / 2 + 1, rest.size))
        var changed = false
        for ((side, pairs) in sides.withIndex()) {
            for (i in 0 until minOf(pairs.size / 2, READ_PRESSES.size)) {
                val enabled = u8(pairs, i * 2) != 0
                val name = FUNCTIONS.entries.firstOrNull { it.value == u8(pairs, i * 2 + 1) }?.key
                val shown = if (!enabled) null else name
                val press = READ_PRESSES[i]
                val options = options(press)
                if (name == null && enabled) continue
                changed = choice(BoatRowsKeys.key(BoatRowsKeys.SIDES[side], press), shown, options) || changed
            }
        }
        return changed
    }

    /** The choices the app lists for each press. */
    private fun options(press: String): List<String> = when {
        press == "long" -> listOf("assistant", "crest_ai")
        trinity -> listOf("volume_up", "volume_down", "previous", "next", "play_pause", "dual_eq", "game_mode", "assistant")
        model?.name == "Nirvana Crystl" -> listOf("volume_up", "volume_down", "previous", "next", "play_pause", "default", "game_mode", "assistant")
        model?.name == "Nirvana Ion" || model?.name == "Nirvana Ion ANC" || model?.name == "Nirvana Ion ANC Pro" || model?.name == "Nirvana Iris" || signature ->
            listOf("volume_up", "volume_down", "previous", "next", "play_pause", "default", "eq_switch", "game_mode", "assistant")
        else -> listOf("volume_up", "volume_down", "previous", "next", "play_pause", "default", "game_mode", "assistant")
    }

    override fun noiseFrames(name: String): List<ByteArray>? {
        val mode = when (name) { "off" -> 0; "anc" -> 1; "transparency" -> 2; else -> return null }
        readBack(read(1, ANC))
        return listOf(BoatWuqiFrame.of(2, SET_ANC, mode))
    }

    override fun write(key: String, value: Any?): List<ByteArray>? {
        val on = if (value == true) 1 else 0
        return when (key) {
            BoatRowsKeys.IN_EAR -> listOf(BoatWuqiFrame.of(2, SET_IN_EAR, on)).also { readBack(read(1, IN_EAR)) }
            BoatRowsKeys.MULTIPOINT -> listOf(BoatWuqiFrame.of(2, SET_MULTIPOINT, on)).also { readBack(read(1, MULTIPOINT)) }
            BoatRowsKeys.SPATIAL -> listOf(BoatWuqiFrame.of(2, spatialCommand, on)).also { readBack(read(1, SPATIAL)) }
            BoatRowsKeys.MIMI -> listOf(BoatWuqiFrame.of(6, MIMI_SET, on)).also { readBack(read(6, MIMI_GET)) }
            else -> buttonFrames(key, value as? String)
        }
    }

    private fun buttonFrames(key: String, option: String?): List<ByteArray>? {
        val code = option?.let { FUNCTIONS[it] } ?: return null
        for ((side, sideName) in BoatRowsKeys.SIDES.withIndex()) {
            for (press in READ_PRESSES) {
                if (BoatRowsKeys.key(sideName, press) != key) continue
                readBack(read(1, BUTTONS))
                return listOf(BoatWuqiFrame.of(2, SET_BUTTON, side, WRITE_PRESS.getValue(press), code))
            }
        }
        return null
    }

    override fun presetFrames(name: String): List<ByteArray>? {
        val preset = presets.firstOrNull { it.name == name } ?: return null
        return listOf(eqFrame(preset.code, preset.gains)).also { readBack(read(1, EQ)) }
    }

    override fun customFrames(gains: List<Int>): List<ByteArray> =
        listOf(eqFrame(if (stereo) CUSTOM_STEREO else CUSTOM_MONO, gains + listOf(0, 0))).also { readBack(read(1, EQ)) }

    /** `03 81 [preset, 3, gains]`: each gain plus 120; earbuds take the ten bands for the left and again for the right. */
    private fun eqFrame(preset: Int, gains: List<Int>): ByteArray {
        val ten = (gains + List(10) { 0 }).take(10).map { it + 120 }
        val data = if (stereo) listOf(preset, 3) + ten + ten else listOf(preset, 3) + ten.take(8)
        return BoatWuqiFrame.of(3, SET_EQ, *data.toIntArray())
    }

    private companion object {
        const val BATTERY = 0x05
        const val FIRMWARE = 0x02
        const val EQ = 0x08
        const val BUTTONS = 0x07
        const val ANC = 0x0C
        const val IN_EAR = 0x09
        const val MULTIPOINT = 0x0A
        const val SPATIAL = 0x0B
        const val CODEC = 0x0F
        val READS = listOf(BATTERY, FIRMWARE, EQ, BUTTONS, ANC, IN_EAR, MULTIPOINT, SPATIAL, CODEC)

        const val SET_BUTTON = 0x01
        const val SET_IN_EAR = 0x04
        const val SET_ANC = 0x05
        const val SET_MULTIPOINT = 0x08
        const val SET_EQ = 0x81
        const val MIMI_GET = 0x00
        const val MIMI_SET = 0x01

        const val CUSTOM_STEREO = 5
        const val CUSTOM_MONO = 6

        val FUNCTIONS = mapOf(
            "volume_up" to 0, "volume_down" to 1, "previous" to 2, "next" to 3, "play_pause" to 4, "assistant" to 5, "noise" to 6,
            "eq_switch" to 7, "dual_eq" to 7, "mic_mute" to 8, "game_mode" to 9, "crest_ai" to 10, "default" to 0xFF,
        )

        /** The order of the presses in the earbuds' answer. */
        val READ_PRESSES = listOf("single", "double", "long", "triple", "quad")

        /** The write's number for each press. */
        val WRITE_PRESS = mapOf("double" to 0, "single" to 1, "long" to 2, "triple" to 3, "quad" to 4)
    }
}
