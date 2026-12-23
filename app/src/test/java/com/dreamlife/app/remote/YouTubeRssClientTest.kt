package com.dreamlife.app.remote

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

class YouTubeRssClientTest {

    private companion object {
        /** Shared across tests so idle dispatcher threads do not linger per test. */
        val sharedHttp: OkHttpClient = OkHttpClient()
    }

    private lateinit var server: MockWebServer
    private lateinit var client: YouTubeRssClient

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = YouTubeRssClient(
            http = sharedHttp,
            feedBaseUrl = server.url("/feeds/videos.xml").toString()
        )
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun fetchFeed_appendsChannelIdQueryParam() = runBlocking {
        server.enqueue(MockResponse().setBody("<feed/>"))

        val body = client.fetchFeed("UCtestchannel1234567890")

        assertEquals("<feed/>", body)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/feeds/videos.xml", request.requestUrl?.encodedPath)
        assertEquals("UCtestchannel1234567890", request.requestUrl?.queryParameter("channel_id"))
    }

    @Test
    fun fetchFeed_httpErrorThrowsHttpStatusException() {
        server.enqueue(MockResponse().setResponseCode(404))

        val e = assertThrows(YouTubeRssClient.HttpStatusException::class.java) {
            runBlocking { client.fetchFeed("UCtestchannel1234567890") }
        }
        assertEquals(404, e.code)
    }

    @Test
    fun fetchFeed_truncatedBodyResumesWithExceptionInsteadOfHanging() {
        // The socket dies mid-body: body.string() throws inside OkHttp's onResponse
        // callback. OkHttp only logs callback exceptions, so without an explicit
        // try/catch the continuation would never resume and the caller would hang.
        server.enqueue(
            MockResponse()
                .setBody("<feed>partial")
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )

        val e = assertThrows(IOException::class.java) {
            runBlocking {
                withTimeout(10_000) { client.fetchFeed("UCtestchannel1234567890") }
            }
        }
        // A truncation is a network-level failure, not an HTTP status.
        assertEquals(false, e is YouTubeRssClient.HttpStatusException)
    }

    @Test
    fun fetchFeed_oversizedBodyThrows() {
        // MockWebServer derives Content-Length from the body, so serve a real
        // oversized body: the declared-size check must reject it before reading.
        server.enqueue(
            MockResponse().setBody("x".repeat((YouTubeRssClient.MAX_RESPONSE_BYTES + 1).toInt()))
        )

        assertThrows(YouTubeRssClient.ResponseTooLargeException::class.java) {
            runBlocking { client.fetchFeed("UCtestchannel1234567890") }
        }
    }

    @Test
    fun fetchFeed_chunkedOversizedBodyThrows() {
        // Chunked encoding carries no Content-Length, so only the streaming cap
        // in readCapped can catch this — the regression the cap was added for.
        server.enqueue(
            MockResponse().setChunkedBody(
                "x".repeat((YouTubeRssClient.MAX_RESPONSE_BYTES + 1).toInt()),
                8192
            )
        )

        assertThrows(YouTubeRssClient.ResponseTooLargeException::class.java) {
            runBlocking { client.fetchFeed("UCtestchannel1234567890") }
        }
    }

    @Test
    fun fetchPage_returnsBody() = runBlocking {
        server.enqueue(MockResponse().setBody("<html><body>channel page</body></html>"))

        val url = server.url("/channel/UCtestchannel1234567890").toString()
        val body = client.fetchPage(url)

        assertEquals("<html><body>channel page</body></html>", body)
        val request = server.takeRequest()
        assertEquals("/channel/UCtestchannel1234567890", request.path)
    }
}
