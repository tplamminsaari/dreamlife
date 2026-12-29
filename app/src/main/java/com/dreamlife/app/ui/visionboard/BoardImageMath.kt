package com.dreamlife.app.ui.visionboard

/**
 * Pure decode-sizing math for [BoardImageLoader], kept free of Android imports so it
 * is unit-testable on the JVM (same pattern as [VisionboardMath]).
 */
object BoardImageMath {

    /** Longest edge of a decoded bitmap, in px. */
    const val MAX_DIMENSION_PX = 1024

    /**
     * Power-of-two sample size that brings [longestEdgePx] down to at most
     * [maxDimensionPx]. Integer division floors, so the decoded longest edge is always
     * <= [maxDimensionPx]; sampling never upscales (result >= 1).
     */
    fun sampleSizeFor(longestEdgePx: Int, maxDimensionPx: Int = MAX_DIMENSION_PX): Int {
        require(longestEdgePx > 0) { "longestEdgePx must be positive" }
        require(maxDimensionPx > 0) { "maxDimensionPx must be positive" }
        var sample = 1
        while (longestEdgePx / sample > maxDimensionPx) sample *= 2
        return sample
    }

    /** Widest/tallest aspect ratio a card may take before letterboxing kicks in (16:4). */
    const val MAX_ASPECT_RATIO = 4f

    /** Long edge of an image card's content area, in dp. */
    const val CARD_LONG_EDGE_DP = 200f

    /**
     * Content-area size (widthDp, heightDp) for an image card: the long edge is
     * [CARD_LONG_EDGE_DP] and the short edge follows the bitmap's aspect ratio, clamped
     * to [MAX_ASPECT_RATIO] in either orientation. Within the clamp the card matches the
     * image exactly, so ContentScale.Fit fills it; beyond the clamp the card keeps the
     * clamped ratio and Fit letterboxes the image, leaving empty space in the card.
     */
    fun cardSizeDp(bitmapWidthPx: Int, bitmapHeightPx: Int): Pair<Float, Float> {
        require(bitmapWidthPx > 0 && bitmapHeightPx > 0) { "bitmap dimensions must be positive" }
        val aspect = bitmapWidthPx.toFloat() / bitmapHeightPx.toFloat()
        val clamped = aspect.coerceIn(1f / MAX_ASPECT_RATIO, MAX_ASPECT_RATIO)
        return if (clamped >= 1f) {
            CARD_LONG_EDGE_DP to CARD_LONG_EDGE_DP / clamped
        } else {
            (CARD_LONG_EDGE_DP * clamped) to CARD_LONG_EDGE_DP
        }
    }
}
