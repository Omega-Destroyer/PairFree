package io.github.omegadestroyer.pairfree.protocol.boat

import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** The advertisement of the Nirvana Crown's charging case (docs/boat/PROTOCOL.md section 10). */
public object BoatCaseAdvert {
    /** The manufacturer id the case advertises under. */
    public const val COMPANY: Int = 0x0642

    /** The case's Bluetooth LE service, the characteristic it is written to and the one it notifies on. */
    public const val SERVICE: String = "0000fae0-0000-1000-8000-00805f9b34fb"
    public const val WRITE: String = "0000fae2-0000-1000-8000-00805f9b34fb"
    public const val NOTIFY: String = "0000fae3-0000-1000-8000-00805f9b34fb"

    /**
     * The earbuds' address the case's manufacturer data [data] names (ten bytes: type, two bytes, six address bytes scrambled by XOR 0xAA, one byte), as `AA:BB:CC:DD:EE:FF`,
     * or null when it is not the case's advertisement.
     */
    public fun earbuds(company: Int, data: ByteArray): String? {
        if (company != COMPANY || data.size != 10) return null
        return (3 until 9).joinToString(":") { (((data[it].toInt() and 0xFF) xor 0xAA)).toString(16).padStart(2, '0').uppercase() }
    }
}

/**
 * The conversation with the Nirvana Crown's charging case (the app's `bluetrumCase` classes): frames `51 57 58 command type function length payload crc` over its own LE service. It reads
 * the screen lock and writes the lock, the haptics, the lights and their colours and what the case's taps do. The app first trades a challenge with the case, which PairFree does not
 * answer (the answer needs a constant the app holds): a case that insists stays silent and shows no rows. The case's factory reset (command 7) and firmware update are never built.
 */
