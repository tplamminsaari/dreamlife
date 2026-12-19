package com.dreamlife.app.data

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ImageStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = ImageStore(context)

    @Test
    fun copyToPrivateStorage_copiesContentIntoFilesDir() {
        val source = File(context.cacheDir, "image-store-test-src").apply { writeText("fake-bytes") }
        try {
            val copy = store.copyToPrivateStorage(Uri.fromFile(source))
            try {
                assertTrue(copy.exists())
                assertEquals("fake-bytes", copy.readText())
                assertTrue(
                    "Copy must live in app-private storage",
                    copy.absolutePath.startsWith(File(context.filesDir, "board_images").absolutePath)
                )
                // file:// URIs carry no mime type, so the extension falls back to jpg.
                assertEquals("jpg", copy.extension)
            } finally {
                copy.delete()
            }
        } finally {
            source.delete()
        }
    }

    @Test
    fun copyToPrivateStorage_throwsForUnreadableUri() {
        try {
            store.copyToPrivateStorage(Uri.parse("content://nonexistent.invalid/authority/missing"))
            fail("Expected an exception for an unreadable URI")
        } catch (expected: Exception) {
            // FileNotFoundException from the resolver, or our own IllegalArgumentException.
        }
    }
}
