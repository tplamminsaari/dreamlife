package com.dreamlife.app.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.YoutubeChannel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class ChannelsRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: ChannelsRepository

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ChannelsRepository(db)
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    private fun video(
        id: String? = null,
        channelId: String = "UC1",
        videoId: String = "v1",
        title: String = "Video",
        publishedAt: Long = 1000L
    ) = CachedVideo(
        id = id ?: java.util.UUID.randomUUID().toString(),
        channelId = channelId,
        videoId = videoId,
        title = title,
        thumbnailUrl = "url",
        publishedAt = publishedAt
    )

    @Test
    fun upsertChannel_newChannel_insertsWithGivenUuid() = runBlocking {
        val channel = YoutubeChannel(id = "uuid-1", channelId = "UC1", title = "Channel")
        repository.upsertChannel(channel)
        assertEquals(channel, repository.getChannelByUuid("uuid-1"))
    }

    @Test
    fun upsertChannel_existingChannelId_reusesUuidAndUpdatesTitle() = runBlocking {
        repository.upsertChannel(YoutubeChannel(id = "uuid-1", channelId = "UC1", title = "Old"))
        // Same YouTube channel re-added with a freshly generated UUID.
        repository.upsertChannel(YoutubeChannel(id = "uuid-2", channelId = "UC1", title = "New"))

        val channels = repository.getAllChannels().first()
        assertEquals(1, channels.size)
        assertEquals("uuid-1", channels[0].id)
        assertEquals("New", channels[0].title)
    }

    @Test
    fun upsertChannel_preservesCachedVideos() = runBlocking {
        repository.upsertChannel(YoutubeChannel(id = "uuid-1", channelId = "UC1", title = "Old"))
        repository.upsertVideo(video(channelId = "UC1"))
        repository.upsertChannel(YoutubeChannel(id = "uuid-2", channelId = "UC1", title = "New"))

        assertEquals(1, repository.getAllVideos().first().size)
        assertEquals(1, repository.getAllChannels().first().size)
    }

    @Test
    fun upsertChannels_bulk_reusesUuidForKnownChannelIdAndInsertsNew() = runBlocking {
        repository.upsertChannel(YoutubeChannel(id = "uuid-1", channelId = "UC1", title = "Old"))

        repository.upsertChannels(
            listOf(
                YoutubeChannel(id = "uuid-2", channelId = "UC1", title = "Updated"),
                YoutubeChannel(id = "uuid-3", channelId = "UC2", title = "Brand New")
            )
        )

        val channels = repository.getAllChannels().first()
        assertEquals(2, channels.size)
        val uc1 = repository.getChannelByChannelId("UC1")!!
        assertEquals("uuid-1", uc1.id)
        assertEquals("Updated", uc1.title)
        assertEquals("uuid-3", repository.getChannelByChannelId("UC2")!!.id)
    }

    @Test
    fun upsertVideo_existingVideoId_reusesUuid() = runBlocking {
        repository.upsertChannel(YoutubeChannel(channelId = "UC1", title = "Channel"))
        repository.upsertVideo(video(id = "uuid-a", title = "Old", publishedAt = 1000L))
        repository.upsertVideo(video(id = "uuid-b", title = "New", publishedAt = 2000L))

        val videos = repository.getAllVideos().first()
        assertEquals(1, videos.size)
        assertEquals("uuid-a", videos[0].id)
        assertEquals("New", videos[0].title)
        assertEquals(2000L, videos[0].publishedAt)
    }

    @Test
    fun upsertVideo_unknownChannel_skipsWithoutCrashing() = runBlocking {
        // A refresh racing a channel deletion must not throw out of the coroutine.
        repository.upsertVideo(video(channelId = "UCdeleted"))

        assertEquals(0, repository.getAllVideos().first().size)
        assertNull(repository.getVideoByVideoId("v1"))
    }

    @Test
    fun upsertVideos_bulk_skipsOrphanedAndReusesKnownVideoIds() = runBlocking {
        repository.upsertChannel(YoutubeChannel(channelId = "UC1", title = "Channel"))
        repository.upsertVideo(video(id = "uuid-a", channelId = "UC1", videoId = "v1", title = "Old"))

        repository.upsertVideos(
            listOf(
                video(id = "uuid-b", channelId = "UC1", videoId = "v1", title = "Updated"),
                video(id = "uuid-c", channelId = "UC1", videoId = "v2", title = "New Video"),
                video(id = "uuid-d", channelId = "UCgone", videoId = "v3", title = "Orphaned")
            )
        )

        val videos = repository.getAllVideos().first()
        assertEquals(2, videos.size)
        assertEquals("uuid-a", repository.getVideoByVideoId("v1")!!.id)
        assertEquals("Updated", repository.getVideoByVideoId("v1")!!.title)
        assertEquals("uuid-c", repository.getVideoByVideoId("v2")!!.id)
        assertNull(repository.getVideoByVideoId("v3"))
    }

    @Test
    fun deleteAllChannels_cascadesVideos() = runBlocking {
        repository.upsertChannel(YoutubeChannel(channelId = "UC1", title = "Channel"))
        repository.upsertVideo(video(channelId = "UC1"))
        repository.deleteAllChannels()

        assertEquals(0, repository.getAllChannels().first().size)
        assertEquals(0, repository.getAllVideos().first().size)
    }
}
