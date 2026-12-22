package io.github.omegadestroyer.pairfree.rows

/**
 * One string of the strings file chosen for a row: its [name] (an entry of `values/strings.xml`, which the translators work from) and the values of its
 * places in order. An argument is a number, text, [Signed] text or another [Word]. A word with no name is a text that is shown as it is (its first argument).
 * The Android screens look the name up in the app's resources, the desktop apps in their text table; nothing here knows either (docs/ROWS_CLEANUP.md).
 */
data class Word(val name: String, val args: List<Any> = emptyList()) {
    companion object {
        /** A text shown as it is. */
        fun text(text: String): Word = Word("", listOf(text))
    }
}

/** A number written with its sign: right-to-left screens keep the sign before the number (the Android resolver does that; the desktop shows the text). */
data class Signed(val text: String)

/** What an action asks before it is sent: the [body] of the question, and whether it is asked only to start (not to stop) the action. */
class ActionConfirm(val body: String, val onlyWhenInactive: Boolean)

/** The question asked before a choice is sent: its [body] (a spec, with the picked option as `{o}`) and the [label] of the button that confirms. */
class ChoiceConfirm(val body: String, val label: String)

/** How a text entry dialog differs from the plain one: the [hint] and the [confirm] button's words (names), and whether it starts with the row's value. */
class TextDialog(val hint: String? = null, val confirm: String? = null, val initialValue: Boolean = false)

/**
 * How a level's value is written. [kind]: `scaled` (the value times [scale] in [name]'s place, [zero] at 0), `balance` (from the [middle]: `half` of the
 * maximum or `zero`; [names] are left, right and centre), `format` ([name] with the value), `half_db` ([name] with the value in half steps, signed),
 * `tenths` (11 as 1.1), `signed` (+3, -2) and `tone5` ([names] for -2 to 2 around half the maximum). With [origin] the slider starts from its middle.
 */
class LevelSpec(
    val kind: String = "",
    val name: String = "",
    val zero: String = "",
    val scale: Int = 1,
    val middle: String = "half",
    val names: List<String> = emptyList(),
    val origin: Boolean = false,
)

/**
 * Everything one brand's rows say that is data: which string names each row, option, group and action, and what is confirmed first. Written by
 * `tools/gen_brand_rows.py` from `data/<brand>/rows.json` (names only: the words stay in the strings file) and given to the app by
 * [io.github.omegadestroyer.pairfree.brands.BrandSpec.rows].
 *
 * A word is a *spec*: the name of a string, a name with arguments (`name({n},{o})`), `{o}` (the subject as it is), `{H}` (humanised), `{hz}` (a number of
 * hertz), `{last}` (the text after the last underscore) or `=text` (a text that is not translated). In arguments: `{o}` the subject, `{n}` it as a number,
 * `{n+1}`, `{tail}` and `{tail+1}` the number its end holds, `{last}`, `@name` another string's words, or a number or text as it stands. The subject is the
 * option for options and the key for titles.
 */
class RowData(
    val titles: Map<String, String> = emptyMap(),
    /** Specs for every key that starts with the prefix (the longest prefix wins), where no title names the key itself. */
    val titlePrefixes: Map<String, String> = emptyMap(),
    val notes: Map<String, String> = emptyMap(),
    /** Notes shown in a dialog when a row marked blocked is tapped, by row key. */
    val blockedNotes: Map<String, String> = emptyMap(),
    val groups: Map<String, String> = emptyMap(),
    val groupNotes: Map<String, String> = emptyMap(),
    val actionStart: Map<String, String> = emptyMap(),
    val actionStartPrefixes: Map<String, String> = emptyMap(),
    val actionStop: Map<String, String> = emptyMap(),
    val actionStopPrefixes: Map<String, String> = emptyMap(),
    /**
     * Option tables: table name, then option to the specs of the words that say it (several are joined by the screen). The entry `*` says the words of any
     * option no entry names, `#` those of any number no entry names, and `@any` that the words every row shares ([optionAny]) come before `*` and `#`.
     */
    val options: Map<String, Map<String, List<String>>> = emptyMap(),
    val optionKeys: Map<String, String> = emptyMap(),
    val optionPrefixes: Map<String, String> = emptyMap(),
    /** The words of an option whatever the row (the vocabulary the brands share, such as "off"): the same specs. */
    val optionAny: Map<String, List<String>> = emptyMap(),
    val levels: Map<String, LevelSpec> = emptyMap(),
    val levelPrefixes: Map<String, LevelSpec> = emptyMap(),
    val choiceConfirms: Map<String, ChoiceConfirm> = emptyMap(),
    val actionConfirms: Map<String, ActionConfirm> = emptyMap(),
    val actionConfirmPrefixes: Map<String, ActionConfirm> = emptyMap(),
    /** Confirmed actions that change nothing the user could lose: the dialog is not styled as destructive. */
    val harmless: Set<String> = emptySet(),
    /** Information rows whose value is an option name that is shown in words. */
    val informationWords: Set<String> = emptySet(),
    val informationWordPrefixes: List<String> = emptyList(),
    /** Actions that open a page instead of sending anything. */
    val links: Map<String, String> = emptyMap(),
    val textDialogs: Map<String, TextDialog> = emptyMap(),
    /** Rows that do more than send: `fit_tone` and `find_tone` play a sound while the action is on (the screens know how). */
    val behaviours: Map<String, String> = emptyMap(),
)

/**
 * What no table can say: the words of a row whose key is built from numbers or names the earbuds report (alarm 3, a button's press, a title the device
 * sends). A brand gives one through [io.github.omegadestroyer.pairfree.brands.BrandSpec.rowFormat], in its own file; [words] is the lookup, for the
 * options of the parts.
 */
interface RowFormatter {
    fun title(key: String, words: RowWords): Word? = null
    fun group(key: String, words: RowWords): Word? = null
    fun option(key: String, option: String, words: RowWords): List<Word>? = null
}
