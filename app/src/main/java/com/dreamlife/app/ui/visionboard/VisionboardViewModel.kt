package com.dreamlife.app.ui.visionboard

import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreamlife.app.data.ImageStore
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.repository.BoardRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** User-facing failure causes; the screen resolves them to string resources. */
enum class VisionboardError { SAVE_FAILED, ADD_FAILED, DELETE_FAILED, LOAD_FAILED }

/**
 * State for the visionboard canvas: board pan/zoom, item list, and selection.
 *
 * Item edits are applied to an in-memory overlay immediately (smooth gestures) and
 * persisted to Room after [persistDebounceMs] of inactivity. A single flush job writes
 * ALL pending edits via upsert, so editing item B can never cancel item A's pending
 * write. Room emissions merge with the overlay, so the UI never jumps back to stale
 * values mid-edit.
 *
 * Item offsets are stored in dp (not raw px) so boards render consistently across
 * densities and screen sizes; [density] parameters convert at the edges.
 *
 * All public functions are main-thread confined (plain fields, no synchronization).
 * All Room writes go through [writeMutex] so a delete can never be overtaken by an
 * in-flight upsert of the same row.
 */
class VisionboardViewModel(
    private val repository: BoardRepository,
    private val persistDebounceMs: Long = 400L
) : ViewModel() {

    companion object {
        private const val TAG = "VisionboardVM"

        /** Factor for the Arrange menu's Larger/Smaller steps (shrink uses the reciprocal). */
        private const val SCALE_STEP = 1.25f
    }

    private val _items = MutableStateFlow<List<BoardItem>>(emptyList())
    val items: StateFlow<List<BoardItem>> = _items.asStateFlow()

    private val _selectedId = MutableStateFlow<String?>(null)
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

    /**
     * Viewing mode (false) is the default: the canvas installs no item gesture
     * detectors and the screen hides all editing actions, so panning can never move
     * an item. Edit mode (true) enables the full interaction set. Session state, not
     * persisted — every fresh view model starts in viewing mode. Mutating functions
     * assume edit mode; the UI and canvas enforce it.
     */
    private val _editMode = MutableStateFlow(false)
    val editMode: StateFlow<Boolean> = _editMode.asStateFlow()

    private val _boardPan = MutableStateFlow(Offset.Zero)
    val boardPan: StateFlow<Offset> = _boardPan.asStateFlow()

    private val _boardScale = MutableStateFlow(1f)
    val boardScale: StateFlow<Float> = _boardScale.asStateFlow()

    private val _error = MutableStateFlow<VisionboardError?>(null)
    val error: StateFlow<VisionboardError?> = _error.asStateFlow()

    /** In-progress edits not yet persisted; merged over Room emissions. */
    private val editing = mutableMapOf<String, BoardItem>()
    private var persistJob: Job? = null
    private val writeMutex = Mutex()
    private var localTopZ = 0f

    init {
        viewModelScope.launch {
            try {
                repository.getAllItems().collect { roomItems ->
                    _items.value = roomItems.map { editing[it.id] ?: it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A flow failure must not escape viewModelScope and crash the app.
                Log.e(TAG, "Failed to load board items", e)
                _error.value = VisionboardError.LOAD_FAILED
            }
        }
    }

    /** Applies a whole-board pan/zoom gesture. [center] is the canvas center in screen px. */
    fun onBoardGesture(pan: Offset, zoom: Float, focalScreen: Offset, center: Offset) {
        val (zoomedPan, newScale) = VisionboardMath.zoomBoard(
            _boardPan.value, _boardScale.value, zoom, focalScreen, center
        )
        _boardPan.value = VisionboardMath.panBoard(zoomedPan, pan)
        _boardScale.value = newScale
    }

    /** Resets the board transform so all content is visible again. */
    fun recenterBoard() {
        _boardPan.value = Offset.Zero
        _boardScale.value = 1f
    }

    fun selectItem(id: String?) {
        // Viewing mode is consumption-only: selecting is an edit-mode concept.
        // Deselect (null) is always allowed so the board's tap handler stays simple.
        if (id != null && !_editMode.value) return
        _selectedId.value = id
    }

    /**
     * Enters/exits edit mode. Exiting clears the selection and flushes pending edits
     * immediately, so ending a session never leaves changes inside the debounce window.
     */
    fun setEditMode(enabled: Boolean) {
        _editMode.value = enabled
        if (!enabled) {
            _selectedId.value = null
            flushPendingEdits()
        }
    }

    fun dismissError() {
        _error.value = null
    }

    /**
     * Applies a per-item gesture. [panLocal] arrives in the item layer's local space
     * (see [VisionboardMath.itemPanLocalToBoard]); [density] converts the resulting
     * px delta to the dp units offsets are stored in. Persisted via a debounced flush.
     */
    fun onItemTransform(
        id: String,
        panLocal: Offset,
        zoom: Float,
        rotation: Float,
        density: Float
    ) {
        val current = editing[id] ?: _items.value.firstOrNull { it.id == id } ?: return
        onItemTransformBoardUnits(
            id,
            VisionboardMath.itemPanLocalToBoard(panLocal, current.scale, current.rotation),
            zoom,
            rotation,
            density
        )
    }

    /**
     * Applies an item transform whose pan is already in board-container px (screen px
     * divided by the board scale) — used when the gesture was detected OUTSIDE the
     * item's layer and routed here by selection (see VisionboardCanvas). Produces the
     * same stored values as [onItemTransform] for the same physical finger movement.
     */
    fun onItemTransformBoardUnits(
        id: String,
        panBoard: Offset,
        zoom: Float,
        rotation: Float,
        density: Float
    ) {
        val current = editing[id] ?: _items.value.firstOrNull { it.id == id } ?: return
        val updated = current.copy(
            offsetX = current.offsetX + panBoard.x / density,
            offsetY = current.offsetY + panBoard.y / density,
            scale = VisionboardMath.clampItemScale(current.scale * zoom),
            // Normalize to [0, 360): Kotlin's % keeps the dividend's sign, so a
            // counter-clockwise turn past 0 would otherwise store a negative angle.
            rotation = ((current.rotation + rotation) % 360f + 360f) % 360f
        )
        editing[id] = updated
        _items.value = _items.value.map { if (it.id == id) updated else it }
        schedulePersist()
    }

    /** Flushes ALL pending edits after the debounce; any new edit reschedules the flush. */
    private fun schedulePersist() {
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            delay(persistDebounceMs)
            flushEditing()
        }
    }

    /**
     * Writes all pending edits immediately, cancelling the debounce. Called at gesture
     * end and from the screen on ON_STOP so a kill right after a drag cannot lose the
     * transform inside the debounce window.
     */
    fun flushPendingEdits() {
        persistJob?.cancel()
        persistJob = viewModelScope.launch { flushEditing() }
    }

    /**
     * Snapshots and writes every pending edit under [writeMutex], then removes exactly
     * the entries that were written. An edit that lands while the write is in flight
     * stores a newer value under the same id, which fails the value equality check and
     * survives; a reschedule also cancels this flush before the removal, in which case
     * the new job re-flushes everything.
     */
    private suspend fun flushEditing() {
        val toSave = editing.values.toList()
        if (toSave.isEmpty()) return
        try {
            writeMutex.withLock { repository.upsertItems(toSave) }
            toSave.forEach { editing.remove(it.id, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist item edits", e)
            _error.value = VisionboardError.SAVE_FAILED
        }
    }

    /**
     * Adds an item at the current board center, on top of the stack, and selects it.
     * [density] converts the center px to dp.
     */
    fun addTextItem(defaultText: String, density: Float) =
        addItem(BoardItemType.TEXT, text = defaultText, sourceUri = null, density = density)

    /** Pins an image already copied to app-private storage (see [ImageStore]). */
    fun addImageItem(imagePath: String, density: Float) =
        addItem(BoardItemType.IMAGE, text = null, sourceUri = imagePath, density = density)

    /** Pins a bundled shape/stamp; its [BoardAsset.name] is persisted as sourceUri. */
    fun addAssetItem(asset: BoardAsset, density: Float) =
        addItem(asset.type, text = null, sourceUri = asset.name, density = density)

    /**
     * Shared add path. The zIndex is computed synchronously (main-thread confined) so
     * two rapid adds cannot both read the same not-yet-emitted Room list and collide;
     * [localTopZ] tracks adds whose Room emission has not landed yet.
     */
    private fun addItem(type: BoardItemType, text: String?, sourceUri: String?, density: Float) {
        val topZ = maxOf(localTopZ, _items.value.maxOfOrNull { it.zIndex } ?: 0f) + 1f
        localTopZ = topZ
        viewModelScope.launch {
            val scale = _boardScale.value
            val centerPx = Offset(-_boardPan.value.x / scale, -_boardPan.value.y / scale)
            val item = BoardItem(
                type = type,
                sourceUri = sourceUri,
                text = text,
                offsetX = centerPx.x / density,
                offsetY = centerPx.y / density,
                zIndex = topZ
            )
            try {
                writeMutex.withLock { repository.upsertItem(item) }
                _selectedId.value = item.id
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to add item", e)
                _error.value = VisionboardError.ADD_FAILED
            }
        }
    }

    /** Updates a TEXT item's content; persisted via the debounced flush like transforms. */
    fun updateItemText(id: String, text: String) {
        val current = editing[id] ?: _items.value.firstOrNull { it.id == id } ?: return
        if (current.type != BoardItemType.TEXT) return
        val updated = current.copy(text = text)
        editing[id] = updated
        _items.value = _items.value.map { if (it.id == id) updated else it }
        schedulePersist()
    }

    fun deleteSelected() {
        val id = _selectedId.value ?: return
        _selectedId.value = null
        editing.remove(id)
        schedulePersist() // flush any OTHER pending edits; never cancel them silently
        viewModelScope.launch {
            try {
                // Serialized with flushes: an in-flight upsert of this row always
                // lands before the delete, so the row cannot be resurrected.
                writeMutex.withLock { repository.deleteItemById(id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete item", e)
                _error.value = VisionboardError.DELETE_FAILED
            }
        }
    }

    /**
     * Moves the selected item above all others. [localTopZ] guards against two rapid
     * raises colliding before the Room emission lands (same reason as in [addItem]).
     * Persisted via the debounced flush like transforms; selection is kept so the
     * action can be repeated or reversed.
     */
    fun bringSelectedToFront() {
        val id = _selectedId.value ?: return
        val current = editing[id] ?: _items.value.firstOrNull { it.id == id } ?: return
        val topZ = maxOf(localTopZ, _items.value.maxOfOrNull { it.zIndex } ?: 0f) + 1f
        localTopZ = topZ
        val updated = current.copy(zIndex = topZ)
        editing[id] = updated
        _items.value = _items.value.map { if (it.id == id) updated else it }
        schedulePersist()
    }

    /** Moves the selected item below all others; see [bringSelectedToFront]. */
    fun sendSelectedToBack() {
        val id = _selectedId.value ?: return
        val current = editing[id] ?: _items.value.firstOrNull { it.id == id } ?: return
        val bottomZ = (_items.value.minOfOrNull { it.zIndex } ?: 0f) - 1f
        val updated = current.copy(zIndex = bottomZ)
        editing[id] = updated
        _items.value = _items.value.map { if (it.id == id) updated else it }
        schedulePersist()
    }

    /** Scales the selected item up by [SCALE_STEP]; clamped to the item scale range. */
    fun enlargeSelected() = scaleSelected(SCALE_STEP)

    /** Scales the selected item down by [SCALE_STEP]; clamped to the item scale range. */
    fun shrinkSelected() = scaleSelected(1f / SCALE_STEP)

    /**
     * Shared path for [enlargeSelected]/[shrinkSelected]: discrete alternative to
     * pinch-resizing, with the same overlay + debounced persist and kept selection.
     */
    private fun scaleSelected(factor: Float) {
        val id = _selectedId.value ?: return
        val current = editing[id] ?: _items.value.firstOrNull { it.id == id } ?: return
        val updated = current.copy(scale = VisionboardMath.clampItemScale(current.scale * factor))
        editing[id] = updated
        _items.value = _items.value.map { if (it.id == id) updated else it }
        schedulePersist()
    }

    /**
     * Sets the selected SHAPE/STAMP item's tint; null restores the theme primary.
     * No-op without a selection or for other item types. Same overlay + debounced
     * persist as the other discrete actions; selection is kept so colors can be
     * compared while the swatch row stays open.
     */
    fun setSelectedColor(argb: Int?) {
        val id = _selectedId.value ?: return
        val current = editing[id] ?: _items.value.firstOrNull { it.id == id } ?: return
        if (current.type != BoardItemType.SHAPE && current.type != BoardItemType.STAMP) return
        if (current.colorArgb == argb) return
        val updated = current.copy(colorArgb = argb)
        editing[id] = updated
        _items.value = _items.value.map { if (it.id == id) updated else it }
        schedulePersist()
    }
}
