package com.dreamlife.app.ui.visionboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.dreamlife.app.repository.BoardRepository

/** Manual factory per the project's dependency-free DI approach (docs/PLAN.md §2). */
class VisionboardViewModelFactory(private val repository: BoardRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(VisionboardViewModel::class.java)) {
            return VisionboardViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
