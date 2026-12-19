package com.dreamlife.app.ui.visionboard

import androidx.compose.ui.geometry.Offset

/**
 * Pure transform math for the visionboard canvas. No Android or Compose runtime
 * dependencies beyond [Offset], so all of it is unit-testable on the JVM.
 *
 * Coordinate model: board items live in board units around an origin. The canvas
 * shows the board with a pan [Offset] (screen px) and a uniform [scale], centered
 * on the canvas center: screen = center + pan + boardPoint * scale.
 */
object VisionboardMath {

    const val MIN_BOARD_SCALE = 0.2f
    const val MAX_BOARD_SCALE = 5f
    const val MIN_ITEM_SCALE = 0.2f
    const val MAX_ITEM_SCALE = 5f

    /** Maps a board point to its screen position. */
    fun boardToScreen(point: Offset, pan: Offset, scale: Float, center: Offset): Offset =
        center + pan + point * scale

    /** Inverse of [boardToScreen]. */
    fun screenToBoard(point: Offset, pan: Offset, scale: Float, center: Offset): Offset =
        (point - center - pan) / scale

    /** Pans the board by a screen-px delta. */
    fun panBoard(pan: Offset, delta: Offset): Offset = pan + delta

    /**
     * Zooms the board around a focal screen point, keeping the board point under the
     * focal point stationary. Returns the new (pan, scale); scale is clamped to
     * [MIN_BOARD_SCALE]..[MAX_BOARD_SCALE].
     */
    fun zoomBoard(
        pan: Offset,
        scale: Float,
        zoomFactor: Float,
        focalScreen: Offset,
        center: Offset
    ): Pair<Offset, Float> {
        val newScale = (scale * zoomFactor).coerceIn(MIN_BOARD_SCALE, MAX_BOARD_SCALE)
        if (newScale == scale) return pan to scale
        val actualFactor = newScale / scale
        val newPan = focalScreen - center - (focalScreen - center - pan) * actualFactor
        return newPan to newScale
    }

    /** Converts a screen-px drag delta into board units for item movement. */
    fun itemPanToBoard(panScreen: Offset, boardScale: Float): Offset = panScreen / boardScale

    /** Clamps an item's scale to [MIN_ITEM_SCALE]..[MAX_ITEM_SCALE]. */
    fun clampItemScale(scale: Float): Float = scale.coerceIn(MIN_ITEM_SCALE, MAX_ITEM_SCALE)
}
