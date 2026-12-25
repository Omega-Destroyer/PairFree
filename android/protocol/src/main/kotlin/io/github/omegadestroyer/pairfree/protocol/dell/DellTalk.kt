package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaNvJob
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.JblWallClock
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser

private const val WEAR_READ = 0x0021
private const val WEAR_WRITE = 0x0020
private const val QUICK_PAUSE_KEY = "dell_quick_pause"
private const val QUICK_SENSITIVITY_KEY = "dell_quick_pause_sensitivity"
private const val QUICK_NORMAL = 0x10
private const val QUICK_HIGH = 0x20
private const val QUICK_MASK = 0x30
private const val TIMER_READ = 0x002b
private const val TIMER_WRITE = 0x002a
private const val NOTIFICATION = 0x0090
private const val FIND_SOUND = 0x002e
private val FIND_START = RacePacket.of(FIND_SOUND, 0, 1)
private val FIND_STOP = RacePacket.of(FIND_SOUND, 0, 0)
private const val FIND_KEY = "dell_find_sound"
private val TIMER_MINUTES = listOf(0, 15, 30, 60, 120, 240, 360, 480)
private val WEAR_BITS = linkedMapOf(
    "dell_wear_detection" to 0,
    "dell_wear_pause" to 1,
    "dell_wear_mute" to 2,
    "dell_wear_sensitivity" to 3,
)
private val NOISE_READ = RacePacket.mmiGet(JblRace.MMI_ANC)
private val GAIN_READ = RacePacket.mmiGet(7)
private const val SIDE_LEVEL = 6
private const val SIDE_ENABLED = 7
private const val LE_HOSTS = 0x0cc5
private const val CLASSIC_HOSTS = 0x0cc6
private val HOST_READS = listOf(RacePacket.of(LE_HOSTS), RacePacket.of(CLASSIC_HOSTS))

/** The byte-valued MMI controls reached by Dell Audio's Flutter bridge. */
private enum class DellToggle(val key: String, val read: Int, val write: Int, val tab: SettingTab) {
    BUSY("dell_busy_light", 0x0023, 0x0022, SettingTab.DEVICE),
    VOICE("voice_guidance", 0x0025, 0x0024, SettingTab.DEVICE),
    ANSWER("dell_answer_call", 0x0029, 0x0028, SettingTab.CONTROLS),
    MIC("dell_mic_noise", 0x0eff, 0x0e0d, SettingTab.SOUND),
    INCOMING("dell_incoming_audio", 0x0044, 0x0043, SettingTab.SOUND),
}

public class DellTalk(private val product: DellProduct, private val clock: () -> JblWallClock? = { null }) : SessionTalk<RacePacket>() {
    private val parser = RaceParser()
    private val toggles = mutableMapOf<DellToggle, Boolean>()
    private val readBacks = mutableListOf<RacePacket>()
    private var wear: Int? = null
    private var sideOn: Boolean? = null
    private var sideLevel: Int? = null
    private val isEarbud = product.form == Form.EARBUDS
    private val gestures = DellGestures()
    private val equalizer = DellEq(isEarbud, hiRes = product == DellProduct.WL727)

    public val bandEq: BandEq get() = equalizer
    override val eq: Any? get() = equalizer.eqReport
    private var timer: Int? = null
    private var gain: Int? = null
    private var noise: Int? = null
    private var customNoise: DellNoise? = null
    private var customTransparency: Int? = null
    private var agentSide: Int? = null
    private var caseFirmware: String? = null
    private var caseCharging: Boolean? = null
    private var finding = false
    private val hosts = mutableMapOf<Int, List<String>>()
    private var noiseSave: DellNoiseSave? = null
    private var noiseSaveNext: RacePacket? = null
    private val noiseAnswers = linkedMapOf<String, String>()

    /** What the earbuds answered about noise control, for the device report: no names or addresses are in these. */
    public val noiseReport: List<String>
        get() {
            val path = when {
                customNoise != null -> "custom command 0045/0046"
                product.hasCustomAnc -> "custom command 0045/0046, not answered"
                equalizer.supportsNoiseWrites -> "standard command 0E06"
                else -> "standard command 0E06, chip not recognised"
            }
            return listOf("Noise path:      $path") + noiseAnswers.map { (what, hex) -> "  $what: $hex" }
        }
    private var sentFind: RacePacket? = null
    private val canFind: Boolean get() = product.hasFindSound && state.firmware != null
    private val roleLevels = mutableMapOf<Int, Int>()

