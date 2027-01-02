package io.github.omegadestroyer.pairfree.protocol.xiaomi

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.FitTest
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlin.random.Random

/** The config items of the Xiaomi Earbuds app that are plain switches: one byte, 0 or 1. */
private class XiaomiSwitch(val key: String, val id: Int, val tab: SettingTab)

private val SWITCHES = listOf(
    XiaomiSwitch("xiaomi_auto_noise", 37, SettingTab.HOME),
    XiaomiSwitch("xiaomi_virtual_surround", 36, SettingTab.SOUND),
    XiaomiSwitch("xiaomi_adaptive_sense", 41, SettingTab.SOUND),
    XiaomiSwitch("xiaomi_auto_answer", 3, SettingTab.CONTROLS),
    XiaomiSwitch("xiaomi_multipoint", 4, SettingTab.DEVICE),
    XiaomiSwitch("xiaomi_low_latency", 47, SettingTab.DEVICE),
    XiaomiSwitch("xiaomi_adaptive_volume", 72, SettingTab.DEVICE),
    XiaomiSwitch("xiaomi_notify_sound", 58, SettingTab.DEVICE),
    XiaomiSwitch("xiaomi_personal_noise", 59, SettingTab.DEVICE),
    XiaomiSwitch("xiaomi_smart_denoise", 102, SettingTab.HOME),
    XiaomiSwitch("xiaomi_audibility", 89, SettingTab.SOUND),
    XiaomiSwitch("xiaomi_assistant_wake", 122, SettingTab.CONTROLS),
    XiaomiSwitch("xiaomi_personal_spatial", PERSONAL_SPATIAL_USE, SettingTab.SOUND),
)
private val SWITCH_IDS = SWITCHES.map { it.id }

/** The app's function ids (Function.java) that decide whether a product has a row, where the product's list says it has not; a switch not named here is always offered. */
private val SWITCH_FUNCS = mapOf(
    "xiaomi_adaptive_sense" to listOf(2008), "xiaomi_multipoint" to listOf(3004), "xiaomi_low_latency" to listOf(3011),
    "xiaomi_adaptive_volume" to listOf(2017), "xiaomi_personal_noise" to listOf(3012), "xiaomi_virtual_surround" to listOf(2001),
    "xiaomi_smart_denoise" to listOf(1008), "xiaomi_audibility" to listOf(2019),
    "xiaomi_personal_spatial" to listOf(2018),
    "xiaomi_assistant_wake" to listOf(5009),
)

/** Switches that only a product the list holds offers: an earbud without the item answers with a byte that would pass for a value. */
private val LISTED_ONLY = setOf("xiaomi_smart_denoise", "xiaomi_audibility", "xiaomi_personal_spatial")

/** Item 85 says whether the earbuds hold a personal spatial-audio profile (1), item 87 whether it is in use. */
private const val PERSONAL_SPATIAL_DONE = 85
private const val PERSONAL_SPATIAL_USE = 87
/** Item 93: per function (1 long-press recording, 2 voice detection, 3 audibility adaptation, 4 spatial audio) the functions now on that forbid turning it on, as blocks `[function, length, bytes...]`. */
private const val RESTRICTED = 93
/** Item 123: the assistant's continuous dialogue as an index into the app's 10, 20 and 30 seconds (`SettingsConstants.DialogDurations`). */
private const val ASSISTANT_DURATION = 123
private const val ASSISTANT_DURATION_KEY = "xiaomi_assistant_duration"
private val ASSISTANT_DURATIONS = listOf(0, 1, 2)
private const val SERIAL = 39
private const val BONE = 80
private const val COMMUTE = 103
private const val SPATIAL_MODE = 104
private const val CASE_LIST = 114
private const val CASE_SOUND = 115
private const val CASE_SET = 116
private const val COMMUTE_KEY = "xiaomi_commuting"
private const val SPATIAL_MODE_KEY = "xiaomi_spatial_mode"
private const val SERIAL_KEY = "xiaomi_serial"
private val COMMUTE_MODES = listOf(1, 2, 3, 0)

/** The case's three sounds: the item's kind byte and the key's word. */
private val CASE_KINDS = listOf(0 to "open", 1 to "close", 2 to "charge")

/** The bone-conduction earbuds' controls: the app's function id, the key byte and the operation byte of the item (80), the key's word. */
private class BoneSlot(val func: Int, val key: Int, val operation: Int, val name: String)
private val BONE_SLOTS = listOf(
    BoneSlot(4018, 1, 1, "once"), BoneSlot(4012, 1, 2, "double"), BoneSlot(4013, 1, 3, "triple"), BoneSlot(4014, 1, 4, "long"),
    BoneSlot(4015, 3, 4, "long_reduce"), BoneSlot(4016, 5, 5, "long_both"), BoneSlot(4017, 6, 5, "long_add_reduce"),
)

private const val GESTURE = 2
private const val FIND = 9
private const val CYCLE = 10
private const val NOISE = 11
private const val WEAR = 12
private const val CALL = 13
private const val SOUND_EFFECT = 7
private const val SPATIAL = 29
private const val SCENE = 54
private const val CUSTOM_EQ = 55
private const val FIT = 60
private const val FIT_RESULT = 61
private const val FIT_EXISTS = 62
private const val NOTIFY_VOLUME = 161
private const val SWIM = 84
private const val SWIM_KEY = "xiaomi_swim_length"

private const val NOISE_LEVEL_KEY = "xiaomi_noise_level"
private const val TRANSPARENCY_LEVEL_KEY = "xiaomi_transparency_level"
private const val SOUND_EFFECT_KEY = "xiaomi_sound_effect"
private const val SCENE_KEY = "xiaomi_scene"
private const val SCENE_MODE_KEY = "xiaomi_scene_mode"
private const val CALL_KEY = "xiaomi_call_listener"
private const val SPATIAL_KEY = "xiaomi_spatial_audio"
private const val SPATIAL_PREFERENCE_KEY = "xiaomi_spatial_preference"
private const val HEAD_TRACKING_KEY = "xiaomi_head_tracking"
private const val NOTIFY_VOLUME_KEY = "xiaomi_notify_volume"
private const val WEAR_DETECTION_KEY = "xiaomi_wear_detection"
private const val HOTWORD_KEY = "xiaomi_hotword"
private const val EQ_RESET_KEY = "xiaomi_eq_reset"
private const val LEFT_STATE_KEY = "xiaomi_left_state"
private const val RIGHT_STATE_KEY = "xiaomi_right_state"

/** The levels the app names (NoiseReductionVM): noise cancellation 0 balanced, 1 light, 2 deep, 4 wind resistance; transparency 0 regular, 1 voice, 2 ambient, 3 voice+. */
private val NOISE_LEVELS = listOf(0, 1, 2, 4)
private val TRANSPARENCY_LEVELS = listOf(0, 1, 2, 3)

/** The equalizer modes the app names (SoundEffectExtKt); which of them a model offers is the app's server list, so every named one is offered. 10 is the custom curve. */
private val SOUND_EFFECTS = listOf(0, 1, 5, 6, 7, 11, 12, 13, 14, 15, 16, 17, 18)
private const val CUSTOM_MODE = 10
private val SCENE_MODES = listOf(1, 2, 3, 4, 5)

