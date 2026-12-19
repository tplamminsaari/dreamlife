package com.dreamlife.app.ui.visionboard

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.dreamlife.app.data.ImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decodes board images from app-private storage (see [ImageStore]) on an IO dispatcher,
 * downsampled so a full-screen photo cannot OOM the canvas. Decode failures (missing
 * file, corrupt data) return null; the canvas renders a placeholder for those.
 */
object BoardImageLoader {

    /** Longest edge of the decoded bitmap, in px. */
    const val MAX_DIMENSION_PX = 1024

    suspend fun load(path: String): ImageBitmap? = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        // Power-of-two downsample: the decoder skips pixels cheaply this way.
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (longest / (sampleSize * 2) >= MAX_DIMENSION_PX) sampleSize *= 2

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeFile(path, options)?.asImageBitmap()
    }
}
