package com.supernova.launcher.mods.integration

import org.junit.Assert.assertEquals
import org.junit.Test

class GifPageWindowTest {
    @Test
    fun warmsOnlyImmediateNeighboursAndClampsTheEnds() {
        assertEquals(listOf(0, 1), gifPageWindow(0, 0..0, moving = false, itemCount = 5))
        assertEquals(listOf(4, 3), gifPageWindow(4, 4..4, moving = false, itemCount = 5))
        assertEquals(listOf(2, 3, 1), gifPageWindow(2, 2..2, moving = false, itemCount = 5))
    }

    @Test
    fun prioritisesBothVisiblePagesEvenWhenTheSelectedTargetIsFarAway() {
        assertEquals(listOf(4, 3, 5), gifPageWindow(7, 3..4, moving = true, itemCount = 8))
        assertEquals(listOf(5, 4), gifPageWindow(5, 4..5, moving = true, itemCount = 6))
    }

    @Test
    fun cancelledSwipeKeepsTheOriginalWindowAndLoopingUsesPhysicalPositions() {
        // Two logical pages in three copies. Slots 1 and 3 share one page
        // ID, but the outgoing and incoming slots must not be collapsed.
        val settled = gifPageWindow(2, 2..2, moving = false, itemCount = 6)
        val draggingLeft = gifPageWindow(2, 1..2, moving = true, itemCount = 6)
        assertEquals(listOf(2, 3, 1), settled)
        assertEquals(listOf(2, 1, 3), draggingLeft)
        assertEquals(settled, gifPageWindow(2, 2..2, moving = false, itemCount = 6))
        // The pager has announced a recenter, but the old copy is still laid out.
        assertEquals(listOf(4, 5, 3), gifPageWindow(2, 4..4, moving = false, itemCount = 6))
    }
}
