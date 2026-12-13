package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup

/**
 * JBL headphones and earbuds: one command at a time, each waiting for anything from the earbuds or 1 s, as JBL's app
 * waits (HandleSend; docs/jbl/PROTOCOL.md section 2). The earbuds also send changes made with their buttons as they
 * happen. Over GATT each notification is one frame ([notifications]); [mtu] is what the LE link agreed on.
 */
public class JblTalk(model: JblModel, private val notifications: Boolean, mtu: Int? = null, clock: () -> JblWallClock? = { null }) : SessionTalk<JblFrame>() {
    public val session: JblSession = JblSession(model).also { s ->
        mtu?.let { s.mtu = it }
        s.clock = clock
    }
    private val parser = JblReader(race = model.family == JblModel.Family.AIROHA, p4 = model.family == JblModel.Family.P4)
    override val state: EarbudState get() = session.state
    override val groups: List<SettingGroup> get() = session.groups
    override val eq: Any? get() = session.eq
    // Protocol 4 security mode 2: the first start asks only PairingStatus; this second round, 3 s later, reads the
    // rest if the earbuds never reported it (JblSession.start).
    override val pacing: Pacing = Pacing(replyMs = 1_000, againMs = if (model.family == JblModel.Family.P4 && model.security == 2) 3_000 else 0)
    override fun start(): List<JblFrame> = split(session.start())
    override fun poll(): List<JblFrame> = split(session.batteryRequests())
    override fun allowed(message: JblFrame): Boolean = session.allowed(message)
    override fun bytes(message: JblFrame): ByteArray = message.bytes()
    override fun replyMs(message: JblFrame): Long = if (message is JblP4Part && !message.last) 0 else pacing.replyMs
    override fun describe(message: JblFrame): String = when (message) {
        is JblP4Packet -> when (message.command) {
            JblP4.GET -> "p4 get " + message.payload.toList().chunked(2).filter { it.size == 2 }
                .joinToString(" ") { (lo, hi) -> (((lo.toInt() and 0xFF) or ((hi.toInt() and 0xFF) shl 8)).toString(16).padStart(4, '0')) }
            JblP4.SET -> "p4 set ${message.payload.hex()}"
            else -> "p4 ${message.command.toString(16).padStart(4, '0')} ${message.payload.hex()}"
        }
        is JblPacket -> "aa ${message.command.toString(16).padStart(2, '0')} ${message.payload.hex()}"
        is JblP4Part -> "p4 part ${message.index + 1}/${message.count} ${message.command.toString(16).padStart(4, '0')}"
        is RacePacket -> message.toString()
        is JblRaw -> "raw ${message.data.hex()}"
        else -> message.toString()
    }
    override fun takeOutbox(): List<JblFrame> = split(session.takeOutbox())
    override fun takeReadBacks(): List<JblFrame> = split(session.takeReadBacks())
    override fun set(command: Command, value: Int): List<JblFrame>? = session.set(command, value)?.let { split(it) }
    override fun change(change: SettingChange): List<JblFrame>? = session.change(change)?.let { split(it) }

    /** Protocol 4 packets go out in as many parts as the link's MTU allows, as JBL's app splits them. */
    private fun split(frames: List<JblFrame>): List<JblFrame> =
        frames.flatMap { if (it is JblP4Packet) it.frames(session.mtu) else listOf(it) }

    override fun feed(bytes: ByteArray): Fed {
        var changed = false
        val frames = parser.feed(bytes, newMessage = notifications)
        if (frames.isEmpty()) log?.invoke("recv raw ${bytes.hex()}")
        for (frame in frames) guarded {
            log?.invoke("recv $frame")
            if (session.receive(frame)) changed = true
        }
        return Fed(changed, frames)
    }
}
