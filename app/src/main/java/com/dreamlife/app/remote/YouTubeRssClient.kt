package com.dreamlife.app.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * HTTP client for YouTube's public feed and channel pages, following the same
 * pattern as [DriveClient]: OkHttp with an injectable base URL so tests can point
 * at a MockWebServer, and suspend wrappers around the async Call API.
 */
class YouTubeRssClient(
    http: OkHttpClient? = null,
    private val feedBaseUrl: String = DEFAULT_FEED_BASE_URL
) {

    private val http = http ?: OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** A non-2xx response; [code] lets callers tell permanent (4xx) from transient (5xx) failures. */
    class HttpStatusException(val code: Int) : IOException("HTTP $code")

    companion object {
        const val DEFAULT_FEED_BASE_URL = "https://www.youtube.com/feeds/videos.xml"

        /**
         * Caps feed/page responses (feeds are ~15 entries, channel pages a few
         * hundred KB) so an unexpectedly huge body cannot exhaust memory.
         */
        const val MAX_RESPONSE_BYTES = 5L * 1024 * 1024
    }

    /** Fetches the raw Atom feed XML for [channelId]. Throws IOException on failure. */
    suspend fun fetchFeed(channelId: String): String {
        val url = "$feedBaseUrl?channel_id=$channelId"
        return await(http.newCall(Request.Builder().url(url).build()))
    }

    /** Fetches a channel page's HTML (used to resolve @handle URLs to channel IDs). */
    suspend fun fetchPage(url: String): String =
        await(http.newCall(Request.Builder().url(url).build()))

    private suspend fun await(call: Call): String = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        try {
                            val declaredSize = res.header("Content-Length")?.toLongOrNull()
                            if (declaredSize != null && declaredSize > MAX_RESPONSE_BYTES) {
                                if (cont.isActive) {
                                    cont.resumeWithException(
                                        IOException("Response too large: $declaredSize bytes")
                                    )
                                }
                                return@use
                            }
                            val body = res.body?.string().orEmpty()
                            when {
                                body.length > MAX_RESPONSE_BYTES ->
                                    if (cont.isActive) {
                                        cont.resumeWithException(IOException("Response too large"))
                                    }
                                !res.isSuccessful ->
                                    if (cont.isActive) cont.resumeWithException(HttpStatusException(res.code))
                                cont.isActive -> cont.resume(body)
                            }
                        } catch (e: Throwable) {
                            // OkHttp only logs an exception thrown from onResponse (the
                            // callback is already marked signalled), so the continuation
                            // must be resumed here or the caller suspends forever.
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    if (e is IOException) e else IOException("Failed to read response", e)
                                )
                            }
                        }
                    }
                }
            })
        }
    }
}
