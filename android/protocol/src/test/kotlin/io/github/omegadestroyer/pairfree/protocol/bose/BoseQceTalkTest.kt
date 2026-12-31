package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.repoFile
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiProto
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyWire
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Frames are synthetic. The session has to correlate the actual requests, even in these simulations. */
class BoseQceTalkTest {
    private val vectors = Json.parseToJsonElement(repoFile("data/bose/qce_test_vectors.json").readText()).jsonObject
    private fun vector(k: String) = vectors.getValue(k).jsonPrimitive.content.hexBytes()
    private fun reply(k: String) = vectors.getValue("replies").jsonObject.getValue(k).jsonPrimitive.content.hexBytes()
    private val mode = Command.ANC_MODE
    private fun code(label: String) = mode.labels.entries.single { it.value == label }.key
    private fun response(request: BragiRpc, body: ByteArray, type: Int = SkullcandyRpc.RESPONSE) =
        request.copy(type = type, body = body).frame().bytes()

    private fun open(writes: Boolean = true) = BoseQceTalk(writes).also { talk ->
        val frames = vectors.getValue("opening").jsonArray
        assertEquals(frames.size, talk.start().size)
        talk.start().forEachIndexed { i, msg ->
            assertTrue(talk.allowed(msg))
            assertArrayEquals(frames[i].jsonPrimitive.content.hexBytes(), talk.bytes(msg))
        }
    }

    private fun ready() = open().apply { feed(reply("device") + reply("capabilities") + reply("quiet")) }

    @Test
    fun prototypeReadsWithoutAdvertisingAControlOrAllowingWrites() {
        val talk = open(writes = false)
        talk.feed(reply("device") + reply("capabilities") + reply("quiet") + reply("battery"))
        assertTrue(talk.confirmedModel)
        assertEquals(2, talk.active)
        assertTrue(talk.diagnostic.contains("active=2"))
        assertFalse(talk.canWrite)
        assertFalse(talk.state.supports(mode))
        assertNull(talk.set(mode, code("off")))
        assertEquals(88, talk.state.batteryLeft)
        assertEquals(73, talk.state.batteryRight)
        assertTrue(talk.takeReadBacks().isEmpty())
        assertTrue(talk.poll().all { (it.service to it.method) in setOf(4 to 1, 2 to 3) })
    }

    @Test
    fun repliesCanArriveInPiecesAndAreTranslatedIntoPairFreeCodes() {
        val joined = reply("device") + reply("capabilities") + reply("quiet")
        for (i in 0..joined.size) {
            val talk = open()
            talk.feed(joined.copyOfRange(0, i))
            talk.feed(joined.copyOfRange(i, joined.size))
            assertEquals(code("anc"), talk.state.number(mode))
            talk.feed(reply("aware"))
            assertEquals(code("transparency"), talk.state.number(mode))
            talk.feed(reply("off"))
            assertEquals(code("off"), talk.state.number(mode))
        }
    }

    @Test
    fun onlyWritesModeAndActivationAndWaitsForActualState() {
        val talk = ready()
        assertNull(talk.set(mode, code("anc")))
        assertNull(talk.set(Command.ANC_LEVEL, 2))
        assertNull(talk.set(mode, 128))
        val change = talk.set(mode, code("transparency"))!!.single()
        assertFalse(talk.allowed(change.copy(method = 7)))
        assertFalse(talk.allowed(change.copy(body = change.body + "1801".hexBytes())))
        assertFalse(talk.allowed(change.copy(service = 25)))
        assertArrayEquals(vector("change_aware"), talk.bytes(change))
        assertFalse(talk.allowed(change))
        assertNull(talk.set(mode, code("off")))
        talk.feed(vector("ack_aware"))
        assertEquals(code("anc"), talk.state.number(mode))
        assertArrayEquals(vector("read_back"), talk.bytes(talk.takeReadBacks().single()))
        assertTrue(talk.takeReadBacks().isEmpty())
        talk.feed(vector("read_back_aware"))
        assertEquals(code("transparency"), talk.state.number(mode))

        val off = talk.set(mode, code("off"))!!.single()
        assertArrayEquals("08011001".hexBytes(), off.body)
        talk.bytes(off)
        talk.feed(reply("off") + response(off, byteArrayOf(0), SkullcandyRpc.STATUS))
        assertEquals(code("off"), talk.state.number(mode))
        val quiet = talk.set(mode, code("anc"))!!.single()
        assertArrayEquals("08021001".hexBytes(), quiet.body)
    }

