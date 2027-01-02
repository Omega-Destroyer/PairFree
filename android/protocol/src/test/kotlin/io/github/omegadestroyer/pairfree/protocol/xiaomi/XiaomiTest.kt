package io.github.omegadestroyer.pairfree.protocol.xiaomi

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun <T : Any> assertNotNull(value: T?): T = checkNotNull(value)

/**
 * The frames and answers are the research package's vectors (pull request #296: hardware captures published in creeperkafasi/redmi-buds-linux, MIT, and the app's own
 * builders), the handshake answers are three recorded by that project from real Redmi Buds.
 */
class XiaomiTest {
    private fun hex(text: String): ByteArray = text.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun theHandshakeAnswersMatchTheOnesRecordedFromRealEarbuds() {
        val recorded = listOf(
            "385c2aecb03bfb32af3c54ec18db5c02" to "99a16782b8e05df000099bc2cb3417bf",
            "1afe43fbfaaa3afb29d1e6053c7c9475" to "f011ccd271c9d429d14bd4887d825611",
            "acbb8a57b2d58c8aa24d2fb232cbddb7" to "e696a4c36f460b55ca6f5b8fb0a4c7f8",
        )
        for ((challenge, answer) in recorded) assertArrayEquals(hex(answer), XiaomiAuth.response(hex(challenge)), challenge)
    }

    @Test
    fun framesAreBuiltAsTheAppBuildsThem() {
        assertArrayEquals(hex("fedcbac402000501ffffffffef"), XiaomiFrame.command(4, 0x02, 1, hex("ffffffff")).bytes())
        assertArrayEquals(hex("fedcbac4f30007010007000a000bef"), XiaomiFrame.command(4, 0xF3, 1, hex("0007000a000b")).bytes())
        assertArrayEquals(hex("fedcbac4f200050103000705ef"), XiaomiFrame.command(4, 0xF2, 1, XiaomiItem(7, hex("05")).bytes()).bytes())
        assertArrayEquals(hex("fedcbac408000401020401ef"), XiaomiFrame.command(4, 0x08, 1, hex("020401")).bytes())
        assertArrayEquals(hex("fedcbac15000120101385c2aecb03bfb32af3c54ec18db5c02ef"), XiaomiFrame.command(1, 0x50, 1, hex("01") + hex("385c2aecb03bfb32af3c54ec18db5c02")).bytes())
        assertArrayEquals(hex("fedcbac1510003010100ef"), XiaomiFrame.command(1, 0x51, 1, hex("0100")).bytes())
    }

    @Test
    fun theEarbudsOwnResultIsAnswered() {
        val theirs = XiaomiFrame.command(1, 0x51, 5, hex("0100"))
        val sent = XiaomiSession(null).feed(theirs.bytes()).now
        assertArrayEquals(XiaomiFrame.answer(theirs, hex("01")).bytes(), sent.single())
    }

    @Test
    fun theTargetInfoAnswerGivesNameVersionAndBatteries() {
        val frame = assertNotNull(XiaomiFrame.parse(hex("fedcba04020020000112005265646d692042756473203620506c61790501202220220407e4e432ef")))
        assertEquals(0, frame.status)
        assertEquals(1, frame.sequence)
        val info = XiaomiTargetInfo.parse(frame.body)
        assertEquals("Redmi Buds 6 Play", info.name)
        assertEquals("2.0.2.2.2.0.2.2", info.version)
        val batteries = info.batteries
        assertEquals(100, batteries[0]?.percent)
        assertTrue(batteries[0]?.charging == true)
        assertEquals(100, batteries[1]?.percent)
        assertEquals(50, batteries[2]?.percent)
        assertFalse(batteries[2]?.charging == true)
    }

    @Test
    fun aReadMayArriveInPiecesAndSeveralFramesInOne() {
        val parser = XiaomiParser()
        val whole = hex("fedcba04f30006000103000705ef")
        assertEquals(0, parser.feed(whole.copyOfRange(0, 5)).size)
        val frames = parser.feed(whole.copyOfRange(5, whole.size) + whole)
        assertEquals(2, frames.size)
        val item = XiaomiItem.parse(frames[0].body).single()
        assertEquals(7, item.id)
        assertArrayEquals(hex("05"), item.value)
    }

