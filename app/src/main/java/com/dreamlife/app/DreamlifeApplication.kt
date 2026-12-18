package com.dreamlife.app

import android.app.Application
import androidx.room.Room
import com.dreamlife.app.data.local.AppDatabase
import com.dreamlife.app.data.repository.BoardRepository
import com.dreamlife.app.data.repository.ChannelsRepository
import com.dreamlife.app.data.repository.JournalRepository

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
        ChannelsRepository(database.youtubeChannelDao(), database.cachedVideoDao())
    }
}
