package io.github.omegadestroyer.pairfree.protocol.yandex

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
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Clock

/**
 * Yandex Drops (and the other earbuds of Yandex's "cherry" family) over the one state service the Alice AI app opens: protobuf messages
 * `satelite.Protocol.Request` and `Response` in GATT characteristics on the classic radio (docs/yandex/PROTOCOL.md). Each property of the earbuds (battery, noise
 * control, equalizer, the assistant, the device's parts, touch controls, in-ear detection, multipoint) is read with GetProp and written with SetProp; the earbuds
 * push a PropUpdateNotification when one changes. A message goes out as one frame, `00` and the protobuf, as the app's transport sends it; a longer notification
 * arrives as `01`, its length (4 bytes, big endian) and pieces ([feed]).
 *
 * Not tried on any device. What the app's code does is read from Alice AI 26.33.0 (data/yandex/research/); the captured requests of
 * data/yandex/research/vectors.json are the test (YandexSessionTest).
 */
public class YandexSession(public val model: YandexModel? = null, private val mtu: Int = YandexWire.MTU) : SessionTalk<ByteArray>(), BandEq {
    override var state: EarbudState = EarbudState()
        private set
    override val pacing: Pacing = Pacing(gapMs = 100L)

    /** What the earbuds last said, by property (a null is a property they have not sent). */
    private var batteryLeft: Int? = null
    private var batteryRight: Int? = null
    private var batteryCase: Int? = null
    private var ancMode: Int? = null
    private var ancEnabled: List<Int> = emptyList()
    private var ancMax: Int? = null
    private var eqPoints: List<Float>? = null
    private var eqFrequencies: List<Int> = emptyList()
    private var eqMin: Int? = null
    private var eqMax: Int? = null
    private var aiAuto: Int? = null
    private var aiKeywords: List<Int>? = null
    private var aiNotify: Int? = null
    private var aiFilter: Int? = null
    private var aiModes: List<Int> = emptyList()
    private var gestures: Gestures? = null
    private var earDetect: Boolean? = null
    private var multipoint: Int? = null
    private var peers: List<Int> = emptyList()
    private var volume: Int? = null
    private var info: Info? = null
    private var storageUsed: Long? = null
    private var storageTotal: Long? = null

    private class Gestures(val left: IntArray, val right: IntArray, val enabled: Boolean)

    private class Info(
        val parts: List<Part>, val platform: Int, val color: Int, val timeSynced: Boolean, val protocolVersion: Int, val readyForOta: Boolean, val masterPart: Int,
    )

    private class Part(val part: Int, val box: Int, val firmware: List<Pair<Int, String>>)

    /** True once the earbuds have asked for the authenticated session (Response field 16): PairFree has none, and the report says so. */
    public var authRequired: Boolean = false
        private set
    private var timeSyncQueued = false
    private val outbox = mutableListOf<ByteArray>()
    private val failures = mutableListOf<String>()

    /** The response fields received that this session does not read (a count each), and messages that did not parse, for the device report. */
    public val ignoredResponses: MutableMap<Int, Int> = linkedMapOf()
    public var unparsed: Int = 0
        private set
    public var framesRead: Int = 0
        private set
    public var lastSetStatuses: List<String> = emptyList()
        private set

    private var pending: ByteArray? = null
    private var expected = 0

    override fun start(): List<ByteArray> = listOf(getProp(emptyList(), true), request(PbWriter().message(YandexWire.REQUEST_GET_PROPS_INFO, PbWriter())))