    override var state: EarbudState = EarbudState()
        private set

    override val pacing: Pacing = Pacing(replyMs = 550, gapMs = 70)

    override val groups: List<SettingGroup>
        get() = SettingTab.entries.mapNotNull { tab ->
            val rows = buildList {
                for ((toggle, on) in toggles) if (toggle.tab == tab) add(Setting.Toggle(toggle.key, on))
                if (tab == SettingTab.CONTROLS) {
                    wear?.let { value ->
                        for ((key, bit) in WEAR_BITS) add(Setting.Toggle(key, value and (1 shl bit) != 0, bit == 0 || value and 1 != 0))
                        if (isEarbud) add(Setting.Toggle("dell_earbud_answer", value and 0x40 != 0, value and 1 != 0))
                        if (product == DellProduct.WL7024) {
                            val quickMode = value and QUICK_MASK
                            val enabled = value and 1 != 0
                            add(Setting.Toggle(QUICK_PAUSE_KEY, quickMode != 0, enabled))
                            if (quickMode != 0) add(Setting.Toggle(QUICK_SENSITIVITY_KEY, quickMode == QUICK_HIGH, enabled))
                        }
                    }
                    addAll(gestures.rows)
                }
                if (tab == SettingTab.DEVICE) {
                    caseFirmware?.let { add(Setting.Information("dell_case_firmware", it)) }
                    caseCharging?.let { add(Setting.Information("dell_case_charging", if (it) "charging" else "idle")) }
                    timer?.let { raw ->
                        val minutes = if (raw and 1 != 0) raw shr 2 else 0
                        add(Setting.Choice("dell_auto_off", minutes.toString(), TIMER_MINUTES.map(Int::toString)))
                    }
                    if (canFind) add(Setting.Action(FIND_KEY, finding))
                    val connected = (hosts[LE_HOSTS].orEmpty() + hosts[CLASSIC_HOSTS].orEmpty()).distinct()
                    if (connected.isNotEmpty()) add(Setting.Information("dell_connected", connected.joinToString()))
                }
                if (tab == SettingTab.HOME && product.hasAdaptiveAnc) {
                    val custom = customNoise
                    if (custom?.mode == 1) add(Setting.Toggle("dell_adaptive_anc", custom.adaptive))
                    if (custom?.mode == DellNoise.CONVERSATION_FOCUS) {
                        add(Setting.Information("dell_conversation_focus", "active"))
                    }
                }
                if (tab == SettingTab.HOME && state.number(Command.ANC_MODE) == 2) {
                    if (product.hasCustomAnc) {
                        val custom = customNoise
                        val level = customTransparency ?: if (custom?.mode == 2) custom.level else null
                        level?.let { add(Setting.Level("dell_transparency_level", it + 1, 1, 5)) }
                    } else {
                        gain?.let { add(Setting.Level("dell_transparency_level", it, 0, 20)) }
                    }
                }
                if (tab == SettingTab.SOUND) {
                    val enabled = sideOn
                    val level = sideLevel
                    if (enabled != null && level != null) {
                        add(Setting.Toggle("dell_sidetone", enabled, state.number(Command.ANC_MODE) != 2))
                        add(Setting.Level("dell_sidetone_level", level, 0, 5, enabled && state.number(Command.ANC_MODE) != 2))
                    }
                    if (bandEq.eqBandsHz.isNotEmpty()) {
                        add(Setting.Information("dell_eq_custom", "preview"))
                    }
                    equalizer.saveSlot?.let {
                        add(Setting.Information("dell_eq_save_slot", it))
                        add(Setting.Action(if (equalizer.createsSlot) "dell_create_eq" else "dell_save_eq"))
                    }
                    equalizer.saveStatus?.let { add(Setting.Information("dell_eq_save_status", it)) }
                }
            }
            rows.takeIf { it.isNotEmpty() }?.let { SettingGroup("dell_settings", tab, it) }
        }

