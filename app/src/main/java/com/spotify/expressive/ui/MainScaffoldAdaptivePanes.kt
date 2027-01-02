@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spotify.expressive.data.history.ListeningHistoryRepository
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.data.settings.SettingsRepository
import com.spotify.expressive.domain.login.LoginReminderState
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.domain.repository.PlaylistVersionRepository
import com.spotify.expressive.domain.repository.PlaylistOrderSaver
import com.spotify.expressive.ui.components.MessageSpace
import com.spotify.expressive.ui.components.ShareCardGenerator
import com.spotify.expressive.ui.components.formatTotalDurationGerman
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import com.spotify.expressive.ui.i18n.playlistVersionTexts
import com.spotify.expressive.ui.library.PlaylistDetailScreen
import com.spotify.expressive.ui.library.PlaylistDetailViewModel
import com.spotify.expressive.ui.library.PlaylistMenuEntry
import com.spotify.expressive.ui.library.PlaylistSortOption
import com.spotify.expressive.ui.library.PlaylistVersionsSheet
import com.spotify.expressive.ui.library.rememberWithoutPlaylistFilter
import com.spotify.expressive.ui.library.playlistCare
import com.spotify.expressive.ui.navigation.PlaylistDetailRoute
import com.spotify.expressive.ui.player.PlayerViewModel
import com.spotify.expressive.ui.settings.DesignStudioScreen
import com.spotify.expressive.ui.settings.SettingsCategory
import com.spotify.expressive.ui.settings.SettingsCategoryScreen
import com.spotify.expressive.ui.settings.SettingsScreen
import com.spotify.expressive.ui.shortcut.rememberPlaylistShortcutEntry
import com.spotify.expressive.ui.transfer.ExportSource
import com.spotify.expressive.ui.transfer.PlaylistExportSheet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Wiederverwendbarer Wrapper für `PlaylistDetailScreen` (genutzt sowohl als Vollbild-Route
 * auf Smartphones als auch im rechten Detail-Bereich auf Tablets/Foldables).
 */
