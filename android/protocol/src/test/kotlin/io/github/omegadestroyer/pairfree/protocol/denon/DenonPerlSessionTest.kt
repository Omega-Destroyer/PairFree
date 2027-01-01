package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.str
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Constructed GAIA exchanges. The fixed transcripts use an independent AES/CTR and GHASH implementation. */
class DenonPerlSessionTest {
    private val steps = vectors.getValue("pro_eq").jsonArray.map { it.jsonObject }
    private val key = ByteArray(16) { it.toByte() }
    private val nonce = key.copyOf(12)
    private val s = DenonSession { nonce }
    private val enable = SettingChange.Toggle("denon_eq", true)
    private val forget = SettingChange.Press("denon_key_remove")
    private val edited = listOf(-6.0, 0.1, 1.5, -2.5, 6.0)
    private val original = (
        "011000001800000001000000020000000500f0ff000000000d0019000000e8ff00000001000000000d003e00008000000000cc01cdcc" +
            "00000d008900008000000000cc01cdcc00000d00380100800000000099019a9900000b001302004028000000b400f4fd"
        ).hexBytes()

    private fun enter(value: String = key.toHexString()) = SettingChange.Choice("denon_key", value)
    private fun row(name: String) = s.groups.flatMap { it.settings }.singleOrNull { it.key == "denon_$name" }
    private fun info(name: String) = (row(name) as Setting.Information).value
    private fun rx(i: Int) = steps[i].str("rx").hexBytes()

    private fun connect() {
        s.feed("ff0300096872800100042c1d800006dea7".hexBytes())
        assertEquals(listOf("extended_info", "features"), s.takeOutbox())
        assertEquals("locked", info("eq_status"))
    }

    private fun send(i: Int, outgoing: List<String> = s.takeOutbox()): String {
        val id = outgoing.single()
        assertTrue(s.allowed(id))
        assertArrayEquals(steps[i].str("tx").hexBytes(), s.bytes(id), steps[i].str("id"))
        assertFalse(s.allowed(id))
        assertFalse(s.describe(id).contains(key.toHexString()))
        return id
    }

    private fun receive(id: String, frame: ByteArray) {
        val answers = frame.flatMap { s.feed(byteArrayOf(it)).answers }
        assertTrue(s.answers(id, answers.single()))
    }

    private fun start(last: Int = 4) {
        connect()
        receive(send(0, s.change(enter())!!), rx(0))
        for (i in 1..last) receive(send(i), rx(i))
    }

    /** Alternative valid device replies, including mode changes and errors. */
    private fun reply(counter: Int, data: ByteArray, status: Byte = 0): ByteArray {
        val j0 = nonce + byteArrayOf(0x80.toByte(), 0, 0, counter.toByte())
        val (ct, tag) = DenonPerlGcm.seal(key, j0, byteArrayOf(), byteArrayOf(status) + data)
        return "ff0300006872800a00".hexBytes().apply { this[3] = (17 + ct.size).toByte() } + tag + ct
    }

    @Test
    fun keyEntryRequiresVerifiedDenonFirmwareAndExplicitInput() {
        for (identity in listOf("", "ff030009687280010001c9c3800003d08f", "ff0300096872800100042c1d800006ddcf")) {
            val other = DenonSession()
            other.feed(identity.hexBytes() + rx(0))
            assertNull(other.change(enter()))
            assertTrue(other.groups.none { it.tab == SettingTab.SOUND })
        }
        s.feed("ff0300096872800100042c1d800006de9b".hexBytes())
        s.takeOutbox()
        assertTrue((row("key") as Setting.Text).secret)
        for (id in listOf("challenge", "validate", "encrypted", "encrypted_reply", "personalised", "current_profile", "pro_eq", "pro_eq:1")) {
            assertFalse(s.allowed(id))
        }
        assertNull(s.change(enable))
        assertTrue(s.feed(rx(0) + rx(1) + rx(4)).answers.isEmpty())
        assertTrue(s.takeOutbox().isEmpty())
        for (invalid in listOf("", "not a key", "0".repeat(31), "f".repeat(33), "z".repeat(32), "!".repeat(24), "0".repeat(24))) {
            assertTrue(s.change(enter(invalid))!!.isEmpty())
            assertEquals("invalid", info("eq_status"))
            assertEquals("", (row("key") as Setting.Text).value)
        }
        val pending = s.change(enter(" AAECAwQFBgcICQoLDA0ODw== "))!!
        assertNull(s.change(enter()))
        assertTrue(s.feed(rx(0)).answers.isEmpty())
        receive(send(0, pending), rx(0))
        receive(send(1), rx(1))
        assertEquals("loading", info("eq_status"))
        assertNull(s.bandEq)
    }

