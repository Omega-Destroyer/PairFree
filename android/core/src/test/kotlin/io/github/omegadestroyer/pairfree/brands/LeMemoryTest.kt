package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LeMemoryTest {
    private class FakeTarget(override val address: String) : LeTarget

    private class FakeChannel(private val onConnect: suspend () -> Unit) : GattChannel {
        override val mtu = 512
        var closed = false
        override suspend fun connect() = try {
            onConnect()
        } catch (e: Throwable) {
            close()
            throw e
        }
        override suspend fun send(frame: ByteArray) {}
        override fun reads(): Flow<ByteArray> = emptyFlow()
        override fun close() { closed = true }
    }

    private class FakeEnv(override val transport: Transport) : OpenEnv {
        override val log: ((String) -> Unit)? = {}
        override val linkLog: (String) -> Unit = {}
        override fun note(step: String) {}
        override fun <L : ControlLink> hold(link: L): L = link
    }

    private class FakeTransport : Transport {
        var remembered: LeTarget? = null
        var forgotten = false

        override val isOn = true
        override fun notPermitted(failure: Throwable) = false
        override fun hiddenBySystem(failure: Throwable) = false
        override fun deviceFacts(address: String): List<Pair<String, String>> = emptyList()
        override val hasLe = true
        override val mayScan = true
        override val opensAppleChannel = false
        override fun isLeOnly(address: String) = false
        override fun hostName(): String? = null
        override fun at(address: String): LeTarget = FakeTarget(address)
        override fun serial(address: String, uuid: String, log: (String) -> Unit): ControlLink = throw IOException("no serial")
        override fun gatt(target: LeTarget, spec: GattSpec, log: (String) -> Unit): GattChannel = FakeChannel {}
        override fun envelopeGatt(target: LeTarget, service: String, log: (String) -> Unit): ControlLink = throw IOException("no envelope")
        override fun appleChannel(address: String, log: (String) -> Unit): ControlLink = throw IOException("no Apple channel")
        override suspend fun findJbl(model: io.github.omegadestroyer.pairfree.protocol.jbl.JblModel, address: String, log: (String) -> Unit): LeTarget? = null
        override suspend fun findQcy(company: Int, address: String, log: (String) -> Unit): QcyFound? = null
        override suspend fun findSennheiser(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = null
        override suspend fun findNamedLe(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = null
        override fun rememberLe(brand: Brand, address: String, model: String?, target: LeTarget) {
            remembered = target
        }
        override fun forgetLe(brand: Brand, address: String, model: String?) {
            forgotten = true
        }
    }

    private val device = Paired("AA:BB:CC:DD:EE:FF", "JBL Endurance Peak 4", Brand.JBL, model = "JBL Endurance Peak 4")
    private val direct = FakeTarget("AA:BB:CC:DD:EE:FF")
    private val scanned = FakeTarget("11:22:33:44:55:66")

    private fun race(
        transport: FakeTransport,
        scanDelayMs: Long,
        directConnect: suspend () -> Unit = {},
        scanFound: Boolean = true,
    ): Pair<ControlLink?, FakeChannel?> = runBlocking {
        val env = FakeEnv(transport)
        var directChannel: FakeChannel? = null
        var scannedChannel: FakeChannel? = null
        val open: suspend (LeTarget) -> ControlLink = { target ->
            val channel = FakeChannel { if (target.address == direct.address) directConnect() else {} }
            if (target.address == direct.address) directChannel = channel else scannedChannel = channel
            channel.connect()
            channel
        }
        val link = rememberedOrScan(env, device, device.model, direct, {
            delay(scanDelayMs)
            if (scanFound) scanned else null
        }, open)
        link to if (link === scannedChannel) directChannel else scannedChannel
    }

    @Test
    fun theRememberedAddressWinsWhenItAnswersFirst() {
        val transport = FakeTransport()
        val (link, other) = race(transport, scanDelayMs = 100)

        assertTrue(link != null)
        assertNull(other)
        assertNull(transport.remembered)
    }

    @Test
    fun theScanWinsWhenTheRememberedAddressIsSlow() {
        val transport = FakeTransport()
        val (link, directChannel) = race(transport, scanDelayMs = 10, directConnect = { delay(5_000) })

        assertTrue(link != null)
        assertSame(scanned, transport.remembered)
        assertTrue(directChannel?.closed == true)
    }

    @Test
    fun aSlowRememberedAddressIsNotCutOffButALaterScanStillWins() {
        val transport = FakeTransport()
        val (link, directChannel) = race(transport, scanDelayMs = 1_200, directConnect = { delay(5_000) })

        assertTrue(link != null)
        assertSame(scanned, transport.remembered)
        assertTrue(directChannel?.closed == true)
    }

    @Test
    fun nothingFoundFallsThroughAndForgetsTheAddress() {
        val transport = FakeTransport()
        val (link, _) = race(transport, scanDelayMs = 10, directConnect = { throw IOException("no answer") }, scanFound = false)

        assertNull(link)
        assertTrue(transport.forgotten)
    }

    @Test
    fun aRememberedAddressThatTakesSecondsStillConnectsWhenTheScanFindsNothing() {
        val transport = FakeTransport()
        val (link, _) = race(transport, scanDelayMs = 10, directConnect = { delay(2_500) }, scanFound = false)

        assertTrue(link != null)
        assertTrue(!transport.forgotten)
    }
}
