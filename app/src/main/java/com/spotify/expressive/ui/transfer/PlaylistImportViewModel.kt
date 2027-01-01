package com.spotify.expressive.ui.transfer

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.spotify.expressive.data.transfer.AndroidSongListFiles
import com.spotify.expressive.data.transfer.PlaylistFill
import com.spotify.expressive.data.transfer.PlaylistFiller
import com.spotify.expressive.data.transfer.SongFinder
import com.spotify.expressive.data.transfer.SongListFiles
import com.spotify.expressive.data.transfer.SongMatch
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.transfer.MAX_PLAYLIST_NAME_LENGTH
import com.spotify.expressive.domain.transfer.MatchQuality
import com.spotify.expressive.domain.transfer.SongList
import com.spotify.expressive.domain.transfer.SongRequest
import com.spotify.expressive.domain.transfer.knownTrack
import com.spotify.expressive.domain.transfer.parseSongList
import com.spotify.expressive.domain.transfer.playlistNameFrom
import com.spotify.expressive.ui.i18n.backupTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/**
 * Ein Song der Vorlage und was aus ihm wird.
 *
 * @param id Stelle in der Liste.
 * @param track Dieser Song kommt in die Playlist.
 * @param quality `null`, solange noch nicht gesucht wurde. Selbst gewählte Songs sind [MatchQuality.SURE].
 */
@Immutable
data class ImportRow(
    val id: Int,
    val request: SongRequest,
    val track: Track? = null,
    val quality: MatchQuality? = null,
    val suggestions: List<Track> = emptyList(),
    val isLeftOut: Boolean = false,
    val isDuplicate: Boolean = false,
) {
    val isIncluded: Boolean get() = track != null && !isLeftOut && !isDuplicate
    val isWaiting: Boolean get() = quality == null && !isLeftOut
}

/** Zahlen zu den Zeilen, einmal je Änderung gezählt. */
@Immutable
data class ImportCounts(
    val sure: Int = 0,
    val unsure: Int = 0,
    val notFound: Int = 0,
    val waiting: Int = 0,
    val duplicates: Int = 0,
    val included: Int = 0,
)

/** Die Auswahl eines anderen Songs für eine Zeile. */
@Immutable
data class SongSwap(
    val rowId: Int,
    val isSearching: Boolean = false,
    /** Ergebnis der eigenen Suchwörter; `null` zeigt die Vorschläge der Zeile. */
    val results: List<Track>? = null,
    val error: String? = null,
)

@Immutable
data class FillProgress(val done: Int, val total: Int)

@Immutable
data class FinishedImport(val playlist: Playlist, val addedCount: Int, val rejectedCount: Int)

/**
 * @param textVersion Zählt hoch, wenn sich [text] anders als durch Tippen ändert.
 * @param isHeldText [text] steckt in einer Karte statt im Textfeld: Er kommt aus einer Datei oder ist zum Bearbeiten zu lang.
 * @param fileName Woher [text] stammt, falls aus einer Datei.
 * @param reviewId Zählt mit jeder neuen Prüfung hoch.
 * @param unfinished Die Playlist gibt es schon, ihr fehlen aber noch Songs.
 */
