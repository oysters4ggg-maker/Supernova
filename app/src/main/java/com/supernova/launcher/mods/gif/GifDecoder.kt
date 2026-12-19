package com.supernova.launcher.mods.gif

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal object GifDecoder {
    const val MAX_RENDER_EDGE = 960
    private const val MAX_ENCODED_BYTES = 8 * 1024 * 1024
    private const val MAX_SOURCE_EDGE = 4096
    private const val MAX_SOURCE_PIXELS = 8_000_000L

    class TooLarge : IOException()
    class NotGif : IOException()

    suspend fun decode(resolver: ContentResolver, uri: Uri, targetEdge: Int): Drawable =
        withContext(Dispatchers.IO) {
            val drawable = ImageDecoder.decodeDrawable(source(resolver, uri) { ensureActive() }) { decoder, info, _ ->
                configure(decoder, info, targetEdge)
            }
            if (drawable is AnimatedImageDrawable) drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            drawable
        }

    suspend fun firstFrame(resolver: ContentResolver, uri: Uri, targetEdge: Int): Bitmap =
        withContext(Dispatchers.IO) {
            ImageDecoder.decodeBitmap(source(resolver, uri) { ensureActive() }) { decoder, info, _ ->
                configure(decoder, info, targetEdge)
                // Decode only the first frame and keep its alpha channel.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }

    private fun source(resolver: ContentResolver, uri: Uri, checkCancelled: () -> Unit): ImageDecoder.Source {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val input = resolver.openInputStream(uri) ?: throw IOException("GIF could not be opened")
        val bytes = input.use { readLimited(it, MAX_ENCODED_BYTES, checkCancelled) }
        checkCancelled()
        return ImageDecoder.createSource(ByteBuffer.wrap(bytes))
    }

    private fun configure(decoder: ImageDecoder, info: ImageDecoder.ImageInfo, targetEdge: Int) {
        val width = info.size.width
        val height = info.size.height
        if (info.mimeType != "image/gif" || width <= 0 || height <= 0) throw NotGif()
        val longest = maxOf(width, height)
        if (longest > MAX_SOURCE_EDGE || width.toLong() * height > MAX_SOURCE_PIXELS) throw TooLarge()
        val target = targetEdge.coerceIn(1, MAX_RENDER_EDGE)
        if (longest > target) {
            val scale = target.toFloat() / longest
            decoder.setTargetSize(
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1)
            )
        }
    }

    // A documents provider can report no size, or an inaccurate size.
    // Limit the bytes actually read, even for those providers.
    internal fun readLimited(input: InputStream, limit: Int, checkCancelled: () -> Unit): ByteArray {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            checkCancelled()
            val count = input.read(buffer, 0, minOf(buffer.size, limit - bytes.size() + 1))
            if (count < 0) return bytes.toByteArray()
            if (count == 0) throw IOException("GIF stream did not make progress")
            if (count > limit - bytes.size()) throw TooLarge()
            bytes.write(buffer, 0, count)
        }
    }
}
