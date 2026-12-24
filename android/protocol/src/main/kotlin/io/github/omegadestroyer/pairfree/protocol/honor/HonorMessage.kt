package io.github.omegadestroyer.pairfree.protocol.honor

import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiPacket
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiTlv
import io.github.omegadestroyer.pairfree.protocol.huawei.HuaweiWire

/**
 * One message to HONOR earbuds: the command (`service << 8 | command`) and what follows it, in Huawei's frame (`5A`, length, control 0, CRC-16/XMODEM).
 * Most bodies are TLVs ([tlv]); the data blocks of a file upload are not (`28 06`, file, block, offset, bytes).
 */
public class HonorMessage(public val op: Int, public val payload: ByteArray = byteArrayOf()) {
    public fun bytes(): ByteArray {
        val length = payload.size + 3
        val frame = byteArrayOf(HuaweiWire.START.toByte(), (length shr 8).toByte(), length.toByte(), HuaweiWire.CONTROL.toByte(),
            (op shr 8).toByte(), op.toByte()) + payload
        val crc = HuaweiPacket.crc16(frame)
        return frame + byteArrayOf((crc shr 8).toByte(), crc.toByte())
    }

    /** The body's TLVs, lengths below 128 in one byte and longer ones in two (`ProtocolUtils.parseTLV`); null when it does not end on a whole one. */
    public fun fields(): List<HuaweiTlv>? = honorFields(payload)

    override fun toString(): String = op.toString(16).padStart(4, '0') + " " + payload.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}

internal fun honorFields(bytes: ByteArray): List<HuaweiTlv>? {
    var at = 0
    val out = mutableListOf<HuaweiTlv>()
    while (at < bytes.size) {
        if (at + 2 > bytes.size) return null
        var length = bytes[at + 1].toInt() and 0xff
        var header = 2
        if (length and 0x80 != 0) {
            if (at + 3 > bytes.size) return null
            length = (length and 0x7f shl 7) + (bytes[at + 2].toInt() and 0x7f)
            header = 3
        }
        if (at + header + length > bytes.size) return null
        out += HuaweiTlv(bytes[at].toInt() and 0x7f, bytes.copyOfRange(at + header, at + header + length))
        at += header + length
    }
    return out
}

/** One TLV as the maker's app writes it, with the two-byte length above 127. */
internal fun tlv(tag: Int, value: ByteArray = byteArrayOf()): ByteArray =
    if (value.size < 128) byteArrayOf(tag.toByte(), value.size.toByte()) + value
    else byteArrayOf(tag.toByte(), (0x80 or (value.size shr 7)).toByte(), (value.size and 0x7f).toByte()) + value

internal fun tlv(tag: Int, value: Int): ByteArray = tlv(tag, byteArrayOf(value.toByte()))

internal fun int32(value: Int): ByteArray = byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())

/** A TLV request: each tag with an empty value. */
internal fun honorRead(op: Int, vararg tags: Int): HonorMessage = HonorMessage(op, tags.fold(byteArrayOf()) { bytes, tag -> bytes + tlv(tag) })

/** A request of TLVs whose values are one byte each. */
internal fun honorWrite(op: Int, vararg values: Pair<Int, Int>): HonorMessage =
    HonorMessage(op, values.fold(byteArrayOf()) { bytes, (tag, value) -> bytes + tlv(tag, value) })

internal fun List<HuaweiTlv>.value(tag: Int): ByteArray? = firstOrNull { it.tag == tag }?.value

internal fun List<HuaweiTlv>.byte(tag: Int): Int? = value(tag)?.takeIf { it.size == 1 }?.get(0)?.toInt()?.and(0xff)

internal fun ByteArray.number(): Int = fold(0) { acc, byte -> (acc shl 8) or (byte.toInt() and 0xff) }
