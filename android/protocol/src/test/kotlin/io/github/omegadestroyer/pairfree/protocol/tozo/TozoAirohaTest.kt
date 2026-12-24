package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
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

    private fun entry(type: Int, event: Int, state: Int) = byteArrayOf(type.toByte(), 0, event.toByte(), (event shr 8).toByte(), state.toByte(), (state shr 8).toByte(), 0, 0)

    private fun relayed(inner: RacePacket) = RacePacket(JblRace.RELAY, byteArrayOf(5, 1) + inner.bytes(), JblRace.TYPE_INDICATION)

    private fun row(t: TozoAirohaTalk, key: String): String? = when (val s = t.groups.flatMap { it.settings }.first { it.key == key }) {
        is Setting.Choice -> s.value
        is Setting.Information -> s.value
        else -> null
    }

    /** Answers whatever the flows ask with empty replies until none is left (a flow that cannot make sense of them ends). */
    private fun settle(t: TozoAirohaTalk) {
        repeat(30) {
            val out = t.takeOutbox()
            if (out.isEmpty()) return
            for (p in out) t.feed(RacePacket(p.id, ByteArray(6), JblRace.TYPE_RESPONSE).bytes())
        }
    }

    @Test
    fun theTouchButtonsAreReadFromBothEarbudsAndWrittenBackAsTheSdkDoes() {
        val t = talk()
        t.start()
        // the agent is the left earbud, then its partner, then the key maps (0A0B), the other earbud's through the relay
        t.feed(reply(JblRace.AGENT_CHANNEL, 0, 0))
        assertEquals(listOf(JblRace.RELAY_DST), t.takeOutbox().map { it.id })
        t.feed(reply(JblRace.RELAY_DST, 5, 1))
        assertEquals(listOf(JblRace.KEYMAP_GET), t.takeOutbox().map { it.id })
        // play (83), next (90), the ANC switch (148), previous (91) on the left; volume up (10) on the right's tap
        t.feed(RacePacket(JblRace.KEYMAP_GET, entry(0, 83, 8) + entry(5, 90, 8) + entry(3, 148, 2046) + entry(6, 91, 8), JblRace.TYPE_RESPONSE).bytes())
        assertEquals(listOf(JblRace.RELAY), t.takeOutbox().map { it.id })
        t.feed(relayed(RacePacket(JblRace.KEYMAP_GET, entry(0, 10, 16844664), JblRace.TYPE_RESPONSE)).bytes())
        // the equalizer's read waits for the key maps and starts next; an error answer ends it (the flows run one at a time)
        settle(t)
        assertEquals("play_pause", row(t, "tozo_touch_left_single"))
        assertEquals("next", row(t, "tozo_touch_left_double"))
        assertEquals("previous", row(t, "tozo_touch_left_triple"))
        assertEquals("switch_modes", row(t, "tozo_touch_left_long"))
        assertEquals("volume_up", row(t, "tozo_touch_right_single"))
        // a change writes the earbud's key map (0A0A) with all its gestures, the same relayed to the other earbud; every frame is one the session built
        val first = t.change(SettingChange.Choice("tozo_touch_left_double", "previous"))!!
        assertEquals(listOf(JblRace.RELAY_DST), first.map { it.id })
        t.feed(reply(JblRace.RELAY_DST, 5, 1))
        val set = t.takeOutbox().single()
        assertEquals(JblRace.KEYMAP_SET, set.id)
        assertTrue(t.allowed(set))
        // the double tap now holds previous (91, type 5)
        assertTrue(hex(set).contains("05005b0008000000"))
        t.feed(reply(JblRace.KEYMAP_SET, 0))
        val relayedSet = t.takeOutbox().single()
        assertEquals(JblRace.RELAY, relayedSet.id)
        assertTrue(t.allowed(relayedSet))
        assertEquals("previous", row(t, "tozo_touch_left_double"))
    }

    /** Earbuds that keep what they are given: NV keys, the PEQ group chosen, and the partner behind the relay. */
    private class Earbuds {
        // the factory state of the PEQ: one audio path naming the subset, one stock group in it
        val nv = hashMapOf(
            JblRace.PEQ_AUDIO_PATH to byteArrayOf(1, 0, 0, 0, JblRace.PEQ_GROUP_BASE.toByte(), (JblRace.PEQ_GROUP_BASE shr 8).toByte()),
            JblRace.PEQ_GROUP_BASE to byteArrayOf(1, 0, 1, 0, 0, 0, JblRace.PEQ_COEF_BASE.toByte(), (JblRace.PEQ_COEF_BASE shr 8).toByte()),
        )
        var index = 1
        val seen = ArrayList<RacePacket>()

        fun u16(d: ByteArray, at: Int) = (d[at].toInt() and 0xFF) or ((d[at + 1].toInt() and 0xFF) shl 8)

        fun answer(p: RacePacket): RacePacket? = when (p.id) {
            JblRace.NV_WRITE -> {
                nv[u16(p.payload, 0)] = p.payload.copyOfRange(2, p.payload.size)
                RacePacket(p.id, byteArrayOf(0), JblRace.TYPE_RESPONSE)
            }
            JblRace.NV_READ -> {
                val data = nv[u16(p.payload, 0)] ?: ByteArray(0)
                RacePacket(p.id, byteArrayOf(data.size.toByte(), (data.size shr 8).toByte()) + data, JblRace.TYPE_RESPONSE)
            }
            JblRace.MMI_SET -> {
                index = p.payload[2].toInt()
                RacePacket(p.id, byteArrayOf(p.payload[0], p.payload[1], 0), JblRace.TYPE_RESPONSE)
            }
            JblRace.MMI_GET -> RacePacket(p.id, byteArrayOf(p.payload[0], p.payload[1], 0, if (p.payload[0].toInt() == 0) index.toByte() else 0, 0, 0), JblRace.TYPE_RESPONSE)
            JblRace.RELAY_DST -> RacePacket(p.id, byteArrayOf(5, 1), JblRace.TYPE_RESPONSE)
            JblRace.PEQ_SYNC_UI -> null
            JblRace.RELAY -> {
                val raw = p.payload.copyOfRange(2, p.payload.size)
                val n = u16(raw, 2)
                val inner = RacePacket(u16(raw, 4), raw.copyOfRange(6, 4 + n))
                answer(inner)?.let { RacePacket(JblRace.RELAY, byteArrayOf(5, 1) + it.bytes(), JblRace.TYPE_INDICATION) }
            }
            else -> RacePacket(p.id, byteArrayOf(0), JblRace.TYPE_RESPONSE)
        }
    }

    /** Runs [first] and everything the talk sends after it against [e] until nothing is left to send. */
    private fun run(t: TozoAirohaTalk, e: Earbuds, first: List<RacePacket>) {
        var queue = first
        repeat(400) {
            if (queue.isEmpty()) queue = t.takeOutbox()
            if (queue.isEmpty()) return
            val p = queue.first()
            queue = queue.drop(1)
            e.seen += p
            assertTrue(t.allowed(p), p.toString())
            e.answer(p)?.let { t.feed(it.bytes()) }
        }
        error("the flows did not end")
    }

    private fun eqValues(t: TozoAirohaTalk) = t.eqReport!!.gainsDb!!

    @Test
    fun theEqualizerCurveIsWrittenAsTheSdkWritesAPeqCurveAndReadBack() {
        val t = talk()
        val e = Earbuds()
        run(t, e, t.start())
        val gains = listOf(2.0, 1.0, 0.0, -1.0, -2.0, 0.5, 0.0, 1.5, -0.5, 3.0)
        val frames = t.eqCustomFramesDb(gains, 0)!!
        assertTrue(frames.isNotEmpty())
        val parser = io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser()
        run(t, e, frames.flatMap { parser.feed(it) })
        // the SDK's custom curve: PEQ coefficients and the UI's ten bands in NV, the group picked, then the read finds them again
        assertTrue(e.seen.any { it.id == JblRace.PEQ_REALTIME })
        assertTrue(e.seen.any { it.id == JblRace.NV_WRITE })
        run(t, e, emptyList())
        assertEquals(gains, eqValues(t))
        // the earbuds' bands are the app's base ones
        val ui = e.nv[JblRace.PEQ_UI_DATA]!!
        assertEquals(5 + 10 * 18, ui.size)
    }

    @Test
    fun aFlatCurveIsTheEarbudsFirstGroupAsTheAppResetsIt() {
        val t = talk()
        val e = Earbuds()
        run(t, e, t.start())
        val frames = t.eqCustomFramesDb(List(10) { 0.0 }, 0)!!
        val parser = io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser()
        run(t, e, frames.flatMap { parser.feed(it) })
        // setEQSetting(1, null): the group is picked, no coefficients are written
        assertTrue(e.seen.none { it.id == JblRace.PEQ_REALTIME })
        assertTrue(e.seen.any { it.id == JblRace.MMI_SET })
    }

    @Test
    fun theT10AndT6uAddTheirOwnCurveAndReadItBack() {
        val x = TozoEq.stackExtra("49")!!
        assertEquals(10, x.hz.size)
        assertEquals(-80, x.gainTenths[3])
        assertEquals(35, x.qTenths[9])
        assertEquals(5500, TozoEq.stackExtra("64")!!.hz[8])
        assertEquals(null, TozoEq.stackExtra("11"))
    }

    @Test
    fun onlyTheFramesItBuiltGoOut() {
        val t = talk()
        val built = t.start()
        assertTrue(built.all { t.allowed(it) })
        assertFalse(t.allowed(RacePacket.of(JblRace.NV_WRITE, 1, 2, 3)))
    }
}
