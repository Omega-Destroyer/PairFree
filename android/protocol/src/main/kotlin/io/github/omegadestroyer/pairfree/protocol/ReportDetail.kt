package io.github.omegadestroyer.pairfree.protocol

/**
 * How much of the connection log a device report carries. The earbuds' answers are always there (the brand's own
 * report, which keeps a whole message only when it answers something PairFree reads or writes). The log is what
 * PairFree and the link said around them. Whatever the level, no message's contents are in it: [ConnectionLog]
 * keeps a sent or received message as its direction and time only, since a log line cannot tell a private message,
 * a firmware message or an unasked reply that names other devices from an ordinary one (CLAUDE.md, Android notes).
 */
public enum class ReportDetail {
    /** What the brand's driver reports: the earbuds' answers, with no connection log. */
    CONCISE,

    /** The driver's report and the connection steps (link, channel, retries), without the messages' times. */
    MEDIUM,

    /** The connection steps and, between them, when each message went out or came in (never what it said). */
    FULL;

    /** True when a log line of this [kind] belongs in a report of this detail. */
    public fun keeps(kind: ConnectionLog.Kind): Boolean = when (this) {
        CONCISE -> false
        MEDIUM -> kind == ConnectionLog.Kind.STEP
        FULL -> true
    }
}
