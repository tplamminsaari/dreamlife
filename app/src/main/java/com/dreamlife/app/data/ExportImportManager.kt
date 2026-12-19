package com.dreamlife.app.data

import androidx.room.withTransaction
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.repository.BoardRepository
import com.dreamlife.app.repository.ChannelsRepository
import com.dreamlife.app.repository.JournalRepository
import kotlinx.coroutines.flow.first

/** Outcome of [ExportImportManager.importFromJson]; counts are safe to show to the user. */
data class ImportResult(
    val boardItems: Int,
    val journalEntries: Int,
    val channels: Int,
    val videos: Int,
    val skippedVideos: Int
)

/**
 * Export/import orchestration per docs/PLAN.md §3: export reads every entity into a
 * versioned JSON envelope; import upserts each object by UUID id (overwrite existing,
 * insert new) inside a single transaction so a failed import leaves the DB untouched.
 *
 * Channels are imported before videos because cached videos reference their channel
 * and orphaned videos are skipped (counted in [ImportResult.skippedVideos]).
 */
class ExportImportManager(
    private val db: AppDatabase,
    private val boardRepository: BoardRepository,
    private val journalRepository: JournalRepository,
    private val channelsRepository: ChannelsRepository,
    private val codec: ExportCodec = ExportCodec()
) {

    suspend fun exportToJson(): String {
        val envelope = ExportEnvelope(
            version = ExportCodec.EXPORT_VERSION,
            exportedAt = System.currentTimeMillis(),
            boardItems = boardRepository.getAllItems().first().map { it.toDto() },
            journalEntries = journalRepository.getAllEntries().first().map { it.toDto() },
            channels = channelsRepository.getAllChannels().first().map { it.toDto() },
            videos = channelsRepository.getAllVideos().first().map { it.toDto() }
        )
        return codec.encode(envelope)
    }

    @Throws(ImportException::class)
    suspend fun importFromJson(json: String): ImportResult {
        // Decode before opening the transaction so a bad file never touches the DB.
        val envelope = codec.decode(json)
        val boardItems = envelope.boardItems.orEmpty()
        val journalEntries = envelope.journalEntries.orEmpty()
        val channels = envelope.channels.orEmpty()
        val videos = envelope.videos.orEmpty()
        return db.withTransaction {
            boardRepository.upsertItems(boardItems.map { it.toEntity() })
            journalRepository.upsertEntries(journalEntries.map { it.toEntity() })
            channelsRepository.upsertChannels(channels.map { it.toEntity() })
            val videosUpserted = channelsRepository.upsertVideos(videos.map { it.toEntity() })
            ImportResult(
                boardItems = boardItems.size,
                journalEntries = journalEntries.size,
                channels = channels.size,
                videos = videosUpserted,
                skippedVideos = videos.size - videosUpserted
            )
        }
    }
}
