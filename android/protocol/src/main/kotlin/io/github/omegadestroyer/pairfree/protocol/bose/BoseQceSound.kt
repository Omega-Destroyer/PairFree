package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.bose.BoseQceWire as Q
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BosRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiField
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiProto
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.fields

/**
 * Optional sound controls on the Brussels RPC channel. Read each capability and setting
 * before offering changes. A refusal disables just that feature for this connection.
 * The 2024 model's EQ travels separately over Airoha, so no PEQ requests belong here.
 */
internal class BoseQceSound(private val tag: () -> Int, private val canWrite: () -> Boolean, private val hasSpatial: () -> Boolean) {
    private class Request(val message: BragiRpc) {
        val body = message.body.copyOf()
        var sent = false
    }

    private val requests = mutableMapOf<Pair<Int, Int>, Request>()
    private val outcomes = mutableMapOf<Pair<Int, Int>, String>()
    private val blocked = mutableSetOf<Int>()
    private val pending = mutableSetOf<Int>()
    private val reads = mutableListOf<BragiRpc>()
    private var started = false
    private var maximum: Int? = null
    private var side: Pair<Boolean, Int>? = null
    private var latency: Int? = null
    // Whether spatial audio is usable now (both earbuds in the ears), and the mode: OFF, FIXED_TO_HEAD or FIXED_TO_ROOM.
    private var spatialAvailable: Boolean? = null
    private var spatialMode: Int? = null
    // Restore a previously reported permanent setting. New activations are session-only.
    private var previousLowLatency = Q.LATENCY_TEMPORARY

    val diagnostic: String
        get() = buildString {
            append("side=${side?.first ?: "?"}/${side?.second ?: "?"}/${maximum ?: "?"} latency=${latency ?: "?"} spatial=${spatialAvailable ?: "?"}/${spatialMode ?: "?"}")
            for ((key, result) in outcomes) append(" ${key.first}.${key.second}=$result")
        }

    fun owns(r: BragiRpc): Boolean = when (r.service) {
        BosRpc.HEARING -> r.method in SIDETONE_METHODS
        BosRpc.LOW_LATENCY -> r.method == Q.LATENCY_GET || r.method == Q.LATENCY_SET
        BosRpc.SPATIAL -> r.method == BosRpc.SPATIAL_INFO || r.method == BosRpc.SPATIAL_SET
        else -> false
    }

    private fun request(service: Int, method: Int, body: ByteArray = byteArrayOf()): BragiRpc {
        val message = BragiRpc(SkullcandyRpc.REQUEST, service, method, tag(), body)
        requests[service to method] = Request(message)
        return message
    }

    private fun sideRead(): BragiRpc = request(BosRpc.HEARING, BosRpc.SIDETONE_READ, BragiProto.bool(Q.SUBSCRIBE_FIELD, false))

    private fun spatialRead(): BragiRpc = request(BosRpc.SPATIAL, BosRpc.SPATIAL_INFO, BragiProto.bool(Q.SUBSCRIBE_FIELD, false))

    fun start(): List<BragiRpc> {
        if (started) return emptyList()
        started = true
        return listOf(request(BosRpc.HEARING, BosRpc.SIDETONE_INFO), sideRead(), request(BosRpc.LOW_LATENCY, Q.LATENCY_GET)) +
            if (hasSpatial()) listOf(spatialRead()) else emptyList()
    }

    /** Spatial audio comes and goes with the earbuds being in the ears, so it is asked again with the battery. */
    fun poll(): List<BragiRpc> =
        if (started && hasSpatial() && BosRpc.SPATIAL !in blocked && BosRpc.SPATIAL !in pending) listOf(spatialRead()) else emptyList()

    fun allowed(r: BragiRpc): Boolean {
        if (!owns(r) || r.service in blocked || !BosRpc.isAllowed(r) || !r.final) return false
        val expected = requests[r.service to r.method] ?: return false
        if (expected.sent || expected.message !== r || !r.body.contentEquals(expected.body)) return false
        return when (r.service to r.method) {
            BosRpc.HEARING to BosRpc.SIDETONE_CONFIGURE -> canWrite() && sideReady
            BosRpc.LOW_LATENCY to Q.LATENCY_SET -> canWrite() && latency != null
            BosRpc.SPATIAL to BosRpc.SPATIAL_SET -> canWrite() && spatialAvailable == true && spatialMode != null
            else -> true
        }
    }