public class BoatCaseTalk : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 120L, pollMs = 60_000L)

    private var buffer = ByteArray(0)
    private val reads = ArrayList<ByteArray>()

    /** True once the case has answered, which is when its rows appear. */
    public var answering: Boolean = false
        private set
    public var received: Int = 0
        private set

    private var locked: Boolean? = null
    private val chosen = HashMap<String, String>()

    override fun takeReadBacks(): List<ByteArray> = reads.toList().also { reads.clear() }

    override fun start(): List<ByteArray> = listOf(lockRead())
    override fun poll(): List<ByteArray> = listOf(lockRead())

    private fun lockRead() = frame(DEVICE_INFO, 0, LOCK_TLV)

    override val groups: List<SettingGroup>
        get() {
            if (!answering) return emptyList()
            val screen = ArrayList<Setting>()
            locked?.let { screen.add(Setting.Toggle(LOCK, it)) }
            screen.add(choice(HAPTICS, ON_OFF))
            screen.add(choice(HAPTIC_LEVEL, LEVELS))
            screen.add(choice(LIGHT, ON_OFF))
            val colours = COLOUR_EVENTS.keys.map { choice(it, COLOURS.keys.toList()) }
            val taps = buildList<Setting> {
                add(choice(SINGLE, MEDIA))
                // the call action shares the tap's frame, so it shows once the tap's own action is known
                if (SINGLE in chosen) add(choice(SINGLE_CALL, ON_OFF))
                add(choice(DOUBLE, MEDIA))
                if (DOUBLE in chosen) add(choice(DOUBLE_CALL, ON_OFF))
                add(choice(LONG, LONG_PRESS))
            }
            return listOf(
                SettingGroup("boat_case", SettingTab.DEVICE, screen),
                SettingGroup("boat_case_lights", SettingTab.DEVICE, colours),
                SettingGroup("boat_case_taps", SettingTab.CONTROLS, taps),
            )
        }

    private fun choice(key: String, options: List<String>): Setting = Setting.Choice(key, chosen[key], options)

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 8 || message[0] != 0x51.toByte() || message[1] != 0x57.toByte() || message[2] != 0x58.toByte()) return false
        if (message[4].toInt() != REQUEST || (message[6].toInt() and 0xFF) != message.size - 8) return false
        if (message[message.size - 1] != crc(message, message.size - 1)) return false
        val command = message[3].toInt()
        val function = message[5].toInt()
        val d = (7 until message.size - 1).map { message[it].toInt() and 0xFF }
        return when (command) {
            RGB -> function in COLOUR_EVENTS.values && d.size == 3 || function == LED_ON_OFF && d.size == 1 && d[0] <= 1
            MOTOR -> d.size == 1 && (function == HAPTIC_LEVEL_FUNCTION && d[0] in 1..3 || function == HAPTIC_SWITCH && d[0] <= 1)
            BUTTON -> function in 1..2 && d.size == 2 && d[0] in MEDIA_CODES.values && d[1] <= 1 || function == 4 && d.size == 1 && d[0] in LONG_CODES.values
            DEVICE_INFO -> function == 0 && d == listOf(LOCK_TLV)
            LOCK_UNLOCK -> function == 0 && d.size == 1 && d[0] <= 1
            else -> false
        }
    }

    override fun bytes(message: ByteArray): ByteArray = message
    override fun describe(message: ByteArray): String = message.hexLine()
    override fun answers(sent: ByteArray, got: Any): Boolean = got == (sent[3].toInt() and 0xFF)

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        buffer += bytes
        var changed = false
        val answers = ArrayList<Any>()
        while (buffer.size >= 8) {
            if (buffer[0] != 0x51.toByte() || buffer[1] != 0x57.toByte() || buffer[2] != 0x58.toByte()) {
                buffer = buffer.copyOfRange(1, buffer.size)
                continue
            }
            val length = buffer[6].toInt() and 0xFF
            if (buffer.size < 8 + length) break
            val frame = buffer.copyOfRange(0, 8 + length)
            buffer = buffer.copyOfRange(8 + length, buffer.size)
            guarded {
                val command = frame[3].toInt() and 0xFF
                answers.add(command)
                if (!answering) {
                    answering = true
                    changed = true
                }
                val payload = frame.copyOfRange(7, 7 + length)
                // the lock comes back as `tag, length, value`
                if (command == DEVICE_INFO && payload.size >= 3 && payload[0].toInt() == LOCK_TLV) {
                    val now = payload[2].toInt() == 1
                    changed = changed || now != locked
                    locked = now
                }
            }
        }
        if (buffer.size > 512) buffer = ByteArray(0)
        return Fed(changed, answers)
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (!answering) return null
        if (change is SettingChange.Toggle) {
            if (change.key != LOCK || locked == null) return null
            locked = change.on
            reads.add(lockRead())
            return listOf(frame(LOCK_UNLOCK, 0, if (change.on) 1 else 0))
        }
        val option = (change as? SettingChange.Choice)?.option ?: return null
        val key = change.key
        val on = if (option == "on") 1 else 0
        val message = when (key) {
            HAPTICS -> frame(MOTOR, HAPTIC_SWITCH, on)
            HAPTIC_LEVEL -> frame(MOTOR, HAPTIC_LEVEL_FUNCTION, LEVELS.indexOf(option).takeIf { it >= 0 }?.plus(1) ?: return null)
            LIGHT -> frame(RGB, LED_ON_OFF, on)
            in COLOUR_EVENTS -> {
                val rgb = COLOURS[option] ?: return null
                frame(RGB, COLOUR_EVENTS.getValue(key), rgb shr 16, (rgb shr 8) and 0xFF, rgb and 0xFF)
            }
            SINGLE, DOUBLE -> tap(key, MEDIA_CODES[option] ?: return null, chosen[if (key == SINGLE) SINGLE_CALL else DOUBLE_CALL] != "off")
            SINGLE_CALL, DOUBLE_CALL -> {
                val tapKey = if (key == SINGLE_CALL) SINGLE else DOUBLE
                tap(tapKey, MEDIA_CODES[chosen[tapKey]] ?: return null, on == 1)
            }
            LONG -> frame(BUTTON, 4, LONG_CODES[option] ?: return null)
            else -> return null
        }
        chosen[key] = option
        return listOf(message)
    }

    private fun tap(key: String, action: Int, call: Boolean): ByteArray = frame(BUTTON, if (key == SINGLE) 1 else 2, action, if (call) 1 else 0)

    public companion object {
        public const val LOCK: String = "boat_case_lock"
        public const val HAPTICS: String = "boat_case_haptics"
        public const val HAPTIC_LEVEL: String = "boat_case_haptic_level"
        public const val LIGHT: String = "boat_case_light"
        public const val SINGLE: String = "boat_case_tap_single"
        public const val SINGLE_CALL: String = "boat_case_call_single"
        public const val DOUBLE: String = "boat_case_tap_double"
        public const val DOUBLE_CALL: String = "boat_case_call_double"
        public const val LONG: String = "boat_case_tap_long"

        private const val REQUEST = 1
        private const val RGB = 0x01
        private const val MOTOR = 0x02
        private const val BUTTON = 0x03
        private const val DEVICE_INFO = 0x06
        private const val LOCK_UNLOCK = 0x08
        private const val HAPTIC_LEVEL_FUNCTION = 1
        private const val HAPTIC_SWITCH = 2
        private const val LED_ON_OFF = 11
        private const val LOCK_TLV = 17

        private val ON_OFF = listOf("on", "off")
        private val LEVELS = listOf("low", "mid", "high")

        /** The events whose colour the app's screen sets, with the frame's function number. */
        private val COLOUR_EVENTS = linkedMapOf(
            "boat_case_colour_volume" to 1, "boat_case_colour_tap" to 2, "boat_case_colour_call" to 3, "boat_case_colour_long" to 9, "boat_case_colour_lock" to 8,
            "boat_case_colour_charging" to 7,
        )

        /** The app's nine colours. */
        private val COLOURS = linkedMapOf(
            "red" to 0xFF0000, "orange" to 0xF47216, "yellow" to 0xFFFF00, "green" to 0x00FF00, "cyan" to 0x00FFFF, "blue" to 0x0000FF, "purple" to 0x8C00FF, "pink" to 0xF002DC,
            "white" to 0xFFFFFF,
        )

        // The app also offers the phone's camera on the case's taps, which only its own app can take the picture for.
        private val MEDIA_CODES = linkedMapOf("disabled" to 0, "play_pause" to 1, "next" to 3, "previous" to 4, "game_mode" to 5, "assistant" to 6)
        private val MEDIA = MEDIA_CODES.keys.toList()
        private val LONG_CODES = linkedMapOf("disabled" to 0, "assistant" to 2, "noise" to 3)
        private val LONG_PRESS = LONG_CODES.keys.toList()

        /** CRC-8 (reflected 0x8C) over the first [end] bytes. */
        public fun crc(bytes: ByteArray, end: Int): Byte {
            var c = 0
            for (i in 0 until end) {
                c = c xor (bytes[i].toInt() and 0xFF)
                repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0x8C else c ushr 1 }
            }
            return c.toByte()
        }

        /** A request frame. */
        public fun frame(command: Int, function: Int, vararg payload: Int): ByteArray {
            val out = ByteArray(8 + payload.size)
            val head = intArrayOf(0x51, 0x57, 0x58, command, REQUEST, function, payload.size)
            for ((i, b) in head.withIndex()) out[i] = b.toByte()
            for ((i, b) in payload.withIndex()) out[7 + i] = b.toByte()
            out[out.size - 1] = crc(out, out.size - 1)
            return out
        }
    }
}
