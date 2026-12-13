package io.github.omegadestroyer.pairfree.protocol

/**
 * How much of the connection log a device report carries. The earbuds' answers are always there; the
 * log is what PairFree and the link said around them, which is long and holds every frame.
 */
public enum class ReportDetail {
    /** What the brand's driver reports: the earbuds' answers, with no connection log. */
    CONCISE,

    /** The driver's report and the connection milestones, without the Bluetooth frames themselves. */
    MEDIUM,

    /** Everything: the driver's report and every line of the connection log. */
    FULL;

    /** True when a connection log line belongs in a report of this detail. */
    public fun keepsConnectionLine(line: String): Boolean = when (this) {
        CONCISE -> false
        MEDIUM -> !FRAME_LINE.containsMatchIn(line)
        FULL -> true
    }

    private companion object {
        /** A sent or received frame, with the "+123 " stamp the connection log puts before it. */
        val FRAME_LINE = Regex("""^\s*(?:\+\d+\s+)?(?:send|recv)\b""")
    }
}