/** The touch controls (item 2): the app's slot numbers, in the order the screen lists them, and the actions it names (GestureType). */
private val GESTURE_SLOTS = listOf(4 to "single", 1 to "double", 2 to "triple", 3 to "long", 5 to "slide")
private val GESTURE_ACTIONS = (0..13).toList()

/** The functions that hold each slot's actions in the app's product list: single press 4006, double 4001 and 4004, triple 4002 and 4005, long press 4003, slide 4011. */
private val SLOT_FUNCS = mapOf(4 to listOf(4006), 1 to listOf(4001, 4004), 2 to listOf(4002, 4005), 3 to listOf(4003), 5 to listOf(4011))
private const val UNCHANGED = 0xFF

/** What the long press cycles through (item 10): the bits the app sets. */
private val CYCLE_MODES = listOf(1 to "off", 2 to "noise", 4 to "transparency")
private val CYCLE_SIDES = listOf("left", "right")

private val CALL_CHOICES = listOf(0, 5, 10, 15, 255)
private val FIND_SIDES = listOf(1 to "left", 2 to "right", 3 to "both")

/** Every item this session reads. An item a model does not have answers with a single byte, which shows nothing. */
private val READ_IDS = listOf(GESTURE, CYCLE, NOISE, SOUND_EFFECT, SCENE, WEAR, CALL, SPATIAL, FIND, CUSTOM_EQ, FIT_EXISTS, NOTIFY_VOLUME, SWIM, SERIAL, BONE, RESTRICTED, ASSISTANT_DURATION, PERSONAL_SPATIAL_DONE, COMMUTE, SPATIAL_MODE, CASE_LIST, CASE_SOUND) + SWITCH_IDS

/** What the earbuds report of their equalizer (item 55). */
private class EqCurve(val mode: Int, val maxDb: Int, val freqs: List<Int>, val gains: List<Int>)

/**
 * Xiaomi's and Redmi's earbuds, as the Xiaomi Earbuds app (com.mi.earphone 1.39.0) talks to them: a handshake (AUTH_CHECK, answered by [XiaomiAuth]), the
 * target info (name, version, batteries), the run info (wear detection, voice detection) and the config items. Messages are whole frames as bytes. Nothing
 * but reads and the items above goes out; reboot and the firmware update commands are not in [allowed].
 */
public class XiaomiSession(public val model: XiaomiModel?) : SessionTalk<ByteArray>(), BandEq, FitTest {
    private val parser = XiaomiParser()
    private var current: EarbudState = EarbudState()
    private var sequence = 0
    private var challenge: ByteArray? = null
    private val items = LinkedHashMap<Int, ByteArray>()
    private var runInfo: Map<Int, ByteArray> = emptyMap()
    private val readBacks = mutableListOf<ByteArray>()
    private var fitRunning = false

    /** What the app's product list says this product has: from the name first, then from the ids the earbuds report. Null for a product the list does not hold, which then shows everything it answers. */
    private var listed: XiaomiProduct? = model?.let { XiaomiProducts.byName(it.name) }

    private fun has(vararg funcs: Int): Boolean = listed?.let { p -> funcs.any { it in p.funcs } } ?: true

    /** The values the list gives under [key] for [funcs], in its order; null when the product is not listed or gives none. */
    private fun listed(key: String, vararg funcs: Int): List<Int>? =
        listed?.let { p -> funcs.flatMap { p.funcs[it]?.get(key).orEmpty() }.distinct().takeIf { it.isNotEmpty() } }

    private fun hasSwitch(key: String): Boolean =
        SWITCH_FUNCS[key]?.let { has(*it.toIntArray()) && (key !in LISTED_ONLY || listed != null) } ?: true

    /** Whether the app's list holds this product and gives it [funcs]: for items that earbuds without them still answer. */
    private fun hasListed(vararg funcs: Int): Boolean = listed != null && has(*funcs)

    private fun commuteModes(): List<Int> = listed("mode", 1009)?.filter { it in 0..3 } ?: COMMUTE_MODES

    private fun boneActions(slot: BoneSlot): List<Int> = listed("click_action", slot.func).orEmpty()

    /** What the earbuds hold for the bone-conduction controls (item 80): (key, operation) to function, from 5-byte entries `[scene, key, operation, time, function]`. */
    private fun boneHeld(): Map<Pair<Int, Int>, Int> =
        items[BONE]?.toList()?.chunked(5)?.filter { it.size == 5 }
            ?.associate { ((it[1].toInt() and 0xFF) to (it[2].toInt() and 0xFF)) to (it[4].toInt() and 0xFF) }.orEmpty()

    /** The sounds the case offers for a kind (item 114: `[kind, length, ids...]` blocks). */
    private fun caseSounds(): Map<Int, List<Int>> {
        val raw = items[CASE_LIST] ?: return emptyMap()
        val found = LinkedHashMap<Int, List<Int>>()
        var at = 0
        while (at + 2 <= raw.size) {
            val kind = raw[at].toInt() and 0xFF
            val length = raw[at + 1].toInt() and 0xFF
            if (at + 2 + length > raw.size) break
            found[kind] = raw.copyOfRange(at + 2, at + 2 + length).map { it.toInt() and 0xFF }
            at += 2 + length
        }
        return found
    }

    /** The case's sound, volume and the volume's number of steps for a kind (item 115: `[kind, sound, volume, steps]` quadruples). */
    private fun caseHeld(): Map<Int, List<Int>> =
        items[CASE_SOUND]?.toList()?.chunked(4)?.filter { it.size == 4 }?.associate { (it[0].toInt() and 0xFF) to it.drop(1).map { b -> b.toInt() and 0xFF } }.orEmpty()

    private fun gestureActions(slot: Int): List<Int> = listed("click_action", *(SLOT_FUNCS[slot] ?: emptyList()).toIntArray())?.filter { it in GESTURE_ACTIONS } ?: GESTURE_ACTIONS

    private fun noiseLevels(): List<Int> = listed("tws_gear", 1002, 1003, 1006, 1007)?.filter { it in NOISE_LEVELS }?.takeIf { it.isNotEmpty() } ?: NOISE_LEVELS

    private fun transparencyLevels(): List<Int> = listed("tws_gear", 1004, 1005)?.filter { it in TRANSPARENCY_LEVELS }?.takeIf { it.isNotEmpty() } ?: TRANSPARENCY_LEVELS

    private fun soundEffects(): List<Int> = (listed("effects", 2006, 2016).orEmpty() + listed("sound_effect", 2006).orEmpty()).filter { it in SOUND_EFFECTS }.distinct().takeIf { it.isNotEmpty() } ?: SOUND_EFFECTS

    private fun sceneModes(): List<Int> = listed("scenes", 2009)?.filter { it in SCENE_MODES }?.takeIf { it.isNotEmpty() } ?: SCENE_MODES

    /** Which modes the long press may cycle: the list's numbers are 1 off, 2 noise cancellation, 3 transparency. */
    private fun cycleModes(): List<Pair<Int, String>> {
        val allowed = listed("noise_ctrl", 4003, 4014) ?: return CYCLE_MODES
        return CYCLE_MODES.filterIndexed { index, _ -> index + 1 in allowed }
    }

    /** What the earbuds answered to the handshake, for the device report: null before an answer, then whether it matched [XiaomiAuth]. */
    public var authenticated: Boolean? = null
        private set

