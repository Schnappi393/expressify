package com.spotify.expressive.ui.blocklist

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.data.blocklist.BlockedSongGuard
import com.spotify.expressive.data.blocklist.BlockedSongNotice
import com.spotify.expressive.data.blocklist.artistRefs
import com.spotify.expressive.data.blocklist.blockCandidate
import com.spotify.expressive.data.blocklist.toBlockedEntry
import com.spotify.expressive.data.blocklist.withArtists
import com.spotify.expressive.domain.model.BlockedEntry
import com.spotify.expressive.domain.model.BlockedKind
import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.songId
import com.spotify.expressive.domain.repository.BlocklistChange
import com.spotify.expressive.domain.repository.BlocklistRepository
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.blocklistTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Die offene Frage, was nicht mehr laufen soll. */
@Immutable
data class BlockRequest(
    /** `null` auf einer Künstlerseite: Dort steht nur der Künstler zur Wahl. */
    val track: Track?,
    /** Nur Künstler mit ID, denn der Name allein ist nicht eindeutig. */
    val artists: List<PlayerArtistRef>,
    val imageUrl: String?,
    val isLoadingArtists: Boolean = false,
    val hasArtistError: Boolean = false,
)

@Immutable
data class BlocklistMessage(
    val id: Long,
    val text: String,
    /** Gesetzt, wenn sich die Änderung zurücknehmen lässt. */
    val change: BlocklistChange? = null,
)

@Immutable
data class BlocklistUiState(
    val blocklist: Blocklist = Blocklist.EMPTY,
    val request: BlockRequest? = null,
    val isListOpen: Boolean = false,
    val message: BlocklistMessage? = null,
) {
    val isSheetOpen: Boolean get() = request != null || isListOpen
}