@Composable
internal fun PlaylistDetailRouteContent(
    route: PlaylistDetailRoute,
    libraryRepository: LibraryRepository,
    settingsRepository: SettingsRepository,
    playerViewModel: PlayerViewModel,
    playerState: PlayerUiState,
    bottomContentPadding: Dp,
    context: Context,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onNavigatePlaylist: (PlaylistDetailRoute) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onReAuthenticate: () -> Unit,
    listeningHistoryRepository: ListeningHistoryRepository? = null,
    playlistIndexRepository: PlaylistIndexRepository? = null,
    playlistVersionRepository: PlaylistVersionRepository? = null,
    playlistOrderSaver: PlaylistOrderSaver? = null,
    onSelectionBarHeightChange: (Dp) -> Unit = {},
    messageSpace: MessageSpace? = null,
) {
    val detailViewModel: PlaylistDetailViewModel = viewModel(
        key = "playlist_detail_${route.playlistId}",
        factory = PlaylistDetailViewModel.factory(
            route = route,
            libraryRepository = libraryRepository,
            settingsRepository = settingsRepository,
            listeningHistoryRepository = listeningHistoryRepository,
            playlistVersionRepository = playlistVersionRepository,
        ),
    )
    val detailState by detailViewModel.uiState.collectAsStateWithLifecycle()

    val strings = LocalAppStrings.current
    // Fremde Playlists nicht: Spotifys Regeln erlauben nur die Mitnahme der eigenen
    val canExport = detailState.isLikedSongs || detailState.isOwnPlaylist
    var isExportOpen by rememberSaveable(route.playlistId) { mutableStateOf(false) }
    if (isExportOpen) {
        PlaylistExportSheet(
            source = ExportSource(route.playlistId, detailState.isLikedSongs),
            playlistName = detailState.title,
            libraryRepository = libraryRepository,
            onDismiss = { isExportOpen = false },
        )
    }

    val triggerRemoveTrackWithUndo: (Track) -> Unit = { track ->
        val isLikedCollection = detailState.isLikedSongs
        detailViewModel.removeTrackFromPlaylist(
            track = track,
            onOptimisticRemoved = { removedTrack, originalIndex ->
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val autoDismissJob = launch {
                        delay(4_500L)
                        snackbarHostState.currentSnackbarData?.dismiss()
                    }
                    val result = snackbarHostState.showSnackbar(
                        message = if (isLikedCollection) {
                            currentAppStrings.playerTexts.removedFromLiked
                        } else {
                            currentAppStrings.playerTexts.removedFromPlaylist
                        },
                        actionLabel = currentAppStrings.playerTexts.undo,
                        duration = SnackbarDuration.Indefinite,
                    )
                    autoDismissJob.cancel()
                    if (result == SnackbarResult.ActionPerformed) {
                        detailViewModel.undoRemoveTrack(removedTrack, originalIndex) { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    }
                }
            },
        )
    }

    LaunchedEffect(detailState.contextUri, detailState.originalTracks, detailState.isTrackListComplete) {
        val contextUri = detailState.contextUri
        if (contextUri != null && !detailState.isLikedSongs && detailState.originalTracks.isNotEmpty()) {
            playerViewModel.onContextTracksLoaded(
                contextUri = contextUri,
                tracks = detailState.originalTracks,
                isComplete = detailState.isTrackListComplete,
            )
        }
    }

    var showVersions by rememberSaveable(route.playlistId) { mutableStateOf(false) }
    val canShowVersions = playlistVersionRepository != null && detailState.canModifyPlaylist && !detailState.isLikedSongs
    val versionsEntry = remember(route.playlistId, strings) {
        PlaylistMenuEntry(strings.playlistVersionTexts.title, Icons.Rounded.History) { showVersions = true }
    }
    val exportEntry = remember(route.playlistId, strings) {
        PlaylistMenuEntry(strings.playlistTransferTexts.export, Icons.Filled.Upload) { isExportOpen = true }
    }
    val shortcutEntry = rememberPlaylistShortcutEntry(detailState) { message ->
        scope.launch { snackbarHostState.showSnackbar(message) }
    }
    val withoutPlaylist = if (route.isLikedSongs && playlistIndexRepository != null) {
        rememberWithoutPlaylistFilter(detailViewModel, detailState, libraryRepository, playlistIndexRepository)
    } else {
        null
    }
    val care = playlistCare(
        detailState = detailState,
        detailViewModel = detailViewModel,
        libraryRepository = libraryRepository,
        orderSaver = playlistOrderSaver,
        scope = scope,
        snackbarHostState = snackbarHostState,
        onOpenPlaylist = { onNavigatePlaylist(PlaylistDetailRoute(it.id, it.name, it.imageUrl)) },
    )
    val isLocked = care.progress != null
    val pageState = withoutPlaylist?.shownState ?: detailState

    PlaylistDetailScreen(
        uiState = remember(pageState, isLocked) {
            if (isLocked) pageState.copy(canModifyPlaylist = false) else pageState
        },
        currentPlayingTrackUri = playerState.trackUri,
        bottomContentPadding = bottomContentPadding,
        onSelectionBarHeightChange = onSelectionBarHeightChange,
        messageSpace = messageSpace,
        showBackButton = showBackButton,
        playlistIndex = playlistIndexRepository,
        // Gleiche Einträge behalten dieselbe Liste, sonst baut sich die ganze Seite bei jeder Änderung am Player neu auf
        extraMenuEntries = buildList {
            withoutPlaylist?.menuEntry?.let(::add)
            addAll(care.menuEntries)
            if (canShowVersions && !isLocked) add(versionsEntry)
            if (canExport) add(exportEntry)
            if (shortcutEntry != null) add(shortcutEntry)
        }.let { remember(it) { it } },
        listNotice = withoutPlaylist?.notice,
        bottomNotice = care.progress,
        isLocked = isLocked,
        onSelectedTracksAdded = withoutPlaylist?.onTracksAdded,
        onBack = onBack,
        onPlayAll = { shuffle, visibleTracks ->
            val contextUri = detailState.contextUri
            val isUnfiltered = visibleTracks.size == detailState.tracks.size
            val useNativePlaylistContext = !detailState.isLikedSongs &&
                contextUri != null &&
                isUnfiltered &&
                detailState.sortOption == PlaylistSortOption.DEFAULT
            if (useNativePlaylistContext) {
                settingsRepository.recordPlaylistPlayed(detailState.playlistId)
                val sourceTracks = detailState.originalTracks.ifEmpty { visibleTracks }
                playerViewModel.playContext(
                    contextUri = contextUri,
                    index = if (shuffle) null else 0,
                    shuffle = shuffle,
                    tracks = sourceTracks,
                    isCompleteTrackList = detailState.isTrackListComplete,
                )
            } else if (visibleTracks.isNotEmpty()) {
                if (!detailState.isLikedSongs) {
                    settingsRepository.recordPlaylistPlayed(detailState.playlistId)
                }
                val startIdx = if (shuffle) visibleTracks.indices.random() else 0
                playerViewModel.playTracks(visibleTracks, startIndex = startIdx, shuffle = shuffle, isStartChosen = false)
            }
        },
        onPlayTrackAtIndex = { track, index, visibleTracks ->
            val contextUri = detailState.contextUri
            val isUnfiltered = visibleTracks.size == detailState.tracks.size
            val useNativePlaylistContext = !detailState.isLikedSongs &&
                contextUri != null &&
                isUnfiltered &&
                detailState.sortOption == PlaylistSortOption.DEFAULT
            if (useNativePlaylistContext) {
                settingsRepository.recordPlaylistPlayed(detailState.playlistId)
                val sourceTracks = detailState.originalTracks.ifEmpty { visibleTracks }
                val originalIndex = sourceTracks.indexOfFirst { it.id == track.id }.takeIf { it >= 0 } ?: index
                playerViewModel.playContext(
                    contextUri = contextUri,
                    trackUri = track.uri,
                    index = originalIndex,
                    shuffle = false,
                    tracks = sourceTracks,
                    isCompleteTrackList = detailState.isTrackListComplete,
                )
            } else if (visibleTracks.isNotEmpty()) {
                if (!detailState.isLikedSongs) {
                    settingsRepository.recordPlaylistPlayed(detailState.playlistId)
                }
                playerViewModel.playTracks(visibleTracks, startIndex = index, shuffle = false)
            }
        },
        onToggleLike = { track ->
            if (detailState.isLikedSongs && track.id in detailState.likedTrackIds) {
                triggerRemoveTrackWithUndo(track)
            } else {
                detailViewModel.toggleLike(track)
            }
        },
        onSortOptionChange = detailViewModel::setSortOption,
        onRetry = detailViewModel::load,
        onRefresh = {
            detailViewModel.refresh()
            withoutPlaylist?.onRefresh?.invoke()
        },
        onAddToPlaylist = onAddToPlaylist,
        onAddToQueue = { track -> playerViewModel.addToQueue(track.uri, track.name, track) },
        onToggleInLibrary = {
            detailViewModel.togglePlaylistInLibrary { saved ->
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        if (saved) currentAppStrings.playerTexts.addedToLibrary else currentAppStrings.playerTexts.removedFromLibrary,
                    )
                }
            }
        },
        onReAuthenticate = onReAuthenticate,
        onSavePlaylistEdits = { newName, newDescription, newCoverUri, onDone ->
            detailViewModel.savePlaylistEdits(
                name = newName,
                description = newDescription,
                newCoverUri = newCoverUri,
                onSuccess = {
                    onDone()
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(currentAppStrings.playerTexts.playlistUpdated)
                    }
                },
            )
        },
        onClearEditError = detailViewModel::clearEditError,
        libraryRepository = libraryRepository,
        onReorderTrack = { fromIndex, toIndex ->
            detailViewModel.reorderTrack(fromIndex, toIndex) { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        },
        onRemoveDuplicates = { dups ->
            detailViewModel.removeDuplicateTracks(
                duplicates = dups,
                onDone = { count ->
                    scope.launch { snackbarHostState.showSnackbar(currentAppStrings.playerTexts.duplicatesRemovedCount(count)) }
                },
                onError = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
            )
        },
        onRemoveSelectedTracks = { tracksToRemove ->
            val isLikedCollection = detailState.isLikedSongs
            detailViewModel.removeSelectedTracks(
                tracksToRemove = tracksToRemove,
                onDone = { removedEntries ->
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val autoDismissJob = launch {
                            delay(4_500L)
                            snackbarHostState.currentSnackbarData?.dismiss()
                        }
                        val count = removedEntries.size
                        val msg = if (isLikedCollection) {
                            currentAppStrings.playerTexts.removedFromLikedSongs(count)
                        } else {
                            currentAppStrings.playerTexts.songsRemovedCount(count)
                        }
                        val result = snackbarHostState.showSnackbar(
                            message = msg,
                            actionLabel = currentAppStrings.playerTexts.undo,
                            duration = SnackbarDuration.Indefinite,
                        )
                        autoDismissJob.cancel()
                        if (result == SnackbarResult.ActionPerformed) {
                            detailViewModel.undoRemoveTracks(removedEntries) { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        }
                    }
                },
                onError = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
            )
        },
        onDuplicatePlaylist = {
            detailViewModel.duplicateCurrentPlaylist(
                onCreated = { created ->
                    scope.launch { snackbarHostState.showSnackbar(currentAppStrings.playerTexts.createdName.fill("name" to created.name)) }
                    onNavigatePlaylist(
                        PlaylistDetailRoute(
                            playlistId = created.id,
                            initialName = created.name,
                            initialCoverUrl = created.imageUrl,
                        ),
                    )
                },
                onError = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
            )
        },
        onMergeWithPlaylist = { other, createNew, newName, onDone ->
            detailViewModel.mergeWithPlaylist(
                otherPlaylist = other,
                createNewMerged = createNew,
                newName = newName,
                onDone = { created, _ ->
                    onDone()
                    if (created != null) {
                        scope.launch { snackbarHostState.showSnackbar(currentAppStrings.playerTexts.newPlaylistCreated.fill("name" to created.name)) }
                        onNavigatePlaylist(
                            PlaylistDetailRoute(
                                playlistId = created.id,
                                initialName = created.name,
                                initialCoverUrl = created.imageUrl,
                            ),
                        )
                    } else {
                        scope.launch { snackbarHostState.showSnackbar(currentAppStrings.playerTexts.playlistsMerged) }
                    }
                },
                onError = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
            )
        },
        onSharePlaylistCard = {
            scope.launch {
                ShareCardGenerator.sharePlaylistCard(
                    context = context,
                    name = detailState.title,
                    description = detailState.description,
                    ownerName = detailState.ownerName,
                    trackCount = detailState.originalTracks.size,
                    durationText = formatTotalDurationGerman(detailState.totalDurationMs),
                    coverUrl = detailState.coverUrl,
                    spotifyUrl = if (!detailState.isLikedSongs && detailState.playlistId.isNotBlank()) {
                        "https://open.spotify.com/playlist/${detailState.playlistId}"
                    } else null,
                    onResult = { res ->
                        res.onFailure { err ->
                            scope.launch {
                                snackbarHostState.showSnackbar(currentAppStrings.playerTexts.shareCardFailed.fill("error" to err.message))
                            }
                        }
                    },
                )
            }
        },
        onShowMessage = { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        },
        onRemoveFromPlaylist = { track ->
            triggerRemoveTrackWithUndo(track)
        },
    )

    if (showVersions && playlistVersionRepository != null) {
        PlaylistVersionsSheet(
            detailState = detailState,
            repository = playlistVersionRepository,
            onReload = detailViewModel::refresh,
            onFinished = { outcome ->
                showVersions = false
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = outcome.message,
                        duration = if (outcome.isPartial) SnackbarDuration.Long else SnackbarDuration.Short,
                    )
                }
                val created = outcome.createdPlaylist
                if (created != null) {
                    onNavigatePlaylist(PlaylistDetailRoute(created.id, created.name, created.imageUrl))
                } else {
                    detailViewModel.refresh()
                }
            },
            onDismiss = { showVersions = false },
        )
    }
}

