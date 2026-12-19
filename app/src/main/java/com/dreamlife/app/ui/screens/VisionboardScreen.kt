package com.dreamlife.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.dreamlife.app.R
import com.dreamlife.app.ui.export.ExportImportController
import com.dreamlife.app.ui.export.ExportImportMenu

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisionboardScreen(exportImportController: ExportImportController?) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_visionboard)) },
                actions = { ExportImportMenu(exportImportController) }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.visionboard_placeholder),
                style = MaterialTheme.typography.headlineLarge
            )
        }
    }
}
