package io.github.omegadestroyer.pairfree.rows

import io.github.omegadestroyer.pairfree.brands.Brands

/**
 * The words and confirmations of the brands' setting rows, looked up by key over the data of every brand ([Rows.words]) and, for the rows built from numbers
 * or names the earbuds report, the brands' [RowFormatter]s. A key belongs to one brand, so there is no order between brands; `tools/gen_brand_rows.py`
 * refuses a key two brands define. The words are [Word]s (names of strings): the Android screens and the desktop apps turn them into text.
 */
class RowWords(private val data: List<RowData>, private val formatters: List<RowFormatter> = emptyList()) {
    private fun <T> first(table: (RowData) -> Map<String, T>, key: String): T? = data.firstNotNullOfOrNull { table(it)[key] }

    private fun <T> byPrefix(table: (RowData) -> Map<String, T>, key: String): T? =
        data.mapNotNull { d -> table(d).entries.filter { key.startsWith(it.key) }.maxByOrNull { it.key.length } }.maxByOrNull { it.key.length }?.value

    fun title(key: String): Word? =
        first({ it.titles }, key)?.let { word(it, key) } ?: byPrefix({ it.titlePrefixes }, key)?.let { word(it, key) }
            ?: formatters.firstNotNullOfOrNull { it.title(key, this) } ?: hertz(key)

    fun note(key: String): Word? = first({ it.notes }, key)?.let { word(it, key) }
    fun blockedNote(key: String): Word? = first({ it.blockedNotes }, key)?.let { word(it, key) }
    fun group(key: String): Word? = first({ it.groups }, key)?.let { word(it, key) } ?: formatters.firstNotNullOfOrNull { it.group(key, this) }
    fun groupNote(key: String): Word? = first({ it.groupNotes }, key)?.let { word(it, key) }
    fun actionStart(key: String): Word? = (first({ it.actionStart }, key) ?: byPrefix({ it.actionStartPrefixes }, key))?.let { word(it, key) }
    fun actionStop(key: String): Word? = (first({ it.actionStop }, key) ?: byPrefix({ it.actionStopPrefixes }, key))?.let { word(it, key) }

    /** An equalizer band named by its frequency, key `eq_62` or `eq_16000` (HeyMelody's earbuds): "62 Hz", "16 kHz". */
    private fun hertz(key: String): Word? = if (key.startsWith("eq_")) key.removePrefix("eq_").toIntOrNull()?.let { hertz(it) } else null

    // The existing "hz"/"khz" strings.xml entries, not built text: a translation can reword the unit or its spacing.
    private fun hertz(hz: Int): Word = if (hz >= 1000) Word("khz", listOf(hz / 1000)) else Word("hz", listOf(hz))

    /** The words of one option of a row (several strings are joined by the screen with a colon), or null when no brand names it. */
    fun option(key: String, option: String): List<Word>? {
        formatters.firstNotNullOfOrNull { it.option(key, option, this) }?.let { return it }
        for (d in data) {
            // The longest matching prefix, as byPrefix picks above: a brand with both a short and a longer prefix must not have map order decide.
            val table = d.optionKeys[key] ?: d.optionPrefixes.entries.filter { key.startsWith(it.key) }.maxByOrNull { it.key.length }?.value ?: continue
            val entries = d.options[table] ?: continue
            val specs = entries[option] ?: (if ("@any" in entries) anyOption(option) else null) ?: (if (isNumber(option)) entries["#"] else null) ?: entries["*"] ?: continue
            if (specs == ANY) return anyOption(option)?.map { word(it, option) ?: return null }
            return specs.map { word(it, option) ?: return null }
        }
        return anyOption(option)?.map { word(it, option) ?: return null }
    }

    private val ANY = listOf("{any}")

    private fun anyOption(option: String): List<String>? = data.firstNotNullOfOrNull { it.optionAny[option] }

    private fun isNumber(text: String) = text.isNotEmpty() && text.removePrefix("-").let { it.isNotEmpty() && it.all(Char::isDigit) }

