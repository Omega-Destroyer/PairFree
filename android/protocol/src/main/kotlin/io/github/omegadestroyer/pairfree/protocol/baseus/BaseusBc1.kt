package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** Local observations for one pair. Never persist the live state of a control. */
public interface Bc1Store {
    public fun load(firmware: String, sample: String): String?
    public fun save(firmware: String, sample: String, value: String)
}

/**
 * The plain BC1's manual names three controls missing from the APK layout. The
 * manual gives neither the spatial IDs nor the bass register. Use the owner's
 * verified mapping for that firmware, otherwise learn from labelled reads.
 */
internal class BaseusBc1(private val store: Bc1Store?) {
    private companion object {
        const val LATENCY = BaseusOpcodes.READ_23
        const val SPATIAL = BaseusOpcodes.READ_42
        const val BASS = BaseusOpcodes.READ_53
        const val LOW = BaseusOpcodes.READ_55
        val writes = mapOf(LATENCY to BaseusOpcodes.WRITE_24, SPATIAL to BaseusOpcodes.WRITE_43,
            BASS to BaseusOpcodes.WRITE_54, LOW to BaseusOpcodes.WRITE_56)
        val samples = listOf("normal_off", "normal_on", "music", "cinema")
        val modes = listOf("normal", "music", "cinema")
        // Standard BC1 device report, BA 19 = 00 30 0F 30 0F (docs/baseus/IMPLEMENTATION.md).
        val spatial3015 = mapOf("normal" to 0, "music" to 1, "cinema" to 2)
    }

    private val values = mutableMapOf<Int, Int>()
    private val errors = mutableMapOf<Int, String>()
    private val observations = mutableMapOf<String, Map<Int, Int>>()
    private var firmware: String? = null
    private val knownFirmware: Boolean get() = firmware == "3.0.15"
    private var captured: String? = null
    private var pending: Int? = null
    private var expected = 0
    private var ack: String? = null
    private var readingBack = false
    private var lastWrite = "—"

    fun firmware(version: String) {
        if (version == firmware) return
        firmware = version
        captured = null
        observations.clear()
        if (knownFirmware) return
        for (sample in samples) {
            val fields = store?.load(version, sample)?.split(',') ?: continue
            if (fields.size != 3) continue
            observations[sample] = listOf(SPATIAL, BASS, LOW).zip(fields).mapNotNull { (op, field) ->
                field.toIntOrNull()?.takeIf { valid(op, it) }?.let { op to it }
            }.toMap()
        }
    }

    private fun valid(op: Int, value: Int) = value in 0..(if (op == SPATIAL) 2 else 1)

    private val spatialIds: Map<String, Int>? get() {
        if (knownFirmware) return spatial3015
        val off = observations["normal_off"]?.get(SPATIAL)
        val on = observations["normal_on"]?.get(SPATIAL)
        if (off != null && on != null && off != on) return null
        val ids = listOfNotNull(off ?: on, observations["music"]?.get(SPATIAL), observations["cinema"]?.get(SPATIAL))
        return if (ids.distinct().size == modes.size) modes.zip(ids).toMap() else null
    }

    /** Only one flag may follow the off -> on change. Never fall back to a second write. */
    private val bassRead: Int? get() {
        if (knownFirmware) return BASS
        val off = observations["normal_off"] ?: return null
        val on = observations["normal_on"] ?: return null
        if (off[SPATIAL] == null || off[SPATIAL] != on[SPATIAL]) return null
        return listOf(BASS, LOW).singleOrNull { off[it] != on[it] }?.takeIf { off[it] == 0 && on[it] == 1 }
    }

    val eqAllowed: Boolean get() = pending != SPATIAL && (spatialIds?.let { values[SPATIAL] == it["normal"] } ?: true)
    // Conversation rechecks allowed() just before sending each queued query. By
    // then BA 19 normally identified 3.0.15, so omit the unanswered BA 55.
    private val readIds get() = if (knownFirmware) writes.keys - LOW else writes.keys
    val reads: List<ByteArray> get() = readIds.map { ba(it) }
    fun isRead(op: Int): Boolean = op in writes
    fun isWrite(op: Int): Boolean = op in writes.values

    fun sent(message: ByteArray) {
        val op = message[1].u8()
        if (isWrite(op)) {
            pending = writes.entries.single { it.value == op }.key
            expected = message[2].u8()
            ack = null
            readingBack = false
            lastWrite = "pending"
        } else if (op == pending) readingBack = true
    }

    fun timeout(op: Int): Boolean {
        if (isWrite(op) && pending?.let { writes[it] } == op) {
            if (ack == null) ack = "ack_timeout"
        } else if (isRead(op)) {
            errors[op] = "timeout"
            values.remove(op)
            if (pending == op) finish(op)
        } else return false
        return true
    }

