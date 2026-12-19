package com.supernova.launcher.mods.gif

import com.supernova.launcher.mods.gif.GifGridDrag.Corner
import org.junit.Assert.assertEquals
import org.junit.Test

class GifGridDragTest {
    @Test
    fun movementSnapsAndKeepsTheWholeWidgetOnTheGrid() {
        val start = GifGridBounds(1, 1, 2, 2)
        val drag = GifGridDrag(start, 6, 6, 100, 80, corner = null)

        assertEquals(start, drag.at(49f, 39f))
        assertEquals(GifGridBounds(2, 2, 2, 2), drag.at(51f, 41f))
        assertEquals(GifGridBounds(0, 4, 2, 2), drag.at(-1000f, 1000f))
    }

    @Test
    fun allCornersScaleBothSpansAroundTheOppositeCorner() {
        val start = GifGridBounds(3, 3, 2, 1)

        for (corner in Corner.entries) {
            val drag = GifGridDrag(start, 8, 8, 100, 80, corner)
            val column = if (corner.x < 0) 1 else 3
            val row = if (corner.y < 0) 2 else 3

            assertEquals(GifGridBounds(column, row, 4, 2), drag.at(200f * corner.x, 80f * corner.y))
        }
    }

    @Test
    fun resizeUsesTheMoreRestrictedAxisAndCannotCrossTheAnchor() {
        val start = GifGridBounds(1, 2, 2, 2)
        val drag = GifGridDrag(start, 8, 5, 100, 80, Corner.BOTTOM_RIGHT)

        assertEquals(GifGridBounds(1, 2, 3, 3), drag.at(1000f, 1000f))
        assertEquals(GifGridBounds(1, 2, 1, 1), drag.at(-1000f, -1000f))
    }
}
