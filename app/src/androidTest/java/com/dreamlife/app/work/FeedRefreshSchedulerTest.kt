package com.dreamlife.app.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Hermeticity guard: DreamlifeApplication skips periodic feed-refresh scheduling
 * under instrumentation (no real youtube.com fetches, no worker mutating the app
 * database mid-test). If the gate ever regresses, this test fails.
 */
@RunWith(AndroidJUnit4::class)
class FeedRefreshSchedulerTest {

    @Test
    fun periodicRefresh_notScheduledUnderInstrumentation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // The app process has already run DreamlifeApplication.onCreate by now.
        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(FeedRefreshScheduler.PERIODIC_WORK_NAME)
            .get()
        assertTrue("periodic refresh must not be scheduled in tests", infos.isEmpty())
    }
}
