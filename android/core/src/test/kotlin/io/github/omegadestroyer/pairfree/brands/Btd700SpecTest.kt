package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Btd700Session
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Btd700Wire
import io.github.omegadestroyer.pairfree.rows.Rows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The BTD 700 dongle as a wired Sennheiser device, against a simulated dongle. */
class Btd700SpecTest {
    private val dongle = Paired("usb:3542:1", "Sennheiser BTD 700", Brand.SENNHEISER, model = Btd700Session.NAME, wired = true)

    private class Host(private val scope: CoroutineScope) : DriverHost {
        override val log: (String) -> Unit = {}
        override val state = MutableStateFlow(EarbudState())
        override val settings = MutableStateFlow(emptyList<SettingGroup>())
        override val extra = MutableStateFlow<Any?>(null)
        override val connected = true
        override var link: ControlLink? = null
        override fun launch(block: suspend CoroutineScope.() -> Unit) = scope.launch(block = block)
        override fun eq(event: EqEvent) = Unit
        override fun assistantIsGoogle() = false
        override fun localTime() = null
        override val platform = PlatformInfo("test", "test", false, 0, "Host", "test")
    }

    private val replies = mapOf(
        0x01 to byteArrayOf(0, 3, 1), 0x03 to byteArrayOf(7, 0), 0x05 to byteArrayOf(4, 0), 0x06 to byteArrayOf(3), 0x07 to byteArrayOf(1),
        0x08 to byteArrayOf(2, 2), 0x09 to byteArrayOf(1, 1, 1), 0x0D to "Test".encodeToByteArray() + 0, 0x12 to byteArrayOf(3, 17, 0),
    )

    @Test
    fun theDriverReadsEveryRowAndEachHasItsWords() = runBlocking {
        val host = Host(this)
        val sent = mutableListOf<Int>()
        val wire = object : ControlLink {
            val incoming = Channel<ByteArray>(Channel.UNLIMITED)
            override suspend fun connect() = Unit
            override fun reads() = incoming.receiveAsFlow()
            override fun close() { incoming.close() }
            override suspend fun send(frame: ByteArray) {
                val command = frame[2].toInt()
                sent += command
                val data = replies.getValue(command)
                incoming.send((byteArrayOf(0x34, 0xFF.toByte(), command.toByte(), data.size.toByte()) + data).copyOf(64))
                if (command == Btd700Wire.GET_FIRMWARE) close()
            }
        }
        host.link = wire
        withTimeout(5_000) { SennheiserSpec.driver(dongle, host).serve(wire) }

        assertEquals(replies.keys, sent.toSet())
        assertEquals("3.17.0", host.state.value.firmware?.version)
        assertEquals(listOf(Btd700Session.GROUP, Btd700Session.GROUP_BROADCAST), host.settings.value.map { it.key })
        for (group in host.settings.value) {
            assertNotNull(Rows.words.group(group.key), group.key)
            for (row in group.settings) {
                assertNotNull(Rows.words.title(row.key), row.key)
                for (option in (row as? Setting.Choice)?.options.orEmpty()) assertNotNull(Rows.words.option(row.key, option), "${row.key} $option")
            }
        }
        for (link in listOf("changing", "disconnected", "connected", "audio", "call", "broadcasting")) {
            assertNotNull(Rows.words.option(Btd700Session.KEY_LINK, link), link)
        }
    }

    @Test
    fun itIsNoBluetoothDevice() {
        assertFalse(SennheiserSpec.needsScan(dongle))
        assertEquals(Form.HEADPHONES, SennheiserSpec.model(dongle, EarbudState())?.form)
        assertTrue(SennheiserSpec.noiseOffline(dongle)!!.isEmpty())
    }
}
