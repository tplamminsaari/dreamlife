package com.dreamlife.app.ui.visionboard

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.dreamlife.app.R
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType

/**
 * Registry of the bundled shape/stamp vector assets that can be pinned to the board.
 *
 * [name] is what gets persisted in [BoardItem.sourceUri] for SHAPE/STAMP items, so it
 * must stay stable across releases (same rule as [BoardItemType] constant names).
 * Vector path data follows the Material icons set (Apache 2.0).
 */
data class BoardAsset(
    val name: String,
    val type: BoardItemType,
    @DrawableRes val resId: Int,
    @StringRes val labelRes: Int
)

object BoardAssets {

    val all: List<BoardAsset> = listOf(
        BoardAsset("circle", BoardItemType.SHAPE, R.drawable.board_shape_circle, R.string.asset_circle),
        BoardAsset("square", BoardItemType.SHAPE, R.drawable.board_shape_square, R.string.asset_square),
        BoardAsset("triangle", BoardItemType.SHAPE, R.drawable.board_shape_triangle, R.string.asset_triangle),
        BoardAsset("star", BoardItemType.SHAPE, R.drawable.board_shape_star, R.string.asset_star),
        BoardAsset("heart", BoardItemType.STAMP, R.drawable.board_stamp_heart, R.string.asset_heart),
        BoardAsset("bolt", BoardItemType.STAMP, R.drawable.board_stamp_bolt, R.string.asset_bolt)
    )

    val shapes: List<BoardAsset> = all.filter { it.type == BoardItemType.SHAPE }
    val stamps: List<BoardAsset> = all.filter { it.type == BoardItemType.STAMP }

    /** Resolves a persisted [BoardItem.sourceUri] back to its asset; null if unknown. */
    fun byName(name: String?): BoardAsset? = all.firstOrNull { it.name == name }
}
