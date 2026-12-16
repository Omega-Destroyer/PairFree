package io.github.omegadestroyer.pairfree.ui

/**
 * Keeps the last [limit] text widths a canvas measured. A screen asks for the same words on every frame, and GDI+ and
 * cairo both measure a string far more slowly than they look one up.
 */
class TextWidthCache(private val limit: Int = 4096) {
    private data class Key(val text: String, val font: Font, val scale: Float, val family: String)

    private val widths = LinkedHashMap<Key, Float>()

    init {
        require(limit > 0) { "a cache needs room for at least one width" }
    }

    /**
     * The width of [text] in [font] at the display's [scale], measured by [measure] only when it is not held. [family] names the typeface a [Font] role
     * stands for where that can change while the program runs (Linux's sans-serif), so a width measured in another typeface is never reused.
     */
    fun width(text: String, font: Font, scale: Float, family: String = "", measure: () -> Float): Float {
        val key = Key(text, font, scale, family)
        widths[key]?.let { return it }
        val width = measure()
        if (widths.size >= limit) widths.remove(widths.keys.first())
        widths[key] = width
        return width
    }
}
