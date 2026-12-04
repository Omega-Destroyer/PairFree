package io.github.omegadestroyer.pairfree.shell

import io.github.omegadestroyer.pairfree.rows.Rows
import io.github.omegadestroyer.pairfree.rows.Signed
import io.github.omegadestroyer.pairfree.rows.Word

/**
 * The words for the brands' setting rows in one language: the shared lookup (`Rows.words`, android/core, the same the Android screens use) says which entry of
 * the strings file names each group, row, option, level and button, and this looks it up in [strings] (docs/ROWS_CLEANUP.md).
 */
class SettingWords(private val strings: DesktopStrings) {
    /** The text of a word the lookup chose: its entry of the strings table, with its arguments. A word with no name is a text shown as it is. */
    fun rowText(word: Word): String {
        if (word.name.isEmpty()) return word.args.first().let { if (it is Signed) it.text else it.toString() }
        // Android's `signed()` keeps a sign before its number in right-to-left languages; the desktop does that where it mirrors (docs/DESKTOP.md).
        return strings.text(word.name, *word.args.map { if (it is Word) rowText(it) else if (it is Signed) it.text else it }.toTypedArray())
    }

    fun groupTitle(key: String): String = rowText(Rows.words.group(key) ?: Word("setting_group_other"))

    fun groupNote(key: String): String? = Rows.words.groupNote(key)?.let { rowText(it) }

    /** A row's title; a key no table names shows as it is, so a missing word is seen at once. */
    fun settingTitle(key: String): String = Rows.words.title(key)?.let { rowText(it) } ?: key

    fun settingNote(key: String): String? = Rows.words.note(key)?.let { rowText(it) }

    fun optionLabel(key: String, option: String): String = Rows.words.option(key, option)?.joinToString(": ") { rowText(it) } ?: option

    /** A level's value in words where it has some: balance from the middle, the tone from soft to clear. */
    fun levelName(key: String, value: Int, max: Int): String = Rows.words.level(key, value, max)?.let { rowText(it) } ?: value.toString()

    fun actionStartText(key: String): String = rowText(Rows.words.actionStart(key) ?: Word("setting_action_start"))

    fun actionStopText(key: String): String = rowText(Rows.words.actionStop(key) ?: Word("setting_action_stop"))
}
