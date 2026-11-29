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
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser

private const val WEAR_READ = 0x0021
private const val WEAR_WRITE = 0x0020
private const val TIMER_READ = 0x002b
private const val TIMER_WRITE = 0x002a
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

/** The byte-valued MMI controls reached by Dell Audio's Flutter bridge. */
private enum class DellToggle(val key: String, val read: Int, val write: Int, val tab: SettingTab) {
    BUSY("dell_busy_light", 0x0023, 0x0022, SettingTab.DEVICE),
    VOICE("voice_guidance", 0x0025, 0x0024, SettingTab.DEVICE),
    ANSWER("dell_answer_call", 0x0029, 0x0028, SettingTab.CONTROLS),
    MIC("dell_mic_noise", 0x0eff, 0x0e0d, SettingTab.SOUND),
    INCOMING("dell_incoming_audio", 0x0044, 0x0043, SettingTab.SOUND),
}

public class DellTalk(private val product: DellProduct) : SessionTalk<RacePacket>() {
    private val parser = RaceParser()
    private val toggles = mutableMapOf<DellToggle, Boolean>()
    private val readBacks = mutableListOf<RacePacket>()
    private var wear: Int? = null
    private var sideOn: Boolean? = null
    private var sideLevel: Int? = null
    private val isEarbud = product.form == Form.EARBUDS
    private val gestures = DellGestures()
    private val equalizer = DellEq(isEarbud)

