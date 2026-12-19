package com.dreamlife.app.ui.journaling

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.dreamlife.app.repository.JournalRepository

/** Manual factory per the project's dependency-free DI approach (docs/PLAN.md §2). */
class JournalingViewModelFactory(private val repository: JournalRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(JournalingViewModel::class.java)) {
            return JournalingViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
