package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.PickedFiles
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.image.Raster
import kotlin.math.abs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The pictures TOZO's case wallpaper is made from: the readers of PNG and JPEG on files made by another program, and the bytes the case takes (docs/tozo/PROTOCOL.md section 11). */
class TozoWallpaperTest {
    private val PNG_RGB = hex(
        "89504e470d0a1a0a0000000d4948445200000020000000100802000000f862ea0e0000003949444154789c63bc2327c7400a705a4592720626061a03" +
        "a6510b0881d1202208589c18f63190024e883891a47e340e0882d1202208681e4400a8440444ac30329a0000000049454e44ae426082"
    )
    private val PNG_RGBA = hex(
        "89504e470d0a1a0a0000000d494844520000002000000010080600000077007d590000003f49444154789c63bc2327f79f8102a0f2f0112325fa9918" +
        "0618308d3a8061340a467a14b03831eca3c88067779dfe0fe910601a7500c368140c3018f0280000ad150825d01094330000000049454e44ae426082"
    )
    private val PNG_PAL = hex(
        "89504e470d0a1a0a0000000d49484452000000200000001002030000000a6e95ca0000000c504c5445e6dc1e1ec81edc1e1e1e1edc13b5820a000000" +
        "1d49444154789c635cc5c0c0b09a81818189010ac86330fe0711949b03000c22027478026d420000000049454e44ae426082"
    )
    private val PNG_GRAY = hex(
        "89504e470d0a1a0a0000000d4948445200000020000000100800000000526b22850000002049444154789c630c674005da687c26060260782860b98b" +
        "2650447f370c0605007f3501f3c008ad260000000049454e44ae426082"
    )
    private val PNG_INTERLACED = hex(
        "89504e470d0a1a0a0000000d4948445200000020000000100802000001f862ea0e0000003949444154789c63bc2327c7400a705a4592720626061a03" +
        "a6510b0881d1202208589c18f63190024e883891a47e340e0882d1202208681e4400a8440444ac30329a0000000049454e44ae426082"
    )
    private val PNG_BIG = hex(
        "89504e470d0a1a0a0000000d49484452000000780000005008020000005df926de000000874944415478daedd0310d00201000b1e3c1bf662cb0b035" +
        "a982ae6a1a7e3bed29be132d5a34a2458b162d5a34a2458b162d5a34a2458bb6205a34a2458bb6205a34a2458b16215a34a2458b46b468448b168d68" +
        "d188162d1ad1a2112d5a34a245235ab468448b46b468d188168d68d1a2112d1ad1a245235a34a2458b46b468448b168d68d1bcb842154e17b06d191e" +
        "0000000049454e44ae426082"
    )
    private val JPG_420 = hex(
        "ffd8ffe000104a46494600010100000100010000ffdb0043000201010101010201010102020202020403020202020504040304060506060605060606" +
        "070908060709070606080b08090a0a0a0a0a06080b0c0b0a0c090a0a0affdb004301020202020202050303050a0706070a0a0a0a0a0a0a0a0a0a0a0a" +
        "0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0affc00011080010002003012200021101031101ffc400" +
        "1f0000010501010101010100000000000000000102030405060708090a0bffc400b5100002010303020403050504040000017d010203000411051221" +
        "31410613516107227114328191a1082342b1c11552d1f02433627282090a161718191a25262728292a3435363738393a434445464748494a53545556" +
        "5758595a636465666768696a737475767778797a838485868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6" +
        "c7c8c9cad2d3d4d5d6d7d8d9dae1e2e3e4e5e6e7e8e9eaf1f2f3f4f5f6f7f8f9faffc4001f0100030101010101010101010000000000000102030405" +
        "060708090a0bffc400b51100020102040403040705040400010277000102031104052131061241510761711322328108144291a1b1c109233352f015" +
        "6272d10a162434e125f11718191a262728292a35363738393a434445464748494a535455565758595a636465666768696a737475767778797a828384" +
        "85868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6c7c8c9cad2d3d4d5d6d7d8d9dae2e3e4e5e6e7e8e9ea" +
        "f2f3f4f5f6f7f8f9faffda000c03010002110311003f00f96e8af9ce8afdfbfe2467feaa0ffcb4ff00ef93fa83fe271ffea47ff973ff00dee7e9c515" +
        "fa39457f89ff00f112bfea17ff0027ff00ed0ff3e7fe256bfea6ff00f96fff00ddcfffd9"
    )
    private val JPG_444 = hex(
        "ffd8ffe000104a46494600010100000100010000ffdb0043000201010101010201010102020202020403020202020504040304060506060605060606" +
        "070908060709070606080b08090a0a0a0a0a06080b0c0b0a0c090a0a0affdb004301020202020202050303050a0706070a0a0a0a0a0a0a0a0a0a0a0a" +
        "0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0affc00011080010002003011100021101031101ffc400" +
        "1f0000010501010101010100000000000000000102030405060708090a0bffc400b5100002010303020403050504040000017d010203000411051221" +
        "31410613516107227114328191a1082342b1c11552d1f02433627282090a161718191a25262728292a3435363738393a434445464748494a53545556" +
        "5758595a636465666768696a737475767778797a838485868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6" +
        "c7c8c9cad2d3d4d5d6d7d8d9dae1e2e3e4e5e6e7e8e9eaf1f2f3f4f5f6f7f8f9faffc4001f0100030101010101010101010000000000000102030405" +
        "060708090a0bffc400b51100020102040403040705040400010277000102031104052131061241510761711322328108144291a1b1c109233352f015" +
        "6272d10a162434e125f11718191a262728292a35363738393a434445464748494a535455565758595a636465666768696a737475767778797a828384" +
        "85868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6c7c8c9cad2d3d4d5d6d7d8d9dae2e3e4e5e6e7e8e9ea" +
        "f2f3f4f5f6f7f8f9faffda000c03010002110311003f00f96ebf9fcff5f02803eacafc7cff009670a00fcc7aff00a5c3fb802803fa54aff8ff003fa3" +
        "02803fffd9"
    )
    private val JPG_PROG = hex(
        "ffd8ffe000104a46494600010100000100010000ffdb0043000201010101010201010102020202020403020202020504040304060506060605060606" +
        "070908060709070606080b08090a0a0a0a0a06080b0c0b0a0c090a0a0affdb004301020202020202050303050a0706070a0a0a0a0a0a0a0a0a0a0a0a" +
        "0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0affc20011080010002003012200021101031101ffc400" +
        "160001010100000000000000000000000000000708ffc400160101010100000000000000000000000000080607ffda000c0301000210031000000196" +
        "a72bfd434e34704e7cffc40014100100000000000000000000000000000030ffda00080101000105020fffc400191100020301000000000000000000" +
        "000000001764a3e2e3ffda0008010301013f0171c1b398ad975ecfffc4001c11000103050000000000000000000000000016176365a1a3e1e3ffda00" +
        "08010201013f01632a18ba0a58afa3ffc40014100100000000000000000000000000000030ffda0008010100063f020fffc400141001000000000000" +
        "00000000000000000030ffda0008010100013f210fffda000c03010002000300000010000fffc40014110100000000000000000000000000000010ff" +
        "da0008010301013f102b7fffc40014110100000000000000000000000000000010ffda0008010201013f100cff00ffc4001410010000000000000000" +
        "0000000000000030ffda0008010100013f100fffd9"
    )
    private val JPG_RESTART = hex(
        "ffd8ffe000104a46494600010100000100010000ffdb0043000201010101010201010102020202020403020202020504040304060506060605060606" +
        "070908060709070606080b08090a0a0a0a0a06080b0c0b0a0c090a0a0affdb004301020202020202050303050a0706070a0a0a0a0a0a0a0a0a0a0a0a" +
        "0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0a0affc00011080010002003011100021101031101ffc400" +
        "1f0000010501010101010100000000000000000102030405060708090a0bffc400b5100002010303020403050504040000017d010203000411051221" +
        "31410613516107227114328191a1082342b1c11552d1f02433627282090a161718191a25262728292a3435363738393a434445464748494a53545556" +
        "5758595a636465666768696a737475767778797a838485868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6" +
        "c7c8c9cad2d3d4d5d6d7d8d9dae1e2e3e4e5e6e7e8e9eaf1f2f3f4f5f6f7f8f9faffc4001f0100030101010101010101010000000000000102030405" +
        "060708090a0bffc400b51100020102040403040705040400010277000102031104052131061241510761711322328108144291a1b1c109233352f015" +
        "6272d10a162434e125f11718191a262728292a35363738393a434445464748494a535455565758595a636465666768696a737475767778797a828384" +
        "85868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6c7c8c9cad2d3d4d5d6d7d8d9dae2e3e4e5e6e7e8e9ea" +
        "f2f3f4f5f6f7f8f9faffdd00040004ffda000c03010002110311003f00f96ebf9fcff5f02803eacafc7cff009670a00fffd0fccfaff5f0f830a00fe9" +
        "52bfe3fcfe8c0a00ffd9"
    )

