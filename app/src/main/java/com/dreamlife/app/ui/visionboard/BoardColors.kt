package com.dreamlife.app.ui.visionboard

import androidx.annotation.StringRes
import com.dreamlife.app.R
import com.dreamlife.app.local.entity.BoardItem

/**
 * One tint choice in the color swatch row. [argb] is the full-alpha ARGB int stored
 * in [BoardItem.colorArgb]; null is the "Default" swatch, meaning the theme primary
 * color — also what pre-color boards and exports resolve to.
 */
data class BoardColorSwatch(
    @StringRes val labelRes: Int,
    val argb: Int?
)

/**
 * Curated tint palette for SHAPE/STAMP items: Material 600/800 tones that stay
 * legible on the card background in both light and dark themes.
 */
object BoardColors {
    val palette: List<BoardColorSwatch> = listOf(
        BoardColorSwatch(R.string.color_default, null),
        BoardColorSwatch(R.string.color_red, 0xFFE53935.toInt()),
        BoardColorSwatch(R.string.color_orange, 0xFFFB8C00.toInt()),
        BoardColorSwatch(R.string.color_yellow, 0xFFF9A825.toInt()),
        BoardColorSwatch(R.string.color_green, 0xFF43A047.toInt()),
        BoardColorSwatch(R.string.color_blue, 0xFF1E88E5.toInt()),
        BoardColorSwatch(R.string.color_purple, 0xFF8E24AA.toInt()),
        BoardColorSwatch(R.string.color_pink, 0xFFD81B60.toInt())
    )
}
