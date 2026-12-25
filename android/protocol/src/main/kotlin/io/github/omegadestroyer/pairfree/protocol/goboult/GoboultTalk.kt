package io.github.omegadestroyer.pairfree.protocol.goboult

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup

/**
 * A GOBOULT earbud on whichever of the app's two chip families it speaks. PairFree has no list of which product uses which (the app asks its maker's server), so it opens with one
 * read-only probe of each, both of which the other family ignores, and takes the family that answers: Bluetrum's information request and JieLi's target information. Everything after
 * that is the family's own [GoboultStack]. Nothing has been tried on a device.
 */
public class GoboultTalk : SessionTalk<ByteArray>(), BandEq {
    private val bluetrum = GoboultBluetrum()
    private val jieli = GoboultJieli()

    /** The family that answered, or null until one has. */
    public var stack: GoboultStack? = null
        private set

    /** Bytes received, for the device report. */
    public var received: Int = 0
        private set

    private var pending = ByteArray(0)

    override val state: EarbudState get() = stack?.state ?: EarbudState()
    override val groups: List<SettingGroup> get() = stack?.groups.orEmpty()

    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 60L, pollMs = 60_000L)

    override fun start(): List<ByteArray> = listOf(bluetrum.probe(), jieli.probe())

    /** The family's battery reads, or the two probes again while neither has been answered. */
    override fun poll(): List<ByteArray> = stack?.poll() ?: start()

    private fun isJieli(message: ByteArray): Boolean =
        message.size > 4 && message[0] == 0xFE.toByte() && message[1] == 0xDC.toByte() && message[2] == 0xBA.toByte()

    private fun isProbe(message: ByteArray): Boolean = if (isJieli(message)) {
        message.size > 4 && message[4].toInt() == 3 && jieli.allowed(message)
    } else {
        message.size == 7 && message[1].toInt() == 0x27 && message[5] == 0xFF.toByte() && message[6].toInt() == 0
    }

    override fun allowed(message: ByteArray): Boolean {
        val chosen = stack ?: return isProbe(message)
        return isProbe(message) || chosen.allowed(message)
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun describe(message: ByteArray): String = message.hexLine()

    /** A fragment that is not the last of its request has no answer of its own. */
    override fun replyMs(message: ByteArray): Long {
        if (isJieli(message)) return pacing.replyMs
        if (message.size < GoboultBluetrumFrame.HEADER) return 0
        val total = (message[3].toInt() and 0xF0) shr 4
        val index = message[3].toInt() and 0x0F
        return if (index < total) 0 else pacing.replyMs
    }

    override fun answers(sent: ByteArray, got: Any): Boolean {
        if (isJieli(sent)) return got == GoboultJieli.JIELI_TOKEN + (sent[4].toInt() and 0xFF)
        return got == (sent[1].toInt() and 0xFF)
    }

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        stack?.let { return after(it, it.feed(bytes)) }
        pending = (pending + bytes).let { if (it.size > LIMIT) it.copyOfRange(it.size - LIMIT, it.size) else it }
        val chosen = detect(pending) ?: return Fed(false)
        chosen.log = log
        stack = chosen
        val all = pending
        pending = ByteArray(0)
        val result = chosen.feed(all)
        chosen.outbox.addAll(chosen.initial())
        if (chosen is GoboultBluetrum) chosen.offerFind()
        return after(chosen, Fed(true, result.answers))
    }

    private fun after(chosen: GoboultStack, result: Fed): Fed {
        eqKnown = chosen.eqKnown
        return result
    }

    /** JieLi's frames start with their own marker; Bluetrum's are the answer to the information request (command 27), or a change the earbuds report before it (28). */
    private fun detect(data: ByteArray): GoboultStack? {
        for (i in 0..data.size - 3) if (data[i] == 0xFE.toByte() && data[i + 1] == 0xDC.toByte() && data[i + 2] == 0xBA.toByte()) return jieli
        val spoke = GoboultBluetrumFrame.Reader().push(data).any {
            it.command == 0x27 && it.type == GoboultBluetrumFrame.RESPONSE || it.command == 0x28 && it.type == GoboultBluetrumFrame.NOTIFY
        }
        return if (spoke) bluetrum else null
    }

    override fun takeOutbox(): List<ByteArray> = stack?.outbox?.let { box -> box.toList().also { box.clear() } }.orEmpty()

    override fun takeReadBacks(): List<ByteArray> = stack?.reads?.let { box -> box.toList().also { box.clear() } }.orEmpty()

    override fun set(command: Command, value: Int): List<ByteArray>? = stack?.set(command, value)

    override fun change(change: SettingChange): List<ByteArray>? = stack?.change(change)

    /** True once the earbuds have answered for their equalizer. */
    public var eqKnown: Boolean = false
        private set

    override val eq: Any? get() = eqReport

    /** Nothing has confirmed these writes on a device, and the app reads the equalizer rather than putting it back on connecting. */
    override val eqConfirmed: Boolean get() = false
    override val eqRestoresOnConnect: Boolean get() = false

    override val eqReport: BandEqReport? get() = stack?.eqReport

    override val eqRangeDb: Int get() = stack?.eqRangeDb ?: GoboultBluetrumEq.RANGE

    override val eqBandsHz: List<Int> get() = stack?.eqBandsHz.orEmpty()

    override val eqPresetNames: List<String> get() = stack?.eqPresetNames.orEmpty()

    override val eqPresetGains: Map<String, List<Double>> get() = stack?.eqPresetGains.orEmpty()

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val s = stack?.takeIf { it.eqKnown } ?: return null
        if (name !in s.eqPresetNames) return null
        return s.presetFrames(name)
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        val s = stack?.takeIf { it.eqKnown } ?: return null
        if (gains.size != s.eqBandsHz.size || gains.any { it < -s.eqRangeDb || it > s.eqRangeDb }) return null
        return s.customFrames(gains)
    }

    private companion object {
        const val LIMIT = 4096
    }
}
