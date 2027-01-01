package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.data.repository.recordingKey
import com.spotify.expressive.domain.model.PlayabilityCheck
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UnplayableSong
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.ReplaceUnfinishedException
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistCareTexts
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

@Immutable
data class UnplayableSongsUiState(
    val check: PlayabilityCheck = PlayabilityCheck(),
    /** Treffer, die noch nicht entfernt oder ersetzt sind. */
    val songs: List<UnplayableSong> = emptyList(),
    val replacementSearch: ReplacementSearch? = null,
    /** Gerade wird etwas entfernt oder ersetzt. */
    val isChanging: Boolean = false,
    /** Ergebnis der letzten Änderung. */
    val message: String? = null,
) {
    /** Erst nach der Prüfung: Eine Änderung währenddessen verschiebt die Seiten, und Songs würden übersprungen. */
    val canChange: Boolean get() = check.isFinished && !isChanging
}

@Immutable
data class ReplacementSearch(
    val songUri: String,
    val isSearching: Boolean = true,
    val suggestions: List<Track> = emptyList(),
    val message: String? = null,
)

/** Findet Songs, die Spotify nicht mehr abspielt, und entfernt oder ersetzt sie. Ohne [playlistId] in den Lieblingssongs. */
class UnplayableSongsViewModel(
    private val playlistId: String?,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(UnplayableSongsUiState())
    val uiState: StateFlow<UnplayableSongsUiState> = _uiState.asStateFlow()

    private var checkJob: Job? = null
    private var searchJob: Job? = null
    private var changeJob: Job? = null

    /** Beginnt mit der Prüfung, falls sie nicht schon läuft oder fertig ist, etwa nach dem Drehen. */
    fun ensureChecked() {
        if (checkJob == null) check()
    }

    fun check() {
        stopSearching()
        _uiState.update { UnplayableSongsUiState(isChanging = it.isChanging) }
        checkJob = viewModelScope.launch {
            // Mitten in einer Änderung geprüft, ständen gerade entfernte Songs wieder da
            changeJob?.join()
            libraryRepository.checkPlayability(playlistId).collect { check ->
                _uiState.update { it.copy(check = check, songs = check.unplayable) }
            }
        }
    }

    /** Beendet Prüfung und Suche. Eine laufende Änderung wird noch fertig. */
    fun close() {
        stopSearching()
        checkJob = null
        _uiState.update { UnplayableSongsUiState(isChanging = it.isChanging) }
    }

    private fun stopSearching() {
        checkJob?.cancel()
        searchJob?.cancel()
    }

    /** Sucht Ersatz für [song]; ein zweiter Aufruf schließt die Vorschläge wieder. */
    fun toggleReplacements(song: UnplayableSong) {
        searchJob?.cancel()
        if (_uiState.value.replacementSearch?.songUri == song.track.uri) {
            _uiState.update { it.copy(replacementSearch = null) }
            return
        }
        _uiState.update { it.copy(replacementSearch = ReplacementSearch(song.track.uri)) }
        searchJob = viewModelScope.launch {
            val result = findReplacements(song.track)
            val texts = currentAppStrings.playlistCareTexts
            _uiState.update { state ->
                state.copy(
                    replacementSearch = ReplacementSearch(
                        songUri = song.track.uri,
                        isSearching = false,
                        suggestions = result.getOrDefault(emptyList()),
                        message = result.fold(
                            onSuccess = { found -> texts.noReplacement.takeIf { found.isEmpty() } },
                            onFailure = { currentAppStrings.errorText(it, texts.searchFailed) },
                        ),
                    ),
                )
            }
        }
    }

    private suspend fun findReplacements(song: Track): Result<List<Track>> {
        val title = song.name.replace('"', ' ').trim().take(120)
        val artist = song.artists.firstOrNull().orEmpty().replace('"', ' ').trim().take(80)
        val exact = libraryRepository.searchTracks("track:\"$title\" artist:\"$artist\"")
            .map { matchingReplacements(song, it) }
        // Mit Sonderzeichen im Titel findet der Feldfilter manchmal nichts, die freie Suche schon
        return if (exact.getOrNull()?.isEmpty() == true) {
            libraryRepository.searchTracks("$title $artist").map { matchingReplacements(song, it) }
        } else {
            exact
        }
    }

    fun replace(song: UnplayableSong, replacement: Track, onChanged: () -> Unit) = change {
        val texts = currentAppStrings.playlistCareTexts
        val error = libraryRepository.replaceTrack(playlistId, song.track.uri, replacement).exceptionOrNull()
        if (error == null || error is ReplaceUnfinishedException) onChanged()
        finishChange(
            done = if (error == null) listOf(song) else emptyList(),
            message = when (error) {
                null -> texts.replaced.fill("name" to song.track.name)
                is ReplaceUnfinishedException ->
                    (if (error.isInserted) texts.replacedNotRemoved else texts.replaceUnclear).fill("name" to song.track.name)
                else -> currentAppStrings.errorText(error, texts.replaceFailed)
            },
        )
    }

    fun remove(songs: List<UnplayableSong>, onChanged: () -> Unit) = change {
        val removed = mutableListOf<UnplayableSong>()
        var error: Throwable? = null
        for (part in songs.chunked(if (playlistId == null) 1 else PLAYLIST_REMOVE_SIZE)) {
            if (removed.isNotEmpty()) delay(REMOVE_PAUSE_MS)
            error = removePart(part.map { it.track }).exceptionOrNull()
            if (error != null) break
            removed += part
        }
        onChanged()
        val texts = currentAppStrings.playlistCareTexts
        finishChange(
            done = removed,
            message = listOfNotNull(
                texts.removed(removed.size).takeIf { removed.isNotEmpty() },
                error?.let { currentAppStrings.errorText(it, texts.removeFailed) },
            ).joinToString(" "),
        )
    }

    private suspend fun removePart(tracks: List<Track>): Result<Any?> =
        if (playlistId == null) {
            libraryRepository.setLiked(tracks.single().id, false)
        } else {
            libraryRepository.removeTracksFromPlaylistBatch(playlistId, tracks.map { it.uri })
        }

    private fun change(block: suspend () -> Unit) {
        if (!_uiState.value.canChange) return
        searchJob?.cancel()
        _uiState.update { it.copy(isChanging = true, message = null, replacementSearch = null) }
        changeJob = viewModelScope.launch { block() }
    }

    private fun finishChange(done: List<UnplayableSong>, message: String) {
        val doneUris = done.mapTo(HashSet()) { it.track.uri }
        _uiState.update { state ->
            state.copy(
                songs = state.songs.filterNot { it.track.uri in doneUris },
                isChanging = false,
                message = message,
            )
        }
    }

    fun dismissMessage() {
        _uiState.update { it.copy(message = null) }
    }

    companion object {
        fun factory(playlistId: String?, libraryRepository: LibraryRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    UnplayableSongsViewModel(playlistId, libraryRepository) as T
            }
    }
}

private const val MAX_REPLACEMENTS = 5

/** So viele Songs nimmt Spotify in einer Anfrage aus einer Playlist. */
private const val PLAYLIST_REMOVE_SIZE = 90
private const val REMOVE_PAUSE_MS = 100L

/** Andere Fassungen derselben Aufnahme; die mit der ähnlichsten Länge zuerst. */
internal fun matchingReplacements(song: Track, found: List<Track>): List<Track> {
    val key = song.recordingKey() ?: return emptyList()
    return found
        .filter { it.recordingKey() == key && it.uri != song.uri && it.id != song.id }
        .distinctBy { it.uri }
        .sortedBy { abs(it.durationMs - song.durationMs) }
        .take(MAX_REPLACEMENTS)
}
