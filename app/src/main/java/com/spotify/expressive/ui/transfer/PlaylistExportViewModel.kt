package com.spotify.expressive.ui.transfer

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.spotify.expressive.data.transfer.AndroidSongListFiles
import com.spotify.expressive.data.transfer.SongListFiles
import com.spotify.expressive.data.transfer.WholePlaylist
import com.spotify.expressive.data.transfer.WholePlaylistLoader
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.transfer.ExportFormat
import com.spotify.expressive.domain.transfer.exportBytes
import com.spotify.expressive.domain.transfer.exportFileName
import com.spotify.expressive.domain.transfer.exportText
import com.spotify.expressive.ui.i18n.backupTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Welche Songs mitgenommen werden. */
@Immutable
data class ExportSource(val playlistId: String, val isLikedSongs: Boolean)

/**
 * @param contents `null`, solange die Songs noch geladen werden.
 * @param isWorking Eine Datei wird gerade geschrieben oder geteilt.
 * @param isProblem [message] meldet einen Fehler.
 */
@Immutable
data class PlaylistExportUiState(
    val isLoading: Boolean = false,
    val contents: WholePlaylist? = null,
    val loadError: String? = null,
    val isWorking: Boolean = false,
    val message: String? = null,
    val isProblem: Boolean = false,
) {
    val canExport: Boolean get() = contents?.tracks?.isNotEmpty() == true && !isWorking
}

class PlaylistExportViewModel(
    private val source: ExportSource,
    private val loader: WholePlaylistLoader,
    private val files: SongListFiles,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {

    private val _uiState = MutableStateFlow(PlaylistExportUiState())
    val uiState: StateFlow<PlaylistExportUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private var fileJob: Job? = null

    /** Zählt mit jedem Schließen hoch, damit ein spätes Ergebnis nicht im nächsten Blatt auftaucht. */
    private var session = 0

    /** Lädt die Songs immer selbst: Die Seite dahinter zeigt vielleicht erst einen Teil davon oder in anderer Reihenfolge. */
    fun onOpened() {
        if (loadJob?.isActive == true || _uiState.value.contents != null) return
        loadJob = viewModelScope.launch { load() }
    }

    fun onRetry() {
        if (loadJob?.isActive != true) loadJob = viewModelScope.launch { load() }
    }

    private suspend fun load(current: Int = session): WholePlaylist? {
        if (current == session) _uiState.update { it.copy(isLoading = true, loadError = null) }
        val loaded = if (source.isLikedSongs) loader.likedSongs() else loader.playlist(source.playlistId)
        val strings = currentAppStrings
        val error = loaded.exceptionOrNull()?.let { strings.errorText(it, strings.playlistTransferTexts.loadFailed) }
        if (current == session) _uiState.update { it.copy(isLoading = false, contents = loaded.getOrNull(), loadError = error) }
        return loaded.getOrNull()
    }

    fun onTargetChosen(uri: String, format: ExportFormat) = work { contents ->
        val bytes = withContext(Dispatchers.Default) { exportBytes(contents.tracks, format) }
        files.save(uri, bytes).map { currentAppStrings.playlistTransferTexts.fileSaved }
    }

    fun onShare(playlistName: String, format: ExportFormat) = work { contents ->
        val bytes = withContext(Dispatchers.Default) { exportBytes(contents.tracks, format) }
        files.share(exportFileName(playlistName, format), format.mimeType, bytes).map { null }
    }

    fun onCopy(playlistName: String) = work { contents ->
        val text = withContext(Dispatchers.Default) { exportText(contents.tracks) }
        files.copy(playlistName, text).map { currentAppStrings.playlistTransferTexts.textCopied }
    }

    /** @param action liefert die Meldung für den Erfolg, `null`, wenn er sich von selbst zeigt. */
    private fun work(action: suspend (WholePlaylist) -> Result<String?>) {
        if (_uiState.value.isWorking) return
        val current = session
        val previous = fileJob
        _uiState.update { it.copy(isWorking = true, message = null, isProblem = false) }
        fileJob = viewModelScope.launch {
            // Aus einem schon geschlossenen Blatt kann noch eine Datei in Arbeit sein
            previous?.join()
            // Hat Android die App hinter der Dateiauswahl beendet, sind die Songs hier noch nicht wieder geladen
            loadJob?.join()
            val contents = _uiState.value.contents ?: load(current)
            val result = if (contents == null) Result.success(null) else action(contents)
            if (current == session) _uiState.update {
                it.copy(
                    isWorking = false,
                    message = result.fold(onSuccess = { text -> text }, onFailure = { error -> error.message }),
                    isProblem = result.isFailure,
                )
            }
        }
    }

    fun onPickerOpened() = _uiState.update { it.copy(message = null, isProblem = false) }

    fun onPickerMissing() = _uiState.update { it.copy(message = currentAppStrings.backupTexts.problemNoFilePicker, isProblem = true) }

    /** Beim nächsten Öffnen kann die Playlist schon andere Songs enthalten. */
    fun onClosed() {
        session++
        loadJob?.cancel()
        _uiState.value = PlaylistExportUiState()
    }

    companion object {
        fun factory(source: ExportSource, library: LibraryRepository, files: AndroidSongListFiles): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { PlaylistExportViewModel(source, WholePlaylistLoader(library), files) }
            }
    }
}