class BlocklistViewModel(
    private val repository: BlocklistRepository,
    private val libraryRepository: LibraryRepository,
    private val guard: BlockedSongGuard? = null,
    private val nowMs: () -> Long = System::currentTimeMillis,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {

    private val _uiState = MutableStateFlow(BlocklistUiState(blocklist = repository.blocklist.value))
    val uiState: StateFlow<BlocklistUiState> = _uiState.asStateFlow()

    /** Für Knöpfe auf einzelnen Seiten, siehe [LocalBlocklistActions]. */
    val actions = BlocklistActions(onOpenList = ::openList, onToggleArtist = ::toggleArtist)

    private var artistJob: Job? = null
    private var lastMessageId = 0L

    init {
        viewModelScope.launch {
            repository.blocklist.collect { list -> _uiState.update { it.copy(blocklist = list) } }
        }
        if (guard != null) {
            viewModelScope.launch {
                guard.notice.filterNotNull().collect { notice ->
                    val texts = currentAppStrings.blocklistTexts
                    showMessage(
                        when (notice) {
                            BlockedSongNotice.TOO_MANY -> texts.stoppedTooMany
                            BlockedSongNotice.NO_NEXT -> texts.stoppedNoNext
                            BlockedSongNotice.SKIP_FAILED -> texts.skipFailed
                        },
                    )
                    guard.noticeShown()
                }
            }
        }
    }

    /** „Nicht mehr spielen“ fragt nach, „Wieder spielen“ hebt alles auf, was den Song sperrt. */
    fun toggleSong(track: Track, knownArtists: List<PlayerArtistRef>) {
        val song = track.withArtists(knownArtists)
        val songId = song.songId ?: return
        val blockedBy = repository.blocklist.value.entriesFor(song.blockCandidate())
        if (blockedBy.isNotEmpty()) {
            unblock(blockedBy)
            return
        }
        val artists = song.artistRefs
        val areArtistsKnown = artists.isNotEmpty() && artists.all { it.id.isNotBlank() }
        ask(
            BlockRequest(
                track = song,
                artists = if (areArtistsKnown) artists.distinctBy { it.id } else emptyList(),
                imageUrl = song.imageUrl,
                isLoadingArtists = !areArtistsKnown,
            ),
        )
        if (!areArtistsKnown) loadArtists(songId)
    }

    fun toggleArtist(artist: PlayerArtistRef, imageUrl: String?) {
        val entry = repository.blocklist.value.artistEntry(artist.id)
        if (entry != null) unblock(listOf(entry)) else ask(BlockRequest(track = null, artists = listOf(artist), imageUrl = imageUrl))
    }

    private fun ask(request: BlockRequest) {
        artistJob?.cancel()
        _uiState.update { it.copy(request = request) }
    }

    private fun loadArtists(songId: String) {
        artistJob = viewModelScope.launch {
            val artists = libraryRepository.trackDetail(songId).getOrNull()?.second.orEmpty()
            _uiState.update { state ->
                val request = state.request?.takeIf { it.track?.songId == songId } ?: return@update state
                state.copy(request = request.copy(artists = artists, isLoadingArtists = false, hasArtistError = artists.isEmpty()))
            }
        }
    }

    /** @param artist `null` sperrt den Song selbst; @param days `null` sperrt für immer. */
    fun block(artist: PlayerArtistRef?, days: Int?) {
        val request = _uiState.value.request ?: return
        dismissRequest()
        val now = nowMs()
        val untilMs = days?.let { now + it * BlockedEntry.DAY_MS }
        val entry = if (artist == null) {
            request.track?.toBlockedEntry(now, untilMs) ?: return
        } else {
            BlockedEntry(
                kind = BlockedKind.ARTIST,
                id = artist.id,
                name = artist.name,
                imageUrl = request.imageUrl,
                blockedAtMs = now,
                untilMs = untilMs,
            )
        }
        val texts = currentAppStrings.blocklistTexts
        val text = if (days == null) texts.blockedForever else texts.blockedForDays
        change(text.fill("name" to entry.name)) { repository.block(entry) }
    }

    fun unblock(entries: List<BlockedEntry>) {
        val names = entries.joinToString { it.name }
        change(currentAppStrings.blocklistTexts.unblocked.fill("name" to names)) { repository.unblock(entries) }
    }

    fun unblockAll() = change(currentAppStrings.blocklistTexts.unblockedAll) {
        repository.unblock(repository.blocklist.value.entries)
    }

    fun undo(message: BlocklistMessage) {
        val change = message.change ?: return
        messageShown(message)
        viewModelScope.launch {
            repository.undo(change).onFailure { showMessage(currentAppStrings.blocklistTexts.notSaved) }
        }
    }

    private fun change(text: String, action: suspend () -> Result<BlocklistChange>) {
        viewModelScope.launch {
            action()
                .onSuccess { showMessage(text, it) }
                .onFailure { showMessage(currentAppStrings.blocklistTexts.notSaved) }
        }
    }

    private fun showMessage(text: String, change: BlocklistChange? = null) {
        val message = BlocklistMessage(++lastMessageId, text, change)
        _uiState.update { it.copy(message = message) }
    }

    fun messageShown(message: BlocklistMessage) {
        _uiState.update { if (it.message?.id == message.id) it.copy(message = null) else it }
    }

    fun openList() {
        _uiState.update { it.copy(isListOpen = true, message = null) }
    }

    /** Die Meldung samt „Rückgängig“ stand schon in der Liste. */
    fun closeList() {
        _uiState.update { it.copy(isListOpen = false, message = null) }
    }

    fun dismissRequest() {
        artistJob?.cancel()
        _uiState.update { it.copy(request = null) }
    }

    /** Schließt beide Blätter, etwa wenn eine andere Seite aufgeht. */
    fun dismiss() {
        dismissRequest()
        if (_uiState.value.isListOpen) closeList()
    }

    companion object {
        fun factory(
            repository: BlocklistRepository,
            libraryRepository: LibraryRepository,
            guard: BlockedSongGuard?,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                BlocklistViewModel(repository, libraryRepository, guard) as T
        }
    }
}
