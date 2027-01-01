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
import kotlin.math.roundToInt

public object BangOlufsenProperties {
    public val aliases: Map<Int, String> = mapOf(
        BangOlufsenWire.ALIAS_AUDIO_CONTROL to BangOlufsenWire.UUID_AUDIO_CONTROL,
        BangOlufsenWire.ALIAS_BATTERY to BangOlufsenWire.UUID_BATTERY,
        BangOlufsenWire.ALIAS_BATTERY_EXTENDED to BangOlufsenWire.UUID_BATTERY_EXTENDED,
        BangOlufsenWire.ALIAS_VOLUME to BangOlufsenWire.UUID_VOLUME,
        BangOlufsenWire.ALIAS_TONE_TOUCH to BangOlufsenWire.UUID_TONE_TOUCH,
        BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION to BangOlufsenWire.UUID_HEADPHONE_FUNCTION,
    )
}

/** Beoplay EX (DE10) over the Play/PortableAudio GATT service (`0xFE89`). */
public class BangOlufsenSession(public val model: BangOlufsenModel?) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 20L)

    private var noiseMode: String? = null
    private var adaptive: Boolean? = null
    private var windNoise: Boolean? = null
    private var gva: ByteArray? = null
    private var volume: Int? = null
    private var toneX: Float? = null
    private var toneY: Float? = null
    private var toneZ: Float? = null
    private var extended: ExtendedBattery? = null
    private val pendingReads = linkedSetOf<Int>()

    private data class ExtendedBattery(val minutesEmpty: Int, val minutesFull: Int, val charging: Boolean, val health: Int)

    override val groups: List<SettingGroup>
        get() = buildList {
            if (noiseMode != null || adaptive != null || windNoise != null) {
                val settings = buildList {
                    noiseMode?.let { add(Setting.Choice(NOISE, it, NOISE_MODES)) }
                    adaptive?.let { add(Setting.Toggle(ADAPTIVE, it)) }
                    windNoise?.let { add(Setting.Toggle(WIND, it)) }
                }
                add(SettingGroup("noise", SettingTab.HOME, settings))
            }
            val sound = buildList {
                volume?.let { add(Setting.Level(VOLUME, it.coerceIn(0, 127), 0, 127)) }
                if (toneX != null && toneY != null && toneZ != null) {
                    add(Setting.Level(TONE_X, (toneX!! * 100f).roundToInt().coerceIn(-100, 100), -100, 100))
                    add(Setting.Level(TONE_Y, (toneY!! * 100f).roundToInt().coerceIn(-100, 100), -100, 100))
                    add(Setting.Level(TONE_Z, (toneZ!! * 100f).roundToInt().coerceIn(0, 100), 0, 100))
                }
            }
            if (sound.isNotEmpty()) add(SettingGroup("bang_olufsen_sound", SettingTab.SOUND, sound))
            extended?.let { e ->
                add(SettingGroup("bang_olufsen_device", SettingTab.DEVICE, listOf(
                    Setting.Information(HEALTH, "${e.health}%"),
                    Setting.Information(REMAINING, minutesText(e.minutesEmpty)),
                    Setting.Information(CHARGING, if (e.charging) "Charging" else "On battery"),
                )))
            }
        }

    override fun start(): List<ByteArray> = listOf(
        read(BangOlufsenWire.ALIAS_AUDIO_CONTROL),
        read(BangOlufsenWire.ALIAS_BATTERY),
        read(BangOlufsenWire.ALIAS_BATTERY_EXTENDED),
        read(BangOlufsenWire.ALIAS_VOLUME),
        read(BangOlufsenWire.ALIAS_TONE_TOUCH),
        read(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION),
    )

    override fun poll(): List<ByteArray> = listOf(read(BangOlufsenWire.ALIAS_BATTERY), read(BangOlufsenWire.ALIAS_AUDIO_CONTROL))

    override fun bytes(message: ByteArray): ByteArray = message

    override fun replyMs(message: ByteArray): Long =
        if (GattEnvelope.out(message)?.operation == GattEnvelope.WRITE) 0 else pacing.replyMs

    override fun answers(sent: ByteArray, got: Any): Boolean = got == GattEnvelope.out(sent)?.short

    override fun allowed(message: ByteArray): Boolean {
        val out = GattEnvelope.out(message) ?: return false
        return when (out.operation) {
            GattEnvelope.READ -> out.value.isEmpty() && out.short in READ_ALIASES
            GattEnvelope.WRITE -> when (out.short) {
                BangOlufsenWire.ALIAS_AUDIO_CONTROL -> allowedAudioWrite(out.value)
                BangOlufsenWire.ALIAS_VOLUME -> out.value.size == 1 && (out.value[0].toInt() and 0xFF) in 0..127
                BangOlufsenWire.ALIAS_TONE_TOUCH -> out.value.size == 6
                BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION -> out.value.size == 4
                else -> false
            }
            else -> false
        }
    }

    private fun allowedAudioWrite(payload: ByteArray): Boolean {
        if (payload.size != 2) return false
        val command = payload[0].toInt() and 0xFF
        val value = payload[1].toInt() and 0xFF
        return when (command) {
            BangOlufsenWire.COMMAND_SELECT_PRESET -> value in 0..2
            BangOlufsenWire.COMMAND_ADAPTIVE_ANC_ON, BangOlufsenWire.COMMAND_ADAPTIVE_ANC_OFF -> value == 0
            else -> false
        }
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE) return null
        val mode = Command.ANC_MODE.labels[value] ?: return null
        val preset = presetOf(mode) ?: return null
        updateNoise(mode)
        pendingReads += BangOlufsenWire.ALIAS_AUDIO_CONTROL
        return listOf(writeAudio(byteArrayOf(BangOlufsenWire.COMMAND_SELECT_PRESET.toByte(), preset.toByte())))
    }

    override fun change(change: SettingChange): List<ByteArray>? = when (change) {
        is SettingChange.Choice -> if (change.key == NOISE) {
            val preset = presetOf(change.option) ?: return null
            updateNoise(change.option)
            pendingReads += BangOlufsenWire.ALIAS_AUDIO_CONTROL
            listOf(writeAudio(byteArrayOf(BangOlufsenWire.COMMAND_SELECT_PRESET.toByte(), preset.toByte())))
        } else null
        is SettingChange.Toggle -> when (change.key) {
            ADAPTIVE -> {
                adaptive = change.on
                pendingReads += BangOlufsenWire.ALIAS_AUDIO_CONTROL
                val cmd = if (change.on) BangOlufsenWire.COMMAND_ADAPTIVE_ANC_ON else BangOlufsenWire.COMMAND_ADAPTIVE_ANC_OFF
                listOf(writeAudio(byteArrayOf(cmd.toByte(), 0)))
            }
            WIND -> {
                windNoise = change.on
                pendingReads += BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION
                listOf(writeHeadphone(change.on))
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
        val out = pendingReads.map(::read)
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
                BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION -> parseHeadphone(incoming.value)
            }
        }
        return Fed(before != (state to groups), answers = listOf(incoming.short))
    }

    private fun parseAudioControl(data: ByteArray) {
        if (data.size < 4) return
        val mode = if (data.size >= 5) {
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
        if (data.size >= 5) adaptive = (data[4].toInt() and 0x80) != 0
    }

    private fun parseBattery(data: ByteArray) {
        if (data.size < 2) return
        val right = data[0].toInt() and 0xFF
        val left = data[1].toInt() and 0xFF
        val values = current.values.toMutableMap()
        if (left in 0..100) values[Command.BATTERY_LEFT] = Value.Number(left)
        if (right in 0..100) values[Command.BATTERY_RIGHT] = Value.Number(right)
        current = current.copy(values = values)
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
        if (data.size != 6) return
        toneX = decodeFraction(data, 0)
        toneY = decodeFraction(data, 2)
        toneZ = decodeFraction(data, 4)
    }

    private fun parseHeadphone(data: ByteArray) {
        if (data.size != 4) return
        gva = data.copyOf()
        windNoise = (data[3].toInt() and 0xFF) == 1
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
        val x = encodeFraction(toneX ?: 0f)
        val y = encodeFraction(toneY ?: 0f)
        val z = encodeFraction(toneZ ?: 0f)
        return GattEnvelope.write(BangOlufsenWire.ALIAS_TONE_TOUCH, x + y + z)
    }

    private fun writeHeadphone(wind: Boolean): ByteArray {
        val base = (gva ?: byteArrayOf(0, 0, 1, 0)).copyOf()
        base[3] = if (wind) 1 else 0
        return GattEnvelope.write(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION, base)
    }

    private fun updateNoise(mode: String) {
        noiseMode = mode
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
        const val VOLUME = "bang_olufsen_volume"
        const val TONE_X = "bang_olufsen_tone_x"
        const val TONE_Y = "bang_olufsen_tone_y"
        const val TONE_Z = "bang_olufsen_tone_z"
        const val HEALTH = "bang_olufsen_battery_health"
        const val REMAINING = "bang_olufsen_battery_remaining"
        const val CHARGING = "bang_olufsen_battery_charging"
        val NOISE_MODES = listOf("off", "anc", "transparency")
        val READ_ALIASES = setOf(
            BangOlufsenWire.ALIAS_AUDIO_CONTROL,
            BangOlufsenWire.ALIAS_BATTERY,
            BangOlufsenWire.ALIAS_BATTERY_EXTENDED,
            BangOlufsenWire.ALIAS_VOLUME,
            BangOlufsenWire.ALIAS_TONE_TOUCH,
            BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION,
        )
    }
}
