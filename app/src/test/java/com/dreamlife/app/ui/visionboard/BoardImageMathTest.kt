package com.dreamlife.app.ui.visionboard

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** Boundary tests for the decode sample-size math (regression: off-by-one left 2000px
 *  images completely unsampled, decoding up to 4x the intended memory). */
class BoardImageMathTest {

    @Test
    fun smallImagesAreNotSampled() {
        assertEquals(1, BoardImageMath.sampleSizeFor(1))
        assertEquals(1, BoardImageMath.sampleSizeFor(512))
        assertEquals(1, BoardImageMath.sampleSizeFor(1024))
    }

    @Test
    fun justOverTheLimitSamplesOnce() {
        assertEquals(2, BoardImageMath.sampleSizeFor(1025))
        assertEquals(2, BoardImageMath.sampleSizeFor(1999))
        assertEquals(2, BoardImageMath.sampleSizeFor(2000))
        assertEquals(2, BoardImageMath.sampleSizeFor(2047))
        assertEquals(2, BoardImageMath.sampleSizeFor(2048))
    }

    @Test
    fun decodedEdgeNeverExceedsTheMax() {
        // For every boundary, longestEdge / sample must be <= MAX_DIMENSION_PX.
        listOf(1025, 2000, 2048, 2049, 4096, 8192, 12000).forEach { longest ->
            val sample = BoardImageMath.sampleSizeFor(longest)
            assertEquals(true, longest / sample <= BoardImageMath.MAX_DIMENSION_PX,
                "longest=$longest sample=$sample decodes to ${longest / sample}px")
        }
    }

    @Test
    fun largeImagesSampleRepeatedly() {
        assertEquals(4, BoardImageMath.sampleSizeFor(4096))
        assertEquals(8, BoardImageMath.sampleSizeFor(8192))
        assertEquals(16, BoardImageMath.sampleSizeFor(16384))
    }

    @Test
    fun invalidInputThrows() {
        assertThrows<IllegalArgumentException> { BoardImageMath.sampleSizeFor(0) }
        assertThrows<IllegalArgumentException> { BoardImageMath.sampleSizeFor(-5) }
        assertThrows<IllegalArgumentException> { BoardImageMath.sampleSizeFor(100, maxDimensionPx = 0) }
    }

    @Test
    fun squareImageKeepsSquareCard() {
        assertEquals(200f to 200f, BoardImageMath.cardSizeDp(100, 100))
    }

    @Test
    fun landscapeCardsMatchImageAspectRatio() {
        // 16:9 -> 200 x 112.5 (float division, so compare with delta)
        val (w16x9, h16x9) = BoardImageMath.cardSizeDp(1600, 900)
        assertEquals(200f, w16x9, 0.001f)
        assertEquals(112.5f, h16x9, 0.001f)
        // 4:3 -> 200 x 150
        val (w4x3, h4x3) = BoardImageMath.cardSizeDp(400, 300)
        assertEquals(200f, w4x3, 0.001f)
        assertEquals(150f, h4x3, 0.001f)
    }

    @Test
    fun portraitCardsMatchImageAspectRatio() {
        // 3:4 -> 150 x 200
        val (w3x4, h3x4) = BoardImageMath.cardSizeDp(300, 400)
        assertEquals(150f, w3x4, 0.001f)
        assertEquals(200f, h3x4, 0.001f)
        // 9:16 -> 112.5 x 200
        val (w9x16, h9x16) = BoardImageMath.cardSizeDp(900, 1600)
        assertEquals(112.5f, w9x16, 0.001f)
        assertEquals(200f, h9x16, 0.001f)
    }

    @Test
    fun extremeAspectRatiosAreClamped() {
        // 8:1 panorama -> clamped to 4:1 -> 200 x 50 (Fit letterboxes inside)
        assertEquals(200f to 50f, BoardImageMath.cardSizeDp(800, 100))
        // 1:8 -> clamped to 1:4 -> 50 x 200
        assertEquals(50f to 200f, BoardImageMath.cardSizeDp(100, 800))
    }

    @Test
    fun exactClampBoundariesAreNotLetterboxed() {
        assertEquals(200f to 50f, BoardImageMath.cardSizeDp(400, 100))  // exactly 4:1
        assertEquals(50f to 200f, BoardImageMath.cardSizeDp(100, 400))  // exactly 1:4
    }

    @Test
    fun invalidCardDimensionsThrow() {
        assertThrows<IllegalArgumentException> { BoardImageMath.cardSizeDp(0, 100) }
        assertThrows<IllegalArgumentException> { BoardImageMath.cardSizeDp(100, 0) }
    }
}
