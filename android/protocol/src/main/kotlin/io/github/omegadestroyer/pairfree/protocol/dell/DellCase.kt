package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** EB525's case telemetry, from the Flutter handlers at 0x79ea64 and 0x79ec2c. */
internal object DellCase {
    const val BATTERY = 0x0cc7
    const val INFORMATION = 0x0cc8
    val versionRead = RacePacket.of(INFORMATION, 0, VERSION_FIELD)

    fun battery(payload: ByteArray): Int? =
        payload.u8(3).takeIf { it in 0x80..0xe4 }?.and(0x7f)

    fun charging(payload: ByteArray): Boolean? =
        if (payload.size >= 4 && payload.u8(1) == 1) payload.u8(3) and 1 != 0 else null

    fun version(payload: ByteArray): String? {
        if (payload.size < 4 || payload.u8(2) != VERSION_FIELD) return null
        val text = payload.copyOfRange(3, minOf(20, payload.size)).decodeToString().trimEnd('\u0000')
        val digits = text.removePrefix("0x")
        if (!VERSION.matches(digits)) return null
        return digits.toList().joinToString(".")
    }

    private const val VERSION_FIELD = 5
    private val VERSION = Regex("[0-9a-fA-F]{1,16}")
}
