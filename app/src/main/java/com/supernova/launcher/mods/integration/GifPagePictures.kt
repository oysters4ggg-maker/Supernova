package com.supernova.launcher.mods.integration

import android.graphics.drawable.Drawable
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.supernova.launcher.R
import com.supernova.launcher.mods.gif.GifDecoder
import com.supernova.launcher.mods.GifSource
import com.supernova.launcher.mods.GifWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class GifPagePictures(
    private val activity: AppCompatActivity,
    private val root: View,
    private val decoder: Mutex
) {
    data class Request(val id: String, val source: GifSource, val edge: Int)

    private class Picture(val source: GifSource) {
        var drawable: Drawable? = null
        var attemptedEdge = 0
    }

    private val pictures = mutableMapOf<String, Picture>()
    private var requested: List<Request>? = null
    private var job: Job? = null
    private var frozen = false

    fun drawable(gif: GifWidget): Drawable? = pictures[gif.id]?.takeIf { it.source == gif.file }?.drawable

    fun failed(gif: GifWidget): Boolean = pictures[gif.id]?.let {
        it.source == gif.file && it.attemptedEdge != 0 && it.drawable == null
    } == true

    fun load(requests: List<Request>, editing: Boolean, active: Boolean) {
        frozen = editing
        if (!active && job != null) pause()
        if (active && requests == requested) return
        pictures.entries.removeAll { (id, picture) -> requests.none { it.id == id && it.source == picture.source } }
        if (editing || !active) return
        requested = requests
        job?.cancel()
        job = activity.lifecycleScope.launch {
            for (request in requests) {
                val picture = pictures.getOrPut(request.id) { Picture(request.source) }
                val keepFrame = frozen && picture.drawable != null
                if (picture.attemptedEdge == request.edge) continue
                if (keepFrame) requested = null else decode(request, picture)
            }
        }
    }

    fun pause() {
        job?.cancel()
        job = null
        requested = null
    }

    fun clear() {
        pause()
        pictures.clear()
    }

    private suspend fun decode(request: Request, picture: Picture) {
        try {
            val drawable = decoder.withLock {
                GifDecoder.decode(activity.contentResolver, request.source.uri.toUri(), request.edge)
            }
            if (frozen && picture.drawable != null) {
                requested = null
                return
            }
            picture.drawable = drawable
            picture.attemptedEdge = request.edge
            root.invalidate()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Don't keep reopening a revoked or invalid document on redraw.
            picture.attemptedEdge = request.edge
            Toast.makeText(activity, R.string.mods_file_error, Toast.LENGTH_SHORT).show()
            root.invalidate()
        }
    }
}
