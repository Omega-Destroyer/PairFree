package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia3Packet
import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia3Parser
import kotlin.random.Random

/**
 * The PerL and PerL Pro settings session: the same GAIA stream, first the unencrypted
 * handshake with the per-device key the owner recovered, then AES-GCM encrypted commands.
 * See docs/denon/PERL.md. Nothing leaves unless this session built it.
 */
public class DenonPerlSession(private val key: ByteArray, private val pro: Boolean) : SessionTalk<Gaia3Packet>() {
    private companion object {
        const val CMD_DEVICE_INFO = 0x0001
        const val CMD_CRYPTO_CHALLENGE = 0x0002
        const val CMD_CRYPTO_VALIDATE = 0x0003
        const val CMD_ENCRYPTED_COMMAND = 0x0006
        const val CMD_ENCRYPTED_RESPONSE = 0x000A
        const val CMD_GET_CURRENT_PROFILE = 0x0041
        const val CMD_GET_ANC_STATE = 0x0049
        const val CMD_GET_ANC_LEVEL = 0x004A
        const val CMD_GET_BATTERY = 0x007F
        val KYLING = "Kyle is awesome!".encodeToByteArray()
    }

    private val reader = Gaia3Parser(setOf(DenonWire.NURA), acceptV1 = true)
    private var current = EarbudState()
    private val outbox = linkedSetOf<Gaia3Packet>()
    private val readBacks = linkedSetOf<Gaia3Packet>()
    private var nonce = ByteArray(12)
    private var encCtr = 2L
    private var decCtr = 2L
    private var handshaken = false
    private var challenge: ByteArray? = null
    private var pending: Int? = null

    override val state: EarbudState get() = current
    override val groups: List<SettingGroup> get() = emptyList()
    override val pacing: Pacing = Pacing(replyMs = 10_000L)

    override fun start(): List<Gaia3Packet> = listOf(command(CMD_DEVICE_INFO))

    override fun takeOutbox(): List<Gaia3Packet> = outbox.toList().also { outbox.clear() }
    override fun takeReadBacks(): List<Gaia3Packet> = readBacks.toList().also { readBacks.clear() }

    override fun allowed(message: Gaia3Packet): Boolean =
        message.vendor == DenonWire.NURA && known(message.word and 0x7FFF)

    private fun known(word: Int): Boolean = word == CMD_DEVICE_INFO || word == CMD_CRYPTO_CHALLENGE || word == CMD_CRYPTO_VALIDATE ||
        (handshaken && word == CMD_ENCRYPTED_COMMAND) ||
        (handshaken && word in listOf(CMD_GET_CURRENT_PROFILE, CMD_GET_ANC_STATE, CMD_GET_ANC_LEVEL, CMD_GET_BATTERY))

    override fun bytes(message: Gaia3Packet): ByteArray {
        require(allowed(message))
        val payload = message.payload
        val extended = payload.size > 255
        val head = if (extended) byteArrayOf(DenonWire.SOF.toByte(), 1, 2, (payload.size shr 8).toByte(), payload.size.toByte()) else
            byteArrayOf(DenonWire.SOF.toByte(), 1, 0, payload.size.toByte())
        return head + byteArrayOf((DenonWire.NURA shr 8).toByte(), DenonWire.NURA.toByte(), (message.word shr 8).toByte(), message.word.toByte()) + payload
    }

    override fun describe(message: Gaia3Packet): String = "GAIA ${message.word.toString(16)} ${message.payload.size}b"

    override fun answers(sent: Gaia3Packet, got: Any): Boolean {
        val reply = got as? Gaia3Packet ?: return false
        if (reply.vendor != DenonWire.NURA) return false
        if (reply.word and 0x7FFF != sent.word) return false
        return reply.word and DenonWire.ACK != 0
    }

