package io.github.omegadestroyer.pairfree.protocol.vivo

import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/**
 * vivo and iQOO's GAIA session (docs/vivo/PROTOCOL.md), written from com.vivo.vivotws 2.2.41.9: the fourteen reads VivoDataHandlerHelper.b(int) sends on
 * connect, as plain switches and two choices (the noise mode and, while it cancels noise, its depth), plus the touch-gesture family below. Every command id
 * is EarbudSettingsFetcher's own GAIA number (data/vivo/commands.json; every GET is its SET plus 256, confirmed for each pair); [allowed] is exactly that
 * closed list. Not tried on any device: whether vivo's vendor-27 reads answer without the vendor-10 negotiation VivoDataHandlerHelper also sends is an open
 * item (data/completeness.json vivo-negotiation), since that handshake's payload was not confirmed read this pass and PairFree does not send it speculatively.
 *
 * The touch gestures share one GAIA command (561 read, 305 write) for three sub-features, keyed by a sub-type byte in the payload itself
 * (p325y8.b.b's case 24/33/47, which sends [5]/[6]/[7] on 561; the device's answer, and 305's own write-ack, both decode through
 * EarbudSettingsFetcher.receiveLongPressACK the same way): 5 is the left/right long-press action, 6 is left/right triple-press, 7 is the four physical-button
 * slots of vivo's over-ear headphones. Double-click (command 514 read, 258 write) and the touch quick-action bitmask (592 read, 336 write) are each their own
 * command, but still carry more than the single byte the rest of this session's commands do, so they bypass the generic single-byte [values] map like the
 * sub-typed ones; [COMPOSITE_IDS] is exactly that set.
 *
 * Every reply here (plain single-byte or composite) carries a leading status byte the SET side never writes, confirmed this pass against `V5.b`'s own
 * incoming-frame constructor and the dozen `receiveXxxACK` methods that all read their value starting at `bArr[1]` (docs/vivo/PROTOCOL.md section 4): the
 * generic single-byte path reads [values] at `payload.getOrNull(1)`, not `payload[0]`. The stem's swipe-volume gesture, the preferred hi-res codec index and
 * the four shared audio-effect presets ([VOLUME_ADJUST_OPTIONS], [HQ_CODEC_OPTIONS], [AUDIO_EFFECT_PRESETS]) are plain single-byte Choice commands and need no
 * place in [COMPOSITE_IDS]; [SIMPLE_CHOICES] is what [changeSimpleChoice] writes them through.
 */
