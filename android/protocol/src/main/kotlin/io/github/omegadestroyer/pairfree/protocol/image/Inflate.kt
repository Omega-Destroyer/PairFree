package io.github.omegadestroyer.pairfree.protocol.image

/** The deflate decompressor of RFC 1951 (the PNG's data), written after the reference `puff`; throws [IllegalArgumentException] for data that is not valid. */
internal class Inflate(private val input: ByteArray, private var pos: Int) {
    private var bitBuf = 0
    private var bitCnt = 0
    private var out = ByteArray(1 shl 16)
    private var outLen = 0

    private class Huffman(val count: IntArray, val symbol: IntArray)

    private fun bits(need: Int): Int {
        var v = bitBuf
        while (bitCnt < need) {
            require(pos < input.size) { "the compressed data ends early" }
            v = v or ((input[pos++].toInt() and 0xFF) shl bitCnt)
            bitCnt += 8
        }
        bitBuf = v ushr need
        bitCnt -= need
        return v and ((1 shl need) - 1)
    }

    private fun put(b: Int) {
        if (outLen == out.size) out = out.copyOf(out.size * 2)
        out[outLen++] = b.toByte()
    }

    private fun build(lengths: IntArray, n: Int): Huffman {
        val count = IntArray(16)
        for (i in 0 until n) count[lengths[i]]++
        val offs = IntArray(16)
        for (len in 1 until 15) offs[len + 1] = offs[len] + count[len]
        val symbol = IntArray(n)
        for (i in 0 until n) if (lengths[i] != 0) symbol[offs[lengths[i]]++] = i
        return Huffman(count, symbol)
    }

    private fun decode(h: Huffman): Int {
        var code = 0
        var first = 0
        var index = 0
        for (len in 1..15) {
            code = code or bits(1)
            val c = h.count[len]
            if (code - c < first) return h.symbol[index + (code - first)]
            index += c
            first += c
            first = first shl 1
            code = code shl 1
        }
        throw IllegalArgumentException("a code the table does not hold")
    }

    private fun codes(lencode: Huffman, distcode: Huffman) {
        while (true) {
            var symbol = decode(lencode)
            if (symbol < 256) {
                put(symbol)
            } else if (symbol == 256) {
                return
            } else {
                symbol -= 257
                require(symbol < 29) { "a length code that does not exist" }
                val len = LEN_BASE[symbol] + bits(LEN_EXTRA[symbol])
                val d = decode(distcode)
                require(d < 30) { "a distance code that does not exist" }
                val dist = DIST_BASE[d] + bits(DIST_EXTRA[d])
                require(dist <= outLen) { "a distance before the start" }
                repeat(len) { put(out[outLen - dist].toInt() and 0xFF) }
            }
        }
    }

    /** The decompressed bytes of the stream that starts at the position given, after its header. */
    fun run(): ByteArray {
        var last: Boolean
        do {
            last = bits(1) == 1
            when (bits(2)) {
                0 -> {
                    bitBuf = 0
                    bitCnt = 0
                    require(pos + 4 <= input.size) { "the stored block ends early" }
                    val len = (input[pos].toInt() and 0xFF) or ((input[pos + 1].toInt() and 0xFF) shl 8)
                    val inv = (input[pos + 2].toInt() and 0xFF) or ((input[pos + 3].toInt() and 0xFF) shl 8)
                    require(len == inv.inv() and 0xFFFF) { "the stored block's length is wrong" }
                    pos += 4
                    require(pos + len <= input.size) { "the stored block ends early" }
                    repeat(len) { put(input[pos++].toInt() and 0xFF) }
                }
                1 -> {
                    val l = IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 }
                    codes(build(l, 288), build(IntArray(30) { 5 }, 30))
                }
                2 -> {
                    val nlen = bits(5) + 257
                    val ndist = bits(5) + 1
                    val ncode = bits(4) + 4
                    require(nlen <= 286 && ndist <= 30) { "too many codes" }
                    val lengths = IntArray(320)
                    for (i in 0 until ncode) lengths[ORDER[i]] = bits(3)
                    val lencode = build(lengths, 19)
                    val all = IntArray(320)
                    var index = 0
                    while (index < nlen + ndist) {
                        val symbol = decode(lencode)
                        if (symbol < 16) {
                            all[index++] = symbol
                        } else {
                            var len = 0
                            val times: Int
                            when (symbol) {
                                16 -> {
                                    require(index > 0) { "a repeat of nothing" }
                                    len = all[index - 1]
                                    times = 3 + bits(2)
                                }
                                17 -> times = 3 + bits(3)
                                else -> times = 11 + bits(7)
                            }
                            require(index + times <= nlen + ndist) { "too many lengths" }
                            repeat(times) { all[index++] = len }
                        }
                    }
                    require(all[256] != 0) { "no end of block code" }
                    codes(build(all, nlen), build(all.copyOfRange(nlen, nlen + ndist), ndist))
                }
                else -> throw IllegalArgumentException("a block of a kind that does not exist")
            }
        } while (!last)
        return out.copyOf(outLen)
    }

    private companion object {
        val LEN_BASE = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
        val LEN_EXTRA = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
        val DIST_BASE = intArrayOf(1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577)
        val DIST_EXTRA = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
        val ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)
    }
}
