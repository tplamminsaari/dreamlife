package com.dreamlife.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.data.local.dao.BoardItemDao
import com.dreamlife.app.data.local.dao.CachedVideoDao
import com.dreamlife.app.data.local.dao.JournalEntryDao
import com.dreamlife.app.data.local.dao.YoutubeChannelDao
import com.dreamlife.app.data.local.entity.BoardItem
import com.dreamlife.app.data.local.entity.BoardItemType
import com.dreamlife.app.data.local.entity.CachedVideo
import com.dreamlife.app.data.local.entity.JournalEntry
import com.dreamlife.app.data.local.entity.YoutubeChannel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class AppDatabaseTest {

    private lateinit var db: AppDatabase
    private lateinit var boardItemDao: BoardItemDao
    private lateinit var journalEntryDao: JournalEntryDao
    private lateinit var youtubeChannelDao: YoutubeChannelDao
    private lateinit var cachedVideoDao: CachedVideoDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        boardItemDao = db.boardItemDao()
        journalEntryDao = db.journalEntryDao()
        youtubeChannelDao = db.youtubeChannelDao()
        cachedVideoDao = db.cachedVideoDao()
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    // --- BoardItem tests ---

    @Test
    fun boardItem_insertAndGet() = runBlocking {
        val item = BoardItem(
            type = BoardItemType.IMAGE,
            sourceUri = "content://media/external/images/1",
            offsetX = 100f,
            offsetY = 200f,
            rotation = 45f,
            scale = 1.5f
        )
        boardItemDao.insert(item)
        val retrieved = boardItemDao.getById(item.id)
        assertEquals(item, retrieved)
    }

    @Test
    fun boardItem_getAll_returnsFlow() = runBlocking {
        val item1 = BoardItem(type = BoardItemType.TEXT, text = "Hello")
        val item2 = BoardItem(type = BoardItemType.SHAPE, sourceUri = "shape_circle")
        boardItemDao.insert(item1)
        boardItemDao.insert(item2)
        val items = boardItemDao.getAll().first()
        assertEquals(2, items.size)
        assertTrue(items.contains(item1))
        assertTrue(items.contains(item2))
    }

    @Test
    fun boardItem_update() = runBlocking {
        val item = BoardItem(type = BoardItemType.TEXT, text = "Original")
        boardItemDao.insert(item)
        val updated = item.copy(text = "Updated", offsetX = 50f)
        boardItemDao.update(updated)
        val retrieved = boardItemDao.getById(item.id)
        assertEquals("Updated", retrieved?.text)
        assertEquals(50f, retrieved?.offsetX)
    }

    @Test
    fun boardItem_delete() = runBlocking {
        val item = BoardItem(type = BoardItemType.STAMP, sourceUri = "stamp_star")
        boardItemDao.insert(item)
        boardItemDao.delete(item)
        val retrieved = boardItemDao.getById(item.id)
        assertNull(retrieved)
    }

    @Test
    fun boardItem_deleteById() = runBlocking {
        val item = BoardItem(type = BoardItemType.IMAGE, sourceUri = "content://img/1")
        boardItemDao.insert(item)
        boardItemDao.deleteById(item.id)
        val retrieved = boardItemDao.getById(item.id)
        assertNull(retrieved)
    }

    @Test
    fun boardItem_insertOnConflict_replaces() = runBlocking {
        val item = BoardItem(id = "fixed-id", type = BoardItemType.TEXT, text = "First")
        boardItemDao.insert(item)
        val updated = item.copy(text = "Second")
        boardItemDao.insert(updated)
        val retrieved = boardItemDao.getById("fixed-id")
        assertEquals("Second", retrieved?.text)
    }

    // --- JournalEntry tests ---

    @Test
    fun journalEntry_insertAndGet() = runBlocking {
        val entry = JournalEntry(text = "Dear diary...", createdAt = 1000L)
        journalEntryDao.insert(entry)
        val retrieved = journalEntryDao.getById(entry.id)
        assertEquals(entry, retrieved)
    }

    @Test
    fun journalEntry_getAll_orderedByCreatedAtDesc() = runBlocking {
        val entry1 = JournalEntry(text = "First", createdAt = 1000L)
        val entry2 = JournalEntry(text = "Second", createdAt = 2000L)
        val entry3 = JournalEntry(text = "Third", createdAt = 3000L)
        journalEntryDao.insert(entry1)
        journalEntryDao.insert(entry2)
        journalEntryDao.insert(entry3)
        val entries = journalEntryDao.getAll().first()
        assertEquals(3, entries.size)
        assertEquals("Third", entries[0].text)
        assertEquals("Second", entries[1].text)
        assertEquals("First", entries[2].text)
    }

    @Test
    fun journalEntry_getForDay() = runBlocking {
        val dayStart = 1000L
        val dayEnd = 2000L
        val entry1 = JournalEntry(text = "Morning", createdAt = 1100L)
        val entry2 = JournalEntry(text = "Evening", createdAt = 1900L)
        val entryOther = JournalEntry(text = "Other day", createdAt = 3000L)
        journalEntryDao.insert(entry1)
        journalEntryDao.insert(entry2)
        journalEntryDao.insert(entryOther)
        val entries = journalEntryDao.getForDay(dayStart, dayEnd).first()
        assertEquals(2, entries.size)
        assertTrue(entries.any { it.text == "Morning" })
        assertTrue(entries.any { it.text == "Evening" })
    }

    @Test
    fun journalEntry_update() = runBlocking {
        val entry = JournalEntry(text = "Original", createdAt = 1000L)
        journalEntryDao.insert(entry)
        val updated = entry.copy(text = "Edited")
        journalEntryDao.update(updated)
        val retrieved = journalEntryDao.getById(entry.id)
        assertEquals("Edited", retrieved?.text)
    }

    @Test
    fun journalEntry_delete() = runBlocking {
        val entry = JournalEntry(text = "To delete", createdAt = 1000L)
        journalEntryDao.insert(entry)
        journalEntryDao.delete(entry)
        val retrieved = journalEntryDao.getById(entry.id)
        assertNull(retrieved)
    }

    // --- YoutubeChannel tests ---

    @Test
    fun youtubeChannel_insertAndGet() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCabc123", title = "My Channel")
        youtubeChannelDao.insert(channel)
        val retrieved = youtubeChannelDao.getById(channel.id)
        assertEquals(channel, retrieved)
    }

    @Test
    fun youtubeChannel_getByChannelId() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCxyz789", title = "Tech Talks")
        youtubeChannelDao.insert(channel)
        val retrieved = youtubeChannelDao.getByChannelId("UCxyz789")
        assertEquals(channel, retrieved)
    }

    @Test
    fun youtubeChannel_getAll() = runBlocking {
        val ch1 = YoutubeChannel(channelId = "UC1", title = "Channel 1")
        val ch2 = YoutubeChannel(channelId = "UC2", title = "Channel 2")
        youtubeChannelDao.insert(ch1)
        youtubeChannelDao.insert(ch2)
        val channels = youtubeChannelDao.getAll().first()
        assertEquals(2, channels.size)
    }

    @Test
    fun youtubeChannel_delete() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCdel", title = "Delete Me")
        youtubeChannelDao.insert(channel)
        youtubeChannelDao.delete(channel)
        val retrieved = youtubeChannelDao.getById(channel.id)
        assertNull(retrieved)
    }

    @Test
    fun youtubeChannel_uniqueChannelId_throwsOnDuplicate() = runBlocking {
        val ch1 = YoutubeChannel(id = "id-1", channelId = "UCdup", title = "First")
        val ch2 = YoutubeChannel(id = "id-2", channelId = "UCdup", title = "Second")
        youtubeChannelDao.insert(ch1)
        try {
            youtubeChannelDao.insert(ch2)
            throw AssertionError("Expected SQLiteConstraintException")
        } catch (e: android.database.sqlite.SQLiteConstraintException) {
            // expected
        }
    }

    // --- CachedVideo tests ---

    @Test
    fun cachedVideo_insertAndGet() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCvid", title = "Video Channel")
        youtubeChannelDao.insert(channel)
        val video = CachedVideo(
            channelId = "UCvid",
            videoId = "dQw4w9WgXcQ",
            title = "Never Gonna Give You Up",
            thumbnailUrl = "https://img.youtube.com/vi/dQw4w9WgXcQ/0.jpg",
            publishedAt = 1700000000000L
        )
        cachedVideoDao.insert(video)
        val retrieved = cachedVideoDao.getById(video.id)
        assertEquals(video, retrieved)
    }

    @Test
    fun cachedVideo_getForChannel() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCvid2", title = "Channel")
        youtubeChannelDao.insert(channel)
        val v1 = CachedVideo(channelId = "UCvid2", videoId = "v1", title = "Video 1", thumbnailUrl = "url1", publishedAt = 1000L)
        val v2 = CachedVideo(channelId = "UCvid2", videoId = "v2", title = "Video 2", thumbnailUrl = "url2", publishedAt = 2000L)
        cachedVideoDao.insert(v1)
        cachedVideoDao.insert(v2)
        val videos = cachedVideoDao.getForChannel("UCvid2").first()
        assertEquals(2, videos.size)
        assertEquals("Video 2", videos[0].title) // ordered by publishedAt DESC
    }

    @Test
    fun cachedVideo_getByVideoId() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCvid3", title = "Channel")
        youtubeChannelDao.insert(channel)
        val video = CachedVideo(channelId = "UCvid3", videoId = "abc123", title = "Title", thumbnailUrl = "url", publishedAt = 1000L)
        cachedVideoDao.insert(video)
        val retrieved = cachedVideoDao.getByVideoId("abc123")
        assertEquals(video, retrieved)
    }

    @Test
    fun cachedVideo_getPublishedSince() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCvid4", title = "Channel")
        youtubeChannelDao.insert(channel)
        val old = CachedVideo(channelId = "UCvid4", videoId = "old", title = "Old", thumbnailUrl = "url", publishedAt = 1000L)
        val recent = CachedVideo(channelId = "UCvid4", videoId = "new", title = "New", thumbnailUrl = "url", publishedAt = 5000L)
        cachedVideoDao.insert(old)
        cachedVideoDao.insert(recent)
        val videos = cachedVideoDao.getPublishedSince(3000L).first()
        assertEquals(1, videos.size)
        assertEquals("New", videos[0].title)
    }

    @Test
    fun cachedVideo_deleteOlderThan() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCvid5", title = "Channel")
        youtubeChannelDao.insert(channel)
        val old = CachedVideo(channelId = "UCvid5", videoId = "old", title = "Old", thumbnailUrl = "url", publishedAt = 1000L)
        val recent = CachedVideo(channelId = "UCvid5", videoId = "new", title = "New", thumbnailUrl = "url", publishedAt = 5000L)
        cachedVideoDao.insert(old)
        cachedVideoDao.insert(recent)
        cachedVideoDao.deleteOlderThan(3000L)
        val remaining = cachedVideoDao.getAll().first()
        assertEquals(1, remaining.size)
        assertEquals("New", remaining[0].title)
    }

    @Test
    fun cachedVideo_cascadeDelete_whenChannelDeleted() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCcascade", title = "Channel")
        youtubeChannelDao.insert(channel)
        val video = CachedVideo(channelId = "UCcascade", videoId = "v1", title = "Video", thumbnailUrl = "url", publishedAt = 1000L)
        cachedVideoDao.insert(video)
        youtubeChannelDao.delete(channel)
        val videos = cachedVideoDao.getAll().first()
        assertTrue(videos.isEmpty())
    }

    @Test
    fun cachedVideo_deleteForChannel() = runBlocking {
        val ch1 = YoutubeChannel(channelId = "UCa", title = "A")
        val ch2 = YoutubeChannel(channelId = "UCb", title = "B")
        youtubeChannelDao.insert(ch1)
        youtubeChannelDao.insert(ch2)
        val v1 = CachedVideo(channelId = "UCa", videoId = "v1", title = "V1", thumbnailUrl = "url", publishedAt = 1000L)
        val v2 = CachedVideo(channelId = "UCb", videoId = "v2", title = "V2", thumbnailUrl = "url", publishedAt = 1000L)
        cachedVideoDao.insert(v1)
        cachedVideoDao.insert(v2)
        cachedVideoDao.deleteForChannel("UCa")
        val remaining = cachedVideoDao.getAll().first()
        assertEquals(1, remaining.size)
        assertEquals("V2", remaining[0].title)
    }
}
