package com.dreamlife.app.ui.visionboard

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.repository.BoardRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Wiring tests for the canvas gesture layers: real touch input through the actual
 * graphicsLayer/pointerInput modifier stack, asserting the offsets the ViewModel
 * stores. The pure-math tests cannot see this wiring — these pin the coordinate
 * contract end to end:
 *
 * - pointer deltas arrive inverse-transformed by every graphicsLayer between the
 *   detector and the root, so detectors must sit INSIDE both the board container
 *   layer and the item layer (modifier order: graphicsLayer before pointerInput);
 * - the stored dp delta must make the item follow the finger 1:1 on screen:
 *   deltaDp = screenDeltaPx / (boardScale * density), independent of the item's own
 *   scale and rotation;
 * - dragging an item must not pan the board (the child consumes, the parent cancels).
 *
 * Swipes are injected in root (screen) space via [onRoot], starting at the item's
 * actual on-screen bounds, so the assertion fails if any layer's transform or the
 * modifier order is wrong.
 */
@RunWith(AndroidJUnit4::class)
class VisionboardCanvasTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var repository: BoardRepository
    private lateinit var viewModel: VisionboardViewModel
    private lateinit var store: ViewModelStore
    private var density: Float = 1f

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = BoardRepository(db.boardItemDao())
        store = ViewModelStore()
        val factory = viewModelFactory {
            initializer { VisionboardViewModel(repository, persistDebounceMs = 50L) }
        }
        viewModel = ViewModelProvider(store, factory)[VisionboardViewModel::class.java]
        composeTestRule.setContent {
            VisionboardCanvas(viewModel = viewModel, onBoardInteract = {})
        }
        density = composeTestRule.density.density
    }

    @After
    fun tearDown() {
        // Only cancel the scope — the (in-memory) DB is intentionally NOT closed
        // here. Room's flow collection cleanup runs asynchronously on the query
        // executor, and closing the DB immediately after store.clear() races it
        // (IllegalStateException from removeObserver crashes the whole
        // instrumentation process). The in-memory instance is per-test and
        // harmless once the process moves on.
        store.clear()
    }

    /** Adds a text item at the board center and returns its id. */
    private fun addCenteredItem(): String {
        composeTestRule.runOnIdle { viewModel.addTextItem(defaultText = "Test", density = density) }
        composeTestRule.waitUntil(5_000) { viewModel.items.value.isNotEmpty() }
        return viewModel.items.value.first().id
    }

    /** Center of the item's on-screen bounds, in root (screen) px. */
    private fun itemCenterPx(id: String): Offset {
        val bounds = composeTestRule.onNodeWithTag("board_item_$id").getBoundsInRoot()
        return with(composeTestRule.density) {
            Offset(
                ((bounds.left + bounds.right) / 2).toPx(),
                ((bounds.top + bounds.bottom) / 2).toPx()
            )
        }
    }

    /** Swipes the item on screen by [deltaPx], starting at its actual bounds center. */
    private fun swipeItem(id: String, deltaPx: Offset) {
        composeTestRule.onNodeWithTag("board_item_$id").assertExists()
        val centerPx = itemCenterPx(id)
        composeTestRule.onRoot().performTouchInput {
            down(centerPx)
            moveBy(deltaPx)
            up()
        }
        composeTestRule.waitForIdle()
    }

    /** Enters edit mode; item gesture detectors are installed only there. */
    private fun enterEditMode() {
        composeTestRule.runOnIdle { viewModel.setEditMode(true) }
    }

    /** Two-finger pinch centered on [c], spreading finger gaps 40px -> 120px (3x). */
    private fun pinchAt(c: Offset) {
        composeTestRule.onRoot().performTouchInput {
            down(0, c - Offset(40f, 0f))
            down(1, c + Offset(40f, 0f))
            moveTo(0, c - Offset(120f, 0f))
            moveTo(1, c + Offset(120f, 0f))
            up(0)
            up(1)
        }
        composeTestRule.waitForIdle()
    }

    /** Two-finger pinch centered on the item, spreading finger gaps 40px -> 120px (3x). */
    private fun pinchItem(id: String) = pinchAt(itemCenterPx(id))

    /** Two-finger ~90-degree rotation around [c], finger distance kept constant. */
    private fun rotateAt(c: Offset) {
        composeTestRule.onRoot().performTouchInput {
            down(0, c - Offset(40f, 0f))
            down(1, c + Offset(40f, 0f))
            moveTo(0, c - Offset(0f, 40f))
            moveTo(1, c + Offset(0f, 40f))
            up(0)
            up(1)
        }
        composeTestRule.waitForIdle()
    }

    private fun itemOffset(id: String): Offset {
        val item = viewModel.items.value.first { it.id == id }
        return Offset(item.offsetX, item.offsetY)
    }

    /** 10% + 2dp: absorbs touch-slop edge effects without hiding a factor-2 error. */
    private fun tolerance(expected: Float): Float = expected * 0.1f + 2f

    private suspend fun awaitStoredOffsetX(id: String, expected: Float) = withTimeout(5_000) {
        while (true) {
            val stored = repository.getItemById(id)
            if (stored != null && abs(stored.offsetX - expected) <= tolerance(expected)) {
                return@withTimeout
            }
            delay(20)
        }
    }

    @Test
    fun itemDrag_boardScale1_itemScale1_followsFinger() = runBlocking {
        val id = addCenteredItem()
        enterEditMode()
        composeTestRule.waitForIdle()

        swipeItem(id, Offset(240f, 0f))

        val expectedX = 240f / density
        assertEquals(expectedX, itemOffset(id).x, tolerance(expectedX))
        assertEquals(0f, itemOffset(id).y, 2f)
        // Dragging an item must not pan the board: the child consumes the gesture.
        assertEquals(Offset.Zero, viewModel.boardPan.value)
        awaitStoredOffsetX(id, expectedX)
    }

    @Test
    fun itemDrag_boardScale2_movesHalfInBoardUnits() = runBlocking {
        val id = addCenteredItem()
        enterEditMode()
        // Zoom the board 2x around its center; with pan == 0 and focal == center the
        // result is scale 2 / pan 0 regardless of the exact center value used here.
        composeTestRule.runOnIdle {
            viewModel.onBoardGesture(
                pan = Offset.Zero, zoom = 2f,
                focalScreen = Offset(500f, 500f), center = Offset(500f, 500f)
            )
        }
        composeTestRule.waitForIdle()

        swipeItem(id, Offset(240f, 0f))

        // Same screen swipe at board scale 2 -> half the board-unit (dp) delta.
        val expectedX = 120f / density
        assertEquals(expectedX, itemOffset(id).x, tolerance(expectedX))
        assertEquals(0f, itemOffset(id).y, 2f)
        awaitStoredOffsetX(id, expectedX)
    }

    @Test
    fun itemDrag_itemScale2Rotation90_stillFollowsFinger() = runBlocking {
        val id = addCenteredItem()
        enterEditMode()
        composeTestRule.runOnIdle {
            viewModel.onItemTransform(id, Offset.Zero, zoom = 2f, rotation = 90f, density = density)
        }
        composeTestRule.waitForIdle()

        swipeItem(id, Offset(240f, 0f))

        // The item's own scale/rotation must cancel out of the conversion: the item
        // still follows the finger 1:1 on screen. A wrong modifier order (detector
        // outside the item layer) would store a rotated, double-scaled delta here.
        val expectedX = 240f / density
        assertEquals(expectedX, itemOffset(id).x, tolerance(expectedX))
        assertEquals(0f, itemOffset(id).y, 2f)
        awaitStoredOffsetX(id, expectedX)
    }

    @Test
    fun boardPan_emptySpace_pansByScreenDelta() = runBlocking {
        addCenteredItem()
        composeTestRule.waitForIdle()

        // Swipe on empty space (top-left corner, far from the centered item).
        composeTestRule.onRoot().performTouchInput {
            down(Offset(100f, 100f))
            moveBy(Offset(150f, 80f))
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(150f, viewModel.boardPan.value.x, 15f)
        assertEquals(80f, viewModel.boardPan.value.y, 15f)
    }

    /** Writes a real PNG of [width]x[height] to the cache dir and returns its path.
     *  [name] must differ between tests: BoardImageLoader caches decoded bitmaps by path. */
    private fun createTestImage(width: Int = 64, height: Int = 48, name: String = "canvas-test-image.png"): String {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File(context.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.RED)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.absolutePath
    }

    @Test
    fun imageItem_rendersDecodedBitmap() = runBlocking {
        val path = createTestImage()
        composeTestRule.runOnIdle { viewModel.addImageItem(path, density) }
        composeTestRule.waitUntil(5_000) { viewModel.items.value.isNotEmpty() }

        // The async decode completes and the Image semantics node appears.
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithContentDescription("Pinned image")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun imageItem_cardMatchesImageAspectRatio() = runBlocking {
        // 16:9 image: the card must be clearly landscape, not the old square.
        val path = createTestImage(160, 90, "canvas-test-wide.png")
        composeTestRule.runOnIdle { viewModel.addImageItem(path, density) }
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithContentDescription("Pinned image")
                .fetchSemanticsNodes().isNotEmpty()
        }

        val bounds = composeTestRule.onNodeWithContentDescription("Pinned image").getBoundsInRoot()
        val ratio = (bounds.right - bounds.left) / (bounds.bottom - bounds.top)
        // Content 200x112.5dp + 16dp frame -> ~1.68; a square card would be 1.0.
        assertTrue("16:9 card should be landscape, ratio=$ratio", ratio > 1.3f)
        assertTrue("16:9 card should stay near the image ratio, ratio=$ratio", ratio < 2.2f)
    }

    @Test
    fun imageItem_extremeAspectRatioIsClamped() = runBlocking {
        // 8:1 panorama: unclamped content would be 8:1 (~6.9 with frame);
        // clamped to 4:1 content (200x50dp) -> ~3.27 with frame.
        val path = createTestImage(800, 100, "canvas-test-pano.png")
        composeTestRule.runOnIdle { viewModel.addImageItem(path, density) }
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithContentDescription("Pinned image")
                .fetchSemanticsNodes().isNotEmpty()
        }

        val bounds = composeTestRule.onNodeWithContentDescription("Pinned image").getBoundsInRoot()
        val ratio = (bounds.right - bounds.left) / (bounds.bottom - bounds.top)
        assertTrue("extreme panorama must be clamped, ratio=$ratio", ratio < 4.5f)
        assertTrue("extreme panorama should still be clearly landscape, ratio=$ratio", ratio > 2.5f)
    }

    @Test
    fun imageItem_showsPlaceholderWhenFileMissing() = runBlocking {
        composeTestRule.runOnIdle { viewModel.addImageItem("/nonexistent/missing.png", density) }
        composeTestRule.waitUntil(5_000) { viewModel.items.value.isNotEmpty() }

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("Image unavailable")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun shapeItem_rendersBundledAsset() = runBlocking {
        val star = BoardAssets.byName("star")!!
        composeTestRule.runOnIdle { viewModel.addAssetItem(star, density) }
        composeTestRule.waitUntil(5_000) { viewModel.items.value.isNotEmpty() }

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithContentDescription("Star")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun viewingMode_itemDrag_pansBoardInsteadOfMovingItem() = runBlocking {
        val id = addCenteredItem() // default mode is viewing
        composeTestRule.waitForIdle()

        swipeItem(id, Offset(240f, 0f))

        // No item detectors exist in viewing mode, so the drag reached the board.
        assertEquals(Offset.Zero, itemOffset(id))
        assertEquals(240f, viewModel.boardPan.value.x, tolerance(240f))
        assertEquals(0f, viewModel.boardPan.value.y, 2f)
        assertEquals(1f, viewModel.boardScale.value, 0.001f)
    }

    @Test
    fun viewingMode_pinchOnItem_zoomsBoardNotItem() = runBlocking {
        val id = addCenteredItem()
        composeTestRule.waitForIdle()

        pinchItem(id)

        assertEquals(1f, viewModel.items.value.first { it.id == id }.scale, 0.001f)
        assertEquals(3f, viewModel.boardScale.value, tolerance(3f))
    }

    @Test
    fun editMode_pinchOnItem_resizesItemNotBoard() = runBlocking {
        val id = addCenteredItem()
        enterEditMode()
        composeTestRule.waitForIdle()

        pinchItem(id)

        // Permanent regression test for the scratch investigation that first
        // measured this: a 3x pinch scales the item 3x and leaves the board alone.
        assertEquals(3f, viewModel.items.value.first { it.id == id }.scale, tolerance(3f))
        assertEquals(1f, viewModel.boardScale.value, 0.001f)
        assertEquals(0f, viewModel.boardPan.value.x, 1f)
        assertEquals(0f, viewModel.boardPan.value.y, 1f)
    }

    @Test
    fun editMode_pinchOnEmptyWithSelection_resizesSelectedItemNotBoard() = runBlocking {
        val id = addCenteredItem() // auto-selected
        enterEditMode()
        composeTestRule.waitForIdle()

        pinchAt(Offset(100f, 100f)) // empty top-left corner, far from the centered item

        assertEquals(3f, viewModel.items.value.first { it.id == id }.scale, tolerance(3f))
        // Routed to the item, so the board transform is never touched.
        assertEquals(1f, viewModel.boardScale.value, 0.001f)
        assertEquals(Offset.Zero, viewModel.boardPan.value)
    }

    @Test
    fun editMode_pinchOnEmptyWithoutSelection_zoomsBoard() = runBlocking {
        val id = addCenteredItem()
        enterEditMode()
        composeTestRule.runOnIdle { viewModel.selectItem(null) }
        composeTestRule.waitForIdle()

        pinchAt(Offset(100f, 100f))

        assertEquals(1f, viewModel.items.value.first { it.id == id }.scale, 0.001f)
        assertEquals(3f, viewModel.boardScale.value, tolerance(3f))
    }

    @Test
    fun editMode_pinchOnUnselectedItemWithoutSelection_zoomsBoard() = runBlocking {
        val id = addCenteredItem()
        enterEditMode()
        composeTestRule.runOnIdle { viewModel.selectItem(null) }
        composeTestRule.waitForIdle()

        pinchItem(id) // directly over the item, but nothing is selected

        assertEquals(1f, viewModel.items.value.first { it.id == id }.scale, 0.001f)
        assertEquals(3f, viewModel.boardScale.value, tolerance(3f))
    }

    @Test
    fun editMode_pinchOnUnselectedItemWithOtherSelected_transformsSelectedItem() = runBlocking {
        val first = addCenteredItem()
        enterEditMode()
        // Move the first item away from the center so the second add does not overlap.
        swipeItem(first, Offset(400f, 0f))
        composeTestRule.runOnIdle { viewModel.addTextItem(defaultText = "Test2", density = density) }
        composeTestRule.waitUntil(5_000) { viewModel.items.value.size == 2 }
        val second = viewModel.items.value.first { it.id != first }.id // auto-selected
        composeTestRule.runOnIdle { viewModel.selectItem(first) }
        composeTestRule.waitForIdle()

        pinchItem(second) // over the UNSELECTED item

        // Routing is by selection: the SELECTED item is resized...
        assertEquals(3f, viewModel.items.value.first { it.id == first }.scale, tolerance(3f))
        // ...the touched item is untouched, and the board does not zoom.
        assertEquals(1f, viewModel.items.value.first { it.id == second }.scale, 0.001f)
        assertEquals(1f, viewModel.boardScale.value, 0.001f)
    }

    @Test
    fun editMode_rotateOnEmptyWithSelection_rotatesSelectedItem() = runBlocking {
        val id = addCenteredItem()
        enterEditMode()
        composeTestRule.waitForIdle()

        rotateAt(Offset(100f, 100f))

        val rotation = viewModel.items.value.first { it.id == id }.rotation
        // Sign depends on the injected finger order; the magnitude must be ~90 degrees.
        assertTrue("rotation=$rotation", abs(rotation - 90f) < 15f || abs(rotation - 270f) < 15f)
        assertEquals(1f, viewModel.boardScale.value, 0.001f)
    }

    @Test
    fun editMode_dragOnEmptyWithSelection_stillPansBoard() = runBlocking {
        val id = addCenteredItem()
        enterEditMode()
        composeTestRule.waitForIdle()

        composeTestRule.onRoot().performTouchInput {
            down(Offset(100f, 100f))
            moveBy(Offset(150f, 80f))
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(150f, viewModel.boardPan.value.x, 15f)
        assertEquals(80f, viewModel.boardPan.value.y, 15f)
        assertEquals(Offset.Zero, itemOffset(id))
    }

    @Test
    fun editMode_dragOnUnselectedItem_pansBoard() = runBlocking {
        val id = addCenteredItem()
        enterEditMode()
        composeTestRule.runOnIdle { viewModel.selectItem(null) }
        composeTestRule.waitForIdle()

        swipeItem(id, Offset(240f, 0f))

        // Documents the routing change: manipulating an object requires selecting it.
        assertEquals(Offset.Zero, itemOffset(id))
        assertEquals(240f, viewModel.boardPan.value.x, tolerance(240f))
    }
}
