package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BosRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiField
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiParser
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiProto
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiReads
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyCommand
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyRpc
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SkullcandyWire
import io.github.omegadestroyer.pairfree.protocol.skullcandy.fields

/**
 * The Brussels profile in Bose QC Earbuds 3.0.4 uses Bragi BOS-RPC for noise control.
 * First establish identity and live hearing state. Optional settings use separately
 * correlated requests, so an unsupported feature cannot break the mode buttons.
 */
public class BoseQceTalk(
    private val allowWrites: Boolean = false,
    private val allowSettings: Boolean = false,
) : SessionTalk<BragiRpc>() {
    override val pacing: Pacing = Pacing(replyMs = 1350, gapMs = 100)
    private val controls = BoseQceControls(::tag) { allowSettings && canWrite }
    private val sound = BoseQceSound(::tag, { allowSettings && canWrite }, { qceModel?.spatial == true }, { qceModel })
    private var exploring = false

    override val groups: List<SettingGroup>
        get() = if (canWrite) sound.groups + controls.groups else emptyList()

    /** Optional reads are queued after the startup sequence, never ahead of a noise command. */
    public fun discoverSettings(): List<BragiRpc> {
        if (!canWrite || exploring) return emptyList()
        exploring = true
        return sound.start() + controls.start()
    }

    override fun takeOutbox(): List<BragiRpc> =
        if (exploring && canWrite) sound.takeOutbox() + controls.takeOutbox() else emptyList()

    override fun change(change: SettingChange): List<BragiRpc>? =
        if (allowSettings && canWrite) sound.change(change) ?: controls.change(change) else null

    private val parser = BragiParser()
    private var nextTag = 0
    private val device = BragiReads.deviceInfo(tag())
    private val capabilities = hearing(BosRpc.MODE_INFO)
    private val subscription = readMode(subscribe = true)
    private val opening = listOf(device, capabilities, subscription, BragiReads.battery(tag()))

    // Keep only the most recent request for each method and the separate long-lived subscription.
    private val sent = mutableMapOf<Pair<Int, Int>, BragiRpc>()
    private var subscribed = false
    private var startupTimeout = false
    private var queuedChange: BragiRpc? = null
    private var readBack: BragiRpc? = null
    private var latestRead: BragiRpc? = null
    private var pending: Int? = null
    private var model: String? = null
    private var number: String? = null
    private var modelReceived = false
    private var auth: Boolean? = null
    private var denied = false
    private var hasAnc = false
    private var hasAware = false
    private var batteries: Map<Command, Value> = emptyMap()
    private val results = mutableMapOf<Pair<Int, Int>, String>()
    private var last = "waiting"

    public var active: Int? = null
        private set

    /** Which of the app's three models the device reported; null until it has. */
    public val qceModel: BoseQceModel? get() = BoseQceModel.of(model)

    /** Model reported over the Bose RPC service. Never decide from the Bluetooth name. */
    public val confirmedModel: Boolean
        get() = model != null

    public val canWrite: Boolean
        get() = allowWrites && confirmedModel && !startupTimeout && !denied && auth != true && hasAnc && hasAware && active != null

    /** Only model identifiers, result codes and decoded levels. No raw dev_info, names of peers or serials. */
    public val diagnostic: String
        get() = buildString {
            append("model=${model ?: if (modelReceived) "unrecognized" else "?"} number=${number ?: "?"} auth=${auth ?: "?"} denied=$denied")
            append(" anc=$hasAnc aware=$hasAware active=${active ?: "?"} canWrite=$canWrite")
            pending?.let { append(" pending=$it") }
            append(" L=${state.batteryLeft ?: "?"} R=${state.batteryRight ?: "?"} last=$last")
            for ((key, result) in results) append(" ${key.first}.${key.second}=$result")
            if (exploring) append(" ${sound.diagnostic} ${controls.diagnostic}")
        }

    override val state: EarbudState
        get() {
            val mode = if (canWrite) Command.ANC_MODE.labels.entries.firstOrNull { it.value == MODES[active] }?.key else null
            return EarbudState(
                values = if (mode == null) batteries else batteries + (Command.ANC_MODE to Value.Number(mode)),
                modelName = model?.takeIf { confirmedModel },
            )
        }

    // A polling or readback tag must never alias an opening request or the long-lived subscription.
    private fun tag(): Int = nextTag.also { nextTag = if (it == 255) opening.size else it + 1 }

    private fun hearing(method: Int, body: ByteArray = byteArrayOf()): BragiRpc =
        BragiRpc(SkullcandyRpc.REQUEST, BosRpc.HEARING, method, tag(), body)

    private fun readMode(subscribe: Boolean = false): BragiRpc =
        hearing(BosRpc.MODE_READ, BragiProto.bool(BoseQceWire.SUBSCRIBE_FIELD, subscribe)).also {
            if (!subscribe) latestRead = it
        }

    // A calibration answers only once the user has held still, after the earbuds' own delay and measurement.
    override fun replyMs(message: BragiRpc): Long =
        if (message.service == BosRpc.CALIBRATION && message.method == BosRpc.CALIBRATION_START) CALIBRATION_REPLY_MS else pacing.replyMs

    override fun start(): List<BragiRpc> = opening

    // A fresh connection retries the required reads with EarbudsConnection's bounded backoff.
    // Never enable automatic resends for this conversation: it also carries writes.
    override fun closeRequested(): Boolean = startupTimeout

    override fun poll(): List<BragiRpc> {
        if (!confirmedModel || denied) return emptyList()
        val battery = BragiReads.battery(tag())
        val spatial = if (exploring && canWrite) sound.poll() else emptyList()
        return (if (pending == null) listOf(readMode(), battery) else listOf(battery)) + spatial
    }

    private fun configure(mode: Int): ByteArray =
        BragiProto.unsigned(BoseQceWire.MODE_FIELD, mode.toULong()) + BragiProto.bool(BoseQceWire.ACTIVATE_FIELD, true)

    override fun allowed(message: BragiRpc): Boolean {
        if (denied || startupTimeout || !BosRpc.isBoseAllowed(message) || !message.final) return false
        if (sound.owns(message)) return exploring && canWrite && sound.allowed(message)
        if (controls.owns(message)) return exploring && canWrite && controls.allowed(message)
        return when (message.service to message.method) {
            BosRpc.DEVICE to BosRpc.DEV_INFO -> message.body.contentEquals(BragiReads.deviceInfo(message.tag).body)
            BosRpc.DEVICE to BosRpc.BATT_INFO, BosRpc.HEARING to BosRpc.MODE_INFO -> message.body.isEmpty()
            BosRpc.HEARING to BosRpc.MODE_READ ->
                (message === subscription || message === latestRead) &&
                    message.body.contentEquals(BragiProto.bool(BoseQceWire.SUBSCRIBE_FIELD, message === subscription))
            BosRpc.HEARING to BosRpc.MODE_CONFIGURE ->
                message === queuedChange && canWrite && pending?.let { message.body.contentEquals(configure(it)) } == true
            else -> false
        }
    }

    override fun bytes(message: BragiRpc): ByteArray {
        require(allowed(message))
        when {
            sound.owns(message) -> sound.sent(message)
            controls.owns(message) -> controls.sent(message)
            message === subscription -> subscribed = true
            else -> sent[message.service to message.method] = message
        }
        if (message === queuedChange) queuedChange = null
        return message.frame().bytes()
    }

    override fun describe(message: BragiRpc): String = "Bose QCE RPC ${message.service}.${message.method} tag ${message.tag}"

    override fun answers(sent: BragiRpc, got: Any): Boolean = (got as? BragiRpc)?.matches(sent) == true

    override fun set(command: Command, value: Int): List<BragiRpc>? {
        if (command != Command.ANC_MODE || !canWrite || pending != null) return null
        val target = MODES.entries.firstOrNull { it.value == command.labels[value] }?.key ?: return null
        if (target == active) return null
        val change = hearing(BosRpc.MODE_CONFIGURE, configure(target))
        pending = target
        queuedChange = change
        readBack = readMode()
        return listOf(change)
    }

    override fun takeReadBacks(): List<BragiRpc> =
        listOfNotNull(readBack).also { readBack = null } + sound.takeReadBacks() + controls.takeReadBacks()

    override fun unanswered(sent: BragiRpc): Boolean {
        val before = state
        if (sound.owns(sent) || controls.owns(sent)) {
            val changed = if (sound.owns(sent)) sound.unanswered(sent) else controls.unanswered(sent)
            log?.invoke("Bose QCE $diagnostic")
            return changed
        }
        val key = sent.service to sent.method
        if (sent === device || sent === capabilities) {
            // A fast reply can arrive before Conversation starts waiting for the acknowledgement.
            if (results[key] == "reply" || denied) return false
            startupTimeout = true
        }
        if (sent === subscription && active != null) return false
        if (sent !== subscription && key == (BosRpc.HEARING to BosRpc.MODE_READ)) {
            if (this.sent[key] !== sent) return false
            this.sent.remove(key)
            if (sent !== latestRead) return false
            latestRead = null
            invalidateMode()
        }
        results[key] = "timeout"
        log?.invoke("Bose QCE $diagnostic")
        return state != before
    }

    private fun invalidateMode() {
        active = null
        pending = null
        queuedChange = null
    }

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val answers = mutableListOf<BragiRpc>()
        var optionalChanged = false
        for (frame in parser.feed(bytes)) {
            if (frame.protocol == SkullcandyWire.SECURE_RPC) {
                last = "secure"
                denied = true
                invalidateMode()
                continue
            }
            val rpc = frame.rpc() ?: continue
            if (sound.owns(rpc) || controls.owns(rpc)) {
                if (!exploring || denied) continue
                val matched = if (sound.owns(rpc)) sound.receive(rpc) else controls.receive(rpc)
                if (matched) {
                    answers += rpc.copy(body = byteArrayOf())
                    optionalChanged = true
                }
                continue
            }
            val key = rpc.service to rpc.method
            last = "${rpc.service}.${rpc.method}#${rpc.tag}/${rpc.type}"
            val stream = subscribed && rpc.matches(subscription)
            if (!stream && sent[key]?.let { rpc.matches(it) } != true) continue
            // STATUS success acknowledges a command, but cannot stand in for the state a read must return.
            if (rpc.successfulStatus && key != (BosRpc.HEARING to BosRpc.MODE_CONFIGURE)) continue
            if (rpc.type == SkullcandyRpc.RESPONSE) {
                val m = BragiProto.parse(rpc.body) ?: continue
                when (key) {
                    BosRpc.DEVICE to BosRpc.DEV_INFO -> identity(m)
                    BosRpc.DEVICE to BosRpc.BATT_INFO -> battery(m)
                    BosRpc.HEARING to BosRpc.MODE_INFO -> {
                        hasAnc = m.fields(BoseQceWire.ANC_INFO_FIELD).singleOrNull()?.message() != null
                        hasAware = m.fields(BoseQceWire.AT_INFO_FIELD).singleOrNull()?.message() != null
                    }
                    BosRpc.HEARING to BosRpc.MODE_READ -> {
                        // Ignore a delayed single read if another mode request has superseded it.
                        if (!stream) {
                            if (sent.remove(key) !== latestRead) {
                                answers += rpc.copy(body = byteArrayOf())
                                continue
                            }
                            latestRead = null
                        }
                        val v = m.fields(BoseQceWire.ACTIVE_FIELD).singleOrNull()?.unsigned()
                        active = MODES.keys.firstOrNull { it.toULong() == v }
                        // Acknowledge only the earbuds' own state. A notify can precede the write status.
                        if (active == null || !stream || active == pending) {
                            pending = null
                            queuedChange = null
                        }
                        // A newer push supersedes an in-flight poll, never a still-queued readback.
                        if (stream && pending == null && sent[key] === latestRead) latestRead = null
                    }
                }
                results[key] = "reply"
            } else {
                val status = if (rpc.type == SkullcandyRpc.ABORT) null else rpc.body.firstOrNull()?.toInt()?.and(255)
                if (status == BoseQceWire.ACCESS_DENIED) denied = true
                if (!stream && key == (BosRpc.HEARING to BosRpc.MODE_READ)) {
                    if (sent.remove(key) !== latestRead && !denied) {
                        answers += rpc.copy(body = byteArrayOf())
                        continue
                    }
                    latestRead = null
                }
                results[key] = status?.toString() ?: "invalid"
                if (status != SkullcandyRpc.SUCCESS && (denied || rpc.service == BosRpc.HEARING)) {
                    if (stream) subscribed = false
                    invalidateMode()
                }
            }
            // The conversation only needs the header to match an acknowledgement.
            answers += rpc.copy(body = byteArrayOf())
        }
        return Fed(optionalChanged || state != before, answers)
    }

    private fun identity(m: List<BragiField>) {
        // Unknown field values can contain arbitrary text. Only allow known product labels into diagnostics.
        val receivedModel = m.fields(BoseQceWire.MODEL_FIELD).singleOrNull()?.text()?.trim()
        modelReceived = receivedModel != null
        model = receivedModel?.takeIf { BoseQceModel.of(it) != null }
        val receivedNumber = m.fields(BoseQceWire.MODEL_NUMBER_FIELD).singleOrNull()?.text()?.trim()
        number = when (receivedNumber) {
            null, "" -> null
            "442318" -> receivedNumber
            else -> "redacted"
        }
        val flags = m.fields(SkullcandyCommand.AUTH_REQUIRED_FIELD)
        auth = flags.singleOrNull()?.bool()
        if (flags.isNotEmpty() && auth == null) denied = true
    }

    private fun battery(m: List<BragiField>) {
        batteries = buildMap {
            for (item in m.fields(BoseQceWire.BATTERY_FIELD)) {
                val entry = item.message() ?: continue
                val level = entry.fields(BoseQceWire.LEVEL_FIELD).singleOrNull()?.unsigned() ?: continue
                if (level > 100uL) continue
                val side = when (entry.fields(SkullcandyCommand.GENDER_FIELD).singleOrNull()?.unsigned()) {
                    BoseQceWire.RIGHT.toULong() -> Command.BATTERY_RIGHT
                    BoseQceWire.LEFT.toULong() -> Command.BATTERY_LEFT
                    else -> if (qceModel?.earbuds == false) Command.BATTERY_LEFT else continue
                }
                put(side, Value.Number(level.toInt()))
            }
        }
    }

    private companion object {
        const val CALIBRATION_REPLY_MS = 10_000L
        val MODES = mapOf(BoseQceWire.MODE_ANC to "anc", BoseQceWire.MODE_TRANSPARENCY to "transparency", BoseQceWire.MODE_OFF to "off")
    }
}