    /** The earbuds' own name and product id from the target info, for the device report. */
    public var name: String? = null
        private set
    public var product: String? = null
        private set

    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 2_500L, gapMs = 30L, resends = 1)

    private fun next(): Int {
        sequence = sequence % 255 + 1
        return sequence
    }

    private fun send(app: Int, opcode: Int, params: ByteArray = ByteArray(0)): ByteArray =
        XiaomiFrame.command(app, opcode, next(), params).bytes()

    private fun readTargetInfo(): ByteArray = send(XiaomiFrame.APP_SETTINGS, XiaomiFrame.GET_TARGET_INFO, byteArrayOf(-1, -1, -1, -1))

    private fun readRunInfo(): ByteArray = send(XiaomiFrame.APP_SETTINGS, XiaomiFrame.GET_RUN_INFO, byteArrayOf(-1, -1, -1, -1))

    private fun readItems(ids: List<Int>): ByteArray =
        send(XiaomiFrame.APP_SETTINGS, XiaomiFrame.GET_CONFIG, ids.flatMap { listOf((it shr 8).toByte(), it.toByte()) }.toByteArray())

    private fun writeItem(id: Int, value: ByteArray): ByteArray =
        send(XiaomiFrame.APP_SETTINGS, XiaomiFrame.SET_CONFIG, XiaomiItem(id, value).bytes())

    private fun setRunInfo(type: Int, value: Int): ByteArray =
        send(XiaomiFrame.APP_SETTINGS, XiaomiFrame.SET_TARGET_INFO, byteArrayOf(2, type.toByte(), value.toByte()))

    // ---- what the earbuds hold, read from the items ----

    /** The touch controls: slot to (left, right), as the earbuds listed them. */
    private fun gestures(): Map<Int, Pair<Int, Int>> {
        val raw = items[GESTURE] ?: return emptyMap()
        return raw.toList().chunked(3).filter { it.size == 3 }.associate { (it[0].toInt() and 0xFF) to ((it[1].toInt() and 0xFF) to (it[2].toInt() and 0xFF)) }
    }

    /** Whether the earbuds forbid turning [function] on at the moment (item 93 holds a non-empty block for it). */
    private fun restricted(function: Int): Boolean {
        val raw = items[RESTRICTED] ?: return false
        var at = 0
        while (at + 2 <= raw.size) {
            val key = raw[at].toInt() and 0xFF
            val length = raw[at + 1].toInt() and 0xFF
            if (key == 0 || length == 0 || at + 2 + length > raw.size) return false
            if (key == function) return true
            at += 2 + length
        }
        return false
    }

    /** The serial number the earbuds report (item 39), when it reads as one. */
    private fun serial(): String? = items[SERIAL]?.takeIf { it.size >= 6 }?.toList()?.filter { it.toInt() != 0 }
        ?.takeIf { bytes -> bytes.all { it in 0x20..0x7E } }?.joinToString("") { it.toInt().toChar().toString() }?.takeIf { it.length >= 6 }

    private fun cycle(side: Int): Int? = items[CYCLE]?.takeIf { it.size >= 2 }?.get(side)?.toInt()?.and(0xFF)

    /** Whether a side is out, in the case or worn; item 12's bits (bit 0 right in the case, 1 left in the case, 2 right worn, 3 left worn). */
    private fun wearState(left: Boolean): String? {
        val bits = items[WEAR]?.singleOrNull()?.toInt()?.and(0xFF) ?: return null
        val case = bits shr (if (left) 1 else 0) and 1 == 1
        val worn = bits shr (if (left) 3 else 2) and 1 == 1
        return if (case) "case" else if (worn) "worn" else "out"
    }

    private fun spatialBits(): Int? = items[SPATIAL]?.singleOrNull()?.toInt()?.and(0xFF)

    private fun eqCurve(): EqCurve? {
        val raw = items[CUSTOM_EQ] ?: return null
        if (raw.size < 8 || raw[0].toInt() != 1) return null
        val nameLength = raw[5].toInt() and 0xFF
        val countAt = 6 + nameLength
        if (countAt >= raw.size) return null
        val count = raw[countAt].toInt() and 0xFF
        val freqs = mutableListOf<Int>()
        val gains = mutableListOf<Int>()
        var at = countAt + 1
        while (freqs.size < count && at + 2 < raw.size) {
            freqs += (raw[at].toInt() and 0xFF shl 8) or (raw[at + 1].toInt() and 0xFF)
            val g = raw[at + 2].toInt() and 0xFF
            gains += if (g < 128) g else 128 - g
            at += 3
        }
        if (freqs.size != count || count == 0) return null
        return EqCurve(raw[1].toInt() and 0xFF, (raw[2].toInt() and 0xFF).takeIf { it != 0 } ?: 10, freqs, gains)
    }

    private fun voiceDetection(): Boolean? = runInfo[5]?.let { vendor ->
        var at = 0
        var found: Boolean? = null
        while (at < vendor.size) {
            val length = vendor[at].toInt() and 0xFF
            if (length < 1 || at + 1 + length > vendor.size) break
            if (vendor[at + 1].toInt() == 2 && length >= 2) found = vendor[at + 2].toInt() == 1
            at += 1 + length
        }
        found
    }

    /** Wear detection is on when the earbuds' wear monitor value is 0 (the app inverts it). */
    private fun wearDetection(): Boolean? = runInfo[10]?.firstOrNull()?.let { it.toInt() == 0 }

    override val groups: List<SettingGroup>
        get() = SettingTab.entries.mapNotNull { tab ->
            val rows = buildList {
                val noise = items[NOISE]?.takeIf { it.size >= 2 }
                if (tab == SettingTab.HOME && noise != null) {
                    val mode = noise[0].toInt() and 0xFF
                    val level = noise[1].toInt() and 0xFF
                    if (mode == 1) add(Setting.Choice(NOISE_LEVEL_KEY, level.toString(), (noiseLevels() + level).distinct().map(Int::toString)))
                    if (mode == 2) add(Setting.Choice(TRANSPARENCY_LEVEL_KEY, level.toString(), (transparencyLevels() + level).distinct().map(Int::toString)))
                }
                if (tab == SettingTab.HOME && hasListed(1009)) items[COMMUTE]?.takeIf { it.isNotEmpty() }?.let { v ->
                    val mode = v[0].toInt() and 0xFF
                    if (mode in 0..3) add(Setting.Choice(COMMUTE_KEY, mode.toString(), (commuteModes() + mode).distinct().map(Int::toString)))
                }
                for (switch in SWITCHES) {
                    val value = items[switch.id]
                    if (switch.tab == tab && value != null && value.size == 1 && hasSwitch(switch.key) &&
                        (switch.id != PERSONAL_SPATIAL_USE || items[PERSONAL_SPATIAL_DONE]?.singleOrNull()?.toInt() == 1)) add(Setting.Toggle(switch.key, value[0].toInt() == 1))
                }
                when (tab) {
                    SettingTab.SOUND -> {
                        items[SOUND_EFFECT]?.singleOrNull()?.let { mode ->
                            val id = mode.toInt() and 0xFF
                            if ((id in SOUND_EFFECTS || id == CUSTOM_MODE) && has(2006, 2016)) add(Setting.Choice(SOUND_EFFECT_KEY, id.toString(), (soundEffects() + id).distinct().map(Int::toString)))
                        }
                        eqCurve()?.let { add(Setting.Action(EQ_RESET_KEY)) }
                        items[SCENE]?.takeIf { it.isNotEmpty() && has(2009) }?.let { scene ->
                            val on = scene[0].toInt() == 1
                            add(Setting.Toggle(SCENE_KEY, on))
                            val mode = scene.getOrNull(1)?.toInt()?.and(0xFF)
                            if (on && mode != null && mode in SCENE_MODES) add(Setting.Choice(SCENE_MODE_KEY, mode.toString(), (sceneModes() + mode).distinct().map(Int::toString)))
                        }
                        spatialBits()?.takeIf { has(2002, 2003, 2004, 2005) }?.let { bits ->
                            val on = bits and 1 == 1
                            add(Setting.Toggle(SPATIAL_KEY, on))
                            if (on) {
                                if (has(2003)) add(Setting.Choice(SPATIAL_PREFERENCE_KEY, (bits shr 1 and 3).toString(), listOf("0", "1")))
                                if (has(2004)) add(Setting.Toggle(HEAD_TRACKING_KEY, bits shr 3 and 1 == 1))
                                if (hasListed(2002)) items[SPATIAL_MODE]?.singleOrNull()?.toInt()?.takeIf { it in 0..1 }?.let { mode ->
                                    add(Setting.Choice(SPATIAL_MODE_KEY, mode.toString(), listOf("0", "1")))
                                }
                            }
                        }
                    }
                    SettingTab.CONTROLS -> {
                        val bone = boneHeld()
                        for (slot in BONE_SLOTS) {
                            val actions = boneActions(slot).takeIf { it.isNotEmpty() } ?: continue
                            val current = bone[slot.key to slot.operation] ?: continue
                            add(Setting.Choice("xiaomi_bone_${slot.name}", current.toString(), (actions + current).distinct().map(Int::toString)))
                        }
                        val held = gestures()
                        for ((slot, slotName) in GESTURE_SLOTS) {
                            val pair = held[slot]?.takeIf { has(*SLOT_FUNCS.getValue(slot).toIntArray()) } ?: continue
                            for ((side, action) in listOf("left" to pair.first, "right" to pair.second)) {
                                if (action == UNCHANGED) continue
                                add(Setting.Choice("xiaomi_gesture_${slotName}_$side", action.toString(), (gestureActions(slot) + action).distinct().map(Int::toString)))
                            }
                        }
                        items[CYCLE]?.takeIf { it.size >= 2 && has(4003, 4014) }?.let {
                            for ((index, side) in CYCLE_SIDES.withIndex()) {
                                val bits = cycle(index) ?: continue
                                for ((bit, mode) in cycleModes()) {
                                    val on = bits and bit != 0
                                    // The last mode left in the cycle cannot be taken out: the app does not allow it either.
                                    add(Setting.Toggle("xiaomi_cycle_${side}_$mode", on, enabled = !(on && bits == bit)))
                                }
                            }
                        }
                        items[CALL]?.takeIf { it.size >= 2 && has(3008) }?.let { call ->
                            val seconds = if (call[0].toInt() == 1) call[1].toInt() and 0xFF else 0
                            add(Setting.Choice(CALL_KEY, seconds.toString(), (CALL_CHOICES + seconds).distinct().map(Int::toString)))
                        }
                        wearDetection()?.takeIf { has(3002) }?.let { add(Setting.Toggle(WEAR_DETECTION_KEY, it)) }
                        voiceDetection()?.takeIf { has(3005) }?.let { add(Setting.Toggle(HOTWORD_KEY, it)) }
                    }
                    SettingTab.DEVICE -> {
                        if (has(5009)) items[ASSISTANT_DURATION]?.singleOrNull()?.toInt()?.takeIf { it in ASSISTANT_DURATIONS }?.let {
                            add(Setting.Choice(ASSISTANT_DURATION_KEY, it.toString(), ASSISTANT_DURATIONS.map(Int::toString)))
                        }
                        serial()?.let { add(Setting.Information(SERIAL_KEY, it)) }
                        if (hasListed(3015)) {
                            val sounds = caseSounds()
                            val held = caseHeld()
                            for ((kind, name) in CASE_KINDS) {
                                val (sound, volume, steps) = held[kind] ?: continue
                                sounds[kind]?.takeIf { it.isNotEmpty() }?.let { add(Setting.Choice("xiaomi_case_sound_$name", sound.toString(), (it + sound).distinct().map(Int::toString))) }
                                if (steps > 1) add(Setting.Level("xiaomi_case_volume_$name", volume.coerceIn(0, steps - 1), 0, steps - 1))
                            }
                        }
                        wearState(true)?.let { add(Setting.Information(LEFT_STATE_KEY, it)) }
                        wearState(false)?.let { add(Setting.Information(RIGHT_STATE_KEY, it)) }
                        items[NOTIFY_VOLUME]?.takeIf { it.size == 4 && has(2021) }?.let { v ->
                            val min = v[3].toInt() and 0xFF
                            val max = v[2].toInt() and 0xFF
                            if (max > min) add(Setting.Level(NOTIFY_VOLUME_KEY, (v[0].toInt() and 0xFF).coerceIn(min, max), min, max))
                        }
                        items[SWIM]?.takeIf { has(8001) }?.firstOrNull()?.toInt()?.and(0xFF)?.let { flag ->
                            if (flag in listOf(1, 2, 255)) add(Setting.Choice(SWIM_KEY, flag.toString(), listOf("1", "2") + if (flag == 255) listOf("255") else emptyList()))
                        }
                        items[FIND]?.takeIf { it.size >= 2 && has(5001) }?.let { find ->
                            val playing = find[0].toInt() == 1
                            val side = find[1].toInt()
                            for ((id, name) in FIND_SIDES) add(Setting.Action("xiaomi_find_$name", active = playing && side == id))
                        }
                    }
                    else -> Unit
                }
            }
            rows.takeIf { it.isNotEmpty() }?.let { SettingGroup("xiaomi_settings", tab, it) }
        }

    override fun start(): List<ByteArray> {
        val random = Random.nextBytes(16)
        challenge = random
        return listOf(
            send(XiaomiFrame.APP_AUTH, XiaomiFrame.AUTH_CHECK, byteArrayOf(1) + random),
            send(XiaomiFrame.APP_AUTH, XiaomiFrame.AUTH_SEND_RESULT, byteArrayOf(1, 0)),
            readTargetInfo(),
            readRunInfo(),
            readItems(READ_IDS),
        )
    }

    override fun poll(): List<ByteArray> = listOf(readTargetInfo(), readItems(listOf(NOISE)))

    override fun allowed(message: ByteArray): Boolean {
        val frame = XiaomiFrame.parse(message) ?: return false
        if (!frame.isCommand) return false
        return when (frame.opcode) {
            XiaomiFrame.AUTH_CHECK, XiaomiFrame.AUTH_SEND_RESULT -> frame.app == XiaomiFrame.APP_AUTH
            XiaomiFrame.GET_TARGET_INFO, XiaomiFrame.GET_RUN_INFO, XiaomiFrame.GET_CONFIG -> frame.app == XiaomiFrame.APP_SETTINGS
            XiaomiFrame.SET_TARGET_INFO -> frame.app == XiaomiFrame.APP_SETTINGS && targetWriteAllowed(frame.body)
            XiaomiFrame.SET_CONFIG -> frame.app == XiaomiFrame.APP_SETTINGS && writeAllowed(XiaomiItem.parse(frame.body))
            else -> false
        }
    }

    /** The vendor data the app writes: `[2, type, value]` for the noise mode (type 4), voice detection (2) and the wear monitor (6). */
    private fun targetWriteAllowed(body: ByteArray): Boolean {
        if (body.size != 3 || body[0].toInt() != 2) return false
        val value = body[2].toInt()
        return when (body[1].toInt()) {
            4 -> value in 0..2 && (items[NOISE]?.size ?: 0) >= 2
            2 -> value in 0..1 && voiceDetection() != null
            6 -> value in 0..1 && wearDetection() != null
            else -> false
        }
    }

    private fun writeAllowed(written: List<XiaomiItem>): Boolean {
        val item = written.singleOrNull() ?: return false
        val value = item.value
        val before = items[item.id]
        // The fit test's switch is the one item that may be written before the earbuds said anything of it.
        if (item.id == FIT) return value.size == 1 && value[0].toInt() in 0..1 && (items[FIT_EXISTS]?.firstOrNull()?.toInt() == 1 || items[FIT_RESULT] != null)
        if (item.id == CASE_SET) return caseWriteAllowed(value)
        if (before == null) return false
        return when (item.id) {
            ASSISTANT_DURATION -> value.size == 1 && value[0].toInt() in ASSISTANT_DURATIONS && has(5009)
            COMMUTE -> value.size == 1 && hasListed(1009) && (value[0].toInt() and 0xFF) in commuteModes()
            SPATIAL_MODE -> value.size == 1 && hasListed(2002) && value[0].toInt() in 0..1
            BONE -> boneWriteAllowed(value)
            in SWITCH_IDS -> value.size == 1 && value[0].toInt() in 0..1
            SOUND_EFFECT -> value.size == 1 && (value[0].toInt() and 0xFF) in soundEffects()
            SCENE -> (value.size == 1 && value[0].toInt() == 0) ||
                (value.size == 2 && value[0].toInt() == 1 && value[1].toInt() in sceneModes())
            // A level is set while its mode is the one in force, as the app does.
            NOISE -> value.size == 2 && before.size >= 2 && value[0] == before[0] && value[0].toInt() in 1..2 &&
                value[1].toInt() in (if (value[0].toInt() == 1) noiseLevels() else transparencyLevels())
            GESTURE -> value.size == 3 && gestures().containsKey(value[0].toInt() and 0xFF) && (value[0].toInt() and 0xFF) in 1..5 &&
                gestureSide(value[0].toInt() and 0xFF, value[1], value[2])
            CYCLE -> value.size == 2 && before.size >= 2 && cycleSide(value[0], value[1])
            CALL -> value.size == 2 && ((value[0].toInt() == 0 && value[1].toInt() == 0) ||
                (value[0].toInt() == 1 && (value[1].toInt() and 0xFF) in CALL_CHOICES.drop(1)))
            SPATIAL -> value.size == 1 && before.size == 1 && (value[0].toInt() and 0xE0) == (before[0].toInt() and 0xE0) &&
                (value[0].toInt() shr 1 and 3) in 0..1 && (value[0].toInt() and 0x10) == (before[0].toInt() and 0x10)
            FIND -> value.size == 2 && value[0].toInt() in 0..1 && value[1].toInt() in 1..3
            NOTIFY_VOLUME -> value.size == 1 && before.size == 4 && (value[0].toInt() and 0xFF) in (before[3].toInt() and 0xFF)..(before[2].toInt() and 0xFF)
            SWIM -> value.size == 1 && value[0].toInt() in 1..2
            CUSTOM_EQ -> eqWriteAllowed(value)
            else -> false
        }
    }

    /** A case sound from the list the case gave for that kind, or a volume step within its steps. */
    private fun caseWriteAllowed(value: ByteArray): Boolean {
        if (value.size != 3 || !hasListed(3015)) return false
        val kind = value[1].toInt() and 0xFF
        val held = caseHeld()[kind] ?: return false
        val setting = value[2].toInt() and 0xFF
        return when (value[0].toInt()) {
            0 -> setting in caseSounds()[kind].orEmpty()
            1 -> setting in 0 until held[2]
            else -> false
        }
    }

    /** One bone-conduction control (scene and time 0, as the app writes) set to an action the product's list gives it. */
    private fun boneWriteAllowed(value: ByteArray): Boolean {
        if (value.size != 5 || value[0].toInt() != 0 || value[3].toInt() != 0) return false
        val slot = BONE_SLOTS.firstOrNull { it.key == (value[1].toInt() and 0xFF) && it.operation == (value[2].toInt() and 0xFF) } ?: return false
        return boneHeld().containsKey(slot.key to slot.operation) && (value[4].toInt() and 0xFF) in boneActions(slot)
    }

    /** One side's action is written, the other is left (255). */
    private fun gestureSide(slot: Int, left: Byte, right: Byte): Boolean {
        val l = left.toInt() and 0xFF
        val r = right.toInt() and 0xFF
        val actions = gestureActions(slot)
        return (l == UNCHANGED && r in actions) || (r == UNCHANGED && l in actions)
    }

    /** One side's modes are written (at least one of them), the other is left. */
    private fun cycleSide(left: Byte, right: Byte): Boolean {
        val l = left.toInt() and 0xFF
        val r = right.toInt() and 0xFF
        return (l == UNCHANGED && r in 1..7) || (r == UNCHANGED && l in 1..7)
    }

    /** A custom curve on the bands the earbuds reported, within their range, or the reset. */
    private fun eqWriteAllowed(value: ByteArray): Boolean {
        if (value.contentEquals(EQ_RESET)) return eqCurve() != null
        val curve = eqCurve() ?: return false
        if (value.size != 7 + 3 * curve.freqs.size) return false
        if (!value.copyOfRange(0, 6).contentEquals(EQ_SET_HEAD) || (value[6].toInt() and 0xFF) != curve.freqs.size) return false
        for (i in curve.freqs.indices) {
            val at = 7 + 3 * i
            val freq = (value[at].toInt() and 0xFF shl 8) or (value[at + 1].toInt() and 0xFF)
            val g = value[at + 2].toInt() and 0xFF
            val gain = if (g < 128) g else 128 - g
            if (freq != curve.freqs[i] || gain !in -curve.maxDb..curve.maxDb) return false
        }
        return true
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val reply = got as? XiaomiFrame ?: return false
        val frame = XiaomiFrame.parse(sent) ?: return false
        return reply.opcode == frame.opcode && reply.sequence == frame.sequence
    }

    override fun feed(bytes: ByteArray): Fed {
        val frames = parser.feed(bytes)
        var changed = false
        val now = mutableListOf<ByteArray>()
        for (frame in frames) guarded {
            changed = (if (frame.isCommand) receiveCommand(frame, now) else receiveAnswer(frame)) || changed
        }
        return Fed(changed, frames.filter { !it.isCommand }, now)
    }

    /** What the earbuds start themselves: their own challenge, which is answered and followed by the pair result, and a changed item. */
    private fun receiveCommand(frame: XiaomiFrame, now: MutableList<ByteArray>): Boolean {
        when (frame.opcode) {
            XiaomiFrame.AUTH_CHECK -> {
                val body = frame.body
                if (frame.app != XiaomiFrame.APP_AUTH || body.size < 17) return false
                now += XiaomiFrame.answer(frame, byteArrayOf(1) + XiaomiAuth.response(body.copyOfRange(1, 17))).bytes()
                now += send(XiaomiFrame.APP_AUTH, XiaomiFrame.AUTH_SEND_RESULT, byteArrayOf(1, 0))
                return false
            }
            // The earbuds' own result, once our answer to their challenge satisfied them: the app answers it with the protocol version
            // (BluetoothAuth.r). Left unanswered, the Redmi Buds 6 Lite closes the channel after about 5 s (issues #531, #551).
            XiaomiFrame.AUTH_SEND_RESULT -> {
                if (frame.app == XiaomiFrame.APP_AUTH && frame.wantsAnswer) now += XiaomiFrame.answer(frame, byteArrayOf(1)).bytes()
                return false
            }
            XiaomiFrame.NOTIFY_CONFIG -> {
                val notified = XiaomiItem.parse(frame.body)
                val changed = notified.fold(false) { acc, item -> apply(item) || acc }
                if (frame.wantsAnswer) now += XiaomiFrame.answer(frame).bytes()
                // The fit test ends itself in the app once the earbuds gave a result: the earbuds are told to stop measuring.
                if (fitRunning && notified.any { it.id == FIT_RESULT } && current.fit != null) {
                    fitRunning = false
                    val stop = writeItem(FIT, byteArrayOf(0))
                    if (allowed(stop)) now += stop
                }
                return changed
            }
        }
        return false
    }

    private fun receiveAnswer(frame: XiaomiFrame): Boolean {
        if (frame.status != 0) return false
        return when (frame.opcode) {
            XiaomiFrame.AUTH_CHECK -> {
                val body = frame.body
                val mine = challenge
                authenticated = mine != null && body.size >= 17 && body.copyOfRange(1, 17).contentEquals(XiaomiAuth.response(mine))
                false
            }
            XiaomiFrame.GET_TARGET_INFO -> receiveTargetInfo(XiaomiTargetInfo.parse(frame.body))
            XiaomiFrame.GET_RUN_INFO -> {
                val before = runInfo
                runInfo = XiaomiTargetInfo.parse(frame.body).items
                before.keys != runInfo.keys || before.any { (k, v) -> !(runInfo[k]?.contentEquals(v) ?: false) }
            }
            XiaomiFrame.GET_CONFIG -> XiaomiItem.parse(frame.body).fold(false) { acc, item -> apply(item) || acc }
            else -> false
        }
    }

    private fun receiveTargetInfo(info: XiaomiTargetInfo): Boolean {
        var changed = false
        name = info.name ?: name
        val vendor = info.vendor
        val id = info.product
        if (vendor != null && id != null) {
            product = vendor.toString(16).padStart(4, '0') + ":" + id.toString(16).padStart(4, '0')
            XiaomiProducts.byIds(vendor, id)?.let { if (listed !== it) { listed = it; changed = true } }
        }
        info.version?.let { changed = put(Command.FIRMWARE_VERSION, Value.Text(it)) || changed }
        val levels = info.batteries
        levels[0]?.let { changed = put(Command.BATTERY_LEFT, Value.Number(it.percent)) || changed }
        levels[1]?.let { changed = put(Command.BATTERY_RIGHT, Value.Number(it.percent)) || changed }
        levels[2]?.let { changed = put(Command.BATTERY_CASE, Value.Number(it.percent)) || changed }
        return changed
    }

    private fun apply(item: XiaomiItem): Boolean {
        val before = items[item.id]
        items[item.id] = item.value
        var changed = before == null || !before.contentEquals(item.value)
        if (item.id == NOISE && item.value.size >= 2) {
            val mode = item.value[0].toInt() and 0xFF
            if (mode in 0..2) changed = put(Command.ANC_MODE, Value.Number(mode)) || changed
        }
        if (item.id == FIT_EXISTS || item.id == FIT_RESULT) {
            val has = items[FIT_EXISTS]?.firstOrNull()?.toInt() == 1 || items[FIT_RESULT] != null
            if (current.fitTest != has) { current = current.copy(fitTest = has, fitSound = has); changed = true }
        }
        if (item.id == FIT_RESULT && item.value.size >= 2) {
            val result = FitResult(fit(item.value[0]), fit(item.value[1]))
            val known = result.left != FitResult.Fit.UNKNOWN || result.right != FitResult.Fit.UNKNOWN
            if (known && fitRunning && current.fit != result) { current = current.copy(fit = result); changed = true }
        }
        return changed
    }

    private fun fit(b: Byte): FitResult.Fit = when (b.toInt()) {
        1 -> FitResult.Fit.GOOD
        2 -> FitResult.Fit.NOT_FIT
        else -> FitResult.Fit.UNKNOWN
    }

    private fun put(command: Command, value: Value): Boolean {
        if (current.values[command] == value) return false
        current = current.copy(values = current.values + (command to value))
        return true
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || !current.supports(command) || value !in 0..2) return null
        val frame = setRunInfo(4, value)
        if (!allowed(frame)) return null
        readBacks += readItems(listOf(NOISE))
        put(Command.ANC_MODE, Value.Number(value))
        items[NOISE]?.let { before -> items[NOISE] = byteArrayOf(value.toByte(), before[1]) }
        return listOf(frame)
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val mode = items[NOISE]?.getOrNull(0)?.toInt()
        if (change is SettingChange.Toggle && change.key == WEAR_DETECTION_KEY) return writeTarget(6, if (change.on) 0 else 1)
        if (change is SettingChange.Toggle && change.key == HOTWORD_KEY) return writeTarget(2, if (change.on) 1 else 0)
        if (change is SettingChange.Toggle && change.on) {
            val function = when (change.key) { SPATIAL_KEY -> 4; "xiaomi_audibility" -> 3; HOTWORD_KEY -> 2; else -> 0 }
            if (function != 0 && restricted(function)) return null
        }
        val write: ByteArray = when {
            change is SettingChange.Press -> return press(change.key)
            change is SettingChange.Toggle && change.key == SCENE_KEY -> {
                val kept = items[SCENE]?.getOrNull(1)?.toInt()?.takeIf { it in SCENE_MODES } ?: 1
                writeItem(SCENE, if (change.on) byteArrayOf(1, kept.toByte()) else byteArrayOf(0))
            }
            change is SettingChange.Toggle && change.key == SPATIAL_KEY -> spatial(0, change.on)
            change is SettingChange.Toggle && change.key == HEAD_TRACKING_KEY -> spatial(3, change.on)
            change is SettingChange.Toggle && change.key.startsWith("xiaomi_cycle_") -> cycleWrite(change.key, change.on) ?: return null
            change is SettingChange.Toggle -> {
                val switch = SWITCHES.firstOrNull { it.key == change.key } ?: return null
                writeItem(switch.id, byteArrayOf(if (change.on) 1 else 0))
            }
            change is SettingChange.Level && change.key.startsWith("xiaomi_case_volume_") ->
                writeItem(CASE_SET, byteArrayOf(1, caseKind(change.key.removePrefix("xiaomi_case_volume_")) ?: return null, change.value.toByte()))
            change is SettingChange.Level && change.key == NOTIFY_VOLUME_KEY -> writeItem(NOTIFY_VOLUME, byteArrayOf(change.value.toByte()))
            change is SettingChange.Choice -> {
                val option = change.option.toIntOrNull() ?: return null
                when {
                    change.key == NOISE_LEVEL_KEY && mode == 1 -> writeItem(NOISE, byteArrayOf(1, option.toByte()))
                    change.key == TRANSPARENCY_LEVEL_KEY && mode == 2 -> writeItem(NOISE, byteArrayOf(2, option.toByte()))
                    change.key == SOUND_EFFECT_KEY -> writeItem(SOUND_EFFECT, byteArrayOf(option.toByte()))
                    change.key == SCENE_MODE_KEY -> writeItem(SCENE, byteArrayOf(1, option.toByte()))
                    change.key == SWIM_KEY -> writeItem(SWIM, byteArrayOf(option.toByte()))
                    change.key == CALL_KEY -> writeItem(CALL, if (option == 0) byteArrayOf(0, 0) else byteArrayOf(1, option.toByte()))
                    change.key == SPATIAL_PREFERENCE_KEY -> spatialPreference(option)
                    change.key == ASSISTANT_DURATION_KEY -> writeItem(ASSISTANT_DURATION, byteArrayOf(option.toByte()))
                    change.key == COMMUTE_KEY -> writeItem(COMMUTE, byteArrayOf(option.toByte()))
                    change.key == SPATIAL_MODE_KEY -> writeItem(SPATIAL_MODE, byteArrayOf(option.toByte()))
                    change.key.startsWith("xiaomi_case_sound_") ->
                        writeItem(CASE_SET, byteArrayOf(0, caseKind(change.key.removePrefix("xiaomi_case_sound_")) ?: return null, option.toByte()))
                    change.key.startsWith("xiaomi_bone_") -> {
                        val slot = BONE_SLOTS.firstOrNull { "xiaomi_bone_${it.name}" == change.key } ?: return null
                        writeItem(BONE, byteArrayOf(0, slot.key.toByte(), slot.operation.toByte(), 0, option.toByte()))
                    }
                    change.key.startsWith("xiaomi_gesture_") -> gestureWrite(change.key, option) ?: return null
                    else -> return null
                }
            }
            else -> return null
        }
        return commit(write)
    }

    private fun caseKind(name: String): Byte? = CASE_KINDS.firstOrNull { it.second == name }?.first?.toByte()

    private fun writeTarget(type: Int, value: Int): List<ByteArray>? {
        val frame = setRunInfo(type, value)
        if (!allowed(frame)) return null
        readBacks += readRunInfo()
        return listOf(frame)
    }

    /** Sends [write] if it is one of the writes allowed, keeping what it says on screen until the read-back. */
    private fun commit(write: ByteArray): List<ByteArray>? {
        if (!allowed(write)) return null
        val item = XiaomiItem.parse(checkNotNull(XiaomiFrame.parse(write)).body).single()
        remember(item)
        readBacks += readItems(listOf(if (item.id == CASE_SET) CASE_SOUND else item.id))
        return listOf(write)
    }

    /** What the screen shows at once for a write: the stored item changes as the earbuds will say it does. */
    private fun remember(item: XiaomiItem) {
        val before = items[item.id]
        when (item.id) {
            GESTURE -> {
                val slot = item.value[0].toInt() and 0xFF
                val held = gestures()[slot] ?: return
                val left = (item.value[1].toInt() and 0xFF).takeIf { it != UNCHANGED } ?: held.first
                val right = (item.value[2].toInt() and 0xFF).takeIf { it != UNCHANGED } ?: held.second
                items[GESTURE] = items[GESTURE]!!.toList().chunked(3).flatMap { chunk ->
                    if ((chunk[0].toInt() and 0xFF) == slot) listOf(slot.toByte(), left.toByte(), right.toByte()) else chunk
                }.toByteArray()
            }
            CYCLE -> if (before != null && before.size >= 2) {
                val left = (item.value[0].toInt() and 0xFF).takeIf { it != UNCHANGED } ?: (before[0].toInt() and 0xFF)
                val right = (item.value[1].toInt() and 0xFF).takeIf { it != UNCHANGED } ?: (before[1].toInt() and 0xFF)
                items[CYCLE] = byteArrayOf(left.toByte(), right.toByte()) + before.copyOfRange(2, before.size)
            }
            FIND -> items[FIND] = item.value
            NOTIFY_VOLUME -> if (before != null && before.size == 4) items[NOTIFY_VOLUME] = item.value + before.copyOfRange(1, 4)
            CUSTOM_EQ -> Unit
            CASE_SET -> {
                val kind = item.value[1].toInt() and 0xFF
                val held = caseHeld().toMutableMap()
                val now = held[kind]?.toMutableList() ?: return
                now[if (item.value[0].toInt() == 0) 0 else 1] = item.value[2].toInt() and 0xFF
                held[kind] = now
                items[CASE_SOUND] = held.entries.flatMap { (k, v) -> listOf(k) + v }.map { it.toByte() }.toByteArray()
            }
            BONE -> {
                val key = item.value[1].toInt() and 0xFF
                val operation = item.value[2].toInt() and 0xFF
                items[BONE] = items[BONE]!!.toList().chunked(5).flatMap { c ->
                    if (c.size == 5 && (c[1].toInt() and 0xFF) == key && (c[2].toInt() and 0xFF) == operation) c.take(4) + item.value[4] else c
                }.toByteArray()
            }
            else -> items[item.id] = item.value
        }
    }

    private fun spatial(bit: Int, on: Boolean): ByteArray {
        val before = spatialBits() ?: 0
        val bits = if (on) before or (1 shl bit) else before and (1 shl bit).inv()
        return writeItem(SPATIAL, byteArrayOf(bits.toByte()))
    }

    private fun spatialPreference(option: Int): ByteArray {
        val before = spatialBits() ?: 0
        return writeItem(SPATIAL, byteArrayOf(((before and 0x06.inv()) or (option and 3 shl 1)).toByte()))
    }

    private fun cycleWrite(key: String, on: Boolean): ByteArray? {
        val parts = key.removePrefix("xiaomi_cycle_").split('_')
        val side = CYCLE_SIDES.indexOf(parts.getOrNull(0))
        val bit = CYCLE_MODES.firstOrNull { it.second == parts.getOrNull(1) }?.first
        if (side < 0 || bit == null) return null
        val before = cycle(side) ?: return null
        val bits = if (on) before or bit else before and bit.inv()
        if (bits !in 1..7) return null
        return writeItem(CYCLE, if (side == 0) byteArrayOf(bits.toByte(), UNCHANGED.toByte()) else byteArrayOf(UNCHANGED.toByte(), bits.toByte()))
    }

    private fun gestureWrite(key: String, action: Int): ByteArray? {
        val parts = key.removePrefix("xiaomi_gesture_").split('_')
        val slot = GESTURE_SLOTS.firstOrNull { it.second == parts.getOrNull(0) }?.first ?: return null
        val left = parts.getOrNull(1) == "left"
        if (!left && parts.getOrNull(1) != "right") return null
        val a = action.toByte()
        val keep = UNCHANGED.toByte()
        return writeItem(GESTURE, if (left) byteArrayOf(slot.toByte(), a, keep) else byteArrayOf(slot.toByte(), keep, a))
    }

    private fun press(key: String): List<ByteArray>? {
        val write = when {
            key == EQ_RESET_KEY -> writeItem(CUSTOM_EQ, EQ_RESET).also { readBacks += readItems(listOf(CUSTOM_EQ, SOUND_EFFECT)) }
            key.startsWith("xiaomi_find_") -> {
                val side = FIND_SIDES.firstOrNull { "xiaomi_find_${it.second}" == key }?.first ?: return null
                val held = items[FIND]?.takeIf { it.size >= 2 } ?: return null
                val playing = held[0].toInt() == 1 && held[1].toInt() == side
                writeItem(FIND, byteArrayOf(if (playing) 0 else 1, side.toByte()))
            }
            else -> return null
        }
        if (!allowed(write)) return null
        val item = XiaomiItem.parse(checkNotNull(XiaomiFrame.parse(write)).body).single()
        remember(item)
        return listOf(write)
    }

    override fun takeReadBacks(): List<ByteArray> = readBacks.toList().also { readBacks.clear() }

    // ---- the fit test (items 60 and 61) ----

    override val fitTest: FitTest? get() = if (current.fitTest) this else null

    override fun startFitTest(): List<ByteArray>? {
        if (!current.fitTest) return null
        val start = writeItem(FIT, byteArrayOf(1))
        if (!allowed(start)) return null
        fitRunning = true
        current = current.copy(fit = null)
        return listOf(start)
    }

    // ---- the custom equalizer (item 55) ----

    override val eqBandsHz: List<Int> get() = eqCurve()?.freqs.orEmpty()
    override val eqRangeDb: Int get() = eqCurve()?.maxDb ?: 10

    /** The earbuds' preset modes are the Sound tab's Equalizer row; this curve is the custom mode. */
    override val eqPresetNames: List<String> get() = emptyList()
    override fun eqPresetFrames(name: String): List<ByteArray>? = null

    override val eqReport: BandEqReport? get() = eqCurve()?.let { BandEqReport(null, it.gains) }
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqConfirmed: Boolean get() = false

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        val curve = eqCurve() ?: return null
        if (gains.size != curve.freqs.size) return null
        var value = EQ_SET_HEAD + byteArrayOf(gains.size.toByte())
        for ((i, freq) in curve.freqs.withIndex()) {
            val gain = gains[i].coerceIn(-curve.maxDb, curve.maxDb)
            value += byteArrayOf((freq shr 8).toByte(), freq.toByte(), (if (gain < 0) -gain + 128 else gain).toByte())
        }
        val frame = writeItem(CUSTOM_EQ, value)
        if (!allowed(frame)) return null
        readBacks += readItems(listOf(CUSTOM_EQ, SOUND_EFFECT))
        return listOf(frame)
    }

    override fun describe(message: ByteArray): String? {
        val frame = XiaomiFrame.parse(message) ?: return null
        val what = OPCODES[frame.opcode] ?: "opcode " + frame.opcode.toString(16)
        val ids = when (frame.opcode) {
            XiaomiFrame.SET_CONFIG -> XiaomiItem.parse(frame.body).map { it.id }
            XiaomiFrame.GET_CONFIG -> frame.body.toList().chunked(2).filter { it.size == 2 }.map { (it[0].toInt() and 0xFF shl 8) or (it[1].toInt() and 0xFF) }
            else -> emptyList()
        }
        return what + ids.joinToString("") { " " + (ITEMS[it] ?: it.toString()) }
    }
}

