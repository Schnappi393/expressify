package com.spotify.expressive.ui.song

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.albumId
import com.spotify.expressive.domain.model.songId
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.components.SongMenuPage
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Seite, die nach „Zum Künstler“ oder „Zum Album“ geöffnet werden soll. */
@Immutable
sealed interface SongDestination {
    data class Artist(val id: String, val name: String) : SongDestination
    data class Album(
        val id: String,
        val name: String,
        val artist: String,
        val coverUrl: String?,
    ) : SongDestination
}

enum class SongTarget { ARTIST, ALBUM }

@Immutable
sealed interface SongNavigationUiState {
    data object Idle : SongNavigationUiState
    data class Loading(val target: SongTarget) : SongNavigationUiState
    data class ChooseArtist(val songTitle: String, val artists: List<PlayerArtistRef>) : SongNavigationUiState
    data class Open(val destination: SongDestination) : SongNavigationUiState
    data class Failed(val message: String) : SongNavigationUiState
}

/** Findet zu einem Song die Künstler- oder Albumseite. Fehlende IDs werden erst beim Antippen geladen. */
class SongNavigationViewModel(
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<SongNavigationUiState>(SongNavigationUiState.Idle)
    val uiState: StateFlow<SongNavigationUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    /** @param knownArtists bereits bekannte Künstler mit ID (Vollbild-Player), sonst werden sie geladen. */
    fun openArtist(
        track: Track,
        page: SongMenuPage = SongMenuPage(),
        knownArtists: List<PlayerArtistRef> = emptyList(),
    ) {
        if (knownArtists.isNotEmpty() && knownArtists.all { it.id.isNotBlank() }) {
            loadJob?.cancel()
            offerArtists(track.name, page.selectable(knownArtists))
            return
        }
        load(track, SongTarget.ARTIST) { _, artists ->
            offerArtists(track.name, page.selectable(artists.filter { it.id.isNotBlank() }))
        }
    }

    fun openAlbum(track: Track) {
        val knownId = track.albumId
        if (knownId != null) {
            loadJob?.cancel()
            _uiState.value = SongNavigationUiState.Open(
                SongDestination.Album(
                    id = knownId,
                    name = track.albumName,
                    artist = track.artistLine,
                    coverUrl = track.imageUrl,
                ),
            )
            return
        }
        load(track, SongTarget.ALBUM) { loaded, _ ->
            val albumId = loaded.albumId
            _uiState.value = if (albumId == null) {
                SongNavigationUiState.Failed(currentAppStrings.playerTexts.albumOpenFailed)
            } else {
                SongNavigationUiState.Open(
                    SongDestination.Album(
                        id = albumId,
                        name = loaded.albumName,
                        artist = loaded.artistLine,
                        coverUrl = loaded.imageUrl,
                    ),
                )
            }
        }
    }

    fun selectArtist(artist: PlayerArtistRef) {
        _uiState.value = SongNavigationUiState.Open(SongDestination.Artist(artist.id, artist.name))
    }

    /** Schließt Auswahl oder Ladeanzeige; ein laufender Abruf öffnet danach nichts mehr. */
    fun dismiss() {
        loadJob?.cancel()
        _uiState.value = SongNavigationUiState.Idle
    }

    private fun offerArtists(songTitle: String, artists: List<PlayerArtistRef>) {
        when (artists.size) {
            0 -> _uiState.value = SongNavigationUiState.Failed(currentAppStrings.playerTexts.artistOpenFailed)
            1 -> selectArtist(artists.first())
            else -> _uiState.value = SongNavigationUiState.ChooseArtist(songTitle, artists)
        }
    }

    private fun load(track: Track, target: SongTarget, onLoaded: (Track, List<PlayerArtistRef>) -> Unit) {
        loadJob?.cancel()
        val songId = track.songId ?: return
        _uiState.value = SongNavigationUiState.Loading(target)
        loadJob = viewModelScope.launch {
            libraryRepository.trackDetail(songId)
                .onSuccess { (loaded, artists) -> onLoaded(loaded, artists) }
                .onFailure { error ->
                    val texts = currentAppStrings.playerTexts
                    _uiState.value = SongNavigationUiState.Failed(
                        currentAppStrings.errorText(
                            error = error,
                            fallback = if (target == SongTarget.ARTIST) texts.artistOpenFailed else texts.albumOpenFailed,
                        ),
                    )
                }
        }
    }

    companion object {
        fun factory(libraryRepository: LibraryRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SongNavigationViewModel(libraryRepository) as T
            }
    }
}
