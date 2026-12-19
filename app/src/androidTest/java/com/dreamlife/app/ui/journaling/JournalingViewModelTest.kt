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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
        context.deleteDatabase(DB_NAME)
        db = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME).build()
        repository = JournalRepository(db.journalEntryDao())
        store = ViewModelStore()
    }

    @After
    fun tearDown() {
        store.clear()
        db.close()
        context.deleteDatabase(DB_NAME)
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
    fun addEntry_trimsPersistsAndReturnsEntry() = runBlocking {
        val viewModel = viewModel()

        val entry = viewModel.addEntry("  Hello journal  ")

        assertNotNull(entry)
        assertEquals("Hello journal", entry!!.text)
        awaitUntil { repository.getAllEntriesSnapshot().any { it.text == "Hello journal" } }
        awaitUntil { viewModel.entries.value.any { it.text == "Hello journal" } }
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
}
