package com.dreamlife.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.dreamlife.app.data.local.entity.YoutubeChannel
import kotlinx.coroutines.flow.Flow

@Dao
interface YoutubeChannelDao {
    @Query("SELECT * FROM youtube_channels")
    fun getAll(): Flow<List<YoutubeChannel>>

    @Query("SELECT * FROM youtube_channels WHERE id = :id")
    suspend fun getById(id: String): YoutubeChannel?

    @Query("SELECT * FROM youtube_channels WHERE channelId = :channelId")
    suspend fun getByChannelId(channelId: String): YoutubeChannel?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(channel: YoutubeChannel)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(channels: List<YoutubeChannel>)

    @Update
    suspend fun update(channel: YoutubeChannel)

    @Delete
    suspend fun delete(channel: YoutubeChannel)

    @Query("DELETE FROM youtube_channels WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM youtube_channels")
    suspend fun deleteAll()
}
