package io.github.omegadestroyer.pairfree.ui

import io.github.omegadestroyer.pairfree.shell.DesktopLook
import io.github.omegadestroyer.pairfree.shell.PathCommand
import io.github.omegadestroyer.pairfree.shell.SystemTones
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class CountingCanvas : Canvas {
    var widthCalls = 0

    override fun fillRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, color: Int) = Unit
    override fun strokeRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, color: Int, width: Float) = Unit
    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) = Unit
    override fun fillCircle(cx: Float, cy: Float, r: Float, color: Int) = Unit
    override fun text(text: String, x: Float, y: Float, font: Font, color: Int) = Unit
    override fun textWidth(text: String, font: Font): Float {
        widthCalls++
        return text.length * font.size * 0.5f
    }
    override fun lineHeight(font: Font) = font.size * 1.4f
    override fun path(commands: List<PathCommand>, x: Float, y: Float, scale: Float, mirror: Boolean, boxWidth: Float, fill: Int?, stroke: Int?, strokeWidth: Float) = Unit
    override fun pushClip(x: Float, y: Float, w: Float, h: Float) = Unit
    override fun popClip() = Unit
}

private class CountingWidget(private val height: Float = 10f) : Widget() {
    var heightCalls = 0

    override fun measure(ctx: Ctx, width: Float): Float {
        heightCalls++
        return height
    }

    override fun draw(ctx: Ctx) = Unit
}

class LayoutCacheTest {
    private val theme = Theme(DesktopLook.byId("studio"), true, SystemTones(0xFF0078D4.toInt()))

    @Test
    fun labelMeasuresEachWordOncePerPlace() {
        val canvas = CountingCanvas()
        val ctx = Ctx(canvas, theme)
        Label("one two three four five", theme.body).place(ctx, 0f, 0f, 40f)

        assertTrue(canvas.widthCalls <= 5, "one wrap measures each word once, not two wraps: ${canvas.widthCalls}")
    }

    @Test
    fun labelDrawUsesTheWidthsMeasuredAtPlace() {
        val canvas = CountingCanvas()
        val ctx = Ctx(canvas, theme)
        val label = Label("one two three", theme.body, align = Align.END)
        label.place(ctx, 0f, 0f, 40f)
        val measured = canvas.widthCalls

        label.draw(ctx)

        assertEquals(measured, canvas.widthCalls, "draw reuses the widths the wrap measured")
    }

    @Test
    fun columnMeasuresEachChildOncePerPlace() {
        val child = CountingWidget()
        Column(listOf(child)).place(Ctx(CountingCanvas(), theme), 0f, 0f, 100f)

        assertEquals(1, child.heightCalls)
    }

    @Test
    fun nestedColumnMeasuresLeafOncePerPlace() {
        val leaf = CountingWidget()
        val inner = Column(listOf(leaf))
        val outer = Column(listOf(inner))
        outer.place(Ctx(CountingCanvas(), theme), 0f, 0f, 100f)

        assertEquals(1, leaf.heightCalls)
    }

    @Test
    fun splitMeasuresEachChildOncePerPlace() {
        val left = CountingWidget()
        val right = CountingWidget()
        Split(left, right, rightWidth = 40f).place(Ctx(CountingCanvas(), theme), 0f, 0f, 100f)

        assertEquals(1, left.heightCalls)
        assertEquals(1, right.heightCalls)
    }

    @Test
    fun splitCentresShorterChildWithoutMeasuringAgain() {
        val inner = CountingWidget(10f)
        val left = Column(listOf(inner))
        val right = CountingWidget(40f)
        Split(left, right, rightWidth = 40f).place(Ctx(CountingCanvas(), theme), 0f, 0f, 100f)

        assertEquals(1, inner.heightCalls)
        assertEquals(15f, inner.y)
    }

    @Test
    fun aWidgetIsMeasuredAgainAtAnotherWidthButNotAtTheSame() {
        val widget = CountingWidget()
        val ctx = Ctx(CountingCanvas(), theme)

        widget.height(ctx, 100f)
        widget.height(ctx, 100f)
        assertEquals(1, widget.heightCalls)
        widget.height(ctx, 120f)
        assertEquals(2, widget.heightCalls)
        widget.height(ctx, 100f)
        assertEquals(3, widget.heightCalls, "only the last width is kept, never an older answer for it")
    }

    @Test
    fun aLabelWrapsAgainAtAnotherWidth() {
        val ctx = Ctx(CountingCanvas(), theme)
        val label = Label("one two three four five six seven eight", theme.body)

        val wide = label.height(ctx, 1000f)
        val narrow = label.height(ctx, 60f)
        label.place(ctx, 0f, 0f, 1000f)

        assertTrue(narrow > wide, "narrower, more lines")
        assertEquals(wide, label.h, "placed at the wide width again, the wide height comes back")
    }

    @Test
    fun aTreePlacedTwiceFollowsTheSecondPlacement() {
        val leaf = CountingWidget(10f)
        val tree = Panel(Column(listOf(leaf)), pad = 4f)
        val ctx = Ctx(CountingCanvas(), theme)

        tree.place(ctx, 0f, 0f, 100f)
        tree.place(ctx, 20f, 50f, 100f)

        assertEquals(54f, leaf.y)
        assertEquals(24f, leaf.x)
        assertEquals(18f, tree.h)
    }

    @Test
    fun theCanvasScaleDefaultsToOne() {
        assertEquals(1f, CountingCanvas().scale)
    }

    @Test
    fun shiftingMovesTheWholeTreeWithoutMeasuringAgain() {
        val leaf = CountingWidget(10f)
        val tree = Panel(Column(listOf(leaf)), pad = 4f)
        tree.place(Ctx(CountingCanvas(), theme), 0f, 0f, 100f)

        tree.shift(30f)

        assertEquals(34f, leaf.y)
        assertEquals(30f, tree.y)
        assertEquals(1, leaf.heightCalls)
    }
}
