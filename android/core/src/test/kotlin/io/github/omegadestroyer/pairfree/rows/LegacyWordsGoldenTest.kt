package io.github.omegadestroyer.pairfree.rows

import io.github.omegadestroyer.pairfree.shell.DesktopStrings
import io.github.omegadestroyer.pairfree.shell.SettingWords
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The golden snapshot of the settings rows' words (docs/ROWS_CLEANUP.md, phase 0): for every candidate key and option of `rows/keys.txt` and `rows/options.txt`,
 * what the legacy lookup says (the Android app's tables, as the desktop's generated copy runs them), kept where it is not "no words known". The migration of
 * the tables into data/<brand>/rows.json must leave this file as it is. Write it with `-PgoldenWrite=1`.
 */
class LegacyWordsGoldenTest {
    private val dir = File(System.getProperty("golden.dir"))
    private val words = SettingWords(DesktopStrings())

    /** A lookup that throws for a candidate that is no real key (a prefix rule parsing a number, say) says nothing for it. */
    private fun <T> safe(default: T, call: () -> T): T = try { call() } catch (e: RuntimeException) { default }

    private fun lines(name: String) = File(dir, name).readLines().filter { it.isNotBlank() }

    private fun snapshot(): List<String> {
        val keys = lines("keys.txt")
        val options = lines("options.txt")
        val out = ArrayList<String>()
        val baseline = options.associateWith { template(it, safe(it) { words.optionLabel(NEUTRAL, it) }) }
        for (option in options) {
            val b = baseline.getValue(option)
            if (b != "{o}") out += "OB	$option	$b"
        }
        for (key in keys) {
            val title = safe(key) { words.settingTitle(key) }
            if (title != key) out += "T\t$key\t$title"
            safe<String?>(null) { words.settingNote(key) }?.let { out += "N\t$key\t$it" }
            val group = safe("setting_group_other") { words.groupTitle(key) }
            if (group != "setting_group_other") out += "G\t$key\t$group"
            safe<String?>(null) { words.groupNote(key) }?.let { out += "GN\t$key\t$it" }
            val start = safe("setting_action_start") { words.actionStartText(key) }
            if (start != "setting_action_start") out += "AS\t$key\t$start"
            val stop = safe("setting_action_stop") { words.actionStopText(key) }
            if (stop != "setting_action_stop") out += "AP\t$key\t$stop"
            for (max in LEVEL_MAXES) for (value in LEVEL_VALUES) {
                val level = safe(value.toString()) { words.levelName(key, value, max) }
                if (level != value.toString()) out += "L\t$key\t$value/$max\t$level"
            }
            // The Jabra words come from a generated table of their own (data/jabra/settings.json; tools/gen_jabra_strings.py --check guards it).
            if (!key.startsWith("jb_")) optionLines(key, options, baseline, out)
        }
        return out
    }

    /** The result with the option, where it is an argument of the string chosen, written as `{o}` (and a humanised option, "is_coupled" to "Is coupled", as `{H}`): "any option formatted" is one line, not a thousand. */
    private fun template(option: String, result: String): String {
        if (result != option && result == option.replace('_', ' ').replaceFirstChar { it.uppercase() }) return "{H}"
        val open = result.indexOf('(')
        if (open < 0 || !result.endsWith(")")) return if (result == option) "{o}" else result
        val args = result.substring(open + 1, result.length - 1).split(",").joinToString(",") { if (it == option) "{o}" else it }
        return result.substring(0, open + 1) + args + ")"
    }

    /**
     * The option labels of one key as lines: what differs from the key-less baseline (`OB` lines), as `O key option result`, or, when one template covers
     * most of the differing options, as one `OD key template` line and the exceptions.
     */
    private fun optionLines(key: String, options: List<String>, baseline: Map<String, String>, out: MutableList<String>) {
        val own = HashMap<String, String>()
        val raw = HashMap<String, String>()
        for (option in options) {
            val label = safe(option) { words.optionLabel(key, option) }
            val t = template(option, label)
            if (t != baseline.getValue(option)) { own[option] = t; raw[option] = label }
        }
        if (own.isEmpty()) return
        val top = own.values.groupingBy { it }.eachCount().maxByOrNull { it.value }!!
        if (top.value >= 20) {
            out += "OD	$key	${top.key}"
            for (option in options) if (own[option] != null && own[option] != top.key) out += "O	$key	$option	${raw.getValue(option)}"
        } else {
            for (option in options) if (own[option] != null) out += "O	$key	$option	${raw.getValue(option)}"
        }
    }

    @Test
    fun theLegacyLookupsSayWhatTheGoldenFileSays() {
        val now = snapshot()
        val file = File(dir, "rows_golden.tsv")
        if (System.getProperty("golden.write").isNullOrBlank().not()) {
            file.writeText(now.joinToString("\n", postfix = "\n"))
            println("golden snapshot written: ${now.size} lines")
            return
        }
        val golden = file.readLines().filter { it.isNotEmpty() }
        val missing = golden.toSet() - now.toSet()
        val extra = now.toSet() - golden.toSet()
        assertEquals(emptyList<String>(), missing.take(20), "lines of the golden file the lookups no longer say (${missing.size})")
        assertEquals(emptyList<String>(), extra.take(20), "lines the lookups say that the golden file lacks (${extra.size})")
    }

    private companion object {
        const val NEUTRAL = "~"
        val LEVEL_VALUES = listOf(-12, -6, -1, 0, 1, 2, 3, 5, 8, 10, 15, 20, 30, 45, 60, 90, 100)
        val LEVEL_MAXES = listOf(1, 2, 4, 5, 10, 12, 24, 100)
    }
}
