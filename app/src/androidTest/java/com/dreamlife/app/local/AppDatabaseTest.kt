package com.dreamlife.app.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.dao.BoardItemDao
import com.dreamlife.app.local.dao.CachedVideoDao
import com.dreamlife.app.local.dao.JournalEntryDao
import com.dreamlife.app.local.dao.YoutubeChannelDao
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.JournalEntry
import com.dreamlife.app.local.entity.YoutubeChannel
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
    fun boardItem_upsertAndGet() = runBlocking {
        val item = BoardItem(
            type = BoardItemType.IMAGE,
            sourceUri = "images/picked_1.jpg",
            offsetX = 100f,
            offsetY = 200f,
            rotation = 45f,
            scale = 1.5f
        )
        boardItemDao.upsert(item)
        val retrieved = boardItemDao.getById(item.id)
        assertEquals(item, retrieved)
    }

    @Test
    fun boardItem_getAll_returnsInsertionOrder() = runBlocking {
        val item1 = BoardItem(type = BoardItemType.TEXT, text = "Hello")
        val item2 = BoardItem(type = BoardItemType.SHAPE, sourceUri = "shape_circle")
        boardItemDao.upsert(item1)
        boardItemDao.upsert(item2)
        val items = boardItemDao.getAll().first()
        assertEquals(listOf(item1, item2), items)
    }

    @Test
    fun boardItem_upsertSameId_updatesInPlace() = runBlocking {
        val item = BoardItem(id = "fixed-id", type = BoardItemType.TEXT, text = "First")
        boardItemDao.upsert(item)
        boardItemDao.upsert(item.copy(text = "Second", offsetX = 50f))
        val items = boardItemDao.getAll().first()
        assertEquals(1, items.size)
        assertEquals("Second", items[0].text)
        assertEquals(50f, items[0].offsetX)
    }

    @Test
    fun boardItem_update() = runBlocking {
        val item = BoardItem(type = BoardItemType.TEXT, text = "Original")
        boardItemDao.upsert(item)
        boardItemDao.update(item.copy(text = "Updated"))
        assertEquals("Updated", boardItemDao.getById(item.id)?.text)
    }

    @Test
    fun boardItem_delete() = runBlocking {
        val item = BoardItem(type = BoardItemType.STAMP, sourceUri = "stamp_star")
        boardItemDao.upsert(item)
        boardItemDao.delete(item)
        assertNull(boardItemDao.getById(item.id))
    }

    @Test
    fun boardItem_deleteById() = runBlocking {
        val item = BoardItem(type = BoardItemType.IMAGE, sourceUri = "images/a.jpg")
        boardItemDao.upsert(item)
        boardItemDao.deleteById(item.id)
        assertNull(boardItemDao.getById(item.id))
    }

    @Test
    fun boardItem_colorArgb_roundTrips() = runBlocking {
        val tinted = BoardItem(
            type = BoardItemType.STAMP, sourceUri = "heart", colorArgb = 0xFFE53935.toInt()
        )
        boardItemDao.upsert(tinted)
        assertEquals(tinted.colorArgb, boardItemDao.getById(tinted.id)?.colorArgb)

        // Null (theme default) must round-trip as null, not 0.
        val default = BoardItem(type = BoardItemType.STAMP, sourceUri = "bolt")
        boardItemDao.upsert(default)
        assertNull(boardItemDao.getById(default.id)?.colorArgb)
    }

    @Test
    fun boardItem_upsertAllAndDeleteAll() = runBlocking {
        val items = listOf(
            BoardItem(type = BoardItemType.TEXT, text = "A"),
            BoardItem(type = BoardItemType.TEXT, text = "B")
        )
        boardItemDao.upsertAll(items)
        assertEquals(2, boardItemDao.getAll().first().size)
        boardItemDao.deleteAll()
        assertTrue(boardItemDao.getAll().first().isEmpty())
    }

    // --- JournalEntry tests ---

    @Test
    fun journalEntry_upsertAndGet() = runBlocking {
        val entry = JournalEntry(text = "Dear diary...", createdAt = 1000L)
        journalEntryDao.upsert(entry)
        assertEquals(entry, journalEntryDao.getById(entry.id))
    }

    @Test
    fun journalEntry_getAll_orderedByCreatedAtDesc() = runBlocking {
        val entry1 = JournalEntry(text = "First", createdAt = 1000L)
        val entry2 = JournalEntry(text = "Second", createdAt = 2000L)
        val entry3 = JournalEntry(text = "Third", createdAt = 3000L)
        journalEntryDao.upsert(entry1)
        journalEntryDao.upsert(entry2)
        journalEntryDao.upsert(entry3)
        val entries = journalEntryDao.getAll().first()
        assertEquals(listOf("Third", "Second", "First"), entries.map { it.text })
    }

    @Test
    fun journalEntry_getForDay() = runBlocking {
        val dayStart = 1000L
        val dayEnd = 2000L
        journalEntryDao.upsert(JournalEntry(text = "Morning", createdAt = 1100L))
        journalEntryDao.upsert(JournalEntry(text = "Evening", createdAt = 1900L))
        journalEntryDao.upsert(JournalEntry(text = "Other day", createdAt = 3000L))
        val entries = journalEntryDao.getForDay(dayStart, dayEnd).first()
        assertEquals(2, entries.size)
        assertTrue(entries.any { it.text == "Morning" })
        assertTrue(entries.any { it.text == "Evening" })
    }

    @Test
    fun journalEntry_upsertSameId_updatesInPlace() = runBlocking {
        val entry = JournalEntry(id = "entry-1", text = "Original", createdAt = 1000L)
        journalEntryDao.upsert(entry)
        journalEntryDao.upsert(entry.copy(text = "Edited"))
        val entries = journalEntryDao.getAll().first()
        assertEquals(1, entries.size)
        assertEquals("Edited", entries[0].text)
    }

    @Test
    fun journalEntry_delete() = runBlocking {
        val entry = JournalEntry(text = "To delete", createdAt = 1000L)
        journalEntryDao.upsert(entry)
        journalEntryDao.delete(entry)
        assertNull(journalEntryDao.getById(entry.id))
    }

    // --- YoutubeChannel tests ---

    @Test
    fun youtubeChannel_upsertAndGet() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCabc123", title = "My Channel")
        youtubeChannelDao.upsert(channel)
        assertEquals(channel, youtubeChannelDao.getById(channel.id))
    }

    @Test
    fun youtubeChannel_getByChannelId() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCxyz789", title = "Tech Talks")
        youtubeChannelDao.upsert(channel)
        assertEquals(channel, youtubeChannelDao.getByChannelId("UCxyz789"))
    }

    @Test
    fun youtubeChannel_getAll_orderedByTitleNoCase() = runBlocking {
        youtubeChannelDao.upsert(YoutubeChannel(channelId = "UC1", title = "zebra"))
        youtubeChannelDao.upsert(YoutubeChannel(channelId = "UC2", title = "Apple"))
        youtubeChannelDao.upsert(YoutubeChannel(channelId = "UC3", title = "mango"))
        val titles = youtubeChannelDao.getAll().first().map { it.title }
        assertEquals(listOf("Apple", "mango", "zebra"), titles)
    }

    @Test
    fun youtubeChannel_upsertSameUuid_updatesInPlace() = runBlocking {
        val channel = YoutubeChannel(id = "uuid-1", channelId = "UC1", title = "Old Title")
        youtubeChannelDao.upsert(channel)
        youtubeChannelDao.upsert(channel.copy(title = "New Title"))
        val channels = youtubeChannelDao.getAll().first()
        assertEquals(1, channels.size)
        assertEquals("New Title", channels[0].title)
        assertEquals("uuid-1", channels[0].id)
    }

    @Test
    fun youtubeChannel_upsert_differentUuidSameChannelId_isNoOp() = runBlocking {
        // Documents Room's upsert-adapter behaviour: the INSERT violates the unique index on
        // channelId, the UPDATE fallback matches no PK, so nothing changes and no exception
        // is thrown. ChannelsRepository.upsertChannel avoids this by reusing the existing UUID.
        val original = YoutubeChannel(id = "uuid-1", channelId = "UCdup", title = "First")
        youtubeChannelDao.upsert(original)
        youtubeChannelDao.upsert(YoutubeChannel(id = "uuid-2", channelId = "UCdup", title = "Second"))
        val channels = youtubeChannelDao.getAll().first()
        assertEquals(1, channels.size)
        assertEquals(original, channels[0])
    }

    @Test
    fun youtubeChannel_upsert_preservesCachedVideos() = runBlocking {
        // Regression: @Insert(REPLACE) used to DELETE the parent row on conflict, firing
        // ON DELETE CASCADE and wiping cached_videos. @Upsert updates in place instead.
        val channel = YoutubeChannel(id = "uuid-1", channelId = "UCvid", title = "Channel")
        youtubeChannelDao.upsert(channel)
        val video = CachedVideo(
            channelId = "UCvid",
            videoId = "v1",
            title = "Video",
            thumbnailUrl = "url",
            publishedAt = 1000L
        )
        cachedVideoDao.upsert(video)

        youtubeChannelDao.upsert(channel.copy(title = "Renamed"))

        assertEquals("Renamed", youtubeChannelDao.getById("uuid-1")?.title)
        assertEquals(listOf(video), cachedVideoDao.getAll().first())
    }

    @Test
    fun youtubeChannel_delete_cascadesVideos() = runBlocking {
        val channel = YoutubeChannel(channelId = "UCcascade", title = "Channel")
        youtubeChannelDao.upsert(channel)
        cachedVideoDao.upsert(
            CachedVideo(channelId = "UCcascade", videoId = "v1", title = "Video", thumbnailUrl = "url", publishedAt = 1000L)
        )
        youtubeChannelDao.delete(channel)
        assertTrue(cachedVideoDao.getAll().first().isEmpty())
    }

    // --- CachedVideo tests ---

    private suspend fun insertChannel(channelId: String) {
        youtubeChannelDao.upsert(YoutubeChannel(channelId = channelId, title = channelId))
    }

    @Test
    fun cachedVideo_upsertAndGet() = runBlocking {
        insertChannel("UCvid")
        val video = CachedVideo(
            channelId = "UCvid",
            videoId = "dQw4w9WgXcQ",
            title = "Never Gonna Give You Up",
            thumbnailUrl = "https://img.youtube.com/vi/dQw4w9WgXcQ/0.jpg",
            publishedAt = 1700000000000L
        )
        cachedVideoDao.upsert(video)
        assertEquals(video, cachedVideoDao.getById(video.id))
    }

    @Test
    fun cachedVideo_getForChannel_orderedByPublishedAtDesc() = runBlocking {
        insertChannel("UCvid2")
        val v1 = CachedVideo(channelId = "UCvid2", videoId = "v1", title = "Video 1", thumbnailUrl = "url1", publishedAt = 1000L)
        val v2 = CachedVideo(channelId = "UCvid2", videoId = "v2", title = "Video 2", thumbnailUrl = "url2", publishedAt = 2000L)
        cachedVideoDao.upsert(v1)
        cachedVideoDao.upsert(v2)
        val videos = cachedVideoDao.getForChannel("UCvid2").first()
        assertEquals(listOf("Video 2", "Video 1"), videos.map { it.title })
    }

    @Test
    fun cachedVideo_getByVideoId() = runBlocking {
        insertChannel("UCvid3")
        val video = CachedVideo(channelId = "UCvid3", videoId = "abc123", title = "Title", thumbnailUrl = "url", publishedAt = 1000L)
        cachedVideoDao.upsert(video)
        assertEquals(video, cachedVideoDao.getByVideoId("abc123"))
    }

    @Test
    fun cachedVideo_getPublishedSince() = runBlocking {
        insertChannel("UCvid4")
        cachedVideoDao.upsert(CachedVideo(channelId = "UCvid4", videoId = "old", title = "Old", thumbnailUrl = "url", publishedAt = 1000L))
        cachedVideoDao.upsert(CachedVideo(channelId = "UCvid4", videoId = "new", title = "New", thumbnailUrl = "url", publishedAt = 5000L))
        val videos = cachedVideoDao.getPublishedSince(3000L).first()
        assertEquals(1, videos.size)
        assertEquals("New", videos[0].title)
    }

    @Test
    fun cachedVideo_upsertSameUuid_updatesInPlace() = runBlocking {
        insertChannel("UCvid5")
        val video = CachedVideo(id = "uuid-v", channelId = "UCvid5", videoId = "v1", title = "Old", thumbnailUrl = "url", publishedAt = 1000L)
        cachedVideoDao.upsert(video)
        cachedVideoDao.upsert(video.copy(title = "New"))
        val videos = cachedVideoDao.getAll().first()
        assertEquals(1, videos.size)
        assertEquals("New", videos[0].title)
    }

    @Test
    fun cachedVideo_upsert_differentUuidSameVideoId_isNoOp() = runBlocking {
        // Unique index on videoId prevents duplicate cache rows on periodic re-fetch.
        insertChannel("UCvid6")
        val original = CachedVideo(id = "uuid-a", channelId = "UCvid6", videoId = "v1", title = "First", thumbnailUrl = "url", publishedAt = 1000L)
        cachedVideoDao.upsert(original)
        cachedVideoDao.upsert(original.copy(id = "uuid-b", title = "Second"))
        val videos = cachedVideoDao.getAll().first()
        assertEquals(1, videos.size)
        assertEquals(original, videos[0])
    }

    @Test
    fun cachedVideo_upsert_unknownChannel_throwsFkViolation() = runBlocking {
        // Non-uniqueness constraint violations are rethrown by Room's upsert adapter
        // (no update fallback). Catch the broad SQLException and check the message so the
        // test survives driver changes.
        val video = CachedVideo(channelId = "UCmissing", videoId = "v1", title = "Video", thumbnailUrl = "url", publishedAt = 1000L)
        try {
            cachedVideoDao.upsert(video)
            throw AssertionError("Expected SQLException for FK violation")
        } catch (expected: android.database.SQLException) {
            assertTrue(
                "Expected FK violation message, got: ${expected.message}",
                expected.message?.contains("FOREIGN KEY", ignoreCase = true) == true
            )
        }
        assertTrue(cachedVideoDao.getAll().first().isEmpty())
    }

    @Test
    fun cachedVideo_deleteOlderThan() = runBlocking {
        insertChannel("UCvid7")
        cachedVideoDao.upsert(CachedVideo(channelId = "UCvid7", videoId = "old", title = "Old", thumbnailUrl = "url", publishedAt = 1000L))
        cachedVideoDao.upsert(CachedVideo(channelId = "UCvid7", videoId = "new", title = "New", thumbnailUrl = "url", publishedAt = 5000L))
        cachedVideoDao.deleteOlderThan(3000L)
        val remaining = cachedVideoDao.getAll().first()
        assertEquals(1, remaining.size)
        assertEquals("New", remaining[0].title)
    }

    @Test
    fun cachedVideo_deleteForChannel() = runBlocking {
        insertChannel("UCa")
        insertChannel("UCb")
        cachedVideoDao.upsert(CachedVideo(channelId = "UCa", videoId = "v1", title = "V1", thumbnailUrl = "url", publishedAt = 1000L))
        cachedVideoDao.upsert(CachedVideo(channelId = "UCb", videoId = "v2", title = "V2", thumbnailUrl = "url", publishedAt = 1000L))
        cachedVideoDao.deleteForChannel("UCa")
        val remaining = cachedVideoDao.getAll().first()
        assertEquals(1, remaining.size)
        assertEquals("V2", remaining[0].title)
    }
}
