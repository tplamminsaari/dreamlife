package com.dreamlife.app.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "cached_videos",
    foreignKeys = [
        ForeignKey(
            entity = YoutubeChannel::class,
            parentColumns = ["channelId"],
            childColumns = ["channelId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["channelId"]),
        Index(value = ["videoId"], unique = true)
    ]
)
data class CachedVideo(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val channelId: String,
    val videoId: String,
    val title: String,
    val thumbnailUrl: String,
    val publishedAt: Long
)
