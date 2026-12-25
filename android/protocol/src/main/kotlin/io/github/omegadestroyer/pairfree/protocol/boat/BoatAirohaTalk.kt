package io.github.omegadestroyer.pairfree.protocol.boat

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaGesture
import io.github.omegadestroyer.pairfree.protocol.jbl.JblEqBand
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceChip
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SKULLCANDY_AIROHA_GESTURE_VARIANTS
import kotlin.math.roundToInt

/**
 * boAt's Airoha models (the app's `AIROHA_SDK`, the default: Airoha's own SDK over RACE): batteries, noise mode, the seven-band equalizer written as Airoha's SDK writes a PEQ curve,
 * the tap buttons through Airoha's gesture key map, and the app's own commands: Dolby, Mimi, and the switches of class `lia` (in-ear detection and its voice prompt, two devices,
 * speak-through). Factory reset, firmware update and every other NV write are never built. Not tried on any device.
 */
public class BoatAirohaTalk(model: BoatModel?) : BoatTalk(model) {
    override val pacing: Pacing = Pacing(replyMs = 1500, gapMs = 100, startGapMs = 100, resends = 1)

    private val parser = RaceParser()
    private val built = HashMap<String, RacePacket>()
    private var sent: RacePacket? = null
    private var chip: RaceChip? = null
    private var agentRight = false
    private var partner: ByteArray? = null

    private var eqFlow: JblAirohaEq? = null
    private var eqReading = false
    private var gestureFlow: JblAirohaGesture? = null
    private var gestureVariant: String? = null
    private var gestureKey: Int? = null
    private var gesturesStarted = false
    private val gestures = HashMap<Int, Int>()

    private val earbuds = !single

    override val eqBandsHz: List<Int> = BoatEq.SEVEN_HZ
    private val presets = BoatEq.AIROHA
    override val eqPresetNames: List<String> get() = presets.map { it.name }
    override val eqPresetGains: Map<String, List<Double>> get() = presets.associate { it.name to it.gains }

    /** The packet's bytes, remembered so that [allowed] and the answers can be told from it. */
    private fun own(p: RacePacket): ByteArray = p.bytes().also { built[it.hexLine()] = p }

    private fun chipRead(): RacePacket = RacePacket.nvRead(JblRace.NV_CHIP_NAME, CHIP_NV_LENGTH)

    private fun noiseRead(): RacePacket = RacePacket.mmiGet(JblRace.MMI_ANC)

    private fun mimiRead(): RacePacket = RacePacket(MIMI_GET_ID, byteArrayOf(1))

    private fun dolbyRead(sub: Int): RacePacket = RacePacket(DOLBY_GET_ID, byteArrayOf(sub.toByte()))

    private fun switchRead(index: Int): RacePacket = RacePacket(SWITCH_GET_ID, byteArrayOf(index.toByte()))

    private fun switchWrite(index: Int, on: Boolean): List<ByteArray> = listOf(own(RacePacket(SWITCH_SET_ID, byteArrayOf(index.toByte(), if (on) 1 else 0))))

    /** `index, value`: what the app's switches answer. */
    private fun takeSwitch(raw: ByteArray): Boolean {
        if (raw.size < 2) return false
        val index = u8(raw, raw.size - 2)
        val value = u8(raw, raw.size - 1)
        if (value > 1) return false
        return when (index) {
            SWITCH_IN_EAR -> {
                // speak-through has no read in the app: its row appears unset beside the switches that answered
                val offered = has("speakthru") && row(BoatRowsKeys.SPEAKTHRU) == null && choice(BoatRowsKeys.SPEAKTHRU, null, ON_OFF)
                toggle(BoatRowsKeys.IN_EAR, value == 1) || offered
            }
            SWITCH_MULTIPOINT -> toggle(BoatRowsKeys.MULTIPOINT, value == 1)
            SWITCH_PROMPT -> toggle(BoatRowsKeys.IN_EAR_PROMPT, value == 1)
            else -> false
        }
    }

    private fun batteries(): List<ByteArray> = buildList {
        add(own(RacePacket.of(JblRace.BATTERY, 0)))
        if (earbuds) add(own(RacePacket.of(JblRace.CASE_BATTERY)))
    }

