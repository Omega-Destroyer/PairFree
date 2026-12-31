package io.github.omegadestroyer.pairfree.protocol.honor

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.FitTest
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiBattery
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiPacket
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiParser
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiTlv

/**
 * One conversation with HONOR earbuds or headphones, as HONOR AI Space holds it (docs/honor/PROTOCOL.md). A setting shows once its read answers, and
 * [allowed] is a closed list: the reads of this product and, for each row it shows, the writes of that row's values. Properties (`01 3A` / `01 39`) are
 * the app's own tables per product; the other commands are the same for all of them. [keptStrength] is the strength these earbuds last had: the Earbuds 3 Pro
 * report 0 while noise cancelling is off, and every mode write carries one.
 */
public class HonorTalk(private val product: HonorProduct, keptStrength: Int? = null) : SessionTalk<HonorMessage>(), BandEq, FitTest {
    private val parser = HuaweiParser(longLengths = true)
    private val reportOnly = product.has("report_only")

    private val values = mutableMapOf<Command, Value>()
    private val answered = LinkedHashMap<String, String>()
    private var readBacks = emptyList<HonorMessage>()
    private var outbox = emptyList<HonorMessage>()

    private var level: Int? = keptStrength?.takeIf { it in product.levels }

    /** The strength in use while noise cancelling is on, to be kept for the next connection; null in the other modes. */
    public val strength: Int? get() = level?.takeIf { state.number(Command.ANC_MODE) == 1 && it in product.levels }

    /** The strength the earbuds chose while "intelligent" is on (`2B 2C`). */
    private var chosen: Int? = null
    private val properties = mutableMapOf<HonorProperty, Int>()
    private val toggles = mutableMapOf<Int, Int>()
    private var doubleTap: List<HuaweiTlv>? = null
    private var tripleTap: List<HuaweiTlv>? = null
    private var hold: List<HuaweiTlv>? = null
    private var cycle: Int? = null
    private var pinch = mutableMapOf<Int, Int>()
    private var eqNow: Int? = null
    private var eqListed: List<Int>? = null
    private var priorityAuto: Boolean? = null
    private var priorityId: ByteArray? = null
    private val peers = HonorPeers()
    private val ringing = mutableMapOf<Int, Boolean>()
    private var fit: FitResult? = null
    private var fitLeft: FitResult.Fit? = null
    private var fitRight: FitResult.Fit? = null
    private var fitRunning = false
    private var fitDone = false
    private val case = if (product.has("case")) HonorCase() else null

    private val hasFit: Boolean get() = product.has("fit") && !reportOnly

    /** Every property this product's screens read, the switches first. */
    private val propertyRefs: List<HonorProperty> = buildList {
        addAll(product.switches.values)
        product.awareness?.let { add(it.at) }
        addAll(product.gestures.map { it.at })
    }.distinct()

    private val opening: List<HonorMessage> = buildList {
        add(honorRead(HonorCommand.BATTERY, 1, 2, 3))
        add(honorRead(HonorCommand.VERSION, 7))
        if (reportOnly) {
            addAll(PROBE)
            return@buildList
        }
        if (product.noiseModes.isNotEmpty()) add(honorRead(HonorCommand.NOISE_READ, 1))
        if (product.mayHaveEq) add(honorRead(HonorCommand.EQ_READ, 1, 1))
        // The older audio plugin shows which strength "intelligent" is using.
        if (product.has("chosen_level")) add(honorRead(HonorCommand.AMBIENT_LEVEL, 1))
        // Seven properties a request keeps each frame below the length that takes two bytes.
        propertyRefs.chunked(PROPERTIES_PER_READ).forEach { add(propertyRead(it)) }
        if (product.has("cmd_double_tap") || product.has("walrus")) add(honorRead(HonorCommand.DOUBLE_TAP_READ, 1, 2, 3))
        if (product.has("cmd_triple_tap")) add(honorRead(HonorCommand.TRIPLE_TAP_READ, 1, 2, 3))
        if (product.has("cmd_hold") || product.has("side_hold") || product.has("walrus")) add(honorRead(HonorCommand.HOLD_READ, 1, 2, 3))
        if (product.has("noise_cycle")) add(honorRead(HonorCommand.HOLD_CYCLE_READ, 1, 2))
        if (product.has("cmd_wear")) add(honorRead(HonorCommand.WEAR_READ, 1))
        if (product.has("cmd_game")) add(honorRead(HonorCommand.GAME_READ, 1))
        if (product.has("ai_awareness")) {
            add(honorRead(HonorCommand.AWARE_READ, 1))
            add(honorRead(HonorCommand.AWARE_TIME_READ, 1))
        }
        if (product.has("milan_pinch")) {
            add(pinchRead(MILAN_TRIPLE))
            add(pinchRead(MILAN_HOLD))
        }
        if (product.has("double_connect")) {
            add(honorRead(HonorCommand.DUAL_READ, 1))
            add(honorRead(HonorCommand.PEER_LIST, 1))
        }
        if (product.has("priority")) add(honorRead(HonorCommand.PRIORITY_READ, 1, 2))
        if (product.has("multi_switch")) add(honorRead(HonorCommand.MULTI_SWITCH_READ, 1))
        if (product.has("find")) add(honorRead(HonorCommand.FIND_STATE, 1, 2))
        case?.let { addAll(it.opening) }
        // The Earbuds 3 Pro answer neither (issue #513), and each wait holds up the reads behind it.
        if (product.has("cmd_voice_wake")) add(honorRead(HonorCommand.VOICE_WAKE_READ, 1))
        if (product.has("cmd_ear_health")) add(honorRead(HonorCommand.EAR_HEALTH_READ, 1))
    }

