package com.dreamlife.app.ui.export

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.dreamlife.app.R
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Top-app-bar overflow menu with the Drive export/import actions. Shows status
 * messages as toasts and handles the Google consent resolution intent when needed.
 *
 * When [controller] is null (DriveExportConfig.ENABLED == false, see #20), the items
 * show "Not implemented" instead of running the flow.
 */
@Composable
fun ExportImportMenu(controller: ExportImportController?) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val fallbackState = remember { MutableStateFlow<ExportImportState>(ExportImportState.Idle) }
    val state by (controller?.state ?: fallbackState).collectAsState()
    var menuExpanded by remember { mutableStateOf(false) }

    val resolutionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (activity != null) controller?.onResolutionResult(activity, result.resultCode)
    }

    LaunchedEffect(state) {
        when (val current = state) {
            is ExportImportState.ResolutionRequired -> {
                // Consume the state first so a recomposition or rotation cannot
                // re-launch the same consent intent.
                controller?.markResolving()
                resolutionLauncher.launch(
                    IntentSenderRequest.Builder(current.intentSender).build()
                )
            }
            is ExportImportState.Message -> {
                Toast.makeText(
                    context,
                    current.text,
                    if (current.isError) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
                ).show()
                controller?.dismissMessage()
            }
            else -> Unit
        }
    }

    fun onAction(action: (ExportImportController, Activity) -> Unit) {
        menuExpanded = false
        val c = controller
        val a = activity
        when {
            c == null -> Toast.makeText(
                context, context.getString(R.string.not_implemented), Toast.LENGTH_SHORT
            ).show()
            a == null -> Toast.makeText(
                context, context.getString(R.string.unexpected_error), Toast.LENGTH_SHORT
            ).show()
            else -> action(c, a)
        }
    }

    Box {
        IconButton(
            onClick = { menuExpanded = true },
            enabled = state != ExportImportState.Working
        ) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.more_actions)
            )
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.export_to_drive)) },
                onClick = { onAction { c, a -> c.export(a) } }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.import_from_drive)) },
                onClick = { onAction { c, a -> c.import(a) } }
            )
        }
    }
}

/** Unwraps the context chain to find the host Activity, or null in previews/embedded views. */
private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
