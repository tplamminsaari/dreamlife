package com.dreamlife.app.work

import android.util.Log
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.remote.FeedParseException
import com.dreamlife.app.remote.YouTubeFeedParser
import com.dreamlife.app.remote.YouTubeRssClient
import com.dreamlife.app.repository.ChannelsRepository
import java.io.IOException

/**
 * The feed-refresh logic, separated from [FeedRefreshWorker] so it is testable
 * without a WorkManager runtime (instrumented test with a MockWebServer).
 *
 * Fetches every channel's feed, caches videos published within the last
 * [ChannelsRepository.RECENT_VIDEO_WINDOW_MS], and prunes older cached videos.
 * Per-channel failures don't abort the whole refresh.
 *
 * @return true if any channel failed *transiently* (the worker maps this to
 * Result.retry()); permanent failures (dead channel, broken feed) are logged
 * and skipped so a single stale channel cannot retry forever.
 */
object FeedRefresh {

    private const val TAG = "FeedRefresh"

    suspend fun refreshAll(
        repository: ChannelsRepository,
        client: YouTubeRssClient,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        val cutoff = now - ChannelsRepository.RECENT_VIDEO_WINDOW_MS
        val channels = repository.getAllChannelsSnapshot()
        var hadFailure = false

        for (channel in channels) {
            // Imported rows are not validated; an unusable id would only fail
            // inside the HTTP client, so skip it here as a permanent failure.
            if (!YouTubeFeedParser.isValidChannelId(channel.channelId)) {
                Log.w(TAG, "Skipping channel with invalid id ${channel.channelId}")
                continue
            }
            try {
                val xml = client.fetchFeed(channel.channelId)
                val feed = YouTubeFeedParser.parse(xml)
                // Same cross-check as the resolver: never cache another channel's
                // videos under this row (stale/renamed imported rows).
                if (feed.channelId != channel.channelId) {
                    Log.w(
                        TAG,
                        "Feed channel ${feed.channelId} does not match stored " +
                            "${channel.channelId}; skipping"
                    )
                    continue
                }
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
                if (isTransient(e)) {
                    Log.e(TAG, "Transient failure refreshing ${channel.channelId}; will retry", e)
                    hadFailure = true
                } else {
                    Log.w(TAG, "Permanent failure refreshing ${channel.channelId}; skipping", e)
                }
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

    /**
     * True only for failures worth retrying (network errors, 5xx, 408/429).
     * Everything else — 4xx such as a deleted channel's 404, broken feeds,
     * oversized responses, unexpected programming errors — is permanent:
     * retrying it forever would burn battery and never let the worker settle.
     */
    private fun isTransient(e: Exception): Boolean = when (e) {
        is YouTubeRssClient.ResponseTooLargeException -> false
        is YouTubeRssClient.HttpStatusException ->
            e.code == 408 || e.code == 429 || e.code >= 500
        is FeedParseException -> false
        is IOException -> true
        else -> false
    }
}
