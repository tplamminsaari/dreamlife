package com.dreamlife.app

import android.app.Application
import androidx.room.Room
import com.dreamlife.app.data.ExportImportManager
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.remote.DriveClient
import com.dreamlife.app.remote.DriveExportConfig
import com.dreamlife.app.remote.GoogleAuthManager
import com.dreamlife.app.remote.YouTubeChannelResolver
import com.dreamlife.app.remote.YouTubeRssClient
import com.dreamlife.app.repository.BoardRepository
import com.dreamlife.app.repository.ChannelsRepository
import com.dreamlife.app.repository.JournalRepository
import com.dreamlife.app.ui.export.ExportImportController
import com.dreamlife.app.work.FeedRefreshScheduler
import com.dreamlife.app.ui.visionboard.BoardImageLoader

class DreamlifeApplication : Application() {

    companion object {
        /** Shared with tests that open a second instance on the same file. */
        const val DATABASE_NAME = "dreamlife.db"
    }

    override fun onCreate() {
        super.onCreate()
        // Skip scheduling under instrumentation: instrumented tests must stay
        // hermetic (no real youtube.com fetches, no worker mutating the app DB
        // mid-test). The androidx.test classes are only on the classpath of the
        // test APK, so their presence identifies a test run.
        if (!isTestHarness()) {
            // WorkManager.getInstance() does disk I/O on first use; keep it off
            // the main thread like the screen's refresh enqueue does.
            Thread { FeedRefreshScheduler.enqueuePeriodic(this) }.start()
        }
    }

    private fun isTestHarness(): Boolean = try {
        Class.forName("androidx.test.platform.app.InstrumentationRegistry")
        true
    } catch (e: ClassNotFoundException) {
        false
    }

    val database: AppDatabase by lazy {
        Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            DATABASE_NAME
        ).addMigrations(AppDatabase.MIGRATION_1_2)
            .build()
    }

    val boardRepository: BoardRepository by lazy {
        BoardRepository(database.boardItemDao())
    }

    val journalRepository: JournalRepository by lazy {
        JournalRepository(database.journalEntryDao())
    }

    val channelsRepository: ChannelsRepository by lazy {
        ChannelsRepository(database)
    }

    /** Shared client for feed fetches (worker + resolver). */
    val youTubeRssClient: YouTubeRssClient by lazy { YouTubeRssClient() }

    /** Shared resolver so screens do not each build their own OkHttp client. */
    val youTubeChannelResolver: YouTubeChannelResolver by lazy {
        YouTubeChannelResolver(youTubeRssClient)
    }

    val exportImportManager: ExportImportManager by lazy {
        ExportImportManager(database, boardRepository, journalRepository, channelsRepository)
    }

    /**
     * Null while [DriveExportConfig.ENABLED] is false: the overflow menu then shows
     * "Not implemented" and no database or auth objects are created. See #20.
     */
    val exportImportController: ExportImportController? by lazy {
        if (DriveExportConfig.ENABLED) {
            val driveClient = DriveClient()
            val manager = exportImportManager
            ExportImportController(
                context = this,
                tokenProvider = GoogleAuthManager(),
                exportAction = { token ->
                    driveClient.uploadExport(token, manager.exportToJson())
                    getString(R.string.export_success)
                },
                importAction = { token ->
                    val result = manager.importFromJson(driveClient.downloadExport(token))
                    getString(
                        R.string.import_success,
                        result.boardItems,
                        result.journalEntries,
                        result.channels,
                        result.videos
                    ) + if (result.skippedVideos > 0) {
                        getString(R.string.import_skipped_videos, result.skippedVideos)
                    } else {
                        ""
                    }
                }
            )
        } else {
            null
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            BoardImageLoader.clear()
        }
    }
}
