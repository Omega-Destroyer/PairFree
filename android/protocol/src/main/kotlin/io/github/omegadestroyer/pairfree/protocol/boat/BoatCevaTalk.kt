package io.github.omegadestroyer.pairfree.protocol.boat

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing

/**
 * The Nirvana Eutopia (the app's `CEVA_SDK`, classes `lt1`, `exa`, `a96` and `lcd3d`): frames `01 E0 FC <length> DF <which> <data>` over the serial service. The app reads the battery
 * as a voltage, the firmware version, and offers one control, the manual calibration of its head tracking screen. The stream of head angles that screen draws a 3D video from is never
 * asked for. The same `01 E0 FC` opening carries Beken's update commands, so only the four frames here are ever built. Not tried on any device.
 */
public class BoatCevaTalk(model: BoatModel?) : BoatTalk(model) {
    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 100L, pollMs = 30_000L)

    private var pending = ByteArray(0)

    private fun frame(vararg body: Int): ByteArray = byteArrayOf(0x01, 0xE0.toByte(), 0xFC.toByte(), body.size.toByte()) + ByteArray(body.size) { body[it].toByte() }

    private fun batteryRead() = frame(APP, BATTERY)

    override fun start(): List<ByteArray> = listOf(batteryRead(), frame(APP, HELLO), frame(APP, VERSION))

    override fun poll(): List<ByteArray> = listOf(batteryRead())

    override fun allowed(message: ByteArray): Boolean =
        listOf(batteryRead(), frame(APP, HELLO), frame(APP, VERSION), frame(APP, CALIBRATE, CALIBRATE_ARGUMENT)).any { it.contentEquals(message) }

    override fun answers(sent: ByteArray, got: Any): Boolean = got == u8(sent, 5)

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = ArrayList<Any>()
        pending += bytes
        var at = 0
        while (at + 4 <= pending.size) {
            if (u8(pending, at) != 0x01 || u8(pending, at + 1) != 0xE0 || u8(pending, at + 2) != 0xFC) {
                at++
                continue
            }
            val length = u8(pending, at + 3)
            if (at + 4 + length > pending.size) break
            val body = pending.copyOfRange(at + 4, at + 4 + length)
            at += 4 + length
            guarded {
                if (body.size < 2 || u8(body, 0) != APP) return@guarded
                val which = u8(body, 1)
                val data = body.copyOfRange(2, body.size)
                answers.add(which)
                answered[which.toString(16)] = data
                changed = take(which, data) || changed
            }
        }
        pending = if (at >= pending.size || pending.size - at > MAX_PENDING) ByteArray(0) else pending.copyOfRange(at, pending.size)
        return Fed(changed, answers)
    }

    private fun take(which: Int, data: ByteArray): Boolean = when (which) {
        BATTERY -> {
            if (data.size < 2) {
                false
            } else {
                val percent = percentOf((u8(data, 0) shl 8) or u8(data, 1))
                var changed = battery(Command.BATTERY_LEFT, percent)
                changed = action(BoatRowsKeys.RECENTER) || changed
                changed
            }
        }
        // the app shows each byte's hex digits as a number, with dots between them
        VERSION -> data.isNotEmpty() && firmware(data.joinToString(".") { u8(it) })
        else -> false
    }

    private fun u8(b: Byte): String = (b.toInt() and 0xFF).toString(16).trimStart('0').ifEmpty { "0" }

    override fun write(key: String, value: Any?): List<ByteArray>? =
        if (key == BoatRowsKeys.RECENTER) listOf(frame(APP, CALIBRATE, CALIBRATE_ARGUMENT)) else null

    internal companion object {
        private const val APP = 0xDF
        private const val HELLO = 0x01
        private const val VERSION = 0x06
        private const val CALIBRATE = 0x08
        private const val CALIBRATE_ARGUMENT = 0x20
        private const val BATTERY = 0x0B
        private const val MAX_PENDING = 512

        /** The app's table of battery millivolts: the voltage at each ten per cent. */
        private val MILLIVOLTS = listOf(3500, 3740, 3770, 3790, 3810, 3840, 3890, 3950, 3980, 4050, 4200)

        /** The app's percentage for [millivolts]: ten per cent a step, straight lines between, with its whole-number divisions. */
        fun percentOf(millivolts: Int): Int {
            for (i in 1 until MILLIVOLTS.size) {
                if (millivolts < MILLIVOLTS[i]) {
                    val from = MILLIVOLTS[i - 1]
                    return maxOf(0, (millivolts - from) / ((MILLIVOLTS[i] - from) / 10) + 10 * (i - 1))
                }
            }
            return 100
        }
    }
}
