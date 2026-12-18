package com.dreamlife.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

enum class BoardItemType {
    IMAGE,
    SHAPE,
    STAMP,
    TEXT
}

@Entity(tableName = "board_items")
data class BoardItem(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val type: BoardItemType,
    val sourceUri: String? = null,
    val text: String? = null,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotation: Float = 0f,
    val scale: Float = 1f
)
