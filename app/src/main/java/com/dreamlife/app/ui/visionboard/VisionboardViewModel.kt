package com.dreamlife.app.ui.visionboard

import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.repository.BoardRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * State for the visionboard canvas: board pan/zoom, item list, and selection.
 *
 * Item edits are applied to an in-memory overlay immediately (smooth gestures) and
 * persisted to Room after [PERSIST_DEBOUNCE_MS] of inactivity, so a drag does not
 * write to the database on every frame. Room emissions merge with the overlay, so
 * the UI never jumps back to stale values mid-edit.
 */
class VisionboardViewModel(private val repository: BoardRepository) : ViewModel() {

    companion object {
        private const val PERSIST_DEBOUNCE_MS = 400L
    }

    private val _items = MutableStateFlow<List<BoardItem>>(emptyList())
    val items: StateFlow<List<BoardItem>> = _items.asStateFlow()

    private val _selectedId = MutableStateFlow<String?>(null)
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

    private val _boardPan = MutableStateFlow(Offset.Zero)
    val boardPan: StateFlow<Offset> = _boardPan.asStateFlow()

    private val _boardScale = MutableStateFlow(1f)
    val boardScale: StateFlow<Float> = _boardScale.asStateFlow()

    /** In-progress edits not yet persisted; merged over Room emissions. */
    private val editing = mutableMapOf<String, BoardItem>()
    private var persistJob: Job? = null

    init {
        viewModelScope.launch {
            repository.getAllItems().collect { roomItems ->
                _items.value = roomItems.map { editing[it.id] ?: it }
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

    fun selectItem(id: String?) {
        _selectedId.value = id
    }

    /**
     * Applies a per-item gesture: [panScreen] in screen px, [zoom] as a factor and
     * [rotation] in degrees. Persisted debounced via [schedulePersist].
     */
    fun onItemTransform(id: String, panScreen: Offset, zoom: Float, rotation: Float) {
        val current = editing[id] ?: _items.value.firstOrNull { it.id == id } ?: return
        val panBoard = VisionboardMath.itemPanToBoard(panScreen, _boardScale.value)
        val updated = current.copy(
            offsetX = current.offsetX + panBoard.x,
            offsetY = current.offsetY + panBoard.y,
            scale = VisionboardMath.clampItemScale(current.scale * zoom),
            rotation = current.rotation + rotation
        )
        editing[id] = updated
        _items.value = _items.value.map { if (it.id == id) updated else it }
        schedulePersist(id)
    }

    private fun schedulePersist(id: String) {
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            delay(PERSIST_DEBOUNCE_MS)
            val toSave = editing[id] ?: return@launch
            repository.updateItem(toSave)
            editing.remove(id)
        }
    }

    /**
     * Adds a text item at the current board center, on top of the stack, and selects it.
     * Placeholder creation UX until content sources land in #12.
     */
    fun addTextItem() {
        viewModelScope.launch {
            val scale = _boardScale.value
            val centerBoard = Offset(-_boardPan.value.x / scale, -_boardPan.value.y / scale)
            val topZ = _items.value.maxOfOrNull { it.zIndex } ?: 0f
            val item = BoardItem(
                type = BoardItemType.TEXT,
                text = "New idea",
                offsetX = centerBoard.x,
                offsetY = centerBoard.y,
                zIndex = topZ + 1f
            )
            repository.upsertItem(item)
            _selectedId.value = item.id
        }
    }

    fun deleteSelected() {
        val id = _selectedId.value ?: return
        _selectedId.value = null
        editing.remove(id)
        persistJob?.cancel()
        viewModelScope.launch {
            repository.deleteItemById(id)
        }
    }
}
