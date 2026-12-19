package com.dreamlife.app.ui.export

import android.app.Activity
import android.content.Context
import android.content.IntentSender
import com.dreamlife.app.R
import com.dreamlife.app.data.ExportImportManager
import com.dreamlife.app.data.ImportException
import com.dreamlife.app.remote.DriveException
import com.dreamlife.app.remote.DriveResolutionRequiredException
import com.dreamlife.app.remote.DriveClient
import com.dreamlife.app.remote.GoogleAuthManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ExportImportState {
    data object Idle : ExportImportState
    data object Working : ExportImportState
    data class ResolutionRequired(val intentSender: IntentSender) : ExportImportState
    data class Message(val text: String, val isError: Boolean) : ExportImportState
}

/**
 * Drives the export/import flow from the UI: authorizes Drive access, uploads or
 * downloads the export file, and applies the import. Exposes [state] for the menu
 * composable; status messages are plain text ready to show to the user.
 *
 * When Google requires interactive consent, [state] becomes
 * [ExportImportState.ResolutionRequired]; the UI launches the intent sender and then
 * calls [onResolutionResult] to retry the pending action.
 */
class ExportImportController(
    private val context: Context,
    private val authManager: GoogleAuthManager,
    private val driveClient: DriveClient,
    private val exportImportManager: ExportImportManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _state = MutableStateFlow<ExportImportState>(ExportImportState.Idle)
    val state: StateFlow<ExportImportState> = _state.asStateFlow()

    private var pendingAction: (suspend (String) -> String)? = null

    fun export(activity: Activity) = runAction(activity) { token ->
        driveClient.uploadExport(token, exportImportManager.exportToJson())
        context.getString(R.string.export_success)
    }

    fun import(activity: Activity) = runAction(activity) { token ->
        val json = driveClient.downloadExport(token)
        val result = exportImportManager.importFromJson(json)
        context.getString(
            R.string.import_success,
            result.boardItems,
            result.journalEntries,
            result.channels,
            result.videos
        ) + if (result.skippedVideos > 0) {
            context.getString(R.string.import_skipped_videos, result.skippedVideos)
        } else {
            ""
        }
    }

    /** Retries the pending action after the user completed the consent screen. */
    fun onResolutionResult(activity: Activity) {
        val action = pendingAction ?: return
        pendingAction = null
        runAction(activity, action)
    }

    fun dismissMessage() {
        if (_state.value is ExportImportState.Message) _state.value = ExportImportState.Idle
    }

    private fun runAction(activity: Activity, action: suspend (String) -> String) {
        if (_state.value == ExportImportState.Working) return
        _state.value = ExportImportState.Working
        scope.launch {
            try {
                val token = authManager.getDriveAccessToken(activity)
                val message = action(token)
                _state.value = ExportImportState.Message(message, isError = false)
            } catch (e: DriveResolutionRequiredException) {
                pendingAction = action
                _state.value = ExportImportState.ResolutionRequired(e.intentSender)
            } catch (e: ImportException) {
                _state.value = ExportImportState.Message(e.message ?: "Import failed", isError = true)
            } catch (e: DriveException) {
                _state.value = ExportImportState.Message(e.message ?: "Drive error", isError = true)
            } catch (e: Exception) {
                _state.value = ExportImportState.Message(e.message ?: "Unknown error", isError = true)
            }
        }
    }
}
