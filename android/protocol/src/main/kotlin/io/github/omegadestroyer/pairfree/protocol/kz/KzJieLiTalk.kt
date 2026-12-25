package io.github.omegadestroyer.pairfree.protocol.kz

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
/**
 * A KZ earbud or headphone on JieLi's RCSP (docs/kz/PROTOCOL.md, JieLi RCSP), the stack KZ Audio 1.0.8's `jie_li` plugin drives: the target information, then
 * the public system information (battery, volume, equalizer, high and bass, voice modes) and the advanced settings (name, buttons, LED, mic, work mode,
 * in-ear, language, selected voice modes). One message is awaited at a time. Never sent: anything not in [allowed]'s closed list, which leaves out the
 * never-send list (factory reset, format, file deletes, reboot, the OTA opcodes and the composite name-change-and-reboot path). Nothing here has been tried
 * on a device. The JieLi app authenticates before RCSP; PairFree sends the RCSP frames as its app's transport does, without the vendor native authentication
 * layer (data/completeness.json, kz-jieli-authentication).
 */
public class KzJieLiTalk(model: KzModel?) : KzTalk(model) {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current

    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 50L, startGapMs = 50L, pollMs = 30_000L)

    override val protocolName: String = "JieLi RCSP"

    private val reader = KzRcspReader()
    private val replies = linkedMapOf<String, ByteArray>()
    override val answered: Map<String, ByteArray> get() = replies

    private var outbox = emptyList<ByteArray>()
    private var readBacks = emptyList<ByteArray>()

    private var targetSeen = false
    private var initialized = false
    private var protocolVersion: String? = null
    private var firmware: String? = null
    private var sdkType: Int? = null
    private var productIds: String? = null
    private var maxVolume: Int = 255
    private var volume: Int? = null
    private var batterySys: Int? = null
    private var advBattery: List<Int>? = null
    private var high: Int? = null
    private var bass: Int? = null
    internal var eqMode: Int? = null
        private set
    internal var eqDynamic: Boolean = false
        private set
    internal var eqGains: List<Int>? = null
        private set
    internal var eqFreqs: List<Int> = emptyList()
        private set
    internal var eqPresets: Map<Int, List<Int>> = emptyMap()
        private set
    private var currentVoice: KzVoiceMode? = null
    private var allVoice: List<KzVoiceMode> = emptyList()
    private var selectedModes: List<Int>? = null
    private var advName: String? = null
    private var keys: List<Triple<Int, Int, Int>> = emptyList()
    private var keyKnown = false
    private var leds: List<Pair<Int, Int>> = emptyList()
    private var ledKnown = false
    private var mic: Int? = null
    private var workMode: Int? = null
    private var inEar: Int? = null
    private var language: String? = null
    private var findSupported: Boolean? = null
    private var findActive = false

    override val bandEq: KzEq by lazy { KzJieLiEq(this) }

    private val neverSend: Set<Int> = setOf(
        KzCommands.RCSP_CMD_31, KzCommands.RCSP_CMD_34, KzCommands.RCSP_CMD_35,
        KzCommands.RCSP_CMD_225, KzCommands.RCSP_CMD_226, KzCommands.RCSP_CMD_227, KzCommands.RCSP_CMD_228,
        KzCommands.RCSP_CMD_229, KzCommands.RCSP_CMD_230, KzCommands.RCSP_CMD_231, KzCommands.RCSP_CMD_232,
        KzCommands.RCSP_CMD_255, KzCommands.RCSP_COMPOSITE_SET_NAME_REBOOT,
    )

    override fun start(): List<ByteArray> = listOf(KzRcsp.getTargetInfo())

    override fun poll(): List<ByteArray> = listOf(KzRcsp.getSysInfo(KzWire.RCSP_MASK_BATTERY), KzRcsp.getAdvInfo(KzWire.RCSP_MASK_BATTERY.toLong()))

    override fun allowed(message: ByteArray): Boolean {
        val f = KzRcspFrame.decode(message) ?: return false
        if (!f.isCommand || f.flags != (KzWire.RCSP_COMMAND_FLAG or KzWire.RCSP_ANSWER_FLAG)) return false
        if (f.opcode in neverSend) return false
        val data = f.requestData
        return when (f.opcode) {
            KzCommands.RCSP_CMD_3 -> data.contentEquals(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0))
            KzCommands.RCSP_CMD_7 -> data.size == 5 && (data[0].toInt() and 0xFF) == KzWire.RCSP_FUNCTION_ALL && ((data[1].toInt() and 0xFF) shl 24 or ((data[2].toInt() and 0xFF) shl 16) or ((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF)) in SYS_INFO_MASKS
            KzCommands.RCSP_CMD_8 -> data.isNotEmpty() && (data[0].toInt() and 0xFF) == KzWire.RCSP_FUNCTION_ALL && allowedSysInfoAttrs(data.copyOfRange(1, data.size))
            KzCommands.RCSP_CMD_193 -> data.size == 4 && u32(data, 0) in ADV_MASKS
            KzCommands.RCSP_CMD_192 -> data.isNotEmpty() && allowedAdvAttrs(data)
            KzCommands.RCSP_CMD_25 -> data.contentEquals(byteArrayOf(1, 1, 0, KzWire.RCSP_SEARCH_TIMEOUT_SECONDS.toByte(), 0, 0)) || data.contentEquals(byteArrayOf(2, 0, 0, 0, 0, 0))
            else -> false
        }
    }

    private fun allowedSysInfoAttrs(data: ByteArray): Boolean {
        val attrs = KzRcsp.attrs(data)
        if (attrs.isEmpty()) return false
        return attrs.all { a ->
            when (a.type) {
                KzCommands.RCSP_SYSINFO_ATTR_1 -> a.value.size == 1
                KzCommands.RCSP_SYSINFO_ATTR_4 -> a.value.size == 11 && (a.value[0].toInt() and 0x80) == 0 && (a.value[0].toInt() and 0x7F) in 0..KzWire.RCSP_EQ_CUSTOM_MODE
                KzCommands.RCSP_SYSINFO_ATTR_11 -> a.value.size == 8
                KzCommands.RCSP_SYSINFO_ATTR_13 -> a.value.size == 9 && (a.value[0].toInt() and 0xFF) in 0..2
                else -> false
            }
        }
    }

    private fun allowedAdvAttrs(data: ByteArray): Boolean {
        val attrs = KzRcsp.attrs(data)
        if (attrs.isEmpty()) return false
        return attrs.all { a ->
            when (a.type) {
                KzCommands.RCSP_ADV_ATTR_1 -> a.value.isNotEmpty() && a.value.size <= KzWire.RCSP_DEVICE_NAME_MAX
                KzCommands.RCSP_ADV_ATTR_2 -> a.value.isNotEmpty() && a.value.size % 3 == 0
                KzCommands.RCSP_ADV_ATTR_4 -> a.value.size == 1 && (a.value[0].toInt() and 0xFF) in 1..3
                KzCommands.RCSP_ADV_ATTR_5 -> a.value.size == 1 && (a.value[0].toInt() and 0xFF) in 1..2
                KzCommands.RCSP_ADV_ATTR_10 -> a.value.size == 4
                else -> false
            }
        }
    }

    private fun u32(data: ByteArray, at: Int): Long =
        ((data[at].toInt() and 0xFF).toLong() shl 24) or ((data[at + 1].toInt() and 0xFF).toLong() shl 16) or
            ((data[at + 2].toInt() and 0xFF).toLong() shl 8) or (data[at + 3].toInt() and 0xFF).toLong()

    override fun bytes(message: ByteArray): ByteArray {
        noteSent(message)
        return message
    }

    override fun replyMs(message: ByteArray): Long = pacing.replyMs

    override fun answers(sent: ByteArray, got: Any): Boolean = KzRcspFrame.decode(sent)?.opcode == got

    override fun unanswered(sent: ByteArray): Boolean {
        val f = KzRcspFrame.decode(sent) ?: return false
        if (f.opcode != KzCommands.RCSP_CMD_3 || targetSeen) return false
        if (received == 0L) {
            silent = true
            log?.invoke("nothing received on this channel")
            return false
        }
        if (!initialized) {
            log?.invoke("no target information; asking for the settings anyway")
            queueInitialReads()
        }
        return false
    }

    private fun queueInitialReads() {
        if (initialized) return
        initialized = true
        outbox = outbox + listOf(
            KzRcsp.getSysInfo(KzWire.RCSP_MASK_BATTERY),
            KzRcsp.getSysInfo(KzWire.RCSP_MASK_VOLUME),
            KzRcsp.getSysInfo(KzWire.RCSP_MASK_EQ_PRESET_VALUE),
            KzRcsp.getSysInfo(KzWire.RCSP_MASK_HIGH_BASS),
            KzRcsp.getSysInfo(KzWire.RCSP_MASK_CURRENT_VOICE),
            KzRcsp.getSysInfo(KzWire.RCSP_MASK_ALL_VOICE),
            KzRcsp.getAdvInfo(),
        )
    }

    override fun takeOutbox(): List<ByteArray> = outbox.also { outbox = emptyList() }

    override fun takeReadBacks(): List<ByteArray> = readBacks.also { readBacks = emptyList() }

    override fun feed(bytes: ByteArray): Fed {
        var changed = false
        val got = mutableListOf<Any>()
        noteReceived(bytes)
        val frames = reader.feed(bytes)
        framesRead += frames.size
        for (frame in frames) guarded {
            log?.invoke("recv $frame")
            if (frame.isCommand) return@guarded
            val body = frame.body
            if (body.size < 2) return@guarded
            got += frame.opcode
            val status = frame.status
            replies[frame.opcode.toString()] = body.copyOfRange(1, body.size)
            if (status != 0) return@guarded
            val data = frame.responseData
            when (frame.opcode) {
                KzCommands.RCSP_CMD_3 -> changed = onTargetInfo(data) || changed
                KzCommands.RCSP_CMD_7 -> changed = onSysInfo(data) || changed
                KzCommands.RCSP_CMD_193 -> changed = onAdvInfo(data) || changed
            }
        }
        return Fed(changed, got)
    }

    private fun onTargetInfo(data: ByteArray): Boolean {
        var changed = false
        val attrs = KzRcsp.attrs(data)
        if (attrs.isEmpty()) return false
        for (a in attrs) {
            when (a.type) {
                KzCommands.RCSP_TARGET_ATTR_0 -> if (a.value.isNotEmpty()) {
                    val b = a.value[0].toInt() and 0xFF
                    protocolVersion = "V_${(b shr 4) and 15}.${b and 15}"
                }
                KzCommands.RCSP_TARGET_ATTR_1 -> if (a.value.size >= 3) {
                    val max = a.value[2].toInt() and 0xFF
                    if (max in 1..255) maxVolume = max
                    volume = (a.value[1].toInt() and 0xFF).coerceAtMost(maxVolume)
                    changed = true
                }
                KzCommands.RCSP_TARGET_ATTR_5 -> if (a.value.size >= 2) {
                    val v = ((a.value[0].toInt() and 0xFF) shl 8) or (a.value[1].toInt() and 0xFF)
                    firmware = "V_${(v shr 12) and 15}.${(v shr 8) and 15}.${(v shr 4) and 15}.${v and 15}"
                    changed = true
                }
                KzCommands.RCSP_TARGET_ATTR_6 -> if (a.value.isNotEmpty()) sdkType = a.value[0].toInt() and 0xFF
                KzCommands.RCSP_TARGET_ATTR_10 -> if (a.value.size >= 4) {
                    val pid = ((a.value[2].toInt() and 0xFF) shl 8) or (a.value[3].toInt() and 0xFF)
                    if (a.value.size >= 6) {
                        val vid = ((a.value[0].toInt() and 0xFF) shl 8) or (a.value[1].toInt() and 0xFF)
                        val uid = ((a.value[4].toInt() and 0xFF) shl 8) or (a.value[5].toInt() and 0xFF)
                        productIds = "vid=$vid uid=$uid pid=$pid"
                    } else {
                        val uid = ((a.value[0].toInt() and 0xFF) shl 8) or (a.value[1].toInt() and 0xFF)
                        productIds = "uid=$uid pid=$pid"
                    }
                }
                KzCommands.RCSP_TARGET_ATTR_19 -> if (a.value.isNotEmpty()) {
                    findSupported = (a.value[0].toInt() and 0x04) != 0
                    changed = true
                }
            }
        }
        if (!targetSeen) {
            targetSeen = true
            queueInitialReads()
            val text = firmware
            if (text != null) current = current.copy(values = current.values + (Command.FIRMWARE_VERSION to Value.Text(text)))
            rebuild()
            return true
        }
        rebuild()
        return changed
    }

    private fun onSysInfo(data: ByteArray): Boolean {
        var changed = false
        // the answer repeats the function byte before its attributes; read as a length it would hide them all
        val body = if (data.isNotEmpty() && (data[0].toInt() and 0xFF) == KzWire.RCSP_FUNCTION_ALL) data.copyOfRange(1, data.size) else data
        for (a in KzRcsp.attrs(body)) {
            when (a.type) {
                KzCommands.RCSP_SYSINFO_ATTR_0 ->if (a.value.isNotEmpty()) {
                    val v = a.value[0].toInt() and 0xFF
                    if (v in 0..100) {
                        batterySys = v
                        rebuild()
                        changed = true
                    }
                }
                KzCommands.RCSP_SYSINFO_ATTR_1 -> if (a.value.isNotEmpty()) {
                    volume = (a.value[0].toInt() and 0xFF).coerceAtMost(maxVolume)
                    rebuild()
                    changed = true
                }
                KzCommands.RCSP_SYSINFO_ATTR_4 -> if (a.value.isNotEmpty()) {
                    val b0 = a.value[0].toInt() and 0xFF
                    eqDynamic = (b0 and 0x80) != 0
                    eqMode = b0 and 0x7F
                    val gains = mutableListOf<Int>()
                    if (eqDynamic && a.value.size >= 2) {
                        val n = a.value[1].toInt() and 0xFF
                        for (i in 0 until n) if (2 + i < a.value.size) gains += a.value[2 + i].toInt()
                    } else {
                        for (i in 1 until minOf(a.value.size, 11)) gains += a.value[i].toInt()
                    }
                    eqGains = gains
                    changed = true
                }
                KzCommands.RCSP_SYSINFO_ATTR_11 -> if (a.value.size >= 8) {
                    bass = i32(a.value, 0)
                    high = i32(a.value, 4)
                    rebuild()
                    changed = true
                }
                KzCommands.RCSP_SYSINFO_ATTR_12 -> if (a.value.isNotEmpty()) {
                    val n = a.value[0].toInt() and 0xFF
                    if (n in 1..16 && a.value.size >= 1 + 2 * n + 7 * (n + 1)) {
                        val freqs = (0 until n).map { i -> u16(a.value, 1 + 2 * i) }
                        val presets = linkedMapOf<Int, List<Int>>()
                        var at = 1 + 2 * n
                        for (i in 0 until 7) {
                            val mode = a.value[at].toInt() and 0x7F
                            val gains = (0 until n).map { j -> a.value[at + 1 + j].toInt() }
                            presets[mode] = gains
                            at += 1 + n
                        }
                        eqFreqs = freqs
                        eqPresets = presets
                        changed = true
                    }
                }
                KzCommands.RCSP_SYSINFO_ATTR_13 -> KzVoiceMode.decode(a.value)?.let {
                    currentVoice = it
                    rebuild()
                    changed = true
                }
                KzCommands.RCSP_SYSINFO_ATTR_14 -> if (a.value.isNotEmpty()) {
                    val n = a.value[0].toInt() and 0xFF
                    if (n > 0 && a.value.size >= 1 + 9 * n) {
                        val list = mutableListOf<KzVoiceMode>()
                        for (i in 0 until n) KzVoiceMode.decode(a.value.copyOfRange(1 + 9 * i, 1 + 9 * i + 9))?.let { list += it }
                        if (list.isNotEmpty()) {
                            allVoice = list
                            rebuild()
                            changed = true
                        }
                    }
                }
            }
        }
        return changed
    }

    private fun onAdvInfo(data: ByteArray): Boolean {
        var changed = false
        for (a in KzRcsp.attrs(data)) {
            when (a.type) {
                KzCommands.RCSP_ADV_ATTR_0 -> if (a.value.isNotEmpty()) {
                    advBattery = a.value.take(3).map { it.toInt() and 0xFF }
                    rebuild()
                    changed = true
                }
                KzCommands.RCSP_ADV_ATTR_1 -> {
                    advName = a.value.decodeToString()
                    changed = true
                }
                KzCommands.RCSP_ADV_ATTR_2 -> {
                    keys = if (a.value.size % 3 == 0 && a.value.isNotEmpty()) (0 until a.value.size / 3).map { i ->
                        Triple(a.value[i * 3].toInt() and 0xFF, a.value[i * 3 + 1].toInt() and 0xFF, a.value[i * 3 + 2].toInt() and 0xFF)
                    } else emptyList()
                    keyKnown = true
                    changed = true
                }
                KzCommands.RCSP_ADV_ATTR_3 -> {
                    leds = if (a.value.size % 2 == 0) (0 until a.value.size / 2).map { i -> (a.value[i * 2].toInt() and 0xFF) to (a.value[i * 2 + 1].toInt() and 0xFF) } else emptyList()
                    ledKnown = true
                    changed = true
                }
                KzCommands.RCSP_ADV_ATTR_4 -> if (a.value.isNotEmpty()) {
                    mic = a.value[0].toInt() and 0xFF
                    changed = true
                }
                KzCommands.RCSP_ADV_ATTR_5 -> if (a.value.isNotEmpty()) {
                    workMode = a.value[0].toInt() and 0xFF
                    rebuild()
                    changed = true
                }
                KzCommands.RCSP_ADV_ATTR_6 -> if (a.value.size >= 6) {
                    val vid = u16(a.value, 0)
                    val uid = u16(a.value, 2)
                    val pid = u16(a.value, 4)
                    productIds = "vid=$vid uid=$uid pid=$pid"
                }
                KzCommands.RCSP_ADV_ATTR_8 -> if (a.value.isNotEmpty()) {
                    // The app reads the outer LTV length byte here by mistake; PairFree reads the value byte the parser was meant to read.
                    inEar = a.value[0].toInt() and 0xFF
                    changed = true
                }
                KzCommands.RCSP_ADV_ATTR_9 -> {
                    language = a.value.decodeToString()
                    changed = true
                }
                KzCommands.RCSP_ADV_ATTR_10 -> if (a.value.size >= 4) {
                    val mask = u32(a.value, 0)
                    val list = (0 until 32).filter { (mask shr it) and 1L == 1L }
                    if (list.isNotEmpty()) {
                        selectedModes = list
                        rebuild()
                        changed = true
                    }
                }
            }
        }
        return changed
    }

    private fun i32(data: ByteArray, at: Int): Int =
        ((data[at].toInt() and 0xFF) shl 24) or ((data[at + 1].toInt() and 0xFF) shl 16) or ((data[at + 2].toInt() and 0xFF) shl 8) or (data[at + 3].toInt() and 0xFF)

    private fun u16(data: ByteArray, at: Int): Int = ((data[at].toInt() and 0xFF) shl 8) or (data[at + 1].toInt() and 0xFF)

    private fun rebuild() {
        val values = mutableMapOf<Command, Value>()
        firmware?.let { values[Command.FIRMWARE_VERSION] = Value.Text(it) }
        val adv = advBattery
        if (adv != null) {
            fun level(at: Int) = adv.getOrNull(at)?.let { (it and 0x7F).takeIf { q -> q in 0..100 } }
            level(0)?.let { values[Command.BATTERY_LEFT] = Value.Number(it) }
            level(1)?.let { values[Command.BATTERY_RIGHT] = Value.Number(it) }
            level(2)?.let { values[Command.BATTERY_CASE] = Value.Number(it) }
        } else {
            batterySys?.let {
                values[Command.BATTERY_LEFT] = Value.Number(it)
                values[Command.BATTERY_RIGHT] = Value.Number(it)
            }
        }
        workMode?.let { values[Command.GAME_MODE] = Value.Switch(it == 2) }
        currentVoice?.let { if (it.mode in 0..2) values[Command.ANC_MODE] = Value.Number(it.mode) }
        val noise = selectedModes?.filter { it in 0..2 }?.distinct()?.sorted()?.takeIf { it.isNotEmpty() }
            ?: allVoice.map { it.mode }.filter { it in 0..2 }.distinct().sorted().takeIf { it.isNotEmpty() }
        current = current.copy(values = values, noiseModeValues = noise)
    }

    override fun set(command: Command, value: Int): List<ByteArray>? = when (command) {
        Command.ANC_MODE -> {
            if (value !in 0..2) return null
            val vm = allVoice.firstOrNull { it.mode == value } ?: KzVoiceMode(value, 0, 0, 0, 0)
            currentVoice = vm
            rebuild()
            readBacks = listOf(KzRcsp.getSysInfo(KzWire.RCSP_MASK_CURRENT_VOICE))
            listOf(KzRcsp.setVoiceMode(vm))
        }
        Command.GAME_MODE -> {
            val mode = if (value != 0) 2 else 1
            workMode = mode
            rebuild()
            readBacks = listOf(KzRcsp.getAdvInfo())
            listOf(KzRcsp.setWorkMode(mode))
        }
        else -> null
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        if (change is SettingChange.Toggle && key in NOISE_TOGGLES) {
            val mode = NOISE_TOGGLES.getValue(key)
            val now = selectedModes ?: return null
            val next = if (change.on) (now + mode).distinct().sorted() else now.filter { it != mode }
            if (next.size < 2) return null
            selectedModes = next
            rebuild()
            readBacks = listOf(KzRcsp.getAdvInfo())
            return listOf(KzRcsp.setSelectedVoiceModes(next))
        }
        if (change is SettingChange.Level) {
            when (key) {
                KEY_NOISE_LEVEL -> {
                    val v = currentVoice ?: return null
                    val max = if (v.leftMax > 0) v.leftMax else v.rightMax
                    if (max <= 0) return null
                    val level = change.value.coerceIn(0, max)
                    val next = v.copy(leftCur = level, rightCur = level)
                    currentVoice = next
                    rebuild()
                    readBacks = listOf(KzRcsp.getSysInfo(KzWire.RCSP_MASK_CURRENT_VOICE))
                    return listOf(KzRcsp.setVoiceMode(next))
                }
                KEY_VOLUME -> {
                    val max = maxVolume.coerceIn(1, 255)
                    val v = change.value.coerceIn(0, max)
                    volume = v
                    rebuild()
                    readBacks = listOf(KzRcsp.getSysInfo(KzWire.RCSP_MASK_VOLUME))
                    return listOf(KzRcsp.setVolume(v))
                }
                KEY_HIGH, KEY_BASS -> {
                    val h = high ?: return null
                    val b = bass ?: return null
                    var nh = h
                    var nb = b
                    if (key == KEY_HIGH) nh = change.value.coerceIn(-KzWire.RCSP_HIGH_BASS_LIMIT, KzWire.RCSP_HIGH_BASS_LIMIT)
                    else nb = change.value.coerceIn(-KzWire.RCSP_HIGH_BASS_LIMIT, KzWire.RCSP_HIGH_BASS_LIMIT)
                    high = nh
                    bass = nb
                    rebuild()
                    readBacks = listOf(KzRcsp.getSysInfo(KzWire.RCSP_MASK_HIGH_BASS))
                    return listOf(KzRcsp.setHighBass(nb, nh))
                }
            }
        }
        if (change is SettingChange.Choice) {
            if (key == KEY_DEVICE_NAME) {
                var name = change.option.trim()
                while (name.isNotEmpty() && name.encodeToByteArray().size > KzWire.RCSP_DEVICE_NAME_MAX) name = name.dropLast(1)
                if (name.isEmpty()) return null
                advName = name
                rebuild()
                readBacks = listOf(KzRcsp.getAdvInfo())
                return listOf(KzRcsp.setDeviceName(name.encodeToByteArray()))
            }
            if (key == KEY_MIC_CHANNEL) {
                val number = KzTables.MIC_CHANNELS.entries.firstOrNull { it.value == change.option }?.key ?: return null
                mic = number
                rebuild()
                readBacks = listOf(KzRcsp.getAdvInfo())
                return listOf(KzRcsp.setMicChannel(number))
            }
            if (key.startsWith(KEY_PREFIX)) return changeKey(key.removePrefix(KEY_PREFIX), change.option)
        }
        if (change is SettingChange.Press && key == KEY_FIND) {
            findActive = !findActive
            rebuild()
            return listOf(if (findActive) KzRcsp.searchStart() else KzRcsp.searchStop())
        }
        return null
    }

    private fun changeKey(slot: String, option: String): List<ByteArray>? {
        val parts = slot.split("_")
        if (parts.size != 2) return null
        val side = KzTables.KEY_SIDES.entries.firstOrNull { it.value == parts[0] }?.key ?: return null
        val action = KzTables.KEY_ACTIONS.entries.firstOrNull { it.value == parts[1] }?.key ?: return null
        val function = when {
            option == "noise_control" -> 255
            else -> KzTables.KEY_FUNCTIONS.entries.firstOrNull { it.value == option }?.key
                ?: option.removePrefix("function_").takeIf { option.startsWith("function_") }?.toIntOrNull()
                ?: return null
        }
        val next = keys.toMutableList()
        val at = next.indexOfFirst { it.first == side && it.second == action }
        if (at >= 0) next[at] = Triple(side, action, function.coerceIn(0, 255))
        else next += Triple(side, action, function.coerceIn(0, 255))
        keys = next.sortedWith(compareBy({ it.first }, { it.second }))
        rebuild()
        readBacks = listOf(KzRcsp.getAdvInfo())
        return listOf(KzRcsp.setKeySettings(keys))
    }

    private fun keyRows(): List<Setting> {
        val options = KzTables.KEY_FUNCTIONS.entries.sortedBy { it.key }.map { it.value } + "noise_control"
        return keys.mapNotNull { (keyNum, actionNum, functionNum) ->
            val side = KzTables.KEY_SIDES[keyNum] ?: return@mapNotNull null
            val action = KzTables.KEY_ACTIONS[actionNum] ?: return@mapNotNull null
            val token = when {
                functionNum == 255 -> "noise_control"
                else -> KzTables.KEY_FUNCTIONS[functionNum] ?: "function_$functionNum"
            }
            val all = if (token in options) options else options + token
            Setting.Choice("$KEY_PREFIX${side}_$action", token, all)
        }
    }

    override val groups: List<SettingGroup>
        get() = buildList {
            val noise = buildList<Setting> {
                currentVoice?.let { v ->
                    val max = if (v.leftMax > 0) v.leftMax else v.rightMax
                    if (max > 0) add(Setting.Level(KEY_NOISE_LEVEL, v.leftCur.coerceIn(0, max), 0, max))
                }
            }
            if (noise.isNotEmpty()) add(SettingGroup("kz_noise", SettingTab.HOME, noise))
            selectedModes?.let { modes ->
                add(SettingGroup("kz_noise_modes", SettingTab.HOME, NOISE_TOGGLES.map { (key, mode) ->
                    val on = mode in modes
                    Setting.Toggle(key, on, enabled = !on || modes.size > 2)
                }))
            }
            val sound = buildList<Setting> {
                val h = high
                val b = bass
                if (h != null && b != null) {
                    val limit = KzWire.RCSP_HIGH_BASS_LIMIT
                    add(Setting.Level(KEY_HIGH, h.coerceIn(-limit, limit), -limit, limit))
                    add(Setting.Level(KEY_BASS, b.coerceIn(-limit, limit), -limit, limit))
                }
                volume?.let { v ->
                    val max = maxVolume.coerceIn(1, 255)
                    add(Setting.Level(KEY_VOLUME, v.coerceIn(0, max), 0, max))
                }
            }
            if (sound.isNotEmpty()) add(SettingGroup("kz_sound", SettingTab.SOUND, sound))
            val device = buildList<Setting> {
                advName?.let { add(Setting.Text(KEY_DEVICE_NAME, it, KzWire.RCSP_DEVICE_NAME_MAX)) }
                mic?.let { m -> add(Setting.Choice(KEY_MIC_CHANNEL, KzTables.MIC_CHANNELS[m], KzTables.MIC_CHANNELS.values.toList())) }
                if (ledKnown) {
                    for ((scene, effect) in leds) {
                        val sceneName = KzTables.LED_SCENES[scene] ?: continue
                        val key = "kz_led_$sceneName"
                        add(Setting.Information(key, KzTables.LED_EFFECTS[effect] ?: "effect_$effect"))
                    }
                }
                inEar?.let { add(Setting.Information(KEY_IN_EAR, it.toString())) }
                language?.let { add(Setting.Information(KEY_LANGUAGE, it)) }
                advBattery?.let { bytes ->
                    val left = bytes.getOrNull(0)
                    if (left != null) add(Setting.Information(KEY_CHARGING_LEFT, if (left and 0x80 != 0) "charging" else "not_charging"))
                    val right = bytes.getOrNull(1)
                    if (right != null) add(Setting.Information(KEY_CHARGING_RIGHT, if (right and 0x80 != 0) "charging" else "not_charging"))
                    val case = bytes.getOrNull(2)
                    if (case != null) add(Setting.Information(KEY_CHARGING_CASE, if (case and 0x80 != 0) "charging" else "not_charging"))
                }
                if (targetSeen && findSupported != false) add(Setting.Action(KEY_FIND, findActive))
            }
            if (device.isNotEmpty()) add(SettingGroup("kz_device", SettingTab.DEVICE, device))
            if (keyKnown && keys.isNotEmpty()) add(SettingGroup("kz_controls", SettingTab.CONTROLS, keyRows()))
        }

    public companion object {
        public const val KEY_NOISE_LEVEL: String = "kz_noise_level"
        public const val KEY_NOISE_CLOSE: String = "kz_noise_close"
        public const val KEY_NOISE_ANC: String = "kz_noise_anc"
        public const val KEY_NOISE_TRANSPARENCY: String = "kz_noise_transparency"
        public const val KEY_HIGH: String = "kz_high"
        public const val KEY_BASS: String = "kz_bass"
        public const val KEY_VOLUME: String = "kz_volume"
        public const val KEY_DEVICE_NAME: String = "kz_device_name"
        public const val KEY_MIC_CHANNEL: String = "kz_mic_channel"
        public const val KEY_IN_EAR: String = "kz_in_ear_detection"
        public const val KEY_LANGUAGE: String = "kz_language"
        public const val KEY_CHARGING_LEFT: String = "kz_charging_left"
        public const val KEY_CHARGING_RIGHT: String = "kz_charging_right"
        public const val KEY_CHARGING_CASE: String = "kz_charging_case"
        public const val KEY_FIND: String = "kz_find"
        public const val KEY_PREFIX: String = "kz_key_"
        private val NOISE_TOGGLES = linkedMapOf(KEY_NOISE_CLOSE to 0, KEY_NOISE_ANC to 1, KEY_NOISE_TRANSPARENCY to 2)
        private val SYS_INFO_MASKS = setOf(
            KzWire.RCSP_MASK_BATTERY, KzWire.RCSP_MASK_VOLUME, KzWire.RCSP_MASK_EQ_PRESET_VALUE,
            KzWire.RCSP_MASK_HIGH_BASS, KzWire.RCSP_MASK_CURRENT_VOICE, KzWire.RCSP_MASK_ALL_VOICE,
        )
        private val ADV_MASKS = setOf(KzWire.RCSP_MASK_ALL, KzWire.RCSP_MASK_BATTERY.toLong(), 0x400L)
    }

    /** The equalizer JCSP reports: seven presets over ten bands and a custom curve (mode 6) of ten signed gains. */
    internal fun eqFrameData(mode: Int, gains: List<Int>): ByteArray = KzRcsp.setEq(mode, gains)

    internal fun eqWillWrite(mode: Int, gains: List<Int>) {
        eqMode = mode
        eqDynamic = false
        eqGains = gains
    }
}

