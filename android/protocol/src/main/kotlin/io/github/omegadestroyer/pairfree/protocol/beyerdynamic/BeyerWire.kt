package io.github.omegadestroyer.pairfree.protocol.beyerdynamic

import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia3Packet

internal fun ByteArray.u8(at: Int): Int = getOrNull(at)?.toInt()?.and(255) ?: -1
internal fun ByteArray.be16(at: Int): Int = (u8(at) shl 8) or u8(at + 1)
internal fun be16(value: Int): ByteArray = byteArrayOf((value shr 8).toByte(), value.toByte())
internal fun octets(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

internal class BeyerPacket(val version: Int, val vendor: Int, val word: Int, val payload: ByteArray) {
    val command: Int get() = if (version == 1) word and 0x7FFF else word and 127
    val feature: Int get() = if (version == 1) 0 else word ushr 9
    val type: Int get() = if (version == 1) {
        if (word and 0x8000 == 0) 0 else if (payload.u8(0) == 0) 2 else 3
    } else (word ushr 7) and 3
    val data: ByteArray get() = if (version == 1 && word and 0x8000 != 0) payload.drop(1).toByteArray() else payload
    val key: Int get() = (vendor shl 16) or (feature shl 9) or command

    fun bytes(): ByteArray {
        val extended = payload.size > 255
        require(payload.size <= 1024 && (version != 1 || !extended))
        return octets(255, version, if (extended) 2 else 0) +
            (if (extended) be16(payload.size) else octets(payload.size)) + be16(vendor) + be16(word) + payload
    }

    companion object {
        const val QUALCOMM = 0x001D
        const val CSR = 0x000A
        const val VENDOR = 0x2E50
        const val CONTROL = 0x11
        const val BHP = 0x40
        const val MUSIC = 5
        const val FRAMEWORK = 0

        fun command(version: Int, vendor: Int, feature: Int, cmd: Int, data: ByteArray = byteArrayOf()): ByteArray =
            BeyerPacket(version, vendor, (feature shl 9) or cmd, data).bytes()

        fun keyOf(frame: ByteArray): Int? {
            val at = if (frame.u8(2) and 2 != 0) 5 else 4
            if (frame.u8(0) != 255 || frame.size < at + 4) return null
            val vendor = frame.be16(at)
            val word = frame.be16(at + 2)
            return if (frame.u8(1) == 1) (vendor shl 16) or (word and 0x7FFF) else Gaia3Packet.keyOf(vendor, word)
        }
    }
}

internal class BeyerStream {
    private var pending = byteArrayOf()

    fun feed(bytes: ByteArray): List<BeyerPacket> {
        pending += bytes
        val packets = mutableListOf<BeyerPacket>()
        var at = 0
        while (at + 4 <= pending.size) {
            val version = pending.u8(at + 1)
            val flags = pending.u8(at + 2)
            if (pending.u8(at) != 255 || version !in listOf(1, 3, 4) || flags !in 0..3 || version == 1 && flags and 2 != 0) {
                at++
                continue
            }
            val extended = flags and 2 != 0
            val vendorAt = at + if (extended) 5 else 4
            if (pending.size < vendorAt + 4) break
            val length = if (extended) pending.be16(at + 3) else pending.u8(at + 3)
            if (length > 1024) {
                at++
                continue
            }
            val bodyEnd = vendorAt + 4 + length
            val end = bodyEnd + (flags and 1)
            if (end > pending.size) break
            if (end != bodyEnd && (at until end).fold(0) { sum, i -> sum xor pending.u8(i) } != 0) {
                at++
                continue
            }
            packets += BeyerPacket(version, pending.be16(vendorAt), pending.be16(vendorAt + 2), pending.copyOfRange(vendorAt + 4, bodyEnd))
            at = end
        }
        pending = pending.copyOfRange(at, pending.size)
        return packets
    }
}
