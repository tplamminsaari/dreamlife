package com.dreamlife.app.ui.screens

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreamlife.app.R
import com.dreamlife.app.repository.BoardRepository
import com.dreamlife.app.ui.export.ExportImportController
import com.dreamlife.app.ui.export.ExportImportMenu
import com.dreamlife.app.ui.visionboard.VisionboardCanvas
import com.dreamlife.app.ui.visionboard.VisionboardError
import com.dreamlife.app.ui.visionboard.VisionboardViewModel
import com.dreamlife.app.ui.visionboard.VisionboardViewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisionboardScreen(
    boardRepository: BoardRepository,
    exportImportController: ExportImportController?
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val factory = remember(boardRepository) { VisionboardViewModelFactory(boardRepository) }
    val viewModel: VisionboardViewModel = viewModel(factory = factory)
    val selectedId by viewModel.selectedId.collectAsState()
    val error by viewModel.error.collectAsState()
    var pendingDelete by remember { mutableStateOf(false) }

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
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        viewModel.dismissError()
    }

    Box(Modifier.fillMaxSize()) {
        VisionboardCanvas(
            viewModel = viewModel,
            onBoardInteract = { appBarAutoHide.onInteract() },
            modifier = Modifier.fillMaxSize()
        )
        AnimatedVisibility(
            visible = appBarVisible,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
            enter = slideInVertically(),
            exit = slideOutVertically()
        ) {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_visionboard)) },
                actions = {
                    // Placeholder creation UX until content sources land in #12.
                    IconButton(onClick = {
                        viewModel.addTextItem(
                            defaultText = context.getString(R.string.new_item_text),
                            density = density
                        )
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_item))
                    }
                    IconButton(onClick = { viewModel.recenterBoard() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.recenter_board))
                    }
                    if (selectedId != null) {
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
