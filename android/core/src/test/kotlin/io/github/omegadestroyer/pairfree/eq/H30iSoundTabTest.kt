package io.github.omegadestroyer.pairfree.eq

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.EarbudsConnection
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.brands.GattChannel
import io.github.omegadestroyer.pairfree.brands.GattSpec
import io.github.omegadestroyer.pairfree.brands.LeTarget
import io.github.omegadestroyer.pairfree.brands.PlatformInfo
import io.github.omegadestroyer.pairfree.brands.QcyFound
import io.github.omegadestroyer.pairfree.brands.Transport
import io.github.omegadestroyer.pairfree.brands.modelOf
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreCommand
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcorePacket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException
import java.util.concurrent.Executors
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * GitHub issue #337, comment of 2026-12-15 (PairFree 0.24.2): the reporter's H30i (A3012, firmware 01.24) state reply, copied from the PairFree device report, goes
 * through the whole Sound tab path (the connection, Soundcore's driver, the EQ opener and the Equalizer) and leaves the tab reading: known is set with the Signature
 * preset. The 16 serial bytes are zeroed, as in SoundcoreReportTest. Passes on main and on the v0.24.2 tag (33bfd4af).
 */
class H30iSoundTabTest {
    // 0.24.2 device report: battery 07 00, firmware "01.24", serial zeroed, equalizer 00 00 + 78 x9 + 00, colour 31, dual connections 00, low battery prompt 01, ff x17.
    private val replyBody = "070030312e3234" + "00".repeat(16) + "0000" + "78".repeat(9) + "00" + "31" + "00" + "01" + "ff".repeat(17)

    private fun String.hexBytes() = ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private class MemoryStore : TextStore {
        private val map = HashMap<String, String>()
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String) { map[key] = value }
    }

    /** The earbuds' serial link: holds the state reply until [release], as they answer just after the Sound tab opens. */
    private class H30iLink(private val reply: ByteArray) : ControlLink {
        val release = CompletableDeferred<Unit>()
        override suspend fun connect() = Unit
        override suspend fun send(frame: ByteArray) = Unit
        override fun reads(): Flow<ByteArray> = flow {
            release.await()
            emit(reply)
            awaitCancellation()
        }
        override fun close() = Unit
    }

    private class Target(override val address: String) : LeTarget

    private class FakeTransport(private val link: H30iLink) : Transport {
        override val isOn = true
        override fun notPermitted(failure: Throwable) = false
        override fun hiddenBySystem(failure: Throwable) = false
        override fun deviceFacts(address: String): List<Pair<String, String>> = emptyList()
        override val hasLe = false
        override val mayScan = false
        override val opensAppleChannel = false
        override fun isLeOnly(address: String) = false
        override fun hostName(): String? = null
        override fun at(address: String): LeTarget = Target(address)
        override fun serial(address: String, uuid: String, log: (String) -> Unit): ControlLink = link
        override fun gatt(target: LeTarget, spec: GattSpec, log: (String) -> Unit): GattChannel = throw IOException("no gatt")
        override fun envelopeGatt(target: LeTarget, service: String, log: (String) -> Unit): ControlLink = throw IOException("no gatt")
        override fun appleChannel(address: String, log: (String) -> Unit): ControlLink = throw IOException("no apple")
        override suspend fun findJbl(model: io.github.omegadestroyer.pairfree.protocol.jbl.JblModel, address: String, log: (String) -> Unit): LeTarget? = null
        override suspend fun findQcy(company: Int, address: String, log: (String) -> Unit): QcyFound? = null
        override suspend fun findSennheiser(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = null
        override suspend fun findNamedLe(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = null
    }

    @Test
    fun theH30isReportedReplyLeavesReading() = runBlocking {
        val reply = SoundcorePacket.buildFromEarbuds(SoundcoreCommand.STATE, replyBody.hexBytes())
        val link = H30iLink(reply)
        // One thread, as Android's main thread: the opener's collector subscribes before the release task below runs, and the conversation runs in order.
        val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val connection = EarbudsConnection(scope, FakeTransport(link), PlatformInfo("Android 17", "Phone", false, 37, "Phone", "test"))
            val equalizer = Equalizer(MemoryStore(), scope, {})
            val opener = EqOpener(connection, equalizer, scope)
            val device = Paired("AA:BB:CC:DD:EE:FF", "soundcore H30i", Brand.SOUNDCORE, "0cf12d31-fac3-4553-bd80-d6832e7b3012", "A3012")
            connection.connect(device)
            // As ConnectedScreen does on opening: the Sound tab's EQ opens before the earbuds' first state reply has arrived.
            opener.open(device, modelOf(device, connection.state.value))
            scope.launch { link.release.complete(Unit) }
            withTimeout(5_000) {
                while (equalizer.state.value?.known != true) delay(10)
            }
            val eq = equalizer.state.value!!
            assertTrue(eq.target.reportsEq, "the H30i reports its EQ, so the Sound tab shows its reading text until a report arrives")
            assertTrue(eq.known, "the Sound tab still shows Reading: $eq")
            assertEquals("preset:Soundcore Signature", eq.setting.profileId)
            assertEquals(List(8) { 0.0 }, eq.setting.gains)
        } finally {
            scope.cancel()
            dispatcher.close()
        }
    }
}
