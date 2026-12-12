package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The mode editor (docs/bose/PROTOCOL.md section 7), built from Bose's mode details and naming screens (13.3.4: QP4, MQ4, C19041rS4): a mode is written whole with 31.6 SETGET,
 * cleared with 31.9 START and listed in the favourites by 31.8 SETGET. The replies are the four modes of the QuietComfort Headphones' report (issue #106,
 * data/bose/reports/4075_1.0.6_after_mode_button.txt), whose capabilities read `02 02 00 00 00 09`, and made-up ones where that device has no room or no favourites.
 */
class BoseModeEditorTest {
    private fun status(function: Int, hex: String) = BosePacket(function, BoseOperator.STATUS, hex.hexBytes())

    /** A 48-byte 31.6 reply: [index, prompt x2, user slot, set up, favourite, name x32, 3 unused, flags, level, auto, spatial, 0, wind, anc]. */
    private fun config(index: Int, prompt: Int, userSlot: Boolean, configured: Boolean, flags: Int, level: Int, name: String = "", auto: Int = 0, spatial: Int = 0, wind: Int = 0, anc: Int = 0): BosePacket {
        val p = ByteArray(48)
        p[0] = index.toByte()
        p[2] = prompt.toByte()
        p[3] = (if (userSlot) 1 else 0).toByte()
        p[4] = (if (configured) 1 else 0).toByte()
        p[5] = 1
        name.encodeToByteArray().copyInto(p, 6)
        p[41] = flags.toByte()
        p[42] = level.toByte()
        p[43] = auto.toByte()
        p[44] = spatial.toByte()
        p[46] = wind.toByte()
        p[47] = anc.toByte()
        return BosePacket(BoseFunction.AUDIO_MODES_MODE_CONFIG, BoseOperator.STATUS, p)
    }

    private fun setting(s: BoseSession, key: String) = s.groups.flatMap { it.settings }.firstOrNull { it.key == key }

