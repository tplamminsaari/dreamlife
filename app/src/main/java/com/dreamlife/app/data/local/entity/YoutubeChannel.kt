package com.dreamlife.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "youtube_channels",
    indices = [Index(value = ["channelId"], unique = true)]
)
data class YoutubeChannel(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val channelId: String,
    val title: String
)
