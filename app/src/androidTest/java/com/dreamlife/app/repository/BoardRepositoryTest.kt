package com.dreamlife.app.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class BoardRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: BoardRepository

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = BoardRepository(db.boardItemDao())
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun crud_roundTrip() = runBlocking {
        val item = BoardItem(type = BoardItemType.TEXT, text = "Dream big", zIndex = 2f)
        repository.upsertItem(item)
        assertEquals(item, repository.getItemById(item.id))
        assertEquals(listOf(item), repository.getAllItems().first())

        repository.updateItem(item.copy(text = "Edited"))
        assertEquals("Edited", repository.getItemById(item.id)?.text)

        repository.deleteItemById(item.id)
        assertNull(repository.getItemById(item.id))
    }

    @Test
    fun getAllItems_orderedByZIndex() = runBlocking {
        val top = BoardItem(type = BoardItemType.TEXT, text = "top", zIndex = 5f)
        val bottom = BoardItem(type = BoardItemType.TEXT, text = "bottom", zIndex = -1f)
        val middle = BoardItem(type = BoardItemType.TEXT, text = "middle", zIndex = 0f)
        repository.upsertItems(listOf(top, bottom, middle))

        assertEquals(
            listOf("bottom", "middle", "top"),
            repository.getAllItems().first().map { it.text }
        )
    }

    @Test
    fun deleteAllItems() = runBlocking {
        repository.upsertItems(
            listOf(
                BoardItem(type = BoardItemType.SHAPE, sourceUri = "shape_circle"),
                BoardItem(type = BoardItemType.STAMP, sourceUri = "stamp_star")
            )
        )
        repository.deleteAllItems()
        assertEquals(0, repository.getAllItems().first().size)
    }
}
