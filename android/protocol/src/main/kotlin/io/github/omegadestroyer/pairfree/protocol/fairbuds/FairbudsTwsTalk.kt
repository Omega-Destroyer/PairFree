package io.github.omegadestroyer.pairfree.protocol.fairbuds

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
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

/** Fairbuds and Fairbuds hardware revision 1.1, over the QXW characteristic. */
public class FairbudsTwsTalk(private val mtu: Int = 512) : SessionTalk<ByteArray>(), BandEq {
    override var state: EarbudState = EarbudState()
        private set
    /*
     * Firmware 6.5 takes these three, which Fairphone's app has no control for (docs/fairbuds/PROTOCOL.md). It reports none of them back, so a row
     * shows only what was set in this connection.
     */
    private var noiseSet: Int? = null
    private var wearSet: Boolean? = null
    private var finding = false

    override val groups: List<SettingGroup>
        get() = if (!legacy) emptyList() else listOf(
            SettingGroup("noise", SettingTab.HOME, listOf(Setting.Choice(NOISE, noiseSet?.let(NOISE_MODES::get), NOISE_MODES))),
            SettingGroup("touch", SettingTab.CONTROLS, listOf(Setting.Choice(WEAR, wearSet?.let { if (it) "on" else "off" }, listOf("on", "off")))),
            SettingGroup("find", SettingTab.DEVICE, listOf(Setting.Action(FIND, finding))),
        )

    override fun change(change: SettingChange): List<ByteArray>? {
        if (!legacy) return null
        return when {
            change is SettingChange.Choice && change.key == NOISE -> {
                val mode = NOISE_MODES.indexOf(change.option).takeIf { it >= 0 } ?: return null
                noiseSet = mode
                listOf(request(SET_NOISE, mode, type = NOISE_TYPE))
            }
            change is SettingChange.Choice && change.key == WEAR && change.option in setOf("on", "off") -> {
                wearSet = change.option == "on"
                listOf(request(SET_WEAR, if (change.option == "on") 1 else 0))
            }
            change is SettingChange.Press && change.key == FIND -> {
                finding = !finding
                listOf(request(SET_FIND, if (finding) 1 else 0))
            }
            else -> null
        }
    }
    override val pacing: Pacing = Pacing(gapMs = 100)
    private val legacy: Boolean get() = state.firmware?.text == "6.5"
    private val presetIds: Map<String, Int> get() = if (legacy) LEGACY_PRESETS else PRESETS
    private val bandsHz: List<Int> get() = if (legacy) LEGACY_BANDS else BANDS
    override val eqBandsHz: List<Int> get() = bandsHz.takeIf { 6 + it.size * 3 <= mtu - 3 }.orEmpty()
    override val eqRangeDb: Int = 12
    override val eqPresetNames: List<String> get() = presetIds.keys.toList()
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqConfirmed: Boolean get() = false
    override val eqReportsState: Boolean get() = !legacy
    override val eqReportsCustom: Boolean get() = !legacy

    private var preset: Int? = null
    private var custom: List<Int>? = null
    override val eqReport: BandEqReport?
        get() {
            if (legacy) return null
            return when (preset) {
                CUSTOM -> custom?.let { BandEqReport(null, it) }
                null -> null
                else -> PRESETS.entries.firstOrNull { it.value == preset }?.let { BandEqReport(it.key, null) }
            }
        }
    override val eq: Any? get() = eqReport

    override fun start(): List<ByteArray> =
        if (legacy) poll() else listOf(request(INFO), request(INFO, PRESET_TAG), request(INFO, CUSTOM_TAG))
    override fun poll(): List<ByteArray> = listOf(request(INFO))
    override fun bytes(message: ByteArray): ByteArray = message

    override fun allowed(message: ByteArray): Boolean {
        if (!message.hasQxwPrefix() || message.size !in 6..(mtu - 3) || message[5].u8() != message.size - 6) return false
        val command = message[3].u8()
        val type = if (legacy && command == SET_CUSTOM) 3 else if (legacy && command == SET_NOISE) NOISE_TYPE else 1
        if (message[4].u8() != type) return false
        val data = message.copyOfRange(6, message.size)
        return when (command) {
            INFO -> data.isEmpty() || (!legacy && data.size == 1 && data[0].u8() in INFO_TAGS)
            SET_PRESET -> data.size == 1 && (data[0].u8() in presetIds.values || (!legacy && data[0].u8() == CUSTOM))
            SET_CUSTOM -> data.size == bandsHz.size * 3 && bandsHz.indices.all {
                data[3 * it].u8() == it && data[3 * it + 1].u8() in 0..240 && data[3 * it + 2].u8() == Q
            }
            SET_NOISE -> legacy && data.size == 1 && data[0].u8() in NOISE_MODES.indices
            SET_WEAR, SET_FIND -> legacy && data.size == 1 && data[0].u8() in 0..1
            else -> false
        }
    }

