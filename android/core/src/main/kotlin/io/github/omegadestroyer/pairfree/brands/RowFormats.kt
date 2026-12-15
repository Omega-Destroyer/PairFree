package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.rows.JabraLabels
import io.github.omegadestroyer.pairfree.rows.RowFormatter
import io.github.omegadestroyer.pairfree.rows.RowWords
import io.github.omegadestroyer.pairfree.rows.Word

/*
 * What the rows' tables (data/<brand>/rows.json) cannot say for three brands: rows whose key is built from numbers or from text the earbuds report. Each is
 * the brand's own code, handed over by its spec's `rowFormat` (docs/ROWS_CLEANUP.md).
 */

/** Jabra's rows are keyed by the hash of the setting (`jb_<hash>`): the words come from the table generated out of data/jabra/settings.json. */
object JabraRowFormat : RowFormatter {
    override fun title(key: String, words: RowWords): Word? =
        if (!key.startsWith("jb_")) null else Word(JabraLabels.TITLE[key.removePrefix("jb_")] ?: JabraLabels.FIXED_TITLE[key] ?: "unknown")

    override fun group(key: String, words: RowWords): Word? =
        if (!key.startsWith("jb_")) null else Word(JabraLabels.GROUP[key.removePrefix("jb_")] ?: "setting_group_other")

    override fun option(key: String, option: String, words: RowWords): List<Word>? {
        if (!key.startsWith("jb_")) return null
        return listOf(
            when {
                option == "off" -> Word("action_off")
                option.startsWith("min_") -> Word("setting_power_off_timer_minutes", listOf(option.removePrefix("min_").toIntOrNull() ?: return null))
                option.startsWith("db_") -> Word("jb_fixed_db", listOf(option.removePrefix("db_")))
                else -> JabraLabels.OPTION[option]?.let { Word(it) } ?: Word.text(option.replace('_', ' '))
            },
        )
    }
}

/** Sony's general settings are named by the title the earbuds give (`sony_gs_<TITLE>`, or `sony_gs_raw:<their own text>`), and the Ult button by its sound effect. */
object SonyRowFormat : RowFormatter {
    override fun title(key: String, words: RowWords): Word? {
        if (key.startsWith("ult_button_")) {
            val effect = key.removePrefix("ult_button_")
            return Word("setting_ult_button", listOf(words.option("sound_effect", effect)?.singleOrNull() ?: Word.text(effect)))
        }
        if (!key.startsWith("sony_gs_")) return null
        val title = key.removePrefix("sony_gs_")
        if (title.startsWith("raw:")) return Word.text(title.removePrefix("raw:"))
        val known = when (title) {
            "TOUCH_PANEL_SETTING" -> "setting_touch_panel"
            "FACETAP_SETTING", "SELECTABLE_FACETAP_SETTING" -> "setting_wide_area_tap"
            "SIDETONE_SETTING" -> "setting_sidetone"
            "TWS_ONE_SIDE_USE_NCASM_SETTING" -> "setting_noise_one_earbud"
            "TAP_SENSITIVITY_SETTING" -> "setting_tap_sensitivity"
            "VOICE_GUIDANCE_SETTING" -> "setting_voice_guidance"
            else -> null
        }
        return if (known != null) Word(known) else Word.text(title.lowercase().removeSuffix("_setting").replace('_', ' ').replaceFirstChar { it.uppercase() })
    }
}

/**
 * QCY's AI noise cancelling matrix (items 55 and 56) is keyed by activity and noise level (`qcy_ai_<activity>_<noise>`), and each cell's
 * option is a packed mode, scene and level; the row's words say the activity and noise, its options what the earbuds do there.
 */
object QcyRowFormat : RowFormatter {
    override fun title(key: String, words: RowWords): Word? {
        if (!key.startsWith("qcy_ai_") || key == "qcy_ai_anc") return null
        val parts = key.removePrefix("qcy_ai_").split('_')
        if (parts.size != 2) return null
        return Word("setting_qcy_ai_row", listOf(Word("setting_qcy_ai_activity_${parts[0]}"), Word("setting_qcy_ai_noise_${parts[1]}")))
    }

    override fun option(key: String, option: String, words: RowWords): List<Word>? {
        if (key == "qcy_disconnect_power") {
            return listOf(if (option == "off") Word("action_off") else Word("setting_qcy_minutes", listOf(option.toIntOrNull() ?: return null)))
        }
        if (!key.startsWith("qcy_ai_")) return null
        if (option == "off") return listOf(Word("action_off"))
        if (option == "adaptive") return listOf(Word("scene_adaptive"))
        if (option.startsWith("transparency_")) {
            val level = option.removePrefix("transparency_").toIntOrNull() ?: return null
            return listOf(Word("setting_qcy_ai_target", listOf(Word("anc_transparency"), level)))
        }
        if (option.startsWith("anc_")) {
            val body = option.removePrefix("anc_")
            val scene = when (body.substringBeforeLast('_')) {
                "noisy" -> Word("setting_scene_noisy")
                "commuting" -> Word("setting_scene_commuting")
                "indoor" -> Word("scene_indoor")
                "anti_wind" -> Word("scene_wind")
                else -> return null
            }
            val level = body.substringAfterLast('_').toIntOrNull() ?: return null
            return listOf(Word("setting_qcy_ai_target", listOf(scene, level)))
        }
        return null
    }
}

/** Baseus's gesture rows are keyed by button and press number (`baseus_gesture_<button>_<press>`), and its ANC cycle rows by two numbers. */
object BaseusRowFormat : RowFormatter {
    override fun title(key: String, words: RowWords): Word? = if (key.startsWith("baseus_gesture_")) gesture(key) else null

    override fun group(key: String, words: RowWords): Word? = if (key.startsWith("baseus_gesture_")) gesture(key) else null

    private fun gesture(key: String): Word {
        val suffix = key.removePrefix("baseus_gesture_")
        val press = Word(
            when (suffix.substringAfter('_')) {
                "0" -> "setting_baseus_double_press"
                "1" -> "setting_baseus_triple_press"
                "2" -> "setting_baseus_hold"
                else -> "gesture_tap"
            },
        )
        val button = when (suffix.substringBefore('_')) {
            "0" -> "left"
            "1" -> "right"
            "3" -> "setting_baseus_power_button"
            "4" -> "setting_baseus_volume_button"
            "5" -> "setting_ef_button_nc"
            else -> return press
        }
        return Word("setting_ef_button", listOf(Word(button), press))
    }
}
