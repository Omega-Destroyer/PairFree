package io.github.omegadestroyer.pairfree.protocol.boat

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.kz.KzRcsp
import io.github.omegadestroyer.pairfree.protocol.kz.KzRcspFrame
import io.github.omegadestroyer.pairfree.protocol.kz.KzRcspReader

/**
 * boAt's JieLi models (the app's `JL_SDK`, JieLi's RCSP library and class `o80`): batteries, noise mode and its profiles, and the ten-band equalizer, over the serial service. The app
 * authenticates with JieLi's native library, whose key PairFree does not use: the frames go out without it (docs/boat/PROTOCOL.md section 6). The app's two reset commands
 * (`0A 01` and `1E 02 02 00`) are never built. Not tried on any device.
 */
public class BoatJieliTalk(model: BoatModel?) : BoatTalk(model) {
    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 80L, pollMs = 60_000L)

    private val reader = KzRcspReader()

    /** The Rockerz 512 ANC, Plus 550 ANC, 301 ANC and Zen ANC take RCSP's own voice mode; the others boAt's custom command. */
    private val standardNoise = model?.name in STANDARD_NOISE

    private var level = 0
    private var profile = "adaptive"

    override val eqBandsHz: List<Int> = BoatEq.JIELI_HZ
    override val eqRangeDb: Int = 8
    private val presets = BoatEq.JIELI
    override val eqPresetNames: List<String> get() = presets.map { it.name }
    override val eqPresetGains: Map<String, List<Double>> get() = presets.associate { p -> p.name to p.gains.map { it.toDouble() } }

    private fun custom(vararg data: Int): ByteArray = KzRcsp.request(CUSTOM_COMMAND, ByteArray(data.size) { data[it].toByte() })

    private fun sysInfo(mask: Int): ByteArray = KzRcsp.getSysInfo(mask)

    private fun advInfo(): ByteArray = KzRcsp.getAdvInfo(ADV_BATTERY_MASK)

    private fun noiseRead(): ByteArray = if (standardNoise) sysInfo(1 shl ATTR_VOICE_MODE) else custom(0xFE, 1, 0x17)

    override fun start(): List<ByteArray> = buildList {
        add(advInfo())
        if (has("anc")) add(noiseRead())
        add(sysInfo(1 shl ATTR_EQ))
    }

    override fun poll(): List<ByteArray> = listOf(advInfo())

    override fun allowed(message: ByteArray): Boolean {
        val frame = KzRcspFrame.decode(message) ?: return false
        val d = (1 until frame.body.size).map { u8(frame.body, it) }
        return when (frame.opcode) {
            GET_ADV -> d == listOf(0, 0, 0, 1)
            GET_SYS -> d.size == 5 && d[0] == 0xFF
            SET_SYS -> d.size >= 3 && d[0] == 0xFF && d[1] == d.size - 2 &&
                (d[2] == ATTR_EQ && d.size == 14 && d[3] == 0 || d[2] == ATTR_VOICE_MODE && d.size == 12 && d[3] <= 2 && d.drop(4).all { it == 0 })
            CUSTOM_COMMAND -> d == listOf(0xFE, 1, 0x17) || d.size == 5 && d[0] == 0x17 && d[1] == 3 && d[4] <= 4 &&
                (d[2] to d[3]) in listOf(1 to 1, 1 to 2, 1 to 3, 1 to 5, 3 to 1, 2 to 0)
            else -> false
        }
    }

    override fun answers(sent: ByteArray, got: Any): Boolean = KzRcspFrame.decode(sent)?.opcode == got

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = ArrayList<Any>()
        for (frame in reader.feed(bytes)) {
            guarded {
                if (frame.isResponse) {
                    answers.add(frame.opcode)
                    if (frame.status == 0) {
                        val data = frame.responseData
                        answered[frame.opcode.toString(16)] = data
                        changed = when (frame.opcode) {
                            GET_ADV -> takeAdv(data)
                            GET_SYS -> takeSys(data)
                            CUSTOM_COMMAND -> takeCustom(data)
                            else -> false
                        } || changed
                    }
                }
            }
        }
        return Fed(changed, answers)
    }

    /** Attribute 0 of the advanced settings: left, right and case, the top bit saying it charges. */
    private fun takeAdv(data: ByteArray): Boolean {
        var changed = false
        for (a in KzRcsp.attrs(data)) {
            if (a.type != 0 || a.value.isEmpty()) continue
            val commands = if (single) listOf(Command.BATTERY_LEFT) else listOf(Command.BATTERY_LEFT, Command.BATTERY_RIGHT, Command.BATTERY_CASE)
            for ((i, command) in commands.withIndex()) {
                val percent = if (i < a.value.size) u8(a.value, i) and 0x7F else 0
                if (percent != 0) changed = battery(command, percent) || changed
            }
        }
        return changed
    }

    private fun takeSys(data: ByteArray): Boolean {
        var changed = false
        // the answer repeats the function byte before its attributes
        val body = if (data.isNotEmpty() && u8(data, 0) == 0xFF) data.copyOfRange(1, data.size) else data
        for (a in KzRcsp.attrs(body)) {
            if (a.type == ATTR_EQ && a.value.size == 11) {
                val gains = (1..10).map { a.value[it].toInt() }
                if (gains.all { it in -8..8 }) changed = holdEq(presets.firstOrNull { it.gains == gains }?.name, gains) || changed
            }
            if (a.type == ATTR_VOICE_MODE && a.value.isNotEmpty() && standardNoise) {
                changed = noise(when (u8(a.value, 0)) { 1 -> "anc"; 2 -> "transparency"; else -> "off" }) || changed
            }
        }
        return changed
    }

    /** `17 03 type mode level`: type 1 noise cancelling, 3 ambient, 2 off. */
    private fun takeCustom(d: ByteArray): Boolean {
        if (standardNoise || d.size < 5 || u8(d, 0) != 0x17 || u8(d, 1) != 3) return false
        val type = u8(d, 2)
        var changed = noise(when (type) { 1 -> "anc"; 3 -> "transparency"; 2 -> "off"; else -> return false })
        if (type == 1 && has("profile")) {
            val name = PROFILES.entries.firstOrNull { it.value == u8(d, 3) }?.key
            if (name != null) {
                profile = name
                changed = choice(BoatRowsKeys.ANC_PROFILE, name, PROFILES.keys.toList()) || changed
            }
            val l = u8(d, 4)
            if (l <= 2) {
                level = l
                changed = choice(BoatRowsKeys.ANC_STRENGTH, STRENGTHS[l], STRENGTHS) || changed
            }
        }
        return changed
    }

    private fun voiceMode(mode: Int): ByteArray = KzRcsp.setSysInfo(KzRcsp.attr(ATTR_VOICE_MODE, byteArrayOf(mode.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)))

    override fun noiseFrames(name: String): List<ByteArray>? {
        if (standardNoise) {
            val mode = when (name) { "off" -> 0; "anc" -> 1; "transparency" -> 2; else -> return null }
            readBack(noiseRead())
            return listOf(voiceMode(mode))
        }
        val frame = when (name) {
            "anc" -> custom(0x17, 3, 1, 5, 0)
            "transparency" -> custom(0x17, 3, 3, 1, 4)
            "off" -> custom(0x17, 3, 2, 0, 0)
            else -> return null
        }
        readBack(noiseRead())
        return listOf(frame)
    }

    override fun write(key: String, value: Any?): List<ByteArray>? {
        if (standardNoise) return null
        return when (key) {
            BoatRowsKeys.ANC_PROFILE -> {
                val mode = PROFILES[value] ?: return null
                profile = value as String
                readBack(noiseRead())
                listOf(custom(0x17, 3, 1, mode, level))
            }
            BoatRowsKeys.ANC_STRENGTH -> {
                val l = STRENGTHS.indexOf(value)
                if (l < 0) return null
                level = l
                readBack(noiseRead())
                listOf(custom(0x17, 3, 1, PROFILES.getValue(profile), l))
            }
            else -> null
        }
    }

    private fun eqFrame(gains: List<Int>): ByteArray = KzRcsp.setEq(0, gains)

    override fun presetFrames(name: String): List<ByteArray>? {
        val preset = presets.firstOrNull { it.name == name } ?: return null
        readBack(sysInfo(1 shl ATTR_EQ))
        return listOf(eqFrame(preset.gains))
    }

    override fun customFrames(gains: List<Int>): List<ByteArray> {
        readBack(sysInfo(1 shl ATTR_EQ))
        return listOf(eqFrame(gains))
    }

    private companion object {
        const val GET_SYS = 0x07
        const val SET_SYS = 0x08
        const val GET_ADV = 0xC1
        const val CUSTOM_COMMAND = 0xFF
        const val ATTR_EQ = 4
        const val ATTR_VOICE_MODE = 13
        const val ADV_BATTERY_MASK = 1L

        val STANDARD_NOISE = listOf("Rockerz 512 ANC", "Rockerz Plus 550 ANC", "Rockerz 301 ANC", "Rockerz Zen ANC")
        val PROFILES = linkedMapOf("noisy" to 1, "commute" to 2, "indoor" to 3, "adaptive" to 5)
        val STRENGTHS = listOf("low", "mid", "high")
    }
}
