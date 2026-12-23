package io.github.omegadestroyer.pairfree.protocol.image

/** A decoded picture: [argb] holds one `0xAARRGGBB` per pixel, row by row from the top left. */
public class Raster(public val width: Int, public val height: Int, public val argb: IntArray) {
    init {
        require(width > 0 && height > 0 && argb.size == width * height) { "a raster of $width x $height holds ${width * height} pixels" }
    }

    public companion object {
        /** The picture in [bytes] when it is a PNG or a baseline JPEG, or null for any other kind (and for one that cannot be read). */
        public fun decode(bytes: ByteArray): Raster? {
            val png = bytes.size > 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() && bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte()
            val jpeg = bytes.size > 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
            return try {
                when {
                    png -> PngDecoder.decode(bytes)
                    jpeg -> JpegDecoder.decode(bytes)
                    else -> null
                }
            } catch (_: RuntimeException) {
                // a damaged or unusual file is not a picture this reads
                null
            }
        }
    }
}
