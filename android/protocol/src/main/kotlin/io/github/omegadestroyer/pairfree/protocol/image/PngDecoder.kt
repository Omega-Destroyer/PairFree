package io.github.omegadestroyer.pairfree.protocol.image

import kotlin.math.abs

/**
 * A PNG reader for the pictures the screens hand over (a wallpaper picked by the user): every colour type and depth, with or without a palette's transparency, not
 * interlaced ones (null). The checksums are not checked.
 */
internal object PngDecoder {
    private fun u32(b: ByteArray, i: Int): Int = ((b[i].toInt() and 0xFF) shl 24) or ((b[i + 1].toInt() and 0xFF) shl 16) or ((b[i + 2].toInt() and 0xFF) shl 8) or (b[i + 3].toInt() and 0xFF)

    fun decode(bytes: ByteArray): Raster? {
        var pos = 8
        var width = 0
        var height = 0
        var depth = 0
        var colour = 0
        var interlace = 0
        var palette = ByteArray(0)
        var trns = ByteArray(0)
        val parts = mutableListOf<ByteArray>()
        while (pos + 8 <= bytes.size) {
            val len = u32(bytes, pos)
            val type = CharArray(4) { (bytes[pos + 4 + it].toInt() and 0xFF).toChar() }.concatToString()
            val body = pos + 8
            if (len < 0 || body + len > bytes.size) return null
            when (type) {
                "IHDR" -> {
                    width = u32(bytes, body)
                    height = u32(bytes, body + 4)
                    depth = bytes[body + 8].toInt() and 0xFF
                    colour = bytes[body + 9].toInt() and 0xFF
                    interlace = bytes[body + 12].toInt() and 0xFF
                }
                "PLTE" -> palette = bytes.copyOfRange(body, body + len)
                "tRNS" -> trns = bytes.copyOfRange(body, body + len)
                "IDAT" -> parts += bytes.copyOfRange(body, body + len)
                "IEND" -> break
            }
            pos = body + len + 4
        }
        if (width <= 0 || height <= 0 || width.toLong() * height > 40_000_000L || interlace != 0) return null
        val channels = when (colour) { 0 -> 1; 2 -> 3; 3 -> 1; 4 -> 2; 6 -> 4; else -> return null }
        if (depth !in intArrayOf(1, 2, 4, 8, 16) || (colour == 3 && palette.isEmpty())) return null
        val raw = ByteArray(parts.sumOf { it.size })
        var at = 0
        for (part in parts) {
            part.copyInto(raw, at)
            at += part.size
        }
        if (raw.size < 2) return null
        val image = Inflate(raw, 2).run()
        val bitsPerPixel = channels * depth
        val stride = (width * bitsPerPixel + 7) / 8
        val step = maxOf(1, bitsPerPixel / 8)
        if (image.size < (stride + 1) * height) return null
        val rows = ByteArray(stride * height)
        for (y in 0 until height) {
            val filter = image[y * (stride + 1)].toInt() and 0xFF
            val src = y * (stride + 1) + 1
            val dst = y * stride
            for (x in 0 until stride) {
                val v = image[src + x].toInt() and 0xFF
                val a = if (x >= step) rows[dst + x - step].toInt() and 0xFF else 0
                val b = if (y > 0) rows[dst - stride + x].toInt() and 0xFF else 0
                val c = if (x >= step && y > 0) rows[dst - stride + x - step].toInt() and 0xFF else 0
                val out = when (filter) {
                    0 -> v
                    1 -> v + a
                    2 -> v + b
                    3 -> v + ((a + b) shr 1)
                    4 -> {
                        val p = a + b - c
                        val pa = abs(p - a)
                        val pb = abs(p - b)
                        val pc = abs(p - c)
                        v + if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
                    }
                    else -> return null
                }
                rows[dst + x] = out.toByte()
            }
        }
        val argb = IntArray(width * height)
        fun sample(y: Int, index: Int): Int {
            val base = y * stride
            return when (depth) {
                8 -> rows[base + index].toInt() and 0xFF
                16 -> ((rows[base + index * 2].toInt() and 0xFF) shl 8) or (rows[base + index * 2 + 1].toInt() and 0xFF)
                else -> {
                    val bit = index * depth
                    (((rows[base + bit / 8].toInt() and 0xFF) shr (8 - depth - bit % 8)) and ((1 shl depth) - 1))
                }
            }
        }
        fun eight(v: Int): Int = if (depth == 16) v shr 8 else if (depth == 8) v else v * 255 / ((1 shl depth) - 1)
        for (y in 0 until height) for (x in 0 until width) {
            val i = x * channels
            argb[y * width + x] = when (colour) {
                0 -> {
                    val g = sample(y, i)
                    val a = if (trns.size >= 2 && g == (((trns[0].toInt() and 0xFF) shl 8) or (trns[1].toInt() and 0xFF))) 0 else 255
                    pack(a, eight(g), eight(g), eight(g))
                }
                2 -> {
                    val r = sample(y, i)
                    val g = sample(y, i + 1)
                    val b = sample(y, i + 2)
                    val clear = trns.size >= 6 && r == pair(trns, 0) && g == pair(trns, 2) && b == pair(trns, 4)
                    pack(if (clear) 0 else 255, eight(r), eight(g), eight(b))
                }
                3 -> {
                    val k = sample(y, i)
                    if (k * 3 + 2 >= palette.size) return null
                    pack(if (k < trns.size) trns[k].toInt() and 0xFF else 255, palette[k * 3].toInt() and 0xFF, palette[k * 3 + 1].toInt() and 0xFF, palette[k * 3 + 2].toInt() and 0xFF)
                }
                4 -> {
                    val g = eight(sample(y, i))
                    pack(eight(sample(y, i + 1)), g, g, g)
                }
                else -> pack(eight(sample(y, i + 3)), eight(sample(y, i)), eight(sample(y, i + 1)), eight(sample(y, i + 2)))
            }
        }
        return Raster(width, height, argb)
    }

    private fun pair(b: ByteArray, i: Int): Int = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)

    private fun pack(a: Int, r: Int, g: Int, b: Int): Int = (a shl 24) or (r shl 16) or (g shl 8) or b
}