    /** A spec as a word for [subject] (an option, or a row's key); null when the spec needs a number the subject does not hold. */
    fun word(spec: String, subject: String): Word? {
        when {
            spec == "{o}" -> return Word.text(subject)
            spec == "{H}" -> return Word.text(subject.replace('_', ' ').replaceFirstChar { it.uppercase() })
            spec == "{hz}" -> return hertz(subject.takeLastWhile { it.isDigit() }.toIntOrNull() ?: return null)
            spec == "{last}" -> return Word.text(subject.substringAfterLast('_'))
            spec == "{title}" -> return title(subject)
            spec.startsWith("=") -> return Word.text(spec.substring(1))
            spec.startsWith("{last:") -> {
                val cases = spec.substring(6, spec.length - 1).split(';').associate { it.substringBefore('=') to it.substringAfter('=') }
                return word(cases[subject.substringAfterLast('_')] ?: cases["*"] ?: return null, subject)
            }
        }
        val open = spec.indexOf('(')
        if (open < 0) return Word(spec)
        val tail = subject.takeLastWhile { it.isDigit() }.toIntOrNull()
        val args = spec.substring(open + 1, spec.length - 1).split(',').map {
            when {
                it == "{o}" -> number(subject)
                it == "{n}" -> subject.toIntOrNull() ?: return null
                it == "{n+1}" -> (subject.toIntOrNull() ?: return null) + 1
                it == "{tail}" -> tail ?: return null
                it == "{tail+1}" -> (tail ?: return null) + 1
                it == "{last}" -> number(subject.substringAfterLast('_'))
                it.startsWith("@") -> Word(it.substring(1))
                else -> it.toIntOrNull() ?: it
            }
        }
        return Word(spec.substring(0, open), args)
    }

    /** A whole number written the usual way ("30", not "030") is passed as a number, so a string's `%d` takes it (issues #237 and #106); any other text stays text. */
    private fun number(text: String): Any = text.toIntOrNull()?.takeIf { it.toString() == text } ?: text

    /** The value of a level in words where it has some (balance from the middle, a tone from soft to clear), or null when it is just the number. */
    fun level(key: String, value: Int, max: Int): Word? {
        val spec = levelSpec(key) ?: return null
        val middle = if (spec.middle == "zero") 0 else max / 2
        return when (spec.kind) {
            "scaled" -> if (value == 0 && spec.zero.isNotEmpty()) Word(spec.zero) else Word(spec.name, listOf(value * spec.scale))
            "balance" -> when {
                value < middle -> Word(spec.names[0], listOf(middle - value))
                value > middle -> Word(spec.names[1], listOf(value - middle))
                else -> Word(spec.names[2])
            }
            "format" -> Word(spec.name, listOf(value.toString()))
            "half_db" -> {
                val size = "${kotlin.math.abs(value) / 2}${if (value % 2 == 0) "" else ".5"}"
                Word(spec.name, listOf(if (value > 0) Signed("+$size") else if (value < 0) Signed("-$size") else size))
            }
            "tenths" -> Word.text("${value / 10}.${value % 10}")
            "signed" -> if (value > 0) Word("", listOf(Signed("+$value"))) else if (value < 0) Word("", listOf(Signed(value.toString()))) else Word.text("0")
            "tone5" -> if (value - middle in -2..2) spec.names.getOrNull(value - middle + 2)?.let { Word(it) } else null
            else -> null
        }
    }

    private fun levelSpec(key: String): LevelSpec? = first({ it.levels }, key) ?: byPrefix({ it.levelPrefixes }, key)

    /** True when the slider of this level starts from its middle (balance, an equalizer band). */
    fun levelFromMiddle(key: String): Boolean = levelSpec(key)?.origin == true

    /** True when picking an option of this choice is confirmed first. */
    fun confirmsChoice(key: String): Boolean = data.any { key in it.choiceConfirms }
    fun choiceConfirmBody(key: String, option: String): Word? = first({ it.choiceConfirms }, key)?.let { word(it.body, option) }
    fun choiceConfirmLabel(key: String): Word? = first({ it.choiceConfirms }, key)?.let { Word(it.label) }

    private fun actionConfirm(key: String): ActionConfirm? = first({ it.actionConfirms }, key) ?: byPrefix({ it.actionConfirmPrefixes }, key)

    /** True when pressing this action is confirmed first (a start only, where the row says so). */
    fun confirmsAction(key: String, active: Boolean): Boolean = actionConfirm(key)?.let { !(it.onlyWhenInactive && active) } ?: false
    fun actionConfirmBody(key: String): Word? = actionConfirm(key)?.let { Word(it.body) }
    fun harmless(key: String): Boolean = data.any { key in it.harmless }

    /** True when the value of this Information row is an option name, shown in words. */
    fun informationInWords(key: String): Boolean = data.any { d -> key in d.informationWords || d.informationWordPrefixes.any { key.startsWith(it) } }

    /** The page this action opens instead of sending anything, if it does. */
    fun link(key: String): String? = first({ it.links }, key)

    /** How this row's text entry dialog differs from the plain one, if it does. */
    fun textDialog(key: String): TextDialog? = first({ it.textDialogs }, key)

    /** What the row does besides sending (`fit_tone`, `find_tone`), if anything. */
    fun behaviour(key: String): String? = first({ it.behaviours }, key)
}

/** The rows' words of every brand the app knows. */
object Rows {
    /** The brands' own data and formatters, then the vocabulary every brand shares (`data/shared/rows.json`: generic keys such as `anc` and `balance`). */
    val words: RowWords by lazy { RowWords(Brands.ALL.mapNotNull { it.rows } + SharedRows.data, Brands.ALL.mapNotNull { it.rowFormat }) }
}
