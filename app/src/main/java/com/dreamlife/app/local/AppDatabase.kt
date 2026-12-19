package com.dreamlife.app.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.dreamlife.app.local.dao.BoardItemDao
import com.dreamlife.app.local.dao.CachedVideoDao
import com.dreamlife.app.local.dao.JournalEntryDao
import com.dreamlife.app.local.dao.YoutubeChannelDao
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.JournalEntry
import com.dreamlife.app.local.entity.YoutubeChannel

@Database(
    entities = [
        BoardItem::class,
        JournalEntry::class,
        YoutubeChannel::class,
        CachedVideo::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun boardItemDao(): BoardItemDao
    abstract fun journalEntryDao(): JournalEntryDao
    abstract fun youtubeChannelDao(): YoutubeChannelDao
    abstract fun cachedVideoDao(): CachedVideoDao
}
