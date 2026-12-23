package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The products on JuXin's own stack (docs/tozo/PROTOCOL.md section 10.2): the unified session's screens over the vendor library's frames. */
class TozoJuxinTest {
    private fun talk() = TozoJuxinTalk(TozoModels.fromMark("72")!!)

    private fun hex(b: ByteArray) = b.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /** A frame of the earbuds: A5, the opcode, the length, the payload, the sum. */
    private fun reply(op: Int, vararg payload: Int): ByteArray {
        val body = byteArrayOf(0xA5.toByte(), op.toByte(), payload.size.toByte()) + ByteArray(payload.size) { payload[it].toByte() }
        return body + (body.sumOf { it.toInt() and 0xFF } and 0xFF).toByte()
    }

    private fun row(t: TozoJuxinTalk, key: String): String? = when (val s = t.groups.flatMap { it.settings }.first { it.key == key }) {
        is Setting.Choice -> s.value
        is Setting.Information -> s.value
        else -> null
    }

    @Test
    fun itAsksForTheBatteriesVersionButtonsAndEqualizer() {
        val sent = talk().start().map(::hex)
        // AA, the opcode, a length of 0 and the sum
        assertTrue("aa1400be" in sent)
        assertTrue("aa1500bf" in sent)
        assertTrue("aa660010" in sent)
        assertTrue("aa3900e3" in sent)
        assertTrue("aa4200ec" in sent)
    }

    @Test
    fun theBatteriesAreLeftOnFourteenAndRightOnFifteenAndShownTogether() {
        val t = talk()
        assertFalse(t.feed(reply(0x14, 80)).changed)
        assertTrue(t.feed(reply(0x15, 70)).changed)
        assertEquals(80, t.state.number(Command.BATTERY_LEFT))
        assertEquals(70, t.state.number(Command.BATTERY_RIGHT))
        // two frames in one notification, as the library handles them
        val both = reply(0x14, 55) + reply(0x15, 44)
        t.feed(both)
        assertEquals(55, t.state.number(Command.BATTERY_LEFT))
        assertEquals(44, t.state.number(Command.BATTERY_RIGHT))
    }

    @Test
    fun theFirmwareVersionsAreRead() {
        val t = talk()
        // 0x01 then 0x12 0x03 (1.2.3) and 0x21 0x04 (2.1.4)
        t.feed(reply(0x66, 0, 0x12, 3, 0x21, 4))
        assertEquals("1.2.3 / 2.1.4", t.state.firmware?.text)
    }

    @Test
    fun theTouchButtonsAreReadAndWrittenByGestureAndAction() {
        val t = talk()
        // gestures 1 to 8 with the earbuds' actions: left single 8 (play), right single 6 (next), left double 2, the others the default
        t.feed(reply(0x39, 1, 8, 2, 6, 3, 2, 4, 209, 5, 209, 6, 209, 7, 209, 8, 209))
        assertEquals("play_pause", row(t, "tozo_touch_left_single"))
        assertEquals("next", row(t, "tozo_touch_right_single"))
        val out = t.change(SettingChange.Choice("tozo_touch_left_double", "previous"))!!
        // AA 38, then the pairs of gesture and action by the gesture id, the ones at 209 left out
        val frame = out.single()
        assertEquals(0xAA, frame[0].toInt() and 0xFF)
        assertEquals(0x38, frame[1].toInt())
        assertEquals(listOf(1, 8, 2, 6, 3, 7), frame.drop(3).dropLast(1).map { it.toInt() })
        assertTrue(t.allowed(frame))
        assertFalse(t.allowed(byteArrayOf(0xAA.toByte(), 0x67, 0, 0x11)))
    }

    @Test
    fun theEqualizerIsReadAndWrittenAsTenBandsOfEightBytes() {
        val t = talk()
        // ten bands: the app's base frequencies, gain 0 (120 in tenths plus 120), the base Qs and the type
        val bands = (0 until 10).flatMap { i ->
            listOf(TozoEq.BASE_HZ[i] and 0xFF, TozoEq.BASE_HZ[i] shr 8, 120, 0, TozoEq.BASE_Q_TENTHS[i], 0, 1, 0)
        }
        t.feed(reply(0x42, *bands.toIntArray()))
        assertTrue(t.eqBandsHz.isNotEmpty())
        val gains = listOf(2.0, 1.0, 0.0, -1.0, -2.0, 0.5, 0.0, 1.5, -0.5, 3.0)
        val frame = t.eqCustomFramesDb(gains, 0)!!.single()
        assertEquals(0x41, frame[1].toInt())
        assertEquals(80, frame[2].toInt())
        // the first band: 20 Hz, 2 dB is 20 tenths plus 120, the base Q 5, type 1, low bytes first
        assertEquals(listOf(20, 0, 140, 0, 5, 0, 1, 0), frame.drop(3).take(8).map { it.toInt() and 0xFF })
        // the last: 12800 Hz, 3 dB, Q 2.0
        assertEquals(listOf(0x00, 0x32, 150, 0, 20, 0, 1, 0), frame.drop(3 + 72).take(8).map { it.toInt() and 0xFF })
        assertTrue(t.allowed(frame))
    }

    @Test
    fun gameModeGoesOnTwelveAndIsReadOnNineteen() {
        val t = TozoJuxinTalk(TozoModels.fromMark("55")!!)
        assertTrue(t.start().any { it[1].toInt() == 0x19 })
        t.feed(reply(0x19, 1))
        assertEquals(true, t.state.switch(Command.GAME_MODE))
        val on = t.set(Command.GAME_MODE, 0)!!.single()
        assertEquals(listOf(0x12, 1, 0), on.drop(1).take(3).map { it.toInt() and 0xFF })
    }
}
