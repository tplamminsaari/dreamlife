package com.dreamlife.app.remote

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Tests for [YouTubeChannelResolver] against a MockWebServer (JVM, no Android). */
class YouTubeChannelResolverTest {

    private companion object {
        const val CHANNEL_ID = "UCtestchannel1234567890"

        /** Shared across tests so idle dispatcher threads do not linger per test. */
        val sharedHttp: OkHttpClient = OkHttpClient()
    }

    private lateinit var server: MockWebServer
    private lateinit var client: YouTubeRssClient
    private lateinit var resolver: YouTubeChannelResolver

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = YouTubeRssClient(
            http = sharedHttp,
            feedBaseUrl = server.url("/feeds/videos.xml").toString()
        )
        // Handle resolution builds page URLs from this base, so tests stay local.
        resolver = YouTubeChannelResolver(client, pageBaseUrl = server.url("/").toString())
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    private fun feedXml(channelId: String = CHANNEL_ID, title: String = "Test Channel") =
        """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015"
      xmlns:media="http://search.yahoo.com/mrss/"
      xmlns="http://www.w3.org/2005/Atom">
  <yt:channelId>$channelId</yt:channelId>
  <title>$title</title>
  <entry>
    <yt:videoId>abc12345678</yt:videoId>
    <yt:channelId>$channelId</yt:channelId>
    <title>First Video</title>
    <link rel="alternate" href="https://www.youtube.com/watch?v=abc12345678"/>
    <published>2025-06-10T12:00:00+00:00</published>
    <media:group>
      <media:thumbnail url="https://i.ytimg.com/vi/abc12345678/hqdefault.jpg" width="480" height="360"/>
    </media:group>
  </entry>
</feed>"""

    @Test
    fun resolve_rawIdFetchesFeedDirectly() = runBlocking {
        server.enqueue(MockResponse().setBody(feedXml()))

        val resolved = resolver.resolve(CHANNEL_ID)!!

        assertEquals(CHANNEL_ID, resolved.channelId)
        assertEquals("Test Channel", resolved.title)
        assertEquals(1, resolved.videos.size)
        assertEquals("abc12345678", resolved.videos[0].videoId)
        // No page fetch: exactly one request, straight to the feed.
        assertEquals(1, server.requestCount)
        assertEquals(CHANNEL_ID, server.takeRequest().requestUrl?.queryParameter("channel_id"))
    }

    @Test
    fun resolve_channelUrlFetchesFeedDirectly() = runBlocking {
        server.enqueue(MockResponse().setBody(feedXml()))

        val resolved = resolver.resolve("https://www.youtube.com/channel/$CHANNEL_ID")!!

        assertEquals(CHANNEL_ID, resolved.channelId)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun resolve_handleScrapesPageThenFetchesFeed() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """<html><head><meta itemprop="channelId" content="$CHANNEL_ID"></head><body></body></html>"""
            )
        )
        server.enqueue(MockResponse().setBody(feedXml()))

        val resolved = resolver.resolve("@somehandle")!!

        assertEquals(CHANNEL_ID, resolved.channelId)
        assertEquals("Test Channel", resolved.title)
        val pageRequest = server.takeRequest()
        assertEquals("/@somehandle", pageRequest.path)
        val feedRequest = server.takeRequest()
        assertEquals(CHANNEL_ID, feedRequest.requestUrl?.queryParameter("channel_id"))
    }

    @Test
    fun resolve_prefersMetaTagOverFirstJsonOccurrence() = runBlocking {
        // The first "channelId":"UC…" in page data can belong to a featured channel;
        // the <meta itemprop="channelId"> tag identifies the page's own channel.
        val featuredId = "UCfeaturedchannel1234567"
        server.enqueue(
            MockResponse().setBody(
                """<html><head>
<script>var data = {"channelId":"$featuredId"};</script>
<meta itemprop="channelId" content="$CHANNEL_ID">
</head><body></body></html>"""
            )
        )
        server.enqueue(MockResponse().setBody(feedXml()))

        val resolved = resolver.resolve("@somehandle")!!

        assertEquals(CHANNEL_ID, resolved.channelId)
    }

    @Test
    fun resolve_feedChannelIdMismatchReturnsNull() = runBlocking {
        // The page scrape resolved one channel but the feed belongs to another:
        // adding it would silently store the wrong channel.
        server.enqueue(
            MockResponse().setBody(
                """<html><head><meta itemprop="channelId" content="$CHANNEL_ID"></head></html>"""
            )
        )
        server.enqueue(MockResponse().setBody(feedXml(channelId = "UCsomeotherchannel123456")))

        assertNull(resolver.resolve("@somehandle"))
    }

    @Test
    fun resolve_nonYoutubeHostRejectedWithoutFetching() = runBlocking {
        assertNull(resolver.resolve("https://evil.example.com/@somehandle"))
        assertNull(resolver.resolve("https://evil.example.com/channel/$CHANNEL_ID"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun resolve_plainHttpRejectedWithoutFetching() = runBlocking {
        assertNull(resolver.resolve("http://www.youtube.com/@somehandle"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun resolve_youtuBeShortLinkRejectedWithoutFetching() = runBlocking {
        // Short links never expose a channel id; fetching the page would be a
        // pointless multi-MB request before failing anyway.
        assertNull(resolver.resolve("https://youtu.be/abc12345678"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun resolve_schemeAndHostCaseInsensitive() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """<html><head><meta itemprop="channelId" content="$CHANNEL_ID"></head></html>"""
            )
        )
        server.enqueue(MockResponse().setBody(feedXml()))

        val resolved = resolver.resolve("HTTPS://WWW.YOUTUBE.COM/@somehandle")

        assertEquals(CHANNEL_ID, resolved?.channelId)
    }

    @Test
    fun resolve_pageFetchFailsReturnsNull() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))

        assertNull(resolver.resolve("@somehandle"))
    }

    @Test
    fun resolve_feedFetchFailsReturnsNull() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))

        assertNull(resolver.resolve(CHANNEL_ID))
    }

    @Test
    fun resolve_blankInputReturnsNull() = runBlocking {
        assertNull(resolver.resolve("   "))
        assertEquals(0, server.requestCount)
    }
}
