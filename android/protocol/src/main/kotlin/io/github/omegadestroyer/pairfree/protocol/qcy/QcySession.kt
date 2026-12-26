package io.github.omegadestroyer.pairfree.protocol.qcy

import io.github.omegadestroyer.pairfree.protocol.sortedByKey
import io.github.omegadestroyer.pairfree.protocol.EqBandTune

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.protocol.PowerActions
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * One connection to QCY earbuds on QCY's own protocol (docs/qcy/PROTOCOL.md), shown on PairFree's screens.
 * The model comes from the vendor id the earbuds advertise, which the connection found before opening the
 * channel; its entry in data/qcy/devices.json (QCY's control panel for it) says which noise modes,
 * switches and touch controls it has. Each setting shows once the earbuds report it.
 *
 * Messages go out and come in as [GattEnvelope]s: items in QCY packets on the command characteristic, the
 * earbuds' reports on the settings characteristic, and the version, battery and key table on their own.
 * A change shows at once; [takeReadBacks] then gives the requests that confirm it.
 *
 * @param model the model the advert named, or null when the earbuds were not found by their advert or
 *   advertise a vendor id PairFree does not know: then every common setting is asked for.
 */
public class QcySession(
    override val model: QcyModel?,
    advert: QcyAdvert? = null,
    /** A model of QCY Audio that PairFree's table lacks (the C50i of issue #131): its switches write 01 and 00 and item 10 is touch control, not a sleep mode. */
    private val audioApp: Boolean = false,
) : QcyControl {
    override var state: EarbudState = EarbudState()
        private set

    override var firmware: String? = null
        private set

    override val service: String get() = QcyWire.SERVICE

    /** The last value of each item and characteristic PairFree reads, for the device report. */
    override val replies: Map<String, ByteArray> get() = _replies
    private val _replies = linkedMapOf<String, ByteArray>()

    private val form: Form get() = model?.form ?: Form.EARBUDS
    private val readBacks = mutableListOf<ByteArray>()
    private val values = mutableMapOf<Int, ByteArray>()
    private var noise: Int? = null
    private var lastCancelling: Int? = null
    private var lastTransparency: Int? = null
    private var keys: Map<Int, Int>? = null
    private var graphic: Pair<Int, List<Int>>? = null   // the EQ characteristic: its type, then a gain per band in dB
    private var parametric: QcyParametric? = null
    private var maxEq: Int? = null                      // item 44: the most bands the earbuds take (QCY's app trims a longer EQ to it)
    private var head: Map<Int, Int> = emptyMap()         // item 51: nod (1) and shake (2) to QCY's action (0 none, 1 answer, 2 reject)
    private var ai: QcyAiState? = null                   // item 54: the AI noise cancelling state
    private var aiConfig: List<QcyAiTarget>? = null      // item 56: the scenario matrix in use (nine entries)
    private var aiDefault: List<QcyAiTarget>? = null     // item 55: the default scenario matrix
    private var finding = false                          // the phone plays the find sound
    private var mutedLeft = false
    private var mutedRight = false
    private var phones: List<QcyPhone> = emptyList()     // item 4D: the paired phones, and which are connected
    private var pairing = false                          // item 66: pairing a new phone is on
    private var pairKnown = false                        // the earbuds have answered item 66 or 4D, so they take a pairing write
    private var phoneActionPending = false               // a connect, disconnect or delete of one phone was sent: its answer (4F) is followed by a read of the list

    init {
        advert?.let { battery(byteArrayOf(raw(it.left), raw(it.right), raw(it.case))) }
    }

    private fun raw(level: Int?): Byte = (level ?: 0).toByte()

    /** What is read on opening the channel: the version, battery and settings, then each item the model has. */
    override fun start(): List<ByteArray> = buildList {
        add(GattEnvelope.read(QcyWire.VERSION_SHORT))
        add(GattEnvelope.read(QcyWire.BATTERY_SHORT))
        add(GattEnvelope.read(QcyWire.SETTINGS_SHORT))
        for (item in items()) add(request(item))
        if (model == null || model.touch != null) add(GattEnvelope.read(QcyWire.KEYS_SHORT))
        // The EQ: the characteristic on models that have it, and the parametric EQ on those that answer for it.
        if (model?.eq != null) {
            add(GattEnvelope.read(QcyWire.EQ_SHORT))
            // An older JieLi model's multi-EQ (its panel has a top-level Q) is read as QCY's item 20, then 22 (JLDeviceImpl.getEQInfoFQG).
            if (model.protocol == QcyProtocol.JIELI && model.eq.defaultQs.isNotEmpty()) add(request(QcyItem.MULTI_EQ))
            add(request(QcyItem.MULTI_EQ_2))
            if (model?.eq?.paramPresets.orEmpty().isNotEmpty()) add(request(QcyItem.MAX_EQ_COUNT))
        }
    }

    /**
     * The items asked for: the model's noise item and switches, or for an unknown model the common ones; and on every model
     * the prompt volume, which QCY's panels list from its server: earbuds without it do not answer.
     */
    private fun items(): List<Int> {
        val m = model ?: return (UNKNOWN_MODEL_ITEMS + QcyItem.ADAPTIVE_EQ + newerItems(null) + QcyItem.TONE_VOLUME).distinct()
        return buildList {
            add(QcyItem.TONE_VOLUME)
            if (m.anc.isNotEmpty()) add(if (m.anc.all { it.legacy }) QcyItem.NOISE_MODE else QcyItem.ANC_SETTING)
            addAll(m.settings.map { it.item })
            if (m.balance) add(QcyItem.BALANCE)
            if (m.sleepTimer) add(QcyItem.POWER_MANAGER)
            // The newer rows, only where the model's panel lists them (data/qcy/devices.json flags; tools/import_qcy_panels.py --flags).
            addAll(newerItems(m))
        }.distinct()
    }

    /**
     * The items of the newer rows (QCY's 4.x panels): what each flag of the model says it has. A model PairFree does not know ([m] null) is asked for all of
     * them, as for every other item, and shows what it answers.
     */
    private fun newerItems(m: QcyModel?): List<Int> = buildList {
        if (m == null || m.headControl) addAll(listOf(QcyItem.HEAD_ACTION, QcyItem.SENSOR_CONFIG))
        if (m == null || m.aiAnc) addAll(listOf(QcyItem.AI_ANC, QcyItem.AI_ANC_DEFAULT, QcyItem.AI_ANC_CONFIG))
        if (m == null || m.spatialAudio) add(QcyItem.SPACE_AUDIO_MODE)
        if (m == null || m.gameConfig) add(QcyItem.GAME_CONFIG)
        if (m == null || m.disconnectPower) add(QcyItem.DISCONNECT_POWER)
        if (m == null || m.phoneList) addAll(listOf(QcyItem.PHONE_INFO, QcyItem.PHONE_STATUS, QcyItem.MULTI_PAIR))
    }

    private fun request(item: Int) = GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.request(item))

    private fun command(item: Int, vararg value: Int) = GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.of(item, *value))

    /**
     * The ear tip fit test (item 11, "Fit detection" in the panel; read from QCY's app 4.0.7, `CompactnessActivityEarphone` and `QCYConnectManager.setCompactnessEnable`):
     * 01 01 01 starts it, 00 00 00 ends it. The phone plays a sound while the earbuds measure ([EarbudState.fitSound]); the earbuds answer item 11 with a status (2 is a
     * result), then the left and the right result.
     */
    override fun startFitTest(): List<ByteArray>? {
        if (model?.fitTest != true) return null
        state = state.copy(fit = null)
        return listOf(command(QcyItem.FIT_TEST, 1, 1, 1))
    }

    private fun fitResult(v: ByteArray) {
        if (v.size < 3 || v[0].toInt() != 2) return
        fun fit(b: Byte) = when (b.toInt()) {
            3 -> FitResult.Fit.GOOD
            1, 2 -> FitResult.Fit.NOT_FIT
            else -> FitResult.Fit.UNKNOWN
        }
        state = state.copy(fit = FitResult(fit(v[1]), fit(v[2])))
        // QCY's app turns the test off once it has its result.
        outbox += command(QcyItem.FIT_TEST, 0, 0, 0)
    }

    private val outbox = mutableListOf<ByteArray>()

    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }

    /** The battery read, to send again now and then. */
    override fun batteryRequests(): List<ByteArray> = listOf(GattEnvelope.read(QcyWire.BATTERY_SHORT))

    /** The requests that confirm the last changes, for the connection to send a little later. */
    override fun takeReadBacks(): List<ByteArray> = readBacks.distinctBy { it.toList() }.also { readBacks.clear() }

    /**
     * False for what PairFree never sends: resets, pairing, test and firmware traffic, renaming, clock and alarm. A timed
     * power off of 0 minutes, which turns the earbuds off at once, passes: it comes only from the power off action, which
     * the user confirms on screen (owner, 2026-11-03).
     */
    override fun allowed(envelope: ByteArray): Boolean {
        val out = GattEnvelope.out(envelope) ?: return false
        if (out.operation == GattEnvelope.READ) return out.short in READABLE
        return when (out.short) {
            QcyWire.COMMAND_SHORT -> QcyPacket.parse(out.value).none { it.item in QcyItem.NEVER_SEND }
            QcyWire.KEYS_SHORT -> true
            // A custom curve only: the type for it, then a gain per band.
            QcyWire.EQ_SHORT -> out.value.size > 1 && (out.value[0].toInt() and 0xFF == EQ_CUSTOM ||
                model?.soundpeatsEq == true && out.value[0].toInt() == 0 && (out.value.size - 3) % 6 == 0)
            else -> false
        }
    }

    /** Applies one message from the earbuds. Returns true when [state] or [groups] changed. */
    override fun receive(envelope: ByteArray): Boolean {
        val message = GattEnvelope.parse(envelope) ?: return false
        val before = state to groups
        val v = message.value
        when (message.short) {
            QcyWire.SETTINGS_SHORT, QcyWire.COMMAND_SHORT -> QcyPacket.parse(v).forEach(::entry)
            QcyWire.BATTERY_SHORT -> {
                _replies["battery"] = v.copyOf()
                battery(v)
            }
            QcyWire.VERSION_SHORT -> {
                _replies["version"] = v.copyOf()
                version(v)
            }
            QcyWire.KEYS_SHORT -> {
                _replies["keys"] = v.copyOf()
                keys = (0 until v.size / 2).associate { (v[it * 2].toInt() and 0xFF) to (v[it * 2 + 1].toInt() and 0xFF) }
            }
            QcyWire.EQ_SHORT -> {
                _replies["eq"] = v.copyOf()
                graphicEq(v)
            }
        }
        refresh()
        return (state to groups) != before
    }

    private fun entry(e: QcyEntry) {
        if (e.item == QcyItem.PAIR_NAME) return
        // The phone list (4D: each phone's address and name) and a phone's status (4F: its address) are other people's and the user's own phones': they never go in a report.
        if (e.item !in PRIVATE_ITEMS) _replies[e.item.toString(16).uppercase().padStart(2, '0')] = e.value.copyOf()
        if (e.value.isEmpty()) return
        when (e.item) {
            QcyItem.ANC_SETTING -> if (e.value.size >= 3) noise((e.u8(0) shl 16) or (e.u8(1) shl 8) or e.u8(2))
            QcyItem.NOISE_MODE -> noise(e.u8(0))
            QcyItem.BATTERY -> battery(e.value)
            QcyItem.VERSION -> version(e.value)
            QcyItem.KEY_FUNCTION -> keys = (0 until e.value.size / 2).associate { e.u8(it * 2) to e.u8(it * 2 + 1) }
            QcyItem.FIT_TEST -> fitResult(e.value)
            QcyItem.MAX_EQ_COUNT -> maxEq = e.u8(0).takeIf { it > 0 }
            QcyItem.MULTI_EQ_2 -> QcyParametric.parse(e.value, typed = true)?.let { parametric = it }
            QcyItem.MULTI_EQ -> QcyParametric.parse(e.value, typed = false)?.let { parametric = it }
            QcyItem.SENSOR_CONFIG -> head = (0 until e.value.size / 2).associate { e.u8(it * 2) to e.u8(it * 2 + 1) }
            QcyItem.AI_ANC -> if (e.value.size >= 5) ai = QcyAiState(e.u8(0), e.u8(1), e.u8(2), e.u8(3), e.u8(4)) else values[e.item] = e.value.copyOf()
            QcyItem.AI_ANC_CONFIG -> parseAi(e.value)?.let { aiConfig = it } ?: run { values[e.item] = e.value.copyOf() }
            QcyItem.AI_ANC_DEFAULT -> parseAi(e.value)?.let { aiDefault = it } ?: run { values[e.item] = e.value.copyOf() }
            QcyItem.PHONE_INFO -> {
                phones = parsePhones(e.value)
                pairKnown = true
            }
            // A phone's status (4F: its address, then the status, QCY Audio 1.2.2 `PhoneStatusBean`): 10 and 11 are the list being sent and 7 is ignored by QCY's own screen; any other
            // answer to an action of ours is followed by a read of the list, as `MultiConfigVM.onValueReceive` does.
            QcyItem.PHONE_STATUS -> {
                val status = e.value.getOrNull(PHONE_STATUS_AT)?.toInt()?.and(0xFF)
                if (phoneActionPending && status != null && status !in PHONE_STATUS_IGNORED) {
                    phoneActionPending = false
                    outbox += request(QcyItem.PHONE_INFO)
                }
            }
            QcyItem.MULTI_PAIR -> {
                pairing = e.value.isNotEmpty() && e.u8(0) == 1
                pairKnown = true
            }
            else -> values[e.item] = e.value.copyOf()
        }
    }

    /** QCY's AI noise cancelling matrix: nine entries of five bytes (activity, noise, mode, scene, level). */
    private fun parseAi(v: ByteArray): List<QcyAiTarget>? {
        if (v.size < AI_ENTRIES * AI_ENTRY) return null
        return (0 until AI_ENTRIES).map { i ->
            val at = i * AI_ENTRY
            QcyAiTarget(v[at].toInt() and 0xFF, v[at + 1].toInt() and 0xFF, v[at + 2].toInt() and 0xFF, v[at + 3].toInt() and 0xFF, v[at + 4].toInt() and 0xFF)
        }
    }

    /** QCY's phone list (item 4D, `PhoneBeanList`): a count, then each entry's length, status, address and name. */
    private fun parsePhones(v: ByteArray): List<QcyPhone> {
        if (v.isEmpty()) return emptyList()
        val out = mutableListOf<QcyPhone>()
        var at = 1
        while (at < v.size) {
            val length = v[at].toInt() and 0xFF
            if (length < 7 || at + 1 + length > v.size) break
            val entry = v.copyOfRange(at + 1, at + 1 + length)
            fun u8(i: Int) = entry[i].toInt() and 0xFF
            val mac = (1..6).joinToString(":") { u8(it).toString(16).uppercase().padStart(2, '0') }
            val name = entry.copyOfRange(7, entry.size).takeWhile { it.toInt() != 0 }.toByteArray().decodeToString().trim()
            out += QcyPhone(name.ifEmpty { mac }, mac, u8(0))
            at += 1 + length
        }
        return out
    }

    /**
     * The EQ characteristic as QCY's EQDataBean reads it: the type (0xFF a custom curve), then a gain per band in
     * signed whole dB; with two more bytes on some models (the game EQ type and the mode).
     */
    private fun graphicEq(v: ByteArray) {
        val bands = model?.eq?.bands ?: return
        if (v.size < 1 + bands) return
        graphic = (v[0].toInt() and 0xFF) to (1..bands).map { v[it].toInt() }
    }

    /**
     * The EQ the earbuds reported: the parametric one where they answered for it, else the characteristic's.
     * The characteristic's counts as a known curve only while it holds a custom one (type 0xFF): QCY's presets
     * are its server's curves, which PairFree does not have.
     */
    override val eq: QcyEq?
        get() {
            val spec = model?.eq ?: return null
            parametric?.let { p -> return QcyEq(p.bands.map { it.hz }, p.bands.map { b -> roundDb(b.gainHundredths) }, custom = true, maxDb = spec.maxDb, qs = p.bands.map { it.qHundredths / 100.0 }) }
            val (type, gains) = graphic ?: return null
            return QcyEq(spec.freqs, gains, custom = type == EQ_CUSTOM, maxDb = spec.maxDb)
        }

    /**
     * One of the model's parametric presets (`preset_params`), written as QCY's app writes it (`QCYConnectManager.setEQWtihQFG`): the earbuds' own EQ item, the preset's
     * `id` as the EQ index where the panel gives one (else QCY's custom index), the panel's master gain (else minus the highest gain), and the preset's bands, padded with
     * empty ones to the slots the earbuds reported on QCY's own protocol, not on older JieLi models (JLDeviceImpl.setEQWtihQFG sends only the preset's bands). Null for a
     * name that is not one, before the earbuds have answered for their parametric EQ, and for a preset with more bands than the earbuds have slots.
     */
    override fun eqPreset(name: String): List<ByteArray>? {
        val preset = model?.eq?.paramPresets?.firstOrNull { it.name == name } ?: return null
        val p = parametric ?: return null
        if (preset.bands.size > maxOf(p.slots, p.bands.size) || preset.bands.size > (maxEq ?: Int.MAX_VALUE)) return null
        val item = writeItem()
        val bands = preset.bands.map { QcyParametric.Band(it.hz, hundredths(it.gainDb), hundredths(it.q), if (item == QcyItem.MULTI_EQ_2) it.type else null) }
        val master = preset.masterDb?.let(::hundredths) ?: -(preset.bands.maxOf { it.gainDb }.coerceAtLeast(0.0).let(::hundredths))
        val next = p.copy(item = item, index = preset.id?.takeIf { it in 1..126 } ?: EQ_CUSTOM, masterHundredths = master, bands = bands)
        parametric = next
        readBacks += request(item)
        return listOf(GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.build(QcyEntry(item, next.bytes(pad = model?.protocol != QcyProtocol.JIELI)))))
    }

    /**
     * The item a parametric EQ write goes as. An older JieLi control panel without a top-level filter-type list (`iitType`) is written by QCY's app as item 20 (32),
     * six bytes a band, with no types (`QCYConnectManager.setEQData`: `TextUtils.isEmpty(customEQJson.optString("iitType"))` -> `JLDeviceImpl.setEQWtihQFG`); the
     * importer turns an absent `iitType` into band type 255. Other models write the item they answered for.
     */
    private fun writeItem(): Int {
        val eq = model?.eq
        val untyped = model?.protocol == QcyProtocol.JIELI && !eq?.defaultQs.isNullOrEmpty() && eq?.paramPresets?.isNotEmpty() == true &&
            eq.paramPresets.all { preset -> preset.bands.all { it.type == 255 } }
        return if (untyped) QcyItem.MULTI_EQ else parametric?.item ?: QcyItem.MULTI_EQ
    }

    private fun hundredths(v: Double): Int = (if (v < 0) v * 100 - 0.5 else v * 100 + 0.5).toInt()

    /** True while the EQ PairFree knows is the parametric one, which travels as QCY's items. */
    internal val parametricOnly: Boolean get() = parametric != null

    private fun roundDb(hundredths: Int): Int = (if (hundredths < 0) hundredths - 50 else hundredths + 50) / 100

    /**
     * A curve of the user's own, as QCY's app writes one: the parametric EQ (item 22, or 20 on models that
     * answered that) with the earbuds' own bands and new gains, under QCY's custom index (255) and a master gain
     * that keeps the highest band from clipping; else the characteristic with QCY's custom type (0xFF) and a gain
     * per band.
     */
    override fun eqCustom(gains: List<Int>): List<ByteArray>? = custom(gains, null)

    override fun eqCustom(gains: List<Int>, tune: List<EqBandTune>): List<ByteArray>? = if (parametric?.bands?.size == tune.size) custom(gains, tune) else null

    private fun custom(gains: List<Int>, tune: List<EqBandTune>?): List<ByteArray>? {
        val spec = model?.eq ?: return null
        val clamped = gains.map { it.coerceIn(-spec.maxDb, spec.maxDb) }
        parametric?.let { p ->
            if (clamped.size != p.bands.size) return null
            val item = writeItem()
            val next = p.copy(item = item, index = EQ_CUSTOM, masterHundredths = -(clamped.maxOrNull() ?: 0).coerceAtLeast(0) * 100,
                bands = p.bands.mapIndexed { i, b ->
                    val t = tune?.get(i)
                    b.copy(hz = t?.hz ?: b.hz, gainHundredths = clamped[i] * 100, qHundredths = t?.let { hundredths(it.q) } ?: b.qHundredths)
                })
            parametric = next
            readBacks += request(item)
            return listOf(GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.build(QcyEntry(item, next.bytes(pad = model?.protocol != QcyProtocol.JIELI)))))
        }
        if (graphic == null || clamped.size != spec.bands) return null
        graphic = EQ_CUSTOM to clamped
        readBacks += GattEnvelope.read(QcyWire.EQ_SHORT)
        return listOf(GattEnvelope.write(QcyWire.EQ_SHORT, byteArrayOf(EQ_CUSTOM.toByte()) + ByteArray(clamped.size) { clamped[it].toByte() }))
    }

    /**
     * The earbuds were told to apply their own preset of [type] (a JieLi model's older EQ, [QcyJieliSession.eqPreset]): the curve under it is unknown to PairFree, so what
     * it holds is that type with the gains it had, and the EQ is read back to see what the earbuds say.
     */
    internal fun presetTypeSent(type: Int) {
        graphic = graphic?.let { type to it.second }
        readBacks += GattEnvelope.read(QcyWire.EQ_SHORT)
    }

    private fun noise(v: Int) {
        noise = v
        when (modeOf(v)) {
            CANCELLING -> lastCancelling = v
            TRANSPARENCY -> lastTransparency = v
        }
    }

    /** The noise mode a packed value is: by the model's ranges, else by the mode byte (or the older one-byte ranges). */
    private fun modeOf(v: Int): String? {
        model?.anc?.firstOrNull { it.covers(v) }?.let { return it.mode }
        return if (v > 0xFF) {
            when (v shr 16) {
                1 -> CANCELLING
                2 -> OFF
                3, 4 -> TRANSPARENCY
                else -> null
            }
        } else {
            when (v) {
                LEGACY_OFF -> OFF
                in LEGACY_CANCELLING -> CANCELLING
                in LEGACY_TRANSPARENCY -> TRANSPARENCY
                else -> null
            }
        }
    }

    /** The battery: left, right and case, each with bit 7 for charging; 0 or over 100 is unknown. */
    private fun battery(v: ByteArray) {
        if (v.size < 3) return
        fun level(i: Int) = (v[i].toInt() and 0x7F).takeIf { it in 1..100 }
        val values = if (form == Form.EARBUDS) {
            mapOf(Command.BATTERY_LEFT to Value.Number(level(0)), Command.BATTERY_RIGHT to Value.Number(level(1)), Command.BATTERY_CASE to Value.Number(level(2)))
        } else {
            mapOf(Command.BATTERY_LEFT to Value.Number(level(0) ?: level(1)))
        }
        state = state.copy(values = state.values + values)
    }

    /** The version: ASCII on some models, else three bytes (or six, left then right). */
    private fun version(v: ByteArray) {
        if (v.isEmpty()) return
        val text = if (v.all { it in PRINTABLE }) {
            v.decodeToString().trim()
        } else if (v.size >= 3) {
            "${v[0].toInt() and 0xFF}.${v[1].toInt() and 0xFF}.${v[2].toInt() and 0xFF}"
        } else {
            null
        }
        firmware = text?.ifEmpty { null } ?: firmware
    }

    private fun on(item: Int): Boolean? = values[item]?.firstOrNull()?.let { it.toInt() == 1 }

    /** Puts what the earbuds reported where the shared screens read it. */
    private fun refresh() {
        val out = state.values.toMutableMap()
        firmware?.let { out[Command.FIRMWARE_VERSION] = Value.Text("${model?.code ?: BRAND}_$it") }
        if (sharedNoise) noise?.let { v -> modeOf(v)?.let { out[Command.ANC_MODE] = Value.Number(ancNumber(if (it == CANCELLING) "anc" else it)) } }
        on(QcyItem.GAME_MODE)?.let { out[Command.GAME_MODE] = Value.Switch(it) }
        values[QcyItem.GAME_CONFIG]?.firstOrNull()?.let { out[Command.GAME_MODE] = Value.Switch(it.toInt() == 1) }
        on(QcyItem.IN_EAR)?.let { out[Command.IN_EAR_DETECTION] = Value.Switch(it) }
        on(QcyItem.WEARING)?.let { out[Command.IN_EAR_DETECTION] = Value.Switch(it) }
        on(QcyItem.LDAC)?.let { out[Command.LDAC] = Value.Switch(it) }
        on(QcyItem.MULTIPOINT)?.let { out[Command.MULTIPOINT] = Value.Switch(it) }
        state = state.copy(values = out, fitTest = model?.fitTest == true, fitSound = model?.fitTest == true)
    }

    /** Off, cancelling and transparency on the shared control, where the model has all three (or is not known). */
    public val sharedNoise: Boolean
        get() = model == null || listOf(OFF, CANCELLING, TRANSPARENCY).all { model.mode(it) != null }

    /** Every setting the earbuds have, grouped by heading and tab. */
    override val groups: List<SettingGroup>
        get() = listOfNotNull(
            group("noise", SettingTab.HOME, noiseRows()),
            group(
                "sound", SettingTab.SOUND,
                listOfNotNull(
                    values[QcyItem.BALANCE]?.takeIf { model?.balance != false }?.let { Setting.Level("balance", (it[0].toInt() and 0xFF).coerceIn(0, BALANCE_MAX), 0, BALANCE_MAX) },
                    spatialRow(),
                    toggle(QcyItem.ADAPTIVE_EQ, "dynamic_eq"),
                    toggle(QcyItem.ADAPTIVE_VOLUME, "adaptive_volume"),
                ),
            ),
            group("ai_matrix", SettingTab.HOME, aiRows()),
            group("qcy_game", SettingTab.HOME, gameRows()),
            group("qcy_btn_anc", SettingTab.DEVICE, btnAncRows()),
            group(
                "other", SettingTab.DEVICE,
                listOfNotNull(
                    // QCY Audio's own name for item 10 is touchEnable (TouchBTNVM), which a model with buttons has no use for: the two apps disagree, so no row.
                    toggle(QcyItem.SLEEP_MODE, "sleep_mode").takeUnless { audioApp },
                    toggle(QcyItem.WIND_DETECTION, "wind_detection"),
                    toggle(QcyItem.LED_MODE, "led"),
                    toggle(QcyItem.POWER_SAVING, "power_saving"),
                    toggle(QcyItem.BASS_BOOST, "bass_boost"),
                    timerRow(),
                    disconnectPowerRow(),
                    promptVolumeRow(),
                ) + choiceRows(),
            ),
            group("phone_list", SettingTab.DEVICE, deviceRows()),
            group("find", SettingTab.DEVICE, findRows()),
            group("qcy_head", SettingTab.CONTROLS, headRows()),
            group(PowerActions.GROUP, SettingTab.DEVICE, listOfNotNull(Setting.Action(PowerActions.POWER_OFF).takeIf { model?.sleepTimer == true })),
        ) + touchGroups()

    /** Spatial audio: item 5B's off, fixed and head tracking on the models that answer it, else the older on and off (item 2D). */
    private fun spatialRow(): Setting? {
        val v = values[QcyItem.SPACE_AUDIO_MODE]?.takeIf { model?.spatialAudio != false }?.firstOrNull()?.toInt()?.and(0xFF)
            ?: return toggle(QcyItem.SPATIAL_AUDIO, "spatial_audio")
        val current = when (v) {
            SPATIAL_OFF -> "off"
            SPATIAL_FIXED -> "fixed"
            SPATIAL_HEAD -> "head_tracking"
            else -> null
        }
        return Setting.Choice(SPATIAL_KEY, current, SPATIAL_OPTIONS)
    }

    /**
     * The AI noise cancelling (items 54 to 56, the panel's "AI Scene Noise Cancellation" row; the layout is checked against QCY Audio 1.2.2): the switch, then the nine cells of its matrix, one for each
     * activity (standing, walking, running) and noise level (low, medium, high). A cell holds what the earbuds should do there.
     */
    private fun aiRows(): List<Setting> {
        if (model?.aiAnc == false) return emptyList()
        val state = ai
        val config = aiConfig ?: aiDefault
        if (state == null && config == null) return emptyList()
        return buildList {
            state?.let { add(Setting.Toggle("qcy_ai_anc", it.on)) }
            for (activity in 1..3) for (noise in 0..2) {
                val target = config?.firstOrNull { it.activity == activity && it.noise == noise }
                add(Setting.Choice("qcy_ai_${activity}_$noise", target?.let(::aiToken), aiOptions()))
            }
        }
    }

    private fun aiToken(t: QcyAiTarget): String? = when {
        t.mode == AI_OFF -> "off"
        t.mode == AI_TRANSPARENCY -> "transparency_${(t.level - aiFirstLevel() + 1).coerceIn(1, aiLevels())}"
        t.mode == AI_CANCELLING && t.scene == AI_ADAPTIVE -> "adaptive"
        t.mode == AI_CANCELLING -> AI_SCENES.entries.firstOrNull { it.value == t.scene }?.key?.let { "anc_${it}_${t.level + 1}" }
        else -> null
    }

    /**
     * The value byte of a matrix cell's transparency level 1: the low byte of the model's item 17 range (`from` is the packed mode, scene and value, so 0x030103
     * starts at 3), never below 1, which is where the panel's AI row starts its transparency (`minLevel` 1, `maxLevel` 6).
     */
    private fun aiFirstLevel(): Int = ((model?.mode(TRANSPARENCY)?.from ?: 1) and 0xFF).coerceAtLeast(1)

    /** The transparency levels a matrix cell has: the model's own range from [aiFirstLevel] to the low byte of its `to` (the panel's `maxLevel` 6). */
    private fun aiLevels(): Int = (((model?.mode(TRANSPARENCY)?.to ?: AI_MAX_LEVEL) and 0xFF) - aiFirstLevel() + 1).coerceIn(1, AI_MAX_LEVEL)

    /** The options a matrix cell offers: its transparency strength levels are the model's own, not a fixed six. */
    private fun aiOptions(): List<String> {
        return listOf("off") + (1..aiLevels()).map { "transparency_$it" } +
            AI_SCENES.keys.flatMap { scene -> (1..3).map { "anc_${scene}_$it" } }
    }

    /** The mode, scene and level a matrix option stands for, or null for an option this model's matrix does not have. */
    private fun aiTarget(option: String): QcyAiTarget? = when {
        option == "off" -> QcyAiTarget(0, 0, AI_OFF, 0, 0)
        option == "adaptive" -> QcyAiTarget(0, 0, AI_CANCELLING, AI_ADAPTIVE, 0)
        option.startsWith("transparency_") -> option.removePrefix("transparency_").toIntOrNull()?.takeIf { it in 1..aiLevels() }?.let { level ->
            QcyAiTarget(0, 0, AI_TRANSPARENCY, 1, aiFirstLevel() + level - 1)
        }
        option.startsWith("anc_") -> {
            // The scene name itself can hold an underscore (anti_wind): split before the last one, not before the first.
            val body = option.removePrefix("anc_")
            val scene = AI_SCENES[body.substringBeforeLast('_')] ?: return null
            val level = body.substringAfterLast('_').toIntOrNull()?.minus(1) ?: return null
            if (level !in 0..2) null else QcyAiTarget(0, 0, AI_CANCELLING, scene, level)
        }
        else -> null
    }

    /** The game mode and its game sound effects (item 4A), as QCY's gameModePro screen sets them. */
    private fun gameRows(): List<Setting> {
        if (model?.gameConfig == false) return emptyList()
        val v = values[QcyItem.GAME_CONFIG] ?: return emptyList()
        // The game mode itself is the Home tab's quick switch (Command.GAME_MODE, which writes this item); only the effects are a row of their own.
        return listOfNotNull(v.getOrNull(1)?.let { Setting.Toggle("qcy_game_effects", it.toInt() == 1) })
    }

    /**
     * The connected phones (items 4D and 66): the paired-device list, and pairing a new phone. The new phone pairs in its own Bluetooth
     * settings; the earbuds only have to be in pairing mode, as QCY's app puts them from its multi-device screen.
     */
    private fun deviceRows(): List<Setting> {
        // Only after the earbuds have answered item 66 or 4D, and on a model flagged for them (an unknown model asks, and shows what it answers).
        if (!pairKnown || model?.phoneList == false) return emptyList()
        return buildList {
            add(Setting.Action("qcy_pair", pairing))
            // Plain text, one line of names: a name may hold a comma or be "none" and still shows as it is.
            phones.filter { it.connected }.takeIf { it.isNotEmpty() }?.let { add(Setting.Information("qcy_phones_connected", it.joinToString(", ") { p -> p.name })) }
            if (phones.isNotEmpty()) add(Setting.Information("qcy_phones_paired", phones.joinToString(", ") { it.name }))
            // Connect, disconnect and forget one phone (QCY Audio 1.2.2 `MultiConfigVM`: item 4D written as an action and the phone's address). The phones are named in the options.
            val connecting = phones.any { it.status == PHONE_CONNECTING }
            val connected = phones.filter { it.connected }
            val idle = phones.filter { !it.connected && it.status != PHONE_CONNECTING }
            if (idle.isNotEmpty() && !connecting && connected.size < maxConnectedPhones()) add(Setting.Choice(PHONE_CONNECT_KEY, null, idle.map(::phoneLabel)))
            if (connected.isNotEmpty() && !connecting) add(Setting.Choice(PHONE_DISCONNECT_KEY, null, connected.map(::phoneLabel)))
            if (phones.isNotEmpty()) add(Setting.Choice(PHONE_DELETE_KEY, null, phones.map(::phoneLabel)))
        }
    }

    /** A phone as the rows name it; two phones with one name are told apart by the end of their address. */
    private fun phoneLabel(p: QcyPhone): String = if (phones.count { it.name == p.name } > 1) "${p.name} (${p.mac.takeLast(5)})" else p.name

    /** The most phones the earbuds hold at once: three, two while LDAC is on (`MultiConfigVM.connectPhone` shows "maximum" past that). */
    private fun maxConnectedPhones(): Int = if (on(QcyItem.LDAC) == true) 2 else 3

    /** Item 4D as a write: the action (1 connect, 2 delete, 3 disconnect) and the phone's six address bytes, as `QCYDeviceManager.setPhoneBTAction` sends them. */
    private fun phoneAction(key: String, option: String): ByteArray? {
        val phone = phones.firstOrNull { phoneLabel(it) == option } ?: return null
        val action = when (key) {
            PHONE_CONNECT_KEY -> PHONE_CONNECT
            PHONE_DISCONNECT_KEY -> PHONE_DISCONNECT
            PHONE_DELETE_KEY -> PHONE_DELETE
            else -> return null
        }
        val mac = phone.mac.split(':').map { it.toIntOrNull(16) ?: return null }
        if (mac.size != PHONE_ADDRESS_BYTES) return null
        phoneActionPending = true
        readBacks += request(QcyItem.PHONE_INFO)
        return command(QcyItem.PHONE_INFO, action, *mac.toIntArray())
    }

    /**
     * The noise modes the noise button cycles through (item 65, QCY Audio 1.2.2 `BtnAncCfgVM`): the earbuds answer with triples of mode, scene and level, and a write is
     * the triples the user keeps, in the panel's order, with no count; three 0xFF bytes put the earbuds' own cycle back. One switch per mode of the panel's list.
     */
    private fun btnAncRows(): List<Setting> {
        if (model?.settings?.any { it.item == QcyItem.BTN_ANC_CONFIG } != true) return emptyList()
        val kept = btnAncKept() ?: return emptyList()
        return BTN_ANC_MODES.map { (key, triple) -> Setting.Toggle(key, triple in kept) }
    }

    private fun btnAncKept(): Set<List<Int>>? = values[QcyItem.BTN_ANC_CONFIG]?.takeIf { it.size >= 3 }?.let { v ->
        (0 until v.size / 3).map { listOf(v[it * 3].toInt() and 0xFF, v[it * 3 + 1].toInt() and 0xFF, v[it * 3 + 2].toInt() and 0xFF) }.toSet()
    }

    private fun btnAnc(key: String, on: Boolean): ByteArray? {
        val kept = (btnAncKept() ?: return null).toMutableSet()
        val triple = BTN_ANC_MODES[key] ?: return null
        if (on) kept += triple else kept -= triple
        if (kept.isEmpty()) return null // the cycle needs at least one mode
        val flat = BTN_ANC_MODES.values.filter { it in kept }.flatten()
        values[QcyItem.BTN_ANC_CONFIG] = ByteArray(flat.size) { flat[it].toByte() }
        readBacks += request(QcyItem.BTN_ANC_CONFIG)
        return command(QcyItem.BTN_ANC_CONFIG, *flat.toIntArray())
    }

    /**
     * Find my earbuds where the phone plays the sound (the panel's "Find headset" row, QCY 4.0.7's LocalMapActivity.playAlarm): nothing goes to the
     * earbuds. Only on a model whose panel has the row.
     */
    private fun findRows(): List<Setting> {
        if (model?.findTone != true) return emptyList()
        return buildList {
            add(Setting.Action("find_phone", finding))
            if (finding) {
                add(Setting.Toggle("find_mute_left", mutedLeft))
                add(Setting.Toggle("find_mute_right", mutedRight))
            }
        }
    }

    /** Head control (items 50 and 51): the switch, then what nodding twice and shaking the head do during a call. */
    private fun headRows(): List<Setting> {
        if (model?.headControl == false) return emptyList()
        val enabled = on(QcyItem.HEAD_ACTION) ?: return emptyList()
        return buildList {
            add(Setting.Toggle("qcy_head_control", enabled))
            if (head.isNotEmpty()) {
                add(Setting.Choice("qcy_head_nod", HEAD_OPTIONS[head[1]] ?: "none", HEAD_OPTION_LIST))
                add(Setting.Choice("qcy_head_shake", HEAD_OPTIONS[head[2]] ?: "none", HEAD_OPTION_LIST))
            }
        }
    }

    /** Turns the earbuds off after this many minutes without a connection (item 1F; FFFF never). */
    private fun disconnectPowerRow(): Setting.Choice? {
        if (model?.disconnectPower == false) return null
        val v = values[QcyItem.DISCONNECT_POWER]?.takeIf { it.size >= 2 } ?: return null
        val minutes = (v[0].toInt() and 0xFF) or ((v[1].toInt() and 0xFF) shl 8)
        val current = if (minutes == DISCONNECT_NEVER) "off" else minutes.toString()
        return Setting.Choice(DISCONNECT_KEY, current, (DISCONNECT_OPTIONS + current).distinct())
    }

    private fun headSwitch(on: Boolean): ByteArray {
        values[QcyItem.HEAD_ACTION] = byteArrayOf(if (on) 1 else 0)
        readBacks += request(QcyItem.HEAD_ACTION)
        return command(QcyItem.HEAD_ACTION, if (on) 1 else 0)
    }

    private fun headAction(event: Int, option: String): ByteArray? {
        val action = HEAD_ACTIONS[option] ?: return null
        head = head + (event to action)
        readBacks += request(QcyItem.SENSOR_CONFIG)
        return command(QcyItem.SENSOR_CONFIG, event, action)
    }

    private fun gameSwitch(key: String, on: Boolean): ByteArray? {
        val old = values[QcyItem.GAME_CONFIG] ?: return null
        val next = (if (old.size >= 2) old.copyOf() else byteArrayOf(0, 0)).also { it[if (key == "qcy_game_mode") 0 else 1] = if (on) 1 else 0 }
        values[QcyItem.GAME_CONFIG] = next
        readBacks += request(QcyItem.GAME_CONFIG)
        return command(QcyItem.GAME_CONFIG, next[0].toInt(), next[1].toInt())
    }

    private fun aiSwitch(on: Boolean): ByteArray {
        ai = (ai ?: QcyAiState(if (on) 0 else QcyAiState.OFF, 0, 0, 0, 0)).copy(status = if (on) 0 else QcyAiState.OFF)
        readBacks += request(QcyItem.AI_ANC)
        return command(QcyItem.AI_ANC, if (on) 0 else 4, 0, 0, 0, 0, 1)
    }

    private fun aiCell(key: String, option: String): ByteArray? {
        val parts = key.removePrefix("qcy_ai_").split('_')
        val activity = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val noise = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val target = aiTarget(option) ?: return null
        val cell = target.copy(activity = activity, noise = noise)
        val old = aiConfig ?: aiDefault ?: emptyList()
        aiConfig = old.filterNot { it.activity == activity && it.noise == noise } + cell
        readBacks += request(QcyItem.AI_ANC_CONFIG)
        return command(QcyItem.AI_ANC_CONFIG, activity, noise, cell.mode, cell.scene, cell.level)
    }

    private fun spatial(option: String): ByteArray? {
        val v = SPATIAL_VALUES[option] ?: return null
        values[QcyItem.SPACE_AUDIO_MODE] = byteArrayOf(v.toByte())
        readBacks += request(QcyItem.SPACE_AUDIO_MODE)
        return command(QcyItem.SPACE_AUDIO_MODE, v)
    }

    private fun disconnectPower(option: String): ByteArray? {
        val minutes = if (option == "off") DISCONNECT_NEVER else option.toIntOrNull()?.takeIf { it > 0 } ?: return null
        values[QcyItem.DISCONNECT_POWER] = byteArrayOf(minutes.toByte(), (minutes shr 8).toByte())
        readBacks += request(QcyItem.DISCONNECT_POWER)
        return command(QcyItem.DISCONNECT_POWER, minutes and 0xFF, minutes shr 8)
    }

    /**
     * The prompt volume (item 1D): the volume, then the highest it goes (100 where the earbuds give none). QCY's app offers
     * the steps its server lists for the model; PairFree offers the earbuds' whole range.
     */
    private fun promptVolumeRow(): Setting.Level? {
        val v = values[QcyItem.TONE_VOLUME] ?: return null
        val max = if (v.size >= 2 && v[1].toInt() and 0xFF > 0) v[1].toInt() and 0xFF else PROMPT_MAX
        return Setting.Level(PROMPT_KEY, (v[0].toInt() and 0xFF).coerceIn(0, max), 0, max)
    }

    /** The settings the panel picks from a list: the value byte the earbuds reported, by the option's name. */
    private fun choiceRows(): List<Setting.Choice> = model?.settings.orEmpty().filter { it.options.isNotEmpty() }.mapNotNull { s ->
        val v = values[s.item]?.firstOrNull()?.toInt()?.and(0xFF) ?: return@mapNotNull null
        Setting.Choice(CHOICE_PREFIX + s.setting, s.options.firstOrNull { it.first == v }?.second, s.options.map { it.second })
    }

    private fun choice(key: String, option: String): ByteArray? {
        val s = model?.settings.orEmpty().firstOrNull { CHOICE_PREFIX + it.setting == key } ?: return null
        val v = s.options.firstOrNull { it.second == option }?.first ?: return null
        values[s.item] = byteArrayOf(v.toByte())
        readBacks += request(s.item)
        return command(s.item, v)
    }

    private fun toggle(item: Int, key: String): Setting.Toggle? = on(item)?.let { Setting.Toggle(key, it) }

    /**
     * The timed power off (item 14, QCY's PowerManagerDataBean): the minutes set and the minutes left, two bytes each,
     * low first. 65535 set, or nothing left, is off. QCY's app offers 15, 30, 60 and 90 minutes or a time of the
     * user's own; PairFree offers the four and shows any other as it is.
     */
    private fun timerRow(): Setting.Choice? {
        if (model?.sleepTimer != true) return null
        val v = values[QcyItem.POWER_MANAGER]?.takeIf { it.size >= 4 } ?: return null
        val set = (v[0].toInt() and 0xFF) or ((v[1].toInt() and 0xFF) shl 8)
        val left = (v[2].toInt() and 0xFF) or ((v[3].toInt() and 0xFF) shl 8)
        val current = if (set == TIMER_OFF || left <= 0) OFF else set.toString()
        return Setting.Choice(TIMER_KEY, current, (listOf(OFF) + TIMER_MINUTES.map { it.toString() } + current).distinct())
    }

    /** Sets the timed power off: minutes, or 65535 for off. Never 0, which QCY's app sends to turn the earbuds off now. */
    private fun timer(option: String): ByteArray? {
        val minutes = if (option == OFF) TIMER_OFF else option.toIntOrNull()?.takeIf { it > 0 } ?: return null
        values[QcyItem.POWER_MANAGER] = byteArrayOf(minutes.toByte(), (minutes shr 8).toByte(), minutes.toByte(), (minutes shr 8).toByte())
        readBacks += request(QcyItem.POWER_MANAGER)
        return command(QcyItem.POWER_MANAGER, minutes and 0xFF, minutes shr 8, 0, 0)
    }

    private fun noiseRows(): List<Setting> = buildList {
        val v = noise ?: return@buildList
        val mode = modeOf(v)
        val m = model
        if (!sharedNoise && m != null && m.mode(OFF) != null) {
            // A model with two of the three modes gets a switch: noise cancelling, or else transparency.
            if (m.mode(CANCELLING) != null) add(Setting.Toggle("anc", mode == CANCELLING))
            else if (m.mode(TRANSPARENCY) != null) add(Setting.Toggle("ambient_sound", mode == TRANSPARENCY))
        }
        when (mode) {
            CANCELLING -> {
                val scenes = m?.mode(CANCELLING)?.scenes.orEmpty()
                val scene = scenes.firstOrNull { v in it.from..it.to }
                if (scenes.size > 1) add(Setting.Choice("anc_scene", scene?.scene, scenes.map { it.scene }))
                if (scene != null && scene.to > scene.from) add(Setting.Level("anc_scene_level", v - scene.from + 1, 1, scene.to - scene.from + 1))
            }
            TRANSPARENCY -> m?.mode(TRANSPARENCY)?.takeIf { it.to > it.from }?.let { t ->
                add(Setting.Level("transparency_strength", (v - t.from + 1).coerceIn(1, t.to - t.from + 1), 1, t.to - t.from + 1))
            }
        }
    }

    /** The touch controls: one group per earbud, each gesture the model offers with the actions PairFree can set. */
    private fun touchGroups(): List<SettingGroup> {
        val table = keys ?: return emptyList()
        val touch = model?.touch ?: return emptyList()
        val options = touch.actions.filter { a -> touch.table.containsValue(a) }
        if (options.size < 2 || form != Form.EARBUDS) return emptyList()
        return listOf("left", "right").mapNotNull { side ->
            // A hold the panel does not list is offered when the earbuds' own key table has the hold keys: their firmware reports it (the T13 ANC2, issue #35),
            // and the write is the same as for the other gestures; the read-back shows what the earbuds took.
            val gestures = touch.gestures + listOf("hold").filter { "hold" !in touch.gestures && QcyKeys.KEYS.filterValues { it.startsWith("hold_") }.keys.any { table.containsKey(it) } }
            val rows = gestures.mapNotNull { g ->
                val key = QcyKeys.KEYS.entries.firstOrNull { it.value == "${g}_$side" }?.key ?: return@mapNotNull null
                val action = table[key] ?: return@mapNotNull null
                Setting.Choice("touch_${g}_$side", touch.table[action] ?: "other", options)
            }
            rows.takeIf { it.isNotEmpty() }?.let { SettingGroup("touch_$side", SettingTab.CONTROLS, it) }
        }
    }

    private fun group(key: String, tab: SettingTab, settings: List<Setting>) = settings.takeIf { it.isNotEmpty() }?.let { SettingGroup(key, tab, it) }

    /** The messages for a shared setting from the screens, or null when the earbuds do not have it. */
    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command !in state.values) return null
        if (command == Command.MULTIPOINT && model?.multipointSwapsLdac == true) {
            val on = value == 1
            return listOf(switch(QcyItem.LDAC, !on), switch(QcyItem.MULTIPOINT, on)).also { refresh() }
        }
        // LDAC and two devices exclude each other on these models (their panels' notes, and a MeloBuds N65 in issue #190). QCY's app sends only the switch
        // turned, and the earbuds restart and turn the other off; the screen shows that at once and reads both back.
        if (value == 1 && model?.ldacExcludesMultipoint == true && (command == Command.LDAC || command == Command.MULTIPOINT)) {
            val other = if (command == Command.LDAC) QcyItem.MULTIPOINT else QcyItem.LDAC
            if (values[other] != null) {
                values[other] = byteArrayOf(offByte(other))
                readBacks += request(other)
            }
        }
        val out: ByteArray = when (command) {
            Command.ANC_MODE -> {
                val target = when (value) {
                    ancNumber("off") -> OFF
                    ancNumber("anc") -> CANCELLING
                    ancNumber("transparency") -> TRANSPARENCY
                    else -> return null
                }
                noiseTo(target) ?: return null
            }
            Command.GAME_MODE -> if (values[QcyItem.GAME_CONFIG] != null) gameSwitch("qcy_game_mode", value == 1) ?: return null else switch(QcyItem.GAME_MODE, value == 1)
            Command.LDAC -> switch(QcyItem.LDAC, value == 1)
            Command.MULTIPOINT -> switch(QcyItem.MULTIPOINT, value == 1)
            Command.IN_EAR_DETECTION -> inEar(value == 1) ?: return null
            else -> return null
        }
        refresh()
        return listOf(out)
    }

    /** The off byte of a switch: 00 where the model's panel writes it so (its `sub_items`; `zero_off` in data/qcy/devices.json), else QCY's 02. */
    private fun offByte(item: Int): Byte = if (audioApp || model?.zeroOff?.contains(item) == true) 0.toByte() else OFF_VALUE

    /** Turns a switch item on (01) or off ([offByte]), as QCY's app sends the bytes of the model's control panel (`SingleSwitchItemView`, `sub_items`). */
    private fun switch(item: Int, on: Boolean): ByteArray {
        val off = offByte(item)
        values[item] = byteArrayOf(if (on) ON else off)
        readBacks += request(item)
        return command(item, if (on) ON.toInt() else off.toInt())
    }

    /** In-ear detection: item 06, or the wearing item 2C with its other bytes as the earbuds reported them. */
    private fun inEar(on: Boolean): ByteArray? {
        values[QcyItem.WEARING]?.let { w ->
            if (w.size < 3) return null
            val next = w.copyOf().also { it[0] = if (on) ON else OFF_VALUE }
            values[QcyItem.WEARING] = next
            readBacks += request(QcyItem.WEARING)
            return GattEnvelope.write(QcyWire.COMMAND_SHORT, QcyPacket.build(QcyEntry(QcyItem.WEARING, next)))
        }
        if (values[QcyItem.IN_EAR] == null) return null
        return switch(QcyItem.IN_EAR, on)
    }

    /** Sets the noise mode to [target], at the scene or level last used in it, else the model's default. */
    private fun noiseTo(target: String, value: Int? = null): ByteArray? {
        val mode = model?.mode(target)
        val v = value ?: when (target) {
            CANCELLING -> lastCancelling
            TRANSPARENCY -> lastTransparency
            else -> null
        }?.takeIf { mode == null || mode.covers(it) } ?: mode?.default ?: fallback()[target] ?: return null
        noise(v)
        val legacy = mode?.legacy ?: (v <= 0xFF)
        readBacks += request(if (legacy) QcyItem.NOISE_MODE else QcyItem.ANC_SETTING)
        if (legacy) return command(QcyItem.NOISE_MODE, v)
        var scene = (v shr 8) and 0xFF
        val level = v and 0xFF
        // QCY's app sends transparency at scene 1 and value 0 as scene 2 (QCYHeadsetClient.setNoiseMode).
        if (v shr 16 == 3 && scene == 1 && level == 0) scene = 2
        return command(QcyItem.ANC_SETTING, v shr 16, scene, level)
    }

    /** Values for a model PairFree does not know, in the form its last report took. */
    private fun fallback(): Map<String, Int> = if ((noise ?: 0x10000) <= 0xFF) LEGACY_FALLBACK else FALLBACK

    /** The messages for a change to one of the [groups], or null when the earbuds do not have the setting. */
    override fun change(change: SettingChange): List<ByteArray>? {
        val setting = groups.flatMap { it.settings }.firstOrNull { it.key == change.key } ?: return null
        if (change is SettingChange.Press && change.key == "qcy_pair") {
            pairing = !pairing
            readBacks += request(QcyItem.MULTI_PAIR)
            readBacks += request(QcyItem.PHONE_INFO)
            return listOf(command(QcyItem.MULTI_PAIR, if (pairing) 1 else 0))
        }
        // The find sound and its muted earbuds are the phone's, as QCY's app leaves them: nothing goes to the earbuds.
        if (change is SettingChange.Press && change.key == "find_phone") {
            finding = !finding
            if (!finding) {
                mutedLeft = false
                mutedRight = false
            }
            return emptyList()
        }
        if (change is SettingChange.Toggle && change.key in FIND_MUTE_KEYS) {
            if (change.key == "find_mute_left") mutedLeft = change.on else mutedRight = change.on
            return emptyList()
        }
        val out: ByteArray = when (change) {
            is SettingChange.Toggle -> {
                if (setting !is Setting.Toggle) return null
                when (change.key) {
                    "anc" -> noiseTo(if (change.on) CANCELLING else OFF) ?: return null
                    "ambient_sound" -> noiseTo(if (change.on) TRANSPARENCY else OFF) ?: return null
                    "qcy_head_control" -> headSwitch(change.on)
                    "qcy_ai_anc" -> aiSwitch(change.on)
                    "qcy_game_mode", "qcy_game_effects" -> gameSwitch(change.key, change.on) ?: return null
                    in BTN_ANC_MODES -> btnAnc(change.key, change.on) ?: return null
                    else -> switch(TOGGLES[change.key] ?: return null, change.on)
                }
            }
            is SettingChange.Level -> {
                if (setting !is Setting.Level) return null
                val level = change.value.coerceIn(setting.min, setting.max)
                when (change.key) {
                    "balance" -> {
                        values[QcyItem.BALANCE] = byteArrayOf(level.toByte())
                        readBacks += request(QcyItem.BALANCE)
                        command(QcyItem.BALANCE, level)
                    }
                    "anc_scene_level" -> {
                        val v = noise ?: return null
                        val scene = model?.mode(CANCELLING)?.scenes?.firstOrNull { v in it.from..it.to } ?: return null
                        noiseTo(CANCELLING, scene.from + level - 1) ?: return null
                    }
                    "transparency_strength" -> {
                        val t = model?.mode(TRANSPARENCY) ?: return null
                        noiseTo(TRANSPARENCY, t.from + level - 1) ?: return null
                    }
                    // One byte on vendor id 16737, else the volume and 0 (QCY's ToneVolumeManagerActivity).
                    PROMPT_KEY -> {
                        val max = values[QcyItem.TONE_VOLUME]?.takeIf { it.size >= 2 }?.get(1)
                        values[QcyItem.TONE_VOLUME] = if (max != null) byteArrayOf(level.toByte(), max) else byteArrayOf(level.toByte())
                        readBacks += request(QcyItem.TONE_VOLUME)
                        if (model?.vendorId == SINGLE_BYTE_VOLUME_VENDOR) command(QcyItem.TONE_VOLUME, level) else command(QcyItem.TONE_VOLUME, level, 0)
                    }
                    else -> return null
                }
            }
            is SettingChange.Choice -> {
                if (setting !is Setting.Choice || change.option !in setting.options) return null
                when {
                    change.key == "anc_scene" -> {
                        val scene = model?.mode(CANCELLING)?.scenes?.firstOrNull { it.scene == change.option } ?: return null
                        // Keep the strength step where the new scene has one, else its strongest.
                        val step = noise?.let { v -> model?.mode(CANCELLING)?.scenes?.firstOrNull { v in it.from..it.to }?.let { v - it.from } } ?: 0
                        noiseTo(CANCELLING, (scene.from + step).coerceAtMost(scene.to)) ?: return null
                    }
                    change.key == "qcy_head_nod" -> headAction(1, change.option) ?: return null
                    change.key == "qcy_head_shake" -> headAction(2, change.option) ?: return null
                    change.key.startsWith("qcy_ai_") && change.key != "qcy_ai_anc" -> aiCell(change.key, change.option) ?: return null
                    change.key == SPATIAL_KEY -> spatial(change.option) ?: return null
                    change.key == DISCONNECT_KEY -> disconnectPower(change.option) ?: return null
                    change.key in PHONE_KEYS -> phoneAction(change.key, change.option) ?: return null
                    change.key.startsWith("touch_") -> touch(change.key, change.option) ?: return null
                    change.key == TIMER_KEY -> timer(change.option) ?: return null
                    change.key.startsWith(CHOICE_PREFIX) -> choice(change.key, change.option) ?: return null
                    else -> return null
                }
            }
            // The screen asks the user to confirm first: a timed power off of 0 minutes, as QCY's app turns the earbuds off.
            is SettingChange.Press -> when (change.key) {
                PowerActions.POWER_OFF -> command(QcyItem.POWER_MANAGER, 0, 0, 0, 0)
                else -> return null
            }
            is SettingChange.Remove, is SettingChange.Preset -> return null
        }
        refresh()
        return listOf(out)
    }

    /**
     * One gesture's action: only that key and its action, written to the key characteristic, as QCY's app writes it (`ControlerPanl`: a button's
     * `cmdBytes` are its event id and the action; `QCYConnectManager.setKeyFunction` sends those two bytes, then reads the table back). Until 0.24.1
     * PairFree wrote the whole table, and a T18 (issue #125) kept its old triple tap and hold whatever was picked.
     */
    private fun touch(key: String, option: String): ByteArray? {
        val table = keys ?: return null
        val gestureSide = key.removePrefix("touch_")
        val id = QcyKeys.KEYS.entries.firstOrNull { it.value == gestureSide }?.key ?: return null
        val action = (model?.touch?.table ?: QcyKeys.ACTIONS).entries.firstOrNull { it.value == option }?.key ?: return null
        keys = (table + (id to action)).sortedByKey()
        readBacks += GattEnvelope.read(QcyWire.KEYS_SHORT)
        return GattEnvelope.write(QcyWire.KEYS_SHORT, byteArrayOf(id.toByte(), action.toByte()))
    }

    public companion object {
        private const val BRAND = "QCY"
        private const val CANCELLING = "cancelling"
        private const val TRANSPARENCY = "transparency"
        private const val OFF = "off"
        private const val ON: Byte = 1
        private const val OFF_VALUE: Byte = 2
        private const val BALANCE_MAX = 100
        private const val PROMPT_KEY = "prompt_volume"
        private const val PROMPT_MAX = 100
        private const val SINGLE_BYTE_VOLUME_VENDOR = 16737

        /** The items a report never keeps (docs/qcy/PROTOCOL.md section 3.1): the paired phones' addresses and names (4D) and a phone's address (4F). */
        private val PRIVATE_ITEMS = setOf(QcyItem.PHONE_INFO, QcyItem.PHONE_STATUS)

        /** The modes of the noise button's list in QCY Audio 1.2.2's panel for the A30 (row `btnAncCfg`): key, then mode, scene and level as the app writes them. */
        private val BTN_ANC_MODES: Map<String, List<Int>> = linkedMapOf(
            "qcy_btn_wind" to listOf(1, 4, 0), "qcy_btn_adaptive" to listOf(1, 5, 0), "qcy_btn_outdoor" to listOf(1, 3, 2),
            "qcy_btn_commuting" to listOf(1, 2, 2), "qcy_btn_indoor" to listOf(1, 1, 2), "qcy_btn_off" to listOf(2, 0, 0),
            "qcy_btn_transparency" to listOf(3, 1, 4), "qcy_btn_voice" to listOf(3, 2, 0),
        )

        private const val PHONE_CONNECT_KEY = "qcy_phone_connect"
        private const val PHONE_DISCONNECT_KEY = "qcy_phone_disconnect"
        private const val PHONE_DELETE_KEY = "qcy_phone_delete"
        private val PHONE_KEYS = setOf(PHONE_CONNECT_KEY, PHONE_DISCONNECT_KEY, PHONE_DELETE_KEY)
        private const val PHONE_CONNECT = 1
        private const val PHONE_DELETE = 2
        private const val PHONE_DISCONNECT = 3
        private const val PHONE_CONNECTING = 4
        private const val PHONE_ADDRESS_BYTES = 6
        private const val PHONE_STATUS_AT = 6
        private val PHONE_STATUS_IGNORED = setOf(7, 10, 11)

        private const val SPATIAL_KEY = "qcy_spatial"
        private val SPATIAL_OPTIONS = listOf("off", "fixed", "head_tracking")
        private val SPATIAL_VALUES = mapOf("off" to 1, "fixed" to 2, "head_tracking" to 3)
        private const val SPATIAL_OFF = 1
        private const val SPATIAL_FIXED = 2
        private const val SPATIAL_HEAD = 3

        private const val DISCONNECT_KEY = "qcy_disconnect_power"
        private const val DISCONNECT_NEVER = 0xFFFF
        private val DISCONNECT_OPTIONS = listOf("5", "10", "30", "60", "off")

        private val HEAD_ACTIONS = mapOf("none" to 0, "accept" to 1, "reject" to 2)
        private val HEAD_OPTIONS = mapOf(0 to "none", 1 to "accept", 2 to "reject")
        private val HEAD_OPTION_LIST = listOf("accept", "reject", "none")

        private const val AI_ENTRIES = 9
        private const val AI_ENTRY = 5
        private const val AI_CANCELLING = 1
        private const val AI_OFF = 2
        private const val AI_TRANSPARENCY = 3
        private const val AI_ADAPTIVE = 5
        private const val AI_MAX_LEVEL = 6
        private val AI_SCENES = linkedMapOf("noisy" to 1, "commuting" to 2, "indoor" to 3, "anti_wind" to 4)

        private val FIND_MUTE_KEYS = setOf("find_mute_left", "find_mute_right")

        // The timed power off: its row, QCY's off, and the minutes QCY's app lists (EarphonePowerManagerActivity).
        private const val TIMER_KEY = "power_off_timer"
        private const val TIMER_OFF = 0xFFFF
        private val TIMER_MINUTES = listOf(15, 30, 60, 90)

        // The older one-byte noise values (PeatsAudio's copy of QCY's library and QCY's control panels).
        private const val LEGACY_OFF = 0x02
        private val LEGACY_CANCELLING = 0x41..0x9F
        private val LEGACY_TRANSPARENCY = 0xA0..0xAF

        /** For a model PairFree does not know: OpenQCY's values on a MeloBuds N70. */
        private val FALLBACK = mapOf(CANCELLING to 0x010500, TRANSPARENCY to 0x030104, OFF to 0x020000)

        /** ... and on one that reports one-byte values: those PeatsAudio sends the Capsule3 Pro. */
        private val LEGACY_FALLBACK = mapOf(CANCELLING to 0x63, TRANSPARENCY to 0xA5, OFF to LEGACY_OFF)

        /** What an unknown model is asked for: the noise item and the common switches. */
        private val UNKNOWN_MODEL_ITEMS = listOf(
            QcyItem.ANC_SETTING, QcyItem.GAME_MODE, QcyItem.SLEEP_MODE, QcyItem.IN_EAR, QcyItem.LDAC, QcyItem.MULTIPOINT, QcyItem.WIND_DETECTION,
        )

        /** Brand switches by their key. */
        private const val CHOICE_PREFIX = "qcy_"

        private val TOGGLES = mapOf(
            "spatial_audio" to QcyItem.SPATIAL_AUDIO, "dynamic_eq" to QcyItem.ADAPTIVE_EQ, "adaptive_volume" to QcyItem.ADAPTIVE_VOLUME,
            "sleep_mode" to QcyItem.SLEEP_MODE, "wind_detection" to QcyItem.WIND_DETECTION, "led" to QcyItem.LED_MODE,
            "power_saving" to QcyItem.POWER_SAVING, "bass_boost" to QcyItem.BASS_BOOST,
        )

        private val READABLE = setOf(QcyWire.VERSION_SHORT, QcyWire.BATTERY_SHORT, QcyWire.SETTINGS_SHORT, QcyWire.KEYS_SHORT, QcyWire.EQ_SHORT)

        /** QCY's type and index for a curve of the user's own (CustomEQLayout, QCYConnectManager.setEQData). */
        private const val EQ_CUSTOM = 0xFF
        private val PRINTABLE = 0x20.toByte()..0x7E.toByte()

        private fun ancNumber(name: String): Int = Command.ANC_MODE.labels.entries.first { it.value == name }.key
    }
}