    override fun feed(bytes: ByteArray): Fed {
        val before = current
        val answers = mutableListOf<Gaia3Packet>()
        val now = mutableListOf<ByteArray>()
        for (packet in reader.feed(bytes)) {
            if (packet.vendor != DenonWire.NURA) continue
            val word = packet.word and 0x7FFF
            if (packet.word and DenonWire.ACK == 0) continue
            val payload = packet.payload
            when (word) {
                CMD_DEVICE_INFO -> if (payload.isNotEmpty() && payload[0].toInt() == 0) answers += packet
                CMD_CRYPTO_CHALLENGE -> {
                    if (payload.size < 17 || payload[0].toInt() != 0) continue
                    challenge = payload.copyOfRange(1, 17)
                    answers += packet
                    now += handshakeStep2()
                }
                CMD_CRYPTO_VALIDATE -> {
                    if (payload.size < 17 || payload[0].toInt() != 0) continue
                    answers += packet
                    val dev = payload.copyOfRange(1, 17)
                    val j0 = nonce + byteArrayOf(0x80.toByte(), 0, 0, 1)
                    if (DenonPerlGcm.open(key, j0, KYLING, ByteArray(0), dev) == null) continue
                    handshaken = true
                    encCtr = 2
                    decCtr = 2
                    startup()
                }
                CMD_ENCRYPTED_RESPONSE -> {
                    if (!handshaken || payload.isEmpty() || payload[0].toInt() != 0) continue
                    val body = payload.copyOfRange(1, payload.size)
                    val raw = decrypt(body) ?: continue
                    answers += packet
                    handleEncrypted(raw)
                }
            }
        }
        return Fed(before != current, answers, now)
    }

    private fun command(word: Int, payload: ByteArray = ByteArray(0)) = Gaia3Packet(DenonWire.NURA, word, payload)

    private fun handshakeStep2(): ByteArray {
        nonce = ByteArray(12) { Random.nextInt(256).toByte() }
        val challenge = challenge ?: return ByteArray(0)
        val j0 = nonce + byteArrayOf(0, 0, 0, 1)
        val (_, tag) = DenonPerlGcm.seal(key, j0, challenge, ByteArray(0))
        val validate = command(CMD_CRYPTO_VALIDATE, nonce + tag)
        return bytes(validate)
    }

    private fun j0(counter: Long, deviceToApp: Boolean): ByteArray {
        val c = (counter and 0x7FFFFFFF) or if (deviceToApp) 0x80000000L else 0L
        return nonce + byteArrayOf((c shr 24).toByte(), (c shr 16).toByte(), (c shr 8).toByte(), c.toByte())
    }

    private fun advance(counter: Long, plainLen: Int): Long = counter + 1 + plainLen / 16

    private fun seal(plain: ByteArray): ByteArray {
        val j = j0(encCtr, false)
        val (ct, tag) = DenonPerlGcm.seal(key, j, ByteArray(0), plain)
        encCtr = advance(encCtr, plain.size)
        return tag + ct
    }

    private fun decrypt(body: ByteArray): ByteArray? {
        if (body.size < 16) return null
        val tag = body.copyOfRange(0, 16)
        val ct = body.copyOfRange(16, body.size)
        val j = j0(decCtr, true)
        val pt = DenonPerlGcm.open(key, j, ByteArray(0), ct, tag) ?: return null
        decCtr = advance(decCtr, pt.size)
        return pt
    }

    private fun enc(opcode: Int, params: ByteArray = ByteArray(0)) {
        val plain = byteArrayOf((opcode shr 8).toByte(), opcode.toByte()) + params
        outbox += command(CMD_ENCRYPTED_COMMAND, seal(plain))
        pending = opcode
    }

    private fun handleEncrypted(raw: ByteArray) {
        val pt = if (raw.size > 1) raw.copyOfRange(1, raw.size) else ByteArray(0)
        val opcode = pending ?: return
        pending = null
        when (opcode) {
            CMD_GET_CURRENT_PROFILE -> Unit
            CMD_GET_ANC_STATE -> {
                if (pt.size < 2) return
                put(Command.ANC_MODE, when {
                    pt[0].toInt() != 0 -> 1
                    pt[1].toInt() != 0 -> 2
                    else -> 0
                })
            }
            CMD_GET_ANC_LEVEL -> if (pt.isNotEmpty()) put(Command.ANC_LEVEL, pt[0].toInt() and 0xFF)
            CMD_GET_BATTERY -> if (pt.size > 3) {
                val percent = pt[3].toInt() and 0xFF
                if (percent <= 100) put(Command.BATTERY_LEFT, percent)
            }
        }
    }

    private fun put(command: Command, value: Int) {
        current = current.copy(values = current.values + (command to Value.Number(value)))
    }

    private fun startup() {
        enc(CMD_GET_CURRENT_PROFILE)
        enc(CMD_GET_ANC_STATE, byteArrayOf(0))
        enc(CMD_GET_ANC_LEVEL)
        enc(CMD_GET_BATTERY)
    }

    override fun set(command: Command, value: Int): List<Gaia3Packet>? = null
    override fun change(change: SettingChange): List<Gaia3Packet>? = null
}
