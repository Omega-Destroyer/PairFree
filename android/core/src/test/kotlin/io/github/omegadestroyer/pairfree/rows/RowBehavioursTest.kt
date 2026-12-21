package io.github.omegadestroyer.pairfree.rows

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * What the screens did with rows before the tables moved into data/<brand>/rows.json (the confirmations, the harmless set, the Information rows in words,
 * the links, the text entry, the tones and the sliders' origin): the lists the Android file kept by hand, as the data now says them. The words themselves
 * are checked by [RowWordsGoldenTest].
 */
class RowBehavioursTest {
    private val words = Rows.words

    @Test
    fun actionsThatAreConfirmedFirst() {
        val always = listOf(
            "restart", "power_off", "sh_personalized_reset", "jbl_case_saver_remove", "sc_neck_clear", "sc_hear_id_delete", "hw_pair_new", "baseus_alarm_delete",
            "baseus_tip_reset", "dell_save_eq", "dell_create_eq", "baseus_peer_forget_3",
        )
        for (key in always) {
            assertTrue(words.confirmsAction(key, false), key)
            assertTrue(words.confirmsAction(key, true), key)
        }
        // Dell's and Fairbuds' find sound is confirmed to start, not to stop.
        for (key in listOf("dell_find_sound", "fairbuds_find")) {
            assertTrue(words.confirmsAction(key, false), key)
            assertFalse(words.confirmsAction(key, true), key)
        }
        for (key in listOf("find", "baseus_alarm_edit_2", "hw_ring_left", "sh_fit_test")) assertFalse(words.confirmsAction(key, false), key)
    }

    @Test
    fun theQuestionsAsked() {
        assertEquals(Word("setting_restart_body"), words.actionConfirmBody("restart"))
        assertEquals(Word("setting_power_off_body"), words.actionConfirmBody("power_off"))
        assertEquals(Word("setting_baseus_peer_forget_body"), words.actionConfirmBody("baseus_peer_forget_7"))
        assertEquals(Word("setting_dell_find_sound_warning"), words.actionConfirmBody("dell_find_sound"))
        assertEquals(Word("setting_baseus_alarm_delete_body"), words.actionConfirmBody("baseus_alarm_delete"))
        assertNull(words.actionConfirmBody("find"))
    }

    @Test
    fun choicesThatAreConfirmedFirst() {
        for (key in listOf("sh_peer_delete", "bose_peer_delete", "sc_peer_delete", "sc_dongle_remove", "hw_eq_delete")) {
            assertTrue(words.confirmsChoice(key), key)
            assertEquals(listOf("Phone"), listOf(words.choiceConfirmBody(key, "Phone")!!.args.single().toString()), key)
        }
        assertEquals(Word("setting_hw_eq_delete_confirm"), words.choiceConfirmLabel("hw_eq_delete"))
        assertEquals(Word("setting_sh_peer_delete_confirm"), words.choiceConfirmLabel("bose_peer_delete"))
        assertFalse(words.confirmsChoice("anc"))
    }

    @Test
    fun blockedRowsSayWhyTheyCannotChange() {
        assertEquals(Word("setting_ef_ldac_needs_two_devices_off"), words.blockedNote("ef_ldac"))
        assertNull(words.blockedNote("anc"))
    }

    @Test
    fun confirmedActionsThatLoseNothing() {
        for (key in listOf("dell_create_eq", "dell_find_sound", "fairbuds_find")) assertTrue(words.harmless(key), key)
        for (key in listOf("restart", "dell_save_eq", "baseus_tip_reset", "hw_pair_new")) assertFalse(words.harmless(key), key)
    }

    @Test
    fun informationRowsShownInWords() {
        val inWords = listOf(
            "sh_wear", "sh_wear_left", "sh_fit_left", "sc_calibrate_left", "sc_personal_anc_result", "hw_sleep_state", "dell_case_charging", "dell_conversation_focus",
            "dell_eq_custom", "dell_eq_save_status", "codec_in_use", "jbl_canal_result", "jbl_seal_left", "jbl_seal_right", "jbl_noise_left", "jbl_noise_right",
        )
        for (key in inWords) assertTrue(words.informationInWords(key), key)
        for (key in listOf("firmware", "dell_case_firmware", "battery")) assertFalse(words.informationInWords(key), key)
        assertEquals("information_pair", words.behaviour("sh_auracast_source"))
    }

    @Test
    fun actionsThatOpenAPage() {
        assertEquals("https://www.google.com/android/find", words.link("find_hub"))
        assertEquals("https://play.google.com/store/apps/details?id=com.thetileapp.tile", words.link("sk_tile"))
        assertNull(words.link("find"))
    }

    @Test
    fun textEntryAndTones() {
        val alarm = words.textDialog("baseus_alarm_time")!!
        assertEquals("setting_baseus_alarm_time_hint", alarm.hint)
        assertEquals("setting_baseus_alarm_save", alarm.confirm)
        assertTrue(alarm.initialValue)
        assertNull(words.textDialog("sh_auracast_code"))
        assertEquals("fit_tone", words.behaviour("sh_fit_test"))
        assertEquals("find_tone", words.behaviour("find_phone"))
        assertNull(words.behaviour("find"))
    }

    @Test
    fun slidersThatStartInTheMiddle() {
        for (key in listOf("balance", "sc_volume_balance", "clear_bass", "eq_bass", "eq_62", "eq_16000")) assertTrue(words.levelFromMiddle(key), key)
        for (key in listOf("jbl_case_screen_time", "volume_limit", "anc_strength")) assertFalse(words.levelFromMiddle(key), key)
    }

    @Test
    fun levelsInWords() {
        assertEquals(Word("setting_balance_left", listOf(2)), words.level("balance", 3, 10)?.let { if (it.name == "setting_balance_left") it else null }, "left of the middle")
        assertEquals(Word("setting_balance_middle"), words.level("balance", 5, 10))
        assertEquals(Word("setting_balance_right", listOf(1)), words.level("sc_volume_balance", 1, 12))
        assertEquals(Word("setting_jbl_case_never"), words.level("jbl_case_screen_time", 0, 12))
        assertEquals(Word("setting_jbl_case_seconds", listOf(15)), words.level("jbl_case_screen_time", 3, 12))
        assertEquals(Word("db", listOf("7")), words.level("sc_volume_limit_db", 7, 12))
        assertEquals(Word("db", listOf(Signed("+1.5"))), words.level("nt_eq_gain_3", 3, 24))
        assertEquals(Word("db", listOf(Signed("-0.5"))), words.level("nt_eq_gain_3", -1, 24))
        assertEquals(Word.text("1.5"), words.level("nt_eq_q", 15, 100))
        assertEquals(Word("", listOf(Signed("+2"))), words.level("eq_bass", 2, 12))
        assertEquals(Word("setting_tone_neutral"), words.level("ambient_custom_tone", 5, 10))
        assertNull(words.level("volume_limit", 4, 10))
    }
}
