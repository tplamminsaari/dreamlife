package com.dreamlife.app.repository

import com.dreamlife.app.local.dao.CachedVideoDao
import com.dreamlife.app.local.dao.YoutubeChannelDao
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.YoutubeChannel
import kotlinx.coroutines.flow.Flow

class ChannelsRepository(
    private val channelDao: YoutubeChannelDao,
    private val videoDao: CachedVideoDao
) {
    // Channel operations. "Uuid" methods take the local UUID PK; "ChannelId"/"VideoId"
    // methods take the YouTube-side id. The two are not interchangeable.

    fun getAllChannels(): Flow<List<YoutubeChannel>> = channelDao.getAll()

    suspend fun getChannelByUuid(id: String): YoutubeChannel? = channelDao.getById(id)

    suspend fun getChannelByChannelId(channelId: String): YoutubeChannel? =
        channelDao.getByChannelId(channelId)

    /**
     * Adds a channel, reusing the existing row's UUID when the YouTube channelId is
     * already known, so the unique index is never violated and the UUID stays stable
     * for export/import.
     */
    suspend fun upsertChannel(channel: YoutubeChannel) {
        val existing = channelDao.getByChannelId(channel.channelId)
        channelDao.upsert(if (existing != null) channel.copy(id = existing.id) else channel)
    }

    suspend fun upsertChannels(channels: List<YoutubeChannel>) = channelDao.upsertAll(channels)

    suspend fun updateChannel(channel: YoutubeChannel) = channelDao.update(channel)

    suspend fun deleteChannel(channel: YoutubeChannel) = channelDao.delete(channel)

    suspend fun deleteChannelByUuid(id: String) = channelDao.deleteById(id)

    suspend fun deleteAllChannels() = channelDao.deleteAll()

    // Cached video operations

    fun getAllVideos(): Flow<List<CachedVideo>> = videoDao.getAll()

    fun getVideosForChannel(channelId: String): Flow<List<CachedVideo>> =
        videoDao.getForChannel(channelId)

    fun getVideosPublishedSince(since: Long): Flow<List<CachedVideo>> =
        videoDao.getPublishedSince(since)

    suspend fun getVideoByUuid(id: String): CachedVideo? = videoDao.getById(id)

    suspend fun getVideoByVideoId(videoId: String): CachedVideo? = videoDao.getByVideoId(videoId)

    /**
     * Inserts or updates a cached video, reusing the existing row's UUID when the
     * videoId is already cached so the unique index is never violated.
     */
    suspend fun upsertVideo(video: CachedVideo) {
        val existing = videoDao.getByVideoId(video.videoId)
        videoDao.upsert(if (existing != null) video.copy(id = existing.id) else video)
    }

    suspend fun upsertVideos(videos: List<CachedVideo>) =
        videos.forEach { upsertVideo(it) }

    suspend fun updateVideo(video: CachedVideo) = videoDao.update(video)

    suspend fun deleteVideo(video: CachedVideo) = videoDao.delete(video)

    suspend fun deleteVideoByUuid(id: String) = videoDao.deleteById(id)

    suspend fun deleteVideosForChannel(channelId: String) = videoDao.deleteForChannel(channelId)

    suspend fun deleteVideosOlderThan(before: Long) = videoDao.deleteOlderThan(before)

    suspend fun deleteAllVideos() = videoDao.deleteAll()
}
