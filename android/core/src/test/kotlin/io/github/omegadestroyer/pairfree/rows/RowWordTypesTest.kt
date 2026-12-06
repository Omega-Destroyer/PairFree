package io.github.omegadestroyer.pairfree.rows

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Every [Word] the lookups choose, formatted the way Android formats it (`getString(id, args)`): a `%d` in the string needs a number for its argument, and 0.24.0 gave it
 * the option as text (Soundcore's auto power off, Bose, Baseus and others crashed the Device tab, issues #237 and #106). The golden snapshot compares text through its
 * own formatter and cannot see that, so this test checks the types against `values/strings.xml`.
 */
class RowWordTypesTest {
    private val dir = File(System.getProperty("golden.dir"))
    private val strings: Map<String, String> = run {
        val file = File(dir, "../../../../../app/src/main/res/values/strings.xml").canonicalFile
        assertTrue(file.exists(), "strings.xml not found at $file")
        Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(file.readText()).associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun lines(name: String) = File(dir, name).readLines().filter { it.isNotBlank() }

    private fun <T> safe(call: () -> T): T? = try { call() } catch (e: RuntimeException) { null }

    /** The numeric conversions of a format string by argument position (1-based): positional `%2$d`, or the running index for `%d`. */
    private fun numeric(format: String): Set<Int> {
        val out = HashSet<Int>()
        var next = 1
        for (m in Regex("""%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([a-zA-Z%])""").findAll(format)) {
            val conversion = m.groupValues[2]
            if (conversion == "%" || conversion == "n") continue
            val index = m.groupValues[1].takeIf { it.isNotEmpty() }?.toInt() ?: next++
            if (conversion == "d") out += index
        }
        return out
    }

    private fun check(word: Word, where: String, failures: MutableSet<String>) {
        if (word.name.isNotEmpty()) {
            val format = strings[word.name]
            if (format != null) {
                for (i in numeric(format)) {
                    val arg = word.args.getOrNull(i - 1)
                    if (arg != null && arg !is Number && arg !is Word) failures += "${word.name} (%$i\$d) given ${arg::class.simpleName} \"$arg\" for $where"
                }
            }
        }
        for (arg in word.args) if (arg is Word) check(arg, where, failures)
    }

    @Test
    fun everyNumberFormatGetsANumber() {
        val keys = lines("keys.txt")
        val options = lines("options.txt")
        val failures = sortedSetOf<String>()
        val lookups = Rows.words
        for (key in keys) {
            safe { lookups.title(key) }?.let { check(it, "title $key", failures) }
            safe { lookups.note(key) }?.let { check(it, "note $key", failures) }
            for (option in options) safe { lookups.option(key, option) }?.forEach { check(it, "option $key=$option", failures) }
            for (max in listOf(1, 3, 10, 100)) for (value in listOf(0, 1, 5, -3, 10)) safe { lookups.level(key, value, max) }?.let { check(it, "level $key $value/$max", failures) }
        }
        for (option in options) safe { lookups.option("", option) }?.forEach { check(it, "option $option", failures) }
        assertEquals(emptyList<String>(), failures.toList().take(40), "a %d format was given text: ${failures.size} cases")
    }

    @Test
    fun theNumericOptionsOfTheCrashReportsAreNumbers() {
        // Issue #237: Soundcore's auto power off minutes; the option text "30" must reach %d as a number.
        val words = Rows.words.option("auto_off", "30")
        assertTrue(words != null && words.any { w -> w.args.any { it is Int } }, "auto_off 30: $words")
    }
}
