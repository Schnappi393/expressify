package com.spotify.expressive.ui.link

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.domain.link.SharedContent
import com.spotify.expressive.domain.link.ShortLinkResolver
import com.spotify.expressive.domain.link.SpotifyLink
import com.spotify.expressive.domain.link.SpotifyLinkType
import com.spotify.expressive.domain.link.parseSharedText
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.featureTexts
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Was gerade mit einem geteilten Link oder Text geschieht. */
@Immutable
sealed interface SharedLinkUiState {
    data object Idle : SharedLinkUiState
    data object Loading : SharedLinkUiState
    data class Song(val track: Track, val artists: List<PlayerArtistRef>) : SharedLinkUiState
    data class Episode(val episode: PodcastEpisode) : SharedLinkUiState

    /** Album, Playlist, Künstler oder Podcast: Dafür gibt es schon eine Seite, die selbst lädt. */
    data class Page(val link: SpotifyLink) : SharedLinkUiState
    data class Search(val query: String) : SharedLinkUiState

    /** @param webAddress Seite bei Spotify, die sich stattdessen im Browser öffnen lässt. */
    data class Message(val text: String, val webAddress: String? = null) : SharedLinkUiState
}

/** Öffnet, was andere Apps an Expressify teilen. Die Wiedergabe beginnt dabei nie von selbst. */
class SharedLinkViewModel(
    private val libraryRepository: LibraryRepository,
    private val shortLinkResolver: ShortLinkResolver?,
) : ViewModel() {

    private val _uiState = MutableStateFlow<SharedLinkUiState>(SharedLinkUiState.Idle)
    val uiState: StateFlow<SharedLinkUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            libraryRepository.episodeSavedChanges.collect { (episodeId, isSaved) -> showEpisodeSaved(episodeId, isSaved) }
        }
    }

    fun open(text: String) {
        loadJob?.cancel()
        _uiState.value = SharedLinkUiState.Loading
        loadJob = viewModelScope.launch { _uiState.value = stateFor(parseSharedText(text)) }
    }

    /** Schließt Sheet oder Ladeanzeige; ein laufender Abruf öffnet danach nichts mehr. */
    fun dismiss() {
        loadJob?.cancel()
        _uiState.value = SharedLinkUiState.Idle
    }

    fun toggleEpisodeSaved(episode: PodcastEpisode) {
        val target = !episode.isSaved
        showEpisodeSaved(episode.id, target)
        viewModelScope.launch {
            libraryRepository.setEpisodeSaved(episode.id, target).onFailure { showEpisodeSaved(episode.id, !target) }
        }
    }

    private suspend fun stateFor(content: SharedContent): SharedLinkUiState {
        val texts = currentAppStrings.featureTexts
        return when (content) {
            is SharedContent.Link -> stateFor(content.link)
            is SharedContent.ShortLink -> {
                val resolved = shortLinkResolver?.resolve(content.url) ?: Result.success(null)
                resolved.fold(
                    onSuccess = { link -> if (link == null) SharedLinkUiState.Message(texts.unusableShortLink) else stateFor(link) },
                    onFailure = ::failed,
                )
            }
            is SharedContent.UnsupportedLink -> if (content.webAddress != null) {
                SharedLinkUiState.Message(texts.pageNotInExpressify, content.webAddress)
            } else {
                SharedLinkUiState.Message(texts.unsupportedLink)
            }
            is SharedContent.SearchText -> SharedLinkUiState.Search(content.query)
            SharedContent.Empty -> SharedLinkUiState.Message(texts.nothingToSearch)
        }
    }

    private suspend fun stateFor(link: SpotifyLink): SharedLinkUiState = when (link.type) {
        SpotifyLinkType.TRACK -> libraryRepository.trackDetail(link.id).fold(
            onSuccess = { (track, artists) -> SharedLinkUiState.Song(track, artists) },
            onFailure = ::failed,
        )
        SpotifyLinkType.EPISODE -> libraryRepository.episode(link.id).fold(
            onSuccess = { SharedLinkUiState.Episode(it) },
            onFailure = ::failed,
        )
        SpotifyLinkType.ALBUM,
        SpotifyLinkType.PLAYLIST,
        SpotifyLinkType.ARTIST,
        SpotifyLinkType.SHOW,
        -> SharedLinkUiState.Page(link)
    }

    private fun failed(error: Throwable): SharedLinkUiState =
        SharedLinkUiState.Message(currentAppStrings.errorText(error, currentAppStrings.featureTexts.linkNotOpened))

    private fun showEpisodeSaved(episodeId: String, isSaved: Boolean) = _uiState.update { state ->
        if (state is SharedLinkUiState.Episode && state.episode.id == episodeId) {
            SharedLinkUiState.Episode(state.episode.copy(isSaved = isSaved))
        } else {
            state
        }
    }

    companion object {
        fun factory(
            libraryRepository: LibraryRepository,
            shortLinkResolver: ShortLinkResolver?,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SharedLinkViewModel(libraryRepository, shortLinkResolver) as T
            }
    }
}
