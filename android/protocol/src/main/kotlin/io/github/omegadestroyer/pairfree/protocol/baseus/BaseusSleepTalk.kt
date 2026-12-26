package io.github.omegadestroyer.pairfree.protocol.baseus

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
import kotlin.time.Clock
import kotlin.time.TimeSource

/** Sleep SK1 uses CRC-protected 55 AA records over the serial channel. */
public class BaseusSleepTalk(
    private val localClock: () -> Long? = { null },
    private val utcClock: () -> Long = { Clock.System.now().epochSeconds },
    private val elapsedMs: () -> Long = { START.elapsedNow().inWholeMilliseconds },
) : SessionTalk<ByteArray>(), BandEq {
    private val reader = BaseusFrameReader(0x55, 0xaa)
    private var timer: Int? = null
    private var volumeMode: Int? = null
    private var activeEq: Int? = null
    private var alarms: List<SleepAlarm>? = null
    private var expectedCount: Int? = null
    private val received = mutableMapOf<Long, SleepAlarm>()
    private var draft: SleepAlarm? = null
    private var newAlarmId: Long? = null
    private var pending: ByteArray? = null
    private var clockWrite: ByteArray? = null
    private var preview: Preview? = null
    private var lastBatteryPoll: Long = elapsedMs()

    override var state: EarbudState = EarbudState()
        private set
    override val pacing: Pacing = Pacing(gapMs = 120, pollMs = 1_000)

    public val eqAvailable: Boolean get() = activeEq != null
    override val eq: Any? get() = if (eqAvailable) eqReport ?: true else null
    override val eqBandsHz: List<Int> get() = emptyList()
    override val eqRangeDb: Int get() = 0
    override val eqConfirmed: Boolean get() = false
    override val eqReportsCustom: Boolean get() = false
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqPresetNames: List<String> get() = EQ_PRESETS.values.toList()
    override val eqReport: BandEqReport? get() = EQ_PRESETS[activeEq]?.let { BandEqReport(it, null) }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = null

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        if (!eqAvailable || pending != null || preview != null) return null
        val id = EQ_PRESETS.entries.firstOrNull { it.value == name }?.key ?: return null
        return listOf(BaseusWire.alarm(0x12, 2, pa(id)), BaseusWire.alarm(0x12, 1))
    }

    override fun start(): List<ByteArray> = READS.map { BaseusWire.alarm(it, 1) }
    override fun poll(): List<ByteArray> {
        val now = elapsedMs()
        val sound = preview
        if (sound != null && pending == null && now >= sound.endsAt) return stopPreview(sound)
        if (now - lastBatteryPoll < 30_000) return emptyList()
        lastBatteryPoll = now
        return listOf(BaseusWire.alarm(6, 1))
    }

    override fun bytes(message: ByteArray): ByteArray {
        if (message[4].u8() == 0x12 && message[5].u8() == 2) pending = message
        if (message[4].u8() == 1) {
            expectedCount = null
            received.clear()
        }
        return message
    }

    /** The last reply of each kind, for the device report. */
    public val replies: Map<String, ByteArray> get() = kept
    private val kept = linkedMapOf<String, ByteArray>()

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val previous = groups
        val previousEq = eq
        val answers = mutableListOf<Int>()
        for (packet in reader.feed(bytes)) {
            val opcode = packet[4].u8()
            val behavior = packet[5].u8()
            val payload = packet.copyOfRange(6, packet.size - 2)
            // The alarm list (command 1) is the user's schedule: its first four bytes only.
            kept["55 " + opcode.toString(16).padStart(2, '0').uppercase() + " " + behavior] = if (opcode == 1) payload.copyOf(minOf(payload.size, 4)) else payload
            if (behavior == 2 && payload.isNotEmpty()) {
                answers.add(opcode)
                if (pending?.get(4)?.u8() == opcode) {
                    val success = payload[0].u8() == 1
                    if (opcode == 5) {
                        val stopping = pending?.get(7)?.u8() == 0
                        if (stopping && success || !stopping && !success) preview = null
                    }
                    pending = null
                    clockWrite = null
                    if (success && opcode in setOf(2, 4)) closeEditor()
                }
            } else if (behavior == 1) {
                if (opcode == 1) acceptAlarms(payload)
                if (payload.size == 1) readScalar(opcode, payload[0].u8())
            }
        }
        return Fed(before != state || previous != groups || previousEq != eq, answers)
    }

    private fun readScalar(opcode: Int, value: Int) {
        when (opcode) {
            6 -> if (value <= 100) state = state.copy(values = state.values + (Command.BATTERY_LEFT to Value.Number(value)))
            7 -> timer = value
            0x12 -> activeEq = value
            0x13 -> if (value in 1..2) volumeMode = value
        }
    }

    private fun acceptAlarms(payload: ByteArray) {
        val count = payload.firstOrNull()?.u8() ?: return
        val records = mutableListOf<SleepAlarm>()
        var offset = 1
        while (offset < payload.size) {
            if (offset + 2 > payload.size) return
            val size = payload.be16(offset)
            offset += 2
            if (size < 11 || offset + size > payload.size) return
            records += SleepAlarm.read(payload, offset) ?: return
            offset += size
        }
        if (count != expectedCount) received.clear()
        expectedCount = count
        for (alarm in records) received[alarm.id] = alarm
        if (received.size == count) {
            alarms = received.values.sortedWith(compareBy({ it.minutes }, { it.id }))
            received.clear()
            expectedCount = null
        }
    }

    override val groups: List<SettingGroup> get() = buildList {
        val device = buildList {
            timer?.let {
                if (it in 0..TIMER_MAX) add(Setting.Level(TIMER, it, 0, TIMER_MAX, pending == null))
                else add(Setting.Information(TIMER, it.toString()))
            }
            volumeMode?.let { add(Setting.Choice(VOLUME_MODE, MODES[it - 1], MODES)) }
        }
        if (device.isNotEmpty()) add(SettingGroup("connection", SettingTab.DEVICE, device))
        val editing = draft
        if (editing == null) {
            alarms?.let { list ->
                val rows = buildList {
                    add(Setting.Information("baseus_alarm_count", list.size.toString()))
                    for (item in list) {
                        add(Setting.Toggle("$ALARM_SWITCH${item.id}_${item.clockText}", item.enabled, pending == null))
                        if (pending == null) add(Setting.Action("$ALARM_EDIT${item.id}_${item.clockText}"))
                    }
                    if (pending == null) add(Setting.Action("baseus_alarm_new"))
                }
                add(SettingGroup("baseus_alarms", SettingTab.DEVICE, rows))
            }
        } else {
            add(SettingGroup("baseus_alarm_editor", SettingTab.DEVICE, editor(editing)))
        }
    }

    private fun editor(item: SleepAlarm): List<Setting> = buildList {
        add(Setting.Text("baseus_alarm_time", item.clockText, 5))
        add(Setting.Toggle("baseus_alarm_enabled", item.enabled, pending == null))
        for ((i, day) in DAYS.withIndex()) add(Setting.Toggle("baseus_alarm_$day", item.days and (1 shl i) != 0, pending == null))
        add(Setting.Level("baseus_alarm_volume", item.volume, 10, 100, pending == null))
        val snooze = (SNOOZE + item.snooze).distinct().sorted().map(Int::toString)
        add(Setting.Choice("baseus_alarm_snooze", item.snooze.toString(), snooze))
        val soundIds = ringtoneIds()
        if (soundIds.size > 1) add(Setting.Choice("baseus_alarm_sound", item.ringtone.toString(), soundIds.map(Int::toString)))
        if (pending == null && item.ringtone != 0) add(Setting.Action(PREVIEW, preview != null))
        if (pending == null && preview == null) {
            add(Setting.Action("baseus_alarm_save"))
            if (item.id != 0L) add(Setting.Action("baseus_alarm_delete"))
            add(Setting.Action("baseus_alarm_cancel"))
        }
    }

    private fun ringtoneIds(): List<Int> = (RINGTONE_IDS + alarms.orEmpty().map { it.ringtone }).distinct().sorted()

    override fun change(change: SettingChange): List<ByteArray>? {
        if (pending != null) return null
        val key = change.key
        val item = draft
        preview?.let { sound ->
            return if (change is SettingChange.Press && key == PREVIEW) stopPreview(sound) else null
        }
        return when {
            change is SettingChange.Level && key == TIMER && timer in 0..TIMER_MAX && change.value in 0..TIMER_MAX ->
                write(7, pa(change.value), 7)
            change is SettingChange.Choice && key == VOLUME_MODE && volumeMode != null && change.option in MODES ->
                write(0x13, pa(MODES.indexOf(change.option) + 1), 0x13)
            change is SettingChange.Toggle && item == null && key.startsWith(ALARM_SWITCH) -> {
                val alarm = alarmForKey(key.removePrefix(ALARM_SWITCH)) ?: return null
                write(3, alarm.id.be32() + pa(if (change.on) 1 else 0), 1)
            }
            change is SettingChange.Press && item == null -> openEditor(key)
            item != null -> edit(item, change)
            else -> null
        }
    }

    private fun alarmForKey(suffix: String): SleepAlarm? {
        val id = suffix.substringBefore('_').toLongOrNull() ?: return null
        return alarms?.find { it.id == id }
    }

    private fun openEditor(key: String): List<ByteArray>? {
        if (alarms == null) return null
        draft = when {
            key == "baseus_alarm_new" -> SleepAlarm(0, true, ((localClock() ?: utcClock()) % 86400 / 60).toInt(), 0, 0, 60, 0)
            key.startsWith(ALARM_EDIT) -> alarmForKey(key.removePrefix(ALARM_EDIT)) ?: return null
            else -> return null
        }
        return emptyList()
    }

    private fun closeEditor() {
        draft = null
        newAlarmId = null
    }

    private fun edit(item: SleepAlarm, change: SettingChange): List<ByteArray>? {
        when (change) {
            is SettingChange.Press -> when (change.key) {
                PREVIEW -> {
                    if (item.ringtone == 0) return null
                    val sound = Preview(item.ringtone, item.volume, elapsedMs() + PREVIEW_MS)
                    preview = sound
                    return previewPacket(sound, true)
                }
                "baseus_alarm_cancel" -> closeEditor()
                "baseus_alarm_save" -> {
                    val id = if (item.id != 0L) item.id else newAlarmId ?: run {
                        val proposed = utcClock().coerceIn(1, 0xffff_ffffL)
                        val used = alarms.orEmpty().map { it.id }.toSet()
                        generateSequence(proposed) { if (it == 0xffff_ffffL) 1 else it + 1 }.first { it !in used }.also { newAlarmId = it }
                    }
                    val clock = localClock()?.takeIf { it in 1..0xffff_ffffL }?.let { BaseusWire.alarm(0x10, 2, it.be32()) }
                    clockWrite = clock
                    return listOfNotNull(clock) + write(2, item.copy(id = id).payload(), 1)
                }
                "baseus_alarm_delete" -> if (item.id != 0L) return write(4, item.id.be32(), 1) else return null
                else -> return null
            }
            is SettingChange.Toggle -> {
                if (change.key == "baseus_alarm_enabled") draft = item.copy(enabled = change.on)
                else {
                    val bit = DAYS.indexOf(change.key.removePrefix("baseus_alarm_"))
                    if (bit == -1 || !change.key.startsWith("baseus_alarm_")) return null
                    val mask = 1 shl bit
                    draft = item.copy(days = if (change.on) item.days or mask else item.days and mask.inv())
                }
            }
            is SettingChange.Level -> if (change.key == "baseus_alarm_volume" && change.value in 10..100)
                draft = item.copy(volume = change.value) else return null
            is SettingChange.Choice -> {
                val value = change.option.toIntOrNull()
                draft = when {
                    change.key == "baseus_alarm_time" -> item.copy(minutes = parseTime(change.option) ?: return null)
                    change.key == "baseus_alarm_snooze" && (value in SNOOZE || value == item.snooze) -> item.copy(snooze = value!!)
                    change.key == "baseus_alarm_sound" && value in ringtoneIds() -> item.copy(ringtone = value!!)
                    else -> return null
                }
            }
            is SettingChange.Remove, is SettingChange.Preset -> return null
        }
        return emptyList()
    }

    private fun stopPreview(sound: Preview): List<ByteArray> {
        preview = sound.copy(endsAt = elapsedMs() + PREVIEW_MS)
        return previewPacket(sound, false)
    }

    private fun previewPacket(sound: Preview, play: Boolean): List<ByteArray> {
        val message = BaseusWire.alarm(5, 2, pa(sound.ringtone, if (play) 1 else 0, sound.volume))
        pending = message
        return listOf(message)
    }

    private data class Preview(val ringtone: Int, val volume: Int, val endsAt: Long)

    private fun write(id: Int, payload: ByteArray, readback: Int): List<ByteArray> {
        val message = BaseusWire.alarm(id, 2, payload)
        pending = message
        return listOf(message, BaseusWire.alarm(readback, 1))
    }

    override fun replyMs(message: ByteArray): Long =
        if (message[5].u8() == 2 && message[4].u8() != 0x10) 1500 else 0

    override fun answers(sent: ByteArray, got: Any): Boolean = sent[4].u8() == got

    override fun unanswered(sent: ByteArray): Boolean {
        if (pending?.contentEquals(sent) != true) return false
        pending = null
        clockWrite = null
        return true
    }

    override fun allowed(message: ByteArray): Boolean =
        start().any(message::contentEquals) || pending?.contentEquals(message) == true || clockWrite?.contentEquals(message) == true ||
            eqPresetNames.any { eqPresetFrames(it)?.first()?.contentEquals(message) == true }

    private companion object {
        private val START = TimeSource.Monotonic.markNow()
        const val PREVIEW = "baseus_alarm_preview"
        const val PREVIEW_MS = 12_000L
        val EQ_PRESETS = mapOf(0 to "Baseus Classic", 12 to "Human Voice Enhancement", 31 to "Voice of Nature")
        val RINGTONE_IDS = listOf(0, 1, 2, 3)
        const val TIMER = "baseus_auto_power_off_minutes"
        const val TIMER_MAX = 120
        const val VOLUME_MODE = "baseus_sleep_volume"
        const val ALARM_SWITCH = "baseus_alarm_switch_"
        const val ALARM_EDIT = "baseus_alarm_edit_"
        val MODES = listOf("standard", "enhanced")
        val READS = listOf(1, 6, 7, 0x12, 0x13)
        val SNOOZE = listOf(0, 1, 3, 5, 10, 15, 20)
        val DAYS = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")

        fun parseTime(text: String): Int? {
            val parts = text.trim().split(':')
            if (parts.size != 2 || parts[1].length != 2) return null
            val hour = parts[0].toIntOrNull() ?: return null
            val minute = parts[1].toIntOrNull() ?: return null
            return if (hour in 0..23 && minute in 0..59) hour * 60 + minute else null
        }
    }
}

internal fun Long.be32(): ByteArray = ByteArray(4) { i -> (this shr (24 - i * 8)).toByte() }

private data class SleepAlarm(
    val id: Long, val enabled: Boolean, val minutes: Int, val days: Int, val ringtone: Int, val volume: Int, val snooze: Int,
) {
    val clockText: String get() = "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
    fun payload(): ByteArray = id.be32() + pa(if (enabled) 1 else 0) + minutes.be16() + pa(days, ringtone, volume, snooze)

    companion object {
        fun read(bytes: ByteArray, start: Int): SleepAlarm? {
            val id = (0..3).fold(0L) { value, i -> (value shl 8) or bytes[start + i].u8().toLong() }
            val enabled = bytes[start + 4].u8()
            val minutes = bytes.be16(start + 5)
            val days = bytes[start + 7].u8()
            val volume = bytes[start + 9].u8()
            if (id == 0L || enabled !in 0..1 || minutes !in 0..1439 || days > 127 || volume !in 10..100) return null
            return SleepAlarm(id, enabled == 1, minutes, days, bytes[start + 8].u8(), volume, bytes[start + 10].u8())
        }
    }
}
