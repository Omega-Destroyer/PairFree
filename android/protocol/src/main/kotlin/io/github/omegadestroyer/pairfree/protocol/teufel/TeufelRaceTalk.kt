package io.github.omegadestroyer.pairfree.protocol.teufel

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * The six Airoha RACE models (docs/teufel/PROTOCOL.md section 4): Teufel's own EE01–EE51 ids plus the standard Airoha
 * battery, firmware, PEQ-group, noise and relay ids, over Airoha's RFCOMM service.
 */
public class TeufelRaceTalk(model: TeufelModel) : TeufelTalk(model) {
    private val parser = TeufelRaceParser()
    private var lastSent: TeufelRacePacket? = null
    private var peerAsked = false

    override val pacing: Pacing = Pacing(replyMs = 5_000L, gapMs = 0L, startGapMs = 0L, pollMs = 30_000L, showAtStart = true)

    private fun race(id: Int, payload: ByteArray = ByteArray(0)): ByteArray = TeufelCodec.race(id, payload)

    private fun packetOf(bytes: ByteArray): TeufelRacePacket? {
        if (bytes.isEmpty()) return null
        val list = TeufelRaceParser().feed(bytes)
        return if (list.size == 1) list[0] else null
    }

    private fun relayFrame(peer: Int, inner: ByteArray): ByteArray {
        val p = ByteArray(2 + inner.size)
        p[0] = TeufelWire.RACE_PEER_TYPE.toByte()
        p[1] = peer.toByte()
        inner.copyInto(p, 2)
        return race(TeufelCommands.RELAY_COMMAND, p)
    }

    private fun batteryRead(): ByteArray = race(TeufelCommands.GET_BATTERY_LEVEL_RACE, byteArrayOf(0))

    private fun firmwareRead(): ByteArray {
        val p = if (model.form == io.github.omegadestroyer.pairfree.protocol.Form.EARBUDS) byteArrayOf(1, 0xFF.toByte()) else byteArrayOf(0)
        return race(TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION_RACE, p)
    }

    override fun bytes(message: ByteArray): ByteArray {
        packetOf(message)?.let { lastSent = it }
        return message
    }

