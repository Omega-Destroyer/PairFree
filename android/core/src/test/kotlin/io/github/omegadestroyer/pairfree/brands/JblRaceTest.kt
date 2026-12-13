package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModels
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JblRaceTest {
    private class FakeTarget(override val address: String) : LeTarget

    private class FakeChannel(private val onConnect: suspend () -> Unit) : GattChannel {
        override val mtu = 512
        var closed = false
        override suspend fun connect() = onConnect()
        override suspend fun send(frame: ByteArray) {}
        override fun reads(): Flow<ByteArray> = emptyFlow()
        override fun close() { closed = true }
    }

    private class FakeEnv(override val transport: Transport) : OpenEnv {
        var held: ControlLink? = null
        override val log: ((String) -> Unit)? = {}
        override val linkLog: (String) -> Unit = {}
        override fun note(step: String) {}
        override fun <L : ControlLink> hold(link: L): L {
            held = link
            return link
        }
    }

    private class FakeTransport(
        private val scanDelayMs: Long,
        private val directConnect: suspend () -> Unit = {},
        private val scanFound: Boolean = true,
    ) : Transport {
        val direct = FakeTarget("AA:BB:CC:DD:EE:FF")
        val scanned = FakeTarget("11:22:33:44:55:66")
        var directChannel: FakeChannel? = null
        var scannedChannel: FakeChannel? = null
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
        override fun at(address: String): LeTarget = direct
        override fun serial(address: String, uuid: String, log: (String) -> Unit): ControlLink = throw IOException("no serial")
        override fun gatt(target: LeTarget, spec: GattSpec, log: (String) -> Unit): GattChannel {
            val channel = FakeChannel { if (target.address == direct.address) directConnect() else {} }
            if (target.address == direct.address) directChannel = channel else scannedChannel = channel
            return channel
        }
        override fun envelopeGatt(target: LeTarget, service: String, log: (String) -> Unit): ControlLink = throw IOException("no envelope")
        override fun appleChannel(address: String, log: (String) -> Unit): ControlLink = throw IOException("no Apple channel")
        override suspend fun findJbl(model: io.github.omegadestroyer.pairfree.protocol.jbl.JblModel, address: String, log: (String) -> Unit): LeTarget? {
            delay(scanDelayMs)
            return if (scanFound) scanned else null
        }
        override fun rememberJbl(model: io.github.omegadestroyer.pairfree.protocol.jbl.JblModel, address: String, target: LeTarget) {
            remembered = target
        }
        override fun forgetJbl(model: io.github.omegadestroyer.pairfree.protocol.jbl.JblModel, address: String) {
            forgotten = true
        }
        override suspend fun findQcy(company: Int, address: String, log: (String) -> Unit): QcyFound? = null
        override suspend fun findSennheiser(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = null
        override suspend fun findNamedLe(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = null
    }

    private val model = JblModels.fromName("JBL Endurance Peak 4")!!
    private val device = Paired("AA:BB:CC:DD:EE:FF", "JBL Endurance Peak 4", Brand.JBL, model = model.name)
    private val spec = GattSpec()

    @Test
    fun theRememberedAddressWinsWhenItAnswersFirst() = runBlocking {
        val transport = FakeTransport(scanDelayMs = 100)
        val env = FakeEnv(transport)

        val link = JblSpec.rememberedOrScan(env, model, device, transport, spec, transport.direct)

        assertSame(transport.directChannel, link)
        assertNull(transport.remembered)
    }

    @Test
    fun theScanWinsWhenTheRememberedAddressIsSlow() = runBlocking {
        val transport = FakeTransport(scanDelayMs = 10, directConnect = { delay(5_000) })
        val env = FakeEnv(transport)

        val link = JblSpec.rememberedOrScan(env, model, device, transport, spec, transport.direct)

        assertSame(transport.scannedChannel, link)
        assertSame(transport.scanned, transport.remembered)
        assertTrue(transport.directChannel?.closed == true)
    }

    @Test
    fun theScanTakesOverAfterTheRememberedTimeout() = runBlocking {
        val transport = FakeTransport(scanDelayMs = 1_200, directConnect = { delay(5_000) })
        val env = FakeEnv(transport)

        val link = JblSpec.rememberedOrScan(env, model, device, transport, spec, transport.direct)

        assertSame(transport.scannedChannel, link)
        assertSame(transport.scanned, transport.remembered)
        assertTrue(transport.directChannel?.closed == true)
    }

    @Test
    fun nothingFoundFallsThroughAndForgetsTheAddress() = runBlocking {
        val transport = FakeTransport(scanDelayMs = 10, directConnect = { throw IOException("no answer") }, scanFound = false)
        val env = FakeEnv(transport)

        assertNull(JblSpec.rememberedOrScan(env, model, device, transport, spec, transport.direct))
        assertTrue(transport.forgotten)
    }
}
