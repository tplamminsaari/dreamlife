package com.dreamlife.app.ui.visionboard

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.repository.BoardRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** ViewModel behavior against a real (file-backed) Room database on the emulator. */
@RunWith(AndroidJUnit4::class)
class VisionboardViewModelTest {

    private companion object {
        const val DB_NAME = "visionboard-viewmodel-test.db"
    }

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: BoardRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB_NAME)
        db = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME).build()
        repository = BoardRepository(db.boardItemDao())
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun itemTransform_persistsAfterDebounce() = runBlocking {
        repository.upsertItem(BoardItem(id = "b3", type = BoardItemType.TEXT, text = "VM"))
        val viewModel = VisionboardViewModel(repository)
        delay(150) // let the init collection start

        viewModel.onItemTransform("b3", Offset(100f, 50f), zoom = 2f, rotation = 30f)

        // Debounce has not elapsed: Room still has the original values...
        assertEquals(0f, repository.getItemById("b3")?.offsetX ?: -1f, 0.001f)
        // ...but the in-memory state already reflects the gesture.
        assertEquals(100f, viewModel.items.value.first { it.id == "b3" }.offsetX, 0.001f)

        delay(700) // past the 400 ms debounce
        val saved = repository.getItemById("b3")!!
        assertEquals(100f, saved.offsetX, 0.001f)
        assertEquals(50f, saved.offsetY, 0.001f)
        assertEquals(2f, saved.scale, 0.001f)
        assertEquals(30f, saved.rotation, 0.001f)
    }

    @Test
    fun itemTransform_scalesPanByBoardScale() = runBlocking {
        repository.upsertItem(BoardItem(id = "b4", type = BoardItemType.TEXT, text = "Zoomed"))
        val viewModel = VisionboardViewModel(repository)
        delay(150)
        // Zoom the board to 2x, then drag the item 100 screen px: it must move 50 board units.
        viewModel.onBoardGesture(pan = Offset.Zero, zoom = 2f, focalScreen = Offset.Zero, center = Offset.Zero)
        viewModel.onItemTransform("b4", Offset(100f, 0f), zoom = 1f, rotation = 0f)
        delay(700)

        assertEquals(50f, repository.getItemById("b4")?.offsetX ?: -1f, 0.001f)
    }

    @Test
    fun addTextItem_createsAtBoardCenterOnTopAndSelects() = runBlocking {
        val viewModel = VisionboardViewModel(repository)
        delay(150)

        viewModel.addTextItem()
        delay(300)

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
    fun deleteSelected_removesItemAndClearsSelection() = runBlocking {
        repository.upsertItem(BoardItem(id = "b5", type = BoardItemType.TEXT, text = "Delete me"))
        val viewModel = VisionboardViewModel(repository)
        delay(150)

        viewModel.selectItem("b5")
        viewModel.deleteSelected()
        delay(300)

        assertNull(repository.getItemById("b5"))
        assertNull(viewModel.selectedId.value)
    }

    @Test
    fun boardGesture_updatesPanAndScale() = runBlocking {
        val viewModel = VisionboardViewModel(repository)
        val center = Offset(500f, 500f)

        viewModel.onBoardGesture(pan = Offset(30f, 40f), zoom = 1f, focalScreen = center, center = center)
        assertEquals(Offset(30f, 40f), viewModel.boardPan.value)
        assertEquals(1f, viewModel.boardScale.value, 0.001f)

        viewModel.onBoardGesture(pan = Offset.Zero, zoom = 2f, focalScreen = center, center = center)
        assertEquals(2f, viewModel.boardScale.value, 0.001f)
    }
}
