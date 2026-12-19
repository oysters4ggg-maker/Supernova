package com.supernova.launcher.mods.integration

import com.supernova.launcher.data.WorkspaceGeometry
import com.supernova.launcher.mods.GifWidget
import com.supernova.launcher.mods.gif.GifGridBounds
import com.supernova.launcher.ui.LauncherUiState

internal const val MAX_GIFS_PER_PAGE = 6

internal class GifWorkspacePlacement(
    private val state: LauncherUiState, pageId: String, widgets: List<GifWidget>
) {
    val page = state.model.workspacePageIds.indexOf(pageId)
    private val columns = state.prefs.gridCols
    private val rows = state.prefs.gridRows
    private val onPage = widgets.filter { it.pageId == pageId }

    fun canPlace(bounds: GifGridBounds, exceptId: String? = null): Boolean {
        if (!state.loaded || page < 0 || !bounds.fits(columns, rows)) return false
        val rect = WorkspaceGeometry.cellRect(bounds.column, bounds.row, bounds.width, bounds.height)
        return onPage.none { it.id != exceptId && it.bounds.overlaps(bounds) } &&
            WorkspaceGeometry.idsOverlapping(state.model, page, rect, columns, rows).isEmpty()
    }

    fun hasRoomForAnother(exceptId: String? = null): Boolean =
        onPage.count { it.id != exceptId } < MAX_GIFS_PER_PAGE

    fun findSpot(previous: GifWidget? = null): GifGridBounds? {
        val id = previous?.id
        if (!state.loaded || page < 0 || !hasRoomForAnother(id)) return null
        val preferred = previous?.bounds ?: GifGridBounds(0, 0, 2, 2)
        return if (canPlace(preferred, id)) preferred else {
            firstFree(preferred.width, preferred.height, id) ?: firstFree(1, 1, id)
        }
    }

    private fun firstFree(width: Int, height: Int, exceptId: String?): GifGridBounds? {
        for (row in 0..(rows - height)) {
            for (column in 0..(columns - width)) {
                val bounds = GifGridBounds(column, row, width, height)
                if (canPlace(bounds, exceptId)) return bounds
            }
        }
        return null
    }
}