    override fun feed(bytes: ByteArray): Fed {
        if (bytes.size >= 10 && bytes[0].u8() == 0x8F && VERSION_MAGIC.indices.all { bytes[it + 1] == VERSION_MAGIC[it] }) {
            val firmware = Value.Text("${bytes[8].u8()}.${bytes[9].u8()}")
            if (state.values[Command.FIRMWARE_VERSION] == firmware) return Fed(false)
            val wasLegacy = legacy
            state = state.copy(values = state.values + (Command.FIRMWARE_VERSION to firmware))
            if (wasLegacy != legacy) {
                preset = null
                custom = null
            }
            return Fed(true)
        }
        // The reply omits the request's length byte. Each notification supplies one complete TLV list.
        if (!bytes.hasQxwPrefix() || bytes.size < 5 || bytes[4].u8() != 2 ||
            bytes[3].u8() !in INFO..INFO_PUSH) return Fed(false)
        val before = state
        val eqBefore = eqReport
        val tags = mutableMapOf<Int, ByteArray>()
        var offset = 5
        while (offset < bytes.size) {
            if (offset + 2 > bytes.size) return Fed(false)
            val end = offset + 2 + bytes[offset + 1].u8()
            if (end > bytes.size) return Fed(false)
            tags[bytes[offset].u8()] = bytes.copyOfRange(offset + 2, end)
            offset = end
        }
        tags[BATTERY_TAG]?.takeIf { it.isNotEmpty() }?.let { data ->
            state = state.copy(values = state.values + mapOf(
                Command.BATTERY_LEFT to Value.Number(data[0].batteryPercent()),
                Command.BATTERY_RIGHT to Value.Number(data.getOrNull(1)?.batteryPercent()),
            ))
        }
        if (!legacy) {
            tags[PRESET_TAG]?.singleOrNull()?.let { preset = it.u8() }
            tags[CUSTOM_TAG]?.takeIf { it.size == BANDS.size * 3 }?.let { data ->
                custom = BANDS.indices.map { (data[it * 3 + 1].u8() - GAIN_OFFSET) / 10 }
            }
        }
        return Fed(before != state || eqBefore != eqReport)
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? =
        presetIds[name]?.let { id ->
            val select = request(SET_PRESET, id)
            if (legacy) listOf(select) else listOf(select, request(INFO, PRESET_TAG))
        }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        if (gains.size != bandsHz.size || eqBandsHz.isEmpty()) return null
        val data = gains.flatMapIndexed { index, gain ->
            listOf(index, gain.coerceIn(-eqRangeDb, eqRangeDb) * 10 + GAIN_OFFSET, Q)
        }.toIntArray()
        if (legacy) return listOf(request(SET_CUSTOM, *data, type = 3))
        return listOf(request(SET_PRESET, CUSTOM), request(SET_CUSTOM, *data), request(INFO, PRESET_TAG), request(INFO, CUSTOM_TAG))
    }

    public companion object {
        public const val SERVICE: String = "0000ff12-0000-1000-8000-00805f9b34fb"
        public const val NOTIFY: String = "0000ff13-0000-1000-8000-00805f9b34fb"
        public const val WRITE: String = "0000ff14-0000-1000-8000-00805f9b34fb"
        public const val VERSION_SERVICE: String = "66666666-6666-6666-6666-666666666666"
        public const val VERSION_CHARACTERISTIC: String = "77777777-7777-7777-7777-777777777777"
        public fun versionRequest(): ByteArray = byteArrayOf(0x8E.toByte()) + VERSION_MAGIC

        private val PREFIX = byteArrayOf(0x51, 0x58, 0x57)
        private val VERSION_MAGIC = byteArrayOf(0x42, 0x45, 0x53, 0x54)
        private const val INFO = 0x27
        private const val INFO_PUSH = 0x28
        private const val SET_PRESET = 0x10
        private const val SET_CUSTOM = 0x20
        private const val SET_WEAR = 0x26
        private const val SET_FIND = 0x2A
        private const val SET_NOISE = 0x2C
        private const val NOISE_TYPE = 2
        private const val NOISE = "fairbuds_noise"
        private const val WEAR = "fairbuds_wear"
        private const val FIND = "fairbuds_find"

        /** The firmware's own numbers, in order: 0 off, 1 transparency, 2 noise cancelling. */
        private val NOISE_MODES = listOf("off", "transparency", "anc")
        private const val BATTERY_TAG = 1
        private const val PRESET_TAG = 4
        private const val CUSTOM_TAG = 21
        private val INFO_TAGS = setOf(BATTERY_TAG, PRESET_TAG, CUSTOM_TAG)
        private const val CUSTOM = 1
        private const val GAIN_OFFSET = 120
        private const val Q = 7
        private val BANDS = listOf(100, 500, 2400, 5400, 12000)
        private val LEGACY_BANDS = listOf(60, 100, 230, 500, 1100, 2400, 5400, 12000)
        private val PRESETS = linkedMapOf("Main" to 0, "Bass Boost" to 2, "Flat" to 3)
        private val LEGACY_PRESETS = linkedMapOf("Main" to 1, "Bass Boost" to 2, "Flat" to 3, "Studio" to 4)

        private fun request(command: Int, vararg data: Int, type: Int = 1): ByteArray =
            PREFIX + byteArrayOf(command.toByte(), type.toByte(), data.size.toByte()) + ByteArray(data.size) { data[it].toByte() }

        private fun ByteArray.hasQxwPrefix(): Boolean = size >= PREFIX.size && PREFIX.indices.all { this[it] == PREFIX[it] }
        private fun Byte.batteryPercent(): Int? = (u8() and 127).takeIf { it <= 100 }
    }
}

internal fun Byte.u8(): Int = toInt() and 0xFF
