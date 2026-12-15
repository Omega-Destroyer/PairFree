package io.github.omegadestroyer.pairfree.protocol.yandex

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.repoFile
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

/** The conversation of data/yandex/research/vectors.json: the requests the HCI capture holds, and the answers built from the schema's field numbers. */
class YandexSessionTest {
    private class Vector(val name: String, val bytes: String, val status: String)

    private val vectors: List<Vector> = Json.parseToJsonElement(repoFile("data/yandex/research/vectors.json").readText()).jsonObject["vectors"]!!.jsonArray.map {
        val o = it.jsonObject
        Vector(o["name"]!!.jsonPrimitive.content, o["bytes"]!!.jsonPrimitive.content, o["status"]!!.jsonPrimitive.content)
    }

    private fun frame(hex: String): ByteArray = YandexSession.frameOf(hex.hexBytes())

    private fun vector(name: String): ByteArray = frame(vectors.first { it.name == name }.bytes)

    private fun battery(left: Int, right: Int, case: Int): PbWriter = PbWriter().varint(1, left.toLong()).varint(2, right.toLong()).varint(3, case.toLong())

    /** A Response with a GetPropResponse holding [state]. */
    private fun getPropResponse(state: PbWriter): ByteArray =
        YandexSession.frameOf(PbWriter().message(2, PbWriter().message(1, state)).build())

    private fun notification(state: PbWriter): ByteArray = YandexSession.frameOf(PbWriter().message(4, PbWriter().message(1, state)).build())

    private fun fullState(): PbWriter = PbWriter()
        .message(1, battery(81, 79, 100))
        .message(2, PbWriter().varint(1, 2).packedVarints(2, listOf(1, 2, 3, 4)))
        .message(4, PbWriter().packedVarints(3, listOf(0)))
        .message(5, PbWriter().message(4, PbWriter().varint(1, 1).message(3, PbWriter().varint(1, 1).bytes(2, "1.2.3".encodeToByteArray()))).varint(8, 23).bool(10, true))
        .message(6, PbWriter().message(1, PbWriter().varint(1, 2).varint(2, 3).varint(3, 4).varint(4, 5)).message(2, PbWriter().varint(1, 2)).bool(3, true))
        .message(8, PbWriter().bool(1, true))
        .message(9, PbWriter().varint(1, 1))

    @Test
    fun theRequestsOpenWithTheCapturedGetAndTheInfoRead() {
        val session = YandexSession()
        val start = session.start()
        assertArrayEquals(vector("get_prop_all"), start[0])
        assertArrayEquals(vector("get_props_info_empty"), start[1])
        assertArrayEquals(frame("1203" + "0A0101"), session.poll().single())
        assertTrue(start.all(session::allowed))
        assertTrue(session.poll().all(session::allowed))
    }

    @Test
    fun everyRecordedRequestIsAllowedAndNothingElseIs() {
        val session = YandexSession()
        for (v in vectors) {
            val allowed = session.allowed(frame(v.bytes))
            when (v.name) {
                "session_start_example", "set_prop_anc_active_authenticated" -> assertFalse(allowed, v.name)
                else -> assertTrue(allowed, v.name)
            }
        }
        // The state list names nine types, none of them the security key (13).
        assertFalse(session.allowed(frame("1203" + "0A010D")))
        // Firmware, reset, find and the others are never allowed: ota (5), factory (13), activation (6), log (7), an action other than the clock.
        for (hex in listOf("2A00", "6A00", "3200", "3A00", "42025200", "42020800", "4200")) assertFalse(session.allowed(frame(hex)), hex)
        assertFalse(session.allowed(byteArrayOf(1, 0x0A, 0)))
        assertFalse(session.allowed(byteArrayOf()))
    }

    @Test
    fun noiseModesAreWrittenAsTheCaptureHasThem() {
        val session = YandexSession()
        session.feed(getPropResponse(fullState()))
        val off = Command.ANC_MODE.labels.entries.first { it.value == "off" }.key
        val anc = Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key
        val transparency = Command.ANC_MODE.labels.entries.first { it.value == "transparency" }.key
        assertArrayEquals(vector("set_prop_anc_off"), session.set(Command.ANC_MODE, off)!!.single())
        assertArrayEquals(vector("set_prop_anc_active"), session.set(Command.ANC_MODE, anc)!!.single())
        assertArrayEquals(vector("set_prop_anc_transparent"), session.set(Command.ANC_MODE, transparency)!!.single())
        // Adaptive is its own switch: on writes mode 4, off goes back to the plain cancelling mode.
        assertArrayEquals(vector("set_prop_anc_adaptive"), session.change(SettingChange.Toggle("yandex_adaptive", true))!!.single())
        assertArrayEquals(vector("set_prop_anc_active"), session.change(SettingChange.Toggle("yandex_adaptive", false))!!.single())
        assertNull(session.set(Command.BATTERY_LEFT, 1))
        assertTrue(session.set(Command.ANC_MODE, off)!!.all(session::allowed))
    }

