package io.github.omegadestroyer.pairfree.protocol.boat

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.skullcandy.Aes128
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BesTota
import kotlin.random.Random

/** The command frames inside the channel: `08 63 length(2) command [arguments]` out; the answers carry two bytes before the command (docs/boat/PROTOCOL.md section 4). */
public object BoatBesFrame {
    public fun of(command: Int, vararg args: Int): ByteArray {
        val n = 1 + args.size
        val out = ByteArray(4 + n)
        out[0] = 0x08
        out[1] = 0x63
        out[2] = (n and 0xFF).toByte()
        out[3] = (n shr 8).toByte()
        out[4] = command.toByte()
        for ((i, a) in args.withIndex()) out[5 + i] = a.toByte()
        return out
    }

    /** True for the handshake's own messages, which go out unencrypted. */
    public fun isHandshake(message: ByteArray): Boolean =
        message.size >= 2 && message[1].toInt() == 0x10 && (message[0].toInt() == 0x01 || message[0].toInt() == 0x03)

    /** The command and the data of a decrypted answer: the app looks for the frame behind four bytes. Null when there is none. */
    public fun parse(plain: ByteArray): Pair<Int, ByteArray>? {
        for (at in intArrayOf(4, 0)) {
            if (plain.size < at + 7 || plain[at] != 0x08.toByte() || plain[at + 1] != 0x63.toByte()) continue
            val length = (plain[at + 2].toInt() and 0xFF) or ((plain[at + 3].toInt() and 0xFF) shl 8)
            val end = if (length >= 3 && at + 4 + length <= plain.size) at + 4 + length else plain.size
            return (plain[at + 6].toInt() and 0xFF) to plain.copyOfRange(at + 7, maxOf(at + 7, end))
        }
        return null
    }
}

/**
 * boAt's BES models (the app's `BES_SDK`, classes `x70`, `jt1` and `m70`): the serial service `66666666-...`, BES's TOTA handshake and AES layer ([BesTota], whose key is agreed afresh on
 * each connection), then batteries, noise mode, equalizer, buttons, in-ear detection, two devices, Dolby, spatial audio, head tracking, game mode, Mimi's switch and the firmware version.
 * Factory reset (command `02`) is never built. Not tried on any device.
 */
