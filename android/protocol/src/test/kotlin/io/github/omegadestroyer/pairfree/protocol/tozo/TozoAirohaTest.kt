package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The products on the Airoha SDK stack: the unified session's screens over the RACE frames of the SDK's AB1562 stages (docs/tozo/PROTOCOL.md section 10). */
class TozoAirohaTest {
    private fun talk() = TozoAirohaTalk(TozoModels.fromMark("11")!!)

    private fun hex(p: RacePacket): String = p.bytes().joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun reply(id: Int, vararg bytes: Int): ByteArray = RacePacket(id, ByteArray(bytes.size) { bytes[it].toByte() }, JblRace.TYPE_RESPONSE).bytes()

    private fun anc(label: String): Int = Command.ANC_MODE.labels.entries.first { it.value == label }.key

    @Test
    fun theProductsOfTheServersListAreMarkedAsTheStackTheyUse() {
        assertEquals("airoha", TozoModels.fromMark("11")!!.stack)
        assertEquals("juxin", TozoModels.fromMark("72")!!.stack)
        assertEquals("unified", TozoModels.fromMark("0D0E")!!.stack)
    }

    @Test
    fun itAsksForTheBatteriesTheAgentAndTheNoiseModeAndGain() {
        val sent = talk().start().map(::hex)
        // the SDK's reads: the agent channel and the battery (0CD4, 0CD6), the filter and the gain (module 5 and 7 of 0901)
        assertTrue("055a0200d40c" in sent)
        assertTrue("055a0300d60c00" in sent)
        assertTrue("055a040001090500" in sent)
        assertTrue("055a040001090700" in sent)
    }

    @Test
    fun theBatteriesAreTheAgentsAndItsPartnersByTheChannelTheAgentIs() {
        val t = talk()
        t.feed(reply(JblRace.AGENT_CHANNEL, 0, 1))
        val fed = t.feed(reply(JblRace.BATTERY, 0, 80, 90))
        assertTrue(fed.changed)
        // the agent is the right earbud, so its level is the right one
        assertEquals(90, t.state.number(Command.BATTERY_LEFT))
        assertEquals(80, t.state.number(Command.BATTERY_RIGHT))
    }

    @Test
    fun theModesGoOutAsTheSdksAb1562StagesWriteThem() {
        val t = talk()
        // noise cancelling: the ANC1 filter, mode 0, then a gain of 0 (the app's setAnc with the plain mode's gain of 0)
        assertEquals(listOf("055a0700060e00" + "0a010001", "055a0700060e00" + "0f000001"), t.set(Command.ANC_MODE, anc("anc"))!!.map(::hex))
        // transparency: pass-through 1 is filter 9, always with mode 4
        assertEquals("055a0700060e000a090401", t.set(Command.ANC_MODE, anc("transparency"))!!.map(::hex).first())
        // off: 0B with the sync byte, then the gain 0
        assertEquals(listOf("055a0500060e000b01", "055a0700060e000f000001"), t.set(Command.ANC_MODE, anc("off"))!!.map(::hex))
    }

    @Test
    fun aReadOfTheFilterAndGainNamesTheMode() {
        val t = talk()
        t.start()
        // ANC1 with a gain of 0 dB: mode 1, noise cancelling
        t.feed(reply(JblRace.MMI_GET, 5, 0, 0, 1, 0, 0))
        t.feed(reply(JblRace.MMI_GET, 7, 0, 0, 0, 0))
        assertEquals(anc("anc"), t.state.number(Command.ANC_MODE))
        // pass-through 1 (raw filter 9) reads as transparency
        t.feed(reply(JblRace.MMI_GET, 5, 0, 0, 9, 0, 0))
        assertEquals(anc("transparency"), t.state.number(Command.ANC_MODE))
        // the filter with no gain byte takes the SDK's default of 1 dB, which is not 0: the custom pattern
        t.feed(reply(JblRace.MMI_GET, 5, 0, 0, 1))
        assertFalse(t.state.number(Command.ANC_MODE) == anc("anc"))
    }

    @Test
    fun onlyTheFramesItBuiltGoOut() {
        val t = talk()
        val built = t.start()
        assertTrue(built.all { t.allowed(it) })
        assertFalse(t.allowed(RacePacket.of(JblRace.NV_WRITE, 1, 2, 3)))
    }
}
