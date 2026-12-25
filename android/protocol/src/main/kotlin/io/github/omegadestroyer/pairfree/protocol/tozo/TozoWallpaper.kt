package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.image.Raster

/**
 * The picture the smart charging case's screen takes as a wallpaper, made as TOZO's app makes it (docs/tozo/PROTOCOL.md section 11; the app's `Example.rotateBitmap`,
 * `createRGB565Bitmap` and `UtilsKt.bitmapToRawByteArray`): the picture is 320 x 172 pixels (the app's `home_box_paper_size`), turned a quarter clockwise, written
 * as RGB565 (a pixel with alpha under 90 is black; blue in the low five bits, then green, then red; two bytes, low byte first) and flipped top to bottom, which
 * gives 172 columns and 320 rows. The app crops the user's picture to this shape in its own cropping screen; PairFree crops the middle and scales it.
 */
public object TozoWallpaper {
    public const val WIDTH: Int = 320
    public const val HEIGHT: Int = 172

    /** The bytes of the finished picture: 172 x 320 pixels of two bytes. */
    public const val SIZE: Int = WIDTH * HEIGHT * 2

    /** The bytes of picture the app puts in each message: its limit of 170 bytes less the two numbers that lead them (`setCBPicture`'s 2 + 2). */
    public const val CHUNK: Int = 166

    /** How many messages the finished picture takes. */
    public const val CHUNKS: Int = (SIZE + CHUNK - 1) / CHUNK

    /** The picture cut from the middle of [source] to the case's proportions and scaled to 320 x 172, as `0xAARRGGBB` pixels. */
    public fun fit(source: Raster): IntArray {
        // the largest 320:172 window in the middle of the picture
        var cropW = source.width
        var cropH = source.width * HEIGHT / WIDTH
        if (cropH > source.height) {
            cropH = source.height
            cropW = source.height * WIDTH / HEIGHT
        }
        cropW = cropW.coerceAtLeast(1)
        cropH = cropH.coerceAtLeast(1)
        val left = (source.width - cropW) / 2
        val top = (source.height - cropH) / 2
        val out = IntArray(WIDTH * HEIGHT)
        for (y in 0 until HEIGHT) {
            val y0 = top + y * cropH / HEIGHT
            val y1 = (top + ((y + 1) * cropH + HEIGHT - 1) / HEIGHT).coerceAtLeast(y0 + 1).coerceAtMost(source.height)
            for (x in 0 until WIDTH) {
                val x0 = left + x * cropW / WIDTH
                val x1 = (left + ((x + 1) * cropW + WIDTH - 1) / WIDTH).coerceAtLeast(x0 + 1).coerceAtMost(source.width)
                // the average of the source pixels the output pixel covers (alpha weighted by plain averaging, as one pixel is made of them)
                var a = 0
                var r = 0
                var g = 0
                var b = 0
                var n = 0
                for (sy in y0 until y1) for (sx in x0 until x1) {
                    val p = source.argb[sy * source.width + sx]
                    a += p ushr 24
                    r += (p shr 16) and 0xFF
                    g += (p shr 8) and 0xFF
                    b += p and 0xFF
                    n++
                }
                out[y * WIDTH + x] = ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        return out
    }

    /** One pixel as the app's `createRGB565Bitmap` makes it. */
    private fun rgb565(p: Int): Int {
        if ((p ushr 24) < 90) return 0
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        return ((b and 248) shr 3) or ((r and 248) shl 8) or ((g and 0xFC) shl 3)
    }

    /** The bytes the case takes for [source]: [fit] turned, written as RGB565 and flipped; [SIZE] of them. */
    public fun encode(source: Raster): ByteArray {
        val fitted = fit(source)
        val out = ByteArray(SIZE)
        // after the quarter turn clockwise and the flip, the pixel at row r, column c comes from x = 319 - r, y = 171 - c of the 320 x 172 picture
        for (r in 0 until WIDTH) for (c in 0 until HEIGHT) {
            val v = rgb565(fitted[(HEIGHT - 1 - c) * WIDTH + (WIDTH - 1 - r)])
            val at = (r * HEIGHT + c) * 2
            out[at] = v.toByte()
            out[at + 1] = (v shr 8).toByte()
        }
        return out
    }

    /** The payload of message [index] (from 0) of [data]: its number and the count as two bytes each, low byte first, and up to [CHUNK] bytes of the picture. */
    public fun chunk(data: ByteArray, index: Int): ByteArray {
        val from = index * CHUNK
        val to = minOf(data.size, from + CHUNK)
        val total = (data.size + CHUNK - 1) / CHUNK
        val out = ByteArray(4 + to - from)
        out[0] = index.toByte()
        out[1] = (index shr 8).toByte()
        out[2] = total.toByte()
        out[3] = (total shr 8).toByte()
        data.copyInto(out, 4, from, to)
        return out
    }
}
