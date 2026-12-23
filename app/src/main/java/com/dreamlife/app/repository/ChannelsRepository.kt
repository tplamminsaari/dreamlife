package com.dreamlife.app.repository

import androidx.room.withTransaction
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.YoutubeChannel
import kotlinx.coroutines.flow.Flow

/**
 * Gateway to the channels/videos tables. Multi-step operations run inside
 * [AppDatabase.withTransaction] so the read-then-write upsert logic is atomic with
 * respect to other writers (e.g. a WorkManager refresh racing a user deleting a channel).
 *
 * "Uuid" methods take the local UUID PK; "ChannelId"/"VideoId" methods take the
 * YouTube-side id. The two are not interchangeable.
 */
class ChannelsRepository(private val db: AppDatabase) {

    companion object {
        /**
         * How long a cached video stays relevant ("videos from the past week",
         * see docs/CONCEPT.md). Used by the feed refresh (write side) and the
         * YouTube view (read side).
         */
        const val RECENT_VIDEO_WINDOW_MS = 7L * 24 * 60 * 60 * 1000
    }

    private val channelDao get() = db.youtubeChannelDao()
    private val videoDao get() = db.cachedVideoDao()

    // Channel operations

    fun getAllChannels(): Flow<List<YoutubeChannel>> = channelDao.getAll()

    /** One-shot read for consistent snapshots (e.g. export inside a transaction). */
    suspend fun getAllChannelsSnapshot(): List<YoutubeChannel> = channelDao.getAllSnapshot()

    suspend fun getChannelByUuid(id: String): YoutubeChannel? = channelDao.getById(id)

    suspend fun getChannelByChannelId(channelId: String): YoutubeChannel? =
        channelDao.getByChannelId(channelId)

    /**
     * Adds a channel, reusing the existing row's UUID when the YouTube channelId is
     * already known, so the unique index is never violated and the UUID stays stable
     * for export/import.
     */
    suspend fun upsertChannel(channel: YoutubeChannel) = db.withTransaction {
        upsertChannelInTransaction(channel)
    }

    suspend fun upsertChannels(channels: List<YoutubeChannel>) = db.withTransaction {
        channels.forEach { upsertChannelInTransaction(it) }
    }

    private suspend fun upsertChannelInTransaction(channel: YoutubeChannel) {
        val existing = channelDao.getByChannelId(channel.channelId)
        channelDao.upsert(if (existing != null) channel.copy(id = existing.id) else channel)
    }

    suspend fun updateChannel(channel: YoutubeChannel) = channelDao.update(channel)

    suspend fun deleteChannel(channel: YoutubeChannel) = channelDao.delete(channel)

    suspend fun deleteChannelByUuid(id: String) = channelDao.deleteById(id)

    suspend fun deleteAllChannels() = channelDao.deleteAll()

    // Cached video operations

    fun getAllVideos(): Flow<List<CachedVideo>> = videoDao.getAll()

    /** One-shot read for consistent snapshots (e.g. export inside a transaction). */
    suspend fun getAllVideosSnapshot(): List<CachedVideo> = videoDao.getAllSnapshot()

    fun getVideosForChannel(channelId: String): Flow<List<CachedVideo>> =
        videoDao.getForChannel(channelId)

    fun getVideosPublishedSince(since: Long): Flow<List<CachedVideo>> =
        videoDao.getPublishedSince(since)

    suspend fun getVideoByUuid(id: String): CachedVideo? = videoDao.getById(id)

    suspend fun getVideoByVideoId(videoId: String): CachedVideo? = videoDao.getByVideoId(videoId)

    /**
     * Inserts or updates a cached video, reusing the existing row's UUID when the
     * videoId is already cached so the unique index is never violated.
     *
     * Videos whose [CachedVideo.channelId] has no matching channel row are skipped:
     * a refresh racing a channel deletion must not crash, and a deleted channel's
     * videos must not be re-cached. Import flows must upsert channels before videos.
     *
     * @return true if the video was upserted, false if it was skipped (channel missing)
     */
    suspend fun upsertVideo(video: CachedVideo): Boolean = db.withTransaction {
        upsertVideoInTransaction(video)
    }

    /**
     * @return the number of videos actually upserted; orphaned ones are skipped
     */
    suspend fun upsertVideos(videos: List<CachedVideo>): Int = db.withTransaction {
        videos.count { upsertVideoInTransaction(it) }
    }

    private suspend fun upsertVideoInTransaction(video: CachedVideo): Boolean {
        if (channelDao.getByChannelId(video.channelId) == null) return false
        val existing = videoDao.getByVideoId(video.videoId)
        videoDao.upsert(if (existing != null) video.copy(id = existing.id) else video)
        return true
    }

    suspend fun updateVideo(video: CachedVideo) = videoDao.update(video)

    suspend fun deleteVideo(video: CachedVideo) = videoDao.delete(video)

    suspend fun deleteVideoByUuid(id: String) = videoDao.deleteById(id)

    suspend fun deleteVideosForChannel(channelId: String) = videoDao.deleteForChannel(channelId)

    suspend fun deleteVideosOlderThan(before: Long) = videoDao.deleteOlderThan(before)

    suspend fun deleteAllVideos() = videoDao.deleteAll()
}
