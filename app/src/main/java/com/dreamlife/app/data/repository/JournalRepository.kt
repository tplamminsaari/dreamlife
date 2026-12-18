package com.dreamlife.app.data.repository

import com.dreamlife.app.data.local.dao.JournalEntryDao
import com.dreamlife.app.data.local.entity.JournalEntry
import kotlinx.coroutines.flow.Flow

class JournalRepository(private val dao: JournalEntryDao) {

    fun getAllEntries(): Flow<List<JournalEntry>> = dao.getAll()

    fun getEntriesForDay(startOfDay: Long, endOfDay: Long): Flow<List<JournalEntry>> =
        dao.getForDay(startOfDay, endOfDay)

    suspend fun getEntryById(id: String): JournalEntry? = dao.getById(id)

    suspend fun insertEntry(entry: JournalEntry) = dao.insert(entry)

    suspend fun insertEntries(entries: List<JournalEntry>) = dao.insertAll(entries)

    suspend fun updateEntry(entry: JournalEntry) = dao.update(entry)

    suspend fun deleteEntry(entry: JournalEntry) = dao.delete(entry)

    suspend fun deleteEntryById(id: String) = dao.deleteById(id)

    suspend fun deleteAllEntries() = dao.deleteAll()
}