    /** The QuietComfort Headphones as reported: Quiet and Aware, then two modes the user made (Outdoor and Relax), no favourites, none free. */
    private fun qcHeadphones(current: Int = 3): BoseSession = BoseSession().also { s ->
        s.receive(status(BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS, "407501"))
        s.receive(status(BoseFunction.AUDIO_MODES_CAPABILITIES, "020200000009"))
        s.receive(config(0, 1, false, false, 0x00, 0, "Quiet"))
        s.receive(config(1, 2, false, false, 0x00, 10, "Aware"))
        s.receive(config(2, 8, true, true, 0x09, 0, "Outdoor", wind = 1))
        s.receive(config(3, 14, true, true, 0x09, 10, "Relax"))
        s.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "0$current"))
    }

    /** Headphones with every capability, room for one more mode, and the favourites: modes 0, 1 and 4 in the quick list, at least one to stay. */
    private fun fullEditor(): BoseSession = BoseSession().also { s ->
        s.receive(status(BoseFunction.PRODUCT_INFO_PRODUCT_ID_VARIANTS, "407501"))
        s.receive(status(BoseFunction.AUDIO_MODES_CAPABILITIES, "0203000000" + "3f" + "01"))
        s.receive(config(0, 1, false, false, 0x00, 0, "Quiet"))
        s.receive(config(1, 2, false, false, 0x00, 10, "Aware"))
        s.receive(config(2, 10, true, true, 0x1f, 4, "Home", auto = 1, spatial = 2, wind = 0, anc = 1))
        s.receive(config(3, 0, true, false, 0x1f, 5))
        s.receive(config(4, 12, true, true, 0x1f, 7, "Music"))
        s.receive(status(BoseFunction.AUDIO_MODES_FAVORITES, "0513"))
        s.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "02"))
    }

    @Test
    fun theFavouritesAreTheBitmaskBosesAppReads() {
        // Five modes, one byte of bits: modes 0, 1 and 4 are 0b10011.
        val s = fullEditor()
        s.receive(status(BoseFunction.AUDIO_MODES_FAVORITES, "0513"))
        // Writing them back is the app's payload: the count, then the bits with mode 0 in the last byte.
        val sent = s.change(SettingChange.Choice(BoseSession.KEY_MODE_DELETE, "Music"))
        assertEquals(BosePacket.start(BoseFunction.AUDIO_MODES_RESET, 4), sent!!.single())
        s.receive(BosePacket(BoseFunction.AUDIO_MODES_RESET, BoseOperator.RESULT, byteArrayOf(4)))
        val out = s.takeOutbox()
        assertEquals(BosePacket(BoseFunction.AUDIO_MODES_FAVORITES, BoseOperator.SETGET, "0503".hexBytes()), out.first(), "modes 0 and 1 stay")
    }

    @Test
    fun theStartReadsTheFavouritesAndTheNamesTheHeadphonesAccept() {
        val start = BoseSession().start()
        assertTrue(BosePacket.get(BoseFunction.AUDIO_MODES_FAVORITES) in start)
        assertTrue(BosePacket.get(BoseFunction.AUDIO_MODES_NAMES_SUPPORTED) in start)
    }

    @Test
    fun theHeadphonesWithNoFreeSlotRenameAndClearTheirOwnModes() {
        val s = qcHeadphones()
        assertNull(setting(s, BoseSession.KEY_MODE_NEW), "both user slots hold a mode")
        // The current mode is Relax (prompt 14): its name is a choice, and the other names are offered.
        val rename = setting(s, BoseSession.KEY_MODE_RENAME) as Setting.Choice
        assertEquals("Relax", rename.value)
        assertEquals(listOf("Commute", "Focus", "Home", "Music", "Outdoor", "Relax", "Run", "Walk", "Work", "Workout"), rename.options)
        assertEquals(listOf("Outdoor", "Relax"), (setting(s, BoseSession.KEY_MODE_DELETE) as Setting.Choice).options, "Quiet and Aware cannot be cleared")
        // Bose's write: the whole mode, the prompt (Run is 0 20) and the name changed, the level and the other fields as they were.
        val sent = s.change(SettingChange.Choice(BoseSession.KEY_MODE_RENAME, "Run"))!!.single()
        val name = ByteArray(32).also { "Run".encodeToByteArray().copyInto(it) }
        assertEquals(BoseFunction.AUDIO_MODES_MODE_CONFIG, sent.function)
        assertEquals(BoseOperator.SETGET, sent.operator)
        assertEquals(byteArrayOf(3, 0, 20).toList() + name.toList() + byteArrayOf(10, 0, 0, 0, 0).toList(), sent.payload.toList())
        assertEquals("Run", (setting(s, "audio_mode") as Setting.Choice).value, "the screen shows the new name at once")
    }

    @Test
    fun clearingAModeIsTheAppsResetThenTheFirstModeWhereThereAreNoFavourites() {
        val s = qcHeadphones(current = 3)
        val sent = s.change(SettingChange.Choice(BoseSession.KEY_MODE_DELETE, "Relax"))!!.single()
        assertEquals(BosePacket.start(BoseFunction.AUDIO_MODES_RESET, 3), sent)
        assertTrue(s.allowed(sent), "the per-mode reset is not the device's factory default")
        assertTrue(s.takeOutbox().isEmpty())
        s.receive(BosePacket(BoseFunction.AUDIO_MODES_RESET, BoseOperator.RESULT, byteArrayOf(3)))
        // It was the current mode: the headphones go to mode 0, as the app does without favourites, and every mode is read again.
        assertEquals(
            listOf(BosePacket.start(BoseFunction.AUDIO_MODES_CURRENT_MODE, 0, 1), BosePacket.start(BoseFunction.AUDIO_MODES_GET_ALL)),
            s.takeOutbox(),
        )
        assertEquals(listOf("Quiet", "Aware", "Outdoor"), (setting(s, "audio_mode") as Setting.Choice).options)
    }

    @Test
    fun aRefusedResetClearsTheSlotByHandAsTheAppDoes() {
        val s = qcHeadphones(current = 2)
        s.change(SettingChange.Choice(BoseSession.KEY_MODE_DELETE, "Relax"))
        s.receive(BosePacket(BoseFunction.AUDIO_MODES_RESET, BoseOperator.ERROR, byteArrayOf(5)))
        val out = s.takeOutbox().single()
        // The slot written back with no prompt, no name and level 5; the other fields as they were (this reply has 48 bytes, so the ANC byte is written too).
        assertEquals(BoseFunction.AUDIO_MODES_MODE_CONFIG, out.function)
        assertEquals(listOf(3, 0, 0), out.payload.take(3).map { it.toInt() })
        assertEquals(ByteArray(32).toList(), out.payload.drop(3).take(32))
        assertEquals(5, out.payload[35].toInt())
        // The device then reports the empty slot.
        s.receive(config(3, 0, true, false, 0x09, 5))
        assertEquals(listOf("Quiet", "Aware", "Outdoor"), (setting(s, "audio_mode") as Setting.Choice).options)
    }

    @Test
    fun aNewModeTakesTheFirstFreeSlotAtLevelFiveAndJoinsTheFavourites() {
        val s = fullEditor()
        val names = (setting(s, BoseSession.KEY_MODE_NEW) as Setting.Choice).options
        assertTrue("Commute" in names && "Workout" in names && names.size == 10)
        val sent = s.change(SettingChange.Choice(BoseSession.KEY_MODE_NEW, "Focus"))!!.single()
        val name = ByteArray(32).also { "Focus".encodeToByteArray().copyInto(it) }
        // [index, prompt x2, name, level 5 (Bose's naming screen), auto, spatial, wind, anc], as the empty slot reported them.
        assertEquals(byteArrayOf(3, 0, 13).toList() + name.toList() + byteArrayOf(5, 0, 0, 0, 0).toList(), sent.payload.toList())
        assertNull(setting(s, BoseSession.KEY_MODE_NEW), "no free slot is left")
        assertTrue(s.takeOutbox().isEmpty(), "nothing else goes before the headphones answer")
        // The headphones answer with the mode: it joins the favourites and becomes the current mode.
        s.receive(config(3, 13, true, true, 0x1f, 5, "Focus"))
        val out = s.takeOutbox()
        assertEquals(BosePacket(BoseFunction.AUDIO_MODES_FAVORITES, BoseOperator.SETGET, "051b".hexBytes()), out[0])
        assertEquals(BosePacket.start(BoseFunction.AUDIO_MODES_CURRENT_MODE, 3, 1), out[1])
        assertEquals("Focus", (setting(s, "audio_mode") as Setting.Choice).value)
    }

    @Test
    fun theLastFavouritesCannotBeCleared() {
        val s = fullEditor()
        // Favourites 0, 1 and 4 with a minimum of 1: Music is a favourite and may go, Home is not one and may go.
        assertEquals(listOf("Home", "Music"), (setting(s, BoseSession.KEY_MODE_DELETE) as Setting.Choice).options)
        s.receive(status(BoseFunction.AUDIO_MODES_FAVORITES, "0501"))
        assertEquals(listOf("Home", "Music"), (setting(s, BoseSession.KEY_MODE_DELETE) as Setting.Choice).options, "only Quiet is a favourite: the user modes are free to go")
        // Where the only favourite is a user mode, it stays.
        s.receive(status(BoseFunction.AUDIO_MODES_FAVORITES, "0510"))
        assertEquals(listOf("Home"), (setting(s, BoseSession.KEY_MODE_DELETE) as Setting.Choice).options)
    }

    @Test
    fun theModesOwnFieldsAreRowsWhereTheModeAndTheHeadphonesAllowThem() {
        val s = fullEditor()
        assertEquals(Setting.Toggle(BoseSession.KEY_MODE_AUTO, true), setting(s, BoseSession.KEY_MODE_AUTO))
        assertEquals(Setting.Toggle(BoseSession.KEY_MODE_ANC, true), setting(s, BoseSession.KEY_MODE_ANC))
        assertEquals("head", (setting(s, "spatial_audio_mode") as Setting.Choice).value)
        val auto = s.change(SettingChange.Toggle(BoseSession.KEY_MODE_AUTO, false))!!.single()
        // [index, prompt x2, name, level, auto, spatial, wind, anc]: only the auto byte changed.
        val name = ByteArray(32).also { "Home".encodeToByteArray().copyInto(it) }
        assertEquals(byteArrayOf(2, 0, 10).toList() + name.toList() + byteArrayOf(4, 0, 2, 0, 1).toList(), auto.payload.toList())
        val anc = s.change(SettingChange.Toggle(BoseSession.KEY_MODE_ANC, false))!!.single()
        assertEquals(byteArrayOf(2, 0, 10).toList() + name.toList() + byteArrayOf(4, 0, 2, 0, 0).toList(), anc.payload.toList())
        val spatial = s.change(SettingChange.Choice("spatial_audio_mode", "room"))!!.single()
        assertEquals(byteArrayOf(2, 0, 10).toList() + name.toList() + byteArrayOf(4, 0, 1, 0, 0).toList(), spatial.payload.toList())
        // Quiet allows none of them (flags 00).
        s.receive(status(BoseFunction.AUDIO_MODES_CURRENT_MODE, "00"))
        assertNull(setting(s, BoseSession.KEY_MODE_AUTO))
        assertNull(setting(s, BoseSession.KEY_MODE_ANC))
        assertNull(setting(s, BoseSession.KEY_MODE_RENAME), "Bose's modes are not renamed")
    }

    @Test
    fun theQcHeadphonesShowNoFieldTheirCapabilitiesLeaveOut() {
        // Their capabilities (09) have no automatic level, spatial audio or ANC toggle, whatever a mode's flags say.
        val s = qcHeadphones()
        assertNull(setting(s, BoseSession.KEY_MODE_AUTO))
        assertNull(setting(s, BoseSession.KEY_MODE_ANC))
    }

    @Test
    fun onlyTheNamesTheHeadphonesListAreOffered() {
        val s = fullEditor()
        // Bits for the prompts 7 (Commute), 12 (Music) and 20 (Run): bytes 0 to 4.
        s.receive(status(BoseFunction.AUDIO_MODES_NAMES_SUPPORTED, "8010100000"))
        assertEquals(listOf("Commute", "Music", "Run"), (setting(s, BoseSession.KEY_MODE_NEW) as Setting.Choice).options)
    }
}