    fun sent(r: BragiRpc) {
        if (allowed(r)) requests.getValue(r.service to r.method).sent = true
    }

    private fun refuse(r: BragiRpc, reason: String) {
        outcomes[r.service to r.method] = reason
        blocked += r.service
        pending -= r.service
    }

    fun unanswered(r: BragiRpc): Boolean {
        val expected = requests[r.service to r.method] ?: return false
        if (!expected.sent || expected.message !== r) return false
        refuse(r, "timeout")
        return true
    }

    fun receive(r: BragiRpc): Boolean {
        val key = r.service to r.method
        val request = requests[key] ?: return false
        if (!request.sent || !r.matches(request.message)) return false
        if (r.service in blocked) return true
        when (r.type) {
            SkullcandyRpc.RESPONSE -> {
                val fields = BragiProto.parse(r.body)
                if (fields == null || !apply(r, fields)) refuse(r, "invalid") else outcomes[key] = "reply"
            }
            SkullcandyRpc.STATUS -> if (!r.successfulStatus) {
                refuse(r, r.body.firstOrNull()?.toInt()?.and(255)?.toString() ?: "empty status")
            } else if (key !in outcomes) outcomes[key] = "ok"
            SkullcandyRpc.ABORT -> refuse(r, "aborted")
        }
        return true
    }

    private fun apply(r: BragiRpc, fields: List<BragiField>): Boolean {
        when (r.service to r.method) {
            BosRpc.HEARING to BosRpc.SIDETONE_INFO -> maximum = fields.uint(Q.SIDETONE_MAX) ?: return false
            BosRpc.HEARING to BosRpc.SIDETONE_READ -> {
                val flags = fields.fields(Q.SIDETONE_ENABLED)
                val volumes = fields.fields(Q.SIDETONE_VOLUME)
                // In proto3 an all-default SidetoneState (off, volume zero) can be empty.
                // Require the matching read response and a known volume range in that case.
                if (flags.isEmpty() && volumes.isEmpty() && (fields.isNotEmpty() || maximum == null)) return false
                val enabled = if (flags.isEmpty()) false else flags.singleOrNull()?.bool() ?: return false
                val volume = if (volumes.isEmpty()) 0 else fields.uint(Q.SIDETONE_VOLUME) ?: return false
                side = enabled to volume
                pending -= r.service
            }
            BosRpc.LOW_LATENCY to Q.LATENCY_GET -> {
                val mode = fields.uint(Q.LATENCY_MODE)?.takeIf { it in LATENCY_MODES } ?: return false
                latency = mode
                if (mode != Q.LATENCY_NORMAL) previousLowLatency = mode
                pending -= r.service
            }
            BosRpc.SPATIAL to BosRpc.SPATIAL_INFO -> {
                // proto3 leaves out a false flag.
                val flags = fields.fields(Q.SPATIAL_AVAILABLE)
                val available = if (flags.isEmpty()) false else flags.singleOrNull()?.bool() ?: return false
                val mode = if (fields.fields(Q.SPATIAL_AUDIO_MODE).isEmpty()) null
                else fields.uint(Q.SPATIAL_AUDIO_MODE)?.takeIf { it in SPATIAL_MODES.values } ?: return false
                spatialAvailable = available
                spatialMode = mode
                pending -= r.service
            }
            // The current setting comes exclusively from the following read, even for a successful status.
            else -> return true
        }
        return true
    }

    private fun List<BragiField>.uint(id: Int): Int? =
        fields(id).singleOrNull()?.unsigned()?.takeIf { it <= 255uL }?.toInt()

    fun takeOutbox(): List<BragiRpc> = emptyList()
    fun takeReadBacks(): List<BragiRpc> = reads.toList().also { reads.clear() }

    private val sideReady: Boolean
        get() = BosRpc.HEARING !in blocked && side?.second?.let { it <= (maximum ?: -1) } == true

