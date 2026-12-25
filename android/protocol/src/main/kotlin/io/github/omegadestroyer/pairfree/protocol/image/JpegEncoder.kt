package io.github.omegadestroyer.pairfree.protocol.image

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A baseline JPEG writer at the highest quality (every quantization step 1), with the colour halved in both directions and the standard Huffman tables of the
 * JPEG specification's Annex K, as Android's `Bitmap.compress` at quality 100 writes a picture. The alpha is ignored.
 */
internal object JpegEncoder {
    private val zigzag = intArrayOf(
        0, 1, 8, 16, 9, 2, 3, 10, 17, 24, 32, 25, 18, 11, 4, 5, 12, 19, 26, 33, 40, 48, 41, 34, 27, 20, 13, 6, 7, 14, 21, 28,
        35, 42, 49, 56, 57, 50, 43, 36, 29, 22, 15, 23, 30, 37, 44, 51, 58, 59, 52, 45, 38, 31, 39, 46, 53, 60, 61, 54, 47, 55, 62, 63,
    )

    private val dcLumaCounts = intArrayOf(0, 1, 5, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0)
    private val dcChromaCounts = intArrayOf(0, 3, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0)
    private val dcValues = IntArray(12) { it }
    private val acLumaCounts = intArrayOf(0, 2, 1, 3, 3, 2, 4, 3, 5, 5, 4, 4, 0, 0, 1, 0x7d)
    private val acChromaCounts = intArrayOf(0, 2, 1, 2, 4, 4, 3, 4, 7, 5, 4, 4, 0, 1, 2, 0x77)

    private val acLumaValues = hex(
        "01020300041105122131410613516107227114328191a1082342b1c11552d1f02433627282090a161718191a25262728292a3435363738393a434445464748494a535455565758595a" +
            "636465666768696a737475767778797a838485868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6c7c8c9cad2d3d4d5d6d7d8d9dae1e2" +
            "e3e4e5e6e7e8e9eaf1f2f3f4f5f6f7f8f9fa",
    )
    private val acChromaValues = hex(
        "000102031104052131061241510761711322328108144291a1b1c109233352f0156272d10a162434e125f11718191a262728292a35363738393a434445464748494a535455565758595a" +
            "636465666768696a737475767778797a82838485868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6c7c8c9cad2d3d4d5d6d7d8d9dae2" +
            "e3e4e5e6e7e8e9eaf2f3f4f5f6f7f8f9fa",
    )

    private val cosines = Array(8) { u -> DoubleArray(8) { x -> (if (u == 0) sqrt(0.5) else 1.0) * cos((2 * x + 1) * u * PI / 16) / 2 } }

    private fun hex(text: String): IntArray = IntArray(text.length / 2) { text.substring(2 * it, 2 * it + 2).toInt(16) }

    private class Codes(counts: IntArray, values: IntArray) {
        val code = IntArray(256)
        val length = IntArray(256)

        init {
            var next = 0
            var k = 0
            for (bits in 1..16) {
                repeat(counts[bits - 1]) {
                    code[values[k]] = next++
                    length[values[k]] = bits
                    k++
                }
                next = next shl 1
            }
        }
    }

    private class Out {
        private var data = ByteArray(1 shl 14)
        private var size = 0
        private var bits = 0
        private var held = 0

        fun byte(v: Int) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v.toByte()
        }

        fun word(v: Int) {
            byte(v shr 8)
            byte(v)
        }

