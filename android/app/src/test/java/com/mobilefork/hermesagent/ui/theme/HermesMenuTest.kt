package com.mobilefork.hermesagent.ui.theme

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HermesMenuTest {
    private val window = IntSize(400, 800)
    private val menu = IntSize(200, 300)

    @Test
    fun aMenuOpensBelowItsButtonAndTurnsWhereThereIsNoRoom() {
        assertEquals(IntOffset(20, 140), menuPlace(IntRect(20, 100, 60, 140), window, menu, 0, 0, 0))
        assertEquals("at the right edge it lines up with the button's end", IntOffset(190, 140), menuPlace(IntRect(350, 100, 390, 140), window, menu, 0, 0, 0))
        assertEquals("at the bottom it opens upwards", IntOffset(20, 400), menuPlace(IntRect(20, 700, 60, 740), window, menu, 0, 0, 0))
    }

    @Test
    fun aMenuNeverLeavesTheScreen() {
        for (x in 0..380 step 20) for (y in 0..780 step 20) {
            val at = menuPlace(IntRect(x, y, x + 20, y + 20), window, menu, 0, 30, -15)
            assertTrue("$x,$y -> $at", at.x >= 0 && at.y >= 0 && at.x + menu.width <= window.width && at.y + menu.height <= window.height)
        }
    }
}
