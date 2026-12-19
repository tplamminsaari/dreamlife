package com.dreamlife.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.JournalEntry
import com.dreamlife.app.local.entity.YoutubeChannel
import com.dreamlife.app.repository.BoardRepository
import com.dreamlife.app.repository.ChannelsRepository
import com.dreamlife.app.repository.JournalRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class ExportImportManagerTest {

    private lateinit var db: AppDatabase
    private lateinit var boardRepository: BoardRepository
    private lateinit var journalRepository: JournalRepository
    private lateinit var channelsRepository: ChannelsRepository
    private lateinit var manager: ExportImportManager

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        boardRepository = BoardRepository(db.boardItemDao())
        journalRepository = JournalRepository(db.journalEntryDao())
        channelsRepository = ChannelsRepository(db)
        manager = ExportImportManager(db, boardRepository, journalRepository, channelsRepository)
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    private suspend fun seedData() {
        boardRepository.upsertItem(
            BoardItem(id = "b1", type = BoardItemType.TEXT, text = "Dream", zIndex = 1f)
        )
        journalRepository.upsertEntry(JournalEntry(id = "j1", text = "Entry", createdAt = 1000L))
        channelsRepository.upsertChannel(YoutubeChannel(id = "c1", channelId = "UC1", title = "Chan"))
        channelsRepository.upsertVideo(
            CachedVideo(id = "v1", channelId = "UC1", videoId = "vid1", title = "Vid", thumbnailUrl = "u", publishedAt = 5L)
        )
    }

    @Test
    fun exportThenWipeThenImport_restoresExactly() = runBlocking {
        seedData()
        val json = manager.exportToJson()

        boardRepository.deleteAllItems()
        journalRepository.deleteAllEntries()
        channelsRepository.deleteAllChannels()
        assertEquals(0, boardRepository.getAllItems().first().size)
        assertEquals(0, channelsRepository.getAllVideos().first().size)

        val result = manager.importFromJson(json)

        assertEquals(1, result.boardItems)
        assertEquals(1, result.journalEntries)
        assertEquals(1, result.channels)
        assertEquals(1, result.videos)
        assertEquals(0, result.skippedVideos)

        assertEquals("Dream", boardRepository.getItemById("b1")?.text)
        assertEquals("Entry", journalRepository.getEntryById("j1")?.text)
        assertEquals("Chan", channelsRepository.getChannelByUuid("c1")?.title)
        assertEquals("Vid", channelsRepository.getVideoByUuid("v1")?.title)
    }

    @Test
    fun import_overModifiedData_overwritesByIdWithoutDuplicates() = runBlocking {
        seedData()
        val json = manager.exportToJson()

        // Modify and add data after the export.
        journalRepository.upsertEntry(JournalEntry(id = "j1", text = "Changed", createdAt = 1000L))
        journalRepository.upsertEntry(JournalEntry(id = "j2", text = "New local", createdAt = 2000L))

        manager.importFromJson(json)
        manager.importFromJson(json) // second import must be idempotent

        val entries = journalRepository.getAllEntries().first()
        assertEquals(2, entries.size) // j1 restored, j2 kept, no duplicates
        assertEquals("Entry", journalRepository.getEntryById("j1")?.text)
        assertEquals("New local", journalRepository.getEntryById("j2")?.text)
        assertEquals(1, boardRepository.getAllItems().first().size)
        assertEquals(1, channelsRepository.getAllChannels().first().size)
        assertEquals(1, channelsRepository.getAllVideos().first().size)
    }

    @Test
    fun import_orphanVideo_skippedAndCounted() = runBlocking {
        val json = """
            {
              "version": 1,
              "exportedAt": 1,
              "channels": [],
              "videos": [
                {"id":"v1","channelId":"UCgone","videoId":"vid1","title":"V","thumbnailUrl":"u","publishedAt":5}
              ]
            }
        """.trimIndent()

        val result = manager.importFromJson(json)

        assertEquals(0, result.videos)
        assertEquals(1, result.skippedVideos)
        assertEquals(0, channelsRepository.getAllVideos().first().size)
    }

    @Test
    fun import_invalidFile_leavesDbUntouched() = runBlocking {
        seedData()
        try {
            manager.importFromJson("{\"version\":99}")
            fail("Expected ImportException")
        } catch (expected: ImportException) {
            // expected
        }
        assertEquals(1, boardRepository.getAllItems().first().size)
        assertEquals(1, journalRepository.getAllEntries().first().size)
    }

    @Test
    fun import_semanticallyBrokenItem_rejectedAndDbUntouched() = runBlocking {
        seedData()
        // Structurally valid JSON, but a board item without an id fails validation.
        val json = """
            {"version":1,"exportedAt":1,
             "boardItems":[{"type":"TEXT","text":"bad","offsetX":0,"offsetY":0,"rotation":0,"scale":1,"zIndex":0}]}
        """.trimIndent()
        try {
            manager.importFromJson(json)
            fail("Expected ImportException")
        } catch (expected: ImportException) {
            // expected
        }
        assertEquals(1, boardRepository.getAllItems().first().size)
        assertEquals("Dream", boardRepository.getItemById("b1")?.text)
        assertEquals(1, journalRepository.getAllEntries().first().size)
    }

    @Test
    fun export_emptyDb_producesValidImportableEnvelope() = runBlocking {
        val json = manager.exportToJson()
        val result = manager.importFromJson(json)
        assertEquals(0, result.boardItems)
        assertEquals(0, result.journalEntries)
        assertEquals(0, result.channels)
        assertEquals(0, result.videos)
        assertTrue(json.contains("\"version\": 1") || json.contains("\"version\":1"))
    }
}
