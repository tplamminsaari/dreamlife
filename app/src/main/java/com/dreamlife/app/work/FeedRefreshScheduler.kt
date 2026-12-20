package com.dreamlife.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** Schedules the periodic feed refresh and immediate one-off refreshes. */
object FeedRefreshScheduler {

    /** Unique work names; public so tests can assert what got scheduled. */
    const val PERIODIC_WORK_NAME = "feed_refresh_periodic"
    const val ONE_OFF_WORK_NAME = "feed_refresh_now"
    private const val PERIOD_HOURS = 24L

    private val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    /** Enqueues the ~24h periodic refresh; keeps any already-scheduled work. */
    fun enqueuePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<FeedRefreshWorker>(PERIOD_HOURS, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /** Runs a refresh immediately (e.g. right after a channel is added). */
    fun enqueueNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<FeedRefreshWorker>()
            .setConstraints(constraints)
            .build()
        // KEEP, not REPLACE: a refresh already running or pending is left alone
        // instead of being cancelled and restarted from scratch.
        WorkManager.getInstance(context).enqueueUniqueWork(
            ONE_OFF_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }
}
