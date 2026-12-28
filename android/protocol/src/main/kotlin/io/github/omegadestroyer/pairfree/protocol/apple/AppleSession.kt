package io.github.omegadestroyer.pairfree.protocol.apple

import io.github.omegadestroyer.pairfree.protocol.sortedValues

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * One connection to AirPods or Apple-chip Beats over Apple's accessory protocol (docs/apple/PROTOCOL.md),
 * shown on PairFree's screens. After the handshake the AirPods send their battery, their settings as
 * control commands, and an information packet with the model number and firmware; they send each
 * change too, and answer a write with the same packet. A setting shows once the AirPods have reported
 * it. Ported from LibrePods (github.com/kavishdevar/librepods, GPL-3.0-or-later); the setting values
 * are checked against MagicPodsCore (github.com/steam3d/MagicPodsCore).
 */
public class AppleSession {
    /** What the shared screens show. */
    public var state: EarbudState = EarbudState()
        private set

    /** The model number the AirPods reported ("A3048"), and the model it names. */
    public var modelNumber: String? = null
        private set

    public val model: AppleModel? get() = AppleModels.byModelNumber(modelNumber)

    /** The first version string of the information packet. */
    public var firmware: String? = null
        private set

    /** The name the AirPods advertise, kept for the screens only: the device report leaves it out. */
    private var advertisedName: String? = null

    /** Each control command's last value, by id. */
    public val controls: Map<Int, ByteArray> get() = _controls
    private val _controls = linkedMapOf<Int, ByteArray>()

    /** The last battery packet's data, for the device report. */
    public var batteryData: ByteArray? = null
        private set

    /** The custom EQ as the AirPods last reported it: the state (2 on, 1 off), then low, mid and high from 0 to 100. */
    private var customEq: ByteArray? = null

    /** The mode before Adaptive was switched on, to go back to when it is switched off. */
    private var beforeAdaptive: Int = MODE_TRANSPARENCY

    /** The frames that open the conversation, in order (LibrePods sends them 200 ms apart, and again 5 s later). */
    public fun start(): List<ByteArray> = listOf(
        AppleWire.HANDSHAKE,
        AapPacket.of(AppleWire.FEATURE_FLAGS).bytes(),
        AapPacket.of(AppleWire.NOTIFICATIONS).bytes(),
    )

    /** False for what PairFree never sends: smart routing, keys, renaming, ownership and pairing settings. */
    public fun allowed(frame: ByteArray): Boolean {
        val packet = AapPacket.parse(frame) ?: return frame.contentEquals(AppleWire.HANDSHAKE)
        if (packet.opcode in AppleOpcode.NEVER_SEND) return false
        return packet.control?.first !in AppleControl.NEVER_SEND
    }

    /** Applies one read from the AirPods. Returns true when [state] or [groups] changed. */
    public fun receive(bytes: ByteArray): Boolean {
        val packet = AapPacket.parse(bytes) ?: return false
        val before = state to groups
        when (packet.opcode) {
            AppleOpcode.BATTERY -> battery(packet.data)
            AppleOpcode.CONTROL -> packet.control?.let { (id, value) -> _controls[id] = value }
            AppleOpcode.INFORMATION -> information(packet.data)
            AppleOpcode.CUSTOM_EQ -> if (packet.data.size >= EQ_DATA) customEq = packet.data.copyOfRange(EQ_STATE, EQ_DATA)
        }
        refresh()
        return (state to groups) != before
    }

    /**
     * The battery: a count, then per battery its component (1 single, 2 right, 4 left, 8 case), 01, the
     * level, the status (1 charging, 2 not, 4 disconnected) and 01. A disconnected battery is unknown.
     */
    private fun battery(d: ByteArray) {
        if (d.isEmpty()) return
        batteryData = d.copyOf()
        val values = mutableMapOf<Command, Value>()
        for (i in 0 until d.u8(0)) {
            val at = 1 + i * BATTERY_RECORD
            if (at + BATTERY_RECORD - 1 >= d.size) break
            val level = d.u8(at + 2).takeIf { it <= 100 && d.u8(at + 3) != DISCONNECTED }
            when (d.u8(at)) {
                SINGLE, LEFT -> values[Command.BATTERY_LEFT] = Value.Number(level)
                RIGHT -> values[Command.BATTERY_RIGHT] = Value.Number(level)
                CASE -> values[Command.BATTERY_CASE] = Value.Number(level)
            }
        }
        state = state.copy(values = state.values + values)
    }

