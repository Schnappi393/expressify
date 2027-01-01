package com.spotify.expressive.ui.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistOrderRun
import com.spotify.expressive.domain.repository.PlaylistOrderSaver
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistCareTexts
import com.spotify.expressive.ui.song.LoadingDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Was die Playlist-Seite zum Ordnen und Prüfen zusätzlich anbietet. */
internal class PlaylistCare(
    val menuEntries: List<PlaylistMenuEntry>,
    /** Fortschritt, solange die Reihenfolge gespeichert wird. Bis dahin ist die Playlist gesperrt. */
    val progress: (@Composable () -> Unit)?,
)

/** „Reihenfolge in Spotify speichern“ und „Nicht mehr abspielbare Songs“ samt ihren Dialogen für eine Playlist-Seite. */
@Composable
internal fun playlistCare(
    detailState: PlaylistDetailUiState,
    detailViewModel: PlaylistDetailViewModel,
    libraryRepository: LibraryRepository,
    orderSaver: PlaylistOrderSaver?,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    onOpenPlaylist: (Playlist) -> Unit,
): PlaylistCare {
    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }
    val orderViewModel: PlaylistOrderViewModel? = orderSaver?.takeIf { !detailState.isLikedSongs }?.let { saver ->
        viewModel(
            key = "playlist_order_${detailState.playlistId}",
            factory = PlaylistOrderViewModel.factory(detailState.playlistId, libraryRepository, saver),
        )
    }
    val activeRun = orderViewModel?.let { PlaylistOrderFlow(it, detailState, showMessage, onOpenPlaylist) }

    var isCheckOpen by rememberSaveable(detailState.playlistId) { mutableStateOf(false) }
    UnplayableSongsFlow(
        detailState = detailState,
        libraryRepository = libraryRepository,
        isOpen = isCheckOpen,
        onClose = { isCheckOpen = false },
        onChanged = detailViewModel::load,
        onMessage = showMessage,
    )

    val texts = LocalAppStrings.current.playlistCareTexts
    val sortOption = detailState.sortOption
    val canSaveOrder = detailState.canModifyPlaylist &&
        sortOption != PlaylistSortOption.DEFAULT &&
        detailState.isTrackListComplete &&
        detailState.originalTracks.size > 1 &&
        !detailState.isBusyManagementAction &&
        activeRun == null
    val canCheck = detailState.canModifyPlaylist && activeRun == null
    val menuEntries = remember(texts, sortOption, canSaveOrder, canCheck, orderViewModel, detailViewModel) {
        buildList {
            if (orderViewModel != null && canSaveOrder) {
                add(
                    PlaylistMenuEntry(texts.saveOrder, Icons.Rounded.Save) {
                        // Ein „Rückgängig“ darin käme während des Sortierens nicht mehr durch
                        snackbarHostState.currentSnackbarData?.dismiss()
                        orderViewModel.compare(sortOption, detailViewModel::displayOrderOf)
                    },
                )
            }
            if (canCheck) add(PlaylistMenuEntry(texts.unplayableSongs, Icons.Rounded.MusicOff) { isCheckOpen = true })
        }
    }
    return PlaylistCare(
        menuEntries = menuEntries,
        progress = if (orderViewModel == null || activeRun == null) {
            null
        } else {
            { PlaylistOrderProgress(run = activeRun, onStop = orderViewModel::stop) }
        },
    )
}

/** Dialoge und Meldungen rund um das Speichern der Reihenfolge. Liefert den Lauf, der gerade diese Playlist ordnet. */
@Composable
private fun PlaylistOrderFlow(
    viewModel: PlaylistOrderViewModel,
    detailState: PlaylistDetailUiState,
    onMessage: (String) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
): PlaylistOrderRun? {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PlaylistOrderDialogs(
        uiState = state,
        playlistName = detailState.title,
        onSaveHere = { viewModel.saveHere(detailState.title) },
        onSaveAsNew = { viewModel.saveAsNew(detailState.title, detailState.description) },
        onDismiss = viewModel::dismiss,
    )
    if (state.isCopying) {
        LoadingDialog(text = LocalAppStrings.current.playlistActionTexts.creatingCopy, onCancel = viewModel::hideCopying)
    }
    state.message?.let { message ->
        LaunchedEffect(message) {
            onMessage(message)
            viewModel.consumeMessage()
        }
    }
    state.createdCopy?.let { copy ->
        LaunchedEffect(copy) {
            viewModel.consumeCreatedCopy()
            onOpenPlaylist(copy)
        }
    }
    return state.activeRun
}

@Composable
private fun UnplayableSongsFlow(
    detailState: PlaylistDetailUiState,
    libraryRepository: LibraryRepository,
    isOpen: Boolean,
    onClose: () -> Unit,
    onChanged: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val playlistId = detailState.playlistId.takeUnless { detailState.isLikedSongs }
    val viewModel: UnplayableSongsViewModel = viewModel(
        key = "unplayable_songs_${playlistId.orEmpty()}",
        factory = UnplayableSongsViewModel.factory(playlistId, libraryRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (isOpen) {
        LaunchedEffect(viewModel) { viewModel.ensureChecked() }
        UnplayableSongsSheet(
            uiState = state,
            isLikedSongs = detailState.isLikedSongs,
            onCheckAgain = viewModel::check,
            onToggleReplacements = viewModel::toggleReplacements,
            onReplace = { song, replacement -> viewModel.replace(song, replacement, onChanged) },
            onRemove = { songs -> viewModel.remove(songs, onChanged) },
            onDismiss = {
                onClose()
                viewModel.close()
            },
        )
    } else {
        // Wurde das Sheet vor dem Ende einer Änderung geschlossen, erscheint das Ergebnis hier
        state.message?.let { message ->
            LaunchedEffect(message) {
                onMessage(message)
                viewModel.dismissMessage()
            }
        }
    }
}