    private companion object {
        fun hexOf(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun hex(s: String): ByteArray = hexOf(s)

    private fun read(bytes: ByteArray): Raster = Raster.decode(bytes) ?: throw AssertionError("the picture is not read")

    // the picture's four quarters: red, green over blue, yellow
    private val quarters = listOf(0xDC1E1E, 0x1EC81E, 0x1E1EDC, 0xE6DC1E)

    private fun close(expected: Int, actual: Int, tolerance: Int): Boolean =
        listOf(16, 8, 0).all { abs(((expected shr it) and 0xFF) - ((actual shr it) and 0xFF)) <= tolerance }

    private fun checkQuarters(r: Raster, tolerance: Int) {
        assertEquals(32, r.width)
        assertEquals(16, r.height)
        val at = listOf(4 to 3, 24 to 3, 4 to 12, 24 to 12)
        for ((i, p) in at.withIndex()) assertTrue(close(quarters[i], r.argb[p.second * 32 + p.first], tolerance), "quarter $i is ${r.argb[p.second * 32 + p.first].toString(16)}")
    }

    @Test
    fun anRgbPngIsReadExactly() = checkQuarters(read(PNG_RGB), 0)

    @Test
    fun aPngWithAlphaKeepsItsTransparentQuarter() {
        val r = read(PNG_RGBA)
        assertEquals(0, r.argb[3 * 32 + 24] ushr 24)
        assertEquals(255, r.argb[3 * 32 + 4] ushr 24)
    }

    @Test
    fun aPalettePngAndAGreyPngAreRead() {
        val p = read(PNG_PAL)
        assertEquals(32, p.width)
        assertTrue(close(quarters[1], p.argb[3 * 32 + 24], 0))
        val g = read(PNG_GRAY)
        assertEquals(16, g.height)
        assertEquals(g.argb[3 * 32 + 4] and 0xFF, (g.argb[3 * 32 + 4] shr 8) and 0xFF)
    }

    @Test
    fun aLargerPngWithCompressedBlocksIsReadExactly() {
        val r = read(PNG_BIG)
        assertEquals(120, r.width)
        assertEquals(80, r.height)
        assertEquals(0xFF000000.toInt(), r.argb[0])
        assertEquals((0xFF shl 24) or (238 shl 16) or (237 shl 8) or 140, r.argb[79 * 120 + 119])
        assertEquals((0xFF shl 24) or (114 shl 16) or (99 shl 8) or 180, r.argb[33 * 120 + 57])
    }

    @Test
    fun aBaselineJpegIsReadWithItsColoursNear() {
        checkQuarters(read(JPG_444), 6)
        checkQuarters(read(JPG_420), 10)
        checkQuarters(read(JPG_RESTART), 6)
    }

    @Test
    fun aProgressiveJpegAnInterlacedPngAndOtherFilesAreNotRead() {
        assertNull(Raster.decode(JPG_PROG))
        assertNull(Raster.decode(PNG_INTERLACED))
        assertNull(Raster.decode(ByteArray(100) { it.toByte() }))
        assertNull(Raster.decode(JPG_444.copyOf(40)))
    }

    private fun solid(w: Int, h: Int, argb: Int) = Raster(w, h, IntArray(w * h) { argb })

    @Test
    fun theEncodedPictureHasTheSizeTheAppSends() {
        assertEquals(110_080, TozoWallpaper.encode(solid(640, 344, 0xFF102030.toInt())).size)
        assertEquals(664, TozoWallpaper.CHUNKS)
    }

    @Test
    fun pixelsAreTurnedAQuarterThenWrittenAsRgb565AndFlipped() {
        // the 320 x 172 picture's top right pixel (x 319, y 0) lands in row 0... of the flipped, turned picture: row r = 319 - x, column c = 171 - y
        val pixels = IntArray(320 * 172) { 0xFF000000.toInt() }
        pixels[0 * 320 + 319] = 0xFFFF0000.toInt() // red: row 0, column 171
        pixels[171 * 320 + 319] = 0xFF0000FF.toInt() // blue: row 0, column 0
        pixels[0] = 0xFF00FF00.toInt() // green at x 0, y 0: row 319, column 171
        val out = TozoWallpaper.encode(Raster(320, 172, pixels))
        fun at(row: Int, col: Int) = (out[(row * 172 + col) * 2].toInt() and 0xFF) or ((out[(row * 172 + col) * 2 + 1].toInt() and 0xFF) shl 8)
        assertEquals(0x001F, at(0, 0))
        assertEquals(0xF800, at(0, 171))
        assertEquals(0x07E0, at(319, 171))
        assertEquals(0, at(100, 100))
    }

    @Test
    fun aMostlyClearPixelIsBlack() {
        val out = TozoWallpaper.encode(solid(320, 172, 0x59FFFFFF)) // alpha 89
        assertTrue(out.all { it == 0.toByte() })
        val clear = TozoWallpaper.encode(solid(320, 172, 0x5AFFFFFF)) // alpha 90 counts
        assertTrue(clear.all { it == 0xFF.toByte() })
    }

    @Test
    fun aPictureOfOtherShapeIsCroppedFromItsMiddle() {
        // a tall picture: the middle band is kept, so a red top and a blue bottom outside the band do not show
        val pixels = IntArray(100 * 200) { i ->
            val y = i / 100
            if (y < 50) 0xFFFF0000.toInt() else if (y >= 150) 0xFF0000FF.toInt() else 0xFF00FF00.toInt()
        }
        val fitted = TozoWallpaper.fit(Raster(100, 200, pixels))
        assertEquals(320 * 172, fitted.size)
        assertTrue(fitted.all { it == 0xFF00FF00.toInt() })
    }

    @Test
    fun theMessagesCarryTheirNumberAndTheCountLowByteFirst() {
        val data = ByteArray(TozoWallpaper.SIZE) { it.toByte() }
        val first = TozoWallpaper.chunk(data, 0)
        assertEquals(4 + 166, first.size)
        assertEquals(listOf(0, 0, 0x98, 0x02), first.take(4).map { it.toInt() and 0xFF })
        val last = TozoWallpaper.chunk(data, 663)
        assertEquals(listOf(0x97, 0x02, 0x98, 0x02), last.take(4).map { it.toInt() and 0xFF })
        assertEquals(4 + (TozoWallpaper.SIZE - 663 * 166), last.size)
        assertEquals(data[663 * 166], last[4])
    }

    private fun case(battery: Int = 80): TozoCaseSession {
        val s = TozoCaseSession(TozoCaseSession.caseOf("18"), "AA:BB:CC:DD:EE:FF") { null }
        s.feed(TozoFrame.encode(TozoCommands.GET_CB_BATTERY_LEVEL, byteArrayOf(battery.toByte())))
        return s
    }

    private fun upload(s: TozoCaseSession, bytes: ByteArray) = s.change(SettingChange.Choice(TozoCaseSession.K_UPLOAD, PickedFiles.hold("wall.png", bytes)))

    private val reply = TozoFrame.encode(TozoCommands.SET_CB_ALBUM_BG_PICTURE)

    @Test
    fun aPickedPictureIsSentOneMessageAtATimeEachAfterTheCaseAnswered() {
        val s = case()
        assertTrue(s.groups.single().settings.any { it is Setting.Pick && it.enabled })
        val first = upload(s, PNG_RGB)!!.single()
        assertEquals(TozoCommands.SET_CB_ALBUM_BG_PICTURE, TozoFrame.cmdOf(first))
        assertTrue(s.allowed(first))
        assertEquals("uploading", s.uploadStatus)
        val sent = mutableListOf(first)
        for (i in 1 until TozoWallpaper.CHUNKS) {
            s.feed(reply)
            sent += s.takeOutbox().single()
        }
        assertTrue(s.takeOutbox().isEmpty())
        s.feed(reply)
        assertEquals("done", s.uploadStatus)
        assertEquals(TozoWallpaper.CHUNKS, sent.size)
        // each message carries its number and the count, and together they are the picture the encoder makes
        val data = TozoWallpaper.encode(Raster.decode(PNG_RGB)!!)
        for ((i, frame) in sent.withIndex()) assertEquals(TozoWallpaper.chunk(data, i).toList(), frame.copyOfRange(3, frame.size - 1).toList())
        assertFalse(s.allowed(first))
    }

    @Test
    fun aTransferIsNotStartedForALowBatteryAnUnreadablePictureOrWhileOneGoes() {
        assertEquals(0, upload(case(19), PNG_RGB)!!.size)
        assertEquals("battery_low", case(19).also { upload(it, PNG_RGB) }.uploadStatus)
        val bad = case()
        assertEquals(0, upload(bad, JPG_PROG)!!.size)
        assertEquals("bad_picture", bad.uploadStatus)
        val going = case()
        upload(going, PNG_RGB)
        assertNull(upload(going, PNG_RGB))
        assertTrue(going.groups.single().settings.filterIsInstance<Setting.Pick>().none { it.enabled })
        // a case without custom wallpapers has no such row
        val old = TozoCaseSession(TozoCaseSession.caseOf("B4"), "AA:BB:CC:DD:EE:FF") { null }
        old.feed(TozoFrame.encode(TozoCommands.GET_CB_BATTERY_LEVEL, byteArrayOf(50)))
        assertTrue(old.groups.single().settings.none { it is Setting.Pick })
    }

    @Test
    fun aMessageTheCaseDoesNotAnswerEndsTheTransferAtOnce() {
        val s = case()
        val first = upload(s, PNG_RGB)!!.single()
        assertTrue(s.unanswered(first))
        assertEquals("failed", s.uploadStatus)
        assertFalse(s.allowed(first))
        assertFalse(s.unanswered(first))
    }
}