    override val pacing: Pacing = Pacing(replyMs = 650, gapMs = 35)

    override val state: EarbudState
        get() = EarbudState(values.toMap(), noiseModeValues = product.noiseModes.ifEmpty { null }, fit = fit, fitTest = hasFit)

    override val fitTest: FitTest? get() = if (hasFit) this else null

    override fun start(): List<HonorMessage> = opening

    override fun poll(): List<HonorMessage> = listOf(opening.first())

    override fun bytes(message: HonorMessage): ByteArray = message.bytes()

    override fun answers(sent: HonorMessage, got: Any): Boolean = got is HuaweiPacket && (got.op == sent.op ||
        (sent.op == HonorCommand.BATTERY && got.op == HonorCommand.BATTERY_NOTIFY))

    private val HuaweiPacket.op: Int get() = service shl 8 or command

    private fun isRead(message: HonorMessage): Boolean = opening.any { it.op == message.op && it.payload.contentEquals(message.payload) }

    override fun replyMs(message: HonorMessage): Long = if (isRead(message)) pacing.replyMs else 0

    /* ---- incoming -------------------------------------------------------------------------------------------------------------------------- */

    override fun feed(bytes: ByteArray): Fed {
        val packets = parser.feed(bytes)
        var changed = false
        val now = mutableListOf<ByteArray>()
        for (packet in packets) guarded {
            val op = packet.op
            remember(packet)
            if (case != null && case.wants(op)) {
                val (reply, moved) = case.receive(packet)
                now += reply.map(HonorMessage::bytes)
                if (moved) changed = true
            } else if (receive(packet)) {
                changed = true
            }
        }
        return Fed(changed, packets, now)
    }

    private fun receive(packet: HuaweiPacket): Boolean {
        val fields = packet.fields
        val op = packet.op
        when (op) {
            HonorCommand.BATTERY, HonorCommand.BATTERY_NOTIFY -> return battery(packet)
            HonorCommand.VERSION -> return version(fields)
        }
        if (reportOnly) return false
        return when (op) {
            HonorCommand.NOISE_READ -> noise(fields)
            HonorCommand.PROPERTY_READ -> propertyList(fields)
            HonorCommand.AMBIENT_LEVEL -> fields.byte(1)?.takeIf { it in product.levels }?.let { chosen = it; true } == true
            HonorCommand.PROPERTY_NOTIFY -> propertyNotice(fields)
            HonorCommand.EQ_READ, HonorCommand.EQ_EVENT -> equalizer(fields)
            HonorCommand.DOUBLE_TAP_READ -> fields.takeIf { it.byte(1) != null || it.byte(2) != null }?.let { doubleTap = it; true } == true
            HonorCommand.TRIPLE_TAP_READ -> fields.takeIf { it.byte(1) != null || it.byte(2) != null }?.let { tripleTap = it; true } == true
            HonorCommand.HOLD_READ -> fields.takeIf { it.byte(1) != null || it.byte(2) != null }?.let { hold = it; true } == true
            HonorCommand.HOLD_CYCLE_READ -> fields.byte(1)?.takeIf { it in CYCLES }?.let { cycle = it; true } == true
            HonorCommand.WEAR_READ, HonorCommand.VOICE_WAKE_READ, HonorCommand.EAR_HEALTH_READ, HonorCommand.GAME_READ, HonorCommand.AWARE_READ,
            HonorCommand.MULTI_SWITCH_READ, HonorCommand.DUAL_READ,
            -> toggle(op, fields.byte(1))
            HonorCommand.GAME_EVENT -> toggle(HonorCommand.GAME_READ, fields.byte(1))
            HonorCommand.AWARE_EVENT -> toggle(HonorCommand.AWARE_READ, fields.byte(1))
            HonorCommand.EAR_HEALTH_EVENT -> toggle(HonorCommand.EAR_HEALTH_READ, fields.byte(1))
            HonorCommand.AWARE_TIME_READ, HonorCommand.AWARE_TIME_EVENT -> fields.byte(1)?.takeIf { it in AWARE_TIMES }
                ?.let { toggles[HonorCommand.AWARE_TIME_READ] = it; true } == true
            HonorCommand.PINCH_READ -> pinchReport(fields)
            HonorCommand.PEER_LIST -> peers.receive(fields)
            HonorCommand.PEER_EVENT -> {
                outbox = outbox + opening.filter { it.op == HonorCommand.PEER_LIST }
                false
            }
            HonorCommand.PRIORITY_READ, HonorCommand.PRIORITY_EVENT -> priority(fields)
            HonorCommand.NOISE_EVENT -> {
                outbox = outbox + opening.filter { it.op == HonorCommand.NOISE_READ }
                false
            }
            HonorCommand.FIND_STATE, HonorCommand.FIND_EVENT -> {
                // Tag 1 the left earbud, tag 2 the right; 1 while it rings.
                val left = fields.byte(1)
                val right = fields.byte(2)
                if (left != null && right != null && left in 0..1 && right in 0..1) {
                    ringing[1] = left == 1
                    ringing[2] = right == 1
                    true
                } else false
            }
            HonorCommand.FIT_RESULT -> fields.byte(1)?.let { fitResult(it); true } == true
            else -> false
        }
    }