/** The custom curve's write starts with these six bytes, then the number of bands and each band's frequency and gain. */
private val EQ_SET_HEAD = byteArrayOf(1, 10, 1, 1, 1, 0)
private val EQ_RESET = byteArrayOf(4, 1, 1, 1)

/** The names the connection report uses for what goes out: the table's ids (data/xiaomi/commands.json). */
private val OPCODES = mapOf(
    XiaomiFrame.GET_TARGET_INFO to XiaomiCommands.OP_GET_TARGET_INFO,
    XiaomiFrame.SET_TARGET_INFO to XiaomiCommands.OP_SET_TARGET_INFO,
    XiaomiFrame.GET_RUN_INFO to XiaomiCommands.OP_GET_DEVICE_RUN_INFO,
    XiaomiFrame.SET_CONFIG to XiaomiCommands.OP_SET_DEVICE_CONFIG,
    XiaomiFrame.GET_CONFIG to XiaomiCommands.OP_GET_DEVICE_CONFIG,
    XiaomiFrame.NOTIFY_CONFIG to XiaomiCommands.OP_NOTIFY_DEVICE_CONFIG,
    XiaomiFrame.AUTH_CHECK to XiaomiCommands.OP_AUTH_CHECK,
    XiaomiFrame.AUTH_SEND_RESULT to XiaomiCommands.OP_AUTH_SEND_CALC_RESULT,
)

