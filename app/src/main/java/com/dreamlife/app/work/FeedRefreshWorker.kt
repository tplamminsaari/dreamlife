package com.dreamlife.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.dreamlife.app.DreamlifeApplication
import com.dreamlife.app.remote.YouTubeRssClient

/**
 * Periodic worker refreshing every added channel's video feed (see [FeedRefresh]).
 *
 * The feed base URL can be overridden via [KEY_FEED_BASE_URL] input data so
 * instrumented tests can point the worker at a MockWebServer; production scheduling
 * never sets it and the app-wide client is used.
 */
class FeedRefreshWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_FEED_BASE_URL = "feed_base_url"
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as? DreamlifeApplication ?: return Result.failure()
        val client = inputData.getString(KEY_FEED_BASE_URL)?.let {
            YouTubeRssClient(feedBaseUrl = it)
        } ?: app.youTubeRssClient
        val hadFailure = FeedRefresh.refreshAll(app.channelsRepository, client)
        return if (hadFailure) Result.retry() else Result.success()
    }
}