    override fun start(): List<ByteArray> = buildList {
        add(own(RacePacket.of(JblRace.PUSH_STATUS, 1)))
        add(own(RacePacket.of(JblRace.AGENT_CHANNEL)))
        addAll(batteries())
        if (has("anc")) add(own(noiseRead()))
        add(own(chipRead()))
        if (earbuds) add(own(RacePacket(JblRace.RELAY_DST)))
        if (has("inear")) {
            add(own(switchRead(SWITCH_IN_EAR)))
            add(own(switchRead(SWITCH_PROMPT)))
        }
        if (has("multipoint")) add(own(switchRead(SWITCH_MULTIPOINT)))
        if (has("mimi")) add(own(mimiRead()))
        if (has("dolby")) {
            add(own(dolbyRead(1)))
            add(own(dolbyRead(2)))
        }
    }

    override fun poll(): List<ByteArray> = batteries()

    override fun allowed(message: ByteArray): Boolean = message.hexLine() in built

    override fun bytes(message: ByteArray): ByteArray {
        sent = built[message.hexLine()]
        return message
    }

    override fun answers(sent: ByteArray, got: Any): Boolean = got == Unit

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = ArrayList<Any>()
        for (p in parser.feed(bytes)) {
            guarded {
                val g = gestureFlow
                val e = eqFlow
                if (g != null && !g.done && !g.failed && g.receive(p) { outbox.add(own(it)) }) {
                    if (g.done) changed = takeGestures(g) || changed
                    if (g.done || g.failed) gestureFlow = null
                } else if (e != null && !e.done && !e.failed && e.receive(p) { outbox.add(own(it)) }) {
                    if (eqReading && e.done) changed = takeHeldEq(e) || changed
                    if (e.done || e.failed) {
                        eqFlow = null
                        startGestures()
                    }
                } else {
                    changed = apply(p) || changed
                }
            }
            answers.add(Unit)
        }
        return Fed(changed, answers)
    }

    private fun apply(p: RacePacket): Boolean {
        if (p.type != JblRace.TYPE_RESPONSE && p.type != JblRace.TYPE_INDICATION) return false
        val d = p.data
        val raw = p.payload
        answered[p.id.toString(16)] = raw
        return when (p.id) {
            JblRace.AGENT_CHANNEL -> {
                if (p.status == 0 && d.isNotEmpty()) agentRight = u8(d, 0) == 1
                false
            }
            JblRace.BATTERY -> if (p.status == 0 && d.size >= 2) takeBattery(u8(d, 0), u8(d, 1)) else false
            JblRace.CASE_BATTERY -> p.status == 0 && d.isNotEmpty() && battery(Command.BATTERY_CASE, u8(d, 0))
            JblRace.MMI_GET -> p.status == 0 && d.isNotEmpty() && p.module == JblRace.MMI_ANC && takeNoise(u8(d, 0))
            JblRace.NV_READ -> takeChip(d)
            JblRace.RELAY_DST -> {
                partner = (0 until raw.size - 1 step 2).map { raw.copyOfRange(it, it + 2) }.firstOrNull { u8(it, 0) == JblRace.PEQ_PARTNER_DST }
                false
            }
            MIMI_GET_ID -> raw.size >= 2 && u8(raw, raw.size - 2) == 1 && toggle(BoatRowsKeys.MIMI, u8(raw, raw.size - 1) == 1)
            DOLBY_GET_ID -> takeDolby(raw)
            SWITCH_GET_ID -> takeSwitch(raw)
            else -> false
        }
    }

    private fun takeBattery(role: Int, percent: Int): Boolean {
        if (single) return battery(Command.BATTERY_LEFT, percent)
        val command = if ((role == 0) == agentRight) Command.BATTERY_RIGHT else Command.BATTERY_LEFT
        return battery(command, percent)
    }

    private fun takeNoise(byte: Int): Boolean = noise(
        when (byte) {
            in 1..4 -> "anc"
            in 5..7, in 9..14 -> "transparency"
            else -> "off"
        },
    )

    private fun takeChip(d: ByteArray): Boolean {
        if (chip != null) return false
        val text = d.decodeToString().trimEnd('\u0000')
        if (text.length < 4 || !text.all { it in ' '..'~' }) return false
        chip = RaceChip.of(text)
        startEqRead()
        return false
    }

    private fun takeDolby(raw: ByteArray): Boolean {
        if (raw.size < 2) return false
        val sub = u8(raw, raw.size - 2)
        val value = u8(raw, raw.size - 1)
        return when (sub) {
            1 -> toggle(BoatRowsKeys.DOLBY, value == 1)
            2 -> value in 1..2 && choice(BoatRowsKeys.DOLBY_PROFILE, DOLBY_PROFILES[value - 1], DOLBY_PROFILES)
            else -> false
        }
    }

    private fun startEqRead() {
        val c = chip ?: return
        val r = JblAirohaEq.readBack(c, earbuds, null, AirohaPeq.Library.PEQ)
        eqFlow = r
        eqReading = true
        r.start().let { list -> outbox.addAll(list.map { own(it) }) }
    }

    /** The custom curve or preset the earbuds hold; the Sound tab opens once the read has finished, whatever it found. */
    private fun takeHeldEq(r: JblAirohaEq): Boolean {
        val h = r.held
        if (h == null || !h.custom || h.category != CUSTOM_CATEGORY) return holdEq(null, null)
        val gains = eqBandsHz.mapIndexed { i, hz -> (h.bands.getOrNull(i) ?: h.bands.firstOrNull { it.hz.roundToInt() == hz })?.gainDb?.roundToInt() ?: 0 }
        val preset = presets.firstOrNull { p -> p.gains.map { it.roundToInt() } == gains }?.name
        return holdEq(preset, gains)
    }

    private fun startGestures() {
        val c = chip ?: return
        if (gesturesStarted) return
        gesturesStarted = true
        val f = JblAirohaGesture.read(c, null, earbuds, SKULLCANDY_AIROHA_GESTURE_VARIANTS)
        gestureFlow = f
        f.start()?.let { outbox.add(own(it)) }
    }

    private fun takeGestures(f: JblAirohaGesture): Boolean {
        gestureVariant = f.name
        agentRight = f.agentRight
        f.keyId?.let { gestureKey = it }
        gestures.clear()
        gestures.putAll(f.gestures)
        var changed = false
        for ((id, where) in GESTURE_IDS) {
            val action = gestures[id] ?: continue
            // the app shows an action it does not list as its default
            val name = ACTIONS.entries.firstOrNull { it.value == action }?.key ?: if (action == ANC_READ) "noise" else "default"
            val options = options(where.first, where.second) ?: continue
            changed = choice(BoatRowsKeys.key(where.first, where.second), name, options) || changed
        }
        return changed
    }

    /** The app's choices for this button, less what the chip's gesture table cannot write. */
    private fun options(side: String, press: String): List<String>? = buttonOptions("airoha", side, press)?.filter { a ->
        val id = ACTIONS.getValue(a)
        id == 0 || id == DEFAULT_ACTION || SKULLCANDY_AIROHA_GESTURE_VARIANTS[gestureVariant]?.write?.containsKey(id) == true
    }

    override fun noiseFrames(name: String): List<ByteArray>? {
        val p = when (name) {
            "off" -> RacePacket.of(JblRace.ANC, 0, JblRace.ANC_OFF, 1)
            "anc" -> RacePacket.of(JblRace.ANC, 0, JblRace.ANC_ON, ANC_FILTER, JblRace.ANC_MODE_ANC, 1)
            "transparency" -> RacePacket.of(JblRace.ANC, 0, JblRace.ANC_ON, AMBIENT_FILTER, JblRace.ANC_MODE_PASSTHROUGH, 1)
            else -> return null
        }
        readBack(own(noiseRead()))
        return listOf(own(p))
    }

    /** A write and, on earbuds, the same write relayed to the other one, as the app sends Mimi's switch. */
    private fun both(p: RacePacket): List<ByteArray> {
        val far = partner
        return if (earbuds && far != null) listOf(own(RacePacket(JblRace.RELAY, far + p.bytes())), own(p)) else listOf(own(p))
    }

    override fun write(key: String, value: Any?): List<ByteArray>? {
        val on: Byte = if (value == true) 1 else 0
        return when (key) {
            BoatRowsKeys.IN_EAR -> switchWrite(SWITCH_IN_EAR, value == true).also { readBack(own(switchRead(SWITCH_IN_EAR))) }
            BoatRowsKeys.MULTIPOINT -> switchWrite(SWITCH_MULTIPOINT, value == true).also { readBack(own(switchRead(SWITCH_MULTIPOINT))) }
            BoatRowsKeys.IN_EAR_PROMPT -> switchWrite(SWITCH_PROMPT, value == true).also { readBack(own(switchRead(SWITCH_PROMPT))) }
            BoatRowsKeys.SPEAKTHRU -> switchWrite(SWITCH_SPEAKTHRU, value == "on")
            BoatRowsKeys.MIMI -> both(RacePacket(MIMI_SET_ID, byteArrayOf(1, on))).also { readBack(own(mimiRead())) }
            BoatRowsKeys.DOLBY -> listOf(own(RacePacket(DOLBY_SET_ID, byteArrayOf(1, on)))).also { readBack(own(dolbyRead(1))) }
            BoatRowsKeys.DOLBY_PROFILE -> {
                val i = DOLBY_PROFILES.indexOf(value)
                if (i < 0) null else listOf(own(RacePacket(DOLBY_SET_ID, byteArrayOf(2, (1 + i).toByte())))).also { readBack(own(dolbyRead(2))) }
            }
            else -> gestureFrames(key, value as? String)
        }
    }

    private fun gestureFrames(key: String, option: String?): List<ByteArray>? {
        val action = option?.let { ACTIONS[it] } ?: return null
        val variant = gestureVariant ?: return null
        val id = GESTURE_IDS.entries.firstOrNull { BoatRowsKeys.key(it.value.first, it.value.second) == key }?.key ?: return null
        if (gestureFlow != null || eqFlow != null) return null
        val f = JblAirohaGesture.write(variant, earbuds, agentRight, gestures, gestureKey, listOf(id to action), SKULLCANDY_AIROHA_GESTURE_VARIANTS)
        gestures[id] = action
        gestureFlow = f
        return listOfNotNull(f.start()?.let { own(it) })
    }

    private fun writeCurve(bands: List<JblEqBand>): List<ByteArray>? {
        val c = chip ?: return null
        if (gestureFlow != null) return null
        val w = JblAirohaEq.of(c, earbuds, null, CUSTOM_CATEGORY, bands, 0f, AirohaPeq.Library.PEQ) ?: return null
        eqFlow = w
        eqReading = false
        return w.start().map { own(it) }
    }

    private fun bands(gains: List<Double>, q: List<Double>): List<JblEqBand> =
        eqBandsHz.mapIndexed { i, hz -> JblEqBand(PEAKING, hz.toFloat(), gains[i].toFloat(), q[i].toFloat()) }

    override fun presetFrames(name: String): List<ByteArray>? {
        val preset = presets.firstOrNull { it.name == name } ?: return null
        return writeCurve(bands(preset.gains, preset.q))
    }

    override fun customFrames(gains: List<Int>): List<ByteArray>? = writeCurve(bands(gains.map { it.toDouble() }, List(gains.size) { CUSTOM_Q }))

    private companion object {
        const val CHIP_NV_LENGTH = 1000
        const val CUSTOM_CATEGORY = 101
        const val PEAKING = 2
        const val CUSTOM_Q = 2.0

        // Airoha's filter numbers as the app names them: ANC3 and PassThrough2 of UI_ANC_FILTER.
        const val ANC_FILTER = 3
        const val AMBIENT_FILTER = 5

        // The app's own commands, sent as raw RACE frames.
        const val MIMI_SET_ID = 0x0100
        const val MIMI_GET_ID = 0x0101
        const val DOLBY_SET_ID = 0x0110
        const val DOLBY_GET_ID = 0x0111
        const val SWITCH_SET_ID = 0x0320
        const val SWITCH_GET_ID = 0x0321

        // The indexes of the app's switches (its class `lia`).
        const val SWITCH_IN_EAR = 0
        const val SWITCH_MULTIPOINT = 1
        const val SWITCH_SPEAKTHRU = 3
        const val SWITCH_PROMPT = 6

        val ON_OFF = listOf("on", "off")

        const val DEFAULT_ACTION = 209
        const val ANC_READ = 5

        val DOLBY_PROFILES = listOf("nature", "movie")

        /** The gesture ids the app's screen writes, as (side, press). */
        val GESTURE_IDS = linkedMapOf(1 to ("left" to "single"), 2 to ("right" to "single"), 3 to ("left" to "double"), 4 to ("right" to "double"))

        val ACTIONS = linkedMapOf(
            "disabled" to 0, "volume_up" to 1, "volume_down" to 2, "next" to 6, "previous" to 7, "play_pause" to 8, "noise" to 10, "assistant" to 160,
            "default" to DEFAULT_ACTION,
        )
    }
}