@Immutable
data class PlaylistImportUiState(
    val text: String = "",
    val textVersion: Int = 0,
    val isHeldText: Boolean = false,
    val fileName: String? = null,
    val isReadingFile: Boolean = false,
    val isRecognizing: Boolean = false,
    val songList: SongList = SongList(),
    val inputError: String? = null,
    val isReviewing: Boolean = false,
    val reviewId: Int = 0,
    val rows: List<ImportRow> = emptyList(),
    val counts: ImportCounts = ImportCounts(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val swap: SongSwap? = null,
    val name: String = "",
    val progress: FillProgress? = null,
    val unfinished: PlaylistFill? = null,
    val createError: String? = null,
    val isPermissionError: Boolean = false,
    val finished: FinishedImport? = null,
) {
    /** Auch eine leere Datei verdient eine Antwort. */
    val isNothingRecognized: Boolean get() = (isHeldText || text.isNotBlank()) && songList.songs.isEmpty()

    /** So viele Songs am Ende der Vorlage müssten zusätzlich gesucht werden und fallen deshalb weg. */
    val beyondLimitCount: Int get() = (songList.searchCount - MAX_SEARCHES).coerceAtLeast(0)
    val beyondPlaylistSizeCount: Int get() = (counts.included - MAX_PLAYLIST_SONGS).coerceAtLeast(0)
    val playlistSongCount: Int get() = counts.included.coerceAtMost(MAX_PLAYLIST_SONGS)

    /** Sobald es die Playlist gibt, steht fest, was hineinkommt. */
    val isLocked: Boolean get() = progress != null || unfinished != null || finished != null
}

/** Mehr Songs je Import zu suchen, würde Spotifys Kontingent zu stark belasten. */
const val MAX_SEARCHES = 300

/** So viele Songs fasst eine Playlist bei Spotify. */
const val MAX_PLAYLIST_SONGS = 10_000

/** Macht aus einer Songliste eine Playlist: erkennen, suchen, prüfen, anlegen. */
class PlaylistImportViewModel(
    private val library: LibraryRepository,
    private val files: SongListFiles,
    private val newFinder: () -> SongFinder = { SongFinder(library) },
    private val filler: PlaylistFiller = PlaylistFiller(library),
    private val typingPauseMs: Long = 250L,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {

    private val _uiState = MutableStateFlow(PlaylistImportUiState())
    val uiState: StateFlow<PlaylistImportUiState> = _uiState.asStateFlow()

    private var finder = newFinder()
    private var fileJob: Job? = null
    private var recognitionJob: Job? = null
    private var searchJob: Job? = null
    private var swapJob: Job? = null
    private var creationJob: Job? = null

    // --- Eingabe ---

    fun onTextChange(text: String) {
        val isHeld = text.length > MAX_EDITABLE_LENGTH
        _uiState.update {
            it.copy(
                text = text,
                textVersion = if (isHeld) it.textVersion + 1 else it.textVersion,
                isHeldText = isHeld,
                fileName = null,
                inputError = null,
            )
        }
        recognize(text, typingPauseMs)
    }

    fun onFileChosen(uri: String) {
        if (_uiState.value.isReviewing) return
        fileJob?.cancel()
        _uiState.update { it.copy(isReadingFile = true, inputError = null) }
        fileJob = viewModelScope.launch {
            files.read(uri)
                .onSuccess { file ->
                    _uiState.update {
                        it.copy(
                            text = file.text,
                            textVersion = it.textVersion + 1,
                            isHeldText = true,
                            fileName = file.name,
                            isReadingFile = false,
                        )
                    }
                    recognize(file.text, pauseMs = 0L)
                }
                .onFailure { error -> _uiState.update { it.copy(isReadingFile = false, inputError = error.message) } }
        }
    }

    fun onPickerMissing() = _uiState.update { it.copy(inputError = currentAppStrings.backupTexts.problemNoFilePicker) }

    fun onTextRemoved() {
        fileJob?.cancel()
        recognitionJob?.cancel()
        _uiState.update { PlaylistImportUiState(textVersion = it.textVersion + 1, reviewId = it.reviewId) }
    }

    private fun recognize(text: String, pauseMs: Long) {
        recognitionJob?.cancel()
        _uiState.update { it.copy(isRecognizing = true) }
        recognitionJob = viewModelScope.launch {
            delay(pauseMs)
            val songList = withContext(Dispatchers.Default) { parseSongList(text) }
            _uiState.update { it.copy(isRecognizing = false, songList = songList) }
        }
    }

    // --- Suchen und prüfen ---

    fun onStart() {
        val state = _uiState.value
        if (state.isReviewing || state.isReadingFile || state.isRecognizing || state.songList.songs.isEmpty()) return
        var searches = 0
        val rows = state.songList.songs
            .filter { it.uri != null || searches++ < MAX_SEARCHES }
            .mapIndexed { index, request ->
                val known = request.knownTrack()
                ImportRow(
                    id = index,
                    request = request,
                    track = known,
                    quality = if (known != null) MatchQuality.SURE else null,
                    suggestions = listOfNotNull(known),
                )
            }
        finder = newFinder()
        _uiState.update {
            it.copy(
                isReviewing = true,
                reviewId = it.reviewId + 1,
                name = it.fileName?.let(::playlistNameFrom) ?: currentAppStrings.playlistTransferTexts.defaultName,
                searchError = null,
                createError = null,
                isPermissionError = false,
            ).withRows(rows)
        }
        onSearch()
    }

    /** Beginnt die Suche oder setzt sie fort. Was schon gefunden ist, bleibt. */
    fun onSearch() {
        val state = _uiState.value
        if (state.isSearching || state.isLocked || state.counts.waiting == 0) return
        _uiState.update { it.copy(isSearching = true, searchError = null) }
        searchJob = viewModelScope.launch {
            while (true) {
                val row = _uiState.value.rows.firstOrNull { it.isWaiting } ?: break
                val match = finder.find(row.request).getOrElse { error ->
                    val strings = currentAppStrings
                    _uiState.update {
                        it.copy(isSearching = false, searchError = strings.errorText(error, strings.playlistTransferTexts.searchFailed))
                    }
                    return@launch
                }
                // Inzwischen kann für diese Zeile schon von Hand ein Song gewählt sein
                changeRow(row.id) { if (it.quality == null) it.with(match) else it }
            }
            _uiState.update { it.copy(isSearching = false) }
        }
    }

    fun onPauseSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(isSearching = false) }
    }

    fun onSwapOpened(rowId: Int) {
        if (!_uiState.value.isLocked) _uiState.update { it.copy(swap = SongSwap(rowId)) }
    }

    fun onSwapClosed() {
        swapJob?.cancel()
        _uiState.update { it.copy(swap = null) }
    }

    fun onSwapSearch(words: String) {
        if (words.isBlank()) return
        swapJob?.cancel()
        _uiState.update { it.copy(swap = it.swap?.copy(isSearching = true, error = null)) }
        swapJob = viewModelScope.launch {
            finder.searchByHand(words)
                .onSuccess { found -> _uiState.update { it.copy(swap = it.swap?.copy(isSearching = false, results = found)) } }
                .onFailure { error ->
                    val strings = currentAppStrings
                    val message = strings.errorText(error, strings.playlistTransferTexts.searchFailed)
                    _uiState.update { it.copy(swap = it.swap?.copy(isSearching = false, error = message)) }
                }
        }
    }

    fun onSongChosen(track: Track) {
        val swap = _uiState.value.swap ?: return
        changeRow(swap.rowId) {
            it.copy(
                track = track,
                quality = MatchQuality.SURE,
                suggestions = (listOf(track) + it.suggestions).distinctBy(Track::uri),
                isLeftOut = false,
            )
        }
        onSwapClosed()
    }

    fun onLeaveOutToggled() {
        val swap = _uiState.value.swap ?: return
        changeRow(swap.rowId) { it.copy(isLeftOut = !it.isLeftOut) }
        onSwapClosed()
    }

    private fun changeRow(id: Int, change: (ImportRow) -> ImportRow) = _uiState.update { state ->
        val row = state.rows.getOrNull(id)
        if (row == null) state else state.withRows(state.rows.toMutableList().also { it[id] = change(row) })
    }

    /** Zurück zur Eingabe. Die Vorlage bleibt stehen. */
    fun onDiscard() {
        if (_uiState.value.progress != null) return
        searchJob?.cancel()
        swapJob?.cancel()
        _uiState.update {
            it.copy(
                isReviewing = false,
                rows = emptyList(),
                counts = ImportCounts(),
                isSearching = false,
                searchError = null,
                swap = null,
                unfinished = null,
                createError = null,
                isPermissionError = false,
            )
        }
    }

    // --- Anlegen ---

    fun onNameChange(name: String) = _uiState.update { it.copy(name = name.take(MAX_PLAYLIST_NAME_LENGTH)) }

    /** Legt die Playlist an oder füllt die angefangene weiter. */
    fun onCreate() {
        val state = _uiState.value
        if (!state.isReviewing || state.isSearching || state.progress != null || state.finished != null) return
        val name = state.name.trim()
        val tracks = state.rows.filter { it.isIncluded }.mapNotNull { it.track }.take(MAX_PLAYLIST_SONGS)
        if (state.unfinished == null && (name.isEmpty() || tracks.isEmpty())) return
        val start = state.unfinished?.let { FillProgress(it.addedCount, it.totalCount) } ?: FillProgress(0, tracks.size)
        _uiState.update { it.copy(progress = start, createError = null, isPermissionError = false, swap = null) }
        creationJob = viewModelScope.launch {
            val job = currentCoroutineContext().job
            // Nach dem Abmelden gehört das Ergebnis niemandem mehr
            fun publish(change: (PlaylistImportUiState) -> PlaylistImportUiState) {
                if (job.isActive) _uiState.update(change)
            }
            // Läuft auch zu Ende, wenn die Seite verschwindet: Mit einer halb gefüllten Playlist ist niemandem geholfen
            withContext(NonCancellable) {
                val fill = state.unfinished ?: PlaylistFill(
                    playlist = library.createPlaylist(name, description = "", isPublic = false).getOrElse { error ->
                        publish { it.withCreateError(error, currentAppStrings.playlistActionTexts.notCreated) }
                        return@withContext
                    },
                    pending = tracks,
                )
                val result = filler.fill(fill) { now -> publish { it.copy(progress = FillProgress(now.addedCount, now.totalCount)) } }
                val now = result.fill
                if (result.error == null) {
                    publish { it.copy(progress = null, finished = FinishedImport(now.playlist, now.addedCount, now.rejected.size)) }
                } else {
                    val texts = currentAppStrings.playlistTransferTexts
                    val isUnknownSong = (result.error as? HttpException)?.code() == 400
                    publish {
                        it.copy(unfinished = now).withCreateError(result.error, if (isUnknownSong) texts.manyUnknownLinks else texts.notAdded)
                    }
                }
            }
        }
    }

    /** Alles vergessen: Der Import ist fertig, oder das Konto hat sich abgemeldet. */
    fun onReset() {
        listOf(fileJob, recognitionJob, searchJob, swapJob, creationJob).forEach { it?.cancel() }
        _uiState.update { PlaylistImportUiState(textVersion = it.textVersion + 1, reviewId = it.reviewId) }
    }

    private companion object {
        /** Längere Texte machen das Textfeld träge. */
        const val MAX_EDITABLE_LENGTH = 30_000
    }
}

