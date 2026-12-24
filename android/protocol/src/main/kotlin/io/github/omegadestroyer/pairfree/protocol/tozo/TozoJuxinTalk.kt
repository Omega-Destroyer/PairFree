package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup

/**
 * The products TOZO's server puts on JuXin's own stack (T9, T9S and the Gaming Pods; docs/tozo/PROTOCOL.md section 10.2): a BLE service `faa0` with a write characteristic `faa1` and a notify
 * one `faa2`. As on the Airoha stack, the app's `JuXinBlemanager` takes the unified commands the screens issue and turns the few it supports into the vendor library's calls (`BleInterface`,
 * `HeadsetJuxinControl`); this session does the same around a [TozoSession]. A frame is `AA`, the opcode, the payload's length, the payload and the sum of all those bytes; the earbuds answer
 * with `A5` in place of `AA`. Supported, as in the app: the batteries (`14` left, `15` right), the firmware versions (`66`), game mode (`19`, `12`), the touch buttons (`39`, `38`), the
 * equalizer's ten bands (`42`, `41`). The library has opcodes for noise control (`70` to `75`) that the app's JuXin control never calls (its `setAnc` and `getAnc` are empty) and for the
 * firmware update (`67` to `69`), which PairFree never sends.
 */
public class TozoJuxinTalk private constructor(private val model: TozoModel?, private val inner: TozoSession) : SessionTalk<ByteArray>(), BandEq by inner {
    public constructor(model: TozoModel?) : this(model, TozoSession(model))

    override val state: EarbudState get() = inner.state
    override val groups: List<SettingGroup> get() = inner.groups
    override val eq: Any? get() = inner.eq
    override val pacing: Pacing = Pacing(replyMs = 1500, gapMs = 300, startGapMs = 300, resends = 1)

    private val built = HashSet<String>()
    private val readBacks = ArrayList<ByteArray>()
    private var buffer = ByteArray(0)
    private var left: Int? = null
    private var right: Int? = null

    /** The bytes received, for the device report. */
    public var received: Int = 0
        private set

    private fun frame(op: Int, vararg payload: Int): ByteArray {
        val body = byteArrayOf(0xAA.toByte(), op.toByte(), payload.size.toByte()) + ByteArray(payload.size) { payload[it].toByte() }
        return (body + (body.sumOf { it.toInt() and 0xFF } and 0xFF).toByte()).also { built += it.hex() }
    }

    private fun ByteArray.hex(): String = hexLine()

    // ---- what to send

    override fun start(): List<ByteArray> = inner.start().flatMap(::translate).distinctBy { it.hex() }

    override fun poll(): List<ByteArray> = translate(TozoFrame.encode(TozoCommands.GET_DEVICE_BATTERY_LEVEL))

    override fun allowed(message: ByteArray): Boolean = message.hex() in built

    override fun bytes(message: ByteArray): ByteArray = message

    override fun describe(message: ByteArray): String = message.hex()

    /** A reply carries its request's opcode. */
    override fun answers(sent: ByteArray, got: Any): Boolean = sent.size >= 2 && got == (sent[1].toInt() and 0xFF)

    override fun takeReadBacks(): List<ByteArray> = readBacks.toList().also { readBacks.clear() }

