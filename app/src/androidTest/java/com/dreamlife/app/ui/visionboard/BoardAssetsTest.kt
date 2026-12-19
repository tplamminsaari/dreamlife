package com.dreamlife.app.ui.visionboard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.entity.BoardItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Guards the bundled-asset contract: [BoardItem.sourceUri] persists the asset NAME for
 * SHAPE/STAMP items, so names must stay stable and every name must resolve to a real
 * drawable resource.
 */
@RunWith(AndroidJUnit4::class)
class BoardAssetsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun allAssets_resolveToLoadableDrawables() {
        assertTrue(BoardAssets.all.isNotEmpty())
        BoardAssets.all.forEach { asset ->
            // getDrawable throws Resources.NotFoundException for a bad resource id.
            assertNotNull("Drawable missing for asset '${asset.name}'", context.getDrawable(asset.resId))
            assertEquals(asset, BoardAssets.byName(asset.name))
        }
    }

    @Test
    fun namesAreUniqueAndStable() {
        val names = BoardAssets.all.map { it.name }
        assertEquals("Asset names must be unique", names.size, names.toSet().size)
        // Renaming a constant breaks reads of existing rows and imported data.
        assertTrue(names.containsAll(listOf("circle", "square", "triangle", "star", "heart", "bolt")))
    }

    @Test
    fun shapesAndStampsPartitionAllAssets() {
        assertEquals(BoardAssets.all.size, BoardAssets.shapes.size + BoardAssets.stamps.size)
        assertTrue(BoardAssets.shapes.isNotEmpty())
        assertTrue(BoardAssets.stamps.isNotEmpty())
        assertTrue(BoardAssets.shapes.all { it.type == BoardItemType.SHAPE })
        assertTrue(BoardAssets.stamps.all { it.type == BoardItemType.STAMP })
    }

    @Test
    fun byName_returnsNullForUnknownAsset() {
        assertEquals(null, BoardAssets.byName("does-not-exist"))
        assertEquals(null, BoardAssets.byName(null))
    }
}
