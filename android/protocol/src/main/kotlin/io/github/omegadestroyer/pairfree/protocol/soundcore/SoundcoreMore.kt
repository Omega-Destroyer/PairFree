package io.github.omegadestroyer.pairfree.protocol.soundcore

import io.github.omegadestroyer.pairfree.protocol.PowerActions
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/**
 * Settings the Soundcore app's screens hold that the shared rows have no place for, read from Soundcore 5.0.35 (docs/soundcore/PROTOCOL.md, sections 11 and 15);
 * none was recorded on earbuds.
 *
 * * the V20i's colourful lights (`A3876LightEffectActivity`): switch `0E 87`, brightness `0E 82` (1 to 10), mode `0E 86` (light on, breathing, flash, music
 *   follows), the minutes before they turn themselves off `0E 84` (a wheel of 1 to 120) and the colour `0E 85` (red, green and blue, one byte each); the state
 *   holds all seven bytes in this order. In music mode the app locks brightness and colour, so PairFree sends neither then;
 * * the P40i and P41i's immersive experience (`HomeImmersiveItemBinder`): `12 81` with 0 off, 1 game or 2 movie; the state byte holds the status in its high
 *   four bits and the last mode in its low four (`A3955AnalysisService`);
 * * the Motion+'s auto power-off duration (`A3116APActivity`): `01 83` with 1 for 5 minutes, 2 for 10, 3 for 30 and 4 for 60;
 * * the Motion+'s power off (OpenSCQ30 `a3116_power_off`): `01 85` with no body, a confirmed action in the Power group.
 */
internal object SoundcoreMore {
    const val LIGHTS_GROUP: String = "sc_v20_lights"
    const val LIGHT: String = "sc_v20_light"
    const val LIGHT_MODE: String = "sc_v20_light_mode"
    const val LIGHT_BRIGHTNESS: String = "sc_v20_light_brightness"
    const val LIGHT_TIME: String = "sc_v20_light_time"
    const val LIGHT_COLOUR: String = "sc_v20_light_colour"
    const val IMMERSIVE: String = "sc_immersive"
    const val POWER_OFF_MINUTES: String = "sc_auto_power_off_minutes"
    const val POWER_OFF: String = "sc_power_off"

    private const val LIGHT_FIELD = "colorful_lights"
    private const val MUSIC_MODE = 3
    private const val IMMERSIVE_FIELD = "immersive_experience"
    private const val POWER_OFF_FIELD = "auto_power_off_duration"
    private const val POWER_OFF_FEATURE = "a3116_auto_power_off"
    private const val POWER_OFF_ACTION_FEATURE = "a3116_power_off"

    val LIGHT_MODES: List<String> = listOf("on", "breathing", "flash", "music")
    val IMMERSIVE_MODES: List<String> = listOf("off", "game", "movie")
    val POWER_OFF_OPTIONS: List<String> = listOf("5", "10", "30", "60")

    /** What a change sends and the state it leaves on screen until the earbuds report. */
    class Change(val packets: List<SoundcorePacket>, val state: SoundcoreState)

    fun lights(s: SoundcoreState): List<Setting> {
        val b = s.field(LIGHT_FIELD)?.takeIf { it.size == 7 } ?: return emptyList()
        val mode = b.u8(3).coerceIn(0, MUSIC_MODE)
        val colour = "#" + (4..6).joinToString("") { b.u8(it).toString(16).padStart(2, '0').uppercase() }
        return listOf(
            Setting.Toggle(LIGHT, b.u8(0) == 1),
            Setting.Choice(LIGHT_MODE, LIGHT_MODES[mode], LIGHT_MODES),
            Setting.Level(LIGHT_BRIGHTNESS, b.u8(1).coerceIn(1, 10), 1, 10, enabled = mode != MUSIC_MODE),
            Setting.Level(LIGHT_TIME, b.u8(2).coerceIn(1, 120), 1, 120),
            Setting.Text(LIGHT_COLOUR, colour, 7),
        )
    }

