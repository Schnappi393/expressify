package com.spotify.expressive.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.data.repository.PlacedSongs
import com.spotify.expressive.data.repository.recordingKey
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.domain.repository.PlaylistScan
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorReason
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WithoutPlaylistPhase {
    OFF,
    CHECKING_PLAYLISTS,
    LOADING_LIKED_SONGS,

    /** Nicht alles war zu laden; ohne Ergebnis von früher bleibt die Liste ungefiltert. */
    FAILED,
    FILTERED,
}

@Immutable
data class WithoutPlaylistUiState(
    val phase: WithoutPlaylistPhase = WithoutPlaylistPhase.OFF,
    val checkedCount: Int = 0,
    val totalCount: Int = 0,
    /** Was der Filter übrig lässt; `null`, solange die Liste noch nicht gefiltert werden darf. */
    val remainingUris: Set<String>? = null,
    val uncheckedCount: Int = 0,
    val errorReason: String? = null,
    val hasMissingLikedSongs: Boolean = false,
)

/**
 * Filter „Nur Songs ohne Playlist“ für die Lieblingssongs. Gefiltert wird erst, wenn alle Playlists geprüft und alle
 * Lieblingssongs geladen sind; spätere Änderungen prüft er still nach.
 */
class WithoutPlaylistViewModel(
    private val playlistIndex: PlaylistIndexRepository,
    libraryRepository: LibraryRepository,
    private val likedSongs: StateFlow<PlaylistDetailUiState>,
    private val reloadLikedSongs: () -> Unit,
    private val recheckDelayMs: Long = 1_000L,
    filterDispatcher: CoroutineDispatcher = Dispatchers.Default,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {

    private data class Check(
        val isActive: Boolean = false,
        /** Sichtbar laufende Prüfung. */
        val running: PlaylistScan? = null,
        /** Letzte Prüfung, die bis zum Ende kam. */
        val result: PlaylistScan? = null,
        val failure: PlaylistScan? = null,
    )

    private val check = MutableStateFlow(Check())

    /** In dieser Sitzung des Filters einsortiert: URI → [recordingKey]. Spotify liefert das oft erst verzögert. */
    private val added = MutableStateFlow<Map<String, String?>>(emptyMap())

    /** Nach einem Entfernen ist offen, ob diese Songs noch irgendwo stecken; das klärt die nächste Prüfung. */
    private var doubtfulUris = emptySet<String>()
    private var checkJob: Job? = null
    private var recheckJob: Job? = null

    private val _uiState = MutableStateFlow(WithoutPlaylistUiState())
    val uiState: StateFlow<WithoutPlaylistUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(check, remainingUris(filterDispatcher), likedSongs, ::uiStateFor).collect { _uiState.value = it }
        }
        viewModelScope.launch {
            libraryRepository.playlistTrackEvents.collect { event ->
                if (!check.value.isActive) return@collect
                if (event.added) {
                    doubtfulUris -= event.trackUri
                    added.update { it + (event.trackUri to event.track?.recordingKey()) }
                } else {
                    recheck(doubtful = setOf(event.trackUri))
                }
            }
        }
        viewModelScope.launch {
            libraryRepository.playlistChanges.collect { (_, change) ->
                if (!check.value.isActive) return@collect
                when {
                    change.startsWith("batch_remove") || change == "library:remove" -> recheck(doubtful = added.value.keys)
                    change.startsWith("batch_") || change == "create" || change == "library:add" -> recheck()
                }
            }
        }
    }

    fun toggle() {
        if (check.value.isActive) {
            stop()
        } else {
            added.value = emptyMap()
            checkAgain()
        }
    }

    /** Prüft sichtbar alles, was noch fehlt; ein früheres Ergebnis bleibt bis dahin stehen. */
    fun checkAgain() {
        if (likedSongs.value.hasMissingLikedSongs) reloadLikedSongs()
        recheckJob?.cancel()
        checkJob?.cancel()
        check.update { it.copy(isActive = true, running = PlaylistScan(), failure = null) }
        checkJob = viewModelScope.launch {
            playlistIndex.scanAllPlaylists().collect { scan ->
                if (scan.isFinished) finish(scan) else check.update { it.copy(running = scan) }
            }
        }
    }

    /** Die Lieblingssongs werden neu geladen: Auch die Playlists können sich inzwischen geändert haben. */
    fun onRefresh() {
        if (check.value.isActive) recheck()
    }

    fun onTracksAdded(tracks: List<Track>) {
        if (!check.value.isActive) return
        doubtfulUris -= tracks.map { it.uri }.toSet()
        added.update { known -> known + tracks.associate { it.uri to it.recordingKey() } }
    }

    fun stop() {
        checkJob?.cancel()
        recheckJob?.cancel()
        doubtfulUris = emptySet()
        check.value = Check()
    }

    /** Mehrere Änderungen kurz nacheinander zählen als eine. Scheitert das Nachprüfen, gilt der bisherige Stand weiter. */
    private fun recheck(doubtful: Set<String> = emptySet()) {
        doubtfulUris += doubtful
        recheckJob?.cancel()
        recheckJob = viewModelScope.launch {
            delay(recheckDelayMs)
            checkJob?.join()
            playlistIndex.scanAllPlaylists().lastOrNull()?.takeIf { it.songs != null }?.let(::finish)
        }
    }

    private fun finish(scan: PlaylistScan) {
        if (scan.songs == null) {
            check.update { it.copy(running = null, failure = scan) }
            return
        }
        check.update { it.copy(running = null, result = scan, failure = null) }
        added.update { it - doubtfulUris }
        doubtfulUris = emptySet()
    }

    private fun remainingUris(dispatcher: CoroutineDispatcher): Flow<Set<String>?> =
        combine(
            check.map { it.result?.songs }.distinctUntilChanged(),
            added,
            // Sortieren oder ein neuer Like-Status ändern am Ergebnis nichts
            likedSongs.distinctUntilChanged { old, new ->
                old.originalTracks === new.originalTracks && old.isComplete == new.isComplete
            },
        ) { placed, added, liked -> Triple(placed, added, liked) }
            .conflate()
            .transform { (placed, added, liked) ->
                when {
                    placed == null -> emit(null)
                    // Beim Neuladen ist die Liste kurz unvollständig, dann bleibt das bisherige Ergebnis stehen
                    !liked.isComplete -> Unit
                    else -> {
                        val justAdded = PlacedSongs(added.keys, added.values.filterNotNullTo(HashSet()))
                        emit(liked.originalTracks.filter { it !in placed && it !in justAdded }.mapTo(HashSet()) { it.uri })
                    }
                }
            }
            .distinctUntilChanged()
            .flowOn(dispatcher)

    private fun uiStateFor(check: Check, remaining: Set<String>?, liked: PlaylistDetailUiState): WithoutPlaylistUiState {
        if (!check.isActive) return WithoutPlaylistUiState()
        val isLoadingSongs = liked.isLoading || liked.isLoadingMoreTracks || (liked.isRefreshing && liked.hasMissingLikedSongs)
        val gaps = check.failure ?: check.result
        return WithoutPlaylistUiState(
            phase = when {
                check.running != null -> WithoutPlaylistPhase.CHECKING_PLAYLISTS
                isLoadingSongs -> WithoutPlaylistPhase.LOADING_LIKED_SONGS
                check.failure != null || liked.hasMissingLikedSongs -> WithoutPlaylistPhase.FAILED
                remaining == null -> WithoutPlaylistPhase.CHECKING_PLAYLISTS
                else -> WithoutPlaylistPhase.FILTERED
            },
            checkedCount = (check.running ?: check.result)?.checkedCount ?: 0,
            totalCount = (check.running ?: check.result)?.totalCount ?: 0,
            remainingUris = remaining.takeIf { check.result != null },
            uncheckedCount = gaps?.uncheckedCount ?: 0,
            errorReason = gaps?.error?.let(currentAppStrings::errorReason),
            hasMissingLikedSongs = liked.hasMissingLikedSongs,
        )
    }

    private val PlaylistDetailUiState.isComplete: Boolean
        get() = !isLoading && !isLoadingMoreTracks && !hasMissingLikedSongs

    companion object {
        fun factory(
            playlistIndex: PlaylistIndexRepository,
            libraryRepository: LibraryRepository,
            detailViewModel: PlaylistDetailViewModel,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = WithoutPlaylistViewModel(
                playlistIndex = playlistIndex,
                libraryRepository = libraryRepository,
                likedSongs = detailViewModel.uiState,
                reloadLikedSongs = detailViewModel::refresh,
            ) as T
        }
    }
}
