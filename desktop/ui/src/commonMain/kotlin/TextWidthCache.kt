package io.github.omegadestroyer.pairfree.ui

/**
 * Keeps the last [limit] text widths a canvas measured. A screen asks for the same words on every frame, and GDI+ and
 * cairo both measure a string far more slowly than they look one up.
 */
class TextWidthCache(private val limit: Int = 4096) {
    private data class Key(val text: String, val font: Font, val scale: Float)

    private val widths = LinkedHashMap<Key, Float>()

    init {
        require(limit > 0) { "a cache needs room for at least one width" }
    }

    fun width(text: String, font: Font, scale: Float, measure: () -> Float): Float {
        val key = Key(text, font, scale)
        widths.remove(key)?.let {
            widths[key] = it
            return it
        }
        val width = measure()
        if (widths.size >= limit) widths.remove(widths.keys.first())
        widths[key] = width
        return width
    }
}
