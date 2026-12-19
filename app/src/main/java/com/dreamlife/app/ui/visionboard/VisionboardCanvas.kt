package com.dreamlife.app.ui.visionboard

import androidx.compose.foundation.border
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import kotlin.math.roundToInt

/**
 * The visionboard canvas: whole-board pan/zoom on empty space, per-item
 * move/rotate/scale when touching an item, tap to select, tap empty space to
 * deselect. Item positions come from [VisionboardMath.boardToScreen]; item gesture
 * deltas are converted back to board units by the ViewModel.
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
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, panDelta, zoom, _ ->
                    onBoardInteract()
                    val c = Offset(size.width / 2f, size.height / 2f)
                    viewModel.onBoardGesture(panDelta, zoom, centroid, c)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { viewModel.selectItem(null) })
            }
    ) {
        items.forEach { item ->
            BoardItemView(
                item = item,
                selected = item.id == selectedId,
                pan = pan,
                scale = scale,
                center = center,
                onSelect = { viewModel.selectItem(item.id) },
                onTransform = { panScreen, zoom, rotation ->
                    viewModel.onItemTransform(item.id, panScreen, zoom, rotation)
                }
            )
        }
    }
}

@Composable
private fun BoardItemView(
    item: BoardItem,
    selected: Boolean,
    pan: Offset,
    scale: Float,
    center: Offset,
    onSelect: () -> Unit,
    onTransform: (panScreen: Offset, zoom: Float, rotation: Float) -> Unit
) {
    val screenPos = VisionboardMath.boardToScreen(
        Offset(item.offsetX, item.offsetY), pan, scale, center
    )
    Box(
        Modifier
            .offset { IntOffset(screenPos.x.roundToInt(), screenPos.y.roundToInt()) }
            .graphicsLayer {
                rotationZ = item.rotation
                scaleX = item.scale
                scaleY = item.scale
            }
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
