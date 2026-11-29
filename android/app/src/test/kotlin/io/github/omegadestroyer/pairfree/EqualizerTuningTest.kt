package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.Equalizer
import io.github.omegadestroyer.pairfree.eq.TextStore
import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqLayout
import io.github.omegadestroyer.pairfree.protocol.Models
import io.github.omegadestroyer.pairfree.protocol.SoundpeatsBandEq
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Moving bands and changing their Q: the bounds, what is remembered, and profile files. */
class EqualizerTuningTest {
    private class MapStore(val map: MutableMap<String, String> = mutableMapOf()) : TextStore {
        override fun get(key: String) = map[key]
        override fun put(key: String, value: String) { map[key] = value }
    }

    private val model = Models.ALL.first { it.eq != null }
    private val layout = EqLayout(
        command = 0x0E01, masterGainDb = 0.0, userRangeDb = 6,
        bands = listOf(EqBand(100, 1.0, -2.0), EqBand(1000, 0.7, 0.0), EqBand(8000, 2.0, 1.0)),
    )
    private val target = BandEqTarget(SoundpeatsBandEq(layout))

    private fun open(store: TextStore = MapStore()) = Equalizer(store, CoroutineScope(Dispatchers.Unconfined), {}).also {
        it.open("aa", model, target.layout, target)
    }

    private fun Equalizer.now() = state.value!!

    @Test
    fun aBandStaysBetweenItsNeighboursAndWithinTheLimits() {
        val eq = open()
        assertEquals(101..7999, eq.now().hzRange(1))
        assertEquals(20..999, eq.now().hzRange(0))
        assertEquals(1001..20_000, eq.now().hzRange(2))
        eq.setBand(1, 50_000, 0.7)
        assertEquals(listOf(100, 7999, 8000), eq.now().bands.map { it.hz })
        eq.setBand(1, 5, 99.0)
        assertEquals(101, eq.now().bands[1].hz)
        assertEquals(12.0, eq.now().bands[1].q)
        // The model's base gain goes with the band.
        eq.setBand(0, 40, 1.0)
        assertEquals(-2.0, eq.now().bands[0].gainDb)
    }

    @Test
    fun theModelsOwnBandsAreNotStoredAsMoved() {
        val eq = open()
        eq.setBand(1, 1200, 0.7)
        assertEquals(1200, eq.now().setting.tune!![1].hz)
        eq.setBand(1, 1000, 0.7)
        assertNull(eq.now().setting.tune)
        eq.setBand(1, 1200, 3.0)
        eq.resetBands()
        assertNull(eq.now().setting.tune)
    }

    @Test
    fun theModelsOwnQComesBackExactlyEvenOffTheGrid() {
        val odd = BandEqTarget(SoundpeatsBandEq(layout.copy(bands = listOf(EqBand(100, 0.66, 0.0), EqBand(1000, 0.91, 0.0), EqBand(8000, 2.0, 0.0)))))
        val eq = Equalizer(MapStore(), CoroutineScope(Dispatchers.Unconfined), {}).also { it.open("cc", model, odd.layout, odd) }
        eq.setBand(1, 1000, 3.0)
        eq.setBand(1, 1000, 0.91)
        assertEquals(0.91, eq.now().bands[1].q)
        assertNull(eq.now().setting.tune)
    }

    @Test
    fun aSavedProfileKeepsItsBands() {
        val store = MapStore()
        val eq = open(store)
        eq.setGain(1, 3.0)
        eq.setBand(1, 1500, 4.0)
        eq.save("Mine")
        eq.startNew()
        assertNull(eq.now().setting.tune)
        eq.select(eq.now().profiles.first { it.name == "Mine" })
        assertEquals(EqBandTune(1500, 4.0), eq.now().setting.tune!![1])
        assertEquals("Mine", eq.now().selected?.name)
        // Read back by a fresh start of the app.
        val again = open(store)
        assertEquals(EqBandTune(1500, 4.0), again.now().setting.tune!![1])
        assertEquals("Mine", again.now().selected?.name)
    }

    @Test
    fun stockIsNotSelectedOnceABandMoved() {
        val eq = open()
        eq.select(eq.now().profiles.first())
        eq.setBand(1, 1500, 0.7)
        assertNull(eq.now().selected)
    }

    @Test
    fun aProfileFileCarriesTheBandsAndABadOneIsRefused() {
        val eq = open()
        eq.setBand(2, 9000, 0.5)
        val text = eq.exportJson()
        assertTrue("tuned_hz" in text)
        val other = open()
        assertTrue(other.importJson(text))
        assertEquals(EqBandTune(9000, 0.5), other.now().setting.tune!![2])
        // Bands out of order are no profile.
        assertTrue(!other.importJson(text.replace("9000", "90")))
    }

    /** Earbuds whose bands are their own: what they report is not a table. */
    private class OwnBands(var held: List<EqBand>) : BandEq {
        var sent: List<EqBandTune>? = null
        override val eqBandsHz: List<Int> = held.map { it.hz }
        override val eqRangeDb: Int = 6
        override val eqBaseBands: List<EqBand> = held
        override val eqDeviceBands: List<EqBand> = held
        override val eqTuning: EqTuning = EqTuning()
        override val eqPresetNames: List<String> = listOf("Bass")
        override val eqPresetGains: Map<String, List<Double>> = mapOf("Bass" to listOf(3.0, 0.0, 0.0))
        override val eqReport: BandEqReport? = null
        override fun eqPresetFrames(name: String): List<ByteArray> = error("a curve preset goes with the bands")
        override fun eqCustomFrames(gains: List<Int>): List<ByteArray> = error("every curve names its bands")
        override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray> {
            sent = tune
            return listOf(byteArrayOf(1))
        }
    }

    @Test
    fun theEarbudsFirstBandsAreKeptAndResetGoesBackToThem() {
        val store = MapStore()
        val first = listOf(EqBand(100, 0.9049, 0.0), EqBand(1000, 1.0, 0.0), EqBand(8000, 1.41, 0.0))
        fun openWith(bands: List<EqBand>): Pair<Equalizer, OwnBands> {
            val source = OwnBands(bands)
            val target = BandEqTarget(source)
            return Equalizer(store, CoroutineScope(Dispatchers.Unconfined), {}).also { it.open("bb", model, target.layout, target) } to source
        }
        openWith(first)
        // A later connection finds a band moved: the screen is still drawn on the first ones, and the report says where it is now.
        val (eq, source) = openWith(listOf(EqBand(100, 0.9, 0.0), EqBand(1500, 3.0, 0.0), EqBand(8000, 1.41, 0.0)))
        assertEquals(listOf(100, 1000, 8000), eq.now().layout.bands.map { it.hz })
        assertEquals(0.9, eq.now().layout.bands[0].q)
        eq.reported(null, listOf(0.0, 0.0, 0.0), source.held.map { EqBandTune(it.hz, it.q) })
        assertEquals(1500, eq.now().bands[1].hz)
        eq.resetBands()
        assertNull(eq.now().setting.tune)
        // With the bands unmoved the write still names them, since the earbuds may hold others.
        eq.now().target.frames(eq.now().layout, eq.now().setting, null)
        assertEquals(listOf(100, 1000, 8000), source.sent!!.map { it.hz })
        eq.now().target.frames(eq.now().layout, eq.now().setting, eq.now().layout.presets.single())
        assertEquals(1000, source.sent!![1].hz)
    }
}
