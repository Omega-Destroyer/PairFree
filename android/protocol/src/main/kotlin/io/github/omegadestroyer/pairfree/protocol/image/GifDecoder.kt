package io.github.omegadestroyer.pairfree.protocol.image

/**
 * A reader for GIF pictures (GIF87a and GIF89a), animated ones included: each frame is drawn onto the logical screen with its transparency, interlacing and disposal
 * method, and handed over as the whole canvas.
 */
internal object GifDecoder {
    /** One frame as it looks on screen (`0xAARRGGBB`, 0 where nothing was drawn) and how long it shows, in milliseconds. */
    class Frame(val canvas: Raster, val delayMs: Int)

    private const val MAX_SIDE = 2048
    private const val MAX_CODES = 4096

    /** The frames of [bytes], at most [maxFrames] of them, or null when this is not a GIF, is damaged, or is larger than [MAX_SIDE] pixels on a side. */
    fun decode(bytes: ByteArray, maxFrames: Int, transform: (Frame) -> Unit): Int? = try {
        read(bytes, maxFrames, transform)
    } catch (_: IndexOutOfBoundsException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun isGif(bytes: ByteArray): Boolean = bytes.size > 13 && bytes.copyOfRange(0, 4).decodeToString() == "GIF8"

    private fun read(b: ByteArray, maxFrames: Int, transform: (Frame) -> Unit): Int? {
        if (!isGif(b)) return null
        var pos = 6
        fun u8(): Int = b[pos++].toInt() and 0xFF
        fun u16(): Int = u8() or (u8() shl 8)
        fun colours(count: Int): IntArray = IntArray(count) { (0xFF shl 24) or (u8() shl 16) or (u8() shl 8) or u8() }
        fun blocks(): ByteArray {
            var out = ByteArray(1024)
            var size = 0
            while (true) {
                val n = u8()
                if (n == 0) return out.copyOf(size)
                if (size + n > out.size) out = out.copyOf(maxOf(out.size * 2, size + n))
                b.copyInto(out, size, pos, pos + n)
                pos += n
                size += n
            }
        }

        val width = u16()
        val height = u16()
        if (width !in 1..MAX_SIDE || height !in 1..MAX_SIDE) return null
        val flags = u8()
        pos += 2
        val global = if (flags and 0x80 != 0) colours(2 shl (flags and 7)) else null

        var canvas = IntArray(width * height)
        var disposal = 0
        var delay = 0
        var clear = -1
        var frames = 0
        while (pos < b.size && frames < maxFrames) {
            when (u8()) {
                0x3B -> break
                0x21 -> {
                    val label = u8()
                    val data = blocks()
                    if (label == 0xF9 && data.size >= 4) {
                        val packed = data[0].toInt()
                        disposal = (packed shr 2) and 7
                        delay = ((data[1].toInt() and 0xFF) or ((data[2].toInt() and 0xFF) shl 8)) * 10
                        clear = if (packed and 1 != 0) data[3].toInt() and 0xFF else -1
                    }
                }
                0x2C -> {
                    val left = u16()
                    val top = u16()
                    val w = u16()
                    val h = u16()
                    val packed = u8()
                    require(w in 1..MAX_SIDE && h in 1..MAX_SIDE)
                    val map = if (packed and 0x80 != 0) colours(2 shl (packed and 7)) else global ?: return null
                    val minSize = u8()
                    val pixels = lzw(blocks(), minSize, w * h)
                    val before = if (disposal == 3) canvas.copyOf() else null
                    var source = 0
                    for (row in rows(h, packed and 0x40 != 0)) {
                        for (x in 0 until w) {
                            val index = pixels[source++].toInt() and 0xFF
                            if (index != clear && index < map.size && left + x < width && top + row < height) canvas[(top + row) * width + left + x] = map[index]
                        }
                    }
                    transform(Frame(Raster(width, height, canvas.copyOf()), delay))
                    frames++
                    if (disposal == 2) {
                        for (y in top until minOf(top + h, height)) for (x in left until minOf(left + w, width)) canvas[y * width + x] = 0
                    } else if (before != null) {
                        canvas = before
                    }
                    disposal = 0
                    delay = 0
                    clear = -1
                }
                else -> return null
            }
        }
        return frames.takeIf { it > 0 }
    }

    /** The order the rows come in: straight, or the four passes of an interlaced picture. */
    private fun rows(height: Int, interlaced: Boolean): IntArray {
        if (!interlaced) return IntArray(height) { it }
        val out = IntArray(height)
        var n = 0
        for ((start, step) in listOf(0 to 8, 4 to 8, 2 to 4, 1 to 2)) {
            var y = start
            while (y < height) {
                out[n++] = y
                y += step
            }
        }
        return out
    }

    /** The colour numbers in the LZW stream [data]; what the stream does not reach stays 0. */
    private fun lzw(data: ByteArray, minSize: Int, count: Int): ByteArray {
        require(minSize in 2..11)
        val out = ByteArray(count)
        val prefix = IntArray(MAX_CODES)
        val suffix = ByteArray(MAX_CODES)
        val stack = ByteArray(MAX_CODES + 1)
        val clear = 1 shl minSize
        var size = minSize + 1
        var next = clear + 2
        var previous = -1
        var first = 0
        var bits = 0
        var held = 0
        var at = 0
        var written = 0
        while (written < count) {
            while (held < size) {
                if (at >= data.size) return out
                bits = bits or ((data[at++].toInt() and 0xFF) shl held)
                held += 8
            }
            var code = bits and ((1 shl size) - 1)
            bits = bits ushr size
            held -= size
            if (code == clear) {
                size = minSize + 1
                next = clear + 2
                previous = -1
                continue
            }
            if (code == clear + 1) break
            require(code <= next && (previous >= 0 || code < clear))
            val entry = code
            var depth = 0
            if (code == next) {
                stack[depth++] = first.toByte()
                code = previous
            }
            while (code >= clear) {
                stack[depth++] = suffix[code]
                code = prefix[code]
            }
            first = code
            stack[depth++] = code.toByte()
            while (depth > 0 && written < count) out[written++] = stack[--depth]
            if (previous >= 0 && next < MAX_CODES) {
                prefix[next] = previous
                suffix[next] = first.toByte()
                next++
                if (next == (1 shl size) && size < 12) size++
            }
            previous = entry
        }
        return out
    }
}
