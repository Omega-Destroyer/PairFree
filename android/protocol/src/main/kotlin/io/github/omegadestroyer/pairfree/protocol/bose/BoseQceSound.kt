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
internal class BoseQceSound(
    private val tag: () -> Int, private val canWrite: () -> Boolean, private val hasSpatial: () -> Boolean,
    private val model: () -> BoseQceModel? = { null },
) {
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
    // The system sounds (Stromae only): events sounds only, and the battery level at power on.
    private var reducedPrompts: Boolean? = null
    private var batteryPrompt = false
    // Voice prompt languages by the name shown, each with the full code the earbuds use.
    private var languages: Map<String, String> = emptyMap()
    private var language: String? = null
    // The motion sensor's calibration: whether the earbuds answered, whether they take two steps, and where it stands.
    private var calibrationKnown = false
    private var twoSteps = false
    private var calibration: String? = null
    private var step = 0
    // Restore a previously reported permanent setting. New activations are session-only.
    private var previousLowLatency = Q.LATENCY_TEMPORARY

    val diagnostic: String
        get() = buildString {
            append("side=${side?.first ?: "?"}/${side?.second ?: "?"}/${maximum ?: "?"} latency=${latency ?: "?"} spatial=${spatialAvailable ?: "?"}/${spatialMode ?: "?"}")
            append(" sounds=${reducedPrompts ?: "?"} languages=${languages.size} calibration=${if (calibrationKnown) calibration ?: "idle" else "?"}")
            for ((key, result) in outcomes) append(" ${key.first}.${key.second}=$result")
        }

    fun owns(r: BragiRpc): Boolean = when (r.service) {
        BosRpc.HEARING -> r.method in SIDETONE_METHODS
        BosRpc.LOW_LATENCY -> r.method == Q.LATENCY_GET || r.method == Q.LATENCY_SET
        BosRpc.SPATIAL -> r.method == BosRpc.SPATIAL_INFO || r.method == BosRpc.SPATIAL_SET
        BosRpc.SOUNDS -> r.method == Q.SOUNDS_GET || r.method == Q.SOUNDS_SET
        BosRpc.LANGUAGE -> r.method == BosRpc.LANG_INFO || r.method == BosRpc.LANG_CONFIGURE
        BosRpc.CALIBRATION -> r.method in CALIBRATION_METHODS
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
            (if (hasSpatial()) listOf(spatialRead()) else emptyList()) +
            (if (model()?.systemSounds == true) listOf(request(BosRpc.SOUNDS, Q.SOUNDS_GET)) else emptyList()) +
            (if (model() != null) listOf(request(BosRpc.LANGUAGE, BosRpc.LANG_INFO)) else emptyList()) +
            (if (model()?.calibrates == true) listOf(request(BosRpc.CALIBRATION, BosRpc.CALIBRATION_INFO)) else emptyList())
    }

    /** Spatial audio comes and goes with the earbuds being in the ears, so it is asked again with the battery. */
    fun poll(): List<BragiRpc> =
        if (started && hasSpatial() && BosRpc.SPATIAL !in blocked && BosRpc.SPATIAL !in pending) listOf(spatialRead()) else emptyList()

    fun allowed(r: BragiRpc): Boolean {
        if (!owns(r) || r.service in blocked || !BosRpc.isBoseAllowed(r) || !r.final) return false
        val expected = requests[r.service to r.method] ?: return false
        if (expected.sent || expected.message !== r || !r.body.contentEquals(expected.body)) return false
        return when (r.service to r.method) {
            BosRpc.HEARING to BosRpc.SIDETONE_CONFIGURE -> canWrite() && sideReady
            BosRpc.LOW_LATENCY to Q.LATENCY_SET -> canWrite() && latency != null
            BosRpc.SPATIAL to BosRpc.SPATIAL_SET -> canWrite() && spatialAvailable == true && spatialMode != null
            BosRpc.SOUNDS to Q.SOUNDS_SET -> canWrite() && reducedPrompts != null
            BosRpc.LANGUAGE to BosRpc.LANG_CONFIGURE -> canWrite() && language != null
            BosRpc.CALIBRATION to BosRpc.CALIBRATION_START, BosRpc.CALIBRATION to BosRpc.CALIBRATION_STOP,
            BosRpc.CALIBRATION to BosRpc.CALIBRATION_RESET -> canWrite() && calibrationKnown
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
        if (r.service == BosRpc.CALIBRATION && r.method == BosRpc.CALIBRATION_START) {
            // The result may never come (an earbud taken out); the calibration itself stays usable.
            outcomes[r.service to r.method] = "timeout"
            if (calibration == CALIBRATING) finishCalibration(FAILED)
            return true
        }
        refuse(r, "timeout")
        return true
    }

    fun receive(r: BragiRpc): Boolean {
        val key = r.service to r.method
        val request = requests[key] ?: return false
        if (!request.sent || !r.matches(request.message)) return false
        if (r.service in blocked) return true
        if (r.service == BosRpc.CALIBRATION && r.method == BosRpc.CALIBRATION_START) {
            calibrationResult(r)
            return true
        }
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
            BosRpc.SOUNDS to Q.SOUNDS_GET -> {
                // proto3 leaves out a false flag.
                reducedPrompts = fields.flag(Q.SOUNDS_REDUCED) ?: return false
                batteryPrompt = fields.flag(Q.SOUNDS_BATTERY) ?: return false
                pending -= r.service
            }
            BosRpc.LANGUAGE to BosRpc.LANG_INFO -> {
                fun code(field: BragiField) = field.message()?.fields(Q.LOCALE_CODE)?.singleOrNull()?.text()
                val current = fields.fields(Q.LANG_LOCALE).singleOrNull()?.let(::code) ?: return false
                val all = listOf(current) + fields.fields(Q.LANG_LANGUAGES).mapNotNull(::code)
                // The app shows a code without its voice pack's suffix.
                languages = all.associateBy { it.substringBefore("-x-") }
                language = current.substringBefore("-x-")
                languages = languages + (current.substringBefore("-x-") to current)
                pending -= r.service
            }
            BosRpc.CALIBRATION to BosRpc.CALIBRATION_INFO -> {
                val info = fields.fields(Q.CALIBRATION_INFO_RECORD).firstOrNull()?.message() ?: return false
                twoSteps = info.uint(Q.CALIBRATION_INFO_MODE) == Q.CALIBRATION_TWO_STEPS
                calibrationKnown = true
                pending -= r.service
            }
            // The current setting comes exclusively from the following read, even for a successful status.
            else -> return true
        }
        return true
    }

    private fun List<BragiField>.flag(id: Int): Boolean? {
        val found = fields(id)
        return if (found.isEmpty()) false else found.singleOrNull()?.bool()
    }

    /** The start request's stream: a status message per step, where success (0) is left out of the body. */
    private fun calibrationResult(r: BragiRpc) {
        val failed = when (r.type) {
            SkullcandyRpc.RESPONSE -> {
                val fields = BragiProto.parse(r.body)
                fields == null || (fields.fields(Q.CALIBRATION_STATUS).isNotEmpty() && fields.uint(Q.CALIBRATION_STATUS) != 0)
            }
            SkullcandyRpc.STATUS -> if (r.successfulStatus) return else true
            else -> true
        }
        outcomes[r.service to r.method] = if (failed) "failed" else "ok"
        if (calibration != CALIBRATING) return
        finishCalibration(if (failed) FAILED else if (twoSteps && step == 1) LOOK_DOWN else DONE)
    }

    private fun finishCalibration(state: String) {
        calibration = state
        pending -= BosRpc.CALIBRATION
    }

    private fun startCalibration(next: Int): List<BragiRpc> {
        // The app's two requests: looking straight ahead, and for two-step models then looking down.
        var body = BragiProto.unsigned(Q.CALIBRATION_DELAY, Q.CALIBRATION_MS.toULong()) +
            BragiProto.unsigned(Q.CALIBRATION_DURATION, Q.CALIBRATION_MS.toULong())
        if (next == 2) {
            body = BragiProto.unsigned(Q.CALIBRATION_PHASE, 1uL) + BragiProto.unsigned(Q.CALIBRATION_MODE, Q.CALIBRATION_TWO_STEPS.toULong()) + body
        }
        val message = request(BosRpc.CALIBRATION, BosRpc.CALIBRATION_START, body)
        step = next
        calibration = CALIBRATING
        pending += BosRpc.CALIBRATION
        return listOf(message)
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
                    val enabled = canWrite() && BosRpc.LOW_LATENCY !in pending
                    add(Setting.Toggle(LOW_LATENCY, latency != Q.LATENCY_NORMAL, enabled = enabled))
                    if (model()?.keepsLatency == true) {
                        add(Setting.Toggle(LOW_LATENCY_ALWAYS, latency == Q.LATENCY_PERMANENT, enabled = enabled))
                    }
                }
            }
            val spatial = if (BosRpc.SPATIAL in blocked) null else spatialRow()
            val all = (if (spatial == null) rows else rows + spatial) + calibrationRows()
            val sound = if (all.isEmpty()) emptyList() else listOf(SettingGroup("sound", SettingTab.SOUND, all))
            val prompts = promptRows()
            return if (prompts.isEmpty()) sound else sound + SettingGroup("bose_qce_prompts", SettingTab.DEVICE, prompts)
        }

    private fun promptRows(): List<Setting> = buildList {
        reducedPrompts?.takeIf { BosRpc.SOUNDS !in blocked }?.let {
            val enabled = canWrite() && BosRpc.SOUNDS !in pending
            add(Setting.Toggle(REDUCED_PROMPTS, it, enabled = enabled))
            add(Setting.Toggle(BATTERY_PROMPT, batteryPrompt, enabled = enabled))
        }
        if (languages.size > 1 && BosRpc.LANGUAGE !in blocked) add(Setting.Choice(LANGUAGE, language, languages.keys.toList()))
    }

    private fun calibrationRows(): List<Setting> = buildList {
        if (!calibrationKnown || BosRpc.CALIBRATION in blocked) return@buildList
        val running = calibration == CALIBRATING
        add(Setting.Action(CALIBRATE, running))
        if (twoSteps && (calibration == LOOK_DOWN || (running && step == 2))) add(Setting.Action(CALIBRATE_DOWN, running))
        add(Setting.Action(CALIBRATE_RESET))
        calibration?.let { add(Setting.Information(CALIBRATION, it)) }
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
        if (change is SettingChange.Toggle && change.key == LOW_LATENCY_ALWAYS) {
            val current = latency ?: return null
            if (model()?.keepsLatency != true || BosRpc.LOW_LATENCY in blocked || BosRpc.LOW_LATENCY in pending ||
                (current == Q.LATENCY_PERMANENT) == change.on) return null
            val mode = if (change.on) Q.LATENCY_PERMANENT else Q.LATENCY_TEMPORARY
            previousLowLatency = mode
            val write = request(BosRpc.LOW_LATENCY, Q.LATENCY_SET, BragiProto.unsigned(Q.LATENCY_MODE, mode.toULong()))
            pending += BosRpc.LOW_LATENCY
            reads += request(BosRpc.LOW_LATENCY, Q.LATENCY_GET)
            return listOf(write)
        }
        if (change is SettingChange.Toggle && (change.key == REDUCED_PROMPTS || change.key == BATTERY_PROMPT)) {
            val reduced = reducedPrompts ?: return null
            if (BosRpc.SOUNDS in blocked || BosRpc.SOUNDS in pending) return null
            // Both are sent, as the app does: a flag left out would be written as off.
            val body = BragiProto.bool(Q.SOUNDS_REDUCED, if (change.key == REDUCED_PROMPTS) change.on else reduced) +
                BragiProto.bool(Q.SOUNDS_BATTERY, if (change.key == BATTERY_PROMPT) change.on else batteryPrompt)
            val write = request(BosRpc.SOUNDS, Q.SOUNDS_SET, body)
            pending += BosRpc.SOUNDS
            reads += request(BosRpc.SOUNDS, Q.SOUNDS_GET)
            return listOf(write)
        }
        if (change is SettingChange.Choice && change.key == LANGUAGE) {
            val code = languages[change.option] ?: return null
            if (change.option == language || BosRpc.LANGUAGE in blocked || BosRpc.LANGUAGE in pending) return null
            val write = request(BosRpc.LANGUAGE, BosRpc.LANG_CONFIGURE, BragiProto.bytes(Q.LANG_LOCALE, BragiProto.text(Q.LOCALE_CODE, code)))
            pending += BosRpc.LANGUAGE
            reads += request(BosRpc.LANGUAGE, BosRpc.LANG_INFO)
            return listOf(write)
        }
        if (change is SettingChange.Press && change.key in CALIBRATION_KEYS) {
            if (!calibrationKnown || BosRpc.CALIBRATION in blocked) return null
            return when (change.key) {
                CALIBRATE -> if (calibration == CALIBRATING) null else startCalibration(1)
                CALIBRATE_DOWN -> if (calibration == LOOK_DOWN) startCalibration(2) else null
                else -> {
                    // A reset also ends a calibration that is still running.
                    val stop = if (calibration == CALIBRATING) listOf(request(BosRpc.CALIBRATION, BosRpc.CALIBRATION_STOP)) else emptyList()
                    finishCalibration(RESET)
                    stop + request(BosRpc.CALIBRATION, BosRpc.CALIBRATION_RESET)
                }
            }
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
        const val LOW_LATENCY_ALWAYS = "bose_qce_low_latency_always"
        const val REDUCED_PROMPTS = "bose_qce_reduced_prompts"
        const val BATTERY_PROMPT = "bose_qce_battery_prompt"
        const val LANGUAGE = "bose_qce_language"
        const val CALIBRATE = "bose_qce_calibrate"
        const val CALIBRATE_DOWN = "bose_qce_calibrate_down"
        const val CALIBRATE_RESET = "bose_qce_calibrate_reset"
        const val CALIBRATION = "bose_qce_calibration"
        private val CALIBRATION_KEYS = setOf(CALIBRATE, CALIBRATE_DOWN, CALIBRATE_RESET)
        private const val CALIBRATING = "running"
        private const val LOOK_DOWN = "look_down"
        private const val DONE = "done"
        private const val FAILED = "failed"
        private const val RESET = "reset"
        private val CALIBRATION_METHODS = setOf(
            BosRpc.CALIBRATION_START, BosRpc.CALIBRATION_STOP, BosRpc.CALIBRATION_INFO, BosRpc.CALIBRATION_RESET,
        )
        private const val SPATIAL_UNAVAILABLE = "unavailable"
        private val SPATIAL_MODES = linkedMapOf("off" to Q.SPATIAL_OFF, "head" to Q.SPATIAL_HEAD, "room" to Q.SPATIAL_ROOM)
        private val SIDETONE_METHODS = setOf(BosRpc.SIDETONE_INFO, BosRpc.SIDETONE_READ, BosRpc.SIDETONE_CONFIGURE)
        private val LATENCY_MODES = setOf(Q.LATENCY_NORMAL, Q.LATENCY_TEMPORARY, Q.LATENCY_PERMANENT)
    }
}
