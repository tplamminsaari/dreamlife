package com.dreamlife.app.work

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.YoutubeChannel
import com.dreamlife.app.remote.YouTubeRssClient
import com.dreamlife.app.repository.ChannelsRepository
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Feed-refresh logic against a real Room database and a MockWebServer serving a
 * sample YouTube feed (the worker itself is a thin wrapper around this logic).
 */
@RunWith(AndroidJUnit4::class)
class FeedRefreshTest {

    private companion object {
        const val CHANNEL_ID = "UCtestchannel1234567890"
        val NOW: Long = Instant.parse("2025-06-15T12:00:00Z").toEpochMilli()
        const val DAY_MS = 24L * 60 * 60 * 1000

        /** Shared across tests so idle dispatcher threads do not linger per test. */
        val sharedHttp: OkHttpClient = OkHttpClient()
    }

    private lateinit var db: AppDatabase
    private lateinit var repository: ChannelsRepository
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ChannelsRepository(db)
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    private fun client() = YouTubeRssClient(
        http = sharedHttp,
        feedBaseUrl = server.url("/feeds/videos.xml").toString()
    )

    /** Sample feed for [channelId] with entries at the given publish times. */
    private fun feedXml(vararg entries: Pair<String, Long>, channelId: String = CHANNEL_ID): String {
        val entryXml = entries.joinToString("\n") { (videoId, publishedAt) ->
            """
  <entry>
    <id>yt:video:$videoId</id>
    <yt:videoId>$videoId</yt:videoId>
    <yt:channelId>$channelId</yt:channelId>
    <title>Video $videoId</title>
    <link rel="alternate" href="https://www.youtube.com/watch?v=$videoId"/>
    <published>${Instant.ofEpochMilli(publishedAt)}</published>
    <media:group>
      <media:thumbnail url="https://i.ytimg.com/vi/$videoId/hqdefault.jpg" width="480" height="360"/>
    </media:group>
  </entry>"""
        }
        return """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015"
      xmlns:media="http://search.yahoo.com/mrss/"
      xmlns="http://www.w3.org/2005/Atom">
  <yt:channelId>$channelId</yt:channelId>
  <title>Test Channel</title>
  <published>2020-01-01T00:00:00+00:00</published>
$entryXml
</feed>"""
    }

    private suspend fun seedChannel() {
        repository.upsertChannel(YoutubeChannel(id = "uuid-1", channelId = CHANNEL_ID, title = "Test Channel"))
    }

    @Test
    fun refreshAll_cachesOnlyPastWeekAndPrunesOlder() = runBlocking {
        seedChannel()
        // Already-cached videos: one inside the window (survives), one older (pruned).
        repository.upsertVideo(
            CachedVideo(channelId = CHANNEL_ID, videoId = "seeded-recent", title = "Seeded recent",
                thumbnailUrl = "url", publishedAt = NOW - 3 * DAY_MS)
        )
        repository.upsertVideo(
            CachedVideo(channelId = CHANNEL_ID, videoId = "seeded-old", title = "Seeded old",
                thumbnailUrl = "url", publishedAt = NOW - 30 * DAY_MS)
        )
        server.enqueue(MockResponse().setBody(feedXml(
            "recent01" to NOW - 2 * DAY_MS,   // inside the window -> cached
            "old000010" to NOW - 10 * DAY_MS, // outside -> filtered
            "old000030" to NOW - 30 * DAY_MS  // outside -> filtered
        )))

        val hadFailure = FeedRefresh.refreshAll(repository, client(), NOW)

        assertFalse(hadFailure)
        val videos = repository.getAllVideosSnapshot()
        val videoIds = videos.map { it.videoId }.toSet()
        assertEquals(setOf("seeded-recent", "recent01"), videoIds)
        val cached = videos.first { it.videoId == "recent01" }
        assertEquals("Video recent01", cached.title)
        assertEquals("https://i.ytimg.com/vi/recent01/hqdefault.jpg", cached.thumbnailUrl)
        assertEquals(NOW - 2 * DAY_MS, cached.publishedAt)
        assertEquals(CHANNEL_ID, cached.channelId)
    }

    @Test
    fun refreshAll_http500IsTransientAndReturnsTrue() = runBlocking {
        seedChannel()
        server.enqueue(MockResponse().setResponseCode(500))

        val hadFailure = FeedRefresh.refreshAll(repository, client(), NOW)

        assertTrue(hadFailure)
        assertTrue(repository.getAllVideosSnapshot().isEmpty())
    }

    @Test
    fun refreshAll_http404IsPermanentAndNotRetried() = runBlocking {
        // A deleted/renamed channel returns 404 forever; retrying it would burn
        // battery and never let the worker settle, so it is logged and skipped.
        seedChannel()
        server.enqueue(MockResponse().setResponseCode(404))

        val hadFailure = FeedRefresh.refreshAll(repository, client(), NOW)

        assertFalse(hadFailure)
        assertTrue(repository.getAllVideosSnapshot().isEmpty())
    }

    @Test
    fun refreshAll_malformedFeedIsPermanentAndNotRetried() = runBlocking {
        seedChannel()
        server.enqueue(MockResponse().setBody("this is not xml"))

        val hadFailure = FeedRefresh.refreshAll(repository, client(), NOW)

        assertFalse(hadFailure)
        assertTrue(repository.getAllVideosSnapshot().isEmpty())
    }

    @Test
    fun refreshAll_noChannelsDoesNotHitNetwork() = runBlocking {
        // No channels seeded: nothing to fetch, nothing to prune, no failure.
        val hadFailure = FeedRefresh.refreshAll(repository, client(), NOW)

        assertFalse(hadFailure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun refreshAll_invalidChannelIdSkippedWithoutFetch() = runBlocking {
        // Imported rows are not validated; an unusable id must not reach the
        // HTTP client (it would fail URL building) and must not retry forever.
        repository.upsertChannel(
            YoutubeChannel(id = "uuid-bad", channelId = "not a channel id", title = "Bad")
        )

        val hadFailure = FeedRefresh.refreshAll(repository, client(), NOW)

        assertFalse(hadFailure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun refreshAll_feedChannelMismatchSkippedAsPermanent() = runBlocking {
        // The feed belongs to a different channel than the stored row: caching
        // its videos under this row would attribute another channel's videos.
        seedChannel()
        server.enqueue(
            MockResponse().setBody(
                feedXml("recent01" to NOW - 2 * DAY_MS, channelId = "UCsomeotherchannel123456")
            )
        )

        val hadFailure = FeedRefresh.refreshAll(repository, client(), NOW)

        assertFalse(hadFailure)
        assertTrue(repository.getAllVideosSnapshot().isEmpty())
    }
}
