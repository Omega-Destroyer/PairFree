package io.github.omegadestroyer.pairfree.protocol

/**
 * The last lines the links and conversations said while a connection was opening and running, kept so a device
 * report can show why a channel stayed silent (a release build has no logcat). It is an immutable value, replaced
 * whole by every [add], so the links' own threads can write to it through a `MutableStateFlow`.
 *
 * It goes into a public issue, so a line is cleaned before it is kept:
 *  - a message sent or received (`send ...`, `recv ...`, `read ...`, `reply ...`, a missing acknowledgement, a
 *    dropped frame) is kept as its direction only: its contents may be private, part of a firmware update, or
 *    other devices' names (issue #1), and a log line cannot tell;
 *  - any Bluetooth address has its last three bytes masked ([ReportPrivacy.addresses]);
 *  - a run of ten or more hex digits (five bytes, which no step needs) is withheld.
 */
public class ConnectionLog private constructor(private val entries: List<Entry>, private val next: Long) {
    public enum class Kind { STEP, MESSAGE }

    private class Entry(val seq: Long, val ms: Long, val kind: Kind, val text: String)

    public constructor() : this(emptyList(), 0)

    /** This log with [line], said [ms] milliseconds after the attempt began. */
    public fun add(ms: Long, line: String): ConnectionLog {
        val entry = clean(line).let { (kind, text) -> Entry(next, ms, kind, text) }
        // Steps and messages are bounded apart: a message every few seconds must not push the steps out.
        val same = entries.filter { it.kind == entry.kind }
        val kept = if (same.size >= limit(entry.kind)) entries - same.first() else entries
        return ConnectionLog(kept + entry, next + 1)
    }

    /** The lines for a report of [detail], oldest first, at most [max] of them: "+milliseconds text". */
    public fun lines(detail: ReportDetail, max: Int): List<String> =
        entries.filter { detail.keeps(it.kind) }.takeLast(max).map { "+${it.ms} ${it.text}" }

    public companion object {
        private const val MAX_STEPS = 200
        private const val MAX_MESSAGES = 100

        private fun limit(kind: Kind) = if (kind == Kind.STEP) MAX_STEPS else MAX_MESSAGES

        /** First words of the lines that carry a message (the links and talks write `send`, `recv`, `read` and `reply`). */
        private val MESSAGE = Regex("""^\s*(?:\+\d+\s+)?(send|recv|read|reply|write)\b""", RegexOption.IGNORE_CASE)
        private val MISSING = Regex("""^\s*(?:\+\d+\s+)?(no acknowledgement|dropped a frame)""", RegexOption.IGNORE_CASE)
        private val LONG_HEX = Regex("""\b[0-9A-Fa-f]{10,}\b""")

        /** The kind of [line] and the text a report may show of it. */
        internal fun clean(line: String): Pair<Kind, String> {
            MESSAGE.find(line)?.let { return Kind.MESSAGE to "${it.groupValues[1].lowercase()} (contents not recorded)" }
            if (MISSING.containsMatchIn(line)) return Kind.MESSAGE to "${MISSING.find(line)!!.groupValues[1].lowercase()} (contents not recorded)"
            val masked = LONG_HEX.replace(ReportPrivacy.addresses(line.trim()), "(hex withheld)")
            return Kind.STEP to masked
        }
    }
}
