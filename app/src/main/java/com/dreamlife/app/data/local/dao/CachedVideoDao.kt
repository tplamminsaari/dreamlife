package com.dreamlife.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.dreamlife.app.data.local.entity.CachedVideo
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedVideoDao {
    @Query("SELECT * FROM cached_videos ORDER BY publishedAt DESC")
    fun getAll(): Flow<List<CachedVideo>>

    @Query("SELECT * FROM cached_videos WHERE channelId = :channelId ORDER BY publishedAt DESC")
    fun getForChannel(channelId: String): Flow<List<CachedVideo>>

    @Query("SELECT * FROM cached_videos WHERE id = :id")
    suspend fun getById(id: String): CachedVideo?

    @Query("SELECT * FROM cached_videos WHERE videoId = :videoId")
    suspend fun getByVideoId(videoId: String): CachedVideo?

    @Query("SELECT * FROM cached_videos WHERE publishedAt >= :since ORDER BY publishedAt DESC")
    fun getPublishedSince(since: Long): Flow<List<CachedVideo>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(video: CachedVideo)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(videos: List<CachedVideo>)

    @Update
    suspend fun update(video: CachedVideo)

    @Delete
    suspend fun delete(video: CachedVideo)

    @Query("DELETE FROM cached_videos WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM cached_videos WHERE channelId = :channelId")
    suspend fun deleteForChannel(channelId: String)

    @Query("DELETE FROM cached_videos WHERE publishedAt < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query("DELETE FROM cached_videos")
    suspend fun deleteAll()
}
