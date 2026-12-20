package com.dreamlife.app.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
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

    /** The response exceeded [MAX_RESPONSE_BYTES]; permanent — retrying will not shrink it. */
    class ResponseTooLargeException(message: String) : IOException(message)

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
        // Built via HttpUrl so an imported row with an unusual channelId cannot
        // inject extra query parameters or break URL parsing.
        val url = feedBaseUrl.toHttpUrl().newBuilder()
            .addQueryParameter("channel_id", channelId)
            .build()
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
                            // Status first: an error page is never read into memory,
                            // and its status classifies the failure (4xx permanent).
                            if (!res.isSuccessful) {
                                if (cont.isActive) cont.resumeWithException(HttpStatusException(res.code))
                                return@use
                            }
                            val declaredSize = res.header("Content-Length")?.toLongOrNull()
                            if (declaredSize != null && declaredSize > MAX_RESPONSE_BYTES) {
                                if (cont.isActive) {
                                    cont.resumeWithException(
                                        ResponseTooLargeException("Response too large: $declaredSize bytes")
                                    )
                                }
                                return@use
                            }
                            // Bounded read: string() would buffer the whole body first,
                            // and gzip/chunked responses bypass the Content-Length check.
                            val body = readCapped(res)
                            if (cont.isActive) cont.resume(body)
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

    /** Reads the body at most [MAX_RESPONSE_BYTES] (post-gzip) bytes; throws if larger. */
    private fun readCapped(res: Response): String {
        val body = res.body ?: return ""
        val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
        body.byteStream().use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > MAX_RESPONSE_BYTES) throw ResponseTooLargeException("Response too large")
                out.write(buffer, 0, read)
            }
            return out.toString(charset.name())
        }
    }
}
