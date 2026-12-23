package com.dreamlife.app.ui.youtube

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.YoutubeChannel
import com.dreamlife.app.remote.ChannelResolver
import com.dreamlife.app.remote.ResolvedChannel
import com.dreamlife.app.remote.YouTubeFeedParser
import com.dreamlife.app.repository.ChannelsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** ViewModel behavior against a real (file-backed) Room database on the emulator. */
@RunWith(AndroidJUnit4::class)
class YouTubeViewModelTest {

    private companion object {
        const val CHANNEL_ID = "UCtestchannel1234567890"
        const val DAY_MS = 24L * 60 * 60 * 1000
    }

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: ChannelsRepository
    private lateinit var store: ViewModelStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // A unique file per test: the previous test's DB instance is deliberately
        // left open (see tearDown), so a shared name would mean deleting a file
        // that a live Room instance still holds.
        val dbName = "youtube-vm-test-${UUID.randomUUID()}.db"
        db = Room.databaseBuilder(context, AppDatabase::class.java, dbName).build()
        repository = ChannelsRepository(db)
        store = ViewModelStore()
    }

    @After
    fun tearDown() {
        // Only cancel the scope — the DB is intentionally NOT closed here. Room's
        // flow collection cleanup runs asynchronously on the query executor, and
        // closing the DB immediately after store.clear() races it
        // (IllegalStateException from removeObserver crashes the whole
        // instrumentation process). The open instance is harmless: each test uses
        // its own database file.
        store.clear()
    }

    /** Fake resolver: returns [result] for any input, records the inputs it saw. */
    private class FakeResolver(var result: ResolvedChannel?) : ChannelResolver {
        val inputs = mutableListOf<String>()
        override suspend fun resolve(input: String): ResolvedChannel? {
            inputs += input
            return result
        }
    }

    /** Fake resolver that suspends before answering, to exercise in-flight guards. */
    private class SlowResolver(private val result: ResolvedChannel?) : ChannelResolver {
        val inputs = mutableListOf<String>()
        override suspend fun resolve(input: String): ResolvedChannel? {
            inputs += input
            delay(300)
            return result
        }
    }

    private fun viewModel(resolver: ChannelResolver): YouTubeViewModel {
        val factory = viewModelFactory {
            initializer { YouTubeViewModel(repository, resolver) }
        }
        return ViewModelProvider(store, factory)[YouTubeViewModel::class.java]
    }

    private suspend fun awaitUntil(predicate: suspend () -> Boolean) = withTimeout(5_000) {
        while (!predicate()) delay(20)
    }

    private fun entry(videoId: String, publishedAt: Long) = YouTubeFeedParser.FeedEntry(
        videoId = videoId,
        title = "Video $videoId",
        thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
        publishedAt = publishedAt
    )

    @Test
    fun addChannel_storesChannelAndOnlyRecentVideos() = runBlocking {
        val now = System.currentTimeMillis()
        val resolver = FakeResolver(
            ResolvedChannel(
                channelId = CHANNEL_ID,
                title = "Test Channel",
                videos = listOf(
                    entry("recent001", now - 2 * DAY_MS),  // inside the past week
                    entry("old000001", now - 30 * DAY_MS)  // older -> filtered out
                )
            )
        )
        val viewModel = viewModel(resolver)

        viewModel.addChannel("https://www.youtube.com/channel/$CHANNEL_ID")

        awaitUntil { viewModel.lastAddedChannel.value != null }
        assertFalse(viewModel.addInFlight.value)
        assertNull(viewModel.error.value)
        assertEquals(listOf("https://www.youtube.com/channel/$CHANNEL_ID"), resolver.inputs)

        val stored = repository.getChannelByChannelId(CHANNEL_ID)!!
        assertEquals("Test Channel", stored.title)
        assertEquals(stored, viewModel.lastAddedChannel.value)
        // The Room flow emission is asynchronous; wait for it before asserting.
        awaitUntil { viewModel.channels.value.size == 1 }
        assertEquals(listOf(stored), viewModel.channels.value)

        // Only the video from the past week is cached.
        val videos = repository.getAllVideosSnapshot()
        assertEquals(1, videos.size)
        assertEquals("recent001", videos[0].videoId)
        assertEquals(CHANNEL_ID, videos[0].channelId)
        awaitUntil { viewModel.videos.value.size == 1 }
    }

    @Test
    fun addChannel_unresolvableInputSetsErrorAndStoresNothing() = runBlocking {
        val resolver = FakeResolver(null)
        val viewModel = viewModel(resolver)

        viewModel.addChannel("@unknownhandle")

        awaitUntil { viewModel.error.value == YouTubeError.ADD_FAILED }
        assertFalse(viewModel.addInFlight.value)
        assertNull(viewModel.lastAddedChannel.value)
        assertTrue(repository.getAllChannelsSnapshot().isEmpty())
        assertTrue(repository.getAllVideosSnapshot().isEmpty())

        viewModel.dismissError()
        assertNull(viewModel.error.value)
    }

    @Test
    fun addChannel_blankInputDoesNothing() = runBlocking {
        val resolver = FakeResolver(null)
        val viewModel = viewModel(resolver)

        viewModel.addChannel("   ")

        // No resolver call, no error, nothing in flight.
        delay(200)
        assertTrue(resolver.inputs.isEmpty())
        assertNull(viewModel.error.value)
        assertFalse(viewModel.addInFlight.value)
    }

    @Test
    fun addChannel_secondSubmitWhileInFlightIsIgnored() = runBlocking {
        // A restored dialog re-submitting must not resolve/store twice.
        val resolver = SlowResolver(ResolvedChannel(CHANNEL_ID, "Test Channel", emptyList()))
        val viewModel = viewModel(resolver)

        viewModel.addChannel(CHANNEL_ID)
        awaitUntil { viewModel.addInFlight.value }
        viewModel.addChannel(CHANNEL_ID) // must be ignored while in flight

        awaitUntil { viewModel.lastAddedChannel.value != null }
        assertEquals(listOf(CHANNEL_ID), resolver.inputs)
        assertEquals(1, repository.getAllChannelsSnapshot().size)
        assertFalse(viewModel.addInFlight.value)
    }

    @Test
    fun addChannel_consumeAddedChannelClearsEvent() = runBlocking {
        val resolver = FakeResolver(
            ResolvedChannel(CHANNEL_ID, "Test Channel", emptyList())
        )
        val viewModel = viewModel(resolver)

        viewModel.addChannel(CHANNEL_ID)
        awaitUntil { viewModel.lastAddedChannel.value != null }

        viewModel.consumeAddedChannel()
        assertNull(viewModel.lastAddedChannel.value)
        // The channel itself stays stored.
        assertEquals(1, repository.getAllChannelsSnapshot().size)
    }

    @Test
    fun addChannel_existingChannelReaddedKeepsStoredRow() = runBlocking {
        val resolver = FakeResolver(
            ResolvedChannel(CHANNEL_ID, "New Title", emptyList())
        )
        val viewModel = viewModel(resolver)
        viewModel.addChannel(CHANNEL_ID)
        awaitUntil { viewModel.lastAddedChannel.value != null }
        val firstId = viewModel.lastAddedChannel.value!!.id
        viewModel.consumeAddedChannel()

        // Re-added with a fresh resolve: the stored row keeps its UUID, title updates.
        viewModel.addChannel(CHANNEL_ID)
        awaitUntil { viewModel.lastAddedChannel.value != null }

        val stored = repository.getChannelByChannelId(CHANNEL_ID)!!
        assertEquals(firstId, stored.id)
        assertEquals("New Title", stored.title)
        assertEquals(1, repository.getAllChannelsSnapshot().size)
    }

    @Test
    fun flows_emitNewestFirst() = runBlocking {
        val now = System.currentTimeMillis()
        repository.upsertChannel(
            YoutubeChannel(id = "uuid-1", channelId = CHANNEL_ID, title = "T")
        )
        repository.upsertVideo(
            CachedVideo(channelId = CHANNEL_ID, videoId = "v-old", title = "Old",
                thumbnailUrl = "url", publishedAt = now - 2 * DAY_MS)
        )
        repository.upsertVideo(
            CachedVideo(channelId = CHANNEL_ID, videoId = "v-new", title = "New",
                thumbnailUrl = "url", publishedAt = now - 1 * DAY_MS)
        )
        val viewModel = viewModel(FakeResolver(null))

        awaitUntil { viewModel.videos.value.size == 2 }

        assertEquals(listOf("v-new", "v-old"), viewModel.videos.value.map { it.videoId })
        assertEquals(listOf(CHANNEL_ID), viewModel.channels.value.map { it.channelId })
    }

    @Test
    fun videosFlow_hidesVideosOlderThanAWeek() = runBlocking {
        // The past-week window is enforced on read too: if refreshes stop
        // succeeding, month-old cached videos must not stay visible.
        val now = System.currentTimeMillis()
        repository.upsertChannel(
            YoutubeChannel(id = "uuid-1", channelId = CHANNEL_ID, title = "T")
        )
        repository.upsertVideo(
            CachedVideo(channelId = CHANNEL_ID, videoId = "v-recent", title = "Recent",
                thumbnailUrl = "url", publishedAt = now - 2 * DAY_MS)
        )
        repository.upsertVideo(
            CachedVideo(channelId = CHANNEL_ID, videoId = "v-ancient", title = "Ancient",
                thumbnailUrl = "url", publishedAt = now - 30 * DAY_MS)
        )
        val viewModel = viewModel(FakeResolver(null))

        awaitUntil { viewModel.videos.value.isNotEmpty() }

        assertEquals(listOf("v-recent"), viewModel.videos.value.map { it.videoId })
        // Both rows are still in the DB; only the flow filters.
        assertEquals(2, repository.getAllVideosSnapshot().size)
    }
}
