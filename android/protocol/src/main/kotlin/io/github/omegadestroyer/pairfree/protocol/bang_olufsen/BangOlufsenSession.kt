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

/** The characteristic aliases and UUIDs of the Play/PortableAudio GATT service (`0xFE89`). */
public object BangOlufsenProperties {
    public val aliases: Map<Int, String> = mapOf(
        BangOlufsenWire.ALIAS_AUDIO_CONTROL to BangOlufsenWire.UUID_AUDIO_CONTROL,
        BangOlufsenWire.ALIAS_BATTERY to BangOlufsenWire.UUID_BATTERY,
        BangOlufsenWire.ALIAS_BATTERY_EXTENDED to BangOlufsenWire.UUID_BATTERY_EXTENDED,
        BangOlufsenWire.ALIAS_VOLUME to BangOlufsenWire.UUID_VOLUME,
        BangOlufsenWire.ALIAS_TONE_TOUCH to BangOlufsenWire.UUID_TONE_TOUCH,
        BangOlufsenWire.ALIAS_POWER to BangOlufsenWire.UUID_POWER,
        BangOlufsenWire.ALIAS_ANC_PRESETS to BangOlufsenWire.UUID_ANC_PRESETS,
        BangOlufsenWire.ALIAS_ACTION_NOTIFY to BangOlufsenWire.UUID_ACTION_NOTIFY,
        BangOlufsenWire.ALIAS_TRUE_WIRELESS to BangOlufsenWire.UUID_TRUE_WIRELESS,
    )
}

/**
 * Beoplay EX (DE10) over the Play/PortableAudio GATT service (`0xFE89`), carried as [GattEnvelope] frames.
 * The protocol and the hardware checks are in `docs/bang_olufsen/PROTOCOL.md`; only the reads and the ANC,
 * transparency and adaptive-ANC writes verified on Beoplay EX are in the allowed list.
 */
public class BangOlufsenSession(public val model: BangOlufsenModel?) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 20L)

    private var noiseMode: String? = null
    private var adaptive: Boolean? = null
    private var readBack = false

    override val groups: List<SettingGroup>
        get() = buildList {
            if (noiseMode != null || adaptive != null) {
                val settings = buildList {
                    noiseMode?.let { add(Setting.Choice(NOISE, it, NOISE_MODES)) }
                    adaptive?.let { add(Setting.Toggle(ADAPTIVE, it)) }
                }
                add(SettingGroup("noise", SettingTab.HOME, settings))
            }
        }

    override fun start(): List<ByteArray> = listOf(
        read(BangOlufsenWire.ALIAS_AUDIO_CONTROL),
        read(BangOlufsenWire.ALIAS_BATTERY),
        read(BangOlufsenWire.ALIAS_BATTERY_EXTENDED),
        read(BangOlufsenWire.ALIAS_VOLUME),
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
            GattEnvelope.WRITE -> out.short == BangOlufsenWire.ALIAS_AUDIO_CONTROL && allowedAudioWrite(out.value)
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
        readBack = true
        return listOf(writeAudio(byteArrayOf(BangOlufsenWire.COMMAND_SELECT_PRESET.toByte(), preset.toByte())))
    }

    override fun change(change: SettingChange): List<ByteArray>? = when (change) {
        is SettingChange.Choice -> if (change.key == NOISE) {
            val preset = presetOf(change.option) ?: return null
            updateNoise(change.option)
            readBack = true
            listOf(writeAudio(byteArrayOf(BangOlufsenWire.COMMAND_SELECT_PRESET.toByte(), preset.toByte())))
        } else {
            null
        }
        is SettingChange.Toggle -> if (change.key == ADAPTIVE) {
            adaptive = change.on
            readBack = true
            val command = if (change.on) BangOlufsenWire.COMMAND_ADAPTIVE_ANC_ON else BangOlufsenWire.COMMAND_ADAPTIVE_ANC_OFF
            listOf(writeAudio(byteArrayOf(command.toByte(), 0)))
        } else {
            null
        }
        else -> null
    }

    override fun takeReadBacks(): List<ByteArray> = if (readBack) {
        readBack = false
        listOf(read(BangOlufsenWire.ALIAS_AUDIO_CONTROL))
    } else {
        emptyList()
    }

    override fun feed(bytes: ByteArray): Fed {
        val incoming = GattEnvelope.parse(bytes) ?: return Fed(false)
        val before = state to groups
        guarded {
            when (incoming.short) {
                BangOlufsenWire.ALIAS_AUDIO_CONTROL -> parseAudioControl(incoming.value)
                BangOlufsenWire.ALIAS_BATTERY -> parseBattery(incoming.value)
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

    private fun read(alias: Int): ByteArray = GattEnvelope.read(alias)

    private fun writeAudio(payload: ByteArray): ByteArray = GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, payload)

    private companion object {
        const val NOISE = "bang_olufsen_noise"
        const val ADAPTIVE = "bang_olufsen_adaptive"
        val NOISE_MODES = listOf("off", "anc", "transparency")
        val READ_ALIASES = setOf(
            BangOlufsenWire.ALIAS_AUDIO_CONTROL,
            BangOlufsenWire.ALIAS_BATTERY,
            BangOlufsenWire.ALIAS_BATTERY_EXTENDED,
            BangOlufsenWire.ALIAS_VOLUME,
            BangOlufsenWire.ALIAS_TONE_TOUCH,
            BangOlufsenWire.ALIAS_POWER,
            BangOlufsenWire.ALIAS_ANC_PRESETS,
            BangOlufsenWire.ALIAS_ACTION_NOTIFY,
            BangOlufsenWire.ALIAS_TRUE_WIRELESS,
        )
    }
}
