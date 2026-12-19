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
}