    fun immersive(s: SoundcoreState): Setting? {
        if (!s.layout.has(IMMERSIVE_FIELD)) return null
        val status = ((s.byte(IMMERSIVE_FIELD) ?: return null) shr 4) and 0x0F
        return Setting.Choice(IMMERSIVE, IMMERSIVE_MODES[status.takeIf { it in IMMERSIVE_MODES.indices } ?: 0], IMMERSIVE_MODES)
    }

    fun powerOff(s: SoundcoreState): Setting? {
        if (POWER_OFF_FEATURE !in s.layout.features) return null
        val v = s.byte(POWER_OFF_FIELD) ?: return null
        return Setting.Choice(POWER_OFF_MINUTES, POWER_OFF_OPTIONS[(v - 1).takeIf { it in POWER_OFF_OPTIONS.indices } ?: 0], POWER_OFF_OPTIONS)
    }

    /** The rows that go with the plain switches on the Device tab. */
    fun deviceRows(s: SoundcoreState): List<Setting> = listOfNotNull(immersive(s), powerOff(s))

    /** The Motion+'s Power group on the Device tab: a confirmed action that turns the speaker off. */
    fun powerGroup(s: SoundcoreState): SettingGroup? =
        if (POWER_OFF_ACTION_FEATURE in s.layout.features) SettingGroup(PowerActions.GROUP, SettingTab.DEVICE, listOf(Setting.Action(POWER_OFF))) else null

    fun change(s: SoundcoreState, change: SettingChange): Change? = lightsChange(s, change) ?: immersiveChange(s, change) ?: powerOffChange(s, change) ?: powerOffActionChange(s, change)

    private fun lightsChange(s: SoundcoreState, change: SettingChange): Change? {
        if (!change.key.startsWith("sc_v20_light")) return null
        val b = s.field(LIGHT_FIELD)?.takeIf { it.size == 7 }?.copyOf() ?: return null
        val music = b.u8(3) == MUSIC_MODE
        val command: Int
        val body: ByteArray
        when {
            change is SettingChange.Toggle && change.key == LIGHT -> {
                b[0] = if (change.on) 1 else 0
                command = SoundcoreCommand.A3876_LIGHT_SWITCH
                body = byteArrayOf(b[0])
            }
            change is SettingChange.Choice && change.key == LIGHT_MODE -> {
                val mode = LIGHT_MODES.indexOf(change.option).takeIf { it >= 0 } ?: return null
                b[3] = mode.toByte()
                command = SoundcoreCommand.A3876_LIGHT_MODE
                body = byteArrayOf(b[3])
            }
            change is SettingChange.Level && change.key == LIGHT_BRIGHTNESS -> {
                if (music || change.value !in 1..10) return null
                b[1] = change.value.toByte()
                command = SoundcoreCommand.A3876_LIGHT_BRIGHTNESS
                body = byteArrayOf(b[1])
            }
            change is SettingChange.Level && change.key == LIGHT_TIME -> {
                if (change.value !in 1..120) return null
                b[2] = change.value.toByte()
                command = SoundcoreCommand.A3876_LIGHT_TIME
                body = byteArrayOf(b[2])
            }
            change is SettingChange.Choice && change.key == LIGHT_COLOUR -> {
                if (music) return null
                val rgb = parseColour(change.option) ?: return null
                for (i in 0..2) b[4 + i] = rgb[i]
                command = SoundcoreCommand.A3876_LIGHT_COLOUR
                body = rgb
            }
            else -> return null
        }
        return Change(listOf(SoundcorePacket(command, body)), s.with(LIGHT_FIELD, b))
    }

