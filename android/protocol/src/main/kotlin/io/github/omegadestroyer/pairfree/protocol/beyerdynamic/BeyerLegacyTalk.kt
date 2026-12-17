package io.github.omegadestroyer.pairfree.protocol.beyerdynamic

import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlin.math.roundToInt

/** Legacy MIY's property UUIDs. The alias numbers address GattEnvelope operations within PairFree. */
public object BeyerProperties {
    internal const val BATTERY = 0x2A19
    internal const val VERSION = 0x2A28
    internal const val READ = 1
    internal const val WRITE = 2
    internal const val MIMI = 3
    internal const val RATIO = 4
    internal const val TOUCH = 5
    internal const val EARPATRON = 6

    public val uuids: Map<Int, String> = mapOf(
        BATTERY to "00002a19-0000-1000-8000-00805f9b34fb",
        VERSION to "00002a28-0000-1000-8000-00805f9b34fb",
        READ to "62645278-5478-5265-6164-536574740000",
        WRITE to "62645278-5478-5772-6974-655365747400",
        MIMI to "62644d69-6d69-4473-704f-6e4f66660000",
        RATIO to "62644d69-6d69-5261-7469-6f0000000000",
        TOUCH to "6264546f-7563-6853-656e-736500000000",
        EARPATRON to "62644570-5265-6164-5065-726300000000",
    )
}

