package com.dreamlife.app.ui.youtube

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.YoutubeChannel
import com.dreamlife.app.remote.ChannelResolver
import com.dreamlife.app.repository.ChannelsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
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

        /** Re-applies the past-week filter periodically so aging videos disappear
         *  even when no database emission occurs (e.g. refreshes offline). */
        private const val FILTER_TICK_MS = 60_000L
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

    // Separate flags per collector: one flow recovering must not mask the other
    // flow's failure (which would otherwise show an endless spinner or wrong
    // empty state).
    private val _channelsFailed = MutableStateFlow(false)
    private val _videosFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = combine(_channelsFailed, _videosFailed) { c, v -> c || v }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _addInFlight = MutableStateFlow(false)
    val addInFlight: StateFlow<Boolean> = _addInFlight.asStateFlow()

    private val _lastAddedChannel = MutableStateFlow<YoutubeChannel?>(null)
    val lastAddedChannel: StateFlow<YoutubeChannel?> = _lastAddedChannel.asStateFlow()

    /** Latest raw video list; the visible list is this filtered by the past week. */
    private var rawVideos: List<CachedVideo> = emptyList()

    init {
        viewModelScope.launch {
            try {
                repository.getAllChannels().collect {
                    _channels.value = it
                    _channelsLoaded.value = true
                    _channelsFailed.value = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load channels", e)
                _channelsFailed.value = true
                _error.value = YouTubeError.LOAD_FAILED
            }
        }
        viewModelScope.launch {
            try {
                repository.getAllVideos().collect { list ->
                    rawVideos = list
                    applyVideoWindowFilter()
                    _videosFailed.value = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load videos", e)
                _videosFailed.value = true
                _error.value = YouTubeError.LOAD_FAILED
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(FILTER_TICK_MS)
                applyVideoWindowFilter()
            }
        }
    }

    /**
     * The past-week window is enforced on read as well as on write: if refreshes
     * stop succeeding (offline, backoff), month-old videos must not stay visible
     * indefinitely. Re-applied on every emission and on a minute ticker.
     */
    private fun applyVideoWindowFilter() {
        val cutoff = System.currentTimeMillis() - ChannelsRepository.RECENT_VIDEO_WINDOW_MS
        _videos.value = rawVideos.filter { it.publishedAt >= cutoff }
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
                val cutoff = System.currentTimeMillis() - ChannelsRepository.RECENT_VIDEO_WINDOW_MS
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
