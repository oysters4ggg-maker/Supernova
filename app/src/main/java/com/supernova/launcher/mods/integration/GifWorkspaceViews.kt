package com.supernova.launcher.mods.integration

import android.view.View
import com.supernova.launcher.mods.GifWidget
import com.supernova.launcher.mods.gif.GifWidgetView

internal class GifWorkspaceViews(
    private val animations: GifPagePictures,
    private val stills: GifFirstFrames,
    private val editor: GifWorkspaceEditor,
    private val onMenu: (String) -> Unit
) {
    private class PageViews(val id: String) {
        val widgets = mutableMapOf<String, GifWidgetView>()
    }

    private val attached = mutableMapOf<View, PageViews>()

    fun show(pages: List<GifWorkspacePages.Page>, liveCanvas: View?, interactive: Boolean) {
        attached.keys.filter { canvas ->
            pages.none { it.canvas === canvas && it.id == attached[canvas]?.id }
        }.forEach { canvas -> attached.remove(canvas)?.widgets?.values?.forEach(GifWidgetView::release) }

        // Release/downgrade old views first, so a drawable never acquires
        // its new ImageView callback before the old one has let go.
        for (page in pages) {
            if (page.canvas !== liveCanvas) render(page, live = false, interactive = false)
        }
        pages.firstOrNull { it.canvas != null && it.canvas === liveCanvas }?.let {
            render(it, live = true, interactive)
        }
    }

    fun pause() {
        for (page in attached.values) page.widgets.values.forEach { it.play(false) }
    }

    fun clear() {
        for (page in attached.values) page.widgets.values.forEach(GifWidgetView::release)
        attached.clear()
    }

    private fun render(page: GifWorkspacePages.Page, live: Boolean, interactive: Boolean) {
        val canvas = page.canvas ?: return
        val widgets = attached.getOrPut(canvas) { PageViews(page.id) }.widgets
        widgets.keys.filter { id -> page.gifs.none { it.widget.id == id } }.forEach { widgets.remove(it)?.release() }
        for (placed in page.gifs) {
            val gif = placed.widget
            val animation = if (live) animations.drawable(gif) else null
            val still = stills[placed.firstFrame]
            if (animation == null && still == null) {
                widgets.remove(gif.id)?.release()
                continue
            }
            val image = widgets.getOrPut(gif.id) { GifWidgetView(canvas.context) { onMenu(gif.id) } }
            image.showImage(animation, still, interactive && animation != null)
            layout(image, canvas, page, gif, interactive)
        }
    }

    private fun layout(
        image: GifWidgetView, canvas: View, page: GifWorkspacePages.Page, gif: GifWidget, interactive: Boolean
    ) {
        val edit = editor.target
        val editing = interactive && gif.id == edit?.id
        val draft = if (editing) editor.preview else null
        val shown = image.showOn(canvas, draft ?: gif.bounds, page.columns, page.rows)
        image.play(shown && interactive && edit == null)
        if (shown && editing) editor.render(canvas, image, page.columns, page.rows)
    }
}
