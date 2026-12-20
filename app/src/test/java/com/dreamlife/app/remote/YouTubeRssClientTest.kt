package com.dreamlife.app.remote

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

class YouTubeRssClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: YouTubeRssClient

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = YouTubeRssClient(feedBaseUrl = server.url("/feeds/videos.xml").toString())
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
    fun fetchFeed_httpErrorThrowsIOException() {
        server.enqueue(MockResponse().setResponseCode(404))

        val e = assertThrows(IOException::class.java) {
            runBlocking { client.fetchFeed("UCtestchannel1234567890") }
        }
        assertEquals("HTTP 404", e.message)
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
