package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyRpc
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Synthetic RPC bodies from the Bose QCE hearing and low-latency schemas. */
class BoseQceSoundTest {
    private class Session(var writes: Boolean = true, val spatial: Boolean = false, val model: BoseQceModel? = null) {
        private var tag = 0
        val sound = BoseQceSound({ tag++ }, { writes }, { spatial }, { model })
        val reads = sound.start().onEach(sound::sent)
        val sideInfo = reads[0]
        val sideState = reads[1]
        val latency = reads[2]

        fun response(r: BragiRpc, hex: String, type: Int = SkullcandyRpc.RESPONSE): Boolean =
            sound.receive(r.copy(type = type, body = hex.hexBytes()))

        fun ready() {
            response(sideInfo, "080a")
            response(sideState, "08011004")
            response(latency, "0801")
        }

        fun rows() = sound.groups.flatMap { it.settings }
    }

    private fun Session.read(service: Int, method: Int) = reads.single { it.service == service && it.method == method }

    private fun Session.value(key: String) = rows().singleOrNull { it.key == key }

    private fun Session.send(change: SettingChange): BragiRpc = sound.change(change)!!.single().also {
        assertTrue(sound.allowed(it))
        sound.sent(it)
    }

    @Test
    fun eachModelIsAskedOnlyForWhatTheAppGivesIt() {
        val asked = { m: BoseQceModel -> Session(spatial = m.spatial, model = m).reads.drop(3).map { it.service to it.method } }
        assertEquals(listOf(17 to 1, 6 to 1, 18 to 3), asked(BoseQceModel.BRUSSELS))
        assertEquals(listOf(17 to 1, 22 to 1, 6 to 1, 18 to 3), asked(BoseQceModel.STROMAE))
        assertEquals(listOf(6 to 1), asked(BoseQceModel.NC700))
    }

    @Test
    fun systemSoundsAreWrittenTogetherAndReadBack() {
        val s = Session(spatial = true, model = BoseQceModel.STROMAE).apply { ready() }
        // Both flags off: proto3 sends an empty body.
        s.response(s.read(22, 1), "")
        assertEquals(Setting.Toggle(BoseQceSound.REDUCED_PROMPTS, false), s.value(BoseQceSound.REDUCED_PROMPTS))
        val write = s.send(SettingChange.Toggle(BoseQceSound.BATTERY_PROMPT, true))
        assertEquals(22 to 2, write.service to write.method)
        assertArrayEquals("08001001".hexBytes(), write.body)
        s.response(write, "00", SkullcandyRpc.STATUS)
        val read = s.sound.takeReadBacks().single().also(s.sound::sent)
        s.response(read, "1001")
        assertEquals(Setting.Toggle(BoseQceSound.BATTERY_PROMPT, true), s.value(BoseQceSound.BATTERY_PROMPT))
    }

    @Test
    fun onlyTheEarbudsOwnLanguagesAreOfferedAndWrittenInFull() {
        val s = Session(model = BoseQceModel.NC700).apply { ready() }
        fun locale(field: Int, code: String): String {
            val text = code.encodeToByteArray().joinToString("") { "%02x".format(it) }
            return "%02x%02x0a%02x".format(field * 8 + 2, code.length + 2, code.length) + text
        }
        s.response(s.read(6, 1), locale(1, "en-US-x-a") + locale(2, "de-DE-x-a"))
        assertEquals(Setting.Choice(BoseQceSound.LANGUAGE, "en-US", listOf("en-US", "de-DE")), s.value(BoseQceSound.LANGUAGE))
        assertNull(s.sound.change(SettingChange.Choice(BoseQceSound.LANGUAGE, "fr-FR")))
        val write = s.send(SettingChange.Choice(BoseQceSound.LANGUAGE, "de-DE"))
        assertArrayEquals(locale(1, "de-DE-x-a").hexBytes(), write.body)
    }

    @Test
    fun lowLatencyCanBeKeptOn() {
        val s = Session(spatial = true, model = BoseQceModel.BRUSSELS).apply { ready() }
        assertEquals(Setting.Toggle(BoseQceSound.LOW_LATENCY_ALWAYS, false), s.value(BoseQceSound.LOW_LATENCY_ALWAYS))
        assertArrayEquals("0803".hexBytes(), s.send(SettingChange.Toggle(BoseQceSound.LOW_LATENCY_ALWAYS, true)).body)
        assertNull(Session().apply { ready() }.value(BoseQceSound.LOW_LATENCY_ALWAYS))
    }