private fun ImportRow.with(match: SongMatch): ImportRow = copy(
    track = match.suggestions.firstOrNull().takeIf { match.quality != MatchQuality.NONE },
    quality = match.quality,
    suggestions = match.suggestions,
)

/** Übernimmt geänderte Zeilen. Von mehreren gleichen Songs zählt nur der erste, der nicht weggelassen ist. */
private fun PlaylistImportUiState.withRows(rows: List<ImportRow>): PlaylistImportUiState {
    val uris = HashSet<String>()
    val checked = rows.map { row ->
        val isDuplicate = row.track != null && !row.isLeftOut && !uris.add(row.track.uri)
        if (row.isDuplicate == isDuplicate) row else row.copy(isDuplicate = isDuplicate)
    }
    return copy(
        rows = checked,
        counts = ImportCounts(
            sure = checked.count { it.quality == MatchQuality.SURE },
            unsure = checked.count { it.quality == MatchQuality.UNSURE },
            notFound = checked.count { it.quality == MatchQuality.NONE },
            waiting = checked.count { it.isWaiting },
            duplicates = checked.count { it.isDuplicate },
            included = checked.count { it.isIncluded },
        ),
    )
}

private fun PlaylistImportUiState.withCreateError(error: Throwable, fallback: String): PlaylistImportUiState {
    val strings = currentAppStrings
    val deniedCode = (error as? HttpException)?.code()?.takeIf { it == 401 || it == 403 }
    return copy(
        progress = null,
        createError = deniedCode?.let { strings.playlistActionTexts.libraryCreatePermissionMissing.fill("code" to it) }
            ?: strings.errorText(error, fallback),
        isPermissionError = deniedCode != null,
    )
}

/** Hält den Import, solange die App offen ist. So übersteht er auch einen Wechsel zu anderen Seiten und endet beim Abmelden. */
@Composable
fun rememberPlaylistImportViewModel(libraryRepository: LibraryRepository): PlaylistImportViewModel {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val viewModel: PlaylistImportViewModel = viewModel(
        factory = viewModelFactory {
            initializer { PlaylistImportViewModel(libraryRepository, AndroidSongListFiles(context)) }
        },
    )
    DisposableEffect(viewModel) {
        onDispose { if (activity?.isChangingConfigurations != true) viewModel.onReset() }
    }
    return viewModel
}
