@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.linux.gtk.cairo_line_cap_t
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_line_join_t
import io.github.omegadestroyer.pairfree.linux.gtk.PANGO_SCALE
import io.github.omegadestroyer.pairfree.linux.gtk.PANGO_WEIGHT_BOLD
import io.github.omegadestroyer.pairfree.linux.gtk.PANGO_WEIGHT_NORMAL
import io.github.omegadestroyer.pairfree.linux.gtk.PangoFontDescription
import io.github.omegadestroyer.pairfree.linux.gtk.PangoLayout
import io.github.omegadestroyer.pairfree.linux.gtk.PangoRectangle
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_arc
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_clip
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_close_path
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_curve_to
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_fill
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_fill_preserve
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_line_to
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_move_to
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_new_path
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_new_sub_path
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_rectangle
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_restore
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_save
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_scale
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_set_line_cap
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_set_line_join
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_set_line_width
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_set_source_rgba
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_stroke
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_t
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_translate
import io.github.omegadestroyer.pairfree.linux.gtk.g_object_unref
import io.github.omegadestroyer.pairfree.linux.gtk.pango_cairo_create_layout
import io.github.omegadestroyer.pairfree.linux.gtk.pango_cairo_show_layout
import io.github.omegadestroyer.pairfree.linux.gtk.pango_font_description_new
import io.github.omegadestroyer.pairfree.linux.gtk.pango_font_description_set_absolute_size
import io.github.omegadestroyer.pairfree.linux.gtk.pango_font_description_set_family
import io.github.omegadestroyer.pairfree.linux.gtk.pango_font_description_set_weight
import io.github.omegadestroyer.pairfree.linux.gtk.pango_layout_get_extents
import io.github.omegadestroyer.pairfree.linux.gtk.pango_layout_set_font_description
import io.github.omegadestroyer.pairfree.linux.gtk.pango_layout_set_text
import io.github.omegadestroyer.pairfree.shell.PathCommand
import io.github.omegadestroyer.pairfree.ui.Canvas
import io.github.omegadestroyer.pairfree.ui.Font
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min

/** The family plain text falls back to: the desktop's own when it can be read, else the generic name every font set answers to. */
internal var sansSerif: String = "sans-serif"

/**
 * The toolkit's canvas on Cairo and Pango, what GTK 4 draws a frame with. Coordinates are logical pixels: GTK applies the display's
 * scale when it composites the frame, so the canvas never sees device pixels (checked against a capture at 2x). Text is measured and
 * drawn by Pango, the toolkit's own text engine, so what [textWidth] reports is what [text] draws.
 */
internal class LinuxCanvas(private val cr: CPointer<cairo_t>) : Canvas {
    private var clips = 0

    /** An opaque ARGB colour as the four doubles Cairo wants. */
    private fun source(color: Int) {
        cairo_set_source_rgba(
            cr,
            ((color ushr 16) and 0xFF) / 255.0,
            ((color ushr 8) and 0xFF) / 255.0,
            (color and 0xFF) / 255.0,
            ((color ushr 24) and 0xFF) / 255.0,
        )
    }

    /** A rounded rectangle as a path; a radius of 0 is a plain rectangle. */
    private fun roundRect(x: Float, y: Float, w: Float, h: Float, radius: Float) {
        val r = min(radius, min(w, h) / 2f)
        if (r <= 0.5f) {
            cairo_rectangle(cr, x.toDouble(), y.toDouble(), w.toDouble(), h.toDouble())
            return
        }
        val arc = r.toDouble()
        cairo_new_sub_path(cr)
        cairo_arc(cr, (x + w - r).toDouble(), (y + r).toDouble(), arc, -PI / 2, 0.0)
        cairo_arc(cr, (x + w - r).toDouble(), (y + h - r).toDouble(), arc, 0.0, PI / 2)
        cairo_arc(cr, (x + r).toDouble(), (y + h - r).toDouble(), arc, PI / 2, PI)
        cairo_arc(cr, (x + r).toDouble(), (y + r).toDouble(), arc, PI, 3 * PI / 2)
        cairo_close_path(cr)
    }

    private fun roundCaps() {
        cairo_set_line_cap(cr, cairo_line_cap_t.CAIRO_LINE_CAP_ROUND)
        cairo_set_line_join(cr, cairo_line_join_t.CAIRO_LINE_JOIN_ROUND)
    }

