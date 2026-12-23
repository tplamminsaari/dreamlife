package com.dreamlife.app.ui.youtube

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.dreamlife.app.remote.ChannelResolver
import com.dreamlife.app.repository.ChannelsRepository

/** Manual factory per the project's dependency-free DI approach (docs/PLAN.md §2). */
class YouTubeViewModelFactory(
    private val repository: ChannelsRepository,
    private val resolver: ChannelResolver
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(YouTubeViewModel::class.java)) {
            return YouTubeViewModel(repository, resolver) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
