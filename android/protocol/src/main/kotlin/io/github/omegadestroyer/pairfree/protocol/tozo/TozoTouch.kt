package io.github.omegadestroyer.pairfree.protocol.tozo

/**
 * How TOZO's SDK stacks (Airoha's and JuXin's) turn the screens' touch action codes into the earbuds' action numbers and back (`DataUtil.getTouchActionIntValue` and
 * `getTouchActionByteValue`), and the order in which the entity's four actions per earbud are the gestures (`HeadsetAirohaControl.setTouch`, `HeadsetJuxinControl.setTouch`).
 */
internal object TozoTouch {
    /** The gestures of the entity's actions 0 to 3 on the left earbud (the right one's are one more): single, double, long, triple. */
    val GESTURE_ORDER: IntArray = intArrayOf(1, 3, 7, 5)

    /** `DataUtil.getTouchActionByteValue`: the earbuds' action to the screens' code. */
    fun tozoAction(a: Int): Int = when (a) {
        1 -> 5
        2 -> 6
        3, 5 -> 8
        6 -> 2
        7 -> 3
        8 -> 1
        10 -> 10
        100 -> 7
        160 -> 4
        209 -> 255
        else -> 0
    }

    /** `DataUtil.getTouchActionIntValue`: the screens' code to the earbuds' action. */
    fun deviceAction(b: Int): Int = when (b) {
        0 -> 0
        5 -> 1
        6 -> 2
        2 -> 6
        3 -> 7
        1 -> 8
        4 -> 160
        8 -> 3
        7 -> 100
        10 -> 10
        else -> 209
    }

    /** The entity's ten bytes (left five, right five) from the gestures' actions by gesture id 1 to 8. */
    fun entity(actions: Map<Int, Int>): ByteArray {
        val out = ByteArray(10)
        for (side in 0..1) for ((i, g) in GESTURE_ORDER.withIndex()) out[side * 5 + i] = tozoAction(actions[g + side] ?: 0).toByte()
        return out
    }
}
