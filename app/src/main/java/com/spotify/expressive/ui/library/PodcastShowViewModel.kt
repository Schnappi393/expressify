package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.navigation.PodcastShowRoute
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PodcastEpisodeSortOption {
    NEWEST,
    OLDEST,
    UNPLAYED,
}

@Immutable
data class PodcastShowUiState(
    val showId: String = "",
    val show: PodcastShow? = null,
    val initialName: String = "",
    val initialCoverUrl: String? = null,
    val isFollowed: Boolean = false,
    val originalEpisodes: List<PodcastEpisode> = emptyList(),
    val episodes: List<PodcastEpisode> = emptyList(),
    val savedEpisodeIds: Set<String> = emptySet(),
    val sortOption: PodcastEpisodeSortOption = PodcastEpisodeSortOption.NEWEST,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
)

class PodcastShowViewModel(
    private val route: PodcastShowRoute,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        PodcastShowUiState(
            showId = route.showId,
            initialName = route.initialName,
            initialCoverUrl = route.initialCoverUrl,
        ),
    )
    val uiState: StateFlow<PodcastShowUiState> = _uiState.asStateFlow()

    init {
        load()

        viewModelScope.launch {
            libraryRepository.showFollowChanges.collect { (changedShowId, followed) ->
                if (changedShowId == route.showId) {
                    _uiState.update { it.copy(isFollowed = followed) }
                }
            }
        }

        viewModelScope.launch {
            libraryRepository.episodeSavedChanges.collect { (changedEpisodeId, saved) ->
                _uiState.update { current ->
                    val next = if (saved) current.savedEpisodeIds + changedEpisodeId else current.savedEpisodeIds - changedEpisodeId
                    current.copy(savedEpisodeIds = next)
                }
            }
        }
    }

    fun setSortOption(option: PodcastEpisodeSortOption) {
        _uiState.update { current ->
            current.copy(
                sortOption = option,
                episodes = sortEpisodes(current.originalEpisodes, option),
            )
        }
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }

            val showDeferred = async { libraryRepository.show(route.showId) }
            val episodesDeferred = async { libraryRepository.showEpisodes(route.showId, offset = 0, limit = 50) }
            val followDeferred = async { libraryRepository.isShowFollowed(route.showId) }

            val showResult = showDeferred.await()
            val episodesResult = episodesDeferred.await()
            val followResult = followDeferred.await()

            val fetchedShow = showResult.getOrNull()
            val episodeList = episodesResult.getOrNull()?.items.orEmpty()
            val isFollowed = followResult.getOrDefault(fetchedShow?.isFollowed ?: false)

            _uiState.update { current ->
                current.copy(
                    isLoading = false,
                    show = fetchedShow ?: current.show,
                    isFollowed = isFollowed,
                    originalEpisodes = episodeList,
                    episodes = sortEpisodes(episodeList, current.sortOption),
                    errorMessage = (showResult.exceptionOrNull() ?: episodesResult.exceptionOrNull())
                        ?.let { currentAppStrings.errorText(it, currentAppStrings.browseTexts.episodesLoadFailed) },
                )
            }
            loadSavedEpisodeIds()
        }
    }

    /**
     * Füllt den Merkstatus der Folgen. Läuft nach dem Laden der Liste, damit diese nicht darauf warten muss;
     * mehr als 200 gemerkte Folgen werden aus Rücksicht auf das Anfrage-Limit nicht durchsucht.
     */
    private suspend fun loadSavedEpisodeIds() {
        val saved = HashSet<String>()
        var offset: Int? = 0
        var pages = 0
        while (offset != null && pages < 4) {
            val page = libraryRepository.savedEpisodes(offset = offset, limit = 50).getOrNull() ?: break
            page.items.mapTo(saved) { it.id }
            offset = page.nextOffset
            pages++
        }
        if (saved.isNotEmpty()) {
            _uiState.update { it.copy(savedEpisodeIds = it.savedEpisodeIds + saved) }
        }
    }

    fun toggleFollow() {
        val next = !_uiState.value.isFollowed
        _uiState.update { it.copy(isFollowed = next) }
        viewModelScope.launch {
            libraryRepository.setShowFollowed(route.showId, next)
                .onFailure {
                    _uiState.update { it.copy(isFollowed = !next) }
                }
        }
    }

    fun toggleSaveEpisode(episode: PodcastEpisode) {
        val currentlySaved = episode.id in _uiState.value.savedEpisodeIds
        val next = !currentlySaved
        _uiState.update { current ->
            val set = if (next) current.savedEpisodeIds + episode.id else current.savedEpisodeIds - episode.id
            current.copy(savedEpisodeIds = set)
        }
        viewModelScope.launch {
            libraryRepository.setEpisodeSaved(episode.id, next)
                .onFailure {
                    _uiState.update { current ->
                        val reverted = if (currentlySaved) current.savedEpisodeIds + episode.id else current.savedEpisodeIds - episode.id
                        current.copy(savedEpisodeIds = reverted)
                    }
                }
        }
    }

    private fun sortEpisodes(
        list: List<PodcastEpisode>,
        option: PodcastEpisodeSortOption,
    ): List<PodcastEpisode> = when (option) {
        PodcastEpisodeSortOption.NEWEST -> list
        PodcastEpisodeSortOption.OLDEST -> list.reversed()
        PodcastEpisodeSortOption.UNPLAYED -> list.filterNot { it.fullyPlayed }
    }

    companion object {
        fun factory(
            route: PodcastShowRoute,
            libraryRepository: LibraryRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                PodcastShowViewModel(route, libraryRepository) as T
        }
    }
}
