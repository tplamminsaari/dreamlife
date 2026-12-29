package com.dreamlife.app.ui.visionboard

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.dreamlife.app.R
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import kotlin.math.roundToInt

const val VISIONBOARD_CANVAS_TAG = "visionboard_canvas"

/**
 * The visionboard canvas: whole-board pan/zoom everywhere, plus per-item
 * move/rotate/scale and tap-to-select — but ONLY in edit mode. In viewing mode
 * (the default) items install no pointer input at all, so touches on them fall
 * through to the board detectors and drags starting on an item pan/zoom the view
 * instead of moving the item. In edit mode the transform detector lives only on the
 * SELECTED item; the root detector routes multi-finger gestures by selection, so
 * pinch/rotate anywhere transforms the selected item (or zooms the board when
 * nothing is selected). Tap on empty space deselects (edit mode).
 *
 * The board transform is applied ONCE to the items container via graphicsLayer
 * (scale around the canvas center + translation), so zooming scales item content as
 * well as positions. That layer IS [VisionboardMath]'s model
 * (screen = center + pan + boardPoint * scale); [VisionboardCanvasTest] pins that the
 * layer wiring and the math agree. Item offsets are stored in dp and converted to px
 * here. Item gesture detectors sit inside the item layer, so their pan deltas arrive
 * in item-local space and are converted by the ViewModel.
 */
