package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.bose.BoseQceWire
import io.github.omegadestroyer.pairfree.protocol.bose.BoseService
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BosRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiParser
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiProto
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyServices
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BoseQceSpecTest {
    // The 2024 service set includes the BMAP record. Never depend on the order in Android's cache.
    private val services = listOf(
        BoseService.BMAP,
        "5550f4bf-c9c6-4375-ab7d-8e5bb1173048",
        "2d064aa9-32b5-4970-865c-643742bd2862",
        "e5d1f1ee-ca3b-4400-a273-e6be6de9aee6",
    )

    @Test
    fun rpcProfileTakesPrecedenceOverTheBmapRecordEvenAfterARename() {
        for (uuids in listOf(services, services.reversed().map { it.uppercase() })) {
            val name = "Renamed pair"
            assertEquals(Brand.BOSE, Identify.maker(name, uuids))
            val device = BoseSpec.paired("test", name, uuids)
            assertEquals(services[1], device.service)
            assertTrue(BoseSpec.driver(device, Host()) is BoseQceDriver)
            assertEquals(Form.EARBUDS, BoseSpec.model(device, EarbudState())?.form)
            assertEquals(BoseSpec.QCE_MODEL_CODE, BoseSpec.model(device, EarbudState())?.code)
            assertTrue(BoseSpec.mayHaveNoise)
            assertNull(BoseSpec.noiseOffline(device))
            assertFalse(BoseSpec.isQce(device.copy(brand = Brand.SKULLCANDY)))
            assertTrue(BoseSpec.driver(device.copy(wired = true), Host()) is BoseDriver)
        }
    }

    @Test
    fun shortcutRowsHaveLabelsForBothReadOnlyAndEditableBindings() {
        for (side in listOf("left", "right")) {
            assertEquals("setting_group_touch_$side", Rows.words.group("bose_qce_$side")?.name)
            for (gesture in listOf("single", "double", "triple", "hold")) {
                val key = "bose_qce_${side}_$gesture"
                assertTrue(Rows.words.title(key) != null)
                assertTrue(Rows.words.informationInWords(key))
                assertEquals("action_anc_cycle", Rows.words.option(key, "noise_cycle")?.single()?.name)
                assertEquals("action_previous", Rows.words.option(key, "track_back")?.single()?.name)
            }
        }
        for (key in listOf("bose_qce_sidetone", "bose_qce_sidetone_level", "bose_qce_low_latency")) {
            assertTrue(Rows.words.title(key) != null)
        }
    }

    @Test
    fun namesAndPartialServicesKeepTheirExistingRoutes() {
        val sameName = "Bose QuietComfort Earbuds"
        for (name in listOf(sameName, "Bose QC Earbuds II", "Bose QC Ultra Earbuds", "Bose QC 45")) {
            val standard = BoseSpec.paired("test", name, listOf(BoseService.BMAP, BoseService.SPP))
            assertNull(standard.service)
            assertFalse(BoseSpec.isQce(standard))
            assertTrue(BoseSpec.driver(standard, Host()) is BoseDriver)
            assertTrue(BoseSpec.noiseOffline(standard)!!.isEmpty())
        }
        for (service in services.drop(1)) {
            val partial = BoseSpec.paired("test", sameName, services - service)
            assertEquals(BoseService.BMAP, partial.service)
        }
        assertNull(BoseSpec.paired("test", sameName, emptyList()).service)
        assertNull(BoseSpec.paired("test", sameName, listOf(BoseQceWire.RPC_SERVICE)).service)
        assertEquals(Brand.SKULLCANDY, Identify.maker("Method 540 ANC", listOf(SkullcandyServices.RPC)))
    }

    private class Host(private val scope: CoroutineScope? = null) : DriverHost {
        val lines = mutableListOf<String>()
        override val log: (String) -> Unit = { lines.add(it) }
        override val state = MutableStateFlow(EarbudState())
        override val settings = MutableStateFlow(emptyList<SettingGroup>())
        override val extra = MutableStateFlow<Any?>(null)
        override val connected = true
        override var link: ControlLink? = null
        override fun launch(block: suspend CoroutineScope.() -> Unit) = scope?.launch(block = block)
        override fun eq(event: EqEvent) = Unit
        override fun assistantIsGoogle() = false
        override fun localTime() = null
        override val platform = PlatformInfo("test", "test", false, 0, "Host", "test")
    }

    private fun openingWire(seen: MutableList<Pair<Int, Int>>, closeAfterOpening: Boolean = true): ControlLink =
        object : ControlLink {
            val incoming = Channel<ByteArray>(Channel.UNLIMITED)
            override suspend fun connect() = Unit
            override fun reads() = incoming.receiveAsFlow()
            override fun close() { incoming.close() }
            override suspend fun send(frame: ByteArray) {
                if (!closeAfterOpening && seen.size >= 4) return
                val rpc = BragiParser().feed(frame).single().rpc()!!
                val id = rpc.service to rpc.method
                seen += id
                val body = when (id) {
                    BosRpc.DEVICE to BosRpc.DEV_INFO -> BragiProto.text(4, "Brussels") + BragiProto.text(6, "private serial")
                    BosRpc.HEARING to BosRpc.MODE_INFO -> BragiProto.bytes(1, byteArrayOf()) + BragiProto.bytes(2, byteArrayOf())
                    BosRpc.HEARING to BosRpc.MODE_READ -> BragiProto.unsigned(1, 2uL)
                    BosRpc.DEVICE to BosRpc.BATT_INFO -> BragiProto.bytes(1, BragiProto.unsigned(1, 2uL) + BragiProto.unsigned(2, 79uL))
                    else -> error("Unexpected request $id")
                }
                incoming.send(rpc.copy(type = SkullcandyRpc.RESPONSE, body = body).frame().bytes())
                if (closeAfterOpening && seen.size == 4) close()
            }
        }

    @Test
    fun closingOldEqCannotPublishIntoAReplacementConnection() = runBlocking {
        val host = Host(this)
        val driver = BoseQceDriver(host, allowWrites = true)
        val rpc = openingWire(mutableListOf(), closeAfterOpening = false)
        val replacement = EarbudState(modelName = "Next device")
        val side = object : ControlLink by rpc {
            override suspend fun connect() {
                // A device switch while the second socket was opening.
                host.link = openingWire(mutableListOf())
                host.state.value = replacement
                rpc.close()
            }
        }
        val pair = BoseQceLink(rpc) { side }
        host.link = pair
        withTimeout(4_000) { driver.serve(pair) }
        assertEquals(replacement, host.state.value)
    }

    /** Exercise the real conversation and report with synthetic replies, including a private device-info field. */
    @Test
    fun openingOnlyReadsAndNeverReportsRawIdentityOrStaleModes() = runBlocking {
        val device = BoseSpec.paired("private address", "private nickname", services)
        val host = Host()
        val driver = BoseQceDriver(host, allowWrites = true)
        val seen = mutableListOf<Pair<Int, Int>>()
        val wire = openingWire(seen)
        withTimeout(4_000) { driver.serve(wire) }
        assertEquals(listOf(2 to 1, 4 to 3, 4 to 1, 2 to 3), seen)
        assertEquals(79, host.state.value.batteryLeft)
        assertTrue(host.state.value.supports(Command.ANC_MODE))
        val report = driver.report(ReportInfo(device, "test", "today", "issues", host.platform))!!
        assertTrue(report.contains("active=2"))
        assertFalse((report + host.lines).contains("private"))
        // Reusing the driver with a closed link must discard everything the prior session confirmed.
        withTimeout(4_000) { driver.serve(wire) }
        assertFalse(host.state.value.supports(Command.ANC_MODE))
        assertNull(host.state.value.batteryLeft)
    }
}
