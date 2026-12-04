package io.github.omegadestroyer.pairfree.rows

import io.github.omegadestroyer.pairfree.brands.Brands

/**
 * One string of the strings file chosen for a row: its [name] (an entry of `values/strings.xml`, which the translators work from) and the values of its
 * places in order. An argument is a number, text or another [Word]. The Android screens look the name up in the app's resources, the desktop apps in their
 * text table; nothing here knows either (docs/ROWS_CLEANUP.md).
 */
data class Word(val name: String, val args: List<Any> = emptyList())

/** What an action asks before it is sent: the [body] of the question, and whether it is asked only to start (not to stop) the action. */
class ActionConfirm(val body: String, val onlyWhenInactive: Boolean)

/** The question asked before a choice is sent: its [body] and the [label] of the button that confirms. */
class ChoiceConfirm(val body: String, val label: String)

/**
 * Everything one brand's rows say that is data: which string names each row, option, group and action, and what is confirmed first. Written by
 * `tools/gen_brand_rows.py` from `data/<brand>/rows.json` (names only: the words stay in the strings file) and given to the app by [io.github.omegadestroyer.pairfree.brands.BrandSpec.rows].
 */
class RowData(
    val titles: Map<String, String> = emptyMap(),
    val notes: Map<String, String> = emptyMap(),
    val groups: Map<String, String> = emptyMap(),
    val groupNotes: Map<String, String> = emptyMap(),
    val actionStart: Map<String, String> = emptyMap(),
    val actionStop: Map<String, String> = emptyMap(),
    /** Option tables: table name, then option to the names of the strings that say it (several are joined by the screen). */
    val options: Map<String, Map<String, List<String>>> = emptyMap(),
    val optionKeys: Map<String, String> = emptyMap(),
    val optionPrefixes: Map<String, String> = emptyMap(),
    val choiceConfirms: Map<String, ChoiceConfirm> = emptyMap(),
    val actionConfirms: Map<String, ActionConfirm> = emptyMap(),
    /** Confirmed actions that change nothing the user could lose: the dialog is not styled as destructive. */
    val harmless: Set<String> = emptySet(),
    /** Information rows whose value is an option name that is shown in words. */
    val informationWords: Set<String> = emptySet(),
    val informationWordPrefixes: List<String> = emptyList(),
    /** Actions that open a page instead of sending anything. */
    val links: Map<String, String> = emptyMap(),
)

/**
 * The words and confirmations of the brands' setting rows, looked up by key over the data of every brand ([Rows.words]). A key belongs to one brand, so there
 * is no order between brands; `tools/gen_brand_rows.py` refuses a key two brands define.
 */
class RowWords(private val data: List<RowData>) {
    private fun name(table: (RowData) -> Map<String, String>, key: String): String? = data.firstNotNullOfOrNull { table(it)[key] }

    fun title(key: String): Word? = name({ it.titles }, key)?.let { Word(it) }
    fun note(key: String): Word? = name({ it.notes }, key)?.let { Word(it) }
    fun group(key: String): Word? = name({ it.groups }, key)?.let { Word(it) }
    fun groupNote(key: String): Word? = name({ it.groupNotes }, key)?.let { Word(it) }
    fun actionStart(key: String): Word? = name({ it.actionStart }, key)?.let { Word(it) }
    fun actionStop(key: String): Word? = name({ it.actionStop }, key)?.let { Word(it) }

    /** The words of one option of a row (several strings are joined by the screen with a colon), or null when no brand names it. */
    fun option(key: String, option: String): List<Word>? = data.firstNotNullOfOrNull { d ->
        val table = d.optionKeys[key] ?: d.optionPrefixes.entries.firstOrNull { key.startsWith(it.key) }?.value ?: return@firstNotNullOfOrNull null
        d.options[table]?.get(option)
    }?.map { Word(it) }

    /** True when picking an option of this choice is confirmed first. */
    fun confirmsChoice(key: String): Boolean = data.any { key in it.choiceConfirms }
    fun choiceConfirmBody(key: String): Word? = data.firstNotNullOfOrNull { it.choiceConfirms[key] }?.let { Word(it.body) }
    fun choiceConfirmLabel(key: String): Word? = data.firstNotNullOfOrNull { it.choiceConfirms[key] }?.let { Word(it.label) }

    /** True when pressing this action is confirmed first (a start only, where the row says so). */
    fun confirmsAction(key: String, active: Boolean): Boolean = data.firstNotNullOfOrNull { it.actionConfirms[key] }?.let { !(it.onlyWhenInactive && active) } ?: false
    fun actionConfirmBody(key: String): Word? = data.firstNotNullOfOrNull { it.actionConfirms[key] }?.let { Word(it.body) }
    fun harmless(key: String): Boolean = data.any { key in it.harmless }

    /** True when the value of this Information row is an option name, shown in words. */
    fun informationInWords(key: String): Boolean = data.any { d -> key in d.informationWords || d.informationWordPrefixes.any { key.startsWith(it) } }

    /** The page this action opens instead of sending anything, if it does. */
    fun link(key: String): String? = data.firstNotNullOfOrNull { it.links[key] }
}

/** The rows' words of every brand the app knows. */
object Rows {
    /** The brands' own data, then the vocabulary every brand shares (`data/shared/rows.json`: generic keys such as `anc` and `balance`). */
    val words: RowWords by lazy { RowWords(Brands.ALL.mapNotNull { it.rows } + SharedRows.data) }
}
