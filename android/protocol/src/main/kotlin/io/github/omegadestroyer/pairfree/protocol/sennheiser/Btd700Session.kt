package io.github.omegadestroyer.pairfree.protocol.sennheiser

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
 * Sennheiser's BTD 700 USB dongle (docs/sennheiser/PROTOCOL.md section 8): its mode, the codec to the headphones and what it broadcasts. It reports neither a bitrate nor the
 * headphones' battery. A message is one report without its padding: the report id, `FE`, the command, the payload's length and the payload. The dongle answers each with `FF`, and
 * sends `FC` when something changed on its own; everything is then read again.
 */
public class Btd700Session : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = REPLY_MS)

    private val answered = mutableMapOf<Int, ByteArray>()
    private var outbox = emptyList<ByteArray>()
    private var readBacks = emptyList<ByteArray>()

    /** A change is being read: the dongle reports several in a row, and one round of reads covers them. */
    private var reading = false

    /** The transports last used outside broadcast, which always runs over LE Audio and must not replace them. */
    private var linkTransport = TRANSPORT_BOTH

    /** What the dongle last answered, by command, for the device report. The broadcast's name is the user's own and stays out. */
    public val replies: Map<String, ByteArray>
        get() = answered.filterKeys { it != Btd700Wire.GET_BROADCAST_NAME }.entries.associate { (command, data) -> command.toString(16).padStart(2, '0') to data }

    public val firmware: String? get() = current.firmware?.version

    private fun message(command: Int, vararg payload: Int): ByteArray = message(command, ByteArray(payload.size) { payload[it].toByte() })

    private fun message(command: Int, payload: ByteArray): ByteArray =
        byteArrayOf(Btd700Wire.REPORT_ID.toByte(), Btd700Wire.COMMAND_MARKER.toByte(), command.toByte(), payload.size.toByte()) + payload

    private fun readAll(): List<ByteArray> = READS.map { message(it) }

    override fun start(): List<ByteArray> = readAll() + message(Btd700Wire.GET_FIRMWARE)

    override fun poll(): List<ByteArray> {
        reading = false
        return readAll()
    }

    /** A closed list: the factory reset and the firmware update are not in it. */
    override fun allowed(message: ByteArray): Boolean =
        message.size >= HEADER && message.u8(0) == Btd700Wire.REPORT_ID && message.u8(1) == Btd700Wire.COMMAND_MARKER && message.u8(2) in ALLOWED

    override fun bytes(message: ByteArray): ByteArray = message

    override fun answers(sent: ByteArray, got: Any): Boolean = got == sent.u8(2)

    override fun feed(bytes: ByteArray): Fed {
        if (bytes.size < HEADER || bytes.u8(0) != Btd700Wire.REPORT_ID || bytes.size < HEADER + bytes.u8(3)) return Fed(false)
        when (bytes.u8(1)) {
            Btd700Wire.EVENT_MARKER -> if (!reading) {
                reading = true
                outbox = readAll()
            }
            Btd700Wire.RESPONSE_MARKER -> {
                val command = bytes.u8(2)
                val data = bytes.copyOfRange(HEADER, HEADER + bytes.u8(3))
                val changed = command in KNOWN && data.isNotEmpty() && !data.contentEquals(answered[command])
                if (changed) {
                    answered[command] = data
                    read(command, data)
                }
                if (command == READS.last()) reading = false
                return Fed(changed, listOf(command))
            }
        }
        return Fed(false)
    }

    private fun read(command: Int, data: ByteArray) {
        if (command == Btd700Wire.GET_MODE && data.size >= 2 && data.u8(0) != MODE_BROADCAST && data.u8(1) != 0) linkTransport = data.u8(1)
        if (command == Btd700Wire.GET_FIRMWARE && data.size >= 3) {
            val version = "${data.u8(0)}.${data.u8(1)}.${data.u8(2) or (at(data, 3) shl 8)}"
            current = current.copy(values = current.values + (Command.FIRMWARE_VERSION to Value.Text(version)))
        }
    }

    override fun takeOutbox(): List<ByteArray> = outbox.also { outbox = emptyList() }

    override fun takeReadBacks(): List<ByteArray> = readBacks.also { readBacks = emptyList() }

    private fun at(data: ByteArray?, index: Int): Int = if (data != null && index < data.size) data.u8(index) else 0

    private val mode: Int? get() = answered[Btd700Wire.GET_MODE]?.let { at(it, 0) }
    private val linkState: Int? get() = answered[Btd700Wire.GET_LINK]?.let { at(it, 0) }
    private val headphones: Boolean get() = (linkState ?: 0) >= LINK_CONNECTED

    private fun codecs(command: Int): List<String> {
        val mask = at(answered[command], 0) or (at(answered[command], 1) shl 8)
        return Btd700Wire.CODECS.filterIndexed { bit, _ -> mask and (1 shl bit) != 0 }
    }

    /** With several bits set the best codec counts, as they are in that order. */
    private val codec: String? get() = codecs(Btd700Wire.GET_CODEC).lastOrNull()

    private val canUseGaming: Boolean
        get() = mode != MODE_BROADCAST && headphones && codecs(Btd700Wire.GET_SUPPORTED_CODECS).any { it == "aptX Adaptive" || it == "LC3" }

    private val canChooseCodec: Boolean get() = mode == MODE_STANDARD && headphones

    override val groups: List<SettingGroup>
        get() = buildList {
            val dongle = buildList {
                linkState?.let { link ->
                    val broadcasting = at(answered[Btd700Wire.GET_LE_AUDIO], 0) == LE_AUDIO_BROADCASTING
                    (if (broadcasting) "broadcasting" else LINKS.getOrNull(link))?.let { add(Setting.Information(KEY_LINK, it)) }
                }
                mode?.let { now ->
                    add(Setting.Choice(KEY_MODE, MODES.getOrNull(now), MODES.filterIndexed { i, _ -> i != MODE_GAMING || canUseGaming || now == MODE_GAMING }))
                }
                codec?.takeIf { headphones }?.let { now ->
                    add(if (canChooseCodec) Setting.Choice(KEY_CODEC, now, codecs(Btd700Wire.GET_SUPPORTED_CODECS)) else Setting.Information(KEY_CODEC, now))
                }
                val quality = answered[Btd700Wire.GET_QUALITY]
                val parts = listOfNotNull(BITS[at(quality, 0)], RATES[at(quality, 1)])
                if (headphones && parts.isNotEmpty()) add(Setting.Information(KEY_QUALITY, parts.joinToString(", ")))
            }
            if (dongle.isNotEmpty()) add(SettingGroup(GROUP, SettingTab.HOME, dongle))
            answered[Btd700Wire.GET_BROADCAST_INFO]?.takeIf { it.size >= INFO_SIZE }?.let { info ->
                add(SettingGroup(GROUP_BROADCAST, SettingTab.DEVICE, buildList {
                    answered[Btd700Wire.GET_BROADCAST_NAME]?.let { add(Setting.Text(KEY_NAME, text(it), NAME_BYTES.last)) }
                    add(Setting.Choice(KEY_BROADCAST_QUALITY, QUALITIES.getOrNull(info.u8(1)), QUALITIES))
                    add(Setting.Toggle(KEY_ENCRYPTED, info.u8(2) == 1))
                    add(Setting.Text(KEY_CODE, "", CODE_BYTES.last, secret = true))
                }))
            }
        }

    /** Text up to its closing zero byte. */
    private fun text(data: ByteArray): String = data.copyOf(data.indexOf(0.toByte()).takeIf { it >= 0 } ?: data.size).decodeToString()

    override fun change(change: SettingChange): List<ByteArray>? {
        val sent = when (change) {
            is SettingChange.Choice -> choice(change.key, change.option)
            is SettingChange.Toggle -> if (change.key == KEY_ENCRYPTED) info(2, if (change.on) 1 else 0) else null
            else -> null
        } ?: return null
        readBacks = readAll()
        return sent
    }

    private fun choice(key: String, option: String): List<ByteArray>? = when (key) {
        KEY_MODE -> MODES.indexOf(option).takeIf { it >= 0 && (it != MODE_GAMING || canUseGaming) }?.let { mode ->
            listOf(message(Btd700Wire.SET_MODE, mode, if (mode == MODE_BROADCAST) TRANSPORT_LE_AUDIO else linkTransport))
        }
        KEY_CODEC -> option.takeIf { canChooseCodec && it in codecs(Btd700Wire.GET_SUPPORTED_CODECS) }?.let {
            listOf(message(Btd700Wire.SET_CODEC, 1 shl Btd700Wire.CODECS.indexOf(it), 0))
        }
        KEY_BROADCAST_QUALITY -> QUALITIES.indexOf(option).takeIf { it >= 0 }?.let { info(1, it) }
        KEY_NAME -> option.trim().encodeToByteArray().takeIf { it.size in NAME_BYTES }?.let { listOf(message(Btd700Wire.SET_BROADCAST_NAME, it + 0)) }
        KEY_CODE -> option.takeIf { code -> code.none { it.isISOControl() } }?.encodeToByteArray()?.takeIf { it.size in CODE_BYTES }
            ?.let { listOf(message(Btd700Wire.SET_BROADCAST_KEY, it)) }
        else -> null
    }

    /** The broadcast's three bytes (public or private, quality, encrypted) as the dongle holds them, with one changed. */
    private fun info(index: Int, value: Int): List<ByteArray>? {
        val info = answered[Btd700Wire.GET_BROADCAST_INFO]?.takeIf { it.size >= INFO_SIZE }?.copyOf(INFO_SIZE) ?: return null
        info[index] = value.toByte()
        return listOf(message(Btd700Wire.SET_BROADCAST_INFO, info))
    }

    private fun ByteArray.u8(index: Int): Int = this[index].toInt() and 0xFF

    public companion object {
        public const val NAME: String = "BTD 700"

        /** The screens' model of the dongle. */
        public val MODEL: Model = Model(NAME, listOf(NAME), "Sennheiser", fitKeepsAnc = true, form = Form.HEADPHONES)

        public const val GROUP: String = "sh_btd"
        public const val GROUP_BROADCAST: String = "sh_btd_broadcast"
        public const val KEY_LINK: String = "sh_btd_link"
        public const val KEY_MODE: String = "sh_btd_mode"
        public const val KEY_CODEC: String = "sh_btd_codec"
        public const val KEY_QUALITY: String = "sh_btd_quality"
        public const val KEY_NAME: String = "sh_btd_broadcast_name"
        public const val KEY_CODE: String = "sh_btd_broadcast_code"
        public const val KEY_BROADCAST_QUALITY: String = "sh_btd_broadcast_quality"
        public const val KEY_ENCRYPTED: String = "sh_btd_broadcast_encrypted"

        private val MODES = listOf("standard", "gaming", "broadcast")
        private const val MODE_STANDARD = 0
        private const val MODE_GAMING = 1
        private const val MODE_BROADCAST = 2
        private const val TRANSPORT_LE_AUDIO = 2
        private const val TRANSPORT_BOTH = 3
        private val LINKS = listOf("changing", "disconnected", "connected", "audio", "call")
        private const val LINK_CONNECTED = 2
        private const val LE_AUDIO_BROADCASTING = 4
        private val QUALITIES = listOf("low", "standard", "high")
        private val BITS = mapOf(1 to "16 bit", 2 to "24 bit")
        private val RATES = mapOf(1 to "44.1 kHz", 2 to "48 kHz", 3 to "96 kHz")

        /** Bluetooth's limits for a broadcast's name and code, in UTF-8 bytes. */
        private val NAME_BYTES = 4..32
        private val CODE_BYTES = 4..16

        private const val INFO_SIZE = 3
        private const val HEADER = 4
        private const val REPLY_MS = 1_000L

        private val READS = listOf(
            Btd700Wire.GET_MODE, Btd700Wire.GET_LINK, Btd700Wire.GET_LE_AUDIO, Btd700Wire.GET_SUPPORTED_CODECS, Btd700Wire.GET_CODEC,
            Btd700Wire.GET_QUALITY, Btd700Wire.GET_BROADCAST_INFO, Btd700Wire.GET_BROADCAST_NAME,
        )
        private val KNOWN = (READS + Btd700Wire.GET_FIRMWARE).toSet()
        private val ALLOWED = KNOWN + setOf(
            Btd700Wire.SET_MODE, Btd700Wire.SET_CODEC, Btd700Wire.SET_BROADCAST_INFO, Btd700Wire.SET_BROADCAST_KEY, Btd700Wire.SET_BROADCAST_NAME,
        )
    }
}