    /**
     * The information packet: null-terminated strings after a few bytes LibrePods skips (to the first
     * 00, and the short string after it): name, model number, manufacturer, serial number, two
     * versions and more. PairFree keeps the model number and the first version.
     */
    private fun information(d: ByteArray) {
        var i = 0
        while (i < d.size && d[i] != 0.toByte()) i++
        val strings = mutableListOf<String>()
        while (i < d.size) {
            while (i < d.size && d[i] == 0.toByte()) i++
            if (i >= d.size) break
            val start = i
            while (i < d.size && d[i] != 0.toByte()) i++
            strings += d.copyOfRange(start, i).decodeToString()
        }
        if (strings.isNotEmpty()) strings.removeAt(0)
        advertisedName = strings.getOrNull(INFO_NAME)
        modelNumber = strings.getOrNull(INFO_MODEL)?.takeIf { it.isNotBlank() }
        firmware = strings.getOrNull(INFO_VERSION)?.takeIf { it.isNotBlank() }
    }

    /** Puts the firmware and the listening mode where the shared screens read them. */
    private fun refresh() {
        val values = buildMap {
            firmware?.let { put(Command.FIRMWARE_VERSION, Value.Text("${displayName}_$it")) }
            listeningMode?.let { put(Command.ANC_MODE, Value.Number(ancNumberOf(it))) }
        }
        state = state.copy(values = state.values + values)
    }

    /** The model's name, else the name the AirPods advertise, else a plain one. */
    public val displayName: String get() = model?.name ?: advertisedName?.takeIf { it.isNotBlank() } ?: DEFAULT_NAME

    private val listeningMode: Int? get() = _controls[AppleControl.LISTENING_MODE]?.firstOrNull()?.toInt()?.and(0xFF)

    /** Adaptive is offered on models that have it, and on any that report being in it. */
    private val hasAdaptive: Boolean get() = model?.adaptive == true || listeningMode == MODE_ADAPTIVE

    private fun switch(id: Int): Boolean? = _controls[id]?.firstOrNull()?.toInt()?.let { it == AppleWire.ON }

    private fun choice(id: Int): String? = _controls[id]?.firstOrNull()?.toInt()?.and(0xFF)?.let { AppleControl.VALUES[id]?.get(it) }

    /** Every setting the AirPods reported, grouped by heading and tab. */
    public val groups: List<SettingGroup>
        get() = listOfNotNull(
            group(
                "noise", SettingTab.HOME,
                listOfNotNull(
                    listeningMode?.takeIf { hasAdaptive }?.let { Setting.Toggle("adaptive", it == MODE_ADAPTIVE) },
                    _controls[AppleControl.ADAPTIVE_LEVEL]?.takeIf { hasAdaptive }?.let {
                        Setting.Level("adaptive_level", (it[0].toInt() and 0xFF).coerceIn(0, ADAPTIVE_MAX), 0, ADAPTIVE_MAX)
                    },
                    switch(AppleControl.CONVERSATION_AWARENESS)?.let { Setting.Toggle("conversation_awareness", it) },
                    switch(AppleControl.ONE_BUD_ANC)?.let { Setting.Toggle("noise_one_earbud", it) },
                    switch(AppleControl.PERSONALIZED_VOLUME)?.let { Setting.Toggle("personalized_volume", it) },
                ),
            ),
            group("sound", SettingTab.SOUND, eqRows()),
            group(
                "touch", SettingTab.CONTROLS,
                listOfNotNull(
                    choiceRow("press_speed", AppleControl.PRESS_SPEED),
                    choiceRow("hold_duration", AppleControl.HOLD_DURATION),
                    switch(AppleControl.VOLUME_SWIPE)?.let { Setting.Toggle("volume_swipe", it) },
                    choiceRow("volume_swipe_length", AppleControl.VOLUME_SWIPE_LENGTH),
                    callRow(),
                ) + cycleRows(),
            ),
            group(
                "other", SettingTab.DEVICE,
                listOfNotNull(
                    switch(AppleControl.EAR_DETECTION)?.let { Setting.Toggle("ear_detection", it) },
                    switch(AppleControl.ALLOW_OFF)?.let { Setting.Toggle("allow_off", it) },
                    choiceRow("microphone", AppleControl.MIC_MODE),
                    switch(AppleControl.SLEEP_DETECTION)?.let { Setting.Toggle("sleep_detection", it) },
                    switch(AppleControl.IN_CASE_TONE)?.let { Setting.Toggle("in_case_tone", it) },
                    switch(AppleControl.CROWN_REVERSED)?.let { Setting.Toggle("crown_reversed", it) },
                    _controls[AppleControl.CHIME_VOLUME]?.let { Setting.Level("chime_volume", it.u8(0).coerceIn(CHIME_MIN, CHIME_MAX), CHIME_MIN, CHIME_MAX) },
                ),
            ),
        )