    fun receive(op: Int, value: Int) {
        if (isWrite(op)) {
            if (pending?.let { writes[it] } == op && ack == null) ack = if (value == 1) "ack" else "rejected"
            return
        }
        if (op == pending && !readingBack) return
        if (valid(op, value)) {
            values[op] = value
            errors.remove(op)
        } else {
            values.remove(op)
            errors[op] = "unsupported_value"
        }
        if (op == pending) finish(op)
    }

    private fun finish(op: Int) {
        val result = errors[op] ?: if (values[op] == expected) "match" else "mismatch"
        lastWrite = "BA ${writes.getValue(op).toString(16)} = $expected, $ack, $result"
        if ((ack != "ack" || result != "match") && op !in errors) errors[op] = "unconfirmed"
        pending = null
    }

    val report: String get() = "BC1 reads " + readIds.joinToString { op ->
        "${op.toString(16)}=${values[op] ?: "?"} ${errors[op].orEmpty()}".trimEnd()
    } + "\nBC1 spatial $spatialIds, bass read ${bassRead?.toString(16)}\nBC1 last write $lastWrite"

    private val canCapture: Boolean get() = !knownFirmware && store != null && firmware != null && pending == null &&
        captured == null && listOf(SPATIAL, BASS, LOW).all { it in values || it in errors } &&
        listOf(SPATIAL, BASS, LOW).any { it in values }

    val settings: List<Setting> get() = buildList {
        values[LATENCY]?.let { add(Setting.Toggle("sh_low_latency", it == 1)) }
        bassRead?.let { op -> values[op]?.let { add(Setting.Toggle("bass_boost", it == 1)) } }
        spatialIds?.let { ids ->
            val mode = modes.firstOrNull { ids[it] == values[SPATIAL] }
            if (mode != null) add(Setting.Choice("baseus_bc1_spatial", mode, modes))
        }
    }

    val setup: SettingGroup get() = SettingGroup(if (knownFirmware) "baseus_bc1_readback" else "baseus_bc1", SettingTab.DEVICE, buildList {
        val remaining = samples.filterNot { it in observations }
        if (canCapture && remaining.isNotEmpty()) add(Setting.Choice("baseus_bc1_sample", null, remaining))
        if (remaining.isEmpty() && (spatialIds == null || bassRead == null)) {
            add(Setting.Information("baseus_bc1_status_conflict", "conflict"))
        }
        if (observations.isNotEmpty()) {
            add(Setting.Information("baseus_bc1_count", "${observations.size}/4"))
            add(Setting.Action("baseus_bc1_clear"))
        }
        for ((op, problem) in errors) {
            if ((op == LOW || op == BASS) && bassRead != null && op != bassRead) continue
            if (bassRead == null && (op == LOW || op == BASS) && (LOW in values || BASS in values)) continue
            add(Setting.Information("baseus_bc1_status_${op.toString(16)}", problem))
        }
    })

    fun change(change: SettingChange): List<ByteArray>? {
        if (pending != null) return null
        when (change) {
            is SettingChange.Press -> {
                if (knownFirmware || change.key != "baseus_bc1_clear") return null
                val version = firmware ?: return null
                samples.forEach { store?.save(version, it, "") }
                observations.clear()
                captured = null
                return emptyList()
            }
            is SettingChange.Choice -> {
                if (change.key == "baseus_bc1_sample" && change.option in samples && change.option !in observations && canCapture) {
                    val snapshot = values.filterKeys { it != LATENCY }
                    observations[change.option] = snapshot
                    store?.save(requireNotNull(firmware), change.option,
                        listOf(SPATIAL, BASS, LOW).joinToString(",") { snapshot[it]?.toString().orEmpty() })
                    captured = change.option
                    return emptyList()
                }
                if (change.key != "baseus_bc1_spatial") return null
                return write(SPATIAL, spatialIds?.get(change.option) ?: return null)
            }
            is SettingChange.Toggle -> {
                val op = when (change.key) {
                    "sh_low_latency" -> LATENCY
                    "bass_boost" -> bassRead ?: return null
                    else -> return null
                }
                return write(op, if (change.on) 1 else 0)
            }
            else -> return null
        }
    }

    private fun write(op: Int, value: Int): List<ByteArray>? {
        if (op !in values) return null
        return buildList {
            add(ba(writes.getValue(op), value))
            add(ba(op))
            // Refresh related settings without assuming one mode switches another off.
            if (op == SPATIAL) bassRead?.let { add(ba(it)) }
            if (op == BASS || op == LOW) add(ba(SPATIAL))
            if (op != LATENCY) add(ba(BaseusOpcodes.READ_30))
        }
    }

    fun allowed(message: ByteArray): Boolean {
        val op = writes.entries.singleOrNull { it.value == message[1].u8() }?.key ?: return false
        if (message.size != 3 || pending != null || op !in values || !valid(op, message[2].u8())) return false
        return when (op) {
            LATENCY -> true
            SPATIAL -> spatialIds != null
            else -> op == bassRead
        }
    }
}
