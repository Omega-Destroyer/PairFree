package io.github.omegadestroyer.pairfree.protocol.honor

import io.github.omegadestroyer.pairfree.protocol.image.GifDecoder
import io.github.omegadestroyer.pairfree.protocol.image.JpegEncoder
import io.github.omegadestroyer.pairfree.protocol.image.Raster

/**
 * The files the CuBuds case takes for its screen, as HONOR's app makes them (docs/honor/PROTOCOL.md section 5). A still picture is a JPEG of the screen's size. An
 * animated one is JieLi's `.bin` (`jl701n_gif_to_bin` in the app's `libst_gif.so`): a `RU41` header with two CRC-16s, then `1.00`, the size, the number of frames
 * and their table, and each frame as 1,024 bytes of palette, a table of rows and the rows run-length coded. PairFree writes every frame whole and opaque; the
 * app's converter writes only what changed in the later frames, which the format also allows.
 */
internal object HonorWallpaper {
    const val TYPE_PICTURE: Int = 23
    const val TYPE_ANIMATION: Int = 24

    /** More frames than this are cut off, so that a long GIF still fits the case. */
    const val MAX_FRAMES: Int = 60

    /** A finished file: its bytes, [extension] (`jpg` or `bin`) and the file [type] of the transfer. */
    class Made(val bytes: ByteArray, val extension: String, val type: Int)

    /** One frame of an animation: a colour number per pixel, the colours as `0xRRGGBB` (at most 256) and how long it shows. */
    class Frame(val indices: ByteArray, val colours: IntArray, val delayMs: Int)

    /** The file for [bytes] (a PNG, baseline JPEG or GIF) on a screen of [width] by [height], or null when the picture cannot be read. */
    fun make(bytes: ByteArray, width: Int, height: Int): Made? {
        if (width !in 16..1024 || height !in 16..1024) return null
        if (GifDecoder.isGif(bytes)) {
            val frames = mutableListOf<Frame>()
            GifDecoder.decode(bytes, MAX_FRAMES) { frames += quantize(fit(it.canvas, width, height), it.delayMs) } ?: return null
            return Made(pack(width, height, frames), "bin", TYPE_ANIMATION)
        }
        val picture = Raster.decode(bytes) ?: return null
        return Made(JpegEncoder.encode(Raster(width, height, fit(picture, width, height))), "jpg", TYPE_PICTURE)
    }

