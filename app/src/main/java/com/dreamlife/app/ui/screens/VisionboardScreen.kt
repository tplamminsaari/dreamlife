package com.dreamlife.app.ui.screens

import android.content.ActivityNotFoundException
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreamlife.app.R
import com.dreamlife.app.data.ImageStore
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.repository.BoardRepository
import com.dreamlife.app.ui.export.ExportImportController
import com.dreamlife.app.ui.export.ExportImportMenu
import com.dreamlife.app.ui.visionboard.BoardAsset
import com.dreamlife.app.ui.visionboard.BoardAssets
import com.dreamlife.app.ui.visionboard.BoardColors
import com.dreamlife.app.ui.visionboard.VisionboardCanvas
import com.dreamlife.app.ui.visionboard.VisionboardError
import com.dreamlife.app.ui.visionboard.VisionboardViewModel
import com.dreamlife.app.ui.visionboard.VisionboardViewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Package of the Gemini app; null launch intent means it is not installed. */
private const val GEMINI_PACKAGE = "com.google.android.apps.bard"

/** What the app bar and swatch row need to know about the selected item; derived so
 *  per-frame drag updates (offset changes) do not recompose the screen body. colorArgb
 *  is included so the active swatch border updates when a color is picked. */
private data class SelectedItemSummary(
    val id: String,
    val type: BoardItemType,
    val text: String?,
    val colorArgb: Int?
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VisionboardScreen(
    boardRepository: BoardRepository,
    exportImportController: ExportImportController?
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val imageStore = remember(context) { ImageStore(context) }
    val factory = remember(boardRepository) { VisionboardViewModelFactory(boardRepository) }
    val viewModel: VisionboardViewModel = viewModel(factory = factory)
    val itemsState = viewModel.items.collectAsState()
    val selectedId by viewModel.selectedId.collectAsState()
    val editMode by viewModel.editMode.collectAsState()
    // Derived so per-frame item-drag updates (offset changes) do not recompose the
    // whole screen body: the summary only changes when id/type/text actually change.
    val selectedItem by remember {
        derivedStateOf {
            itemsState.value.firstOrNull { it.id == selectedId }
                ?.let { SelectedItemSummary(it.id, it.type, it.text, it.colorArgb) }
        }
    }
    val error by viewModel.error.collectAsState()
    var pendingDelete by rememberSaveable { mutableStateOf(false) }
    var addMenuOpen by rememberSaveable { mutableStateOf(false) }
    var arrangeMenuOpen by rememberSaveable { mutableStateOf(false) }
    var editDialogOpen by rememberSaveable { mutableStateOf(false) }
    var editText by rememberSaveable { mutableStateOf("") }

    // Top app bar overlays the full-bleed canvas and auto-hides while panning,
    // returning shortly after the last board gesture.
    var appBarVisible by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val appBarAutoHide = remember(scope) {
        AppBarAutoHide(
            scope = scope,
            onHide = { appBarVisible = false },
            onShow = { appBarVisible = true }
        )
    }

    // Flush pending edits when leaving the screen: viewModelScope is already
    // cancelled by the time onCleared runs, so ON_STOP is the last reliable chance.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(viewModel, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.flushPendingEdits()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(error) {
        val cause = error ?: return@LaunchedEffect
        val message = when (cause) {
            VisionboardError.SAVE_FAILED -> context.getString(R.string.error_save_failed)
            VisionboardError.ADD_FAILED -> context.getString(R.string.error_add_failed)
            VisionboardError.DELETE_FAILED -> context.getString(R.string.error_delete_failed)
            VisionboardError.LOAD_FAILED -> context.getString(R.string.error_load_failed)
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        viewModel.dismissError()
    }

    // Android Photo Picker: no storage permission needed. The picked content:// URI is
    // transient, so the image is copied into app-private storage before pinning.
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val path = try {
                withContext(Dispatchers.IO) { imageStore.copyToPrivateStorage(uri).absolutePath }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, context.getString(R.string.image_load_failed), Toast.LENGTH_LONG).show()
                null
            }
            if (path != null) viewModel.addImageItem(path, density)
        }
    }

    fun showGeminiNotInstalled() {
        Toast.makeText(context, context.getString(R.string.gemini_not_installed), Toast.LENGTH_LONG).show()
    }

    Box(Modifier.fillMaxSize()) {
        VisionboardCanvas(
            viewModel = viewModel,
            onBoardInteract = { appBarAutoHide.onInteract() },
            modifier = Modifier.fillMaxSize()
        )
        // Onboarding hint while the board is empty, worded per mode (viewing mode
        // points to the pen because + is hidden there). Plain Text without pointer
        // input, so board gestures still reach the canvas underneath; kept in the
        // screen (not the canvas) to leave the gesture wiring untouched.
        if (itemsState.value.isEmpty()) {
            Text(
                text = stringResource(
                    if (editMode) R.string.canvas_empty_hint else R.string.canvas_empty_hint_viewing
                ),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        AnimatedVisibility(
            visible = appBarVisible,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
            enter = slideInVertically(),
            exit = slideOutVertically()
        ) {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_visionboard),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    // Mode toggle is always the first action: the pen enters edit
                    // mode, the checkmark ends the session (the ViewModel clears the
                    // selection and flushes pending edits on exit).
                    if (editMode) {
                        IconButton(onClick = { viewModel.setEditMode(false) }) {
                            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.done_editing))
                        }
                    } else {
                        IconButton(onClick = { viewModel.setEditMode(true) }) {
                            Icon(Icons.Filled.Create, contentDescription = stringResource(R.string.edit_board))
                        }
                    }
                    // One add menu keeps the bar usable on narrow portrait screens:
                    // direct icons for every content source would overflow the bar
                    // once the selection-dependent Edit/Delete actions appear.
                    // Adding is an edit-mode action, so the trigger is gated too.
                    Box {
                        if (editMode) {
                            IconButton(onClick = { addMenuOpen = true }) {
                                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_item))
                            }
                        }
                        DropdownMenu(
                            expanded = addMenuOpen && editMode,
                            onDismissRequest = { addMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_add_text)) },
                                onClick = {
                                    addMenuOpen = false
                                    viewModel.addTextItem(
                                        defaultText = context.getString(R.string.new_item_text),
                                        density = density
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_add_gallery)) },
                                onClick = {
                                    addMenuOpen = false
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            )
                            // Gemini flow: the Gemini app cannot hand a generated image
                            // back to another app directly, so the round-trip is: launch
                            // Gemini, the user generates and saves the image to the
                            // gallery, returns here, and pins it via the gallery action.
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_add_gemini)) },
                                onClick = {
                                    addMenuOpen = false
                                    val intent = context.packageManager.getLaunchIntentForPackage(GEMINI_PACKAGE)
                                    try {
                                        if (intent != null) {
                                            context.startActivity(intent)
                                        } else {
                                            showGeminiNotInstalled()
                                        }
                                    } catch (e: ActivityNotFoundException) {
                                        // Uninstalled between lookup and launch.
                                        showGeminiNotInstalled()
                                    }
                                }
                            )
                            HorizontalDivider()
                            Text(
                                text = stringResource(R.string.shapes_section),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            FlowRow(Modifier.padding(horizontal = 8.dp)) {
                                BoardAssets.shapes.forEach { asset ->
                                    AssetGridCell(asset) {
                                        addMenuOpen = false
                                        viewModel.addAssetItem(asset, density)
                                    }
                                }
                            }
                            Text(
                                text = stringResource(R.string.stamps_section),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            FlowRow(Modifier.padding(horizontal = 8.dp)) {
                                BoardAssets.stamps.forEach { asset ->
                                    AssetGridCell(asset) {
                                        addMenuOpen = false
                                        viewModel.addAssetItem(asset, density)
                                    }
                                }
                            }
                        }
                    }
                    if (editMode && selectedItem?.type == BoardItemType.TEXT) {
                        IconButton(onClick = {
                            editText = selectedItem?.text.orEmpty()
                            editDialogOpen = true
                        }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit_item))
                        }
                    }
                    IconButton(onClick = { viewModel.recenterBoard() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.recenter_board))
                    }
                    if (editMode && selectedId != null) {
                        // Item-scoped actions (size, z-order) in a dropdown (same
                        // pattern as the Add menu): text labels stay unambiguous where
                        // icons would be cryptic, and one trigger keeps the bar from
                        // overflowing on narrow screens. Larger/Smaller are the
                        // discrete, accessible alternative to pinch-resizing.
                        Box {
                            TextButton(onClick = { arrangeMenuOpen = true }) {
                                Text(stringResource(R.string.arrange_item))
                            }
                            DropdownMenu(
                                expanded = arrangeMenuOpen,
                                onDismissRequest = { arrangeMenuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.larger_item)) },
                                    onClick = {
                                        arrangeMenuOpen = false
                                        viewModel.enlargeSelected()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.smaller_item)) },
                                    onClick = {
                                        arrangeMenuOpen = false
                                        viewModel.shrinkSelected()
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.bring_to_front)) },
                                    onClick = {
                                        arrangeMenuOpen = false
                                        viewModel.bringSelectedToFront()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.send_to_back)) },
                                    onClick = {
                                        arrangeMenuOpen = false
                                        viewModel.sendSelectedToBack()
                                    }
                                )
                            }
                        }
                        IconButton(onClick = { pendingDelete = true }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.delete_item)
                            )
                        }
                    }
                    ExportImportMenu(exportImportController)
                }
            )
        }
        // Tint palette for the selected shape/stamp. Bottom-anchored so the app bar
        // keeps its current actions; shown only in edit mode with a SHAPE/STAMP
        // selected (the ViewModel guards the same types on write).
        AnimatedVisibility(
            visible = editMode && selectedItem?.let {
                it.type == BoardItemType.SHAPE || it.type == BoardItemType.STAMP
            } == true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            ColorSwatchRow(
                selectedArgb = selectedItem?.colorArgb,
                onColorSelected = { viewModel.setSelectedColor(it) }
            )
        }
    }

    if (pendingDelete) {
        AlertDialog(
            onDismissRequest = { pendingDelete = false },
            title = { Text(stringResource(R.string.delete_item_title)) },
            text = { Text(stringResource(R.string.delete_item_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = false
                    viewModel.deleteSelected()
                }) {
                    Text(stringResource(R.string.delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Selection is not saved across process death, so restored open flags with no
    // selected item must not leak stale state into the next selection/edit.
    LaunchedEffect(selectedItem) {
        if (selectedItem == null) {
            editDialogOpen = false
            arrangeMenuOpen = false
        }
    }

    // Ending an edit session closes every open editing surface; the ViewModel
    // separately clears the selection (which the effect above reacts to).
    LaunchedEffect(editMode) {
        if (!editMode) {
            addMenuOpen = false
            arrangeMenuOpen = false
            editDialogOpen = false
            pendingDelete = false
        }
    }

    val item = selectedItem
    if (editDialogOpen && item != null) {
        AlertDialog(
            onDismissRequest = { editDialogOpen = false },
            title = { Text(stringResource(R.string.edit_item_title)) },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    maxLines = 4
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        editDialogOpen = false
                        viewModel.updateItemText(item.id, editText.trim())
                    },
                    // Blank text would render a near-invisible, undiscoverable item.
                    enabled = editText.isNotBlank()
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editDialogOpen = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

/** Grid cell for the add menu's shape/stamp rows: icon with its label as description. */
@Composable
private fun AssetGridCell(asset: BoardAsset, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Image(
            painter = painterResource(asset.resId),
            contentDescription = stringResource(asset.labelRes),
            modifier = Modifier.size(24.dp),
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary)
        )
    }
}

/**
 * Bottom tint palette for the selected shape/stamp. The active swatch gets a thick
 * border; "Default color" (null) restores the theme primary. The container consumes
 * all pointer events so taps on the row never reach the board detectors underneath
 * (they require unconsumed events, so a row tap cannot pan or deselect the board).
 */
@Composable
private fun ColorSwatchRow(selectedArgb: Int?, onColorSelected: (Int?) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BoardColors.palette.forEach { swatch ->
                val label = stringResource(swatch.labelRes)
                val active = swatch.argb == selectedArgb
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            swatch.argb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
                        )
                        .border(
                            width = if (active) 3.dp else 1.dp,
                            color = if (active) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                            shape = CircleShape
                        )
                        .clickable { onColorSelected(swatch.argb) }
                        .semantics { contentDescription = label }
                )
            }
        }
    }
}

/**
 * Debounces top-app-bar visibility: hides on the first interaction of a gesture and
 * shows again after [HIDE_DELAY_MS] without further interaction. Plain class so the
 * Job is never held in Compose state. Per-frame calls only update a timestamp; a
 * single waiter coroutine per gesture re-checks it, so ~60 calls/s stay cheap and
 * onHide/onShow fire only on actual transitions.
 */
private class AppBarAutoHide(
    private val scope: CoroutineScope,
    private val onHide: () -> Unit,
    private val onShow: () -> Unit
) {
    companion object {
        private const val HIDE_DELAY_MS = 2_000L
    }

    private var job: Job? = null
    private var hidden = false
    private var lastInteractMs = 0L

    fun onInteract() {
        lastInteractMs = SystemClock.uptimeMillis()
        if (!hidden) {
            hidden = true
            onHide()
        }
        if (job?.isActive == true) return
        job = scope.launch {
            while (true) {
                delay(HIDE_DELAY_MS)
                if (SystemClock.uptimeMillis() - lastInteractMs >= HIDE_DELAY_MS) {
                    hidden = false
                    onShow()
                    break
                }
            }
        }
    }
}
