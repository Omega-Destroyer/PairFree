package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.CodecInUse
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.FitTest
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaNvJob
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser

internal fun ByteArray.u8(at: Int): Int = getOrNull(at)?.toInt()?.and(255) ?: -1
internal fun ByteArray.le16(at: Int): Int = u8(at) or (u8(at + 1) shl 8)
internal fun techBytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

internal data class TechEdit(val write: RacePacket, val read: RacePacket?, val cache: ByteArray? = null, val commit: Int? = null)

/**
 * The conversation with a Technics product over Airoha's RACE frames. Command 0 says the exact product; only then are the settings read and written, each model's
 * set as the app's own screens have it ([TechnicsProduct], [TechnicsRows]). [named] is the product the paired name says, or null for a headphone name the
 * catalogue lacks; an ID the table does not hold gets [TechnicsModels.UNKNOWN].
 */
public class TechnicsTalk(
    private val named: TechnicsProduct?,
    stopFindingOnConnect: Boolean = false,
) : SessionTalk<RacePacket>(), BandEq, FitTest {
    private val parser = RaceParser()
    private val outbox = mutableListOf<RacePacket>()
    private val readBacks = mutableListOf<RacePacket>()
    private val settings = mutableMapOf<Int, ByteArray>()
    private val batteries = mutableMapOf<Int, Int>()
    private val firmwares = mutableMapOf<Int, String>()
    private val charge = mutableMapOf<Int, Int>()
    private var agentSide: Int? = null
    private var code: Int? = null
    private var modelBytes = byteArrayOf()
    private val preparedWrites = mutableSetOf<RacePacket>()
    private val commits = mutableMapOf<RacePacket, TechEdit>()
    private var pendingCommit: TechEdit? = null
    private val adjustment = TechnicsAdjustment()
    private val broadcast = TechnicsBroadcast()
    private var broadcastAsked = false
    private var pairing = false
    private var keys = TechnicsKeys(named ?: TechnicsModels.UNKNOWN)
    private var peers = TechnicsPeers((named ?: TechnicsModels.UNKNOWN).ldacMenu)
    private var equalizer = TechnicsEq(named ?: TechnicsModels.UNKNOWN)
    private var wearingTest = TechnicsFit(named ?: TechnicsModels.UNKNOWN)
    public var finding: Boolean = false
        private set
    public var findMayBeRinging: Boolean = stopFindingOnConnect
        private set
    private var pendingFind: RacePacket? = null

    public var product: TechnicsProduct? = null
        private set
    public val modelId: Int? get() = code
    public val capabilityBytes: List<Int> get() = modelBytes.drop(3).map { it.toInt() and 255 }
    override var state: EarbudState = EarbudState()
        private set
    // An adaptive noise cancelling write took about 0.9 s on a real AZ100E (benk7557's capture; docs/UPSTREAM.md); the app itself waits 6 s.
    override val pacing: Pacing = Pacing(replyMs = 1_500, gapMs = 45)
    override val eq: Any? get() = eqReport
    override val eqConfirmed: Boolean get() = false
    override val eqRestoresOnConnect: Boolean get() = false
    override val fitTest: FitTest? get() = if (state.hasFitTest) this else null

    override fun startFitTest(): List<ByteArray>? = startWearingTest()?.map(RacePacket::bytes)

    public fun startWearingTest(): List<RacePacket>? {
        if (!state.hasFitTest || adjustment.active || equalizer.saving || finding) return null
        val start = wearingTest.start() ?: return null
        state = state.copy(fit = null)
        return listOf(start)
    }

    private fun hasBit(at: Int, bit: Int): Boolean = (modelBytes.getOrNull(at)?.toInt() ?: 0) and (1 shl bit) != 0

    /** The reply after its status: model ID (2), revision, then three capability bytes (indexes 3 to 5). */
    private val caps: TechCaps
        get() = TechCaps(
            led = hasBit(3, 2), cycle = hasBit(3, 3), touch = hasBit(3, 4), delay = hasBit(3, 7),
            ancCustomised = hasBit(4, 2), fitTest = hasBit(4, 3), chargeError = hasBit(4, 4), morePrompts = hasBit(4, 5),
            multipointBehaviour = hasBit(4, 6), leAudio = hasBit(4, 7), safeVolume = hasBit(5, 0),
        )

    override fun start(): List<RacePacket> = listOf(RacePacket.of(TechnicsCommand.GET_MODEL_ID))

    override fun bytes(message: RacePacket): ByteArray {
        equalizer.sending(message)
        wearingTest.sending(message)
        adjustment.sending(message)
        pendingCommit = commits.remove(message)
        if (message == FIND_START || message == FIND_STOP) {
            pendingFind = message
            if (message == FIND_START) findMayBeRinging = true
        }
        return message.bytes()
    }

    override fun unanswered(sent: RacePacket): Boolean {
        var changed = equalizer.unanswered(sent)
        wearingTest.timeout(sent)?.let(outbox::add)
        adjustment.timeout(sent)?.let(outbox::addAll)
        if (sent.id in TechnicsBroadcast.IDS) {
            val next = broadcast.unanswered(sent)
            if (next.isNotEmpty()) {
                next.forEach { outbox += prepare(it) }
                changed = true
            }
        }
        if (sent == pendingFind) {
            pendingFind = null
            finding = findMayBeRinging
            return true
        }
        pendingCommit?.takeIf { it.write == sent }?.let { edit ->
            pendingCommit = null
            edit.read?.let(outbox::add)
        }
        return changed
    }

    override fun takeOutbox(): List<RacePacket> = outbox.toList().also { outbox.clear() }
    override fun takeReadBacks(): List<RacePacket> = readBacks.toList().also { readBacks.clear() }

    private fun reads(model: TechnicsProduct): Set<Int> = buildSet {
        val c = caps
        addAll(listOf(TechnicsCommand.GET_LANG, TechnicsCommand.GET_AUTO_PWROFF, TechnicsCommand.GET_ASSISTANT, TechnicsCommand.GET_OUTSIDE_CTRL, TechnicsCommand.GET_A2DP_OPTION, TechnicsCommand.GET_CODEC_INFO))
        if (model.generation >= 2) add(TechnicsCommand.GET_AMBIENT_MODE)
        if (c.led && model.hasLed) add(TechnicsCommand.GET_LED_FLASH)
        if (c.cycle && model.name != "EAH-AZ40") add(TechnicsCommand.GET_OUTSIDE_TOGGLE)
        if (c.touch && model.hasTouchCustomise) add(TechnicsCommand.GET_KEY_ENABLE)
        if (model.multipointCount > 1) add(TechnicsCommand.GET_MULTI_POINT)
        if (model.hasJustMyVoice) add(TechnicsCommand.GET_JUSTMYVOICE)
        if (model.hasNoiseReduction) add(TechnicsCommand.GET_NOISE_REDUCTION)
        if (c.delay) add(TechnicsCommand.GET_MUSICVIDEO_BUFFER)
        if (model.ancAdjust(c.ancCustomised) != null) add(TechnicsCommand.GET_NOISE_CANCELING_ADJUST)
        when (model.wearType) {
            TechnicsProduct.Wear.NONE -> {}
            TechnicsProduct.Wear.SWITCH -> add(TechnicsCommand.GET_WEARING_DETECTION)
            else -> add(TechnicsCommand.GET_WEARING_DETECTION3)
        }
        if (model.hasPrompts) {
            addAll(listOf(TechnicsCommand.GET_VP_SETTINGS, TechnicsCommand.GET_CONNECTED_DEVICES))
            if (model.hasRingtone && c.multipointBehaviour) add(TechnicsCommand.GET_RINGTONE_WHILE_TALKING)
            if (c.multipointBehaviour) add(TechnicsCommand.GET_SWITCH_WHILE_PLAYING)
            if (c.leAudio) add(TechnicsCommand.GET_LE_AUDIO)
            if (c.safeVolume) add(TechnicsCommand.GET_SAFE_MAX_VOL)
        }
        if (model.hasCaseBattery) add(TechnicsCommand.GET_CRADLE_BATTERY)
        if (model.hasSpatial) add(TechnicsCommand.GET_SPATIAL_AUDIO)
        if (model.hasAdaptive) add(TechnicsCommand.GET_ADAPTIVE_ANC)
        if (model.hasBalance) add(TechnicsCommand.GET_VOLUME_BALANCE)
        if (model.hasRegistered) add(TechnicsCommand.GET_REGISTERED_DEVICE)
        if (model.hasColour) add(TechnicsCommand.GET_COLOR)
        if (model.hasWakeWord) add(TechnicsCommand.GET_VTRIGGER_LANG)
    }

    private fun readKeys(side: Int) = RacePacket.of(TechnicsCommand.GET_KEYMAP, side, 0)
    private fun eqRead() = RacePacket.mmiGet(0)
    private fun aggregateRead(id: Int) = RacePacket.of(TechnicsCommand.GET_ALL_DATA, 1, id, 0)

    private fun firmwareReads(model: TechnicsProduct): List<RacePacket> =
        (if (model.earbuds) listOf(0, 1) else listOf(0)).map { RacePacket.of(JblRace.FIRMWARE, it) }

    /** The charging failure history, on earbuds whose capability says so. */
    private fun chargeReads(model: TechnicsProduct): List<RacePacket> =
        if (model.earbuds && model.hasPrompts && caps.chargeError) listOf(0, 1).map { RacePacket.of(TechnicsCommand.GET_CHARGE_ERROR, it) } else emptyList()

    /** Auracast is offered on the models with the receiver screen, with LE Audio on. */
    private fun broadcasting(model: TechnicsProduct): Boolean = model.hasSpatial && caps.leAudio && settings[TechnicsCommand.GET_LE_AUDIO]?.u8(0) == 1

    private fun batteryReads(model: TechnicsProduct): List<RacePacket> = buildList {
        if (model.earbuds) add(RacePacket.of(JblRace.AGENT_CHANNEL))
        add(RacePacket.of(JblRace.BATTERY, 0))
        if (model.earbuds) add(RacePacket.of(JblRace.BATTERY, 1))
        if (model.hasCaseBattery) add(RacePacket.of(TechnicsCommand.GET_CRADLE_BATTERY))
    }

    override fun poll(): List<RacePacket> = product?.let { batteryReads(it) + RacePacket.of(TechnicsCommand.GET_OUTSIDE_CTRL) }.orEmpty()

    override fun allowed(message: RacePacket): Boolean {
        if (message.type != JblRace.TYPE_COMMAND) return false
        if (message.id == TechnicsCommand.GET_MODEL_ID) return message.payload.isEmpty()
        val model = product ?: return false
        if (equalizer.saving) return message == equalizer.nextSave
        if (adjustment.active) return message == adjustment.pending
        if (message in preparedWrites) {
            preparedWrites.remove(message)
            return true
        }
        if (wearingTest.allows(message) || equalizer.allows(message) || message == eqRead() || message in batteryReads(model)) return true
        if (message == aggregateRead(TechnicsCommand.GET_VP_SETTINGS2)) return model.ldacMenu
        if (message == aggregateRead(TechnicsCommand.GET_CRADLE_VERSION)) return model.hasCaseVersion
        if (message.id == JblRace.FIRMWARE) return message in firmwareReads(model)
        if (message.id == TechnicsCommand.GET_KEYMAP) return keys.readable && message.payload.size == 2 && message.payload.u8(0) in 0 until keys.count && message.payload.u8(1) == 0
        if (message.id == TechnicsCommand.GET_CHARGE_ERROR) return message in chargeReads(model)
        if (message.id in TechnicsBroadcast.IDS) return broadcasting(model) && message.id == TechnicsBroadcast.GET_STATE && message.payload.isEmpty()
        return message.payload.isEmpty() && message.id in reads(model)
    }

    override fun replyMs(message: RacePacket): Long = when (message.id) {
        TechnicsCommand.GET_MODEL_ID -> 2000
        JblRace.RELAY, JblRace.NV_WRITE, JblRace.PEQ_SAVE_STATUS, AirohaNvJob.NV_RESERVE -> 3000
        TechnicsFit.START, TechnicsFit.MEASURE -> 10_000
        in TechnicsBroadcast.IDS -> broadcast.replyMs(message.id)
        else -> pacing.replyMs
    }

    override fun answers(sent: RacePacket, got: Any): Boolean {
        val reply = got as? RacePacket ?: return false
        if (sent.id == JblRace.RELAY) return AirohaNvJob.matchesRelay(sent, reply)
        if (reply.id != sent.id) return false
        return when (sent.id) {
            TechnicsFit.START, TechnicsFit.MEASURE, TechnicsFit.STOP -> wearingTest.completes(sent, reply)
            in TechnicsBroadcast.IDS -> broadcast.answers(sent, reply)
            TechnicsCommand.GET_REGISTERED_DEVICE -> reply.status > 0 || reply.data.isNotEmpty()
            // Answered by an indication that names the side; a response alone only says it was taken.
            TechnicsCommand.GET_KEYMAP, TechnicsCommand.SET_KEYMAP, TechnicsCommand.INIT_KEYMAP, TechnicsCommand.GET_CHARGE_ERROR, TechnicsCommand.CLEAR_CHARGE_ERROR ->
                reply.type == JblRace.TYPE_INDICATION && reply.data.u8(0) == sent.payload.u8(0) ||
                    reply.type == JblRace.TYPE_RESPONSE && reply.status > 0
            JblRace.MMI_GET, JblRace.MMI_SET -> reply.type == JblRace.TYPE_RESPONSE && reply.module == 0
            JblRace.BATTERY, JblRace.FIRMWARE -> reply.data.u8(0) == sent.payload.u8(0) && reply.data.size >= 2 ||
                reply.type == JblRace.TYPE_RESPONSE && reply.status > 0
            else -> true
        }
    }

    override fun feed(bytes: ByteArray): Fed {
        val packets = parser.feed(bytes).filter { it.type == JblRace.TYPE_RESPONSE || it.type == JblRace.TYPE_INDICATION }
        var changed = false
        for (packet in packets) guarded {
            if (equalizer.saving) {
                if (equalizer.receiveSave(packet)) {
                    equalizer.nextSave?.let(outbox::add)
                    changed = true
                }
                return@guarded
            }
            adjustment.receive(packet)?.let(outbox::addAll)
            val model = product
            if (model != null) {
                wearingTest.receive(packet)?.let(outbox::add)
                if (state.fit != wearingTest.result) {
                    state = state.copy(fit = wearingTest.result)
                    changed = true
                }
                val edit = pendingCommit
                if (packet.id == FIND_START.id && packet.type == JblRace.TYPE_RESPONSE && pendingFind != null) {
                    val wasStart = pendingFind == FIND_START
                    pendingFind = null
                    if (wasStart && packet.status > 0 || !wasStart && packet.status == 0) findMayBeRinging = false
                    finding = findMayBeRinging
                    changed = true
                }
                if (edit != null && answers(edit.write, packet)) {
                    pendingCommit = null
                    if (packet.status == 0 && edit.commit != null) {
                        val commit = RacePacket.of(edit.commit)
                        commits[commit] = TechEdit(commit, edit.read)
                        outbox += prepare(commit)
                    } else {
                        edit.read?.let(outbox::add)
                    }
                }
                // The broadcast replies carry their own meaning in the status (1 on the code indication says a code is needed).
                if (packet.id in TechnicsBroadcast.IDS) {
                    if (broadcasting(model)) {
                        broadcast.receive(packet)?.let { next ->
                            next.forEach { outbox += prepare(it) }
                            changed = true
                        }
                    }
                    return@guarded
                }
            }
            if (product != null && packet.id in setOf(JblRace.NV_READ, JblRace.PEQ_REALTIME)) {
                changed = equalizer.receive(packet) || changed
            } else if (packet.status == 0) {
                changed = receive(packet) || changed
            }
        }
        return Fed(changed, packets)
    }

    private fun adopt(model: TechnicsProduct) {
        product = model
        // The helpers were made for the product the name said; where the ID says another, they are made anew.
        if (model != named) {
            keys = TechnicsKeys(model)
            peers = TechnicsPeers(model.ldacMenu)
            equalizer = TechnicsEq(model)
            wearingTest = TechnicsFit(model)
        }
    }

    private fun receive(packet: RacePacket): Boolean {
        val data = packet.data
        val id = packet.id
        if (id == TechnicsCommand.GET_MODEL_ID) {
            if (product != null || data.size < 2) return false
            val raw = data.le16(0)
            code = raw
            val model = TechnicsModels.byId(raw) ?: TechnicsModels.UNKNOWN
            modelBytes = data
            adopt(model)
            state = state.copy(fitTest = wearingTest.supported && caps.fitTest)
            keys.flags = TechKeyFlags(
                customise = hasBit(3, 5), callOutside = hasBit(3, 6), headsetCalls = hasBit(4, 1), safeVolume = caps.safeVolume,
            )
            if (findMayBeRinging) outbox += prepare(FIND_STOP)
            outbox += batteryReads(model)
            outbox += firmwareReads(model)
            outbox += RacePacket.of(TechnicsCommand.GET_OUTSIDE_CTRL)
            if (model.known) outbox += eqRead()
            outbox += reads(model).filterNot { it == TechnicsCommand.GET_OUTSIDE_CTRL || it == TechnicsCommand.GET_CRADLE_BATTERY }.map { RacePacket.of(it) }
            if (model.ldacMenu) outbox += aggregateRead(TechnicsCommand.GET_VP_SETTINGS2)
            if (model.hasCaseVersion) outbox += aggregateRead(TechnicsCommand.GET_CRADLE_VERSION)
            if (keys.readable) outbox += (0 until keys.count).map(::readKeys)
            outbox += chargeReads(model)
            return true
        }
        val model = product ?: return false
        when (id) {
            JblRace.AGENT_CHANNEL -> {
                agentSide = data.u8(0).takeIf { it in 0..1 } ?: return false
                publishBattery()
            }
            JblRace.BATTERY -> {
                val role = data.u8(0)
                val value = data.u8(1)
                if (role !in 0..1 || value < 0) return false
                batteries[role] = value
                publishBattery()
            }
            JblRace.FIRMWARE -> {
                val role = data.u8(0)
                val size = data.u8(1)
                if (role !in 0..1 || size !in 1..64 || data.size < size + 2) return false
                val fw = data.copyOfRange(2, 2 + size).decodeToString().trimEnd('\u0000')
                if (!fw.matches(Regex("[A-Za-z0-9 ._-]{1,64}"))) return false
                firmwares[role] = fw
                if (role == 0) put(Command.FIRMWARE_VERSION, Value.Text(fw))
            }
            JblRace.MMI_GET -> {
                if (packet.module != 0 || data.isEmpty()) return false
                equalizer.select(data.u8(0))?.let(outbox::add)
            }
            TechnicsCommand.GET_CRADLE_BATTERY -> {
                val value = data.u8(0)
                if (value < 0) return false
                put(Command.BATTERY_CASE, Value.Number(value.takeIf { it <= 100 }))
            }
            TechnicsCommand.GET_KEYMAP -> {
                if (!keys.readable || packet.type != JblRace.TYPE_INDICATION || !keys.read(data)) return false
            }
            TechnicsCommand.GET_CHARGE_ERROR -> {
                // The indication holds the side, the failures in a row and the failures in all (2 bytes); the response only names the side.
                val side = data.u8(0)
                if (packet.type != JblRace.TYPE_INDICATION || side !in 0..1 || data.size < 2) return false
                charge[side] = data.u8(1)
            }
            TechnicsCommand.GET_CONNECTED_DEVICES, TechnicsCommand.GET_REGISTERED_DEVICE -> {
                if (id !in reads(model)) return false
                return peers.read(id, data)
            }
            TechnicsCommand.GET_ALL_DATA -> {
                if (data.size < 6 || data.u8(0) != 1 || data.u8(3) != data.size - 4 || data.u8(4) != 0) return false
                val field = data.le16(1)
                when (field) {
                    TechnicsCommand.GET_VP_SETTINGS2 -> if (!model.ldacMenu || data.size != 9 || data.u8(5) !in 0..1) return false
                    TechnicsCommand.GET_CRADLE_VERSION -> if (!model.hasCaseVersion || data.size > 37) return false
                    else -> return false
                }
                settings[field] = data.copyOfRange(5, data.size)
            }
            TechnicsCommand.GET_OUTSIDE_CTRL -> {
                val mode = data.u8(0)
                val supported = if (model.anc) (0..2).toList() else listOf(0, 2)
                if (data.size != 3 || mode !in supported || data.u8(1) > 100 || data.u8(2) > 100) return false
                settings[id] = data
                state = state.copy(noiseModeValues = supported.map(NOISE::getValue))
                put(Command.ANC_MODE, Value.Number(NOISE.getValue(mode)))
            }
            else -> {
                if (data.isEmpty() || id !in reads(model)) return false
                if (id == TechnicsCommand.GET_VP_SETTINGS) peers.read(id, data)
                settings[id] = data
                if (id == TechnicsCommand.GET_LE_AUDIO && !broadcastAsked && broadcasting(model)) {
                    broadcastAsked = true
                    outbox += RacePacket.of(TechnicsBroadcast.GET_STATE)
                }
            }
        }
        return true
    }

    private fun put(command: Command, value: Value) {
        state = state.copy(values = state.values + (command to value))
    }

    private fun publishBattery() {
        val model = product ?: return
        if (!model.earbuds) {
            batteries[0]?.let { put(Command.BATTERY_LEFT, Value.Number(it.takeIf { value -> value <= 100 })) }
            return
        }
        val agent = agentSide ?: return
        for ((role, value) in batteries) {
            val command = if ((agent xor role) == 0) Command.BATTERY_LEFT else Command.BATTERY_RIGHT
            put(command, Value.Number(value.takeIf { it <= 100 }))
        }
    }

    private fun send(edit: TechEdit): List<RacePacket> {
        if (edit.read != null) {
            if (edit.commit != null) commits[edit.write] = edit else readBacks += edit.read
            edit.cache?.let { settings[edit.read.id] = it }
        }
        return prepare(edit.write)
    }

    private fun prepare(write: RacePacket): List<RacePacket> {
        preparedWrites += write
        if (preparedWrites.size > 24) {
            val expired = preparedWrites.first()
            preparedWrites.remove(expired)
            commits.remove(expired)
        }
        return listOf(write)
    }

    override fun set(command: Command, value: Int): List<RacePacket>? {
        if (adjustment.active || equalizer.saving) return null
        val read = settings[TechnicsCommand.GET_OUTSIDE_CTRL] ?: return null
        if (command != Command.ANC_MODE || !state.supports(command)) return null
        val mode = NOISE.entries.firstOrNull { it.value == value }?.key ?: return null
        if (mode == 1 && product?.anc != true) return null
        val data = techBytes(mode, read.u8(1).coerceAtLeast(1), read.u8(2).coerceAtLeast(1))
        return send(TechEdit(RacePacket(TechnicsCommand.SET_OUTSIDE_CTRL, data), RacePacket.of(TechnicsCommand.GET_OUTSIDE_CTRL), data, commit = TechnicsCommand.FIX_OUTSIDECTRL))
    }

    private fun partnerPresent(model: TechnicsProduct): Boolean =
        !model.earbuds || (batteries[0] ?: -1) in 0..100 && (batteries[1] ?: -1) in 0..100

    private fun rows(): TechnicsRows? = product?.let { TechnicsRows(it, settings, caps, partnerPresent(it)) }

    /** The app's "Recommended settings": each sets several things on the headphones at once, after a question. */
    private fun guides(model: TechnicsProduct): List<Pair<String, Int>> {
        if (!partnerPresent(model)) return emptyList()
        val leAudio = caps.leAudio && settings[TechnicsCommand.GET_LE_AUDIO]?.u8(0) == 1
        return buildList {
            if (model.hasCallGuides) add("tech_guide_talk" to 0)
            if (model.hasCodecGuides && !leAudio) {
                add("tech_guide_hires" to 1)
                add("tech_guide_three" to 2)
            }
            if (model.hasCallGuides) add("tech_guide_callnr" to 3)
        }
    }

    private fun extraRows(model: TechnicsProduct): List<SettingGroup> = buildList {
        val device = mutableListOf<Setting>()
        if (model.hasFind) device += Setting.Action(FIND_KEY, finding)
        if (model.hasRegistered) device += Setting.Action(PAIR_KEY, pairing)
        if (keys.readable && keys.present) device += Setting.Action(RESET_KEYS_KEY)
        val agent = agentSide
        if (model.earbuds && firmwares.size == 2 && agent != null) {
            for ((role, version) in firmwares.entries.sortedBy { it.key xor agent }) {
                device += Setting.Information(if ((role xor agent) == 0) "tech_firmware_left" else "tech_firmware_right", version)
            }
        }
        for ((side, count) in charge.entries.sortedBy { it.key }) {
            if (count > 0) device += Setting.Information(if (side == 0) "tech_charge_left" else "tech_charge_right", count.toString())
        }
        if (charge.values.any { it > 0 }) device += Setting.Action(CHARGE_CLEAR_KEY)
        wearingTest.scores?.let { (left, right) ->
            device += Setting.Information("tech_fit_left", left.toString())
            device += Setting.Information("tech_fit_right", right.toString())
        }
        if (device.isNotEmpty()) add(SettingGroup("tech_device", SettingTab.DEVICE, device))
        val guides = guides(model).map { Setting.Action(it.first) }
        if (guides.isNotEmpty()) add(SettingGroup("tech_guide_group", SettingTab.DEVICE, guides))
    }

    override val groups: List<SettingGroup> get() {
        val saveRows = buildList {
            if (equalizer.canSave) add(Setting.Action("tech_eq_save"))
            equalizer.saveStatus?.let { add(Setting.Information("tech_eq_status", it)) }
        }
        val model = product
        val groups = rows()?.groups.orEmpty() + peers.groups(caps.morePrompts) + listOfNotNull(
            keys.group(),
            CODECS[settings[TechnicsCommand.GET_CODEC_INFO]?.u8(0)]?.let(CodecInUse::group),
            saveRows.takeIf { it.isNotEmpty() }?.let { SettingGroup("tech_eq_group", SettingTab.SOUND, it) },
        ) + model?.let(::extraRows).orEmpty() + listOfNotNull(model?.takeIf(::broadcasting)?.let { broadcast.group() })
        return groups.groupBy { it.key to it.tab }.map { (section, parts) ->
            SettingGroup(section.first, section.second, parts.flatMap { it.settings })
        }
    }

    override fun change(change: SettingChange): List<RacePacket>? {
        val model = product ?: return null
        if (equalizer.saving || adjustment.active) return null
        if (change is SettingChange.Press && change.key == FIND_KEY && model.hasFind) {
            if (finding) return stopFinding()
            finding = true
            return prepare(FIND_START)
        }
        if (change is SettingChange.Press && change.key == "tech_eq_save") {
            if (wearingTest.active || finding) return null
            return equalizer.startSave()?.let { listOf(it) }
        }
        if (change is SettingChange.Choice && change.key == "tech_anc_calibration") {
            val range = model.ancAdjust(caps.ancCustomised) ?: return null
            val current = settings[TechnicsCommand.GET_NOISE_CANCELING_ADJUST]?.u8(0) ?: return null
            if (wearingTest.active || finding || current != 0 && current !in range) return null
            val level = range.firstOrNull { TechnicsRows.adjustOption(it) == change.option } ?: return null
            val adaptive = model.hasAdaptive && settings[TechnicsCommand.GET_ADAPTIVE_ANC]?.u8(0) == 1
            val start = adjustment.start(settings[TechnicsCommand.GET_OUTSIDE_CTRL] ?: return null, level, adaptive) ?: return null
            return listOf(start)
        }
        if (change is SettingChange.Toggle && change.key == "tech_battery_prompt" && model.ldacMenu && settings[TechnicsCommand.GET_VP_SETTINGS2] != null) {
            return send(TechEdit(RacePacket.of(TechnicsCommand.SET_VP_BATTERY_LOW, if (change.on) 1 else 0), aggregateRead(TechnicsCommand.GET_VP_SETTINGS2), commit = TechnicsCommand.FIX_VP_SETTINGS))
        }
        if (change.key.startsWith("tech_bc_")) {
            if (!broadcasting(model)) return null
            return broadcast.change(change)?.flatMap(::prepare)
        }
        if (change is SettingChange.Press) {
            guides(model).firstOrNull { it.first == change.key }?.let { (_, guide) -> return runGuide(model, guide) }
            if (change.key == PAIR_KEY && model.hasRegistered) {
                pairing = !pairing
                return prepare(RacePacket.of(TechnicsCommand.SET_PAIRING_STATUS, if (pairing) 0 else 1))
            }
            if (change.key == CHARGE_CLEAR_KEY && charge.values.any { it > 0 }) {
                charge.clear()
                readBacks += chargeReads(model)
                return listOf(0, 1).flatMap { prepare(RacePacket.of(TechnicsCommand.CLEAR_CHARGE_ERROR, it)) }
            }
            if (change.key == RESET_KEYS_KEY && keys.readable && keys.present) {
                readBacks += (0 until keys.count).map(::readKeys)
                return keys.reset().flatMap(::prepare)
            }
        }
        val edit = rows()?.edit(change) ?: peers.edit(change, caps.morePrompts) ?: keys.edit(change) ?: return null
        return send(edit)
    }

    private fun runGuide(model: TechnicsProduct, guide: Int): List<RacePacket> {
        readBacks += when (guide) {
            0 -> listOfNotNull(readKeys(1).takeIf { keys.readable }, RacePacket.of(TechnicsCommand.GET_AMBIENT_MODE))
            3 -> listOfNotNull(readKeys(1).takeIf { keys.readable })
            else -> listOf(TechnicsCommand.GET_A2DP_OPTION, TechnicsCommand.GET_MULTI_POINT, TechnicsCommand.GET_SPATIAL_AUDIO).filter { it in reads(model) }.map { RacePacket.of(it) }
        }
        return prepare(RacePacket.of(TechnicsCommand.SET_USAGE_GUIDE, guide))
    }

    public fun stopFinding(): List<RacePacket>? {
        if (!finding) return null
        finding = false
        return prepare(FIND_STOP)
    }

    override val eqBandsHz: List<Int> get() = if (equalizer.editable) equalizer.bands else emptyList()
    override val eqRangeDb: Int get() = equalizer.range
    override val eqPresetOnlyBandsHz: List<Int> get() = equalizer.bands
    override val eqPresetNames: List<String> get() = equalizer.names
    override val eqReport: BandEqReport? get() = equalizer.report

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val write = equalizer.pick(name) ?: return null
        return (prepare(write) + eqRead()).map(RacePacket::bytes)
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqCustomFramesDb(gains.map(Int::toDouble), 0)
    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? =
        equalizer.stage(gains, preampDb)?.let { listOf(it.bytes()) }

    private companion object {
        const val FIND_KEY = "tech_find"
        const val PAIR_KEY = "tech_pair_new"
        const val CHARGE_CLEAR_KEY = "tech_charge_clear"
        const val RESET_KEYS_KEY = "tech_keys_reset"
        val FIND_START = RacePacket.of(TechnicsCommand.FIND_ME, 1, 1, 2)
        val FIND_STOP = RacePacket.of(TechnicsCommand.FIND_ME, 0, 0, 2)
        val NOISE = listOf("off", "anc", "transparency").mapIndexed { index, name ->
            index to Command.ANC_MODE.labels.entries.first { it.value == name }.key
        }.toMap()
        val CODECS = mapOf(1 to "SBC", 2 to "AAC", 3 to "aptX", 4 to "aptX LL", 5 to "aptX HD", 6 to "LDAC", 32 to "USB Audio", 33 to "Analog Audio")
    }
}
