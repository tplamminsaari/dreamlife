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
        repository = ChannelsRepository(db.youtubeChannelDao(), db.cachedVideoDao())
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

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
        repository.upsertVideo(
            CachedVideo(channelId = "UC1", videoId = "v1", title = "Video", thumbnailUrl = "url", publishedAt = 1000L)
        )
        repository.upsertChannel(YoutubeChannel(id = "uuid-2", channelId = "UC1", title = "New"))

        assertEquals(1, repository.getAllVideos().first().size)
        assertEquals(1, repository.getAllChannels().first().size)
    }

    @Test
    fun upsertVideo_existingVideoId_reusesUuid() = runBlocking {
        repository.upsertChannel(YoutubeChannel(channelId = "UC1", title = "Channel"))
        repository.upsertVideo(
            CachedVideo(id = "uuid-a", channelId = "UC1", videoId = "v1", title = "Old", thumbnailUrl = "url", publishedAt = 1000L)
        )
        repository.upsertVideo(
            CachedVideo(id = "uuid-b", channelId = "UC1", videoId = "v1", title = "New", thumbnailUrl = "url", publishedAt = 2000L)
        )

        val videos = repository.getAllVideos().first()
        assertEquals(1, videos.size)
        assertEquals("uuid-a", videos[0].id)
        assertEquals("New", videos[0].title)
        assertEquals(2000L, videos[0].publishedAt)
    }

    @Test
    fun deleteAllChannels_cascadesVideos() = runBlocking {
        repository.upsertChannel(YoutubeChannel(channelId = "UC1", title = "Channel"))
        repository.upsertVideo(
            CachedVideo(channelId = "UC1", videoId = "v1", title = "Video", thumbnailUrl = "url", publishedAt = 1000L)
        )
        repository.deleteAllChannels()

        assertEquals(0, repository.getAllChannels().first().size)
        assertEquals(0, repository.getAllVideos().first().size)
    }
}
