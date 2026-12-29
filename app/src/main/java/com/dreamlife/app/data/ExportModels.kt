package com.dreamlife.app.data

import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.JournalEntry
import com.dreamlife.app.local.entity.YoutubeChannel

/**
 * Wire format for Drive export/import. These DTOs are deliberately separate from the
 * Room entities so the export format stays stable when the local schema evolves.
 * All ids are the entity UUIDs: import upserts by id, overwriting existing rows.
 *
 * List fields are nullable because Gson leaves absent JSON fields null; [ExportCodec]
 * normalizes them to empty lists right after parsing.
 */
data class BoardItemDto(
    val id: String,
    val type: BoardItemType,
    /**
     * Device-local app-private path or bundled asset name. Image *binaries* are not
     * included in the v1 export, so IMAGE items restored on another device reference a
     * path that does not exist there; the image export strategy is future work (#20/#12).
     */
    val sourceUri: String? = null,
    val text: String? = null,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotation: Float = 0f,
    val scale: Float = 1f,
    val zIndex: Float = 0f,
    /** Tint for SHAPE/STAMP items; absent in exports written before colors existed. */
    val colorArgb: Int? = null
)

data class JournalEntryDto(
    val id: String,
    val text: String,
    val createdAt: Long
)

data class YoutubeChannelDto(
    val id: String,
    val channelId: String,
    val title: String
)

data class CachedVideoDto(
    val id: String,
    val channelId: String,
    val videoId: String,
    val title: String,
    val thumbnailUrl: String,
    val publishedAt: Long
)

data class ExportEnvelope(
    val version: Int,
    val exportedAt: Long,
    val boardItems: List<BoardItemDto>? = null,
    val journalEntries: List<JournalEntryDto>? = null,
    val channels: List<YoutubeChannelDto>? = null,
    val videos: List<CachedVideoDto>? = null
)

fun BoardItem.toDto() = BoardItemDto(
    id = id,
    type = type,
    sourceUri = sourceUri,
    text = text,
    offsetX = offsetX,
    offsetY = offsetY,
    rotation = rotation,
    scale = scale,
    zIndex = zIndex,
    colorArgb = colorArgb
)

fun BoardItemDto.toEntity() = BoardItem(
    id = id,
    type = type,
    sourceUri = sourceUri,
    text = text,
    offsetX = offsetX,
    offsetY = offsetY,
    rotation = rotation,
    scale = scale,
    zIndex = zIndex,
    colorArgb = colorArgb
)

fun JournalEntry.toDto() = JournalEntryDto(id = id, text = text, createdAt = createdAt)

fun JournalEntryDto.toEntity() = JournalEntry(id = id, text = text, createdAt = createdAt)

fun YoutubeChannel.toDto() = YoutubeChannelDto(id = id, channelId = channelId, title = title)

fun YoutubeChannelDto.toEntity() = YoutubeChannel(id = id, channelId = channelId, title = title)

fun CachedVideo.toDto() = CachedVideoDto(
    id = id,
    channelId = channelId,
    videoId = videoId,
    title = title,
    thumbnailUrl = thumbnailUrl,
    publishedAt = publishedAt
)

fun CachedVideoDto.toEntity() = CachedVideo(
    id = id,
    channelId = channelId,
    videoId = videoId,
    title = title,
    thumbnailUrl = thumbnailUrl,
    publishedAt = publishedAt
)
