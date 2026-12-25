package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** Dell Audio's custom ANC path, traced through the Flutter builders and 0046 decoder. */
internal data class DellNoise(val mode: Int, val level: Int?, val adaptive: Boolean) {
    companion object {
        const val CONVERSATION_FOCUS = 3
        const val WRITE = 0x0045
        const val READ = 0x0046
        val read = RacePacket.of(READ)

        // Dell Audio ignores the first byte (status) and treats short or out-of-range fields as off/level 0.
        fun read(payload: ByteArray, product: DellProduct): DellNoise {
            if (payload.size < 3) return DellNoise(0, 0, false)
            val flags = payload.u8(1)
            val adaptive = product.hasAdaptiveAnc && flags and 4 != 0
            val mode = when (flags and 3) {
                0 -> 0
                1 -> 1
                2 -> 2
                else -> if (product == DellProduct.WL727) CONVERSATION_FOCUS else 0
            }
            val nibble = payload.u8(2) shr 4
            val level = if (nibble in 1..5) nibble - 1 else 0
            return DellNoise(mode, level, adaptive)
        }

        // WL727 sends both bits when its additional listening mode is active.
        fun wl727Notification(payload: ByteArray, level: Int?): DellNoise? {
            if (payload.size < 4 || payload.u8(1) != 3) return null
            val flags = payload.u8(2)
            val mode = when (flags and 0x30) {
                0x10 -> 1
                0x20 -> 2
                0x30 -> CONVERSATION_FOCUS
                else -> 0
            }
            return DellNoise(mode, level.takeIf { mode == 2 }, flags and 0x40 != 0)
        }

        fun write(mode: Int, level: Int, adaptive: Boolean): RacePacket {
            val flags = mode or (if (adaptive) 4 else 0)
            val gain = if (mode == 2) (level + 1) shl 4 else 0
            // saveCustomAnc serializes the level first. The 0046 response reverses the fields.
            return RacePacket.of(WRITE, gain, flags)
        }
    }
}