    private fun battery(packet: HuaweiPacket): Boolean {
        val data = HuaweiBattery.of(packet) ?: return false
        if (data.global == null && data.left == null && data.right == null && data.case == null) return false
        fun show(command: Command, value: Int?) {
            if (value == null) values.remove(command) else values[command] = Value.Number(value)
        }
        if (product.form == Form.EARBUDS && packet.fields.value(2)?.size == 3) {
            show(Command.BATTERY_LEFT, data.left)
            show(Command.BATTERY_RIGHT, data.right)
            show(Command.BATTERY_CASE, data.case)
        } else if (data.global != null && Command.BATTERY_RIGHT !in values) {
            show(Command.BATTERY_LEFT, data.global)
        }
        return true
    }

    private fun version(fields: List<HuaweiTlv>): Boolean {
        val raw = fields.value(7)?.takeIf { it.size <= 40 }?.decodeToString()?.trimEnd('\u0000') ?: return false
        val found = VERSION_NUMBER.find(raw)?.value ?: return false
        values[Command.FIRMWARE_VERSION] = Value.Text(found)
        return true
    }

    /** `2B 2A` tag 1: the strength, then the mode. */
    private fun noise(fields: List<HuaweiTlv>): Boolean {
        val data = fields.value(1)?.takeIf { it.size == 2 } ?: return false
        val mode = data[1].toInt() and 0xff
        if (mode !in product.noiseModes) return false
        values[Command.ANC_MODE] = Value.Number(mode)
        val strength = data[0].toInt() and 0xff
        // Issue #513: while noise control is off the earbuds answer strength 0 regardless of what was last chosen (noise control
        // off has no strength of its own); taking that as the level left the next write to Cancelling always choosing Cozy.
        // With nothing kept from an earlier connection, or in the off mode, a non-zero strength the product has is still a real one.
        if (mode == 1 || (level == null || mode == 0) && strength != 0 && strength in product.levels) level = strength
        return true
    }

    private fun propertyList(fields: List<HuaweiTlv>): Boolean {
        val entries = honorFields(fields.value(1) ?: return false) ?: return false
        var changed = false
        for (entry in entries.filter { it.tag == 2 }) {
            val inner = honorFields(entry.value) ?: continue
            val service = inner.value(3)?.number() ?: continue
            val property = inner.value(4)?.number() ?: continue
            val value = inner.value(5)?.number() ?: continue
            val at = HonorProperty(service, property)
            if (at in propertyRefs) {
                properties[at] = value
                changed = true
            }
        }
        return changed
    }

    private fun propertyNotice(fields: List<HuaweiTlv>): Boolean {
        val at = HonorProperty(fields.value(1)?.number() ?: return false, fields.value(2)?.number() ?: return false)
        val value = fields.value(3)?.number() ?: return false
        if (at !in propertyRefs) return false
        properties[at] = value
        return true
    }

    private fun equalizer(fields: List<HuaweiTlv>): Boolean {
        val current = fields.value(1)?.takeIf { it.size in 1..2 }?.number()
        fields.value(2)?.takeIf { it.isNotEmpty() }?.let { list -> eqListed = list.map { it.toInt() and 0xff } }
        if (current != null) eqNow = current
        return current != null
    }

    private fun toggle(op: Int, value: Int?): Boolean {
        if (value == null || value !in 0..1) return false
        toggles[op] = value
        return true
    }

    private fun pinchReport(fields: List<HuaweiTlv>): Boolean {
        val entry = fields.singleOrNull { it.tag == MILAN_TRIPLE || it.tag == MILAN_HOLD }?.takeIf { it.value.size == 1 } ?: return false
        val value = entry.value[0].toInt() and 0xff
        if (entry.tag == MILAN_TRIPLE && value !in 0..1 || entry.tag == MILAN_HOLD && value !in MILAN_CYCLES) return false
        pinch[entry.tag] = value
        return true
    }

    /** `2B 30` and its notice: tag 1 whether the choice is automatic, tag 2 the preferred device's identifier. */
    private fun priority(fields: List<HuaweiTlv>): Boolean {
        val auto = fields.byte(1)
        val id = fields.value(2)
        if (auto == null && id == null) return false
        priorityAuto = auto?.let { it == 1 } ?: false
        priorityId = id?.copyOf()
        return true
    }

    private fun fitResult(value: Int) {
        if (!fitRunning) return
        when (value) {
            0 -> fitLeft = FitResult.Fit.GOOD
            1 -> fitLeft = FitResult.Fit.NOT_FIT
            2 -> fitRight = FitResult.Fit.GOOD
            3 -> fitRight = FitResult.Fit.NOT_FIT
            // The app ends the check for noise around the earbuds.
            4, 5 -> {
                fitLeft = fitLeft ?: FitResult.Fit.UNKNOWN
                fitRight = fitRight ?: FitResult.Fit.UNKNOWN
            }
            else -> return
        }
        val left = fitLeft ?: return
        val right = fitRight ?: return
        fit = FitResult(left, right)
        fitRunning = false
        fitDone = true
    }

    override fun startFitTest(): List<ByteArray>? = beginFitTest()?.map(HonorMessage::bytes)

    /** The start of the fit test as messages, clearing the last result; null when these earbuds have none. */
    public fun beginFitTest(): List<HonorMessage>? {
        if (!hasFit) return null
        fit = null
        fitLeft = null
        fitRight = null
        fitRunning = true
        return listOf(fitStart)
    }

