package com.dreamlife.app.repository

import com.dreamlife.app.local.dao.JournalEntryDao
import com.dreamlife.app.local.entity.JournalEntry
import kotlinx.coroutines.flow.Flow

class JournalRepository(private val dao: JournalEntryDao) {

    fun getAllEntries(): Flow<List<JournalEntry>> = dao.getAll()

    /** One-shot read for consistent snapshots (e.g. export inside a transaction). */
    suspend fun getAllEntriesSnapshot(): List<JournalEntry> = dao.getAllSnapshot()

    fun getEntriesForDay(startOfDay: Long, endOfDay: Long): Flow<List<JournalEntry>> =
        dao.getForDay(startOfDay, endOfDay)

    suspend fun getEntryById(id: String): JournalEntry? = dao.getById(id)

    suspend fun upsertEntry(entry: JournalEntry) = dao.upsert(entry)

    suspend fun upsertEntries(entries: List<JournalEntry>) = dao.upsertAll(entries)

    suspend fun updateEntry(entry: JournalEntry) = dao.update(entry)

    suspend fun deleteEntry(entry: JournalEntry) = dao.delete(entry)

    suspend fun deleteEntryById(id: String) = dao.deleteById(id)

    suspend fun deleteAllEntries() = dao.deleteAll()
}
