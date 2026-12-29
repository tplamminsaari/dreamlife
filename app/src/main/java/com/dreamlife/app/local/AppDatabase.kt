package com.dreamlife.app.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 2,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun boardItemDao(): BoardItemDao
    abstract fun journalEntryDao(): JournalEntryDao
    abstract fun youtubeChannelDao(): YoutubeChannelDao
    abstract fun cachedVideoDao(): CachedVideoDao

    companion object {
        /**
         * Adds the nullable per-item tint color for shapes/stamps. Existing rows keep
         * NULL, which the UI reads as the theme primary default.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE board_items ADD COLUMN colorArgb INTEGER")
            }
        }
    }
}
