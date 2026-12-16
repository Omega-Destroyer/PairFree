package io.github.omegadestroyer.pairfree.protocol.oneplus

/**
 * The hearing enhancement test of HeyMelody ("Golden Sound", docs/oneplus/PROTOCOL.md section 12, `HearingEnhancementDetectingFragmentV2` and
 * `DetectCompleteFragment`, read 2026-11-11) and realme Link's two (section 14, `GoldenHearIdDetectingViewModel` and `HearIdDetectingViewModel`, read
 * 2026-12-16). The earbuds play the tones: 12 points, the left earbud's six frequency types then the right one's.
 *
 * [Kind] says how a point is asked. A model with [earScan] begins with the ear scan: the earbuds measure the ear and hand back data ([scanned]), which the
 * apps send back untouched with the audition and the save. After the last point the user can listen with and without the result ([audition]) before
 * it is saved. The earbuds work out the enhancement themselves.
 *
 * Not done: the curves the apps draw (`0116`, `0415` filter data) and the restore data (`0411`) that only records which of 20 wordings the app showed.
 */
public class OneplusHearingTest(
    private val frame: (command: Int, payload: IntArray) -> ByteArray,
    private val uid: Int,
    private val name: String,
    public val kind: Kind = Kind.SLIDER,
    public val earScan: Boolean = false,
    private val scan: () -> ByteArray? = { null },
) {
    public enum class Kind {
        /** HeyMelody's slider of 12 levels, each the value saved. */
        SLIDER,

        /** realme Link's Golden Sound slider: 25 levels are played, the nearest of HeyMelody's 12 is saved. */
        FINE_SLIDER,

        /** realme Link's Hear ID: "heard it" or not, halving the range until the threshold is found. */
        ASK,
    }

    /** One point of the test: the [left] or right earbud and a frequency type from 1 (low) to 6 (high). */
    public data class Point(val left: Boolean, val type: Int)

    public val points: List<Point> = (1..TYPES).map { Point(true, it) } + (1..TYPES).map { Point(false, it) }

    /** The slider's values in dB; empty for [Kind.ASK]. */
    public val steps: List<Int> = when (kind) {
        Kind.SLIDER -> LEVELS_DB
        Kind.FINE_SLIDER -> FINE_DB
        Kind.ASK -> emptyList()
    }

    private val startStep = if (kind == Kind.FINE_SLIDER) FINE_START else START_LEVEL
    private val positions = IntArray(points.size) { startStep }
    private val found = IntArray(points.size)
    private var index = 0

    // Hear ID's search for the point being asked: the level played, the range it lies in and the last step taken.
    private var node = 0
    private var low = ASK_LOW
    private var high = ASK_HIGH
    private var reduce: Int? = null

    /** The point being tested, or null once all are done. */
    public val current: Point? get() = points.getOrNull(index)

    public val finished: Boolean get() = index >= points.size

    /** How far the test is, from 0 to 1. */
    public val progress: Float get() = index.toFloat() / points.size

    /** The slider's position for the point being tested. */
    public val level: Int get() = positions.getOrElse(index) { startStep }

    /** The dB value being played for the point being tested. */
    public val db: Int get() = if (kind == Kind.ASK) node else steps[level]

    /** The dB values that are saved, one per point (the start for the points not reached). */
    public val dbs: List<Int>
        get() = points.indices.map { i ->
            when (kind) {
                Kind.SLIDER -> LEVELS_DB[positions[i]]
                Kind.FINE_SLIDER -> nearestSaved(FINE_DB[positions[i]])
                Kind.ASK -> found[i]
            }
        }

    /** The ear scan's result once the earbuds have sent it. */
    public val scanned: ByteArray? get() = scan()

    /**
     * Starts the ear scan: both apps register for the result's event (14) first, then `040D` with 4, 1 and the test's id. The earbuds play a sound and
     * answer with [scanned].
     */
    public fun startScan(): List<ByteArray> = listOf(
        frame(OneplusCommand.SET_EVENT, intArrayOf(SCAN_EVENT)),
        frame(OneplusCommand.SET_EVENTS, intArrayOf(1, SCAN_EVENT)),
        frame(STATUS, intArrayOf(STATUS_SCAN, 1) + bigEndian(uid)),
    )

    /** Ends the ear scan: `040D` with 4, 0 and the id. */
    public fun stopScan(): List<ByteArray> = listOf(frame(STATUS, intArrayOf(STATUS_SCAN, 0) + bigEndian(uid)))

    /** Moves the slider to [position] and returns the tone for it. */
    public fun setLevel(position: Int): List<ByteArray> {
        if (finished || kind == Kind.ASK) return emptyList()
        positions[index] = position.coerceIn(0, steps.size - 1)
        return tone()
    }

    /** The tone for the current point: command `040E` with 3, 1 and the point's three bytes. */
    public fun tone(): List<ByteArray> {
        val p = current ?: return emptyList()
        return listOf(frame(DETECT, intArrayOf(MODE_POINT, 1, device(p), p.type, db and 0xFF)))
    }

    /** Opens the test: `040D` with 2 and 1 (detection on). */
    public fun start(): List<ByteArray> = listOf(frame(STATUS, intArrayOf(STATUS_DETECTION, 1)))

    /** On a slider, goes to the next point: the tone paused (`040E` with 4) and the next point's first tone. */
    public fun next(): List<ByteArray> {
        if (finished || kind == Kind.ASK) return emptyList()
        val pause = pause()
        index++
        return listOf(pause) + tone()
    }

    /**
     * Hear ID's two buttons: [heard] looks quieter, not heard louder, by half the last step each time, between -60 and 20 dB. The point ends where
     * realme Link ends it (`handleYesClick`, `handleNoClick`, `selectNextSmallerNode`, `selectNextBiggerNode`); the next point starts at 0 dB.
     */
    public fun answer(heard: Boolean): List<ByteArray> {
        if (finished || kind != Kind.ASK) return emptyList()
        val over = if (heard) node == ASK_LOW || node == low || near(node, low) else node == ASK_HIGH || node == high || near(high, node)
        if (over) return point()
        val pause = pause()
        val step = half(reduce ?: if (heard) node - low else high - node)
        reduce = step
        val before = node
        val done = if (heard) {
            high = before
            node = before - step
            node == ASK_LOW || node == low || near(node, low) || near(before, node)
        } else {
            low = before
            node = before + step
            node == ASK_HIGH || node == high || near(high, node) || near(node, before)
        }
        return listOf(pause) + if (done) point() else tone()
    }

    /** Keeps the level for this point and starts the next one's search. */
    private fun point(): List<ByteArray> {
        found[index] = node
        index++
        node = 0
        low = ASK_LOW
        high = ASK_HIGH
        reduce = null
        return tone()
    }

    /** The app stops halving once two levels are within 2 dB at or above 0 dB, and within 4 dB below it. */
    private fun near(upper: Int, lower: Int): Boolean = upper <= lower + if (node < 0) 4 else 2

    /** Half of a step, rounded towards zero. */
    private fun half(step: Int): Int = step / 2

    /** Leaves the test without saving: the tone is paused and detection turned off. */
    public fun cancel(): List<ByteArray> = finish()

    /** The end of the points: the tone paused and detection turned off. */
    public fun finish(): List<ByteArray> = listOf(pause(), frame(STATUS, intArrayOf(STATUS_DETECTION, 0)))

    /**
     * Lets the user hear the result before saving it: on is `040E` with 1, the count, the points and an id of 0, then the ear scan with mode 1; off is
     * `040E` with 2, then `0415` with 2.
     */
    public fun audition(on: Boolean): List<ByteArray> {
        val data = scanned
        val tones = if (on) frame(DETECT, result(MODE_AUDITION, 0)) else frame(DETECT, intArrayOf(MODE_AUDITION_OFF))
        if (data == null) return listOf(tones)
        val ear = if (on) frame(SCAN, scanPayload(MODE_AUDITION, data, 0)) else frame(SCAN, intArrayOf(MODE_AUDITION_OFF))
        return listOf(tones, ear)
    }

    /**
     * Saves the result: the 12 points (`040E` with 3, the count, each point's three bytes, the id as a big-endian int and the name), the enhancement
     * switched on (`0403` with feature 11), and the ear scan with mode 3 where there is one.
     */
    public fun save(): List<ByteArray> {
        val data = result(MODE_POINT, uid) + name.encodeToByteArray().map { it.toInt() and 0xFF }.toIntArray()
        val out = mutableListOf(frame(DETECT, data), frame(OneplusCommand.SET_SWITCH, intArrayOf(ENHANCEMENT_FEATURE, 1)))
        scanned?.let { out += frame(SCAN, scanPayload(MODE_POINT, it, uid)) }
        return out
    }

    private fun pause(): ByteArray = frame(DETECT, intArrayOf(MODE_PAUSE))

    /** Mode, count, each point's device, type and dB, and the id. */
    private fun result(mode: Int, id: Int): IntArray {
        val data = mutableListOf(mode, points.size)
        val values = dbs
        points.forEachIndexed { i, p ->
            data += device(p)
            data += p.type
            data += values[i] and 0xFF
        }
        return data.toIntArray() + bigEndian(id)
    }

    /** `0415` for modes 1 and 3: mode, the length (low byte first), the scan data, the id (big-endian). */
    private fun scanPayload(mode: Int, data: ByteArray, id: Int): IntArray =
        intArrayOf(mode, data.size and 0xFF, (data.size ushr 8) and 0xFF) + IntArray(data.size) { data[it].toInt() and 0xFF } + bigEndian(id)

    private fun bigEndian(value: Int): IntArray = intArrayOf((value ushr 24) and 0xFF, (value ushr 16) and 0xFF, (value ushr 8) and 0xFF, value and 0xFF)

    private fun device(p: Point): Int = if (p.left) 1 else 2

    public companion object {
        /** HeyMelody's 12 levels in dB (`C0990e.f30021a`), and realme Link's saved values (`RESULT_VALUE`). */
        public val LEVELS_DB: List<Int> = listOf(-55, -49, -41, -35, -25, -19, -11, -5, 3, 7, 13, 17)
        public const val START_LEVEL: Int = 5

        /** realme Link's Golden Sound slider (`DETECT_VALUE`), which starts at position 10 (-25 dB). */
        public val FINE_DB: List<Int> = listOf(-120, -88, -55, -52, -49, -45, -41, -38, -35, -30, -25, -22, -19, -15, -11, -8, -5, -1, 3, 5, 7, 10, 13, 15, 17)
        public const val FINE_START: Int = 10

        public const val ASK_LOW: Int = -60
        public const val ASK_HIGH: Int = 20
        public const val TYPES: Int = 6
        public const val ENHANCEMENT_FEATURE: Int = 11

        /** The saved value nearest [db]; of two as near, the lower (`getDetectResultValue`). */
        public fun nearestSaved(db: Int): Int = LEVELS_DB.minByOrNull { kotlin.math.abs(it - db) } ?: db

        private const val DETECT = OneplusCommand.SET_HEARING_DETECT
        private const val STATUS = OneplusCommand.SET_HEARING_STATUS
        private const val SCAN = OneplusCommand.SET_EAR_SCAN
        private const val MODE_AUDITION = 1
        private const val MODE_AUDITION_OFF = 2
        private const val MODE_POINT = 3
        private const val MODE_PAUSE = 4
        private const val STATUS_DETECTION = 2
        private const val STATUS_SCAN = 4
        private const val SCAN_EVENT = 14
    }
}
