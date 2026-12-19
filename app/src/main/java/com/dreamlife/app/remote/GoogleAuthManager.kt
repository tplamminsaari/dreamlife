package com.dreamlife.app.remote

import android.app.Activity
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.Scopes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Thrown when Google sign-in/authorization fails. Message is safe to show to the user. */
class GoogleAuthException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Thrown when Drive authorization needs explicit user consent. The UI must launch
 * [intentSender], then retry the operation once the user returns.
 */
class DriveResolutionRequiredException(val intentSender: IntentSender) :
    Exception("Google Drive authorization requires user consent")

/**
 * Obtains OAuth2 access tokens for the drive.file scope via the play-services
 * Identity AuthorizationClient (only files created by this app are visible).
 *
 * Note: the issue suggested Credential Manager for sign-in, but its Google ID option
 * library (com.google.android.libraries.identity.googleid:google-id) is not resolvable
 * from Google Maven or Maven Central in this build environment, so the Identity
 * AuthorizationClient is used instead. It covers both account selection/consent and
 * scope authorization in one flow.
 *
 * Requires a Google Cloud project with the Drive API enabled and an OAuth consent
 * screen configured for the drive.file scope (see #20).
 */
class GoogleAuthManager : DriveTokenProvider {

    /**
     * Returns an access token authorised for drive.file.
     * @throws DriveResolutionRequiredException when the user must grant consent first
     * @throws GoogleAuthException when Google returns an error
     */
    override suspend fun getDriveAccessToken(activity: Activity): String {
        val client = Identity.getAuthorizationClient(activity)
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(Scopes.DRIVE_FILE)))
            .build()
        val result = try {
            client.authorize(request).awaitResult()
        } catch (e: ApiException) {
            throw GoogleAuthException("Google sign-in failed", e)
        }
        result.accessToken?.let { return it }
        val pendingIntent = result.pendingIntent
            ?: throw GoogleAuthException("Google sign-in failed and no resolution is available")
        throw DriveResolutionRequiredException(pendingIntent.intentSender)
    }
}

/** Awaits a play-services Task without extra dependencies. */
private suspend fun <T> Task<T>.awaitResult(): T =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result ->
            if (continuation.isActive) continuation.resume(result)
        }
        addOnFailureListener { error ->
            if (continuation.isActive) continuation.resumeWithException(error)
        }
    }
