package io.github.omegadestroyer.pairfree.protocol.soundcore

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The A3951 family's noise cycle (A3930, A3931, A3935, A3951): its own reply `06 02` and write `06 82`, three bytes (Soundcore 5.0.35 `A3951DeviceManager`); not tried. */
class SoundcoreCycleFlagsTest {
    private fun session(model: String): SoundcoreSession {
        val s = SoundcoreSession(model)
        s.receive(SoundcorePacket(SoundcoreCommand.STATE, ByteArray(SoundcoreLayout.of(model)!!.minSize)))
        return s
    }

    @Test
    fun theCycleIsAskedForReadAndWrittenAsThreeBytes() {
        for (model in listOf("A3930", "A3931", "A3935", "A3951")) {
            val s = session(model)
            assertTrue(s.requestLists().any { (((it[5].toInt() and 0xFF) shl 8) or (it[6].toInt() and 0xFF)) == SoundcoreCommand.SOUND_MODE_CYCLE_READ }, model)
            assertNull(SoundcoreTouch.of(s.lastState!!).noiseCycle, "nothing until the earbuds answer")
            assertTrue(s.receive(SoundcorePacket(SoundcoreCommand.SOUND_MODE_CYCLE_READ, byteArrayOf(1, 0, 1))))
            val touch = SoundcoreTouch.of(s.lastState!!)
            assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.NORMAL), touch.noiseCycle, model)
            val change = touch.setNoiseCycle(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.TRANSPARENCY))!!
            assertEquals(SoundcoreCommand.SOUND_MODE_CYCLE, change.packets.single().command)
            assertArrayEquals(byteArrayOf(1, 1, 0), change.packets.single().body)
            assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.TRANSPARENCY), SoundcoreTouch.of(change.state).noiseCycle)
            // A later state reply does not lose it.
            s.receive(SoundcorePacket(SoundcoreCommand.STATE, ByteArray(SoundcoreLayout.of(model)!!.minSize)))
            assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.NORMAL), SoundcoreTouch.of(s.lastState!!).noiseCycle)
            assertNull(touch.setNoiseCycle(setOf(AmbientMode.NORMAL)), "at least two modes")
        }
    }

    @Test
    fun otherModelsDoNotAskForIt() {
        assertTrue(session("A3952").requestLists().none { (((it[5].toInt() and 0xFF) shl 8) or (it[6].toInt() and 0xFF)) == SoundcoreCommand.SOUND_MODE_CYCLE_READ })
    }
}
