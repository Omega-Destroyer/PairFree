package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import kotlin.math.roundToInt
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/** Baseus inner BA/AA commands, with the envelope selected from the APK model table. */
public class BaseusTalk(
    private val product: BaseusProduct,
    private val maxWrite: Int = Int.MAX_VALUE,
    bc1Store: Bc1Store? = null,
    /** The Unix time in seconds, for the headphones with a screen. */
    private val epochSeconds: () -> Long? = { null },
) : SessionTalk<ByteArray>(), BandEq {
    /** Quick call, the hearing break reminder, personalised cancelling and the high-resolution codec read: BaseusExtras.kt. */
    private val extras = BaseusExtras(product)
    private val bc1 = if (product.name == "Baseus Bass BC1") BaseusBc1(bc1Store) else null
    public val bc1Report: String? get() = bc1?.report

    private val flags = mutableMapOf<Int, Int>()
    private val childChoices = mutableMapOf<Triple<Int, Int, Int>, List<Int>>()
    private val assignments = mutableMapOf<Triple<Int, Int, Int>, Int>()
    private val switches = SWITCHES.filter { it.control in product.controls || (it.control == AUTO_SIDES_CONTROL && product.name in AUTO_SIDES) }
        .distinctBy { it.key }
    private val soundFit = if (product.modernEarbudPanel) BaseusSoundFit() else null
    private val supportsBalance = product.modernEarbudPanel || product.name == "Baseus Inspire XH1"
    private var balance: Int? = null
    private val peers = if ("Smart connection" in product.controls) BaseusPeers() else null
    private val lamp = BaseusLamp.forModel(product.name)
    private val frames = BaseusFrameReader(0x78, 0x9c)
    private val raw = BaseusRawReader(::replySize)
    private var anc: Int? = null
    private var scene: Int? = null
    private var transparencyType: Int? = null
    private val ancProfile: BaseusAnc? get() = BaseusAnc.forModel(product.name, state.firmware?.text)
    private val ancStrengths: IntRange get() = ancProfile?.strengths ?: IntRange.EMPTY
    private val hasDynamicSound = "Dynamic sound" in product.controls
    private var dynamicMode: Int? = null
    private var dynamicLevel: Int? = null
    private var spatial: Int? = null
    private var eqId: Int? = null
    private var eqChannel = 0
    private var pendingCurve: List<Int>? = null
    private var acknowledgedCurve: List<Int>? = null
    private var hearingLimit: Int? = null
    private var v2 = false

    private val hasFind = "Find device" in product.controls
    /** The models whose settings page has the left and right adaptation (`BA 3F` read, `BA 4A` write). */
    private val hasAutoSides = product.name in AUTO_SIDES
    /** The models with the ear tip usage counter (`BA 6A` read, `BA 6B 01` reset). */
    private val hasTipCounter = product.name in TIP_COUNTER
    private var tipSeconds: Long? = null

    /** The last reply to each read, for the device report; the paired devices' list never goes in. */
    public val replies: Map<String, ByteArray> get() = kept
    private val kept = linkedMapOf<String, ByteArray>()

    override var state: EarbudState = EarbudState()
        private set

    override val pacing: Pacing = Pacing(gapMs = 120)
    public val eqAvailable: Boolean get() = eqReady && (eqBandsHz.isNotEmpty() || eqPresetNames.isNotEmpty())
    private val eqReady: Boolean get() =
        eqId != null && eqChannel == 0 && !extras.highResolution && bc1?.eqAllowed != false &&
            ("Spatial audio" !in product.controls || spatial == 0)

    override val eq: Any? get() = if (eqAvailable) eqReport ?: true else null
    override val eqBandsHz: List<Int> get() = if (product.eqMode != BaseusEqMode.FILTER_ROWS || maxWrite < 67) emptyList()
        else if (product.alternateGrid) ALTERNATE_HZ else STANDARD_HZ
    override val eqRangeDb: Int get() = 6
    private val defaultQs: List<Int> get() = if (product.alternateGrid) ALTERNATE_Q else List(8) { 10 }
    override val eqBaseBands: List<EqBand> get() = eqBandsHz.mapIndexed { i, hz -> EqBand(hz, defaultQs[i] / 10.0, 0.0) }

    /** Each band's row carries its frequency and its Q in tenths. */
    override val eqTuning: EqTuning? get() = EqTuning().takeIf { eqBandsHz.isNotEmpty() }
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqReportsCustom: Boolean get() = false
    override val eqConfirmed: Boolean get() = false
    override val eqPresetNames: List<String> get() = presets().map { it.name }.distinct()
    override val eqReport: BandEqReport? get() = when (val id = eqId) {
        null -> null
        101 -> BandEqReport(null, acknowledgedCurve)
        else -> presets().firstOrNull { it.id == id }?.let { BandEqReport(it.name, null) }
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? =
        presets().singleOrNull { it.name == name }?.let { presetFrames(it) + listOf(ba(0x30)) }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = custom(gains, null)

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? =
        if (tune.size != eqBandsHz.size) null else custom(gains.map { it.roundToInt() }, tune)

    private fun custom(gains: List<Int>, tune: List<EqBandTune>?): List<ByteArray>? {
        if (!eqReady || gains.isEmpty() || gains.size != eqBandsHz.size || gains.any { it !in -6..6 }) return null
        val qs = tune?.map { (it.q * 10 + 0.5).toInt() } ?: defaultQs
        val message = ba(0x31, 101) + eqBandsHz.indices.flatMap { i ->
            val hz = tune?.get(i)?.hz ?: eqBandsHz[i]
            listOf(hz, hz shr 8, 120 + gains[i] * 10, 0, qs[i], 0, 1, 0).map(Int::toByte)
        }.toByteArray()
        return listOf(message, ba(0x30))
    }

    override fun start(): List<ByteArray> = buildList {
        if (product.gestures.any { it.button != null }) add(ba(0x01))
        add(ba(0x02))
        add(ba(0x19))
        if (product.model.form == Form.EARBUDS) add(ba(0x27))
        if (product.hasNoise) add(ba(0x33))
        if ("Spatial audio" in product.controls) add(ba(0x42))
        if (product.hasEq) {
            add(ba(0x90))
            add(ba(0x30))
        }
        if (lamp != null) add(ba(0x40))
        if (peers != null) add(ba(0x3b))
        if (soundFit != null) add(ba(BaseusSoundFit.BOUND))
        if (supportsBalance) add(ba(0x7a))
        if (hasDynamicSound) add(ba(0x91))
        switches.map { it.read }.forEach { add(ba(it)) }
        if (hasTipCounter) add(ba(0x6a))
        addAll(extras.start())
        if (product.name in CLOCK) epochSeconds()?.let { t -> add(ba(0x63, *IntArray(4) { ((t shr (8 * it)) and 0xFF).toInt() })) }
        if ("Hearing protection" in product.controls) add(ba(0x93))
        product.gestures.filter { it.button == null && !v2 }.forEach { add(ba(0x21, it.slot)) }
        bc1?.let { addAll(it.reads) }
    }

    override fun poll(): List<ByteArray> = listOf(ba(0x02)) + if (product.model.form == Form.EARBUDS) listOf(ba(0x27)) else emptyList()

    override fun bytes(message: ByteArray): ByteArray {
        bc1?.sent(message)
        peers?.sent(message)
        soundFit?.sent(message)
        if (message[1].u8() == 0x31) pendingCurve = customGains(message)
        return if (product.transport == BaseusTransport.RFCOMM_789C) BaseusWire.wrapped(message) else message
    }

    private fun customGains(message: ByteArray): List<Int>? {
        if (message.size != 67 || message[2].u8() != 101) return null
        val gains = List(8) { i -> (message[5 + 8 * i].u8() - 120) / 10 }
        return gains.takeIf { eqCustomFrames(it)?.first()?.contentEquals(message) == true }
    }

    override fun unanswered(sent: ByteArray): Boolean {
        if (bc1?.timeout(sent[1].u8()) == true) return true
        if (sent[1].u8() == 0x31) pendingCurve = null
        soundFit?.unanswered(sent)
        return peers?.unanswered(sent) == true
    }

    override fun replyMs(message: ByteArray): Long = when (message[1].u8()) {
        0x3c, 0x3d -> 6000
        in WRITE_IDS -> 800
        else -> if (bc1?.isRead(message[1].u8()) == true) 800 else 0
    }

    override fun answers(sent: ByteArray, got: Any): Boolean =
        if (sent[1].u8() == 0x3d) sent.drop(2) == got else sent[1].u8() == got

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val oldGroups = groups
        val oldEq = eq
        val messages = when (product.transport) {
            BaseusTransport.GATT -> listOf(bytes)
            BaseusTransport.RFCOMM_789C -> frames.feed(bytes).flatMap(BaseusWire::records)
            BaseusTransport.RFCOMM_DIRECT -> raw.feed(bytes)
        }
        val answers = mutableListOf<Any>()
        for (message in messages) {
            if (message.size < 3 || message[0].u8() != 0xaa) continue
            val opcode = message[1].u8()
            val payload = message.copyOfRange(2, message.size)
            keep(opcode, payload)
            if (opcode == 0x3d) BaseusPeers.answer(payload)?.let(answers::add)
            else if (opcode in WRITE_IDS || bc1?.isRead(opcode) == true) answers.add(opcode)
            read(opcode, payload)
        }
        return Fed(state != before || groups != oldGroups || eqId != oldEq, answers)
    }

    /** A reply to something PairFree reads or writes is kept whole, anything else its first four bytes. */
    private fun keep(opcode: Int, payload: ByteArray) {
        // The paired devices and the quick call number are the user's, not the headphones'.
        if (opcode in PEER_REPLIES || opcode == 0x46 || opcode == 0x47) return
        val asked = opcode in REPLY_SIZES || opcode == 0x6a || opcode in BaseusExtras.REPLIES
        val key = "BA " + opcode.toString(16).padStart(2, '0').uppercase()
        kept[key] = if (asked) payload.copyOf() else payload.copyOf(minOf(payload.size, 4))
    }

    private fun read(opcode: Int, payload: ByteArray) {
        val value = payload[0].u8()
        if (bc1 != null && (bc1.isRead(opcode) || bc1.isWrite(opcode))) {
            bc1.receive(opcode, value)
            return
        }
        if (extras.receive(opcode, payload, outbox)) return
        when (opcode) {
            0x02 -> battery(payload)
            0x19 -> if (payload.size >= 5) {
                val version = if (value <= 1 || payload.be16(1) != 0) payload.be16(1) else payload.be16(3)
                if (version != 0) publish(Command.FIRMWARE_VERSION, Value.Text("${version shr 12}.${(version shr 8) and 15}.${version and 255}"))
                state.firmware?.text?.let { bc1?.firmware(it) }
            }
            0x21 -> if (!v2 && payload.size == 3) {
                val button = product.gestures.firstOrNull { it.button == null && it.slot == value } ?: return
                assignments[Triple(-1, value, 0)] = payload[1].u8()
                if (!button.shared) assignments[Triple(-1, value, 1)] = payload[2].u8()
            }
            0x27 -> if (product.model.form == Form.EARBUDS && value <= 100) publish(Command.BATTERY_CASE, Value.Number(value))
            0x30 -> if (product.hasEq && payload.size == 1) {
                if (value != 101) acknowledgedCurve = null
                eqId = value
            }
            0x31 -> {
                if (value == 1) acknowledgedCurve = pendingCurve
                pendingCurve = null
            }
            0x33 -> if (product.hasNoise && value in 0..2 && payload.size >= 2) {
                anc = value
                scene = payload[1].u8()
                payload.getOrNull(2)?.u8()?.let { transparencyType = it.takeIf { type -> type in 1..254 } }
                val label = NOISE[value]
                Command.ANC_MODE.labels.entries.firstOrNull { it.value == label }?.let {
                    publish(Command.ANC_MODE, Value.Number(it.key))
                }
            }
            0x3b, 0x3c, 0x3e -> peers?.read(opcode, payload, flags[0x96] == 1, outbox)
            0x40 -> lamp?.read(payload)
            in BaseusSoundFit.REPLIES -> soundFit?.receive(opcode, payload)
            0x7a -> if (supportsBalance && payload.size == 1 && value - 100 in BALANCE_RANGE) balance = value - 100
            0x42 -> if ("Spatial audio" in product.controls && value in 0..3) spatial = value
            0x8b -> if (value in 0..1 && payload.size == 1) {
                val wasV2 = v2
                v2 = value == 1
                if (v2 && !wasV2) product.gestures.forEach { gesture ->
                    gesture.button?.let { outbox.add(ba(0x8c, it, gesture.slot)) }
                }
            }
            0x8c -> if (v2 && payload.size >= 3 && payload.size % 2 == 1) {
                for (i in 1 until payload.size step 2) {
                    if (product.gestures.any { it.button == value && it.slot == payload[i].u8() }) {
                        val slot = payload[i].u8()
                        val action = payload[i + 1].u8()
                        val previous = assignments.put(Triple(value, slot, 0), action)
                        val child = product.gestures.first { it.button == value && it.slot == slot }.children
                        if (action != previous && action in child) {
                            childChoices.remove(Triple(value, slot, action))
                            outbox.add(ba(0x8e, value, slot, action))
                        }
                    }
                }
            }
            0x8e -> readChildren(payload)
            0x91 -> if (hasDynamicSound && payload.size in 1..2 && value in DYNAMIC_MODES.indices) {
                dynamicMode = value
                dynamicLevel = payload.getOrNull(1)?.u8()?.takeIf { it in 0..3 }
            }
            0x90 -> eqChannel = payload.last().u8()
            0x6a -> if (hasTipCounter && payload.size >= 4) tipSeconds = (0 until 4).fold(0L) { v, i -> (v shl 8) or payload[i].u8().toLong() }
            0x93 -> if ("Hearing protection" in product.controls && payload.size >= 2 && value in 0..1) {
                hearingLimit = if (value == 0) 0 else payload[1].u8().let { if (it == 255) 85 else it }
            }
            else -> if (value in 0..1 && switches.any { it.read == opcode }) {
                val previous = flags.put(opcode, value)
                if (opcode == 0x96 && value != previous) peers?.multipointChanged(value == 1, outbox)
            }
        }
    }

    private fun replySize(bytes: ByteArray, offset: Int, code: Int): Int? {
        // A truncated one-byte BC1 flag must not consume the next AA header.
        if (bc1 != null && (bc1.isRead(code) || bc1.isWrite(code)) && bytes.getOrNull(offset)?.u8() == 0xaa) return null
        extras.replySize(code)?.let { return it }
        if (peers != null && code in PEER_REPLIES) return BaseusPeers.replySize(bytes, offset, code)
        if (code in BaseusSoundFit.REPLIES && soundFit != null) return 1
        if (code == 0x7a && supportsBalance) return 1
        if (code == 0x91 && hasDynamicSound) {
            if (offset + 1 >= bytes.size) return 2
            return if (bytes[offset + 1].u8() == 0xaa) 1 else 2
        }
        if (code != 0x8e) return REPLY_SIZES[code]
        if (bytes.size - offset < 4) return 4
        val count = bytes[offset + 3].u8()
        return if (count <= 3) 4 + count else null
    }

    private fun readChildren(payload: ByteArray) {
        if (!v2 || payload.size < 4) return
        val button = payload[0].u8()
        val slot = payload[1].u8()
        val action = payload[2].u8()
        val count = payload[3].u8()
        if (payload.size != 4 + count || assignments[Triple(button, slot, 0)] != action) return
        val choices = product.gestures.firstOrNull { it.button == button && it.slot == slot }?.children?.get(action) ?: return
        val values = payload.drop(4).map { it.u8() }
        if (values.distinct().size == count && values.all { it in choices }) childChoices[Triple(button, slot, action)] = values
    }

    private val outbox = mutableListOf<ByteArray>()
    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }

    private fun battery(p: ByteArray) {
        // The earbuds answered, so ringing them can be offered.
        if (hasFind && Command.FIND_LEFT !in state.values) {
            publish(Command.FIND_LEFT, Value.Switch(false))
            publish(Command.FIND_RIGHT, Value.Switch(false))
        }
        if (p.size == 4 && p[1].u8() == 0 && p[3].u8() == 1) {
            if (p[0].u8() <= 100) publish(Command.BATTERY_LEFT, Value.Number(p[0].u8()))
            if (product.model.form == Form.EARBUDS && p[2].u8() <= 100) publish(Command.BATTERY_RIGHT, Value.Number(p[2].u8()))
        } else if (p.size == 1 && product.model.form != Form.EARBUDS && p[0].u8() <= 100) {
            publish(Command.BATTERY_LEFT, Value.Number(p[0].u8()))
        }
    }

    private fun publish(command: Command, value: Value) {
        state = state.copy(values = state.values + (command to value))
    }

    private fun presets(): List<BaseusPreset> {
        if (!eqReady) return emptyList()
        return product.presets.filter { preset ->
            presetFrames(preset).let { it.isNotEmpty() && it.all { frame -> frame.size <= maxWrite && frame.size <= 256 } }
        }
    }

    private fun presetFrames(preset: BaseusPreset): List<ByteArray> {
        val header = ba(0x31, preset.id)
        return when (product.eqMode) {
            BaseusEqMode.ID_ONLY -> listOf(header)
            BaseusEqMode.FILTER_ROWS -> preset.banks.firstOrNull()?.let { listOf(header + it.hexBytes()) }.orEmpty()
            BaseusEqMode.TWO_BANKS -> if (preset.banks.size == 2 && preset.banks.all { it != null }) {
                preset.banks.mapIndexed { i, bank -> header + pa(i) + bank!!.hexBytes() }
            } else emptyList()
            BaseusEqMode.NONE -> emptyList()
        }
    }

    override val groups: List<SettingGroup> get() = buildList {
        val noise = switches.filter { it.tab == SettingTab.HOME }.mapNotNull(::toggle).toMutableList<Setting>()
        val profile = ancProfile
        if (anc == 1 && profile != null) {
            val scenes = profile.scenes
            val strengths = profile.strengths
            val current = scene
            val custom = current != null && current in strengths
            val selected = if (custom) "custom" else scenes.entries.firstOrNull { it.value == current }?.key
            val choices = scenes.keys.toList() + if (strengths.isEmpty()) emptyList() else listOf("custom")
            if (choices.size > 1 || !custom) noise.add(Setting.Choice("baseus_anc_scene", selected, choices))
            if (custom) noise.add(Setting.Level("anc_level", requireNotNull(current), strengths.first, strengths.last))
        }
        // The app's two kinds of transparency (`cl_clean_selector`), shown while the headphones report one of them.
        val kind = transparencyType
        if (product.modernEarbudPanel && anc == 2 && kind != null && kind in 1..TRANSPARENCY.size) {
            noise.add(Setting.Choice("baseus_transparency_mode", TRANSPARENCY[kind - 1], TRANSPARENCY))
        }
        if (noise.isNotEmpty()) add(SettingGroup("noise", SettingTab.HOME, noise))
        val sound = switches.filter { it.tab == SettingTab.SOUND }.mapNotNull(::toggle).toMutableList<Setting>()
        bc1?.settings?.filterTo(sound) { it.key != "sh_low_latency" }
        spatial?.let { sound.add(Setting.Choice("baseus_spatial_mode", SPATIAL[it], SPATIAL.keys.filter { it != 3 || it == spatial }.map(SPATIAL::getValue))) }
        hearingLimit?.let { sound.add(Setting.Choice("baseus_volume_limit", it.toString(), LIMITS.map(Int::toString))) }
        balance?.let { sound.add(Setting.Level("balance", it, BALANCE_RANGE.first, BALANCE_RANGE.last)) }
        soundFit?.row?.let(sound::add)
        dynamicMode?.let { mode ->
            sound.add(Setting.Choice("baseus_dynamic_sound", DYNAMIC_MODES[mode], DYNAMIC_MODES))
            if (mode == 1) dynamicLevel?.let { sound.add(Setting.Choice("baseus_dynamic_bass", it.takeIf { value -> value > 0 }?.toString(), listOf("1", "2", "3"))) }
        }
        if (sound.isNotEmpty()) add(SettingGroup("sound_effects", SettingTab.SOUND, sound))
        addAll(extras.groups)
        val device = switches.filter { it.tab == SettingTab.DEVICE }.mapNotNull(::toggle).toMutableList<Setting>()
        bc1?.settings?.filterTo(device) { it.key == "sh_low_latency" }
        tipSeconds?.let { seconds ->
            add(SettingGroup("baseus_tips", SettingTab.DEVICE, listOf(
                Setting.Information("baseus_tip_time", "${seconds / 3600} h ${seconds / 60 % 60} min"),
                Setting.Action("baseus_tip_reset"),
            )))
        }
        if (device.isNotEmpty()) add(SettingGroup("connection", SettingTab.DEVICE, device))
        bc1?.setup?.takeIf { it.settings.isNotEmpty() }?.let(::add)
        peers?.group(flags[0x96] == 1)?.let(::add)
        lamp?.group?.let(::add)
        val buttons = gestureRows()
        if (buttons.isNotEmpty()) add(SettingGroup("touch", SettingTab.CONTROLS, buttons))
        for (item in product.gestures.filter { v2 && it.button != null }) {
            val key = item.key(0).removePrefix("baseus_gesture_")
            val action = assignments[Triple(item.button!!, item.slot, 0)] ?: continue
            val available = item.children[action] ?: continue
            val current = childChoices[Triple(item.button, item.slot, action)] ?: continue
            val rows = when (action) {
                6 -> available.map { value ->
                    val on = value in current
                    Setting.Toggle("baseus_anc_cycle_${key}_$value", on, enabled = !on || current.size > 2)
                }
                18 -> listOf(Setting.Choice("baseus_shutter_${key}", current.singleOrNull()?.toString(), available.map(Int::toString)))
                else -> emptyList()
            }
            if (rows.isNotEmpty()) add(SettingGroup(item.key(0), SettingTab.CONTROLS, rows))
        }
    }

    private fun toggle(item: Switch): Setting.Toggle? = flags[item.read]?.let { Setting.Toggle(item.key, it == 1) }

    private fun gestureRows(): List<Setting.Choice> = product.gestures.filter { (it.button != null) == v2 }.flatMap { item ->
        val ids = if (item.button != null || item.shared) listOf(0) else listOf(0, 1)
        ids.mapNotNull { side ->
            val current = assignments[Triple(item.button ?: -1, item.slot, side)] ?: return@mapNotNull null
            val options = item.actions.mapNotNull(ACTIONS::get)
            if (options.isEmpty()) null else Setting.Choice(item.key(side), ACTIONS[current], options)
        }
    }

    private fun BaseusGesture.key(side: Int): String = "baseus_gesture_${button ?: if (shared) 2 else side}_$slot"

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command == Command.FIND_LEFT || command == Command.FIND_RIGHT) {
            if (command !in state.values) return null
            publish(command, Value.Switch(value == 1))
            // `BA 10 side on`, as the app's find screen sends it: side 0 left, 1 right.
            return listOf(ba(0x10, if (command == Command.FIND_LEFT) 0 else 1, value))
        }
        if (command != Command.ANC_MODE || anc == null) return null
        val mode = NOISE.indexOf(command.labels[value])
        if (mode < 0) return null
        val selected = when (mode) {
            1 -> if (anc == 1) scene ?: 0xff else ancProfile?.defaultScene ?: 0xff
            2 -> transparencyType ?: 0xff
            else -> 0xff
        }
        return listOf(ba(0x34, mode, selected), ba(0x33))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        bc1?.change(change)?.let { return it }
        if (change is SettingChange.Press && change.key == "baseus_tip_reset" && tipSeconds != null) {
            return listOf(ba(0x6b, 1), ba(0x6a))
        }
        extras.change(change)?.let { return it }
        childChange(change)?.let { return it }
        lamp?.change(change)?.let { return it }
        peers?.change(change, flags[0x96] == 1)?.let { return it }
        soundFit?.change(change)?.let { return it }
        if (change is SettingChange.Level && change.key == "balance" && balance != null && change.value in BALANCE_RANGE) {
            return listOf(ba(0x7b, change.value + 100), ba(0x7a))
        }
        dynamicChange(change)?.let { return it }
        if (change is SettingChange.Level && change.key == "anc_level" && anc == 1 &&
            scene in ancStrengths && change.value in ancStrengths) return listOf(ba(0x34, 1, change.value), ba(0x33))
        return when (change) {
        is SettingChange.Toggle -> switches.firstOrNull { it.key == change.key && it.read in flags }?.let {
            val value = if (change.on) 1 else 0
            val write = if (it.write == 0x79) ba(it.write, value, 0) else ba(it.write, value)
            listOf(write, ba(it.read))
        }
        is SettingChange.Choice -> choice(change.key, change.option)
        else -> null
        }
    }

    private fun dynamicChange(change: SettingChange): List<ByteArray>? {
        val current = dynamicMode ?: return null
        val message = when {
            change is SettingChange.Choice && change.key == "baseus_dynamic_sound" -> {
                val mode = DYNAMIC_MODES.indexOf(change.option)
                if (mode < 0) return null
                val strength = dynamicLevel ?: if (mode == 1) 1 else null
                if (strength == null) ba(0x92, mode) else ba(0x92, mode, strength)
            }
            change is SettingChange.Choice && change.key == "baseus_dynamic_bass" &&
                current == 1 && dynamicLevel != null && change.option in listOf("1", "2", "3") -> ba(0x92, current, change.option.toInt())
            else -> return null
        }
        return listOf(message, ba(0x91))
    }

    private fun childChange(change: SettingChange): List<ByteArray>? {
        if (!v2) return null
        val action = when {
            change is SettingChange.Toggle && change.key.startsWith("baseus_anc_cycle_") -> 6
            change is SettingChange.Choice && change.key.startsWith("baseus_shutter_") -> 18
            else -> return null
        }
        val suffix = change.key.removePrefix(if (action == 6) "baseus_anc_cycle_" else "baseus_shutter_").split('_')
        val button = suffix.getOrNull(0)?.toIntOrNull() ?: return null
        val slot = suffix.getOrNull(1)?.toIntOrNull() ?: return null
        val available = product.gestures.firstOrNull { it.button == button && it.slot == slot }?.children?.get(action) ?: return null
        if (assignments[Triple(button, slot, 0)] != action) return null
        val previous = childChoices[Triple(button, slot, action)] ?: return null
        val next = when (change) {
            is SettingChange.Choice -> listOf(change.option.toIntOrNull()?.takeIf { it in available } ?: return null)
            is SettingChange.Toggle -> {
                val value = suffix.getOrNull(2)?.toIntOrNull()?.takeIf { it in available } ?: return null
                available.filter { if (it == value) change.on else it in previous }.takeIf { it.size >= 2 } ?: return null
            }
            else -> return null
        }
        return listOf(ba(0x8f, button, slot, action, next.size, *next.toIntArray()), ba(0x8e, button, slot, action))
    }

    private fun choice(key: String, value: String): List<ByteArray>? {
        val setting = groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>().firstOrNull { it.key == key } ?: return null
        if (value !in setting.options) return null
        return when (key) {
            "baseus_transparency_mode" -> listOf(ba(0x34, 2, TRANSPARENCY.indexOf(value) + 1), ba(0x33))
            "baseus_anc_scene" -> {
                val profile = ancProfile ?: return null
                val selected = if (value == "custom") profile.defaultStrength else profile.scenes[value] ?: return null
                listOf(ba(0x34, 1, selected), ba(0x33))
            }
            "baseus_spatial_mode" -> listOf(ba(0x43, SPATIAL.entries.first { it.value == value }.key), ba(0x42))
            "baseus_volume_limit" -> {
                val limit = value.toInt()
                listOf(ba(0x94, if (limit == 0) 0 else 1, if (limit == 0 || limit == 85) 255 else limit), ba(0x93))
            }
            else -> {
                val item = product.gestures.firstOrNull { (it.button != null) == v2 && (it.key(0) == key || it.key(1) == key) } ?: return null
                val action = ACTIONS.entries.first { it.value == value }.key
                val button = item.button
                if (button != null) listOf(ba(0x8d, button, item.slot, action), ba(0x8c, button, item.slot))
                else {
                    val left = if (item.shared || item.key(0) == key) action else 0xff
                    val right = if (item.shared || item.key(1) == key) action else 0xff
                    listOf(ba(0x22, item.slot, left, right), ba(0x21, item.slot))
                }
            }
        }
    }

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 2 || message.size > maxWrite || message[0].u8() != 0xba) return false
        if (bc1 != null && bc1.isWrite(message[1].u8())) return bc1.allowed(message)
        if ((start() + poll()).any { it.contentEquals(message) }) return true
        // Ringing: either side, on or off, once the earbuds have answered.
        if (hasFind && message.size == 4 && message[1].u8() == 0x10) {
            return state.batteryLeft != null && message[2].u8() in 0..1 && message[3].u8() in 0..1
        }
        if (extras.allowed(message)) return true
        if (product.name in CLOCK && message.size == 6 && message[1].u8() == 0x63) return true
        if (message.size == 3 && message[1].u8() == 0x6b) return tipSeconds != null && message[2].u8() == 1
        if (message.size == 4 && anc == 1 && scene in ancStrengths &&
            message[1].u8() == 0x34 && message[2].u8() == 1 && message[3].u8() in ancStrengths) return true
        if (message.size == 3 && message[1].u8() == 0x7b && balance != null && message[2].u8() - 100 in BALANCE_RANGE) return true
        if (soundFit?.allowed(message) == true) return true
        if (lamp?.allowed(message) == true || peers?.allowed(message, flags[0x96] == 1) == true) return true
        if (message[1].u8() == 0x8c && message.size == 4 && v2 &&
            product.gestures.any { it.button == message[2].u8() && (message[3].u8() == 0xff || it.slot == message[3].u8()) }) return true
        if (message[1].u8() == 0x8e && message.size == 5 && v2 &&
            product.gestures.any { it.button == message[2].u8() && it.slot == message[3].u8() &&
                message[4].u8() in it.children && assignments[Triple(message[2].u8(), message[3].u8(), 0)] == message[4].u8() }) return true
        if (message[1].u8() == 0x31) return customGains(message) != null ||
            presets().any { preset -> presetFrames(preset).any(message::contentEquals) }
        if (anc != null && Command.ANC_MODE.labels.keys.any { set(Command.ANC_MODE, it)?.any(message::contentEquals) == true }) return true
        return groups.asSequence().flatMap { it.settings.asSequence() }.any { setting ->
            if (setting.key.startsWith("baseus_bc1_")) return@any false
            val options = when (setting) {
                is Setting.Toggle -> listOf(true, false).map { SettingChange.Toggle(setting.key, it) }
                is Setting.Choice -> setting.options.map { SettingChange.Choice(setting.key, it) }
                else -> emptyList()
            }
            options.any { change(it)?.any(message::contentEquals) == true }
        }
    }

    private data class Switch(val control: String, val read: Int, val write: Int, val key: String, val tab: SettingTab)

    private companion object {
        val STANDARD_HZ = listOf(100, 200, 400, 800, 1000, 3000, 6000, 10000)
        val ALTERNATE_HZ = listOf(65, 125, 250, 500, 1000, 2000, 5000, 12000)
        val ALTERNATE_Q = listOf(12, 12, 12, 14, 14, 12, 8, 8)
        val NOISE = listOf("off", "anc", "transparency")
        /** Byte 1 and byte 2 of the transparency write: "Full Transparency" and "Voice Mode" in the app. */
        val TRANSPARENCY = listOf("full", "voice")
        val SPATIAL = mapOf(0 to "normal", 1 to "music", 2 to "cinema", 3 to "gaming")
        val DYNAMIC_MODES = listOf("off", "bass", "dynamic")
        val LIMITS = listOf(0, 75, 80, 85, 90, 95, 100)
        val ACTIONS = mapOf(0 to "none", 1 to "play_pause", 2 to "previous_track", 3 to "next_track", 4 to "assistant",
            5 to "low_latency", 6 to "noise_control", 7 to "spatial_audio", 8 to "gaming", 9 to "rapid_mode",
            10 to "lighting", 11 to "volume_up", 12 to "volume_down", 13 to "bass_boost", 14 to "sleep_mode", 18 to "take_picture")
        val SWITCHES = listOf(
            Switch("Low latency", 0x23, 0x24, "sh_low_latency", SettingTab.DEVICE),
            Switch("Wear detection", 0x25, 0x26, "ear_detection", SettingTab.DEVICE),
            Switch("Desktop mode", 0x38, 0x39, "baseus_desktop_mode", SettingTab.SOUND),
            Switch("Wind noise reduction", 0x51, 0x52, "wind_detection", SettingTab.HOME),
            Switch("Bass boost", 0x53, 0x54, "bass_boost", SettingTab.SOUND),
            Switch("Low-frequency enhancement", 0x55, 0x56, "baseus_low_frequency", SettingTab.SOUND),
            Switch("Smart connection", 0x96, 0x97, "multipoint", SettingTab.DEVICE),
            Switch("Dual connection", 0x57, 0x58, "multipoint", SettingTab.DEVICE),
            Switch("Enhanced battery life", 0x6c, 0x6d, "baseus_enhanced_battery", SettingTab.DEVICE),
            Switch("LDAC", 0x74, 0x75, "ef_ldac", SettingTab.DEVICE),
            Switch("Sleep helper", 0x78, 0x79, "baseus_sleep_mode", SettingTab.DEVICE),
            Switch("Rapid mode", 0x49, 0x50, "baseus_rapid_mode", SettingTab.DEVICE),
            Switch(AUTO_SIDES_CONTROL, 0x3f, 0x4a, "baseus_auto_sides", SettingTab.DEVICE),
        )
        val BALANCE_RANGE = -10..10
        const val AUTO_SIDES_CONTROL = "Left and right adaptation"
        /** `DeviceManager.M0`: the models whose settings page asks for the left and right adaptation. */
        val AUTO_SIDES = setOf(
            "Baseus Bass EH10 NC", "Baseus Bass BH1 NC", "Baseus Bass BH1", "Baseus Bass BP1 Ultra", "Baseus Bass BH1 Lite",
            "Baseus Bass EP10 Ultra", "Baseus EH10 NC Lite", "Baseus Bowie M4s", "Baseus Bowie MH1", "Baseus Bowie MS1",
            "Baseus Inspire XH1", "Baseus BH1 NC Lite", "Baseus Flopods air",
        )
        /** `DeviceManager.g1`: the headphones with a screen, whose clock the app sets. */
        val CLOCK = setOf("Bowie 30 Max", "Bowie H1s Pro", "Bowie 35 Max")
        /** The models whose layout has the cleaning row (id 5), and the one the app keeps a wear-out time for. */
        val TIP_COUNTER = setOf("Bowie M2s Pro", "Baseus Bowie MP1")
        val PEER_REPLIES = setOf(0x3b, 0x3c, 0x3d, 0x3e)
        val WRITE_IDS = setOf(0x3c, 0x22, 0x24, 0x26, 0x31, 0x34, 0x39, 0x41, 0x43, BaseusSoundFit.WRITE, 0x52, 0x54, 0x56, 0x58, 0x6d, 0x75, 0x79, 0x4a, 0x50, 0x6b, 0x63, 0x7b, 0x8d, 0x8f, 0x92, 0x94, 0x97)
        val REPLY_SIZES = mapOf(0x02 to 4, 0x19 to 5, 0x21 to 3, 0x27 to 1, 0x30 to 1, 0x33 to 2,
            0x42 to 1, 0x8c to 3, 0x78 to 2, 0x8b to 1, 0x90 to 1, 0x93 to 2, 0x6a to 4) +
            SWITCHES.associate { it.read to if (it.read == 0x78) 2 else 1 } +
            WRITE_IDS.associateWith { 1 }
    }
}