    @Test
    fun noModeCanBeSetUntilModelCapabilitiesAndModeHaveAllBeenRead() {
        val talk = open()
        talk.feed(reply("quiet"))
        assertNull(talk.set(mode, code("off")))
        talk.feed(reply("device"))
        assertNull(talk.set(mode, code("off")))
        talk.feed(response(talk.start()[1], "0a00".hexBytes()))
        assertNull(talk.set(mode, code("off")))
        talk.feed(reply("capabilities"))
        assertTrue(talk.canWrite)
    }

    @Test
    fun ignoresUnsentWrongTagsWrongMethodsAndCorruptFrames() {
        val talk = BoseQceTalk(true)
        talk.feed(reply("device") + reply("capabilities") + reply("quiet"))
        assertNull(talk.active)
        talk.start().forEach { talk.bytes(it) }
        talk.feed(reply("device") + reply("capabilities"))
        val sub = talk.start()[2]
        talk.feed(response(sub.copy(tag = 123), byteArrayOf(8, 2)))
        talk.feed(response(sub.copy(method = 3), byteArrayOf(8, 2)))
        talk.feed(response(sub.copy(service = 2), byteArrayOf(8, 2)))
        talk.feed(reply("quiet").apply { this[lastIndex] = 0 })
        assertFalse(talk.canWrite)
        assertNull(talk.active)
        talk.feed(reply("aware"))
        assertTrue(talk.canWrite)
        // An invalid protobuf is discarded without interpreting its partial fields.
        talk.feed(response(sub, "08010a80".hexBytes()))
        assertEquals(3, talk.active)
    }

    @Test
    fun unknownMissingAmbiguousAndOverflowingModesNeverBecomeOff() {
        val talk = ready()
        for (body in listOf("", "0800", "0863", "08010802", "088180808010", "0a0101")) {
            talk.feed(reply("quiet"))
            talk.feed(response(talk.start()[2], body.hexBytes()))
            assertNull(talk.active)
            assertFalse(talk.state.supports(mode))
            assertNull(talk.set(mode, code("off")))
        }
    }

    @Test
    fun identityAndAccessChecksFailClosedAndNeverLogDeviceInfo() {
        val secret = "private-serial"
        for (bad in listOf(
            BragiProto.text(4, "Bose QC Ultra Earbuds"),
            BragiProto.text(4, "Lando"),
            BragiProto.text(4, "Brussels") + BragiProto.bool(12, true),
            BragiProto.text(4, "Brussels") + "6002".hexBytes(),
            BragiProto.text(4, "Brussels") + "60006001".hexBytes(),
        )) {
            val talk = open()
            val info = response(talk.start()[0], bad + BragiProto.text(8, secret))
            val fed = talk.feed(info + reply("capabilities") + reply("quiet"))
            assertTrue(fed.answers.all { (it as BragiRpc).body.isEmpty() })
            assertFalse(talk.diagnostic.contains(secret))
            assertFalse(talk.canWrite)
            assertNull(talk.set(mode, code("off")))
        }
    }

    @Test
    fun rejectionInvalidatesQueuedChangesAndLaterRepliesCannotRestoreAccess() {
        val talk = ready()
        val change = talk.set(mode, code("off"))!!.single()
        val denied = response(talk.start()[2], byteArrayOf(41), SkullcandyRpc.STATUS)
        talk.feed(denied + reply("quiet"))
        assertFalse(talk.canWrite)
        assertFalse(talk.allowed(change))
        assertFalse(talk.state.supports(mode))
        assertTrue(talk.poll().isEmpty())
        assertTrue(talk.diagnostic.contains("denied=true"))
    }

    @Test
    fun missingRequiredOpeningReadsUseTheConnectionRetryBudget() {
        for (index in 0..1) {
            val talk = open()
            val read = talk.start()[index]
            assertTrue(talk.feed(response(read, byteArrayOf(0), SkullcandyRpc.STATUS)).answers.isEmpty())
            talk.unanswered(read)
            assertTrue(talk.closeRequested())
            assertEquals(0, talk.pacing.resends)
        }
        val talk = ready()
        // A reply may have arrived before Conversation started waiting. Optional battery can time out too.
        talk.start().forEach { talk.unanswered(it) }
        assertFalse(talk.closeRequested())
        assertTrue(talk.canWrite)
    }