    override fun takeOutbox(): List<HonorMessage> {
        val end = if (fitDone) listOf(fitEnd) else emptyList()
        fitDone = false
        val out = end + outbox
        outbox = emptyList()
        return out
    }

    override fun takeReadBacks(): List<HonorMessage> = readBacks.also { readBacks = emptyList() }

    /* ---- the report ------------------------------------------------------------------------------------------------------------------------- */

    /** The device report's lines: the command, then tag=bytes of the answer. The paired devices' list, the preferred device and the case's files are left out. */
    public val reportLines: List<String> get() = answered.map { (key, line) -> "$key: $line" }

    private fun remember(packet: HuaweiPacket) {
        val op = packet.op
        if (op in PRIVATE_REPLIES) return
        if (opening.none { it.op == op } && op != HonorCommand.BATTERY_NOTIFY) return
        val text = packet.fields.joinToString(" ") { field ->
            val value = if (op == HonorCommand.VERSION) (if (field.tag == 7) field.value.copyOf(minOf(field.value.size, 24)) else byteArrayOf()) else field.value
            field.tag.toString(16).padStart(2, '0') + "=" + value.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        }
        // The property reads go in several requests: each is kept under the properties it named.
        val key = op.toString(16).padStart(4, '0') + if (op != HonorCommand.PROPERTY_READ) "" else {
            val first = honorFields(packet.fields.value(1) ?: byteArrayOf())?.firstOrNull()?.let { honorFields(it.value) }
            "." + first?.value(3)?.number() + "." + first?.value(4)?.number()
        }
        answered[key] = text
    }

    /* ---- writes ----------------------------------------------------------------------------------------------------------------------------- */

    private fun noiseWrite(mode: Int): HonorMessage = HonorMessage(HonorCommand.NOISE_SET, tlv(1, byteArrayOf(mode.toByte(), (level ?: 0).toByte())))

    override fun set(command: Command, value: Int): List<HonorMessage>? {
        if (command != Command.ANC_MODE || !state.supports(command) || value !in product.noiseModes) return null
        readBacks = opening.filter { it.op == HonorCommand.NOISE_READ }
        return listOf(noiseWrite(value))
    }

    private fun propertyWrite(at: HonorProperty, value: Int): HonorMessage =
        HonorMessage(HonorCommand.PROPERTY_SET, tlv(1, int32(at.service)) + tlv(2, int32(at.property)) + tlv(3, int32(value)))

    private fun readsOf(op: Int): List<HonorMessage> = opening.filter { it.op == op }

    private fun propertyReadOf(at: HonorProperty): List<HonorMessage> = opening.filter { it.op == HonorCommand.PROPERTY_READ && at in propertiesOf(it) }

    private fun propertiesOf(message: HonorMessage): List<HonorProperty> {
        val outer = honorFields(message.payload)?.value(1) ?: return emptyList()
        return honorFields(outer).orEmpty().mapNotNull { entry ->
            val inner = honorFields(entry.value) ?: return@mapNotNull null
            HonorProperty(inner.value(3)?.number() ?: return@mapNotNull null, inner.value(4)?.number() ?: return@mapNotNull null)
        }
    }

    private fun single(op: Int, value: Int): List<HonorMessage> {
        readBacks = readsOf(op)
        return listOf(honorWrite(SET_OF.getValue(op), 1 to value))
    }

    override fun change(change: SettingChange): List<HonorMessage>? {
        val key = change.key
        if (case != null && case.owns(key)) return case.change(change)?.also { readBacks = case.readBacks() }
        // Only what is on screen can be changed.
        val row = groups.asSequence().flatMap { it.settings.asSequence() }.firstOrNull { it.key == key } ?: return null
        return when (change) {
            is SettingChange.Press -> ring(key)
            is SettingChange.Toggle -> toggleChange(key, change.on, row as? Setting.Toggle ?: return null)
            is SettingChange.Choice -> choose(key, change.option, row as? Setting.Choice ?: return null)
            is SettingChange.Level -> null
            is SettingChange.Remove, is SettingChange.Preset -> null
        }
    }

    private fun ring(key: String): List<HonorMessage>? {
        val side = when (key) { "hn_ring_left" -> 1; "hn_ring_right" -> 2; else -> return null }
        val on = ringing[side] ?: return null
        readBacks = readsOf(HonorCommand.FIND_STATE)
        return listOf(honorWrite(HonorCommand.FIND, 1 to side, 2 to if (on) 0 else 1))
    }

    private fun toggleChange(key: String, on: Boolean, row: Setting.Toggle): List<HonorMessage>? {
        if (!row.enabled || row.blocked) return null
        val value = if (on) 1 else 0
        product.switches[key]?.let { at ->
            readBacks = propertyReadOf(at)
            return listOf(propertyWrite(at, value))
        }
        val op = TOGGLE_ROWS.entries.firstOrNull { it.value == key }?.key ?: return null
        return single(op, value)
    }