    @Test
    fun anItemWithoutAValueSaysNothing() {
        assertEquals(0, XiaomiItem.parse(hex("0200 0b")).size)
        assertEquals(listOf(11), XiaomiItem.parse(hex("02000b 04000b0102")).map { it.id })
    }

    private fun answerTo(request: ByteArray, params: ByteArray): ByteArray {
        val frame = assertNotNull(XiaomiFrame.parse(request))
        return XiaomiFrame.answer(frame, params).bytes()
    }

    private fun readyWith(noise: String, extra: ByteArray = ByteArray(0), run: ByteArray = ByteArray(0), name: String = "Redmi Buds 3 Lite"): XiaomiSession {
        val session = XiaomiSession(XiaomiModels.fromName(name))
        val start = session.start()
        assertEquals(listOf(0x50, 0x51, 0x02, 0x09, 0xF3), start.map { XiaomiFrame.parse(it)!!.opcode })
        assertTrue(start.all(session::allowed))
        session.feed(answerTo(start[2], hex("0d00 5265646d69 20427564 7320 36") + hex("0407e4e432")))
        val items = XiaomiItem(11, hex(noise)).bytes() + XiaomiItem(37, hex("01")).bytes() + XiaomiItem(47, hex("00")).bytes() + extra
        session.feed(answerTo(start[3], run))
        session.feed(answerTo(start[4], items))
        return session
    }

    @Test
    fun theSessionShowsNoiseControlAndTheSwitchesTheEarbudsAnswer() {
        val session = readyWith("0100")
        assertEquals(1, session.state.number(Command.ANC_MODE))
        val rows = session.groups.flatMap { it.settings }
        assertTrue(rows.any { it is Setting.Choice && it.key == "xiaomi_noise_level" && it.value == "0" })
        assertTrue(rows.any { it is Setting.Toggle && it.key == "xiaomi_auto_noise" && it.on })
        assertTrue(rows.any { it is Setting.Toggle && it.key == "xiaomi_low_latency" && !it.on })
    }

    @Test
    fun aModelWithoutNoiseControlShowsNone() {
        // A model without the item answers with one byte.
        val session = readyWith("00")
        assertNull(session.state.number(Command.ANC_MODE))
        assertTrue(session.groups.flatMap { it.settings }.none { it.key.startsWith("xiaomi_noise") || it.key.startsWith("xiaomi_transparency") })
    }

    @Test
    fun theNoiseModeGoesOutAsTheAppSendsIt() {
        val session = readyWith("0100")
        val out = assertNotNull(session.set(Command.ANC_MODE, 2)).single()
        val frame = assertNotNull(XiaomiFrame.parse(out))
        assertEquals(0x08, frame.opcode)
        assertArrayEquals(hex("020402"), frame.body)
        assertEquals(2, session.state.number(Command.ANC_MODE))
        assertEquals(1, session.takeReadBacks().size)
        assertNull(session.set(Command.ANC_MODE, 3))
    }

    @Test
    fun aLevelIsWrittenOnlyInsideItsMode() {
        val session = readyWith("0100")
        val level = assertNotNull(session.change(SettingChange.Choice("xiaomi_noise_level", "2"))).single()
        assertArrayEquals(XiaomiItem(11, hex("0102")).bytes(), XiaomiFrame.parse(level)!!.body)
        assertNull(session.change(SettingChange.Choice("xiaomi_transparency_level", "1")))
        assertNull(session.change(SettingChange.Choice("xiaomi_noise_level", "3")))
    }

    @Test
    fun aSwitchIsWrittenAsOneByte() {
        val session = readyWith("0100")
        val out = assertNotNull(session.change(SettingChange.Toggle("xiaomi_low_latency", true))).single()
        assertArrayEquals(XiaomiItem(47, hex("01")).bytes(), XiaomiFrame.parse(out)!!.body)
        assertNull(session.change(SettingChange.Toggle("xiaomi_unknown", true)))
    }

