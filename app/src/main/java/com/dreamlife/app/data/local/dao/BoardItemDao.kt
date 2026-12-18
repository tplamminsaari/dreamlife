package com.dreamlife.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.dreamlife.app.data.local.entity.BoardItem
import kotlinx.coroutines.flow.Flow

@Dao
interface BoardItemDao {
    @Query("SELECT * FROM board_items")
    fun getAll(): Flow<List<BoardItem>>

    @Query("SELECT * FROM board_items WHERE id = :id")
    suspend fun getById(id: String): BoardItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: BoardItem)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<BoardItem>)

    @Update
    suspend fun update(item: BoardItem)

    @Delete
    suspend fun delete(item: BoardItem)

    @Query("DELETE FROM board_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM board_items")
    suspend fun deleteAll()
}
