package com.dreamlife.app.ui.export

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dreamlife.app.R
import com.dreamlife.app.data.ImportException
import com.dreamlife.app.remote.DriveException
import com.dreamlife.app.remote.DriveResolutionRequiredException
import com.dreamlife.app.remote.DriveTokenProvider
import com.dreamlife.app.remote.ExportNotFoundException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExportImportControllerTest {

    private lateinit var context: Context
    private lateinit var activity: Activity
    private lateinit var intentSender: android.content.IntentSender

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // Activity's constructor creates a Handler, which needs a Looper: build it on main.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            activity = Activity()
        }
        intentSender = PendingIntent.getActivity(
            context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE
        ).intentSender
    }

    private fun controller(
        tokenProvider: DriveTokenProvider,
        exportAction: suspend (String) -> String = { "exported" },
        importAction: suspend (String) -> String = { "imported" }
    ) = ExportImportController(
        context = context,
        tokenProvider = tokenProvider,
        exportAction = exportAction,
        importAction = importAction
    )

    private suspend fun awaitState(
        controller: ExportImportController,
        predicate: (ExportImportState) -> Boolean
    ): ExportImportState = withTimeout(5_000) {
        var s = controller.state.value
        while (!predicate(s)) {
            delay(20)
            s = controller.state.value
        }
        s
    }

    @Test
    fun export_success() = runBlocking {
        var receivedToken: String? = null
        val controller = controller(
            tokenProvider = { "token-1" },
            exportAction = { token -> receivedToken = token; "done" }
        )

        controller.export(activity)

        val state = awaitState(controller) { it is ExportImportState.Message }
        assertEquals("token-1", receivedToken)
        assertEquals(ExportImportState.Message("done", isError = false), state)
    }

    @Test
    fun resolutionThenOk_retriesActionExactlyOnce() = runBlocking {
        var tokenCalls = 0
        var actionCalls = 0
        val controller = controller(
            tokenProvider = {
                tokenCalls++
                if (tokenCalls == 1) throw DriveResolutionRequiredException(intentSender) else "token-2"
            },
            exportAction = { actionCalls++; "done" }
        )

        controller.export(activity)
        val required = awaitState(controller) { it is ExportImportState.ResolutionRequired }
        assertTrue(required is ExportImportState.ResolutionRequired)

        controller.markResolving()
        assertEquals(ExportImportState.Resolving, controller.state.value)

        controller.onResolutionResult(activity, Activity.RESULT_OK)

        val state = awaitState(controller) { it is ExportImportState.Message }
        assertEquals(2, tokenCalls)
        assertEquals(1, actionCalls)
        assertEquals(ExportImportState.Message("done", isError = false), state)
    }

    @Test
    fun resolutionCancelled_showsErrorAndRecovers() = runBlocking {
        var tokenCalls = 0
        val controller = controller(
            tokenProvider = {
                tokenCalls++
                if (tokenCalls == 1) throw DriveResolutionRequiredException(intentSender) else "token"
            }
        )

        controller.export(activity)
        awaitState(controller) { it is ExportImportState.ResolutionRequired }
        controller.markResolving()
        controller.onResolutionResult(activity, Activity.RESULT_CANCELED)

        val state = awaitState(controller) { it is ExportImportState.Message }
        assertEquals(
            ExportImportState.Message(context.getString(R.string.signin_cancelled), isError = true),
            state
        )

        // Not stuck: a new action is accepted from the Message state.
        controller.dismissMessage()
        controller.export(activity)
        val recovered = awaitState(controller) { it is ExportImportState.Message && !it.isError }
        assertEquals(ExportImportState.Message("exported", isError = false), recovered)
    }

    @Test
    fun repeatedResolution_givesUpWithError() = runBlocking {
        var tokenCalls = 0
        var actionCalls = 0
        val controller = controller(
            tokenProvider = {
                tokenCalls++
                throw DriveResolutionRequiredException(intentSender)
            },
            exportAction = { actionCalls++; "done" }
        )

        controller.export(activity)
        awaitState(controller) { it is ExportImportState.ResolutionRequired }
        controller.markResolving()
        controller.onResolutionResult(activity, Activity.RESULT_OK)

        val state = awaitState(controller) { it is ExportImportState.Message }
        assertEquals(2, tokenCalls)
        assertEquals(0, actionCalls)
        assertEquals(
            ExportImportState.Message(context.getString(R.string.signin_failed), isError = true),
            state
        )
    }

    @Test
    fun driveException_mapsToUserSafeMessage() = runBlocking {
        val controller = controller(
            tokenProvider = { throw DriveException("internal detail", statusCode = 401) }
        )

        controller.export(activity)

        val state = awaitState(controller) { it is ExportImportState.Message }
        assertEquals(
            ExportImportState.Message(context.getString(R.string.drive_error, 401), isError = true),
            state
        )
    }

    @Test
    fun exportNotFound_mapsToDedicatedMessage() = runBlocking {
        val controller = controller(tokenProvider = { throw ExportNotFoundException() })

        controller.import(activity)

        val state = awaitState(controller) { it is ExportImportState.Message }
        assertEquals(
            ExportImportState.Message(context.getString(R.string.no_export_found), isError = true),
            state
        )
    }

    @Test
    fun importException_messageShownVerbatim() = runBlocking {
        val controller = controller(
            tokenProvider = { "token" },
            importAction = { throw ImportException("Unsupported export version 99") }
        )

        controller.import(activity)

        val state = awaitState(controller) { it is ExportImportState.Message }
        assertEquals(
            ExportImportState.Message("Unsupported export version 99", isError = true),
            state
        )
    }

    @Test
    fun cancellation_resetsStateAndAllowsRetry() = runBlocking {
        var calls = 0
        val controller = controller(
            tokenProvider = { "token" },
            exportAction = {
                calls++
                if (calls == 1) throw CancellationException("test") else "done"
            }
        )

        controller.export(activity)
        val idle = awaitState(controller) { it == ExportImportState.Idle }
        assertEquals(ExportImportState.Idle, idle)

        controller.export(activity)
        val state = awaitState(controller) { it is ExportImportState.Message }
        assertEquals(ExportImportState.Message("done", isError = false), state)
    }

    @Test
    fun busyGuard_ignoresConcurrentAction() = runBlocking {
        var actionCalls = 0
        val controller = controller(
            tokenProvider = { "token" },
            exportAction = {
                actionCalls++
                delay(300) // hold the Working state
                "done"
            }
        )

        controller.export(activity)
        awaitState(controller) { it == ExportImportState.Working }
        controller.export(activity) // must be ignored while Working
        controller.import(activity) // must be ignored while Working

        val state = awaitState(controller) { it is ExportImportState.Message }
        assertEquals(1, actionCalls)
        assertEquals(ExportImportState.Message("done", isError = false), state)
    }
}
