package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.EqSetting
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModel
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import io.github.omegadestroyer.pairfree.protocol.philips.PhilipsAirohaEqTalk
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyAdvert
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Philips' Airoha-chip models, classic-SPP (Fidelio L4/L4 SE, T1/T2, TAT8506, TAA7507) and BLE-only (TAT8505,
 * TAT5505, TAH5205, TAA4205, TAT5506, TAH8856): [PhilipsDriver.eqSource] and [PhilipsDriver.runAirohaPeq]
 * (docs/philips/PROTOCOL.md section 5, philips-airoha-eq and philips-airoha-eq-ble in data/completeness.json).
 * The write itself is [io.github.omegadestroyer.pairfree.protocol.philips.PhilipsAirohaEqTalkTest]'s job; this checks
 * the channel: on a classic-SPP model the main link is let go first, a second classic-SPP channel is opened to
 * Airoha's own RACE service, and it is closed again once the write ends, never touching the main link beyond
 * closing it once; on a BLE-only model the main link is never touched, since `Airoha156xEQDevice`'s own
 * `isSupportSpp` check (`Utils.nameOnlyBleSupport`) is false for those models and the vendor's own app leaves its
 * BLE link open too.
 */
class PhilipsAirohaSwapTest {
    /** The main channel: records whether it was closed, same as [DriverHost.link] mid-connection. */
    private class MainLink : ControlLink {
        var closed = false
        override suspend fun connect() = Unit
        override suspend fun send(frame: ByteArray) = Unit
        override fun reads(): Flow<ByteArray> = emptyFlow()
        override fun close() { closed = true }
    }

    /** The Airoha RACE channel: answers every command with a generic ok, as a fresh pair with nothing stored yet would. */
    private class SecondaryLink : ControlLink {
        val sent = mutableListOf<RacePacket>()
        var connected = false
        var closed = false
        private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
        private val parser = RaceParser()
        override suspend fun connect() { connected = true }
        override suspend fun send(frame: ByteArray) {
            for (p in parser.feed(frame)) {
                sent += p
                if (p.type == JblRace.TYPE_COMMAND || p.type == JblRace.TYPE_COMMAND_NO_RESPONSE) {
                    val key = (p.payload[0].toInt() and 0xFF) or ((p.payload[1].toInt() and 0xFF) shl 8)
                    val reply = if (p.id == JblRace.NV_READ && key == JblRace.NV_CHIP_NAME) {
                        val name = "AB1562".encodeToByteArray()
                        RacePacket(JblRace.NV_READ, byteArrayOf(name.size.toByte(), (name.size shr 8).toByte()) + name, JblRace.TYPE_RESPONSE)
                    } else if (p.id == JblRace.NV_READ) {
                        RacePacket(JblRace.NV_READ, byteArrayOf(0, 0), JblRace.TYPE_RESPONSE)
                    } else if (p.module >= 0) {
                        RacePacket(p.id, byteArrayOf((p.module and 0xFF).toByte(), (p.module shr 8).toByte(), 0, 1), JblRace.TYPE_RESPONSE)
                    } else {
                        RacePacket(p.id, byteArrayOf(0), JblRace.TYPE_RESPONSE)
                    }
                    incoming.trySend(reply.bytes())
                }
            }
        }
        override fun reads(): Flow<ByteArray> = incoming.receiveAsFlow()
        override fun close() {
            closed = true
            incoming.close()
        }
    }