@Composable
fun VisionboardCanvas(
    viewModel: VisionboardViewModel,
    onBoardInteract: () -> Unit,
    modifier: Modifier = Modifier
) {
    val items by viewModel.items.collectAsState()
    val selectedId by viewModel.selectedId.collectAsState()
    val editMode by viewModel.editMode.collectAsState()
    val pan by viewModel.boardPan.collectAsState()
    val scale by viewModel.boardScale.collectAsState()
    val density = LocalDensity.current.density
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
    // Tracks whether the current board gesture actually moved (past touch slop), so a
    // sub-slop wobble does not fire the deselect tap.
    val boardMoved = remember { booleanArrayOf(false) }
    // pointerInput(Unit) captures values from the first composition; read the latest
    // callback through state so a recomposition never leaves a stale lambda behind.
    val currentOnBoardInteract by rememberUpdatedState(onBoardInteract)
    // Same stale-capture rule for the root detector's routing inputs: read the latest
    // mode/selection/scale through state so a recomposition mid-gesture cannot leave
    // stale routing decisions behind.
    val currentEditMode by rememberUpdatedState(editMode)
    val currentSelectedId by rememberUpdatedState(selectedId)
    val currentBoardScale by rememberUpdatedState(scale)

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag(VISIONBOARD_CANVAS_TAG)
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, panDelta, zoom, rotation ->
                    boardMoved[0] = true
                    currentOnBoardInteract()
                    val c = Offset(size.width / 2f, size.height / 2f)
                    // Selection routes multi-finger transforms: in edit mode with an
                    // item selected, pinch/rotate ANYWHERE (empty space or another
                    // item — unselected items install no transform detector) resizes/
                    // rotates the SELECTED item; with no selection the gesture zooms
                    // the board. One-finger drags (zoom == 1, rotation == 0) always
                    // pan the board from here. Root panDelta is screen px; dividing by
                    // the board scale yields the same board-container px units that
                    // itemPanLocalToBoard produces inside the item layer.
                    val routeId = currentSelectedId
                    if (currentEditMode && routeId != null && (zoom != 1f || rotation != 0f)) {
                        viewModel.onItemTransformBoardUnits(
                            routeId,
                            VisionboardMath.screenPanToBoard(panDelta, currentBoardScale),
                            zoom,
                            rotation,
                            density
                        )
                    } else {
                        viewModel.onBoardGesture(panDelta, zoom, centroid, c)
                    }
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
                    // Board layer: scale around the canvas center (default
                    // transformOrigin) + translation, matching VisionboardMath.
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
                            editMode = editMode,
                            center = center,
                            density = density,
                            onSelect = { viewModel.selectItem(item.id) },
                            onInteract = { currentOnBoardInteract() },
                            onTransform = { panLocal, zoom, rotation ->
                                viewModel.onItemTransform(item.id, panLocal, zoom, rotation, density)
                            },
                            onGestureEnd = { viewModel.flushPendingEdits() }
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
    editMode: Boolean,
    center: Offset,
    density: Float,
    onSelect: () -> Unit,
    onInteract: () -> Unit,
    onTransform: (panLocal: Offset, zoom: Float, rotation: Float) -> Unit,
    onGestureEnd: () -> Unit
) {
    // Item offsets are dp; the container layer applies the board transform.
    val layoutPos = center + Offset(item.offsetX * density, item.offsetY * density)
    val selectLabel = stringResource(R.string.select_item)
    Box(
        Modifier
            // Stacking is explicit, not just the DAO's ORDER BY: a future list
            // reorder must not silently change layering.
            .zIndex(item.zIndex)
            .offset { IntOffset(layoutPos.x.roundToInt(), layoutPos.y.roundToInt()) }
            // IMPORTANT modifier order: graphicsLayer BEFORE pointerInput. Pointer
            // deltas are delivered inverse-transformed by every graphicsLayer between
            // the detector and the root, so these detectors must sit INSIDE both the
            // item layer (here) and the board container layer for
            // VisionboardMath.itemPanLocalToBoard's conversion to hold. Swapping the
            // order silently breaks dragging while the pure-math tests stay green;
            // VisionboardCanvasTest fails loudly if that ever happens.
            .graphicsLayer {
                rotationZ = item.rotation
                scaleX = item.scale
                scaleY = item.scale
            }
            .semantics(mergeDescendants = true) {
                // Merged so TalkBack reads the item text once, not twice; the
                // onClick action makes the item selectable without touch exploration.
                // Selection is an edit-mode concept, so the action exists only there.
                if (editMode) onClick(label = selectLabel) { onSelect(); true }
                this.selected = selected
            }
            .testTag("board_item_${item.id}")
            // Viewing mode installs NO item pointer input, so touches on items fall
            // through to the board's pan/zoom detectors: a drag starting on an item
            // pans the view instead of moving the item. Edit mode installs
            // tap-to-select and flush-on-up on every item, but the transform detector
            // only on the SELECTED item — unselected items fall through to the root,
            // which routes pinch/rotate by selection. graphicsLayer stays before
            // every pointerInput.
            .then(
                if (editMode) {
                    Modifier
                        .pointerInput(item.id) {
                            detectTapGestures(onTap = { onSelect() })
                        }
                        // Transform detector only on the SELECTED item: unselected
                        // items let gestures fall through to the root, which routes
                        // multi-finger transforms by selection (see the root detector).
                        // Consequence: a one-finger drag on an unselected item pans
                        // the board — manipulating an object requires selecting it.
                        .then(
                            if (selected) {
                                Modifier.pointerInput(item.id) {
                                    detectTransformGestures { _, panDelta, zoom, rotation ->
                                        onInteract()
                                        onTransform(panDelta, zoom, rotation)
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                        .pointerInput(item.id) {
                            // Flush pending edits when every pointer is up, so a process
                            // kill right after a drag cannot lose the transform inside the
                            // debounce window. Reads pressed state only; never consumes.
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                } while (event.changes.any { it.pressed })
                                onGestureEnd()
                            }
                        }
                } else {
                    Modifier
                }
            )
    ) {
        ItemContent(item, selected)
    }
}

/** Load state for an IMAGE item's bitmap. */
private sealed interface ItemImageState {
    data object Loading : ItemImageState
    data class Ready(val bitmap: ImageBitmap) : ItemImageState
    data object Missing : ItemImageState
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
        BoardItemType.IMAGE -> {
            val imageState by produceState<ItemImageState>(ItemImageState.Loading, item.sourceUri) {
                value = if (item.sourceUri == null) {
                    ItemImageState.Missing
                } else {
                    BoardImageLoader.load(item.sourceUri)?.let { ItemImageState.Ready(it) }
                        ?: ItemImageState.Missing
                }
            }
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = selectionBorder
            ) {
                when (val state = imageState) {
                    ItemImageState.Loading -> Box(
                        Modifier.size(200.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                    is ItemImageState.Ready -> {
                        // Card follows the bitmap's aspect ratio (clamped to 16:4 either
                        // way); padding sits OUTSIDE the size so the content area keeps
                        // the exact ratio and Fit only letterboxes beyond the clamp.
                        val (w, h) = BoardImageMath.cardSizeDp(state.bitmap.width, state.bitmap.height)
                        Image(
                            bitmap = state.bitmap,
                            contentDescription = stringResource(R.string.board_image_description),
                            modifier = Modifier
                                .padding(8.dp)
                                .size(w.dp, h.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                    ItemImageState.Missing -> Text(
                        text = stringResource(R.string.image_missing),
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
        BoardItemType.SHAPE, BoardItemType.STAMP -> {
            val asset = remember(item.sourceUri) { BoardAssets.byName(item.sourceUri) }
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = selectionBorder.defaultMinSize(96.dp, 96.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (asset != null) {
                        Image(
                            painter = painterResource(asset.resId),
                            contentDescription = stringResource(asset.labelRes),
                            modifier = Modifier
                                .size(72.dp)
                                .padding(12.dp),
                            colorFilter = ColorFilter.tint(
                                item.colorArgb?.let { Color(it) }
                                    ?: MaterialTheme.colorScheme.primary
                            )
                        )
                    } else {
                        // Persisted asset name no longer resolves (asset removed in an
                        // update): fall back to a text placeholder instead of crashing.
                        Text(
                            text = item.type.name,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
