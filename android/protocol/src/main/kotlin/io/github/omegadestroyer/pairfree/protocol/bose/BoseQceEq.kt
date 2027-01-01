package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.bose.BoseQceWire as Q
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblEqBand
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceChip
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import io.github.omegadestroyer.pairfree.protocol.technics.TechnicsBroadcast

/**
 * The Airoha (RACE) channel of the models Bose QC Earbuds 3.0.4 configures, opened only after RPC identification: the
 * equalizer and two-device connection (docs/bose/PROTOCOL.md). It reads the music path and its group table first and
 * offers nothing unless they are exactly the five factory presets and the one custom slot the app uses. Then it reads
 * multipoint (common config 16) and the custom curve's bands. A custom curve is written as the app's SDK writes it
 * ([JblAirohaEq]): the bands' frequencies and Q stay as the earbuds hold them, only the gains change, as in the app.
 */
public class BoseQceEq(private val allowWrites: Boolean = false, private val model: BoseQceModel = BoseQceModel.BRUSSELS) :
    SessionTalk<RacePacket>() {
    public companion object {
        public const val PRESET: String = "bose_qce_preset"
        public const val MULTIPOINT: String = "bose_qce_multipoint"
        /** The keys of the Auracast rows start with this. */
        public const val BROADCAST_KEYS: String = "bose_qce_bc_"
        private const val CUSTOM = "custom"
        private const val MAX_BANDS = 10
        private val presets = mapOf(
            Q.EQ_FLAT to "flat", Q.EQ_BASS_BOOST to "bass_boost", Q.EQ_BASS_REDUCER to "bass_reducer",
            Q.EQ_TREBLE_BOOST to "treble_boost", Q.EQ_TREBLE_REDUCER to "treble_reducer",
        )
    }

    /** The optional reads, after the group table. */
    private enum class Extra { MULTIPOINT, BROADCAST, BANDS, EXT }

    override val pacing: Pacing = Pacing(replyMs = 1800, gapMs = 150, pollMs = 0)
    override val state: EarbudState = EarbudState()
    private val parser = RaceParser()
    private val reader = JblAirohaEq.readBack(RaceChip.AB158X, model.earbuds, null, strictReadPaths = true)
    private var stage = "new"
    private var group: Int? = null
    private val expected = ArrayDeque<RacePacket>()
    private var waiting: RacePacket? = null
    private val outbox = ArrayList<RacePacket>()
    private val extras = ArrayDeque(Extra.entries)

    private var multipoint: Boolean? = null
    private var bandsRead: List<JblEqBand>? = null
    private var masterDb: Float? = null
    private var writer: JblAirohaEq? = null
    private var staged: List<Double>? = null
    // Auracast (the QC Earbuds II): Airoha's broadcast sink, and what it has asked to send.
    private val broadcast = TechnicsBroadcast("bose_qce_")
    private val asked = mutableListOf<RacePacket>()
    // Follow-ups that came while the equalizer had the channel.
    private val later = mutableListOf<RacePacket>()
    private val idle: Boolean get() = stage == "ready" && waiting == null && expected.isEmpty()

    public val canWrite: Boolean get() = allowWrites && group?.let { it in presets || it == Q.EQ_CUSTOM } == true

    /** The custom curve's bands, once both of its keys have been read. */
    private val bands: List<JblEqBand>? get() = bandsRead?.takeIf { masterDb != null }

    /** The custom curve's frequencies in Hz; empty until it has been read, or where it cannot be written. */
    public val bandsHz: List<Int> get() = if (canWrite) bands?.map { (it.hz + 0.5f).toInt() }.orEmpty() else emptyList()

    /** The custom curve's gains in dB, as the earbuds hold them; a newer curve still waiting to be written stands in for them. */
    public val gainsDb: List<Double> get() = bands?.let { held -> staged ?: held.map { it.gainDb.toDouble() } }.orEmpty()

    public val diagnostic: String
        get() = "step=$stage group=${group ?: "?"} presets=${reader.presetGroups} custom=${reader.customGroups} canWrite=$canWrite" +
            " multipoint=${multipoint ?: "?"} bands=${bands?.size ?: "?"}"

    override val groups: List<SettingGroup>
        get() {
            if (!canWrite) return emptyList()
            val custom = group == Q.EQ_CUSTOM
            val options = presets.values.toList() + if (custom || bands != null) listOf(CUSTOM) else emptyList()
            val row = Setting.Choice(PRESET, if (custom) CUSTOM else presets[group], options)
            val eq = SettingGroup("bose_qce_eq", SettingTab.SOUND, listOf(row))
            val auracast = listOfNotNull(if (model.auracast) broadcast.group() else null)
            val on = multipoint ?: return listOf(eq) + auracast
            return listOf(eq, SettingGroup("connection", SettingTab.DEVICE, listOf(Setting.Toggle(MULTIPOINT, on)))) + auracast
        }

    override fun describe(message: RacePacket): String = "Bose QCE EQ $stage"

    override fun replyMs(message: RacePacket): Long = when {
        message.id == JblRace.PEQ_SYNC_UI -> 0
        message.id in TechnicsBroadcast.IDS -> broadcast.replyMs(message.id)
        else -> pacing.replyMs
    }

    // Keep the expected payload separate from the mutable bytes passed to callers.
    private fun copy(p: RacePacket): RacePacket = RacePacket(p.id, p.payload.copyOf(), p.type)

    override fun start(): List<RacePacket> {
        if (stage != "new") return emptyList()
        val first = reader.start().single()
        stage = "path"
        expected += first
        return listOf(copy(first))
    }

    private fun request(next: String, packet: RacePacket): List<RacePacket> {
        stage = next
        expected.clear()
        expected += packet
        return listOf(copy(packet))
    }

    override fun change(change: SettingChange): List<RacePacket>? {
        if (!canWrite || !idle) return null
        if (change.key.startsWith(BROADCAST_KEYS)) {
            if (!model.auracast) return null
            val messages = broadcast.change(change) ?: return null
            asked += messages
            expected += messages
            return messages.map(::copy)
        }
        if (change is SettingChange.Toggle && change.key == MULTIPOINT) {
            if (multipoint == null || change.on == multipoint) return null
            return request("multipoint-set", RacePacket.configSet(Q.MULTIPOINT_CONFIG, if (change.on) 1 else 0))
        }
        if (change !is SettingChange.Choice || change.key != PRESET) return null
        val target = if (change.option == CUSTOM) Q.EQ_CUSTOM.takeIf { bands != null } else presets.entries.singleOrNull { it.value == change.option }?.key
        if (target == null || target == group) return null
        return request("select", RacePacket.of(JblRace.MMI_SET, 0, 0, target))
    }

    /** Keeps [gains] in dB, one per band, for [takeWrite]; false when there is no curve to write them to. */
    public fun stageCustom(gains: List<Double>): Boolean {
        val held = bands ?: return false
        if (!canWrite || gains.size != held.size) return false
        staged = gains.map { it.coerceIn(-Q.EQ_GAIN_RANGE.toDouble(), Q.EQ_GAIN_RANGE.toDouble()) }
        return true
    }

    /** The first messages of the staged curve's write; empty while another message is out, and then it follows on its own. */
    public fun takeWrite(): List<RacePacket> = if (idle) beginWrite() else emptyList()

    private fun beginWrite(): List<RacePacket> {
        val gains = staged ?: return emptyList()
        staged = null
        val held = bands ?: return emptyList()
        val master = masterDb ?: return emptyList()
        if (!canWrite) return emptyList()
        val curve = held.mapIndexed { i, b -> JblEqBand(b.type, b.hz, gains[i].toFloat(), b.q) }
        val w = JblAirohaEq.of(
            RaceChip.AB158X, model.earbuds, null, Q.EQ_CUSTOM_ID, curve, master, AirohaPeq.Library.SERIALIZE,
            uiFields = JblAirohaEq.UiFields(Q.EQ_CUSTOM_PAYLOAD, Q.EQ_RATE_MASK, false, Q.EQ_RATE_FIELD),
        ) ?: return emptyList()
        val first = w.start()
        if (first.isEmpty()) return emptyList()
        writer = w
        // Shown at once; the earbuds' own copy is read again when the write ends.
        bandsRead = curve
        stage = "write"
        expected.clear()
        expected.addAll(first)
        return first.map(::copy)
    }

    override fun takeOutbox(): List<RacePacket> = outbox.map(::copy).also { outbox.clear() }

    override fun allowed(message: RacePacket): Boolean {
        if (waiting != null || message != expected.firstOrNull()) return false
        if (stage == "write") return canWrite && writer?.sent?.contains(message) == true
        if (message.type != JblRace.TYPE_COMMAND) return false
        if (message.id in TechnicsBroadcast.IDS) {
            return model.auracast && (message in asked || stage == "broadcast" && message == RacePacket(TechnicsBroadcast.GET_STATE))
        }
        return when (message.id) {
            JblRace.NV_READ -> stage == "path" || stage == "subset" || stage == "bands" || stage == "ext"
            JblRace.MMI_GET -> stage == "group" && message == RacePacket.mmiGet(0)
            JblRace.MMI_SET -> stage == "select" && canWrite
            JblRace.CONFIG_GET -> stage == "multipoint" && message == RacePacket.configGet(Q.MULTIPOINT_CONFIG)
            JblRace.CONFIG_SET -> stage == "multipoint-set" && canWrite
            else -> false
        }
    }

    override fun bytes(message: RacePacket): ByteArray {
        require(allowed(message))
        expected.removeFirst()
        asked.remove(message)
        // The curve's sync has no answer; the message behind it is the one waited for.
        if (message.id != JblRace.PEQ_SYNC_UI) waiting = message
        return message.bytes()
    }

    override fun answers(sent: RacePacket, got: Any): Boolean = sent === got

    override fun unanswered(sent: RacePacket): Boolean {
        if (sent !== waiting) return false
        waiting = null
        if (sent.id in TechnicsBroadcast.IDS && stage != "broadcast") {
            follow(broadcast.unanswered(sent))
            return true
        }
        when (stage) {
            "broadcast" -> nextExtra()
            "select" -> readGroup()
            "multipoint-set" -> readMultipoint()
            "write" -> endWrite()
            "multipoint" -> {
                multipoint = null
                nextExtra()
            }
            "bands", "ext" -> {
                bandsRead = null
                masterDb = null
                extras.clear()
                nextExtra()
            }
            else -> {
                group = null
                stage += "-timeout"
            }
        }
        return true
    }

    override fun feed(bytes: ByteArray): Fed {
        for (reply in parser.feed(bytes)) {
            if (reply.id in TechnicsBroadcast.IDS) {
                heard(reply)?.let { return it }
                continue
            }
            val sent = waiting ?: continue
            if (stage == "write") {
                val w = writer ?: continue
                val taken = w.receive(reply) { next ->
                    expected += next
                    outbox += next
                }
                if (!taken) continue
                waiting = null
                if (w.done || w.failed) endWrite()
                return Fed(true, listOf(sent))
            }
            if (reply.id != sent.id || reply.type !in listOf(JblRace.TYPE_RESPONSE, JblRace.TYPE_INDICATION)) continue
            if ((reply.id == JblRace.MMI_GET || reply.id == JblRace.MMI_SET) && reply.module != 0) continue
            if (reply.id == JblRace.CONFIG_GET && reply.module != Q.MULTIPOINT_CONFIG) continue
            waiting = null
            when (stage) {
                "path", "subset" -> if (!advance(reply)) stage += "-invalid"
                // An acknowledgement alone is never proof of a change. Also refresh on rejection or timeout.
                "select" -> readGroup()
                "multipoint-set" -> readMultipoint()
                "group" -> {
                    group = reply.data.singleOrNull()?.toInt()?.takeIf { reply.status == 0 && (it in presets || it == Q.EQ_CUSTOM) }
                    if (group == null) stage = "group-invalid" else nextExtra()
                }
                "multipoint" -> {
                    multipoint = reply.data.singleOrNull()?.takeIf { reply.status == 0 }?.let { it.toInt() != 0 }
                    nextExtra()
                }
                "bands" -> {
                    bandsRead = curve(reply.data)
                    nextExtra()
                }
                "ext" -> {
                    masterDb = JblAirohaEq.uiExtOf(reply.data)?.takeIf { it.first == Q.EQ_CUSTOM_ID }?.second
                    nextExtra()
                }
            }
            return Fed(true, listOf(sent))
        }
        return Fed(false)
    }

    /** A broadcast message: an answer, or one the earbuds send on their own (a found broadcast, what they now receive). */
    private fun heard(reply: RacePacket): Fed? {
        if (!model.auracast || reply.type !in listOf(JblRace.TYPE_RESPONSE, JblRace.TYPE_INDICATION)) return null
        val sent = waiting?.takeIf { it.id == reply.id && broadcast.answers(it, reply) }
        val more = broadcast.receive(reply)
        if (sent != null) waiting = null
        if (stage == "broadcast") {
            if (sent != null) nextExtra()
        } else {
            follow(more.orEmpty())
        }
        return if (sent == null && more == null) null else Fed(true, listOfNotNull(sent))
    }

    /** Sends a broadcast's follow-ups, or a curve that was waiting for the channel. */
    private fun follow(messages: List<RacePacket>) {
        later += messages
        if (stage != "ready") return
        if (later.isNotEmpty()) {
            asked += later
            expected += later
            outbox += later
            later.clear()
        } else if (idle) {
            outbox += beginWrite()
        }
    }

    /** The custom slot's bands, only where every one is the peak type PairFree can compute and in the app's limits. */
    private fun curve(data: ByteArray): List<JblEqBand>? = JblAirohaEq.uiBandsOf(data).takeIf { found ->
        found.size in 1..MAX_BANDS && found.all { it.type == Q.EQ_BAND_TYPE && it.hz in 20f..48000f && it.q > 0f && it.gainDb in -12f..12f }
    }

    private fun send(next: String, packet: RacePacket) {
        request(next, packet)
        outbox += packet
    }

    private fun readGroup() = send("group", RacePacket.mmiGet(0))

    private fun readMultipoint() = send("multipoint", RacePacket.configGet(Q.MULTIPOINT_CONFIG))

    private fun nextExtra() {
        // The custom slot is number 0 of the earbuds' custom curves (category 101).
        when (extras.removeFirstOrNull()) {
            Extra.MULTIPOINT -> readMultipoint()
            Extra.BANDS -> send("bands", RacePacket.nvRead(JblRace.PEQ_UI_DATA, JblRace.PEQ_READ_LENGTH))
            Extra.EXT -> send("ext", RacePacket.nvRead(JblRace.PEQ_UI_EXT, JblRace.PEQ_READ_LENGTH))
            Extra.BROADCAST -> if (model.auracast) send("broadcast", RacePacket(TechnicsBroadcast.GET_STATE)) else nextExtra()
            null -> {
                stage = "ready"
                follow(emptyList())
            }
        }
    }

    /** After a write, however it ended: ask which group runs and what the custom slot now holds. */
    private fun endWrite() {
        writer = null
        expected.clear()
        outbox.clear()
        extras.clear()
        extras += listOf(Extra.BANDS, Extra.EXT)
        readGroup()
    }

    private fun advance(reply: RacePacket): Boolean {
        val data = reply.data
        if (data.size !in 6..JblRace.PEQ_READ_LENGTH ||
            reply.payload.size != data.size + 2 || u16(reply.payload, 0) != data.size) return false
        var next: RacePacket? = null
        if (!reader.receive(reply) { next = it } || reader.failed) return false
        if (stage == "path") {
            val count = u16(data, 0)
            if (count !in 1..(data.size - 2) / 4) return false
            val music = (0 until count).singleOrNull { u16(data, 2 + it * 4) == 0 } ?: return false
            val key = u16(data, 4 + music * 4)
            val wanted = next ?: return false
            if (key !in JblRace.PEQ_GROUP_BASE_V3 until JblRace.PEQ_COEF_BASE_V3 ||
                wanted != RacePacket.nvRead(key, JblRace.PEQ_READ_LENGTH)) return false
            send("subset", wanted)
        } else {
            if (!completeSubset(data) || reader.customGroups != mapOf(Q.EQ_CUSTOM_ID to Q.EQ_CUSTOM) ||
                presets.keys.any { reader.presetGroups[it] != it } || next != RacePacket.mmiGet(0)) return false
            readGroup()
        }
        return true
    }

    // The shared reader accepts partial records. A writable session requires every declared entry.
    private fun completeSubset(data: ByteArray): Boolean {
        val entries = presets.size + 1
        if (u16(data, 0) != entries) return false
        var at = 2
        repeat(entries) {
            if (at + 2 > data.size) return false
            val count = u16(data, at)
            if (count == 0) return false
            at += 2 + count * 4
        }
        return at <= data.size && (at until data.size).all { data[it].toInt() == 0 }
    }

    private fun u16(data: ByteArray, at: Int): Int = (data[at].toInt() and 255) or ((data[at + 1].toInt() and 255) shl 8)
}