    /** "#00CBEB" or "00cbeb" as red, green and blue, or null. */
    internal fun parseColour(text: String): ByteArray? {
        val hex = text.trim().removePrefix("#")
        if (hex.length != 6 || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return ByteArray(3) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun immersiveChange(s: SoundcoreState, change: SettingChange): Change? {
        if (change !is SettingChange.Choice || change.key != IMMERSIVE || immersive(s) == null) return null
        val status = IMMERSIVE_MODES.indexOf(change.option).takeIf { it >= 0 } ?: return null
        val held = s.byte(IMMERSIVE_FIELD) ?: return null
        // The low four bits remember the last mode that was on, so turning it off keeps it.
        val last = if (status != 0) status else held and 0x0F
        return Change(listOf(SoundcorePacket(SoundcoreCommand.IMMERSIVE_EXPERIENCE, byteArrayOf(status.toByte()))), s.with(IMMERSIVE_FIELD, byteArrayOf(((status shl 4) or last).toByte())))
    }

    private fun powerOffChange(s: SoundcoreState, change: SettingChange): Change? {
        if (change !is SettingChange.Choice || change.key != POWER_OFF_MINUTES || powerOff(s) == null) return null
        val v = POWER_OFF_OPTIONS.indexOf(change.option).takeIf { it >= 0 }?.plus(1) ?: return null
        return Change(listOf(SoundcorePacket(SoundcoreCommand.A3116_AUTO_POWER_OFF, byteArrayOf(v.toByte()))), s.with(POWER_OFF_FIELD, byteArrayOf(v.toByte())))
    }

    private fun powerOffActionChange(s: SoundcoreState, change: SettingChange): Change? {
        if (change !is SettingChange.Press || change.key != POWER_OFF || POWER_OFF_ACTION_FEATURE !in s.layout.features) return null
        return Change(listOf(SoundcorePacket(SoundcoreCommand.A3116_POWER_OFF, ByteArray(0))), s)
    }

    private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF
}

/**
 * The Sleep A30's auto stop timer (`15 03` reads, `15 85` writes), which its playing time dialog (`D1301PlayingTimeSettingDialog`) shows: a switch, ten, twenty,
 * thirty, sixty and ninety minutes as presets, or a time of up to four hours; the dialog starts at 30 minutes. The reply holds the switch, the minutes (two
 * bytes, little-endian), the byte the earbuds keep for the switch to sleep sounds and the seconds left (four bytes) (`D1301AnalysisService.C2`); the write
 * is the first four, the last as it was read (OpenSCQ30 `set_auto_stop_timer`). Not recorded on earbuds.
 */
internal class SoundcoreAutoStop {
    private var held: ByteArray? = null

    /** Reads the reply. Returns true when it changed what the rows show. */
    fun receive(body: ByteArray): Boolean {
        if (body.size < 4) return false
        val fresh = body.copyOf(4)
        val changed = held?.contentEquals(fresh) != true
        held = fresh
        return changed
    }

    fun rows(): List<Setting> {
        val b = held ?: return emptyList()
        val on = b.u8(0) == 1
        return listOf(
            Setting.Toggle(TOGGLE, on),
            Setting.Level(MINUTES, minutes(b).coerceIn(MIN, MAX), MIN, MAX, enabled = on),
        )
    }

    fun change(change: SettingChange): List<SoundcorePacket>? {
        val b = held?.copyOf() ?: return null
        when {
            change is SettingChange.Toggle && change.key == TOGGLE -> {
                b[0] = if (change.on) 1 else 0
                // Turning it on with no minutes held starts from the dialog's 30.
                if (change.on && minutes(b) !in MIN..MAX) put(b, DEFAULT)
            }
            change is SettingChange.Level && change.key == MINUTES -> {
                if (b.u8(0) != 1 || change.value !in MIN..MAX) return null
                put(b, change.value)
            }
            else -> return null
        }
        held = b
        return listOf(SoundcorePacket(SoundcoreCommand.SET_SLEEP_TIMER, b))
    }

    private fun minutes(b: ByteArray): Int = b.u8(1) or (b.u8(2) shl 8)

    private fun put(b: ByteArray, minutes: Int) {
        b[1] = minutes.toByte()
        b[2] = (minutes shr 8).toByte()
    }

    private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF

    companion object {
        const val FEATURE: String = "d1301_auto_stop_timer"
        const val TOGGLE: String = "sc_auto_stop"
        const val MINUTES: String = "sc_auto_stop_minutes"
        private const val MIN = 1
        private const val MAX = 240
        private const val DEFAULT = 30
    }
}
