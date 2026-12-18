package com.dreamlife.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.dreamlife.app.data.local.dao.BoardItemDao
import com.dreamlife.app.data.local.dao.CachedVideoDao
import com.dreamlife.app.data.local.dao.JournalEntryDao
import com.dreamlife.app.data.local.dao.YoutubeChannelDao
import com.dreamlife.app.data.local.entity.BoardItem
import com.dreamlife.app.data.local.entity.CachedVideo
import com.dreamlife.app.data.local.entity.JournalEntry
import com.dreamlife.app.data.local.entity.YoutubeChannel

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
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun boardItemDao(): BoardItemDao
    abstract fun journalEntryDao(): JournalEntryDao
    abstract fun youtubeChannelDao(): YoutubeChannelDao
    abstract fun cachedVideoDao(): CachedVideoDao
}