    /**
     * The custom EQ LibrePods found on AirPods' newest firmware (docs/apple/PROTOCOL.md section 6): a switch, then the
     * low, mid and high bands around their middle (50 of 100), while it is on. Only once the AirPods reported it.
     */
    private fun eqRows(): List<Setting> {
        val eq = customEq ?: return emptyList()
        val on = eq[0].toInt() == EQ_ON
        return listOf(Setting.Toggle("custom_eq", on)) + if (on) EQ_BANDS.mapIndexed { i, key -> Setting.Level(key, (eq[1 + i].toInt() and 0xFF) - EQ_MIDDLE, -EQ_MIDDLE, EQ_MIDDLE) } else emptyList()
    }

    /** The custom EQ packet as LibrePods writes it (CustomEq.toPacket): opcode 63, a length of 5, 01, the state, then the three bands. */
    private fun eqWrite(eq: ByteArray): AapPacket {
        customEq = eq
        return AapPacket.of(byteArrayOf(AppleOpcode.CUSTOM_EQ.toByte(), 0, EQ_LENGTH.toByte(), 0, 1) + eq)
    }

    /**
     * The modes press and hold cycles through (control 1A, a bit per mode), as LibrePods' press-and-hold screen shows
     * them: off only while off is allowed, adaptive only on models that have it.
     */
    private fun cycleRows(): List<Setting> {
        val bits = _controls[AppleControl.LISTENING_MODE_CONFIGS]?.u8(0) ?: return emptyList()
        return CYCLE.filter { (key, _) ->
            when (key) {
                "cycle_off" -> switch(AppleControl.ALLOW_OFF) == true
                "cycle_adaptive" -> hasAdaptive
                else -> true
            }
        }.map { (key, bit) -> Setting.Toggle(key, bits and bit != 0) }
    }

    /**
     * Call control (24): what pressing once does, muting or hanging up; pressing twice does the other. AirPods report it
     * in one of two layouts: 00 or 20 and then 03 or 02 (LibrePods, MagicPodsCore), or 21, the mute press and the
     * end-call press (MagicPodsCore's AapMuteMicrophoneEndCall).
     */
    private fun callRow(): Setting? {
        val v = _controls[AppleControl.CALL_MANAGEMENT] ?: return null
        if (v.size < 2) return null
        val hangUpFirst = if (v.u8(0) == CALL_TWO_PRESSES) v.size >= 3 && v.u8(2) == CALL_END_SINGLE else v.u8(1) == CALL_HANG_UP_FIRST
        return Setting.Choice("call_press_once", if (hangUpFirst) "hang_up" else "mute", listOf("mute", "hang_up"))
    }

    /** The call control write, in the layout the AirPods reported. */
    private fun callWrite(hangUpFirst: Boolean): AapPacket {
        val layout = _controls[AppleControl.CALL_MANAGEMENT]?.u8(0) ?: 0
        val value = if (layout == CALL_TWO_PRESSES) {
            if (hangUpFirst) intArrayOf(layout, CALL_MUTE_DOUBLE, CALL_END_SINGLE) else intArrayOf(layout, CALL_MUTE_SINGLE, CALL_END_DOUBLE)
        } else {
            intArrayOf(layout, if (hangUpFirst) CALL_HANG_UP_FIRST else CALL_MUTE_FIRST)
        }
        _controls[AppleControl.CALL_MANAGEMENT] = ByteArray(value.size) { value[it].toByte() }
        refresh()
        return AapPacket.control(AppleControl.CALL_MANAGEMENT, *value)
    }

    private fun choiceRow(key: String, id: Int): Setting? {
        if (id !in _controls) return null
        return Setting.Choice(key, choice(id), AppleControl.VALUES.getValue(id).sortedValues())
    }