        /** [count] bits of [value], high bit first, with a zero stuffed after each `FF`. */
        fun put(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits = (bits shl 1) or ((value shr i) and 1)
                if (++held == 8) {
                    byte(bits)
                    if (bits and 0xFF == 0xFF) byte(0)
                    bits = 0
                    held = 0
                }
            }
        }

        fun flush() {
            if (held > 0) put((1 shl (8 - held)) - 1, 8 - held)
        }

        fun bytes(): ByteArray = data.copyOf(size)
    }

    fun encode(picture: Raster): ByteArray {
        val w = picture.width
        val h = picture.height
        require(w in 1..0xFFFF && h in 1..0xFFFF)
        val out = Out()
        out.word(0xFFD8)
        out.word(0xFFE0)
        out.word(16)
        "JFIF".forEach { out.byte(it.code) }
        listOf(0, 1, 1, 0, 0, 1, 0, 1, 0, 0).forEach(out::byte)
        for (table in 0..1) {
            out.word(0xFFDB)
            out.word(67)
            out.byte(table)
            repeat(64) { out.byte(1) }
        }
        out.word(0xFFC0)
        out.word(17)
        out.byte(8)
        out.word(h)
        out.word(w)
        listOf(3, 1, 0x22, 0, 2, 0x11, 1, 3, 0x11, 1).forEach(out::byte)
        for ((id, counts, values) in listOf(
            Triple(0x00, dcLumaCounts, dcValues), Triple(0x10, acLumaCounts, acLumaValues),
            Triple(0x01, dcChromaCounts, dcValues), Triple(0x11, acChromaCounts, acChromaValues),
        )) {
            out.word(0xFFC4)
            out.word(19 + values.size)
            out.byte(id)
            counts.forEach(out::byte)
            values.forEach(out::byte)
        }
        out.word(0xFFDA)
        out.word(12)
        listOf(3, 1, 0x00, 2, 0x11, 3, 0x11, 0, 63, 0).forEach(out::byte)

        val dcLuma = Codes(dcLumaCounts, dcValues)
        val acLuma = Codes(acLumaCounts, acLumaValues)
        val dcChroma = Codes(dcChromaCounts, dcValues)
        val acChroma = Codes(acChromaCounts, acChromaValues)

        // one value per pixel and component, the edge pixels repeated out to the block's size
        fun channel(x: Int, y: Int, which: Int): Double {
            val p = picture.argb[minOf(y, h - 1) * w + minOf(x, w - 1)]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            return when (which) {
                0 -> 0.299 * r + 0.587 * g + 0.114 * b - 128
                1 -> -0.168736 * r - 0.331264 * g + 0.5 * b
                else -> 0.5 * r - 0.418688 * g - 0.081312 * b
            }
        }

        val previous = IntArray(3)
        val block = DoubleArray(64)
        val half = DoubleArray(64)
        val coefficients = IntArray(64)

        fun write(component: Int) {
            for (y in 0 until 8) for (u in 0 until 8) {
                var sum = 0.0
                for (x in 0 until 8) sum += block[y * 8 + x] * cosines[u][x]
                half[y * 8 + u] = sum
            }
            for (v in 0 until 8) for (u in 0 until 8) {
                var sum = 0.0
                for (y in 0 until 8) sum += half[y * 8 + u] * cosines[v][y]
                coefficients[v * 8 + u] = sum.roundToInt().coerceIn(-1023, 1023)
            }
            val dc = if (component == 0) dcLuma else dcChroma
            val ac = if (component == 0) acLuma else acChroma
            fun size(v: Int): Int = 32 - (if (v < 0) -v else v).countLeadingZeroBits()
            fun value(v: Int, n: Int) = out.put(if (v < 0) v - 1 + (1 shl n) else v, n)

            val difference = coefficients[0] - previous[component]
            previous[component] = coefficients[0]
            val n = size(difference)
            out.put(dc.code[n], dc.length[n])
            value(difference, n)
            var zeros = 0
            for (k in 1 until 64) {
                val c = coefficients[zigzag[k]]
                if (c == 0) {
                    zeros++
                    continue
                }
                while (zeros > 15) {
                    out.put(ac.code[0xF0], ac.length[0xF0])
                    zeros -= 16
                }
                val m = size(c)
                out.put(ac.code[zeros * 16 + m], ac.length[zeros * 16 + m])
                value(c, m)
                zeros = 0
            }
            if (zeros > 0) out.put(ac.code[0], ac.length[0])
        }

        for (my in 0 until (h + 15) / 16) for (mx in 0 until (w + 15) / 16) {
            for (by in 0..1) for (bx in 0..1) {
                for (y in 0 until 8) for (x in 0 until 8) block[y * 8 + x] = channel(mx * 16 + bx * 8 + x, my * 16 + by * 8 + y, 0)
                write(0)
            }
            for (component in 1..2) {
                for (y in 0 until 8) for (x in 0 until 8) {
                    val px = mx * 16 + 2 * x
                    val py = my * 16 + 2 * y
                    block[y * 8 + x] = (channel(px, py, component) + channel(px + 1, py, component) +
                        channel(px, py + 1, component) + channel(px + 1, py + 1, component)) / 4
                }
                write(component)
            }
        }
        out.flush()
        out.word(0xFFD9)
        return out.bytes()
    }
}
