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
}