    private fun choose(key: String, option: String, row: Setting.Choice): List<HonorMessage>? {
        if (option !in row.options) return null
        val mode = state.number(Command.ANC_MODE)
        if (key == STRENGTH && mode == 1) {
            val value = product.levels.entries.firstOrNull { it.value == option }?.key ?: return null
            readBacks = readsOf(HonorCommand.NOISE_READ)
            return listOf(HonorMessage(HonorCommand.NOISE_SET, tlv(1, byteArrayOf(1, value.toByte()))))
        }
        product.awareness?.takeIf { key == AWARENESS && mode == 2 }?.let { gesture ->
            val value = gesture.options.entries.firstOrNull { it.value == option }?.key ?: return null
            readBacks = propertyReadOf(gesture.at)
            return listOf(propertyWrite(gesture.at, value))
        }
        product.gestures.firstOrNull { it.key == key }?.let { gesture ->
            val value = gesture.options.entries.firstOrNull { it.value == option }?.key ?: return null
            readBacks = propertyReadOf(gesture.at)
            return listOf(propertyWrite(gesture.at, value))
        }
        when (key) {
            AWARE_TIME -> {
                val value = AWARE_TIMES.entries.firstOrNull { it.value == option }?.key ?: return null
                readBacks = readsOf(HonorCommand.AWARE_TIME_READ)
                return listOf(honorWrite(HonorCommand.AWARE_TIME_SET, 1 to value))
            }
            TAP_LEFT, TAP_RIGHT -> {
                val value = codeOf(COMMAND_WORDS, option, doubleTap?.value(3)) ?: return null
                readBacks = readsOf(HonorCommand.DOUBLE_TAP_READ)
                // The walrus products and the others write one side at a time.
                return listOf(honorWrite(HonorCommand.DOUBLE_TAP_SET, (if (key == TAP_LEFT) 1 else 2) to value))
            }
            TRIPLE -> {
                val value = codeOf(COMMAND_WORDS, option, tripleTap?.value(3)) ?: return null
                readBacks = readsOf(HonorCommand.TRIPLE_TAP_READ)
                return listOf(honorWrite(HonorCommand.TRIPLE_TAP_SET, 1 to value, 2 to value))
            }
            HOLD -> {
                readBacks = readsOf(HonorCommand.HOLD_READ)
                if (product.has("walrus")) {
                    val value = codeOf(WALRUS_HOLD_WORDS, option, hold?.value(3)) ?: return null
                    return listOf(honorWrite(HonorCommand.HOLD_SET, 2 to value))
                }
                val value = HOLD_WORDS.entries.firstOrNull { it.value == option }?.key ?: return null
                // The app writes the choice and FF for the other side.
                return listOf(honorWrite(HonorCommand.HOLD_SET, 1 to value, 2 to 0xff))
            }
            HOLD_LEFT, HOLD_RIGHT -> {
                val value = codeOf(COMMAND_WORDS, option, hold?.value(3)) ?: return null
                val left = if (key == HOLD_LEFT) value else hold?.byte(1) ?: return null
                val right = if (key == HOLD_RIGHT) value else hold?.byte(2) ?: return null
                readBacks = readsOf(HonorCommand.HOLD_READ)
                return listOf(honorWrite(HonorCommand.HOLD_SET, 1 to left, 2 to right))
            }
            CYCLE -> {
                val value = CYCLES.entries.firstOrNull { it.value == option }?.key ?: return null
                readBacks = readsOf(HonorCommand.HOLD_CYCLE_READ)
                return listOf(honorWrite(HonorCommand.HOLD_CYCLE_SET, 1 to value, 2 to value))
            }
            PINCH_TRIPLE -> {
                val value = MILAN_TRIPLES.entries.firstOrNull { it.value == option }?.key ?: return null
                readBacks = listOf(pinchRead(MILAN_TRIPLE))
                return listOf(pinchWrite(MILAN_TRIPLE, value))
            }
            PINCH_CYCLE -> {
                val value = MILAN_CYCLES.entries.firstOrNull { it.value == option }?.key ?: return null
                readBacks = listOf(pinchRead(MILAN_HOLD))
                return listOf(pinchWrite(MILAN_HOLD, value))
            }
            PRIORITY -> {
                readBacks = readsOf(HonorCommand.PRIORITY_READ)
                if (option == AUTO) return listOf(honorWrite(HonorCommand.PRIORITY_SET, 1 to 1))
                val id = peers.idOf(option) ?: return null
                return listOf(HonorMessage(HonorCommand.PRIORITY_SET, tlv(1, 0) + tlv(2, id)))
            }
            else -> {
                val write = peers.change(key, option) ?: return null
                readBacks = readsOf(HonorCommand.PEER_LIST)
                return listOf(write)
            }
        }
    }

    private fun codeOf(words: Map<Int, String>, option: String, offered: ByteArray?): Int? =
        offered?.map { it.toInt() and 0xff }?.firstOrNull { words[it] == option }

    /* ---- the rows --------------------------------------------------------------------------------------------------------------------------- */

    /** A choice the earbuds list the values of (`tag 3`), for the value they report now; hidden until they have, or when they offer nothing but "no action". */
    private fun listed(key: String, report: List<HuaweiTlv>?, tag: Int, words: Map<Int, String>): Setting.Choice? {
        val offered = report?.value(3)?.map { it.toInt() and 0xff }?.filter { it in words } ?: return null
        val value = report.byte(tag) ?: return null
        val options = offered.map { words.getValue(it) }.distinct()
        if (options.all { it == NONE }) return null
        return Setting.Choice(key, words[value]?.takeIf { it in options }, options)
    }

    private fun propertyChoice(key: String, gesture: HonorGesture): Setting.Choice? {
        val value = properties[gesture.at] ?: return null
        val options = gesture.options.values.distinct()
        return Setting.Choice(key, gesture.options[value], options)
    }

    private fun commandToggle(op: Int): Setting.Toggle? = toggles[op]?.let { Setting.Toggle(TOGGLE_ROWS.getValue(op), it == 1) }

