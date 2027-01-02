package io.github.omegadestroyer.pairfree.protocol

/**
 * The report sizes of one HID collection, read from an interface's report descriptor (USB HID 1.11, section 6.2.2). Android hands an app the whole interface, without the
 * collections and sizes Windows tells. Sizes are in bytes and include the report id.
 */
public class HidReports private constructor(
    /** The longest input report of the interface, which every report it sends fits in. */
    public val input: Int,
    /** The output report asked for. */
    public val output: Int,
) {
    public companion object {
        private const val LONG_ITEM = 0b1111_1110
        private const val MAIN = 0
        private const val GLOBAL = 1
        private const val LOCAL = 2

        private class Globals(val page: Int = 0, val size: Int = 0, val id: Int = 0, val count: Int = 0) {
            fun copy(page: Int = this.page, size: Int = this.size, id: Int = this.id, count: Int = this.count) = Globals(page, size, id, count)
        }

        /** The sizes when [descriptor] has a top-level collection of [usagePage] with an output report [reportId], else null. */
        public fun find(descriptor: ByteArray, usagePage: Int, reportId: Int): HidReports? {
            val inputBits = HashMap<Int, Int>()
            var outputBits = 0
            var globals = Globals()
            val stack = ArrayDeque<Globals>()
            var usage: Int? = null
            var depth = 0
            var page = 0
            var at = 0
            while (at < descriptor.size) {
                val prefix = descriptor[at].toInt() and 0xFF
                if (prefix == LONG_ITEM) {
                    if (at + 1 >= descriptor.size) return null
                    at += 3 + (descriptor[at + 1].toInt() and 0xFF)
                    continue
                }
                val length = (prefix and 3).let { if (it == 3) 4 else it }
                if (at + length >= descriptor.size) return null
                var value = 0
                for (i in 0 until length) value = value or ((descriptor[at + 1 + i].toInt() and 0xFF) shl (8 * i))
                at += 1 + length
                val tag = prefix shr 4
                when ((prefix shr 2) and 3) {
                    GLOBAL -> when (tag) {
                        0x0 -> globals = globals.copy(page = value)
                        0x7 -> globals = globals.copy(size = value)
                        0x8 -> globals = globals.copy(id = value)
                        0x9 -> globals = globals.copy(count = value)
                        0xA -> stack.addLast(globals)
                        0xB -> globals = stack.removeLastOrNull() ?: return null
                    }
                    // A four-byte usage names its page itself.
                    LOCAL -> if (tag == 0) usage = if (length == 4) value ushr 16 else null
                    MAIN -> {
                        when (tag) {
                            0xA -> if (depth++ == 0) page = usage ?: globals.page
                            0xC -> depth--
                            0x8 -> inputBits[globals.id] = (inputBits[globals.id] ?: 0) + globals.size * globals.count
                            0x9 -> if (page == usagePage && globals.id == reportId) outputBits += globals.size * globals.count
                        }
                        usage = null
                    }
                }
            }
            if (outputBits == 0 || inputBits.isEmpty()) return null
            return HidReports(1 + (inputBits.values.max() + 7) / 8, 1 + (outputBits + 7) / 8)
        }
    }
}