    val groups: List<SettingGroup>
        get() {
            val rows = buildList {
                if (sideReady) {
                    val (on, volume) = checkNotNull(side)
                    val max = checkNotNull(maximum)
                    val enabled = canWrite() && BosRpc.HEARING !in pending
                    add(Setting.Toggle(SIDE_SWITCH, on, enabled = enabled))
                    if (max > 0) add(Setting.Level(SIDE_LEVEL, volume, 0, max, enabled = on && enabled))
                }
                if (latency != null && BosRpc.LOW_LATENCY !in blocked) {
                    add(Setting.Toggle(LOW_LATENCY, latency != Q.LATENCY_NORMAL,
                        enabled = canWrite() && BosRpc.LOW_LATENCY !in pending))
                }
            }
            val spatial = if (BosRpc.SPATIAL in blocked) null else spatialRow()
            val all = if (spatial == null) rows else rows + spatial
            return if (all.isEmpty()) emptyList() else listOf(SettingGroup("sound", SettingTab.SOUND, all))
        }

    private fun spatialRow(): Setting? {
        if (spatialAvailable == false) return Setting.Information(SPATIAL, SPATIAL_UNAVAILABLE)
        val mode = spatialMode ?: return null
        val name = SPATIAL_MODES.entries.firstOrNull { it.value == mode }?.key ?: return null
        return Setting.Choice(SPATIAL, name, SPATIAL_MODES.keys.toList())
    }

    fun change(change: SettingChange): List<BragiRpc>? {
        if (!canWrite()) return null
        if (change is SettingChange.Toggle && change.key == LOW_LATENCY) {
            val current = latency ?: return null
            if (BosRpc.LOW_LATENCY in blocked || BosRpc.LOW_LATENCY in pending ||
                (current != Q.LATENCY_NORMAL) == change.on) return null
            val mode = if (change.on) previousLowLatency else Q.LATENCY_NORMAL
            val write = request(BosRpc.LOW_LATENCY, Q.LATENCY_SET, BragiProto.unsigned(Q.LATENCY_MODE, mode.toULong()))
            pending += BosRpc.LOW_LATENCY
            reads += request(BosRpc.LOW_LATENCY, Q.LATENCY_GET)
            return listOf(write)
        }
        if (change is SettingChange.Choice && change.key == SPATIAL) {
            val mode = SPATIAL_MODES[change.option] ?: return null
            if (spatialAvailable != true || spatialMode == mode || BosRpc.SPATIAL in blocked || BosRpc.SPATIAL in pending) return null
            val write = request(BosRpc.SPATIAL, BosRpc.SPATIAL_SET, BragiProto.unsigned(Q.SPATIAL_SET_MODE, mode.toULong()))
            pending += BosRpc.SPATIAL
            reads += spatialRead()
            return listOf(write)
        }
        val (on, volume) = side?.takeIf { sideReady && BosRpc.HEARING !in pending } ?: return null
        val payload = when {
            change is SettingChange.Toggle && change.key == SIDE_SWITCH && change.on != on ->
                BragiProto.bool(Q.SIDETONE_ENABLED, change.on)
            change is SettingChange.Level && change.key == SIDE_LEVEL && on && change.value != volume &&
                change.value in 0..(maximum ?: -1) -> BragiProto.unsigned(Q.SIDETONE_VOLUME, change.value.toULong())
            else -> return null
        }
        val write = request(BosRpc.HEARING, BosRpc.SIDETONE_CONFIGURE, payload)
        pending += BosRpc.HEARING
        reads += sideRead()
        return listOf(write)
    }

    companion object {
        const val SIDE_SWITCH = "bose_qce_sidetone"
        const val SIDE_LEVEL = "bose_qce_sidetone_level"
        const val LOW_LATENCY = "bose_qce_low_latency"
        const val SPATIAL = "bose_qce_spatial"
        private const val SPATIAL_UNAVAILABLE = "unavailable"
        private val SPATIAL_MODES = linkedMapOf("off" to Q.SPATIAL_OFF, "head" to Q.SPATIAL_HEAD, "room" to Q.SPATIAL_ROOM)
        private val SIDETONE_METHODS = setOf(BosRpc.SIDETONE_INFO, BosRpc.SIDETONE_READ, BosRpc.SIDETONE_CONFIGURE)
        private val LATENCY_MODES = setOf(Q.LATENCY_NORMAL, Q.LATENCY_TEMPORARY, Q.LATENCY_PERMANENT)
    }
}
