package io.github.omegadestroyer.pairfree.protocol.bang_olufsen

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlin.math.PI
import kotlin.math.roundToInt

public object BangOlufsenProperties {
    public fun aliasesFor(model: BangOlufsenModel?): Map<Int, String> {
        val caps = BangOlufsenCapabilities.of(model?.chip)
        return buildMap {
            put(BangOlufsenWire.ALIAS_AUDIO_CONTROL, BangOlufsenWire.UUID_AUDIO_CONTROL)
            put(BangOlufsenWire.ALIAS_BATTERY, if (caps.leftRightBattery) BangOlufsenWire.UUID_BATTERY else BangOlufsenWire.UUID_STANDARD_BATTERY)
            if (caps.batteryExtended) put(BangOlufsenWire.ALIAS_BATTERY_EXTENDED, BangOlufsenWire.UUID_BATTERY_EXTENDED)
            put(BangOlufsenWire.ALIAS_VOLUME, BangOlufsenWire.UUID_VOLUME)
            put(BangOlufsenWire.ALIAS_TONE_TOUCH, BangOlufsenWire.UUID_TONE_TOUCH)
            if (caps.windNoise || caps.automaticStandby) put(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION, BangOlufsenWire.UUID_HEADPHONE_FUNCTION)
        }
    }

    public val aliases: Map<Int, String> get() = aliasesFor(null)

    /** The charging case's standard Battery Service level characteristic. */
    public val caseAliases: Map<Int, String> = mapOf(BangOlufsenWire.ALIAS_BATTERY to BangOlufsenWire.UUID_STANDARD_BATTERY)
}

