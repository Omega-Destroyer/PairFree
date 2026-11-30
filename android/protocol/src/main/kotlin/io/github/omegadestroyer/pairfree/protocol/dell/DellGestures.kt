package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** The EB525 seven-byte key records behind the Dell Audio touch controls screen. */
internal class DellGestures {
    private data class Key(val side: Int, val gesture: Int, val type: Int) {
        val title: String get() = "dell_gesture_${SIDES.getValue(side)}_${PRESSES.getValue(gesture)}"
        val context: String get() = if (type in CALL_TYPES) "_call" else ""
        val options: Map<Int, String> get() = when (type) {
            0x04 -> mapOf(0x00 to "mic_toggle", 0xff to "none")
            0x06, 0x86 -> mapOf(0x04 to "answer", 0x05 to "reject_end", 0xff to "none")
            0x07 -> mapOf(0x10 to "play_pause", 0x13 to "next", 0x14 to "previous", 0xff to "none")
            else -> mapOf(0x20 to "cycle_noise", 0xff to "none")
        }
    }

    private var keys: Map<Key, Int> = emptyMap()

    val rows: List<Setting.Choice> get() = keys.entries.groupBy { it.key.title + it.key.context }.mapNotNull { (title, entries) ->
        val entry = entries.singleOrNull() ?: return@mapNotNull null
        val key = entry.key
        Setting.Choice(title, key.options[entry.value], key.options.values.toList())
    }

    fun receive(payload: ByteArray): Boolean {
        if (payload.u8(0) != 0 || payload.size < 9 || (payload.size - 2) % 7 != 0) return false
        val next = buildMap {
            for (i in 2 until payload.size step 7) {
                val action = payload.u8(i)
                val gesture = payload.u8(i + 4)
                val type = payload.u8(i + 5)
                val side = payload.u8(i + 6)
                if (side !in SIDES || gesture !in PRESSES || type !in TYPES) continue
                val key = Key(side, gesture, type)
                if (action in key.options) put(key, action)
            }
        }
        if (next == keys) return false
        keys = next
        return true
    }

    fun change(title: String, option: String): RacePacket? {
        val key = keys.keys.singleOrNull { it.title + it.context == title } ?: return null
        val action = key.options.entries.firstOrNull { it.value == option }?.key ?: return null
        return RacePacket.of(WRITE, action, 0, 0, 0, key.gesture, key.type, key.side)
    }

    fun allowed(packet: RacePacket): Boolean {
        val p = packet.payload
        if (p.size != 7) return false
        val key = Key(p.u8(6), p.u8(4), p.u8(5))
        return key in keys && p.u8(0) in key.options && (1..3).all { p.u8(it) == 0 }
    }

    companion object {
        const val READ = 0x002d
        const val WRITE = 0x002c
        private val SIDES = mapOf(0 to "left", 1 to "right")
        private val PRESSES = mapOf(0 to "tap", 4 to "double", 8 to "triple", 1 to "hold")
        private val CALL_TYPES = setOf(0x04, 0x06, 0x86)
        private val TYPES = CALL_TYPES + setOf(0x07, 0x0a)
    }
}
