package com.dreamlife.app.data

import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.JournalEntry
import com.dreamlife.app.local.entity.YoutubeChannel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExportCodecTest {

    private val codec = ExportCodec()

    private fun sampleEnvelope() = ExportEnvelope(
        version = ExportCodec.EXPORT_VERSION,
        exportedAt = 1700000000000L,
        boardItems = listOf(
            BoardItemDto(
                id = "b1",
                type = BoardItemType.IMAGE,
                sourceUri = "images/a.jpg",
                offsetX = 10f,
                offsetY = 20f,
                rotation = 45f,
                scale = 1.5f,
                zIndex = 2f
            ),
            BoardItemDto(id = "b2", type = BoardItemType.TEXT, text = "Dream big"),
            BoardItemDto(
                id = "b3",
                type = BoardItemType.STAMP,
                sourceUri = "heart",
                colorArgb = 0xFFE53935.toInt()
            )
        ),
        journalEntries = listOf(
            JournalEntryDto(id = "j1", text = "Dear diary", createdAt = 1000L)
        ),
        channels = listOf(
            YoutubeChannelDto(id = "c1", channelId = "UC1", title = "Channel")
        ),
        videos = listOf(
            CachedVideoDto(
                id = "v1",
                channelId = "UC1",
                videoId = "vid1",
                title = "Video",
                thumbnailUrl = "https://img/vid1.jpg",
                publishedAt = 2000L
            )
        )
    )

    @Test
    fun roundTrip_preservesAllFields() {
        val envelope = sampleEnvelope()
        val decoded = codec.decode(codec.encode(envelope))
        assertEquals(envelope, decoded)
    }

    @Test
    fun roundTrip_emptyEnvelope() {
        val envelope = ExportEnvelope(
            version = ExportCodec.EXPORT_VERSION,
            exportedAt = 1L,
            boardItems = emptyList(),
            journalEntries = emptyList(),
            channels = emptyList(),
            videos = emptyList()
        )
        assertEquals(envelope, codec.decode(codec.encode(envelope)))
    }

    @Test
    fun decode_absentLists_normalizedToEmpty() {
        val json = """{"version":1,"exportedAt":1}"""
        val decoded = codec.decode(json)
        assertTrue(decoded.boardItems!!.isEmpty())
        assertTrue(decoded.journalEntries!!.isEmpty())
        assertTrue(decoded.channels!!.isEmpty())
        assertTrue(decoded.videos!!.isEmpty())
    }

    @Test
    fun decode_newerVersion_rejected() {
        val json = """{"version":99,"exportedAt":1}"""
        val e = assertThrows(ImportException::class.java) { codec.decode(json) }
        assertTrue(e.message!!.contains("99"))
    }

    @Test
    fun decode_missingVersion_rejected() {
        val json = """{"exportedAt":1}"""
        assertThrows(ImportException::class.java) { codec.decode(json) }
    }

    @Test
    fun decode_malformedJson_rejected() {
        assertThrows(ImportException::class.java) { codec.decode("not json at all") }
        assertThrows(ImportException::class.java) { codec.decode("") }
    }

    @Test
    fun decode_rootNotObject_rejected() {
        assertThrows(ImportException::class.java) { codec.decode("[1,2,3]") }
    }

    @Test
    fun decode_versionNotNumber_rejected() {
        assertThrows(ImportException::class.java) { codec.decode("""{"version":"abc"}""") }
    }

    @Test
    fun decode_itemMissingId_rejected() {
        val json = """
            {"version":1,"exportedAt":1,
             "boardItems":[{"type":"TEXT","text":"hi","offsetX":0,"offsetY":0,"rotation":0,"scale":1,"zIndex":0}]}
        """.trimIndent()
        val e = assertThrows(ImportException::class.java) { codec.decode(json) }
        assertTrue(e.message!!.contains("id"))
    }

    @Test
    fun decode_unknownBoardItemType_rejected() {
        val json = """
            {"version":1,"exportedAt":1,
             "boardItems":[{"id":"b1","type":"HOLOGRAM","offsetX":0,"offsetY":0,"rotation":0,"scale":1,"zIndex":0}]}
        """.trimIndent()
        val e = assertThrows(ImportException::class.java) { codec.decode(json) }
        assertTrue(e.message!!.contains("HOLOGRAM"))
    }

    @Test
    fun decode_itemMissingRequiredField_rejected() {
        val json = """
            {"version":1,"exportedAt":1,"journalEntries":[{"id":"j1"}]}
        """.trimIndent()
        val e = assertThrows(ImportException::class.java) { codec.decode(json) }
        assertTrue(e.message!!.contains("text") || e.message!!.contains("createdAt"))
    }

    @Test
    fun decode_nullField_rejected() {
        val json = """
            {"version":1,"exportedAt":1,"channels":[{"id":null,"channelId":"UC1","title":"T"}]}
        """.trimIndent()
        assertThrows(ImportException::class.java) { codec.decode(json) }
    }

    @Test
    fun mappers_roundTrip_entities() {
        val boardItem = BoardItem(
            id = "b1",
            type = BoardItemType.STAMP,
            sourceUri = "stamp_star",
            offsetX = 1f,
            offsetY = 2f,
            rotation = 3f,
            scale = 4f,
            zIndex = 5f,
            colorArgb = 0xFFE53935.toInt()
        )
        assertEquals(boardItem, boardItem.toDto().toEntity())

        val entry = JournalEntry(id = "j1", text = "text", createdAt = 123L)
        assertEquals(entry, entry.toDto().toEntity())

        val channel = YoutubeChannel(id = "c1", channelId = "UC1", title = "T")
        assertEquals(channel, channel.toDto().toEntity())

        val video = CachedVideo(
            id = "v1",
            channelId = "UC1",
            videoId = "vid",
            title = "T",
            thumbnailUrl = "u",
            publishedAt = 5L
        )
        assertEquals(video, video.toDto().toEntity())
    }

    @Test
    fun decode_itemWithoutColorArgb_defaultsToNull() {
        // Exports written before colorArgb existed must still import cleanly.
        val json = """
            {"version":1,"exportedAt":1,
             "boardItems":[{"id":"b1","type":"STAMP","sourceUri":"heart","offsetX":0,"offsetY":0,"rotation":0,"scale":1,"zIndex":0}]}
        """.trimIndent()
        val decoded = codec.decode(json)
        assertNull(decoded.boardItems!![0].colorArgb)
    }
}