    override fun start(): List<RacePacket> = buildList {
        addAll(poll())
        add(RacePacket.of(JblRace.FIRMWARE, 0))
        add(RacePacket.of(TIMER_READ))
        add(DellEq.CHIP_READ)
        if (isEarbud) {
            add(DellCase.versionRead)
            clock()?.let { add(DellCase.clock(it)) }
            add(RacePacket.of(DellGestures.READ))
        }
        if (product.hasCustomAnc) add(DellNoise.read)
        addAll(HOST_READS)
        if (product.hasNoise) {
            add(NOISE_READ)
            add(GAIN_READ)
        }
        for (toggle in DellToggle.entries) {
            if (toggle in listOf(DellToggle.BUSY, DellToggle.ANSWER) && product.form != Form.HEADPHONES) continue
            add(RacePacket.of(toggle.read))
        }
        if (product.form != Form.SPEAKER) {
            add(RacePacket.of(WEAR_READ))
            add(RacePacket.configGet(SIDE_ENABLED))
            add(RacePacket.configGet(SIDE_LEVEL))
        }
    }

    override fun poll(): List<RacePacket> = buildList {
        if (isEarbud) add(RacePacket.of(JblRace.AGENT_CHANNEL))
        add(RacePacket.of(JblRace.BATTERY, 0))
        if (isEarbud) {
            add(RacePacket.of(JblRace.BATTERY, 1))
            add(RacePacket.of(DellCase.BATTERY))
        }
        addAll(HOST_READS)
        // A tap on the earbuds changes the mode too.
        if (product.hasCustomAnc) add(DellNoise.read)
    }

    override fun allowed(message: RacePacket): Boolean {
        if (message.type != JblRace.TYPE_COMMAND) return false
        if (message in start() || equalizer.allowed(message) || message == noiseSave?.pending) return true
        val direct = DellToggle.entries.firstOrNull { it.write == message.id }
        if (direct != null) return direct in toggles && message.payload.size == 1 && message.payload.u8(0) in 0..1
        return when (message.id) {
            WEAR_WRITE -> wear?.let { before ->
                val changed = before xor message.payload.u16(0)
                message.payload.size == 2 &&
                    (changed and (if (isEarbud) 0xffb0 else 0xfff0) == 0 ||
                        listOf(0, QUICK_NORMAL, QUICK_HIGH).any { quickPauseWrite(before, it) == message })
            } == true
            DellCase.CLOCK -> isEarbud && message.payload.size == 8 && message.payload.u8(7) == 0
            DellGestures.WRITE -> isEarbud && gestures.allowed(message)
            FIND_SOUND -> canFind && (message == FIND_START || message == FIND_STOP)
            TIMER_WRITE -> timer != null && message.payload.size == 2 && timerMinutes(message.payload.u16(0)) != null
            DellNoise.WRITE -> if (!product.hasCustomAnc || (customNoise == null && !state.supports(Command.ANC_MODE))) {
                false
            } else {
                val adaptive = customNoise?.adaptive == true
                message == DellNoise.write(0, 0, adaptive) ||
                    (0..4).any { DellNoise.write(2, it, adaptive) == message } ||
                    message == DellNoise.write(1, 0, adaptive) ||
                    (product.hasAdaptiveAnc && customNoise?.mode == 1 && message == DellNoise.write(1, 0, !adaptive))
            }
            JblRace.ANC -> !product.hasCustomAnc && equalizer.supportsNoiseWrites && state.supports(Command.ANC_MODE) &&
                ((0..2).any { noiseWrite(it) == message } || (0..20).any { gainWrite(it) == message })
            JblRace.CONFIG_SET -> sideOn != null && sideLevel != null && when (message.module) {
                SIDE_ENABLED -> message.payload.size == 3 && message.payload.u8(2) in 0..1
                SIDE_LEVEL -> message.payload.size == 4 && message.payload.u16(2) in 0..5
                else -> false
            }
            else -> false
        }
    }

    override fun bytes(message: RacePacket): ByteArray {
        if (message.id == FIND_SOUND) sentFind = message
        noiseSave?.sent(message)
        equalizer.sending(message)
        return message.bytes()
    }

    public fun isEqWrite(packet: RacePacket): Boolean = equalizer.isWrite(packet)

    public fun eqReadBack(packets: List<RacePacket>): List<RacePacket> =
        if (packets.any { it.id == JblRace.MMI_SET }) listOf(DellEq.GROUP_READ) else emptyList()

