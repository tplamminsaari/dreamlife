package com.dreamlife.app.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Update
import com.dreamlife.app.local.entity.YoutubeChannel
import kotlinx.coroutines.flow.Flow

@Dao
interface YoutubeChannelDao {
    @Query("SELECT * FROM youtube_channels ORDER BY title COLLATE NOCASE")
    fun getAll(): Flow<List<YoutubeChannel>>

    /** One-shot read for consistent snapshots (e.g. export inside a transaction). */
    @Query("SELECT * FROM youtube_channels ORDER BY title COLLATE NOCASE")
    suspend fun getAllSnapshot(): List<YoutubeChannel>

    @Query("SELECT * FROM youtube_channels WHERE id = :id")
    suspend fun getById(id: String): YoutubeChannel?

    @Query("SELECT * FROM youtube_channels WHERE channelId = :channelId")
    suspend fun getByChannelId(channelId: String): YoutubeChannel?

    /**
     * Insert-or-update keyed on the UUID [YoutubeChannel.id]. Uses UPDATE on conflict,
     * never DELETE+INSERT, so re-inserting a channel does not fire ON DELETE CASCADE
     * on [com.dreamlife.app.local.entity.CachedVideo].
     *
     * Note: inserting a different UUID with an already-existing [YoutubeChannel.channelId]
     * violates the unique index and is a no-op (the update fallback matches no PK).
     * Callers adding a channel by YouTube id must check [getByChannelId] first.
     */
    @Upsert
    suspend fun upsert(channel: YoutubeChannel)

    @Upsert
    suspend fun upsertAll(channels: List<YoutubeChannel>)

    @Update
    suspend fun update(channel: YoutubeChannel)

    @Delete
    suspend fun delete(channel: YoutubeChannel)

    @Query("DELETE FROM youtube_channels WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM youtube_channels")
    suspend fun deleteAll()
}