    override val groups: List<SettingGroup>
        get() {
            if (reportOnly) return emptyList()
            val out = mutableListOf<SettingGroup>()
            fun group(name: String, tab: SettingTab, rows: List<Setting>) {
                if (rows.isNotEmpty()) out.add(SettingGroup(name, tab, rows))
            }
            val mode = state.number(Command.ANC_MODE)
            group("noise", SettingTab.HOME, buildList {
                val strength = level
                if (mode == 1 && strength != null && product.levels.isNotEmpty()) {
                    add(Setting.Choice(STRENGTH, product.levels[strength], product.levels.values.distinct()))
                }
                if (mode == 1 && strength == INTELLIGENT) chosen?.let { add(Setting.Information("hn_strength_now", product.levels.getValue(it))) }
                if (mode == 2) product.awareness?.let { propertyChoice(AWARENESS, it)?.let(::add) }
                commandToggle(HonorCommand.AWARE_READ)?.let(::add)
                val time = toggles[HonorCommand.AWARE_TIME_READ]
                if (time != null && toggles[HonorCommand.AWARE_READ] == 1) add(Setting.Choice(AWARE_TIME, AWARE_TIMES[time], AWARE_TIMES.values.toList()))
            })

            val on = product.switches.filterValues { properties[it] != null }
            val blocked = product.mutex.filterKeys { key -> on[key]?.let { properties[it] == 1 } == true }.values.flatten().toSet()
            group("other", SettingTab.HOME, buildList {
                for ((key, at) in on) add(Setting.Toggle(key, properties[at] == 1, enabled = key !in blocked || properties[at] == 1))
                for (op in listOf(HonorCommand.WEAR_READ, HonorCommand.VOICE_WAKE_READ, HonorCommand.EAR_HEALTH_READ, HonorCommand.GAME_READ)) {
                    commandToggle(op)?.let(::add)
                }
            })

            group("touch", SettingTab.CONTROLS, buildList {
                for (gesture in product.gestures) propertyChoice(gesture.key, gesture)?.let(::add)
                listed(TAP_LEFT, doubleTap, 1, COMMAND_WORDS)?.let(::add)
                listed(TAP_RIGHT, doubleTap, 2, COMMAND_WORDS)?.let(::add)
                listed(TRIPLE, tripleTap, 1, COMMAND_WORDS)?.let(::add)
                if (product.has("side_hold")) {
                    listed(HOLD_LEFT, hold, 1, COMMAND_WORDS)?.let(::add)
                    listed(HOLD_RIGHT, hold, 2, COMMAND_WORDS)?.let(::add)
                } else if (product.has("walrus")) {
                    listed(HOLD, hold, 2, WALRUS_HOLD_WORDS)?.let(::add)
                } else if (product.has("cmd_hold")) {
                    val report = hold
                    if (report != null) {
                        val value = if (report.byte(1) == 10 || report.byte(2) == 10) 10 else 255
                        add(Setting.Choice(HOLD, HOLD_WORDS.getValue(value), HOLD_WORDS.values.toList()))
                    }
                }
                cycle?.takeIf { product.noiseModes.size == 3 }?.let { add(Setting.Choice(CYCLE, CYCLES[it], CYCLES.values.toList())) }
                pinch[MILAN_TRIPLE]?.let { add(Setting.Choice(PINCH_TRIPLE, MILAN_TRIPLES[it], MILAN_TRIPLES.values.toList())) }
                pinch[MILAN_HOLD]?.let { add(Setting.Choice(PINCH_CYCLE, MILAN_CYCLES[it], MILAN_CYCLES.values.toList())) }
            })

            group("hn_peers", SettingTab.DEVICE, buildList {
                commandToggle(HonorCommand.DUAL_READ)?.let(::add)
                commandToggle(HonorCommand.MULTI_SWITCH_READ)?.let(::add)
                priorityRow()?.let(::add)
                addAll(peers.rows(autoConnect = product.has("multi_switch")))
            })

            group("hn_find", SettingTab.DEVICE, listOfNotNull(
                ringing[1]?.let { Setting.Action("hn_ring_left", it) },
                ringing[2]?.let { Setting.Action("hn_ring_right", it) },
            ))
            case?.rows()?.let { group("hn_case", SettingTab.DEVICE, it) }
            return out
        }

    private fun priorityRow(): Setting.Choice? {
        val auto = priorityAuto ?: return null
        val names = peers.names()
        if (names.isEmpty()) return null
        val current = if (auto) AUTO else priorityId?.let(peers::nameOf)
        return Setting.Choice(PRIORITY, current, listOf(AUTO) + names)
    }

    /* ---- what may be sent -------------------------------------------------------------------------------------------------------------------- */

