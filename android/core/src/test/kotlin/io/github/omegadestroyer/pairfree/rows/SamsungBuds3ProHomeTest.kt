package io.github.omegadestroyer.pairfree.rows

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.samsung.SamsungMessage
import io.github.omegadestroyer.pairfree.protocol.samsung.SamsungModels
import io.github.omegadestroyer.pairfree.protocol.samsung.SamsungPacket
import io.github.omegadestroyer.pairfree.protocol.samsung.SamsungSession
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Issue #251: a Galaxy Buds3 Pro (SM-R630) crashed PairFree 0.24.0 as the Home tab drew. The state in its device report
 * (data/samsung/reports/SM-R630_R630XXU0AXJ1.txt) gives the Home tab the wait of voice detect, a choice of "5", "10" and "15" seconds whose
 * string is `%1$d s`; 0.24.0 handed it the option as text, the same fault as issues #237 and #106, fixed in 0.24.1 (RowWords' `{o}`).
 * This feeds the report's state to the session and checks every row it gives, on every tab, as the screens draw them: a choice's value
 * among its options, a level inside its range, and every `%d` of every word given a number.
 */
class SamsungBuds3ProHomeTest {
    private val strings: Map<String, String> = run {
        val file = File(System.getProperty("golden.dir"), "../../../../../app/src/main/res/values/strings.xml").canonicalFile
        Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(file.readText()).associate { it.groupValues[1] to it.groupValues[2] }
    }

    private val report: ByteArray = run {
        val file = File(System.getProperty("golden.dir"), "../../../../../../data/samsung/reports/SM-R630_R630XXU0AXJ1.txt").canonicalFile
        val lines = file.readLines()
        val hex = lines[lines.indexOfFirst { it.startsWith("The earbuds' full state") } + 1]
        hex.trim().split(' ').map { it.toInt(16).toByte() }.toByteArray()
    }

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

    private fun check(word: Word?, where: String, failures: MutableList<String>) {
        if (word == null) return
        strings[word.name]?.let { format ->
            for (i in numeric(format)) {
                val arg = word.args.getOrNull(i - 1)
                if (arg != null && arg !is Number && arg !is Word) failures += "${word.name} %$i\$d given \"$arg\" for $where"
            }
        }
        for (arg in word.args) if (arg is Word) check(arg, where, failures)
    }

    @Test
    fun theReportedStateDrawsEveryRow() {
        assertEquals(58, report.size)
        val session = SamsungSession(SamsungModels.of("SM-R630")!!)
        session.receive(SamsungPacket(SamsungMessage.EXTENDED_STATUS_UPDATED, report))
        val groups = session.groups
        assertTrue(groups.any { it.tab == SettingTab.HOME }, "no Home rows: $groups")
        val words = Rows.words
        val failures = mutableListOf<String>()
        for (group in groups) {
            check(words.group(group.key), "group ${group.key}", failures)
            for (s in group.settings) {
                check(words.title(s.key), "title ${s.key}", failures)
                check(words.note(s.key), "note ${s.key}", failures)
                when (s) {
                    is Setting.Choice -> {
                        if (s.value != null && s.value !in s.options) failures += "${s.key}: value ${s.value} not in ${s.options}"
                        for (o in s.options) words.option(s.key, o)?.forEach { check(it, "option ${s.key}=$o", failures) }
                    }
                    is Setting.Level -> {
                        if (s.value !in s.min..s.max) failures += "${s.key}: ${s.value} outside ${s.min}..${s.max}"
                        for (v in s.min..s.max) check(words.level(s.key, v, s.max), "level ${s.key} $v", failures)
                    }
                    else -> {}
                }
            }
        }
        assertEquals(emptyList<String>(), failures)
        // The Home row of the crash: voice detect's wait, 10 s in this state, reaches `%1$d` as a number.
        val wait = groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>().single { it.key == "voice_detect_wait" }
        assertEquals("10", wait.value)
        assertTrue(words.option(wait.key, "10")!!.any { w -> w.args.any { it is Int } })
    }
}