    @Test
    fun theFastCommandsGoOutInTheAppsOrderAndMatchTheCapture() {
        val session = YandexSession()
        session.feed(getPropResponse(fullState()))
        for (key in listOf("yandex_calls", "yandex_navigation", "yandex_playback", "yandex_volume")) {
            val out = session.change(SettingChange.Toggle(key, true))!!.single()
            assertTrue(session.allowed(out), key)
        }
        val last = session.change(SettingChange.Choice("yandex_phrase", "yandex"))!!.single()
        assertArrayEquals(vector("set_prop_ai_voice_fast_commands"), last)
        assertEquals(listOf(111, 112, 113, 106, 108, 107, 103, 102, 105, 116, 104, 110, 109, 101), YandexSession.keywordsOf(
            mapOf("yandex_calls" to true, "yandex_navigation" to true, "yandex_playback" to true, "yandex_volume" to true), "yandex",
        ))
        // With no switch on, the app sends the one word Unknown; noise control by voice adds 114 and 115 ahead of the play words.
        assertEquals(listOf(0), YandexSession.keywordsOf(emptyMap(), "none"))
        assertEquals(listOf(114, 115, 103, 102, 105, 116, 104, 100), YandexSession.keywordsOf(mapOf("yandex_noise_voice" to true, "yandex_playback" to true), "alice"))
    }

    @Test
    fun aliceSwitchSendsTheAutoStartAndTheKeywordsTheEarbudsHold() {
        val session = YandexSession()
        session.feed(getPropResponse(PbWriter().message(4, PbWriter().packedVarints(3, listOf(111, 112, 113, 100)))))
        val alice = (session.groups.flatMap { it.settings }.first { it.key == "yandex_alice" } as Setting.Toggle)
        assertFalse(alice.on)
        val out = session.change(SettingChange.Toggle("yandex_alice", true))!!.single()
        // values { ai_voice { auto_start 1, keywords 111 112 113 100 } }
        assertArrayEquals(frame("1A0C0A0A22080801" + "1A046F707164"), out)
        assertTrue(session.allowed(out))
        assertTrue((session.groups.flatMap { it.settings }.first { it.key == "yandex_alice" } as Setting.Toggle).on)
        assertTrue((session.groups.flatMap { it.settings }.first { it.key == "yandex_calls" } as Setting.Toggle).on)
        assertFalse((session.groups.flatMap { it.settings }.first { it.key == "yandex_volume" } as Setting.Toggle).on)
    }

    @Test
    fun readsTheBatteriesTheModeTheFirmwareAndTheRows() {
        val session = YandexSession()
        assertTrue(session.feed(getPropResponse(fullState())).changed)
        assertEquals(81, session.state.number(Command.BATTERY_LEFT))
        assertEquals(79, session.state.number(Command.BATTERY_RIGHT))
        assertEquals(100, session.state.number(Command.BATTERY_CASE))
        assertEquals("1.2.3", session.state.firmware?.text)
        assertEquals(Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key, session.state.number(Command.ANC_MODE))
        val keys = session.groups.flatMap { it.settings }.map { it.key }
        for (expected in listOf("yandex_adaptive", "yandex_alice", "yandex_phrase", "yandex_touch", "yandex_gesture_left_single", "yandex_gesture_right_long", "yandex_ear_detect", "yandex_multipoint")) {
            assertTrue(expected in keys, expected)
        }
        val left = session.groups.flatMap { it.settings }.first { it.key == "yandex_gesture_left_double" } as Setting.Choice
        assertEquals("previous", left.value)
        val multipoint = session.groups.flatMap { it.settings }.first { it.key == "yandex_multipoint" } as Setting.Toggle
        assertFalse(multipoint.on)
        // A notification replaces what it holds: the case drops, nothing else moves.
        assertTrue(session.feed(notification(PbWriter().message(1, PbWriter().varint(3, 40)))).changed)
        assertEquals(40, session.state.number(Command.BATTERY_CASE))
        assertEquals(81, session.state.number(Command.BATTERY_LEFT))
        // The clock is set once, because the earbuds said it was not.
        val unsynced = YandexSession()
        unsynced.feed(getPropResponse(PbWriter().message(5, PbWriter().bool(10, false))))
        val outbox = unsynced.takeOutbox()
        assertEquals(1, outbox.size)
        assertTrue(unsynced.allowed(outbox.single()))
        unsynced.feed(getPropResponse(PbWriter().message(5, PbWriter().bool(10, false))))
        assertTrue(unsynced.takeOutbox().isEmpty())
    }

