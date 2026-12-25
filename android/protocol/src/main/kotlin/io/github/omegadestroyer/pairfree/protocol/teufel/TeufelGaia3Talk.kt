package io.github.omegadestroyer.pairfree.protocol.teufel

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/** AIRY TWS PRO: GAIA v3 on Teufel vendor 2CC2, feature 0x20 (docs/teufel/PROTOCOL.md section 3). */
public class TeufelGaia3Talk(model: TeufelModel) : TeufelTalk(model) {
    private val parser = TeufelGaiaParser()
    private var lastSent: TeufelGaiaPacket? = null

    override val pacing: Pacing = Pacing(replyMs = 10_000L, gapMs = 50L, startGapMs = 50L, pollMs = 30_000L, showAtStart = true)

    private fun frame(id: Int, payload: ByteArray = ByteArray(0)): ByteArray = TeufelCodec.gaia3(id, payload)

    private fun packetOf(bytes: ByteArray): TeufelGaiaPacket? = TeufelGaiaParser().feed(bytes).firstOrNull()

    override fun bytes(message: ByteArray): ByteArray {
        packetOf(message)?.let { lastSent = it }
        return message
    }

    override fun start(): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        out += frame(TeufelCommands.BATTERY_GET)
        if (has(TeufelFeature.NOISE_PLAIN)) out += frame(TeufelCommands.NOISE_CONTROL_MODE_GET)
        if (has(TeufelFeature.ADAPTIVE_ANC)) out += frame(TeufelCommands.ANC_ACTIVE_LEVEL_GET)
        if (has(TeufelFeature.TOUCH_G3)) {
            for (side in 0..2) out += frame(TeufelCommands.TOUCH_STATE_GET, byteArrayOf(side.toByte()))
            for (side in 0..1) for (gesture in 0..3) {
                out += frame(TeufelCommands.TOUCH_ACTION_GET, byteArrayOf(side.toByte(), gesture.toByte()))
            }
        }
        if (has(TeufelFeature.SYSTEM_SOUNDS)) out += frame(TeufelCommands.SYSTEM_SOUNDS_GET)
        if (has(TeufelFeature.AUTO_OFF_G3)) out += frame(TeufelCommands.AUTO_OFF_GET)
        if (has(TeufelFeature.MULTIPOINT)) out += frame(TeufelCommands.MULTIPOINT_GET)
        if (has(TeufelFeature.SMART_PAUSE_TWS)) out += frame(TeufelCommands.TWS_ON_EAR_DETECTION_GET)
        if (has(TeufelFeature.FIRMWARE)) out += frame(TeufelCommands.BLUETOOTH_FIRMWARE_VERSION_GET)
        if (has(TeufelFeature.COLOR)) out += frame(TeufelCommands.COLOR_GET)
        return out
    }

    override fun poll(): List<ByteArray> = listOf(frame(TeufelCommands.BATTERY_GET))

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
        if (got.version != TeufelWire.VERSION_GAIA3) return false
        if (got.vendor != TeufelWire.VENDOR_TEUFEL || got.feature != TeufelWire.GAIA3_FEATURE_TEUFEL) return false
        if (got.packetType != TeufelWire.GAIA3_TYPE_RESPONSE && got.packetType != TeufelWire.GAIA3_TYPE_ERROR) return false
        return got.id == request.id && got.feature == request.feature
    }

    override fun allowed(message: ByteArray): Boolean {
        val p = repeatFull(message) ?: return false
        if (p.version != TeufelWire.VERSION_GAIA3) return false
        if (p.vendor != TeufelWire.VENDOR_TEUFEL) return false
        if (p.feature != TeufelWire.GAIA3_FEATURE_TEUFEL) return false
        if (p.packetType != TeufelWire.GAIA3_TYPE_COMMAND) return false
        val payload = p.payload
        return when (p.id) {
            TeufelCommands.BATTERY_GET -> has(TeufelFeature.BATTERY_TWS) && payload.isEmpty()
            TeufelCommands.NOISE_CONTROL_MODE_GET -> has(TeufelFeature.NOISE_PLAIN) && payload.isEmpty()
            TeufelCommands.NOISE_CONTROL_MODE_SET -> has(TeufelFeature.NOISE_PLAIN) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..2
            TeufelCommands.ANC_ACTIVE_LEVEL_GET -> has(TeufelFeature.ADAPTIVE_ANC) && payload.isEmpty()
            TeufelCommands.ANC_ACTIVE_LEVEL_SET -> has(TeufelFeature.ADAPTIVE_ANC) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..1
            TeufelCommands.TOUCH_STATE_GET -> has(TeufelFeature.TOUCH_G3) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..2
            TeufelCommands.TOUCH_ENABLE, TeufelCommands.TOUCH_DISABLE -> has(TeufelFeature.TOUCH_G3) && payload.size == 1 && (payload[0].toInt() and 0xFF) in 0..2
            TeufelCommands.TOUCH_ACTION_GET -> has(TeufelFeature.TOUCH_G3) && payload.size == 2 &&
                (payload[0].toInt() and 0xFF) in 0..1 && (payload[1].toInt() and 0xFF) in 0..3
            TeufelCommands.TOUCH_ACTION_SET -> has(TeufelFeature.TOUCH_G3) && payload.size == 3 &&
                (payload[0].toInt() and 0xFF) in 0..1 && (payload[1].toInt() and 0xFF) in 0..3 &&
                (payload[2].toInt() and 0xFF) in TeufelTables.TOUCH_G3.keys
            TeufelCommands.SYSTEM_SOUNDS_GET -> has(TeufelFeature.SYSTEM_SOUNDS) && payload.isEmpty()
            TeufelCommands.SYSTEM_SOUNDS_ENABLE, TeufelCommands.SYSTEM_SOUNDS_DISABLE -> has(TeufelFeature.SYSTEM_SOUNDS) && payload.isEmpty()
            TeufelCommands.AUTO_OFF_GET -> has(TeufelFeature.AUTO_OFF_G3) && payload.isEmpty()
            TeufelCommands.AUTO_OFF_SET -> has(TeufelFeature.AUTO_OFF_G3) && payload.size == 2 &&
                TeufelCodec.u16be(payload, 0) in 0..10800
            TeufelCommands.CUSTOM_EQ_SET -> has(TeufelFeature.EQ_PAD) && payload.size == 24 && payload[0].toInt() == 0x03
            TeufelCommands.CUSTOM_EQ_BAND_GET -> has(TeufelFeature.EQ_PAD) && payload.size == 1
            TeufelCommands.MULTIPOINT_GET -> has(TeufelFeature.MULTIPOINT) && payload.isEmpty()
            TeufelCommands.MULTIPOINT_ENABLE, TeufelCommands.MULTIPOINT_DISABLE -> has(TeufelFeature.MULTIPOINT) && payload.isEmpty()
            TeufelCommands.TWS_ON_EAR_DETECTION_GET -> has(TeufelFeature.SMART_PAUSE_TWS) && payload.isEmpty()
            TeufelCommands.TWS_ON_EAR_DETECTION_SET -> has(TeufelFeature.SMART_PAUSE_TWS) && payload.size == 1 && (payload[0].toInt() and 0xFF) in listOf(0, 1, 2)
            TeufelCommands.BLUETOOTH_FIRMWARE_VERSION_GET -> has(TeufelFeature.FIRMWARE) && payload.isEmpty()
            TeufelCommands.COLOR_GET -> has(TeufelFeature.COLOR) && payload.isEmpty()
            else -> false
        }
    }

    /** A single complete GAIA v3 frame with the checksum flag as Teufel sends it. */
    private fun repeatFull(message: ByteArray): TeufelGaiaPacket? {
        if (message.size < 9) return null
        if ((message[0].toInt() and 0xFF) != TeufelWire.START_BYTE) return null
        if ((message[2].toInt() and TeufelWire.FLAGS_CHECKSUM) == 0) return null
        val length = message[3].toInt() and 0xFF
        if (message.size != 9 + length) return null
        val expected = TeufelCodec.checksum(message, 0, 8 + length)
        if ((message[8 + length].toInt() and 0xFF) != expected) return null
        return TeufelGaiaParser().feed(message).firstOrNull()
    }

    private fun handle(packet: TeufelGaiaPacket) {
        if (packet.version != TeufelWire.VERSION_GAIA3) return
        // The charger notification the app reads comes from Qualcomm's basic feature 0.
        if (packet.vendor == TeufelWire.VENDOR_QUALCOMM_GAIA3 && packet.feature == TeufelWire.GAIA3_FEATURE_BASIC &&
            packet.packetType == TeufelWire.GAIA3_TYPE_NOTIFICATION && packet.id == TeufelCommands.CHARGER_STATUS_NOTIFICATION_QUALCOMM_BASIC_FEATURE
        ) {
            charging = packet.payload.isNotEmpty() && (packet.payload[0].toInt() and 0xFF) == 1
            markChanged()
            return
        }
        if (packet.vendor != TeufelWire.VENDOR_TEUFEL || packet.feature != TeufelWire.GAIA3_FEATURE_TEUFEL) return
        if (packet.packetType != TeufelWire.GAIA3_TYPE_RESPONSE && packet.packetType != TeufelWire.GAIA3_TYPE_NOTIFICATION) return
        val p = packet.payload
        when (packet.id) {
            TeufelCommands.BATTERY_GET, TeufelCommands.BATTERY_NOTIFICATION -> {
                if (p.size < 2) return
                val l = p[0].toInt() and 0xFF
                val r = p[1].toInt() and 0xFF
                putBattery(Command.BATTERY_LEFT, l.takeIf { it != 0xFF && it <= 100 })
                putBattery(Command.BATTERY_RIGHT, r.takeIf { it != 0xFF && it <= 100 })
            }
            TeufelCommands.NOISE_CONTROL_MODE_GET -> if (p.isNotEmpty()) {
                val mode = p[0].toInt() and 0xFF
                if (mode in 0..2) {
                    noiseMode = mode
                    put(Command.ANC_MODE, Value.Number(mode))
                }
            }
            TeufelCommands.ANC_ACTIVE_LEVEL_GET -> if (p.isNotEmpty()) {
                adaptiveAnc = (p[0].toInt() and 0xFF) == 1
                markChanged()
            }
            TeufelCommands.TOUCH_STATE_GET -> if (p.isNotEmpty()) {
                val sent = lastSent?.takeIf { it.vendor == TeufelWire.VENDOR_TEUFEL && it.feature == TeufelWire.GAIA3_FEATURE_TEUFEL && it.id == TeufelCommands.TOUCH_STATE_GET }
                val side = sent?.payload?.firstOrNull()?.let { it.toInt() and 0xFF }
                if (side != null) {
                    touchOn[side] = (p[0].toInt() and 0xFF) == 1
                    markChanged()
                }
            }
            TeufelCommands.TOUCH_ACTION_GET -> if (p.isNotEmpty()) {
                val sent = lastSent?.takeIf { it.vendor == TeufelWire.VENDOR_TEUFEL && it.feature == TeufelWire.GAIA3_FEATURE_TEUFEL && it.id == TeufelCommands.TOUCH_ACTION_GET }
                val sp = sent?.payload
                if (sp != null && sp.size >= 2) {
                    val side = sp[0].toInt() and 0xFF
                    val gesture = sp[1].toInt() and 0xFF
                    mediaAction[(side shl 8) or gesture] = p[0].toInt() and 0xFF
                    markChanged()
                }
            }
            TeufelCommands.SYSTEM_SOUNDS_GET -> if (p.isNotEmpty()) {
                systemSounds = (p[0].toInt() and 0xFF) == 1
                markChanged()
            }
            TeufelCommands.AUTO_OFF_GET -> if (p.size >= 2) {
                autoOffSeconds = TeufelCodec.u16be(p, 0).coerceIn(0, 10800)
                markChanged()
            }
            TeufelCommands.MULTIPOINT_GET -> if (p.isNotEmpty()) {
                val on = (p[0].toInt() and 0xFF) == 1
                put(Command.MULTIPOINT, Value.Switch(on))
            }
            TeufelCommands.TWS_ON_EAR_DETECTION_GET -> if (p.isNotEmpty()) {
                val mode = p[0].toInt() and 0xFF
                val on = mode != 0
                put(Command.IN_EAR_DETECTION, Value.Switch(on))
            }
            TeufelCommands.BLUETOOTH_FIRMWARE_VERSION_GET -> if (p.size >= 10) {
                val text = "${p[7].toInt() and 0xFF}.${p[8].toInt() and 0xFF}.${p[9].toInt() and 0xFF}"
                firmwareText = text
                put(Command.FIRMWARE_VERSION, Value.Text(text))
            }
            TeufelCommands.COLOR_GET -> if (p.isNotEmpty()) {
                colorId = p[0].toInt() and 0xFF
                markChanged()
            }
        }
    }

    override fun setNoise(value: Int): List<ByteArray>? {
        if (!has(TeufelFeature.NOISE_PLAIN) || value !in 0..2) return null
        noiseMode = value
        put(Command.ANC_MODE, Value.Number(value))
        return listOf(frame(TeufelCommands.NOISE_CONTROL_MODE_SET, byteArrayOf(value.toByte())))
    }

    override fun setMultipoint(on: Boolean): List<ByteArray>? {
        if (!has(TeufelFeature.MULTIPOINT)) return null
        put(Command.MULTIPOINT, Value.Switch(on))
        return listOf(frame(if (on) TeufelCommands.MULTIPOINT_ENABLE else TeufelCommands.MULTIPOINT_DISABLE))
    }

    override fun setSmartPause(on: Boolean): List<ByteArray>? {
        if (!has(TeufelFeature.SMART_PAUSE_TWS)) return null
        put(Command.IN_EAR_DETECTION, Value.Switch(on))
        return listOf(frame(TeufelCommands.TWS_ON_EAR_DETECTION_SET, byteArrayOf(if (on) 2 else 0)))
    }

    override fun setDynamicBass(on: Boolean): List<ByteArray>? = null

    override fun padWriteFrames(curve: TeufelPadCurve): List<ByteArray>? =
        if (has(TeufelFeature.EQ_PAD)) TeufelPad.gaia3Frames(curve) else null

    override fun changeToggle(key: String, on: Boolean): List<ByteArray>? = when (key) {
        "teufel_adaptive_anc" -> if (has(TeufelFeature.ADAPTIVE_ANC)) {
            adaptiveAnc = on
            markChanged()
            listOf(frame(TeufelCommands.ANC_ACTIVE_LEVEL_SET, byteArrayOf(if (on) 1 else 0)))
        } else null
        "teufel_touch_left", "teufel_touch_right", "teufel_touch_slider" -> touchToggle(key, on)
        "teufel_system_sounds" -> if (has(TeufelFeature.SYSTEM_SOUNDS)) {
            systemSounds = on
            markChanged()
            listOf(frame(if (on) TeufelCommands.SYSTEM_SOUNDS_ENABLE else TeufelCommands.SYSTEM_SOUNDS_DISABLE))
        } else null
        else -> null
    }

    private fun touchToggle(key: String, on: Boolean): List<ByteArray>? {
        if (!has(TeufelFeature.TOUCH_G3)) return null
        val side = when (key) {
            "teufel_touch_left" -> 0
            "teufel_touch_right" -> 1
            "teufel_touch_slider" -> 2
            else -> return null
        }
        touchOn[side] = on
        markChanged()
        return listOf(frame(if (on) TeufelCommands.TOUCH_ENABLE else TeufelCommands.TOUCH_DISABLE, byteArrayOf(side.toByte())))
    }

    override fun changeChoice(key: String, option: String): List<ByteArray>? {
        if (key == "teufel_auto_off") {
            val seconds = autoOffSeconds(option) ?: return null
            if (seconds !in 0..10800) return null
            autoOffSeconds = seconds
            markChanged()
            val p = ByteArray(2)
            TeufelCodec.putU16be(p, 0, seconds)
            return listOf(frame(TeufelCommands.AUTO_OFF_SET, p))
        }
        if (key.startsWith("teufel_touch_") && has(TeufelFeature.TOUCH_G3)) {
            val rest = key.removePrefix("teufel_touch_").split("_")
            if (rest.size != 2) return null
            val side = sideFromToken(rest[0]) ?: return null
            if (side !in 0..1) return null
            val gesture = when (rest[1]) {
                "single" -> 0
                "double" -> 1
                "triple" -> 2
                "hold" -> 3
                else -> return null
            }
            val wire = actionWire(TeufelTables.TOUCH_G3, option) ?: return null
            mediaAction[(side shl 8) or gesture] = wire
            markChanged()
            return listOf(frame(TeufelCommands.TOUCH_ACTION_SET, byteArrayOf(side.toByte(), gesture.toByte(), wire.toByte())))
        }
        if (key == "teufel_noise_mode" && has(TeufelFeature.NOISE_NC3)) return null
        return null
    }

    override fun changeLevel(key: String, value: Int): List<ByteArray>? = when (key) {
        "teufel_pad_x" -> writePadLevels(value, padY)
        "teufel_pad_y" -> writePadLevels(padX, value)
        else -> null
    }

    override val touchGroup: SettingGroup?
        get() {
            if (!has(TeufelFeature.TOUCH_G3)) return null
            val rows = ArrayList<Setting>()
            if (touchOn[0] != null) rows += Setting.Toggle("teufel_touch_left", touchOn[0] == true)
            if (touchOn[1] != null) rows += Setting.Toggle("teufel_touch_right", touchOn[1] == true)
            if (touchOn[2] != null) rows += Setting.Toggle("teufel_touch_slider", touchOn[2] == true)
            if (mediaAction.isNotEmpty()) {
                for (side in 0..1) for (gesture in 0..3) {
                    val token = when (gesture) {
                        0 -> "single"
                        1 -> "double"
                        2 -> "triple"
                        else -> "hold"
                    }
                    val wire = mediaAction[(side shl 8) or gesture]
                    rows += Setting.Choice(
                        touchKey(sideKey(side), token),
                        actionKey(TeufelTables.TOUCH_G3, wire),
                        optionList(TeufelTables.TOUCH_G3),
                    )
                }
            }
            return if (rows.isEmpty()) null else SettingGroup("teufel_touch", SettingTab.CONTROLS, rows)
        }
}
