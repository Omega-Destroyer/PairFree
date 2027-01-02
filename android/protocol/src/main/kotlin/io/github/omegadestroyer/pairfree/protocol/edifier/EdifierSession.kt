package io.github.omegadestroyer.pairfree.protocol.edifier

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.PowerActions
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * Edifier's EC frames (docs/edifier/PROTOCOL.md; CommandBean.kt, CommandManager.kt, CommandFrameUtil.kt). The app always
 * sends header 0xAA; the earbuds answer with 0xBB or 0xCC. Byte 1 is the app code (0xEC for most commands PairFree
 * sends; 0xED for [EdifierCommands.MIC_SENSITIVITY] and [EdifierCommands.EQUAL_LOUDNESS], sent through [ed]), byte 2
 * the command index, bytes 3-4 the big-endian payload length, then the payload (every byte XOR 0xA5 when
 * [encrypted], CommandManager.encryptPayload/decryptPayload: obfuscation, not a key), then a 1-byte checksum, the
 * sum of every earlier byte (CommandManager.addCRC).
 * [EdifierDevices.V1] lists the models whose app instead uses an older, shorter frame (bleVersion 1, [isV1]): no app
 * code byte, never encrypted, and a 2-byte big-endian checksum starting from a base constant (CommandManager.addCRC,
 * AudiophileProtocolBridge.smali's `V1_CRC_BASE = 0x2019` = 8217).
 *
 * A message here, before [bytes] frames it, is `[appCode, commandIndex, ...payload]` (the appCode byte is ignored by
 * [bytesV1], which never puts an app-code byte on the wire).
 */
public class EdifierSession(
    /** True for a true-wireless pair (battery over [EdifierCommands.BATTERY_TWS]); false for a single speaker, headphone or neckband ([EdifierCommands.BATTERY_SINGLE]). */
    public val isTws: Boolean,
    /** The model's [EdifierDevices.ENCRYPTED] flag. */
    private val encrypted: Boolean = false,
    /** The model's [EdifierDevices.V1] flag: the older, shorter bleVersion-1 frame instead of the version-2 frame every other model uses. */
    private val isV1: Boolean = false,
) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 1_500L, gapMs = 50L, pollMs = 30_000L)

    private val flags = mutableMapOf<String, Int>()
    private var bluetoothName: String? = null
    private var bluetoothAddress: String? = null
    private var autoOffMinutes: Int? = null
    private var autoPowerOffGroup: Int? = null
    private var bassVolumeDb: Int? = null
    private var buffer = ByteArray(0)

    // Noise control and the equalizer (ProtocolConfigurations.getANC/getEQ, EdifierModeTables): the group (menu) index
    // comes from device_function_query's cached reply, the active mode's index from the anc/eq reply itself.
    private var ancGroupIndex: Int? = null
    private var ancIndex: Int? = null
    private var eqGroupIndex: Int? = null
    private var eqIndex: Int? = null

    // Power-on volume memory (CommandPayloadManager.getPowerOnVolumeMemory): the earbuds' own reply carries the
    // groupIndex, so PairFree need not source it from device_function_query.
    private var powerOnVolumeGroupIndex: Int? = null
    private var powerOnVolumeSame: Boolean? = null

    // FM radio (CommandPayloadManager.getFmFrequency/getFmControl): the tuned frequency, in tenths of a MHz
    // (987 means 98.7 MHz), from either a direct tune or a search result.
    private var fmDeciMhz: Int? = null

    // Heart rate (CommandParseManager.parseHeartRate/HeartRateEarData) and its warning threshold.
    private var heartRateLeftBpm: Int? = null
    private var heartRateRightBpm: Int? = null
    private var heartRateWarningThreshold: Int? = null

    // Blood oxygen (CommandParseManager.parseBloodOxygen/BloodOxygenEarData).
    private var bloodOxygenLeftPercent: Int? = null
    private var bloodOxygenRightPercent: Int? = null

    // Step count (CommandParseManager.parseSportStepData/SportStepOption).
    private var stepCountCurrent: Long? = null

    // Ambient (RGB) light (ProtocolConfigurations.getAmbientLight, EdifierModeTables.AMBIENT_LIGHT): groupIndex and the
    // active effect's own lightIndex both come from the earbuds' own ambient_light_query/_set reply
    // (AmbientLightQueryResponse.groupIndex/currentLightIndex), not device_function_query. The switch entry's own
    // on/off bit is read out of the per-light state array that follows.
    private var ambientLightGroupIndex: Int? = null
    private var ambientLightEffectIndex: Int? = null
    private var ambientLightSwitchOn: Boolean? = null

    // Each non-switch light's own last-reported colour byte triple, brightness and speed (-1 when the group's
    // block carries none), keyed by lightIndex: CommandParseManager reads these from the same query reply (lines
    // 1664-1719 read in full) and the app's own AmbientLightViewModel.setLightIndex resends a target light's own
    // cached bean unchanged when switching effects, rather than a computed default. PairFree does the same, and
    // lets the user adjust the active light's own brightness and speed from the values read here.
    private var ambientLightRaw: Map<Int, IntArray>? = null

    // The ambient light's own auto-off timer (ProtocolConfigurations.getAmbientLightTimers, EdifierModeTables.AMBIENT_LIGHT_TIMERS):
    // its reply carries its own groupIndex (1 or 2), separate from ambientLightGroupIndex above.
    private var ambientLightTimerGroupIndex: Int? = null
    private var ambientLightTimerMinutes: Int? = null

    // The AI agent (CommandPayloadManager.getAiAgentSet/CommandParseManager's ai_agent_query branch): the earbuds' own
    // reply says which of the two modes they speak (1 voice-interaction, AiAgentVoiceInteractionOption, lines 2064-2143
    // read in full; 2 role + microphone, EdifierModeTables.AI_AGENT_ROLES).
    private var aiAgentMode: Int? = null
    private var aiAgentMicEnabled: Boolean? = null
    private var aiAgentRoleIndex: Int? = null

    // Mode 1's own fields, same 15-byte layout read and written (getAiAgentSet mirrors the query reply byte for
    // byte): avatarIndex and the 8-byte timbreCode are read back and resent unchanged (no source gives their values'
    // meaning); so is the wake-word bitmask (AiWakeupWordEnum's two choices are a fixed Chinese phrase pair with no
    // English sense to offer, `edifier-ai-assistant`). Volume, the broadcast switch, talk mode and wakeup response
    // are built.
    private var aiAgentVoiceAvatarIndex: Int? = null
    private var aiAgentVoiceTimbreCode: Long? = null
    private var aiAgentVoiceWakeWordBitmask: Int? = null
    private var aiAgentVoiceVolume: Int? = null
    private var aiAgentVoiceBroadcast: Boolean? = null
    private var aiAgentVoiceTalkModeIndex: Int? = null
    private var aiAgentVoiceWakeupRespondIndex: Int? = null

    // Hot news playback (CommandPayloadManager.getHotNewsSettings, EdifierModeTables.HOT_NEWS_MODES).
    private var hotNewsEnabled: Boolean? = null
    private var hotNewsModeIndex: Int? = null
    private var hotNewsPushMinutes: Int? = null

    // Bass output (CommandParseManager.parseBassOutput): byte 0 of the device's own reply is the real discriminator
    // (0 Ratio, 1 HighPass, 2 LowCutoff), a different numbering space from ProtocolConfigurations.getBassOutputFilter's
    // own groupIndex parameter. PairFree offers the Ratio variant only this pass (EdifierModeTables.BASS_OUTPUT_RATIOS).
    private var bassOutputKind: Int? = null
    private var bassOutputRatioIndex: Int? = null

    // Touch/gesture control (ProtocolConfigurations.getControl, EdifierModeTables.TOUCH_CONTROL): the groupIndex comes
    // from device_function_query's own byte 16 (DeviceFunctionQueryResponse.tap); each gesture the model's groupIndex
    // table lists is then queried and set one at a time (CommandIndex.getTapQuery/getTapSet), gestureValue being
    // TOUCH_GESTURE_VALUES's own wire value. PairFree sends only actions with no functionChildIndex.
    private var touchGroupIndex: Int? = null
    private var queriedTouchGroupIndex: Int? = null
    private val touchAssignments = mutableMapOf<String, Pair<Int, Int?>>()
    private val pendingOutbox = mutableListOf<ByteArray>()

    /** A device in the earbuds' pairing record (`pairing_record_query`): its name and address, and whether it is connected. */
    private class Peer(val name: String, val mac: ByteArray, val connected: Boolean)

    private var peers: List<Peer> = emptyList()
    private var peersAsked = false

    override fun start(): List<ByteArray> = listOf(
        ec(batteryCommand.get),
        ec(cmd(EdifierCommands.BLUETOOTH_NAME).get),
        ec(cmd(EdifierCommands.BLUETOOTH_ADDRESS).get),
        ec(cmd(EdifierCommands.VOICE_CONTROL).get),
        ec(cmd(EdifierCommands.LDAC).get),
        ec(cmd(EdifierCommands.LHDC).get),
        ec(cmd(EdifierCommands.WIND_NOISE_REDUCTION).get),
        ec(cmd(EdifierCommands.HEARING_PROTECTION).get),
        ec(cmd(EdifierCommands.IN_EAR_DETECTION).get),
        ec(cmd(EdifierCommands.MULTIPOINT).get),
        ec(cmd(EdifierCommands.NO_AUDIO_AUTO_OFF).get),
        ec(cmd(EdifierCommands.AUTO_POWER_OFF).get),
        ec(cmd(EdifierCommands.SMART_LIGHT).get),
        ec(cmd(EdifierCommands.MICROPHONE_SWITCH).get),
        ed(cmd(EdifierCommands.MIC_SENSITIVITY).get),
        ec(cmd(EdifierCommands.BASS_VOLUME).get),
        ec(cmd(EdifierCommands.DEVICE_FUNCTION_QUERY).get),
        ec(cmd(EdifierCommands.ANC).get),
        ec(cmd(EdifierCommands.EQ).get),
        ec(cmd(EdifierCommands.POWER_ON_VOLUME_MEMORY).get),
        ec(cmd(EdifierCommands.FM_STATE).get),
        ec(cmd(EdifierCommands.HEART_RATE_DETECTION).get),
        ec(cmd(EdifierCommands.HEART_RATE_WARNING).get),
        ec(cmd(EdifierCommands.BLOOD_OXYGEN_DETECTION).get),
        ec(cmd(EdifierCommands.STEP_COUNT).get),
        ec(cmd(EdifierCommands.LEGACY_LED).get),
        ed(cmd(EdifierCommands.EQUAL_LOUDNESS).get),
        ec(cmd(EdifierCommands.AMBIENT_LIGHT).get),
        ec(cmd(EdifierCommands.AMBIENT_LIGHT_TIMER).get),
        ed(cmd(EdifierCommands.AI_AGENT).get),
        ed(cmd(EdifierCommands.HOT_NEWS_SETTINGS).get),
        ed(cmd(EdifierCommands.BASS_OUTPUT).get),
    )

    override fun poll(): List<ByteArray> = listOf(ec(batteryCommand.get))

    private val batteryCommand: EdifierCommand get() = cmd(if (isTws) EdifierCommands.BATTERY_TWS else EdifierCommands.BATTERY_SINGLE)

    override fun bytes(message: ByteArray): ByteArray = if (isV1) bytesV1(message) else bytesV2(message)

    private fun bytesV2(message: ByteArray): ByteArray {
        val appCode = message[0].toInt() and 0xFF
        val index = message[1].toInt() and 0xFF
        val inner = message.copyOfRange(2, message.size)
        val payload = if (encrypted) xor(inner) else inner
        val len = payload.size
        val head = byteArrayOf(HEADER_SEND, appCode.toByte(), index.toByte(), ((len shr 8) and 0xFF).toByte(), (len and 0xFF).toByte())
        val body = head + payload
        val checksum = (body.fold(0) { acc, b -> acc + (b.toInt() and 0xFF) } and 0xFF).toByte()
        return body + checksum
    }

    /** CommandBean's sending constructor, bleVersion<=1 branch: `[0xAA, length=payload.size+1, cmdIndex, ...payload, crcHi, crcLo]`, never encrypted. */
    private fun bytesV1(message: ByteArray): ByteArray {
        val index = message[1].toInt() and 0xFF
        val payload = message.copyOfRange(2, message.size)
        val length = payload.size + 1
        val body = byteArrayOf(HEADER_SEND, length.toByte(), index.toByte()) + payload
        val sum = (V1_CRC_BASE + body.fold(0) { acc, b -> acc + (b.toInt() and 0xFF) }) and 0xFFFF
        return body + ((sum shr 8) and 0xFF).toByte() + (sum and 0xFF).toByte()
    }

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val oldGroups = groups
        guarded { consume(bytes) }
        return Fed(state != before || groups != oldGroups)
    }

    private fun consume(bytes: ByteArray) {
        buffer += bytes
        if (isV1) consumeV1() else consumeV2()
    }

    private fun consumeV2() {
        while (true) {
            val start = buffer.indexOfFirst { (it.toInt() and 0xFF) in VALID_HEADERS }
            if (start < 0) { buffer = ByteArray(0); return }
            if (start > 0) buffer = buffer.copyOfRange(start, buffer.size)
            if (buffer.size < 6) return
            val appCode = buffer[1].toInt() and 0xFF
            if (appCode != APP_CODE_EC && appCode != APP_CODE_ED) { buffer = buffer.copyOfRange(1, buffer.size); continue }
            val len = ((buffer[3].toInt() and 0xFF) shl 8) or (buffer[4].toInt() and 0xFF)
            val total = len + 6
            if (total > buffer.size) {
                if (total > MAX_FRAME) buffer = buffer.copyOfRange(1, buffer.size) else return
                continue
            }
            val frame = buffer.copyOfRange(0, total)
            buffer = buffer.copyOfRange(total, buffer.size)
            val sum = frame.copyOfRange(0, total - 1).fold(0) { acc, b -> acc + (b.toInt() and 0xFF) } and 0xFF
            if (sum != (frame[total - 1].toInt() and 0xFF)) continue
            val index = frame[2].toInt() and 0xFF
            val raw = frame.copyOfRange(5, 5 + len)
            read(index, if (encrypted) xor(raw) else raw)
        }
    }

    /** CommandManager.checkDataLength/checkCRC, bleVersion<=1 branch: `[header, length, cmdIndex, ...payload, crcHi, crcLo]`, total = length+4, never encrypted. */
    private fun consumeV1() {
        while (true) {
            val start = buffer.indexOfFirst { (it.toInt() and 0xFF) in VALID_HEADERS }
            if (start < 0) { buffer = ByteArray(0); return }
            if (start > 0) buffer = buffer.copyOfRange(start, buffer.size)
            if (buffer.size < 2) return
            val lengthByte = buffer[1].toInt() and 0xFF
            val total = lengthByte + 4
            if (total > buffer.size) {
                if (total > MAX_FRAME) buffer = buffer.copyOfRange(1, buffer.size) else return
                continue
            }
            val frame = buffer.copyOfRange(0, total)
            buffer = buffer.copyOfRange(total, buffer.size)
            val sum = (V1_CRC_BASE + frame.copyOfRange(0, total - 2).fold(0) { acc, b -> acc + (b.toInt() and 0xFF) }) and 0xFFFF
            val crc = ((frame[total - 2].toInt() and 0xFF) shl 8) or (frame[total - 1].toInt() and 0xFF)
            if (sum != crc) continue
            val index = frame[2].toInt() and 0xFF
            val payload = frame.copyOfRange(3, total - 2)
            read(index, payload)
        }
    }

    private fun read(index: Int, payload: ByteArray) {
        when (index) {
            batteryCommand.get -> if (isTws) readTwsBattery(payload) else readSingleBattery(payload)
            cmd(EdifierCommands.BLUETOOTH_NAME).get -> bluetoothName = decodeName(payload)
            cmd(EdifierCommands.BLUETOOTH_ADDRESS).get -> if (payload.size == 6) {
                bluetoothAddress = payload.joinToString(":") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }
            }
            cmd(EdifierCommands.VOICE_CONTROL).get -> toggle(VOICE_CONTROL, payload)
            cmd(EdifierCommands.LHDC).get -> toggle(LHDC, payload)
            cmd(EdifierCommands.WIND_NOISE_REDUCTION).get -> toggle(WIND_NOISE_REDUCTION, payload)
            cmd(EdifierCommands.NO_AUDIO_AUTO_OFF).get -> toggle(NO_AUDIO_AUTO_OFF, payload)
            cmd(EdifierCommands.LDAC).get -> sharedSwitch(Command.LDAC, payload)
            cmd(EdifierCommands.HEARING_PROTECTION).get -> sharedSwitch(Command.HEARING_PROTECTION, payload)
            cmd(EdifierCommands.IN_EAR_DETECTION).get -> sharedSwitch(Command.IN_EAR_DETECTION, payload)
            cmd(EdifierCommands.MULTIPOINT).get -> sharedSwitch(Command.MULTIPOINT, payload)
            cmd(EdifierCommands.AUTO_POWER_OFF).get -> if (payload.size >= 2) {
                autoOffMinutes = ((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF)
            }
            cmd(EdifierCommands.SMART_LIGHT).get -> if (payload.size >= 2) toggle(SMART_LIGHT, payload.copyOfRange(1, 2))
            cmd(EdifierCommands.MICROPHONE_SWITCH).get -> toggle(MICROPHONE_SWITCH, payload)
            cmd(EdifierCommands.MIC_SENSITIVITY).get -> if (payload.size >= 2) toggle(MIC_SENSITIVITY_ENHANCED, payload.copyOfRange(1, 2))
            cmd(EdifierCommands.BASS_VOLUME).get -> if (payload.size >= 2) {
                bassVolumeDb = (payload[1].toInt() and 0xFF) - 6
            } else if (payload.size == 1) {
                bassVolumeDb = (payload[0].toInt() and 0xFF) - 6
            }
            cmd(EdifierCommands.DEVICE_FUNCTION_QUERY).get -> readDeviceFunction(payload)
            cmd(EdifierCommands.PAIRING_RECORD).get -> readPeers(payload)
            // The earbuds answer a connect, disconnect or delete with a status; the list is read again either way.
            cmd(EdifierCommands.PAIRING_CONNECT).get, cmd(EdifierCommands.PAIRING_DISCONNECT).get, cmd(EdifierCommands.PAIRING_DELETE).get ->
                pendingOutbox.add(ec(cmd(EdifierCommands.PAIRING_RECORD).get))
            cmd(EdifierCommands.ANC).get, cmd(EdifierCommands.ANC).set -> readAnc(payload)
            cmd(EdifierCommands.EQ).get -> readEq(payload)
            cmd(EdifierCommands.POWER_ON_VOLUME_MEMORY).get, cmd(EdifierCommands.POWER_ON_VOLUME_MEMORY).set -> readPowerOnVolume(payload)
            cmd(EdifierCommands.FM_STATE).get, cmd(EdifierCommands.FM_STATE).set -> readFmState(payload)
            cmd(EdifierCommands.HEART_RATE_DETECTION).get -> readHeartRate(payload)
            cmd(EdifierCommands.HEART_RATE_WARNING).get, cmd(EdifierCommands.HEART_RATE_WARNING).set -> readHeartRateWarning(payload)
            cmd(EdifierCommands.BLOOD_OXYGEN_DETECTION).get -> readBloodOxygen(payload)
            cmd(EdifierCommands.STEP_COUNT).get -> readStepCount(payload)
            cmd(EdifierCommands.LEGACY_LED).get -> toggle(LEGACY_LED, payload)
            cmd(EdifierCommands.EQUAL_LOUDNESS).get -> if (payload.size >= 2) toggle(EQUAL_LOUDNESS, payload.copyOfRange(1, 2))
            cmd(EdifierCommands.AMBIENT_LIGHT).get -> readAmbientLight(payload)
            cmd(EdifierCommands.AMBIENT_LIGHT_TIMER).get, cmd(EdifierCommands.AMBIENT_LIGHT_TIMER).set -> readAmbientLightTimer(payload)
            cmd(EdifierCommands.AI_AGENT).get -> readAiAgent(payload)
            cmd(EdifierCommands.HOT_NEWS_SETTINGS).get -> readHotNews(payload)
            cmd(EdifierCommands.BASS_OUTPUT).get -> readBassOutput(payload)
            cmd(EdifierCommands.TAP_CONTROL).get, cmd(EdifierCommands.TAP_CONTROL).set -> readTap(payload)
        }
    }

    /**
     * CommandParserHelper.parseTWSBattery: byte 0 is a peer code (1 left only, 2 right only, 3 both, 4 a single non-TWS
     * device, 5 a speaker, 8/9 one earbud doubled); bytes 1-2 are the left and right percentages, 3 the case. Only the
     * clear one-or-both codes are shown; 4/5/8/9 are rarer shapes this reading has not confirmed.
     */
    private fun readTwsBattery(p: ByteArray) {
        if (p.size < 3) return
        val peer = p[0].toInt() and 0xFF
        if (peer == 1 || peer == 3) numberIfPercent(Command.BATTERY_LEFT, p[1])
        if (peer == 2 || peer == 3) numberIfPercent(Command.BATTERY_RIGHT, p[2])
        if (p.size >= 4) numberIfPercent(Command.BATTERY_CASE, p[3])
    }

    /** CommandParserHelper.parseBattery: a single speaker, headphone or neckband answers one percentage byte. */
    private fun readSingleBattery(p: ByteArray) {
        if (p.isNotEmpty()) numberIfPercent(Command.BATTERY_LEFT, p[0])
    }

    private fun numberIfPercent(command: Command, byte: Byte) {
        val v = byte.toInt() and 0xFF
        if (v in 0..100) publish(command, Value.Number(v))
    }

    private fun sharedSwitch(command: Command, payload: ByteArray) {
        if (payload.isEmpty()) return
        val v = payload[0].toInt() and 0xFF
        if (v in 0..1) publish(command, Value.Switch(v == 1))
    }

    private fun toggle(key: String, payload: ByteArray) {
        if (payload.isEmpty()) return
        val v = payload[0].toInt() and 0xFF
        if (v in 0..1) flags[key] = v
    }

    private fun publish(command: Command, value: Value) {
        current = current.copy(values = current.values + (command to value))
    }

    /** BleNameRectifyUtil.parseName: UTF-8 text; PairFree's UTF-8 decoder substitutes a replacement character for a malformed byte instead of dropping it. */
    private fun decodeName(payload: ByteArray): String = if (payload.isEmpty()) "" else payload.decodeToString()

    /** CommandParseManager's pairing_record_query branch: the count, how many of the first ones are connected, then `length, name, address (6)` for each. */
    private fun readPeers(p: ByteArray) {
        if (p.isEmpty()) return
        val connected = if (p.size > 1) p[1].toInt() and 0xFF else 0
        val list = ArrayList<Peer>()
        var at = 2
        while (at < p.size) {
            val length = p[at].toInt() and 0xFF
            if (length <= MAC || at + 1 + length > p.size) break
            val name = p.copyOfRange(at + 1, at + 1 + length - MAC).decodeToString().trim { it <= ' ' || it == '\u0000' }
            list.add(Peer(name, p.copyOfRange(at + 1 + length - MAC, at + 1 + length), list.size < connected))
            at += length + 1
        }
        peers = list
    }

    /** The name a device is listed by; the end of its address tells two of one name apart, and stands in for a missing name. */
    private fun peerLabel(p: Peer): String {
        val tail = p.mac.takeLast(2).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }
        return when {
            p.name.isEmpty() -> "?? $tail"
            peers.count { it.name == p.name } > 1 -> "${p.name} ($tail)"
            else -> p.name
        }
    }

    private fun peerRows(): List<Setting> {
        val off = peers.filter { !it.connected }.map(::peerLabel)
        val on = peers.filter { it.connected }.map(::peerLabel)
        return buildList {
            if (off.isNotEmpty()) add(Setting.Choice(PEER_CONNECT, null, off))
            if (on.isNotEmpty()) add(Setting.Choice(PEER_DISCONNECT, null, on))
            if (peers.isNotEmpty()) add(Setting.Choice(PEER_DELETE, null, peers.map(::peerLabel)))
        }
    }

    private fun peerChange(key: String, label: String): List<ByteArray>? {
        val target = peers.firstOrNull { peerLabel(it) == label } ?: return null
        val command = when (key) {
            PEER_CONNECT -> EdifierCommands.PAIRING_CONNECT
            PEER_DISCONNECT -> EdifierCommands.PAIRING_DISCONNECT
            else -> EdifierCommands.PAIRING_DELETE
        }
        return listOf(ec(cmd(command).get, *IntArray(MAC) { target.mac[it].toInt() and 0xFF }))
    }

    /** DeviceFunctionQueryResponse's constructor: byte 0 bits 0-3 the noise-control groupIndex, byte 9 the auto power-off timer's, byte 13 the equalizer's, byte 16 the touch-control groupIndex (`this.tap = payload[16] & 255`). */
    private fun readDeviceFunction(p: ByteArray) {
        if (p.isNotEmpty()) {
            val nc = p[0].toInt() and 0x0F
            ancGroupIndex = if (nc > 0) nc else null
        }
        if (p.size >= 10) autoPowerOffGroup = p[9].toInt() and 0xFF
        if (p.size >= 14) {
            val eqGroup = p[13].toInt() and 0xFF
            eqGroupIndex = if (eqGroup > 0) eqGroup else null
        }
        // Byte 22 bit 6: the model keeps a pairing record (isSupportBluetoothPairRecord).
        if (p.size >= 23 && (p[22].toInt() shr 6) and 1 == 1 && !peersAsked) {
            peersAsked = true
            pendingOutbox.add(ec(cmd(EdifierCommands.PAIRING_RECORD).get))
        }
        if (p.size >= 17) {
            val tapGroup = (p[16].toInt() and 0xFF).takeIf { it > 0 }
            touchGroupIndex = tapGroup
            if (tapGroup != null && tapGroup != queriedTouchGroupIndex) {
                val options = EdifierModeTables.TOUCH_CONTROL[tapGroup]
                if (options != null) {
                    val c = cmd(EdifierCommands.TAP_CONTROL)
                    for (opt in options) {
                        val gestureValue = EdifierModeTables.TOUCH_GESTURE_VALUES[opt.gesture] ?: continue
                        pendingOutbox.add(ec(c.get, gestureValue))
                    }
                    queriedTouchGroupIndex = tapGroup
                }
            }
        }
    }

    /**
     * CommandParseManager's shared tap_query/tap_set branch (lines 2056-2062, read in full): byte 0 the gesture's own
     * wire value ([EdifierModeTables.TOUCH_GESTURE_VALUES]), byte 1 the action's literal index in the model's own
     * [EdifierModeTables.TOUCH_CONTROL] list for the gesture, byte 2 (optional) a child index this reading does not use.
     */
    private fun readTap(p: ByteArray) {
        if (p.size < 2) return
        val gestureValue = p[0].toInt() and 0xFF
        val itemIndex = p[1].toInt() and 0xFF
        val childIndex = if (p.size > 2) p[2].toInt() and 0xFF else null
        val gesture = TAP_GESTURE_NAMES[gestureValue] ?: return
        touchAssignments[gesture] = itemIndex to childIndex
    }

    /** CommandParseManager's anc_query/anc_set branch: byte 0 the groupIndex the earbuds themselves report, byte 1 the active mode's index in [EdifierModeTables.ANC_MODES]. */
    private fun readAnc(p: ByteArray) {
        if (p.size < 2) return
        ancGroupIndex = (p[0].toInt() and 0xFF).takeIf { it > 0 } ?: ancGroupIndex
        ancIndex = p[1].toInt() and 0xFF
    }

    /** CommandParseManager's eq_query branch: byte 0 the active preset's index in [EdifierModeTables.EQ_MODES], keyed by [eqGroupIndex] (from device_function_query, not this reply). */
    private fun readEq(p: ByteArray) {
        if (p.isEmpty()) return
        eqIndex = p[0].toInt() and 0xFF
    }

    /** CommandPayloadManager.getPowerOnVolumeMemory / its read-side parse: byte 0 the groupIndex the earbuds themselves report, byte 1 whether the remembered-volume mode is active. */
    private fun readPowerOnVolume(p: ByteArray) {
        if (p.size < 2) return
        powerOnVolumeGroupIndex = p[0].toInt() and 0xFF
        powerOnVolumeSame = (p[1].toInt() and 0xFF) == 1
    }

    /** CommandParseManager's fm_state_query/fm_control branch: payload[0]==0 a tuned frequency (bytes 1-2), 1-3 a search result (state byte 1, frequency bytes 2-3). */
    private fun readFmState(p: ByteArray) {
        if (p.isEmpty()) return
        val mode = p[0].toInt() and 0xFF
        when {
            mode == 0 && p.size >= 3 -> fmDeciMhz = parseFmFrequency(p[1], p[2])
            mode in 1..3 && p.size >= 4 -> fmDeciMhz = parseFmFrequency(p[2], p[3])
        }
    }

    private fun parseFmFrequency(whole: Byte, tenth: Byte): Int? {
        val w = whole.toInt() and 0xFF
        val t = tenth.toInt() and 0xFF
        val deci = w * 10 + t
        return deci.takeIf { it in FM_MIN_DECI_MHZ..FM_MAX_DECI_MHZ }
    }

    /**
     * CommandParseManager.parseHeartRate: byte 0 a stereo(0)/mono(1) flag, byte 1 the switch; mono (length 8) carries
     * one HeartRateEarData(state, heartRate, interval, pressure) at bytes 2-6 (heartRate at byte 3); stereo
     * (length 12) carries a second at bytes 7-11 (heartRate at byte 8).
     */
    private fun readHeartRate(p: ByteArray) {
        if (p.size < 2) return
        toggle(HEART_RATE_DETECTION, p.copyOfRange(1, 2))
        if (p.size >= 8) heartRateLeftBpm = (p[3].toInt() and 0xFF).takeIf { it in 0..250 }
        heartRateRightBpm = if (p.size >= 12) (p[8].toInt() and 0xFF).takeIf { it in 0..250 } else null
    }

    /** CommandParseManager's heart_rate_warning_query/set branch: payload[0]==0 carries byte 1 the switch, byte 2 the threshold. */
    private fun readHeartRateWarning(p: ByteArray) {
        if (p.size < 3 || (p[0].toInt() and 0xFF) != 0) return
        toggle(HEART_RATE_WARNING, p.copyOfRange(1, 2))
        heartRateWarningThreshold = p[2].toInt() and 0xFF
    }

    /**
     * CommandParseManager.parseBloodOxygen: byte 0 a stereo(0)/mono(1) flag, byte 1 the switch; mono (length 8)
     * carries one BloodOxygenEarData(state, oxygenPercent, heartRate, respiratoryRate) at bytes 2-5 (oxygen at
     * byte 3); stereo (length 10) carries a second at bytes 6-9 (oxygen at byte 7).
     */
    private fun readBloodOxygen(p: ByteArray) {
        if (p.size < 2) return
        toggle(BLOOD_OXYGEN_DETECTION, p.copyOfRange(1, 2))
        if (p.size >= 8) bloodOxygenLeftPercent = (p[3].toInt() and 0xFF).takeIf { it in 0..100 }
        bloodOxygenRightPercent = if (p.size >= 10) (p[7].toInt() and 0xFF).takeIf { it in 0..100 } else null
    }

    /** CommandParseManager.parseSportStepData: byte 0 is SportState; 0-3 means Aggregated (currentSteps, 4 big-endian bytes at 1-4), else Stereo (left/right current+total, shown here as their sum). */
    private fun readStepCount(p: ByteArray) {
        if (p.isEmpty()) return
        val state = p[0].toInt() and 0xFF
        stepCountCurrent = if (state in 0..3) {
            bigEndianLong(p, 1, 4)
        } else {
            val left = bigEndianLong(p, 1, 4)
            val right = bigEndianLong(p, 9, 4)
            if (left != null && right != null) left + right else left ?: right
        }
    }

    private fun bigEndianLong(p: ByteArray, offset: Int, length: Int): Long? {
        if (p.size < offset + length) return null
        var v = 0L
        for (i in 0 until length) v = (v shl 8) or (p[offset + i].toLong() and 0xFF)
        return v
    }

    /**
     * CommandParseManager's ambient_light_query branch (AmbientLightQueryResponse): byte 0 the groupIndex, byte 1 the
     * active effect's own lightIndex (`currentLightIndex`), then one state block per configured light (6 bytes, or 7
     * when the group's own block size carries a speed byte, uniformly for every light in the group, not only the
     * ones [EdifierModeTables.AmbientLightEffect.hasSpeed] marks): each block is [lightIndex, b1, b2, b3, brightness,
     * speed?], where the switch entry's own b3 is its on/off (`AmbientLightSwitch(byteValue27 == 1)`) and every other
     * entry's b1/b2/b3 is either a free RGB triple or, on a `ColorOption.Option` entry, b1 alone as a fixed preset
     * index (`AmbientLightOption`/`AmbientLightColor`, lines 1664-1719 read in full). PairFree does not yet tell
     * the two apart (`edifier-lighting`; no entry in [EdifierModeTables.AmbientLightEffect] says which a given
     * light is), so b1/b2/b3 are kept and resent byte for byte, never built as a colour control.
     */
    private fun readAmbientLight(p: ByteArray) {
        if (p.size < 2) return
        val group = p[0].toInt() and 0xFF
        val entries = EdifierModeTables.AMBIENT_LIGHT[group] ?: return
        ambientLightGroupIndex = group
        val current = p[1].toInt() and 0xFF
        ambientLightEffectIndex = current.takeIf { idx -> entries.any { it.lightIndex == idx && !it.isSwitch } }
        val remaining = p.size - 2
        if (remaining <= 0 || entries.isEmpty()) return
        val blockSize = (remaining / entries.size).takeIf { it > 0 } ?: remaining
        if (blockSize <= 0) return
        val count = remaining / blockSize
        val raw = mutableMapOf<Int, IntArray>()
        for (i in 0 until count) {
            val off = 2 + i * blockSize
            if (off + 4 > p.size) break
            val lightIndex = p[off].toInt() and 0xFF
            val entry = entries.firstOrNull { it.lightIndex == lightIndex } ?: continue
            if (entry.isSwitch) {
                ambientLightSwitchOn = (p[off + 3].toInt() and 0xFF) == 1
            } else {
                val b1 = p[off + 1].toInt() and 0xFF
                val b2 = p[off + 2].toInt() and 0xFF
                val b3 = p[off + 3].toInt() and 0xFF
                val brightness = if (off + 4 < p.size) p[off + 4].toInt() and 0xFF else 0
                val speed = if (blockSize >= 7 && off + 5 < p.size) p[off + 5].toInt() and 0xFF else -1
                raw[lightIndex] = intArrayOf(b1, b2, b3, brightness, speed)
            }
        }
        if (raw.isNotEmpty()) ambientLightRaw = raw
    }

    /** CommandParseManager's ambient_light_timer_query/_set branch: payload size 2, byte 0 groupIndex, byte 1 timeIndex if it matches one of [EdifierModeTables.AMBIENT_LIGHT_TIMERS]' known pairs for that group, else the whole 2 bytes are a raw big-endian minutes value (a custom timer this reading does not offer setting, only showing). */
    private fun readAmbientLightTimer(p: ByteArray) {
        if (p.size != 2) return
        val group = p[0].toInt() and 0xFF
        val timeIndex = p[1].toInt() and 0xFF
        val known = AMBIENT_LIGHT_TIMER_MINUTES[group]?.get(timeIndex)
        if (known != null) {
            ambientLightTimerGroupIndex = group
            ambientLightTimerMinutes = known
        } else {
            ambientLightTimerGroupIndex = null
            ambientLightTimerMinutes = ((p[0].toInt() and 0xFF) shl 8) or (p[1].toInt() and 0xFF)
        }
    }

    /**
     * CommandParseManager's ai_agent_query branch: byte 0 which mode the earbuds speak (1 voice-interaction; 2
     * role+microphone). Mode 2's own byte 1 the microphone switch, byte 2 the role's index in
     * [EdifierModeTables.AI_AGENT_ROLES] (default 1 when absent). Mode 1's own byte 1 avatarIndex, bytes 2-9 an
     * 8-byte big-endian timbreCode, byte 10 volume (1-10, default 1), byte 11 the broadcast switch, byte 12 an
     * 8-bit wake-word bitmask, byte 13 the talk mode's index in [EdifierModeTables.AI_TALK_MODES], byte 14 the
     * wakeup response's index in [EdifierModeTables.AI_WAKEUP_RESPONDS] (lines 2064-2143 read in full).
     */
    private fun readAiAgent(p: ByteArray) {
        if (p.isEmpty()) return
        val mode = p[0].toInt() and 0xFF
        aiAgentMode = mode
        if (mode == 2) {
            aiAgentMicEnabled = p.size > 1 && (p[1].toInt() and 0xFF) == 1
            aiAgentRoleIndex = if (p.size > 2) p[2].toInt() and 0xFF else 1
        } else {
            aiAgentMicEnabled = null
            aiAgentRoleIndex = null
        }
        if (mode == 1) {
            aiAgentVoiceAvatarIndex = if (p.size > 1) p[1].toInt() and 0xFF else 0
            aiAgentVoiceTimbreCode = if (p.size >= 10) {
                var v = 0L
                for (i in 2..9) v = (v shl 8) or (p[i].toLong() and 0xFFL)
                v
            } else 0L
            aiAgentVoiceVolume = if (p.size > 10) p[10].toInt() and 0xFF else 1
            aiAgentVoiceBroadcast = p.size > 11 && (p[11].toInt() and 0xFF) == 1
            aiAgentVoiceWakeWordBitmask = if (p.size > 12) p[12].toInt() and 0xFF else 0
            aiAgentVoiceTalkModeIndex = if (p.size > 13) p[13].toInt() and 0xFF else 0
            aiAgentVoiceWakeupRespondIndex = if (p.size > 14) p[14].toInt() and 0xFF else null
        } else {
            aiAgentVoiceAvatarIndex = null
            aiAgentVoiceTimbreCode = null
            aiAgentVoiceVolume = null
            aiAgentVoiceBroadcast = null
            aiAgentVoiceWakeWordBitmask = null
            aiAgentVoiceTalkModeIndex = null
            aiAgentVoiceWakeupRespondIndex = null
        }
    }

    /**
     * Mode 1's full 15-byte set frame (`getAiAgentSet`'s `AiAgentVoiceInteractionOption` branch), resending
     * avatarIndex, timbreCode and the wake-word bitmask unchanged and the given [volume], [broadcast], [talkModeIndex]
     * and [wakeupRespondIndex] for the rest; null while any of mode 1's own fields has not been read yet.
     */
    private fun aiAgentVoiceFrame(volume: Int, broadcast: Boolean, talkModeIndex: Int, wakeupRespondIndex: Int): List<ByteArray>? {
        if (aiAgentMode != 1) return null
        val avatar = aiAgentVoiceAvatarIndex ?: return null
        val timbre = aiAgentVoiceTimbreCode ?: return null
        val bitmask = aiAgentVoiceWakeWordBitmask ?: return null
        val c = cmd(EdifierCommands.AI_AGENT)
        val setIndex = c.set ?: return null
        val timbreBytes = (7 downTo 0).map { ((timbre shr (it * 8)) and 0xFFL).toInt() }
        val payload = (listOf(1, avatar) + timbreBytes + listOf(volume, if (broadcast) 1 else 0, bitmask, talkModeIndex, wakeupRespondIndex)).toIntArray()
        return listOf(ed(setIndex, *payload), ed(c.get))
    }

    /** CommandParseManager's hot_news_settings_query branch: payload size 5, byte 0 must be 0, byte 1 the switch, byte 2 the mode's index in [EdifierModeTables.HOT_NEWS_MODES], bytes 3-4 the push time in minutes (big-endian). */
    private fun readHotNews(p: ByteArray) {
        if (p.size != 5 || (p[0].toInt() and 0xFF) != 0) return
        hotNewsEnabled = (p[1].toInt() and 0xFF) == 1
        hotNewsModeIndex = p[2].toInt() and 0xFF
        hotNewsPushMinutes = ((p[3].toInt() and 0xFF) shl 8) or (p[4].toInt() and 0xFF)
    }

    /** CommandParseManager.parseBassOutput: byte 0 the real discriminator (0 Ratio, byte 1 its ratio index in [EdifierModeTables.BASS_OUTPUT_RATIOS]; 1 HighPass; 2 LowCutoff), read in full. PairFree reads and offers the Ratio variant only this pass. */
    private fun readBassOutput(p: ByteArray) {
        if (p.size < 2) return
        val kind = p[0].toInt() and 0xFF
        bassOutputKind = kind
        bassOutputRatioIndex = if (kind == 0) p[1].toInt() and 0xFF else null
    }

    override val groups: List<SettingGroup> get() = buildList {
        val device = buildList {
            bluetoothName?.let { add(Setting.Information(BLUETOOTH_NAME, it)) }
            bluetoothAddress?.let { add(Setting.Information(BLUETOOTH_ADDRESS, it)) }
            flags[VOICE_CONTROL]?.let { add(Setting.Toggle(VOICE_CONTROL, it == 1)) }
            flags[LHDC]?.let { add(Setting.Toggle(LHDC, it == 1)) }
            flags[WIND_NOISE_REDUCTION]?.let { add(Setting.Toggle(WIND_NOISE_REDUCTION, it == 1)) }
            flags[NO_AUDIO_AUTO_OFF]?.let { add(Setting.Toggle(NO_AUDIO_AUTO_OFF, it == 1)) }
            flags[SMART_LIGHT]?.let { add(Setting.Toggle(SMART_LIGHT, it == 1)) }
            flags[MICROPHONE_SWITCH]?.let { add(Setting.Toggle(MICROPHONE_SWITCH, it == 1)) }
            flags[MIC_SENSITIVITY_ENHANCED]?.let { add(Setting.Toggle(MIC_SENSITIVITY_ENHANCED, it == 1)) }
            flags[LEGACY_LED]?.let { add(Setting.Toggle(LEGACY_LED, it == 1)) }
            flags[EQUAL_LOUDNESS]?.let { add(Setting.Toggle(EQUAL_LOUDNESS, it == 1)) }
            bassVolumeDb?.let { add(Setting.Level(BASS_VOLUME, it, BASS_VOLUME_MIN, BASS_VOLUME_MAX)) }
            ancMenu()?.let { menu ->
                val value = ancIndex?.let { i -> menu.firstOrNull { it.first == i } }?.let { EdifierModeTables.splitEnumLabel(it.second) }
                add(Setting.Choice(ANC_MODE, value, menu.map { EdifierModeTables.splitEnumLabel(it.second) }))
            }
            eqMenu()?.let { menu ->
                val value = eqIndex?.let { i -> menu.firstOrNull { it.first == i } }?.let { EdifierModeTables.splitEnumLabel(it.second) }
                add(Setting.Choice(EQ_PRESET, value, menu.map { EdifierModeTables.splitEnumLabel(it.second) }))
            }
            powerOnVolumeSame?.let { add(Setting.Toggle(POWER_ON_VOLUME_SAME, it)) }
            fmDeciMhz?.let { add(Setting.Level(FM_FREQUENCY, it, FM_MIN_DECI_MHZ, FM_MAX_DECI_MHZ)) }
            if (fmDeciMhz != null) {
                add(Setting.Action(FM_SEARCH_UP))
                add(Setting.Action(FM_SEARCH_DOWN))
                add(Setting.Action(FM_SEARCH_FULL_BAND))
            }
            flags[HEART_RATE_DETECTION]?.let { add(Setting.Toggle(HEART_RATE_DETECTION, it == 1)) }
            heartRateLeftBpm?.let { add(Setting.Information(HEART_RATE_LEFT, it.toString())) }
            heartRateRightBpm?.let { add(Setting.Information(HEART_RATE_RIGHT, it.toString())) }
            flags[HEART_RATE_WARNING]?.let { add(Setting.Toggle(HEART_RATE_WARNING, it == 1)) }
            heartRateWarningThreshold?.let { add(Setting.Level(HEART_RATE_WARNING_THRESHOLD, it, HEART_RATE_WARNING_MIN, HEART_RATE_WARNING_MAX)) }
            flags[BLOOD_OXYGEN_DETECTION]?.let { add(Setting.Toggle(BLOOD_OXYGEN_DETECTION, it == 1)) }
            bloodOxygenLeftPercent?.let { add(Setting.Information(BLOOD_OXYGEN_LEFT, it.toString())) }
            bloodOxygenRightPercent?.let { add(Setting.Information(BLOOD_OXYGEN_RIGHT, it.toString())) }
            stepCountCurrent?.let { add(Setting.Information(STEP_COUNT, it.toString())) }
            ambientLightGroupIndex?.let { group ->
                val entries = EdifierModeTables.AMBIENT_LIGHT[group].orEmpty()
                ambientLightSwitchOn?.let { add(Setting.Toggle(AMBIENT_LIGHT_SWITCH, it)) }
                val effects = entries.filterNot { it.isSwitch }
                if (effects.isNotEmpty()) {
                    val value = ambientLightEffectIndex?.let { idx -> effects.firstOrNull { it.lightIndex == idx } }?.let { EdifierModeTables.splitEnumLabel(it.enumName) }
                    add(Setting.Choice(AMBIENT_LIGHT_EFFECT, value, effects.map { EdifierModeTables.splitEnumLabel(it.enumName) }))
                }
                // Brightness and speed, for the active light only, the values its own last query reply gave
                // (ambientLightRaw); the app's own sliders work the same way, one light at a time.
                val activeEntry = ambientLightEffectIndex?.let { idx -> effects.firstOrNull { it.lightIndex == idx } }
                val activeRaw = activeEntry?.let { ambientLightRaw?.get(it.lightIndex) }
                if (activeEntry != null && activeEntry.brightMax > 0 && activeRaw != null) {
                    add(Setting.Level(AMBIENT_LIGHT_BRIGHTNESS, activeRaw[3], activeEntry.brightMin, activeEntry.brightMax))
                }
                if (activeEntry != null && activeEntry.hasSpeed && activeRaw != null && activeRaw[4] >= 0) {
                    add(Setting.Level(AMBIENT_LIGHT_SPEED, activeRaw[4], AMBIENT_LIGHT_SPEED_MIN, AMBIENT_LIGHT_SPEED_MAX))
                }
            }
            ambientLightTimerGroupIndex?.let { group ->
                val menu = AMBIENT_LIGHT_TIMER_MINUTES[group].orEmpty()
                val value = ambientLightTimerMinutes?.takeIf { it in menu.values }?.toString()
                if (menu.isNotEmpty()) add(Setting.Choice(AMBIENT_LIGHT_TIMER, value, menu.values.map(Int::toString)))
            }
            if (ambientLightTimerGroupIndex == null) {
                ambientLightTimerMinutes?.let { add(Setting.Information(AMBIENT_LIGHT_TIMER_RAW, it.toString())) }
            }
            if (aiAgentMode == 2) {
                aiAgentMicEnabled?.let { add(Setting.Toggle(AI_AGENT_MICROPHONE, it)) }
                aiAgentRoleIndex?.let { idx ->
                    val value = EdifierModeTables.AI_AGENT_ROLES.firstOrNull { it.first == idx }?.let { EdifierModeTables.splitEnumLabel(it.second) }
                    add(Setting.Choice(AI_AGENT_ROLE, value, EdifierModeTables.AI_AGENT_ROLES.map { EdifierModeTables.splitEnumLabel(it.second) }))
                }
            }
            if (aiAgentMode == 1) {
                aiAgentVoiceBroadcast?.let { add(Setting.Toggle(AI_AGENT_VOICE_BROADCAST, it)) }
                aiAgentVoiceVolume?.let { add(Setting.Level(AI_AGENT_VOICE_VOLUME, it, AI_AGENT_VOICE_VOLUME_MIN, AI_AGENT_VOICE_VOLUME_MAX)) }
                aiAgentVoiceTalkModeIndex?.let { idx ->
                    val value = EdifierModeTables.AI_TALK_MODES.firstOrNull { it.first == idx }?.let { EdifierModeTables.splitEnumLabel(it.second) }
                    add(Setting.Choice(AI_AGENT_TALK_MODE, value, EdifierModeTables.AI_TALK_MODES.map { EdifierModeTables.splitEnumLabel(it.second) }))
                }
                aiAgentVoiceWakeupRespondIndex?.let { idx ->
                    val value = EdifierModeTables.AI_WAKEUP_RESPONDS.firstOrNull { it.first == idx }?.let { EdifierModeTables.splitEnumLabel(it.second) }
                    add(Setting.Choice(AI_AGENT_WAKEUP_RESPOND, value, EdifierModeTables.AI_WAKEUP_RESPONDS.map { EdifierModeTables.splitEnumLabel(it.second) }))
                }
            }
            hotNewsEnabled?.let { add(Setting.Toggle(HOT_NEWS_ENABLED, it)) }
            hotNewsModeIndex?.let { idx ->
                val value = EdifierModeTables.HOT_NEWS_MODES.firstOrNull { it.first == idx }?.let { EdifierModeTables.splitEnumLabel(it.second) }
                add(Setting.Choice(HOT_NEWS_MODE, value, EdifierModeTables.HOT_NEWS_MODES.map { EdifierModeTables.splitEnumLabel(it.second) }))
            }
            hotNewsPushMinutes?.let { add(Setting.Information(HOT_NEWS_PUSH_MINUTES, it.toString())) }
            if (bassOutputKind == 0) {
                bassOutputRatioIndex?.let { idx ->
                    val value = EdifierModeTables.BASS_OUTPUT_RATIOS.firstOrNull { it.first == idx }?.let { EdifierModeTables.splitEnumLabel(it.second) }
                    add(Setting.Choice(BASS_OUTPUT_RATIO, value, EdifierModeTables.BASS_OUTPUT_RATIOS.map { EdifierModeTables.splitEnumLabel(it.second) }))
                }
            }
            touchGroupIndex?.let { group ->
                EdifierModeTables.TOUCH_CONTROL[group]?.forEach { opt ->
                    val rowKey = TAP_ROW_KEYS[opt.gesture] ?: return@forEach
                    val assigned = touchAssignments[opt.gesture]
                    val value = assigned?.let { (idx, _) -> opt.items.firstOrNull { it.first == idx } }?.let { EdifierModeTables.splitEnumLabel(it.second) }
                    add(Setting.Choice(rowKey, value, opt.items.map { EdifierModeTables.splitEnumLabel(it.second) }))
                }
            }
            autoOffMinutes?.let { m ->
                add(Setting.Information(AUTO_POWER_OFF_MINUTES, m.toString()))
                if (m > 0) add(Setting.Action(AUTO_POWER_OFF_CANCEL))
            }
            autoPowerOffMenu()?.let { menu ->
                val minutesNow = autoOffMinutes
                val value = if (minutesNow != null && minutesNow in menu) minutesNow.toString() else null
                add(Setting.Choice(AUTO_POWER_OFF_CHOICE, value, menu.map(Int::toString)))
            }
            add(Setting.Action(AI_INTERCOM_CASUAL_START))
            add(Setting.Action(AI_INTERCOM_CASUAL_STOP))
            add(Setting.Action(AI_INTERCOM_CYCLING_START))
            add(Setting.Action(AI_INTERCOM_CYCLING_STOP))
            add(Setting.Action(AI_INTERCOM_CALL_RECORD_START))
            add(Setting.Action(AI_INTERCOM_CALL_RECORD_STOP))
            add(Setting.Action(MEETING_RECORDING_START))
            add(Setting.Action(MEETING_RECORDING_STOP))
            add(Setting.Action(DISCONNECT))
        }
        if (device.isNotEmpty()) add(SettingGroup("connection", SettingTab.DEVICE, device))
        peerRows().takeIf { it.isNotEmpty() }?.let { add(SettingGroup("edifier_peers", SettingTab.DEVICE, it)) }
        add(SettingGroup(PowerActions.GROUP, SettingTab.DEVICE, listOf(Setting.Action(PowerActions.POWER_OFF))))
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command !in current.values) return null
        if (value !in 0..1) return null
        val c = when (command) {
            Command.LDAC -> cmd(EdifierCommands.LDAC)
            Command.HEARING_PROTECTION -> cmd(EdifierCommands.HEARING_PROTECTION)
            Command.IN_EAR_DETECTION -> cmd(EdifierCommands.IN_EAR_DETECTION)
            Command.MULTIPOINT -> cmd(EdifierCommands.MULTIPOINT)
            else -> return null
        }
        val setIndex = c.set ?: return null
        return listOf(ec(setIndex, value), ec(c.get))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (change is SettingChange.Choice && change.key in PEER_KEYS) return peerChange(change.key, change.option)
        if (change is SettingChange.Toggle) {
            if (change.key == MIC_SENSITIVITY_ENHANCED) {
                if (change.key !in flags) return null
                val c = cmd(EdifierCommands.MIC_SENSITIVITY)
                val setIndex = c.set ?: return null
                val value = if (change.on) 1 else 0
                return listOf(ed(setIndex, 0, value), ed(c.get))
            }
            if (change.key == EQUAL_LOUDNESS) {
                if (change.key !in flags) return null
                val c = cmd(EdifierCommands.EQUAL_LOUDNESS)
                val setIndex = c.set ?: return null
                val value = if (change.on) 1 else 0
                return listOf(ed(setIndex, 0, value), ed(c.get))
            }
            if (change.key == POWER_ON_VOLUME_SAME) {
                val groupIndex = powerOnVolumeGroupIndex ?: return null
                val c = cmd(EdifierCommands.POWER_ON_VOLUME_MEMORY)
                val setIndex = c.set ?: return null
                val flag = if (change.on) 1 else 0
                return listOf(ec(setIndex, groupIndex, flag), ec(c.get))
            }
            if (change.key == HEART_RATE_WARNING) {
                val threshold = heartRateWarningThreshold ?: return null
                val c = cmd(EdifierCommands.HEART_RATE_WARNING)
                val setIndex = c.set ?: return null
                val flag = if (change.on) 1 else 0
                return listOf(ec(setIndex, 0, flag, threshold), ec(c.get))
            }
            if (change.key == AMBIENT_LIGHT_SWITCH) {
                val group = ambientLightGroupIndex ?: return null
                val switchEntry = EdifierModeTables.AMBIENT_LIGHT[group]?.firstOrNull { it.isSwitch } ?: return null
                val c = cmd(EdifierCommands.AMBIENT_LIGHT)
                val setIndex = c.set ?: return null
                val onOff = if (change.on) 1 else 0
                return listOf(ec(setIndex, group, switchEntry.lightIndex, 0, 0, onOff, 0, 0), ec(c.get))
            }
            if (change.key == AI_AGENT_MICROPHONE) {
                if (aiAgentMode != 2) return null
                val role = aiAgentRoleIndex ?: return null
                val c = cmd(EdifierCommands.AI_AGENT)
                val setIndex = c.set ?: return null
                val mic = if (change.on) 1 else 0
                return listOf(ed(setIndex, 2, mic, role), ed(c.get))
            }
            if (change.key == AI_AGENT_VOICE_BROADCAST) {
                val volume = aiAgentVoiceVolume ?: return null
                val talkMode = aiAgentVoiceTalkModeIndex ?: return null
                val wakeupRespond = aiAgentVoiceWakeupRespondIndex ?: return null
                return aiAgentVoiceFrame(volume, change.on, talkMode, wakeupRespond)
            }
            if (change.key == HOT_NEWS_ENABLED) {
                val mode = hotNewsModeIndex ?: return null
                val minutes = hotNewsPushMinutes ?: return null
                val c = cmd(EdifierCommands.HOT_NEWS_SETTINGS)
                val setIndex = c.set ?: return null
                val enabled = if (change.on) 1 else 0
                return listOf(ed(setIndex, 0, enabled, mode, (minutes shr 8) and 0xFF, minutes and 0xFF), ed(c.get))
            }
            val c = TOGGLE_COMMANDS[change.key] ?: return null
            if (change.key !in flags) return null
            val value = if (change.on) 1 else 0
            val setIndex = c.set ?: return null
            return if (change.key == SMART_LIGHT) listOf(ec(setIndex, 0, value), ec(c.get)) else listOf(ec(setIndex, value), ec(c.get))
        }
        if (change is SettingChange.Level && change.key == BASS_VOLUME) {
            if (bassVolumeDb == null) return null
            if (change.value !in BASS_VOLUME_MIN..BASS_VOLUME_MAX) return null
            val c = cmd(EdifierCommands.BASS_VOLUME)
            val setIndex = c.set ?: return null
            return listOf(ec(setIndex, change.value + 6), ec(c.get))
        }
        if (change is SettingChange.Level && change.key == FM_FREQUENCY) {
            if (fmDeciMhz == null) return null
            if (change.value !in FM_MIN_DECI_MHZ..FM_MAX_DECI_MHZ) return null
            val c = cmd(EdifierCommands.FM_STATE)
            val setIndex = c.set ?: return null
            return listOf(ec(setIndex, 0, change.value / 10, change.value % 10), ec(c.get))
        }
        if (change is SettingChange.Level && change.key == HEART_RATE_WARNING_THRESHOLD) {
            val enabled = flags[HEART_RATE_WARNING] == 1
            if (heartRateWarningThreshold == null) return null
            if (change.value !in HEART_RATE_WARNING_MIN..HEART_RATE_WARNING_MAX) return null
            val c = cmd(EdifierCommands.HEART_RATE_WARNING)
            val setIndex = c.set ?: return null
            return listOf(ec(setIndex, 0, if (enabled) 1 else 0, change.value), ec(c.get))
        }
        if (change is SettingChange.Level && change.key == AI_AGENT_VOICE_VOLUME) {
            if (change.value !in AI_AGENT_VOICE_VOLUME_MIN..AI_AGENT_VOICE_VOLUME_MAX) return null
            val broadcast = aiAgentVoiceBroadcast ?: return null
            val talkMode = aiAgentVoiceTalkModeIndex ?: return null
            val wakeupRespond = aiAgentVoiceWakeupRespondIndex ?: return null
            return aiAgentVoiceFrame(change.value, broadcast, talkMode, wakeupRespond)
        }
        if (change is SettingChange.Choice && change.key == ANC_MODE) {
            val groupIndex = ancGroupIndex ?: return null
            val menu = ancMenu() ?: return null
            val entry = menu.firstOrNull { EdifierModeTables.splitEnumLabel(it.second) == change.option } ?: return null
            val c = cmd(EdifierCommands.ANC)
            val setIndex = c.set ?: return null
            return listOf(ec(setIndex, groupIndex, entry.first), ec(c.get))
        }
        if (change is SettingChange.Choice && change.key == EQ_PRESET) {
            val groupIndex = eqGroupIndex ?: return null
            val menu = eqMenu() ?: return null
            val entry = menu.firstOrNull { EdifierModeTables.splitEnumLabel(it.second) == change.option } ?: return null
            val c = cmd(EdifierCommands.EQ)
            val setIndex = c.set ?: return null
            return listOf(ec(setIndex, entry.first), ec(c.get))
        }
        if (change is SettingChange.Choice && change.key == AUTO_POWER_OFF_CHOICE) {
            val menu = autoPowerOffMenu() ?: return null
            val minutes = change.option.toIntOrNull() ?: return null
            if (minutes !in menu) return null
            return if (minutes == 0) {
                listOf(ec(cmd(EdifierCommands.AUTO_POWER_OFF_CANCEL).get), ec(cmd(EdifierCommands.AUTO_POWER_OFF).get))
            } else {
                listOf(ec(cmd(EdifierCommands.AUTO_POWER_OFF).set ?: return null, (minutes shr 8) and 0xFF, minutes and 0xFF), ec(cmd(EdifierCommands.AUTO_POWER_OFF).get))
            }
        }
        if (change is SettingChange.Choice && change.key == AMBIENT_LIGHT_EFFECT) {
            val group = ambientLightGroupIndex ?: return null
            val entries = EdifierModeTables.AMBIENT_LIGHT[group] ?: return null
            val entry = entries.firstOrNull { !it.isSwitch && EdifierModeTables.splitEnumLabel(it.enumName) == change.option } ?: return null
            val c = cmd(EdifierCommands.AMBIENT_LIGHT)
            val setIndex = c.set ?: return null
            // The full 7-byte frame (group, lightIndex, b1, b2, b3, brightness, speed; CommandPayloadManager.getAmbientLight
            // read in full), resending the target light's own last-reported b1/b2/b3/brightness/speed unchanged when
            // they are known (AmbientLightViewModel.setLightIndex does the same), else the entry's own midpoint default.
            val raw = ambientLightRaw?.get(entry.lightIndex)
            val b1 = raw?.get(0) ?: 0
            val b2 = raw?.get(1) ?: 0
            val b3 = raw?.get(2) ?: 0
            val brightness = raw?.get(3) ?: if (entry.brightMax > 0) (entry.brightMin + entry.brightMax) / 2 else 0
            val speed = raw?.get(4)?.takeIf { it >= 0 } ?: if (entry.hasSpeed) 5 else 0
            return listOf(ec(setIndex, group, entry.lightIndex, b1, b2, b3, brightness, speed), ec(c.get))
        }
        if (change is SettingChange.Level && change.key == AMBIENT_LIGHT_BRIGHTNESS) {
            val group = ambientLightGroupIndex ?: return null
            val entries = EdifierModeTables.AMBIENT_LIGHT[group] ?: return null
            val idx = ambientLightEffectIndex ?: return null
            val entry = entries.firstOrNull { it.lightIndex == idx && !it.isSwitch } ?: return null
            if (entry.brightMax <= 0 || change.value !in entry.brightMin..entry.brightMax) return null
            val raw = ambientLightRaw?.get(idx) ?: return null
            val c = cmd(EdifierCommands.AMBIENT_LIGHT)
            val setIndex = c.set ?: return null
            val speed = raw[4].takeIf { it >= 0 } ?: 0
            return listOf(ec(setIndex, group, idx, raw[0], raw[1], raw[2], change.value, speed), ec(c.get))
        }
        if (change is SettingChange.Level && change.key == AMBIENT_LIGHT_SPEED) {
            val group = ambientLightGroupIndex ?: return null
            val entries = EdifierModeTables.AMBIENT_LIGHT[group] ?: return null
            val idx = ambientLightEffectIndex ?: return null
            val entry = entries.firstOrNull { it.lightIndex == idx && !it.isSwitch } ?: return null
            if (!entry.hasSpeed || change.value !in AMBIENT_LIGHT_SPEED_MIN..AMBIENT_LIGHT_SPEED_MAX) return null
            val raw = ambientLightRaw?.get(idx) ?: return null
            if (raw[4] < 0) return null
            val c = cmd(EdifierCommands.AMBIENT_LIGHT)
            val setIndex = c.set ?: return null
            return listOf(ec(setIndex, group, idx, raw[0], raw[1], raw[2], raw[3], change.value), ec(c.get))
        }
        if (change is SettingChange.Choice && change.key == AMBIENT_LIGHT_TIMER) {
            val group = ambientLightTimerGroupIndex ?: return null
            val menu = AMBIENT_LIGHT_TIMER_MINUTES[group] ?: return null
            val minutes = change.option.toIntOrNull() ?: return null
            val timeIndex = menu.entries.firstOrNull { it.value == minutes }?.key ?: return null
            val c = cmd(EdifierCommands.AMBIENT_LIGHT_TIMER)
            val setIndex = c.set ?: return null
            return listOf(ec(setIndex, group, timeIndex), ec(c.get))
        }
        if (change is SettingChange.Choice && change.key == AI_AGENT_ROLE) {
            if (aiAgentMode != 2) return null
            val mic = aiAgentMicEnabled ?: return null
            val entry = EdifierModeTables.AI_AGENT_ROLES.firstOrNull { EdifierModeTables.splitEnumLabel(it.second) == change.option } ?: return null
            val c = cmd(EdifierCommands.AI_AGENT)
            val setIndex = c.set ?: return null
            return listOf(ed(setIndex, 2, if (mic) 1 else 0, entry.first), ed(c.get))
        }
        if (change is SettingChange.Choice && change.key == AI_AGENT_TALK_MODE) {
            val entry = EdifierModeTables.AI_TALK_MODES.firstOrNull { EdifierModeTables.splitEnumLabel(it.second) == change.option } ?: return null
            val volume = aiAgentVoiceVolume ?: return null
            val broadcast = aiAgentVoiceBroadcast ?: return null
            val wakeupRespond = aiAgentVoiceWakeupRespondIndex ?: return null
            return aiAgentVoiceFrame(volume, broadcast, entry.first, wakeupRespond)
        }
        if (change is SettingChange.Choice && change.key == AI_AGENT_WAKEUP_RESPOND) {
            val entry = EdifierModeTables.AI_WAKEUP_RESPONDS.firstOrNull { EdifierModeTables.splitEnumLabel(it.second) == change.option } ?: return null
            val volume = aiAgentVoiceVolume ?: return null
            val broadcast = aiAgentVoiceBroadcast ?: return null
            val talkMode = aiAgentVoiceTalkModeIndex ?: return null
            return aiAgentVoiceFrame(volume, broadcast, talkMode, entry.first)
        }
        if (change is SettingChange.Choice && change.key == HOT_NEWS_MODE) {
            val enabled = hotNewsEnabled ?: return null
            val minutes = hotNewsPushMinutes ?: return null
            val entry = EdifierModeTables.HOT_NEWS_MODES.firstOrNull { EdifierModeTables.splitEnumLabel(it.second) == change.option } ?: return null
            val c = cmd(EdifierCommands.HOT_NEWS_SETTINGS)
            val setIndex = c.set ?: return null
            return listOf(ed(setIndex, 0, if (enabled) 1 else 0, entry.first, (minutes shr 8) and 0xFF, minutes and 0xFF), ed(c.get))
        }
        if (change is SettingChange.Choice && change.key in TAP_ROW_GESTURES) {
            val gesture = TAP_ROW_GESTURES.getValue(change.key)
            val group = touchGroupIndex ?: return null
            val options = EdifierModeTables.TOUCH_CONTROL[group] ?: return null
            val opt = options.firstOrNull { it.gesture == gesture } ?: return null
            val item = opt.items.firstOrNull { EdifierModeTables.splitEnumLabel(it.second) == change.option } ?: return null
            val gestureValue = EdifierModeTables.TOUCH_GESTURE_VALUES[gesture] ?: return null
            val c = cmd(EdifierCommands.TAP_CONTROL)
            val setIndex = c.set ?: return null
            return listOf(ec(setIndex, gestureValue, item.first), ec(c.get, gestureValue))
        }
        if (change is SettingChange.Choice && change.key == BASS_OUTPUT_RATIO) {
            val entry = EdifierModeTables.BASS_OUTPUT_RATIOS.firstOrNull { EdifierModeTables.splitEnumLabel(it.second) == change.option } ?: return null
            val c = cmd(EdifierCommands.BASS_OUTPUT)
            val setIndex = c.set ?: return null
            return listOf(ed(setIndex, 0, entry.first), ed(c.get))
        }
        if (change is SettingChange.Press) {
            return when (change.key) {
                AUTO_POWER_OFF_CANCEL -> if (autoOffMinutes != null) {
                    autoOffMinutes = 0
                    listOf(ec(cmd(EdifierCommands.AUTO_POWER_OFF_CANCEL).get))
                } else null
                FM_SEARCH_UP -> if (fmDeciMhz != null) listOf(ec(cmd(EdifierCommands.FM_STATE).set ?: return null, FM_DIRECTION_UP, 0, 0, 0)) else null
                FM_SEARCH_DOWN -> if (fmDeciMhz != null) listOf(ec(cmd(EdifierCommands.FM_STATE).set ?: return null, FM_DIRECTION_DOWN, 0, 0, 0)) else null
                FM_SEARCH_FULL_BAND -> if (fmDeciMhz != null) listOf(ec(cmd(EdifierCommands.FM_STATE).set ?: return null, FM_DIRECTION_FULL_BAND, 0, 0, 0)) else null
                AI_INTERCOM_CASUAL_START -> listOf(ec(cmd(EdifierCommands.AI_INTERCOM).get, AI_INTERCOM_CASUAL_START_CODE))
                AI_INTERCOM_CASUAL_STOP -> listOf(ec(cmd(EdifierCommands.AI_INTERCOM).get, AI_INTERCOM_CASUAL_STOP_CODE))
                AI_INTERCOM_CYCLING_START -> listOf(ec(cmd(EdifierCommands.AI_INTERCOM).get, AI_INTERCOM_CYCLING_START_CODE))
                AI_INTERCOM_CYCLING_STOP -> listOf(ec(cmd(EdifierCommands.AI_INTERCOM).get, AI_INTERCOM_CYCLING_STOP_CODE))
                AI_INTERCOM_CALL_RECORD_START -> listOf(ec(cmd(EdifierCommands.AI_INTERCOM).get, AI_INTERCOM_CALL_RECORD_START_CODE))
                AI_INTERCOM_CALL_RECORD_STOP -> listOf(ec(cmd(EdifierCommands.AI_INTERCOM).get, AI_INTERCOM_CALL_RECORD_STOP_CODE))
                MEETING_RECORDING_START -> listOf(ec(cmd(EdifierCommands.MEETING_RECORDING_CONTROL).get, 1))
                MEETING_RECORDING_STOP -> listOf(ec(cmd(EdifierCommands.MEETING_RECORDING_CONTROL).get, 0))
                DISCONNECT -> listOf(ec(cmd(EdifierCommands.DISCONNECT).get))
                PowerActions.POWER_OFF -> listOf(ec(cmd(EdifierCommands.POWER_OFF).get))
                else -> null
            }
        }
        return null
    }

    /** CommandParserHelper.getTimedShutdownOptions: the app's fixed per-model menus of auto power-off minutes, keyed by [autoPowerOffGroup] (DeviceFunctionQueryResponse.timerShutdownGroupIndex, byte 9 of the device_function_query reply). Null while the group has not been read, or is 0 (the model does not support a timer). */
    private fun autoPowerOffMenu(): List<Int>? = AUTO_POWER_OFF_MENUS[autoPowerOffGroup]

    /** [EdifierModeTables.ANC_MODES], keyed by [ancGroupIndex] (DeviceFunctionQueryResponse.ncGroupIndex, byte 0 bits 0-3 of device_function_query's reply). */
    private fun ancMenu(): List<Pair<Int, String>>? = EdifierModeTables.ANC_MODES[ancGroupIndex]

    /** [EdifierModeTables.EQ_MODES], keyed by [eqGroupIndex] (DeviceFunctionQueryResponse.eqGroupIndex, byte 13 of device_function_query's reply). */
    private fun eqMenu(): List<Pair<Int, String>>? = EdifierModeTables.EQ_MODES[eqGroupIndex]

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 2) return false
        val index = message[1].toInt() and 0xFF
        if (index == cmd(EdifierCommands.FACTORY_RESET).get) return false
        if (start().any { it.contentEquals(message) }) return true
        if (peersAsked && message.contentEquals(ec(cmd(EdifierCommands.PAIRING_RECORD).get))) return true
        if (PEER_KEYS.any { key -> peers.any { p -> peerChange(key, peerLabel(p))?.any { it.contentEquals(message) } == true } }) return true
        if (message.size == 2 && (index == cmd(EdifierCommands.POWER_OFF).get || index == cmd(EdifierCommands.DISCONNECT).get)) return true
        if (message.size == 2 && index == cmd(EdifierCommands.AUTO_POWER_OFF_CANCEL).get && autoOffMinutes != null) return true
        if (message.contentEquals(ec(cmd(EdifierCommands.MEETING_RECORDING_CONTROL).get, 1))) return true
        if (message.contentEquals(ec(cmd(EdifierCommands.MEETING_RECORDING_CONTROL).get, 0))) return true
        for (code in listOf(
            AI_INTERCOM_CASUAL_START_CODE, AI_INTERCOM_CASUAL_STOP_CODE, AI_INTERCOM_CYCLING_START_CODE,
            AI_INTERCOM_CYCLING_STOP_CODE, AI_INTERCOM_CALL_RECORD_START_CODE, AI_INTERCOM_CALL_RECORD_STOP_CODE,
        )) {
            if (message.contentEquals(ec(cmd(EdifierCommands.AI_INTERCOM).get, code))) return true
        }
        for (command in listOf(Command.LDAC, Command.HEARING_PROTECTION, Command.IN_EAR_DETECTION, Command.MULTIPOINT)) {
            if (command !in current.values) continue
            if (set(command, 0)?.any { it.contentEquals(message) } == true) return true
            if (set(command, 1)?.any { it.contentEquals(message) } == true) return true
        }
        for (key in TOGGLE_COMMANDS.keys) {
            if (key !in flags) continue
            if (change(SettingChange.Toggle(key, true))?.any { it.contentEquals(message) } == true) return true
            if (change(SettingChange.Toggle(key, false))?.any { it.contentEquals(message) } == true) return true
        }
        for (key in listOf(MIC_SENSITIVITY_ENHANCED, EQUAL_LOUDNESS)) {
            if (key !in flags) continue
            if (change(SettingChange.Toggle(key, true))?.any { it.contentEquals(message) } == true) return true
            if (change(SettingChange.Toggle(key, false))?.any { it.contentEquals(message) } == true) return true
        }
        if (powerOnVolumeSame != null) {
            if (change(SettingChange.Toggle(POWER_ON_VOLUME_SAME, true))?.any { it.contentEquals(message) } == true) return true
            if (change(SettingChange.Toggle(POWER_ON_VOLUME_SAME, false))?.any { it.contentEquals(message) } == true) return true
        }
        if (heartRateWarningThreshold != null) {
            if (change(SettingChange.Toggle(HEART_RATE_WARNING, true))?.any { it.contentEquals(message) } == true) return true
            if (change(SettingChange.Toggle(HEART_RATE_WARNING, false))?.any { it.contentEquals(message) } == true) return true
        }
        if (bassVolumeDb != null) {
            for (db in BASS_VOLUME_MIN..BASS_VOLUME_MAX) {
                if (change(SettingChange.Level(BASS_VOLUME, db))?.any { it.contentEquals(message) } == true) return true
            }
        }
        if (fmDeciMhz != null) {
            for (deci in FM_MIN_DECI_MHZ..FM_MAX_DECI_MHZ) {
                if (change(SettingChange.Level(FM_FREQUENCY, deci))?.any { it.contentEquals(message) } == true) return true
            }
            for (key in listOf(FM_SEARCH_UP, FM_SEARCH_DOWN, FM_SEARCH_FULL_BAND)) {
                if (change(SettingChange.Press(key))?.any { it.contentEquals(message) } == true) return true
            }
        }
        if (heartRateWarningThreshold != null) {
            for (bpm in HEART_RATE_WARNING_MIN..HEART_RATE_WARNING_MAX) {
                if (change(SettingChange.Level(HEART_RATE_WARNING_THRESHOLD, bpm))?.any { it.contentEquals(message) } == true) return true
            }
        }
        if (ambientLightSwitchOn != null) {
            if (change(SettingChange.Toggle(AMBIENT_LIGHT_SWITCH, true))?.any { it.contentEquals(message) } == true) return true
            if (change(SettingChange.Toggle(AMBIENT_LIGHT_SWITCH, false))?.any { it.contentEquals(message) } == true) return true
        }
        ambientLightGroupIndex?.let { group ->
            EdifierModeTables.AMBIENT_LIGHT[group]?.filterNot { it.isSwitch }?.forEach { entry ->
                if (change(SettingChange.Choice(AMBIENT_LIGHT_EFFECT, EdifierModeTables.splitEnumLabel(entry.enumName)))?.any { it.contentEquals(message) } == true) return true
            }
            val idx = ambientLightEffectIndex
            val activeEntry = idx?.let { i -> EdifierModeTables.AMBIENT_LIGHT[group]?.firstOrNull { it.lightIndex == i && !it.isSwitch } }
            val activeRaw = idx?.let { ambientLightRaw?.get(it) }
            if (activeEntry != null && activeEntry.brightMax > 0 && activeRaw != null) {
                for (level in activeEntry.brightMin..activeEntry.brightMax step activeEntry.brightStep.coerceAtLeast(1)) {
                    if (change(SettingChange.Level(AMBIENT_LIGHT_BRIGHTNESS, level))?.any { it.contentEquals(message) } == true) return true
                }
            }
            if (activeEntry != null && activeEntry.hasSpeed && activeRaw != null && activeRaw[4] >= 0) {
                for (speed in AMBIENT_LIGHT_SPEED_MIN..AMBIENT_LIGHT_SPEED_MAX) {
                    if (change(SettingChange.Level(AMBIENT_LIGHT_SPEED, speed))?.any { it.contentEquals(message) } == true) return true
                }
            }
        }
        ambientLightTimerGroupIndex?.let { group ->
            AMBIENT_LIGHT_TIMER_MINUTES[group]?.values?.forEach { minutes ->
                if (change(SettingChange.Choice(AMBIENT_LIGHT_TIMER, minutes.toString()))?.any { it.contentEquals(message) } == true) return true
            }
        }
        if (aiAgentMode == 2 && aiAgentMicEnabled != null) {
            if (change(SettingChange.Toggle(AI_AGENT_MICROPHONE, true))?.any { it.contentEquals(message) } == true) return true
            if (change(SettingChange.Toggle(AI_AGENT_MICROPHONE, false))?.any { it.contentEquals(message) } == true) return true
            for (role in EdifierModeTables.AI_AGENT_ROLES) {
                if (change(SettingChange.Choice(AI_AGENT_ROLE, EdifierModeTables.splitEnumLabel(role.second)))?.any { it.contentEquals(message) } == true) return true
            }
        }
        if (aiAgentMode == 1 && aiAgentVoiceVolume != null) {
            if (change(SettingChange.Toggle(AI_AGENT_VOICE_BROADCAST, true))?.any { it.contentEquals(message) } == true) return true
            if (change(SettingChange.Toggle(AI_AGENT_VOICE_BROADCAST, false))?.any { it.contentEquals(message) } == true) return true
            for (volume in AI_AGENT_VOICE_VOLUME_MIN..AI_AGENT_VOICE_VOLUME_MAX) {
                if (change(SettingChange.Level(AI_AGENT_VOICE_VOLUME, volume))?.any { it.contentEquals(message) } == true) return true
            }
            for (mode in EdifierModeTables.AI_TALK_MODES) {
                if (change(SettingChange.Choice(AI_AGENT_TALK_MODE, EdifierModeTables.splitEnumLabel(mode.second)))?.any { it.contentEquals(message) } == true) return true
            }
            for (respond in EdifierModeTables.AI_WAKEUP_RESPONDS) {
                if (change(SettingChange.Choice(AI_AGENT_WAKEUP_RESPOND, EdifierModeTables.splitEnumLabel(respond.second)))?.any { it.contentEquals(message) } == true) return true
            }
        }
        if (hotNewsEnabled != null) {
            if (change(SettingChange.Toggle(HOT_NEWS_ENABLED, true))?.any { it.contentEquals(message) } == true) return true
            if (change(SettingChange.Toggle(HOT_NEWS_ENABLED, false))?.any { it.contentEquals(message) } == true) return true
        }
        if (hotNewsModeIndex != null) {
            for (mode in EdifierModeTables.HOT_NEWS_MODES) {
                if (change(SettingChange.Choice(HOT_NEWS_MODE, EdifierModeTables.splitEnumLabel(mode.second)))?.any { it.contentEquals(message) } == true) return true
            }
        }
        if (bassOutputKind == 0 && bassOutputRatioIndex != null) {
            for (ratio in EdifierModeTables.BASS_OUTPUT_RATIOS) {
                if (change(SettingChange.Choice(BASS_OUTPUT_RATIO, EdifierModeTables.splitEnumLabel(ratio.second)))?.any { it.contentEquals(message) } == true) return true
            }
        }
        ancMenu()?.let { menu ->
            val groupIndex = ancGroupIndex
            if (groupIndex != null) {
                for (entry in menu) {
                    if (message.contentEquals(ec(cmd(EdifierCommands.ANC).set ?: -1, groupIndex, entry.first))) return true
                }
            }
        }
        eqMenu()?.let { menu ->
            for (entry in menu) {
                if (message.contentEquals(ec(cmd(EdifierCommands.EQ).set ?: -1, entry.first))) return true
            }
        }
        autoPowerOffMenu()?.let { menu ->
            for (minutes in menu) {
                if (change(SettingChange.Choice(AUTO_POWER_OFF_CHOICE, minutes.toString()))?.any { it.contentEquals(message) } == true) return true
            }
        }
        touchGroupIndex?.let { group ->
            val tapCmd = cmd(EdifierCommands.TAP_CONTROL)
            EdifierModeTables.TOUCH_CONTROL[group]?.forEach { opt ->
                val gestureValue = EdifierModeTables.TOUCH_GESTURE_VALUES[opt.gesture] ?: return@forEach
                if (message.contentEquals(ec(tapCmd.get, gestureValue))) return true
                val rowKey = TAP_ROW_KEYS[opt.gesture]
                if (rowKey != null) {
                    for (item in opt.items) {
                        val label = EdifierModeTables.splitEnumLabel(item.second)
                        if (change(SettingChange.Choice(rowKey, label))?.any { it.contentEquals(message) } == true) return true
                    }
                }
            }
        }
        return false
    }

    /** The per-gesture `tap_control` GETs [readDeviceFunction] queues once the model's own touch-control groupIndex is known. */
    override fun takeOutbox(): List<ByteArray> {
        if (pendingOutbox.isEmpty()) return emptyList()
        val out = pendingOutbox.toList()
        pendingOutbox.clear()
        return out
    }

    /** [EdifierCommands]'s `BATTERY_TWS` etc. are the command's id string; look up its [EdifierCommand]. */
    private fun cmd(id: String): EdifierCommand = COMMANDS_BY_ID.getValue(id)

    private fun ec(index: Int, vararg payload: Int): ByteArray =
        byteArrayOf(APP_CODE_EC.toByte(), index.toByte()) + payload.map(Int::toByte).toByteArray()

    private fun ed(index: Int, vararg payload: Int): ByteArray =
        byteArrayOf(APP_CODE_ED.toByte(), index.toByte()) + payload.map(Int::toByte).toByteArray()

    private fun xor(data: ByteArray): ByteArray = ByteArray(data.size) { (data[it].toInt() xor ENCRYPTION_XOR).toByte() }

    private companion object {
        const val HEADER_SEND: Byte = 0xAA.toByte()
        const val APP_CODE_EC = 236
        const val APP_CODE_ED = 237
        const val ENCRYPTION_XOR = 0xA5
        const val MAX_FRAME = 1024
        /** AudiophileProtocolBridge.smali's `V1_CRC_BASE:I = 0x2019`; CommandManager.java's `BleV1CRCCode` reads the same field. */
        const val V1_CRC_BASE = 8217
        val VALID_HEADERS = setOf(0xAA, 0xBB, 0xCC)

        const val BLUETOOTH_NAME = "edifier_bluetooth_name"
        const val BLUETOOTH_ADDRESS = "edifier_bluetooth_address"
        const val VOICE_CONTROL = "edifier_voice_control"
        const val LHDC = "edifier_lhdc"
        const val WIND_NOISE_REDUCTION = "edifier_wind_noise_reduction"
        const val NO_AUDIO_AUTO_OFF = "edifier_no_audio_auto_off"
        const val SMART_LIGHT = "edifier_smart_light"
        const val MICROPHONE_SWITCH = "edifier_microphone_switch"
        const val MIC_SENSITIVITY_ENHANCED = "edifier_mic_sensitivity_enhanced"
        const val BASS_VOLUME = "edifier_bass_volume"
        const val AUTO_POWER_OFF_MINUTES = "edifier_auto_power_off_minutes"
        const val AUTO_POWER_OFF_CANCEL = "edifier_auto_power_off_cancel"
        const val AUTO_POWER_OFF_CHOICE = "edifier_auto_power_off_choice"
        const val MEETING_RECORDING_START = "edifier_meeting_recording_start"
        const val MEETING_RECORDING_STOP = "edifier_meeting_recording_stop"
        const val DISCONNECT = "edifier_disconnect"
        const val PEER_CONNECT = "edifier_peer_connect"
        const val PEER_DISCONNECT = "edifier_peer_disconnect"
        const val PEER_DELETE = "edifier_peer_delete"
        val PEER_KEYS = setOf(PEER_CONNECT, PEER_DISCONNECT, PEER_DELETE)
        const val MAC = 6
        const val BASS_VOLUME_MIN = -6
        const val BASS_VOLUME_MAX = 6

        const val ANC_MODE = "edifier_anc_mode"
        const val EQ_PRESET = "edifier_eq_preset"
        const val POWER_ON_VOLUME_SAME = "edifier_power_on_volume_same"
        const val FM_FREQUENCY = "edifier_fm_frequency"
        const val FM_SEARCH_UP = "edifier_fm_search_up"
        const val FM_SEARCH_DOWN = "edifier_fm_search_down"
        const val FM_SEARCH_FULL_BAND = "edifier_fm_search_full_band"
        /** `ProtocolConfigurations.getFmSearchDirection()`: a fixed, model-independent 3-entry list, not a per-model table. */
        const val FM_DIRECTION_UP = 1
        const val FM_DIRECTION_DOWN = 2
        const val FM_DIRECTION_FULL_BAND = 3
        const val FM_MIN_DECI_MHZ = 640
        const val FM_MAX_DECI_MHZ = 1080
        const val HEART_RATE_DETECTION = "edifier_heart_rate_detection"
        const val HEART_RATE_LEFT = "edifier_heart_rate_left"
        const val HEART_RATE_RIGHT = "edifier_heart_rate_right"
        const val HEART_RATE_WARNING = "edifier_heart_rate_warning"
        const val HEART_RATE_WARNING_THRESHOLD = "edifier_heart_rate_warning_threshold"
        /** `HeartRateWarningThresholdOption`'s own default `thresholdMin`/`thresholdMax` (60/250), not invented. */
        const val HEART_RATE_WARNING_MIN = 60
        const val HEART_RATE_WARNING_MAX = 250
        const val BLOOD_OXYGEN_DETECTION = "edifier_blood_oxygen_detection"
        const val BLOOD_OXYGEN_LEFT = "edifier_blood_oxygen_left"
        const val BLOOD_OXYGEN_RIGHT = "edifier_blood_oxygen_right"
        const val STEP_COUNT = "edifier_step_count"
        const val LEGACY_LED = "edifier_legacy_led"
        const val EQUAL_LOUDNESS = "edifier_equal_loudness"

        const val AMBIENT_LIGHT_SWITCH = "edifier_ambient_light_switch"
        const val AMBIENT_LIGHT_EFFECT = "edifier_ambient_light_effect"
        const val AMBIENT_LIGHT_BRIGHTNESS = "edifier_ambient_light_brightness"
        const val AMBIENT_LIGHT_SPEED = "edifier_ambient_light_speed"
        const val AMBIENT_LIGHT_SPEED_MIN = 1
        const val AMBIENT_LIGHT_SPEED_MAX = 10
        const val AMBIENT_LIGHT_TIMER = "edifier_ambient_light_timer"
        const val AMBIENT_LIGHT_TIMER_RAW = "edifier_ambient_light_timer_raw"
        const val AI_AGENT_MICROPHONE = "edifier_ai_agent_microphone"
        const val AI_AGENT_ROLE = "edifier_ai_agent_role"
        const val AI_AGENT_VOICE_BROADCAST = "edifier_ai_agent_voice_broadcast"
        const val AI_AGENT_VOICE_VOLUME = "edifier_ai_agent_voice_volume"
        const val AI_AGENT_VOICE_VOLUME_MIN = 1
        const val AI_AGENT_VOICE_VOLUME_MAX = 10
        const val AI_AGENT_TALK_MODE = "edifier_ai_agent_talk_mode"
        const val AI_AGENT_WAKEUP_RESPOND = "edifier_ai_agent_wakeup_respond"
        const val HOT_NEWS_ENABLED = "edifier_hot_news_enabled"
        const val HOT_NEWS_MODE = "edifier_hot_news_mode"
        const val HOT_NEWS_PUSH_MINUTES = "edifier_hot_news_push_minutes"
        const val BASS_OUTPUT_RATIO = "edifier_bass_output_ratio"

        /**
         * One row key per gesture [EdifierModeTables.TOUCH_CONTROL] actually lists across its 84 built groupIndexes
         * (confirmed by reading every entry: 17 of `ControlOptionEnum`'s 27 named gestures). [TAP_ROW_GESTURES] is the
         * reverse lookup `change()` uses; [TAP_GESTURE_NAMES] is `TOUCH_GESTURE_VALUES` reversed for [readTap].
         */
        val TAP_ROW_KEYS: Map<String, String> = mapOf(
            "LeftDouble" to "edifier_tap_left_double",
            "RightDouble" to "edifier_tap_right_double",
            "LeftTriple" to "edifier_tap_left_triple",
            "RightTriple" to "edifier_tap_right_triple",
            "LeftLong" to "edifier_tap_left_long",
            "RightLong" to "edifier_tap_right_long",
            "LeftSingle" to "edifier_tap_left_single",
            "RightSingle" to "edifier_tap_right_single",
            "LeftSlide" to "edifier_tap_left_slide",
            "RightSlide" to "edifier_tap_right_slide",
            "Double" to "edifier_tap_double",
            "Triple" to "edifier_tap_triple",
            "Long" to "edifier_tap_long",
            "Single" to "edifier_tap_single",
            "CallOnlyDouble" to "edifier_tap_call_only_double",
            "CallOnlyTriple" to "edifier_tap_call_only_triple",
            "CallOnlyLongS201" to "edifier_tap_call_only_long",
        )
        val TAP_ROW_GESTURES: Map<String, String> = TAP_ROW_KEYS.entries.associate { (gesture, key) -> key to gesture }
        val TAP_GESTURE_NAMES: Map<Int, String> = EdifierModeTables.TOUCH_GESTURE_VALUES.entries.associate { (name, value) -> value to name }

        /** [EdifierModeTables.AMBIENT_LIGHT_TIMERS], as a quick (groupIndex, timeIndex) to minutes lookup. */
        val AMBIENT_LIGHT_TIMER_MINUTES: Map<Int, Map<Int, Int>> = EdifierModeTables.AMBIENT_LIGHT_TIMERS.mapValues { it.value.toMap() }

        /** `AiIntercomControlEnum`'s own wire values, read in full: the "casual Q&A" and cycling-companion recorders, and call recording. `MeetingRecordStart`/`Stop` (6/7) is a different wire path from the already-built [MEETING_RECORDING_START]/[MEETING_RECORDING_STOP] and is not offered here, to avoid two rows with the same name. */
        const val AI_INTERCOM_CASUAL_START = "edifier_ai_intercom_casual_start"
        const val AI_INTERCOM_CASUAL_STOP = "edifier_ai_intercom_casual_stop"
        const val AI_INTERCOM_CYCLING_START = "edifier_ai_intercom_cycling_start"
        const val AI_INTERCOM_CYCLING_STOP = "edifier_ai_intercom_cycling_stop"
        const val AI_INTERCOM_CALL_RECORD_START = "edifier_ai_intercom_call_record_start"
        const val AI_INTERCOM_CALL_RECORD_STOP = "edifier_ai_intercom_call_record_stop"
        const val AI_INTERCOM_CASUAL_START_CODE = 1
        const val AI_INTERCOM_CASUAL_STOP_CODE = 2
        const val AI_INTERCOM_CYCLING_START_CODE = 3
        const val AI_INTERCOM_CYCLING_STOP_CODE = 4
        const val AI_INTERCOM_CALL_RECORD_START_CODE = 8
        const val AI_INTERCOM_CALL_RECORD_STOP_CODE = 9

        /**
         * CommandParserHelper.getTimedShutdownOptions: the app's own fixed menus of auto power-off minutes (0 is "off", via
         * [EdifierCommands.AUTO_POWER_OFF_CANCEL]), keyed by the model's timerShutdownGroupIndex (1, 2 or 3; read fully from
         * E:/Builds/research/edifier-2026-12-25/jadx-out/sources/com/edifier/lib_base/handler/CommandParserHelper.java lines
         * 1585-1650). Group 0 (or unread) means no choice is offered, matching the app's own default of group 1 when the
         * device-function report has not answered.
         */
        val AUTO_POWER_OFF_MENUS: Map<Int, List<Int>> = mapOf(
            1 to listOf(0, 10, 20, 30, 60, 90),
            2 to listOf(0, 5, 15, 30, 60, 180),
            3 to listOf(0, 10, 20, 30, 60, 120, 180),
        )

        val COMMANDS_BY_ID: Map<String, EdifierCommand> = EdifierCommands.ALL.associateBy { it.id }

        val TOGGLE_COMMANDS: Map<String, EdifierCommand> = mapOf(
            VOICE_CONTROL to COMMANDS_BY_ID.getValue(EdifierCommands.VOICE_CONTROL),
            LHDC to COMMANDS_BY_ID.getValue(EdifierCommands.LHDC),
            WIND_NOISE_REDUCTION to COMMANDS_BY_ID.getValue(EdifierCommands.WIND_NOISE_REDUCTION),
            NO_AUDIO_AUTO_OFF to COMMANDS_BY_ID.getValue(EdifierCommands.NO_AUDIO_AUTO_OFF),
            SMART_LIGHT to COMMANDS_BY_ID.getValue(EdifierCommands.SMART_LIGHT),
            MICROPHONE_SWITCH to COMMANDS_BY_ID.getValue(EdifierCommands.MICROPHONE_SWITCH),
            LEGACY_LED to COMMANDS_BY_ID.getValue(EdifierCommands.LEGACY_LED),
            HEART_RATE_DETECTION to COMMANDS_BY_ID.getValue(EdifierCommands.HEART_RATE_DETECTION),
            BLOOD_OXYGEN_DETECTION to COMMANDS_BY_ID.getValue(EdifierCommands.BLOOD_OXYGEN_DETECTION),
        )
    }
}