    /** What the app's manager does with a unified read or write: the library's call where it supports one, nothing for the rest. */
    private fun translate(unified: ByteArray): List<ByteArray> {
        if (unified.size < 4) return emptyList()
        val p = unified.copyOfRange(3, unified.size - 1)
        return when (TozoFrame.cmdOf(unified)) {
            TozoCommands.GET_DEVICE_BATTERY_LEVEL -> listOf(frame(OP_BATTERY_LEFT), frame(OP_BATTERY_RIGHT))
            TozoCommands.GET_DEVICE_FW_VERSION -> listOf(frame(OP_VERSION))
            TozoCommands.GET_DSP_GAMING_MODE_ONOFF -> listOf(frame(OP_GAME_GET))
            TozoCommands.SET_DSP_GAMING_MODE_ONOFF -> if (p.isEmpty()) emptyList() else listOf(frame(OP_GAME_SET, if (p[0].toInt() == 1) 1 else 0))
            TozoCommands.GET_DEVICE_BUTTON_CONFIG -> listOf(frame(OP_BUTTONS_GET))
            TozoCommands.SET_DEVICE_BUTTON_CONFIG -> writeButtons(p)
            TozoCommands.GET_DSP_EQ_10_BAND_GAIN -> listOf(frame(OP_EQ_GET))
            // `HeadsetDataEncoder`: the ten gains on the app's base frequencies and Qs, the frame's own Q bytes not used
            TozoCommands.SET_DSP_EQ_10_BAND_GAIN, TozoCommands.SET_DSP_EQ_10_BAND_GAIN_FOR_AIROHA -> writeEq(p)
            else -> emptyList()
        }
    }

    /** `HeadsetJuxinControl.setTouch`: gestures 1 to 8 with their actions, in the order of the gesture ids; the ones left at the firmware's default (209) are not sent. */
    private fun writeButtons(p: ByteArray): List<ByteArray> {
        if (p.size < 10) return emptyList()
        val pairs = ArrayList<Int>()
        for (side in 0..1) for ((i, g) in TozoTouch.GESTURE_ORDER.withIndex()) {
            val action = TozoTouch.deviceAction(p[side * 5 + i].toInt() and 0xFF)
            if (action != DEFAULT_ACTION) pairs += listOf(g + side, action)
        }
        if (pairs.isEmpty()) return emptyList()
        // the pairs go out in the order of the gesture ids
        val sorted = pairs.chunked(2).sortedBy { it[0] }.flatten()
        return listOf(frame(OP_BUTTONS_SET, *sorted.toIntArray()))
    }

    /** `BleInterface.eqSet`: per band the frequency, the gain in tenths plus 120, the Q in tenths and the filter type 1, each as two bytes, low byte first. */
    private fun writeEq(p: ByteArray): List<ByteArray> {
        if (p.size < 10) return emptyList()
        val out = ArrayList<Int>()
        for (i in 0 until 10) {
            for (v in listOf(TozoEq.BASE_HZ[i], p[i].toInt() + GAIN_OFFSET, TozoEq.BASE_Q_TENTHS[i], 1)) {
                out += v and 0xFF
                out += (v shr 8) and 0xFF
            }
        }
        return listOf(frame(OP_EQ_SET, *out.toIntArray()))
    }

    override fun set(command: Command, value: Int): List<ByteArray>? = inner.set(command, value)?.let(::collect)

    override fun change(change: SettingChange): List<ByteArray>? = inner.change(change)?.let(::collect)

    private fun collect(frames: List<ByteArray>): List<ByteArray> {
        val out = frames.flatMap(::translate)
        readBacks += inner.takeReadBacks().flatMap(::translate)
        return out
    }

    // ---- the equalizer's frames are the unified session's, as JuXin's

    private fun eqOut(frames: List<ByteArray>?): List<ByteArray>? {
        frames ?: return null
        val out = frames.flatMap(::translate)
        readBacks += inner.takeReadBacks().flatMap(::translate)
        return out
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? = eqOut(inner.eqPresetFrames(name))

    override fun eqPresetFrames(name: String, preampDb: Int): List<ByteArray>? = eqOut(inner.eqPresetFrames(name, preampDb))

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqOut(inner.eqCustomFrames(gains))

    override fun eqCustomFrames(gains: List<Int>, preampDb: Int): List<ByteArray>? = eqOut(inner.eqCustomFrames(gains, preampDb))

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = eqOut(inner.eqCustomFramesDb(gains, preampDb))

    // ---- what arrives

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        buffer += bytes
        var changed = false
        val answers = mutableListOf<Any>()
        while (true) {
            // a frame is A5, the opcode, the length, the payload and the sum
            while (buffer.isNotEmpty() && (buffer[0].toInt() and 0xFF) != 0xA5) buffer = buffer.copyOfRange(1, buffer.size)
            if (buffer.size < 4) break
            val total = 4 + (buffer[2].toInt() and 0xFF)
            if (buffer.size < total) break
            val op = buffer[1].toInt() and 0xFF
            val payload = buffer.copyOfRange(3, total - 1)
            buffer = buffer.copyOfRange(total, buffer.size)
            guarded { if (apply(op, payload)) changed = true }
            answers += op
        }
        return Fed(changed, answers)
    }