    @Test
    fun rebootAndFirmwareUpdateAreNeverAllowed() {
        val session = readyWith("0100")
        for (opcode in listOf(0x03, 0xE1, 0xE2, 0xE3, 0xE4, 0xE5, 0xE6, 0xE7, 0x0A, 0x42)) {
            assertFalse(session.allowed(XiaomiFrame.command(4, opcode, 9).bytes()), "opcode $opcode")
        }
        // An item the session does not know, or a value out of range, does not go out.
        assertFalse(session.allowed(XiaomiFrame.command(4, 0xF2, 9, XiaomiItem(40, hex("00000000")).bytes()).bytes()))
        assertFalse(session.allowed(XiaomiFrame.command(4, 0xF2, 9, XiaomiItem(47, hex("02")).bytes()).bytes()))
        assertFalse(session.allowed(XiaomiFrame.command(4, 0x08, 9, hex("020409")).bytes()))
    }

    @Test
    fun theEarbudsOwnChallengeIsAnsweredAndFollowedByThePairResult() {
        val session = XiaomiSession(null)
        val challenge = hex("385c2aecb03bfb32af3c54ec18db5c02")
        val theirs = XiaomiFrame(0xC1, 0x50, byteArrayOf(7, 1) + challenge).bytes()
        val fed = session.feed(theirs)
        assertEquals(2, fed.now.size)
        val answer = assertNotNull(XiaomiFrame.parse(fed.now[0]))
        assertFalse(answer.isCommand)
        assertEquals(7, answer.sequence)
        assertArrayEquals(hex("01 99a16782b8e05df000099bc2cb3417bf"), answer.body)
        val result = assertNotNull(XiaomiFrame.parse(fed.now[1]))
        assertEquals(0x51, result.opcode)
        assertArrayEquals(hex("0100"), result.body)
    }

    @Test
    fun aChangeTheEarbudsAnnounceIsTakenAndAcknowledged() {
        val session = readyWith("0100")
        val notice = XiaomiFrame(0xC4, 0xF4, byteArrayOf(3) + XiaomiItem(11, hex("0201")).bytes()).bytes()
        val fed = session.feed(notice)
        assertTrue(fed.changed)
        assertEquals(2, session.state.number(Command.ANC_MODE))
        assertEquals(1, fed.now.size)
        assertEquals(0, XiaomiFrame.parse(fed.now[0])!!.status)
    }

    private fun rows(session: XiaomiSession) = session.groups.flatMap { it.settings }

    private fun bodyOf(frames: List<ByteArray>): ByteArray = XiaomiFrame.parse(frames.single())!!.body

    @Test
    fun touchControlsAreWrittenOneSideAtATime() {
        val session = readyWith("0100", XiaomiItem(2, hex("04 01 01 01 03 04 03 06 03")).bytes())
        val rows = rows(session)
        assertTrue(rows.any { it is Setting.Choice && it.key == "xiaomi_gesture_single_left" && it.value == "1" })
        assertTrue(rows.any { it is Setting.Choice && it.key == "xiaomi_gesture_double_right" && it.value == "4" })
        assertTrue(rows.any { it is Setting.Choice && it.key == "xiaomi_gesture_long_left" && it.value == "6" })
        assertTrue(rows.none { it.key.startsWith("xiaomi_gesture_triple") })
        val out = session.change(SettingChange.Choice("xiaomi_gesture_double_right", "3"))
        assertArrayEquals(XiaomiItem(2, hex("01 ff 03")).bytes(), bodyOf(assertNotNull(out)))
        assertEquals("3", (rows(session).first { it.key == "xiaomi_gesture_double_right" } as Setting.Choice).value)
        assertNull(session.change(SettingChange.Choice("xiaomi_gesture_double_right", "14")))
        assertNull(session.change(SettingChange.Choice("xiaomi_gesture_triple_left", "1")))
    }

    @Test
    fun theLongPressCycleKeepsAtLeastOneMode() {
        val session = readyWith("0100", XiaomiItem(10, hex("03 05")).bytes())
        val rows = rows(session)
        assertTrue(rows.any { it is Setting.Toggle && it.key == "xiaomi_cycle_left_noise" && it.on })
        assertTrue(rows.any { it is Setting.Toggle && it.key == "xiaomi_cycle_left_transparency" && !it.on })
        val out = session.change(SettingChange.Toggle("xiaomi_cycle_left_transparency", true))
        assertArrayEquals(XiaomiItem(10, hex("07 ff")).bytes(), bodyOf(assertNotNull(out)))
        val right = session.change(SettingChange.Toggle("xiaomi_cycle_right_off", false))
        assertArrayEquals(XiaomiItem(10, hex("ff 04")).bytes(), bodyOf(assertNotNull(right)))
        // Right now holds 4 only: taking it out would leave none.
        assertNull(session.change(SettingChange.Toggle("xiaomi_cycle_right_transparency", false)))
    }