public class VivoSession(public val model: VivoModel?) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current

    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 40L, pollMs = 30_000L)

    /** The last value of each plain single-byte command, by its id in data/vivo/commands.json; absent until its read answers. */
    private val values = HashMap<String, Int>()

    /** The last payload of each answer, for the device report. */
    public val answered: MutableMap<String, ByteArray> = LinkedHashMap()

    public var received: Int = 0
        private set

    private val parser = VivoParser()
    private val reads = ArrayList<ByteArray>()

    // The touch-gesture family's own state: two bytes per pair, or four for the headwear buttons, none of which fit the generic single-byte [values] map.
    private var longPressLeft: Int? = null
    private var longPressRight: Int? = null
    private var triplePressLeft: Int? = null
    private var triplePressRight: Int? = null
    private var headwearPwrDouble: Int? = null
    private var headwearPwrTriple: Int? = null
    private var headwearAncClick: Int? = null
    private var headwearAncDouble: Int? = null
    private var doubleClickLeft: Int? = null
    private var doubleClickRight: Int? = null
    private var touchButtonGroup: Int? = null
    private var touchButtonMask: Int? = null

    private fun readBack(vararg messages: ByteArray) {
        reads.addAll(messages)
    }

    override fun takeReadBacks(): List<ByteArray> = reads.toList().also { reads.clear() }

    override val groups: List<SettingGroup>
        get() {
            fun toggle(id: String): Setting? = values[id]?.let { Setting.Toggle(key(id), it != 0) }
            fun choice(id: String, raw: Int?, table: List<Pair<Int, String>>): Setting? =
                raw?.let { Setting.Choice(key(id), table.firstOrNull { it.first == raw }?.second, table.map { it.second }) }
            val noise = listOfNotNull(
                values[VivoCommands.ANC_MODE]?.let { raw ->
                    Setting.Choice(key(VivoCommands.ANC_MODE), ANC_MODES.firstOrNull { it.first == raw }?.second, ANC_MODES.map { it.second })
                },
                if (values[VivoCommands.ANC_MODE] == ANC_ON) values[VivoCommands.ANC_LEVEL]?.let { raw ->
                    Setting.Choice(key(VivoCommands.ANC_LEVEL), ANC_LEVELS.getOrNull(raw), ANC_LEVELS)
                } else null,
                toggle(VivoCommands.NOISE_ANTI_WIND),
                toggle(VivoCommands.SINGLE_EAR_ANC),
            )
            val sound = listOfNotNull(toggle(VivoCommands.SPATIAL_AUDIO))
            val controls = CONTROL_TOGGLES.mapNotNull(::toggle) + listOfNotNull(
                choice("long_press_left", longPressLeft, LONG_PRESS_ACTIONS),
                choice("long_press_right", longPressRight, LONG_PRESS_ACTIONS),
                choice("triple_press_left", triplePressLeft, TRIPLE_PRESS_ACTIONS),
                choice("triple_press_right", triplePressRight, TRIPLE_PRESS_ACTIONS),
                choice("double_click_left", doubleClickLeft, DOUBLE_CLICK_ACTIONS),
                doubleClickRight?.let { raw ->
                    Setting.Choice(key("double_click_right"), DOUBLE_CLICK_ACTIONS.firstOrNull { it.first == raw - DOUBLE_CLICK_RIGHT_OFFSET }?.second, DOUBLE_CLICK_ACTIONS.map { it.second })
                },
                choice("headwear_pwr_double", headwearPwrDouble, HEADWEAR_POWER_ACTIONS),
                choice("headwear_pwr_triple", headwearPwrTriple, HEADWEAR_POWER_ACTIONS),
                choice("headwear_anc_click", headwearAncClick, HEADWEAR_ANC_CLICK_ACTIONS),
                choice("headwear_anc_double", headwearAncDouble, HEADWEAR_ANC_DOUBLE_ACTIONS),
                touchButtonMask?.let { mask -> Setting.Toggle(key("touch_reject_calls"), mask and TOUCH_BIT_REJECT_CALLS != 0) },
                touchButtonMask?.let { mask -> Setting.Toggle(key("touch_answer_calls"), mask and TOUCH_BIT_ANSWER_CALLS != 0) },
                touchButtonMask?.let { mask -> Setting.Toggle(key("touch_play_pause"), mask and TOUCH_BIT_PLAY_PAUSE != 0) },
                touchButtonMask?.let { mask -> Setting.Toggle(key("touch_call_recording"), mask and TOUCH_BIT_CALL_RECORDING != 0) },
                touchButtonMask?.let { mask -> Setting.Toggle(key("touch_photo"), mask and TOUCH_BIT_PHOTO != 0) },
                choice(VivoCommands.VOLUME_ADJUST, values[VivoCommands.VOLUME_ADJUST], VOLUME_ADJUST_OPTIONS),
                choice(VivoCommands.HQ_CODEC_INDEX, values[VivoCommands.HQ_CODEC_INDEX], HQ_CODEC_OPTIONS),
                choice(VivoCommands.AUDIO_EFFECT, values[VivoCommands.AUDIO_EFFECT], AUDIO_EFFECT_PRESETS),
            )
            val device = DEVICE_TOGGLES.mapNotNull(::toggle)
            return listOfNotNull(
                group(GROUP_NOISE, SettingTab.SOUND, noise),
                group(GROUP_SOUND, SettingTab.SOUND, sound),
                group(GROUP_OTHER, SettingTab.CONTROLS, controls),
                group(GROUP_OTHER, SettingTab.DEVICE, device),
            )
        }

    private fun group(key: String, tab: SettingTab, settings: List<Setting>): SettingGroup? = if (settings.isEmpty()) null else SettingGroup(key, tab, settings)

    override fun start(): List<ByteArray> = VivoCommands.ALL.filter { it.id !in COMPOSITE_IDS }.map { read(it.id) } + listOf(
        readSubtype(VivoCommands.LONG_PRESS, LONG_PRESS_SUBTYPE),
        readSubtype(VivoCommands.TRIPLE_PRESS, TRIPLE_PRESS_SUBTYPE),
        readSubtype(VivoCommands.HEADWEAR_PRESS, HEADWEAR_SUBTYPE),
        read(VivoCommands.DOUBLE_CLICK),
        read(VivoCommands.TOUCH_BUTTON),
    )

    override fun bytes(message: ByteArray): ByteArray = message

    override fun describe(message: ByteArray): String = message.hexLine()

    override fun allowed(message: ByteArray): Boolean {
        val packets = VivoParser().feed(message)
        if (packets.size != 1) return false
        val packet = packets.single()
        if (packet.vendor != VivoWire.VENDOR) return false
        return VivoCommands.ALL.any { it.get == packet.command || it.set == packet.command }
    }

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val asked = VivoParser().feed(sent).singleOrNull() ?: return false
        return got == asked.command
    }

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = ArrayList<Any>()
        for (packet in parser.feed(bytes)) guarded {
            if (packet.vendor != VivoWire.VENDOR || !packet.isReply) return@guarded
            answers.add(packet.asked)
            when (packet.asked) {
                commandOf(VivoCommands.LONG_PRESS).get -> {
                    if (feedLongPressFamily(packet.payload)) changed = true
                    return@guarded
                }
                commandOf(VivoCommands.DOUBLE_CLICK).get -> {
                    if (feedDoubleClick(packet.payload)) changed = true
                    return@guarded
                }
                commandOf(VivoCommands.TOUCH_BUTTON).get -> {
                    if (feedTouchButton(packet.payload)) changed = true
                    return@guarded
                }
            }
            val command = VivoCommands.ALL.firstOrNull { it.id !in COMPOSITE_IDS && it.get == packet.asked } ?: return@guarded
            // Every receiveXxxACK method in EarbudSettingsFetcher reads the value at bArr[1], never bArr[0] (receiveAncStateACK, receiveHearingProtectionSwitch
            // and the rest); V5.b's incoming-frame constructor shows bArr is exactly this payload (no PairFree-side shift), while its outgoing SET builder
            // (p325y8.b.d's final case) returns a bare one-byte array with no such byte. So every reply here carries a leading status byte (GAIA's own
            // convention: ACK payloads are [status, ...params]) that the write side never sends; payload[1] is the value, not payload[0].
            val value = packet.payload.getOrNull(1)?.toInt()?.and(0xFF) ?: return@guarded
            values[command.id] = value
            answered[command.id] = packet.payload
            changed = true
        }
        return Fed(changed, answers)
    }

    /** [packet.payload]'s byte 1 is the sub-type (5 long-press, 6 triple-press, 7 the headwear buttons); EarbudSettingsFetcher.receiveLongPressACK. */
    private fun feedLongPressFamily(payload: ByteArray): Boolean {
        if (payload.size < 2) return false
        return when (payload[1].toInt() and 0xFF) {
            LONG_PRESS_SUBTYPE -> {
                if (payload.size < 4) false else {
                    longPressLeft = payload[2].toInt() and 0xFF
                    longPressRight = payload[3].toInt() and 0xFF
                    true
                }
            }
            TRIPLE_PRESS_SUBTYPE -> {
                if (payload.size < 4) false else {
                    triplePressLeft = payload[2].toInt() and 0xFF
                    triplePressRight = payload[3].toInt() and 0xFF
                    true
                }
            }
            HEADWEAR_SUBTYPE -> {
                if (payload.size < 6) false else {
                    headwearPwrDouble = payload[2].toInt() and 0xFF
                    headwearPwrTriple = payload[3].toInt() and 0xFF
                    headwearAncClick = payload[4].toInt() and 0xFF
                    headwearAncDouble = payload[5].toInt() and 0xFF
                    true
                }
            }
            else -> false
        }
    }

    /** receiveDoubleClickStartACK: payload[1] is the left ear's action, payload[2] the right ear's (already offset by [DOUBLE_CLICK_RIGHT_OFFSET]). */
    private fun feedDoubleClick(payload: ByteArray): Boolean {
        if (payload.size < 3) return false
        doubleClickLeft = payload[1].toInt() and 0xFF
        doubleClickRight = payload[2].toInt() and 0xFF
        return true
    }

    /** receiveQuickTouchButtonACK: payload[1] is the group id (sent back unchanged), payload[2] the switch bitmask. */
    private fun feedTouchButton(payload: ByteArray): Boolean {
        if (payload.size < 3) return false
        touchButtonGroup = payload[1].toInt() and 0xFF
        touchButtonMask = payload[2].toInt() and 0xFF
        return true
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (change is SettingChange.Choice && change.key == key(VivoCommands.ANC_MODE)) {
            val raw = ANC_MODES.firstOrNull { it.second == change.option }?.first ?: return null
            values[VivoCommands.ANC_MODE] = raw
            readBack(read(VivoCommands.ANC_MODE))
            return listOf(write(VivoCommands.ANC_MODE, raw))
        }
        if (change is SettingChange.Choice && change.key == key(VivoCommands.ANC_LEVEL)) {
            val raw = ANC_LEVELS.indexOf(change.option)
            if (raw < 0) return null
            values[VivoCommands.ANC_LEVEL] = raw
            readBack(read(VivoCommands.ANC_LEVEL))
            return listOf(write(VivoCommands.ANC_LEVEL, raw))
        }
        if (change is SettingChange.Choice) {
            changeLongPress(change)?.let { return it }
            changeTriplePress(change)?.let { return it }
            changeDoubleClick(change)?.let { return it }
            changeHeadwearPower(change)?.let { return it }
            changeHeadwearAnc(change)?.let { return it }
            changeSimpleChoice(change)?.let { return it }
        }
        if (change is SettingChange.Toggle) {
            changeTouchButton(change)?.let { return it }
            val id = ALL_TOGGLES.firstOrNull { key(it) == change.key } ?: return null
            val raw = if (change.on) 1 else 0
            values[id] = raw
            readBack(read(id))
            return listOf(write(id, raw))
        }
        return null
    }

    private fun changeLongPress(change: SettingChange.Choice): List<ByteArray>? {
        val left = change.key == key("long_press_left")
        val right = change.key == key("long_press_right")
        if (!left && !right) return null
        val raw = LONG_PRESS_ACTIONS.firstOrNull { it.second == change.option }?.first ?: return null
        val otherLeft = longPressLeft ?: return null
        val otherRight = longPressRight ?: return null
        val newLeft = if (left) raw else otherLeft
        val newRight = if (right) raw else otherRight
        longPressLeft = newLeft
        longPressRight = newRight
        readBack(readSubtype(VivoCommands.LONG_PRESS, LONG_PRESS_SUBTYPE))
        return listOf(writeLongPress(newLeft, newRight))
    }

    private fun changeTriplePress(change: SettingChange.Choice): List<ByteArray>? {
        val left = change.key == key("triple_press_left")
        val right = change.key == key("triple_press_right")
        if (!left && !right) return null
        val raw = TRIPLE_PRESS_ACTIONS.firstOrNull { it.second == change.option }?.first ?: return null
        val otherLeft = triplePressLeft ?: return null
        val otherRight = triplePressRight ?: return null
        val newLeft = if (left) raw else otherLeft
        val newRight = if (right) raw else otherRight
        triplePressLeft = newLeft
        triplePressRight = newRight
        readBack(readSubtype(VivoCommands.TRIPLE_PRESS, TRIPLE_PRESS_SUBTYPE))
        return listOf(writeTriplePress(newLeft, newRight))
    }

    private fun changeDoubleClick(change: SettingChange.Choice): List<ByteArray>? {
        val left = change.key == key("double_click_left")
        val right = change.key == key("double_click_right")
        if (!left && !right) return null
        val raw = DOUBLE_CLICK_ACTIONS.firstOrNull { it.second == change.option }?.first ?: return null
        val side = if (left) raw else raw + DOUBLE_CLICK_RIGHT_OFFSET
        if (left) doubleClickLeft = side else doubleClickRight = side
        readBack(read(VivoCommands.DOUBLE_CLICK))
        return listOf(write(VivoCommands.DOUBLE_CLICK, side))
    }

    private fun changeHeadwearPower(change: SettingChange.Choice): List<ByteArray>? {
        val isDouble = change.key == key("headwear_pwr_double")
        val isTriple = change.key == key("headwear_pwr_triple")
        if (!isDouble && !isTriple) return null
        val raw = HEADWEAR_POWER_ACTIONS.firstOrNull { it.second == change.option }?.first ?: return null
        val pd = headwearPwrDouble ?: return null
        val pt = headwearPwrTriple ?: return null
        val ac = headwearAncClick ?: return null
        val ad = headwearAncDouble ?: return null
        val newPd = if (isDouble) raw else pd
        val newPt = if (isTriple) raw else pt
        headwearPwrDouble = newPd
        headwearPwrTriple = newPt
        readBack(readSubtype(VivoCommands.HEADWEAR_PRESS, HEADWEAR_SUBTYPE))
        return listOf(writeHeadwear(newPd, newPt, ac, ad))
    }

    private fun changeHeadwearAnc(change: SettingChange.Choice): List<ByteArray>? {
        val isClick = change.key == key("headwear_anc_click")
        val isDoubleClick = change.key == key("headwear_anc_double")
        if (!isClick && !isDoubleClick) return null
        val table = if (isClick) HEADWEAR_ANC_CLICK_ACTIONS else HEADWEAR_ANC_DOUBLE_ACTIONS
        val raw = table.firstOrNull { it.second == change.option }?.first ?: return null
        val pd = headwearPwrDouble ?: return null
        val pt = headwearPwrTriple ?: return null
        val ac = headwearAncClick ?: return null
        val ad = headwearAncDouble ?: return null
        val newAc = if (isClick) raw else ac
        val newAd = if (isDoubleClick) raw else ad
        headwearAncClick = newAc
        headwearAncDouble = newAd
        readBack(readSubtype(VivoCommands.HEADWEAR_PRESS, HEADWEAR_SUBTYPE))
        return listOf(writeHeadwear(pd, pt, newAc, newAd))
    }

    /** The three plain single-byte Choice commands (volume_adjust, hq_codec_index, audio_effect): [SIMPLE_CHOICES] maps each to its table. */
    private fun changeSimpleChoice(change: SettingChange.Choice): List<ByteArray>? {
        val (id, table) = SIMPLE_CHOICES.entries.firstOrNull { key(it.key) == change.key } ?: return null
        val raw = table.firstOrNull { it.second == change.option }?.first ?: return null
        values[id] = raw
        readBack(read(id))
        return listOf(write(id, raw))
    }

    private fun changeTouchButton(change: SettingChange.Toggle): List<ByteArray>? {
        val bit = TOUCH_BIT_KEYS.firstOrNull { key(it.second) == change.key }?.first ?: return null
        val mask = touchButtonMask ?: return null
        val group = touchButtonGroup ?: 0
        val newMask = if (change.on) mask or bit else mask and bit.inv()
        touchButtonMask = newMask
        readBack(read(VivoCommands.TOUCH_BUTTON))
        return listOf(writeTouchButton(group, newMask))
    }

    /** [VivoCommands.SPATIAL_AUDIO] keeps the shared, unprefixed row key (data/shared/rows.json): the screens already know its words. */
    private fun key(id: String): String = if (id == VivoCommands.SPATIAL_AUDIO) "spatial_audio" else "vivo_$id"

    private fun commandOf(id: String) = VivoCommands.ALL.first { it.id == id }

    private fun read(id: String): ByteArray = VivoPacket(VivoWire.VENDOR, commandOf(id).get).bytes()

    private fun readSubtype(id: String, subtype: Int): ByteArray = VivoPacket(VivoWire.VENDOR, commandOf(id).get, byteArrayOf(subtype.toByte())).bytes()

    private fun write(id: String, value: Int): ByteArray {
        val set = requireNotNull(commandOf(id).set) { "$id has no write" }
        return VivoPacket(VivoWire.VENDOR, set, byteArrayOf(value.toByte())).bytes()
    }

    private fun writeLongPress(left: Int, right: Int): ByteArray =
        VivoPacket(VivoWire.VENDOR, requireNotNull(commandOf(VivoCommands.LONG_PRESS).set), byteArrayOf(LONG_PRESS_SUBTYPE.toByte(), left.toByte(), right.toByte())).bytes()

    private fun writeTriplePress(left: Int, right: Int): ByteArray =
        VivoPacket(VivoWire.VENDOR, requireNotNull(commandOf(VivoCommands.TRIPLE_PRESS).set), byteArrayOf(TRIPLE_PRESS_SUBTYPE.toByte(), left.toByte(), right.toByte())).bytes()

    private fun writeHeadwear(pwrDouble: Int, pwrTriple: Int, ancClick: Int, ancDouble: Int): ByteArray =
        VivoPacket(
            VivoWire.VENDOR,
            requireNotNull(commandOf(VivoCommands.HEADWEAR_PRESS).set),
            byteArrayOf(HEADWEAR_SUBTYPE.toByte(), pwrDouble.toByte(), pwrTriple.toByte(), ancClick.toByte(), ancDouble.toByte()),
        ).bytes()

    private fun writeTouchButton(group: Int, mask: Int): ByteArray =
        VivoPacket(VivoWire.VENDOR, requireNotNull(commandOf(VivoCommands.TOUCH_BUTTON).set), byteArrayOf(group.toByte(), mask.toByte())).bytes()

    public companion object {
        /** The shared noise-control, sound and catch-all groups (data/shared/rows.json): a new brand needs no group string of its own for these. */
        public const val GROUP_NOISE: String = "noise"
        public const val GROUP_SOUND: String = "sound"
        public const val GROUP_OTHER: String = "other"

        private const val ANC_ON = 1

        /** The noise control's values in S8.b (NoiseInsertHandler): off, cancelling, transparency, adaptive. Sparse, so kept as pairs rather than a plain list. */
        public val ANC_MODES: List<Pair<Int, String>> = listOf(0 to "off", 1 to "anc", 2 to "transparency", 4 to "adaptive")

        /** The depth under noise cancelling, in the order strings.xml names them: mild, standard, balanced, deep. */
        public val ANC_LEVELS: List<String> = listOf("mild", "standard", "balanced", "deep")

        /** Voice and conversation switches, shown on the Controls tab. */
        public val CONTROL_TOGGLES: List<String> = listOf(VivoCommands.TALKBACK_RECOGNITION, VivoCommands.SELF_SPEECH_RECOGNITION, VivoCommands.QUICK_VOICE)

        /** Wear, safety and performance switches shown on the Device tab. */
        public val DEVICE_TOGGLES: List<String> = listOf(
            VivoCommands.HEARING_PROTECTION, VivoCommands.LOW_LATENCY_GAMING, VivoCommands.WEAR_MONITOR,
            VivoCommands.DROP_REMINDER, VivoCommands.LEFT_RIGHT_AUTO_ADAPT, VivoCommands.VOLUME_AUTO_ADAPT,
        )

        /** Every plain single-byte toggle id: the noise-group ones built inline plus [CONTROL_TOGGLES] and [DEVICE_TOGGLES]. */
        public val ALL_TOGGLES: List<String> = listOf(VivoCommands.NOISE_ANTI_WIND, VivoCommands.SINGLE_EAR_ANC, VivoCommands.SPATIAL_AUDIO) + CONTROL_TOGGLES + DEVICE_TOGGLES

        /** The five commands whose reply carries more than one value, so they bypass the generic single-byte [values] map (see the class comment). */
        public val COMPOSITE_IDS: Set<String> = setOf(
            VivoCommands.LONG_PRESS, VivoCommands.TRIPLE_PRESS, VivoCommands.HEADWEAR_PRESS, VivoCommands.DOUBLE_CLICK, VivoCommands.TOUCH_BUTTON,
        )

        /** The sub-type byte p325y8.b.b puts at payload[0] of the 561 read / 305 write, confirmed against EarbudSettingsFetcher.receiveLongPressACK. */
        public const val LONG_PRESS_SUBTYPE: Int = 5
        public const val TRIPLE_PRESS_SUBTYPE: Int = 6
        public const val HEADWEAR_SUBTYPE: Int = 7

        /** double_click_entries_values_right* is double_click_entries_values_left* shifted by this (res/values/arrays.xml). */
        public const val DOUBLE_CLICK_RIGHT_OFFSET: Int = 16

        /** res/xml/touch_operation_new_layout.xml's long_press_entries_values_left/right, identical for both ears. */
        public val LONG_PRESS_ACTIONS: List<Pair<Int, String>> = listOf(
            8 to "anc_toggle", 9 to "transparency_toggle", 10 to "anc_transparency_switch", 11 to "anc_off_transparency_switch", 255 to "none",
        )

        /** triple_click_press_values and com.bumptech.glide.d.R() (getTripleClickPress), identical for both ears; value 13 (a Jovi shortcut) is left out. */
        public val TRIPLE_PRESS_ACTIONS: List<Pair<Int, String>> = listOf(
            1 to "volume_up", 2 to "volume_down", 3 to "voice_assistant", 5 to "translation_mode", 6 to "previous_track", 7 to "next_track", 255 to "none",
        )

        /** double_click_entries_values_left* (the right ear's values are these plus [DOUBLE_CLICK_RIGHT_OFFSET]). */
        public val DOUBLE_CLICK_ACTIONS: List<Pair<Int, String>> = listOf(
            0 to "voice_assistant", 1 to "play_pause", 2 to "previous_track", 3 to "next_track", 5 to "translation_mode", 6 to "none",
        )

        /** head_wear_power_click_press_values / power_button_click_entries, shared by the power button's double- and triple-click slots. */
        public val HEADWEAR_POWER_ACTIONS: List<Pair<Int, String>> = listOf(
            1 to "play_pause", 2 to "previous_track", 3 to "next_track", 4 to "voice_assistant", 255 to "none",
        )

        /** head_wear_anc_click_press_values / noise_button_click_entries, the noise-control button's single click. */
        public val HEADWEAR_ANC_CLICK_ACTIONS: List<Pair<Int, String>> = listOf(
            1 to "anc_toggle", 2 to "transparency_toggle", 3 to "anc_transparency_switch", 4 to "anc_off_transparency_switch", 255 to "none",
        )

        /** head_wear_anc_double_click_press_values / noise_button_double_click_entries, the noise-control button's double click (the ambient light). */
        public val HEADWEAR_ANC_DOUBLE_ACTIONS: List<Pair<Int, String>> = listOf(
            1 to "light_steady_toggle", 2 to "light_breathing_toggle", 3 to "light_steady_breathing_switch", 4 to "light_steady_off_breathing_switch", 255 to "none",
        )

        /** volume_adjustment_entries/_values (res/values/arrays.xml): the earbud stem's swipe-to-adjust-volume gesture. */
        public val VOLUME_ADJUST_OPTIONS: List<Pair<Int, String>> = listOf(
            0 to "none", 1 to "swipe_left", 2 to "swipe_right", 3 to "swipe_left_right",
        )

        /** vivo_bluetooth_a2dp_codec_names (res/values/arrays.xml): the preferred hi-res codec index. */
        public val HQ_CODEC_OPTIONS: List<Pair<Int, String>> = listOf(
            0 to "off", 1 to "aptx_adaptive", 2 to "aptx_lossless", 3 to "ldac", 4 to "aac", 5 to "lhdc",
        )

        /** tws_audio_effect_click_entries_values/_modified (res/values/arrays.xml): the four presets every per-model variant shares. */
        public val AUDIO_EFFECT_PRESETS: List<Pair<Int, String>> = listOf(
            0 to "standard", 1 to "clear_voice", 2 to "mega_bass", 3 to "crisp_high_pitch",
        )

        /** The plain single-byte Choice commands, each backed by its own table above; read generically, written through [changeSimpleChoice]. */
        public val SIMPLE_CHOICES: Map<String, List<Pair<Int, String>>> = mapOf(
            VivoCommands.VOLUME_ADJUST to VOLUME_ADJUST_OPTIONS,
            VivoCommands.HQ_CODEC_INDEX to HQ_CODEC_OPTIONS,
            VivoCommands.AUDIO_EFFECT to AUDIO_EFFECT_PRESETS,
        )

        /** ButtonPreferencesController (Mc/a.java)'s bitmask bits, and the row key each toggles. */
        public const val TOUCH_BIT_REJECT_CALLS: Int = 1
        public const val TOUCH_BIT_ANSWER_CALLS: Int = 2
        public const val TOUCH_BIT_PLAY_PAUSE: Int = 4
        public const val TOUCH_BIT_CALL_RECORDING: Int = 8
        public const val TOUCH_BIT_PHOTO: Int = 32
        public val TOUCH_BIT_KEYS: List<Pair<Int, String>> = listOf(
            TOUCH_BIT_REJECT_CALLS to "touch_reject_calls",
            TOUCH_BIT_ANSWER_CALLS to "touch_answer_calls",
            TOUCH_BIT_PLAY_PAUSE to "touch_play_pause",
            TOUCH_BIT_CALL_RECORDING to "touch_call_recording",
            TOUCH_BIT_PHOTO to "touch_photo",
        )
    }
}
