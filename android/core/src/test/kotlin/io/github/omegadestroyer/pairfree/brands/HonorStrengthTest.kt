package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.eq.TextStore
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.honor.HonorCommand
import io.github.omegadestroyer.pairfree.protocol.honor.HonorMessage
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiTlv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The Earbuds 3 Pro report strength 0 while noise cancelling is off, so the last one comes from the store on the next connection. */
class HonorStrengthTest {
    private class Memory : TextStore {
        val values = HashMap<String, String>()
        override fun get(key: String): String? = values[key]
        override fun put(key: String, value: String) {
            values[key] = value
        }
    }

    /** Earbuds that report [strength] and [mode] and answer every other message with nothing in it. */
    private class Buds(private val strength: Int, private val mode: Int) : ControlLink {
        private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
        val sent = Channel<ByteArray>(Channel.UNLIMITED)
        override suspend fun connect() = Unit
        override suspend fun send(frame: ByteArray) {
            sent.trySend(frame)
            incoming.trySend(if (frame.operation == HonorCommand.NOISE_READ) noise(HonorCommand.NOISE_READ, strength, mode) else HonorMessage(frame.operation).bytes())
        }
        override fun reads(): Flow<ByteArray> = incoming.consumeAsFlow()
        override fun close() = Unit
    }

    private class Host(private val scope: CoroutineScope, override val link: ControlLink) : DriverHost {
        override val log: ((String) -> Unit)? = null
        override val state = MutableStateFlow(EarbudState())
        override val settings = MutableStateFlow(emptyList<SettingGroup>())
        override val extra = MutableStateFlow<Any?>(null)
        override val connected = true
        override fun launch(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)
        override fun eq(event: EqEvent) = Unit
        override fun assistantIsGoogle() = true
        override fun localTime() = null
        override val platform = PlatformInfo("", "", false, 0, "", "")
    }

    @AfterEach
    fun forget() {
        HonorStrengths.store = null
    }

    /** One connection: the earbuds report [strength] and [mode], then [then] runs. */
    private fun connected(address: String, strength: Int, mode: Int, name: String = "HONOR Earbuds 3 Pro", then: suspend (BrandDriver, Buds) -> Unit = { _, _ -> }) = runBlocking {
        val buds = Buds(strength, mode)
        val session = CoroutineScope(coroutineContext + Job(coroutineContext[Job]))
        val host = Host(session, buds)
        val driver = HonorSpec.driver(HonorSpec.paired(address, name, emptyList())!!, host)
        session.launch(start = CoroutineStart.UNDISPATCHED) { driver.serve(buds) }
        withTimeout(10_000) {
            host.state.first { it.number(Command.ANC_MODE) == mode }
            then(driver, buds)
        }
        session.coroutineContext[Job]!!.cancel()
    }

    private suspend fun turnedOn(driver: BrandDriver, buds: Buds): ByteArray {
        driver.set(Command.ANC_MODE, intArrayOf(1))
        while (true) buds.sent.receive().let { if (it.operation == HonorCommand.NOISE_SET) return it }
    }

    @Test
    fun noiseCancellingComesBackWithTheStrengthOfTheLastConnection() {
        HonorStrengths.store = Memory()
        connected(ONE, strength = 2, mode = 1)
        connected(ONE, strength = 0, mode = 0) { driver, buds ->
            assertArrayEquals(noise(HonorCommand.NOISE_SET, 1, 2), turnedOn(driver, buds))
        }
        connected(OTHER, strength = 0, mode = 0) { driver, buds ->
            assertArrayEquals(noise(HonorCommand.NOISE_SET, 1, 0), turnedOn(driver, buds))
        }
    }

    @Test
    fun onlyAStrengthInUseIsKept() {
        HonorStrengths.store = Memory()
        connected(ONE, strength = 0, mode = 0)
        assertNull(HonorStrengths.get(ONE))
        connected(ONE, strength = 0xff, mode = 1)
        assertNull(HonorStrengths.get(ONE))
        connected(ONE, strength = 3, mode = 1)
        connected(ONE, strength = 0, mode = 2)
        assertEquals(3, HonorStrengths.get(ONE))
    }

    @Test
    fun aStrengthReportedWhileOffReplacesTheKeptOneButNotOneReportedInTransparency() {
        HonorStrengths.store = Memory()
        connected(ONE, strength = 1, mode = 1, name = HEADPHONES)
        connected(ONE, strength = 3, mode = 0, name = HEADPHONES) { driver, buds ->
            assertArrayEquals(noise(HonorCommand.NOISE_SET, 1, 3), turnedOn(driver, buds))
        }
        connected(ONE, strength = 3, mode = 2, name = HEADPHONES) { driver, buds ->
            assertArrayEquals(noise(HonorCommand.NOISE_SET, 1, 1), turnedOn(driver, buds))
        }
    }

    @Test
    fun aKeptStrengthTheProductDoesNotHaveIsIgnored() {
        HonorStrengths.store = Memory().apply { put("honor_strength_$ONE", "9") }
        connected(ONE, strength = 0, mode = 0) { driver, buds ->
            assertArrayEquals(noise(HonorCommand.NOISE_SET, 1, 0), turnedOn(driver, buds))
        }
    }

    private companion object {
        const val HEADPHONES = "HONOR CHOICE Headphones Pro"
        const val ONE = "00:11:22:33:44:55"
        const val OTHER = "00:11:22:33:44:66"

        fun noise(op: Int, first: Int, second: Int): ByteArray = HonorMessage(op, HuaweiTlv(1, byteArrayOf(first.toByte(), second.toByte())).bytes()).bytes()

        val ByteArray.operation: Int get() = ((this[4].toInt() and 0xff) shl 8) or (this[5].toInt() and 0xff)
    }
}