    override fun takeOutbox(): List<RacePacket> =
        listOfNotNull(equalizer.takeNext(), noiseSaveNext.also { noiseSaveNext = null })

    override fun unanswered(sent: RacePacket): Boolean {
        if (sent == sentFind) sentFind = null
        if (noiseSave?.timeout(sent) == true) {
            noiseSave = null
            return false
        }
        return equalizer.timeout(sent)
    }

    override fun replyMs(message: RacePacket): Long =
        if (message.id in setOf(JblRace.PEQ_REALTIME, JblRace.NV_READ, JblRace.NV_WRITE, JblRace.PEQ_SAVE_STATUS, JblRace.RELAY, AirohaNvJob.NV_RESERVE))
            3000 else pacing.replyMs

    override fun answers(sent: RacePacket, got: Any): Boolean {
        val reply = got as? RacePacket ?: return false
        if (sent.id == JblRace.RELAY) return AirohaNvJob.matchesRelay(sent, reply)
        if (reply.id != sent.id || reply.type == JblRace.TYPE_INDICATION && sent.id !in setOf(JblRace.BATTERY, JblRace.FIRMWARE)) {
            return false
        }
        return when (sent.id) {
            JblRace.BATTERY, JblRace.FIRMWARE ->
                reply.payload.size == 1 || reply.payload.u8(1) == sent.payload.u8(0)
            DellCase.INFORMATION -> reply.payload.size == 1 || reply.payload.u8(2) == sent.payload.u8(1)
            JblRace.MMI_GET, JblRace.MMI_SET -> reply.module == sent.module
            JblRace.CONFIG_GET, JblRace.CONFIG_SET ->
                reply.payload.size == 1 || reply.payload.u16(1) == sent.module
            else -> true
        }
    }

    override fun feed(bytes: ByteArray): Fed {
        val frames = parser.feed(bytes).filter {
            it.type == JblRace.TYPE_RESPONSE || it.type == JblRace.TYPE_INDICATION
        }
        var changed = false
        for (packet in frames) guarded {
            val save = noiseSave
            if (save != null && save.receive(packet)) {
                noiseSaveNext = save.pending
                if (save.complete || save.failed) noiseSave = null
                return@guarded
            }
            val other = receive(packet)
            val eqChanged = equalizer.receive(packet)
            val noiseChanged = (customNoise == null || !product.hasCustomAnc) && equalizer.supportsNoiseWrites &&
                noise?.let { put(Command.ANC_MODE, Value.Number(it)) } == true
            changed = eqChanged || other || noiseChanged || changed
        }
        return Fed(changed, frames)
    }

