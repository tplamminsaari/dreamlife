package com.dreamlife.app.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Persisted as the enum constant name. Renaming or removing a constant breaks reads of
 * existing rows and imported data — add new constants instead of renaming.
 */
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
    /**
     * For IMAGE: path of a copy in app-private storage (picked images must be copied
     * there first — raw content:// URIs are transient and break across reboots/devices).
     * For SHAPE/STAMP: bundled asset name. Null for TEXT.
     */
    val sourceUri: String? = null,
    val text: String? = null,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotation: Float = 0f,
    val scale: Float = 1f,
    /** Stacking order for overlapping items; matches Compose Modifier.zIndex. */
    val zIndex: Float = 0f,
    /**
     * Tint for SHAPE/STAMP vector assets as a full-alpha ARGB int. Null means the
     * theme primary color (the pre-color default, so existing rows render unchanged).
     * Ignored for IMAGE/TEXT items.
     */
    val colorArgb: Int? = null
)
