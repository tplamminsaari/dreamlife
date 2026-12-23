package com.dreamlife.app.ui.journaling

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.JournalEntry
import com.dreamlife.app.repository.JournalRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** ViewModel behavior against a real (file-backed) Room database on the emulator. */
@RunWith(AndroidJUnit4::class)
class JournalingViewModelTest {

    private companion object {
        const val DB_NAME = "journaling-viewmodel-test.db"
    }

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: JournalRepository
    private lateinit var store: ViewModelStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // The previous test's DB instance is deliberately left open (see tearDown);
        // deleting the file here gives this test a fresh database.
        context.deleteDatabase(DB_NAME)
        db = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME).build()
        repository = JournalRepository(db.journalEntryDao())
        store = ViewModelStore()
    }

    @After
    fun tearDown() {
        // Only cancel the scope — the DB is intentionally NOT closed here. Room's
        // flow collection cleanup runs asynchronously on the query executor, and
        // closing the DB immediately after store.clear() races it
        // (IllegalStateException from removeObserver crashes the whole
        // instrumentation process). The open instance is harmless: the next
        // setUp() deletes the file and builds a fresh one.
        store.clear()
    }

    private fun viewModel(): JournalingViewModel {
        val factory = viewModelFactory {
            initializer { JournalingViewModel(repository) }
        }
        return ViewModelProvider(store, factory)[JournalingViewModel::class.java]
    }

    private suspend fun awaitUntil(predicate: suspend () -> Boolean) = withTimeout(5_000) {
        while (!predicate()) delay(20)
    }

    @Test
    fun entriesFlow_emitsNewestFirst() = runBlocking {
        repository.upsertEntry(JournalEntry(text = "A", createdAt = 1_000L))
        repository.upsertEntry(JournalEntry(text = "B", createdAt = 2_000L))
        val viewModel = viewModel()

        awaitUntil { viewModel.entries.value.size == 2 }

        // The DAO orders by createdAt DESC.
        assertEquals(listOf("B", "A"), viewModel.entries.value.map { it.text })
    }

    @Test
    fun saveEntry_trimsPersistsAndPublishesEntry() = runBlocking {
        val viewModel = viewModel()

        viewModel.saveEntry("  Hello journal  ")

        awaitUntil { viewModel.lastSavedEntry.value != null }
        assertEquals("Hello journal", viewModel.lastSavedEntry.value!!.text)
        awaitUntil { repository.getAllEntriesSnapshot().any { it.text == "Hello journal" } }
        awaitUntil { viewModel.entries.value.any { it.text == "Hello journal" } }

        // Consuming clears the event so re-collection never re-fires an old jump.
        viewModel.consumeSavedEntry()
        assertNull(viewModel.lastSavedEntry.value)
    }

    @Test
    fun saveEntry_blankTextDoesNothing() = runBlocking {
        val viewModel = viewModel()

        viewModel.saveEntry("   ")

        // Bounded wait instead of a fixed sleep: if a write happened, the entries
        // flow would emit within the window and the await would return non-null.
        val appeared = withTimeoutOrNull(300) {
            awaitUntil { viewModel.entries.value.isNotEmpty() }
        }
        assertNull(appeared)
        assertTrue(repository.getAllEntriesSnapshot().isEmpty())
    }

    @Test
    fun setMode_switchesMode() {
        val viewModel = viewModel()
        assertEquals(JournalMode.DAY, viewModel.mode.value)

        viewModel.setMode(JournalMode.WEEK)
        assertEquals(JournalMode.WEEK, viewModel.mode.value)

        viewModel.setMode(JournalMode.DAY)
        assertEquals(JournalMode.DAY, viewModel.mode.value)
    }

    @Test
    fun updateEntry_trimsPersistsAndPublishesEntry() = runBlocking {
        val original = JournalEntry(text = "Original text", createdAt = 1_000L)
        repository.upsertEntry(original)
        val viewModel = viewModel()
        awaitUntil { viewModel.entries.value.size == 1 }

        viewModel.updateEntry(original.id, "  Updated text  ")

        awaitUntil { viewModel.lastSavedEntry.value != null }
        assertEquals("Updated text", viewModel.lastSavedEntry.value!!.text)
        assertEquals(original.id, viewModel.lastSavedEntry.value!!.id)
        // createdAt is preserved — the entry stays on the same day page.
        assertEquals(original.createdAt, viewModel.lastSavedEntry.value!!.createdAt)
        awaitUntil {
            repository.getAllEntriesSnapshot().any { it.id == original.id && it.text == "Updated text" }
        }
        awaitUntil { viewModel.entries.value.any { it.text == "Updated text" } }
    }

    @Test
    fun updateEntry_blankTextDoesNothing() = runBlocking {
        val original = JournalEntry(text = "Keep me", createdAt = 1_000L)
        repository.upsertEntry(original)
        val viewModel = viewModel()
        awaitUntil { viewModel.entries.value.size == 1 }

        viewModel.updateEntry(original.id, "   ")

        val changed = withTimeoutOrNull(300) {
            awaitUntil { viewModel.lastSavedEntry.value != null }
        }
        assertNull(changed)
        assertEquals("Keep me", repository.getAllEntriesSnapshot().first().text)
    }

    @Test
    fun updateEntry_unknownIdDoesNothing() = runBlocking {
        val viewModel = viewModel()

        viewModel.updateEntry("non-existent-id", "New text")

        val changed = withTimeoutOrNull(300) {
            awaitUntil { viewModel.lastSavedEntry.value != null }
        }
        assertNull(changed)
        assertTrue(repository.getAllEntriesSnapshot().isEmpty())
    }

    @Test
    fun deleteEntry_removesEntry() = runBlocking {
        val entry = JournalEntry(text = "Delete me", createdAt = 1_000L)
        repository.upsertEntry(entry)
        val viewModel = viewModel()
        awaitUntil { viewModel.entries.value.size == 1 }

        viewModel.deleteEntry(entry.id)

        awaitUntil { viewModel.entries.value.isEmpty() }
        assertTrue(repository.getAllEntriesSnapshot().isEmpty())
        assertNull(viewModel.error.value)
    }

    @Test
    fun deleteEntry_unknownIdIsSafeNoOp() = runBlocking {
        val entry = JournalEntry(text = "Stay", createdAt = 1_000L)
        repository.upsertEntry(entry)
        val viewModel = viewModel()
        awaitUntil { viewModel.entries.value.size == 1 }

        viewModel.deleteEntry("non-existent-id")

        // Give the delete a chance to (incorrectly) fire, then verify nothing changed.
        delay(300)
        assertEquals(1, viewModel.entries.value.size)
        assertEquals("Stay", repository.getAllEntriesSnapshot().first().text)
        assertNull(viewModel.error.value)
    }

    @Test
    fun saveEntry_withCreatedAt_usesProvidedTimestamp() = runBlocking {
        val viewModel = viewModel()
        val createdAt = 1_700_000_000_000L
        viewModel.saveEntry("Backdated", createdAt)

        awaitUntil { viewModel.lastSavedEntry.value != null }
        assertEquals(createdAt, viewModel.lastSavedEntry.value!!.createdAt)
        awaitUntil {
            repository.getAllEntriesSnapshot().any { it.text == "Backdated" && it.createdAt == createdAt }
        }
    }
}
