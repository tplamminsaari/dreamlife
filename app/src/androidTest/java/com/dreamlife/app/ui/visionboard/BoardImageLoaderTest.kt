package com.dreamlife.app.ui.visionboard

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Instrumented decode-path tests for [BoardImageLoader] (the pure sampling math is
 *  covered on the JVM by [BoardImageMathTest]). */
@RunWith(AndroidJUnit4::class)
class BoardImageLoaderTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun createPng(width: Int, height: Int, name: String): File {
        val file = File(context.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file
    }

    @Test
    fun load_downsamplesLargeImagesToTheCap() = runBlocking {
        val file = createPng(2000, 1500, "loader-large.png")
        try {
            val bitmap = BoardImageLoader.load(file.absolutePath)
            assertNotNull(bitmap)
            assertTrue("decoded width ${bitmap!!.width} exceeds the cap", bitmap.width <= BoardImageMath.MAX_DIMENSION_PX)
            assertTrue("decoded height ${bitmap.height} exceeds the cap", bitmap.height <= BoardImageMath.MAX_DIMENSION_PX)
        } finally {
            file.delete()
        }
    }

    @Test
    fun load_smallImagesDecodeAtFullSize() = runBlocking {
        val file = createPng(200, 100, "loader-small.png")
        try {
            val bitmap = BoardImageLoader.load(file.absolutePath)
            assertNotNull(bitmap)
            assertEquals(200, bitmap!!.width)
            assertEquals(100, bitmap.height)
        } finally {
            file.delete()
        }
    }

    @Test
    fun load_missingFileReturnsNull() = runBlocking {
        assertNull(BoardImageLoader.load("/nonexistent/missing.png"))
    }
}