/** MIY's properties are discovered over RFCOMM or found by UUID on the compatibility-mode LE link. */
public class BeyerLegacyTalk(
    override val product: BeyerProduct,
    gattReads: Set<Int>? = null,
    gattWrites: Set<Int> = emptySet(),
    private val onDiscoveryFailed: (() -> Unit)? = null,
) : BeyerTalk() {
    private val gatt = gattReads != null
    private val readIds = gattReads.orEmpty().associateWith { it }.toMutableMap()
    private val writeIds = gattWrites.associateWith { it }.toMutableMap()
    private var buffered = byteArrayOf()
    private var terminated = false
    private var firmwareCode: Int? = null
    private val direct = mutableMapOf<Int, ByteArray>()
    private val settings = mutableMapOf<Int, ByteArray>()

    override fun start(): List<ByteArray> = if (gatt) firstReads() else listOf(discover())
    private fun firstReads() = listOf(BeyerProperties.VERSION, BeyerProperties.BATTERY, BeyerProperties.MIMI, BeyerProperties.RATIO,
        BeyerProperties.TOUCH, BeyerProperties.EARPATRON).mapNotNull(::read)

    override fun poll(): List<ByteArray> = listOfNotNull(read(BeyerProperties.BATTERY))

    private fun discover(): ByteArray = octets(0x55, 0, 6, 0, 0, 0xAA)
    private fun read(property: Int): ByteArray? = readIds[property]?.let {
        if (gatt) GattEnvelope.read(it) else octets(0x55, 0, 6, it, 0, 0xAA)
    }
    private fun write(property: Int, payload: ByteArray): ByteArray? = writeIds[property]?.let {
        if (gatt) GattEnvelope.write(it, payload)
        else octets(0x55) + be16(5 + payload.size) + octets(it) + payload + octets(0xAA)
    }

    private fun ask(id: Int): List<ByteArray> {
        val query = write(BeyerProperties.WRITE, octets(0, 0) + be16(id)) ?: return emptyList()
        val reply = read(BeyerProperties.READ) ?: return emptyList()
        return listOf(query, reply)
    }

    private fun update(id: Int, payload: ByteArray): List<ByteArray>? {
        val edit = write(BeyerProperties.WRITE, be16(id) + payload) ?: return null
        return listOf(edit) + ask(id)
    }

    override fun replyMs(message: ByteArray): Long =
        if (gatt && GattEnvelope.out(message)?.operation == GattEnvelope.WRITE) 0
        else if (!gatt && message.contentEquals(discover())) 2000
        else super.replyMs(message)

    override fun answers(sent: ByteArray, got: Any): Boolean =
        got == (if (gatt) GattEnvelope.out(sent)?.short else sent.u8(3))

    override fun unanswered(sent: ByteArray): Boolean {
        if (!gatt && sent.contentEquals(discover()) && !terminated) onDiscoveryFailed?.invoke()
        return false
    }

    override fun allowed(message: ByteArray): Boolean {
        if (!gatt && message.contentEquals(discover())) return !terminated
        val id: Int
        val value: ByteArray
        if (gatt) {
            val operation = GattEnvelope.out(message) ?: return false
            if (operation.operation == GattEnvelope.READ) return operation.short in readIds.values && operation.value.isEmpty()
            if (operation.operation != GattEnvelope.WRITE) return false
            id = operation.short
            value = operation.value
        } else {
            if (!terminated || message.size < 5 || message.u8(0) != 0x55 || message.u8(message.lastIndex) != 0xAA ||
                message.be16(1) != message.size) return false
            id = message.u8(3)
            if (message.size == 6 && message.u8(4) == 0 && id in readIds.values) return true
            value = message.copyOfRange(4, message.lastIndex)
        }
        return when (id) {
            writeIds[BeyerProperties.WRITE] -> value.size >= 3 && value.be16(0).let { sub ->
                if (sub == 0) value.size == 4 && value.be16(2) in QUERYABLE else sub in QUERYABLE
            }
            writeIds[BeyerProperties.MIMI], writeIds[BeyerProperties.TOUCH] -> value.size == 1
            writeIds[BeyerProperties.RATIO] -> value.size == 2
            else -> false
        }
    }

    override fun feed(bytes: ByteArray): Fed {
        if (gatt) {
            val data = GattEnvelope.parse(bytes) ?: return Fed(false)
            return Fed(receive(data.short, data.value), listOf(data.short))
        }
        buffered += bytes
        val replies = mutableListOf<Int>()
        var changed = false
        var at = 0
        while (at + 3 <= buffered.size) {
            if (buffered.u8(at) != 0x55) { at++; continue }
            val length = buffered.be16(at + 1)
            if (length !in 4..1024) { at++; continue }
            val end = at + length
            if (end > buffered.size) break
            val body = buffered.copyOfRange(at + 3, end)
            at = end
            if (!terminated) {
                if (body.u8(body.lastIndex) == 0xAA && service(body.copyOf(body.lastIndex))) {
                    replies += 0
                    changed = true
                }
                continue
            }
            val id = body.u8(0)
            if (id < 0) continue
            replies += id
            val key = readIds.entries.firstOrNull { it.value == id }?.key
            if (key != null && id != writeIds[BeyerProperties.WRITE]) {
                val data = body.copyOfRange(1, body.size)
                changed = receive(key, propertyPayload(key, data)) || changed
            }
        }
        buffered = buffered.copyOfRange(at, buffered.size)
        return Fed(changed, replies)
    }

    private fun propertyPayload(key: Int, data: ByteArray): ByteArray {
        if (data.u8(data.lastIndex) != 0xAA) return data
        val width = when (key) {
            BeyerProperties.BATTERY, BeyerProperties.MIMI, BeyerProperties.TOUCH -> 1
            BeyerProperties.RATIO, BeyerProperties.EARPATRON -> 2
            BeyerProperties.READ -> when (data.be16(0)) {
                7 -> 4
                8 -> 5
                else -> 3
            }
            else -> null
        }
        return if (width == data.size) data else data.copyOf(data.lastIndex)
    }

    private fun service(body: ByteArray): Boolean {
        if (body.size < 3) return false
        val id = body.u8(2)
        if (id == 255) {
            terminated = true
            outbox += firstReads()
            return true
        }
        val uuid = uuidOf(body.copyOfRange(3, body.size)) ?: return false
        val alias = BeyerProperties.uuids.entries.firstOrNull { it.value == uuid }?.key ?: return false
        val flags = body.be16(0)
        if (flags and 0x80 != 0) readIds[alias] = id
        if (flags and 0x40 != 0) writeIds[alias] = id
        return false
    }

    private fun uuidOf(data: ByteArray): String? {
        val hex = data.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
        return when {
            data.size == 2 || data.size == 16 && data.drop(2).all { it == 0.toByte() } ->
                "0000${hex.take(4)}-0000-1000-8000-00805f9b34fb"
            data.size == 16 -> listOf(hex.substring(0, 8), hex.substring(8, 12), hex.substring(12, 16), hex.substring(16, 20), hex.substring(20)).joinToString("-")
            else -> null
        }
    }

    private fun receive(key: Int, data: ByteArray): Boolean {
        if (data.isEmpty()) return false
        when (key) {
            BeyerProperties.VERSION -> {
                val fw = data.decodeToString().trimEnd('\u0000').trim()
                val v = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})""").find(fw) ?: return false
                setValue(Command.FIRMWARE_VERSION, Value.Text(v.value))
                if (firmwareCode == null) {
                    val (_, major, minor, patch) = v.groupValues
                    firmwareCode = major.toInt() * 1000 + minor.toInt() * 100 + patch.toInt()
                    for ((feature, sub) in SUB_PROPERTIES) if (gate(feature)) outbox += ask(sub)
                }
            }
            BeyerProperties.BATTERY -> battery(Command.BATTERY_LEFT, data.u8(0))
            BeyerProperties.READ -> {
                val sub = data.be16(0)
                if (data.size < 3 || sub !in QUERYABLE) return false
                settings[sub] = data.copyOfRange(2, data.size)
            }
            else -> direct[key] = data
        }
        return true
    }

    private fun gate(name: String): Boolean = product.gates[name]?.let { (firmwareCode ?: -1) >= it } == true
    private val permitsSubWrites: Boolean get() = BeyerProperties.WRITE in writeIds
    override val eqBandsHz: List<Int> get() = emptyList()
    override val eqRangeDb: Int get() = 6
    override val eqPresetNames: List<String> get() = if (permitsSubWrites && eqReport != null) PRESETS else emptyList()
    override val eqReport: BandEqReport? get() {
        if (!gate("eq")) return null
        val code = settings[13]?.u8(0) ?: return null
        val bank = if ((code ushr 3) == 1) code and 7 else 0
        return PRESETS.getOrNull(bank)?.let { BandEqReport(it, null) }
    }
    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val canonical = if (name.equals("HiFi", true) || name.equals("Hi-Fi", true)) "Original" else name
        if (canonical !in eqPresetNames) return null
        val code = PRESETS.indexOf(canonical)
        return update(13, octets(if (code == 0) 0 else code or 8))
    }

    private fun subSetting(key: String, id: Int, on: Boolean): Setting? =
        settings[id]?.u8(0)?.takeIf { permitsSubWrites && it in 0..1 }?.let { Setting.Toggle(key, (it == 1) == on) }

    override val groups: List<SettingGroup> get() = buildList {
        val device = buildList {
            if (gate("prompt")) subSetting("by_prompt", 2, true)?.let(::add)
            if (gate("assistant")) subSetting("by_assistant", 9, true)?.let(::add)
            if (gate("gyro")) subSetting("by_pause_auto", 10, true)?.let(::add)
            if (gate("sidetone")) settings[12]?.u8(0)?.takeIf { permitsSubWrites }?.let { add(Setting.Toggle("by_sidetone", it != 0)) }
            if (gate("language")) settings[3]?.u8(0)?.takeIf { permitsSubWrites && it in 0..1 }?.let {
                add(Setting.Choice("by_language", LANGUAGES[it], LANGUAGES))
            }
            if (gate("brightness")) settings[7]?.takeIf { permitsSubWrites && it.size >= 2 }?.let { data ->
                val n = data.be16(0)
                val current = when {
                    n >= 4095 -> "by_high"
                    n >= 1023 -> "by_medium"
                    else -> "by_low"
                }
                add(Setting.Choice("by_brightness", current, listOf("by_high", "by_medium", "by_low")))
            }
            if (gate("color")) settings[8]?.takeIf { permitsSubWrites && it.size == 3 }?.let { data ->
                val color = data.joinToString("") { byte -> (byte.toInt() and 255).toString(16).padStart(2, '0') }
                add(Setting.Text("by_light_color", "#${color.uppercase()}", 7))
            }
            if (gate("groups")) settings[11]?.u8(0)?.takeIf { permitsSubWrites }?.let { bits ->
                for ((mask, key) in PROMPTS) add(Setting.Toggle(key, bits and mask != 0))
            }
            direct[BeyerProperties.MIMI]?.u8(0)?.takeIf { BeyerProperties.MIMI in writeIds && it in 0..1 }?.let { add(Setting.Toggle("by_mimi", it == 1)) }
            direct[BeyerProperties.RATIO]?.takeIf { BeyerProperties.RATIO in writeIds && it.size >= 2 }
                ?.let { add(Setting.Level("by_mimi_intensity", (it.be16(0) * 100.0 / MIMI_MAX).roundToInt().coerceIn(0, 100), 0, 100)) }
            direct[BeyerProperties.EARPATRON]?.takeIf { it.size >= 2 }
                ?.let { add(Setting.Information("by_earpatron_level", "${(it.be16(0) * 100.0 / 16384).roundToInt()}%")) }
        }
        if (device.isNotEmpty()) add(SettingGroup("by_device", SettingTab.DEVICE, device))
        if (product.id in TOUCH_MODELS) {
            val touch = direct[BeyerProperties.TOUCH]?.u8(0)?.takeIf { BeyerProperties.TOUCH in writeIds && it in 0..100 }
            if (touch != null) add(SettingGroup("by_controls", SettingTab.CONTROLS, listOf(Setting.Level("by_touch_sensitivity", touch, 0, 100))))
        }
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (groups.none { group -> group.settings.any { it.key == change.key } }) return null
        fun primitive(id: Int, value: ByteArray): List<ByteArray>? = write(id, value)?.let { listOfNotNull(it, read(id)) }
        return when (change) {
            is SettingChange.Toggle -> {
                val on = octets(if (change.on) 1 else 0)
                when (change.key) {
                    "by_mimi" -> primitive(BeyerProperties.MIMI, on)
                    "by_prompt" -> update(2, on)
                    "by_assistant" -> update(9, on)
                    "by_pause_auto" -> update(10, on)
                    "by_sidetone" -> update(12, octets(if (change.on) 6 else 0))
                    else -> {
                        val mask = PROMPTS.firstOrNull { it.second == change.key }?.first ?: return null
                        val bits = settings[11]?.u8(0) ?: return null
                        update(11, octets(if (change.on) bits or mask else bits and mask.inv()))
                    }
                }
            }
            is SettingChange.Choice -> when (change.key) {
                // MIY's writer sends 0 for both English and German (its German branch leaves the default), checked in LegacyProperty.VoicePromptsLanguage.
                "by_language" -> if (change.option in LANGUAGES) update(3, octets(0)) else null
                "by_brightness" -> BRIGHTNESS.firstOrNull { it.second == change.option }?.let { update(7, be16(it.first)) }
                "by_light_color" -> change.option.trim().removePrefix("#").takeIf { it.length == 6 }
                    ?.toIntOrNull(16)?.let { update(8, octets(it shr 16, it shr 8, it)) }
                else -> null
            }
            is SettingChange.Level -> {
                if (change.value !in 0..100) return null
                when (change.key) {
                    "by_touch_sensitivity" -> primitive(BeyerProperties.TOUCH, octets(change.value))
                    "by_mimi_intensity" -> primitive(BeyerProperties.RATIO, be16((change.value * MIMI_MAX / 100.0).roundToInt()))
                    else -> null
                }
            }
            else -> null
        }
    }

    private companion object {
        const val MIMI_MAX = 32767 * 0.8
        val SUB_PROPERTIES = mapOf("prompt" to 2, "language" to 3, "brightness" to 7, "color" to 8, "assistant" to 9, "gyro" to 10, "groups" to 11, "sidetone" to 12, "eq" to 13)
        val QUERYABLE = SUB_PROPERTIES.values.toSet()
        val PRESETS = listOf("Original", "Bass boost", "Warm", "Smooth treble", "V-shape", "Speech")
        val LANGUAGES = listOf("by_english", "by_german")
        val BRIGHTNESS = listOf(4095 to "by_high", 1023 to "by_medium", 100 to "by_low")
        val TOUCH_MODELS = setOf(101, 102, 104)
        val PROMPTS = listOf(1 to "by_vp_power", 2 to "by_vp_battery", 4 to "by_vp_bluetooth", 8 to "by_vp_codec", 16 to "by_vp_anc")
    }
}
