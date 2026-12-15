package io.github.omegadestroyer.pairfree.protocol.yandex

/**
 * The small part of Protocol Buffers Yandex's earbuds speak (docs/yandex/PROTOCOL.md section 3): varints, length-delimited fields and the packed lists of
 * numbers, written the way the app's generated classes write them (a field with its default value is left out, a field of a message that is set is written
 * even when the message is empty). No schema is kept here; the session knows the field numbers.
 */
internal class PbWriter {
    private val out = mutableListOf<Byte>()

    fun varint(field: Int, value: Long): PbWriter {
        if (value == 0L) return this
        tag(field, 0)
        rawVarint(value)
        return this
    }

    fun bool(field: Int, value: Boolean): PbWriter = varint(field, if (value) 1 else 0)

    fun bytes(field: Int, value: ByteArray): PbWriter {
        tag(field, 2)
        rawVarint(value.size.toLong())
        value.forEach(out::add)
        return this
    }

    /** A message field: written even when [value] is empty (the app's `setX(message)` does). */
    fun message(field: Int, value: PbWriter): PbWriter = bytes(field, value.build())

    /** A packed list of varints (an enum list). Left out when empty, like the generated code. */
    fun packedVarints(field: Int, values: List<Int>): PbWriter {
        if (values.isEmpty()) return this
        val inner = PbWriter()
        values.forEach { inner.rawVarint(it.toLong()) }
        return bytes(field, inner.build())
    }

    /** A packed list of 32-bit floats, little endian. */
    fun packedFloats(field: Int, values: List<Float>): PbWriter {
        if (values.isEmpty()) return this
        val inner = ByteArray(values.size * 4)
        values.forEachIndexed { i, v ->
            val bits = v.toRawBits()
            for (k in 0..3) inner[i * 4 + k] = (bits ushr (8 * k)).toByte()
        }
        return bytes(field, inner)
    }

    fun build(): ByteArray = out.toByteArray()

    private fun tag(field: Int, wire: Int) = rawVarint(((field shl 3) or wire).toLong())

    private fun rawVarint(value: Long) {
        var v = value
        while (v and 0x7FL.inv() != 0L) {
            out.add(((v and 0x7F) or 0x80).toByte())
            v = v ushr 7
        }
        out.add(v.toByte())
    }
}

/** One field read from a message: a varint ([number]) or a length-delimited value ([data]), or a 32 or 64 bit one kept as [number]. */
internal class PbField(val field: Int, val wire: Int, val number: Long, val data: ByteArray?) {
    val int: Int get() = number.toInt()
    val bool: Boolean get() = number != 0L
}

/** The fields of one message, in order; a message that does not parse as protobuf gives null. */
internal class PbMessage private constructor(val fields: List<PbField>) {
    fun all(field: Int): List<PbField> = fields.filter { it.field == field }
    fun first(field: Int): PbField? = fields.firstOrNull { it.field == field }
    fun has(field: Int): Boolean = fields.any { it.field == field }
    fun message(field: Int): PbMessage? = first(field)?.data?.let(::parse)
    fun messages(field: Int): List<PbMessage> = all(field).mapNotNull { it.data?.let(::parse) }
    fun int(field: Int): Int? = first(field)?.takeIf { it.data == null }?.int
    fun bool(field: Int): Boolean? = first(field)?.takeIf { it.data == null }?.bool
    fun long(field: Int): Long? = first(field)?.takeIf { it.data == null }?.number
    fun string(field: Int): String? = first(field)?.data?.decodeToString()

    /** A repeated varint field, whether the sender packed it or not. */
    fun varints(field: Int): List<Int> = all(field).flatMap { f ->
        val data = f.data
        if (data == null) listOf(f.int) else packedVarints(data)
    }

    /** A repeated float field (packed, as the app's schema has it, or one by one). */
    fun floats(field: Int): List<Float> = all(field).flatMap { f ->
        val data = f.data
        if (data == null) listOf(Float.fromBits(f.number.toInt()))
        else (0 until data.size / 4).map { i ->
            var bits = 0
            for (k in 0..3) bits = bits or ((data[i * 4 + k].toInt() and 0xFF) shl (8 * k))
            Float.fromBits(bits)
        }
    }

    companion object {
        fun parse(bytes: ByteArray): PbMessage? {
            val fields = mutableListOf<PbField>()
            var at = 0
            while (at < bytes.size) {
                val (key, afterKey) = readVarint(bytes, at) ?: return null
                at = afterKey
                val field = (key ushr 3).toInt()
                if (field <= 0) return null
                when ((key and 7).toInt()) {
                    0 -> {
                        val (value, next) = readVarint(bytes, at) ?: return null
                        fields += PbField(field, 0, value, null)
                        at = next
                    }
                    1 -> {
                        if (at + 8 > bytes.size) return null
                        var v = 0L
                        for (k in 0..7) v = v or ((bytes[at + k].toLong() and 0xFF) shl (8 * k))
                        fields += PbField(field, 1, v, null)
                        at += 8
                    }
                    2 -> {
                        val (length, next) = readVarint(bytes, at) ?: return null
                        if (length < 0 || next + length > bytes.size) return null
                        fields += PbField(field, 2, 0, bytes.copyOfRange(next, next + length.toInt()))
                        at = next + length.toInt()
                    }
                    5 -> {
                        if (at + 4 > bytes.size) return null
                        var v = 0L
                        for (k in 0..3) v = v or ((bytes[at + k].toLong() and 0xFF) shl (8 * k))
                        fields += PbField(field, 5, v, null)
                        at += 4
                    }
                    else -> return null
                }
            }
            return PbMessage(fields)
        }

        private fun packedVarints(bytes: ByteArray): List<Int> {
            val out = mutableListOf<Int>()
            var at = 0
            while (at < bytes.size) {
                val (value, next) = readVarint(bytes, at) ?: break
                out += value.toInt()
                at = next
            }
            return out
        }

        private fun readVarint(bytes: ByteArray, from: Int): Pair<Long, Int>? {
            var result = 0L
            var shift = 0
            var at = from
            while (at < bytes.size && shift < 64) {
                val b = bytes[at++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result to at
                shift += 7
            }
            return null
        }
    }
}
