package com.dreamlife.app.work

import android.util.Log
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.remote.YouTubeFeedParser
import com.dreamlife.app.remote.YouTubeRssClient
import com.dreamlife.app.repository.ChannelsRepository

/**
 * The feed-refresh logic, separated from [FeedRefreshWorker] so it is testable
 * without a WorkManager runtime (instrumented test with a MockWebServer).
 *
 * Fetches every channel's feed, caches videos published within the last
 * [SEVEN_DAYS_MS], and prunes older cached videos. Per-channel failures don't
 * abort the whole refresh.
 *
 * @return true if any channel failed (the worker maps this to Result.retry())
 */
object FeedRefresh {

    private const val TAG = "FeedRefresh"

    const val SEVEN_DAYS_MS = 7L * 24 * 60 * 60 * 1000

    suspend fun refreshAll(
        repository: ChannelsRepository,
        client: YouTubeRssClient,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        val cutoff = now - SEVEN_DAYS_MS
        val channels = repository.getAllChannelsSnapshot()
        var hadFailure = false

        for (channel in channels) {
            try {
                val xml = client.fetchFeed(channel.channelId)
                val feed = YouTubeFeedParser.parse(xml)
                val videos = feed.entries
                    .filter { it.publishedAt >= cutoff }
                    .map {
                        CachedVideo(
                            channelId = channel.channelId,
                            videoId = it.videoId,
                            title = it.title,
                            thumbnailUrl = it.thumbnailUrl,
                            publishedAt = it.publishedAt
                        )
                    }
                repository.upsertVideos(videos)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to refresh feed for ${channel.channelId}", e)
                hadFailure = true
            }
        }

        try {
            repository.deleteVideosOlderThan(cutoff)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to prune old videos", e)
            hadFailure = true
        }
        return hadFailure
    }
}