    @Test
    fun statusAloneCannotFinishAReadbackOrLeaveTheNextWriteBlocked() {
        val talk = ready()
        val change = talk.set(mode, code("transparency"))!!.single()
        talk.bytes(change)
        assertTrue(talk.answers(change, talk.feed(vector("ack_aware")).answers.single()))
        val read = talk.takeReadBacks().single()
        talk.bytes(read)
        assertTrue(talk.feed(response(read, byteArrayOf(0), SkullcandyRpc.STATUS)).answers.isEmpty())
        assertTrue(talk.unanswered(read))
        assertFalse(talk.closeRequested())
        assertTrue(talk.feed(vector("read_back_aware")).answers.isEmpty())
        assertNull(talk.active)
        val next = talk.poll().first()
        talk.bytes(next)
        talk.feed(response(next, byteArrayOf(8, 2)))
        assertTrue(talk.set(mode, code("off")) != null)
    }

    @Test
    fun newerSubscriptionStateSurvivesLateOrDuplicatePollReplies() {
        for (replyFirst in listOf(true, false)) {
            val talk = ready()
            val poll = talk.poll().first()
            talk.bytes(poll)
            val older = response(poll, byteArrayOf(8, 2))
            if (replyFirst) talk.feed(older)
            talk.feed(reply("aware"))
            talk.feed(older)
            assertFalse(talk.unanswered(poll))
            assertEquals(code("transparency"), talk.state.number(mode))
        }
    }

    @Test
    fun readbackTimeoutRemovesStaleStateUntilAnUpdate() {
        val talk = ready()
        talk.bytes(talk.set(mode, code("transparency"))!!.single())
        talk.feed(vector("ack_aware"))
        val read = talk.takeReadBacks().single()
        talk.bytes(read)
        assertTrue(talk.unanswered(read))
        assertFalse(talk.state.supports(mode))
        talk.feed(reply("off"))
        assertTrue(talk.canWrite)
        assertEquals(code("off"), talk.state.number(mode))
    }

    @Test
    fun unknownIdentityValuesStayOutOfReportsAndDeviceState() {
        val talk = open()
        val body = BragiProto.text(4, "Alice") + BragiProto.text(11, "583729")
        talk.feed(response(talk.start()[0], body) + reply("capabilities") + reply("quiet"))
        assertFalse(talk.diagnostic.contains("Alice"))
        assertFalse(talk.diagnostic.contains("583729"))
        assertNull(talk.state.modelName)
        assertFalse(talk.canWrite)
    }

    @Test
    fun secureFramesRemainOpaqueAndDisableFurtherRequests() {
        val talk = ready()
        val opaque = talk.start()[2].frame().copy(protocol = SkullcandyWire.SECURE_RPC)
        talk.feed(opaque.bytes())
        assertFalse(talk.canWrite)
        assertNull(talk.set(mode, code("off")))
        assertTrue(talk.poll().isEmpty())
        assertTrue(talk.diagnostic.contains("last=secure"))
    }

    @Test
    fun aReadbackForAnEarlierTapCannotInvalidateALaterWrite() {
        val talk = ready()
        talk.bytes(talk.set(mode, code("off"))!!.single())
        val old = talk.takeReadBacks().single()
        talk.feed(reply("off"))
        val newest = talk.set(mode, code("anc"))!!.single()
        assertFalse(talk.allowed(old))
        assertTrue(talk.allowed(newest))
        talk.bytes(newest)
        assertTrue(talk.allowed(talk.takeReadBacks().single()))
    }

    @Test
    fun latePollingReadsCannotOverrideANewModeSelection() {
        val talk = ready()
        val poll = talk.poll().first()
        talk.bytes(poll)
        val write = talk.set(mode, code("off"))!!.single()
        talk.feed(response(poll, "0803".hexBytes()))
        assertEquals(2, talk.active)
        assertTrue(talk.allowed(write))
    }

    @Test
    fun wrappingTagsNeverClobberTheModeSubscription() {
        val talk = ready()
        repeat(260) {
            val poll = talk.poll()
            assertTrue(poll.all { it.tag in 4..255 })
            poll.forEach { talk.bytes(it) }
        }
        talk.feed(reply("off"))
        assertEquals(1, talk.active)
    }

    @Test
    fun invalidBatteryLevelsAndUnknownSidesAreNotGuessed() {
        val talk = ready()
        val battery = talk.start().last()
        talk.feed(response(battery, "0a04080110650a0408001032".hexBytes()))
        assertNull(talk.state.batteryLeft)
        assertNull(talk.state.batteryRight)
        talk.feed(response(battery, "0a0408021000".hexBytes()))
        assertEquals(0, talk.state.batteryLeft)
        assertNull(talk.state.batteryRight)
    }
}