    @Test
    fun editsAndSwitchMergeAndOnlyTheReadbackConfirmsTheSave() {
        start()
        assertEquals("profile_2", info("eq_profile"))
        assertEquals(Setting.Toggle("denon_eq", false), row("eq"))
        // EQ edits can preempt an optional read that has not left the queue yet.
        val optional = s.takeOutbox().single()
        val eq = s.bandEq!!
        assertEquals(listOf(400, 1000, 2200, 5000, 10000), eq.eqBandsHz)
        assertEquals(listOf(-1.5, 0.0, 0.0, 0.0, 2.5), eq.eqReport!!.gainsDb)
        assertFalse(eq.eqRestoresOnConnect)
        assertNull(eq.eqCustomFramesDb(edited, -1))
        assertNull(eq.eqCustomFramesDb(edited.drop(1), 0))
        assertNull(eq.eqCustomFramesDb(List(5) { Double.NaN }, 0))
        assertNull(eq.eqCustomFrames(List(5) { 7 }))
        assertNull(s.eqMessages(listOf(byteArrayOf(0, 0, 0, 0, 0))))
        val first = s.eqMessages(eq.eqCustomFrames(List(5) { 1 })!!)!!
        assertFalse(s.allowed(optional))
        assertTrue(s.change(enable)!!.isEmpty())
        receive(send(5, first), rx(5))
        receive(send(6), rx(6))
        val queuedSave = s.takeOutbox()
        val latest = eq.eqCustomFramesDb(edited, 0)!!
        assertTrue(s.eqMessages(latest)!!.isEmpty())
        assertNull(s.eqMessages(latest))
        receive(send(7, queuedSave), rx(7))
        assertEquals("saving", info("eq_status"))
        assertEquals(-1.5, eq.eqReport!!.gainsDb!!.first())
        receive(send(8), rx(8))
        assertSame(eq, s.bandEq)
        assertEquals(edited, eq.eqReport!!.gainsDb)
        assertEquals("ready", info("eq_status"))
        assertTrue(s.allowed(s.takeOutbox().single()))
        assertTrue(s.eqMessages(eq.eqCustomFramesDb(edited, 0)!!)!!.isEmpty())
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun rejectedProofTimeoutForgetAndEndDiscardPendingCommands() {
        start(0)
        val validate = send(1)
        receive(validate, rx(1).apply { this[lastIndex]++ })
        assertEquals("rejected", info("eq_status"))
        assertTrue(s.takeOutbox().isEmpty())
        val pending = send(0, s.change(enter())!!)
        assertTrue(s.unanswered(pending))
        assertEquals("timeout", info("eq_status"))
        assertFalse(s.unanswered(pending))
        assertTrue(s.feed(rx(0)).answers.isEmpty())
        receive(send(0, s.change(enter())!!), rx(0))
        val queued = s.takeOutbox().single()
        assertTrue(s.change(forget)!!.isEmpty())
        assertFalse(s.allowed(queued))
        assertEquals("locked", info("eq_status"))
        val next = s.change(enter())!!.single()
        assertFalse(s.allowed(queued))
        s.end()
        assertFalse(s.allowed(next))
        assertNull(s.change(enter()))
        assertNull(s.bandEq)
    }

    @Test
    fun unexpectedOrUnauthenticatedRepliesCannotEnableWrites() {
        start(1)
        val mode = send(2)
        assertTrue(s.feed(rx(2).apply { this[7] = 6 }).answers.isEmpty())
        assertTrue(s.feed(rx(2).apply { this[6] = 0 }).answers.isEmpty())
        receive(mode, rx(2).apply { this[10]++ })
        assertEquals("failed", info("eq_status"))
        assertNull(s.change(enable))
        assertNull(s.bandEq)
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun profileChangeCancelsAnUnsentSaveAndReadsNeutralSlot() {
        start()
        val old = s.bandEq!!
        receive(send(5, s.change(enable)!!), rx(5))
        receive(send(6), rx(6))
        val save = s.takeOutbox().single()
        s.feed("ff0300036872000e000001".hexBytes())
        assertFalse(s.allowed(save))
        assertNull(s.bandEq)
        val mode = s.takeOutbox().single()
        s.bytes(mode)
        receive(mode, reply(13, byteArrayOf(1)))
        val fetch = s.takeOutbox().single()
        val frame = s.bytes(fetch)
        val j0 = nonce + byteArrayOf(0, 0, 0, 8)
        assertArrayEquals("018103".hexBytes(), DenonPerlGcm.open(key, j0, byteArrayOf(), frame.copyOfRange(24, frame.size), frame.copyOfRange(8, 24)))
        receive(fetch, reply(14, original))
        assertEquals("neutral", info("eq_profile"))
        assertNull(s.eqMessages(old.eqCustomFramesDb(edited, 0)!!))
        assertTrue(s.allowed(s.takeOutbox().single()))
    }

    @Test
    fun profileEventDuringAnOutstandingReadDiscardsItsCurve() {
        start(3)
        val fetch = send(4)
        s.feed("ff0300036872000e000302".hexBytes())
        assertTrue(s.takeOutbox().isEmpty())
        receive(fetch, rx(4))
        assertNull(s.bandEq)
        receive(send(5), rx(5))
        receive(send(6), reply(12, byteArrayOf(-1)))
        assertEquals("failed", info("eq_status"))
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun aSuccessfulAckWithAnUnchangedCurveFailsClosed() {
        start()
        receive(send(5, s.change(enable)!!), rx(5))
        receive(send(6), rx(6))
        val save = s.takeOutbox().single()
        s.bytes(save)
        receive(save, rx(7))
        receive(send(8), reply(14, original))
        assertNull(s.bandEq)
        assertEquals("failed", info("eq_status"))
        assertTrue(s.takeOutbox().isEmpty())
    }

    /** Continue the fixed EQ transcript with a simulated, authenticated peer. Assert every inner request. */
    private var tx = 5
    private var rx = 11
    private fun sendInner(expected: String, messages: List<String> = s.takeOutbox(), delay: Long = 0): String {
        val id = messages.single()
        assertEquals(delay, s.delayBeforeMs(id))
        val frame = s.bytes(id)
        val plain = DenonPerlGcm.open(
            key, nonce + byteArrayOf(0, 0, 0, tx.toByte()), byteArrayOf(),
            frame.copyOfRange(24, frame.size), frame.copyOfRange(8, 24),
        )!!
        assertEquals(expected, plain.toHexString())
        tx += 1 + plain.size / 16
        return id
    }

    private fun exchange(
        expected: String, response: String, messages: List<String> = s.takeOutbox(), status: Byte = 0, delay: Long = 0,
    ) {
        val id = sendInner(expected, messages, delay)
        val data = response.hexBytes()
        val answer = reply(rx, data, status)
        if (response.isEmpty() && status.toInt() == 0) answer[6] = 0xa0.toByte()
        rx += 1 + (1 + data.size) / 16
        receive(id, answer)
    }

    private fun deviceReads() {
        exchange("0166", "01010200")
        exchange("0087", "1234fd00")
        exchange("0185", "010100")
    }

    private fun checkProfile(messages: List<String>) {
        exchange("0042", "00", messages)
        exchange("0041", "01")
    }

    private val present = "01" + "61".repeat(32)
    private val empty = "00".repeat(33)
    private val third = SettingChange.Choice("denon_profile", "profile_3")
    private val turnOff = SettingChange.Toggle("denon_personalised", false)
    private val event = "ff0300036872000e000302".hexBytes()

    private fun profileReads(slot: Int = 1, first: String = empty, second: String = present, last: String = present) {
        deviceReads()
        if (slot != 3) {
            exchange("011e0$slot", "0301")
            exchange("017a0$slot", "00")
            exchange("01730$slot", "0812130b0d0c0000")
            exchange("011b0$slot", "01")
            exchange("01020$slot", "06")
        }
        exchange("001a00", first)
        exchange("001a01", second)
        exchange("001a02", last)
        if (slot != 3) exchange("017d", hosts)
    }

    // Two hosts: the first has the calls, the second the music.
    private val hosts = "090505" + "50686f6e65" + "4c6170746f"

    @Test
    fun switchChecksAnOccupiedSlotAndReloadsTheWholeProfileDespiteItsOwnIndications() {
        start()
        val previous = s.bandEq!!
        assertNull(s.change(third))
        profileReads()
        assertEquals(listOf("profile_2", "profile_3"), (row("profile") as Setting.Choice).options)
        for (bad in listOf("3", "profile_03", "profile_1", "profile_2", "profile_9")) {
            assertNull(s.change(third.copy(option = bad)))
        }
        assertEquals("2: " + "a".repeat(32) + "\n3: " + "a".repeat(32), info("profiles"))
        assertEquals("Phone \u260F\nLapto \u266B", info("hosts"))
        exchange("001a02", present, s.change(third)!!)
        assertNull(s.change(third))
        assertNull(s.change(enable))
        assertNull(s.change(SettingChange.Toggle("denon_immersion", false)))
        exchange("0042", "00")
        exchange("0041", "01")
        val sent = sendInner("001b02")
        s.feed(event)
        assertTrue(s.takeOutbox().isEmpty())
        receive(sent, reply(rx++, byteArrayOf()))
        s.feed(event)
        exchange("0042", "00", delay = 600)
        exchange("0041", "02")
        assertNull(s.bandEq)
        assertNull(row("immersion"))
        assertNull(row("left_tap"))
        exchange("018102", original.toHexString())
        assertNull(s.eqMessages(previous.eqCustomFramesDb(edited, 0)!!))
        profileReads(slot = 2)
        assertEquals("profile_3", (row("profile") as Setting.Choice).value)
        assertEquals("ready", info("eq_status"))
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun neutralAndPersonalisedHaveSeparateCurvesAndControls() {
        start()
        profileReads()
        for (off in listOf(true, false)) {
            val before = if (off) "00" else "01"
            val after = if (off) "01" else "00"
            assertNull(s.change(turnOff.copy(on = off)))
            exchange("001a01", present, s.change(turnOff.copy(on = !off))!!)
            exchange("0042", before)
            exchange("0041", "01")
            exchange("000c$after", "")
            exchange("0042", after, delay = 600)
            exchange("0041", "01")
            val slot = if (off) 3 else 1
            assertNull(s.bandEq)
            assertNull(row("personalised"))
            exchange("01810$slot", original.toHexString())
            profileReads(slot)
            if (off) {
                assertNull(row("profile"))
                assertNull(row("immersion"))
                assertNull(s.set(Command.ANC_MODE, 1))
                assertNull(s.change(third))
                assertEquals("neutral", info("eq_profile"))
                exchange("0041", "01")
                exchange("017d", hosts)
            } else {
                assertEquals("profile_2", (row("profile") as Setting.Choice).value)
                assertEquals(Setting.Toggle("denon_immersion", true), row("immersion"))
            }
            assertEquals(Setting.Toggle("denon_personalised", !off), row("personalised"))
            assertTrue(s.takeOutbox().isEmpty())
        }
    }

    @Test
    fun missingAndMalformedProfilesDoNotPermitSwitchesOrDisableOtherSettings() {
        start()
        profileReads(first = "01", second = empty, last = "02" + "00".repeat(32))
        assertNull(row("profile"))
        assertNull(row("personalised"))
        assertNull(s.change(turnOff))
        assertNull(s.change(third))
        assertEquals("ready", info("eq_status"))
        assertEquals("one", (row("pause") as Setting.Choice).value)
    }

    @Test
    fun anotherProfileIsDeletedOnlyAfterItsChecksAndTheReadBack() {
        start()
        profileReads()
        // The selected profile (2) is never offered.
        assertNull(row("delete_profile_2"))
        assertNull(s.change(SettingChange.Press("denon_delete_profile_2")))
        val press = SettingChange.Press("denon_delete_profile_3")
        exchange("001a02", present, s.change(press)!!)
        assertNull(s.change(press))
        assertNull(s.change(third))
        exchange("0042", "00")
        exchange("0041", "01")
        val sent = sendInner("004402")
        receive(sent, reply(rx++, byteArrayOf()))
        exchange("001a02", empty, delay = 600)
        assertNull(row("delete_profile_3"))
        assertEquals("2: " + "a".repeat(32), info("profiles"))
        assertEquals("ready", info("eq_status"))
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun aDeletedDestinationNeverProducesAWrite() {
        start()
        profileReads()
        exchange("001a02", empty, s.change(third)!!)
        assertEquals("failed", info("eq_status"))
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun aChangedSourceSlotStopsTheModeWrite() {
        start()
        profileReads()
        exchange("001a01", present, s.change(turnOff)!!)
        exchange("0042", "00")
        exchange("0041", "02")
        assertEquals("failed", info("eq_status"))
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun externalProfileEventCancelsAnUnsentSwitch() {
        start()
        profileReads()
        exchange("001a02", present, s.change(third)!!)
        exchange("0042", "00")
        exchange("0041", "01")
        val pending = s.takeOutbox().single()
        s.feed(event)
        assertFalse(s.allowed(pending))
        assertNull(row("personalised"))
        exchange("0042", "00")
        exchange("0041", "02")
        exchange("018102", original.toHexString())
        assertNull(s.change(turnOff))
    }

    @Test
    fun successfulSwitchAckWithoutAnActualProfileChangeFailsClosed() {
        start()
        profileReads()
        exchange("001a02", present, s.change(third)!!)
        exchange("0042", "00")
        exchange("0041", "01")
        exchange("001b02", "")
        s.feed(event)
        exchange("0042", "00", delay = 600)
        exchange("0041", "01")
        assertEquals("failed", info("eq_status"))
        assertNull(row("personalised"))
        assertNull(s.change(third))
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun noiseModesRecheckProfileAndVerifyBothRegistersAfterEachWrite() {
        assertNull(s.set(Command.ANC_MODE, 1))
        start()
        profileReads()
        assertEquals(listOf(0, 1, 2), s.state.noiseModeValues)
        assertEquals(Value.Number(1), s.state.values[Command.ANC_MODE])
        assertNull(s.set(Command.ANC_MODE, 3))
        assertNull(s.set(Command.FIRMWARE_VERSION, 0))
        checkProfile(s.set(Command.ANC_MODE, 2)!!)
        noiseReads("01", "06")
        exchange("01010100", "")
        noiseReads("01", "00", verify = true)
        assertEquals(Value.Number(2), s.state.values[Command.ANC_MODE])
        checkProfile(s.set(Command.ANC_MODE, 0)!!)
        noiseReads("01", "00")
        exchange("01010106", "")
        noiseReads("01", "06", verify = true)
        exchange("011a0100", "")
        noiseReads("00", "06", verify = true)
        assertEquals(Value.Number(0), s.state.values[Command.ANC_MODE])
        checkProfile(s.set(Command.ANC_MODE, 2)!!)
        noiseReads("00", "06")
        exchange("011a0101", "")
        noiseReads("01", "06", verify = true)
        exchange("01010100", "")
        noiseReads("01", "00", verify = true)
        assertEquals(Value.Number(2), s.state.values[Command.ANC_MODE])
        assertTrue(s.takeOutbox().isEmpty())
        s.change(forget)
        assertFalse(s.state.supports(Command.ANC_MODE))
        assertNull(s.set(Command.ANC_MODE, 0))
    }

    private fun noiseReads(enabled: String, level: String, verify: Boolean = false) {
        exchange("011b01", enabled, delay = if (verify) 600 else 0)
        exchange("010201", level)
    }

    @Test
    fun noiseIndicationsRereadBothBytesAndRejectUnrecognisedLevels() {
        start()
        profileReads()
        val indication = "ff0300036872000e000700".hexBytes()
        s.feed(indication)
        assertEquals(Value.Number(1), s.state.values[Command.ANC_MODE])
        noiseReads("01", "00")
        assertEquals(Value.Number(2), s.state.values[Command.ANC_MODE])
        s.feed(indication)
        noiseReads("01", "03")
        assertFalse(s.state.supports(Command.ANC_MODE))
        assertNull(s.set(Command.ANC_MODE, 1))
        assertEquals("ready", info("eq_status"))
        s.feed(indication)
        exchange("011b01", "", status = 1)
        exchange("010201", "06")
        assertFalse(s.state.supports(Command.ANC_MODE))
    }

    @Test
    fun wrongNoiseReadBackStopsBeforeTheSecondWrite() {
        start()
        profileReads()
        checkProfile(s.set(Command.ANC_MODE, 0)!!)
        noiseReads("01", "00")
        exchange("01010106", "")
        noiseReads("01", "00", verify = true)
        assertEquals("failed", info("eq_status"))
        assertTrue(s.takeOutbox().isEmpty())
        assertFalse(s.state.supports(Command.ANC_MODE))
    }

    @Test
    fun failedSecondNoiseWriteDropsTheNextEditWithoutRetrying() {
        start()
        profileReads()
        checkProfile(s.set(Command.ANC_MODE, 2)!!)
        noiseReads("00", "06")
        exchange("011a0101", "")
        noiseReads("01", "06", verify = true)
        assertTrue(s.set(Command.ANC_MODE, 0)!!.isEmpty())
        exchange("01010100", "", status = 1)
        assertEquals("failed", info("eq_status"))
        assertFalse(s.state.supports(Command.ANC_MODE))
        assertTrue(s.takeOutbox().isEmpty())
        assertNull(s.set(Command.ANC_MODE, 1))
    }

    @Test
    fun noiseChangesAreDroppedOnProfileEventsEvenBetweenWrites() {
        start()
        profileReads()
        checkProfile(s.set(Command.ANC_MODE, 0)!!)
        noiseReads("01", "00")
        exchange("01010106", "")
        noiseReads("01", "06", verify = true)
        val queued = s.takeOutbox().single()
        s.feed(event)
        assertFalse(s.allowed(queued))
        assertNull(s.set(Command.ANC_MODE, 0))
        assertFalse(s.state.supports(Command.ANC_MODE))
        exchange("0042", "00")
        exchange("0041", "00")
        exchange("018100", original.toHexString())
    }

    @Test
    fun pairingRequiresExplicitActionAndDoesNotRepeat() {
        val press = SettingChange.Press("denon_pair")
        assertNull(s.change(press))
        start()
        assertEquals(Setting.Action("denon_pair"), row("pair"))
        assertNull(s.change(SettingChange.Toggle("denon_pair", true)))
        val action = s.change(press)!!
        assertNull(s.change(press))
        exchange("00be0078", "", action)
        assertEquals("ready", info("eq_status"))
        deviceReads()
        val queued = s.change(press)!!.single()
        s.change(forget)
        assertFalse(s.allowed(queued))
        assertNull(s.change(press))
    }

    @Test
    fun immersionAndSpatialWritesAreCheckedAgainstTheActiveProfile() {
        start()
        deviceReads()
        exchange("011e01", "0300")
        exchange("017a01", "00")
        val level = SettingChange.Level("denon_immersion_level", 5)
        assertNull(s.change(level))
        checkProfile(s.change(SettingChange.Toggle("denon_immersion", true))!!)
        exchange("011e01", "0300")
        exchange("011d01ff01", "")
        exchange("011e01", "0301", delay = 600)
        assertNull(s.change(level.copy(value = 7)))
        checkProfile(s.change(level)!!)
        exchange("011e01", "0301")
        exchange("011d010501", "")
        exchange("011e01", "0501", delay = 600)
        assertEquals(Setting.Level(level.key, 5, 0, 6), row("immersion_level"))
        checkProfile(s.change(SettingChange.Toggle("denon_spatial", true))!!)
        exchange("017a01", "00")
        exchange("017b0101", "")
        exchange("017a01", "01", delay = 600)
        assertEquals(Setting.Toggle("denon_spatial", true), row("spatial"))
    }

    @Test
    fun buttonMappingsPreserveOtherGesturesAndRespectTheModelAndHoldRestrictions() {
        start()
        deviceReads()
        exchange("011e01", "0300")
        exchange("017a01", "00")
        val original = "0812130b0d0c0000"
        exchange("017301", original)
        val left = row("left_tap_hold") as Setting.Choice
        assertEquals("down", left.value)
        assertFalse("spatial" in left.options)
        assertNull(s.change(SettingChange.Choice(left.key, "spatial")))
        assertNull(s.change(SettingChange.Choice("denon_right_triple", "gaming")))
        val spatial = SettingChange.Choice("denon_right_triple", "spatial")
        assertNull(DenonPerlButtons(false).edit(original.hexBytes(), spatial))
        checkProfile(s.change(spatial)!!)
        // A separate tap changed since the first read. Keep it in the full-map write.
        exchange("017301", "0212130b0d0c0000")
        exchange("0174010212130b0d0c0018", "")
        exchange("017301", "0212130b0d0c0018")
        assertEquals("spatial", (row("right_triple") as Setting.Choice).value)
        assertEquals("play_pause", (row("left_tap") as Setting.Choice).value)
        assertFalse(DenonPerlButtons(true).valid("0812130b0d0c00ff".hexBytes()))
        assertFalse(DenonPerlButtons(true).valid("0812130b0d0c".hexBytes()))
    }

    @Test
    fun profileChangesDiscardUnsentImmersionWrites() {
        start()
        deviceReads()
        exchange("011e01", "0201")
        val change = SettingChange.Level("denon_immersion_level", 4)
        checkProfile(s.change(change)!!)
        exchange("011e01", "0201")
        val queued = s.takeOutbox().single()
        s.feed("ff0300036872000e000302".hexBytes())
        assertFalse(s.allowed(queued))
        assertNull(s.change(change))
        assertNull(row("immersion"))
        exchange("0042", "01")
        exchange("018103", original.toHexString())
        deviceReads()
        assertNull(row("immersion"))
        assertNull(row("spatial"))
    }

    @Test
    fun standardPerlAndEarlierProHaveControlsWithoutProEq() {
        for (identity in listOf("ff030009687280010001c9c3800003d090", "ff0300096872800100042c1d800006de9a")) {
            val other = DenonSession { nonce }
            other.feed(identity.hexBytes())
            other.takeOutbox()
            var messages = other.change(enter())!!
            for (i in 0..3) {
                val frame = other.bytes(messages.single())
                assertArrayEquals(steps[i].str("tx").hexBytes(), frame)
                other.feed(rx(i))
                messages = other.takeOutbox()
            }
            assertNull(other.bandEq)
            assertNull(other.change(enable))
            val first = other.bytes(messages.single())
            assertEquals("0166", DenonPerlGcm.open(
                key, nonce + byteArrayOf(0, 0, 0, 4), byteArrayOf(), first.copyOfRange(24, first.size), first.copyOfRange(8, 24),
            )!!.toHexString())
        }
        val perl = DenonPerlControls(false, 0)
        val queries = buildList {
            while (perl.nextRead != null) add(perl.nextRead!!.also { perl.receive(it, null) })
        }
        assertFalse(DenonPerlControls.Field.MULTIPOINT in queries)
    }

    @Test
    fun gainModesUseOneSignedByteAndVerifyBalanceAndPromptVolumeToo() {
        start()
        deviceReads()
        val change = SettingChange.Choice("denon_output", "normal")
        assertEquals(listOf("limited", "normal", "high"), (row("output") as Setting.Choice).options)
        assertEquals("limited", (row("output") as Setting.Choice).value)
        assertNull(s.change(change.copy(option = "medium")))
        exchange("0087", "4321fdf6", s.change(change)!!)
        exchange("008800", "")
        exchange("0087", "432100f6")
        assertEquals("low", (row("prompt") as Setting.Choice).value)
        exchange("0087", "432100f6", s.change(change.copy(option = "high"))!!)
        exchange("008806", "")
        exchange("0087", "432106f6")
        assertEquals("high", (row("output") as Setting.Choice).value)
        exchange("0087", "432106f6", s.change(change.copy(option = "limited"))!!)
        exchange("0088fd", "")
        exchange("0087", "4321fd00")
        assertEquals("failed", info("eq_status"))
    }

    @Test
    fun nonstandardAttenuationHidesOnlyTheGainChoiceAndCancelsAQueuedWrite() {
        start()
        deviceReads()
        val gain = SettingChange.Choice("denon_output", "high")
        exchange("0087", "1234ff0a", s.change(gain)!!)
        assertNull(row("output"))
        assertNull(s.change(gain))
        assertEquals("high", (row("prompt") as Setting.Choice).value)
        exchange("011e01", "0201")
    }

    @Test
    fun headDetectionSettingsEditOneByteAtATimeAgainstFreshRecords() {
        start()
        deviceReads()
        val resume = SettingChange.Choice("denon_resume", "both")
        val sleep = SettingChange.Choice("denon_sleep", "one")
        val transparency = SettingChange.Toggle("denon_removal_transparency", false)
        assertEquals("one", (row("resume") as Setting.Choice).value)
        assertEquals("both", (row("sleep") as Setting.Choice).value)
        assertEquals(Setting.Toggle(transparency.key, false), row("removal_transparency"))
        assertNull(s.change(resume.copy(option = "sometimes")))
        assertNull(s.change(sleep.copy(key = transparency.key)))
        exchange("0166", "00010201", s.change(resume)!!)
        assertTrue(s.change(sleep)!!.isEmpty())
        assertTrue(s.change(transparency)!!.isEmpty())
        exchange("016700020201", "")
        exchange("0166", "00020201")
        exchange("0166", "00020201")
        exchange("016700020101", "")
        exchange("0166", "00020101")
        exchange("0166", "00020101")
        exchange("016700020100", "")
        exchange("0166", "00020100")
        assertEquals("never", (row("pause") as Setting.Choice).value)
        assertEquals("both", (row("resume") as Setting.Choice).value)
        assertEquals("one", (row("sleep") as Setting.Choice).value)
        assertEquals(Setting.Toggle(transparency.key, false), row("removal_transparency"))
        assertEquals("ready", info("eq_status"))
    }

    @Test
    fun freshChecksPreserveSiblingFieldsAndQueueUserChanges() {
        val pause = SettingChange.Choice("denon_pause", "both")
        val prompt = SettingChange.Choice("denon_prompt", "low")
        val takeover = SettingChange.Toggle("denon_takeover", true)
        start()
        assertNull(s.change(pause))
        deviceReads()
        assertEquals("one", (row("pause") as Setting.Choice).value)
        assertEquals("medium", (row("prompt") as Setting.Choice).value)
        assertNull(s.change(pause.copy(option = "invalid")))
        assertNull(s.change(SettingChange.Toggle("denon_multipoint", false)))
        exchange("0166", "01010201", s.change(pause)!!)
        assertTrue(s.change(prompt.copy(option = "high"))!!.isEmpty())
        assertTrue(s.change(prompt)!!.isEmpty())
        assertTrue(s.change(takeover)!!.isEmpty())
        exchange("016702010201", "")
        assertEquals("one", (row("pause") as Setting.Choice).value)
        exchange("0166", "02010201")
        assertEquals("both", (row("pause") as Setting.Choice).value)
        exchange("0087", "1234fd00")
        exchange("0176f6", "")
        exchange("0087", "1234fdf6")
        assertEquals("low", (row("prompt") as Setting.Choice).value)
        exchange("0185", "010000")
        exchange("0184010001", "")
        exchange("0185", "010001")
        assertEquals(Setting.Toggle("denon_takeover", true), row("takeover"))
        exchange("0185", "010001", s.change(SettingChange.Choice("denon_multipoint", "off"))!!)
        exchange("0184000001", "")
        exchange("0185", "000001")
        assertNull(row("takeover"))
        assertNull(s.change(takeover))
        assertEquals("ready", info("eq_status"))
    }

    @Test
    fun optionalReadFailuresHideRowsButBadVerificationLocksAllWrites() {
        start()
        exchange("0166", "0101")
        exchange("0087", "", status = 1)
        exchange("0185", "010000")
        assertNull(row("pause"))
        assertNull(row("prompt"))
        assertNull(s.change(SettingChange.Choice("denon_prompt", "high")))
        val change = SettingChange.Toggle("denon_takeover", true)
        exchange("0185", "010000", s.change(change)!!)
        exchange("0184010001", "")
        exchange("0185", "010000")
        assertNull(s.change(change))
        assertNull(s.bandEq)
        assertEquals("failed", info("eq_status"))
    }

    @Test
    fun anUnknownCurveHidesOnlyTheEqualizer() {
        start(3)
        val read = send(4)
        receive(read, reply(4, original.copyOf().apply { this[0] = 0x7f }))
        assertNull(s.bandEq)
        assertNull(row("eq"))
        assertEquals("ready", info("eq_status"))
        assertEquals("profile_2", info("eq_profile"))
        assertTrue(s.allowed(s.takeOutbox().single()))
    }

    @Test
    fun rejectUnknownLayoutsAndKeepUntouchedFieldsByteForByte() {
        assertNull(DenonProEq.parse(original.dropLast(1).toByteArray()))
        for (offset in listOf(0, 2, 4, 6, 10, 16, 22, 23, 26, 30, 31)) {
            assertNull(DenonProEq.parse(original.copyOf().apply { this[offset] = 0x7f }), "offset $offset")
        }
        val fine = original.copyOf().apply { this[32] = 5 } // unrounded gain on the first band
        val eq = DenonProEq.parse(fine)!!
        val expected = fine.copyOf().apply { this[8] = 0 }
        assertArrayEquals(expected, eq.psKey(eq.initial.copy(enabled = true)))
    }
}
