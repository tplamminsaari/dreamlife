package com.dreamlife.app.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Update
import com.dreamlife.app.local.entity.JournalEntry
import kotlinx.coroutines.flow.Flow

@Dao
interface JournalEntryDao {
    @Query("SELECT * FROM journal_entries ORDER BY createdAt DESC")
    fun getAll(): Flow<List<JournalEntry>>

    /** One-shot read for consistent snapshots (e.g. export inside a transaction). */
    @Query("SELECT * FROM journal_entries ORDER BY createdAt DESC")
    suspend fun getAllSnapshot(): List<JournalEntry>

    @Query("SELECT * FROM journal_entries WHERE id = :id")
    suspend fun getById(id: String): JournalEntry?

    @Query("SELECT * FROM journal_entries WHERE createdAt >= :startOfDay AND createdAt < :endOfDay ORDER BY createdAt DESC")
    fun getForDay(startOfDay: Long, endOfDay: Long): Flow<List<JournalEntry>>

    @Upsert
    suspend fun upsert(entry: JournalEntry)

    @Upsert
    suspend fun upsertAll(entries: List<JournalEntry>)

    @Update
    suspend fun update(entry: JournalEntry)

    @Delete
    suspend fun delete(entry: JournalEntry)

    @Query("DELETE FROM journal_entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM journal_entries")
    suspend fun deleteAll()
}
