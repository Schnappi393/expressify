package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.data.repository.FolderTrackPicker
import com.spotify.expressive.data.repository.FolderTracks
import com.spotify.expressive.data.settings.LibraryFolder
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.HasUserMessage
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.blocklistTexts
import com.spotify.expressive.ui.i18n.collectionTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.player.PlayerViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class FolderPlaybackUiState(
    /** Ordner, dessen Songs gerade zusammengestellt werden. */
    val loadingFolderId: String? = null,
    val isShuffling: Boolean = false,
    /** Hinweis für die Snackbar, bis [FolderPlaybackViewModel.messageShown] ihn abräumt. */
    val message: String? = null,
) {
    fun isLoading(folderId: String): Boolean = loadingFolderId == folderId

    fun isLoading(folderId: String, shuffle: Boolean): Boolean = isLoading(folderId) && isShuffling == shuffle
}

/** Spielt oder mischt ganze Ordner. Ein Seitenwechsel bricht das Zusammenstellen nicht ab, ein anderer Start schon. */
class FolderPlaybackViewModel(
    private val picker: FolderTrackPicker,
    private val playbackStarts: StateFlow<Int>,
    private val play: (List<Track>) -> Unit,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val withoutBlocked: (List<Track>) -> List<Track> = { it },
) : ViewModel(scope) {

    private val _uiState = MutableStateFlow(FolderPlaybackUiState())
    val uiState: StateFlow<FolderPlaybackUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var lastTap: Pair<String, Boolean>? = null
    private var lastTapMs = 0L

    /** Startet den Ordner; derselbe Knopf bricht während des Ladens wieder ab. */
    fun toggle(folder: LibraryFolder, playlists: List<Playlist>, shuffle: Boolean) {
        val tap = folder.id to shuffle
        val isDoubleTap = tap == lastTap && nowMs() - lastTapMs < DOUBLE_TAP_MS
        if (isDoubleTap) return
        lastTap = tap
        lastTapMs = nowMs()

        val isCancelling = _uiState.value.isLoading(folder.id, shuffle)
        cancelLoading()
        if (!isCancelling && playlists.isNotEmpty()) start(folder, playlists, shuffle)
    }

    private fun start(folder: LibraryFolder, playlists: List<Playlist>, shuffle: Boolean) {
        val startsBefore = playbackStarts.value
        _uiState.update { it.copy(loadingFolderId = folder.id, isShuffling = shuffle) }
        loadJob = viewModelScope.launch {
            val newerStart = launch {
                playbackStarts.first { it != startsBefore }
                cancelLoading()
            }
            val loaded = if (shuffle) picker.shuffled(playlists) else picker.inOrder(playlists)
            newerStart.cancel()
            // Der Beobachter kommt erst nach diesem Ablauf an die Reihe, wenn beides im selben Moment passiert
            if (playbackStarts.value == startsBefore) {
                val found = loaded.copy(tracks = withoutBlocked(loaded.tracks))
                val isAllBlocked = found.tracks.isEmpty() && loaded.tracks.isNotEmpty()
                _uiState.value = FolderPlaybackUiState(
                    message = if (isAllBlocked) {
                        currentAppStrings.blocklistTexts.allBlocked
                    } else {
                        messageFor(folder.name, shuffle, found)
                    },
                )
                if (found.tracks.isNotEmpty()) play(found.tracks)
            } else {
                _uiState.update { it.copy(loadingFolderId = null) }
            }
        }
    }

    private fun cancelLoading() {
        loadJob?.cancel()
        loadJob = null
        _uiState.update { it.copy(loadingFolderId = null) }
    }

    fun messageShown() {
        _uiState.update { it.copy(message = null) }
    }

    /** Nach dem Abmelden darf weder etwas starten noch eine alte Meldung erscheinen. */
    fun reset() {
        cancelLoading()
        messageShown()
    }

    private fun messageFor(folder: String, shuffle: Boolean, found: FolderTracks): String {
        val strings = currentAppStrings
        val texts = strings.collectionTexts
        if (found.tracks.isEmpty()) {
            return if (found.error != null) {
                strings.errorText(found.error, texts.folderNotLoaded.fill("folder" to folder))
            } else {
                texts.folderEmpty.fill("folder" to folder)
            }
        }
        val started = texts.folderStarted(folder, found.tracks.size, shuffle)
        return when {
            found.error is HasUserMessage -> "$started. ${found.error.message}"
            found.unavailablePlaylists > 0 -> "$started. ${texts.playlistsSkipped(found.unavailablePlaylists)}"
            else -> started
        }
    }

    companion object {
        private const val DOUBLE_TAP_MS = 400L

        fun factory(
            libraryRepository: LibraryRepository,
            playerViewModel: PlayerViewModel,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = FolderPlaybackViewModel(
                picker = FolderTrackPicker { id, offset -> libraryRepository.playlistTracks(id, offset) },
                playbackStarts = playerViewModel.playbackStarts,
                play = { tracks -> playerViewModel.playTracks(tracks, startIndex = 0, isStartChosen = false) },
                withoutBlocked = playerViewModel::withoutBlocked,
            ) as T
        }
    }
}
