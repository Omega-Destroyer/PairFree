package io.github.omegadestroyer.pairfree.protocol.honor

import io.github.omegadestroyer.pairfree.protocol.PickedFiles
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.image.GifDecoder
import io.github.omegadestroyer.pairfree.protocol.image.JpegEncoder
import io.github.omegadestroyer.pairfree.protocol.image.Raster
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.Deflater
import kotlin.math.abs

/** The CuBuds case's wallpapers (docs/honor/PROTOCOL.md section 5). */
class HonorWallpaperTest {
    private fun b(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private val rows = listOf(
        "000012333", "111111111", "012301230", "011222233", "220001111",
    )

    private val colours = intArrayOf(0xFF0000, 0x00FF00, 0x0000FF, 0x0A141E)

    private val indices = rows.joinToString("").map { (it - '0').toByte() }.toByteArray()

    /**
     * The same 9 x 5 picture as a GIF was given to the app's `jl701n_gif_to_bin` in an emulator (our own picture; 2,237 bytes came out); this is their SHA-256.
     * The header's two CRCs, the frame table, the palette, the row table and the run lengths are all in it.
     */
    @Test fun aStillFrameIsPackedByteForByteAsTheAppsConverterDoes() {
        val made = HonorWallpaper.pack(9, 5, listOf(HonorWallpaper.Frame(indices, colours, 0)))
        assertEquals(2237, made.size)
        assertEquals("f0867db8969a1eeced1db13d4661694f0acb70392efd98bf53d1a07b6757742b", sha(made))
    }

    @Test fun aLiteralRunEndsOneIntoTheNextRunAsTheAppsCounterDoes() {
        assertArrayEquals(b(0x84, 0, 3, 1, 2, 3, 2, 3, 3), HonorWallpaper.rle(indices, 0, 9))
        assertArrayEquals(b(0x89, 1), HonorWallpaper.rle(indices, 9, 9))
        val long = ByteArray(200) { 7 }
        assertArrayEquals(b(0xff, 7, 0xc9, 7), HonorWallpaper.rle(long, 0, 200))
    }

    private fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        for (shift in 24 downTo 0 step 8) out.write(data.size shr shift)
        out.write(type.encodeToByteArray())
        out.write(data)
        out.write(ByteArray(4))
    }