    override fun poll(): List<ByteArray> = listOf(getProp(listOf(PROP_BATTERY), false))

    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun describe(message: ByteArray): String? {
        val body = PbMessage.parse(message.copyOfRange(minOf(1, message.size), message.size)) ?: return null
        val field = body.fields.firstOrNull() ?: return null
        return COMMAND_NAMES[field.field] ?: "request ${field.field}"
    }

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 2 || message.size > mtu - 3 || message[0] != FRAME_PLAIN) return false
        val request = PbMessage.parse(message.copyOfRange(1, message.size)) ?: return false
        if (request.fields.size != 1) return false
        val field = request.fields[0]
        val body = field.data?.let { PbMessage.parse(it) } ?: return false
        return when (field.field) {
            YandexWire.REQUEST_GET_PROPS_INFO -> body.fields.isEmpty()
            YandexWire.REQUEST_GET_PROP -> body.fields.all { it.field == 1 || it.field == 2 } && body.varints(1).all { it in READABLE }
            YandexWire.REQUEST_SET_PROP -> setAllowed(body)
            YandexWire.REQUEST_ACTION -> body.fields.size == 1 && body.fields[0].field == YandexWire.ACTION_TIME_SYNC &&
                body.message(YandexWire.ACTION_TIME_SYNC)?.fields?.all { it.field == 1 } == true
            else -> false
        }
    }

    private fun setAllowed(body: PbMessage): Boolean {
        if (body.fields.size != 1 || body.fields[0].field != 1) return false
        val values = body.message(1) ?: return false
        if (values.fields.size != 1) return false
        val property = values.fields[0]
        val value = property.data?.let { PbMessage.parse(it) } ?: return false
        fun only(vararg numbers: Int) = value.fields.all { it.field in numbers }
        return when (property.field) {
            PROP_ANC -> only(1) && (value.int(1) ?: 0) in ANC_OFF..ANC_ADAPTIVE
            PROP_EQUALIZER -> only(2) && eqFrequencies.isNotEmpty() && value.floats(2).let { points ->
                points.size == eqFrequencies.size && points.all { it.isFinite() && abs(it) <= eqRangeDb }
            }
            PROP_AI_VOICE -> only(1, 3, 5, 8) && (value.int(1) ?: 0) in 0..3 && (value.int(5) ?: 0) in 0..2 && (value.int(8) ?: 0) in 0..3 &&
                value.varints(3).all { it == 0 || it in KEYWORD_RANGE }
            PROP_GESTURES -> only(1, 2, 3) && listOf(1, 2).all { side ->
                value.message(side)?.let { m -> m.fields.all { f -> f.field in 1..4 } && (1..4).all { (m.int(it) ?: 0) in 0..GESTURE_MAX } } ?: true
            }
            PROP_EAR_DETECT -> only(1)
            PROP_MULTIPOINT -> only(1) && (value.int(1) ?: 0) in 0..1
            else -> false
        }
    }

    /*
     * Reading
     */

    override fun feed(bytes: ByteArray): Fed {
        val message = reassemble(bytes) ?: return Fed(false)
        val before = Triple(state, groups, eqReport)
        guarded { handle(message) }
        state = rebuild()
        return Fed(before != Triple(state, groups, eqReport))
    }

    private fun reassemble(bytes: ByteArray): ByteArray? {
        val held = pending
        if (held != null) {
            val all = held + bytes
            if (all.size < expected) {
                pending = all
                return null
            }
            pending = null
            return all.copyOfRange(0, expected)
        }
        if (bytes.isEmpty()) return null
        return when (bytes[0]) {
            FRAME_PLAIN -> bytes.copyOfRange(1, bytes.size)
            FRAME_LONG -> {
                if (bytes.size < 5) return null
                val length = bytes.copyOfRange(1, 5).fold(0L) { total, b -> (total shl 8) or (b.toLong() and 0xFF) }
                if (length <= 0 || length > MAX_MESSAGE) return null
                expected = length.toInt()
                val first = bytes.copyOfRange(5, bytes.size)
                if (first.size < expected) {
                    pending = first
                    null
                } else first.copyOfRange(0, expected)
            }
            else -> {
                unparsed++
                null
            }
        }
    }

    private fun handle(message: ByteArray) {
        framesRead++
        val response = PbMessage.parse(message)
        if (response == null) {
            unparsed++
            return
        }
        for (field in response.fields) {
            val body = field.data?.let { PbMessage.parse(it) }
            when (field.field) {
                YandexWire.RESPONSE_GET_PROPS_INFO -> body?.message(1)?.let(::meta)
                YandexWire.RESPONSE_GET_PROP -> body?.message(1)?.let(::deviceState)
                YandexWire.RESPONSE_SET_PROP -> body?.let { setResponse(it) }
                YandexWire.RESPONSE_PROP_NOTIFICATION -> body?.message(1)?.let(::deviceState)
                YandexWire.RESPONSE_AUTH_REQUIRED -> authRequired = true
                YandexWire.REQUEST_ACTION, REQUEST_ID -> Unit
                else -> ignoredResponses[field.field] = (ignoredResponses[field.field] ?: 0) + 1
            }
        }
    }

    private fun setResponse(body: PbMessage) {
        lastSetStatuses = body.messages(1).map { "${it.int(1) ?: 0}:${it.int(2) ?: 0}" }
        for (status in body.messages(1)) {
            // Sucessful 1 is the only good answer; ReadOnly 2 and InvalidValue 3 leave the value as it was, which the values that follow say.
            if ((status.int(2) ?: 0) != SET_OK) failures += "property ${status.int(1) ?: 0} status ${status.int(2) ?: 0}"
        }
        body.message(2)?.let(::deviceState)
    }

    /** Takes one DeviceState: every property it holds replaces what the session had of that property (a field left out is the default, as in the app's schema). */
    private fun deviceState(values: PbMessage) {
        values.message(PROP_BATTERY)?.let { m ->
            fun level(field: Int, old: Int?): Int? = m.int(field)?.takeIf { it in 1..100 } ?: old
            batteryLeft = level(1, batteryLeft)
            batteryRight = level(2, batteryRight)
            batteryCase = level(3, batteryCase)
        }
        values.message(PROP_ANC)?.let { m ->
            ancMode = (m.int(1) ?: 0).takeIf { it in ANC_OFF..ANC_ADAPTIVE } ?: ancMode
            m.varints(2).takeIf { it.isNotEmpty() }?.let { ancEnabled = it }
        }
        values.message(PROP_EQUALIZER)?.let { m -> eqPoints = m.floats(2).takeIf { it.isNotEmpty() } }
        values.message(PROP_AI_VOICE)?.let { m ->
            aiAuto = m.int(1) ?: 0
            aiKeywords = m.varints(3)
            aiNotify = m.int(5) ?: 0
            aiFilter = m.int(8) ?: 0
        }
        values.message(PROP_DEVICE_INFO)?.let(::deviceInfo)
        values.message(PROP_GESTURES)?.let { m ->
            fun side(field: Int) = IntArray(4) { slot -> m.message(field)?.int(slot + 1) ?: 0 }
            gestures = Gestures(side(1), side(2), m.bool(3) ?: false)
        }
        values.message(PROP_BLUETOOTH_DEVICES)?.let { m ->
            // The other devices' names and addresses stay out of the rows and the report; only how many and in what state.
            peers = m.messages(1).map { it.int(3) ?: 0 }
        }
        values.message(PROP_EAR_DETECT)?.let { m -> earDetect = m.bool(1) ?: false }
        values.message(PROP_MULTIPOINT)?.let { m -> multipoint = m.int(1) ?: 0 }
        values.message(PROP_MUSIC_VOLUME)?.let { m -> volume = m.int(1) ?: 0 }
        values.message(PROP_AUDIO_STORAGE_INFO)?.let { m ->
            storageTotal = m.long(1) ?: 0
            storageUsed = m.long(2) ?: 0
        }
    }

    private fun deviceInfo(m: PbMessage) {
        val parts = m.messages(4).map { part ->
            Part(part.int(1) ?: 0, part.int(4) ?: 0, part.messages(3).map { (it.int(1) ?: 0) to (it.string(2) ?: "") })
        }
        val synced = m.bool(10) ?: false
        info = Info(parts, m.int(8) ?: 0, m.int(9) ?: 0, synced, m.int(11) ?: 0, m.bool(3) ?: false, m.int(5) ?: 0)
        // The app sets the earbuds' clock when they say it is not (DeviceInfo.time_synced): one message, once.
        if (!synced && !timeSyncQueued) {
            timeSyncQueued = true
            outbox += timeSync(Clock.System.now().epochSeconds)
        }
    }

    private fun meta(m: PbMessage) {
        m.message(PROP_ANC)?.let { anc ->
            anc.varints(1).takeIf { it.isNotEmpty() }?.let { ancEnabled = it }
            ancMax = anc.int(2)
        }
        m.message(PROP_EQUALIZER)?.let { eq ->
            eqFrequencies = eq.varints(1).filter { it > 0 }
            eqMin = eq.int(2)
            eqMax = eq.int(3)
        }
        m.message(PROP_AI_VOICE)?.let { ai -> aiModes = ai.varints(1) }
    }

    /** The shared state: the batteries, the noise mode (the three the screens know; Adaptive counts as cancelling and has its own row) and the firmware. */
    private fun rebuild(): EarbudState {
        val values = mutableMapOf<Command, Value>()
        batteryLeft?.let { values[Command.BATTERY_LEFT] = Value.Number(it) }
        batteryRight?.let { values[Command.BATTERY_RIGHT] = Value.Number(it) }
        batteryCase?.let { values[Command.BATTERY_CASE] = Value.Number(it) }
        ancMode?.let { values[Command.ANC_MODE] = Value.Number(sharedMode(it)) }
        firmware()?.let { values[Command.FIRMWARE_VERSION] = Value.Text(it) }
        val offered = ancEnabled.map(::sharedMode).distinct()
        return EarbudState(values = values, noiseModeValues = offered.takeIf { it.isNotEmpty() })
    }

    private fun sharedMode(mode: Int): Int {
        val label = when (mode) {
            ANC_OFF -> "off"
            ANC_ON, ANC_ADAPTIVE -> "anc"
            else -> "transparency"
        }
        return Command.ANC_MODE.labels.entries.first { it.value == label }.key
    }

    /** The main firmware of the parts, one version where they agree. */
    private fun firmware(): String? {
        val versions = info?.parts.orEmpty().mapNotNull { part -> part.firmware.firstOrNull { it.first == FIRMWARE_MAIN }?.second?.takeIf { it.isNotEmpty() } }.distinct()
        return versions.takeIf { it.isNotEmpty() }?.joinToString(" / ")
    }

    /*
     * The rows
     */

    override val groups: List<SettingGroup>
        get() = buildList {
            if (ancMode != null && (ancEnabled.isEmpty() || ANC_ADAPTIVE in ancEnabled)) {
                add(SettingGroup("noise", SettingTab.HOME, listOf(Setting.Toggle(ADAPTIVE, ancMode == ANC_ADAPTIVE))))
            }
            val keywords = aiKeywords
            if (aiAuto != null && keywords != null) {
                add(SettingGroup("yandex_alice", SettingTab.CONTROLS, listOf(
                    Setting.Toggle(ALICE, aiAuto in 1..3),
                    Setting.Choice(PHRASE, PHRASES.entries.firstOrNull { it.value in keywords }?.key, PHRASES.keys.toList()),
                )))
                add(SettingGroup("yandex_voice", SettingTab.CONTROLS, buildList {
                    for ((key, words) in VOICE_GROUPS) add(Setting.Toggle(key, words.any { it in keywords }))
                    aiFilter?.let { add(Setting.Choice(FILTER, FILTERS.getOrNull(it), FILTERS)) }
                    aiNotify?.let { add(Setting.Choice(NOTIFY, NOTIFIES.getOrNull(it), NOTIFIES)) }
                }))
            }
            gestures?.let { g ->
                add(SettingGroup("touch", SettingTab.CONTROLS, listOf(Setting.Toggle(TOUCH, g.enabled))))
                add(SettingGroup("touch_left", SettingTab.CONTROLS, slotRows("left", g.left)))
                add(SettingGroup("touch_right", SettingTab.CONTROLS, slotRows("right", g.right)))
            }
            val wearing = listOfNotNull(
                earDetect?.let { Setting.Toggle(EAR_DETECT, it) },
                multipoint?.let { Setting.Toggle(MULTIPOINT, it == 0) },
            )
            if (wearing.isNotEmpty()) add(SettingGroup("yandex_wearing", SettingTab.DEVICE, wearing))
            if (peers.isNotEmpty()) {
                add(SettingGroup("yandex_peers", SettingTab.DEVICE, peers.mapIndexed { i, s -> Setting.Information("yandex_peer_$i", PEER_STATES.getOrElse(s) { "disconnected" }) }))
            }
        }

    private fun slotRows(side: String, slots: IntArray): List<Setting> =
        SLOTS.mapIndexed { i, slot -> Setting.Choice("yandex_gesture_${side}_$slot", slots[i].takeIf { it > 0 }?.let(GESTURE_NAMES::get), GESTURE_NAMES.drop(1)) }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || ancMode == null) return null
        val mode = when (command.labels[value]) {
            "off" -> ANC_OFF
            "anc" -> ANC_ON
            "transparency" -> ANC_TRANSPARENT
            "adaptive" -> ANC_ADAPTIVE
            else -> return null
        }
        if (ancEnabled.isNotEmpty() && mode !in ancEnabled) return null
        return setAnc(mode)
    }

    private fun setAnc(mode: Int): List<ByteArray> {
        ancMode = mode
        state = rebuild()
        return listOf(setProp(PbWriter().message(PROP_ANC, PbWriter().varint(1, mode.toLong()))))
    }

    override fun change(change: SettingChange): List<ByteArray>? = when (change) {
        is SettingChange.Toggle -> toggled(change.key, change.on)
        is SettingChange.Choice -> chosen(change.key, change.option)
        else -> null
    }

    private fun toggled(key: String, on: Boolean): List<ByteArray>? = when (key) {
        ADAPTIVE -> if (ancMode != null) setAnc(if (on) ANC_ADAPTIVE else ANC_ON) else null
        ALICE -> if (aiAuto != null) {
            val mode = if (on) AUTO_ON else AUTO_OFF
            aiAuto = mode
            listOf(setProp(PbWriter().message(PROP_AI_VOICE, PbWriter().varint(1, mode.toLong()).packedVarints(3, aiKeywords.orEmpty()))))
        } else null
        in VOICE_GROUPS.keys -> aiKeywords?.let { current ->
            val switches = VOICE_GROUPS.mapValues { (k, words) -> if (k == key) on else words.any { it in current } }
            keywordsWrite(switches, PHRASES.entries.firstOrNull { it.value in current }?.key ?: "alice")
        }
        TOUCH -> gestures?.let { g -> gesturesWrite(g.left, g.right, on) }
        EAR_DETECT -> if (earDetect != null) {
            earDetect = on
            listOf(setProp(PbWriter().message(PROP_EAR_DETECT, PbWriter().bool(1, on))))
        } else null
        MULTIPOINT -> if (multipoint != null) {
            val mode = if (on) 0 else 1
            multipoint = mode
            listOf(setProp(PbWriter().message(PROP_MULTIPOINT, PbWriter().varint(1, mode.toLong()))))
        } else null
        else -> null
    }

    private fun chosen(key: String, option: String): List<ByteArray>? {
        val current = aiKeywords
        return when {
            key == PHRASE && current != null && option in PHRASES -> keywordsWrite(VOICE_GROUPS.mapValues { (_, words) -> words.any { it in current } }, option)
            key == FILTER && aiFilter != null && option in FILTERS -> {
                val mode = FILTERS.indexOf(option)
                aiFilter = mode
                listOf(setProp(PbWriter().message(PROP_AI_VOICE, PbWriter().varint(8, mode.toLong()))))
            }
            key == NOTIFY && aiNotify != null && option in NOTIFIES -> {
                val mode = NOTIFIES.indexOf(option)
                aiNotify = mode
                listOf(setProp(PbWriter().message(PROP_AI_VOICE, PbWriter().varint(5, mode.toLong()))))
            }
            key.startsWith("yandex_gesture_") -> {
                val g = gestures ?: return null
                val action = GESTURE_NAMES.indexOf(option).takeIf { it >= 1 } ?: return null
                val (side, slot) = key.removePrefix("yandex_gesture_").split('_').takeIf { it.size == 2 } ?: return null
                val index = SLOTS.indexOf(slot).takeIf { it >= 0 } ?: return null
                val left = g.left.copyOf()
                val right = g.right.copyOf()
                when (side) {
                    "left" -> left[index] = action
                    "right" -> right[index] = action
                    else -> return null
                }
                gesturesWrite(left, right, g.enabled)
            }
            else -> null
        }
    }

    /** The app's way of writing the fast commands (`yv8`, `w7c`): the keywords of every switch that is on, in its order, the phrase last, and 0 when nothing is. */
    private fun keywordsWrite(switches: Map<String, Boolean>, phrase: String): List<ByteArray> {
        val words = keywordsOf(switches, phrase)
        aiKeywords = words
        return listOf(setProp(PbWriter().message(PROP_AI_VOICE, PbWriter().packedVarints(3, words))))
    }

    private fun gesturesWrite(left: IntArray, right: IntArray, enabled: Boolean): List<ByteArray> {
        gestures = Gestures(left, right, enabled)
        fun side(slots: IntArray) = PbWriter().apply { slots.forEachIndexed { i, v -> varint(i + 1, v.toLong()) } }
        return listOf(setProp(PbWriter().message(PROP_GESTURES, PbWriter().message(1, side(left)).message(2, side(right)).bool(3, enabled))))
    }

    /*
     * The equalizer: the bands and the gain range the earbuds name (GetPropsInfo), the gains a list of floats (docs/yandex/PROTOCOL.md section 6).
     */

    override val eqBandsHz: List<Int> get() = if (eqPoints != null) eqFrequencies else emptyList()
    override val eqRangeDb: Int get() = maxOf(abs(eqMin ?: 0), abs(eqMax ?: 0)).takeIf { it > 0 } ?: DEFAULT_EQ_RANGE
    override val eqPresetNames: List<String> get() = emptyList()
    override val eqConfirmed: Boolean get() = false
    override val eqRestoresOnConnect: Boolean get() = false
    override val eq: Any? get() = eqReport
    override val eqReport: BandEqReport?
        get() {
            val points = eqPoints ?: return null
            if (points.size != eqFrequencies.size) return null
            return BandEqReport(null, points.map { it.roundToInt() }, points.map { it.toDouble() })
        }

    override fun eqPresetFrames(name: String): List<ByteArray>? = null

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqWrite(gains.map { it.toDouble() })

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = eqWrite(gains)

    private fun eqWrite(gains: List<Double>): List<ByteArray>? {
        if (eqFrequencies.isEmpty() || gains.size != eqFrequencies.size) return null
        val points = gains.map { it.coerceIn(-eqRangeDb.toDouble(), eqRangeDb.toDouble()).toFloat() }
        eqPoints = points
        return listOf(setProp(PbWriter().message(PROP_EQUALIZER, PbWriter().packedFloats(2, points))))
    }

    /*
     * The device report
     */

    /** The lines the device report adds: what the earbuds said, without names, addresses or serial-like ids. */
    public fun reportLines(): List<String> = buildList {
        add("Messages read:  $framesRead (unparsed $unparsed, authentication required: $authRequired)")
        if (ignoredResponses.isNotEmpty()) add("Responses not read (field: count): ${ignoredResponses.entries.joinToString { "${it.key}: ${it.value}" }}")
        if (lastSetStatuses.isNotEmpty()) add("Last answer to a write (type:status): ${lastSetStatuses.joinToString()}")
        if (failures.isNotEmpty()) add("Writes the earbuds refused: ${failures.takeLast(5).joinToString("; ")}")
        add("Noise control: mode $ancMode, offered ${ancEnabled.ifEmpty { listOf(-1) }}, strongest level ${ancMax ?: "unknown"}")
        add("Equalizer: bands ${eqFrequencies.joinToString(",")}, range ${eqMin ?: "?"}..${eqMax ?: "?"}, gains ${eqPoints?.joinToString(",") ?: "not sent"}")
        add("Assistant: auto start $aiAuto, keywords ${aiKeywords ?: "not sent"}, notify $aiNotify, filtering $aiFilter, modes ${aiModes.ifEmpty { listOf(-1) }}")
        info?.let { i ->
            add("Device: platform ${i.platform} (${PLATFORMS[i.platform] ?: "not in the app's table"}), colour ${i.color}, protocol ${i.protocolVersion}, clock set ${i.timeSynced}, ready for update ${i.readyForOta}, main part ${i.masterPart}")
            i.parts.forEach { p -> add("  part ${PART_NAMES.getOrElse(p.part) { p.part.toString() }}: box ${p.box}, firmware ${p.firmware.joinToString { "${it.first}=${it.second}" }}") }
        }
        gestures?.let { g -> add("Touch: enabled ${g.enabled}, left ${g.left.joinToString(",")}, right ${g.right.joinToString(",")}") }
        add("Ear detection $earDetect, multipoint $multipoint, paired devices listed ${peers.size} (states ${peers.joinToString(",")}), volume $volume, voice storage $storageUsed/$storageTotal")
    }

    /*
     * Messages
     */

    private fun request(request: PbWriter): ByteArray = byteArrayOf(FRAME_PLAIN) + request.build()

    private fun getProp(types: List<Int>, all: Boolean): ByteArray =
        request(PbWriter().message(YandexWire.REQUEST_GET_PROP, PbWriter().packedVarints(1, types).bool(2, all)))

    private fun setProp(property: PbWriter): ByteArray =
        request(PbWriter().message(YandexWire.REQUEST_SET_PROP, PbWriter().message(1, property)))

    private fun timeSync(seconds: Long): ByteArray =
        request(PbWriter().message(YandexWire.REQUEST_ACTION, PbWriter().message(YandexWire.ACTION_TIME_SYNC, PbWriter().varint(1, seconds))))

    public companion object {
        private const val FRAME_PLAIN: Byte = 0
        private const val FRAME_LONG: Byte = 1
        private const val MAX_MESSAGE = 65_536L
        private const val REQUEST_ID = 14

        // The property numbers: DeviceState's fields, and the types GetProp lists (YandexCommands.PROP_*).
        private const val PROP_BATTERY = 1
        private const val PROP_ANC = 2
        private const val PROP_EQUALIZER = 3
        private const val PROP_AI_VOICE = 4
        private const val PROP_DEVICE_INFO = 5
        private const val PROP_GESTURES = 6
        private const val PROP_BLUETOOTH_DEVICES = 7
        private const val PROP_EAR_DETECT = 8
        private const val PROP_MULTIPOINT = 9
        private const val PROP_MUSIC_VOLUME = 10
        private const val PROP_AUDIO_STORAGE_INFO = 11

        /** The property types a GetProp may name: every one but the security key material (13), which PairFree never asks for. */
        private val READABLE = (1..12).toSet()

        private const val SET_OK = 1
        private const val ANC_OFF = 1
        private const val ANC_ON = 2
        private const val ANC_TRANSPARENT = 3
        private const val ANC_ADAPTIVE = 4
        private const val AUTO_OFF = 0
        private const val AUTO_ON = 1
        private const val GESTURE_MAX = 6
        private const val FIRMWARE_MAIN = 1
        private const val DEFAULT_EQ_RANGE = 12
        private val KEYWORD_RANGE = 100..116

        private const val ADAPTIVE = "yandex_adaptive"
        private const val ALICE = "yandex_alice"
        private const val PHRASE = "yandex_phrase"
        private const val FILTER = "yandex_filter"
        private const val NOTIFY = "yandex_notify"
        private const val TOUCH = "yandex_touch"
        private const val EAR_DETECT = "yandex_ear_detect"
        private const val MULTIPOINT = "yandex_multipoint"

        /** `l20`: the wake phrases. */
        private val PHRASES = linkedMapOf("alice" to 100, "yandex" to 101)

        /**
         * The fast commands' switches and their keywords, in the order the app's `yv8` builds the list: calls (accept 111, hang up 112, reject 113), music navigation (next 106,
         * back 108, forward 107), noise control (on 114, off 115), play and pause (continue 103, play 102, pause 105, enough 116, stop 104) and volume (louder 110, quieter 109).
         */
        private val VOICE_GROUPS: Map<String, List<Int>> = linkedMapOf(
            "yandex_calls" to listOf(111, 112, 113),
            "yandex_navigation" to listOf(106, 108, 107),
            "yandex_noise_voice" to listOf(114, 115),
            "yandex_playback" to listOf(103, 102, 105, 116, 104),
            "yandex_volume" to listOf(110, 109),
        )

        /** The keyword list the app sends for these switches and this phrase (an empty set is the one word 0, Unknown). */
        public fun keywordsOf(switches: Map<String, Boolean>, phrase: String): List<Int> {
            val words = buildList {
                for ((key, group) in VOICE_GROUPS) if (switches[key] == true) addAll(group)
                PHRASES[phrase]?.let(::add)
            }
            return words.ifEmpty { listOf(0) }
        }

        /** `j20` and `n20`, by their numbers. */
        private val FILTERS = listOf("off", "anc", "anc_transparency", "all")
        private val NOTIFIES = listOf("off", "on", "with_recording")

        /** `u6d`: Unknown 0, Disabled 1, PlayPause 2, PreviousTrack 3, NextTrack 4, Assistant 5, AncSwitch 6; index 0 is "not set". */
        private val GESTURE_NAMES = listOf("unknown", "disabled", "play_pause", "previous", "next", "assistant", "anc_switch")
        private val SLOTS = listOf("single", "double", "triple", "long")

        /** `zr3`: Disconnected 0, Connected 1, ActiveAudio 2, ActiveCall 3. */
        private val PEER_STATES = listOf("disconnected", "connected", "audio", "call")

        /** `vs8`: UnknownPart 0, EarphoneLeft 1, EarphoneRight 2, ChargeCase 3, MainDevice 4. */
        private val PART_NAMES = listOf("unknown", "left", "right", "case", "main")

        /** DeviceInfo.platform (`it8`): the families the app's table lists. */
        private val PLATFORMS = mapOf(0 to "unknown", 23 to "cherry", 36 to "nota", 37 to "monocle", 40 to "monocle lite", 41 to "blueberry")

        /** The names the debug log gives a request by its field. */
        private val COMMAND_NAMES = mapOf(
            YandexWire.REQUEST_GET_PROPS_INFO to YandexCommands.REQUEST_GET_PROPS_INFO,
            YandexWire.REQUEST_GET_PROP to YandexCommands.REQUEST_GET_PROP,
            YandexWire.REQUEST_SET_PROP to YandexCommands.REQUEST_SET_PROP,
            YandexWire.REQUEST_ACTION to YandexCommands.ACTION_TIME_SYNC,
        )

        /** The properties PairFree reads, by their ids in the table. */
        public val PROPERTIES: List<String> = listOf(
            YandexCommands.PROP_BATTERY, YandexCommands.PROP_ANC, YandexCommands.PROP_EQUALIZER, YandexCommands.PROP_AI_VOICE, YandexCommands.PROP_DEVICE_INFO,
            YandexCommands.PROP_GESTURES, YandexCommands.PROP_BLUETOOTH_DEVICES, YandexCommands.PROP_EAR_DETECT, YandexCommands.PROP_MULTIPOINT,
            YandexCommands.PROP_MUSIC_VOLUME, YandexCommands.PROP_AUDIO_STORAGE_INFO,
        )

        /** The frame of a request as the app's transport sends it: `00` and the protobuf. */
        public fun frameOf(protobuf: ByteArray): ByteArray = byteArrayOf(FRAME_PLAIN) + protobuf
    }
}