    private fun receive(packet: RacePacket): Boolean {
        val p = packet.payload
        if (packet.id == DellNoise.READ) noiseAnswers["read 0046"] = p.hexText()
        if (packet.id == DellNoise.WRITE) noiseAnswers["write 0045"] = p.hexText()
        if (packet.id == JblRace.MMI_GET) return receiveModule(packet)
        if (packet.id == LE_HOSTS || packet.id == CLASSIC_HOSTS) return receiveHosts(packet)
        if (packet.id == NOTIFICATION && packet.type == JblRace.TYPE_INDICATION) {
            if (product == DellProduct.WL727 && customNoise != null) {
                return DellNoise.wl727Notification(p, customTransparency)?.let(::publishNoise) ?: false
            }
            if (!isEarbud) return false
            val charging = DellCase.charging(p) ?: return false
            val changed = caseCharging != charging
            caseCharging = charging
            return changed
        }
        if (packet.id == FIND_SOUND) {
            if (packet.type != JblRace.TYPE_RESPONSE) return false
            val sent = sentFind ?: return false
            sentFind = null
            if (packet.status <= 0 || finding != (sent == FIND_START)) return false
            finding = !finding
            return true
        }
        if (packet.id == DellNoise.READ) {
            if (!product.hasCustomAnc) return false
            return publishNoise(DellNoise.read(p, product))
        }
        if (p.u8(0) != 0) return false
        when (packet.id) {
            DellCase.BATTERY -> {
                val level = DellCase.battery(p) ?: return false
                return isEarbud && put(Command.BATTERY_CASE, Value.Number(level))
            }
            DellCase.INFORMATION -> {
                if (!isEarbud) return false
                val version = DellCase.version(p) ?: return false
                if (caseFirmware == version) return false
                caseFirmware = version
                return true
            }
            JblRace.AGENT_CHANNEL -> {
                val side = p.u8(1)
                if (!isEarbud || side !in 0..1) return false
                agentSide = side
                return publishBattery()
            }
            TIMER_READ -> {
                val raw = p.u16(1)
                if (timerMinutes(raw) == null) return false
                val changed = timer != raw
                timer = raw
                return changed
            }
            DellGestures.READ -> return isEarbud && gestures.receive(p)
            JblRace.BATTERY -> {
                val role = p.u8(1)
                val level = p.u8(2)
                if (level !in 0..100 || role !in 0..1 || (!isEarbud && role != 0)) return false
                roleLevels[role] = level
                return publishBattery()
            }
            JblRace.FIRMWARE -> {
                val size = p.u8(2)
                if (p.u8(1) != 0 || size !in 1..64 || size > p.size - 3) return false
                val version = p.copyOfRange(3, 3 + size).decodeToString().trim { it <= ' ' }
                return version.matches(Regex("[a-zA-Z0-9_ .+()-]{1,64}")) &&
                    put(Command.FIRMWARE_VERSION, Value.Text(version))
            }
            JblRace.CONFIG_GET -> return when (p.u16(1)) {
                SIDE_ENABLED -> {
                    val value = p.u8(3)
                    if (product.form == Form.SPEAKER || value !in 0..1) return false
                    val changed = sideOn != (value == 1)
                    sideOn = value == 1
                    changed
                }
                SIDE_LEVEL -> {
                    val level = p.u16(3)
                    if (product.form == Form.SPEAKER || level !in 0..5) return false
                    val changed = sideLevel != level
                    sideLevel = level
                    changed
                }
                else -> false
            }
            WEAR_READ -> {
                val value = p.u16(1)
                if (product.form == Form.SPEAKER || value < 0 || value == 0xffff) return false
                val changed = wear != value
                wear = value
                return changed
            }
            else -> {
                val toggle = DellToggle.entries.firstOrNull { it.read == packet.id } ?: return false
                if (toggle in listOf(DellToggle.BUSY, DellToggle.ANSWER) && product.form != Form.HEADPHONES) return false
                val value = p.u8(1)
                if (value !in 0..1) return false
                return toggles.put(toggle, value == 1) != (value == 1)
            }
        }
    }

    /** The devices the headset is connected to: a status byte, then for each seven bytes of its own, the name's length in four, and the name. */
    private fun receiveHosts(packet: RacePacket): Boolean {
        val p = packet.payload
        if (packet.type != JblRace.TYPE_RESPONSE || p.u8(0) != 0) return false
        val names = mutableListOf<String>()
        var at = 1
        while (at < p.size) {
            if (p.size - at < 11) return false
            val length = p.u16(at + 7)
            if (p.u16(at + 9) != 0 || length > p.size - at - 11) return false
            val name = p.copyOfRange(at + 11, at + 11 + length).decodeToString().trim { it <= ' ' }
            if (name.isNotEmpty()) names += name
            at += 11 + length
        }
        return hosts.put(packet.id, names) != names
    }

    private fun timerMinutes(raw: Int): Int? =
        if (raw < 0) null else (if (raw and 1 == 0) 0 else raw shr 2).takeIf { it in TIMER_MINUTES }

    private fun receiveModule(packet: RacePacket): Boolean {
        if (packet.module == JblRace.MMI_ANC) noiseAnswers["standard read"] = packet.payload.hexText()
        if (packet.status != 0) return false
        val data = packet.data
        when (packet.module) {
            JblRace.MMI_ANC -> {
                if (!product.hasNoise) return false
                val mode = when (data.u8(0)) {
                    0 -> 0
                    in 1..4 -> 1
                    in 5..7, in 9..14 -> 2
                    else -> return false
                }
                noise = mode
                return false
            }
            7 -> {
                if (!product.hasNoise || data.size < 2) return false
                val level = (data.u16(0).toShort().toInt() + 2000) / 100
                if (level !in 0..20) return false
                val changed = gain != level
                gain = level
                return changed
            }
            JblRace.NOTIFY_AGENT_BATTERY, JblRace.NOTIFY_PARTNER_BATTERY -> {
                val level = data.u8(0)
                if (level !in 0..100) return false
                val role = if (packet.module == JblRace.NOTIFY_AGENT_BATTERY) 0 else 1
                if (!isEarbud && role != 0) return false
                if (isEarbud && role == 0 && data.u8(1) in 0..1) agentSide = data.u8(1)
                roleLevels[role] = level
                return publishBattery()
            }
            JblRace.NOTIFY_CASE_BATTERY -> {
                val level = data.u8(0)
                return isEarbud && level in 0..100 && put(Command.BATTERY_CASE, Value.Number(level))
            }
            else -> return false
        }
    }

