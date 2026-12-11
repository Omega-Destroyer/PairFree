package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import kotlin.math.roundToInt

/**
 * A Moondrop USB product on the Jiu protocol (docs/moondrop/PROTOCOL.md section 10): its five-band parametric equalizer in registers. A message is eleven bytes: report
 * id `4B`, the register, three zeros, the opcode (`52` read, `57` write, `53` save), a zero and four data bytes. Band n's gain and frequency are in register `26 + 2n`
 * (the gain times ten in the low and sign bytes, the frequency little-endian) and its Q times 1000 in register `27 + 2n`. The app pauses 100 ms between register writes
 * and saves at the end. Only the equalizer exists on this protocol; nothing else is sent.
 */
public class MoondropJiuSession(public val model: MoondropModel?) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = REPLY_MS, gapMs = GAP_MS)

    private class Band(var hz: Int, var q: Int, var gainTenths: Int)

    private val bands = List(BANDS) { Band(0, 0, 0) }
    private val seen = mutableSetOf<Int>()

    /** True once every register of every band has been answered: only then are the bands the earbuds' own, not the zeros of a failed read. */
    internal val complete: Boolean get() = seen.size == BANDS * 2

    internal val bandFrequencies: List<Int> get() = bands.map { it.hz }

    internal val bandGains: List<Double> get() = bands.map { it.gainTenths / 10.0 }

    /** The equalizer the earbuds report, once all ten registers were answered. */
    public val bandEq: MoondropJiuEq by lazy { MoondropJiuEq(this) }

    /** What the Sound tab opens over: the bands and presets once the equalizer is there, so the screen opens when the replies arrive (the Pill's report, issue #108, showed no equalizer because this stayed null). */
    override val eq: Any? get() = if (bandEq.available) bandEq.eqBandsHz to bandEq.eqPresetNames else null

    private fun frame(register: Int, opcode: Int, vararg data: Int): ByteArray {
        val d = IntArray(4) { if (it < data.size) data[it] else 0 }
        return byteArrayOf(MoondropUsb.REPORT_ID.toByte(), register.toByte(), 0, 0, 0, opcode.toByte(), 0, d[0].toByte(), d[1].toByte(), d[2].toByte(), d[3].toByte())
    }

    private fun register(band: Int, odd: Boolean) = MoondropUsb.JIU_FIRST_REGISTER + 2 * band + if (odd) 1 else 0

    override fun start(): List<ByteArray> = (0 until BANDS).flatMap { listOf(frame(register(it, false), MoondropUsb.JIU_READ), frame(register(it, true), MoondropUsb.JIU_READ)) }

    override val groups: List<SettingGroup> get() = emptyList()

    /** The reads and writes of the ten registers and the save, nothing else. */
    override fun allowed(message: ByteArray): Boolean {
        if (message.size != FRAME || (message[0].toInt() and 0xFF) != MoondropUsb.REPORT_ID) return false
        val register = message[1].toInt() and 0xFF
        return when (message[5].toInt() and 0xFF) {
            MoondropUsb.JIU_READ, MoondropUsb.JIU_WRITE -> register in MoondropUsb.JIU_FIRST_REGISTER until MoondropUsb.JIU_FIRST_REGISTER + 2 * BANDS
            MoondropUsb.JIU_SAVE -> register == 0
            else -> false
        }
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun answers(sent: ByteArray, got: Any): Boolean = got == (sent[1].toInt() and 0xFF)

    override fun feed(bytes: ByteArray): Fed {
        if (bytes.size < FRAME || (bytes[0].toInt() and 0xFF) != MoondropUsb.REPORT_ID || (bytes[5].toInt() and 0xFF) != MoondropUsb.JIU_READ) return Fed(false)
        val register = bytes[1].toInt() and 0xFF
        val index = register - MoondropUsb.JIU_FIRST_REGISTER
        if (index !in 0 until 2 * BANDS) return Fed(false)
        val band = bands[index / 2]
        fun u16(at: Int) = (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)
        if (index % 2 == 0) {
            band.gainTenths = bytes[7].toInt()
            band.hz = u16(9)
        } else {
            band.q = u16(7)
        }
        seen += index
        return Fed(true, listOf(register))
    }

    /** The frames for new gains: each band's gain register with its frequency kept (the Q registers are not touched), then the save. */
    internal fun write(gains: List<Double>): List<ByteArray>? {
        if (!complete || gains.size != BANDS) return null
        val frames = mutableListOf<ByteArray>()
        for (i in 0 until BANDS) {
            val tenths = (gains[i] * 10).roundToInt().coerceIn(-128, 127)
            bands[i].gainTenths = tenths
            val hz = bands[i].hz
            frames += frame(register(i, false), MoondropUsb.JIU_WRITE, tenths and 0xFF, if (tenths < 0) 0xFF else 0, hz and 0xFF, (hz shr 8) and 0xFF)
        }
        frames += frame(0, MoondropUsb.JIU_SAVE)
        return frames
    }

    override fun change(change: SettingChange): List<ByteArray>? = null

    public companion object {
        private const val BANDS = 5
        private const val FRAME = 11
        private const val REPLY_MS = 300L
        private const val GAP_MS = 100L
    }
}
