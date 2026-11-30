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
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/** Bowie MH1, the raw BA/AA dialect of the Baseus serial service. */
public class BaseusMh1Talk : SessionTalk<ByteArray>(), BandEq {
    private val peers = BaseusPeers()
    private val soundFit = BaseusSoundFit()
    private val outbox = mutableListOf<ByteArray>()
    private val reader = BaseusRawReader { bytes, offset, opcode ->
        if (opcode in BaseusSoundFit.REPLIES) 1 else BaseusPeers.replySize(bytes, offset, opcode) ?: RESPONSE_SIZES[opcode]
    }
    private val values = mutableMapOf<Int, Int>()
    private val gestures = mutableMapOf<Int, Int>()
    private var ancScene: Int? = null
    private var limit: Int? = null
    private var submittedCurve: List<Int>? = null
    private var custom: List<Int>? = null

    override var state: EarbudState = EarbudState()
        private set
    override val pacing: Pacing = Pacing(gapMs = 120)
    override val eqBandsHz: List<Int> get() = BANDS
    override val eqRangeDb: Int get() = 6
    override val eqPresetNames: List<String> get() = PRESETS.keys.toList()
    override val eqConfirmed: Boolean get() = false
    override val eqReportsCustom: Boolean get() = false
    override val eqRestoresOnConnect: Boolean get() = false
    public val eqAvailable: Boolean get() = values[SPATIAL] == 0 && EQ in values
    override val eqReport: BandEqReport? get() {
        val id = values[EQ] ?: return null
        if (id == CUSTOM) return BandEqReport(null, custom)
        return PRESETS.entries.firstOrNull { it.value.first == id }?.let { BandEqReport(it.key, null) }
    }
    override val eq: Any? get() = if (eqAvailable) eqReport ?: true else null

    override val groups: List<SettingGroup> get() = buildList {
        val noise = buildList {
            if (values[ANC] == 1) {
                val scene = ancScene
                add(Setting.Choice(SCENE, if ((scene ?: -1) in 1..5) "custom" else SCENES.entries.firstOrNull { it.value == scene }?.key,
                    SCENES.keys.toList() + "custom"))
                if (scene != null && scene in 1..5) add(Setting.Level("anc_level", scene, 1, 5))
            }
            toggle("wind_detection", WIND)?.let(::add)
        }
        if (noise.isNotEmpty()) add(SettingGroup("noise", SettingTab.HOME, noise))
        val sound = buildList {
            values[SPATIAL]?.let { add(Setting.Choice(SPATIAL_KEY, SPATIAL_MODES.keys.elementAtOrNull(it), SPATIAL_MODES.keys.toList())) }
            toggle("bass_boost", BASS)?.let(::add)
            soundFit.row?.let(::add)
            limit?.let { add(Setting.Choice(LIMIT_KEY, LIMITS.entries.firstOrNull { entry -> entry.value == it }?.key, LIMITS.keys.toList())) }
        }
        if (sound.isNotEmpty()) add(SettingGroup("sound_effects", SettingTab.SOUND, sound))
        val device = listOfNotNull(toggle("sh_low_latency", LATENCY), toggle("ef_ldac", LDAC), toggle("multipoint", DUAL), toggle(SLEEP_KEY, SLEEP))
        if (device.isNotEmpty()) add(SettingGroup("connection", SettingTab.DEVICE, device))
        peers.group(values[DUAL] == 1)?.let(::add)
        val buttons = BUTTONS.mapNotNull { (key, id) ->
            gestures[id]?.let { action -> Setting.Choice(key, ACTIONS.entries.firstOrNull { it.value == action }?.key, ACTIONS.keys.toList()) }
        }
        if (buttons.isNotEmpty()) add(SettingGroup("touch", SettingTab.CONTROLS, buttons))
    }

    private fun toggle(key: String, id: Int): Setting.Toggle? = values[id]?.let { Setting.Toggle(key, it == 1) }

