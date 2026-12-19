package com.dreamlife.app.ui.visionboard

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.dreamlife.app.data.ImageStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Decodes board images from app-private storage (see [ImageStore]) on an IO dispatcher.
 *
 * - [ImageDecoder] applies EXIF orientation automatically, so camera JPEGs render the
 *   right way up, and honors the power-of-two sample size computed by [BoardImageMath]
 *   (decoded longest edge is always <= [BoardImageMath.MAX_DIMENSION_PX]).
 * - Decoded bitmaps go through a bounded [LruCache] (1/8 of the heap) so recompositions
 *   never re-decode and total cached memory stays bounded.
 * - Decode failures (missing file, corrupt data) return null; the canvas renders a
 *   placeholder for those.
 *
 * Known limitation: the canvas composes every item unconditionally, so bitmaps of
 * composed items stay referenced even when evicted from the cache. True viewport
 * windowing (composing only visible items) is future work for very large boards.
 */
object BoardImageLoader {

    private val cache = object : LruCache<String, Bitmap>(maxSizeBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun maxSizeBytes(): Int = (Runtime.getRuntime().maxMemory() / 8).toInt()

    suspend fun load(path: String): ImageBitmap? = withContext(Dispatchers.IO) {
        cache.get(path)?.let { return@withContext it.asImageBitmap() }

        val file = File(path)
        if (!file.exists()) return@withContext null

        val bitmap = try {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                decoder.setTargetSampleSize(BoardImageMath.sampleSizeFor(longest))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return@withContext null

        cache.put(path, bitmap)
        bitmap.asImageBitmap()
    }

    /** Drops all cached bitmaps; called from Application.onTrimMemory under pressure. */
    fun clear() {
        cache.evictAll()
    }
}
