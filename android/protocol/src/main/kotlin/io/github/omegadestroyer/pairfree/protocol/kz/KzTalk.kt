package io.github.omegadestroyer.pairfree.protocol.kz

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.SessionTalk

/** The equalizer KZ's earbuds report, with whether they have said enough for the Sound tab to open it. */
public interface KzEq : BandEq {
    public val available: Boolean
}

/**
 * What the two KZ protocol families share in running a conversation: the counts and first bytes the device report shows, the last frames sent, and the
 * equalizer opening the Sound tab when the earbuds have reported one. A session that gives up on a silent channel sets [silent] so the conversation closes
 * it and the connection tries the next route.
 */
public abstract class KzTalk(public val model: KzModel?) : SessionTalk<ByteArray>() {
    /** Every byte that arrived on the channel, for the device report. */
    public var received: Long = 0L
        private set

    /** The first bytes that arrived (at most four, the reports' rule for a message PairFree does not know). */
    public var firstBytes: ByteArray = ByteArray(0)
        private set

    /** The messages read from what arrived. */
    public var framesRead: Int = 0
        protected set

    /** The last messages PairFree sent, as hex, oldest first. */
    public var sentFrames: List<String> = emptyList()
        private set

    /** The family and its negotiated details, for the device report. */
    public abstract val protocolName: String

    /** The last answer to each read, for the device report. */
    public abstract val answered: Map<String, ByteArray>

    public abstract val bandEq: KzEq

    protected var silent: Boolean = false

    override val eq: Any? get() = if (bandEq.available) bandEq.eqBandsHz to bandEq.eqPresetNames else null

    override fun closeRequested(): Boolean = silent

    protected fun noteReceived(bytes: ByteArray) {
        received += bytes.size
        if (firstBytes.size < 4) firstBytes += bytes.copyOfRange(0, minOf(bytes.size, 4 - firstBytes.size))
    }

    protected fun noteSent(out: ByteArray) {
        sentFrames = (sentFrames + out.hexLine()).takeLast(SENT_KEPT)
    }

    public companion object {
        public const val SENT_KEPT: Int = 40
    }
}
