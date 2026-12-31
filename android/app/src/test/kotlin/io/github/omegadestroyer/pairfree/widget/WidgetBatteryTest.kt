package io.github.omegadestroyer.pairfree.widget

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WidgetBatteryTest {
    private fun text(left: Int?, right: Int?, case: Int? = null, live: Boolean = true): String {
        val saved = WidgetNoise(null, null, null, emptyList(), emptyList(), left, right, case)
        return widgetBatteryText(saved.asState().first, live, "L %s", "R %s", "Case %s")
    }

    @Test
    fun headphonesAndEarbuds() {
        assertEquals("75%", text(75, null))
        assertEquals("L 0%\nR 100%", text(0, 100))
        assertEquals("R 34%", text(null, 34))
        assertEquals("L 10%  R 20%\nCase 70%", text(10, 20, 70))
        assertEquals("Case 25%", text(null, null, 25))
    }

    @Test
    fun noInventedOrDisconnectedLevels() {
        assertEquals("—", text(null, null))
        assertEquals("—", text(70, 40, live = false))
    }
}
