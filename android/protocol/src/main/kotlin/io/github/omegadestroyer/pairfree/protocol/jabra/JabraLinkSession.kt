package io.github.omegadestroyer.pairfree.protocol.jabra

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * Jabra's Link 390 USB dongle (docs/jabra/PROTOCOL.md, "The Link 390 USB dongle"). It speaks GNP in HID reports and hands packets for the headset on, so the headset
 * behind it gets the [JabraSession] it has over Bluetooth. This talk finds out which headset that is, by its product id, and notices when it goes or another one comes.
 */
public class JabraLinkSession : SessionTalk<JabraPacket>() {
    /** The headset behind the dongle; null while none answers or its product id is not in the tables. */
    public var headset: JabraSession? = null
        private set

    /** The product id the headset last gave, also of one PairFree does not know. */
    public var headsetPid: Int? = null
        private set

    /** The dongle's own firmware. */
    public var firmware: String? = null
        private set

    override val pacing: Pacing = Pacing(replyMs = REPLY_MS, gapMs = GAP_MS)

    private var sequence = FIRST_SEQUENCE
    private var outbox = emptyList<JabraPacket>()

    /** What was sent and not yet answered, by sequence number. Every program sees all answers of the dongle, and those to others' requests must not count as PairFree's. */
    private val waiting = HashMap<Int, JabraPacket>()

    /** A product id read is on its way. */
    private var looking = false
    private var missed = 0

    override val state: EarbudState
        get() {
            val held = headset?.state ?: EarbudState()
            return held.copy(values = held.values - Command.FIRMWARE_VERSION + listOfNotNull(firmware?.let { Command.FIRMWARE_VERSION to Value.Text(it) }))
        }

    override val eq: Any? get() = headset?.eq

    override val groups: List<SettingGroup>
        get() {
            val name = headset?.model?.name ?: if (headsetPid != null) "unknown" else "none"
            val rows = listOfNotNull(Setting.Information(KEY_HEADSET, name), headset?.firmware?.let { Setting.Information(KEY_HEADSET_FIRMWARE, it) })
            return listOf(SettingGroup(GROUP, SettingTab.HOME, rows)) + headset?.groups.orEmpty()
        }

    /** The talk's own reads use the sequence numbers [JabraSession] never does, so the two cannot be mixed up. */
    private fun read(address: Int, command: JabraCommand): JabraPacket {
        sequence = if (sequence == 0xFF) FIRST_SEQUENCE else sequence + 1
        return JabraPacket.of(address, sequence, JabraPacket.READ, command.main, command.sub)
    }

    private fun look(): List<JabraPacket> {
        if (looking) return emptyList()
        looking = true
        return listOf(read(JabraWire.DESTINATION, JabraCommands.PID))
    }

    override fun start(): List<JabraPacket> = listOf(read(JabraLinkWire.DONGLE, JabraCommands.VERSION)) + look()

    override fun poll(): List<JabraPacket> = look() + headset?.poll().orEmpty()

    private fun own(message: JabraPacket): Boolean = message.sequence >= FIRST_SEQUENCE

    override fun allowed(message: JabraPacket): Boolean = if (own(message)) message.isRead else headset?.allowed(message) == true

    /** One packet in one report, from the computer's address: the dongle refuses the phone's. */
    override fun bytes(message: JabraPacket): ByteArray {
        waiting[message.sequence] = message
        val packet = (if (own(message)) null else headset?.bytes(message)) ?: message.bytes()
        packet[1] = JabraLinkWire.COMPUTER.toByte()
        return byteArrayOf(JabraLinkWire.REPORT_ID.toByte()) + packet
    }

    override fun describe(message: JabraPacket): String = message.toString()

    override fun answers(sent: JabraPacket, got: Any): Boolean = if (own(sent)) got == "link:${sent.sequence}" else headset?.answers(sent, got) == true

    override fun unanswered(sent: JabraPacket): Boolean {
        waiting.remove(sent.sequence)
        if (!own(sent)) return headset?.unanswered(sent) == true
        if (sent.destination != JabraWire.DESTINATION) return false
        looking = false
        if (headset == null) return show(null)
        // One lost answer is not a headset switched off.
        if (++missed < MISSES) {
            outbox = outbox + look()
            return false
        }
        return show(null)
    }

    /** The headset with product id [pid] is there, or none. True when that is new. */
    private fun show(pid: Int?): Boolean {
        missed = 0
        if (pid == headsetPid) return false
        headsetPid = pid
        headset = JabraModels.ALL.firstOrNull { m -> m.variants.any { it.pid == pid && it.protocol == "gnp" } }?.let { JabraSession(it) }
        headset?.let { it.log = log; outbox = outbox + it.start() }
        return true
    }

    override fun feed(bytes: ByteArray): Fed {
        if (bytes.size <= JabraPacket.HEADER || bytes[0].toInt() != JabraLinkWire.REPORT_ID) return Fed(false)
        val raw = bytes.copyOfRange(1, bytes.size)
        val length = raw[3].toInt() and 0x3F
        if (length !in JabraPacket.HEADER..raw.size) return Fed(false)
        val frame = raw.copyOf(length)
        val packet = JabraParser().feed(frame).singleOrNull() ?: return Fed(false)
        if (packet.isEvent) {
            // The dongle's own events, and a headset's that is not known yet, may mean that a headset came or went.
            val known = headset
            if (packet.source == JabraWire.DESTINATION && known != null) return known.feed(frame)
            outbox = outbox + look()
            return Fed(false)
        }
        val sent = waiting[packet.sequence] ?: return Fed(false)
        val refused = packet.main == REFUSED
        if (!packet.isReply || packet.source != sent.destination || !refused && packet.key != sent.key) return Fed(false)
        waiting.remove(packet.sequence)
        if (!own(sent)) return headset?.feed(frame) ?: Fed(false)
        val changed = if (sent.destination == JabraWire.DESTINATION) {
            looking = false
            val body = packet.body
            show(if (refused || body.size < 2) null else (body[0].toInt() and 0xFF) or ((body[1].toInt() and 0xFF) shl 8))
        } else {
            if (!refused) firmware = JabraSession.text(packet.body)
            true
        }
        return Fed(changed, listOf("link:${sent.sequence}"))
    }

    override fun takeOutbox(): List<JabraPacket> = (outbox + headset?.takeOutbox().orEmpty()).also { outbox = emptyList() }

    override fun takeReadBacks(): List<JabraPacket> = headset?.takeReadBacks().orEmpty()

    override fun set(command: Command, value: Int): List<JabraPacket>? = headset?.set(command, value)

    override fun change(change: SettingChange): List<JabraPacket>? = headset?.change(change)

    public companion object {
        /** The screens' model of the dongle and the headset behind it. */
        public val MODEL: Model = Model(JabraLinkWire.PRODUCT, listOf(JabraLinkWire.PRODUCT), "Jabra", form = Form.HEADPHONES)

        public const val GROUP: String = "jabra_link"
        public const val KEY_HEADSET: String = "jabra_link_headset"
        public const val KEY_HEADSET_FIRMWARE: String = "jabra_link_headset_firmware"

        /** [JabraSession] counts from 1 to 250. */
        private const val FIRST_SEQUENCE = 251
        private const val REFUSED = 0xFE
        private const val MISSES = 2
        private const val REPLY_MS = 1_000L
        private const val GAP_MS = 20L
    }
}
