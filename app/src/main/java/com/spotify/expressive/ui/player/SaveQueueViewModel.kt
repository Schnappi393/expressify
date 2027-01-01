package com.spotify.expressive.ui.player

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.collectionTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistActionTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.time.LocalDate

/** Eine angelegte Playlist und alle Songs, die hineingehören. */
@Immutable
internal data class QueuePlaylist(val playlist: Playlist, val tracks: List<Track>)

@Immutable
internal data class SaveQueueUiState(
    val isOpen: Boolean = false,
    /** Stand beim Öffnen des Dialogs; ein Songwechsel verschiebt danach nichts mehr. */
    val queue: SavableQueue = SavableQueue(),
    val name: String = "",
    val isSaving: Boolean = false,
    /** Angelegt, aber noch nicht vollständig: Der nächste Versuch füllt diese Playlist weiter. */
    val unfinished: QueuePlaylist? = null,
    val errorMessage: String? = null,
    /** Fertig gespeichert, bis [SaveQueueViewModel.savedShown] es abräumt. */
    val saved: QueuePlaylist? = null,
)

/**
 * Speichert die Warteschlange als Playlist. Läuft weiter, wenn Dialog oder Warteschlange geschlossen werden;
 * scheitert es dann, kommt der Dialog mit dem Grund zurück.
 */
internal class SaveQueueViewModel(
    private val libraryRepository: LibraryRepository,
    private val today: () -> LocalDate = LocalDate::now,
    private val settleMs: Long = 2_500L,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {

    private val _uiState = MutableStateFlow(SaveQueueUiState())
    val uiState: StateFlow<SaveQueueUiState> = _uiState.asStateFlow()

    /** Zählt beim Abmelden hoch: Was davor begonnen hat, meldet danach nichts mehr. */
    private var session = 0

    init {
        viewModelScope.launch {
            libraryRepository.playlistChanges.collect { (playlistId, change) ->
                if (change == REMOVED_FROM_LIBRARY) {
                    _uiState.update { if (it.unfinished?.playlist?.id == playlistId) it.copy(unfinished = null) else it }
                }
            }
        }
    }

    fun open(queue: SavableQueue) {
        _uiState.update {
            // Wird gerade gespeichert, zeigt der Dialog nur wieder den Fortschritt
            if (it.isSaving) {
                it.copy(isOpen = true)
            } else {
                it.copy(
                    isOpen = true,
                    queue = queue,
                    name = currentAppStrings.collectionTexts.queueNameFor(today()),
                    errorMessage = null,
                )
            }
        }
    }

    fun dismiss() {
        _uiState.update { it.copy(isOpen = false) }
    }

    fun save(name: String) {
        val state = _uiState.value
        val cleanName = name.trim()
        if (state.isSaving || state.unfinished != null || cleanName.isEmpty() || state.queue.tracks.isEmpty()) return
        _uiState.update { it.copy(name = cleanName) }
        launchSaving {
            libraryRepository.createPlaylist(cleanName).fold(
                onSuccess = { created -> add(state.queue.tracks, QueuePlaylist(created, state.queue.tracks)) },
                onFailure = { error -> { copy(isOpen = true, errorMessage = notCreatedText(error)) } },
            )
        }
    }

    /** Füllt die schon angelegte Playlist weiter, ohne etwas doppelt hinzuzufügen. */
    fun retry() {
        val state = _uiState.value
        val target = state.unfinished ?: return
        if (state.isSaving) return
        launchSaving {
            // Frisch hinzugefügte Songs zeigt Spotify erst kurz danach. Ohne die Pause kämen sie ein zweites Mal hinein
            delay(settleMs)
            loadUris(target.playlist.id).fold(
                onSuccess = { present -> add(target.tracks.filterNot { it.uri in present }, target) },
                onFailure = { error -> unfinished(target, error) },
            )
        }
    }

    /** Lässt die unvollständige Playlist, wie sie ist, und legt eine neue an. */
    fun startOver() {
        _uiState.update { if (it.isSaving) it else it.copy(unfinished = null, errorMessage = null) }
    }

    fun savedShown() {
        _uiState.update { it.copy(saved = null) }
    }

    /** Nach dem Abmelden gehört nichts davon mehr dem angemeldeten Konto. */
    fun reset() {
        session++
        _uiState.value = SaveQueueUiState()
    }

    private fun launchSaving(block: suspend () -> SaveQueueUiState.() -> SaveQueueUiState) {
        val startedIn = session
        _uiState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            // Auch wenn die App dabei geschlossen wird: Eine angelegte Playlist soll nicht leer zurückbleiben
            val result = withContext(NonCancellable) { block() }
            if (session == startedIn) _uiState.update { it.copy(isSaving = false).result() }
        }
    }

    private suspend fun add(missing: List<Track>, target: QueuePlaylist): SaveQueueUiState.() -> SaveQueueUiState {
        if (missing.isNotEmpty()) {
            libraryRepository.addTracksToPlaylistBatch(target.playlist.id, missing).onFailure { return unfinished(target, it) }
        }
        return { copy(isOpen = false, unfinished = null, saved = target) }
    }

    private fun unfinished(target: QueuePlaylist, error: Throwable): SaveQueueUiState.() -> SaveQueueUiState = {
        copy(
            isOpen = true,
            unfinished = target,
            errorMessage = currentAppStrings.run { errorText(error, playlistActionTexts.songsNotAdded) },
        )
    }

    private suspend fun loadUris(playlistId: String): Result<Set<String>> {
        val uris = HashSet<String>()
        var loaded = 0
        var offset = 0
        while (true) {
            val page = libraryRepository.playlistTracks(playlistId, offset, PAGE_SIZE, forceRefresh = true)
                .getOrElse { return Result.failure(it) }
            page.items.mapTo(uris) { it.uri }
            loaded += maxOf(page.rawPageSize, page.items.size)
            val next = page.nextOffset?.takeIf { it > offset }
            if (next == null) {
                // Mit einem unvollständigen Stand kämen vorhandene Songs ein zweites Mal hinein
                val isComplete = loaded >= page.total && page.fallbackReason == null
                return if (isComplete) {
                    Result.success(uris)
                } else {
                    Result.failure(page.fallbackReason ?: IllegalStateException("Nur $loaded von ${page.total} Songs geladen"))
                }
            }
            offset = next
        }
    }

    private fun notCreatedText(error: Throwable): String {
        val strings = currentAppStrings
        val texts = strings.playlistActionTexts
        return if (error is HttpException && error.code() in PERMISSION_CODES) {
            texts.libraryCreatePermissionMissing.fill("code" to error.code())
        } else {
            strings.errorText(error, texts.notCreated)
        }
    }

    companion object {
        private const val PAGE_SIZE = 100
        private const val REMOVED_FROM_LIBRARY = "library:remove"
        private val PERMISSION_CODES = setOf(401, 403)

        fun factory(libraryRepository: LibraryRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = SaveQueueViewModel(libraryRepository) as T
            }
    }
}
