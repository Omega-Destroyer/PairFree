package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.CodecInUse
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.str
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DenonRaceTest {
    private val race = vectors.getValue("race").jsonObject
    private fun rx(key: String) = race.getValue(key).jsonObject.str("rx").hexBytes()
    private val s = DenonRaceSession()
    private fun row(key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == "denon_$key" }

    private fun checkTx(name: String, message: RacePacket) {
        assertTrue(s.allowed(message), name)
        assertArrayEquals(race.getValue(name).jsonObject.str("tx").hexBytes(), s.bytes(message), name)
    }

    private fun exchange(first: List<RacePacket>, names: List<String>) {
        val queue = ArrayDeque(first)
        for (name in names) {
            val message = queue.removeFirst()
            checkTx(name, message)
            val parts = rx(name).flatMap { s.feed(byteArrayOf(it)).answers }
            assertTrue(s.answers(message, parts.single()), name)
            assertFalse(parts.single().toString().contains("44656e6f6e", ignoreCase = true))
            queue.addAll(s.takeOutbox())
        }
        assertTrue(queue.isEmpty())
    }

    private fun startup() = exchange(s.start(), listOf(
        "model", "side", "destinations", "firmware", "agent", "case", "partner", "chip", "combined", "features",
        "map", "noise", "destinations", "peer_map", "name", "peer_name", "path", "group", "curve", "extension",
    ))

    @Test
    fun startupAndChanges() {
        startup()
        assertEquals("Denon AH-C840NCW", s.state.modelName)
        assertEquals("Denon AH-C840NCW", s.state.firmware?.code)
        assertEquals("3.3.31", s.state.firmware?.version)
        assertEquals(80, s.state.batteryRight)
        assertEquals(60, s.state.batteryLeft)
        assertEquals(35, s.state.batteryCase)
        assertEquals(1, s.state.number(Command.ANC_MODE))
        assertTrue(CodecInUse.group("AAC") in s.groups)
        assertTrue((row("touch") as Setting.Toggle).on)
        assertEquals("on", (row("le_audio") as Setting.Choice).value)
        assertTrue(s.poll().all(s::allowed))
        val touch = s.change(SettingChange.Toggle("denon_touch", false))!!.single()
        checkTx("touch_off", touch)
        assertTrue(s.answers(touch, s.feed(rx("touch_off")).answers.single()))
        assertTrue((row("touch") as Setting.Toggle).on)
        val read = s.takeReadBacks().single()
        checkTx("touch_read", read)
        assertTrue(s.answers(read, s.feed(rx("touch_read")).answers.single()))
        assertFalse((row("touch") as Setting.Toggle).on)
        checkTx("eq_on", s.change(SettingChange.Toggle("denon_eq", true))!!.single())
        checkTx("takeover_on", s.change(SettingChange.Toggle("denon_takeover", true))!!.single())
        checkTx("multipoint_off", s.change(SettingChange.Choice("denon_multipoint", "off"))!!.single())
        checkTx("le_audio_on", s.change(SettingChange.Choice("denon_le_audio", "on"))!!.single())
        checkTx("le_audio_off", s.change(SettingChange.Choice("denon_le_audio", "off"))!!.single())
        checkTx("pair", s.change(SettingChange.Press("denon_pair"))!!.single())
        for ((mode, name) in listOf("off", "anc", "transparency").withIndex()) {
            val frames = s.set(Command.ANC_MODE, mode)!!
            checkTx(name, frames.first())
            if (mode == 0) assertEquals(1, frames.size) else {
                assertFalse(s.allowed(frames[1]))
                assertTrue(s.answers(frames.first(), s.feed(rx("anc")).answers.single()))
                checkTx("gain", frames[1])
                assertFalse(s.allowed(frames[1]))
            }
        }
        assertNull(s.set(Command.ANC_MODE, 3))
        assertNull(s.change(SettingChange.Toggle("denon_le_audio", false)))
        assertNull(s.change(SettingChange.Choice("denon_le_audio", "other")))
        s.feed("055b0600832c00100000".hexBytes())
        assertNull(row("takeover"))
        assertNull(s.change(SettingChange.Toggle("denon_takeover", true)))
        for (packet in listOf(
            RacePacket.of(0x1101, 0x95, 0), RacePacket.of(0x1101, 0x02, 1), RacePacket.configSet(0x1e, 0),
            RacePacket.configSet(0x1f, 2), RacePacket.of(0x0e06, 0, 15, 1, 1, 2), RacePacket.of(0x1c07, 1),
            RacePacket.of(0x0a01, 3, 0xf2, 65), RacePacket.nvRead(0xf203, 100), RacePacket.of(0x0d01, 5, 0),
        )) {
            assertFalse(s.allowed(packet))
            assertThrows(IllegalArgumentException::class.java) { s.bytes(packet) }
        }
    }

    @Test
    fun pauseNeedsTwoBudsAndAValidSelectorAndWaitsForReadback() {
        val change = SettingChange.Choice("denon_pause", "both")
        startup()
        assertEquals("one", (row("pause") as Setting.Choice).value)
        assertNull(s.change(change.copy(option = "sometimes")))
        assertFalse(s.allowed(RacePacket.configSet(2, 3)))
        val write = s.change(change)!!.single()
        checkTx("pause_both", write)
        assertTrue(s.answers(write, s.feed(rx("pause_both")).answers.single()))
        assertEquals("one", (row("pause") as Setting.Choice).value)
        val read = s.takeReadBacks().single()
        checkTx("pause_read", read)
        assertTrue(s.answers(read, s.feed(rx("pause_read")).answers.single()))
        assertEquals("both", (row("pause") as Setting.Choice).value)
        s.feed(rx("pause_read").apply { this[lastIndex] = 3 })
        assertNull(row("pause"))
        assertFalse(s.allowed(write))
        s.feed(rx("pause_read") + "055b0200000d".hexBytes())
        assertNull(row("pause"))
        assertNull(s.change(change))
        assertFalse(s.allowed(write))
    }

    @Test
    fun readOnlyAssignmentsAndCurveAndVerifiedNameChange() {
        startup()
        assertEquals("play_pause", (row("right_tap") as Setting.Information).value)
        assertEquals("assistant", (row("left_hold") as Setting.Information).value)
        assertNull(s.change(SettingChange.Choice("denon_left_hold", "next")))
        assertEquals("400 Hz: 1 dB\n1000 Hz: 2 dB\n2200 Hz: 3 dB\n5000 Hz: 0 dB\n10000 Hz: 0 dB",
            (row("gains") as Setting.Information).value)
        fun rename(text: String) = s.change(SettingChange.Choice("denon_rename", text))
        for (bad in listOf("Other", "", "Denon X\u0000", "Denon " + "ü".repeat(13), "Denon PerL Pro 007", "Denon Sony")) {
            assertNull(rename(bad))
        }
        val requests = rename("Denon Studio")!!
        assertNull(row("rename"))
        assertNull(rename("Denon Another"))
        exchange(requests, listOf("destinations", "rename", "peer_rename", "new_name", "new_peer_name"))
        assertEquals("Denon Studio", (row("rename") as Setting.Text).value)
        val second = rename("Denon Testing")!!.single()
        s.bytes(second)
        s.feed("055b0200000d".hexBytes())
        assertTrue(s.takeOutbox().isEmpty())
        assertNull(row("rename"))
    }

    private fun startNameChange(): RacePacket {
        startup()
        val check = s.change(SettingChange.Choice("denon_rename", "Denon Studio"))!!.single()
        checkTx("destinations", check)
        return check
    }

    @Test
    fun differentDestinationCancelsRenameBeforeWriting() {
        val check = startNameChange()
        assertTrue(s.answers(check, s.feed(rx("destinations").apply { this[lastIndex]++ }).answers.single()))
        assertNull(row("rename"))
        assertEquals(setOf(RacePacket.of(0x0cd6, 1), RacePacket.configGet(2)), s.takeOutbox().toSet())
        assertFalse(s.allowed(RacePacket(0x0a01, byteArrayOf(3, 0xf2.toByte()) + "Denon Studio".encodeToByteArray())))
    }

    @Test
    fun nameWriteRequiresExactPayloadAndValidatedAcknowledgements() {
        startNameChange()
        s.feed(rx("destinations"))
        val local = s.takeOutbox().single()
        local.payload[0]++
        assertFalse(s.allowed(local))
        local.payload[0]--
        checkTx("rename", local)
        assertFalse(s.allowed(local))
        s.feed(rx("rename"))
        val peer = s.takeOutbox().single()
        checkTx("peer_rename", peer)
        for (offset in listOf(7, 9, 10, 12)) {
            assertTrue(s.feed(rx("peer_rename").apply { this[offset]++ }).answers.isEmpty())
            assertTrue(s.takeOutbox().isEmpty())
        }
        s.unanswered(peer)
        assertTrue(s.feed(rx("peer_rename")).answers.isEmpty())
        assertTrue(s.takeOutbox().isEmpty())
        assertNull(row("rename"))
    }

    @Test
    fun nameWriteFailureStopsBeforeThePeer() {
        startNameChange()
        s.feed(rx("destinations"))
        checkTx("rename", s.takeOutbox().single())
        s.feed(rx("rename").apply { this[lastIndex] = 1 })
        assertTrue(s.takeOutbox().isEmpty())
        assertNull(row("rename"))
    }

    @Test
    fun newNameIsNotPublishedIfPeerReadbackDisagrees() {
        startNameChange()
        for (step in listOf("destinations", "rename", "peer_rename", "new_name")) {
            s.feed(rx(step))
            assertNull(row("rename"))
            s.bytes(s.takeOutbox().single())
        }
        s.feed(rx("new_peer_name").apply { this[lastIndex]++ })
        assertNull(row("rename"))
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun handoverCancelsQueuedWritesAndRejectsLateKeylessReplies() {
        startNameChange()
        s.feed(rx("destinations"))
        val local = s.takeOutbox().single()
        checkTx("rename", local)
        val noise = s.set(Command.ANC_MODE, 2)!!.first()
        s.feed("055a0600000914000001".hexBytes())
        assertFalse(s.allowed(local))
        assertFalse(s.allowed(noise))
        assertNull(row("rename"))
        assertEquals(s.start(), s.takeOutbox())
        s.feed(rx("model") + rx("side") + rx("destinations"))
        assertFalse(s.takeOutbox().any { it.id == 0x0a00 || it.id == 0x0d01 })
        assertTrue(s.feed(rx("rename") + rx("chip") + rx("new_name")).answers.isEmpty())
        assertTrue(s.takeOutbox().isEmpty())
        assertNull(row("rename"))
        assertNull(s.set(Command.ANC_MODE, 2))
    }

    @Test
    fun malformedNvAndBadPointersDoNotTriggerFurtherReads() {
        for (bad in listOf("chip", "map", "path", "group", "curve", "extension")) {
            val session = DenonRaceSession()
            session.feed(rx("model") + rx("side") + "055b0200000d".hexBytes())
            for (step in listOf("chip", "map", "path", "group", "curve", "extension")) {
                val request = session.takeOutbox().single { it.id == 0x0a00 }
                assertArrayEquals(race.getValue(step).jsonObject.str("tx").hexBytes(), session.bytes(request))
                val reply = rx(step)
                if (step == bad) when (step) {
                    "chip", "map" -> reply[6]++ // wrong NV length
                    "path", "group" -> reply[reply.lastIndex]++ // unexpected key
                    "curve" -> reply[13] = 0 // disabled band
                    "extension" -> reply[8]++ // a different custom category
                }
                session.feed(reply)
                if (step == bad) break
            }
            assertFalse(session.takeOutbox().any { it.id == 0x0a00 }, bad)
            assertFalse(session.groups.flatMap { it.settings }.any { it.key in listOf("denon_gains", "denon_rename") }, bad)
        }
    }

    @Test
    fun roleAndFirmwareGates() {
        val le = DenonRaceSession(gatt = true)
        val role = le.start().single()
        assertArrayEquals(race.getValue("role").jsonObject.str("tx").hexBytes(), le.bytes(role))
        le.feed(rx("role").apply { this[7] = 1 } + rx("model"))
        assertTrue(le.groups.isEmpty())
        assertTrue(le.takeOutbox().isEmpty())
        assertTrue(le.answers(role, le.feed(rx("role")).answers.single()))
        assertEquals(s.start(), le.takeOutbox())
        le.feed(rx("model") + "055c0600010968000000".hexBytes())
        assertEquals(listOf(role), le.takeOutbox())
        assertTrue(le.groups.isEmpty())
        assertFalse(le.allowed(s.start().single()))
        for ((model, version, supported) in listOf(
            Triple("c500", "3.0.5", false), Triple("c500", "3.0.6", true), Triple("model", "3.0.60", false),
            Triple("model", "3.0.61", true), Triple("model", "3.3.10", true), Triple("model", "3.1", false),
        )) {
            val session = DenonRaceSession()
            session.feed(rx(model))
            val fw = RacePacket(0x1c07, byteArrayOf(0, 0, version.length.toByte()) + version.encodeToByteArray(), 0x5d)
            session.feed(fw.bytes() + "055b0600832c00100001055b0600832c001c0000".hexBytes())
            assertEquals(supported, session.takeOutbox().contains(RacePacket.configGet(0x1c)), version)
            assertEquals(supported, session.change(SettingChange.Toggle("denon_takeover", true)) != null, version)
        }
    }

    @Test
    fun noiseRequiresCapabilitiesAndGainRequiresASuccessfulOn() {
        startup()
        val sequence = s.set(Command.ANC_MODE, 1)!!
        s.bytes(sequence.first())
        s.feed(rx("anc").apply { this[6] = 1 })
        assertFalse(s.allowed(sequence.last()))
        s.bytes(sequence.first())
        s.unanswered(sequence.first())
        s.feed(rx("anc"))
        assertFalse(s.allowed(sequence.last()))
        s.feed(rx("features").apply { this[9] = 1; this[lastIndex] = 1 } + rx("noise"))
        assertEquals(listOf(0, 1), s.state.noiseModeValues)
        assertNull(s.set(Command.ANC_MODE, 2))
        assertEquals(RacePacket.of(0x0e06, 0, 11), s.set(Command.ANC_MODE, 0)!!.single())
        s.feed(rx("noise").apply { this[9] = 9 })
        assertNull(s.set(Command.ANC_MODE, 1))
    }

    @Test
    fun sharedServiceAndUnsupportedCommandsCannotEnableWrites() {
        val foreign = rx("model").apply { fill(0, 9) }
        s.feed(foreign + rx("combined") + rx("features") + rx("noise"))
        assertTrue(s.groups.isEmpty())
        assertTrue(s.poll().isEmpty())
        assertNull(s.change(SettingChange.Press("denon_pair")))
        assertNull(s.set(Command.ANC_MODE, 1))
        s.feed(rx("c500"))
        assertEquals("Denon AH-C500W", s.state.modelName)
        assertNull(s.change(SettingChange.Toggle("denon_eq", false)))
        s.takeOutbox()
        s.feed(rx("features").apply { this[8] = 0 } + rx("noise"))
        assertNull(s.set(Command.ANC_MODE, 1))
        assertTrue(s.takeOutbox().isEmpty())
        s.feed(rx("firmware").apply { this[9] = '2'.code.toByte() })
        val reads = s.takeOutbox()
        assertTrue(reads.contains(RacePacket.configGet(0x1f)))
        assertFalse(reads.contains(RacePacket.configGet(0x22)))
        s.feed(rx("touch_read").apply { this[6] = 1 })
        assertNull(row("touch"))
        s.feed(rx("touch_read") + "055b0600832c001d0001".hexBytes())
        assertFalse((row("touch") as Setting.Toggle).on)
        assertEquals("on", (row("le_audio") as Setting.Choice).value)
        s.feed(rx("touch_read").apply { this[9] = 9 })
        assertNull(row("touch"))
    }

    @Test
    fun roleChangesAndDelayedBatteryReplies() {
        s.feed(rx("model") + rx("side") + rx("destinations"))
        val agent = RacePacket.of(0x0cd6, 0)
        assertTrue(s.feed("055b0300d60c00".hexBytes()).answers.isEmpty())
        assertFalse(s.answers(agent, s.feed(rx("partner")).answers.single()))
        s.feed(rx("agent") + rx("case"))
        s.feed("055b0200000d".hexBytes())
        assertNull(s.state.batteryLeft)
        assertEquals(80, s.state.batteryRight)
        s.feed("055b0400d40c0000".hexBytes() + rx("agent"))
        assertNull(s.state.batteryRight)
        assertEquals(80, s.state.batteryLeft)
        s.feed(rx("case").apply { this[lastIndex] = -1 })
        assertNull(s.state.batteryCase)
        assertTrue(s.feed("055c0600010965000045055d0600010967000020".hexBytes()).answers.isEmpty())
        assertEquals(69, s.state.batteryLeft)
        assertEquals(32, s.state.batteryCase)
        s.feed("055a0600000914000001".hexBytes())
        assertNull(s.state.batteryLeft)
        assertEquals(32, s.state.batteryCase)
    }
}
