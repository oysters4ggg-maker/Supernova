package com.supernova.launcher.mods.integration

import android.graphics.Bitmap
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.supernova.launcher.mods.GifSource
import com.supernova.launcher.mods.gif.GifDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class GifFirstFrames(
    private val activity: AppCompatActivity,
    private val root: View,
    private val decoder: Mutex
) {
    data class Request(val source: GifSource, val edge: Int)

    // A null value records a failed attempt until the source leaves this window.
    private val frames = mutableMapOf<Request, Bitmap?>()
    private var wanted = emptyList<Request>()
    private var loading: Request? = null
    private var job: Job? = null

    operator fun get(request: Request): Bitmap? = frames[request]

    fun update(next: List<Request>, active: Boolean) {
        if (next != wanted) {
            wanted = next
            frames.keys.retainAll(next.toSet())
        }
        if (!active || loading !in wanted) pause()
        if (active && job == null && wanted.any { it !in frames }) {
            job = activity.lifecycleScope.launch {
                var request = wanted.firstOrNull { it !in frames }
                while (request != null) {
                    loading = request
                    val bitmap = decode(request)
                    frames[request] = bitmap
                    if (bitmap != null) root.invalidate()
                    request = wanted.firstOrNull { it !in frames }
                }
                loading = null
            }
        }
    }

    fun pause() {
        job?.cancel()
        job = null
        loading = null
    }

    fun clear() = update(emptyList(), active = false)

    private suspend fun decode(request: Request): Bitmap? = try {
        decoder.withLock {
            GifDecoder.firstFrame(activity.contentResolver, request.source.uri.toUri(), request.edge)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // The active animation loader reports unreadable files.
        null
    }
}
