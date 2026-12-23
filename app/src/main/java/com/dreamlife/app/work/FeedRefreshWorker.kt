package com.dreamlife.app.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.dreamlife.app.DreamlifeApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Periodic worker refreshing every added channel's video feed (see [FeedRefresh]).
 * Thin wrapper: the logic lives in [FeedRefresh], which is instrumented-tested
 * directly; this class only maps its result to a WorkManager [Result].
 */
class FeedRefreshWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? DreamlifeApplication
        if (app == null) {
            Log.e(TAG, "Unexpected application context ${applicationContext.javaClass.name}")
            return Result.failure()
        }
        // Fetching and parsing happen off the caller's thread; CoroutineWorker does
        // not guarantee a background dispatcher for doWork.
        val hadFailure = withContext(Dispatchers.IO) {
            FeedRefresh.refreshAll(app.channelsRepository, app.youTubeRssClient)
        }
        return if (hadFailure) Result.retry() else Result.success()
    }

    private companion object {
        const val TAG = "FeedRefreshWorker"
    }
}