    override fun allowed(message: HonorMessage): Boolean {
        if (message.op in HonorNever.ALL || (message.op shr 8) in HonorNeverservice.ALL) return false
        if (isRead(message)) return true
        if (reportOnly) return false
        if (case != null && case.allows(message)) return true
        val fields = message.fields() ?: return false
        val tags = fields.map(HuaweiTlv::tag)
        fun only(vararg expected: Int): Boolean = tags == expected.toList()
        val first = fields.byte(1)
        return when (message.op) {
            HonorCommand.NOISE_SET -> {
                val data = fields.value(1)
                only(1) && data?.size == 2 && (data[0].toInt() and 0xff) in product.noiseModes &&
                    ((data[1].toInt() and 0xff) == (level ?: 0) || (data[0].toInt() == 1 && (data[1].toInt() and 0xff) in product.levels))
            }
            HonorCommand.PROPERTY_SET -> {
                if (!only(1, 2, 3)) return false
                val at = HonorProperty(fields.value(1)?.number() ?: return false, fields.value(2)?.number() ?: return false)
                val value = fields.value(3)?.number() ?: return false
                (at in product.switches.values && at in properties && value in 0..1) ||
                    (product.gestures + listOfNotNull(product.awareness)).any { it.at == at && at in properties && value in it.options }
            }
            HonorCommand.EQ_SET -> only(1) && first != null && first in offeredEq
            HonorCommand.FIT_SET -> hasFit && (only(1) || only(3)) && fields[0].value.isEmpty()
            HonorCommand.FIND -> only(1, 2) && first in 1..2 && fields.byte(2) in 0..1 && ringing[first] != null
            HonorCommand.DOUBLE_TAP_SET -> doubleTap != null && (only(1) || only(2)) && fields[0].value.size == 1 &&
                (fields[0].value[0].toInt() and 0xff) in offeredBy(doubleTap, COMMAND_WORDS)
            HonorCommand.TRIPLE_TAP_SET -> tripleTap != null && only(1, 2) && first == fields.byte(2) && first in offeredBy(tripleTap, COMMAND_WORDS)
            HonorCommand.HOLD_SET -> hold != null && when {
                product.has("walrus") -> only(2) && fields.byte(2) in offeredBy(hold, WALRUS_HOLD_WORDS)
                product.has("side_hold") -> only(1, 2) && first in offeredBy(hold, COMMAND_WORDS) + listOfNotNull(hold?.byte(1)) &&
                    fields.byte(2) in offeredBy(hold, COMMAND_WORDS) + listOfNotNull(hold?.byte(2))
                else -> only(1, 2) && first in HOLD_WORDS && fields.byte(2) == 0xff
            }
            HonorCommand.HOLD_CYCLE_SET -> cycle != null && only(1, 2) && first == fields.byte(2) && first in CYCLES
            HonorCommand.AWARE_TIME_SET -> only(1) && first in AWARE_TIMES && HonorCommand.AWARE_TIME_READ in toggles
            HonorCommand.PINCH_SET -> fields.size == 1 && fields[0].value.size == 1 && fields[0].tag in pinch &&
                (fields[0].value[0].toInt() and 0xff) in (if (fields[0].tag == MILAN_TRIPLE) MILAN_TRIPLES else MILAN_CYCLES)
            HonorCommand.PRIORITY_SET -> priorityAuto != null && (only(1) && first == 1 || only(1, 2) && first == 0 && peers.knows(fields.value(2)))
            HonorCommand.PEER_EXECUTE, HonorCommand.PEER_AUTO_CONNECT -> peers.allows(message)
            else -> {
                val read = SET_OF.entries.firstOrNull { it.value == message.op }?.key
                read != null && read in toggles && only(1) && first in 0..1
            }
        }
    }

    private fun offeredBy(report: List<HuaweiTlv>?, words: Map<Int, String>): List<Int> =
        report?.value(3)?.map { it.toInt() and 0xff }?.filter { it in words }.orEmpty()

    /* ---- the equalizer ----------------------------------------------------------------------------------------------------------------------- */

    /** The sounds the earbuds can be set to: those their answer lists, else the product's own. */
    private val offeredEq: Map<Int, String>
        get() = if (reportOnly || eqNow == null) emptyMap() else eqListed?.let { list -> product.eq.filterKeys { it in list } } ?: product.eq

    override val eq: Any? get() = listOf(eqPresetNames, eqReport)
    override val eqBandsHz: List<Int> get() = emptyList()
    override val eqRangeDb: Int = 0
    override val eqPresetNames: List<String> get() = offeredEq.values.toList()
    override val eqReport: BandEqReport? get() = eqNow?.let { offeredEq[it] }?.let { BandEqReport(it, null) }

    override fun eqPresetFrames(name: String): List<ByteArray>? =
        offeredEq.entries.firstOrNull { it.value == name }?.key?.let { listOf(honorWrite(HonorCommand.EQ_SET, 1 to it).bytes()) }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = null

    /** The equalizer write [bytes] is, or null. */
    public fun eqWrite(bytes: ByteArray): HonorMessage? {
        val packet = HuaweiParser(longLengths = true).feed(bytes).singleOrNull() ?: return null
        val value = packet.fields.byte(1) ?: return null
        return honorWrite(HonorCommand.EQ_SET, 1 to value).takeIf { packet.op == HonorCommand.EQ_SET && allowed(it) }
    }

    public fun eqReadBack(): List<HonorMessage> = readsOf(HonorCommand.EQ_READ)

