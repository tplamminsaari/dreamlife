package com.dreamlife.app.ui.export

import android.app.Activity
import android.content.Context
import android.content.IntentSender
import android.util.Log
import com.dreamlife.app.R
import com.dreamlife.app.data.ImportException
import com.dreamlife.app.remote.DriveException
import com.dreamlife.app.remote.DriveResolutionRequiredException
import com.dreamlife.app.remote.DriveTokenProvider
import com.dreamlife.app.remote.ExportNotFoundException
import com.dreamlife.app.remote.GoogleAuthException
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
    /** Consent intent has been launched; waiting for the user to return. */
    data object Resolving : ExportImportState
    data class ResolutionRequired(val intentSender: IntentSender) : ExportImportState
    data class Message(val text: String, val isError: Boolean) : ExportImportState
}

/**
 * Drives the export/import flow from the UI: authorizes Drive access, then runs the
 * given action with the token. Exposes [state] for the menu composable.
 *
 * State machine: Idle -> Working -> (ResolutionRequired -> Resolving -> Working) ->
 * Message/Idle. New actions are accepted only from [Idle] or [Message]; the consent
 * retry enters through [onResolutionResult], which releases [Resolving] back to [Idle]
 * first so the retry is not blocked by the busy guard.
 *
 * Consent handling: the UI launches the [ResolutionRequired] intent sender (after
 * [markResolving]) and reports the result via [onResolutionResult]. Cancelling shows
 * an error instead of re-prompting; repeated resolution requests give up after
 * [MAX_RESOLUTION_ATTEMPTS].
 *
 * Heavy work (DB, JSON, network) runs on [Dispatchers.IO]; state stays on main.
 * Dependencies are functions/interfaces so the state machine is unit-testable.
 */
class ExportImportController(
    private val context: Context,
    private val tokenProvider: DriveTokenProvider,
    private val exportAction: suspend (String) -> String,
    private val importAction: suspend (String) -> String,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
) {
    private val _state = MutableStateFlow<ExportImportState>(ExportImportState.Idle)
    val state: StateFlow<ExportImportState> = _state.asStateFlow()

    private var pendingAction: (suspend (String) -> String)? = null
    private var resolutionAttempts = 0

    companion object {
        private const val TAG = "ExportImport"
        private const val MAX_RESOLUTION_ATTEMPTS = 1
        private const val HTTP_PAYLOAD_TOO_LARGE = 413
    }

    fun export(activity: Activity) = runAction(activity, exportAction)

    fun import(activity: Activity) = runAction(activity, importAction)

    /** Consumes a [ResolutionRequired] state (-> [Resolving]) before the UI launches it. */
    fun markResolving() {
        if (_state.value is ExportImportState.ResolutionRequired) {
            _state.value = ExportImportState.Resolving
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
        // Release the Resolving phase so the busy guard lets the retry through.
        _state.value = ExportImportState.Idle
        runAction(activity, action)
    }

    fun dismissMessage() {
        if (_state.value is ExportImportState.Message) _state.value = ExportImportState.Idle
    }

    private fun runAction(activity: Activity, action: suspend (String) -> String) {
        val current = _state.value
        if (current != ExportImportState.Idle && current !is ExportImportState.Message) return
        _state.value = ExportImportState.Working
        scope.launch {
            try {
                val token = tokenProvider.getDriveAccessToken(activity)
                val message = withContext(Dispatchers.IO) { action(token) }
                resolutionAttempts = 0
                _state.value = ExportImportState.Message(message, isError = false)
            } catch (e: CancellationException) {
                _state.value = ExportImportState.Idle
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
            } catch (e: GoogleAuthException) {
                Log.e(TAG, "Google sign-in failed", e)
                resolutionAttempts = 0
                _state.value = ExportImportState.Message(
                    context.getString(R.string.signin_failed), isError = true
                )
            } catch (e: ImportException) {
                // ImportException messages are user-safe by design (English; localization
                // of codec messages is future work).
                _state.value = ExportImportState.Message(
                    e.message ?: context.getString(R.string.unexpected_error), isError = true
                )
            } catch (e: DriveException) {
                Log.e(TAG, "Drive operation failed (HTTP ${e.statusCode}): ${e.responseBody}", e)
                val message = when {
                    e is ExportNotFoundException -> context.getString(R.string.no_export_found)
                    e.statusCode == HTTP_PAYLOAD_TOO_LARGE -> context.getString(R.string.export_too_large)
                    e.statusCode > 0 -> context.getString(R.string.drive_error, e.statusCode)
                    else -> context.getString(R.string.drive_network_error)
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
