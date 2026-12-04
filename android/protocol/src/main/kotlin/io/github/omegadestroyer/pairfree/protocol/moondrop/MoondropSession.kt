package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * A Moondrop earbud spoken to the way the vendor's app speaks to it over GAIA v3 (docs/moondrop/PROTOCOL.md sections 3 and 8): first the v1/v2-style
 * negotiation (`000A:0300`), whose answer says which GAIA family the earbuds are (only family 3 gets the feature plugins); then the BASIC feature list,
 * followed by the notification registration and the reads of the features PairFree uses (battery, Audio Curation, DAC gain). One message is awaited at a
 * time. On Bluetooth LE a message goes out as it is; on the serial channel it gets Moondrop's envelope at transport version 1, which the app uses until
 * the earbuds agree to 4 (that agreement is not sent yet: version 1 is valid).
 *
 * The Audio Curation and gain tables are the model's (data/moondrop/commands.json, tables): the Space Travel 2's come from Mooncontroller's hardware
 * reports and no recording of the app has confirmed them. Never sent: anything that is not in the table, which leaves out firmware, storage writes and
 * every setter the app does not build; [allowed] is a closed list.
 */
public class MoondropSession(public val model: MoondropModel?, private val ble: Boolean = true) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = REPLY_MS, gapMs = GAP_MS, pollMs = Pacing.POLL_MS)

    private val reader = MoondropReader(classic = !ble)
    private val features = mutableMapOf<Int, Int>()
    private val replies = mutableMapOf<String, ByteArray>()
    private var outbox = emptyList<ByteArray>()
    private var readBacks = emptyList<ByteArray>()
    private var batteryComponents: List<Int> = emptyList()
    private var curationMode: String? = null
    private var gainIndex: Int? = null
    private var touchNow: ByteArray? = null
    private var touchDefault: ByteArray? = null

    /** The GAIA family the negotiation reported, or null before the answer; 3 is the one that has the plugins. */
    public var family: Int? = null
        private set

    /** What the earbuds last answered to each command, by id (hex), for the device report. */
    public val answered: Map<String, ByteArray> get() = replies

    /** The GAIA features the earbuds listed, with their versions. */
    public val featureVersions: Map<Int, Int> get() = features

    private fun command(id: String): MoondropCommand = MoondropCommands.ALL.first { it.id == id }

    private fun request(id: String, vararg payload: Int, set: Boolean = false): ByteArray {
        val c = command(id)
        val number = if (set) c.set!! else c.get
        return MoondropPacket.request(c.feature, number, ByteArray(payload.size) { payload[it].toByte() }).raw()
    }

    private fun negotiation(): ByteArray = MoondropPacket(MoondropWire.NEGOTIATION_VENDOR, MoondropWire.NEGOTIATION_WORD).raw()

    override fun start(): List<ByteArray> = listOf(negotiation())

    override fun poll(): List<ByteArray> = if (batteryComponents.isEmpty()) emptyList() else listOf(batteryRead())

    private fun batteryRead(): ByteArray = request(MoondropCommands.BATTERY_LEVELS, *batteryComponents.toIntArray())

    /** Only the commands of data/moondrop/commands.json go out: the negotiation, the reads and the writes of its commands, and the notification registration. */
    override fun allowed(message: ByteArray): Boolean {
        val packet = single(message) ?: return false
        if (packet.vendor == MoondropWire.NEGOTIATION_VENDOR) return packet.word == MoondropWire.NEGOTIATION_WORD && packet.payload.isEmpty()
        if (packet.vendor != MoondropWire.VENDOR || packet.type != MoondropPacket.TYPE_COMMAND) return false
        return MoondropCommands.ALL.any { it.feature == packet.feature && (it.get == packet.command || it.set == packet.command) }
    }

    private fun single(message: ByteArray): MoondropPacket? = MoondropReader(classic = false).feed(message).singleOrNull()

    override fun bytes(message: ByteArray): ByteArray = if (ble) message else single(message)?.classic() ?: message

    /** The negotiation is answered by its own word with the acknowledgement bit; every other command by a reply or an error with the same feature and command. */
    override fun answers(sent: ByteArray, got: Any): Boolean = single(sent)?.let { keyOf(it.vendor, it.word) } == got

    override fun takeOutbox(): List<ByteArray> = outbox.also { outbox = emptyList() }

    override fun takeReadBacks(): List<ByteArray> = readBacks.also { readBacks = emptyList() }

    override fun feed(bytes: ByteArray): Fed {
        var changed = false
        val keys = mutableListOf<Any>()
        for (packet in reader.feed(bytes)) guarded {
            log?.invoke("recv $packet")
            if (packet.vendor == MoondropWire.NEGOTIATION_VENDOR) {
                if (packet.word == (MoondropWire.NEGOTIATION_WORD or ACK)) {
                    keys += keyOf(packet.vendor, packet.word)
                    onNegotiation(packet.payload)
                    changed = true
                }
                return@guarded
            }
            if (packet.vendor != MoondropWire.VENDOR) return@guarded
            if (packet.isReply || packet.isError) keys += keyOf(packet.vendor, packet.word)
            if (packet.isError) return@guarded
            if (packet.isReply || packet.isNotification) changed = onPacket(packet) || changed
        }
        return Fed(changed, keys)
    }

    /** The answer carries a status byte, then the protocol version, the API's major and its minor; the major is the GAIA family (section 8). */
    private fun onNegotiation(p: ByteArray) {
        replies["000a:8300"] = p
        if (p.size < 4 || p[0].toInt() != 0) return
        family = p[2].toInt() and 0xFF
        if (family == FAMILY_V3) outbox = outbox + request(MoondropCommands.FEATURES)
    }

    private fun onPacket(packet: MoondropPacket): Boolean {
        val p = packet.payload
        if (packet.isReply) replies["${packet.feature}:${packet.command}"] = p
        return when {
            packet.isReply && packet.feature == MoondropWire.FEATURE_BASIC -> onBasic(packet.command, p)
            packet.feature == MoondropWire.FEATURE_BATTERY -> onBattery(packet, p)
            packet.feature == MoondropWire.FEATURE_AUDIO_CURATION -> onCuration(packet, p)
            packet.isReply && packet.feature == MoondropWire.FEATURE_DAC_GAIN && packet.command == command(MoondropCommands.DAC_GAIN).get -> p.firstOrNull()?.let { gainIndex = it.toInt() and 0xFF; true } ?: false
            packet.isReply && packet.feature == MoondropWire.FEATURE_TOUCH_V2 -> onTouch(packet.command, p)
            else -> false
        }
    }

    /** Touch V2: five bytes, one per gesture; the high nibble is the left earbud's action and the low nibble the right's. */
    private fun onTouch(number: Int, p: ByteArray): Boolean {
        if (p.size != TOUCH_BYTES) return false
        when (number) {
            command(MoondropCommands.TOUCH_DEFAULT).get -> touchDefault = p
            command(MoondropCommands.TOUCH).get -> touchNow = p
            else -> return false
        }
        return true
    }

    private fun onBasic(number: Int, p: ByteArray): Boolean {
        val c = MoondropCommands.ALL.firstOrNull { it.feature == MoondropWire.FEATURE_BASIC && it.get == number } ?: return false
        when (c.id) {
            MoondropCommands.FEATURES, MoondropCommands.NEXT_FEATURES -> {
                if (p.isEmpty()) return false
                var i = 1
                while (i + 1 < p.size) {
                    features[p[i].toInt() and 0xFF] = p[i + 1].toInt() and 0xFF
                    i += 2
                }
                outbox = outbox + if (p[0].toInt() == 1) listOf(request(MoondropCommands.NEXT_FEATURES)) else afterFeatures()
                return false
            }
            MoondropCommands.APPLICATION_VERSION -> {
                val text = p.filter { it.toInt() in 0x20..0x7E }.toByteArray().decodeToString().trim()
                if (text.isEmpty()) return false
                current = current.copy(values = current.values + (Command.FIRMWARE_VERSION to Value.Text(text)))
                return true
            }
        }
        return false
    }

    /** With the list complete: register the notifications of the features PairFree uses, then read them. */
    private fun afterFeatures(): List<ByteArray> = buildList {
        for (feature in listOf(MoondropWire.FEATURE_BATTERY, MoondropWire.FEATURE_AUDIO_CURATION)) if (feature in features) add(request(MoondropCommands.REGISTER_NOTIFICATIONS, feature))
        add(request(MoondropCommands.GAIA_VERSION))
        add(request(MoondropCommands.VARIANT_NAME))
        add(request(MoondropCommands.APPLICATION_VERSION))
        if (MoondropWire.FEATURE_BATTERY in features) add(request(MoondropCommands.BATTERY_COMPONENTS))
        if (MoondropWire.FEATURE_AUDIO_CURATION in features) {
            add(request(MoondropCommands.CURATION_FEATURE_STATE))
            add(request(MoondropCommands.CURATION_MODE_COUNT))
            add(request(MoondropCommands.CURATION_MODE))
        }
        if (MoondropWire.FEATURE_DAC_GAIN in features) add(request(MoondropCommands.DAC_GAIN))
        if (MoondropWire.FEATURE_TOUCH_V2 in features) {
            add(request(MoondropCommands.TOUCH_DEFAULT))
            add(request(MoondropCommands.TOUCH))
        }
    }

    private fun onBattery(packet: MoondropPacket, p: ByteArray): Boolean {
        val levels = command(MoondropCommands.BATTERY_LEVELS)
        if (packet.isReply && packet.command == command(MoondropCommands.BATTERY_COMPONENTS).get) {
            batteryComponents = p.map { it.toInt() and 0xFF }.filter { it in 0..3 }
            if (batteryComponents.isNotEmpty()) outbox = outbox + batteryRead()
            return false
        }
        if (packet.command != levels.get && !(packet.isNotification && packet.command == levels.notification)) return false
        // Levels: (component, level) pairs, from the read's reply or the notification. A level outside 0..100 is not taken for a percentage.
        val next = current.values.toMutableMap()
        var i = 0
        while (i + 1 < p.size) {
            val level = p[i + 1].toInt() and 0xFF
            val key = when (p[i].toInt() and 0xFF) {
                0, 1 -> Command.BATTERY_LEFT
                2 -> Command.BATTERY_RIGHT
                3 -> Command.BATTERY_CASE
                else -> null
            }
            if (key != null && level in 0..100) next[key] = Value.Number(level)
            i += 2
        }
        current = current.copy(values = next)
        return true
    }

    private fun onCuration(packet: MoondropPacket, p: ByteArray): Boolean {
        val get = command(MoondropCommands.CURATION_MODE)
        if (packet.command != get.get && !(packet.isNotification && packet.command == get.notification)) return false
        if (p.isEmpty()) return false
        val name = MoondropTables.CURATION_READ[p[0].toInt() and 0xFF] ?: return false
        curationMode = name
        val value = Command.ANC_MODE.labels.entries.firstOrNull { it.value == name }?.key
        val offered = model?.curation?.mapNotNull { n -> Command.ANC_MODE.labels.entries.firstOrNull { it.value == n }?.key }
        current = current.copy(
            values = if (value != null) current.values + (Command.ANC_MODE to Value.Number(value)) else current.values,
            noiseModeValues = offered ?: current.noiseModeValues,
        )
        return true
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE) return null
        val name = Command.ANC_MODE.labels[value] ?: return null
        if (model == null || name !in model.curation) return null
        val byte = MoondropTables.CURATION_WRITE[name] ?: return null
        curationMode = name
        current = current.copy(values = current.values + (Command.ANC_MODE to Value.Number(value)))
        readBacks = listOf(request(MoondropCommands.CURATION_MODE))
        return listOf(request(MoondropCommands.CURATION_MODE, byte, set = true))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (change is SettingChange.Press && change.key == KEY_TOUCH_DEFAULT) return touchDefault?.let { writeTouch(it) }
        if (change is SettingChange.Choice && change.key.startsWith(TOUCH_PREFIX)) return changeTouch(change)
        if (change !is SettingChange.Choice || change.key != KEY_DAC_GAIN) return null
        val table = gainTable() ?: return null
        val index = table.entries.firstOrNull { it.value == change.option }?.key ?: return null
        gainIndex = index
        readBacks = listOf(request(MoondropCommands.DAC_GAIN))
        return listOf(request(MoondropCommands.DAC_GAIN, index, set = true))
    }

    private fun changeTouch(change: SettingChange.Choice): List<ByteArray>? {
        val now = touchNow ?: return null
        val (side, gesture) = change.key.removePrefix(TOUCH_PREFIX).split("_").takeIf { it.size == 2 } ?: return null
        val slot = MoondropTables.TOUCH_V2_GESTURES.indexOf(gesture).takeIf { it >= 0 } ?: return null
        val action = MoondropTables.TOUCH_V2_ACTIONS.entries.firstOrNull { it.value == change.option }?.key ?: return null
        val byte = now[slot].toInt() and 0xFF
        val next = now.copyOf()
        next[slot] = when (side) {
            "left" -> (action shl 4) or (byte and 0x0F)
            "right" -> (byte and 0xF0) or action
            else -> return null
        }.toByte()
        return writeTouch(next)
    }

    /** Writes all five bytes (the app always sends the whole set) and reads them back. */
    private fun writeTouch(bytes: ByteArray): List<ByteArray> {
        touchNow = bytes
        readBacks = listOf(request(MoondropCommands.TOUCH))
        return listOf(request(MoondropCommands.TOUCH, *IntArray(bytes.size) { bytes[it].toInt() and 0xFF }, set = true))
    }

    private fun touchGroups(): List<SettingGroup> {
        val now = touchNow ?: return emptyList()
        val options = MoondropTables.TOUCH_V2_ACTIONS.entries.sortedBy { it.key }.map { it.value }
        return buildList {
            for (side in listOf("left", "right")) {
                val rows = MoondropTables.TOUCH_V2_GESTURES.mapIndexed { slot, gesture ->
                    val byte = now[slot].toInt() and 0xFF
                    val action = if (side == "left") byte shr 4 else byte and 0x0F
                    Setting.Choice("$TOUCH_PREFIX${side}_$gesture", MoondropTables.TOUCH_V2_ACTIONS[action], options)
                }
                add(SettingGroup("touch_$side", SettingTab.CONTROLS, rows))
            }
            val default = touchDefault
            if (default != null && !default.contentEquals(now)) add(SettingGroup("touch_default", SettingTab.CONTROLS, listOf(Setting.Action(KEY_TOUCH_DEFAULT))))
        }
    }

    private fun gainTable(): Map<Int, String>? = model?.dacGain?.let { MoondropTables.DAC_GAIN[it] }

    override val groups: List<SettingGroup>
        get() = buildList {
            val table = gainTable()
            val index = gainIndex
            if (table != null && index != null) add(SettingGroup("sound", SettingTab.SOUND, listOf(Setting.Choice(KEY_DAC_GAIN, table[index], GAIN_ORDER.filter { it in table.values }))))
            addAll(touchGroups())
        }

    public companion object {
        /** The settings' keys, for the screens' words (`setting_<key>` in strings.xml). */
        public const val KEY_DAC_GAIN: String = "moondrop_dac_gain"
        public const val KEY_TOUCH_DEFAULT: String = "moondrop_touch_default"
        public const val TOUCH_PREFIX: String = "moondrop_touch_"

        private const val TOUCH_BYTES = 5

        private const val REPLY_MS = 3_000L
        private const val GAP_MS = 20L
        private const val ACK = 0x8000
        private const val FAMILY_V3 = 3

        /** The gain levels from quietest to loudest, whichever index a model gives each. */
        private val GAIN_ORDER = listOf("low", "medium", "high")

        /** The key an answer carries: the vendor and the command word without its type (and, for the negotiation, without the acknowledgement bit). */
        public fun keyOf(vendor: Int, word: Int): Int =
            if (vendor == MoondropWire.NEGOTIATION_VENDOR) (vendor shl 16) or (word and ACK.inv() and 0xFFFF)
            else (vendor shl 16) or (word and (3 shl 7).inv() and 0xFFFF)
    }
}
