package com.spotify.expressive.ui.song

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorReason
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Immutable
data class SongPlaylistsUiState(
    /** Gesuchter Song; `null`, solange das Sheet geschlossen ist. */
    val track: Track? = null,
    val playlists: List<Playlist> = emptyList(),
    val checkedCount: Int = 0,
    val totalCount: Int = 0,
    val isLiked: Boolean? = null,
    val isSearching: Boolean = false,
    val uncheckedCount: Int = 0,
    val errorReason: String? = null,
)

/** Sucht für „In welchen Playlists?“ und hört damit auf, sobald das Sheet geschlossen wird. */
class SongPlaylistsViewModel(
    private val playlistIndex: PlaylistIndexRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SongPlaylistsUiState())
    val uiState: StateFlow<SongPlaylistsUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun show(track: Track) {
        searchJob?.cancel()
        _uiState.value = SongPlaylistsUiState(track = track, isSearching = true)
        searchJob = viewModelScope.launch {
            playlistIndex.searchPlaylistsWith(track).collect { search ->
                _uiState.value = SongPlaylistsUiState(
                    track = track,
                    playlists = search.matches,
                    checkedCount = search.checkedCount,
                    totalCount = search.totalCount,
                    isLiked = search.isLiked,
                    isSearching = !search.isFinished,
                    uncheckedCount = search.uncheckedCount,
                    errorReason = search.error?.let(currentAppStrings::errorReason),
                )
            }
        }
    }

    fun dismiss() {
        searchJob?.cancel()
        _uiState.value = SongPlaylistsUiState()
    }

    companion object {
        fun factory(playlistIndex: PlaylistIndexRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SongPlaylistsViewModel(playlistIndex) as T
            }
    }
}
