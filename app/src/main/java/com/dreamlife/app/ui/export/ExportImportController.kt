package com.dreamlife.app.ui.export

import android.app.Activity
import android.content.Context
import android.content.IntentSender
import android.util.Log
import com.dreamlife.app.R
import com.dreamlife.app.data.ExportImportManager
import com.dreamlife.app.data.ImportException
import com.dreamlife.app.remote.DriveClient
import com.dreamlife.app.remote.DriveException
import com.dreamlife.app.remote.DriveResolutionRequiredException
import com.dreamlife.app.remote.GoogleAuthManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
 * [ExportImportState.ResolutionRequired]; the UI calls [markResolving], launches the
 * intent sender, then calls [onResolutionResult] with the activity result. Cancelling
 * the consent screen surfaces an error instead of re-prompting, and repeated
 * resolution requests give up after [MAX_RESOLUTION_ATTEMPTS].
 *
 * Heavy work (DB reads/writes, JSON coding) runs on [Dispatchers.IO]; only state
 * updates stay on the main thread.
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
    private var resolutionAttempts = 0

    companion object {
        private const val TAG = "ExportImport"
        private const val MAX_RESOLUTION_ATTEMPTS = 1
    }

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

    /** Consumes a [ExportImportState.ResolutionRequired] state before the UI launches it. */
    fun markResolving() {
        if (_state.value is ExportImportState.ResolutionRequired) {
            _state.value = ExportImportState.Working
        }
    }

    /**
     * Called with the consent screen's activity result. [Activity.RESULT_OK] retries the
     * pending action; anything else is treated as the user cancelling sign-in.
     */
    fun onResolutionResult(activity: Activity, resultCode: Int) {
        val action = pendingAction ?: return
        pendingAction = null
        if (resultCode != Activity.RESULT_OK) {
            resolutionAttempts = 0
            _state.value = ExportImportState.Message(
                context.getString(R.string.signin_cancelled), isError = true
            )
            return
        }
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
                val message = withContext(Dispatchers.IO) { action(token) }
                resolutionAttempts = 0
                _state.value = ExportImportState.Message(message, isError = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DriveResolutionRequiredException) {
                resolutionAttempts += 1
                if (resolutionAttempts > MAX_RESOLUTION_ATTEMPTS) {
                    pendingAction = null
                    resolutionAttempts = 0
                    _state.value = ExportImportState.Message(
                        context.getString(R.string.signin_failed), isError = true
                    )
                } else {
                    pendingAction = action
                    _state.value = ExportImportState.ResolutionRequired(e.intentSender)
                }
            } catch (e: ImportException) {
                // ImportException messages are user-safe by design.
                _state.value = ExportImportState.Message(e.message ?: context.getString(R.string.unexpected_error), isError = true)
            } catch (e: DriveException) {
                Log.e(TAG, "Drive operation failed (HTTP ${e.statusCode}): ${e.responseBody}", e)
                val message = if (e.statusCode > 0) {
                    context.getString(R.string.drive_error, e.statusCode)
                } else {
                    context.getString(R.string.drive_network_error)
                }
                _state.value = ExportImportState.Message(message, isError = true)
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected export/import failure", e)
                _state.value = ExportImportState.Message(
                    context.getString(R.string.unexpected_error), isError = true
                )
            }
        }
    }
}