/** The AI noise cancelling state (item 54): the activity status (4 off, 0 detection running, 1 standing, 2 walking, 3 running) and the noise scene it measured. */
public data class QcyAiState(val status: Int, val noise: Int, val mode: Int, val scene: Int, val level: Int) {
    public val on: Boolean get() = status != OFF

    public companion object {
        public const val OFF: Int = 4
    }
}

/** One cell of QCY's AI noise cancelling matrix (items 55 and 56): an activity, a noise level, and what to do there. */
public data class QcyAiTarget(val activity: Int, val noise: Int, val mode: Int, val scene: Int, val level: Int)

/** One phone in QCY's paired-device list (item 4D): its name, address and status (2 and 3 connected, 1 in history, 4 connecting). */
public data class QcyPhone(val name: String, val mac: String, val status: Int) {
    public val connected: Boolean get() = status == 2 || status == 3
}

/** QCY earbuds' EQ as they reported it: the bands' frequencies (Hz) and gains (whole dB), each from minus to plus [maxDb]. */
public data class QcyEq(
    val freqs: List<Int>,
    val gains: List<Int>,
    val custom: Boolean,
    val maxDb: Int,
    /** Each band's Q where the earbuds answered for their parametric equalizer. */
    val qs: List<Double>? = null,
)