    private fun png(width: Int, height: Int, rgb: (Int, Int) -> Int): ByteArray {
        val lines = ByteArrayOutputStream()
        for (y in 0 until height) {
            lines.write(0)
            for (x in 0 until width) rgb(x, y).let { lines.write(it shr 16); lines.write(it shr 8); lines.write(it) }
        }
        val deflater = Deflater()
        deflater.setInput(lines.toByteArray())
        deflater.finish()
        val packed = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (!deflater.finished()) packed.write(buffer, 0, deflater.deflate(buffer))
        val out = ByteArrayOutputStream()
        out.write(b(0x89, 'P'.code, 'N'.code, 'G'.code, 13, 10, 26, 10))
        chunk(out, "IHDR", b(0, 0, width shr 8, width, 0, 0, height shr 8, height, 8, 2, 0, 0, 0))
        chunk(out, "IDAT", packed.toByteArray())
        chunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    /** A GIF of 4-colour frames: each pixel is written as its own code after a clear code, so the codes stay 3 bits long. */
    private fun gif(width: Int, height: Int, frames: List<IntArray>, interlaced: Boolean = false, disposal: Int = 1, clear: Int = -1): ByteArray {
        val out = ByteArrayOutputStream()
        fun word(v: Int) { out.write(v); out.write(v shr 8) }
        out.write("GIF89a".encodeToByteArray())
        word(width)
        word(height)
        out.write(b(0x81, 0, 0))
        for (c in colours) out.write(b(c shr 16, c shr 8, c))
        frames.forEachIndexed { n, pixels ->
            out.write(b(0x21, 0xF9, 4, (disposal shl 2) or if (clear >= 0) 1 else 0))
            word(5 * (n + 1))
            out.write(b(maxOf(clear, 0), 0, 0x2C))
            word(0); word(0); word(width); word(height)
            out.write(if (interlaced) 0x40 else 0)
            out.write(2)
            var bits = 0
            var held = 0
            val data = ByteArrayOutputStream()
            fun code(c: Int) {
                bits = bits or (c shl held)
                held += 3
                while (held >= 8) { data.write(bits); bits = bits shr 8; held -= 8 }
            }
            for (p in pixels) { code(4); code(p) }
            code(5)
            if (held > 0) data.write(bits)
            val all = data.toByteArray()
            all.toList().chunked(255).forEach { out.write(it.size); out.write(it.toByteArray()) }
            out.write(0)
        }
        out.write(0x3B)
        return out.toByteArray()
    }

    private fun frames(bytes: ByteArray): List<GifDecoder.Frame> {
        val out = mutableListOf<GifDecoder.Frame>()
        GifDecoder.decode(bytes, 100) { out += it }
        return out
    }

    private fun argb(colour: Int) = 0xFF000000.toInt() or colours[colour]

    @Test fun aGifsFramesAreReadWithTheirDelaysAndTransparency() {
        val first = IntArray(16) { it % 4 }
        val second = IntArray(16) { if (it < 8) 3 else 2 }
        val read = frames(gif(4, 4, listOf(first, second), clear = 3))
        assertEquals(listOf(50, 100), read.map { it.delayMs })
        assertEquals(argb(1), read[0].canvas.argb[1])
        assertEquals(0, read[0].canvas.argb[3], "a clear pixel leaves what was there")
        assertEquals(argb(2), read[1].canvas.argb[2], "the first frame shows through")
        assertEquals(argb(2), read[1].canvas.argb[15])
        assertNull(GifDecoder.decode(b(1, 2, 3), 10) {})
        assertNull(GifDecoder.decode(gif(4, 4, listOf(first)).copyOf(20), 10) {})
    }

    @Test fun interlacedRowsAreSorted() {
        // the passes of an 8 row picture are rows 0, 4, 2, 6, 1, 3, 5, 7
        val order = intArrayOf(0, 4, 2, 6, 1, 3, 5, 7)
        val pixels = IntArray(8) { order[it] % 4 }
        val read = frames(gif(1, 8, listOf(pixels), interlaced = true)).single()
        for (y in 0 until 8) assertEquals(argb(y % 4), read.canvas.argb[y], "row $y")
    }

    @Test fun anAnimationBecomesOneFrameEach() {
        val made = requireNotNull(HonorWallpaper.make(gif(32, 32, listOf(IntArray(1024) { 0 }, IntArray(1024) { 1 })), 240, 296))
        assertEquals("bin", made.extension)
        assertEquals(HonorWallpaper.TYPE_ANIMATION, made.type)
        assertEquals("RU41", made.bytes.copyOfRange(0, 4).decodeToString())
        val data = 0x458
        assertEquals("1.00", made.bytes.copyOfRange(data, data + 4).decodeToString())
        fun word(at: Int) = (made.bytes[data + at].toInt() and 0xFF) or ((made.bytes[data + at + 1].toInt() and 0xFF) shl 8)
        assertEquals(listOf(240, 296, 2, 50), listOf(word(4), word(6), word(8), word(10)))
        assertEquals(100, word(12 + 28 + 12), "the second frame's delay")
    }

    @Test fun manyColoursAreCutTo256() {
        val pixels = IntArray(64 * 64) { 0xFF000000.toInt() or ((it % 64) * 4 shl 16) or ((it / 64) * 4 shl 8) }
        val frame = HonorWallpaper.quantize(pixels, 0)
        assertEquals(256, frame.colours.size)
        for (i in pixels.indices) {
            val c = frame.colours[frame.indices[i].toInt() and 0xFF]
            assertTrue(abs(((c shr 16) and 0xFF) - ((pixels[i] shr 16) and 0xFF)) <= 16)
            assertTrue(abs(((c shr 8) and 0xFF) - ((pixels[i] shr 8) and 0xFF)) <= 16)
        }
    }

    @Test fun theJpegReadsBackClose() {
        val picture = Raster(41, 27, IntArray(41 * 27) { 0xFF000000.toInt() or ((it % 41) * 6 shl 16) or ((it / 41) * 9 shl 8) or 90 })
        val bytes = JpegEncoder.encode(picture)
        val read = requireNotNull(Raster.decode(bytes))
        assertEquals(41 to 27, read.width to read.height)
        var error = 0L
        for (i in picture.argb.indices) for (shift in listOf(16, 8, 0)) error += abs(((read.argb[i] shr shift) and 0xFF) - ((picture.argb[i] shr shift) and 0xFF))
        assertTrue(error / (picture.argb.size * 3.0) < 3.0, "mean error ${error / (picture.argb.size * 3.0)}")
    }

    private fun message(op: Int, vararg fields: Pair<Int, ByteArray>): HonorMessage =
        HonorMessage(op, fields.fold(byteArrayOf()) { bytes, (tag, value) -> bytes + tlv(tag, value) })

    private fun HonorTalk.receive(message: HonorMessage) = feed(message.bytes())

    private fun rows(talk: HonorTalk): Map<String, Setting> = talk.groups.flatMap { it.settings }.associateBy { it.key }

    private fun case(): HonorTalk {
        val talk = HonorTalk(requireNotNull(HonorModels.fromName("HONOR CHOICE CuBuds")))
        talk.receive(message(HonorCommand.CASE_INFO, 2 to b(0, 240), 3 to b(1, 40)))
        val entry = tlv(5, 1) + tlv(6, "a.jpg".encodeToByteArray())
        talk.receive(message(HonorCommand.CASE_WALLPAPER_READ, 1 to b(5), 2 to "a.jpg".encodeToByteArray(), 3 to tlv(4, entry)))
        return talk
    }

    private fun add(talk: HonorTalk): HonorMessage {
        val picture = png(48, 48) { x, _ -> if (x < 24) 0xFF0000 else 0x0000FF }
        return talk.change(SettingChange.Choice("hn_case_picture", PickedFiles.hold("p.png", picture)))!!.single()
    }

    private fun name(set: HonorMessage) = set.fields()!!.first { it.tag == 2 }.value.decodeToString()

    private fun entry(index: Int, name: String) = tlv(0x85, tlv(6, index) + tlv(7, name.encodeToByteArray()))

    @Test fun aNewPictureIsListedFirstAndSentOnceTheCaseHasTakenTheList() {
        val talk = case()
        assertEquals("png;*.jpg;*.jpeg;*.gif", (rows(talk).getValue("hn_case_picture") as Setting.Pick).extension)
        val set = add(talk)
        assertEquals(HonorCommand.CASE_WALLPAPER_SET, set.op)
        val name = name(set)
        assertTrue(name.endsWith(".jpg"))
        assertArrayEquals(tlv(1, 2) + tlv(2, name.encodeToByteArray()) + tlv(0x84, entry(0, name) + entry(1, "a.jpg")), set.payload)
        assertTrue(talk.allowed(set))
        val info = talk.receive(message(HonorCommand.CASE_WALLPAPER_SET, 3 to b(1), 127 to int32(100000))).now.single()
        val sent = info.copyOfRange(0, info.size)
        talk.receive(message(HonorCommand.FILE_INFO, 4 to b(9), 127 to int32(100000)))
        talk.receive(message(HonorCommand.FILE_CONSULT, 1 to b(9), 2 to "1".encodeToByteArray(), 3 to b(0, 10), 5 to b(4, 0)))
        // the announced size is the JPEG's own, and its type 23
        val announced = sent.copyOfRange(6, sent.size - 2)
        assertArrayEquals(tlv(3, 23), announced.copyOfRange(announced.size - 3, announced.size))
        val size = announced.copyOfRange(announced.size - 7, announced.size - 3).fold(0) { n, x -> n * 256 + (x.toInt() and 0xFF) }
        val data = talk.receive(message(HonorCommand.FILE_DATA_REQUEST, 1 to b(9), 2 to int32(0), 3 to int32(size))).now
        val file = data.flatMap { it.copyOfRange(12, it.size - 2).toList() }.toByteArray()
        assertEquals(size, file.size)
        val read = requireNotNull(Raster.decode(file))
        assertEquals(240 to 296, read.width to read.height)
        talk.receive(message(HonorCommand.FILE_VERIFY, 1 to b(9), 2 to b(3)))
        val done = talk.receive(message(HonorCommand.FILE_CONFIRM, 1 to b(9), 2 to b(1))).now
        assertEquals(3, done.size, "the confirmation, then the wallpapers and the case read again")
        assertEquals("hn_up_done", (rows(talk).getValue("hn_case_status") as Setting.Information).value)
    }

    @Test fun aListTheCaseRefusesSendsNothing() {
        val talk = case()
        add(talk)
        assertTrue(talk.receive(message(HonorCommand.CASE_WALLPAPER_SET, 127 to int32(100001))).now.isEmpty())
        assertEquals("hn_up_failed", (rows(talk).getValue("hn_case_status") as Setting.Information).value)
        assertEquals(listOf("a.jpg"), (rows(talk).getValue("hn_case_wallpaper") as Setting.Choice).options)
    }

    @Test fun aPictureThatDoesNotArriveIsTakenOutOfTheListAgain() {
        val talk = case()
        add(talk)
        talk.receive(message(HonorCommand.CASE_WALLPAPER_SET, 127 to int32(100000)))
        talk.receive(message(HonorCommand.FILE_INFO, 4 to b(9), 127 to int32(100000)))
        val after = talk.receive(message(HonorCommand.FILE_INTERRUPT, 1 to b(9), 127 to int32(100009))).now
        val restore = HonorMessage(HonorCommand.CASE_WALLPAPER_SET, tlv(1, 1) + tlv(2, "a.jpg".encodeToByteArray()) + tlv(0x84, entry(1, "a.jpg")))
        assertArrayEquals(restore.bytes(), after.first())
    }

    @Test fun aWallpaperIsRemovedByWritingTheListWithoutIt() {
        val talk = case()
        val write = talk.change(SettingChange.Choice("hn_case_picture_remove", "a.jpg"))!!.single()
        assertArrayEquals(tlv(1, 0) + tlv(2) + tlv(4), write.payload)
        assertTrue(talk.allowed(write))
    }
}