    override fun start(): List<ByteArray> =
        READS.map { request(it) } + BUTTONS.values.map { request(GESTURE, it) }

    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }

    override fun poll(): List<ByteArray> = listOf(request(BATTERY), request(ANC), request(EQ), request(SPATIAL))

    override fun bytes(message: ByteArray): ByteArray {
        peers.sent(message)
        soundFit.sent(message)
        if (message[1].u8() == EQ_WRITE) {
            submittedCurve = if (message[2].u8() == CUSTOM) BANDS.indices.map { (message[5 + 8 * it].u8() - 120) / 10 } else null
        }
        return message
    }

    override fun replyMs(message: ByteArray): Long = when (message[1].u8()) {
        0x3c, 0x3d -> 6000
        EQ_WRITE, BaseusSoundFit.WRITE -> 1000
        else -> 0
    }

    override fun answers(sent: ByteArray, got: Any): Boolean = when (sent[1].u8()) {
        0x3c, BaseusSoundFit.WRITE -> got == sent[1].u8()
        0x3d -> sent.drop(2) == got
        EQ_WRITE -> got == EQ_WRITE
        else -> false
    }

    override fun unanswered(sent: ByteArray): Boolean {
        if (sent[1].u8() == EQ_WRITE) submittedCurve = null
        soundFit.unanswered(sent)
        return peers.unanswered(sent)
    }

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 2 || message[0].u8() != 0xBA) return false
        if (peers.allowed(message, values[DUAL] == 1) || soundFit.allowed(message)) return true
        val id = message[1].u8()
        val p = message.drop(2).map { it.u8() }
        return when (id) {
            in READS -> p.isEmpty()
            GESTURE -> p.size == 1 && p[0] in BUTTONS.values
            GESTURE + 1 -> p.size == 3 && p[0] in gestures && p[1] == p[2] && p[1] in ACTIONS.values
            ANC + 1 -> ANC in values && p.size == 2 && when (p[0]) {
                0, 2 -> p[1] == 0xFF
                1 -> p[1] in SCENES.values || p[1] in 1..5
                else -> false
            }
            in TOGGLES -> id - 1 in values && p.size == 1 && p[0] in 0..1
            SPATIAL + 1 -> SPATIAL in values && p.size == 1 && p[0] in SPATIAL_MODES.values
            SLEEP + 1 -> SLEEP in values && p.size == 2 && p[0] in 0..1 && p[1] == 0
            LIMIT + 1 -> limit != null && p.size == 2 && (p == listOf(0, 0xFF) ||
                (p[0] == 1 && p[1] != 0 && p[1] in LIMITS.values))
            EQ_WRITE -> eqAvailable && (PRESETS.values.any { (preset, filters) -> message.contentEquals(eqPacket(preset, filters)) } ||
                p.size == 1 + 8 * BANDS.size && p[0] == CUSTOM && BANDS.indices.all { i ->
                    val offset = 1 + 8 * i
                    val hz = BANDS[i]
                    p.subList(offset, offset + 8) == listOf(hz and 255, hz shr 8, p[offset + 2], 0, 10, 0, 1, 0) &&
                        p[offset + 2] in 60..180 && p[offset + 2] % 10 == 0
                })
            else -> false
        }
    }

    /** The last reply of each kind, for the device report. */
    public val replies: Map<String, ByteArray> get() = kept
    private val kept = linkedMapOf<String, ByteArray>()

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val oldGroups = groups
        val oldEq = eqReport
        val wasAvailable = eqAvailable
        val answers = mutableListOf<Any>()
        for (packet in reader.feed(bytes)) {
            val id = packet[1].u8()
            val payload = packet.copyOfRange(2, packet.size)
            // The paired devices' list holds other devices' names and addresses.
            if (id !in 0x3b..0x3e) kept["AA " + id.toString(16).padStart(2, '0').uppercase()] = payload
            read(id, payload)
            if (id == 0x3d) BaseusPeers.answer(payload)?.let(answers::add)
            if (id == EQ_WRITE || id == 0x3c || id == BaseusSoundFit.WRITE) answers.add(id)
        }
        return Fed(before != state || oldGroups != groups || oldEq != eqReport || wasAvailable != eqAvailable, answers)
    }

    private fun read(id: Int, p: ByteArray) {
        val a = p[0].u8()
        when (id) {
            BATTERY -> if (a <= 100 && p[1].u8() == 0 && p[3].u8() == 1) {
                publish(Command.BATTERY_LEFT, Value.Number(a))
            }
            VERSION -> if (a == 0) {
                val version = p[1].u8()
                publish(Command.FIRMWARE_VERSION, Value.Text("${version shr 4}.${version and 15}.${p[2].u8()}"))
            }
            GESTURE -> if (a in BUTTONS.values && p[1] == p[2]) gestures[a] = p[1].u8()
            ANC -> if (a in 0..2) {
                values[ANC] = a
                ancScene = p[1].u8()
                val mode = listOf("off", "anc", "transparency")[a]
                Command.ANC_MODE.labels.entries.firstOrNull { it.value == mode }?.let { publish(Command.ANC_MODE, Value.Number(it.key)) }
            }
            EQ -> {
                if (a != CUSTOM) custom = null
                values[EQ] = a
            }
            EQ_WRITE -> {
                if (a == 1) custom = submittedCurve
                submittedCurve = null
            }
            SPATIAL -> if (a in SPATIAL_MODES.values) values[id] = a
            LIMIT -> if (a in 0..1) limit = if (a == 0) 0 else p[1].u8()
            in BaseusSoundFit.REPLIES -> soundFit.receive(id, p)
            0x3b, 0x3c, 0x3e -> peers.read(id, p, values[DUAL] == 1, outbox)
            DUAL -> if (a in 0..1 && values.put(id, a) != a) peers.multipointChanged(a == 1, outbox)
            LATENCY, WIND, BASS, LDAC, SLEEP -> if (a in 0..1) values[id] = a
        }
    }

    private fun publish(command: Command, value: Value) {
        state = state.copy(values = state.values + (command to value))
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || ANC !in values) return null
        val label = command.labels[value] ?: return null
        return when (label) {
            "off" -> update(ANC, 0, 0xFF)
            "anc" -> update(ANC, 1, ancScene?.takeIf { it in SCENES.values || it in 1..5 } ?: SCENES.getValue("adaptive"))
            "transparency" -> update(ANC, 2, 0xFF)
            else -> null
        }
    }

    override fun change(change: SettingChange): List<ByteArray>? = peers.change(change, values[DUAL] == 1) ?: soundFit.change(change) ?: when (change) {
        is SettingChange.Toggle -> {
            val read = when (change.key) {
                "wind_detection" -> WIND
                "bass_boost" -> BASS
                "sh_low_latency" -> LATENCY
                "ef_ldac" -> LDAC
                "multipoint" -> DUAL
                SLEEP_KEY -> SLEEP
                else -> -1
            }
            val flag = if (change.on) 1 else 0
            when {
                read !in values -> null
                read == SLEEP -> update(SLEEP, flag, 0)
                else -> update(read, flag)
            }
        }
        is SettingChange.Choice -> when (change.key) {
            SCENE -> if (values[ANC] == 1) {
                val scene = if (change.option == "custom") 3 else SCENES[change.option]
                scene?.let { update(ANC, 1, it) }
            } else null
            SPATIAL_KEY -> if (SPATIAL in values) SPATIAL_MODES[change.option]?.let { update(SPATIAL, it) } else null
            LIMIT_KEY -> if (limit != null) LIMITS[change.option]?.let { if (it == 0) update(LIMIT, 0, 255) else update(LIMIT, 1, it) } else null
            in BUTTONS -> {
                val gesture = BUTTONS.getValue(change.key)
                val action = ACTIONS[change.option]
                if (gesture in gestures && action != null) listOf(request(GESTURE + 1, gesture, action, action), request(GESTURE, gesture)) else null
            }
            else -> null
        }
        is SettingChange.Level -> if (change.key == "anc_level" && values[ANC] == 1 && (ancScene ?: -1) in 1..5 && change.value in 1..5) update(ANC, 1, change.value) else null
        else -> null
    }

    private fun update(read: Int, vararg p: Int): List<ByteArray> = listOf(request(read + 1, *p), request(read))

    override fun eqPresetFrames(name: String): List<ByteArray>? =
        if (eqAvailable) PRESETS[name]?.let { (id, bands) -> listOf(eqPacket(id, bands), request(EQ)) } else null

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = custom(gains, null)

    override val eqBaseBands: List<EqBand> get() = BANDS.map { EqBand(it, 1.0, 0.0) }

    /** Each band's row carries its frequency and its Q in tenths. */
    override val eqTuning: EqTuning get() = EqTuning()

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? =
        if (tune.size != BANDS.size) null else custom(gains.map { it.roundToInt() }, tune)

    private fun custom(gains: List<Int>, tune: List<EqBandTune>?): List<ByteArray>? {
        if (!eqAvailable || gains.size != BANDS.size) return null
        val bands = BANDS.indices.map { i ->
            val band = tune?.get(i)
            Filter(band?.hz ?: BANDS[i], 120 + 10 * gains[i].coerceIn(-6, 6), band?.let { (it.q * 10 + 0.5).toInt() } ?: 10)
        }
        return listOf(eqPacket(CUSTOM, bands), request(EQ))
    }

    private data class Filter(val hz: Int, val gain: Int, val q: Int = 10, val type: Int = 1)

    public companion object {
        public val MODEL: Model = Model("MH1", listOf("Baseus Bowie MH1", "Bowie MH1"), "Baseus BA", form = Form.HEADPHONES)
        public fun matches(name: String): Boolean = MODEL.names.any { it.equals(name.trim(), ignoreCase = true) }

        private const val BATTERY = 0x02
        private const val VERSION = 0x19
        private const val GESTURE = 0x21
        private const val LATENCY = 0x23
        private const val EQ = 0x30
        private const val EQ_WRITE = 0x31
        private const val ANC = 0x33
        private const val SPATIAL = 0x42
        private const val WIND = 0x51
        private const val BASS = 0x53
        private const val LDAC = 0x74
        private const val SLEEP = 0x78
        private const val LIMIT = 0x93
        private const val DUAL = 0x96
        private const val CUSTOM = 101
        private const val SCENE = "baseus_anc_scene"
        private const val SPATIAL_KEY = "sp_panoramic_sound"
        private const val LIMIT_KEY = "ef_hearing_protection"
        private const val SLEEP_KEY = "baseus_sleep_mode"
        private val BANDS = listOf(100, 200, 400, 800, 1000, 3000, 6000, 10000)
        private val READS = setOf(BATTERY, VERSION, ANC, EQ, SPATIAL, LATENCY, WIND, BASS, LDAC, SLEEP, LIMIT, DUAL, 0x3b, BaseusSoundFit.BOUND)
        private val TOGGLES = setOf(LATENCY + 1, WIND + 1, BASS + 1, LDAC + 1, DUAL + 1)
        private val RESPONSE_SIZES = mapOf(
            BATTERY to 4, VERSION to 5, GESTURE to 3, GESTURE + 1 to 1,
            EQ to 1, EQ_WRITE to 1, ANC to 2, ANC + 1 to 2, SPATIAL to 1, SPATIAL + 1 to 2,
            LATENCY to 1, LATENCY + 1 to 1, WIND to 1, WIND + 1 to 2, BASS to 1, BASS + 1 to 1,
            LDAC to 1, LDAC + 1 to 2, SLEEP to 2, SLEEP + 1 to 1, LIMIT to 2, LIMIT + 1 to 1,
            DUAL to 1, DUAL + 1 to 1, 0x36 to 1, 0x3A to 1, 0x80 to 7,
        )
        private val SPATIAL_MODES = linkedMapOf("normal" to 0, "music" to 1, "movie" to 2)
        private val SCENES = linkedMapOf("adaptive" to 0x68, "indoor" to 0x66, "outdoor" to 0x67, "commute" to 0x65, "travel" to 0x6C)
        private val LIMITS = linkedMapOf("off" to 0, "75" to 75, "80" to 80, "85" to 255, "90" to 90, "95" to 95, "100" to 100)
        private val BUTTONS = linkedMapOf("baseus_double_press" to 0, "baseus_triple_press" to 1, "baseus_hold" to 2)
        private val ACTIONS = linkedMapOf("voice_assistant" to 4, "low_latency" to 5, "bass_boost" to 13, "spatial_audio" to 7)

        private val classic = listOf(Filter(1000, 20), Filter(200, 20), Filter(100, 70), Filter(3500, 170, 20),
            Filter(11000, 170, type = 2), Filter(8000, 70, 20), Filter(350, 90))
        private val PRESETS = linkedMapOf(
            "Baseus Classic" to (0 to classic),
            "Powerful Bass" to (1 to (classic + listOf(Filter(120, 170, type = 0), Filter(200, 90)))),
            "Hi-Fi Live" to (3 to (classic + listOf(Filter(100, 70, 7), Filter(5500, 90, 7)))),
            "Pop" to (6 to (classic + listOf(Filter(180, 170, 7), Filter(3000, 70, 4)))),
            "Jazz" to (7 to (classic + listOf(Filter(300, 160), Filter(6000, 150, 4)))),
            "Clear Treble" to (9 to (classic + listOf(Filter(120, 70, type = 0), Filter(6000, 160, type = 2)))),
            "Acoustic" to (10 to classic.map { it.copy(gain = 120) }),
        )

        private fun eqPacket(id: Int, bands: List<Filter>): ByteArray =
            request(EQ_WRITE, id) + bands.flatMap {
                listOf(it.hz and 255, it.hz shr 8, it.gain and 255, it.gain shr 8, it.q, 0, it.type, 0)
            }.map(Int::toByte).toByteArray()

        private fun request(id: Int, vararg payload: Int): ByteArray =
            byteArrayOf(0xBA.toByte(), id.toByte()) + ByteArray(payload.size) { payload[it].toByte() }
    }
}
