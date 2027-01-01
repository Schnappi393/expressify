@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.spotify.expressive.data.audio.EqualizerManager
import com.spotify.expressive.data.credits.SongCreditsRepository
import com.spotify.expressive.data.update.ChangelogManager
import com.spotify.expressive.data.update.ChangelogUiState
import com.spotify.expressive.data.update.UpdateManager
import com.spotify.expressive.data.update.UpdateState
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.QueueState
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.ui.components.AddToPlaylistSheet
import com.spotify.expressive.ui.components.SongCreditsBottomSheet
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.player.ExpressiveEqualizerSheet
import com.spotify.expressive.ui.player.OledDeskModeScreen
import com.spotify.expressive.ui.player.PlayerViewModel
import com.spotify.expressive.ui.player.QueueBottomSheet
import com.spotify.expressive.ui.player.PlayerViewModel.RemoteVolumeOverlayState
import com.spotify.expressive.ui.player.SavableQueue
import com.spotify.expressive.ui.player.savableQueue
import com.spotify.expressive.ui.update.ExpressiveUpdateSheet
import com.spotify.expressive.ui.update.WhatsNewExpressiveSheet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Zentrale Sammlung aller globalen Overlays und ModalBottomSheets über dem [MainScaffold]
 * (OLED-Tischuhr, Remote-Volume-HUD, Warteschlange, Equalizer, Changelog, Playlist-Sheet,
 * Song-Credits und App-Updater). Die Reihenfolge und `isBackHandlerEnabled`-Steuerung
 * entsprechen 1:1 der bisherigen Registrierung für korrektes Predictive Back.
 */
@Composable
internal fun MainScaffoldOverlays(
    isDeskModeActive: Boolean,
    onCloseDeskMode: () -> Unit,
    playerViewModel: PlayerViewModel,
    playerState: PlayerUiState,
    remoteVolumeOverlay: RemoteVolumeOverlayState?,
    showQueueSheet: Boolean,
    queueState: QueueState,
    isQueueLoading: Boolean,
    onDismissQueueSheet: () -> Unit,
    showEqualizerSheet: Boolean,
    equalizerManager: EqualizerManager?,
    onDismissEqualizerSheet: () -> Unit,
    changelogState: ChangelogUiState,
    changelogManager: ChangelogManager?,
    trackToAddToPlaylist: Track?,
    libraryRepository: LibraryRepository,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    onDismissAddToPlaylist: () -> Unit,
    onReAuthenticate: () -> Unit,
    trackForCredits: Track?,
    songCreditsRepository: SongCreditsRepository?,
    onDismissCredits: () -> Unit,
    updateState: UpdateState,
    updateManager: UpdateManager?,
    playlistIndexRepository: PlaylistIndexRepository? = null,
    onSaveQueue: (SavableQueue) -> Unit = {},
) {
    AnimatedVisibility(
        visible = isDeskModeActive,
        enter = fadeIn(tween(durationMillis = 150, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(durationMillis = 180, easing = FastOutSlowInEasing)),
    ) {
        OledDeskModeScreen(
            playerState = playerState,
            livePositionMsFlow = playerViewModel.livePositionMs,
            onTogglePlayPause = playerViewModel::togglePlayPause,
            onSkipNext = playerViewModel::skipNext,
            onSkipPrevious = playerViewModel::skipPrevious,
            onClose = onCloseDeskMode,
            isActive = isDeskModeActive,
            isBackHandlerEnabled = isDeskModeActive,
        )
    }

    RemoteVolumeHudOverlay(remoteVolumeOverlay = remoteVolumeOverlay)

    if (showQueueSheet) {
        val savableQueue = remember(playerState.trackUri, playerState.isRemembered, queueState) {
            savableQueue(playerState, queueState)
        }
        QueueBottomSheet(
            playerState = playerState,
            queueState = queueState,
            isLoading = isQueueLoading,
            onRefresh = playerViewModel::refreshQueue,
            onPlayQueueTrack = { track, index ->
                playerViewModel.playQueueTrack(track, index)
                onDismissQueueSheet()
            },
            onDismiss = onDismissQueueSheet,
            onSaveAsPlaylist = { onSaveQueue(savableQueue) }.takeIf { savableQueue.tracks.isNotEmpty() },
        )
    }

    if (showEqualizerSheet && equalizerManager != null) {
        ExpressiveEqualizerSheet(
            equalizerManager = equalizerManager,
            onDismiss = onDismissEqualizerSheet,
        )
    }

    if (changelogState.shouldShowWhatsNew && changelogManager != null) {
        WhatsNewExpressiveSheet(
            versionName = changelogState.currentVersionName,
            githubReleaseNotes = changelogState.githubReleaseNotes,
            onDismiss = { changelogManager.markCurrentVersionAsSeen() },
        )
    }

    trackToAddToPlaylist?.let { track ->
        AddToPlaylistSheet(
            track = track,
            libraryRepository = libraryRepository,
            actionScope = scope,
            onDismiss = onDismissAddToPlaylist,
            onTrackAdded = { playlistName ->
                scope.launch {
                    snackbarHostState.showSnackbar(currentAppStrings.playerTexts.addedToName.fill("name" to playlistName))
                }
            },
            onReAuthenticate = onReAuthenticate,
            playlistIndex = playlistIndexRepository,
            onNotAddedAgain = { playlistName ->
                scope.launch {
                    snackbarHostState.showSnackbar(currentAppStrings.featureTexts.notAddedAgain.fill("playlist" to playlistName))
                }
            },
        )
    }

    trackForCredits?.let { track ->
        if (songCreditsRepository != null) {
            SongCreditsBottomSheet(
                track = track,
                creditsRepository = songCreditsRepository,
                onDismiss = onDismissCredits,
            )
        }
    }

    ExpressiveUpdateSheet(
        state = updateState,
        onDownloadAndInstall = {
            val available = updateState as? UpdateState.Available
            if (available != null) {
                updateManager?.downloadAndInstall(available.release, available.asset)
            }
        },
        onInstallApk = {
            val ready = updateState as? UpdateState.ReadyToInstall
            if (ready != null) {
                updateManager?.installApk(ready.apkFile)
            }
        },
        onRetry = {
            updateManager?.checkForUpdates(silent = false)
        },
        onDismiss = {
            updateManager?.dismissUpdate()
        },
    )
}