    private class FakeTransport(val secondary: SecondaryLink) : Transport {
        var requestedUuid: String? = null
        var requestedAddress: String? = null
        override val isOn = true
        override fun notPermitted(failure: Throwable) = false
        override fun hiddenBySystem(failure: Throwable) = false
        override fun deviceFacts(address: String) = emptyList<Pair<String, String>>()
        override val hasLe = true
        override val mayScan = false
        override val opensAppleChannel = false
        override fun isLeOnly(address: String) = false
        override fun hostName() = null
        override fun at(address: String) = object : LeTarget { override val address = address }
        override fun serial(address: String, uuid: String, log: (String) -> Unit): ControlLink {
            requestedAddress = address
            requestedUuid = uuid
            return secondary
        }
        override fun gatt(target: LeTarget, spec: GattSpec, log: (String) -> Unit): GattChannel = throw IOException("unexpected")
        override fun envelopeGatt(target: LeTarget, service: String, log: (String) -> Unit): ControlLink = throw IOException("unexpected")
        override fun appleChannel(address: String, log: (String) -> Unit): ControlLink = throw IOException("unexpected")
        override suspend fun findJbl(model: JblModel, address: String, log: (String) -> Unit): LeTarget? = null
        override suspend fun findQcy(company: Int, address: String, log: (String) -> Unit): io.github.omegadestroyer.pairfree.brands.QcyFound? = null
        override suspend fun findSennheiser(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = null
        override suspend fun findNamedLe(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = null
    }

    private class FakeHost(val main: MainLink, override val transport: Transport) : DriverHost {
        override val log: ((String) -> Unit)? = null
        override val state = MutableStateFlow(EarbudState())
        override val settings = MutableStateFlow(emptyList<io.github.omegadestroyer.pairfree.protocol.SettingGroup>())
        override val extra = MutableStateFlow<Any?>(null)
        override val connected = true
        override val link: ControlLink? get() = main
        override fun launch(block: suspend CoroutineScope.() -> Unit): Job? {
            runBlocking { block() }
            return null
        }
        override fun eq(event: EqEvent) = Unit
        override fun assistantIsGoogle() = false
        override fun localTime() = null
        override val platform = PlatformInfo("test", "test", false, 0, "Host", "test")
    }

    @Test
    fun theSoundTabOffersTheSixFixedAirohaBands() {
        val device = PhilipsSpec.paired("address", "Philips Fidelio L4", emptyList())!!
        val secondary = SecondaryLink()
        val host = FakeHost(MainLink(), FakeTransport(secondary))
        val driver = PhilipsSpec.driver(device, host)
        val source = driver.eqSource(device, PhilipsSpec.model(device, EarbudState()))
        assertNotNull(source)
        assertEquals(PhilipsAirohaEqTalk.BAND_HZ, source!!.layout!!.bands.map { it.hz })
    }

    @Test
    fun sendingAnAirohaCurveClosesTheMainLinkAndOpensAirohasOwnRaceServiceThenClosesItAgain() {
        val device = PhilipsSpec.paired("address", "Philips Fidelio L4", emptyList())!!
        val secondary = SecondaryLink()
        val main = MainLink()
        val transport = FakeTransport(secondary)
        val host = FakeHost(main, transport)
        val driver = PhilipsSpec.driver(device, host)
        val source = driver.eqSource(device, PhilipsSpec.model(device, EarbudState()))!!
        val gains = listOf(1.0, 0.0, -1.0, 0.0, 2.0, 0.0)
        val frames = source.target.frames(source.layout!!, EqSetting(null, gains), null)

        driver.sendEq(frames)

        assertTrue(main.closed, "the main channel must be let go before the Airoha one opens")
        assertEquals("address", transport.requestedAddress)
        assertEquals(JblRace.SPP_UUID, transport.requestedUuid)
        assertTrue(secondary.connected)
        assertTrue(secondary.closed, "the temporary channel must be closed once the write ends")
        // The chip name is read first (Airoha156xEQDevice's own NV key 1002), then the curve is written (RACE's
        // PEQ_REALTIME, the NV keys and the group pick) and read back once more before the group is picked.
        assertEquals(JblRace.NV_READ, secondary.sent.first().id)
        assertTrue(secondary.sent.any { it.id == JblRace.PEQ_REALTIME })
        assertTrue(secondary.sent.any { it.id == JblRace.NV_WRITE })
        assertTrue(secondary.sent.any { it.id == JblRace.MMI_SET })
        assertFalse(secondary.sent.any { it.id == JblRace.RELAY || it.id == JblRace.RELAY_DST }, "a single headphone housing has no partner to relay to")
    }

    @Test
    fun aBleOnlyAirohaModelOffersTheSameBandsAndNeverClosesItsMainLink() {
        val device = PhilipsSpec.paired("address", "Philips TAH5205", emptyList())!!
        val secondary = SecondaryLink()
        val main = MainLink()
        val transport = FakeTransport(secondary)
        val host = FakeHost(main, transport)
        val driver = PhilipsSpec.driver(device, host)
        val source = driver.eqSource(device, PhilipsSpec.model(device, EarbudState()))
        assertNotNull(source)
        assertEquals(PhilipsAirohaEqTalk.BAND_HZ, source!!.layout!!.bands.map { it.hz })
        val gains = listOf(1.0, 0.0, -1.0, 0.0, 2.0, 0.0)
        val frames = source.target.frames(source.layout, EqSetting(null, gains), null)

        driver.sendEq(frames)

        assertFalse(main.closed, "a BLE-only model's main link stays open: the vendor's own app opens Airoha's RACE channel alongside it, never in place of it")
        assertEquals("address", transport.requestedAddress)
        assertEquals(JblRace.SPP_UUID, transport.requestedUuid, "the chip's own PEQ channel is always classic SPP, even on a BLE-only model")
        assertTrue(secondary.connected)
        assertTrue(secondary.closed, "the temporary channel must be closed once the write ends")
        assertEquals(JblRace.NV_READ, secondary.sent.first().id)
        assertTrue(secondary.sent.any { it.id == JblRace.PEQ_REALTIME })
        assertTrue(secondary.sent.any { it.id == JblRace.NV_WRITE })
    }
}