    private fun u8(d: ByteArray, at: Int): Int = d[at].toInt() and 0xFF

    private fun u16(d: ByteArray, at: Int): Int = u8(d, at) or (u8(d, at + 1) shl 8)

    private fun feedInner(cmd: Int, payload: ByteArray): Boolean = inner.feed(TozoFrame.encode(cmd, payload)).changed

    private fun apply(op: Int, d: ByteArray): Boolean = when (op) {
        OP_BATTERY_LEFT, OP_BATTERY_RIGHT -> {
            if (d.isEmpty()) false else {
                if (op == OP_BATTERY_LEFT) left = u8(d, 0) else right = u8(d, 0)
                val l = left
                val r = right
                if (l != null && r != null) feedInner(TozoCommands.GET_DEVICE_BATTERY_LEVEL, byteArrayOf(l.toByte(), r.toByte())) else false
            }
        }
        // `A5 66 05 <b> <v1> <v1> <v2> <v2>`: two versions of two bytes, read as a nibble, a nibble and a byte each (the library's "x.y.zz")
        OP_VERSION -> if (d.size < 5) false else feedInner(
            TozoCommands.GET_DEVICE_FW_VERSION,
            byteArrayOf((u8(d, 1) shr 4).toByte(), (u8(d, 1) and 0xF).toByte(), d[2], (u8(d, 3) shr 4).toByte(), (u8(d, 3) and 0xF).toByte(), d[4]),
        )
        OP_GAME_GET -> if (d.isEmpty()) false else feedInner(TozoCommands.GET_DSP_GAMING_MODE_ONOFF, byteArrayOf(if (u8(d, 0) == 1) 1 else 0))
        // the pairs of gesture and action, whose order the earbuds choose; a gesture not named keeps the firmware's default
        OP_BUTTONS_GET -> {
            val actions = HashMap<Int, Int>()
            for (g in 1..8) actions[g] = DEFAULT_ACTION
            var at = 0
            while (at + 1 < d.size) {
                actions[u8(d, at)] = u8(d, at + 1)
                at += 2
            }
            feedInner(TozoCommands.GET_DEVICE_BUTTON_CONFIG, TozoTouch.entity(actions))
        }
        // the bands, eight bytes each: frequency, gain in tenths plus 120, Q in tenths, filter type
        OP_EQ_GET -> {
            val bands = d.size / 8
            if (bands < 10) false else {
                val out = ByteArray(20)
                for (i in 0 until 10) {
                    val at = i * 8
                    out[i] = (u16(d, at + 2) - GAIN_OFFSET).coerceIn(-128, 127).toByte()
                    out[10 + i] = u16(d, at + 4).coerceIn(0, 255).toByte()
                }
                feedInner(TozoCommands.GET_DSP_EQ_10_BAND_GAIN, out)
            }
        }
        else -> false
    }

    private companion object {
        const val OP_GAME_SET = 0x12
        const val OP_BATTERY_LEFT = 0x14
        const val OP_BATTERY_RIGHT = 0x15
        const val OP_GAME_GET = 0x19
        const val OP_BUTTONS_SET = 0x38
        const val OP_BUTTONS_GET = 0x39
        const val OP_EQ_SET = 0x41
        const val OP_EQ_GET = 0x42
        const val OP_VERSION = 0x66
        const val DEFAULT_ACTION = 209
        const val GAIN_OFFSET = 120
    }
}