/**
 * Adaptive Two-Pane-Ansicht für die Einstellungen auf Foldables & Tablets.
 */
@Composable
internal fun SettingsTwoPaneHost(
    settings: AppSettings,
    settingsRepository: SettingsRepository,
    playerState: PlayerUiState,
    isRemoteConnected: Boolean,
    needsRemoteAuthorization: Boolean,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onReconnectRemote: () -> Unit,
    onAuthorizeRemote: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onLogout: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenWhatsNew: () -> Unit,
    onOpenMusicAlarm: (() -> Unit)?,
    musicAlarmSummary: String,
    onTogglePodcastNotifications: (Boolean) -> Unit,
    onCheckPodcastsNow: (() -> Unit)?,
    onShowMessage: (String) -> Unit,
    onOpenBackup: (() -> Unit)? = null,
    loginState: LoginReminderState = LoginReminderState(),
    onRenewLogin: () -> Unit = {},
) {
    var selectedTargetKey by rememberSaveable { mutableStateOf("design_studio") }

    Row(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight(),
        ) {
            SettingsScreen(
                settings = settings,
                isRemoteConnected = isRemoteConnected,
                needsRemoteAuthorization = needsRemoteAuthorization,
                bottomContentPadding = bottomContentPadding,
                onBack = onBack,
                onOpenDesignStudio = { selectedTargetKey = "design_studio" },
                onOpenCategory = { category -> selectedTargetKey = "cat:${category.id}" },
                onSelectLanguage = settingsRepository::setAppLanguage,
                onOpenBackup = onOpenBackup,
            )
        }

        VerticalDivider(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
        )

        Box(
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight(),
        ) {
            if (selectedTargetKey == "design_studio") {
                DesignStudioScreen(
                    settings = settings,
                    settingsRepository = settingsRepository,
                    playerState = playerState,
                    bottomContentPadding = bottomContentPadding,
                    onBack = onBack,
                    onShowMessage = onShowMessage,
                )
            } else {
                val categoryId = selectedTargetKey.removePrefix("cat:")
                val category = SettingsCategory.fromId(categoryId)
                SettingsCategoryScreen(
                    category = category,
                    settings = settings,
                    settingsRepository = settingsRepository,
                    isRemoteConnected = isRemoteConnected,
                    needsRemoteAuthorization = needsRemoteAuthorization,
                    bottomContentPadding = bottomContentPadding,
                    onBack = onBack,
                    onReconnectRemote = onReconnectRemote,
                    onAuthorizeRemote = onAuthorizeRemote,
                    onOpenDiagnostics = onOpenDiagnostics,
                    onLogout = onLogout,
                    loginState = loginState,
                    onRenewLogin = onRenewLogin,
                    onCheckForUpdates = onCheckForUpdates,
                    onOpenEqualizer = onOpenEqualizer,
                    onOpenWhatsNew = onOpenWhatsNew,
                    onOpenMusicAlarm = onOpenMusicAlarm,
                    musicAlarmSummary = musicAlarmSummary,
                    onTogglePodcastNotifications = onTogglePodcastNotifications,
                    onCheckPodcastsNow = onCheckPodcastsNow,
                )
            }
        }
    }
}
