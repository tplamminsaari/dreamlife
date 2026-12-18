package com.dreamlife.app.data.repository

import com.dreamlife.app.data.local.dao.CachedVideoDao
import com.dreamlife.app.data.local.dao.YoutubeChannelDao
import com.dreamlife.app.data.local.entity.CachedVideo
import com.dreamlife.app.data.local.entity.YoutubeChannel
import kotlinx.coroutines.flow.Flow

class ChannelsRepository(
    private val channelDao: YoutubeChannelDao,
    private val videoDao: CachedVideoDao
) {
    // Channel operations

    fun getAllChannels(): Flow<List<YoutubeChannel>> = channelDao.getAll()

    suspend fun getChannelById(id: String): YoutubeChannel? = channelDao.getById(id)

    suspend fun getChannelByChannelId(channelId: String): YoutubeChannel? =
        channelDao.getByChannelId(channelId)

    suspend fun insertChannel(channel: YoutubeChannel) = channelDao.insert(channel)

    suspend fun insertChannels(channels: List<YoutubeChannel>) = channelDao.insertAll(channels)

    suspend fun updateChannel(channel: YoutubeChannel) = channelDao.update(channel)

    suspend fun deleteChannel(channel: YoutubeChannel) = channelDao.delete(channel)

    suspend fun deleteChannelById(id: String) = channelDao.deleteById(id)

    // Cached video operations

    fun getAllVideos(): Flow<List<CachedVideo>> = videoDao.getAll()

    fun getVideosForChannel(channelId: String): Flow<List<CachedVideo>> =
        videoDao.getForChannel(channelId)

    fun getVideosPublishedSince(since: Long): Flow<List<CachedVideo>> =
        videoDao.getPublishedSince(since)

    suspend fun getVideoById(id: String): CachedVideo? = videoDao.getById(id)

    suspend fun getVideoByVideoId(videoId: String): CachedVideo? = videoDao.getByVideoId(videoId)

    suspend fun insertVideo(video: CachedVideo) = videoDao.insert(video)

    suspend fun insertVideos(videos: List<CachedVideo>) = videoDao.insertAll(videos)

    suspend fun updateVideo(video: CachedVideo) = videoDao.update(video)

    suspend fun deleteVideo(video: CachedVideo) = videoDao.delete(video)

    suspend fun deleteVideoById(id: String) = videoDao.deleteById(id)

    suspend fun deleteVideosForChannel(channelId: String) = videoDao.deleteForChannel(channelId)

    suspend fun deleteVideosOlderThan(before: Long) = videoDao.deleteOlderThan(before)

    suspend fun deleteAllVideos() = videoDao.deleteAll()
}