/**
 * The parametric EQ (items 20 and 22, as Quicky's notes and OpenQCY lay them out): the EQ index, the master gain,
 * then per band its frequency (Hz), gain and Q (hundredths, signed for gains), each two bytes low first, and on
 * item 22 a filter type.
 */
public data class QcyParametric(val item: Int, val index: Int, val masterHundredths: Int, val bands: List<Band>, val slots: Int = 0) {
    public data class Band(val hz: Int, val gainHundredths: Int, val qHundredths: Int, val type: Int?)

    /** Items 22 and the left and right ones (46, 47) carry a filter type after each band. */
    private fun typedItem(): Boolean = item == QcyItem.MULTI_EQ_2 || item == QcyItem.MULTI_EQ_LEFT || item == QcyItem.MULTI_EQ_RIGHT

    public fun bytes(pad: Boolean = true): ByteArray {
        val out = mutableListOf(index, masterHundredths and 0xFF, (masterHundredths shr 8) and 0xFF)
        for (b in bands) {
            out += listOf(b.hz and 0xFF, (b.hz shr 8) and 0xFF, b.gainHundredths and 0xFF, (b.gainHundredths shr 8) and 0xFF, b.qHundredths and 0xFF, (b.qHundredths shr 8) and 0xFF)
            if (typedItem()) out += (b.type ?: 0)
        }
        // On QCY's own protocol the slots the earbuds reported beyond these hold nothing: QCY's app sends them as empty bands (frequency 0, gain 0, Q 0, type 255).
        // JieLi's app (JLDeviceImpl.setEQWtihQFG) sends only the bands given.
        if (pad) repeat(slots - bands.size) {
            repeat(6) { out += 0 }
            if (typedItem()) out += 255
        }
        return ByteArray(out.size) { out[it].toByte() }
    }

    public companion object {
        public fun parse(v: ByteArray, typed: Boolean): QcyParametric? {
            val size = if (typed) 7 else 6
            if (v.size < 3 + size || (v.size - 3) % size != 0) return null
            fun u16(at: Int) = (v[at].toInt() and 0xFF) or ((v[at + 1].toInt() and 0xFF) shl 8)
            fun s16(at: Int) = u16(at).let { if (it >= 0x8000) it - 0x10000 else it }
            val bands = (0 until (v.size - 3) / size).map { i ->
                val at = 3 + i * size
                Band(u16(at), s16(at + 2), u16(at + 4), if (typed) v[at + 6].toInt() and 0xFF else null)
            }.filter { it.hz > 0 }
            if (bands.isEmpty()) return null
            return QcyParametric(if (typed) QcyItem.MULTI_EQ_2 else QcyItem.MULTI_EQ, v[0].toInt() and 0xFF, s16(1), bands, (v.size - 3) / size)
        }
    }
}
