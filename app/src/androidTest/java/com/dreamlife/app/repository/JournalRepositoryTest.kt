package com.dreamlife.app.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.JournalEntry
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
class JournalRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: JournalRepository

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = JournalRepository(db.journalEntryDao())
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun crud_roundTrip() = runBlocking {
        val entry = JournalEntry(text = "Dear diary", createdAt = 1000L)
        repository.upsertEntry(entry)
        assertEquals(entry, repository.getEntryById(entry.id))

        repository.updateEntry(entry.copy(text = "Edited"))
        assertEquals("Edited", repository.getEntryById(entry.id)?.text)

        repository.deleteEntryById(entry.id)
        assertNull(repository.getEntryById(entry.id))
    }

    @Test
    fun getAllEntries_exposesFlowOrderedByCreatedAtDesc() = runBlocking {
        repository.upsertEntries(
            listOf(
                JournalEntry(text = "Old", createdAt = 1000L),
                JournalEntry(text = "New", createdAt = 2000L)
            )
        )
        assertEquals(
            listOf("New", "Old"),
            repository.getAllEntries().first().map { it.text }
        )
    }

    @Test
    fun getEntriesForDay_filtersByBounds() = runBlocking {
        repository.upsertEntries(
            listOf(
                JournalEntry(text = "In range", createdAt = 1500L),
                JournalEntry(text = "Out of range", createdAt = 5000L)
            )
        )
        val entries = repository.getEntriesForDay(1000L, 2000L).first()
        assertEquals(1, entries.size)
        assertEquals("In range", entries[0].text)
    }

    @Test
    fun deleteAllEntries() = runBlocking {
        repository.upsertEntry(JournalEntry(text = "A", createdAt = 1000L))
        repository.deleteAllEntries()
        assertEquals(0, repository.getAllEntries().first().size)
    }
}
