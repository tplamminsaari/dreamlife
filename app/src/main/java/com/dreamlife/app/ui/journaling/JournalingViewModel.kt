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
enum class JournalError { SAVE_FAILED, DELETE_FAILED, LOAD_FAILED }

/**
 * State for the journaling view: the entry list, the day/week mode, and entry creation.
 *
 * Week pager pages are derived from [entries] by JournalDates in the screen; day
 * pages are a continuous calendar instead. Entries arrive newest-first from the DAO.
 *
 * Writes run in [viewModelScope], not the screen's composition scope, so a save
 * survives the user navigating away mid-write. The created entry is published on
 * [lastSavedEntry]; the screen consumes it to close the editor and jump to the new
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

    /** True after a load failure; the screen shows an error body instead of the empty state. */
    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()

    /**
     * The most recently saved entry, consumed by the screen to close the editor and
     * jump to its page. A StateFlow (not a SharedFlow event) so a save that completes
     * while the screen is not collecting — configuration change, tab switch — is
     * still delivered to the next collector instead of being dropped. The screen
     * calls [consumeSavedEntry] after handling it, so re-collection never re-fires
     * an old jump.
     */
    private val _lastSavedEntry = MutableStateFlow<JournalEntry?>(null)
    val lastSavedEntry: StateFlow<JournalEntry?> = _lastSavedEntry.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                repository.getAllEntries().collect { _entries.value = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load journal entries", e)
                _loadFailed.value = true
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
     * Saves a new entry and publishes it on [lastSavedEntry]. Blank text is rejected
     * here so the invariant does not depend on the caller. Failures set [error] and
     * leave the editor open (the screen only closes it on a saved entry).
     *
     * [createdAt] defaults to now; the screen passes JournalDates.createdAtForDay
     * so entries can be written to the selected day, not only today.
     */
    fun saveEntry(text: String, createdAt: Long = System.currentTimeMillis()) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val entry = JournalEntry(text = text.trim(), createdAt = createdAt)
            try {
                repository.upsertEntry(entry)
                _lastSavedEntry.value = entry
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save journal entry", e)
                _error.value = JournalError.SAVE_FAILED
            }
        }
    }

    /**
     * Updates an existing entry's text and publishes it on [lastSavedEntry], same
     * as [saveEntry]: the screen closes the editor and jumps to the entry's page
     * (a no-op jump for edits, since createdAt — and therefore the page — is
     * unchanged). Blank text is rejected here, matching [saveEntry].
     */
    fun updateEntry(id: String, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            try {
                val existing = repository.getEntryById(id) ?: return@launch
                val updated = existing.copy(text = text.trim())
                repository.updateEntry(updated)
                _lastSavedEntry.value = updated
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update journal entry", e)
                _error.value = JournalError.SAVE_FAILED
            }
        }
    }

    /**
     * Deletes an entry by id. The entries flow re-emits without the row and the
     * screen re-derives its content from that list (week pages shrink; day pages
     * are a continuous calendar and simply show one less entry). A missing id is
     * a no-op.
     */
    fun deleteEntry(id: String) {
        viewModelScope.launch {
            try {
                repository.deleteEntryById(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete journal entry", e)
                _error.value = JournalError.DELETE_FAILED
            }
        }
    }

    /** Clears [lastSavedEntry] after the screen has handled it. */
    fun consumeSavedEntry() {
        _lastSavedEntry.value = null
    }
}
