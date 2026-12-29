package com.dreamlife.app.ui.visionboard

import androidx.compose.ui.geometry.Offset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class VisionboardMathTest {

    private val center = Offset(500f, 400f)

    companion object {
        private const val EPS = 0.001f
    }

    private fun assertOffsetEquals(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, EPS, "x")
        assertEquals(expected.y, actual.y, EPS, "y")
    }

    @Test
    fun boardToScreen_appliesCenterPanAndScale() {
        val result = VisionboardMath.boardToScreen(
            point = Offset(10f, 20f),
            pan = Offset(100f, 50f),
            scale = 2f,
            center = center
        )
        // center + pan + point * scale = (500+100+20, 400+50+40)
        assertOffsetEquals(Offset(620f, 490f), result)
    }

    @Test
    fun screenToBoard_isInverseOfBoardToScreen() {
        val boardPoint = Offset(-30f, 75f)
        val pan = Offset(12f, -8f)
        val scale = 1.7f
        val screen = VisionboardMath.boardToScreen(boardPoint, pan, scale, center)
        val back = VisionboardMath.screenToBoard(screen, pan, scale, center)
        assertOffsetEquals(boardPoint, back)
    }

    @Test
    fun panBoard_isAdditive() {
        val result = VisionboardMath.panBoard(Offset(10f, 10f), Offset(5f, -3f))
        assertOffsetEquals(Offset(15f, 7f), result)
    }

    @Test
    fun zoomBoard_keepsFocalBoardPointStationary() {
        val pan = Offset(40f, -20f)
        val scale = 1.5f
        val focal = Offset(700f, 300f)
        // Board point currently under the focal screen point:
        val focalBoard = VisionboardMath.screenToBoard(focal, pan, scale, center)

        val (newPan, newScale) = VisionboardMath.zoomBoard(pan, scale, 2f, focal, center)

        assertEquals(3f, newScale, EPS)
        val focalAfter = VisionboardMath.boardToScreen(focalBoard, newPan, newScale, center)
        assertOffsetEquals(focal, focalAfter)
    }

    @Test
    fun zoomBoard_clampsScale() {
        val (_, zoomedOut) = VisionboardMath.zoomBoard(
            Offset.Zero, VisionboardMath.MIN_BOARD_SCALE, 0.01f, center, center
        )
        assertEquals(VisionboardMath.MIN_BOARD_SCALE, zoomedOut, EPS)

        val (_, zoomedIn) = VisionboardMath.zoomBoard(
            Offset.Zero, VisionboardMath.MAX_BOARD_SCALE, 100f, center, center
        )
        assertEquals(VisionboardMath.MAX_BOARD_SCALE, zoomedIn, EPS)
    }

    @Test
    fun zoomBoard_atCenter_panUnchangedWhenCentered() {
        // Zooming around the canvas center with zero pan keeps pan at zero.
        val (newPan, newScale) = VisionboardMath.zoomBoard(Offset.Zero, 1f, 2f, center, center)
        assertOffsetEquals(Offset.Zero, newPan)
        assertEquals(2f, newScale, EPS)
    }

    @Test
    fun itemPanLocalToBoard_scalesByItemScale() {
        // A 2x-scaled item: finger moves 50 local px -> 100 board px.
        val result = VisionboardMath.itemPanLocalToBoard(Offset(50f, 25f), itemScale = 2f, itemRotationDegrees = 0f)
        assertOffsetEquals(Offset(100f, 50f), result)
    }

    @Test
    fun itemPanLocalToBoard_rotatesByItemRotation() {
        // Item rotated 90 degrees: local +x maps to board +y (clockwise, y-down).
        val result = VisionboardMath.itemPanLocalToBoard(Offset(10f, 0f), itemScale = 1f, itemRotationDegrees = 90f)
        assertOffsetEquals(Offset(0f, 10f), result)
    }

    @Test
    fun itemPanLocalToBoard_combinesScaleAndRotation() {
        // Scale 2, rotation 180: local (10, 0) -> scaled (20, 0) -> rotated (-20, 0).
        val result = VisionboardMath.itemPanLocalToBoard(Offset(10f, 0f), itemScale = 2f, itemRotationDegrees = 180f)
        assertOffsetEquals(Offset(-20f, 0f), result)
    }

    @Test
    fun screenPanToBoard_dividesByBoardScale() {
        // Root detector sees screen px; board-container units are screen px / scale.
        assertOffsetEquals(
            Offset(50f, 25f),
            VisionboardMath.screenPanToBoard(Offset(100f, 50f), boardScale = 2f)
        )
        assertOffsetEquals(
            Offset(100f, 50f),
            VisionboardMath.screenPanToBoard(Offset(100f, 50f), boardScale = 1f)
        )
    }

    @Test
    fun clampItemScale_boundsScale() {
        assertEquals(VisionboardMath.MIN_ITEM_SCALE, VisionboardMath.clampItemScale(0.01f), EPS)
        assertEquals(VisionboardMath.MAX_ITEM_SCALE, VisionboardMath.clampItemScale(99f), EPS)
        assertEquals(1.5f, VisionboardMath.clampItemScale(1.5f), EPS)
    }
}
