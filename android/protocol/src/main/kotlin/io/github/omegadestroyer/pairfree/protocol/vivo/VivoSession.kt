package io.github.omegadestroyer.pairfree.protocol.vivo

import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/**
 * vivo and iQOO's GAIA session (docs/vivo/PROTOCOL.md), written from com.vivo.vivotws 2.2.41.9: the fourteen reads VivoDataHandlerHelper.b(int) sends on
 * connect, as plain switches and two choices (the noise mode and, while it cancels noise, its depth). Every command id is EarbudSettingsFetcher's own GAIA
 * number (data/vivo/commands.json; every GET is its SET plus 256, confirmed for each pair); [allowed] is exactly that closed list. Not tried on any device:
 * whether vivo's vendor-27 reads answer without the vendor-10 negotiation VivoDataHandlerHelper also sends is an open item (data/completeness.json
 * vivo-negotiation), since that handshake's payload was not confirmed read this pass and PairFree does not send it speculatively.
 */
public class VivoSession(public val model: VivoModel?) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current

    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 40L, pollMs = 30_000L)

    /** The last value of each command, by its id in data/vivo/commands.json; absent until its read answers. */
    private val values = HashMap<String, Int>()

    /** The last payload of each answer, for the device report. */
    public val answered: MutableMap<String, ByteArray> = LinkedHashMap()

    public var received: Int = 0
        private set

    private val parser = VivoParser()
    private val reads = ArrayList<ByteArray>()

    private fun readBack(vararg messages: ByteArray) {
        reads.addAll(messages)
    }

    override fun takeReadBacks(): List<ByteArray> = reads.toList().also { reads.clear() }

    override val groups: List<SettingGroup>
        get() {
            fun toggle(id: String): Setting? = values[id]?.let { Setting.Toggle(key(id), it != 0) }
            val noise = listOfNotNull(
                values[VivoCommands.ANC_MODE]?.let { raw ->
                    Setting.Choice(key(VivoCommands.ANC_MODE), ANC_MODES.firstOrNull { it.first == raw }?.second, ANC_MODES.map { it.second })
                },
                if (values[VivoCommands.ANC_MODE] == ANC_ON) values[VivoCommands.ANC_LEVEL]?.let { raw ->
                    Setting.Choice(key(VivoCommands.ANC_LEVEL), ANC_LEVELS.getOrNull(raw), ANC_LEVELS)
                } else null,
                toggle(VivoCommands.NOISE_ANTI_WIND),
                toggle(VivoCommands.SINGLE_EAR_ANC),
            )
            val sound = listOfNotNull(toggle(VivoCommands.SPATIAL_AUDIO))
            val controls = CONTROL_TOGGLES.mapNotNull(::toggle)
            val device = DEVICE_TOGGLES.mapNotNull(::toggle)
            return listOfNotNull(
                group(GROUP_NOISE, SettingTab.SOUND, noise),
                group(GROUP_SOUND, SettingTab.SOUND, sound),
                group(GROUP_OTHER, SettingTab.CONTROLS, controls),
                group(GROUP_OTHER, SettingTab.DEVICE, device),
            )
        }

    private fun group(key: String, tab: SettingTab, settings: List<Setting>): SettingGroup? = if (settings.isEmpty()) null else SettingGroup(key, tab, settings)

    override fun start(): List<ByteArray> = VivoCommands.ALL.map { read(it.id) }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun describe(message: ByteArray): String = message.hexLine()

    override fun allowed(message: ByteArray): Boolean {
        val packets = VivoParser().feed(message)
        if (packets.size != 1) return false
        val packet = packets.single()
        if (packet.vendor != VivoWire.VENDOR) return false
        return VivoCommands.ALL.any { it.get == packet.command || it.set == packet.command }
    }

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val asked = VivoParser().feed(sent).singleOrNull() ?: return false
        return got == asked.command
    }

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = ArrayList<Any>()
        for (packet in parser.feed(bytes)) guarded {
            if (packet.vendor != VivoWire.VENDOR || !packet.isReply) return@guarded
            answers.add(packet.asked)
            val command = VivoCommands.ALL.firstOrNull { it.get == packet.asked } ?: return@guarded
            val value = packet.payload.firstOrNull()?.toInt()?.and(0xFF) ?: return@guarded
            values[command.id] = value
            answered[command.id] = packet.payload
            changed = true
        }
        return Fed(changed, answers)
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (change is SettingChange.Choice && change.key == key(VivoCommands.ANC_MODE)) {
            val raw = ANC_MODES.firstOrNull { it.second == change.option }?.first ?: return null
            values[VivoCommands.ANC_MODE] = raw
            readBack(read(VivoCommands.ANC_MODE))
            return listOf(write(VivoCommands.ANC_MODE, raw))
        }
        if (change is SettingChange.Choice && change.key == key(VivoCommands.ANC_LEVEL)) {
            val raw = ANC_LEVELS.indexOf(change.option)
            if (raw < 0) return null
            values[VivoCommands.ANC_LEVEL] = raw
            readBack(read(VivoCommands.ANC_LEVEL))
            return listOf(write(VivoCommands.ANC_LEVEL, raw))
        }
        if (change is SettingChange.Toggle) {
            val id = ALL_TOGGLES.firstOrNull { key(it) == change.key } ?: return null
            val raw = if (change.on) 1 else 0
            values[id] = raw
            readBack(read(id))
            return listOf(write(id, raw))
        }
        return null
    }

    /** [VivoCommands.SPATIAL_AUDIO] keeps the shared, unprefixed row key (data/shared/rows.json): the screens already know its words. */
    private fun key(id: String): String = if (id == VivoCommands.SPATIAL_AUDIO) "spatial_audio" else "vivo_$id"

    private fun commandOf(id: String) = VivoCommands.ALL.first { it.id == id }

    private fun read(id: String): ByteArray = VivoPacket(VivoWire.VENDOR, commandOf(id).get).bytes()

    private fun write(id: String, value: Int): ByteArray {
        val set = requireNotNull(commandOf(id).set) { "$id has no write" }
        return VivoPacket(VivoWire.VENDOR, set, byteArrayOf(value.toByte())).bytes()
    }

    public companion object {
        /** The shared noise-control, sound and catch-all groups (data/shared/rows.json): a new brand needs no group string of its own for these. */
        public const val GROUP_NOISE: String = "noise"
        public const val GROUP_SOUND: String = "sound"
        public const val GROUP_OTHER: String = "other"

        private const val ANC_ON = 1

        /** The noise control's values in S8.b (NoiseInsertHandler): off, cancelling, transparency, adaptive. Sparse, so kept as pairs rather than a plain list. */
        public val ANC_MODES: List<Pair<Int, String>> = listOf(0 to "off", 1 to "anc", 2 to "transparency", 4 to "adaptive")

        /** The depth under noise cancelling, in the order strings.xml names them: mild, standard, balanced, deep. */
        public val ANC_LEVELS: List<String> = listOf("mild", "standard", "balanced", "deep")

        /** Voice and conversation switches, shown on the Controls tab. */
        public val CONTROL_TOGGLES: List<String> = listOf(VivoCommands.TALKBACK_RECOGNITION, VivoCommands.SELF_SPEECH_RECOGNITION, VivoCommands.QUICK_VOICE)

        /** Wear, safety and performance switches shown on the Device tab. */
        public val DEVICE_TOGGLES: List<String> = listOf(
            VivoCommands.HEARING_PROTECTION, VivoCommands.LOW_LATENCY_GAMING, VivoCommands.WEAR_MONITOR,
            VivoCommands.DROP_REMINDER, VivoCommands.LEFT_RIGHT_AUTO_ADAPT, VivoCommands.VOLUME_AUTO_ADAPT,
        )

        /** Every toggle id: the noise-group ones built inline plus [CONTROL_TOGGLES] and [DEVICE_TOGGLES]. */
        public val ALL_TOGGLES: List<String> = listOf(VivoCommands.NOISE_ANTI_WIND, VivoCommands.SINGLE_EAR_ANC, VivoCommands.SPATIAL_AUDIO) + CONTROL_TOGGLES + DEVICE_TOGGLES
    }
}
