package com.dreamlife.app.remote

import kotlinx.coroutines.suspendCancellableCoroutine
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

    companion object {
        const val DEFAULT_FEED_BASE_URL = "https://www.youtube.com/feeds/videos.xml"
    }

    /** Fetches the raw Atom feed XML for [channelId]. Throws IOException on failure. */
    suspend fun fetchFeed(channelId: String): String {
        val url = "$feedBaseUrl?channel_id=$channelId"
        return await(http.newCall(Request.Builder().url(url).build()))
    }

    /** Fetches a channel page's HTML (used to resolve @handle URLs to channel IDs). */
    suspend fun fetchPage(url: String): String =
        await(http.newCall(Request.Builder().url(url).build()))

    private suspend fun await(call: Call): String = suspendCancellableCoroutine { cont ->
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        cont.resumeWithException(IOException("HTTP ${it.code}"))
                    } else {
                        cont.resume(it.body?.string().orEmpty())
                    }
                }
            }
        })
        cont.invokeOnCancellation { call.cancel() }
    }
}
