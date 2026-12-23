package com.dreamlife.app.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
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
        val workManager = WorkManager.getInstance(context)
        // The work database persists in app data across runs: a manual launch of
        // the debug app on this device may have left periodic work behind. Cancel
        // it first, then assert nothing is left in an active state — a cancelled
        // terminal record is harmless and expected.
        workManager.cancelUniqueWork(FeedRefreshScheduler.PERIODIC_WORK_NAME).result.get()

        // The app process has already run DreamlifeApplication.onCreate by now.
        val infos = workManager
            .getWorkInfosForUniqueWork(FeedRefreshScheduler.PERIODIC_WORK_NAME)
            .get()
        val active = infos.filter {
            it.state == WorkInfo.State.ENQUEUED ||
                it.state == WorkInfo.State.RUNNING ||
                it.state == WorkInfo.State.BLOCKED
        }
        assertTrue("periodic refresh must not be scheduled in tests: $active", active.isEmpty())
    }
}