    private fun group(key: String, tab: SettingTab, settings: List<Setting>) = settings.takeIf { it.isNotEmpty() }?.let { SettingGroup(key, tab, it) }

    /**
     * The packets for a change from the screens, or null when the AirPods have not reported the setting.
     * It shows at once; the AirPods answer with the same packet.
     */
    public fun change(change: SettingChange): List<AapPacket>? {
        val setting = groups.flatMap { it.settings }.firstOrNull { it.key == change.key } ?: return null
        return when (change) {
            is SettingChange.Toggle -> {
                if (setting !is Setting.Toggle) return null
                if (change.key == "custom_eq") {
                    val eq = customEq?.copyOf() ?: return null
                    eq[0] = (if (change.on) EQ_ON else EQ_OFF).toByte()
                    return listOf(eqWrite(eq))
                }
                CYCLE[change.key]?.let { bit ->
                    val bits = _controls[AppleControl.LISTENING_MODE_CONFIGS]?.u8(0) ?: return null
                    val next = if (change.on) bits or bit else bits and bit.inv()
                    // LibrePods keeps at least two modes in the cycle.
                    if ((next and CYCLE_BITS).countOneBits() < 2) return null
                    return listOf(write(AppleControl.LISTENING_MODE_CONFIGS, next))
                }
                if (change.key == "adaptive") {
                    val current = listeningMode ?: return null
                    if (change.on && current != MODE_ADAPTIVE) beforeAdaptive = current
                    return listOf(write(AppleControl.LISTENING_MODE, if (change.on) MODE_ADAPTIVE else beforeAdaptive))
                }
                val id = TOGGLES[change.key] ?: return null
                listOf(write(id, if (change.on) AppleWire.ON else AppleWire.OFF))
            }
            is SettingChange.Choice -> {
                if (setting !is Setting.Choice) return null
                if (change.key == "call_press_once") return listOf(callWrite(change.option == "hang_up"))
                val id = CHOICES[change.key] ?: return null
                val value = AppleControl.VALUES.getValue(id).entries.firstOrNull { it.value == change.option }?.key ?: return null
                listOf(write(id, value))
            }
            is SettingChange.Level -> {
                if (setting !is Setting.Level) return null
                val band = EQ_BANDS.indexOf(change.key)
                if (band >= 0) {
                    val eq = customEq?.copyOf() ?: return null
                    eq[1 + band] = (change.value.coerceIn(-EQ_MIDDLE, EQ_MIDDLE) + EQ_MIDDLE).toByte()
                    return listOf(eqWrite(eq))
                }
                if (change.key == "chime_volume") {
                    // The second byte as the AirPods reported it (LibrePods writes 50 hex, MagicPodsCore 00).
                    val second = _controls[AppleControl.CHIME_VOLUME]?.takeIf { it.size >= 2 }?.u8(1) ?: CHIME_SECOND
                    val v = change.value.coerceIn(CHIME_MIN, CHIME_MAX)
                    _controls[AppleControl.CHIME_VOLUME] = byteArrayOf(v.toByte(), second.toByte())
                    refresh()
                    return listOf(AapPacket.control(AppleControl.CHIME_VOLUME, v, second))
                }
                if (change.key != "adaptive_level") return null
                listOf(write(AppleControl.ADAPTIVE_LEVEL, change.value.coerceIn(0, ADAPTIVE_MAX)))
            }
            is SettingChange.Press -> null
            is SettingChange.Remove, is SettingChange.Preset -> null
        }
    }

    /** The listening mode from the shared screens: off, noise cancelling or transparency. */
    public fun set(command: Command, value: Int): List<AapPacket>? {
        if (command != Command.ANC_MODE || listeningMode == null) return null
        val mode = when (value) {
            ancNumber("off") -> MODE_OFF
            ancNumber("anc") -> MODE_ANC
            ancNumber("transparency") -> MODE_TRANSPARENCY
            else -> return null
        }
        // AirPods refuse Off (an error beep, as a user's AirPods Pro 3 showed, issue #3) unless their "Allow Off" setting is on, and the Pro 3 does not
        // report that setting at all: the same switch as the iOS Noise Control setting, so Off turns it on first, as picking Off there does.
        if (mode == MODE_OFF && switch(AppleControl.ALLOW_OFF) != true) {
            return listOf(write(AppleControl.ALLOW_OFF, AppleWire.ON), write(AppleControl.LISTENING_MODE, mode))
        }
        return listOf(write(AppleControl.LISTENING_MODE, mode))
    }

