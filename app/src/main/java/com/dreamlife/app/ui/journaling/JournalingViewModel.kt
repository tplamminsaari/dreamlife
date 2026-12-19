package com.dreamlife.app.ui.journaling

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreamlife.app.local.entity.JournalEntry
import com.dreamlife.app.repository.JournalRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class JournalMode { DAY, WEEK }

/** User-facing failure causes; the screen resolves them to string resources. */
enum class JournalError { SAVE_FAILED }

/**
 * State for the journaling view: the entry list, the day/week mode, and entry creation.
 *
 * Pager pages are derived from [entries] by [JournalDates] in the screen, so empty days
 * and weeks are skipped automatically. Entries arrive newest-first from the DAO.
 *
 * Mode is intentionally not persisted: it is a browsing preference, and process death
 * resetting to day mode is acceptable (entries themselves live in Room).
 */
class JournalingViewModel(private val repository: JournalRepository) : ViewModel() {

    companion object {
        private const val TAG = "JournalingVM"
    }

    private val _entries = MutableStateFlow<List<JournalEntry>>(emptyList())
    val entries: StateFlow<List<JournalEntry>> = _entries.asStateFlow()

    private val _mode = MutableStateFlow(JournalMode.DAY)
    val mode: StateFlow<JournalMode> = _mode.asStateFlow()

    private val _error = MutableStateFlow<JournalError?>(null)
    val error: StateFlow<JournalError?> = _error.asStateFlow()

    init {
        viewModelScope.launch {
            repository.getAllEntries().collect { _entries.value = it }
        }
    }

    fun setMode(mode: JournalMode) {
        _mode.value = mode
    }

    fun dismissError() {
        _error.value = null
    }

    /**
     * Creates an entry with the current timestamp and returns it, so the screen can
     * jump to the new entry's day/week page. Returns null (and sets [error]) on
     * failure. Blank text is rejected by the screen's Save button, not here.
     */
    suspend fun addEntry(text: String): JournalEntry? {
        val entry = JournalEntry(text = text.trim())
        return try {
            repository.upsertEntry(entry)
            entry
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save journal entry", e)
            _error.value = JournalError.SAVE_FAILED
            null
        }
    }
}