    @Test
    fun aTwoStepCalibrationAsksForTheSecondStepOnlyAfterTheFirst() {
        val s = Session(spatial = true, model = BoseQceModel.BRUSSELS).apply { ready() }
        assertNull(s.value(BoseQceSound.CALIBRATE))
        // One record: idle, calibrated, two steps.
        s.response(s.read(18, 3), "0a041001" + "1801")
        assertNull(s.value(BoseQceSound.CALIBRATE_DOWN))
        assertNull(s.sound.change(SettingChange.Press(BoseQceSound.CALIBRATE_DOWN)))
        val first = s.send(SettingChange.Press(BoseQceSound.CALIBRATE))
        assertEquals(18 to 1, first.service to first.method)
        assertArrayEquals("20d00f28d00f".hexBytes(), first.body)
        assertNull(s.sound.change(SettingChange.Press(BoseQceSound.CALIBRATE)))
        s.response(first, "00", SkullcandyRpc.STATUS)
        assertEquals(Setting.Information(BoseQceSound.CALIBRATION, "running"), s.value(BoseQceSound.CALIBRATION))
        s.response(first, "")
        assertEquals(Setting.Information(BoseQceSound.CALIBRATION, "look_down"), s.value(BoseQceSound.CALIBRATION))
        val second = s.send(SettingChange.Press(BoseQceSound.CALIBRATE_DOWN))
        assertArrayEquals("1001180120d00f28d00f".hexBytes(), second.body)
        // MOVEMENT
        s.response(second, "0803")
        assertEquals(Setting.Information(BoseQceSound.CALIBRATION, "failed"), s.value(BoseQceSound.CALIBRATION))
        val reset = s.send(SettingChange.Press(BoseQceSound.CALIBRATE_RESET))
        assertEquals(18 to 4, reset.service to reset.method)
    }

    @Test
    fun spatialAudioIsReadOnlyOnModelsWithItAndSetOnlyWhileAvailable() {
        val s = Session(spatial = true).apply { ready() }
        val info = s.reads[3]
        assertEquals(17 to 1, info.service to info.method)
        assertArrayEquals("0800".hexBytes(), info.body)
        // Not usable: both earbuds must be in the ears.
        s.response(info, "1001")
        fun row() = s.rows().single { it.key == BoseQceSound.SPATIAL }
        assertEquals(Setting.Information(BoseQceSound.SPATIAL, "unavailable"), row())
        assertNull(s.sound.change(SettingChange.Choice(BoseQceSound.SPATIAL, "head")))
        val again = s.sound.poll().single().also(s.sound::sent)
        s.response(again, "08011001")
        assertEquals(Setting.Choice(BoseQceSound.SPATIAL, "off", listOf("off", "head", "room")), row())
        val write = s.sound.change(SettingChange.Choice(BoseQceSound.SPATIAL, "room"))!!.single()
        assertEquals(17 to 2, write.service to write.method)
        assertArrayEquals("0803".hexBytes(), write.body)
        assertTrue(s.sound.allowed(write))
        s.sound.sent(write)
        s.response(write, "00", SkullcandyRpc.STATUS)
        assertEquals("off", (row() as Setting.Choice).value)
        val read = s.sound.takeReadBacks().single().also(s.sound::sent)
        s.response(read, "08011003")
        assertEquals("room", (row() as Setting.Choice).value)
        assertTrue(Session().sound.poll().isEmpty())
    }

    @Test
    fun noPeqOrWriteInDiscoveryAndNoChangeWithoutAValidRead() {
        val s = Session()
        assertEquals(listOf(4 to 12, 4 to 10, 8 to 1), s.reads.map { it.service to it.method })
        assertArrayEquals("0800".hexBytes(), s.sideState.body)
        assertTrue(s.sound.start().isEmpty())
        assertTrue(s.rows().isEmpty())
        assertNull(s.sound.change(SettingChange.Toggle(BoseQceSound.LOW_LATENCY, true)))
        assertFalse(s.response(s.sideInfo.copy(tag = 83), "080a"))
        s.response(s.sideState, "08011004")
        assertTrue(s.rows().isEmpty())
        assertNull(s.sound.change(SettingChange.Level(BoseQceSound.SIDE_LEVEL, 2)))
        s.response(s.sideInfo, "080a")
        assertEquals(SettingTab.SOUND, s.sound.groups.single().tab)
        assertEquals(2, s.rows().size)
    }

    @Test
    fun readOnlyModeCannotQueueWritesAndAnAlreadyQueuedWriteIsRechecked() {
        val s = Session(false).apply { ready() }
        assertTrue(s.rows().filterIsInstance<Setting.Toggle>().none { it.enabled })
        val change = SettingChange.Toggle(BoseQceSound.LOW_LATENCY, true)
        assertNull(s.sound.change(change))
        assertTrue(s.sound.takeReadBacks().isEmpty())
        s.writes = true
        val request = s.sound.change(change)!!.single()
        assertTrue(s.sound.allowed(request))
        assertFalse(s.sound.allowed(request.copy(method = 1)))
        s.writes = false
        assertFalse(s.sound.allowed(request))
    }