/** Beoplay EX (DE10) and the other Play-stack models over service `0xFE89`. */
public class BangOlufsenSession(public val model: BangOlufsenModel?) : SessionTalk<ByteArray>() {
    private val caps = BangOlufsenCapabilities.of(model?.chip)
    private val noiseValues: List<Int> = buildList {
        fun modeKey(mode: String): Int? = Command.ANC_MODE.labels.entries.firstOrNull { it.value == mode }?.key
        if (caps.anc || caps.transparency) modeKey("off")?.let(::add)
        if (caps.anc) modeKey("anc")?.let(::add)
        if (caps.transparency) modeKey("transparency")?.let(::add)
    }
    private var current: EarbudState = EarbudState(noiseModeValues = noiseValues)
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 20L)

    private var adaptive: Boolean? = null
    private var windNoise: Boolean? = null
    private var autoStandby: Boolean? = null
    private var gva: ByteArray? = null
    private var volume: Int? = null
    private var toneX: Float? = null
    private var toneY: Float? = null
    private var toneZ: Float? = null
    private var extended: ExtendedBattery? = null
    private val pendingReads = linkedSetOf<Int>()

    private data class ExtendedBattery(val minutesEmpty: Int, val minutesFull: Int, val charging: Boolean, val health: Int)

    private val readAliases: Set<Int>
        get() = buildSet {
            add(BangOlufsenWire.ALIAS_AUDIO_CONTROL)
            add(BangOlufsenWire.ALIAS_BATTERY)
            if (caps.batteryExtended) add(BangOlufsenWire.ALIAS_BATTERY_EXTENDED)
            add(BangOlufsenWire.ALIAS_VOLUME)
            add(BangOlufsenWire.ALIAS_TONE_TOUCH)
            if (caps.windNoise || caps.automaticStandby) add(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION)
        }

    override val groups: List<SettingGroup>
        get() = buildList {
            val settings = buildList {
                if (caps.adaptiveAnc) adaptive?.let { add(Setting.Toggle(ADAPTIVE, it)) }
                if (caps.windNoise) windNoise?.let { add(Setting.Toggle(WIND, it)) }
            }
            if (settings.isNotEmpty()) add(SettingGroup("noise", SettingTab.HOME, settings))
            val sound = buildList {
                volume?.let { add(Setting.Level(VOLUME, it.coerceIn(0, 127), 0, 127)) }
                if (toneX != null && toneY != null && toneZ != null) {
                    add(Setting.Level(TONE_X, (toneX!! * 100f).roundToInt().coerceIn(-100, 100), -100, 100))
                    add(Setting.Level(TONE_Y, (toneY!! * 100f).roundToInt().coerceIn(-100, 100), -100, 100))
                    add(Setting.Level(TONE_Z, (toneZ!! * 100f).roundToInt().coerceIn(0, 100), 0, 100))
                }
            }
            if (sound.isNotEmpty()) add(SettingGroup("bang_olufsen_sound", SettingTab.SOUND, sound))
            val device = buildList {
                if (caps.automaticStandby) autoStandby?.let { add(Setting.Toggle(AUTO_STANDBY, it)) }
                if (caps.batteryExtended) extended?.let { e ->
                    add(Setting.Information(HEALTH, "${e.health}%"))
                    add(Setting.Information(REMAINING, minutesText(e.minutesEmpty)))
                    add(Setting.Information(CHARGING, if (e.charging) "Charging" else "On battery"))
                }
            }
            if (device.isNotEmpty()) add(SettingGroup("bang_olufsen_device", SettingTab.DEVICE, device))
        }

    override fun start(): List<ByteArray> = buildList {
        add(read(BangOlufsenWire.ALIAS_AUDIO_CONTROL))
        add(read(BangOlufsenWire.ALIAS_BATTERY))
        if (caps.batteryExtended) add(read(BangOlufsenWire.ALIAS_BATTERY_EXTENDED))
        add(read(BangOlufsenWire.ALIAS_VOLUME))
        add(read(BangOlufsenWire.ALIAS_TONE_TOUCH))
        if (caps.windNoise || caps.automaticStandby) add(read(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION))
    }

    override fun poll(): List<ByteArray> = listOf(read(BangOlufsenWire.ALIAS_BATTERY), read(BangOlufsenWire.ALIAS_AUDIO_CONTROL))

    override fun bytes(message: ByteArray): ByteArray = message

    override fun replyMs(message: ByteArray): Long =
        if (GattEnvelope.out(message)?.operation == GattEnvelope.WRITE) 0 else pacing.replyMs

    override fun answers(sent: ByteArray, got: Any): Boolean = got == GattEnvelope.out(sent)?.short

    override fun allowed(message: ByteArray): Boolean {
        val out = GattEnvelope.out(message) ?: return false
        return when (out.operation) {
            GattEnvelope.READ -> out.value.isEmpty() && out.short in readAliases
            GattEnvelope.WRITE -> when (out.short) {
                BangOlufsenWire.ALIAS_AUDIO_CONTROL -> allowedAudioWrite(out.value)
                BangOlufsenWire.ALIAS_VOLUME -> out.value.size == 1 && (out.value[0].toInt() and 0xFF) in 0..127
                BangOlufsenWire.ALIAS_TONE_TOUCH -> out.value.size == if (caps.toneTouchV2) 6 else 24
                BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION -> (caps.windNoise || caps.automaticStandby) && out.value.size == 4
                else -> false
            }
            else -> false
        }
    }

    private fun allowedAudioWrite(payload: ByteArray): Boolean {
        if (payload.size != 2) return false
        val command = payload[0].toInt() and 0xFF
        val value = payload[1].toInt() and 0xFF
        return when {
            caps.ancPresets && command == BangOlufsenWire.COMMAND_SELECT_PRESET -> value in 0..2
            caps.adaptiveAnc && command in setOf(BangOlufsenWire.COMMAND_ADAPTIVE_ANC_ON, BangOlufsenWire.COMMAND_ADAPTIVE_ANC_OFF) -> value == 0
            !caps.ancPresets && command in 4..5 -> caps.anc && value == 0
            !caps.ancPresets && command in 6..11 -> caps.transparency && value == 0
            else -> false
        }
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE) return null
        val mode = Command.ANC_MODE.labels[value] ?: return null
        val writes = modeWrites(mode) ?: return null
        updateNoise(mode)
        pendingReads += BangOlufsenWire.ALIAS_AUDIO_CONTROL
        return writes
    }

    override fun change(change: SettingChange): List<ByteArray>? = when (change) {
        is SettingChange.Choice -> if (change.key == NOISE) {
            val writes = modeWrites(change.option) ?: return null
            updateNoise(change.option)
            pendingReads += BangOlufsenWire.ALIAS_AUDIO_CONTROL
            writes
        } else null
        is SettingChange.Toggle -> when (change.key) {
            ADAPTIVE -> if (!caps.adaptiveAnc) null else {
                adaptive = change.on
                pendingReads += BangOlufsenWire.ALIAS_AUDIO_CONTROL
                val cmd = if (change.on) BangOlufsenWire.COMMAND_ADAPTIVE_ANC_ON else BangOlufsenWire.COMMAND_ADAPTIVE_ANC_OFF
                listOf(writeAudio(byteArrayOf(cmd.toByte(), 0)))
            }
            WIND -> if (!caps.windNoise) null else {
                windNoise = change.on
                pendingReads += BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION
                listOf(writeHeadphone(wind = change.on))
            }
            AUTO_STANDBY -> if (!caps.automaticStandby) null else {
                autoStandby = change.on
                pendingReads += BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION
                listOf(writeHeadphone(auto = change.on))
            }
            else -> null
        }
        is SettingChange.Level -> when (change.key) {
            VOLUME -> {
                val value = change.value.coerceIn(0, 127)
                volume = value
                pendingReads += BangOlufsenWire.ALIAS_VOLUME
                listOf(GattEnvelope.write(BangOlufsenWire.ALIAS_VOLUME, byteArrayOf(value.toByte())))
            }
            TONE_X -> {
                toneX = change.value.coerceIn(-100, 100) / 100f
                pendingReads += BangOlufsenWire.ALIAS_TONE_TOUCH
                listOf(writeTone())
            }
            TONE_Y -> {
                toneY = change.value.coerceIn(-100, 100) / 100f
                pendingReads += BangOlufsenWire.ALIAS_TONE_TOUCH
                listOf(writeTone())
            }
            TONE_Z -> {
                toneZ = change.value.coerceIn(0, 100) / 100f
                pendingReads += BangOlufsenWire.ALIAS_TONE_TOUCH
                listOf(writeTone())
            }
            else -> null
        }
        else -> null
    }

    override fun takeReadBacks(): List<ByteArray> {
        if (pendingReads.isEmpty()) return emptyList()
        val out = pendingReads.filter { it in readAliases }.map(::read)
        pendingReads.clear()
        return out
    }

    override fun feed(bytes: ByteArray): Fed {
        val incoming = GattEnvelope.parse(bytes) ?: return Fed(false)
        val before = state to groups
        guarded {
            when (incoming.short) {
                BangOlufsenWire.ALIAS_AUDIO_CONTROL -> parseAudioControl(incoming.value)
                BangOlufsenWire.ALIAS_BATTERY -> parseBattery(incoming.value)
                BangOlufsenWire.ALIAS_BATTERY_EXTENDED -> parseExtended(incoming.value)
                BangOlufsenWire.ALIAS_VOLUME -> parseVolume(incoming.value)
                BangOlufsenWire.ALIAS_TONE_TOUCH -> parseTone(incoming.value)
                BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION -> if (caps.windNoise || caps.automaticStandby) parseHeadphone(incoming.value)
            }
        }
        return Fed(before != (state to groups), answers = listOf(incoming.short))
    }

    private fun parseAudioControl(data: ByteArray) {
        if (data.size < 3) return
        val mode = if (caps.ancPresets && data.size >= 5) {
            when ((data[4].toInt() and 0x38) ushr 3) {
                0 -> "anc"
                1 -> "transparency"
                2 -> "off"
                else -> null
            }
        } else {
            when (data[2].toInt() and 0xFF) {
                0 -> "off"
                1 -> "anc"
                in 2..7 -> "transparency"
                else -> null
            }
        }
        mode?.let(::updateNoise)
        if (caps.adaptiveAnc && data.size >= 5) adaptive = (data[4].toInt() and 0x80) != 0
    }

    private fun parseBattery(data: ByteArray) {
        when {
            data.size == 1 -> {
                val value = data[0].toInt() and 0xFF
                if (value in 0..100) {
                    current = current.copy(values = current.values + mapOf(
                        Command.BATTERY_LEFT to Value.Number(value),
                        Command.BATTERY_RIGHT to Value.Number(value),
                    ))
                }
            }
            data.size >= 2 -> {
                val right = data[0].toInt() and 0xFF
                val left = data[1].toInt() and 0xFF
                val values = current.values.toMutableMap()
                if (left in 0..100) values[Command.BATTERY_LEFT] = Value.Number(left)
                if (right in 0..100) values[Command.BATTERY_RIGHT] = Value.Number(right)
                current = current.copy(values = values)
            }
        }
    }

    private fun parseExtended(data: ByteArray) {
        if (data.size < 6) return
        extended = ExtendedBattery(
            minutesEmpty = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF),
            minutesFull = ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF),
            charging = (data[4].toInt() and 0xFF) == 1,
            health = data[5].toInt() and 0xFF,
        )
    }

    private fun parseVolume(data: ByteArray) {
        if (data.isEmpty()) return
        val value = data[0].toInt() and 0xFF
        if (value in 0..127) volume = value
    }

    private fun parseTone(data: ByteArray) {
        if (data.size == 6) {
            toneX = decodeFraction(data, 0).coerceIn(-1f, 1f)
            toneY = decodeFraction(data, 2).coerceIn(-1f, 1f)
            toneZ = decodeFraction(data, 4).coerceIn(0f, 1f)
        } else if (data.size == 24) {
            toneX = estimateInputFromG1(decodeFraction(data, 2), decodeFraction(data, 4)).coerceIn(-1f, 1f)
            toneY = estimateInputFromG1(decodeFraction(data, 6), decodeFraction(data, 8)).coerceIn(-1f, 1f)
            toneZ = (2f * decodeFraction(data, 10)).coerceIn(0f, 1f)
        }
    }

    private fun parseHeadphone(data: ByteArray) {
        if (data.size != 4) return
        gva = data.copyOf()
        windNoise = (data[3].toInt() and 0xFF) == 1
        autoStandby = (data[2].toInt() and 0xFF) != 0
    }

    private fun decodeFraction(data: ByteArray, offset: Int): Float {
        var value = 0f
        for (i in 0..1) {
            val byte = data[offset + i].toInt() and 0xFF
            for (j in 0..7) {
                val bitIndex = 8 * i + j
                val weight = if (bitIndex == 0) -1f else (1.0 / (1L shl bitIndex)).toFloat()
                if ((byte shr (7 - j)) and 1 == 1) value += weight
            }
        }
        return value
    }

    private fun encodeFraction(value: Float): ByteArray {
        val short = (if (value > 0f) value * 32767f else value * 32768f).toInt()
        return byteArrayOf((short shr 8).toByte(), short.toByte())
    }

    private fun writeTone(): ByteArray {
        val x = toneX ?: 0f
        val y = toneY ?: 0f
        val z = toneZ ?: 0f
        return if (caps.toneTouchV2) {
            GattEnvelope.write(BangOlufsenWire.ALIAS_TONE_TOUCH, encodeFraction(x) + encodeFraction(y) + encodeFraction(z))
        } else {
            val b = ByteArray(24)
            b[0] = 0
            b[1] = 0 // Enabled = true
            fractionalDataFromFloat(evaluateGainFunction(x), 2).copyInto(b, 2)
            fractionalDataFromFloat(evaluateGainFunction(-x), 2).copyInto(b, 4)
            fractionalDataFromFloat(evaluateGainFunction(y), 2).copyInto(b, 6)
            fractionalDataFromFloat(evaluateGainFunction(-y), 2).copyInto(b, 8)
            fractionalDataFromFloat(0.5f * z, 2).copyInto(b, 10)
            val k5 = 1500f * z + 250f
            val k6 = -100f * z + 250f
            fractionalDataFromFloat(evaluateKWithF(k5, 44100f), 3).copyInto(b, 12)
            fractionalDataFromFloat(evaluateKWithF(k5, 48000f), 3).copyInto(b, 15)
            fractionalDataFromFloat(evaluateKWithF(k6, 44100f), 3).copyInto(b, 18)
            fractionalDataFromFloat(evaluateKWithF(k6, 48000f), 3).copyInto(b, 21)
            GattEnvelope.write(BangOlufsenWire.ALIAS_TONE_TOUCH, b)
        }
    }

    private fun evaluateGainFunction(value: Float): Float {
        val x = value.coerceIn(-1f, 1f)
        return (0.03782749 * x * x * x + 0.49848716 * x * x + 0.46209961 * x - 0.00193403).toFloat()
    }

    private fun evaluateKWithF(cutoff: Float, sampleRate: Float): Float {
        val t = PI * cutoff / sampleRate
        return ((t - 1.0) / (t + 1.0)).toFloat()
    }

    private fun estimateInputFromG1(g1: Float, g2: Float): Float {
        var result = 0f
        var best = 1000f
        for (i in 0 until 1000) {
            val candidate = i * 2f / 1000f - 1f
            val e1 = evaluateGainFunction(candidate)
            val e2 = evaluateGainFunction(-candidate)
            val d1 = e1 - g1
            val d2 = e2 - g2
            val error = d1 * d1 + d2 * d2
            if (error < best) { result = candidate; best = error }
        }
        return result
    }

    private fun fractionalDataFromFloat(value: Float, precision: Int): ByteArray {
        val v = value.coerceIn(-1f, 1f)
        var bits = 0L
        var remaining = v
        for (i in 0 until precision) {
            for (j in 0 until 8) {
                val bitIndex = 8 * i + j
                if (bitIndex == 0 && remaining < 0f) {
                    bits = bits or 0x80000000L
                    remaining += 1f
                    continue
                }
                val weight = (1.0 / (1L shl bitIndex)).toFloat()
                if (remaining >= weight) {
                    bits = bits or (0x80000000L ushr bitIndex)
                    remaining -= weight
                }
            }
        }
        return ByteArray(precision) { k -> ((bits shr ((3 - k) * 8)) and 0xFF).toByte() }
    }

    private fun writeHeadphone(wind: Boolean? = null, auto: Boolean? = null): ByteArray {
        val base = (gva ?: byteArrayOf(0, 0, 1, 0)).copyOf()
        if (wind != null) base[3] = if (wind) 1 else 0
        if (auto != null) base[2] = if (auto) 1 else 0
        gva = base
        return GattEnvelope.write(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION, base)
    }

    private fun modeWrites(mode: String): List<ByteArray>? {
        if (caps.ancPresets) {
            val preset = presetOf(mode) ?: return null
            return listOf(writeAudio(byteArrayOf(BangOlufsenWire.COMMAND_SELECT_PRESET.toByte(), preset.toByte())))
        }
        return when (mode) {
            "transparency" -> listOf(writeAudio(byteArrayOf(5, 0)), writeAudio(byteArrayOf(11, 0)))
            "anc" -> listOf(writeAudio(byteArrayOf(6, 0)), writeAudio(byteArrayOf(5, 0)))
            "off" -> listOf(writeAudio(byteArrayOf(6, 0)), writeAudio(byteArrayOf(4, 0)))
            else -> null
        }
    }

    private fun updateNoise(mode: String) {
        Command.ANC_MODE.labels.entries.firstOrNull { it.value == mode }?.let { label ->
            current = current.copy(values = current.values + (Command.ANC_MODE to Value.Number(label.key)))
        }
    }

    private fun presetOf(mode: String): Int? = when (mode) {
        "anc" -> 0
        "transparency" -> 1
        "off" -> 2
        else -> null
    }

    private fun minutesText(minutes: Int): String = when {
        minutes <= 0 -> "—"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }

    private fun read(alias: Int): ByteArray = GattEnvelope.read(alias)

    private fun writeAudio(payload: ByteArray): ByteArray = GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, payload)

    private companion object {
        const val NOISE = "bang_olufsen_noise"
        const val ADAPTIVE = "bang_olufsen_adaptive"
        const val WIND = "bang_olufsen_wind_noise"
        const val AUTO_STANDBY = "bang_olufsen_auto_standby"
        const val VOLUME = "bang_olufsen_volume"
        const val TONE_X = "bang_olufsen_tone_x"
        const val TONE_Y = "bang_olufsen_tone_y"
        const val TONE_Z = "bang_olufsen_tone_z"
        const val HEALTH = "bang_olufsen_battery_health"
        const val REMAINING = "bang_olufsen_battery_remaining"
        const val CHARGING = "bang_olufsen_battery_charging"
    }
}
