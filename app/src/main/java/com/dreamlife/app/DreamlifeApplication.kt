package com.dreamlife.app

import android.app.Application
import androidx.room.Room
import com.dreamlife.app.data.ExportImportManager
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.remote.DriveClient
import com.dreamlife.app.remote.DriveExportConfig
import com.dreamlife.app.remote.GoogleAuthManager
import com.dreamlife.app.repository.BoardRepository
import com.dreamlife.app.repository.ChannelsRepository
import com.dreamlife.app.repository.JournalRepository
import com.dreamlife.app.ui.export.ExportImportController

class DreamlifeApplication : Application() {

    val database: AppDatabase by lazy {
        Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "dreamlife.db"
        ).build()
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

    val exportImportManager: ExportImportManager by lazy {
        ExportImportManager(database, boardRepository, journalRepository, channelsRepository)
    }

    /**
     * Null while [DriveExportConfig.ENABLED] is false: the overflow menu then shows
     * "Not implemented" and no database or auth objects are created. See #20.
     */
    val exportImportController: ExportImportController? by lazy {
        if (DriveExportConfig.ENABLED) {
            ExportImportController(
                context = this,
                authManager = GoogleAuthManager(),
                driveClient = DriveClient(),
                exportImportManager = exportImportManager
            )
        } else {
            null
        }
    }
}
