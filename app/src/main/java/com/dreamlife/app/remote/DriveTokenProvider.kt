package com.dreamlife.app.remote

import android.app.Activity

/** Provides OAuth2 access tokens for Drive operations. Implemented by [GoogleAuthManager]. */
fun interface DriveTokenProvider {
    suspend fun getDriveAccessToken(activity: Activity): String
}
