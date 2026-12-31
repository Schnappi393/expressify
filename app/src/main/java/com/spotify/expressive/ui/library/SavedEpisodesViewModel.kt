package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class SavedEpisodesUiState(
    val isLoading: Boolean = true,
    val episodes: List<PodcastEpisode> = emptyList(),
    val total: Int = 0,
    val errorMessage: String? = null,
)

class SavedEpisodesViewModel(
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SavedEpisodesUiState())
    val uiState: StateFlow<SavedEpisodesUiState> = _uiState.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            libraryRepository.episodeSavedChanges.collect { (episodeId, saved) ->
                _uiState.update { current ->
                    val updated = if (!saved) {
                        current.episodes.filterNot { it.id == episodeId }
                    } else {
                        current.episodes
                    }
                    current.copy(
                        episodes = updated,
                        total = if (!saved) (current.total - 1).coerceAtLeast(0) else current.total,
                    )
                }
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val firstPageResult = libraryRepository.savedEpisodes(offset = 0, limit = 50)
            firstPageResult
                .onSuccess { firstPage ->
                    val allItems = firstPage.items.toMutableList()

                    // Falls mehr als 50 Folgen vorliegen, bis zu weiteren 50 nachladen
                    if (firstPage.total > allItems.size) {
                        val secondPageResult = libraryRepository.savedEpisodes(offset = allItems.size, limit = 50)
                        secondPageResult.getOrNull()?.items?.let { allItems.addAll(it) }
                    }

                    val cleanEpisodes = allItems
                        .filter { it.name.isNotBlank() }
                        .distinctBy { it.uri.ifBlank { it.id } }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            episodes = cleanEpisodes,
                            total = if (cleanEpisodes.isEmpty()) 0 else firstPage.total,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = currentAppStrings.errorText(error, currentAppStrings.browseTexts.savedEpisodesLoadFailed),
                        )
                    }
                }
        }
    }

    fun toggleSaveEpisode(episode: PodcastEpisode) {
        val currentlySaved = episode.isSaved
        val next = !currentlySaved
        _uiState.update { current ->
            val updated = if (!next) {
                current.episodes.filterNot { it.id == episode.id }
            } else {
                current.episodes.map { if (it.id == episode.id) it.copy(isSaved = next) else it }
            }
            current.copy(
                episodes = updated,
                total = if (!next) (current.total - 1).coerceAtLeast(0) else current.total + 1,
            )
        }
        viewModelScope.launch {
            libraryRepository.setEpisodeSaved(episode.id, next)
                .onFailure {
                    load()
                }
        }
    }

    companion object {
        fun factory(libraryRepository: LibraryRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SavedEpisodesViewModel(libraryRepository) as T
            }
    }
}
