package io.github.omegadestroyer.pairfree.protocol.denon

/** The GCM the Denon PerL session uses: J0 = nonce ++ counter, tag first on the wire. See docs/denon/PERL.md. */
internal object DenonPerlGcm {
    private class U128(var hi: Long, var lo: Long) {
        constructor(bytes: ByteArray) : this(be(bytes, 0), be(bytes, 8))
        fun xor(o: U128) = U128(hi xor o.hi, lo xor o.lo)
        fun bit(i: Int): Boolean = if (i < 64) (hi ushr (63 - i)) and 1 == 1L else (lo ushr (127 - i)) and 1 == 1L
        val lsb: Boolean get() = lo and 1 == 1L
        fun shiftedRight1(): U128 = U128(hi ushr 1, (lo ushr 1) or ((hi and 1) shl 63))
        fun bytes(): ByteArray = ByteArray(16) { i -> if (i < 8) ((hi ushr (56 - 8 * i)) and 0xFF).toByte() else ((lo ushr (56 - 8 * (i - 8))) and 0xFF).toByte() }
    }

    private fun be(b: ByteArray, at: Int): Long {
        var v = 0L
        for (i in 0..7) v = (v shl 8) or (b[at + i].toInt() and 0xFF).toLong()
        return v
    }

    private val r = U128(-2233785415175766016L, 0)

    private fun gfMult(x: U128, y: U128): U128 {
        var z = U128(0, 0)
        var v = U128(y.hi, y.lo)
        for (i in 0..127) {
            if (x.bit(i)) z = z.xor(v)
            v = if (v.lsb) v.shiftedRight1().xor(r) else v.shiftedRight1()
        }
        return z
    }

    private fun ghash(h: U128, data: ByteArray): U128 {
        var y = U128(0, 0)
        var i = 0
        while (i < data.size) {
            val n = minOf(16, data.size - i)
            val block = data.copyOfRange(i, i + n) + ByteArray(16 - n) { 0 }
            y = gfMult(y.xor(U128(block)), h)
            i += 16
        }
        return y
    }

    private fun incr(block: ByteArray): ByteArray {
        val out = block.copyOf()
        var c = (((out[12].toInt() and 0xFF) shl 24) or ((out[13].toInt() and 0xFF) shl 16) or ((out[14].toInt() and 0xFF) shl 8) or (out[15].toInt() and 0xFF)) + 1
        out[12] = (c ushr 24 and 0xFF).toByte(); out[13] = (c ushr 16 and 0xFF).toByte()
        out[14] = (c ushr 8 and 0xFF).toByte(); out[15] = (c and 0xFF).toByte()
        return out
    }

    fun seal(key: ByteArray, j0: ByteArray, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val ct = ctr(key, incr(j0), plaintext)
        val tag = finish(key, j0, aad, ct)
        return ct to tag
    }

    fun open(key: ByteArray, j0: ByteArray, aad: ByteArray, ciphertext: ByteArray, tag: ByteArray): ByteArray? {
        if (tag.size != 16) return null
        val expect = finish(key, j0, aad, ciphertext)
        var difference = 0
        for (i in expect.indices) difference = difference or (expect[i].toInt() xor tag[i].toInt())
        if (difference != 0) return null
        return ctr(key, incr(j0), ciphertext)
    }

    private fun finish(key: ByteArray, j0: ByteArray, aad: ByteArray, ct: ByteArray): ByteArray {
        val parts = mutableListOf<ByteArray>()
        parts += aad
        if (aad.size % 16 != 0) parts += ByteArray(16 - aad.size % 16) { 0 }
        parts += ct
        if (ct.size % 16 != 0) parts += ByteArray(16 - ct.size % 16) { 0 }
        parts += longBe(aad.size.toLong() * 8)
        parts += longBe(ct.size.toLong() * 8)
        val data = parts.fold(ByteArray(0)) { acc, p -> acc + p }
        val h = U128(DenonPerlAes.encryptBlock(key, ByteArray(16)))
        val g = ghash(h, data)
        val e = U128(DenonPerlAes.encryptBlock(key, j0))
        return g.xor(e).bytes()
    }

    private fun longBe(v: Long): ByteArray = ByteArray(8) { ((v ushr (56 - 8 * it)) and 0xFF).toByte() }

    private fun ctr(key: ByteArray, icb: ByteArray, data: ByteArray): ByteArray {
        if (data.isEmpty()) return ByteArray(0)
        val out = ByteArray(data.size)
        var c = icb.copyOf()
        var off = 0
        while (off < data.size) {
            val ks = DenonPerlAes.encryptBlock(key, c)
            val n = minOf(16, data.size - off)
            for (i in 0 until n) out[off + i] = (data[off + i].toInt() xor ks[i].toInt()).toByte()
            c = incr(c)
            off += n
        }
        return out
    }
}