    /** A control command, applied to the state at once; the AirPods' answer confirms or replaces it. */
    private fun write(id: Int, value: Int): AapPacket {
        _controls[id] = byteArrayOf(value.toByte())
        refresh()
        return AapPacket.control(id, value)
    }

    private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF

    private companion object {
        const val BATTERY_RECORD = 5

        // The custom EQ packet's data (LibrePods' parseCustomEqPacket): a two-byte length, 01, the state, the three bands.
        const val EQ_STATE = 3
        const val EQ_DATA = 7
        const val EQ_LENGTH = 5
        const val EQ_ON = 2
        const val EQ_OFF = 1
        const val EQ_MIDDLE = 50
        val EQ_BANDS = listOf("eq_bass", "eq_mid", "eq_treble")
        const val SINGLE = 1
        const val RIGHT = 2
        const val LEFT = 4
        const val CASE = 8
        const val DISCONNECTED = 4

        // Information strings, after the one LibrePods drops.
        const val INFO_NAME = 0
        const val INFO_MODEL = 1
        const val INFO_VERSION = 4

        // Listening mode values (data/apple/commands.json): 1 off, 2 noise cancelling, 3 transparency, 4 adaptive.
        const val MODE_OFF = 1
        const val MODE_ANC = 2
        const val MODE_TRANSPARENCY = 3
        const val MODE_ADAPTIVE = 4

        const val ADAPTIVE_MAX = 100
        const val DEFAULT_NAME = "AirPods"

        val TOGGLES = mapOf(
            "conversation_awareness" to AppleControl.CONVERSATION_AWARENESS,
            "noise_one_earbud" to AppleControl.ONE_BUD_ANC,
            "personalized_volume" to AppleControl.PERSONALIZED_VOLUME,
            "volume_swipe" to AppleControl.VOLUME_SWIPE,
            "ear_detection" to AppleControl.EAR_DETECTION,
            "allow_off" to AppleControl.ALLOW_OFF,
            "sleep_detection" to AppleControl.SLEEP_DETECTION,
            "in_case_tone" to AppleControl.IN_CASE_TONE,
            "crown_reversed" to AppleControl.CROWN_REVERSED,
        )
        val CHOICES = mapOf(
            "press_speed" to AppleControl.PRESS_SPEED,
            "hold_duration" to AppleControl.HOLD_DURATION,
            "volume_swipe_length" to AppleControl.VOLUME_SWIPE_LENGTH,
            "microphone" to AppleControl.MIC_MODE,
        )

        // Press and hold's cycle (control 1A): a bit per mode (LibrePods' control_commands.md).
        val CYCLE = linkedMapOf("cycle_off" to 0x01, "cycle_anc" to 0x02, "cycle_transparency" to 0x04, "cycle_adaptive" to 0x08)
        const val CYCLE_BITS = 0x0F

        // Tone volume (1F): 15 to 100 as MagicPodsCore keeps it (AapSetToneVolume), then a second byte.
        const val CHIME_MIN = 15
        const val CHIME_MAX = 100
        const val CHIME_SECOND = 0x50

        // Call control (24): 00 or 20, then 03 (press once to mute) or 02 (press once to hang up); or 21, then the mute
        // press (23 single, 22 double) and the end-call press (03 single, 02 double).
        const val CALL_MUTE_FIRST = 0x03
        const val CALL_HANG_UP_FIRST = 0x02
        const val CALL_TWO_PRESSES = 0x21
        const val CALL_MUTE_SINGLE = 0x23
        const val CALL_MUTE_DOUBLE = 0x22
        const val CALL_END_SINGLE = 0x03
        const val CALL_END_DOUBLE = 0x02

        // The noise modes by their names in data/soundpeats/commands.json, so no number is retyped.
        fun ancNumber(name: String): Int = Command.ANC_MODE.labels.entries.first { it.value == name }.key

        fun ancNumberOf(mode: Int): Int? = when (mode) {
            MODE_OFF -> ancNumber("off")
            MODE_ANC -> ancNumber("anc")
            MODE_TRANSPARENCY -> ancNumber("transparency")
            MODE_ADAPTIVE -> ancNumber("adaptive")
            else -> null
        }
    }
}
