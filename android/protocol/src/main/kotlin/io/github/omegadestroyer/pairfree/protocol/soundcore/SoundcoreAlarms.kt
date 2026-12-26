package io.github.omegadestroyer.pairfree.protocol.soundcore

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/**
 * The alarms of the Sleep A20 (A6611), the Sleep A30 (D1301) and the Sleep Earbuds 4 and 4 Pro (D1302, D1303: their sleep cycles each make one alarm of the same
 * record, `D1303AnalysisService.r0`, `D1303AlarmSettingActivity` over `A6611AlarmPopupVM`; the cycles' bedtime, duration and reminder are kept on the phone), read from Soundcore 5.0.35 (docs/soundcore/PROTOCOL.md, Sleep alarms); not tried on earbuds.
 *
 * `14 01` answers with one record per alarm, back to back: the slot (0 to 4), 1 when on, the minutes since midnight (two bytes, little-endian),
 * the days (bit 7 Sunday down to bit 1 Saturday), the wake-up tune, the volume and, on the A30, the snooze minutes (the A20's records are seven
 * bytes: `Cmm2BtAnalysisRDService.r0`, `D1301AnalysisService.r0`). `14 81` writes one alarm as eight bytes (`CmmBtCmdService.m3`: the A20 sends
 * a snooze of 0) and `14 82` deletes the slot named by its one byte. The A30's record, with OpenSCQ30's captured write, is in `OpenSCQ30`'s d1301 module.
 *
 * The screens edit a copy: the user changes the time, the days and the rest, then saves it (or cancels), as the Soundcore app's alarm sheet does.
 * The earbuds' clock is the one the Soundcore app sets; PairFree does not set it.
 */
public class SoundcoreAlarms(private val model: String) {
    /** One alarm as the earbuds hold it. [snooze] is null when the model's record has none (the A20). */
    internal data class Alarm(val id: Int, val on: Boolean, val minutes: Int, val days: Int, val tune: Int, val volume: Int, val snooze: Int?) {
        val clock: String get() = "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"

        fun body(): ByteArray = byteArrayOf(id.toByte(), if (on) 1 else 0, minutes.toByte(), (minutes shr 8).toByte(), days.toByte(), tune.toByte(), volume.toByte(), (snooze ?: 0).toByte())
    }

    private val recordSize: Int = if (model == A20) 7 else 8
    private var alarms: List<Alarm>? = null
    private var draft: Alarm? = null

    private val tunes: List<String> = if (model == A20) A20_TUNES else A30_TUNES
    private val hasVolume: Boolean = model != A20
    private val max: Int = if (model in CYCLE_MODELS) CYCLE_MAX else MAX

    /** Reads the earbuds' list. An empty body is an empty list. Returns true when the list changed. */
    public fun receive(body: ByteArray): Boolean {
        if (body.size % recordSize != 0) return false
        val list = (0 until body.size / recordSize).map { i ->
            val at = i * recordSize
            Alarm(
                id = body.u8(at), on = body.u8(at + 1) == 1, minutes = body.u8(at + 2) or (body.u8(at + 3) shl 8),
                days = body.u8(at + 4), tune = body.u8(at + 5), volume = body.u8(at + 6), snooze = if (recordSize > 7) body.u8(at + 7) else null,
            )
        }.sortedBy { it.id }
        val changed = list != alarms
        alarms = list
        return changed
    }

    /** The alarm list, or the sheet for the one being edited. Null until the earbuds have answered. */
    public fun groups(): List<SettingGroup> {
        val list = alarms ?: return emptyList()
        val editing = draft
        if (editing != null) return listOf(SettingGroup(EDITOR, SettingTab.DEVICE, editor(editing)))
        val rows = buildList {
            add(Setting.Information(COUNT, list.size.toString()))
            for (item in list) {
                add(Setting.Toggle("$SWITCH${item.id}_${item.clock}", item.on))
                add(Setting.Action("$EDIT${item.id}_${item.clock}"))
            }
            if (list.size < max) add(Setting.Action(NEW))
        }
        return listOf(SettingGroup(GROUP, SettingTab.DEVICE, rows))
    }

    private fun editor(item: Alarm): List<Setting> = buildList {
        add(Setting.Text(TIME, item.clock, 5))
        add(Setting.Toggle(ENABLED, item.on))
        for ((i, day) in DAYS.withIndex()) add(Setting.Toggle("$DAY$day", item.days and (128 shr i) != 0))
        add(Setting.Choice(TUNE, tunes.getOrNull(item.tune), tunes))
        if (hasVolume) add(Setting.Level(VOLUME, item.volume.coerceIn(0, 100), 0, 100))
        item.snooze?.let { s -> add(Setting.Choice(SNOOZE, s.toString(), (SNOOZE_MINUTES + s).distinct().sorted().map(Int::toString))) }
        add(Setting.Action(SAVE))
        if (item.id in (alarms.orEmpty().map { it.id })) add(Setting.Action(DELETE))
        add(Setting.Action(CANCEL))
    }