    override fun start(): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        if (has(TeufelFeature.BATTERY_TWS)) {
            // Which earbud this link is (NV F2B5, channel 1 left / 2 right), then the local battery.
            out += race(TeufelCommands.READ_NV_KEY, byteArrayOf(0xB5.toByte(), 0xF2.toByte(), 0x05, 0))
        }
        out += batteryRead()
        if (has(TeufelFeature.RELAY_TWS)) out += race(TeufelCommands.GET_AVAILABLE_DESTINATION)
        if (has(TeufelFeature.FIRMWARE)) {
            out += firmwareRead()
            if (model.name == "REAL BLUE PRO 2") out += race(TeufelCommands.GET_MCU_VERSION, byteArrayOf(1))
        }
        if (has(TeufelFeature.NOISE_T2)) {
            out += race(TeufelCommands.GET_PARAMETER, byteArrayOf(5, 0))
        } else if (has(TeufelFeature.NOISE_PLAIN) || has(TeufelFeature.NOISE_NC3)) {
            out += race(TeufelCommands.GET_NOISE_CONTROL_MODE)
        }
        if (has(TeufelFeature.ADAPTIVE_ANC)) out += race(TeufelCommands.GET_ADAPTIVE_ANC_MODE)
        if (has(TeufelFeature.AUTO_OFF_RACE)) out += race(TeufelCommands.GET_AUTO_OFF)
        if (has(TeufelFeature.MULTIPOINT)) out += race(TeufelCommands.GET_MULTIPOINT)
        if (has(TeufelFeature.SYSTEM_SOUNDS)) out += race(TeufelCommands.GET_SOUND_ICONS_STATUS)
        if (has(TeufelFeature.VOICE_ASSISTANT)) out += race(TeufelCommands.GET_VOICE_ASSISTANT_STATUS)
        if (has(TeufelFeature.DYNAMIC_BASS)) out += race(TeufelCommands.GET_DYNAMIC_BASS)
        if (has(TeufelFeature.SMART_PAUSE)) out += race(TeufelCommands.GET_ON_EAR_DETECTION)
        if (has(TeufelFeature.SMART_PAUSE_TWS)) out += race(TeufelCommands.GET_TWS_ON_EAR_DETECTION)
        if (has(TeufelFeature.TOUCH_AS2)) out += race(TeufelCommands.GET_KEY_STATE, byteArrayOf(2))
        if (has(TeufelFeature.TOUCH_T3) || has(TeufelFeature.TOUCH_P2)) {
            val gestures = if (has(TeufelFeature.TOUCH_T3)) 1..3 else 1..2
            for (side in 0..1) {
                out += race(TeufelCommands.GET_KEY_STATE, byteArrayOf(side.toByte()))
                for (gesture in gestures) {
                    out += race(TeufelCommands.GET_KEY_MEDIA_FUNCTION, byteArrayOf(side.toByte(), gesture.toByte()))
                    if (has(TeufelFeature.TOUCH_P2)) out += race(TeufelCommands.GET_KEY_CALL_FUNCTION, byteArrayOf(side.toByte(), gesture.toByte()))
                }
            }
        }
        if (has(TeufelFeature.CHARGING_RACE)) out += race(TeufelCommands.GET_CHARGING_STATUS)
        if (has(TeufelFeature.COLOR)) out += race(TeufelCommands.GET_COLOR)
        if (has(TeufelFeature.MIMI_P2)) {
            out += race(TeufelCommands.GET_MIMI_ENABLED)
            out += race(TeufelCommands.GET_MIMI_INTENSITY_RACE)
        }
        if (has(TeufelFeature.EQ_P2)) {
            for (band in 0..2) out += race(TeufelCommands.GET_EQ_PARAMETER_GAIN, byteArrayOf(band.toByte()))
        }
        return out
    }

    override fun poll(): List<ByteArray> = listOf(batteryRead())

    override fun feed(bytes: ByteArray): Fed {
        dirty = false
        val answers = ArrayList<Any>()
        for (packet in parser.feed(bytes)) {
            answers += packet
            guarded { handle(packet, false) }
        }
        return Fed(dirty, answers)
    }

    override fun answers(sent: ByteArray, got: Any): Boolean {
        if (got !is TeufelRacePacket) return false
        val request = packetOf(sent) ?: return false
        val indicationOnly = request.id == TeufelCommands.GET_BATTERY_LEVEL_RACE || request.id == TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION_RACE
        if (indicationOnly) return got.type == TeufelWire.RACE_INDICATION && got.id == request.id
        return got.id == request.id && (got.type == TeufelWire.RACE_RESPONSE || got.type == TeufelWire.RACE_INDICATION)
    }

    private fun fullFrame(message: ByteArray): TeufelRacePacket? {
        if (message.size < 6) return null
        if ((message[0].toInt() and 0xFF) != TeufelWire.RACE_START) return null
        if ((message[1].toInt() and 0xFF) != TeufelWire.RACE_COMMAND) return null
        val len = TeufelCodec.u16le(message, 2)
        if (len < 2 || len != message.size - 4) return null
        return TeufelRacePacket(TeufelWire.RACE_COMMAND, TeufelCodec.u16le(message, 4), message.copyOfRange(6, message.size))
    }

    private fun validBlob(blob: ByteArray, at: Int): Boolean {
        if (at + 420 > blob.size) return false
        if (TeufelCodec.u16le(blob, at) != 1 || TeufelCodec.u16le(blob, at + 2) != 103) return false
        if (TeufelCodec.u16le(blob, at + 210) != 2 || TeufelCodec.u16le(blob, at + 212) != 103) return false
        return true
    }

    private fun validEf00(payload: ByteArray): Boolean {
        if (payload.size != 187 || (payload[0].toInt() and 0xFF) != 0 || (payload[1].toInt() and 0xFF) != 0xEF) return false
        if ((payload[2].toInt() and 0xFF) != 1) return false
        for (i in 0 until 10) {
            val at = 7 + i * 18
            val enabled = payload[at].toInt() and 0xFF
            val type = payload[at + 1].toInt() and 0xFF
            if (enabled > 1 || type != 2) return false
        }
        return true
    }

    private fun allowedFrame(message: ByteArray, inner: Boolean): Boolean {
        val p = fullFrame(message) ?: return false
        return allowedPayload(p.id, p.payload, inner)
    }

    private fun allowedPayload(id: Int, payload: ByteArray, inner: Boolean): Boolean {
        if (id == TeufelCommands.RELAY_COMMAND) {
            if (inner || !has(TeufelFeature.RELAY_TWS)) return false
            if (payload.size < 2 + 6 || (payload[0].toInt() and 0xFF) != TeufelWire.RACE_PEER_TYPE) return false
            val innerFrame = payload.copyOfRange(2, payload.size)
            // A relay may only carry the peer read/auto-off and NV steps that the app relays, never arbitrary commands.
            val innerPacket = fullFrame(innerFrame) ?: return false
            val innerPayload = innerPacket.payload
            return when (innerPacket.id) {
                TeufelCommands.GET_BATTERY_LEVEL_RACE -> has(TeufelFeature.BATTERY_TWS) && innerPayload.contentEquals(byteArrayOf(0))
                TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION_RACE -> has(TeufelFeature.FIRMWARE) &&
                    (innerPayload.contentEquals(byteArrayOf(0)) || innerPayload.contentEquals(byteArrayOf(1, 0xFF.toByte())))
                TeufelCommands.GET_AUTO_OFF -> has(TeufelFeature.AUTO_OFF_RACE) && innerPayload.isEmpty()
                TeufelCommands.SET_AUTO_OFF -> has(TeufelFeature.AUTO_OFF_RACE) && validAutoOffSet(innerPayload)
                TeufelCommands.RECLAIM_NV_KEY -> has(TeufelFeature.EQ_PAD) && validReclaim(innerPayload)
                TeufelCommands.SET_EQ -> has(TeufelFeature.EQ_PAD) && validNvWrite(innerPayload)
                TeufelCommands.SAVE_STATUS_HOSTAUDIO_PEQ -> has(TeufelFeature.EQ_PAD) && validSave(payload = innerPayload)
                else -> false
            }
        }
        if (inner) return false
        return when (id) {
            TeufelCommands.GET_AVAILABLE_DESTINATION -> has(TeufelFeature.RELAY_TWS) && payload.isEmpty()
            TeufelCommands.GET_BATTERY_LEVEL_RACE -> (has(TeufelFeature.BATTERY_TWS) || has(TeufelFeature.BATTERY_SINGLE)) &&
                payload.contentEquals(byteArrayOf(0))
            TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION_RACE -> has(TeufelFeature.FIRMWARE) &&
                (payload.contentEquals(byteArrayOf(0)) || payload.contentEquals(byteArrayOf(1, 0xFF.toByte())))
            TeufelCommands.GET_MCU_VERSION -> model.name == "REAL BLUE PRO 2" && payload.contentEquals(byteArrayOf(1))
            TeufelCommands.GET_PARAMETER -> has(TeufelFeature.NOISE_T2) && payload.contentEquals(byteArrayOf(5, 0))
            TeufelCommands.SET_ANC -> has(TeufelFeature.NOISE_T2) && (
                payload.contentEquals(byteArrayOf(0, 10, 1, 1, 1)) ||
                    payload.contentEquals(byteArrayOf(0, 10, 9, 4, 1)) ||
                    payload.contentEquals(byteArrayOf(0, 11, 1))
                )
            TeufelCommands.GET_NOISE_CONTROL_MODE -> (has(TeufelFeature.NOISE_PLAIN) || has(TeufelFeature.NOISE_NC3)) && payload.isEmpty()
            TeufelCommands.SET_NOISE_CONTROL_MODE -> (has(TeufelFeature.NOISE_PLAIN) || has(TeufelFeature.NOISE_NC3)) && payload.size == 1 &&
                (payload[0].toInt() and 0xFF) in (if (has(TeufelFeature.NOISE_NC3)) 0..3 else 0..2)
            TeufelCommands.GET_ADAPTIVE_ANC_MODE -> has(TeufelFeature.ADAPTIVE_ANC) && payload.isEmpty()
            TeufelCommands.SET_ADAPTIVE_ANC_MODE -> has(TeufelFeature.ADAPTIVE_ANC) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..1
            TeufelCommands.GET_AUTO_OFF -> has(TeufelFeature.AUTO_OFF_RACE) && payload.isEmpty()
            TeufelCommands.SET_AUTO_OFF -> has(TeufelFeature.AUTO_OFF_RACE) && validAutoOffSet(payload)
            TeufelCommands.GET_MULTIPOINT -> has(TeufelFeature.MULTIPOINT) && payload.isEmpty()
            TeufelCommands.ENABLE_MULTIPOINT, TeufelCommands.DISABLE_MULTIPOINT -> has(TeufelFeature.MULTIPOINT) && payload.isEmpty()
            TeufelCommands.GET_SOUND_ICONS_STATUS -> has(TeufelFeature.SYSTEM_SOUNDS) && payload.isEmpty()
            TeufelCommands.ENABLE_SOUND_ICONS, TeufelCommands.DISABLE_SOUND_ICONS -> has(TeufelFeature.SYSTEM_SOUNDS) && payload.isEmpty()
            TeufelCommands.GET_VOICE_ASSISTANT_STATUS -> has(TeufelFeature.VOICE_ASSISTANT) && payload.isEmpty()
            TeufelCommands.ENABLE_VOICE_ASSISTANT, TeufelCommands.DISABLE_VOICE_ASSISTANT -> has(TeufelFeature.VOICE_ASSISTANT) && payload.isEmpty()
            TeufelCommands.GET_DYNAMIC_BASS -> has(TeufelFeature.DYNAMIC_BASS) && payload.isEmpty()
            TeufelCommands.SET_DYNAMIC_BASS -> has(TeufelFeature.DYNAMIC_BASS) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..1
            TeufelCommands.GET_ON_EAR_DETECTION -> has(TeufelFeature.SMART_PAUSE) && payload.isEmpty()
            TeufelCommands.ENABLE_ON_EAR_DETECTION, TeufelCommands.DISABLE_ON_EAR_DETECTION -> has(TeufelFeature.SMART_PAUSE) && payload.isEmpty()
            TeufelCommands.GET_TWS_ON_EAR_DETECTION -> has(TeufelFeature.SMART_PAUSE_TWS) && payload.isEmpty()
            TeufelCommands.SET_TWS_ON_EAR_DETECTION -> has(TeufelFeature.SMART_PAUSE_TWS) && payload.size == 1 && (payload[0].toInt() and 0xFF) in listOf(0, 2)
            TeufelCommands.GET_CHARGING_STATUS -> has(TeufelFeature.CHARGING_RACE) && payload.isEmpty()
            TeufelCommands.GET_COLOR -> has(TeufelFeature.COLOR) && payload.isEmpty()
            TeufelCommands.GET_KEY_STATE -> when {
                has(TeufelFeature.TOUCH_AS2) -> payload.contentEquals(byteArrayOf(2))
                has(TeufelFeature.TOUCH_T3) || has(TeufelFeature.TOUCH_P2) -> payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..1
                else -> false
            }
            TeufelCommands.ENABLE_KEY, TeufelCommands.DISABLE_KEY -> when {
                has(TeufelFeature.TOUCH_AS2) -> payload.contentEquals(byteArrayOf(2))
                has(TeufelFeature.TOUCH_T3) || has(TeufelFeature.TOUCH_P2) -> payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..1
                else -> false
            }
            TeufelCommands.GET_KEY_MEDIA_FUNCTION -> {
                if (payload.size != 2 || (payload[0].toInt() and 0xFF) !in 0..1) false
                else if (has(TeufelFeature.TOUCH_T3)) (payload[1].toInt() and 0xFF) in 1..3
                else if (has(TeufelFeature.TOUCH_P2)) (payload[1].toInt() and 0xFF) in 1..2
                else false
            }
            TeufelCommands.SET_KEY_MEDIA_FUNCTION -> {
                if (payload.size != 3 || (payload[0].toInt() and 0xFF) !in 0..1) false
                else {
                    val g = payload[1].toInt() and 0xFF
                    val a = payload[2].toInt() and 0xFF
                    if (has(TeufelFeature.TOUCH_T3)) g in 1..3 && a in TeufelTables.TOUCH_T3.keys
                    else if (has(TeufelFeature.TOUCH_P2)) g in 1..2 && a in TeufelTables.TOUCH_P2_MEDIA.keys
                    else false
                }
            }
            TeufelCommands.GET_KEY_CALL_FUNCTION -> has(TeufelFeature.TOUCH_P2) && payload.size == 2 &&
                (payload[0].toInt() and 0xFF) in 0..1 && (payload[1].toInt() and 0xFF) in 1..2
            TeufelCommands.SET_KEY_CALL_FUNCTION -> has(TeufelFeature.TOUCH_P2) && payload.size == 3 &&
                (payload[0].toInt() and 0xFF) in 0..1 && (payload[1].toInt() and 0xFF) in 1..2 &&
                (payload[2].toInt() and 0xFF) in TeufelTables.TOUCH_CALL.keys
            TeufelCommands.GET_EQ_PARAMETER_GAIN -> has(TeufelFeature.EQ_P2) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..2
            TeufelCommands.SET_EQ_PARAMETER_GAIN -> has(TeufelFeature.EQ_P2) && payload.size == 2 &&
                (payload[0].toInt() and 0xFF) in 0..2 && payload[1].toInt() in -60..60
            TeufelCommands.GET_MIMI_ENABLED -> has(TeufelFeature.MIMI_P2) && payload.isEmpty()
            TeufelCommands.SET_MIMI_ENABLED -> has(TeufelFeature.MIMI_P2) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..1
            TeufelCommands.GET_MIMI_INTENSITY_RACE -> has(TeufelFeature.MIMI_P2) && payload.isEmpty()
            TeufelCommands.SET_MIMI_INTENSITY_RACE -> has(TeufelFeature.MIMI_P2) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..100
            TeufelCommands.SET_PARAMETER -> has(TeufelFeature.EQ_PAD) && model.customGroup != 0 && payload.size == 3 &&
                payload[0].toInt() == 0 && payload[1].toInt() == 0 && (payload[2].toInt() and 0xFF) == model.customGroup
            TeufelCommands.SET_EQ_DSP -> has(TeufelFeature.EQ_PAD) && payload.size == 425 &&
                payload[0].toInt() == 0 && payload[1].toInt() == 2 && payload[2].toInt() == 0 && payload[3].toInt() == 0 && payload[4].toInt() == 0 &&
                validBlob(payload, 5)
            TeufelCommands.RECLAIM_NV_KEY -> has(TeufelFeature.EQ_PAD) && validReclaim(payload)
            TeufelCommands.SET_EQ -> has(TeufelFeature.EQ_PAD) && validNvWrite(payload)
            TeufelCommands.SAVE_STATUS_HOSTAUDIO_PEQ -> has(TeufelFeature.EQ_PAD) && validSave(payload = payload)
            TeufelCommands.READ_NV_KEY -> {
                if (payload.size != 4) false
                else {
                    val key = TeufelCodec.u16le(payload, 0)
                    val length = TeufelCodec.u16le(payload, 2)
                    if (key == 0xEF00 && length == 1000) has(TeufelFeature.EQ_PAD)
                    else if (key == 0xF2B5 && length == 5) has(TeufelFeature.BATTERY_TWS)
                    else false
                }
            }
            else -> false
        }
    }

    private fun validAutoOffSet(payload: ByteArray): Boolean {
        if (payload.size != 2) return false
        val seconds = TeufelCodec.u16le(payload, 0)
        if (seconds !in 0..10800) return false
        if (seconds == 0 && !has(TeufelFeature.AUTO_OFF_CAN_DISABLE)) return false
        return true
    }

    private fun validReclaim(payload: ByteArray): Boolean =
        payload.size == 2 && TeufelCodec.u16le(payload, 0) in listOf(424, 185, 6, 14)

    private fun validNvWrite(payload: ByteArray): Boolean {
        if (payload.size < 2) return false
        val key = TeufelCodec.u16le(payload, 0)
        return when (key) {
            0xEF10 -> has(TeufelFeature.EQ_AS2_INIT) && payload.contentEquals(TeufelPad.as2InitPayload())
            0xF27C -> model.name != "REAL BLUE NC 3" && payload.size == 426 && payload[2].toInt() == 2 && payload[3].toInt() == 0 && payload[4].toInt() == 0 && payload[5].toInt() == 0 &&
                validBlob(payload, 6)
            0xE42C -> model.name == "REAL BLUE NC 3" && payload.size == 426 && payload[2].toInt() == 2 && payload[3].toInt() == 0 && payload[4].toInt() == 0 && payload[5].toInt() == 0 &&
                validBlob(payload, 6)
            0xEF00 -> validEf00(payload)
            0xF234 -> {
                val expected = TeufelPad.f234Data(model)
                payload.size == 2 + expected.size && payload[0].toInt() == 0x34 && (payload[1].toInt() and 0xFF) == 0xF2 &&
                    payload.copyOfRange(2, payload.size).contentEquals(expected)
            }
            else -> false
        }
    }

    private fun validSave(payload: ByteArray): Boolean {
        if (payload.size != 3 || payload[0].toInt() != 0) return false
        val key = TeufelCodec.u16le(payload, 1)
        return if (model.name == "REAL BLUE NC 3") key == 0xE42C else key == 0xF27C
    }

    override fun allowed(message: ByteArray): Boolean = allowedFrame(message, false)

    private fun handle(packet: TeufelRacePacket, fromPeer: Boolean) {
        if (packet.type != TeufelWire.RACE_RESPONSE && packet.type != TeufelWire.RACE_INDICATION) return
        val id = if (packet.id == TeufelCommands.RELAY_NOTIFICATION) TeufelCommands.RELAY_COMMAND else packet.id
        val p = packet.payload
        when (id) {
            TeufelCommands.GET_AVAILABLE_DESTINATION -> {
                if (fromPeer || p.size < 2 || p.size % 2 != 0) return
                var peer: Int? = null
                var at = 0
                while (at + 1 < p.size) {
                    val type = p[at].toInt() and 0xFF
                    val value = p[at + 1].toInt() and 0xFF
                    if (type == TeufelWire.RACE_PEER_TYPE) { peer = value; break }
                    at += 2
                }
                if (peer != null && !peerAsked) {
                    peerId = peer
                    peerAsked = true
                    if (has(TeufelFeature.BATTERY_TWS)) outbox += relayFrame(peer, batteryRead())
                    if (has(TeufelFeature.FIRMWARE)) outbox += relayFrame(peer, firmwareRead())
                    if (has(TeufelFeature.AUTO_OFF_RACE)) outbox += relayFrame(peer, race(TeufelCommands.GET_AUTO_OFF))
                }
            }
            TeufelCommands.RELAY_COMMAND -> {
                if (fromPeer || p.size < 2 + 6) return
                if ((p[0].toInt() and 0xFF) != TeufelWire.RACE_PEER_TYPE) return
                val inner = p.copyOfRange(2, p.size)
                for (innerPacket in TeufelRaceParser().feed(inner)) {
                    guarded { handle(innerPacket, true) }
                }
            }
            TeufelCommands.GET_BATTERY_LEVEL_RACE -> {
                if (p.size < 3) return
                val level = (p[2].toInt() and 0xFF).takeIf { it <= 100 }
                val tws = has(TeufelFeature.BATTERY_TWS)
                if (!tws) {
                    if (!fromPeer) putBattery(Command.BATTERY_LEFT, level)
                } else {
                    val localLeft = localSide != 2
                    val left = if (fromPeer) !localLeft else localLeft
                    if (left) putBattery(Command.BATTERY_LEFT, level) else putBattery(Command.BATTERY_RIGHT, level)
                }
            }
            TeufelCommands.BATTERY_LEVEL_NOTIFICATION -> {
                if (p.size >= 2) {
                    val level = (p[1].toInt() and 0xFF).takeIf { it <= 100 }
                    putBattery(Command.BATTERY_LEFT, level)
                }
            }
            TeufelCommands.BATTERY_LEVEL_TWS_NOTIFICATION -> {
                if (p.size >= 3) {
                    // Byte order inferred: left, then right (OPEN.md item 24).
                    putBattery(Command.BATTERY_LEFT, (p[1].toInt() and 0xFF).takeIf { it <= 100 })
                    putBattery(Command.BATTERY_RIGHT, (p[2].toInt() and 0xFF).takeIf { it <= 100 })
                }
            }
            TeufelCommands.CHARGING_STATUS_NOTIFICATION, TeufelCommands.GET_CHARGING_STATUS -> {
                if (p.size >= 2) {
                    charging = (p[1].toInt() and 0xFF) == 1
                    markChanged()
                }
            }
            TeufelCommands.NOISE_CONTROL_MODE_NOTIFICATION -> {
                if (p.size >= 2) applyNoise((p[1].toInt() and 0xFF).let { if (it in 0..3) it else 0 })
            }
            TeufelCommands.GET_NOISE_CONTROL_MODE -> {
                if (p.size >= 2) applyNoise((p[1].toInt() and 0xFF).let { if (it in 0..3) it else 0 })
            }
            TeufelCommands.GET_PARAMETER -> {
                if (!has(TeufelFeature.NOISE_T2) || p.size < 6) return
                val filter = p[3].toInt() and 0xFF
                val mode = when (filter) {
                    0 -> 0
                    1 -> 1
                    9 -> 2
                    else -> return
                }
                applyNoise(mode)
            }
            TeufelCommands.GET_ADAPTIVE_ANC_MODE -> {
                if (p.size >= 2) {
                    adaptiveAnc = (p[1].toInt() and 0xFF) == 1
                    markChanged()
                }
            }
            TeufelCommands.GET_AUTO_OFF -> {
                if (fromPeer) return
                if (p.size == 1 && (p[0].toInt() and 0xFF) == 0xFF) return
                val seconds = if (model.form == io.github.omegadestroyer.pairfree.protocol.Form.HEADPHONES) {
                    when {
                        p.size >= 3 -> TeufelCodec.u16le(p, 1)
                        p.size >= 2 -> TeufelCodec.u16le(p, 0)
                        else -> return
                    }
                } else {
                    when {
                        p.size >= 2 -> TeufelCodec.u16le(p, 0)
                        p.size >= 3 -> TeufelCodec.u16le(p, 1)
                        else -> return
                    }
                }
                if (seconds in 0..10800) {
                    autoOffSeconds = seconds
                    markChanged()
                }
            }
            TeufelCommands.GET_MULTIPOINT -> if (p.size >= 2) put(Command.MULTIPOINT, Value.Switch((p[1].toInt() and 0xFF) == 1))
            TeufelCommands.GET_SOUND_ICONS_STATUS -> if (p.size >= 2) {
                systemSounds = (p[1].toInt() and 0xFF) == 1
                markChanged()
            }
            TeufelCommands.GET_VOICE_ASSISTANT_STATUS -> if (p.size >= 2) {
                voiceAssistant = (p[1].toInt() and 0xFF) == 1
                markChanged()
            }
            TeufelCommands.GET_DYNAMIC_BASS -> if (p.size >= 2) {
                val on = (p[1].toInt() and 0xFF) == 1
                dynamicBass = on
                put(Command.DYNAMIC_BASS, Value.Switch(on))
            }
            TeufelCommands.GET_ON_EAR_DETECTION -> if (p.size >= 2) {
                put(Command.IN_EAR_DETECTION, Value.Switch((p[1].toInt() and 0xFF) == 1))
            }
            TeufelCommands.GET_TWS_ON_EAR_DETECTION -> if (p.size >= 2) {
                val mode = p[1].toInt() and 0xFF
                put(Command.IN_EAR_DETECTION, Value.Switch(mode in 1..2))
            }
            TeufelCommands.GET_CHARGING_STATUS -> if (p.size >= 2) {
                charging = (p[1].toInt() and 0xFF) == 1
                markChanged()
            }
            TeufelCommands.GET_COLOR -> if (p.isNotEmpty()) {
                colorId = p[0].toInt() and 0xFF
                markChanged()
            }
            TeufelCommands.GET_KEY_STATE -> if (p.size >= 2) {
                val side = lastSent?.takeIf { it.id == TeufelCommands.GET_KEY_STATE }?.payload?.firstOrNull()?.toInt()?.and(0xFF)
                if (side != null) {
                    touchOn[side] = (p[1].toInt() and 0xFF) == 1
                    markChanged()
                }
            }
            TeufelCommands.GET_KEY_MEDIA_FUNCTION -> if (p.size >= 2) {
                val sp = lastSent?.takeIf { it.id == TeufelCommands.GET_KEY_MEDIA_FUNCTION }?.payload
                if (sp != null && sp.size >= 2) {
                    val side = sp[0].toInt() and 0xFF
                    val gesture = sp[1].toInt() and 0xFF
                    val raw = p[1].toInt() and 0xFF
                    val table = if (has(TeufelFeature.TOUCH_P2)) TeufelTables.TOUCH_P2_MEDIA else TeufelTables.TOUCH_T3
                    mediaAction[(side shl 8) or gesture] = if (raw in table.keys) raw else 0
                    markChanged()
                }
            }
            TeufelCommands.GET_KEY_CALL_FUNCTION -> if (p.size >= 2) {
                val sp = lastSent?.takeIf { it.id == TeufelCommands.GET_KEY_CALL_FUNCTION }?.payload
                if (sp != null && sp.size >= 2) {
                    val side = sp[0].toInt() and 0xFF
                    val gesture = sp[1].toInt() and 0xFF
                    val raw = p[1].toInt() and 0xFF
                    callAction[(side shl 8) or gesture] = if (raw in TeufelTables.TOUCH_CALL.keys) raw else 0
                    markChanged()
                }
            }
            TeufelCommands.GET_MIMI_ENABLED -> if (p.size >= 2) {
                mimiEnabled = (p[1].toInt() and 0xFF) == 1
                markChanged()
            }
            TeufelCommands.GET_MIMI_INTENSITY_RACE -> if (p.size >= 2) {
                mimiIntensity = (p[1].toInt() and 0xFF).coerceIn(0, 100)
                markChanged()
            }
            TeufelCommands.GET_EQ_PARAMETER_GAIN -> if (p.size >= 3) {
                val band = lastSent?.takeIf { it.id == TeufelCommands.GET_EQ_PARAMETER_GAIN }?.payload?.firstOrNull()?.toInt()?.and(0xFF)
                if (band != null && band in 0..2) {
                    p2ReadTenths[band] = p[2].toInt()
                    updateP2Gains()
                }
            }
            TeufelCommands.GET_MCU_VERSION -> if (p.size >= 2) {
                mcuVersion = p.copyOfRange(1, p.size).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
                if (firmwareText == null) put(Command.FIRMWARE_VERSION, Value.Text(mcuVersion!!))
                markChanged()
            }
            TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION_RACE -> {
                if (fromPeer || p.size < 6 || packet.type != TeufelWire.RACE_INDICATION) return
                val sentPayload = lastSent?.takeIf { it.id == TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION_RACE }?.payload
                val tws = if (sentPayload != null) sentPayload.size >= 2 else model.form == io.github.omegadestroyer.pairfree.protocol.Form.EARBUDS
                val length = if (tws) p[3].toInt() and 0xFF else p[2].toInt() and 0xFF
                if (length <= 0 || length > p.size) return
                var version = p.copyOfRange(p.size - length, p.size).decodeToString()
                if (version.startsWith("v") || version.startsWith("V")) version = version.substring(1)
                if (tws) version = version.take(5)
                if (version.isEmpty()) return
                firmwareText = version
                put(Command.FIRMWARE_VERSION, Value.Text(version))
            }
            TeufelCommands.READ_NV_KEY -> {
                val sentPayload = lastSent?.takeIf { it.id == TeufelCommands.READ_NV_KEY }?.payload
                if (sentPayload == null || sentPayload.size < 2) return
                val key = TeufelCodec.u16le(sentPayload, 0)
                if (key == 0xF2B5 && p.size > 3) {
                    val channel = p[3].toInt() and 0xFF
                    if (channel == 1 || channel == 2) {
                        localSide = channel
                        markChanged()
                    }
                } else if (key == 0xEF00) {
                    TeufelPad.parseRaceEf00(p)?.let { markChanged() }
                }
            }
        }
        // Ids that use the alias constant in the table (signal no compile-time gap for the duplicate notification enum).
        if (id == TeufelCommands.NOISE_CONTROL_MODE_LEGACY_NOTIFICATION) Unit
        if (id == TeufelCommands.MIMI_HT_PAUSE_NOTIFICATION) Unit
    }

    private fun applyNoise(mode: Int) {
        noiseMode = mode
        put(Command.ANC_MODE, Value.Number(mode))
    }

    override fun setNoise(value: Int): List<ByteArray>? {
        if (has(TeufelFeature.NOISE_T2)) {
            val payload = when (value) {
                0 -> byteArrayOf(0, 11, 1)
                1 -> byteArrayOf(0, 10, 1, 1, 1)
                2 -> byteArrayOf(0, 10, 9, 4, 1)
                else -> return null
            }
            applyNoise(value)
            return listOf(race(TeufelCommands.SET_ANC, payload))
        }
        if (!(has(TeufelFeature.NOISE_PLAIN) || has(TeufelFeature.NOISE_NC3))) return null
        if (value !in (if (has(TeufelFeature.NOISE_NC3)) 0..3 else 0..2)) return null
        applyNoise(value)
        return listOf(race(TeufelCommands.SET_NOISE_CONTROL_MODE, byteArrayOf(value.toByte())))
    }

    override fun setMultipoint(on: Boolean): List<ByteArray>? {
        if (!has(TeufelFeature.MULTIPOINT)) return null
        put(Command.MULTIPOINT, Value.Switch(on))
        return listOf(race(if (on) TeufelCommands.ENABLE_MULTIPOINT else TeufelCommands.DISABLE_MULTIPOINT))
    }

    override fun setSmartPause(on: Boolean): List<ByteArray>? {
        if (has(TeufelFeature.SMART_PAUSE)) {
            put(Command.IN_EAR_DETECTION, Value.Switch(on))
            return listOf(race(if (on) TeufelCommands.ENABLE_ON_EAR_DETECTION else TeufelCommands.DISABLE_ON_EAR_DETECTION))
        }
        if (has(TeufelFeature.SMART_PAUSE_TWS)) {
            put(Command.IN_EAR_DETECTION, Value.Switch(on))
            return listOf(race(TeufelCommands.SET_TWS_ON_EAR_DETECTION, byteArrayOf(if (on) 2 else 0)))
        }
        return null
    }

    override fun setDynamicBass(on: Boolean): List<ByteArray>? {
        if (!has(TeufelFeature.DYNAMIC_BASS)) return null
        dynamicBass = on
        put(Command.DYNAMIC_BASS, Value.Switch(on))
        return listOf(race(TeufelCommands.SET_DYNAMIC_BASS, byteArrayOf(if (on) 1 else 0)))
    }

    override fun padWriteFrames(curve: TeufelPadCurve): List<ByteArray>? {
        if (!has(TeufelFeature.EQ_PAD)) return null
        return TeufelPad.raceFrames(model, curve, peerId)
    }

    override fun changeToggle(key: String, on: Boolean): List<ByteArray>? {
        when (key) {
            "teufel_adaptive_anc" -> if (has(TeufelFeature.ADAPTIVE_ANC)) {
                adaptiveAnc = on
                markChanged()
                return listOf(race(TeufelCommands.SET_ADAPTIVE_ANC_MODE, byteArrayOf(if (on) 1 else 0)))
            }
            "teufel_system_sounds" -> if (has(TeufelFeature.SYSTEM_SOUNDS)) {
                systemSounds = on
                markChanged()
                return listOf(race(if (on) TeufelCommands.ENABLE_SOUND_ICONS else TeufelCommands.DISABLE_SOUND_ICONS))
            }
            "teufel_voice_assistant" -> if (has(TeufelFeature.VOICE_ASSISTANT)) {
                voiceAssistant = on
                markChanged()
                return listOf(race(if (on) TeufelCommands.ENABLE_VOICE_ASSISTANT else TeufelCommands.DISABLE_VOICE_ASSISTANT))
            }
            "teufel_dynamic_bass" -> if (has(TeufelFeature.DYNAMIC_BASS)) {
                dynamicBass = on
                markChanged()
                return listOf(race(TeufelCommands.SET_DYNAMIC_BASS, byteArrayOf(if (on) 1 else 0)))
            }
            "teufel_mimi_enabled" -> if (has(TeufelFeature.MIMI_P2)) {
                mimiEnabled = on
                markChanged()
                return listOf(race(TeufelCommands.SET_MIMI_ENABLED, byteArrayOf(if (on) 1 else 0)))
            }
            "teufel_touch_both" -> if (has(TeufelFeature.TOUCH_AS2)) {
                touchOn[2] = on
                markChanged()
                return listOf(race(if (on) TeufelCommands.ENABLE_KEY else TeufelCommands.DISABLE_KEY, byteArrayOf(2)))
            }
            "teufel_touch_left", "teufel_touch_right" -> if (has(TeufelFeature.TOUCH_T3) || has(TeufelFeature.TOUCH_P2)) {
                val side = if (key.endsWith("left")) 0 else 1
                touchOn[side] = on
                markChanged()
                return listOf(race(if (on) TeufelCommands.ENABLE_KEY else TeufelCommands.DISABLE_KEY, byteArrayOf(side.toByte())))
            }
        }
        return null
    }

    override fun changeChoice(key: String, option: String): List<ByteArray>? {
        if (key == "teufel_noise_mode" && has(TeufelFeature.NOISE_NC3)) {
            val mode = when (option) {
                "off" -> 0
                "anc" -> 1
                "transparency" -> 2
                "conversation" -> 3
                else -> return null
            }
            return setNoise(mode)
        }
        if (key == "teufel_auto_off") {
            val seconds = autoOffSeconds(option) ?: return null
            if (!validAutoOffSet(byteArrayOf(seconds.toByte(), (seconds shr 8).toByte()))) return null
            autoOffSeconds = seconds
            markChanged()
            val p = byteArrayOf(seconds.toByte(), (seconds shr 8).toByte())
            val local = race(TeufelCommands.SET_AUTO_OFF, p)
            val peer = peerId
            return if (has(TeufelFeature.RELAY_TWS) && peer != null) listOf(local, relayFrame(peer, local)) else listOf(local)
        }
        if (key.startsWith("teufel_touch_") && (has(TeufelFeature.TOUCH_T3) || has(TeufelFeature.TOUCH_P2))) {
            val parts = key.removePrefix("teufel_touch_").split("_")
            if (parts.size != 2) return null
            val side = sideFromToken(parts[0]) ?: return null
            if (side !in 0..1) return null
            val gesture = when (parts[1]) {
                "single" -> 1
                "double" -> 2
                "triple" -> 3
                else -> return null
            }
            val table = if (has(TeufelFeature.TOUCH_P2)) TeufelTables.TOUCH_P2_MEDIA else TeufelTables.TOUCH_T3
            if (has(TeufelFeature.TOUCH_P2) && gesture !in 1..2) return null
            val wire = actionWire(table, option) ?: return null
            if (has(TeufelFeature.TOUCH_T3) && gesture == 3 && wire in listOf(7, 8)) return null
            mediaAction[(side shl 8) or gesture] = wire
            markChanged()
            return listOf(race(TeufelCommands.SET_KEY_MEDIA_FUNCTION, byteArrayOf(side.toByte(), gesture.toByte(), wire.toByte())))
        }
        if (key.startsWith("teufel_call_") && has(TeufelFeature.TOUCH_P2)) {
            val parts = key.removePrefix("teufel_call_").split("_")
            if (parts.size != 2) return null
            val side = sideFromToken(parts[0]) ?: return null
            if (side !in 0..1) return null
            val gesture = when (parts[1]) {
                "single" -> 1
                "double" -> 2
                else -> return null
            }
            val wire = actionWire(TeufelTables.TOUCH_CALL, option) ?: return null
            callAction[(side shl 8) or gesture] = wire
            markChanged()
            return listOf(race(TeufelCommands.SET_KEY_CALL_FUNCTION, byteArrayOf(side.toByte(), gesture.toByte(), wire.toByte())))
        }
        return null
    }

    override fun changeLevel(key: String, value: Int): List<ByteArray>? = when (key) {
        "teufel_pad_x" -> writePadLevels(value, padY)
        "teufel_pad_y" -> writePadLevels(padX, value)
        "teufel_mimi_intensity" -> if (has(TeufelFeature.MIMI_P2) && value in 0..100) {
            mimiIntensity = value
            markChanged()
            listOf(race(TeufelCommands.SET_MIMI_INTENSITY_RACE, byteArrayOf(value.toByte())))
        } else null
        else -> null
    }

    override val touchGroup: SettingGroup?
        get() {
            val rows = ArrayList<Setting>()
            if (has(TeufelFeature.TOUCH_AS2)) {
                if (touchOn[2] != null) rows += Setting.Toggle("teufel_touch_both", touchOn[2] == true)
            }
            if (has(TeufelFeature.TOUCH_T3) || has(TeufelFeature.TOUCH_P2)) {
                if (touchOn[0] != null) rows += Setting.Toggle("teufel_touch_left", touchOn[0] == true)
                if (touchOn[1] != null) rows += Setting.Toggle("teufel_touch_right", touchOn[1] == true)
                val gestures = if (has(TeufelFeature.TOUCH_T3)) listOf("single" to 1, "double" to 2, "triple" to 3) else listOf("single" to 1, "double" to 2)
                val table = if (has(TeufelFeature.TOUCH_P2)) TeufelTables.TOUCH_P2_MEDIA else TeufelTables.TOUCH_T3
                if (mediaAction.isNotEmpty()) {
                    for (side in 0..1) for ((token, gesture) in gestures) {
                        val options = if (has(TeufelFeature.TOUCH_T3) && gesture == 3) {
                            table.entries.filter { it.key !in listOf(7, 8) }.sortedBy { it.key }.map { it.value }
                        } else optionList(table)
                        rows += Setting.Choice(
                            touchKey(sideKey(side), token),
                            actionKey(table, mediaAction[(side shl 8) or gesture]),
                            options,
                        )
                    }
                }
                if (has(TeufelFeature.TOUCH_P2) && callAction.isNotEmpty()) {
                    for (side in 0..1) for ((token, gesture) in gestures) {
                        rows += Setting.Choice(
                            callKey(sideKey(side), token),
                            actionKey(TeufelTables.TOUCH_CALL, callAction[(side shl 8) or gesture]),
                            optionList(TeufelTables.TOUCH_CALL),
                        )
                    }
                }
            }
            return if (rows.isEmpty()) null else SettingGroup("teufel_touch", SettingTab.CONTROLS, rows)
        }
}
