package com.dreamlife.app.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Update
import com.dreamlife.app.local.entity.CachedVideo
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedVideoDao {
    @Query("SELECT * FROM cached_videos ORDER BY publishedAt DESC, videoId")
    fun getAll(): Flow<List<CachedVideo>>

    /** One-shot read for consistent snapshots (e.g. export inside a transaction). */
    @Query("SELECT * FROM cached_videos ORDER BY publishedAt DESC, videoId")
    suspend fun getAllSnapshot(): List<CachedVideo>

    @Query("SELECT * FROM cached_videos WHERE channelId = :channelId ORDER BY publishedAt DESC, videoId")
    fun getForChannel(channelId: String): Flow<List<CachedVideo>>

    @Query("SELECT * FROM cached_videos WHERE id = :id")
    suspend fun getById(id: String): CachedVideo?

    @Query("SELECT * FROM cached_videos WHERE videoId = :videoId")
    suspend fun getByVideoId(videoId: String): CachedVideo?

    @Query("SELECT * FROM cached_videos WHERE publishedAt >= :since ORDER BY publishedAt DESC, videoId")
    fun getPublishedSince(since: Long): Flow<List<CachedVideo>>

    /**
     * Insert-or-update keyed on the UUID [CachedVideo.id]. The unique index on
     * [CachedVideo.videoId] prevents duplicate cache rows; inserting a different UUID
     * with an existing [CachedVideo.videoId] is a no-op (update fallback matches no PK).
     * Refresh logic should check [getByVideoId] and reuse the existing UUID.
     */
    @Upsert
    suspend fun upsert(video: CachedVideo)

    @Upsert
    suspend fun upsertAll(videos: List<CachedVideo>)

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