public class BoatBesTalk(model: BoatModel?, random: Random = Random.Default) : BoatTalk(model) {
    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 80L, pollMs = 30_000L)

    private val hostBuffer = BesTota.newBuffer(random)
    private val reader = BesTota.Reader()
    private var key: ByteArray? = null

    /** True once the earbuds have accepted the key. */
    public var secured: Boolean = false
        private set

    /** True when the earbuds refused the handshake. */
    public var refused: Boolean = false
        private set

    private val ivy = model?.name == "Nirvana Ivy Pro"
    private val zenith = model?.name == "Nirvana Zenith Pro"

    /** The product's own model string (command `11`): the app offers other button choices to the Gemini firmwares of the Ivy Pro and Zenith Pro. */
    public var productString: String? = null
        private set

    private val listName: String?
        get() {
            val gemini = ivy && productString.equals("IH6PRO GEMINI", ignoreCase = true) || zenith && productString.equals("NirvanaZPro Gemini", ignoreCase = true)
            return if (gemini) "${model?.name} (Gemini)" else model?.name
        }

    override val eqBandsHz: List<Int> = BoatEq.SEVEN_HZ
    private val presets: List<BoatEq.Indexed> = BoatEq.besPresets(model?.name)
    override val eqPresetNames: List<String> get() = presets.map { it.name }

    override fun start(): List<ByteArray> = listOf(BesTota.hello(hostBuffer))

    /** The reads that follow the handshake, only what the product's flags ask for. */
    private fun opening(): List<ByteArray> = buildList {
        add(BoatBesFrame.of(MODEL_STRING))
        add(BoatBesFrame.of(CODEC, 1))
        add(BoatBesFrame.of(BATTERY, 1))
        if (!single) {
            add(BoatBesFrame.of(BATTERY, 2))
            add(BoatBesFrame.of(BATTERY, 3))
        }
        if (has("anc")) add(BoatBesFrame.of(ANC, 1))
        add(BoatBesFrame.of(EQ, 5))
        add(BoatBesFrame.of(BUTTON_MAP))
        add(BoatBesFrame.of(IN_EAR, 0))
        if (has("multipoint")) add(BoatBesFrame.of(MULTIPOINT, 0))
        if (has("dolby")) add(BoatBesFrame.of(DOLBY, 1))
        if (has("spatial")) add(BoatBesFrame.of(SPATIAL, 1))
        if (has("spatialmode")) add(BoatBesFrame.of(SPATIAL_MODE, 1))
        if (has("ceva")) add(BoatBesFrame.of(CEVA, 1))
        if (has("head")) add(BoatBesFrame.of(HEAD_GET, 0))
        if (has("game")) add(BoatBesFrame.of(GAME, 0xFF))
        if (has("mimi")) add(BoatBesFrame.of(MIMI, 1))
    }

    override fun poll(): List<ByteArray> = if (!secured) emptyList() else buildList {
        add(BoatBesFrame.of(BATTERY, 1))
        if (!single) {
            add(BoatBesFrame.of(BATTERY, 2))
            add(BoatBesFrame.of(BATTERY, 3))
        }
    }

    override fun allowed(message: ByteArray): Boolean {
        val p = message
        if (BoatBesFrame.isHandshake(p)) return p.size >= 5
        if (!secured || p.size < 5 || p[0].toInt() != 0x08 || p[1].toInt() != 0x63 || u8(p, 2) != p.size - 4 || u8(p, 3) != 0) return false
        val a = (5 until p.size).map { u8(p, it) }
        return when (u8(p, 4)) {
            MODEL_STRING, BUTTON_MAP -> a.isEmpty()
            BATTERY -> a.size == 1 && a[0] in 1..3
            CODEC -> a == listOf(1)
            ANC -> a == listOf(1) || a.size == 2 && a[0] == 2 && a[1] in listOf(1, 2, 3, 4, 5, 6, 7)
            EQ -> a == listOf(5) || a.size == 2 && a[0] == 2 && a[1] in 1..2 || a.size == 2 && a[0] == 3 && a[1] in 1..6 || a.size == 8 && a[0] == 4 && a.drop(1).all { it <= 10 }
            BUTTON_SET -> a.size == 3 && a[0] in 1..2 && a[1] in 1..6 && a[2] in 0..16
            IN_EAR -> a == listOf(0) || a.size == 2 && a[0] == 0 && a[1] <= 1
            MULTIPOINT -> a == listOf(0) || a.size == 2 && a[0] == 0 && a[1] <= 1
            DOLBY -> a == listOf(1) || a.size == 2 && a[0] in 2..3 && a[1] in 1..2
            SPATIAL, CEVA -> a == listOf(1) || a.size == 2 && a[0] == 2 && a[1] in 1..2
            SPATIAL_MODE -> a == listOf(1) || a.size == 2 && a[0] == 2 && a[1] <= 2
            MIMI -> a == listOf(1) || a.size == 2 && a[0] == 2 && a[1] in 1..2
            GAME -> a.size == 1 && (a[0] <= 1 || a[0] == 0xFF)
            HEAD_OFF, HEAD_ON, RECENTER -> a.isEmpty()
            HEAD_GET -> a == listOf(0)
            else -> false
        }
    }

    override fun bytes(message: ByteArray): ByteArray =
        if (BoatBesFrame.isHandshake(message)) BesTota.plainWire(message) else BesTota.secureWire(key ?: error("no key"), message)

    override fun answers(sent: ByteArray, got: Any): Boolean =
        if (BoatBesFrame.isHandshake(sent)) got == HANDSHAKE else got == u8(sent, 4)

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = ArrayList<Any>()
        for (payload in reader.feed(bytes)) {
            guarded {
                if (!secured) {
                    if (handshake(payload)) answers.add(HANDSHAKE)
                } else {
                    val k = key ?: return@guarded
                    if (payload.isEmpty() || payload.size % 16 != 0) return@guarded
                    val plain = Aes128.cbcDecrypt(k, BesTota.IV, payload)
                    val (command, data) = BoatBesFrame.parse(plain) ?: return@guarded
                    answers.add(command)
                    answered[command.toString(16)] = data
                    changed = take(command, data) || changed
                }
            }
        }
        return Fed(changed, answers)
    }

    /** One handshake message: true when it is one the session answers. */
    private fun handshake(payload: ByteArray): Boolean {
        BesTota.theirBuffer(payload)?.let { theirs ->
            val h = BesTota.hashOf(hostBuffer, theirs)
            key = BesTota.keyOf(h)
            outbox.add(BesTota.confirm(h))
            return true
        }
        if (BesTota.isHandshake(payload) && payload[0].toInt() == 0x00) {
            if (BesTota.accepted(payload)) {
                secured = true
                outbox.addAll(opening())
            } else {
                refused = true
            }
            return true
        }
        return false
    }

    private fun take(command: Int, d: ByteArray): Boolean {
        if (d.isEmpty()) return false
        val first = u8(d, 0)
        return when (command) {
            BATTERY -> {
                if (d.size < 2) return false
                // the app takes 10 off what these three neckbands report
                val percent = if (model?.name in LOW_BATTERY_BY_TEN) maxOf(0, u8(d, 1) - 10) else u8(d, 1)
                when (first) {
                    1 -> battery(Command.BATTERY_LEFT, percent)
                    2 -> battery(Command.BATTERY_RIGHT, percent)
                    3 -> battery(Command.BATTERY_CASE, percent)
                    else -> false
                }
            }
            MODEL_STRING -> takeModelString(d)
            CODEC -> d.size >= 2 && codec(u8(d, 1))
            ANC -> takeNoise(first)
            EQ -> takeEq(d)
            BUTTON_MAP -> takeButtons(d)
            IN_EAR -> first == 0 && d.size >= 4 && toggle(BoatRowsKeys.IN_EAR, u8(d, 1) == 1 && u8(d, 3) == 1)
            MULTIPOINT -> first == 1 && d.size >= 2 && toggle(BoatRowsKeys.MULTIPOINT, u8(d, 1) == 1)
            DOLBY -> takeDolby(d)
            SPATIAL -> first in 1..2 && toggle(BoatRowsKeys.SPATIAL, first == 1)
            CEVA -> first in 1..2 && toggle(BoatRowsKeys.CEVA, first == 1)
            SPATIAL_MODE -> first <= 2 && choice(BoatRowsKeys.SPATIAL_MODE, SPATIAL_MODES[first], SPATIAL_MODES)
            MIMI -> first == 1 && d.size >= 2 && toggle(BoatRowsKeys.MIMI, u8(d, 1) == 1)
            GAME -> first <= 1 && toggle(BoatRowsKeys.GAME, first == 1)
            HEAD_GET -> {
                if (first > 1) return false
                var c = toggle(BoatRowsKeys.HEAD_TRACKING, first == 1)
                c = action(BoatRowsKeys.RECENTER) || c
                c
            }
            else -> false
        }
    }

    private fun codec(code: Int): Boolean {
        val name = when (code) { 1 -> "AAC"; 2 -> "SBC"; 4 -> "LDAC"; else -> return false }
        return info(BoatRowsKeys.CODEC, name)
    }

    /** A two-byte length and the text. */
    private fun takeModelString(d: ByteArray): Boolean {
        if (d.size < 3) return false
        val n = u8(d, 0) or (u8(d, 1) shl 8)
        if (n < 1 || 2 + n > d.size) return false
        val text = d.copyOfRange(2, 2 + n).decodeToString().trim { it <= ' ' || it == '\u0000' }
        if (text.isEmpty() || !text.all { it in ' '..'~' }) return false
        productString = text
        return false
    }

    private fun takeNoise(byte: Int): Boolean {
        val name = when (byte) {
            1, 5, 6, 7 -> "anc"
            2 -> "transparency"
            else -> "off"
        }
        var changed = noise(name)
        if ((ivy || zenith) && byte in 5..7) changed = choice(BoatRowsKeys.ANC_STRENGTH, STRENGTHS[byte - 5], STRENGTHS) || changed
        return changed
    }

    /** `state, preset, seven gains` (each gain plus 5). */
    private fun takeEq(d: ByteArray): Boolean {
        if (d.size < 2) return false
        val state = u8(d, 0)
        val preset = u8(d, 1)
        val gains = if (d.size >= 9) (2 until 9).map { u8(d, it) - 5 } else null
        if (state != 1) return holdEq(presets.firstOrNull { it.index == 1 }?.name, List(7) { 0 })
        val named = presets.firstOrNull { it.index == preset }?.name
        return holdEq(named, gains?.takeIf { list -> list.all { it in -5..5 } })
    }

    private fun takeDolby(d: ByteArray): Boolean {
        val state = u8(d, 0)
        if (state !in 1..2) return false
        var changed = toggle(BoatRowsKeys.DOLBY, state == 1)
        if (state == 1 && d.size >= 2 && u8(d, 1) in 1..2) changed = choice(BoatRowsKeys.DOLBY_PROFILE, DOLBY_PROFILES[u8(d, 1) - 1], DOLBY_PROFILES) || changed
        return changed
    }

    /** Pairs of slot and function: slots 1 to 12 are single, double, triple, long, slide up and slide down, left then right. */
    private fun takeButtons(d: ByteArray): Boolean {
        var changed = false
        var i = 0
        while (i + 1 < d.size) {
            val slot = u8(d, i)
            val code = u8(d, i + 1)
            i += 2
            if (slot !in 1..12 || code >= 0xFE) continue
            val press = SLOT_PRESSES[(slot - 1) / 2]
            val side = BoatRowsKeys.SIDES[(slot - 1) % 2]
            val name = if (code == disabled) "disabled" else functions.entries.firstOrNull { it.value == code }?.key ?: continue
            val options = buttonOptions("bes", side, press, listName) ?: continue
            changed = choice(BoatRowsKeys.key(side, press), name, options) || changed
        }
        return changed
    }

    /** Four products write 15 for a button that does nothing, the others 0 (the app's `v70`). */
    private val disabled = if (model?.name in DISABLED_IS_15) 15 else 0

    private val functions: Map<String, Int>
        get() = mapOf(
            "previous" to 1, "next" to 2, "noise" to 3, "call_back" to 4, "volume_up" to 5, "volume_down" to 6, "play" to 7, "stop" to 8, "assistant" to 9, "play_pause" to 10,
            "game_mode" to 11, "dolby" to 12, "crest_ai" to 16, "disabled" to disabled,
        )

    override fun noiseFrames(name: String): List<ByteArray>? {
        val mode = when (name) { "anc" -> 1; "transparency" -> 2; "off" -> if (zenith) 3 else 4; else -> return null }
        readBack(BoatBesFrame.of(ANC, 1))
        return listOf(BoatBesFrame.of(ANC, 2, mode))
    }

    override fun write(key: String, value: Any?): List<ByteArray>? {
        val on = value == true
        val oneTwo = if (on) 1 else 2
        fun back(vararg m: ByteArray) = readBack(*m)
        return when (key) {
            BoatRowsKeys.ANC_STRENGTH -> {
                val i = STRENGTHS.indexOf(value)
                if (i < 0) null else listOf(BoatBesFrame.of(ANC, 2, 5 + i)).also { back(BoatBesFrame.of(ANC, 1)) }
            }
            BoatRowsKeys.IN_EAR -> listOf(BoatBesFrame.of(IN_EAR, 0, if (on) 1 else 0)).also { back(BoatBesFrame.of(IN_EAR, 0)) }
            BoatRowsKeys.MULTIPOINT -> listOf(BoatBesFrame.of(MULTIPOINT, 0, if (on) 1 else 0)).also { back(BoatBesFrame.of(MULTIPOINT, 0)) }
            BoatRowsKeys.DOLBY -> listOf(BoatBesFrame.of(DOLBY, 2, oneTwo)).also { back(BoatBesFrame.of(DOLBY, 1)) }
            BoatRowsKeys.DOLBY_PROFILE -> {
                val i = DOLBY_PROFILES.indexOf(value)
                if (i < 0) null else listOf(BoatBesFrame.of(DOLBY, 3, 1 + i)).also { back(BoatBesFrame.of(DOLBY, 1)) }
            }
            BoatRowsKeys.SPATIAL -> listOf(BoatBesFrame.of(SPATIAL, 2, oneTwo)).also { back(BoatBesFrame.of(SPATIAL, 1)) }
            BoatRowsKeys.CEVA -> listOf(BoatBesFrame.of(CEVA, 2, oneTwo)).also { back(BoatBesFrame.of(CEVA, 1)) }
            BoatRowsKeys.SPATIAL_MODE -> {
                val i = SPATIAL_MODES.indexOf(value)
                if (i < 0) null else listOf(BoatBesFrame.of(SPATIAL_MODE, 2, i)).also { back(BoatBesFrame.of(SPATIAL_MODE, 1)) }
            }
            BoatRowsKeys.MIMI -> listOf(BoatBesFrame.of(MIMI, 2, oneTwo)).also { back(BoatBesFrame.of(MIMI, 1)) }
            BoatRowsKeys.GAME -> listOf(BoatBesFrame.of(GAME, if (on) 1 else 0)).also { back(BoatBesFrame.of(GAME, 0xFF)) }
            BoatRowsKeys.HEAD_TRACKING -> listOf(BoatBesFrame.of(if (on) HEAD_ON else HEAD_OFF)).also { back(BoatBesFrame.of(HEAD_GET, 0)) }
            BoatRowsKeys.RECENTER -> listOf(BoatBesFrame.of(RECENTER))
            else -> buttonFrames(key, value as? String)
        }
    }

    private fun buttonFrames(key: String, option: String?): List<ByteArray>? {
        val code = option?.let { functions[it] } ?: return null
        for ((side, sideName) in BoatRowsKeys.SIDES.withIndex()) {
            for (press in SLOT_PRESSES) {
                if (BoatRowsKeys.key(sideName, press) != key) continue
                readBack(BoatBesFrame.of(BUTTON_MAP))
                return listOf(BoatBesFrame.of(BUTTON_SET, side + 1, GESTURE.getValue(press), code))
            }
        }
        return null
    }

    override fun presetFrames(name: String): List<ByteArray>? {
        val preset = presets.firstOrNull { it.name == name } ?: return null
        readBack(BoatBesFrame.of(EQ, 5))
        // the first preset is the app's "equalizer off"; the others switch it on and pick the number
        return if (preset.index == 1) listOf(BoatBesFrame.of(EQ, 2, 2)) else listOf(BoatBesFrame.of(EQ, 2, 1), BoatBesFrame.of(EQ, 3, preset.index))
    }

    override fun customFrames(gains: List<Int>): List<ByteArray> {
        readBack(BoatBesFrame.of(EQ, 5))
        return listOf(BoatBesFrame.of(EQ, 2, 1), BoatBesFrame.of(EQ, 4, *gains.map { it + 5 }.toIntArray()))
    }

    private companion object {
        const val HANDSHAKE = -1

        val LOW_BATTERY_BY_TEN = setOf("Rockerz 255 Z Plus", "Rockerz Prime 255Z", "Rockerz Prime 205")
        val DISABLED_IS_15 = setOf("Nirvana Ivy Pro", "Nirvana Zenith Pro", "Nirvana Ion ANC 2", "Airdopes Prime Raga")

        const val BUTTON_SET = 0x01
        const val BATTERY = 0x04
        const val IN_EAR = 0x07
        const val BUTTON_MAP = 0x10
        const val MODEL_STRING = 0x11
        const val ANC = 0x12
        const val EQ = 0x13
        const val DOLBY = 0x14
        const val SPATIAL = 0x15
        const val MIMI = 0x16
        const val CEVA = 0x17
        const val MULTIPOINT = 0x1A
        const val SPATIAL_MODE = 0x1D
        const val HEAD_OFF = 0x20
        const val HEAD_ON = 0x21
        const val RECENTER = 0x27
        const val HEAD_GET = 0x63
        const val CODEC = 0x80
        const val GAME = 0x81

        val SPATIAL_MODES = listOf("off", "spatial", "spatial_360")
        val DOLBY_PROFILES = listOf("nature", "movie")
        val STRENGTHS = listOf("low", "mid", "high")
        val SLOT_PRESSES = listOf("single", "double", "triple", "long", "up", "down")
        val GESTURE = mapOf("single" to 1, "double" to 2, "triple" to 3, "long" to 4, "up" to 5, "down" to 6)
    }
}