    /** The middle of [source] in the screen's proportions, scaled by averaging, over black. */
    fun fit(source: Raster, width: Int, height: Int): IntArray {
        var cropW = source.width
        var cropH = (source.width.toLong() * height / width).toInt()
        if (cropH > source.height) {
            cropH = source.height
            cropW = (source.height.toLong() * width / height).toInt()
        }
        cropW = cropW.coerceAtLeast(1)
        cropH = cropH.coerceAtLeast(1)
        val left = (source.width - cropW) / 2
        val top = (source.height - cropH) / 2
        val out = IntArray(width * height)
        for (y in 0 until height) {
            val y0 = top + (y.toLong() * cropH / height).toInt()
            val y1 = (top + (((y + 1).toLong() * cropH + height - 1) / height).toInt()).coerceAtLeast(y0 + 1).coerceAtMost(source.height)
            for (x in 0 until width) {
                val x0 = left + (x.toLong() * cropW / width).toInt()
                val x1 = (left + (((x + 1).toLong() * cropW + width - 1) / width).toInt()).coerceAtLeast(x0 + 1).coerceAtMost(source.width)
                var r = 0L
                var g = 0L
                var b = 0L
                var n = 0
                for (sy in y0 until y1) for (sx in x0 until x1) {
                    val p = source.argb[sy * source.width + sx]
                    val a = p ushr 24
                    r += ((p shr 16) and 0xFF) * a / 255
                    g += ((p shr 8) and 0xFF) * a / 255
                    b += (p and 0xFF) * a / 255
                    n++
                }
                out[y * width + x] = (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
            }
        }
        return out
    }

    /** Colours (with how often each occurs) that will share one palette entry, and how much splitting them is worth. */
    private class Box(val colours: List<Pair<Int, Int>>) {
        val total: Int = colours.sumOf { it.second }
        private val spreads = listOf(16, 8, 0).map { shift -> shift to colours.maxOf { (it.first shr shift) and 0xFF } - colours.minOf { (it.first shr shift) and 0xFF } }
        val widest: Int = spreads.maxBy { it.second }.first
        val worth: Long = if (colours.size > 1) spreads.maxOf { it.second }.toLong() * total else -1

        /** The two halves along the widest channel, each with about as many pixels. */
        fun split(): Pair<Box, Box> {
            val sorted = colours.sortedBy { (it.first shr widest) and 0xFF }
            var seen = 0
            var cut = 0
            while (cut < sorted.size - 1 && seen < total / 2) seen += sorted[cut++].second
            val at = cut.coerceAtLeast(1)
            return Box(sorted.subList(0, at)) to Box(sorted.subList(at, sorted.size))
        }
    }

    /** At most 256 colours for [pixels]: all of them when there are few enough, else chosen by median cut over how often each occurs. */
    fun quantize(pixels: IntArray, delayMs: Int): Frame {
        val counts = HashMap<Int, Int>()
        for (p in pixels) {
            val c = p and 0xFFFFFF
            counts[c] = (counts[c] ?: 0) + 1
        }
        val all = counts.entries.map { it.key to it.value }
        val boxes = if (all.size <= 256) all.mapTo(mutableListOf()) { Box(listOf(it)) } else mutableListOf(Box(all))
        while (boxes.size < 256) {
            var best = -1
            for (i in boxes.indices) if (boxes[i].worth >= 0 && (best < 0 || boxes[i].worth > boxes[best].worth)) best = i
            if (best < 0) break
            val (low, high) = boxes[best].split()
            boxes[best] = low
            boxes.add(high)
        }
        val number = HashMap<Int, Int>()
        val colours = IntArray(boxes.size) { i ->
            val box = boxes[i]
            var r = 0L
            var g = 0L
            var b = 0L
            var n = 0L
            for ((c, count) in box.colours) {
                number[c] = i
                r += ((c shr 16) and 0xFF).toLong() * count
                g += ((c shr 8) and 0xFF).toLong() * count
                b += (c and 0xFF).toLong() * count
                n += count
            }
            ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
        }
        return Frame(ByteArray(pixels.size) { number.getValue(pixels[it] and 0xFFFFFF).toByte() }, colours, delayMs)
    }

    /**
     * One row, run-length coded as `Rle_Encode` does it: three or more equal numbers as `80 + count`, number; other numbers as `count`, numbers. A literal run
     * ends one number into the next run of three, as the app's counter does.
     */
    fun rle(row: ByteArray, from: Int, length: Int): ByteArray {
        val out = ByteArray(length * 2 + 2)
        var size = 0
        var at = from
        val end = from + length
        while (at < end) {
            val left = end - at
            val value = row[at]
            if (left >= 3 && row[at + 1] == value && row[at + 2] == value) {
                var count = 3
                while (count < minOf(left, 127) && row[at + count] == value) count++
                out[size++] = (0x80 or count).toByte()
                out[size++] = value
                at += count
            } else {
                var count = 0
                var previous = value
                var same = 0
                while (count < minOf(left, 127)) {
                    val next = row[at + count]
                    if (next == previous) {
                        same++
                        if (same == 3) {
                            count--
                            break
                        }
                    } else {
                        previous = next
                        same = 1
                    }
                    count++
                }
                out[size++] = count.toByte()
                row.copyInto(out, size, at, at + count)
                size += count
                at += count
            }
        }
        return out.copyOf(size)
    }

    /** The `.bin` of [frames], each [width] by [height]. */
    fun pack(width: Int, height: Int, frames: List<Frame>): ByteArray {
        require(frames.isNotEmpty() && frames.all { it.indices.size == width * height && it.colours.size <= 256 })
        val bodies = frames.map { frame ->
            val rows = List(height) { y -> rle(frame.indices, y * width, width) }
            val body = ByteArray(1024 + height * 4 + rows.sumOf { it.size })
            for (i in 0 until 256) {
                val c = frame.colours.getOrElse(i) { 0 }
                body[i * 4] = 0xFF.toByte()
                body[i * 4 + 1] = (c shr 16).toByte()
                body[i * 4 + 2] = (c shr 8).toByte()
                body[i * 4 + 3] = c.toByte()
            }
            var offset = height * 4
            rows.forEachIndexed { y, row ->
                little(body, 1024 + y * 4, offset or (row.size shl 21), 4)
                row.copyInto(body, 1024 + offset)
                offset += row.size
            }
            body
        }
        val table = 12 + 28 * frames.size
        val data = ByteArray(table + bodies.sumOf { it.size })
        "1.00".encodeToByteArray().copyInto(data)
        little(data, 4, width, 2)
        little(data, 6, height, 2)
        little(data, 8, frames.size, 2)
        little(data, 10, frames[0].delayMs.coerceIn(0, 0xFFFF), 2)
        var offset = table
        bodies.forEachIndexed { i, body ->
            val at = 12 + 28 * i
            little(data, at + 4, width, 2)
            little(data, at + 6, height, 2)
            little(data, at + 8, i + 1, 2)
            little(data, at + 10, i + 1, 2)
            little(data, at + 12, frames[i].delayMs.coerceIn(0, 0xFFFF), 2)
            little(data, at + 14, KEY_FRAME, 2)
            little(data, at + 16, offset, 4)
            little(data, at + 20, body.size, 4)
            little(data, at + 24, width * height, 4)
            body.copyInto(data, offset)
            offset += body.size
        }
        return packet(width, height, data)
    }

    /** `jl701n_gif_packet`: the 1,112 bytes of header before the pictures' data. */
    private fun packet(width: Int, height: Int, data: ByteArray): ByteArray {
        val out = ByteArray(HEADER + data.size)
        "RU41".encodeToByteArray().copyInto(out)
        little(out, 0x04, 0x00010410, 4)
        little(out, 0x08, 1, 4)
        little(out, 0x14, 0x18, 4)
        little(out, 0x18, 0x38, 4)
        little(out, 0x1c, 1, 2)
        out[0x1e] = 'T'.code.toByte()
        little(out, 0x28, 0x44, 4)
        little(out, 0x2c, 1, 2)
        out[0x2e] = 'P'.code.toByte()
        little(out, 0x38, 0x00000100, 4)
        little(out, 0x3c, 0x58, 4)
        little(out, 0x40, 0x400, 4)
        little(out, 0x46, crc(data, 0, data.size), 2)
        little(out, 0x48, 0x18010000, 4)
        little(out, 0x4c, width, 2)
        little(out, 0x4e, height, 2)
        little(out, 0x50, data.size, 4)
        little(out, 0x54, HEADER, 4)
        little(out, 0x44, crc(out, 0x46, 18), 2)
        data.copyInto(out, HEADER)
        return out
    }

    private fun little(into: ByteArray, at: Int, value: Int, bytes: Int) {
        for (i in 0 until bytes) into[at + i] = (value shr (8 * i)).toByte()
    }

    /** CRC-16/XMODEM. */
    private fun crc(bytes: ByteArray, from: Int, length: Int): Int {
        var c = 0
        for (i in from until from + length) {
            c = c xor ((bytes[i].toInt() and 0xFF) shl 8)
            repeat(8) { c = if (c and 0x8000 != 0) ((c shl 1) xor 0x1021) and 0xFFFF else (c shl 1) and 0xFFFF }
        }
        return c
    }

    private const val HEADER = 0x458

    /** A frame's flags: whole (bit 0) and run-length coded (bit 3). */
    private const val KEY_FRAME = 9
}
