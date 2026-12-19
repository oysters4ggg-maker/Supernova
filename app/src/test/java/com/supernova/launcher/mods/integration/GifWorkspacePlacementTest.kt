package com.supernova.launcher.mods.integration

import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.mods.GifWidget
import com.supernova.launcher.mods.gif.GifGridBounds
import com.supernova.launcher.ui.LauncherUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GifWorkspacePlacementTest {
    @Test
    fun freshPlacementUsesFreeCellsOnTheDesignatedHomePage() {
        val state = workspace(
            LauncherItem("app", ItemType.APP, page = 1),
            LauncherItem("otherPage", ItemType.WIDGET, page = 0, cellX = 1, spanX = 2, spanY = 2)
        )
        assertEquals(GifGridBounds(1, 0, 2, 2), placement(state).findSpot())
    }

    @Test
    fun fallingBackToOneCellDoesNotMoveExistingItems() {
        val state = workspace(
            LauncherItem("wide", ItemType.WIDGET, page = 1, spanX = 3),
            LauncherItem("app", ItemType.APP, page = 1, cellY = 1)
        )
        assertEquals(GifGridBounds(1, 1, 1, 1), placement(state).findSpot())
        assertFalse(placement(state).canPlace(GifGridBounds(1, 1, 3, 1)))
        assertEquals(1, state.model.items.last().cellY)
    }

    @Test
    fun halfCellNativeWidgetsStillBlockGifPlacement() {
        val state = workspace(
            LauncherItem("widget", ItemType.WIDGET, page = 1, cellX = 3, spanX = 2, spanY = 2, halfCells = true)
        )
        assertFalse(placement(state).canPlace(GifGridBounds(1, 0, 1, 1)))
        assertFalse(placement(state).canPlace(GifGridBounds(2, 0, 1, 1)))
        assertTrue(placement(state).canPlace(GifGridBounds(0, 0, 1, 1)))
    }

    @Test
    fun fullHomePageAndUnloadedModelDoNotProvideASpot() {
        val state = workspace(LauncherItem("full", ItemType.WIDGET, page = 1, spanX = 3, spanY = 2))
        assertNull(placement(state).findSpot())
        assertNull(placement(workspace().copy(loaded = false)).findSpot())
    }

    @Test
    fun gifsSharingTheSameFileReserveIndependentCellsOnTheirOwnPages() {
        val bounds = GifGridBounds(0, 0, 2, 2)
        val first = GifWidget("first", "content://example/source.gif", "home", bounds)
        val duplicate = first.copy(id = "duplicate", pageId = "other")
        val state = workspace()
        val home = GifWorkspacePlacement(state, "home", listOf(first, duplicate))
        val other = GifWorkspacePlacement(state, "other", listOf(first))

        assertTrue(home.canPlace(bounds, first.id))
        assertFalse(home.canPlace(bounds, duplicate.id))
        assertEquals(GifGridBounds(2, 0, 1, 1), home.findSpot())
        assertEquals(bounds, other.findSpot(first))
    }

    @Test
    fun removedPageAndGridChangeKeepTheRecordRecoverable() {
        val gif = GifWidget("gif", "content://example/source.gif", "removed", GifGridBounds(3, 0, 2, 2))
        val state = workspace()
        assertNull(GifWorkspacePlacement(state, gif.pageId, listOf(gif)).findSpot(gif))
        assertEquals(GifGridBounds(0, 0, 2, 2), GifWorkspacePlacement(state, "home", listOf(gif)).findSpot(gif))
    }

    private fun placement(state: LauncherUiState) = GifWorkspacePlacement(state, "home", emptyList())

    private fun workspace(vararg items: LauncherItem) = LauncherUiState(
        model = LauncherModel(
            items = items.toList(), pageCount = 2, defaultPage = 1, workspacePageIds = listOf("other", "home")
        ),
        prefs = LauncherPrefs(gridCols = 3, gridRows = 2),
        loaded = true
    )
}
