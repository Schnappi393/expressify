package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.navigation.AlbumDetailRoute
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class AlbumDetailUiState(
    val albumId: String = "",
    val album: Album? = null,
    val title: String = "",
    val artistLine: String = "",
    val coverUrl: String? = null,
    val artistRefs: List<PlayerArtistRef> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val label: String? = null,
    val likedTrackIds: Set<String> = emptySet(),
    val isSaved: Boolean = false,
    /** Warum das Speichern oder Entfernen scheiterte; wird einmal gemeldet. */
    val saveError: String? = null,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
) {
    val totalDurationMs: Long get() = tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
}

class AlbumDetailViewModel(
    private val route: AlbumDetailRoute,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AlbumDetailUiState(
            albumId = route.albumId,
            title = route.initialName,
            artistLine = route.initialArtist,
            coverUrl = route.initialCoverUrl,
            isSaved = libraryRepository.savedAlbums.value.any { it.id == route.albumId },
        ),
    )
    val uiState: StateFlow<AlbumDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var savedStateJob: Job? = null

    init {
        load(forceRefresh = false, isUserRefresh = false)
        loadSavedState(forceRefresh = false)
        viewModelScope.launch {
            libraryRepository.albumSavedChanges.collect { (albumId, saved) ->
                if (albumId == route.albumId) _uiState.update { it.copy(isSaved = saved) }
            }
        }
        viewModelScope.launch {
            libraryRepository.likedChanges.collect { (trackId, liked) ->
                _uiState.update { current ->
                    val nextLiked = if (liked) current.likedTrackIds + trackId else current.likedTrackIds - trackId
                    current.copy(likedTrackIds = nextLiked)
                }
            }
        }
    }

    fun load() = load(forceRefresh = true, isUserRefresh = false)

    fun refresh() {
        load(forceRefresh = true, isUserRefresh = true)
        loadSavedState(forceRefresh = true)
    }

    private fun loadSavedState(forceRefresh: Boolean) {
        savedStateJob?.cancel()
        savedStateJob = viewModelScope.launch {
            libraryRepository.isAlbumSaved(route.albumId, forceRefresh = forceRefresh).onSuccess { saved ->
                _uiState.update { it.copy(isSaved = saved) }
            }
        }
    }

    fun toggleSaved() {
        val album = _uiState.value.album ?: return
        val target = !_uiState.value.isSaved
        // Eine noch laufende Abfrage kennt diese Änderung nicht
        savedStateJob?.cancel()
        _uiState.update { it.copy(isSaved = target, saveError = null) }
        viewModelScope.launch {
            // Den vorherigen Stand meldet das Repository über albumSavedChanges, auch nach mehrmaligem Tippen
            libraryRepository.setAlbumSaved(album.copy(id = route.albumId), target).onFailure { error ->
                val texts = currentAppStrings.featureTexts
                _uiState.update {
                    it.copy(saveError = currentAppStrings.errorText(error, if (target) texts.albumNotSaved else texts.albumNotRemoved))
                }
            }
        }
    }

    fun onSaveErrorShown() {
        _uiState.update { it.copy(saveError = null) }
    }

    private fun load(forceRefresh: Boolean, isUserRefresh: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val hasData = _uiState.value.tracks.isNotEmpty()
            _uiState.update {
                it.copy(
                    isLoading = !hasData && !isUserRefresh,
                    isRefreshing = isUserRefresh,
                    errorMessage = null,
                )
            }

            libraryRepository.albumDetail(route.albumId, forceRefresh = forceRefresh)
                .onSuccess { detail ->
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isRefreshing = false,
                            album = detail.album,
                            title = detail.album.name.ifBlank { current.title },
                            artistLine = detail.album.artistLine.ifBlank { current.artistLine },
                            coverUrl = detail.album.imageUrl ?: current.coverUrl,
                            artistRefs = detail.artistRefs,
                            tracks = detail.tracks,
                            label = detail.label,
                            errorMessage = null,
                        )
                    }

                    val trackIds = detail.tracks.map { it.id }.distinct()
                    if (trackIds.isNotEmpty()) {
                        val liked = libraryRepository.isLiked(trackIds)
                            .getOrDefault(emptyList())
                            .zip(trackIds)
                            .filter { (isLiked, _) -> isLiked }
                            .map { (_, id) -> id }
                            .toSet()
                        _uiState.update { it.copy(likedTrackIds = liked) }
                    }
                }
                .onFailure { error ->
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = if (current.tracks.isEmpty()) {
                                currentAppStrings.errorText(error, currentAppStrings.browseTexts.albumLoadFailed)
                            } else null,
                        )
                    }
                }
        }
    }

    fun toggleLike(track: Track) {
        val currentlyLiked = track.id in _uiState.value.likedTrackIds
        val target = !currentlyLiked
        _uiState.update { current ->
            val updated = if (target) current.likedTrackIds + track.id else current.likedTrackIds - track.id
            current.copy(likedTrackIds = updated)
        }
        viewModelScope.launch {
            libraryRepository.setLiked(track.id, target).onFailure {
                _uiState.update { current ->
                    val reverted = if (currentlyLiked) current.likedTrackIds + track.id else current.likedTrackIds - track.id
                    current.copy(likedTrackIds = reverted)
                }
            }
        }
    }

    companion object {
        fun factory(
            route: AlbumDetailRoute,
            libraryRepository: LibraryRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AlbumDetailViewModel(route, libraryRepository) as T
        }
    }
}
