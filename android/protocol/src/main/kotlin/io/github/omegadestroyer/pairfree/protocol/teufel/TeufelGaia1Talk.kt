package io.github.omegadestroyer.pairfree.protocol.teufel

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlin.math.roundToInt

/**
 * The GAIA v1 Teufel headphones and earbuds (docs/teufel/PROTOCOL.md sections 2 and 5): vendor 000A for Qualcomm's
 * battery, timer, EQ, Mimi and firmware commands, and vendor 2CC2 for Teufel's own settings.
 */
public class TeufelGaia1Talk(model: TeufelModel) : TeufelTalk(model) {
    private val parser = TeufelGaiaParser()
    private var lastSent: TeufelGaiaPacket? = null

    override val pacing: Pacing = Pacing(replyMs = 10_000L, gapMs = 50L, startGapMs = 50L, pollMs = 30_000L, showAtStart = true)

    private fun qc(command: Int, payload: ByteArray = ByteArray(0)): ByteArray = TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, command, payload)
    private fun tf(command: Int, payload: ByteArray = ByteArray(0)): ByteArray = TeufelCodec.gaia1(TeufelWire.VENDOR_TEUFEL, command, payload)

    private fun packetOf(bytes: ByteArray): TeufelGaiaPacket? = TeufelGaiaParser().feed(bytes).firstOrNull()

    override fun bytes(message: ByteArray): ByteArray {
        packetOf(message)?.let { lastSent = it }
        return message
    }

    override fun replyMs(message: ByteArray): Long {
        val p = packetOf(message) ?: return pacing.replyMs
        return if (p.vendor == TeufelWire.VENDOR_QUALCOMM && p.baseCommand == TeufelCommands.GET_BATTERY_LEVEL) 500L else pacing.replyMs
    }

    override fun start(): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        if (has(TeufelFeature.BATTERY_SINGLE)) {
            out += qc(TeufelCommands.GET_BATTERY_LEVEL)
            out += qc(TeufelCommands.REGISTER_NOTIFICATION, byteArrayOf(TeufelWire.GAIA1_EVENT_BATTERY.toByte()))
            out += qc(TeufelCommands.REGISTER_NOTIFICATION, byteArrayOf(TeufelWire.GAIA1_EVENT_CHARGER.toByte()))
        }
        if (has(TeufelFeature.NOISE_PLAIN)) out += tf(TeufelCommands.TEUFEL_GET_NOISE_CONTROL_MODE)
        if (has(TeufelFeature.ANC_LEVEL)) out += tf(TeufelCommands.TEUFEL_GET_ANC_ACTIVE_LEVEL)
        if (has(TeufelFeature.ANC_BUTTON)) out += tf(TeufelCommands.TEUFEL_GET_ANC_LEVEL_CYCLE)
        if (has(TeufelFeature.DYNAMORE)) out += tf(TeufelCommands.TEUFEL_GET_DYNAMORE_STATUS)
        if (has(TeufelFeature.DYNAMIC_BASS)) out += tf(TeufelCommands.TEUFEL_GET_DYNAMIC_BASS_STATUS)
        if (has(TeufelFeature.SMART_PAUSE)) out += tf(TeufelCommands.TEUFEL_GET_ON_EAR_DETECTION)
        if (has(TeufelFeature.VOICE_ASSISTANT)) out += tf(TeufelCommands.TEUFEL_GET_VOICE_ASSISTANT)
        if (has(TeufelFeature.AUTO_PLAY)) out += tf(TeufelCommands.TEUFEL_GET_AUTO_PLAY_STATUS)
        if (has(TeufelFeature.SYSTEM_SOUNDS) || has(TeufelFeature.SYSTEM_SOUNDS_INVERTED)) out += tf(TeufelCommands.TEUFEL_GET_SOUND_ICONS_STATUS)
        if (has(TeufelFeature.AUTO_OFF_G1)) out += qc(TeufelCommands.GET_TIMER_CONFIGURATION, byteArrayOf(0))
        if (has(TeufelFeature.MIMI_G1)) {
            out += qc(TeufelCommands.GET_MIMI_ACTIVE)
            out += qc(TeufelCommands.GET_MIMI_INTENSITY)
        }
        if (has(TeufelFeature.TOUCH_RBP)) {
            for (side in 0..1) {
                out += tf(TeufelCommands.TEUFEL_GET_KEY_STATE, byteArrayOf(side.toByte()))
                for (gesture in 1..3) {
                    out += tf(TeufelCommands.TEUFEL_GET_KEY_MEDIA_FUNCTION, byteArrayOf(side.toByte(), gesture.toByte()))
                    out += tf(TeufelCommands.TEUFEL_GET_KEY_CALL_FUNCTION, byteArrayOf(side.toByte(), gesture.toByte()))
                }
            }
        }
        if (has(TeufelFeature.FIRMWARE)) out += qc(TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION)
        return out
    }

    override fun poll(): List<ByteArray> = if (has(TeufelFeature.BATTERY_SINGLE)) listOf(qc(TeufelCommands.GET_BATTERY_LEVEL)) else emptyList()

    override fun feed(bytes: ByteArray): Fed {
        dirty = false
        val answers = ArrayList<Any>()
        for (packet in parser.feed(bytes)) {
            answers += packet
            guarded { handle(packet) }
        }
        return Fed(dirty, answers)
    }

    override fun answers(sent: ByteArray, got: Any): Boolean {
        if (got !is TeufelGaiaPacket) return false
        val request = packetOf(sent) ?: return false
        return got.version == TeufelWire.VERSION_GAIA1 && got.acknowledgement &&
            got.vendor == request.vendor && got.baseCommand == request.baseCommand
    }

    private fun fullFrame(message: ByteArray): TeufelGaiaPacket? {
        if (message.size < 9) return null
        if ((message[0].toInt() and 0xFF) != TeufelWire.START_BYTE) return null
        if ((message[2].toInt() and TeufelWire.FLAGS_CHECKSUM) == 0) return null
        val length = message[3].toInt() and 0xFF
        if (message.size != 9 + length) return null
        if ((message[8 + length].toInt() and 0xFF) != TeufelCodec.checksum(message, 0, 8 + length)) return null
        return TeufelGaiaParser().feed(message).firstOrNull()
    }

    private fun eqParamIdValid(id: Int): Boolean {
        if (id == 0x0101) return true
        if ((id and 0xFF00) != 0x0100) return false
        val band = (id shr 4) and 0xF
        val type = id and 0xF
        return band in 1..5 && type in 1..3
    }

    override fun allowed(message: ByteArray): Boolean {
        val p = fullFrame(message) ?: return false
        if (p.version != TeufelWire.VERSION_GAIA1) return false
        if (p.acknowledgement) return false
        val payload = p.payload
        return when (p.vendor) {
            TeufelWire.VENDOR_QUALCOMM -> when (p.command) {
                TeufelCommands.GET_BATTERY_LEVEL -> has(TeufelFeature.BATTERY_SINGLE) && payload.isEmpty()
                TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION -> has(TeufelFeature.FIRMWARE) && payload.isEmpty()
                TeufelCommands.GET_TIMER_CONFIGURATION -> has(TeufelFeature.AUTO_OFF_G1) && payload.contentEquals(byteArrayOf(0))
                TeufelCommands.SET_TIMER_CONFIGURATION -> has(TeufelFeature.AUTO_OFF_G1) && payload.size == 3 && payload[0].toInt() == 0 &&
                    TeufelCodec.u16be(payload, 1) in 0..10800 &&
                    (has(TeufelFeature.AUTO_OFF_CAN_DISABLE) || TeufelCodec.u16be(payload, 1) != 0)
                TeufelCommands.REGISTER_NOTIFICATION -> has(TeufelFeature.BATTERY_SINGLE) && payload.size == 1 &&
                    (payload[0].toInt() and 0xFF) in listOf(TeufelWire.GAIA1_EVENT_BATTERY, TeufelWire.GAIA1_EVENT_CHARGER)
                TeufelCommands.SET_EQ_CONTROL -> has(TeufelFeature.EQ_PAD) && payload.contentEquals(byteArrayOf(1))
                TeufelCommands.SET_USER_EQ_PARAMETER -> has(TeufelFeature.EQ_PAD) && payload.size == 5 &&
                    TeufelCodec.u16be(payload, 0) == 0x0101 && payload[4].toInt() == 0
                TeufelCommands.SET_USER_EQ_GROUP_PARAMETER -> has(TeufelFeature.EQ_PAD) && groupPayloadValid(payload)
                TeufelCommands.GET_USER_EQ_PARAMETER -> has(TeufelFeature.EQ_PAD) && payload.size == 2 && eqParamIdValid(TeufelCodec.u16be(payload, 0))
                TeufelCommands.GET_EQ_CONTROL -> has(TeufelFeature.EQ_PAD) && payload.isEmpty()
                TeufelCommands.GET_MIMI_ACTIVE -> has(TeufelFeature.MIMI_G1) && payload.isEmpty()
                TeufelCommands.SET_MIMI_ACTIVE -> has(TeufelFeature.MIMI_G1) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..1
                TeufelCommands.GET_MIMI_INTENSITY -> has(TeufelFeature.MIMI_G1) && payload.isEmpty()
                TeufelCommands.SET_MIMI_INTENSITY -> has(TeufelFeature.MIMI_G1) && payload.size == 2 && TeufelCodec.u16be(payload, 0) in 0..32767
                else -> false
            }
            TeufelWire.VENDOR_TEUFEL -> when (p.command) {
                TeufelCommands.TEUFEL_GET_NOISE_CONTROL_MODE -> has(TeufelFeature.NOISE_PLAIN) && payload.isEmpty()
                TeufelCommands.TEUFEL_SET_NOISE_CONTROL_MODE -> has(TeufelFeature.NOISE_PLAIN) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..2
                TeufelCommands.TEUFEL_GET_ANC_ACTIVE_LEVEL -> has(TeufelFeature.ANC_LEVEL) && payload.isEmpty()
                TeufelCommands.TEUFEL_SET_ANC_ACTIVE_LEVEL -> has(TeufelFeature.ANC_LEVEL) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..2
                TeufelCommands.TEUFEL_GET_ANC_LEVEL_CYCLE -> has(TeufelFeature.ANC_BUTTON) && payload.isEmpty()
                TeufelCommands.TEUFEL_SET_ANC_LEVEL_CYCLE -> has(TeufelFeature.ANC_BUTTON) && payload.size == 2 &&
                    (payload[0].toInt() and 0xFF) in 0..7 && (payload[1].toInt() and 0xFF) in 0..7 &&
                    ((payload[0].toInt() or payload[1].toInt()) and 0xFF) != 0
                TeufelCommands.TEUFEL_GET_KEY_STATE -> has(TeufelFeature.TOUCH_RBP) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..1
                TeufelCommands.TEUFEL_ENABLE_KEY_FUNCTION, TeufelCommands.TEUFEL_DISABLE_KEY_FUNCTION ->
                    has(TeufelFeature.TOUCH_RBP) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..1
                TeufelCommands.TEUFEL_GET_KEY_MEDIA_FUNCTION -> has(TeufelFeature.TOUCH_RBP) && payload.size == 2 &&
                    (payload[0].toInt() and 0xFF) in 0..1 && (payload[1].toInt() and 0xFF) in 1..3
                TeufelCommands.TEUFEL_SET_KEY_MEDIA_FUNCTION -> has(TeufelFeature.TOUCH_RBP) && payload.size == 3 &&
                    (payload[0].toInt() and 0xFF) in 0..1 && (payload[1].toInt() and 0xFF) in 1..3 &&
                    (payload[2].toInt() and 0xFF) in TeufelTables.TOUCH_RBP_MEDIA.keys
                TeufelCommands.TEUFEL_GET_KEY_CALL_FUNCTION -> has(TeufelFeature.TOUCH_RBP) && payload.size == 2 &&
                    (payload[0].toInt() and 0xFF) in 0..1 && (payload[1].toInt() and 0xFF) in 1..3
                TeufelCommands.TEUFEL_SET_KEY_CALL_FUNCTION -> has(TeufelFeature.TOUCH_RBP) && payload.size == 3 &&
                    (payload[0].toInt() and 0xFF) in 0..1 && (payload[1].toInt() and 0xFF) in 1..3 &&
                    (payload[2].toInt() and 0xFF) in TeufelTables.TOUCH_CALL.keys
                TeufelCommands.TEUFEL_DISABLE_SOUND_ICONS, TeufelCommands.TEUFEL_ENABLE_SOUND_ICONS, TeufelCommands.TEUFEL_GET_SOUND_ICONS_STATUS ->
                    (has(TeufelFeature.SYSTEM_SOUNDS) || has(TeufelFeature.SYSTEM_SOUNDS_INVERTED)) && payload.isEmpty()
                TeufelCommands.TEUFEL_ENABLE_DYNAMORE, TeufelCommands.TEUFEL_DISABLE_DYNAMORE, TeufelCommands.TEUFEL_GET_DYNAMORE_STATUS ->
                    has(TeufelFeature.DYNAMORE) && payload.isEmpty()
                TeufelCommands.TEUFEL_ENABLE_DYNAMIC_BASS, TeufelCommands.TEUFEL_DISABLE_DYNAMIC_BASS, TeufelCommands.TEUFEL_GET_DYNAMIC_BASS_STATUS ->
                    has(TeufelFeature.DYNAMIC_BASS) && payload.isEmpty()
                TeufelCommands.TEUFEL_ENABLE_ON_EAR_DETECTION, TeufelCommands.TEUFEL_DISABLE_ON_EAR_DETECTION, TeufelCommands.TEUFEL_GET_ON_EAR_DETECTION ->
                    has(TeufelFeature.SMART_PAUSE) && payload.isEmpty()
                TeufelCommands.TEUFEL_ENABLE_VOICE_ASSISTANT, TeufelCommands.TEUFEL_DISABLE_VOICE_ASSISTANT, TeufelCommands.TEUFEL_GET_VOICE_ASSISTANT ->
                    has(TeufelFeature.VOICE_ASSISTANT) && payload.isEmpty()
                TeufelCommands.TEUFEL_ENABLE_AUTO_PLAY, TeufelCommands.TEUFEL_DISABLE_AUTO_PLAY, TeufelCommands.TEUFEL_GET_AUTO_PLAY_STATUS ->
                    has(TeufelFeature.AUTO_PLAY) && payload.isEmpty()
                else -> false
            }
            else -> false
        }
    }

    private fun groupPayloadValid(payload: ByteArray): Boolean {
        if (payload.size < 4) return false
        val count = TeufelCodec.u16be(payload, 0)
        if (count !in 7..15) return false
        if (payload.size != 2 + count * 4 + 2) return false
        if (payload[payload.size - 2].toInt() != 0 || payload[payload.size - 1].toInt() != 0) return false
        var at = 2
        repeat(count) {
            val id = TeufelCodec.u16be(payload, at)
            if (!eqParamIdValid(id)) return false
            at += 4
        }
        return true
    }

    private fun handle(packet: TeufelGaiaPacket) {
        if (packet.version != TeufelWire.VERSION_GAIA1) return
        // Events: 4003 [event id][data...]
        if (packet.command == TeufelCommands.EVENT_NOTIFICATION) {
            val p = packet.payload
            if (p.isEmpty()) return
            val event = p[0].toInt() and 0xFF
            val data = p.getOrNull(1)?.toInt()?.and(0xFF) ?: return
            when (event) {
                TeufelWire.GAIA1_EVENT_BATTERY -> if (has(TeufelFeature.BATTERY_SINGLE) && data <= 100) {
                    putBattery(Command.BATTERY_LEFT, data)
                }
                TeufelWire.GAIA1_EVENT_CHARGER -> {
                    charging = data == 1
                    markChanged()
                }
                0x88 -> if (has(TeufelFeature.DYNAMORE)) {
                    dynamore = data == 1
                    if (dynamore != null) markChanged()
                }
            }
            return
        }
        if (!packet.acknowledgement) return
        val p = packet.payload
        if (p.isEmpty() || p[0].toInt() != 0) return
        // Data after the status byte.
        val data = if (p.size > 1) p.copyOfRange(1, p.size) else ByteArray(0)
        val cmd = packet.baseCommand
        val vendor = packet.vendor
        if (vendor == TeufelWire.VENDOR_QUALCOMM) {
            when (cmd) {
                TeufelCommands.GET_BATTERY_LEVEL -> {
                    if (!has(TeufelFeature.BATTERY_SINGLE)) return
                    val raw: Int = when {
                        data.size >= 2 -> TeufelCodec.u16be(data, 0)
                        data.size == 1 -> data[0].toInt() and 0xFF
                        else -> return
                    }
                    val percent = if (model.batteryTable == TeufelBatteryTable.PERCENT) raw.takeIf { it <= 100 }
                    else batteryPercent(model.batteryTable, raw)
                    putBattery(Command.BATTERY_LEFT, percent)
                }
                TeufelCommands.GET_TIMER_CONFIGURATION -> {
                    if (data.size < 3 || (data[0].toInt() and 0xFF) != 0) return
                    autoOffSeconds = TeufelCodec.u16be(data, 1).coerceIn(0, 10800)
                    markChanged()
                }
                TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION -> {
                    if (p.size < 9) return
                    val text = if (p.size >= 17) {
                        val lsbHi = TeufelCodec.u16be(p, 13)
                        val lsbLo = TeufelCodec.u16be(p, 15)
                        if (model.name == "REAL BLUE PRO") "$lsbHi.${(lsbLo shr 8) and 0xFF}.${lsbLo and 0xFF}"
                        else "$lsbHi.$lsbLo"
                    } else {
                        TeufelCodec.u16be(p, 7).toString()
                    }
                    firmwareText = text
                    put(Command.FIRMWARE_VERSION, Value.Text(text))
                }
                TeufelCommands.GET_MIMI_ACTIVE -> if (data.isNotEmpty()) {
                    mimiEnabled = (data[0].toInt() and 0xFF) == 1
                    markChanged()
                }
                TeufelCommands.GET_MIMI_INTENSITY -> if (data.size >= 2) {
                    val v = TeufelCodec.u16be(data, 0)
                    mimiIntensity = (v * 100.0 / 32767.0).roundToInt().coerceIn(0, 100)
                    markChanged()
                }
            }
            return
        }
        if (vendor != TeufelWire.VENDOR_TEUFEL) return
        when (cmd) {
            TeufelCommands.TEUFEL_GET_NOISE_CONTROL_MODE -> if (data.isNotEmpty()) {
                val mode = (data[0].toInt() and 0xFF).let { if (it in 0..2) it else 0 }
                noiseMode = mode
                put(Command.ANC_MODE, Value.Number(mode))
            }
            TeufelCommands.TEUFEL_GET_ANC_ACTIVE_LEVEL -> if (data.isNotEmpty()) {
                val level = (data[0].toInt() and 0xFF).let { if (it in 0..2) it else 0 }
                ancLevel = level
                markChanged()
            }
            TeufelCommands.TEUFEL_GET_ANC_LEVEL_CYCLE -> if (data.size >= 2) {
                val trans = data[0].toInt() and 0xFF
                val anc = data[1].toInt() and 0xFF
                if (trans <= 7 && anc <= 7) {
                    ancButtonTransparency = (trans and 1) != 0
                    ancButtonLow = (anc and 1) != 0
                    ancButtonMid = (anc and 2) != 0
                    ancButtonHigh = (anc and 4) != 0
                    markChanged()
                }
            }
            TeufelCommands.TEUFEL_GET_ON_EAR_DETECTION -> if (data.isNotEmpty()) {
                val on = (data[0].toInt() and 0xFF) == 1
                put(Command.IN_EAR_DETECTION, Value.Switch(on))
            }
            TeufelCommands.TEUFEL_GET_VOICE_ASSISTANT -> if (data.isNotEmpty()) {
                voiceAssistant = (data[0].toInt() and 0xFF) == 1
                markChanged()
            }
            TeufelCommands.TEUFEL_GET_AUTO_PLAY_STATUS -> if (data.isNotEmpty()) {
                autoPlay = (data[0].toInt() and 0xFF) == 1
                markChanged()
            }
            TeufelCommands.TEUFEL_GET_SOUND_ICONS_STATUS -> if (data.isNotEmpty()) {
                val raw = (data[0].toInt() and 0xFF) == 1
                systemSounds = if (has(TeufelFeature.SYSTEM_SOUNDS_INVERTED)) !raw else raw
                markChanged()
            }
            TeufelCommands.TEUFEL_GET_DYNAMORE_STATUS -> if (data.isNotEmpty()) {
                dynamore = (data[0].toInt() and 0xFF) == 1
                markChanged()
            }
            TeufelCommands.TEUFEL_GET_DYNAMIC_BASS_STATUS -> if (data.isNotEmpty()) {
                dynamicBass = (data[0].toInt() and 0xFF) == 1
                markChanged()
            }
            TeufelCommands.TEUFEL_GET_KEY_STATE -> if (data.isNotEmpty()) {
                val side = lastSent?.takeIf { it.vendor == TeufelWire.VENDOR_TEUFEL && it.baseCommand == TeufelCommands.TEUFEL_GET_KEY_STATE }?.payload?.firstOrNull()?.toInt()?.and(0xFF)
                if (side != null && side in 0..1) {
                    touchOn[side] = (data[0].toInt() and 0xFF) == 1
                    markChanged()
                }
            }
            TeufelCommands.TEUFEL_GET_KEY_MEDIA_FUNCTION -> if (data.isNotEmpty()) {
                val sp = lastSent?.takeIf { it.vendor == TeufelWire.VENDOR_TEUFEL && it.baseCommand == TeufelCommands.TEUFEL_GET_KEY_MEDIA_FUNCTION }?.payload
                if (sp != null && sp.size >= 2) {
                    val side = sp[0].toInt() and 0xFF
                    val gesture = sp[1].toInt() and 0xFF
                    val raw = data[0].toInt() and 0xFF
                    mediaAction[(side shl 8) or gesture] = if (raw in TeufelTables.TOUCH_RBP_MEDIA.keys) raw else 0
                    markChanged()
                }
            }
            TeufelCommands.TEUFEL_GET_KEY_CALL_FUNCTION -> if (data.isNotEmpty()) {
                val sp = lastSent?.takeIf { it.vendor == TeufelWire.VENDOR_TEUFEL && it.baseCommand == TeufelCommands.TEUFEL_GET_KEY_CALL_FUNCTION }?.payload
                if (sp != null && sp.size >= 2) {
                    val side = sp[0].toInt() and 0xFF
                    val gesture = sp[1].toInt() and 0xFF
                    val raw = data[0].toInt() and 0xFF
                    callAction[(side shl 8) or gesture] = if (raw in TeufelTables.TOUCH_CALL.keys) raw else 0
                    markChanged()
                }
            }
        }
    }

    /** The per-model millivolt table of the app (z7.M2.e); app quirk: a reading <= 3000 mV shows 100 %. */
    private fun batteryPercent(table: TeufelBatteryTable, mv: Int): Int {
        val points: List<Pair<Int, Int>> = when (table) {
            TeufelBatteryTable.A -> listOf(3000 to 0, 3640 to 10, 3690 to 20, 3730 to 30, 3770 to 40, 3800 to 50, 3840 to 60, 3890 to 70, 3960 to 80, 4050 to 90, 5000 to 100)
            TeufelBatteryTable.B -> listOf(3000 to 0, 3464 to 20, 3510 to 40, 3736 to 60, 3803 to 80, 5000 to 100)
            else -> listOf(3000 to 0, 3650 to 10, 3700 to 20, 3730 to 30, 3750 to 40, 3770 to 50, 3800 to 60, 3850 to 70, 3920 to 80, 3970 to 90, 5000 to 100)
        }
        var chosen: Int? = null
        for ((threshold, percent) in points) {
            if (mv > threshold) chosen = percent else break
        }
        return chosen ?: 100
    }

    override fun setNoise(value: Int): List<ByteArray>? {
        if (!has(TeufelFeature.NOISE_PLAIN) || value !in 0..2) return null
        noiseMode = value
        put(Command.ANC_MODE, Value.Number(value))
        return listOf(tf(TeufelCommands.TEUFEL_SET_NOISE_CONTROL_MODE, byteArrayOf(value.toByte())))
    }

    override fun setMultipoint(on: Boolean): List<ByteArray>? = null

    override fun setSmartPause(on: Boolean): List<ByteArray>? {
        if (!has(TeufelFeature.SMART_PAUSE)) return null
        put(Command.IN_EAR_DETECTION, Value.Switch(on))
        return listOf(tf(if (on) TeufelCommands.TEUFEL_ENABLE_ON_EAR_DETECTION else TeufelCommands.TEUFEL_DISABLE_ON_EAR_DETECTION))
    }

    override fun setDynamicBass(on: Boolean): List<ByteArray>? {
        if (!has(TeufelFeature.DYNAMIC_BASS)) return null
        dynamicBass = on
        put(Command.DYNAMIC_BASS, Value.Switch(on))
        return listOf(tf(if (on) TeufelCommands.TEUFEL_ENABLE_DYNAMIC_BASS else TeufelCommands.TEUFEL_DISABLE_DYNAMIC_BASS))
    }

    override fun padWriteFrames(curve: TeufelPadCurve): List<ByteArray>? {
        val spec = model.pad ?: return null
        if (!has(TeufelFeature.EQ_PAD)) return null
        return TeufelPad.gaia1Frames(spec, curve)
    }

    override fun changeToggle(key: String, on: Boolean): List<ByteArray>? {
        when (key) {
            "teufel_system_sounds" -> if (has(TeufelFeature.SYSTEM_SOUNDS) || has(TeufelFeature.SYSTEM_SOUNDS_INVERTED)) {
                systemSounds = on
                markChanged()
                return listOf(tf(if (on) TeufelCommands.TEUFEL_ENABLE_SOUND_ICONS else TeufelCommands.TEUFEL_DISABLE_SOUND_ICONS))
            }
            "teufel_dynamic_bass" -> if (has(TeufelFeature.DYNAMIC_BASS)) {
                dynamicBass = on
                markChanged()
                return listOf(tf(if (on) TeufelCommands.TEUFEL_ENABLE_DYNAMIC_BASS else TeufelCommands.TEUFEL_DISABLE_DYNAMIC_BASS))
            }
            "teufel_dynamore" -> if (has(TeufelFeature.DYNAMORE)) {
                dynamore = on
                markChanged()
                return listOf(tf(if (on) TeufelCommands.TEUFEL_ENABLE_DYNAMORE else TeufelCommands.TEUFEL_DISABLE_DYNAMORE))
            }
            "teufel_voice_assistant" -> if (has(TeufelFeature.VOICE_ASSISTANT)) {
                voiceAssistant = on
                markChanged()
                return listOf(tf(if (on) TeufelCommands.TEUFEL_ENABLE_VOICE_ASSISTANT else TeufelCommands.TEUFEL_DISABLE_VOICE_ASSISTANT))
            }
            "teufel_auto_play" -> if (has(TeufelFeature.AUTO_PLAY)) {
                autoPlay = on
                markChanged()
                return listOf(tf(if (on) TeufelCommands.TEUFEL_ENABLE_AUTO_PLAY else TeufelCommands.TEUFEL_DISABLE_AUTO_PLAY))
            }
            "teufel_mimi_enabled" -> if (has(TeufelFeature.MIMI_G1)) {
                mimiEnabled = on
                markChanged()
                return listOf(qc(TeufelCommands.SET_MIMI_ACTIVE, byteArrayOf(if (on) 1 else 0)))
            }
            "teufel_touch_left", "teufel_touch_right" -> if (has(TeufelFeature.TOUCH_RBP)) {
                val side = if (key.endsWith("left")) 0 else 1
                touchOn[side] = on
                markChanged()
                return listOf(tf(if (on) TeufelCommands.TEUFEL_ENABLE_KEY_FUNCTION else TeufelCommands.TEUFEL_DISABLE_KEY_FUNCTION, byteArrayOf(side.toByte())))
            }
            "teufel_anc_button_transparency", "teufel_anc_button_low", "teufel_anc_button_mid", "teufel_anc_button_high" ->
                if (has(TeufelFeature.ANC_BUTTON)) return ancButtonToggle(key, on)
        }
        return null
    }

    private fun ancButtonToggle(key: String, on: Boolean): List<ByteArray>? {
        var trans = ancButtonTransparency ?: false
        var low = ancButtonLow ?: false
        var mid = ancButtonMid ?: false
        var high = ancButtonHigh ?: false
        when (key) {
            "teufel_anc_button_transparency" -> trans = on
            "teufel_anc_button_low" -> low = on
            "teufel_anc_button_mid" -> mid = on
            "teufel_anc_button_high" -> high = on
        }
        val tMask = if (trans) 1 else 0
        val aMask = (if (low) 1 else 0) or (if (mid) 2 else 0) or (if (high) 4 else 0)
        if (tMask == 0 && aMask == 0) return null
        ancButtonTransparency = trans
        ancButtonLow = low
        ancButtonMid = mid
        ancButtonHigh = high
        markChanged()
        return listOf(tf(TeufelCommands.TEUFEL_SET_ANC_LEVEL_CYCLE, byteArrayOf(tMask.toByte(), aMask.toByte())))
    }

    override fun changeChoice(key: String, option: String): List<ByteArray>? {
        if (key == "teufel_auto_off") {
            val seconds = autoOffSeconds(option) ?: return null
            if (seconds !in 0..10800) return null
            if (seconds == 0 && !has(TeufelFeature.AUTO_OFF_CAN_DISABLE)) return null
            autoOffSeconds = seconds
            markChanged()
            val p = ByteArray(3)
            p[0] = 0
            TeufelCodec.putU16be(p, 1, seconds)
            return listOf(qc(TeufelCommands.SET_TIMER_CONFIGURATION, p))
        }
        if (key == "teufel_anc_level" && has(TeufelFeature.ANC_LEVEL)) {
            val level = when (option) {
                "low" -> 0
                "mid" -> 1
                "high" -> 2
                else -> return null
            }
            ancLevel = level
            markChanged()
            return listOf(tf(TeufelCommands.TEUFEL_SET_ANC_ACTIVE_LEVEL, byteArrayOf(level.toByte())))
        }
        if (key.startsWith("teufel_touch_") && has(TeufelFeature.TOUCH_RBP)) {
            val parts = key.removePrefix("teufel_touch_").split("_")
            if (parts.size != 2) return null
            val side = sideFromToken(parts[0]) ?: return null
            val gesture = when (parts[1]) {
                "single" -> 1
                "double" -> 2
                "triple" -> 3
                else -> return null
            }
            val wire = actionWire(TeufelTables.TOUCH_RBP_MEDIA, option) ?: return null
            mediaAction[(side shl 8) or gesture] = wire
            markChanged()
            return listOf(tf(TeufelCommands.TEUFEL_SET_KEY_MEDIA_FUNCTION, byteArrayOf(side.toByte(), gesture.toByte(), wire.toByte())))
        }
        if (key.startsWith("teufel_call_") && has(TeufelFeature.TOUCH_RBP)) {
            val parts = key.removePrefix("teufel_call_").split("_")
            if (parts.size != 2) return null
            val side = sideFromToken(parts[0]) ?: return null
            val gesture = when (parts[1]) {
                "single" -> 1
                "double" -> 2
                "triple" -> 3
                else -> return null
            }
            val wire = actionWire(TeufelTables.TOUCH_CALL, option) ?: return null
            callAction[(side shl 8) or gesture] = wire
            markChanged()
            return listOf(tf(TeufelCommands.TEUFEL_SET_KEY_CALL_FUNCTION, byteArrayOf(side.toByte(), gesture.toByte(), wire.toByte())))
        }
        return null
    }

    override fun changeLevel(key: String, value: Int): List<ByteArray>? = when (key) {
        "teufel_pad_x" -> writePadLevels(value, padY)
        "teufel_pad_y" -> writePadLevels(padX, value)
        "teufel_mimi_intensity" -> if (has(TeufelFeature.MIMI_G1) && value in 0..100) {
            mimiIntensity = value
            markChanged()
            val raw = (value / 100.0 * 32767.0).toInt().coerceIn(0, 32767)
            val p = ByteArray(2)
            TeufelCodec.putU16be(p, 0, raw)
            listOf(qc(TeufelCommands.SET_MIMI_INTENSITY, p))
        } else null
        else -> null
    }

    override val touchGroup: SettingGroup?
        get() {
            if (!has(TeufelFeature.TOUCH_RBP)) return null
            val rows = ArrayList<Setting>()
            if (touchOn[0] != null) rows += Setting.Toggle("teufel_touch_left", touchOn[0] == true)
            if (touchOn[1] != null) rows += Setting.Toggle("teufel_touch_right", touchOn[1] == true)
            val tokens = listOf("single" to 1, "double" to 2, "triple" to 3)
            if (mediaAction.isNotEmpty()) {
                for (side in 0..1) for ((token, gesture) in tokens) {
                    rows += Setting.Choice(
                        touchKey(sideKey(side), token),
                        actionKey(TeufelTables.TOUCH_RBP_MEDIA, mediaAction[(side shl 8) or gesture]),
                        optionList(TeufelTables.TOUCH_RBP_MEDIA),
                    )
                }
            }
            if (callAction.isNotEmpty()) {
                for (side in 0..1) for ((token, gesture) in tokens) {
                    rows += Setting.Choice(
                        callKey(sideKey(side), token),
                        actionKey(TeufelTables.TOUCH_CALL, callAction[(side shl 8) or gesture]),
                        optionList(TeufelTables.TOUCH_CALL),
                    )
                }
            }
            return if (rows.isEmpty()) null else SettingGroup("teufel_touch", SettingTab.CONTROLS, rows)
        }
}
