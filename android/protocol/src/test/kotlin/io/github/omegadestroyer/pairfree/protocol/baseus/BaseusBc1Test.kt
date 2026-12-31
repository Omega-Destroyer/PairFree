package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Conversation
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Maker
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.TalkWire
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class BaseusBc1Test {
    private val samples = mutableMapOf<Pair<String, String>, String>()
    private val store = object : Bc1Store {
        override fun load(firmware: String, sample: String) = samples[firmware to sample]
        override fun save(firmware: String, sample: String, value: String) { samples[firmware to sample] = value }
    }
    private fun talk(name: String = "Bass BC1") = BaseusTalk(requireNotNull(BaseusModels.fromName(name)), bc1Store = store)
    private fun BaseusTalk.row(key: String) = groups.flatMap { it.settings }.singleOrNull { it.key == key }
    private fun BaseusTalk.toggle(key: String) = (row(key) as? Setting.Toggle)?.on
    private fun BaseusTalk.receive(hex: String) = feed(hex.hexBytes())
    private fun BaseusTalk.sample(name: String, reply: String) {
        receive("aa190112030000$reply")
        assertTrue(change(SettingChange.Choice("baseus_bc1_sample", name))!!.isEmpty())
        assertNull(change(SettingChange.Choice("baseus_bc1_sample", "normal_on")))
    }

    @Test fun onlyPlainBc1AddsTheFourReads() {
        val product = BaseusModels.fromName(" BASEUS BASS BC1 ")!!
        assertSame(product, BaseusModels.fromName("Bass BC1"))
        assertEquals(Maker.BASEUS, Identify.maker("Bass BC1", emptyList()))
        assertEquals(BaseusTransport.RFCOMM_DIRECT, product.transport)
        val bc1 = talk()
        for (read in listOf("ba23", "ba42", "ba53", "ba55")) {
            val request = bc1.start().single { it.contentEquals(read.hexBytes()) }
            assertTrue(bc1.allowed(request))
            assertArrayEquals(read.hexBytes(), bc1.bytes(request))
            assertTrue(bc1.replyMs(request) > 0)
        }
        for (other in listOf("Bass BC1 Lite", "BC1 星光版")) {
            assertEquals(BaseusTransport.RFCOMM_789C, BaseusModels.fromName(other)!!.transport)
            assertNull(talk(other).bc1Report)
            assertFalse(talk(other).start().any { it[1].u8() in listOf(0x23, 0x53, 0x55) })
        }
        assertNull(talk("Baseus Bass BH1 NC").bc1Report)
        assertNull(BaseusModels.fromName("Bass BC1 Plus"))
    }

    @Test fun fragmentedReadsAndSilenceNeverInventOffOrSelectAProtocol() {
        val t = talk()
        t.receive("aa23")
        assertNull(t.row("sh_low_latency"))
        assertFalse(t.allowed("ba2401".hexBytes()))
        assertTrue(t.unanswered(ba(0x42)))
        assertEquals("timeout", (t.row("baseus_bc1_status_42") as Setting.Information).value)
        t.receive("01aa4203aa5301aa5500")
        assertTrue(t.toggle("sh_low_latency")!!)
        assertEquals("unsupported_value", (t.row("baseus_bc1_status_42") as Setting.Information).value)
        assertNull(t.row("baseus_bc1_spatial"))
        assertNull(t.row("bass_boost"))
        for (write in listOf("ba4300", "ba4303", "ba5401", "ba5601", "ba2402")) assertFalse(t.allowed(write.hexBytes()))
        t.receive("aa23ff")
        assertNull(t.toggle("sh_low_latency"))
        t.receive("aa2300")
        assertFalse(t.toggle("sh_low_latency")!!)
        t.receive("aa42aa2301")
        assertTrue(t.toggle("sh_low_latency")!!)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun queueCoalescesTapsAndDisconnectBeforeAckDoesNotCommit() = runTest {
        val t = talk()
        val incoming = Channel<ByteArray>(Channel.UNLIMITED)
        val sent = mutableListOf<ByteArray>()
        val wire = object : TalkWire {
            override suspend fun send(frame: ByteArray) {
                sent.add(frame)
                if (frame.contentEquals(ba(0x23))) incoming.send("aa2300".hexBytes())
            }
            override fun reads() = incoming.receiveAsFlow()
            override fun close() { incoming.close() }
        }
        val conversation = Conversation(t, wire)
        val running = launch { conversation.run() }
        advanceTimeBy(8000)
        assertFalse(t.toggle("sh_low_latency")!!)
        assertTrue(sent.all { it[1].u8() in BaseusOpcodes.READS || it.contentEquals(ba(0x90)) })
        repeat(51) { i ->
            val click = SettingChange.Toggle("sh_low_latency", i % 2 == 0)
            conversation.send(t.change(click)!!, replaces = click.key)
        }
        advanceTimeBy(500)
        assertArrayEquals(ba(0x24, 1), sent.single { it[1].u8() == 0x24 })
        assertNull(t.change(SettingChange.Toggle("sh_low_latency", false)))
        wire.close()
        running.join()
        assertFalse(t.toggle("sh_low_latency")!!)
        assertNull(talk().toggle("sh_low_latency"))
    }

    private fun BaseusTalk.roundTrip(change: SettingChange, write: String, read: String, reply: String) {
        val frames = this.change(change)!!
        val refresh = when (write.take(4)) {
            "ba43" -> listOf("ba53", "ba30")
            "ba54", "ba56" -> listOf("ba42", "ba30")
            else -> emptyList()
        }
        assertEquals(refresh.map { it.hexBytes().toList() }, frames.drop(2).map { it.toList() })
        val (w, r) = frames
        assertTrue(allowed(w))
        assertArrayEquals(write.hexBytes(), bytes(w))
        val before = row(change.key)
        assertNull(this.change(change))
        val ack = feed(pa(0xaa, w[1].u8(), 1))
        assertTrue(answers(w, ack.answers.single()))
        assertEquals(before, row(change.key))
        assertTrue(allowed(r))
        assertArrayEquals(read.hexBytes(), bytes(r))
        assertTrue(answers(r, receive(reply).answers.single()))
        assertTrue(bc1Report!!.endsWith("ack, match"))
    }

    @Test fun firmware3015DeviceReportNeedsNoStoreOrCalibration() {
        val t = BaseusTalk(requireNotNull(BaseusModels.fromName("Baseus Bass BC1")))
        val opening = t.start()
        // The payloads below are the BC1 owner's report, grouped as direct RFCOMM replies.
        t.receive("aa025a005a01aa1900300f300faa300aaa21020c0b")
        assertEquals("3.0.15", t.state.firmware?.text)
        assertEquals(90, t.state.batteryLeft)
        assertEquals(90, t.state.batteryRight)
        assertNull(t.row("baseus_bc1_spatial"))
        assertNull(t.row("bass_boost"))
        assertFalse(t.allowed(ba(0x54, 1)))
        assertFalse(t.allowed(ba(0x43, 0)))
        assertFalse(t.allowed(opening.single { it.contentEquals(ba(0x55)) }))
        t.receive("aa2300aa4200aa5301aa5401aa4301")
        assertEquals(false, t.toggle("sh_low_latency"))
        assertEquals(true, t.toggle("bass_boost"))
        assertEquals("Acoustic", t.eqReport?.preset)
        assertEquals("normal", (t.row("baseus_bc1_spatial") as Setting.Choice).value)
        assertTrue(t.groups.none { it.key == "baseus_bc1" })
        assertFalse(t.allowed(ba(0x56, 0)))
        assertFalse(t.bc1Report!!.contains("55="))
        for ((mode, id) in listOf("music" to "01", "cinema" to "02", "normal" to "00")) {
            t.roundTrip(SettingChange.Choice("baseus_bc1_spatial", mode), "ba43$id", "ba42", "aa42$id")
            assertEquals(mode == "normal", t.eqAvailable)
        }
        t.roundTrip(SettingChange.Toggle("bass_boost", false), "ba5400", "ba53", "aa5300")
        t.roundTrip(SettingChange.Toggle("bass_boost", true), "ba5401", "ba53", "aa5301")
    }

    @Test fun firmware3015IgnoresOldSamplesAndNeverInventsStateOrFallsBackOnTimeout() {
        samples["3.0.15" to "normal_off"] = "2,1,0"
        samples["3.0.15" to "normal_on"] = "2,1,1"
        val t = talk()
        t.receive("aa4201aa5300aa5501")
        assertNull(t.row("bass_boost"))
        t.receive("aa1900300f300f")
        assertEquals(false, t.toggle("bass_boost"))
        assertEquals("music", (t.row("baseus_bc1_spatial") as Setting.Choice).value)
        assertNull(t.change(SettingChange.Choice("baseus_bc1_sample", "cinema")))
        assertNull(t.change(SettingChange.Press("baseus_bc1_clear")))
        assertEquals(2, samples.size)
        t.unanswered(ba(0x53))
        t.receive("aa4203")
        assertNull(t.row("bass_boost"))
        assertNull(t.row("baseus_bc1_spatial"))
        assertTrue(t.groups.none { it.key == "baseus_bc1" })
        assertEquals("timeout", (t.row("baseus_bc1_status_53") as Setting.Information).value)
        assertFalse(t.allowed(ba(0x56, 1)))
        assertFalse(t.allowed(ba(0x54, 1)))
        assertFalse(t.allowed(ba(0x43, 0)))
    }

    @Test fun adjacentFirmwareStillNeedsLabelledReads() {
        val t = talk()
        t.receive("aa190030103010aa4200aa5301")
        assertEquals("3.0.16", t.state.firmware?.text)
        assertTrue(t.allowed(ba(0x55)))
        t.unanswered(ba(0x55))
        assertNotNull(t.row("baseus_bc1_sample"))
        assertNull(t.row("baseus_bc1_spatial"))
        assertNull(t.row("bass_boost"))
    }

    @Test fun latencyIsReadBackEvenWhenTheAckIsMissingOrNegative() {
        val t = talk()
        val on = SettingChange.Toggle("sh_low_latency", true)
        t.receive("aa2300")
        t.roundTrip(on, "ba2401", "ba23", "aa2301")
        t.roundTrip(on.copy(on = false), "ba2400", "ba23", "aa2300")
        val (w, r) = t.change(on)!!
        t.bytes(w)
        t.receive("aa2400aa2301")
        assertFalse(t.toggle(on.key)!!)
        t.bytes(r)
        t.receive("aa2300")
        assertTrue(t.bc1Report!!.endsWith("rejected, mismatch"))
        assertFalse(t.toggle(on.key)!!)
        t.bytes(w)
        assertTrue(t.unanswered(w))
        t.bytes(r)
        assertTrue(t.unanswered(r))
        assertNull(t.toggle(on.key))
        assertTrue(t.bc1Report!!.endsWith("ack_timeout, timeout"))
        assertNull(t.change(on))
        val reconnected = talk()
        assertNull(reconnected.toggle(on.key))
        reconnected.receive("aa2301")
        assertTrue(reconnected.toggle(on.key)!!)
    }

    @Test fun learnsPermutedIdsAcrossConnectionsAndNeverRestoresALiveValue() {
        talk().sample("normal_off", "aa4202aa5300aa5501")
        talk().sample("normal_on", "aa4202aa5301aa5501")
        talk().sample("music", "aa4200aa5301aa5501")
        talk().sample("cinema", "aa4201aa5301aa5501")
        val t = talk()
        t.receive("aa190112030000aa3000")
        assertNull(t.row("baseus_bc1_spatial"))
        assertNull(t.row("bass_boost"))
        t.receive("aa4202aa5300aa5501")
        assertTrue(t.eqAvailable)
        val key = "baseus_bc1_spatial"
        assertEquals(listOf("normal", "music", "cinema"), (t.row(key) as Setting.Choice).options)
        for ((name, id) in listOf("music" to "00", "cinema" to "01", "normal" to "02")) {
            t.roundTrip(SettingChange.Choice(key, name), "ba43$id", "ba42", "aa42$id")
            assertEquals(name, (t.row(key) as Setting.Choice).value)
            assertEquals(name == "normal", t.eqAvailable)
        }
        assertNull(t.change(SettingChange.Choice(key, "gaming")))
        assertFalse(t.allowed("ba5601".hexBytes()))
        t.roundTrip(SettingChange.Toggle("bass_boost", true), "ba5401", "ba53", "aa5301")
        t.roundTrip(SettingChange.Toggle("bass_boost", false), "ba5400", "ba53", "aa5300")
        t.receive("aa190112040000")
        assertNull(t.row(key))
        assertNull(t.row("bass_boost"))
    }

    @Test fun alternateFlagRequiresAnIsolatedTransitionAndAmbiguityBlocksBoth() {
        talk().sample("normal_off", "aa4200aa5300aa5500")
        talk().sample("normal_on", "aa4200aa5300aa5501")
        val t = talk()
        t.receive("aa190112030000aa4200aa5300aa5501")
        assertFalse(t.allowed("ba5400".hexBytes()))
        t.roundTrip(SettingChange.Toggle("bass_boost", false), "ba5600", "ba55", "aa5500")
        t.roundTrip(SettingChange.Toggle("bass_boost", true), "ba5601", "ba55", "aa5501")
        assertTrue(t.change(SettingChange.Press("baseus_bc1_clear"))!!.isEmpty())
        assertNull(t.row("bass_boost"))
        talk().sample("normal_off", "aa4200aa5300aa5500")
        talk().sample("normal_on", "aa4200aa5301aa5501")
        talk().sample("music", "aa4200aa5301aa5501")
        talk().sample("cinema", "aa4202aa5301aa5501")
        val ambiguous = talk()
        ambiguous.receive("aa190112030000aa4200aa5301aa5501")
        assertNull(ambiguous.row("bass_boost"))
        assertNull(ambiguous.row("baseus_bc1_spatial"))
        assertFalse(ambiguous.allowed(ba(0x56, 0)))
        assertFalse(ambiguous.allowed(ba(0x54, 0)))
    }

    @Test fun batteryGesturesFindMultipointAndEqStillUseTheCatalogue() {
        val t = talk()
        t.receive("aa024b004601aa2764aa190112030000aa3000aa21000303aa9601aa3b0100")
        assertEquals(75, t.state.batteryLeft)
        assertEquals(70, t.state.batteryRight)
        assertEquals(100, t.state.batteryCase)
        assertEquals("1.2.3", t.state.firmware?.text)
        assertEquals(6, t.eqPresetNames.size)
        assertEquals(8, t.eqBandsHz.size)
        assertTrue(t.eqPresetNames.all { t.eqPresetFrames(it)!!.all(t::allowed) })
        assertTrue(t.eqCustomFrames(List(8) { 1 })!!.all(t::allowed))
        assertTrue(t.toggle("multipoint")!!)
        assertTrue(t.takeOutbox().any { it.contentEquals(ba(0x3e)) })
        assertArrayEquals(ba(0x97, 0), t.change(SettingChange.Toggle("multipoint", false))!!.first())
        assertArrayEquals(ba(0x10, 1, 1), t.set(Command.FIND_RIGHT, 1)!!.single())
        assertArrayEquals(ba(0x10, 0, 0), t.set(Command.FIND_LEFT, 0)!!.single())
        assertArrayEquals(ba(0x22, 0, 1, 255), t.change(SettingChange.Choice("baseus_gesture_0_0", "play_pause"))!!.first())
    }
}
