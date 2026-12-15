package io.github.omegadestroyer.pairfree.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class TextWidthCacheTest {
    @Test
    fun repeatedMeasurementsUseTheCachedWidth() {
        val cache = TextWidthCache(limit = 4)
        var measured = 0
        fun width(text: String) = cache.width(text, Font(12f), 1f) {
            measured++
            text.length * 6f
        }

        assertEquals(12f, width("ab"))
        assertEquals(12f, width("ab"))
        assertEquals(1, measured)
    }

    @Test
    fun aDifferentFontOrScaleIsMeasuredAgain() {
        val cache = TextWidthCache(limit = 4)
        var measured = 0
        fun width(font: Font, scale: Float) = cache.width("ab", font, scale) {
            measured++
            12f
        }

        width(Font(12f), 1f)
        width(Font(14f), 1f)
        width(Font(12f), 2f)
        assertEquals(3, measured)
    }

    @Test
    fun theCacheStaysBounded() {
        val cache = TextWidthCache(limit = 2)
        var measured = 0
        fun width(text: String) = cache.width(text, Font(12f), 1f) {
            measured++
            text.length.toFloat()
        }

        width("a")
        width("b")
        width("c")
        width("a")
        assertEquals(4, measured)
    }

    @Test
    fun aDifferentTypefaceIsMeasuredAgain() {
        val cache = TextWidthCache(limit = 4)
        var measured = 0
        fun width(family: String) = cache.width("ab", Font(12f), 1f, family) {
            measured++
            12f
        }

        width("sans-serif")
        width("sans-serif")
        width("Cantarell")
        assertEquals(2, measured)
    }
}