    @Test
    fun findMyEarbudsStartsAndStopsOneSide() {
        val session = readyWith("0100", XiaomiItem(9, hex("00 00")).bytes())
        val start = session.change(SettingChange.Press("xiaomi_find_left"))
        assertArrayEquals(XiaomiItem(9, hex("01 01")).bytes(), bodyOf(assertNotNull(start)))
        assertTrue(rows(session).any { it is Setting.Action && it.key == "xiaomi_find_left" && it.active })
        val stop = session.change(SettingChange.Press("xiaomi_find_left"))
        assertArrayEquals(XiaomiItem(9, hex("00 01")).bytes(), bodyOf(assertNotNull(stop)))
        val both = session.change(SettingChange.Press("xiaomi_find_both"))
        assertArrayEquals(XiaomiItem(9, hex("01 03")).bytes(), bodyOf(assertNotNull(both)))
    }

    @Test
    fun spatialAudioKeepsTheBitsItDoesNotOwn() {
        val session = readyWith("0100", XiaomiItem(29, hex("11")).bytes())
        val rows = rows(session)
        assertTrue(rows.any { it is Setting.Toggle && it.key == "xiaomi_spatial_audio" && it.on })
        assertTrue(rows.any { it is Setting.Toggle && it.key == "xiaomi_head_tracking" && !it.on })
        val head = session.change(SettingChange.Toggle("xiaomi_head_tracking", true))
        assertArrayEquals(XiaomiItem(29, hex("19")).bytes(), bodyOf(assertNotNull(head)))
        val preference = session.change(SettingChange.Choice("xiaomi_spatial_preference", "1"))
        assertArrayEquals(XiaomiItem(29, hex("1b")).bytes(), bodyOf(assertNotNull(preference)))
        assertNull(session.change(SettingChange.Choice("xiaomi_spatial_preference", "2")))
    }

    @Test
    fun theCallDelayOffersWhatTheAppOffers() {
        val session = readyWith("0100", XiaomiItem(13, hex("00 00")).bytes())
        val out = session.change(SettingChange.Choice("xiaomi_call_listener", "10"))
        assertArrayEquals(XiaomiItem(13, hex("01 0a")).bytes(), bodyOf(assertNotNull(out)))
        assertNull(session.change(SettingChange.Choice("xiaomi_call_listener", "7")))
        val off = session.change(SettingChange.Choice("xiaomi_call_listener", "0"))
        assertArrayEquals(XiaomiItem(13, hex("00 00")).bytes(), bodyOf(assertNotNull(off)))
    }

    @Test
    fun theWearStatusAndRunInfoRowsComeFromTheEarbudsAnswers() {
        // Right worn (bit 2), left in the case (bit 1); wear monitor 0 = detection on; vendor data: voice detection 1.
        val run = hex("02 0a 00") + hex("04 05 02 02 01")
        val session = readyWith("0100", XiaomiItem(12, hex("06")).bytes(), run)
        val rows = rows(session)
        assertTrue(rows.any { it is Setting.Information && it.key == "xiaomi_left_state" && it.value == "case" })
        assertTrue(rows.any { it is Setting.Information && it.key == "xiaomi_right_state" && it.value == "worn" })
        assertTrue(rows.any { it is Setting.Toggle && it.key == "xiaomi_wear_detection" && it.on })
        assertTrue(rows.any { it is Setting.Toggle && it.key == "xiaomi_hotword" && it.on })
        val off = assertNotNull(session.change(SettingChange.Toggle("xiaomi_wear_detection", false)))
        assertArrayEquals(hex("02 06 01"), bodyOf(off))
        val word = assertNotNull(session.change(SettingChange.Toggle("xiaomi_hotword", false)))
        assertArrayEquals(hex("02 02 00"), bodyOf(word))
    }

