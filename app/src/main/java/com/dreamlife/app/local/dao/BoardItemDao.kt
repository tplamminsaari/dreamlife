package com.dreamlife.app.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Update
import com.dreamlife.app.local.entity.BoardItem
import kotlinx.coroutines.flow.Flow

@Dao
interface BoardItemDao {
    @Query("SELECT * FROM board_items ORDER BY zIndex, rowid")
    fun getAll(): Flow<List<BoardItem>>

    /** One-shot read for consistent snapshots (e.g. export inside a transaction). */
    @Query("SELECT * FROM board_items ORDER BY zIndex, rowid")
    suspend fun getAllSnapshot(): List<BoardItem>

    @Query("SELECT * FROM board_items WHERE id = :id")
    suspend fun getById(id: String): BoardItem?

    @Upsert
    suspend fun upsert(item: BoardItem)

    @Upsert
    suspend fun upsertAll(items: List<BoardItem>)

    @Update
    suspend fun update(item: BoardItem)

    @Delete
    suspend fun delete(item: BoardItem)

    @Query("DELETE FROM board_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM board_items")
    suspend fun deleteAll()
}