    public val bandEq: BandEq get() = equalizer
    override val eq: Any? get() = equalizer.eqReport
    private var timer: Int? = null
    private var gain: Int? = null
    private var noise: Int? = null
    private var customNoise: DellNoise? = null
    private var customTransparency: Int? = null
    private var agentSide: Int? = null
    private var caseFirmware: String? = null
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
                    }
                    addAll(gestures.rows)
                }
                if (tab == SettingTab.DEVICE) caseFirmware?.let { add(Setting.Information("dell_case_firmware", it)) }
                if (tab == SettingTab.DEVICE) timer?.let { raw ->
                    val minutes = if (raw and 1 != 0) raw shr 2 else 0
                    add(Setting.Choice("dell_auto_off", minutes.toString(), TIMER_MINUTES.map(Int::toString)))
                }
                if (tab == SettingTab.HOME && product.hasAdaptiveAnc) {
                    customNoise?.takeIf { it.mode == 1 }?.let { add(Setting.Toggle("dell_adaptive_anc", it.adaptive)) }
                }
                if (tab == SettingTab.HOME && state.number(Command.ANC_MODE) == 2) {
                    val custom = customNoise
                    if (custom != null) {
                        custom.level?.let { add(Setting.Level("dell_transparency_level", it + 1, 1, 5)) }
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
                        add(Setting.Information("dell_eq_custom", "Custom EQ applies until the preset changes or the device restarts."))
                    }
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
            add(RacePacket.of(DellGestures.READ))
        }
        if (product.hasCustomAnc) add(DellNoise.read)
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
    }

    override fun allowed(message: RacePacket): Boolean {
        if (message.type != JblRace.TYPE_COMMAND) return false
        if (message in start() || equalizer.allowed(message)) return true
        val direct = DellToggle.entries.firstOrNull { it.write == message.id }
        if (direct != null) return direct in toggles && message.payload.size == 1 && message.payload.u8(0) in 0..1
        return when (message.id) {
            WEAR_WRITE -> wear?.let { before ->
                val changed = before xor message.payload.u16(0)
                message.payload.size == 2 && changed and (if (isEarbud) 0xffb0 else 0xfff0) == 0
            } == true
            DellGestures.WRITE -> isEarbud && gestures.allowed(message)
            TIMER_WRITE -> timer != null && message.payload.size == 2 && timerMinutes(message.payload.u16(0)) != null
            DellNoise.WRITE -> customNoise?.let { noise ->
                message == DellNoise.write(0, 0, noise.adaptive) ||
                    (0..4).any { DellNoise.write(2, it, noise.adaptive) == message } ||
                    message == DellNoise.write(1, 0, noise.adaptive) ||
                    (product.hasAdaptiveAnc && noise.mode == 1 && message == DellNoise.write(1, 0, !noise.adaptive))
            } == true
            JblRace.ANC -> customNoise == null && equalizer.supportsNoiseWrites && state.supports(Command.ANC_MODE) &&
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
        equalizer.sending(message)
        return message.bytes()
    }

    public fun isEqWrite(packet: RacePacket): Boolean = equalizer.isWrite(packet)

    public fun eqReadBack(packets: List<RacePacket>): List<RacePacket> =
        if (packets.any { it.id == JblRace.MMI_SET }) listOf(DellEq.GROUP_READ) else emptyList()

    override fun takeOutbox(): List<RacePacket> = listOfNotNull(equalizer.takeNext())

    override fun unanswered(sent: RacePacket): Boolean {
        equalizer.timeout(sent)
        return false
    }

    override fun replyMs(message: RacePacket): Long =
        if (message.id == JblRace.PEQ_REALTIME || message.id == JblRace.NV_READ) 2000 else pacing.replyMs

    override fun answers(sent: RacePacket, got: Any): Boolean {
        val reply = got as? RacePacket ?: return false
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
            val other = receive(packet)
            val eqChanged = equalizer.receive(packet)
            val noiseChanged = customNoise == null && equalizer.supportsNoiseWrites &&
                noise?.let { put(Command.ANC_MODE, Value.Number(it)) } == true
            changed = eqChanged || other || noiseChanged || changed
        }
        return Fed(changed, frames)
    }

    private fun receive(packet: RacePacket): Boolean {
        val p = packet.payload
        if (packet.id == JblRace.MMI_GET) return receiveModule(packet)
        if (p.u8(0) != 0) return false
        when (packet.id) {
            DellNoise.READ -> {
                if (!product.hasCustomAnc) return false
                val reported = DellNoise.read(p, product) ?: return false
                val changed = customNoise != reported
                customNoise = reported
                if (reported.mode == 2 && reported.level != null) customTransparency = reported.level
                return put(Command.ANC_MODE, Value.Number(reported.mode)) || changed
            }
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

    private fun timerMinutes(raw: Int): Int? =
        if (raw < 0) null else (if (raw and 1 == 0) 0 else raw shr 2).takeIf { it in TIMER_MINUTES }

    private fun receiveModule(packet: RacePacket): Boolean {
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
        if (customNoise != null) return confirming(customNoiseWrite(value, customTransparency ?: 0), DellNoise.read)
        if (!equalizer.supportsNoiseWrites) return null
        readBacks += NOISE_READ
        readBacks += GAIN_READ
        return if (value == 0) listOf(noiseWrite(value)) else listOf(noiseWrite(value), gainWrite(if (value == 1) 20 else gain ?: 20))
    }

    private fun put(command: Command, value: Value): Boolean {
        if (state.values[command] == value) return false
        state = state.copy(values = state.values + (command to value))
        return true
    }

    override fun change(change: SettingChange): List<RacePacket>? {
        if (change is SettingChange.Toggle) {
            if (change.key == "dell_adaptive_anc" && product.hasAdaptiveAnc && customNoise?.mode == 1) {
                return confirming(DellNoise.write(1, 0, change.on), DellNoise.read)
            }
            val value = if (change.on) 1 else 0
            val toggle = DellToggle.entries.firstOrNull { it.key == change.key && it in toggles }
            if (toggle != null) return confirming(RacePacket.of(toggle.write, value), RacePacket.of(toggle.read))
            val bit = WEAR_BITS[change.key] ?: 6.takeIf { isEarbud && change.key == "dell_earbud_answer" }
            val before = wear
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
            val custom = customNoise
            if (custom != null && custom.level != null && change.value in 1..5) {
                return confirming(customNoiseWrite(2, change.value - 1), DellNoise.read)
            }
            if (custom == null && equalizer.supportsNoiseWrites && gain != null && change.value in 0..20) {
                return confirming(gainWrite(change.value), GAIN_READ)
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