    @Test
    fun theCustomEqualizerIsWrittenOnTheBandsTheEarbudsReport() {
        // mode 10, 10 dB, no name, three bands: 100 Hz +2, 1 kHz -3 (131), 8 kHz 0.
        val report = hex("01 0a 0a 00 01 00 03 0064 02 03e8 83 1f40 00")
        val session = readyWith("0100", XiaomiItem(55, report).bytes())
        assertEquals(listOf(100, 1000, 8000), session.eqBandsHz)
        assertEquals(10, session.eqRangeDb)
        assertEquals(listOf(2, -3, 0), session.eqReport!!.gains)
        val out = assertNotNull(session.eqCustomFrames(listOf(0, -5, 4)))
        assertArrayEquals(XiaomiItem(55, hex("01 0a 01 01 01 00 03 0064 00 03e8 85 1f40 04")).bytes(), bodyOf(out))
        assertEquals(1, session.takeReadBacks().size)
        // A band count the earbuds did not report, or a gain beyond their range, goes nowhere.
        assertNull(session.eqCustomFrames(listOf(0, 0)))
        val wide = assertNotNull(session.eqCustomFrames(listOf(0, 0, 40)))
        assertArrayEquals(XiaomiItem(55, hex("01 0a 01 01 01 00 03 0064 00 03e8 00 1f40 0a")).bytes(), bodyOf(wide))
        val reset = assertNotNull(session.change(SettingChange.Press("xiaomi_eq_reset")))
        assertArrayEquals(XiaomiItem(55, hex("04 01 01 01")).bytes(), bodyOf(reset))
    }

    @Test
    fun theFitTestRunsAndEndsOnceTheEarbudsGaveAResult() {
        val session = readyWith("0100", XiaomiItem(62, hex("01")).bytes())
        assertTrue(session.state.fitTest)
        val start = assertNotNull(session.startFitTest())
        assertArrayEquals(XiaomiItem(60, hex("01")).bytes(), bodyOf(start))
        val notify = XiaomiFrame(0xC4, 0xF4, byteArrayOf(9) + XiaomiItem(61, hex("01 02")).bytes()).bytes()
        val fed = session.feed(notify)
        assertTrue(fed.changed)
        assertEquals(io.github.omegadestroyer.pairfree.protocol.FitResult(io.github.omegadestroyer.pairfree.protocol.FitResult.Fit.GOOD, io.github.omegadestroyer.pairfree.protocol.FitResult.Fit.NOT_FIT), session.state.fit)
        assertTrue(fed.now.any { XiaomiFrame.parse(it)?.opcode == 0xF2 && XiaomiFrame.parse(it)!!.body.contentEquals(XiaomiItem(60, hex("00")).bytes()) })
    }

    @Test
    fun theNotificationSoundVolumeStaysInTheEarbudsRange() {
        val session = readyWith("0100", XiaomiItem(161, hex("03 02 05 01")).bytes())
        assertTrue(rows(session).any { it is Setting.Level && it.key == "xiaomi_notify_volume" && it.value == 3 && it.min == 1 && it.max == 5 })
        assertArrayEquals(XiaomiItem(161, hex("04")).bytes(), bodyOf(assertNotNull(session.change(SettingChange.Level("xiaomi_notify_volume", 4)))))
        assertNull(session.change(SettingChange.Level("xiaomi_notify_volume", 9)))
    }

    @Test
    fun theSwimLengthIsOneOfTheTwoPools() {
        val session = readyWith("0100", XiaomiItem(84, hex("01")).bytes())
        assertTrue(rows(session).any { it is Setting.Choice && it.key == "xiaomi_swim_length" && it.value == "1" })
        assertArrayEquals(XiaomiItem(84, hex("02")).bytes(), bodyOf(assertNotNull(session.change(SettingChange.Choice("xiaomi_swim_length", "2")))))
        assertNull(session.change(SettingChange.Choice("xiaomi_swim_length", "255")))
    }