    @Test
    fun sideVolumeIsBoundedAndOnlyReadbackChangesTheDisplayedValue() {
        val s = Session().apply { ready() }
        for (level in listOf(-1, 4, 11)) assertNull(s.sound.change(SettingChange.Level(BoseQceSound.SIDE_LEVEL, level)))
        val write = s.sound.change(SettingChange.Level(BoseQceSound.SIDE_LEVEL, 7))!!.single()
        assertEquals(4 to 11, write.service to write.method)
        assertArrayEquals("1007".hexBytes(), write.body)
        s.sound.sent(write)
        assertFalse(s.sound.allowed(write))
        assertTrue(s.response(write, "00", SkullcandyRpc.STATUS))
        assertEquals(4, s.rows().filterIsInstance<Setting.Level>().single().value)
        assertNull(s.sound.change(SettingChange.Toggle(BoseQceSound.SIDE_SWITCH, false)))
        val read = s.sound.takeReadBacks().single()
        assertTrue(s.sound.takeReadBacks().isEmpty())
        assertFalse(s.response(s.sideState, "08011007"))
        s.sound.sent(read)
        assertTrue(s.response(read, "08011007"))
        assertEquals(7, s.rows().filterIsInstance<Setting.Level>().single().value)
        val switch = s.sound.change(SettingChange.Toggle(BoseQceSound.SIDE_SWITCH, false))!!.single()
        assertArrayEquals("0800".hexBytes(), switch.body)
    }

    @Test
    fun latencyModeMustBeKnownAndConfirmedByAFreshRead() {
        val s = Session().apply { ready() }
        val on = SettingChange.Toggle(BoseQceSound.LOW_LATENCY, true)
        val off = SettingChange.Toggle(BoseQceSound.LOW_LATENCY, false)
        assertNull(s.sound.change(off))
        val request = s.sound.change(on)!!.single()
        assertEquals(8 to 2, request.service to request.method)
        assertArrayEquals("0804".hexBytes(), request.body)
        s.sound.sent(request)
        s.response(request, "00", SkullcandyRpc.STATUS)
        val read = s.sound.takeReadBacks().single()
        assertEquals(8 to 1, read.service to read.method)
        assertNull(s.sound.change(off))
        s.sound.sent(read)
        s.response(read, "0804")
        assertArrayEquals("0801".hexBytes(), s.sound.change(off)!!.single().body)
    }

    @Test
    fun timeoutsAndAccessDenialsOnlyAffectTheirOwnFeature() {
        val s = Session()
        s.response(s.latency, "0803")
        s.response(s.sideInfo, "29", SkullcandyRpc.STATUS)
        s.response(s.sideState, "08011004")
        assertEquals(listOf(Setting.Toggle(BoseQceSound.LOW_LATENCY, true)), s.rows())
        assertNull(s.sound.change(SettingChange.Toggle(BoseQceSound.SIDE_SWITCH, false)))
        val write = s.sound.change(SettingChange.Toggle(BoseQceSound.LOW_LATENCY, false))!!.single()
        s.sound.sent(write)
        assertTrue(s.sound.unanswered(write))
        assertTrue(s.rows().isEmpty())
        assertTrue(s.sound.diagnostic.contains("timeout"))
        assertTrue(s.sound.diagnostic.contains("4.12=41"))
    }

    @Test
    fun sidetoneVolumeZeroIsValidAndSwitchingDoesNotOverwriteTheLevel() {
        for (payload in listOf("0801", "08011000")) {
            val s = Session()
            s.response(s.sideInfo, "0818") // The 2024 QCE reports a maximum of 24.
            s.response(s.sideState, payload)
            assertEquals(Setting.Level(BoseQceSound.SIDE_LEVEL, 0, 0, 24), s.rows().last())
            assertNull(s.sound.change(SettingChange.Level(BoseQceSound.SIDE_LEVEL, 0)))
            val off = s.sound.change(SettingChange.Toggle(BoseQceSound.SIDE_SWITCH, false))!!.single()
            assertArrayEquals("0800".hexBytes(), off.body)
            s.sound.sent(off)
            val read = s.sound.takeReadBacks().single()
            s.sound.sent(read)
            s.response(read, "") // Both proto3 defaults omitted.
            assertEquals(Setting.Toggle(BoseQceSound.SIDE_SWITCH, false), s.rows().first())
            assertNull(s.sound.change(SettingChange.Level(BoseQceSound.SIDE_LEVEL, 1)))
            val on = s.sound.change(SettingChange.Toggle(BoseQceSound.SIDE_SWITCH, true))!!.single()
            assertArrayEquals("0801".hexBytes(), on.body)
        }
    }

    @Test
    fun restoringAnExistingLowLatencyModePreservesItsDuration() {
        for (payload in listOf("0803", "0804")) {
            val s = Session()
            s.response(s.latency, payload)
            val off = s.sound.change(SettingChange.Toggle(BoseQceSound.LOW_LATENCY, false))!!.single()
            s.sound.sent(off)
            val read = s.sound.takeReadBacks().single()
            s.sound.sent(read)
            s.response(read, "0801")
            val on = s.sound.change(SettingChange.Toggle(BoseQceSound.LOW_LATENCY, true))!!.single()
            assertArrayEquals(payload.hexBytes(), on.body)
        }
    }

    @Test
    fun outOfRangeDuplicateAndUnknownValuesStayUnavailable() {
        for (mode in listOf("", "0800", "0802", "08010803", "08ff01")) {
            val s = Session()
            s.response(s.latency, mode)
            s.response(s.sideInfo, "0805")
            s.response(s.sideState, "08011006")
            assertTrue(s.rows().isEmpty())
            assertNull(s.sound.change(SettingChange.Toggle(BoseQceSound.LOW_LATENCY, true)))
        }
    }
}