    @Test
    fun touchControlsAreWrittenWhole() {
        val session = YandexSession()
        session.feed(getPropResponse(fullState()))
        val out = session.change(SettingChange.Choice("yandex_gesture_right_long", "next"))!!.single()
        assertTrue(session.allowed(out))
        // gestures { left {2 3 4 5} right {2 0 0 4} enabled }: the right earbud's long press is now 4 (next track).
        val sent = PbMessage.parse(out.copyOfRange(1, out.size))!!.message(3)!!.message(1)!!.message(6)!!
        assertEquals(listOf(2, 3, 4, 5), (1..4).map { sent.message(1)!!.int(it) })
        assertEquals(listOf(2, null, null, 4), (1..4).map { sent.message(2)!!.int(it) })
        assertEquals(true, sent.bool(3))
        assertNull(session.change(SettingChange.Choice("yandex_gesture_right_long", "not_an_action")))
        assertNull(session.change(SettingChange.Choice("yandex_gesture_middle_single", "next")))
    }

    @Test
    fun theEqualizerNeedsTheBandsFromTheInfoReply() {
        val session = YandexSession()
        session.feed(getPropResponse(PbWriter().message(3, PbWriter().packedFloats(2, listOf(0f, 1.5f, -2f)))))
        assertTrue(session.eqBandsHz.isEmpty())
        val info = PbWriter().message(1, PbWriter().message(1, PbWriter().message(3, PbWriter().packedVarints(1, listOf(100, 1000, 8000)).varint(2, -6L).varint(3, 6))))
        session.feed(YandexSession.frameOf(info.build()))
        assertEquals(listOf(100, 1000, 8000), session.eqBandsHz)
        assertEquals(6, session.eqRangeDb)
        assertEquals(listOf(0.0, 1.5, -2.0), session.eqReport?.gainsDb)
        val write = session.eqCustomFramesDb(listOf(1.0, 0.0, 9.0), 0)!!.single()
        assertTrue(session.allowed(write))
        val points = PbMessage.parse(write.copyOfRange(1, write.size))!!.message(3)!!.message(1)!!.message(3)!!.floats(2)
        assertEquals(listOf(1f, 0f, 6f), points)
        assertNull(session.eqCustomFramesDb(listOf(1.0), 0))
    }

    @Test
    fun aLongNotificationArrivesInPieces() {
        val session = YandexSession()
        val message = getPropResponse(fullState()).drop(1).toByteArray()
        val head = byteArrayOf(1, 0, 0, 0, message.size.toByte())
        assertFalse(session.feed(head + message.copyOfRange(0, 10)).changed)
        assertFalse(session.feed(message.copyOfRange(10, 20)).changed)
        assertTrue(session.feed(message.copyOfRange(20, message.size)).changed)
        assertEquals(81, session.state.number(Command.BATTERY_LEFT))
        // Junk is counted, not fatal.
        assertFalse(session.feed(byteArrayOf(7, 1, 2)).changed)
        assertFalse(session.feed(byteArrayOf(0, 0x0A)).changed)
        assertEquals(2, session.unparsed)
    }

    @Test
    fun anAuthenticationRequestIsRemembered() {
        val session = YandexSession()
        session.feed(YandexSession.frameOf(PbWriter().message(16, PbWriter()).build()))
        assertTrue(session.authRequired)
        assertTrue(session.reportLines().first().contains("authentication required: true"))
    }

    @Test
    fun theProductsAreFoundByTheNameOfTheApp() {
        assertEquals("Yandex Drops", YandexModels.fromName("Яндекс Дропс")?.name)
        assertNull(YandexModels.fromName("Yandex Station"))
        assertEquals(YandexWire.SERVICE, "14bfa8af-f184-4487-ba10-c23450958a95")
    }
}
