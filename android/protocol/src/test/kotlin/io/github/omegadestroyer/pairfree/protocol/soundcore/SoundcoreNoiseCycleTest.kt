package io.github.omegadestroyer.pairfree.protocol.soundcore

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Which noise modes the noise-control touch action cycles through (issues #342 and #287), from the Soundcore app 5.0.35: the cycle byte holds two groups of
 * mode bits, one for both earbuds in (bits 0 to 2, or 0 to 3 with the adaptive mode) and one for a single earbud (`Cmm2BtAnalysisRDService.b0`,
 * `D1205AnalysisService.e1`, `A3956AnalysisService.e1` record 46, `DeviceInfoUtil.O`: `g5` six bits, `h5` eight). Built from the app's code; none recorded.
 */
class SoundcoreNoiseCycleTest {
    private fun record(tag: Int, vararg v: Int) = byteArrayOf(tag.toByte(), v.size.toByte()) + ByteArray(v.size) { v[it].toByte() }

    private fun session(model: String, vararg records: ByteArray) = SoundcoreSession(model).also {
        it.receive(SoundcorePacket(SoundcoreCommand.STATE, records.fold(ByteArray(0)) { all, r -> all + r }))
    }

    private fun hex(packet: SoundcorePacket) = "%04x".format(packet.command) + packet.body.joinToString("") { "%02x".format(it) }

    @Test
    fun theLibertyBuds5ProPairReadsAndWritesRecord46() {
        for (model in listOf("D1203", "D1204")) {
            // Both earbuds in (record 2), the cycle 0b0101 with the single-earbud group 0b0011.
            val s = session(model, record(2, 1), record(46, 0b0011_0101))
            val touch = s.touch!!
            assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.NORMAL), touch.noiseCycle, model)
            assertEquals(4, touch.noiseCycleModes.size, "$model: noise cancelling, transparency, normal and adaptive")
            val change = touch.setNoiseCycle(setOf(AmbientMode.TRANSPARENCY, AmbientMode.NORMAL, AmbientMode.ADAPTIVE))!!
            assertEquals(listOf("0682" + "3e"), change.packets.map(::hex), "$model: bits 1, 2 and 3 for both in, the other group kept")
            assertEquals(setOf(AmbientMode.TRANSPARENCY, AmbientMode.NORMAL, AmbientMode.ADAPTIVE), SoundcoreTouch.of(change.state).noiseCycle)
            assertNull(touch.setNoiseCycle(setOf(AmbientMode.NORMAL)), "$model: the app keeps two modes in the cycle")
            // One earbud in: the high four bits.
            val alone = session(model, record(2, 0), record(46, 0b0011_0101)).touch!!
            assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.TRANSPARENCY), alone.noiseCycle, model)
            assertEquals(listOf("0682" + "a5"), alone.setNoiseCycle(setOf(AmbientMode.TRANSPARENCY, AmbientMode.ADAPTIVE))!!.packets.map(::hex), model)
        }
    }

    @Test
    fun theSixBitModelsKeepTheSingleEarbudGroupFromBitThree() {
        // The Liberty 4 NC, the P31i and the Sport X20 read `K(b, 4)` to `K(b, 6)` for a single earbud: bits 3 to 5, not the high nibble OpenSCQ30 reads.
        for (model in listOf("A3947", "D1202", "D1202C", "A3968")) {
            val layout = SoundcoreLayout.of(model)!!
            val body = ByteArray(400)
            val parsed = SoundcoreState.parse(layout, body)!!
            val both = parsed.with("tws_status", byteArrayOf(0, 1)).with("sound_mode_cycle", byteArrayOf(0b00_101_011))
            val touch = SoundcoreTouch.of(both)
            assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.TRANSPARENCY), touch.noiseCycle, model)
            assertEquals(3, touch.noiseCycleModes.size, "$model has no adaptive mode")
            val changed = touch.setNoiseCycle(setOf(AmbientMode.TRANSPARENCY, AmbientMode.NORMAL))!!
            assertEquals("0682" + "2e", hex(changed.packets.single()), "$model: both in: bits 1 and 2, the single-earbud group 0b101 kept")
            val aloneState = both.with("tws_status", byteArrayOf(0, 0))
            val alone = SoundcoreTouch.of(aloneState)
            assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.NORMAL), alone.noiseCycle, model)
            assertEquals("0682" + "33", hex(alone.setNoiseCycle(setOf(AmbientMode.TRANSPARENCY, AmbientMode.NORMAL))!!.packets.single()), "$model: alone: bits 4 and 5, the both-in group 0b011 kept")
        }
    }

    @Test
    fun everyModelWhoseAppCyclesHasItsByte() {
        for (model in listOf("D1203", "D1204", "D1205", "D1202", "D1202C", "A3947", "A3953", "A3982", "A3983", "A3992", "A3993")) {
            val layout = SoundcoreLayout.of(model)!!
            assertTrue("ambient_sound_mode_cycle" in layout.features || "ambient_sound_mode_cycle_tws" in layout.features, model)
            assertNotNull(layout.fields.firstOrNull { it.name == "sound_mode_cycle" } ?: layout.tlv.firstOrNull { it.tag == 46 }, model)
        }
    }
}
