package com.dreamlife.app.ui.journaling

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreamlife.app.local.entity.JournalEntry
import com.dreamlife.app.repository.JournalRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class JournalMode { DAY, WEEK }

/** User-facing failure causes; the screen resolves them to string resources. */
enum class JournalError { SAVE_FAILED, LOAD_FAILED }

/**
 * State for the journaling view: the entry list, the day/week mode, and entry creation.
 *
 * Pager pages are derived from [entries] by JournalDates in the screen, so empty days
 * and weeks are skipped automatically. Entries arrive newest-first from the DAO.
 *
 * Writes run in [viewModelScope], not the screen's composition scope, so a save
 * survives the user navigating away mid-write. The created entry is emitted on
 * [savedEntry]; the screen consumes it to close the editor and jump to the new
 * entry's page. Mode is intentionally not persisted: it is a browsing preference,
 * and process death resetting to day mode is acceptable (entries live in Room).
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

    private val _savedEntry = MutableSharedFlow<JournalEntry>(extraBufferCapacity = 1)
    val savedEntry: SharedFlow<JournalEntry> = _savedEntry.asSharedFlow()

    init {
        viewModelScope.launch {
            try {
                repository.getAllEntries().collect { _entries.value = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load journal entries", e)
                _error.value = JournalError.LOAD_FAILED
            }
        }
    }

    fun setMode(mode: JournalMode) {
        _mode.value = mode
    }

    fun dismissError() {
        _error.value = null
    }

    /**
     * Saves a new entry and emits it on [savedEntry]. Blank text is rejected here so
     * the invariant does not depend on the caller. Failures set [error] and leave the
     * editor open (the screen only closes it on [savedEntry]).
     */
    fun saveEntry(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val entry = JournalEntry(text = text.trim())
            try {
                repository.upsertEntry(entry)
                _savedEntry.emit(entry)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save journal entry", e)
                _error.value = JournalError.SAVE_FAILED
            }
        }
    }
}
