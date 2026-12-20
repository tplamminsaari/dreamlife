package com.dreamlife.app.ui.youtube

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.YoutubeChannel
import com.dreamlife.app.remote.ChannelResolver
import com.dreamlife.app.repository.ChannelsRepository
import com.dreamlife.app.work.FeedRefresh
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** User-facing failure causes; the screen resolves them to string resources. */
enum class YouTubeError { ADD_FAILED, LOAD_FAILED }

/**
 * State for the YouTube view: added channels, cached videos, and the add-channel flow.
 *
 * Writes run in [viewModelScope] so an add survives navigation. The added channel is
 * published on [lastAddedChannel] (a consumable StateFlow, same pattern as the
 * journaling save event) so a completion during a configuration change is still
 * delivered; the screen consumes it to close the dialog and trigger an immediate
 * feed refresh. [addInFlight] is VM-owned so a restored dialog cannot double-submit.
 */
class YouTubeViewModel(
    private val repository: ChannelsRepository,
    private val resolver: ChannelResolver
) : ViewModel() {

    companion object {
        private const val TAG = "YouTubeVM"
    }

    private val _channels = MutableStateFlow<List<YoutubeChannel>>(emptyList())
    val channels: StateFlow<List<YoutubeChannel>> = _channels.asStateFlow()

    private val _videos = MutableStateFlow<List<CachedVideo>>(emptyList())
    val videos: StateFlow<List<CachedVideo>> = _videos.asStateFlow()

    /** False until the first channels emission, so the screen can show a spinner
     *  instead of flashing the empty state on first composition. */
    private val _channelsLoaded = MutableStateFlow(false)
    val channelsLoaded: StateFlow<Boolean> = _channelsLoaded.asStateFlow()

    private val _error = MutableStateFlow<YouTubeError?>(null)
    val error: StateFlow<YouTubeError?> = _error.asStateFlow()

    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()

    private val _addInFlight = MutableStateFlow(false)
    val addInFlight: StateFlow<Boolean> = _addInFlight.asStateFlow()

    private val _lastAddedChannel = MutableStateFlow<YoutubeChannel?>(null)
    val lastAddedChannel: StateFlow<YoutubeChannel?> = _lastAddedChannel.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                repository.getAllChannels().collect {
                    _channels.value = it
                    _channelsLoaded.value = true
                    // A successful emission clears a previous transient failure.
                    _loadFailed.value = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load channels", e)
                _loadFailed.value = true
                _error.value = YouTubeError.LOAD_FAILED
            }
        }
        viewModelScope.launch {
            try {
                repository.getAllVideos().collect { list ->
                    // The past-week window is enforced on read as well as on write:
                    // if refreshes stop succeeding (offline, backoff), month-old
                    // videos must not stay visible indefinitely.
                    val cutoff = System.currentTimeMillis() - FeedRefresh.SEVEN_DAYS_MS
                    _videos.value = list.filter { it.publishedAt >= cutoff }
                    _loadFailed.value = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load videos", e)
                _loadFailed.value = true
                _error.value = YouTubeError.LOAD_FAILED
            }
        }
    }

    fun dismissError() {
        _error.value = null
    }

    fun consumeAddedChannel() {
        _lastAddedChannel.value = null
    }

    /**
     * Resolves the input (channel ID or URL), stores the channel, and caches its
     * videos from the past week. Failures set [error]; success publishes the stored
     * channel on [lastAddedChannel].
     */
    fun addChannel(input: String) {
        if (input.isBlank() || _addInFlight.value) return
        viewModelScope.launch {
            _addInFlight.value = true
            try {
                val resolved = resolver.resolve(input)
                if (resolved == null) {
                    _error.value = YouTubeError.ADD_FAILED
                    return@launch
                }
                repository.upsertChannel(
                    YoutubeChannel(channelId = resolved.channelId, title = resolved.title)
                )
                val cutoff = System.currentTimeMillis() - FeedRefresh.SEVEN_DAYS_MS
                val videos = resolved.videos
                    .filter { it.publishedAt >= cutoff }
                    .map {
                        CachedVideo(
                            channelId = resolved.channelId,
                            videoId = it.videoId,
                            title = it.title,
                            thumbnailUrl = it.thumbnailUrl,
                            publishedAt = it.publishedAt
                        )
                    }
                repository.upsertVideos(videos)
                // Publish the stored row: upsertChannel reuses the UUID of an
                // already-known channel, and the screen keys off the stored row.
                _lastAddedChannel.value =
                    repository.getChannelByChannelId(resolved.channelId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to add channel", e)
                _error.value = YouTubeError.ADD_FAILED
            } finally {
                _addInFlight.value = false
            }
        }
    }
}
