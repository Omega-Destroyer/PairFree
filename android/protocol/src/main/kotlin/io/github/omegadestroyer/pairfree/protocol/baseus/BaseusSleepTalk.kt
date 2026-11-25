package io.github.omegadestroyer.pairfree.protocol.baseus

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

/** Sleep SK1 uses CRC-protected 55 AA records over the serial channel. */
public class BaseusSleepTalk : SessionTalk<ByteArray>() {
    private val reader = BaseusFrameReader(0x55, 0xaa)
    private var timer: Int? = null
    private var volumeMode: Int? = null
    private var activeEq: Int? = null
    private var alarmCount: Int? = null

    override var state: EarbudState = EarbudState()
        private set
    override val pacing: Pacing = Pacing(gapMs = 120)

    override fun start(): List<ByteArray> = listOf(1, 6, 7, 0x12, 0x13).map { BaseusWire.alarm(it, 1) }
    override fun poll(): List<ByteArray> = listOf(BaseusWire.alarm(6, 1))
    override fun bytes(message: ByteArray): ByteArray = message

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val previous = groups
        val answers = mutableListOf<Int>()
        for (packet in reader.feed(bytes)) {
            if (packet.size < 9) continue
            val opcode = packet[4].u8()
            val behavior = packet[5].u8()
            if (behavior == 2) {
                answers.add(opcode)
                continue
            }
            if (behavior != 1) continue
            val value = packet[6].u8()
            when (opcode) {
                1 -> alarmCount = value
                6 -> if (value <= 100) state = state.copy(values = state.values + (Command.BATTERY_LEFT to Value.Number(value)))
                7 -> timer = value
                0x12 -> activeEq = value
                0x13 -> if (value in 1..2) volumeMode = value
            }
        }
        return Fed(before != state || previous != groups, answers)
    }

    override val groups: List<SettingGroup> get() = buildList {
        val device = buildList {
            alarmCount?.let { add(Setting.Information("baseus_alarm_count", it.toString())) }
            timer?.let { add(Setting.Information("baseus_auto_power_off_minutes", it.toString())) }
            volumeMode?.let { add(Setting.Choice("baseus_sleep_volume", MODES[it - 1], MODES)) }
        }
        if (device.isNotEmpty()) add(SettingGroup("connection", SettingTab.DEVICE, device))
        activeEq?.let { add(SettingGroup("sound_effects", SettingTab.SOUND, listOf(Setting.Information("baseus_eq_preset", it.toString())))) }
    }

    override fun replyMs(message: ByteArray): Long = if (message[5].u8() == 2) 800 else 0
    override fun answers(sent: ByteArray, got: Any): Boolean = sent[4].u8() == got

    override fun change(change: SettingChange): List<ByteArray>? {
        if (volumeMode == null || change !is SettingChange.Choice || change.key != "baseus_sleep_volume") return null
        val index = MODES.indexOf(change.option)
        if (index < 0) return null
        return listOf(BaseusWire.alarm(0x13, 2, pa(index + 1)), BaseusWire.alarm(0x13, 1))
    }

    override fun allowed(message: ByteArray): Boolean =
        start().any(message::contentEquals) || MODES.any {
            change(SettingChange.Choice("baseus_sleep_volume", it))?.any(message::contentEquals) == true
        }

    private companion object {
        val MODES = listOf("standard", "enhanced")
    }
}