    @Test
    fun aProductTheAppsListHoldsShowsOnlyWhatTheListGivesIt() {
        // Redmi Buds 4: double press 1 2 3, triple 2 3 4 5, long press 0 6 with noise control cycling 1 2 3; no sound modes, no spatial audio, no find.
        val extra = XiaomiItem(2, hex("01 01 01 02 01 01 03 06 00 04 01 01")).bytes() + XiaomiItem(10, hex("03 03")).bytes() +
            XiaomiItem(7, hex("00")).bytes() + XiaomiItem(29, hex("01")).bytes() + XiaomiItem(9, hex("00 00")).bytes() + XiaomiItem(47, hex("00")).bytes()
        val session = readyWith("0100", extra, name = "Redmi Buds 4")
        val rows = rows(session)
        val double = rows.first { it.key == "xiaomi_gesture_double_left" } as Setting.Choice
        assertEquals(listOf("1", "2", "3"), double.options)
        assertEquals(listOf("0", "6"), (rows.first { it.key == "xiaomi_gesture_long_left" } as Setting.Choice).options)
        assertTrue(rows.none { it.key == "xiaomi_gesture_single_left" || it.key == "xiaomi_sound_effect" || it.key == "xiaomi_spatial_audio" || it.key == "xiaomi_low_latency" })
        assertNull(session.change(SettingChange.Choice("xiaomi_gesture_double_left", "5")))
        assertNotNull(session.change(SettingChange.Choice("xiaomi_gesture_double_left", "2")))
        assertEquals(listOf("1", "0", "2"), (rows.first { it.key == "xiaomi_noise_level" } as Setting.Choice).options.take(3))
    }

    @Test
    fun theIdsTheEarbudsReportFindTheirProduct() {
        val session = XiaomiSession(null)
        val start = session.start()
        session.feed(answerTo(start[2], hex("0d00 5265646d69 20427564 7320 36") + hex("0407e4e432") + hex("05 03 2717 50eb")))
        assertEquals("2717:50eb", session.product)
    }

    @Test
    fun theBoneConductionControlsOfAListedProductAreWrittenOneAtATime() {
        val extra = XiaomiItem(80, hex("00 01 01 00 01 00 01 02 00 04")).bytes()
        val session = readyWith("0100", extra, name = "REDMI Headphones Neo")
        val once = rows(session).first { it.key == "xiaomi_bone_once" } as Setting.Choice
        assertEquals("1", once.value)
        assertEquals(listOf("0", "4", "5", "1", "16"), once.options)
        assertEquals("4", (rows(session).first { it.key == "xiaomi_bone_double" } as Setting.Choice).value)
        assertTrue(rows(session).none { it.key == "xiaomi_bone_triple" })
        assertArrayEquals(XiaomiItem(80, hex("00 01 01 00 05")).bytes(), bodyOf(assertNotNull(session.change(SettingChange.Choice("xiaomi_bone_once", "5")))))
        assertEquals("5", (rows(session).first { it.key == "xiaomi_bone_once" } as Setting.Choice).value)
        assertNull(session.change(SettingChange.Choice("xiaomi_bone_once", "13")))
        assertNull(session.change(SettingChange.Choice("xiaomi_bone_triple", "5")))
    }

    @Test
    fun theCasesSoundsAndVolumesAreOfferedFromWhatTheCaseListsAndWritten() {
        val extra = XiaomiItem(114, hex("00 03 01 02 03 01 02 01 02 02 01 01")).bytes() +
            XiaomiItem(115, hex("00 02 05 08 01 01 03 08 02 01 00 08")).bytes()
        val session = readyWith("0100", extra, name = "Xiaomi Buds 6")
        val open = rows(session).first { it.key == "xiaomi_case_sound_open" } as Setting.Choice
        assertEquals("2", open.value)
        assertEquals(listOf("1", "2", "3"), open.options)
        assertTrue(rows(session).any { it is Setting.Level && it.key == "xiaomi_case_volume_open" && it.value == 5 && it.min == 0 && it.max == 7 })
        assertArrayEquals(XiaomiItem(116, hex("00 00 03")).bytes(), bodyOf(assertNotNull(session.change(SettingChange.Choice("xiaomi_case_sound_open", "3")))))
        assertArrayEquals(XiaomiItem(116, hex("01 02 06")).bytes(), bodyOf(assertNotNull(session.change(SettingChange.Level("xiaomi_case_volume_charge", 6)))))
        assertNull(session.change(SettingChange.Level("xiaomi_case_volume_charge", 8)))
        assertNull(session.change(SettingChange.Choice("xiaomi_case_sound_close", "3")))
        assertTrue(session.takeReadBacks().all { XiaomiFrame.parse(it)!!.body.contentEquals(hex("0073")) })
    }

