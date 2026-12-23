package io.github.omegadestroyer.pairfree.protocol.image

import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * A reader for baseline JPEG pictures (what a phone's camera and most pictures saved from the web are): one scan, 8 bits, grey or three components, any sampling,
 * restart intervals. Progressive, arithmetic-coded and CMYK files give null, and the camera's rotation tag is not applied.
 */
internal object JpegDecoder {
    private class Table(val maxCode: IntArray, val valPtr: IntArray, val minCode: IntArray, val values: IntArray)

    private class Component(val id: Int, val h: Int, val v: Int, val quant: Int) {
        var dcTable = 0
        var acTable = 0
        lateinit var plane: IntArray
        var planeWidth = 0
        var planeHeight = 0
        var pred = 0
    }

    private val ZIGZAG = intArrayOf(
        0, 1, 8, 16, 9, 2, 3, 10, 17, 24, 32, 25, 18, 11, 4, 5, 12, 19, 26, 33, 40, 48, 41, 34, 27, 20, 13, 6, 7, 14, 21, 28,
        35, 42, 49, 56, 57, 50, 43, 36, 29, 22, 15, 23, 30, 37, 44, 51, 58, 59, 52, 45, 38, 31, 39, 46, 53, 60, 61, 54, 47, 55, 62, 63,
    )

    private val COS = Array(8) { x -> FloatArray(8) { u -> ((if (u == 0) 1.0 / sqrt(2.0) else 1.0) * cos((2 * x + 1) * u * PI / 16.0) / 2.0).toFloat() } }

    private fun table(counts: IntArray, values: IntArray): Table {
        val maxCode = IntArray(18) { -1 }
        val valPtr = IntArray(17)
        val minCode = IntArray(17)
        var code = 0
        var k = 0
        for (len in 1..16) {
            valPtr[len] = k
            minCode[len] = code
            code += counts[len - 1]
            k += counts[len - 1]
            maxCode[len] = if (counts[len - 1] > 0) code - 1 else -1
            code = code shl 1
        }
        return Table(maxCode, valPtr, minCode, values)
    }

    private class Bits(val b: ByteArray, var pos: Int) {
        var buf = 0
        var cnt = 0
        var marker = 0

        fun bit(): Int {
            if (cnt == 0) {
                var v = 0
                if (marker == 0 && pos < b.size) {
                    v = b[pos++].toInt() and 0xFF
                    if (v == 0xFF) {
                        var next = if (pos < b.size) b[pos].toInt() and 0xFF else 0xD9
                        if (next == 0) {
                            pos++
                        } else {
                            while (next == 0xFF && pos + 1 < b.size) {
                                pos++
                                next = b[pos].toInt() and 0xFF
                            }
                            marker = next
                            v = 0
                        }
                    }
                }
                buf = v
                cnt = 8
            }
            cnt--
            return (buf shr cnt) and 1
        }

        fun receive(n: Int): Int {
            var v = 0
            repeat(n) { v = (v shl 1) or bit() }
            return v
        }

        fun extend(v: Int, n: Int): Int = if (n == 0) 0 else if (v < (1 shl (n - 1))) v - (1 shl n) + 1 else v

        fun decode(t: Table): Int {
            var code = 0
            for (len in 1..16) {
                code = (code shl 1) or bit()
                if (t.maxCode[len] >= 0 && code <= t.maxCode[len] && code >= t.minCode[len]) return t.values[t.valPtr[len] + code - t.minCode[len]]
            }
            throw IllegalArgumentException("a code the table does not hold")
        }

        /** Restart: drop the bits left, pass the marker. */
        fun restart() {
            cnt = 0
            if (marker in 0xD0..0xD7) {
                pos++
                marker = 0
            } else {
                // scan forward to the next restart marker
                while (pos + 1 < b.size && !(b[pos].toInt() and 0xFF == 0xFF && (b[pos + 1].toInt() and 0xFF) in 0xD0..0xD7)) pos++
                pos += 2
                marker = 0
            }
        }
    }

    fun decode(b: ByteArray): Raster? {
        var pos = 2
        val quant = Array(4) { IntArray(64) }
        val dcTables = arrayOfNulls<Table>(4)
        val acTables = arrayOfNulls<Table>(4)
        var comps = listOf<Component>()
        var width = 0
        var height = 0
        var restartInterval = 0
        fun u16(i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
        var scanStart = -1
        while (pos + 4 <= b.size && scanStart < 0) {
            if ((b[pos].toInt() and 0xFF) != 0xFF) {
                pos++
                continue
            }
            val m = b[pos + 1].toInt() and 0xFF
            if (m == 0xFF) {
                pos++
                continue
            }
            if (m == 0xD8 || m in 0xD0..0xD7 || m == 0x01) {
                pos += 2
                continue
            }
            if (m == 0xD9) return null
            val len = u16(pos + 2)
            val body = pos + 4
            val end = pos + 2 + len
            if (len < 2 || end > b.size) return null
            when (m) {
                0xDB -> {
                    var p = body
                    while (p < end) {
                        val pq = (b[p].toInt() and 0xFF) shr 4
                        val tq = b[p].toInt() and 0x0F
                        p++
                        if (tq > 3) return null
                        for (i in 0 until 64) {
                            quant[tq][ZIGZAG[i]] = if (pq == 0) b[p++].toInt() and 0xFF else u16(p).also { p += 2 }
                        }
                    }
                }
                0xC4 -> {
                    var p = body
                    while (p < end) {
                        val tc = (b[p].toInt() and 0xFF) shr 4
                        val th = b[p].toInt() and 0x0F
                        p++
                        val counts = IntArray(16) { b[p + it].toInt() and 0xFF }
                        p += 16
                        val total = counts.sum()
                        val values = IntArray(total) { b[p + it].toInt() and 0xFF }
                        p += total
                        if (th > 3) return null
                        if (tc == 0) dcTables[th] = table(counts, values) else acTables[th] = table(counts, values)
                    }
                }
                0xC0, 0xC1 -> {
                    if ((b[body].toInt() and 0xFF) != 8) return null
                    height = u16(body + 1)
                    width = u16(body + 3)
                    val n = b[body + 5].toInt() and 0xFF
                    if (n != 1 && n != 3) return null
                    comps = List(n) {
                        val q = body + 6 + it * 3
                        val hv = b[q + 1].toInt() and 0xFF
                        Component(b[q].toInt() and 0xFF, hv shr 4, hv and 0x0F, b[q + 2].toInt() and 0xFF)
                    }
                    if (comps.any { it.h !in 1..4 || it.v !in 1..4 || it.quant > 3 }) return null
                }
                0xC2, 0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF -> return null
                0xDD -> restartInterval = u16(body)
                0xDA -> {
                    val n = b[body].toInt() and 0xFF
                    if (n != comps.size || comps.isEmpty()) return null
                    for (i in 0 until n) {
                        val id = b[body + 1 + i * 2].toInt() and 0xFF
                        val tables = b[body + 2 + i * 2].toInt() and 0xFF
                        val c = comps.firstOrNull { it.id == id } ?: return null
                        c.dcTable = tables shr 4
                        c.acTable = tables and 0x0F
                    }
                    scanStart = end
                }
            }
            pos = end
        }
        if (scanStart < 0 || width <= 0 || height <= 0 || width.toLong() * height > 40_000_000L) return null
        val hMax = comps.maxOf { it.h }
        val vMax = comps.maxOf { it.v }
        val mcuW = 8 * hMax
        val mcuH = 8 * vMax
        val mcusX = (width + mcuW - 1) / mcuW
        val mcusY = (height + mcuH - 1) / mcuH
        for (c in comps) {
            c.planeWidth = mcusX * c.h * 8
            c.planeHeight = mcusY * c.v * 8
            c.plane = IntArray(c.planeWidth * c.planeHeight)
        }
        val bits = Bits(b, scanStart)
        val block = IntArray(64)
        val tmp = FloatArray(64)
        var sinceRestart = 0
        for (my in 0 until mcusY) for (mx in 0 until mcusX) {
            if (restartInterval > 0 && sinceRestart == restartInterval) {
                bits.restart()
                for (c in comps) c.pred = 0
                sinceRestart = 0
            }
            sinceRestart++
            for (c in comps) {
                val dcT = dcTables[c.dcTable] ?: return null
                val acT = acTables[c.acTable] ?: return null
                val q = quant[c.quant]
                for (by in 0 until c.v) for (bx in 0 until c.h) {
                    block.fill(0)
                    val t = bits.decode(dcT)
                    c.pred += bits.extend(bits.receive(t), t)
                    block[0] = c.pred * q[0]
                    var k = 1
                    while (k < 64) {
                        val rs = bits.decode(acT)
                        val s = rs and 0x0F
                        val r = rs shr 4
                        if (s == 0) {
                            if (r == 15) {
                                k += 16
                                continue
                            }
                            break
                        }
                        k += r
                        if (k > 63) break
                        block[ZIGZAG[k]] = bits.extend(bits.receive(s), s) * q[ZIGZAG[k]]
                        k++
                    }
                    // the inverse transform: rows, then columns
                    for (y in 0 until 8) for (x in 0 until 8) {
                        var sum = 0f
                        for (u in 0 until 8) sum += COS[x][u] * block[y * 8 + u]
                        tmp[y * 8 + x] = sum
                    }
                    val ox = (mx * c.h + bx) * 8
                    val oy = (my * c.v + by) * 8
                    for (x in 0 until 8) for (y in 0 until 8) {
                        var sum = 0f
                        for (v in 0 until 8) sum += COS[y][v] * tmp[v * 8 + x]
                        c.plane[(oy + y) * c.planeWidth + ox + x] = (sum + 128f).let { if (it < 0f) 0 else if (it > 255f) 255 else (it + 0.5f).toInt().coerceAtMost(255) }
                    }
                }
            }
        }
        val argb = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            fun at(c: Component): Int = c.plane[(y * c.v / vMax) * c.planeWidth + (x * c.h / hMax)]
            if (comps.size == 1) {
                val g = at(comps[0])
                argb[y * width + x] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
            } else {
                val yy = at(comps[0]).toFloat()
                val cb = at(comps[1]) - 128f
                val cr = at(comps[2]) - 128f
                val r = (yy + 1.402f * cr).toInt().coerceIn(0, 255)
                val g = (yy - 0.344136f * cb - 0.714136f * cr).toInt().coerceIn(0, 255)
                val bl = (yy + 1.772f * cb).toInt().coerceIn(0, 255)
                argb[y * width + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
            }
        }
        return Raster(width, height, argb)
    }
}