    /** The packets for a change, or null when the key is not an alarm's (or the change does not fit). */
    public fun change(change: SettingChange): List<SoundcorePacket>? {
        val list = alarms ?: return null
        val key = change.key
        val item = draft
        if (item == null) {
            return when {
                change is SettingChange.Toggle && key.startsWith(SWITCH) -> {
                    val alarm = list.firstOrNull { it.id == key.removePrefix(SWITCH).substringBefore('_').toIntOrNull() } ?: return null
                    alarms = list.map { if (it.id == alarm.id) it.copy(on = change.on) else it }
                    listOf(SoundcorePacket(SoundcoreCommand.SET_SLEEP_ALARM, alarm.copy(on = change.on).body()))
                }
                change is SettingChange.Press && key == NEW -> {
                    val slot = (0 until max).firstOrNull { s -> list.none { it.id == s } } ?: return null
                    draft = Alarm(slot, true, 7 * 60, 0, 0, if (hasVolume) DEFAULT_VOLUME else 0, if (hasVolume) DEFAULT_SNOOZE else null)
                    emptyList()
                }
                change is SettingChange.Press && key.startsWith(EDIT) -> {
                    draft = list.firstOrNull { it.id == key.removePrefix(EDIT).substringBefore('_').toIntOrNull() } ?: return null
                    emptyList()
                }
                else -> null
            }
        }
        return when (change) {
            is SettingChange.Press -> when (key) {
                CANCEL -> close()
                SAVE -> {
                    val body = item.body()
                    alarms = (list.filter { it.id != item.id } + item).sortedBy { it.id }
                    close()
                    listOf(SoundcorePacket(SoundcoreCommand.SET_SLEEP_ALARM, body))
                }
                DELETE -> {
                    if (list.none { it.id == item.id }) return null
                    alarms = list.filter { it.id != item.id }
                    close()
                    listOf(SoundcorePacket(SoundcoreCommand.DELETE_SLEEP_ALARM, byteArrayOf(item.id.toByte())))
                }
                else -> null
            }
            is SettingChange.Toggle -> {
                draft = when {
                    key == ENABLED -> item.copy(on = change.on)
                    key.startsWith(DAY) -> {
                        val bit = DAYS.indexOf(key.removePrefix(DAY)).takeIf { it >= 0 }?.let { 128 shr it } ?: return null
                        item.copy(days = if (change.on) item.days or bit else item.days and bit.inv())
                    }
                    else -> return null
                }
                emptyList()
            }
            is SettingChange.Level -> {
                if (key != VOLUME || !hasVolume || change.value !in 0..100) return null
                draft = item.copy(volume = change.value)
                emptyList()
            }
            is SettingChange.Choice -> {
                draft = when {
                    key == TIME -> item.copy(minutes = parseTime(change.option) ?: return null)
                    key == TUNE -> item.copy(tune = tunes.indexOf(change.option).takeIf { it >= 0 } ?: return null)
                    key == SNOOZE && item.snooze != null -> item.copy(snooze = change.option.toIntOrNull()?.takeIf { it in 0..255 } ?: return null)
                    else -> return null
                }
                emptyList()
            }
            is SettingChange.Remove, is SettingChange.Preset -> null
        }
    }

    private fun close(): List<SoundcorePacket>? {
        draft = null
        return emptyList()
    }

    public companion object {
        public const val FEATURE: String = "sleep_alarms"
        public const val GROUP: String = "sc_alarms"
        public const val EDITOR: String = "sc_alarm_editor"
        public const val COUNT: String = "sc_alarm_count"
        public const val SWITCH: String = "sc_alarm_switch_"
        public const val EDIT: String = "sc_alarm_edit_"
        public const val NEW: String = "sc_alarm_new"
        public const val SAVE: String = "sc_alarm_save"
        public const val CANCEL: String = "sc_alarm_cancel"
        public const val DELETE: String = "sc_alarm_delete"
        public const val TIME: String = "sc_alarm_time"
        public const val ENABLED: String = "sc_alarm_enabled"
        public const val DAY: String = "sc_alarm_"
        public const val TUNE: String = "sc_alarm_tune"
        public const val VOLUME: String = "sc_alarm_volume"
        public const val SNOOZE: String = "sc_alarm_snooze"

        private const val A20 = "A6611"
        private const val MAX = 5
        /** The Sleep Earbuds 4 and 4 Pro keep up to seven sleep cycles, each with its alarm (`d130203_wakeupalarm_upto7cycles`). */
        private const val CYCLE_MAX = 7
        private val CYCLE_MODELS = setOf("D1302", "D1303")
        private const val DEFAULT_VOLUME = 50
        private const val DEFAULT_SNOOZE = 10
        /** The snooze dialogs (`D1301SnoozeTimeSettingDialog`, `D1303SnoozeTimeSettingDialog`): off, 5 or 10 minutes. */
        private val SNOOZE_MINUTES = listOf(0, 5, 10)
        /** Bit 7 is Sunday, bit 1 Saturday (the app's `Repeat`, OpenSCQ30's `AlarmRepeat`). */
        private val DAYS = listOf("sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday")
        private val A20_TUNES = listOf("serenity", "spring_rain", "explore", "puppy")
        private val A30_TUNES = listOf("nature", "glow", "rhythm", "bloom")

        private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF

        /** "7:30" or "07:30" as minutes since midnight, or null. */
        internal fun parseTime(text: String): Int? {
            val parts = text.trim().split(':')
            if (parts.size != 2 || parts[1].length != 2) return null
            val hour = parts[0].toIntOrNull() ?: return null
            val minute = parts[1].toIntOrNull() ?: return null
            return if (hour in 0..23 && minute in 0..59) hour * 60 + minute else null
        }
    }
}
