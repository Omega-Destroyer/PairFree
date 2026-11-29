package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** Dell Audio's custom ANC path, traced through the Flutter builders and 0046 decoder. */
internal data class DellNoise(val mode: Int, val level: Int?, val adaptive: Boolean) {
    companion object {
        const val WRITE = 0x0045
        const val READ = 0x0046
        val read = RacePacket.of(READ)

        fun read(payload: ByteArray, product: DellProduct): DellNoise? {
            if (payload.size < 3) return null
            val flags = payload.u8(1)
            val adaptive = product.hasAdaptiveAnc && flags and 4 != 0
            val mode = when (flags and 3) {
                0 -> 0
                1 -> 1
                2 -> 2
                else -> if (product == DellProduct.WL727) return null else 0
            }
            val level = ((payload.u8(2) shr 4) - 1).takeIf { it in 0..4 }
            return DellNoise(mode, level, adaptive)
        }

        fun write(mode: Int, level: Int, adaptive: Boolean): RacePacket {
            val flags = mode or (if (adaptive) 4 else 0)
            val gain = if (mode == 2) (level + 1) shl 4 else 0
            // saveCustomAnc serializes the level first. The 0046 response reverses the fields.
            return RacePacket.of(WRITE, gain, flags)
        }
    }
}