    private fun publishBattery(): Boolean {
        val agent = if (isEarbud) agentSide ?: return false else 0
        var changed = false
        for ((role, level) in roleLevels) {
            val command = if ((role xor agent) == 0) Command.BATTERY_LEFT else Command.BATTERY_RIGHT
            changed = put(command, Value.Number(level)) || changed
        }
        return changed
    }

    private fun publishNoise(report: DellNoise): Boolean {
        val changed = customNoise != report
        customNoise = report
        if (report.mode == 2 && report.level != null) customTransparency = report.level
        val mode = report.mode.takeUnless { it == DellNoise.CONVERSATION_FOCUS }
        return put(Command.ANC_MODE, Value.Number(mode)) || changed
    }

    private fun noiseWrite(mode: Int): RacePacket = when (mode) {
        0 -> RacePacket.of(JblRace.ANC, 0, 0x0b)
        1 -> RacePacket.of(JblRace.ANC, 0, 0x0a, 1, 0)
        else -> RacePacket.of(JblRace.ANC, 0, 0x0a, 9, 1)
    }

    private fun gainWrite(level: Int): RacePacket {
        val gain100 = (level - 20) * 100
        return RacePacket.of(JblRace.ANC, 0, 0x0f, gain100 and 255, gain100 shr 8 and 255)
    }

    private fun customNoiseWrite(mode: Int, level: Int): RacePacket =
        DellNoise.write(mode, level, customNoise?.adaptive == true)

    override fun set(command: Command, value: Int): List<RacePacket>? {
        if (command != Command.ANC_MODE || !state.supports(command) || value !in 0..2) return null
        if (product.hasCustomAnc) {
            // Dell Audio writes 0045 from the chosen mode and product, not from a parsed 0046 answer.
            val out = confirming(customNoiseWrite(value, customTransparency ?: 0), DellNoise.read)
            put(Command.ANC_MODE, Value.Number(value))
            return out
        }
        if (!equalizer.supportsNoiseWrites) return null
        readBacks += NOISE_READ
        readBacks += GAIN_READ
        if (value == 0) {
            noiseSave = null
            return listOf(noiseWrite(value))
        }
        val level = if (value == 1) 20 else gain ?: 20
        return listOf(noiseWrite(value), gainWrite(level)) + keepNoise(value, level)
    }

    /** Starts the save of the noise mode just set; its first message goes with the change, the rest as each is answered. */
    private fun keepNoise(mode: Int, level: Int): List<RacePacket> {
        val save = DellNoiseSave(mode, (level - 20) * 100)
        noiseSave = save
        noiseSaveNext = null
        return listOfNotNull(save.pending)
    }

    private fun put(command: Command, value: Value): Boolean {
        if (state.values[command] == value) return false
        state = state.copy(values = state.values + (command to value))
        return true
    }