    private companion object {
        const val STRENGTH = "noise_strength"
        const val AWARENESS = "transparency_mode"
        const val AWARE_TIME = "hn_awareness_time"
        const val TAP_LEFT = "hn_tap2_left"
        const val TAP_RIGHT = "hn_tap2_right"
        const val TRIPLE = "hn_tap3"
        const val HOLD = "hn_hold"
        const val HOLD_LEFT = "hn_hold_left"
        const val HOLD_RIGHT = "hn_hold_right"
        const val CYCLE = "hn_noise_cycle"
        const val PINCH_TRIPLE = "hn_pinch3"
        const val PINCH_CYCLE = "hn_pinch_cycle"
        const val PRIORITY = "hn_priority"
        const val AUTO = "hn_auto"
        const val NONE = "hn_opt_none"
        const val PROPERTIES_PER_READ = 7
        const val INTELLIGENT = 3

        /** The Milan (Earbuds X3) pinch functions, `C2 01` / `C2 02`: tag 7 the triple pinch, tag 8 the noise modes a long pinch goes through. */
        const val MILAN_TRIPLE = 7
        const val MILAN_HOLD = 8

        val MILAN_TRIPLES = mapOf(1 to "hn_opt_assistant", 0 to "hn_opt_none")
        val MILAN_CYCLES = mapOf(16 to "hn_cycle_all", 17 to "hn_cycle_anc_off", 18 to "hn_cycle_anc_aware", 19 to "hn_cycle_off_aware")

        /** `2B 18`'s values, as the app's three tick boxes combine (noise cancelling, off, awareness). */
        val CYCLES = mapOf(1 to "hn_cycle_anc_off", 2 to "hn_cycle_all", 3 to "hn_cycle_anc_aware", 4 to "hn_cycle_off_aware")

        /** What the codes of the gesture commands mean (`getClickString`); a code without a word is left out of the choices. */
        val COMMAND_WORDS = mapOf(
            0 to "hn_opt_assistant", 1 to "hn_opt_play_pause", 2 to "hn_opt_next", 3 to "hn_opt_noise", 4 to "hn_opt_next",
            7 to "hn_opt_previous", 10 to "hn_opt_noise", 11 to "hn_opt_volume_up", 12 to "hn_opt_volume_down", 0xff to "hn_opt_none",
        )
        val HOLD_WORDS = mapOf(10 to "hn_opt_noise", 0xff to "hn_opt_none")

        /** The walrus products' press and hold (HUAWEI AI Life, docs/huawei/PROTOCOL.md section 8). */
        val WALRUS_HOLD_WORDS = mapOf(3 to "hn_cycle_anc_off", 5 to "hn_cycle_all", 6 to "hn_cycle_anc_aware", 9 to "hn_cycle_off_aware", 0xff to "hn_opt_none")

        val AWARE_TIMES = mapOf(5 to "hn_s5", 10 to "hn_s10", 30 to "hn_s30")

        /** The command switches by the read that reports them. */
        val TOGGLE_ROWS = mapOf(
            HonorCommand.WEAR_READ to "hn_wear", HonorCommand.VOICE_WAKE_READ to "hn_voice_wake", HonorCommand.EAR_HEALTH_READ to "hn_ear_health",
            HonorCommand.GAME_READ to "hn_game_mode", HonorCommand.AWARE_READ to "hn_awareness", HonorCommand.DUAL_READ to "hn_dual",
            HonorCommand.MULTI_SWITCH_READ to "hn_multi_switch",
        )
        val SET_OF = mapOf(
            HonorCommand.WEAR_READ to HonorCommand.WEAR_SET, HonorCommand.VOICE_WAKE_READ to HonorCommand.VOICE_WAKE_SET,
            HonorCommand.EAR_HEALTH_READ to HonorCommand.EAR_HEALTH_SET, HonorCommand.GAME_READ to HonorCommand.GAME_SET,
            HonorCommand.AWARE_READ to HonorCommand.AWARE_SET, HonorCommand.DUAL_READ to HonorCommand.DUAL_SET,
            HonorCommand.MULTI_SWITCH_READ to HonorCommand.MULTI_SWITCH_SET,
        )

        /** The replies that name other devices or the user's own files. */
        val PRIVATE_REPLIES = setOf(HonorCommand.PEER_LIST, HonorCommand.PRIORITY_READ, HonorCommand.PRIORITY_EVENT, HonorCommand.MUSIC_LIST,
            HonorCommand.CASE_WALLPAPER_READ)

        val VERSION_NUMBER = Regex("(?<![0-9.])[vV]?[0-9]{1,4}(?:\\.[0-9]{1,4}){1,4}(?![.0-9])")

        val fitStart = honorRead(HonorCommand.FIT_SET, 1)
        val fitEnd = honorRead(HonorCommand.FIT_SET, 3)

        fun pinchRead(function: Int): HonorMessage = honorRead(HonorCommand.PINCH_READ, function)
        fun pinchWrite(function: Int, value: Int): HonorMessage = honorWrite(HonorCommand.PINCH_SET, function to value)

        /** `01 3A`: tag 1 holds a tag 2 for each property: tag 3 the service, tag 4 the property (four bytes each) and tag 5 empty. */
        fun propertyRead(refs: List<HonorProperty>): HonorMessage = HonorMessage(HonorCommand.PROPERTY_READ,
            tlv(1, refs.fold(byteArrayOf()) { bytes, at -> bytes + tlv(2, tlv(3, int32(at.service)) + tlv(4, int32(at.property)) + tlv(5)) }))

        /** A catalogue name the table lacks is asked these reads only, for its report: nothing is shown or written. */
        val PROBE: List<HonorMessage> = listOf(
            honorRead(HonorCommand.NOISE_READ, 1), honorRead(HonorCommand.EQ_READ, 1, 1), honorRead(HonorCommand.DOUBLE_TAP_READ, 1, 2, 3),
            honorRead(HonorCommand.TRIPLE_TAP_READ, 1, 2, 3), honorRead(HonorCommand.HOLD_READ, 1, 2, 3), honorRead(HonorCommand.HOLD_CYCLE_READ, 1, 2),
            honorRead(HonorCommand.WEAR_READ, 1), honorRead(HonorCommand.DUAL_READ, 1), honorRead(HonorCommand.GAME_READ, 1),
        )
    }
}