/** The JieLi equalizer of [KzJieLiTalk]: presets 0 to 6 with the app's cache curves where the earbuds do not report them, and the custom curve as attr4. */
public class KzJieLiEq internal constructor(private val session: KzJieLiTalk) : KzEq {
    override val eqBandsHz: List<Int> get() = session.eqFreqs.ifEmpty { KzTables.EQ_FREQUENCIES_HZ }

    override val eqRangeDb: Int get() = KzWire.RCSP_HIGH_BASS_LIMIT

    override val eqPresetNames: List<String> get() = KzTables.EQ_PRESET_NAMES

    override val eqPresetGains: Map<String, List<Double>> get() = KzTables.EQ_PRESET_NAMES.mapIndexed { i, name ->
        val gains = session.eqPresets[i] ?: KzTables.EQ_PRESET_GAINS.getOrNull(i) ?: List(eqBandsHz.size) { 0 }
        name to gains.map { it.toDouble() }
    }.toMap()

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val index = KzTables.EQ_PRESET_NAMES.indexOf(name)
        if (index < 0) return null
        val gains = (session.eqPresets[index] ?: KzTables.EQ_PRESET_GAINS.getOrNull(index) ?: List(eqBandsHz.size) { 0 }).let { g ->
            if (g.size == eqBandsHz.size) g else List(eqBandsHz.size) { g.getOrNull(it) ?: 0 }
        }
        return write(index, gains)
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        if (!available) return null
        val bands = eqBandsHz.size
        val full = List(bands) { gains.getOrNull(it) ?: 0 }
        return write(KzWire.RCSP_EQ_CUSTOM_MODE, full)
    }

    private fun write(mode: Int, gains: List<Int>): List<ByteArray> {
        val clipped = gains.map { it.coerceIn(-128, 127) }
        session.eqWillWrite(mode, clipped)
        return listOf(session.eqFrameData(mode, clipped), KzRcsp.getSysInfo(KzWire.RCSP_MASK_EQ_PRESET_VALUE))
    }

    override val eqReport: BandEqReport?
        get() {
            val mode = session.eqMode ?: return null
            val gains = session.eqGains ?: return null
            val bands = eqBandsHz.size
            val full = List(bands) { gains.getOrNull(it) ?: 0 }
            val name = KzTables.EQ_PRESET_NAMES.getOrNull(mode)
            return BandEqReport(name, full, full.map { it.toDouble() })
        }

    override val eqConfirmed: Boolean get() = false

    override val eqRestoresOnConnect: Boolean get() = false

    override val eqReportsCustom: Boolean get() = true

    override val eqReportsState: Boolean get() = true

    override val available: Boolean get() = session.eqMode != null || session.eqPresets.isNotEmpty()
}
