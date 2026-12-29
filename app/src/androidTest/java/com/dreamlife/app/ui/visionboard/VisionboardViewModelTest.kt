package com.dreamlife.app.ui.visionboard

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.repository.BoardRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** ViewModel behavior against a real (file-backed) Room database on the emulator. */
@RunWith(AndroidJUnit4::class)
class VisionboardViewModelTest {

    private companion object {
        const val DEBOUNCE_MS = 80L
    }

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: BoardRepository
    private lateinit var store: ViewModelStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // A unique file per test: the previous test's DB instance is deliberately
        // left open (see tearDown), so a shared name would mean deleting a file
        // that a live Room instance still holds.
        val dbName = "visionboard-vm-test-${UUID.randomUUID()}.db"
        db = Room.databaseBuilder(context, AppDatabase::class.java, dbName).build()
        repository = BoardRepository(db.boardItemDao())
        store = ViewModelStore()
    }

    @After
    fun tearDown() {
        // Only cancel the scope — the DB is intentionally NOT closed here. Room's
        // flow collection cleanup runs asynchronously on the query executor, and
        // closing the DB immediately after store.clear() races it
        // (IllegalStateException from removeObserver crashes the whole
        // instrumentation process). The open instance is harmless: each test uses
        // its own database file.
        store.clear()
    }

    /** Store-backed so [tearDown] can cancel the viewModelScope. */
    private fun viewModel(debounceMs: Long = DEBOUNCE_MS): VisionboardViewModel {
        val factory = viewModelFactory {
            initializer { VisionboardViewModel(repository, persistDebounceMs = debounceMs) }
        }
        return ViewModelProvider(store, factory)[VisionboardViewModel::class.java]
    }

    /** Editing-behavior tests run in edit mode; viewing mode has its own tests. */
    private fun viewModelInEditMode(debounceMs: Long = DEBOUNCE_MS): VisionboardViewModel =
        viewModel(debounceMs).also { it.setEditMode(true) }

    /** Polls until [predicate] holds instead of fixed sleeps (no flakes on loaded emulators). */
    private suspend fun awaitUntil(predicate: suspend () -> Boolean) = withTimeout(5_000) {
        while (!predicate()) delay(20)
    }

    @Test
    fun itemTransform_persistsAfterDebounce() = runBlocking {
        repository.upsertItem(BoardItem(id = "b3", type = BoardItemType.TEXT, text = "VM"))
        // Longer debounce so the "not yet persisted" assertion cannot flake.
        val viewModel = viewModel(debounceMs = 500L)
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.onItemTransform("b3", Offset(100f, 50f), zoom = 2f, rotation = 30f, density = 1f)

        // Debounce has not elapsed: Room still has the original values...
        assertEquals(0f, repository.getItemById("b3")?.offsetX ?: -1f, 0.001f)
        // ...but the in-memory state already reflects the gesture.
        assertEquals(100f, viewModel.items.value.first { it.id == "b3" }.offsetX, 0.001f)

        awaitUntil { repository.getItemById("b3")?.offsetX == 100f }
        val saved = repository.getItemById("b3")!!
        assertEquals(50f, saved.offsetY, 0.001f)
        assertEquals(2f, saved.scale, 0.001f)
        assertEquals(30f, saved.rotation, 0.001f)
    }

    @Test
    fun itemTransform_convertsLocalPanByItemScaleAndRotation() = runBlocking {
        // Item at 2x scale, rotated 90 degrees: local (10, 0) -> board (0, 20).
        repository.upsertItem(
            BoardItem(id = "b4", type = BoardItemType.TEXT, text = "T", scale = 2f, rotation = 90f)
        )
        val viewModel = viewModel()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.onItemTransform("b4", Offset(10f, 0f), zoom = 1f, rotation = 0f, density = 1f)
        awaitUntil { repository.getItemById("b4")?.offsetY == 20f }

        val saved = repository.getItemById("b4")!!
        assertEquals(0f, saved.offsetX, 0.001f)
        assertEquals(20f, saved.offsetY, 0.001f)
    }

    @Test
    fun itemTransform_storesDpNotPx() = runBlocking {
        repository.upsertItem(BoardItem(id = "b6", type = BoardItemType.TEXT, text = "Dense"))
        val viewModel = viewModel()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        // At density 2, a 100 px local drag (scale 1, no rotation) stores 50 dp.
        viewModel.onItemTransform("b6", Offset(100f, 0f), zoom = 1f, rotation = 0f, density = 2f)
        awaitUntil { repository.getItemById("b6")?.offsetX == 50f }
    }

    @Test
    fun multiItemEdits_bothPersisted() = runBlocking {
        // Regression: a single shared persist job used to let editing item B cancel
        // item A's pending write, silently losing A's transform on restart.
        repository.upsertItems(
            listOf(
                BoardItem(id = "a", type = BoardItemType.TEXT, text = "A"),
                BoardItem(id = "b", type = BoardItemType.TEXT, text = "B")
            )
        )
        val viewModel = viewModel()
        awaitUntil { viewModel.items.value.size == 2 }

        viewModel.onItemTransform("a", Offset(10f, 0f), zoom = 1f, rotation = 0f, density = 1f)
        delay(20) // within the debounce window: B's edit must not cancel A's flush
        viewModel.onItemTransform("b", Offset(0f, 20f), zoom = 1f, rotation = 0f, density = 1f)

        awaitUntil {
            repository.getItemById("a")?.offsetX == 10f && repository.getItemById("b")?.offsetY == 20f
        }
    }

    @Test
    fun addTextItem_createsAtBoardCenterOnTopAndSelects() = runBlocking {
        val viewModel = viewModel()

        viewModel.addTextItem(defaultText = "New idea", density = 1f)
        awaitUntil { repository.getAllItemsSnapshot().isNotEmpty() }

        val items = repository.getAllItemsSnapshot()
        assertEquals(1, items.size)
        assertEquals(BoardItemType.TEXT, items[0].type)
        assertEquals("New idea", items[0].text)
        assertEquals(1f, items[0].zIndex, 0.001f)
        assertEquals(items[0].id, viewModel.selectedId.value)
        // Board at rest (pan=0, scale=1): board center is the origin.
        assertEquals(0f, items[0].offsetX, 0.001f)
        assertEquals(0f, items[0].offsetY, 0.001f)
    }

    @Test
    fun addTextItem_placesAtBoardCenterUnderPanAndZoom() = runBlocking {
        val viewModel = viewModel()
        val center = Offset(500f, 500f)
        // Zoom first (focal == center keeps pan at 0), then pan: scale 2, pan (100, 50).
        viewModel.onBoardGesture(pan = Offset.Zero, zoom = 2f, focalScreen = center, center = center)
        viewModel.onBoardGesture(pan = Offset(100f, 50f), zoom = 1f, focalScreen = center, center = center)
        assertEquals(Offset(100f, 50f), viewModel.boardPan.value)
        assertEquals(2f, viewModel.boardScale.value, 0.001f)

        viewModel.addTextItem(defaultText = "Centered", density = 1f)
        awaitUntil { repository.getAllItemsSnapshot().isNotEmpty() }

        val item = repository.getAllItemsSnapshot().first()
        // The board point under the canvas center is -pan/scale = (-50, -25).
        assertEquals(-50f, item.offsetX, 0.001f)
        assertEquals(-25f, item.offsetY, 0.001f)
    }

    @Test
    fun addImageItem_createsImageItemWithSourcePath() = runBlocking {
        val viewModel = viewModel()
        val path = "/data/user/0/com.dreamlife.app/files/board_images/picked.jpg"

        viewModel.addImageItem(path, density = 1f)
        awaitUntil { repository.getAllItemsSnapshot().isNotEmpty() }

        val item = repository.getAllItemsSnapshot().first()
        assertEquals(BoardItemType.IMAGE, item.type)
        assertEquals(path, item.sourceUri)
        assertNull(item.text)
        assertEquals(item.id, viewModel.selectedId.value)
    }

    @Test
    fun addAssetItem_createsShapeWithAssetName() = runBlocking {
        val viewModel = viewModel()
        val star = BoardAssets.byName("star")!!

        viewModel.addAssetItem(star, density = 1f)
        awaitUntil { repository.getAllItemsSnapshot().isNotEmpty() }

        val item = repository.getAllItemsSnapshot().first()
        assertEquals(BoardItemType.SHAPE, item.type)
        assertEquals("star", item.sourceUri)
        assertNull(item.text)
    }

    @Test
    fun addAssetItem_createsStampWithAssetName() = runBlocking {
        val viewModel = viewModel()
        val heart = BoardAssets.byName("heart")!!

        viewModel.addAssetItem(heart, density = 1f)
        awaitUntil { repository.getAllItemsSnapshot().isNotEmpty() }

        val item = repository.getAllItemsSnapshot().first()
        assertEquals(BoardItemType.STAMP, item.type)
        assertEquals("heart", item.sourceUri)
    }

    @Test
    fun updateItemText_updatesInMemoryAndPersists() = runBlocking {
        repository.upsertItem(BoardItem(id = "t1", type = BoardItemType.TEXT, text = "Old"))
        val viewModel = viewModel()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.updateItemText("t1", "New text")

        assertEquals("New text", viewModel.items.value.first { it.id == "t1" }.text)
        awaitUntil { repository.getItemById("t1")?.text == "New text" }
    }

    @Test
    fun updateItemText_noOpsOnNonTextItems() = runBlocking {
        repository.upsertItem(
            BoardItem(id = "i1", type = BoardItemType.IMAGE, sourceUri = "/tmp/x.png")
        )
        val viewModel = viewModel()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.updateItemText("i1", "Should not apply")

        // Longer than the debounce: if the guard failed, the flush would have persisted.
        delay(200)
        assertNull(viewModel.items.value.first { it.id == "i1" }.text)
        assertNull(repository.getItemById("i1")?.text)
    }

    @Test
    fun deleteSelected_removesItemAndClearsSelection() = runBlocking {
        repository.upsertItem(BoardItem(id = "b5", type = BoardItemType.TEXT, text = "Delete me"))
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.selectItem("b5")
        viewModel.deleteSelected()
        awaitUntil { repository.getItemById("b5") == null }

        assertNull(viewModel.selectedId.value)
    }

    @Test
    fun deleteSelected_flushesOtherPendingEdits() = runBlocking {
        repository.upsertItems(
            listOf(
                BoardItem(id = "x", type = BoardItemType.TEXT, text = "X"),
                BoardItem(id = "y", type = BoardItemType.TEXT, text = "Y")
            )
        )
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.size == 2 }

        viewModel.onItemTransform("x", Offset(33f, 0f), zoom = 1f, rotation = 0f, density = 1f)
        viewModel.selectItem("y")
        viewModel.deleteSelected() // must not silently drop x's pending write

        awaitUntil { repository.getItemById("x")?.offsetX == 33f }
        awaitUntil { repository.getItemById("y") == null }
    }

    @Test
    fun boardGesture_updatesPanScaleAndRecenter() = runBlocking {
        val viewModel = viewModel()
        val center = Offset(500f, 500f)

        viewModel.onBoardGesture(pan = Offset(30f, 40f), zoom = 1f, focalScreen = center, center = center)
        assertEquals(Offset(30f, 40f), viewModel.boardPan.value)
        assertEquals(1f, viewModel.boardScale.value, 0.001f)

        viewModel.onBoardGesture(pan = Offset.Zero, zoom = 2f, focalScreen = center, center = center)
        assertEquals(2f, viewModel.boardScale.value, 0.001f)

        viewModel.recenterBoard()
        assertEquals(Offset.Zero, viewModel.boardPan.value)
        assertEquals(1f, viewModel.boardScale.value, 0.001f)
    }

    @Test
    fun flushPendingEdits_writesWithoutWaitingForDebounce() = runBlocking {
        repository.upsertItem(BoardItem(id = "f1", type = BoardItemType.TEXT, text = "F"))
        // Long debounce: only an explicit flush can persist within the test timeout.
        val viewModel = viewModel(debounceMs = 60_000L)
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.onItemTransform("f1", Offset(10f, 0f), zoom = 1f, rotation = 0f, density = 1f)
        viewModel.flushPendingEdits()

        awaitUntil { repository.getItemById("f1")?.offsetX == 10f }
    }

    @Test
    fun itemTransform_rotationWrapsIntoZeroUntil360() = runBlocking {
        repository.upsertItem(
            BoardItem(id = "r1", type = BoardItemType.TEXT, text = "R", rotation = 350f)
        )
        val viewModel = viewModel()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.onItemTransform("r1", Offset.Zero, zoom = 1f, rotation = 20f, density = 1f)
        assertEquals(10f, viewModel.items.value.first { it.id == "r1" }.rotation, 0.001f)

        // Counter-clockwise past 0 must wrap to 350, not store -10.
        viewModel.onItemTransform("r1", Offset.Zero, zoom = 1f, rotation = -20f, density = 1f)
        assertEquals(350f, viewModel.items.value.first { it.id == "r1" }.rotation, 0.001f)
    }

    @Test
    fun bringSelectedToFront_raisesAboveAllAndPersists() = runBlocking {
        repository.upsertItems(
            listOf(
                BoardItem(id = "low", type = BoardItemType.TEXT, text = "Low", zIndex = 1f),
                BoardItem(id = "high", type = BoardItemType.TEXT, text = "High", zIndex = 2f)
            )
        )
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.size == 2 }

        viewModel.selectItem("low")
        viewModel.bringSelectedToFront()

        // In-memory immediately, Room after the debounce; the other item is untouched.
        assertEquals(3f, viewModel.items.value.first { it.id == "low" }.zIndex, 0.001f)
        awaitUntil { repository.getItemById("low")?.zIndex == 3f }
        assertEquals(2f, repository.getItemById("high")?.zIndex ?: -1f, 0.001f)
        // Selection is kept so the action can be repeated or reversed.
        assertEquals("low", viewModel.selectedId.value)
    }

    @Test
    fun sendSelectedToBack_lowersBelowAllAndPersists() = runBlocking {
        repository.upsertItems(
            listOf(
                BoardItem(id = "low", type = BoardItemType.TEXT, text = "Low", zIndex = 1f),
                BoardItem(id = "high", type = BoardItemType.TEXT, text = "High", zIndex = 2f)
            )
        )
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.size == 2 }

        viewModel.selectItem("high")
        viewModel.sendSelectedToBack()

        assertEquals(0f, viewModel.items.value.first { it.id == "high" }.zIndex, 0.001f)
        awaitUntil { repository.getItemById("high")?.zIndex == 0f }
        assertEquals(1f, repository.getItemById("low")?.zIndex ?: -1f, 0.001f)
    }

    @Test
    fun zOrderActions_withoutSelection_doNothing() = runBlocking {
        repository.upsertItem(BoardItem(id = "s1", type = BoardItemType.TEXT, text = "S", zIndex = 5f))
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.bringSelectedToFront()
        viewModel.sendSelectedToBack()

        delay(200) // longer than the debounce: nothing may be written
        assertEquals(5f, repository.getItemById("s1")?.zIndex ?: -1f, 0.001f)
        assertEquals(5f, viewModel.items.value.first().zIndex, 0.001f)
    }

    @Test
    fun enlargeSelected_scalesUpByStepAndPersists() = runBlocking {
        repository.upsertItem(BoardItem(id = "e1", type = BoardItemType.TEXT, text = "E", scale = 1f))
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.selectItem("e1")
        viewModel.enlargeSelected()

        assertEquals(1.25f, viewModel.items.value.first().scale, 0.001f)
        awaitUntil { repository.getItemById("e1")?.scale == 1.25f }
        assertEquals("e1", viewModel.selectedId.value)
    }

    @Test
    fun shrinkSelected_scalesDownByStepAndPersists() = runBlocking {
        repository.upsertItem(BoardItem(id = "s2", type = BoardItemType.TEXT, text = "S", scale = 2f))
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.selectItem("s2")
        viewModel.shrinkSelected()

        assertEquals(1.6f, viewModel.items.value.first().scale, 0.001f)
        awaitUntil { repository.getItemById("s2")?.scale == 1.6f }
    }

    @Test
    fun scaleActions_clampAtMinAndMax() = runBlocking {
        repository.upsertItems(
            listOf(
                BoardItem(id = "max", type = BoardItemType.TEXT, text = "Max", scale = VisionboardMath.MAX_ITEM_SCALE),
                BoardItem(id = "min", type = BoardItemType.TEXT, text = "Min", scale = VisionboardMath.MIN_ITEM_SCALE)
            )
        )
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.size == 2 }

        viewModel.selectItem("max")
        viewModel.enlargeSelected()
        assertEquals(
            VisionboardMath.MAX_ITEM_SCALE,
            viewModel.items.value.first { it.id == "max" }.scale,
            0.001f
        )

        viewModel.selectItem("min")
        viewModel.shrinkSelected()
        assertEquals(
            VisionboardMath.MIN_ITEM_SCALE,
            viewModel.items.value.first { it.id == "min" }.scale,
            0.001f
        )
    }

    @Test
    fun scaleActions_withoutSelection_doNothing() = runBlocking {
        repository.upsertItem(BoardItem(id = "n1", type = BoardItemType.TEXT, text = "N", scale = 2f))
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.enlargeSelected()
        viewModel.shrinkSelected()

        delay(200) // longer than the debounce: nothing may be written
        assertEquals(2f, repository.getItemById("n1")?.scale ?: -1f, 0.001f)
        assertEquals(2f, viewModel.items.value.first().scale, 0.001f)
    }

    @Test
    fun editMode_defaultsToViewing_andBlocksSelection() = runBlocking {
        repository.upsertItem(BoardItem(id = "m1", type = BoardItemType.TEXT, text = "M"))
        val viewModel = viewModel()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        assertFalse(viewModel.editMode.value)
        viewModel.selectItem("m1")
        assertNull(viewModel.selectedId.value)
    }

    @Test
    fun setEditMode_exitingClearsSelection() = runBlocking {
        repository.upsertItem(BoardItem(id = "m2", type = BoardItemType.TEXT, text = "M"))
        val viewModel = viewModel()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.setEditMode(true)
        assertTrue(viewModel.editMode.value)
        viewModel.selectItem("m2")
        assertEquals("m2", viewModel.selectedId.value)

        viewModel.setEditMode(false)
        assertFalse(viewModel.editMode.value)
        assertNull(viewModel.selectedId.value)
    }

    @Test
    fun setEditMode_exitingFlushesPendingEdits() = runBlocking {
        repository.upsertItem(BoardItem(id = "m3", type = BoardItemType.TEXT, text = "M"))
        // Long debounce: only the exit flush can persist within the test timeout.
        val viewModel = viewModel(debounceMs = 60_000L)
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.setEditMode(true)
        viewModel.onItemTransform("m3", Offset(10f, 0f), zoom = 1f, rotation = 0f, density = 1f)
        viewModel.setEditMode(false)

        awaitUntil { repository.getItemById("m3")?.offsetX == 10f }
    }

    @Test
    fun setSelectedColor_updatesStampInMemoryAndPersists() = runBlocking {
        val red = 0xFFE53935.toInt()
        repository.upsertItem(BoardItem(id = "c1", type = BoardItemType.STAMP, sourceUri = "heart"))
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.selectItem("c1")
        viewModel.setSelectedColor(red)

        assertEquals(red, viewModel.items.value.first().colorArgb)
        awaitUntil { repository.getItemById("c1")?.colorArgb == red }
        // Selection is kept so colors can be compared while the row stays open.
        assertEquals("c1", viewModel.selectedId.value)
    }

    @Test
    fun setSelectedColor_nullRestoresThemeDefault() = runBlocking {
        val red = 0xFFE53935.toInt()
        repository.upsertItem(
            BoardItem(id = "c2", type = BoardItemType.SHAPE, sourceUri = "star", colorArgb = red)
        )
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.selectItem("c2")
        viewModel.setSelectedColor(null)

        assertNull(viewModel.items.value.first().colorArgb)
        awaitUntil { repository.getItemById("c2")?.colorArgb == null }
    }

    @Test
    fun setSelectedColor_noOpsOnTextAndImageItems() = runBlocking {
        val red = 0xFFE53935.toInt()
        repository.upsertItems(
            listOf(
                BoardItem(id = "c3", type = BoardItemType.TEXT, text = "T"),
                BoardItem(id = "c4", type = BoardItemType.IMAGE, sourceUri = "/tmp/x.png")
            )
        )
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.size == 2 }

        viewModel.selectItem("c3")
        viewModel.setSelectedColor(red)
        viewModel.selectItem("c4")
        viewModel.setSelectedColor(red)

        delay(200) // longer than the debounce: nothing may be written
        assertNull(repository.getItemById("c3")?.colorArgb)
        assertNull(repository.getItemById("c4")?.colorArgb)
        assertNull(viewModel.items.value.first { it.id == "c3" }.colorArgb)
        assertNull(viewModel.items.value.first { it.id == "c4" }.colorArgb)
    }

    @Test
    fun setSelectedColor_withoutSelection_doesNothing() = runBlocking {
        repository.upsertItem(BoardItem(id = "c5", type = BoardItemType.STAMP, sourceUri = "bolt"))
        val viewModel = viewModelInEditMode()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        viewModel.setSelectedColor(0xFFE53935.toInt())

        delay(200) // longer than the debounce: nothing may be written
        assertNull(repository.getItemById("c5")?.colorArgb)
        assertNull(viewModel.items.value.first().colorArgb)
    }

    @Test
    fun onItemTransformBoardUnits_appliesPanZoomRotation() = runBlocking {
        repository.upsertItem(BoardItem(id = "bu1", type = BoardItemType.TEXT, text = "B"))
        val viewModel = viewModel()
        awaitUntil { viewModel.items.value.isNotEmpty() }

        // Pan already in board-container px: at density 2, 100 px -> 50 dp.
        viewModel.onItemTransformBoardUnits("bu1", Offset(100f, 40f), zoom = 2f, rotation = 45f, density = 2f)

        val item = viewModel.items.value.first()
        assertEquals(50f, item.offsetX, 0.001f)
        assertEquals(20f, item.offsetY, 0.001f)
        assertEquals(2f, item.scale, 0.001f)
        assertEquals(45f, item.rotation, 0.001f)
        awaitUntil { repository.getItemById("bu1")?.offsetX == 50f }
    }
}
