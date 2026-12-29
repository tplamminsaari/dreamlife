package com.dreamlife.app.ui.visionboard

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.repository.BoardRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Persistence proof for #11 acceptance ("state survives restart"): writes go to a
 * real file database, which is closed and reopened before asserting.
 */
@RunWith(AndroidJUnit4::class)
class VisionboardPersistenceTest {

    private companion object {
        const val DB_NAME = "visionboard-persistence-test.db"
    }

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB_NAME)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    private fun openDb(): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME).build()

    @Test
    fun itemTransform_survivesDatabaseReopen() = runBlocking {
        val db = openDb()
        val repository = BoardRepository(db.boardItemDao())
        val item = BoardItem(
            id = "b1",
            type = BoardItemType.TEXT,
            text = "Persist me",
            offsetX = 10f,
            offsetY = 20f,
            zIndex = 1f
        )
        repository.upsertItem(item)
        // What the debounced persist writes after a move/rotate/zoom gesture:
        repository.updateItem(item.copy(offsetX = 150f, offsetY = 260f, rotation = 45f, scale = 2f))
        db.close()

        val reopened = openDb()
        val restored = BoardRepository(reopened.boardItemDao()).getItemById("b1")
        assertEquals(150f, restored?.offsetX ?: 0f, 0.001f)
        assertEquals(260f, restored?.offsetY ?: 0f, 0.001f)
        assertEquals(45f, restored?.rotation ?: 0f, 0.001f)
        assertEquals(2f, restored?.scale ?: 0f, 0.001f)
        assertEquals("Persist me", restored?.text)
        reopened.close()
    }

    @Test
    fun deletedItem_staysDeletedAfterReopen() = runBlocking {
        val db = openDb()
        val repository = BoardRepository(db.boardItemDao())
        repository.upsertItem(BoardItem(id = "b2", type = BoardItemType.TEXT, text = "Bye"))
        repository.deleteItemById("b2")
        db.close()

        val reopened = openDb()
        assertNull(BoardRepository(reopened.boardItemDao()).getItemById("b2"))
        reopened.close()
    }

    @Test
    fun itemColor_survivesDatabaseReopen() = runBlocking {
        val db = openDb()
        val repository = BoardRepository(db.boardItemDao())
        val red = 0xFFE53935.toInt()
        repository.upsertItem(
            BoardItem(id = "c1", type = BoardItemType.STAMP, sourceUri = "heart", colorArgb = red)
        )
        db.close()

        val reopened = openDb()
        val restored = BoardRepository(reopened.boardItemDao()).getItemById("c1")
        assertEquals(red, restored?.colorArgb ?: 0)
        reopened.close()
    }
}