    override fun fillRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, color: Int) {
        cairo_new_path(cr)
        roundRect(x, y, w, h, radius)
        source(color)
        cairo_fill(cr)
    }

    override fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, color: Int, width: Float) {
        cairo_new_path(cr)
        roundRect(x, y, w, h, radius)
        source(color)
        cairo_set_line_width(cr, width.toDouble())
        roundCaps()
        cairo_stroke(cr)
    }

    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {
        cairo_new_path(cr)
        cairo_move_to(cr, x1.toDouble(), y1.toDouble())
        cairo_line_to(cr, x2.toDouble(), y2.toDouble())
        source(color)
        cairo_set_line_width(cr, width.toDouble())
        roundCaps()
        cairo_stroke(cr)
    }

    override fun fillCircle(cx: Float, cy: Float, r: Float, color: Int) {
        cairo_new_path(cr)
        cairo_arc(cr, cx.toDouble(), cy.toDouble(), r.toDouble(), 0.0, 2 * PI)
        source(color)
        cairo_fill(cr)
    }

    private fun description(font: Font): CPointer<PangoFontDescription> = descriptions.getOrPut(font to sansSerif) {
        val description = pango_font_description_new()!!
        pango_font_description_set_family(description, if (font.mono) "monospace".cstr else sansSerif.cstr)
        pango_font_description_set_weight(description, if (font.bold) PANGO_WEIGHT_BOLD else PANGO_WEIGHT_NORMAL)
        // Absolute size in the layout's own units: a font of font.size logical pixels, whatever the theme's point size says.
        pango_font_description_set_absolute_size(description, (font.size * PANGO_SCALE).toDouble())
        description
    }

    /** One layout per frame: Pango copies the font and the text into it, so every run of text can reuse it. */
    private var textLayout: CPointer<PangoLayout>? = null

    private fun layout(text: String, font: Font): CPointer<PangoLayout> {
        val layout = textLayout ?: pango_cairo_create_layout(cr)!!.also { textLayout = it }
        pango_layout_set_font_description(layout, description(font))
        pango_layout_set_text(layout, text, -1)
        return layout
    }

    /** The line box Pango would draw [text] in [font] into, in logical pixels. */
    private fun measure(text: String, font: Font): Extents = memScoped {
        val layout = layout(text, font)
        val logical = alloc<PangoRectangle>()
        pango_layout_get_extents(layout, null, logical.ptr)
        // Read the fields here: PangoRectangle lives in this scope's arena, and a struct returned past it dangles.
        Extents(logical.x, logical.y, logical.width, logical.height)
    }

    /** Pango's line box for one run of text, copied out of native memory. */
    private data class Extents(val x: Int, val y: Int, val width: Int, val height: Int)

    private data class MetricKey(val text: String, val font: Font, val family: String)

    /** Measuring is the expensive part of drawing text; the same labels come back frame after frame. */
    private fun extents(text: String, font: Font): Extents {
        val key = MetricKey(text, font, sansSerif)
        metrics.remove(key)?.let {
            metrics[key] = it
            return it
        }
        val box = measure(text, font)
        if (metrics.size >= 4096) metrics.remove(metrics.keys.first())
        metrics[key] = box
        return box
    }

    override fun text(text: String, x: Float, y: Float, font: Font, color: Int) {
        if (text.isEmpty()) return
        val box = extents(text, font)
        val layout = layout(text, font)
        source(color)
        // Pango draws from the line box's origin, which sits at (logical.x, logical.y) there; the canvas wants the box's top left.
        cairo_move_to(cr, (x - box.x / PANGO_SCALE).toDouble(), (y - box.y / PANGO_SCALE).toDouble())
        pango_cairo_show_layout(cr, layout)
    }

    override fun close() {
        textLayout?.let { g_object_unref(it) }
        textLayout = null
    }

    override fun textWidth(text: String, font: Font): Float {
        if (text.isEmpty()) return 0f
        return extents(text, font).width / PANGO_SCALE.toFloat()
    }

    private companion object {
        val metrics = LinkedHashMap<MetricKey, Extents>()
        /** Made once: Pango copies one into each layout that uses it. */
        val descriptions = HashMap<Pair<Font, String>, CPointer<PangoFontDescription>>()
    }

    override fun lineHeight(font: Font): Float = font.size * 1.4f

    override fun path(commands: List<PathCommand>, x: Float, y: Float, scale: Float, mirror: Boolean, boxWidth: Float, fill: Int?, stroke: Int?, strokeWidth: Float) {
        cairo_save(cr)
        cairo_translate(cr, (if (mirror) x + boxWidth else x).toDouble(), y.toDouble())
        cairo_scale(cr, (if (mirror) -scale else scale).toDouble(), scale.toDouble())
        cairo_new_path(cr)
        for (command in commands) when (command) {
            is PathCommand.MoveTo -> {
                cairo_new_sub_path(cr)
                cairo_move_to(cr, command.x.toDouble(), command.y.toDouble())
            }
            is PathCommand.LineTo -> cairo_line_to(cr, command.x.toDouble(), command.y.toDouble())
            is PathCommand.CubicTo -> cairo_curve_to(
                cr,
                command.x1.toDouble(),
                command.y1.toDouble(),
                command.x2.toDouble(),
                command.y2.toDouble(),
                command.x.toDouble(),
                command.y.toDouble(),
            )
            PathCommand.Close -> cairo_close_path(cr)
        }
        if (fill != null) {
            source(fill)
            if (stroke != null) cairo_fill_preserve(cr) else cairo_fill(cr)
        }
        if (stroke != null) {
            source(stroke)
            cairo_set_line_width(cr, (strokeWidth / abs(scale)).toDouble())
            roundCaps()
            cairo_stroke(cr)
        }
        cairo_restore(cr)
    }

    override fun pushClip(x: Float, y: Float, w: Float, h: Float) {
        cairo_save(cr)
        cairo_rectangle(cr, x.toDouble(), y.toDouble(), w.toDouble(), h.toDouble())
        cairo_clip(cr)
        clips++
    }

    override fun popClip() {
        if (clips == 0) return
        cairo_restore(cr)
        clips--
    }
}
