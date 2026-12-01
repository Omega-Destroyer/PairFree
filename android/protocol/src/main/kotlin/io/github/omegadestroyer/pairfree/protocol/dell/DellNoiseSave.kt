package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaNvJob

/**
 * Keeps the noise mode on the headset as Dell Audio does after switching to noise cancelling or transparency (not off): the SDK reads its 12-byte record,
 * changes the part for that mode and writes it back, on the peer too (setAncSetting with save, key E1E0).
 */
internal class DellNoiseSave(paired: Boolean, mode: Int, gain100: Int) : AirohaNvJob(paired) {
    private var record = ByteArray(SIZE)

    init {
        require(mode == 1 || mode == 2)
        readNv(KEY) { held ->
            if (held.size != SIZE) return@readNv false
            record = ByteArray(SIZE).also { next ->
                val cancelling = mode == 1
                next[0] = 1
                next[1] = (if (cancelling) CANCELLING_FILTER else TRANSPARENCY_FILTER).toByte()
                held.copyInto(next, 4, 4, 8)
                val at = if (cancelling) 4 else 6
                next[at] = gain100.toByte()
                next[at + 1] = (gain100 shr 8).toByte()
                next[8] = (if (cancelling) MODE_HYBRID else MODE_FEED_FORWARD).toByte()
            }
            true
        }
        if (paired) findPeer()
        saveNv(KEY, SIZE) { record }
        begin()
    }

    private companion object {
        const val KEY = 0xe1e0
        const val SIZE = 12
        const val CANCELLING_FILTER = 1
        const val TRANSPARENCY_FILTER = 9
        const val MODE_HYBRID = 0
        const val MODE_FEED_FORWARD = 1
    }
}