    override fun change(change: SettingChange): List<RacePacket>? {
        if (change is SettingChange.Press) {
            val saveKey = if (equalizer.createsSlot) "dell_create_eq" else "dell_save_eq"
            if (change.key == saveKey) return equalizer.save()?.let(::listOf)
        }
        if (change is SettingChange.Press && change.key == FIND_KEY && canFind) {
            finding = !finding
            return listOf(if (finding) FIND_START else FIND_STOP)
        }
        if (change is SettingChange.Toggle) {
            if (change.key == "dell_adaptive_anc" && product.hasAdaptiveAnc && customNoise?.mode == 1) {
                return confirming(DellNoise.write(1, 0, change.on), DellNoise.read)
            }
            val value = if (change.on) 1 else 0
            val toggle = DellToggle.entries.firstOrNull { it.key == change.key && it in toggles }
            if (toggle != null) return confirming(RacePacket.of(toggle.write, value), RacePacket.of(toggle.read))
            val bit = WEAR_BITS[change.key] ?: 6.takeIf { isEarbud && change.key == "dell_earbud_answer" }
            val before = wear
            if (before != null && change.key == QUICK_PAUSE_KEY) {
                val mode = if (!change.on) 0 else if (before and QUICK_MASK == QUICK_HIGH) QUICK_HIGH else QUICK_NORMAL
                return quickPauseWrite(before, mode)?.let { confirming(it, RacePacket.of(WEAR_READ)) }
            }
            if (before != null && change.key == QUICK_SENSITIVITY_KEY && before and QUICK_MASK != 0) {
                val mode = if (change.on) QUICK_HIGH else QUICK_NORMAL
                return quickPauseWrite(before, mode)?.let { confirming(it, RacePacket.of(WEAR_READ)) }
            }
            if (bit != null && before != null && (bit == 0 || before and 1 != 0)) {
                val next = (before and (1 shl bit).inv()) or (value shl bit)
                return confirming(RacePacket.of(WEAR_WRITE, next and 255, next shr 8), RacePacket.of(WEAR_READ))
            }
        }
        if (change is SettingChange.Choice && change.key == "dell_auto_off" && timer != null) {
            val minutes = change.option.toIntOrNull()?.takeIf { it in TIMER_MINUTES } ?: return null
            val raw = if (minutes == 0) 0 else (minutes shl 2) or 1
            return confirming(RacePacket.of(TIMER_WRITE, raw and 255, raw shr 8), RacePacket.of(TIMER_READ))
        }
        if (change is SettingChange.Choice && isEarbud) {
            gestures.change(change.key, change.option)?.let { return confirming(it, RacePacket.of(DellGestures.READ)) }
        }
        if (change is SettingChange.Level && change.key == "dell_transparency_level" && state.number(Command.ANC_MODE) == 2) {
            if (product.hasCustomAnc) {
                if (change.value !in 1..5) return null
                customTransparency = change.value - 1
                return confirming(customNoiseWrite(2, change.value - 1), DellNoise.read)
            }
            if (equalizer.supportsNoiseWrites && gain != null && change.value in 0..20) {
                return confirming(gainWrite(change.value), GAIN_READ) + keepNoise(2, change.value)
            }
            return null
        }
        val on = sideOn ?: return null
        val level = sideLevel ?: return null
        if (state.number(Command.ANC_MODE) == 2) return null
        return when {
            change is SettingChange.Toggle && change.key == "dell_sidetone" ->
                sidetone(change.on, level)
            change is SettingChange.Level && change.key == "dell_sidetone_level" && on && change.value in 0..5 ->
                sidetone(on, change.value)
            else -> null
        }
    }

    private fun quickPauseWrite(before: Int, mode: Int): RacePacket? {
        if (product != DellProduct.WL7024 || before and 1 == 0) return null
        val next = (before and QUICK_MASK.inv()) or mode
        return RacePacket.of(WEAR_WRITE, next and 255, next shr 8)
    }

    private fun sidetone(on: Boolean, level: Int): List<RacePacket> {
        readBacks += RacePacket.configGet(SIDE_ENABLED)
        readBacks += RacePacket.configGet(SIDE_LEVEL)
        return listOf(
            RacePacket.configSet(SIDE_ENABLED, if (on) 1 else 0),
            RacePacket.configSet(SIDE_LEVEL, level, 0),
        )
    }

    private fun confirming(write: RacePacket, read: RacePacket): List<RacePacket> {
        readBacks += read
        return listOf(write)
    }

    override fun takeReadBacks(): List<RacePacket> = readBacks.distinct().also { readBacks.clear() }

    // Connection reports get command-level evidence only. Firmware and battery are parsed above.
    override fun describe(message: RacePacket): String = "Dell RACE ${message.id.toString(16).padStart(4, '0')}"
}

internal fun ByteArray.u8(at: Int): Int = getOrNull(at)?.toInt()?.and(255) ?: -1

internal fun ByteArray.u16(at: Int): Int = if (at >= 0 && size - at >= 2) u8(at) or (u8(at + 1) shl 8) else -1

private fun ByteArray.hexText(): String = joinToString(" ") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
