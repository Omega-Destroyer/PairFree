package io.github.omegadestroyer.pairfree.protocol.philips

import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The temporary RACE conversation Philips' Airoha-chip classic-SPP models' equalizer runs on its own secondary
 * channel (docs/philips/PROTOCOL.md section 5, philips-airoha-eq in data/completeness.json). [JblAirohaEqTest] (the
 * `jbl` package) already checks the write itself byte for byte; this checks that the wrapper identifies the chip,
 * drives every one of its steps from the frames the earbuds answer with, and ends the conversation once it does.
 */
class PhilipsAirohaEqTalkTest {
    private fun nv(id: Int, data: ByteArray): ByteArray =
        RacePacket(id, byteArrayOf(data.size.toByte(), (data.size shr 8).toByte()) + data, JblRace.TYPE_RESPONSE).bytes()

    private fun ok(id: Int, module: Int? = null): ByteArray =
        RacePacket(id, if (module != null) byteArrayOf(module.toByte(), (module shr 8).toByte(), 0, 1) else byteArrayOf(0), JblRace.TYPE_RESPONSE).bytes()

    @Test
    fun startsByReadingTheChipName() {
        val talk = PhilipsAirohaEqTalk(earbuds = false, gainsDb = listOf(1.0, 0.0, -1.0, 0.0, 2.0, 0.0))
        assertEquals(listOf(RacePacket.nvRead(JblRace.NV_CHIP_NAME, 1000)), talk.start())
        assertFalse(talk.closeRequested())
    }

    @Test
    fun aChipTheLibraryRefusesEndsTheConversationWithoutSucceeding() {
        // A master gain or band the native PEQ math cannot turn into coefficients (here, a Q of zero is impossible
        // on a real band; the talk guards against that by construction, so this checks the chip name alone: an
        // unreadable, empty name leaves the talk with nothing to write and ends it rather than hanging forever.
        val talk = PhilipsAirohaEqTalk(earbuds = false, gainsDb = emptyList())
        talk.feed(nv(JblRace.NV_READ, ByteArray(0)))
        assertTrue(talk.closeRequested())
        assertFalse(talk.succeeded)
    }

    @Test
    fun writesEveryBandAndEndsOnceTheEarbudsHaveAnsweredEveryStep() {
        val talk = PhilipsAirohaEqTalk(earbuds = false, gainsDb = listOf(1.0, 0.0, -1.0, 0.0, 2.0, 0.0))
        val parser = RaceParser()

        // The chip name, as AB1562 earbuds answer NV key 1002 (JblRace.NV_CHIP_NAME).
        talk.feed(nv(JblRace.NV_READ, "AB1562".encodeToByteArray()))
        assertFalse(talk.closeRequested())
        var pending = talk.takeOutbox()
        assertTrue(pending.isNotEmpty(), "the chip name must start the write")

        // Drives every further step the plan asks for: whatever it waits on next is answered with a generic ok (an
        // NV read with no data, every other command with status 0), as a fresh pair with nothing stored yet would.
        var rounds = 0
        while (!talk.finished) {
            assertTrue(rounds++ < 20, "the plan did not finish in a realistic number of steps")
            val next = pending.lastOrNull() ?: break
            val bytes = talk.bytes(next)
            val sent = parser.feed(bytes).single()
            val answer = if (sent.id == JblRace.NV_READ) nv(JblRace.NV_READ, ByteArray(0)) else ok(sent.id, sent.module.takeIf { it >= 0 })
            talk.feed(answer)
            pending = talk.takeOutbox()
        }
        assertTrue(talk.succeeded, "a fresh pair's write should succeed")
        assertTrue(talk.closeRequested())
    }

    @Test
    fun peqSyncWaitsForNoAnswerButEveryOtherStepDoes() {
        val talk = PhilipsAirohaEqTalk(earbuds = true, gainsDb = listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0))
        assertEquals(0L, talk.replyMs(RacePacket(JblRace.PEQ_SYNC_UI)))
        assertEquals(3_000L, talk.replyMs(RacePacket(JblRace.NV_WRITE)))
        assertEquals(3_000L, talk.replyMs(RacePacket(JblRace.MMI_SET)))
    }
}