    @Test
    fun commutingImmersionAndSmartDenoiseAreOfferedOnlyToProductsThatHaveThem() {
        val extra = XiaomiItem(103, hex("02")).bytes() + XiaomiItem(102, hex("01")).bytes() + XiaomiItem(39, "ABC123XYZ".encodeToByteArray()).bytes()
        val session = readyWith("0100", extra, name = "REDMI Buds 8 Pro")
        val commuting = rows(session).first { it.key == "xiaomi_commuting" } as Setting.Choice
        assertEquals("2", commuting.value)
        assertEquals(listOf("1", "2", "3", "0"), commuting.options)
        assertTrue(rows(session).any { it is Setting.Toggle && it.key == "xiaomi_smart_denoise" && it.on })
        assertTrue(rows(session).any { it is Setting.Information && it.key == "xiaomi_serial" })
        assertArrayEquals(XiaomiItem(103, hex("03")).bytes(), bodyOf(assertNotNull(session.change(SettingChange.Choice("xiaomi_commuting", "3")))))
        assertNull(session.change(SettingChange.Choice("xiaomi_commuting", "7")))
        val other = readyWith("0100", extra, name = "Redmi Buds 3 Lite")
        assertTrue(rows(other).none { it.key == "xiaomi_commuting" || it.key == "xiaomi_smart_denoise" })
        assertNull(other.change(SettingChange.Choice("xiaomi_commuting", "3")))
    }

    @Test
    fun thePersonalSpatialAudioProfileCanBeSwitchedOnlyOnceTheEarbudsHoldOne() {
        val held = XiaomiItem(85, hex("01")).bytes() + XiaomiItem(87, hex("00")).bytes()
        val session = readyWith("0100", held, name = "Xiaomi Buds 5 Pro")
        assertTrue(rows(session).any { it is Setting.Toggle && it.key == "xiaomi_personal_spatial" && !it.on })
        assertArrayEquals(XiaomiItem(87, hex("01")).bytes(), bodyOf(assertNotNull(session.change(SettingChange.Toggle("xiaomi_personal_spatial", true)))))
        val none = readyWith("0100", XiaomiItem(85, hex("00")).bytes() + XiaomiItem(87, hex("00")).bytes(), name = "Xiaomi Buds 5 Pro")
        assertTrue(rows(none).none { it.key == "xiaomi_personal_spatial" })
    }

    @Test
    fun aFunctionTheEarbudsForbidAtTheMomentIsNotSwitchedOn() {
        val extra = XiaomiItem(29, hex("00")).bytes() + XiaomiItem(93, hex("04 01 01")).bytes()
        val session = readyWith("0100", extra, name = "Xiaomi Buds 5 Pro")
        assertNull(session.change(SettingChange.Toggle("xiaomi_spatial_audio", true)))
        val free = readyWith("0100", XiaomiItem(29, hex("00")).bytes(), name = "Xiaomi Buds 5 Pro")
        assertNotNull(free.change(SettingChange.Toggle("xiaomi_spatial_audio", true)))
    }

    @Test
    fun theAssistantsWakeUpSwitchAndDialogueDurationAreWritten() {
        val extra = XiaomiItem(122, hex("01")).bytes() + XiaomiItem(123, hex("01")).bytes()
        val session = readyWith("0100", extra, name = "Redmi Buds 3 Lite")
        assertTrue(rows(session).any { it is Setting.Toggle && it.key == "xiaomi_assistant_wake" && it.on })
        assertEquals("1", (rows(session).first { it.key == "xiaomi_assistant_duration" } as Setting.Choice).value)
        assertArrayEquals(XiaomiItem(122, hex("00")).bytes(), bodyOf(assertNotNull(session.change(SettingChange.Toggle("xiaomi_assistant_wake", false)))))
        assertArrayEquals(XiaomiItem(123, hex("02")).bytes(), bodyOf(assertNotNull(session.change(SettingChange.Choice("xiaomi_assistant_duration", "2")))))
        assertNull(session.change(SettingChange.Choice("xiaomi_assistant_duration", "3")))
        val listed = readyWith("0100", extra, name = "Xiaomi Buds 5 Pro")
        assertTrue(rows(listed).none { it.key == "xiaomi_assistant_wake" || it.key == "xiaomi_assistant_duration" })
    }
}