private val ITEMS = mapOf(
    GESTURE to XiaomiCommands.CONFIG_GESTURE,
    3 to XiaomiCommands.CONFIG_AUTO_ANSWER,
    4 to XiaomiCommands.CONFIG_MULTIPOINT,
    SOUND_EFFECT to XiaomiCommands.CONFIG_SOUND_EFFECT,
    FIND to XiaomiCommands.CONFIG_FIND_DEVICE,
    CYCLE to XiaomiCommands.CONFIG_NOISE_CYCLE,
    NOISE to XiaomiCommands.CONFIG_NOISE_LEVEL,
    WEAR to XiaomiCommands.CONFIG_WEAR_STATUS,
    CALL to XiaomiCommands.CONFIG_CALL_LISTENER,
    SPATIAL to XiaomiCommands.CONFIG_SPATIAL_AUDIO,
    36 to XiaomiCommands.CONFIG_VIRTUAL_SURROUND,
    37 to XiaomiCommands.CONFIG_AUTO_NOISE,
    41 to XiaomiCommands.CONFIG_ADAPTIVE_SENSE,
    47 to XiaomiCommands.CONFIG_LOW_LATENCY,
    SCENE to XiaomiCommands.CONFIG_SCENE_RENDERING,
    CUSTOM_EQ to XiaomiCommands.CONFIG_CUSTOM_EQUALIZER,
    58 to XiaomiCommands.CONFIG_NOTIFY_SOUND,
    59 to XiaomiCommands.CONFIG_PERSONALIZED_NOISE,
    FIT to XiaomiCommands.CONFIG_FIT_TEST,
    FIT_RESULT to XiaomiCommands.CONFIG_FIT_RESULT,
    FIT_EXISTS to XiaomiCommands.CONFIG_FIT_EXISTS,
    72 to XiaomiCommands.CONFIG_ADAPTIVE_VOLUME,
    NOTIFY_VOLUME to XiaomiCommands.CONFIG_NOTIFY_VOLUME,
    SWIM to XiaomiCommands.CONFIG_SWIM_LENGTH,
)
