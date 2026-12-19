package com.dreamlife.app.ui.visionboard

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import kotlin.math.roundToInt

const val VISIONBOARD_CANVAS_TAG = "visionboard_canvas"

/**
 * The visionboard canvas: whole-board pan/zoom on empty space, per-item
 * move/rotate/scale when touching an item, tap to select, tap empty space to deselect.
 *
 * The board transform is applied ONCE to the items container via graphicsLayer
 * (scale around the canvas center + translation), so zooming scales item content as
 * well as positions — matching [VisionboardMath]'s model
 * (screen = center + pan + boardPoint * scale). Item offsets are stored in dp and
 * converted to px here. Item gesture detectors sit inside the item layer, so their
 * pan deltas arrive in item-local space and are converted by the ViewModel.
 */
@Composable
fun VisionboardCanvas(
    viewModel: VisionboardViewModel,
    onBoardInteract: () -> Unit,
    modifier: Modifier = Modifier
) {
    val items by viewModel.items.collectAsState()
    val selectedId by viewModel.selectedId.collectAsState()
    val pan by viewModel.boardPan.collectAsState()
    val scale by viewModel.boardScale.collectAsState()
    val density = LocalDensity.current.density
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
    // Tracks whether the current board gesture actually moved (past touch slop), so a
    // sub-slop wobble does not fire the deselect tap.
    val boardMoved = remember { booleanArrayOf(false) }

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag(VISIONBOARD_CANVAS_TAG)
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, panDelta, zoom, _ ->
                    boardMoved[0] = true
                    onBoardInteract()
                    val c = Offset(size.width / 2f, size.height / 2f)
                    viewModel.onBoardGesture(panDelta, zoom, centroid, c)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    if (!boardMoved[0]) viewModel.selectItem(null)
                    boardMoved[0] = false
                })
            }
            .pointerInput(Unit) {
                // Reset the moved-flag on every new touch so a past-slop transform
                // followed by a tap does not leave stale state. Sub-slop behavior
                // still needs on-device confirmation (see PR notes).
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    boardMoved[0] = false
                }
            }
    ) {
        // Guard the first frame: center is (0,0) until the first layout pass.
        if (canvasSize != IntSize.Zero) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = pan.x
                        translationY = pan.y
                    }
            ) {
                items.forEach { item ->
                    key(item.id) {
                        BoardItemView(
                            item = item,
                            selected = item.id == selectedId,
                            center = center,
                            density = density,
                            onSelect = { viewModel.selectItem(item.id) },
                            onTransform = { panLocal, zoom, rotation ->
                                viewModel.onItemTransform(item.id, panLocal, zoom, rotation, density)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardItemView(
    item: BoardItem,
    selected: Boolean,
    center: Offset,
    density: Float,
    onSelect: () -> Unit,
    onTransform: (panLocal: Offset, zoom: Float, rotation: Float) -> Unit
) {
    // Item offsets are dp; the container layer applies the board transform.
    val layoutPos = center + Offset(item.offsetX * density, item.offsetY * density)
    val description = item.text ?: item.type.name
    Box(
        Modifier
            .offset { IntOffset(layoutPos.x.roundToInt(), layoutPos.y.roundToInt()) }
            .graphicsLayer {
                rotationZ = item.rotation
                scaleX = item.scale
                scaleY = item.scale
            }
            .semantics { contentDescription = "Board item: $description" }
            .testTag("board_item_${item.id}")
            .pointerInput(item.id) {
                detectTapGestures(onTap = { onSelect() })
            }
            .pointerInput(item.id) {
                detectTransformGestures { _, panDelta, zoom, rotation ->
                    onTransform(panDelta, zoom, rotation)
                }
            }
    ) {
        ItemContent(item, selected)
    }
}

@Composable
private fun ItemContent(item: BoardItem, selected: Boolean) {
    val shape = RoundedCornerShape(12.dp)
    val selectionBorder = if (selected) {
        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
    } else {
        Modifier
    }
    when (item.type) {
        BoardItemType.TEXT -> Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = selectionBorder
        ) {
            Text(
                text = item.text.orEmpty(),
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.titleMedium
            )
        }
        else -> Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = selectionBorder.defaultMinSize(96.dp, 96.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = item.type.name,
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
