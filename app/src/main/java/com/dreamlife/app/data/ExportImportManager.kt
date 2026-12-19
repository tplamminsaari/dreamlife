package com.dreamlife.app.data

import androidx.room.withTransaction
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.repository.BoardRepository
import com.dreamlife.app.repository.ChannelsRepository
import com.dreamlife.app.repository.JournalRepository
import kotlinx.coroutines.CancellationException

/** Outcome of [ExportImportManager.importFromJson]; counts are safe to show to the user. */
data class ImportResult(
    val boardItems: Int,
    val journalEntries: Int,
    val channels: Int,
    val videos: Int,
    val skippedVideos: Int
)

/**
 * Export/import orchestration per docs/PLAN.md §3.
 *
 * Export reads every entity inside one transaction (consistent snapshot) into a
 * versioned JSON envelope. Import decodes and validates *before* opening a transaction,
 * then upserts each object by UUID id (overwrite existing, insert new) inside a single
 * transaction, so a failed import leaves the DB untouched. Any failure is surfaced as
 * an [ImportException] with a user-safe message.
 *
 * Channels are imported before videos because cached videos reference their channel
 * and orphaned videos are skipped (counted in [ImportResult.skippedVideos]).
 *
 * Image binaries are NOT part of the v1 export format: [BoardItemDto.sourceUri] is a
 * device-local app-private path, meaningless on another device. Image export strategy
 * (embed binaries vs. separate Drive files) is future work tracked in #20/#12.
 */
class ExportImportManager(
    private val db: AppDatabase,
    private val boardRepository: BoardRepository,
    private val journalRepository: JournalRepository,
    private val channelsRepository: ChannelsRepository,
    private val codec: ExportCodec = ExportCodec()
) {

    suspend fun exportToJson(): String = db.withTransaction {
        val envelope = ExportEnvelope(
            version = ExportCodec.EXPORT_VERSION,
            exportedAt = System.currentTimeMillis(),
            boardItems = boardRepository.getAllItemsSnapshot().map { it.toDto() },
            journalEntries = journalRepository.getAllEntriesSnapshot().map { it.toDto() },
            channels = channelsRepository.getAllChannelsSnapshot().map { it.toDto() },
            videos = channelsRepository.getAllVideosSnapshot().map { it.toDto() }
        )
        codec.encode(envelope)
    }

    @Throws(ImportException::class)
    suspend fun importFromJson(json: String): ImportResult {
        val envelope = codec.decode(json)
        val boardItems = envelope.boardItems.orEmpty()
        val journalEntries = envelope.journalEntries.orEmpty()
        val channels = envelope.channels.orEmpty()
        val videos = envelope.videos.orEmpty()
        try {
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImportException) {
            throw e
        } catch (e: Exception) {
            // Mapping or constraint failure mid-transaction: the transaction has already
            // rolled back; surface a user-safe message instead of internal error text.
            throw ImportException("Import failed: the file contains invalid data", e)
        }
    }
}
