package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Maker
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BaseusCatalogueTalkTest {
    @Test
    fun usesExactCatalogueNamesAndVendorRoutes() {
        assertEquals(141, BaseusModels.all.size)
        assertEquals(140, BaseusModels.all.count { it.supported })
        assertEquals(83, BaseusModels.all.count { it.transport == BaseusTransport.GATT })
        assertEquals(78, BaseusModels.all.count { it.gatt != null })
        assertEquals(Maker.BASEUS, Identify.maker("Bowie WX5 Pro", emptyList()))
        assertEquals("Baseus Bowie MC2 NC", product("Bowie MC2 NC").name)
        assertNull(BaseusModels.fromName("Baseus FloClip"))
        assertFalse(product("Bowie Test").supported)
    }

    @Test
    fun quickCallBreakReminderAndTheCodecGuard() {
        val talk = BaseusTalk(product("Baseus Bass BH1 NC"))
        talk.feed(hex("aa4401"))
        assertTrue(talk.takeOutbox().any { it.contentEquals(hex("ba46")) })
        talk.feed(hex("aa4601020304"))
        val number = talk.change(SettingChange.Choice("baseus_quick_call_number", "112"))!!.first()
        assertArrayEquals(hex("ba47010102"), number)
        assertTrue(talk.allowed(number))
        assertNull(talk.change(SettingChange.Choice("baseus_quick_call_number", "1a")))
        assertNull(talk.replies["BA 46"], "the number never reaches the report")
        assertArrayEquals(hex("ba4500"), talk.change(SettingChange.Toggle("baseus_quick_call", false))!!.first())

        val hearing = BaseusTalk(product("Baseus Bass BH1 NC"))
        if (hearing.start().any { it.contentEquals(hex("baa1")) }) {
            hearing.feed(hex("aaa101"))
            hearing.feed(hex("aaa30116000700"))
            val start = hearing.change(SettingChange.Choice("baseus_quiet_start", "23:30"))!!.first()
            assertArrayEquals(hex("baa401171e0700"), start)
            assertTrue(hearing.allowed(start))
            assertArrayEquals(hex("baa400ffffffff"), hearing.change(SettingChange.Toggle("baseus_quiet_hours", false))!!.first())
        }
        assertTrue(talk.start().any { it.contentEquals(hex("ba48")) })
    }

    @Test
    fun theTwoKindsOfTransparencyShowOnceReported() {
        val model = BaseusModels.all.first { it.modernEarbudPanel && it.hasNoise && it.transport == BaseusTransport.RFCOMM_789C }
        val talk = BaseusTalk(model)
        // A reply in the wrapped framing: the length, two bytes, then each record as its size and bytes, and the CRC.
        fun wrapped(record: String): ByteArray {
            val r = hex(record)
            val body = hex("789c") + byteArrayOf(0, (r.size + 9).toByte(), 2, 1, r.size.toByte()) + r
            val crc = BaseusWire.crc(body, body.size)
            return body + byteArrayOf((crc shr 8).toByte(), crc.toByte())
        }
        fun row() = talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>().singleOrNull { it.key == "baseus_transparency_mode" }
        talk.feed(wrapped("3302ff"))
        assertNull(row(), "no third byte, no kind")
        talk.feed(wrapped("3302ff02"))
        assertEquals("voice", row()!!.value)
        val full = talk.change(SettingChange.Choice("baseus_transparency_mode", "full"))!!.first()
        assertArrayEquals(hex("ba340201"), full)
        assertTrue(talk.allowed(full))
    }

    @Test
    fun presetsWithTheAppsShortRowsGoAsTheAppSendsThem() {
        // The app's encoder drops a negative field: 5000 Hz, Q 2, -15 dB goes as frequency, Q and type alone (docs/baseus/COMMANDS.md).
        val row = "881314000100"
        val short = BaseusModels.all.flatMap { p -> p.presets.flatMap { preset -> preset.banks.filterNotNull().map { p to it } } }
            .filter { (_, bank) -> bank.length % 16 != 0 }
        assertTrue(short.isNotEmpty())
        assertTrue(short.any { (_, bank) -> row in bank })
    }

    @Test
    fun theClockGoesOnlyToTheHeadphonesWithAScreen() {
        val talk = BaseusTalk(product("Bowie 35 Max"), epochSeconds = { 0x65000102L })
        val write = talk.start().single { it[1] == 0x63.toByte() }
        assertArrayEquals(hex("ba6302010065"), write)
        assertTrue(talk.allowed(write))
        assertTrue(BaseusTalk(product("Baseus Bass BH1 NC"), epochSeconds = { 1L }).start().none { it[1] == 0x63.toByte() })
    }

    @Test
    fun findEarphonesRingsEachSideAsTheAppDoes() {
        val talk = BaseusTalk(product("Baseus Bowie E3 2025"))
        assertNull(talk.set(Command.FIND_LEFT, 1))
        talk.feed(hex("aa024b004601"))
        val left = talk.set(Command.FIND_LEFT, 1)!!.single()
        assertArrayEquals(hex("ba100001"), left)
        assertTrue(talk.allowed(left))
        assertArrayEquals(hex("ba100100"), talk.set(Command.FIND_RIGHT, 0)!!.single())
        assertFalse(talk.allowed(hex("ba100201")))
    }

    @Test
    fun rapidModeAdaptationAndTheTipCounterComeFromTheirReads() {
        val rapid = BaseusTalk(product("AeQur G10"))
        assertTrue(rapid.start().any { it.contentEquals(hex("ba49")) })
        rapid.feed(hex("aa4900"))
        assertArrayEquals(hex("ba5001"), rapid.change(SettingChange.Toggle("baseus_rapid_mode", true))!!.first())

        val sides = BaseusTalk(product("Baseus Bass BH1 NC"))
        assertTrue(sides.start().any { it.contentEquals(hex("ba3f")) })
        assertFalse(BaseusTalk(product("Baseus Bowie MC2 NC")).start().any { it.contentEquals(hex("ba3f")) })

        val tips = BaseusTalk(product("Bowie M2s Pro"))
        assertNull(tips.change(SettingChange.Press("baseus_tip_reset")))
        tips.feed(hex("aa6a00001c20"))
        val row = tips.groups.flatMap { it.settings }.filterIsInstance<Setting.Information>().single { it.key == "baseus_tip_time" }
        assertEquals("2 h 0 min", row.value)
        val reset = tips.change(SettingChange.Press("baseus_tip_reset"))!!.first()
        assertArrayEquals(hex("ba6b01"), reset)
        assertTrue(tips.allowed(reset))
        assertEquals("00001c20", tips.replies.getValue("BA 6A").joinToString("") { "%02x".format(it) })
    }

    @Test
    fun followsGattNotificationBoundariesAndGatesSplitGestureWrites() {
        val talk = BaseusTalk(product("Baseus Eli Sport 1"), maxWrite = 248)
        assertTrue(talk.start().all(talk::allowed))
        assertFalse(talk.allowed(hex("ba220103ff")))
        talk.feed(hex("aa024b004601"))
        talk.feed(hex("aa274f"))
        talk.feed(hex("aa21010203"))
        assertEquals(75, talk.state.batteryLeft)
        assertEquals(70, talk.state.batteryRight)
        assertEquals(79, talk.state.batteryCase)
        val leftTriple = SettingChange.Choice("baseus_gesture_0_1", "next_track")
        val frames = talk.change(leftTriple)!!
        assertArrayEquals(hex("ba220103ff"), frames.first())
        assertTrue(frames.all(talk::allowed))
        assertFalse(talk.allowed(hex("ba220103ff00")))
        assertFalse(talk.allowed(hex("ba22010102")))
        assertFalse(talk.allowed(hex("ba80")))
    }

    @Test
    fun wrapsRequestsAndParsesFragmentedCrcCheckedStatusRecords() {
        val talk = BaseusTalk(product("Baseus Bowie MC2 NC"))
        assertArrayEquals(hex("789c000a020101ff2993"), talk.bytes(hex("ba01")))
        assertArrayEquals(hex("789c000a02010102a852"), talk.bytes(hex("ba02")))
        assertArrayEquals(hex("789c000a020101307dd3"), talk.bytes(hex("ba30")))
        val status = wrappedReply("020106021e001f010219")  // wrong record layout
        assertFalse(talk.feed(status).changed)
        val combined = wrappedReply("020105024b004601031900") // second record is truncated
        assertFalse(talk.feed(combined).changed)
        val battery = wrappedReply("020105024b004601")
        assertFalse(talk.feed(battery.copyOfRange(0, 4)).changed)
        assertTrue(talk.feed(battery.copyOfRange(4, battery.size)).changed)
        assertEquals(75, talk.state.batteryLeft)
        val damaged = wrappedReply("0201050264006401")
        damaged[8] = 0x55
        assertFalse(talk.feed(damaged).changed)
        assertEquals(75, talk.state.batteryLeft)
        val v2 = wrappedReply("0201028b01")
        talk.feed(v2)
        assertTrue(talk.takeOutbox().any { it.contentEquals(hex("ba8c0000")) })
    }

    @Test
    fun usesTheApkGridAndAcknowledgesCustomEq() {
        val model = product("Baseus Bowie MC2 NC")
        val talk = BaseusTalk(model)
        val smallMtu = BaseusTalk(product("Bowie H1"), maxWrite = 20)
        smallMtu.feed(hex("aa3000"))
        assertNull(smallMtu.eqCustomFrames(List(8) { 0 }))
        talk.feed(wrappedReply("0201023000024200"))
        assertEquals(listOf(65, 125, 250, 500, 1000, 2000, 5000, 12000), talk.eqBandsHz)
        val eqFrames = talk.eqCustomFrames(List(8) { 1 })!!
        assertArrayEquals(hex("ba3165410082000c000100"), eqFrames.first().copyOf(11))
        assertTrue(eqFrames.all(talk::allowed))
        talk.bytes(eqFrames.first())
        talk.feed(wrappedReply("0201023101023065"))
        assertEquals(List(8) { 1.0 }, talk.eqReport?.gainsDb)
    }

    @Test
    fun separatesAlarmProtocolFromAudioCommands() {
        val talk = BaseusSleepTalk()
        assertArrayEquals(hex("55aa000801019455"), talk.start().first())
        assertTrue(talk.start().all(talk::allowed))
        assertFalse(talk.allowed(hex("ba02")))
        talk.feed(BaseusWire.alarm(6, 1, byteArrayOf(70)))
        talk.feed(BaseusWire.alarm(0x13, 1, byteArrayOf(1)))
        val group = talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>().single()
        assertEquals("standard", group.value)
        assertEquals(70, talk.state.batteryLeft)
        val toggle = talk.change(SettingChange.Choice(group.key, "enhanced"))!!
        assertEquals(2, toggle.count(talk::allowed))
    }

    @Test
    fun editsAlarmAfterCompleteListReadAndRefreshesAfterWrite() {
        val talk = BaseusSleepTalk(localClock = { 0x01020304 }, utcClock = { 2 })
        assertNull(talk.change(SettingChange.Press("baseus_alarm_new")))
        talk.feed(BaseusWire.alarm(1, 1, hex("02000b000000010101a500004003")))
        assertTrue(talk.groups.isEmpty())
        talk.feed(BaseusWire.alarm(1, 1, hex("02000b0000000200023801025005")))
        val rows = talk.groups.single().settings
        assertEquals(listOf("baseus_alarm_switch_1_07:01", "baseus_alarm_switch_2_09:28"),
            rows.filterIsInstance<Setting.Toggle>().map { it.key })
        val enable = talk.change(SettingChange.Toggle("baseus_alarm_switch_2_09:28", true))!!
        assertArrayEquals(BaseusWire.alarm(3, 2, hex("0000000201")), enable.first())
        assertTrue(enable.all(talk::allowed))
        talk.feed(BaseusWire.alarm(3, 2, hex("01")))
        assertTrue(talk.change(SettingChange.Press("baseus_alarm_edit_1_07:01"))!!.isEmpty())
        assertNull(talk.change(SettingChange.Choice("baseus_alarm_time", "25:01")))
        talk.change(SettingChange.Choice("baseus_alarm_time", "06:45"))
        talk.change(SettingChange.Toggle("baseus_alarm_monday", true))
        talk.change(SettingChange.Level("baseus_alarm_volume", 70))
        talk.change(SettingChange.Choice("baseus_alarm_snooze", "10"))
        val save = talk.change(SettingChange.Press("baseus_alarm_save"))!!
        assertArrayEquals(BaseusWire.alarm(0x10, 2, hex("01020304")), save[0])
        assertArrayEquals(BaseusWire.alarm(2, 2, hex("000000010101950100460a")), save[1])
        assertArrayEquals(BaseusWire.alarm(1, 1), save[2])
        assertTrue(save.all(talk::allowed))
        talk.feed(BaseusWire.alarm(2, 2, hex("00")))
        assertEquals("baseus_alarm_editor", talk.groups.single().key)
        talk.feed(BaseusWire.alarm(2, 2, hex("01")))
        assertEquals("baseus_alarm_editor", talk.groups.single().key)
        val retry = talk.change(SettingChange.Press("baseus_alarm_save"))!!
        assertArrayEquals(save[1], retry[1])
        talk.feed(BaseusWire.alarm(2, 2, hex("01")))
        assertEquals("baseus_alarms", talk.groups.single().key)

        talk.change(SettingChange.Press("baseus_alarm_new"))
        val create = talk.change(SettingChange.Press("baseus_alarm_save"))!!
        assertArrayEquals(hex("00000003"), create[1].copyOfRange(6, 10))
        assertTrue(talk.unanswered(create[1]))
        assertArrayEquals(create[1], talk.change(SettingChange.Press("baseus_alarm_save"))!![1])
        talk.feed(BaseusWire.alarm(2, 2, hex("01")))
        talk.change(SettingChange.Press("baseus_alarm_edit_1_07:01"))
        val delete = talk.change(SettingChange.Press("baseus_alarm_delete"))!!
        assertArrayEquals(BaseusWire.alarm(4, 2, hex("00000001")), delete.first())
        assertTrue(delete.all(talk::allowed))
        talk.feed(BaseusWire.alarm(4, 2, hex("01")))
        talk.feed(BaseusWire.alarm(7, 1, hex("1e")))
        val timer = talk.change(SettingChange.Level("baseus_auto_power_off_minutes", 90))!!
        assertArrayEquals(BaseusWire.alarm(7, 2, hex("5a")), timer.first())
        assertTrue(timer.all(talk::allowed))
    }

    @Test
    fun editsV2AncCycleUsingModelChildrenAndReportedAssignment() {
        val model = BaseusModels.all.first { model ->
            model.supported && model.transport == BaseusTransport.RFCOMM_DIRECT &&
                model.gestures.any { it.button != null && it.children[6]?.toSet() == setOf(0, 1, 2) && 6 in it.actions }
        }
        val slot = model.gestures.first { it.button != null && it.children[6]?.toSet() == setOf(0, 1, 2) && 6 in it.actions }
        val button = requireNotNull(slot.button)
        val talk = BaseusTalk(model)
        talk.feed(pa(0xaa, 0x8b, 1))
        talk.takeOutbox()
        talk.feed(pa(0xaa, 0x8c, button, slot.slot, 6))
        val query = pa(0xba, 0x8e, button, slot.slot, 6)
        assertArrayEquals(query, talk.takeOutbox().single())
        assertTrue(talk.allowed(query))
        talk.feed(pa(0xaa, 0x8e, button, slot.slot, 6, 2, 1, 2))
        val key = "baseus_anc_cycle_${button}_${slot.slot}_0"
        assertNull(talk.change(SettingChange.Toggle("baseus_anc_cycle_${button}_${slot.slot}_1", false)))
        val change = talk.change(SettingChange.Toggle(key, true))!!
        assertArrayEquals(pa(0xba, 0x8f, button, slot.slot, 6, 3, 1, 2, 0), change.first())
        assertTrue(change.all(talk::allowed))
        assertFalse(talk.allowed(pa(0xba, 0x8f, button, slot.slot, 6, 1, 0)))
    }

    @Test
    fun writesModelSpecificLightingFieldsOnlyAfterValidStatus() {
        val talk = BaseusTalk(product("AeQur 30 Air"))
        assertTrue(talk.start().any { it.contentEquals(hex("ba40")) })
        assertNull(talk.change(SettingChange.Level("baseus_lamp_brightness", 14)))
        talk.feed(hex("aa400201"))
        assertFalse(talk.groups.any { it.key == "baseus_lamp" })
        talk.feed(hex("aa400103010a"))
        val brightness = talk.change(SettingChange.Level("baseus_lamp_brightness", 14))!!
        assertArrayEquals(hex("ba410103010e"), brightness.first())
        assertTrue(brightness.all(talk::allowed))
        assertFalse(talk.allowed(hex("ba4101030115")))
        val animated = talk.change(SettingChange.Choice("baseus_lamp_color", "7"))!!
        assertArrayEquals(hex("ba410107000a"), animated.first())
        assertArrayEquals(hex("ba4102ffffff"), talk.change(SettingChange.Choice("baseus_lamp_mode", "off"))!!.first())

        val g10 = BaseusTalk(product("AeQur G10"))
        g10.feed(hex("aa400101"))
        assertArrayEquals(hex("ba410103"), g10.change(SettingChange.Choice("baseus_lamp_preset", "3"))!!.first())
        assertArrayEquals(hex("ba4100ff"), g10.change(SettingChange.Choice("baseus_lamp_mode", "off"))!!.first())
    }

    @Test
    fun publishesCompleteSmartConnectionListAndValidatesSelectedPeer() {
        val talk = BaseusMh1Talk()
        talk.feed(hex("aa3b0102"))
        assertTrue(talk.takeOutbox().isEmpty())
        talk.feed(hex("aa9601"))
        assertArrayEquals(hex("ba3e"), talk.takeOutbox().single())
        assertTrue(talk.allowed(hex("ba3e")))
        talk.feed(hex("aa3e00020101000102030405060550686f6e65"))
        assertFalse(talk.groups.any { it.key == "baseus_peers" })
        assertFalse(talk.feed(hex("aa3e0002020000102030")).changed)
        assertTrue(talk.feed(hex("405060024c54")).changed)
        val rows = talk.groups.single { it.key == "baseus_peers" }.settings
        assertEquals(listOf("Phone", "LT"), rows.filterIsInstance<Setting.Information>().map { it.value })
        val connect = talk.change(SettingChange.Toggle("baseus_peer_link_2", true))!!
        assertArrayEquals(hex("ba3d01102030405060"), connect.first())
        assertTrue(connect.all(talk::allowed))
        assertFalse(talk.allowed(hex("ba3d01102030405061")))
        assertTrue(talk.feed(hex("aa3d011020304050600101")).answers.isEmpty())
        assertTrue(talk.answers(connect.first(), talk.feed(hex("aa3d011020304050600201")).answers.single()))
        assertArrayEquals(hex("ba3d03102030405060"), talk.change(SettingChange.Press("baseus_peer_forget_2"))!!.first())
        assertNull(talk.change(SettingChange.Press("baseus_peer_forget_1")))
        talk.feed(hex("aa9600"))
        assertFalse(talk.groups.any { it.key == "baseus_peers" })
        assertFalse(talk.allowed(connect.first()))
    }

    @Test
    fun enablesDynamicSoundAfterModeReplyAndUsesFirmwareStrengthRange() {
        val talk = BaseusTalk(product("Baseus Bowie M3s"))
        assertTrue(talk.start().any { it.contentEquals(hex("ba91")) })
        val strength = SettingChange.Choice("baseus_dynamic_bass", "3")
        assertNull(talk.change(strength))
        talk.feed(hex("aa910102"))
        assertTrue(talk.groups.flatMap { it.settings }.any { it.key == strength.key })
        val write = talk.change(strength)!!
        assertArrayEquals(hex("ba920103"), write.first())
        assertTrue(write.all(talk::allowed))
        assertFalse(talk.allowed(hex("ba920104")))
        talk.feed(hex("aa9102aa024b004601"))
        assertEquals(75, talk.state.batteryLeft)
        assertNull(talk.change(strength))
    }

    @Test
    fun writesOnlyTheModelsDocumentedAncScenesAndCustomStrengths() {
        val talk = BaseusTalk(product("Baseus Bowie MC2 NC"))
        talk.feed(wrappedReply("020103330168"))
        assertNull(talk.change(SettingChange.Choice("baseus_anc_scene", "commute")))
        val travel = talk.change(SettingChange.Choice("baseus_anc_scene", "travel"))!!
        assertArrayEquals(hex("ba34016c"), travel.first())
        assertTrue(travel.all(talk::allowed))
        assertArrayEquals(hex("ba340103"), talk.change(SettingChange.Choice("baseus_anc_scene", "custom"))!!.first())
        talk.feed(wrappedReply("020103330103"))
        val strength = talk.change(SettingChange.Level("anc_level", 3))!!
        assertArrayEquals(hex("ba340103"), strength.first())
        assertTrue(strength.all(talk::allowed))
        assertFalse(talk.allowed(hex("ba340104")))
    }

    @Test
    fun changesShutterTimingOnlyForAnAssignedCameraGesture() {
        val talk = BaseusTalk(product("Baseus Bass BS2 NC"))
        val delayed = SettingChange.Choice("baseus_shutter_0_3", "1")
        talk.feed(wrappedReply("0201028b01"))
        talk.takeOutbox()
        talk.feed(wrappedReply("0201048c000312"))
        assertArrayEquals(hex("ba8e000312"), talk.takeOutbox().single())
        assertNull(talk.change(delayed))
        talk.feed(wrappedReply("0201068e0003120100"))
        val write = talk.change(delayed)!!
        assertArrayEquals(hex("ba8f0003120101"), write.first())
        assertTrue(write.all(talk::allowed))
        assertFalse(talk.allowed(hex("ba8f000312020001")))
    }

    @Test
    fun startsAndStopsMultipointPairingOnlyAfterCapabilityAndPeerList() {
        val talk = BaseusMh1Talk()
        val pair = SettingChange.Press("baseus_pair_device")
        talk.feed(hex("aa3b0102aa9601"))
        assertNull(talk.change(pair))
        talk.feed(hex("aa3e0000"))
        val start = talk.change(pair)!!.single()
        assertArrayEquals(hex("ba3c01"), start)
        assertTrue(talk.allowed(start))
        talk.bytes(start)
        assertNull(talk.change(pair))
        talk.feed(hex("aa3c01"))
        assertTrue(talk.takeOutbox().any { it.contentEquals(hex("ba3e")) })
        val stop = talk.change(pair)!!.single()
        assertArrayEquals(hex("ba3c00"), stop)
        talk.bytes(stop)
        assertTrue(talk.unanswered(stop))
        assertArrayEquals(stop, talk.change(pair)!!.single())
        talk.bytes(stop)
        talk.feed(hex("aa3c01"))
        assertArrayEquals(start, talk.change(pair)!!.single())
    }

    @Test
    fun balancesChannelsAndControlsOnlyAnAlreadyBoundSoundFitProfile() {
        val talk = BaseusTalk(product("Baseus Bowie MC2 NC"))
        val center = SettingChange.Level("balance", 0)
        assertNull(talk.change(center))
        val soundFit = SettingChange.Choice("baseus_sound_fit", "on")
        assertNull(talk.change(soundFit))
        talk.feed(wrappedReply("0201027a6e"))
        val frame = talk.change(center)!!.first()
        assertArrayEquals(hex("ba7b64"), frame)
        assertTrue(talk.allowed(frame))
        assertFalse(talk.allowed(hex("ba7b6f")))
        talk.feed(wrappedReply("0201025b01"))
        assertNull(talk.change(soundFit))
        talk.feed(wrappedReply("0201024e01"))
        val set = talk.change(soundFit)!!.single()
        assertArrayEquals(hex("ba4f01"), set)
        assertTrue(talk.allowed(set))
        talk.bytes(set)
        talk.feed(wrappedReply("0201024f01"))
        assertEquals("on", talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>()
            .single { it.key == soundFit.key }.value)
        talk.feed(wrappedReply("0201025b00"))
        assertNull(talk.change(soundFit))
    }

    @Test
    fun previewsKnownRingtonesAndWritesOnlyCatalogueEqIds() {
        var elapsed = 0L
        val talk = BaseusSleepTalk(elapsedMs = { elapsed })
        val preset = "Voice of Nature"
        assertNull(talk.eqPresetFrames(preset))
        talk.feed(BaseusWire.alarm(0x12, 1, pa(0)))
        val eqFrames = talk.eqPresetFrames(preset)!!
        assertArrayEquals(BaseusWire.alarm(0x12, 2, pa(31)), eqFrames.first())
        assertTrue(eqFrames.all(talk::allowed))
        talk.bytes(eqFrames.first())
        talk.feed(BaseusWire.alarm(0x12, 2, pa(1)))
        talk.feed(BaseusWire.alarm(0x12, 1, pa(31)))
        assertEquals(preset, talk.eqReport?.preset)
        assertNull(talk.eqPresetFrames("32"))
        talk.feed(BaseusWire.alarm(1, 1, pa(0)))
        talk.change(SettingChange.Press("baseus_alarm_new"))
        talk.change(SettingChange.Choice("baseus_alarm_sound", "3"))
        val listen = talk.change(SettingChange.Press("baseus_alarm_preview"))!!.single()
        assertArrayEquals(BaseusWire.alarm(5, 2, pa(3, 1, 60)), listen)
        assertTrue(talk.allowed(listen))
        talk.feed(BaseusWire.alarm(5, 2, pa(1)))
        assertTrue(talk.poll().isEmpty())
        elapsed = 12_001
        val stop = talk.poll().single()
        assertArrayEquals(BaseusWire.alarm(5, 2, pa(3, 0, 60)), stop)
        assertTrue(talk.allowed(stop))
        talk.feed(BaseusWire.alarm(5, 2, pa(1)))
        assertTrue(talk.poll().isEmpty())
        assertTrue(talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Action>()
            .any { it.key == "baseus_alarm_save" })
    }

    @Test
    fun usesVersionedScenesAndRetainsReportedTransparencyVariant() {
        val base = BaseusTalk(product("Baseus Bass BH1 NC"))
        val adaptive = SettingChange.Choice("baseus_anc_scene", "adaptive")
        base.feed(hex("aa330165aa1900110f0000"))
        assertNull(base.change(adaptive))
        base.feed(hex("aa190011100000"))
        assertArrayEquals(hex("ba340168"), base.change(adaptive)!!.first())
        val wrapped = BaseusTalk(product("Baseus Bowie MC2 NC"))
        wrapped.feed(wrappedReply("0201053301650402"))
        val mode = Command.ANC_MODE.labels.entries.first { it.value == "transparency" }.key
        val transparency = wrapped.set(Command.ANC_MODE, mode)!!.first()
        assertArrayEquals(hex("ba340204"), transparency)
        assertTrue(wrapped.allowed(transparency))
        assertFalse(wrapped.allowed(hex("ba340205")))
    }

    private fun product(name: String): BaseusProduct = requireNotNull(BaseusModels.fromName(name))
    private fun hex(text: String): ByteArray = text.hexBytes()
    private fun wrappedReply(content: String): ByteArray {
        val body = hex(content)
        val frame = pa(0x78, 0x9c) + (body.size + 6).be16() + body
        return frame + BaseusWire.crc(frame).be16()
    }
}
