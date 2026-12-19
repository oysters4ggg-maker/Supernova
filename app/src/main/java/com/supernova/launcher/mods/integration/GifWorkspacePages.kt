package com.supernova.launcher.mods.integration

import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.supernova.launcher.R
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.mods.GifWidget
import com.supernova.launcher.mods.gif.GifDecoder
import com.supernova.launcher.ui.LauncherUiState
import com.supernova.launcher.ui.WorkspacePagerAdapter
import com.supernova.launcher.ui.cellSize
import kotlin.math.sqrt

internal class GifWorkspacePages(
    private val pager: ViewPager2,
    private val adapter: WorkspacePagerAdapter
) {
    data class PlacedGif(val widget: GifWidget, val firstFrame: GifFirstFrames.Request)

    data class Page(
        val position: Int, val id: String, val canvas: View?, val columns: Int, val rows: Int, val gifs: List<PlacedGif>
    ) {
        fun animationRequests(): List<GifPagePictures.Request> {
            val view = canvas ?: return emptyList()
            val width = cellSize(view.width, columns)
            val height = cellSize(view.height, rows)
            val maxEdge = (GifDecoder.MAX_RENDER_EDGE / sqrt(gifs.size.coerceAtLeast(1).toDouble())).toInt()
            return gifs.map { placed ->
                val gif = placed.widget
                val pixels = maxOf(gif.bounds.width * width, gif.bounds.height * height)
                val stepped = (pixels + DECODE_STEP - 1) / DECODE_STEP * DECODE_STEP
                GifPagePictures.Request(gif.id, placed.firstFrame.source, stepped.coerceAtMost(maxEdge))
            }
        }
    }

    data class Window(val pages: List<Page>, val settled: Page?)

    private data class Grid(val model: LauncherModel, val columns: Int, val rows: Int, val gifs: List<GifWidget>)
    private var grid: Grid? = null
    private val placements = mutableMapOf<String, List<PlacedGif>>()

    fun window(state: LauncherUiState, gifs: List<GifWidget>, moving: Boolean): Window {
        val recycler = pager.getChildAt(0) as? RecyclerView ?: return Window(emptyList(), null)
        val visible = recycler.visiblePositions()
        val positions = gifPageWindow(pager.currentItem, visible, moving, adapter.itemCount)
        val current = Grid(state.model, state.prefs.gridCols, state.prefs.gridRows, gifs)
        if (grid != current) {
            grid = current
            placements.clear()
        }
        val pages = positions.mapNotNull { position ->
            val page = adapter.realPage(position)
            val id = current.model.workspacePageIds.getOrNull(page)
            if (id == null || adapter.isAddPage(position)) null else {
                val placed = placements.getOrPut(id) {
                    val placement = GifWorkspacePlacement(state, id, gifs)
                    gifs.filter { it.pageId == id && placement.canPlace(it.bounds, it.id) }.map {
                        PlacedGif(it, GifFirstFrames.Request(it.file, FIRST_FRAME_EDGE))
                    }
                }
                val canvas = recycler.findViewHolderForAdapterPosition(position)?.itemView
                    ?.findViewById<View>(R.id.workspaceCanvas)?.takeIf {
                        val measured = it.width > 0 && it.height > 0
                        measured && it.isShown && it.getTag(R.id.tag_page) == page
                    }
                Page(position, id, canvas, current.columns, current.rows, placed)
            }
        }
        val settled = pages.firstOrNull {
            !moving && it.position == pager.currentItem && it.position in visible && it.canvas != null
        }
        return Window(pages, settled)
    }

    private companion object {
        const val FIRST_FRAME_EDGE = 256
        const val DECODE_STEP = 128
    }
}

private fun RecyclerView.visiblePositions(): IntRange {
    val layout = layoutManager as? LinearLayoutManager ?: return IntRange.EMPTY
    val first = layout.findFirstVisibleItemPosition()
    return if (first == RecyclerView.NO_POSITION) IntRange.EMPTY else first..layout.findLastVisibleItemPosition()
}
