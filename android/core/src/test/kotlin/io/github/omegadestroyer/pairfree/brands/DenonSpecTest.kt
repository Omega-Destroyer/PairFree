package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.ReportPrivacy
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.denon.DenonWire
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModel
import io.github.omegadestroyer.pairfree.rows.Rows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DenonSpecTest {
    @Test
    fun routingAndModelIdentity() {
        val pro = DenonSpec.paired("00", " DENON PerL Pro 007 ", emptyList())!!
        assertEquals("Denon PerL Pro", pro.model)
        assertEquals(DenonWire.SPP, pro.service)
        assertEquals("Denon PerL Pro", DenonSpec.model(pro, EarbudState())?.code)
        assertEquals("Denon PerL", DenonSpec.model(pro, EarbudState(modelName = "Denon PerL"))?.code)
        assertEquals("Denon PerL xxx", ReportPrivacy.name("Denon PerL 012"))
        assertEquals("Denon PerL Pro xxx", ReportPrivacy.name("Denon PerL Pro 123"))
        assertEquals("Denon xxx", ReportPrivacy.name("Denon Studio"))
        assertEquals("Denon AH-C500W", ReportPrivacy.name("Denon AH-C500W"))
        assertNull(DenonSpec.paired("00", "Denon PerL Pro 12", emptyList())!!.model)
        assertNull(DenonSpec.paired("00", "Denon earbuds", emptyList())!!.model)
        assertNull(DenonSpec.paired("00", "Denonish", listOf(DenonWire.SPP)))
        for (name in listOf("Denon AH-C500W", "Denon AH-C840NCW")) {
            val ah = DenonSpec.paired("00", name, emptyList())!!
            assertEquals(DenonWire.RACE_SPP, ah.service)
            assertEquals(name, ah.model)
        }
        assertEquals(DenonWire.RACE_SPP, DenonSpec.paired("00", "Denon", listOf(GattUuids.AIROHA.service))!!.service)
        val reverse = "ffeeddcc-bbaa-9900-0000-000000000000"
        assertEquals(DenonWire.RACE_SPP, DenonSpec.paired("00", "Denon Studio", listOf(reverse))!!.service)
        assertNull(DenonSpec.paired("00", "Studio", listOf(reverse)))
        assertTrue(Rows.words.confirmsChoice("denon_le_audio"))
        assertTrue(Rows.words.confirmsChoice("denon_multipoint"))
        assertTrue(Rows.words.confirmsAction("denon_pair", false))
    }

    @Test
    fun changingOutputGainAlwaysRequiresTheHearingWarning() {
        val key = "denon_output"
        assertTrue(Rows.words.confirmsChoice(key))
        for (option in listOf("limited", "normal", "high")) {
            assertEquals("setting_denon_output_$option", Rows.words.option(key, option)?.single()?.name)
            assertEquals("setting_denon_output_confirm", Rows.words.choiceConfirmBody(key, option)?.name)
        }
        assertEquals("setting_denon_apply", Rows.words.choiceConfirmLabel(key)?.name)
    }

    private class TestEnv(val le: Boolean, val serialFails: Boolean) : OpenEnv, Transport {
        val steps = mutableListOf<String>()
        val frames = mutableListOf<String>()
        val diagnostics = mutableListOf<String>()
        override val transport get() = this
        override val log: ((String) -> Unit)? = null
        override val linkLog: (String) -> Unit = { diagnostics += it }
        override fun note(step: String) { diagnostics += step }
        override fun <L : ControlLink> hold(link: L) = link

        private open inner class Link(val logger: (String) -> Unit) : ControlLink {
            private val incoming = Channel<ByteArray>()
            override suspend fun connect() = Unit
            override fun reads() = incoming.receiveAsFlow()
            override suspend fun send(frame: ByteArray) {
                frames += frame.toHexString()
                logger("send ${frame.toHexString()}")
                logger("recv 44656e6f6e2053747564696f")
                close()
            }
            override fun close() { incoming.close() }
        }

        override fun serial(address: String, uuid: String, log: (String) -> Unit): ControlLink {
            steps += uuid
            return object : Link(log) {
                override suspend fun connect() {
                    if (serialFails) throw IOException("unavailable")
                }
                override fun close() {
                    steps += "closed"
                    super.close()
                }
            }
        }
        override fun at(address: String) = object : LeTarget { override val address = address }
        override fun gatt(target: LeTarget, spec: GattSpec, log: (String) -> Unit): GattChannel {
            assertEquals("address", target.address)
            assertEquals(GattUuids.AIROHA, spec.uuids)
            assertTrue(spec.discoverFirst && spec.writeByProperty)
            steps += "gatt"
            return object : Link(log), GattChannel { override val mtu = 23 }
        }
        override fun leAudioConnected(address: String) = le
        override fun isLeOnly(address: String) = false
        override val hasLe = true
        override val mayScan = false
        override val isOn = true
        override val opensAppleChannel = false
        override fun notPermitted(failure: Throwable) = false
        override fun hiddenBySystem(failure: Throwable) = false
        override fun deviceFacts(address: String) = emptyList<Pair<String, String>>()
        override fun hostName() = null
        override fun envelopeGatt(target: LeTarget, service: String, log: (String) -> Unit): ControlLink = error("unexpected")
        override fun appleChannel(address: String, log: (String) -> Unit): ControlLink = error("unexpected")
        override suspend fun findJbl(model: JblModel, address: String, log: (String) -> Unit): LeTarget? = null
        override suspend fun findQcy(company: Int, address: String, log: (String) -> Unit): QcyFound? = null
        override suspend fun findSennheiser(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = null
        override suspend fun findNamedLe(names: List<String>, address: String, log: (String) -> Unit): LeTarget? = null
    }

    @Test
    fun opensTheSelectedServiceAndChecksTheLeRoleBeforeTheModel() = runBlocking {
        suspend fun check(name: String, env: TestEnv, route: List<String>, first: String) {
            val device = DenonSpec.paired("address", name, emptyList())!!
            val driver = DenonSpec.driver(device, Host())
            val link = DenonSpec.open(env, device, driver)
            assertEquals(route, env.steps)
            withTimeout(3_000) { driver.serve(link) }
            assertEquals(listOf(first), env.frames)
            assertFalse(env.diagnostics.any { it.contains(first) || it.contains("44656e6f6e") })
        }
        check("Denon PerL Pro 123", TestEnv(true, false), listOf(DenonWire.SPP), "ff01000068720001")
        check("Denon AH-C500W", TestEnv(false, false), listOf(DenonWire.RACE_SPP), "055a0400832c2000")
        check("Denon AH-C840NCW", TestEnv(true, false), listOf("gatt"), "055a0200c40c")
        check("Denon AH-C840NCW", TestEnv(false, true), listOf(DenonWire.RACE_SPP, "closed", "gatt"), "055a0200c40c")
    }

    private class Host : DriverHost {
        val lines = mutableListOf<String>()
        override val log: (String) -> Unit = { lines.add(it) }
        override val state = MutableStateFlow(EarbudState())
        override val settings = MutableStateFlow(emptyList<SettingGroup>())
        override val extra = MutableStateFlow<Any?>(null)
        override val connected = true
        override var link: ControlLink? = null
        override fun launch(block: suspend CoroutineScope.() -> Unit) = null
        override fun eq(event: EqEvent) = Unit
        override fun assistantIsGoogle() = false
        override fun localTime() = null
        override val platform = PlatformInfo("test", "test", false, 0, "Host", "test")
    }

    /** Runs the complete shared conversation. Each receive is released only when the driver sends its request. */
    @Test
    fun publishesRowsAndSafeReport() = runBlocking {
        val host = Host()
        val device = DenonSpec.paired("private address", "Denon PerL Pro 123", emptyList())!!
        val driver = DenonSpec.driver(device, host)
        val replies = ArrayDeque(listOf(
            "ff0300096872800100042c1d800006dea7",
            "ff0300156872816200042c1d800006dea7042c1d800000042c1d81ffb4",
            "ff030003001d0101000d01",
            "ff030003001d1b00010203",
            "ff030006001d1b01014b024603ff",
        ))
        val wire = object : ControlLink {
            val incoming = Channel<ByteArray>(Channel.UNLIMITED)
            override suspend fun connect() = Unit
            override suspend fun send(frame: ByteArray) {
                incoming.send(replies.removeFirst().hexToByteArray())
                if (replies.isEmpty()) close()
            }
            override fun reads() = incoming.receiveAsFlow()
            override fun close() { incoming.close() }
        }
        host.link = wire
        withTimeout(3_000) { driver.serve(wire) }
        assertEquals(75, host.state.value.batteryLeft)
        val group = host.settings.value.single()
        assertNotNull(Rows.words.group(group.key))
        assertNotNull(Rows.words.groupNote(group.key))
        for (row in group.settings) {
            assertNotNull(Rows.words.title(row.key))
            if (Rows.words.informationInWords(row.key)) assertNotNull(Rows.words.option(row.key, (row as Setting.Information).value))
        }
        val report = driver.report(ReportInfo(device, "test", "today", "issues", host.platform))!!
        assertTrue(report.contains("Denon PerL Pro"))
        assertTrue(report.contains("75/70/-"))
        for (secret in listOf("042c1d80", "70000000", "private address", "123")) {
            assertFalse((report + host.lines).contains(secret, ignoreCase = true))
        }
    }

    @Test
    fun keyAndHandshakeStayOutOfReportsAndOnlyLastForThisChannel() = runBlocking {
        val host = Host()
        val device = DenonSpec.paired("address", "Denon PerL Pro", emptyList())!!
        val driver = DenonSpec.driver(device, host)
        val key = "000102030405060708090a0b0c0d0e0f"
        val challenge = "101112131415161718191a1b1c1d1e1f"
        val tx = Channel<String>(Channel.UNLIMITED)
        val rx = Channel<ByteArray>(Channel.UNLIMITED)
        val wire = object : ControlLink {
            override suspend fun connect() = Unit
            override suspend fun send(frame: ByteArray) { tx.send(frame.toHexString()) }
            override fun reads() = rx.receiveAsFlow()
            override fun close() { rx.close() }
        }
        host.link = wire
        withTimeout(3_000) {
            val running = launch { driver.serve(wire) }
            assertEquals("ff01000068720001", tx.receive())
            rx.send("ff0300096872800100042c1d800006dea7".hexToByteArray())
            assertEquals("ff01000068720162", tx.receive())
            rx.send("ff0300016872816201".hexToByteArray())
            assertEquals("ff04020000001d0001", tx.receive())
            rx.send("ff030001001d010100".hexToByteArray())
            val group = host.settings.value.single { it.tab == SettingTab.SOUND }
            assertNotNull(Rows.words.group(group.key))
            assertNotNull(Rows.words.groupNote(group.key))
            assertTrue(group.settings.filterIsInstance<Setting.Text>().single().secret)
            assertNotNull(Rows.words.textDialog("denon_key"))
            for (status in listOf("locked", "checking", "rejected", "invalid", "timeout", "loading", "ready", "failed", "saving")) {
                assertNotNull(Rows.words.option("denon_eq_status", status))
            }
            driver.changeSetting(SettingChange.Choice("denon_key", key))
            assertEquals("ff01000068720002", tx.receive())
            rx.send(("ff0300116872800200" + challenge).hexToByteArray())
            val proof = tx.receive()
            assertTrue(proof.startsWith("ff01001c68720003"))
            assertEquals(72, proof.length)
            val report = driver.report(ReportInfo(device, "test", "today", "issues", host.platform))!!
            for (secret in listOf(key, challenge, proof.substring(16, 40), proof.substring(40))) {
                assertFalse((report + host.lines + host.settings.value).contains(secret, ignoreCase = true))
            }
            assertNull(driver.eqSource(device, null))
            wire.close()
            running.join()
            assertTrue(host.settings.value.none { it.tab == SettingTab.SOUND })
            driver.changeSetting(SettingChange.Choice("denon_key", key))
            assertFalse(tx.tryReceive().isSuccess)
        }
    }
}
