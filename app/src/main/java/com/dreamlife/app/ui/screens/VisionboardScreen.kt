package com.dreamlife.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreamlife.app.DreamlifeApplication
import com.dreamlife.app.R
import com.dreamlife.app.ui.export.ExportImportController
import com.dreamlife.app.ui.export.ExportImportMenu
import com.dreamlife.app.ui.visionboard.VisionboardCanvas
import com.dreamlife.app.ui.visionboard.VisionboardViewModel
import com.dreamlife.app.ui.visionboard.VisionboardViewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisionboardScreen(exportImportController: ExportImportController?) {
    val context = LocalContext.current
    val app = context.applicationContext as DreamlifeApplication
    val viewModel: VisionboardViewModel = viewModel(
        factory = VisionboardViewModelFactory(app.boardRepository)
    )
    val selectedId by viewModel.selectedId.collectAsState()

    // Top app bar overlays the full-bleed canvas and auto-hides while panning,
    // returning shortly after the last board gesture.
    var appBarVisible by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    var hideJob by remember { mutableStateOf<Job?>(null) }

    fun onBoardInteract() {
        appBarVisible = false
        hideJob?.cancel()
        hideJob = scope.launch {
            delay(2_000)
            appBarVisible = true
        }
    }

    Box(Modifier.fillMaxSize()) {
        VisionboardCanvas(
            viewModel = viewModel,
            onBoardInteract = ::onBoardInteract,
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
                    IconButton(onClick = { viewModel.addTextItem() }) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_item))
                    }
                    if (selectedId != null) {
                        IconButton(onClick = { viewModel.deleteSelected() }) {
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
}
