@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.spotify.expressive.system.PlaylistShortcutTarget
import com.spotify.expressive.data.blocklist.BlockedSongGuard
import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.repository.BlocklistRepository
import com.spotify.expressive.ui.blocklist.BlocklistHost
import com.spotify.expressive.ui.blocklist.LocalBlocklist
import com.spotify.expressive.ui.blocklist.LocalBlocklistActions
import com.spotify.expressive.ui.blocklist.rememberBlocklistViewModel
import com.spotify.expressive.domain.playback.PlaybackRules
import com.spotify.expressive.ui.components.ConfirmDialog
import com.spotify.expressive.ui.components.MessageSpace
import com.spotify.expressive.ui.i18n.errorReason
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.settingsTexts
import com.spotify.expressive.ui.player.PlaybackRulesViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import com.spotify.expressive.data.SpotifyConfig
import com.spotify.expressive.data.audio.EqualizerManager
import com.spotify.expressive.data.backup.BackupRepository
import com.spotify.expressive.data.credits.SongCreditsRepository
import com.spotify.expressive.data.history.ListeningHistoryRepository
import com.spotify.expressive.data.history.SearchHistoryRepository
import com.spotify.expressive.data.lyrics.LyricsTranslationManager
import com.spotify.expressive.data.remote.openOfficialSpotifyApp
import com.spotify.expressive.data.remote.openSpotifyPageInBrowser
import com.spotify.expressive.data.settings.SettingsRepository
import com.spotify.expressive.data.settings.ThemeMode
import com.spotify.expressive.data.update.ChangelogManager
import com.spotify.expressive.data.update.UpdateManager
import com.spotify.expressive.data.update.UpdateState
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.domain.login.LoginReminderState
import com.spotify.expressive.system.LoginReminder
import com.spotify.expressive.domain.link.ShortLinkResolver
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.ProfileType
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.NewReleasesRepository
import com.spotify.expressive.domain.repository.PlaybackAlertAction
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.domain.repository.PlaylistVersionRepository
import com.spotify.expressive.domain.repository.PlaylistOrderSaver
import com.spotify.expressive.system.MusicAlarmConfig
import com.spotify.expressive.system.MusicAlarmManager
import com.spotify.expressive.system.PodcastEpisodeMonitor
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.LocalAdaptiveLayout
import com.spotify.expressive.ui.components.LocalSongCreditsHandler
import com.spotify.expressive.ui.components.LocalSongMenuHandler
import com.spotify.expressive.ui.components.LocalSwipeToQueueHandler
import com.spotify.expressive.ui.components.ShareCardGenerator
import com.spotify.expressive.ui.components.SongMenuHandler
import com.spotify.expressive.ui.components.computeAdaptiveLayout
import com.spotify.expressive.ui.components.formatTotalDurationGerman
import com.spotify.expressive.ui.home.HomeScreen
import com.spotify.expressive.ui.home.HomeViewModel
import com.spotify.expressive.ui.library.AlbumDetailViewModel
import com.spotify.expressive.ui.library.AlbumScreen
import com.spotify.expressive.ui.library.ArtistDiscographyScreen
import com.spotify.expressive.ui.library.ArtistDiscographyViewModel
import com.spotify.expressive.ui.library.FolderPlaybackHost
import com.spotify.expressive.ui.library.FolderPlaybackViewModel
import com.spotify.expressive.ui.library.LibraryScreen
import com.spotify.expressive.ui.library.LibraryViewModel
import com.spotify.expressive.ui.library.PlaylistDetailScreen
import com.spotify.expressive.ui.library.PlaylistDetailViewModel
import com.spotify.expressive.ui.library.PlaylistOrderResultHost
import com.spotify.expressive.ui.library.PlaylistSortOption
import com.spotify.expressive.ui.library.PodcastShowScreen
import com.spotify.expressive.ui.library.PodcastShowViewModel
import com.spotify.expressive.ui.library.ProfileDetailScreen
import com.spotify.expressive.ui.library.ProfileDetailViewModel
import com.spotify.expressive.ui.library.SavedEpisodesScreen
import com.spotify.expressive.ui.library.SavedEpisodesViewModel
import com.spotify.expressive.ui.link.SharedLinkHost
import com.spotify.expressive.ui.link.SharedLinkUiState
import com.spotify.expressive.ui.link.SharedLinkViewModel
import com.spotify.expressive.ui.link.openSharedPage
import com.spotify.expressive.ui.navigation.AlbumDetailRoute
import com.spotify.expressive.ui.navigation.ArtistDiscographyRoute
import com.spotify.expressive.ui.navigation.DesignStudioRoute
import com.spotify.expressive.ui.navigation.HomeRoute
import com.spotify.expressive.ui.navigation.LibraryRoute
import com.spotify.expressive.ui.navigation.PlaylistDetailRoute
import com.spotify.expressive.ui.navigation.PlaylistImportRoute
import com.spotify.expressive.ui.navigation.PodcastShowRoute
import com.spotify.expressive.ui.navigation.ProfileDetailRoute
import com.spotify.expressive.ui.navigation.SavedEpisodesRoute
import com.spotify.expressive.ui.navigation.SearchRoute
import com.spotify.expressive.ui.navigation.SettingsCategoryRoute
import com.spotify.expressive.ui.navigation.SettingsRoute
import com.spotify.expressive.ui.navigation.StatsRoute
import com.spotify.expressive.ui.navigation.TopLevelDestination
import com.spotify.expressive.ui.player.MiniPlayerBar
import com.spotify.expressive.ui.player.NowPlayingScreen
import com.spotify.expressive.ui.player.PlayerViewModel
import com.spotify.expressive.ui.player.SaveQueueHost
import com.spotify.expressive.ui.player.SaveQueueViewModel
import com.spotify.expressive.ui.player.rememberSleepTimerNotificationRequest
import com.spotify.expressive.ui.search.SearchScreen
import com.spotify.expressive.ui.search.SearchViewModel
import com.spotify.expressive.ui.settings.BackupSheet
import com.spotify.expressive.ui.settings.BackupViewModel
import com.spotify.expressive.ui.settings.DesignStudioScreen
import com.spotify.expressive.ui.settings.MusicAlarmSheet
import com.spotify.expressive.ui.settings.SettingsCategory
import com.spotify.expressive.ui.settings.SettingsCategoryScreen
import com.spotify.expressive.ui.settings.SettingsScreen
import com.spotify.expressive.ui.shortcut.rememberPlaylistShortcutOpener
import com.spotify.expressive.ui.song.SongDestination
import com.spotify.expressive.ui.song.SongNavigationHost
import com.spotify.expressive.ui.song.SongNavigationUiState
import com.spotify.expressive.ui.song.SongNavigationViewModel
import com.spotify.expressive.ui.song.SongPlaylistsSheet
import com.spotify.expressive.ui.song.SongPlaylistsViewModel
import com.spotify.expressive.ui.stats.StatsScreen
import com.spotify.expressive.ui.stats.StatsViewModel
import com.spotify.expressive.ui.transfer.PlaylistImportScreen
import com.spotify.expressive.ui.transfer.rememberPlaylistImportViewModel
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Durchgehendes Edge-to-Edge `MainScaffold`:
 * - Hostet `HomeScreen`, `SearchScreen`, `LibraryScreen` und `PlaylistDetailScreen`
 * - Am unteren Rand schwebt die kombinierte Expressive-Leiste aus glasartigem/dynamisch gefärbtem
 *   [MiniPlayerBar] und der darunterliegenden [HorizontalFloatingToolbar] für den Wechsel zwischen
 *   **Home**, **Suche** und **Bibliothek**.
 */
@Composable
fun MainScaffold(
    playerViewModel: PlayerViewModel,
    libraryRepository: LibraryRepository,
    settingsRepository: SettingsRepository,
    onOpenDiagnostics: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    onReAuthenticate: () -> Unit = onLogout,
    searchHistoryRepository: SearchHistoryRepository? = null,
    updateManager: UpdateManager? = null,
    equalizerManager: EqualizerManager? = null,
    changelogManager: ChangelogManager? = null,
    songCreditsRepository: SongCreditsRepository? = null,
    lyricsTranslationManager: LyricsTranslationManager? = null,
    listeningHistoryRepository: ListeningHistoryRepository? = null,
    playlistIndexRepository: PlaylistIndexRepository? = null,
    playlistVersionRepository: PlaylistVersionRepository? = null,
    playlistOrderSaver: PlaylistOrderSaver? = null,
    musicAlarmManager: MusicAlarmManager? = null,
    podcastEpisodeMonitor: PodcastEpisodeMonitor? = null,
    backupRepository: BackupRepository? = null,
    newReleasesRepository: NewReleasesRepository? = null,
    loginReminder: LoginReminder? = null,
    blocklistRepository: BlocklistRepository? = null,
    blockedSongGuard: BlockedSongGuard? = null,
    pendingLaunchActionFlow: StateFlow<PendingAppLaunchAction?>? = null,
    onConsumeLaunchAction: () -> PendingAppLaunchAction? = { null },
    shortLinkResolver: ShortLinkResolver? = null,
    playbackRules: PlaybackRules? = null,
    onPreviewThemeCover: (String?) -> Unit = {},
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val loginState = loginReminder?.state?.collectAsStateWithLifecycle()?.value ?: LoginReminderState()

    val playerState by playerViewModel.playerState.collectAsStateWithLifecycle()
    val isCurrentTrackLiked by playerViewModel.isCurrentTrackLiked.collectAsStateWithLifecycle()
    val isCurrentEpisodeSaved by playerViewModel.isCurrentEpisodeSaved.collectAsStateWithLifecycle()
    var showLogoutConfirm by remember { mutableStateOf(false) }
    if (showLogoutConfirm) {
        ConfirmDialog(
            title = LocalAppStrings.current.settingsTexts.logoutConfirmTitle,
            message = LocalAppStrings.current.settingsTexts.logoutConfirmMessage,
            confirmLabel = LocalAppStrings.current.logout,
            onConfirm = onLogout,
            onDismiss = { showLogoutConfirm = false },
        )
    }
    val sleepTimerSecondsLeft by playerViewModel.sleepTimerSecondsLeft.collectAsStateWithLifecycle()
    val sleepTimerState by playerViewModel.sleepTimerState.collectAsStateWithLifecycle()
    val isRemoteConnected by playerViewModel.isRemoteConnected.collectAsStateWithLifecycle()
    val isRemoteConnecting by playerViewModel.isRemoteConnecting.collectAsStateWithLifecycle()
    val needsRemoteAuthorization by playerViewModel.needsRemoteAuthorization.collectAsStateWithLifecycle()
    val devices by playerViewModel.devices.collectAsStateWithLifecycle()
    val deviceSwitch by playerViewModel.deviceSwitch.collectAsStateWithLifecycle()
    val queueState by playerViewModel.queueState.collectAsStateWithLifecycle()
    val nextTrackCoverUrl by playerViewModel.nextTrackCoverUrl.collectAsStateWithLifecycle()
    val upcomingCoverUrls by playerViewModel.upcomingCoverUrls.collectAsStateWithLifecycle()
    val previousTrackCoverUrl by playerViewModel.previousTrackCoverUrl.collectAsStateWithLifecycle()
    val isQueueLoading by playerViewModel.isQueueLoading.collectAsStateWithLifecycle()
    val remoteVolumeOverlay by playerViewModel.remoteVolumeOverlay.collectAsStateWithLifecycle()
    val lyricsState by playerViewModel.lyricsState.collectAsStateWithLifecycle()
    val appSettings by settingsRepository.settings.collectAsStateWithLifecycle()
    val updateState by updateManager?.updateState?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(UpdateState.Idle) }
    val hasAvailableUpdate by updateManager?.hasAvailableUpdate?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(false) }
    val changelogState by changelogManager?.state?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(com.spotify.expressive.data.update.ChangelogUiState()) }

    LaunchedEffect(changelogManager) {
        changelogManager?.checkVersionOnStartup()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val hostActivity = remember(context) { context.findActivity() }
    val requestSleepTimerNotification = rememberSleepTimerNotificationRequest()
    val handleAuthorizeAppRemote: () -> Unit = {
        val currentActivity = hostActivity ?: context.findActivity()
        if (currentActivity != null) {
            playerViewModel.authorizeAppRemote(currentActivity)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(currentAppStrings.playerTexts.remoteNeedsWindow)
            }
        }
    }
    val handleReconnectAppRemote: () -> Unit = {
        playerViewModel.reconnectAppRemote(hostActivity ?: context.findActivity())
    }
    val handleSwitchToThisPhone: () -> Unit = {
        playerViewModel.switchToThisPhone(hostActivity ?: context.findActivity())
    }
    val handleOpenOfficialSpotify: () -> Unit = {
        playerViewModel.markSpotifyAppLaunchedForWake()
        openOfficialSpotifyApp(context) {
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(currentAppStrings.playerTexts.spotifyNotInstalled)
            }
        }
    }
    var isNowPlayingExpanded by rememberSaveable { mutableStateOf(false) }
    var nowPlayingOpenCount by remember { mutableIntStateOf(0) }
    val nowPlayingBackProgress = remember { Animatable(0f) }
    val tabBackProgress = remember { Animatable(0f) }
    var tabBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val nowPlayingBgDepth by animateFloatAsState(
        targetValue = if (isNowPlayingExpanded) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "nowPlayingBgDepth",
    )
    LaunchedEffect(nowPlayingOpenCount) {
        if (nowPlayingOpenCount > 0) {
            nowPlayingBackProgress.snapTo(0f)
        }
    }
    var isDeskModeActive by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    var showEqualizerSheet by rememberSaveable { mutableStateOf(false) }
    var showMusicAlarmSheet by rememberSaveable { mutableStateOf(false) }
    var showBackupSheet by rememberSaveable { mutableStateOf(false) }
    var trackToAddToPlaylist by remember { mutableStateOf<Track?>(null) }
    var trackForCredits by remember { mutableStateOf<Track?>(null) }

    val alarmConfig by musicAlarmManager?.config?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(MusicAlarmConfig()) }
    val isAlarmPlaying by musicAlarmManager?.isAlarmPlaying?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(false) }

    val sharedLinkViewModel: SharedLinkViewModel = viewModel(
        factory = SharedLinkViewModel.factory(libraryRepository, shortLinkResolver),
    )
    val sharedLink by sharedLinkViewModel.uiState.collectAsStateWithLifecycle()
    var sharedSearchText by remember { mutableStateOf<String?>(null) }

    val songNavigationViewModel: SongNavigationViewModel = viewModel(
        factory = SongNavigationViewModel.factory(libraryRepository),
    )
    val songNavigation by songNavigationViewModel.uiState.collectAsStateWithLifecycle()
    val songPlaylistsViewModel: SongPlaylistsViewModel? = playlistIndexRepository?.let { index ->
        viewModel(factory = SongPlaylistsViewModel.factory(index))
    }
    val folderPlaybackViewModel: FolderPlaybackViewModel = viewModel(
        factory = FolderPlaybackViewModel.factory(libraryRepository, playerViewModel),
    )
    val saveQueueViewModel: SaveQueueViewModel = viewModel(factory = SaveQueueViewModel.factory(libraryRepository))
    val saveQueue by saveQueueViewModel.uiState.collectAsStateWithLifecycle()
    val playlistImportViewModel = rememberPlaylistImportViewModel(libraryRepository)
    val blocklistViewModel = rememberBlocklistViewModel(blocklistRepository, libraryRepository, blockedSongGuard)
    val blocklistUi = blocklistViewModel?.uiState?.collectAsStateWithLifecycle()?.value

    /** Nichts darf eine geöffnete Seite verdecken. Ein geteilter Link kann jederzeit kommen, also auch über jedem Sheet. */
    val closeEverythingAbovePages: () -> Unit = {
        isNowPlayingExpanded = false
        isDeskModeActive = false
        showQueueSheet = false
        showEqualizerSheet = false
        showMusicAlarmSheet = false
        showBackupSheet = false
        trackToAddToPlaylist = null
        trackForCredits = null
        songNavigationViewModel.dismiss()
        songPlaylistsViewModel?.dismiss()
        sharedLinkViewModel.dismiss()
        saveQueueViewModel.dismiss()
        blocklistViewModel?.dismiss()
    }

    // App-Shortcuts & Podcast-Benachrichtigungs-Deep-Links ausführen
    val pendingAction by pendingLaunchActionFlow?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<PendingAppLaunchAction?>(null) }
    var shortcutJob by remember { mutableStateOf<Job?>(null) }
    // Das Abholen leert pendingAction und bricht damit den Effekt ab. Was erst lädt, braucht deshalb einen eigenen Ablauf.
    val playFromShortcut: (suspend () -> Unit) -> Unit = { play ->
        shortcutJob?.cancel()
        shortcutJob = scope.launch { play() }
    }
    LaunchedEffect(pendingAction) {
        if (pendingAction == null) return@LaunchedEffect
        val action = onConsumeLaunchAction() ?: return@LaunchedEffect
        when (action) {
            PendingAppLaunchAction.ShuffleLikedSongs -> playFromShortcut {
                val liked = libraryRepository.likedTracks(offset = 0, limit = 50).getOrNull()?.items.orEmpty()
                if (liked.isNotEmpty()) {
                    val isStarted = playerViewModel.playTracks(liked, startIndex = liked.indices.random(), shuffle = true)
                    if (isStarted) snackbarHostState.showSnackbar(currentAppStrings.playerTexts.shufflingLiked)
                } else {
                    navController.navigate(
                        PlaylistDetailRoute(
                            playlistId = PlaylistDetailRoute.LIKED_SONGS_ID,
                            initialName = currentAppStrings.likedSongs,
                        ),
                    )
                }
            }
            PendingAppLaunchAction.PlayLastPlaylist -> playFromShortcut {
                val lastId = settingsRepository.lastPlayedPlaylistId()
                val playlist = if (lastId != null) {
                    // Zum Abspielen genügt die ID, der Name ist nur für den Hinweis nötig
                    playerViewModel.playContext(contextUri = "spotify:playlist:$lastId")
                    libraryRepository.playlist(lastId).getOrNull()
                } else {
                    libraryRepository.playlists(offset = 0, limit = 1).getOrNull()?.items?.firstOrNull()
                        ?.also { playerViewModel.playContext(contextUri = it.uri) }
                }
                if (playlist != null) {
                    snackbarHostState.showSnackbar(currentAppStrings.playerTexts.playingName.fill("name" to playlist.name))
                }
            }
            is PendingAppLaunchAction.OpenPlaylist -> {
                closeEverythingAbovePages()
                if (!navController.isShowing<PlaylistDetailRoute> { it.playlistId == action.playlistId }) {
                    val known = libraryRepository.knownPlaylists.value?.firstOrNull { it.id == action.playlistId }
                    navController.navigate(
                        PlaylistDetailRoute(
                            playlistId = action.playlistId,
                            initialName = known?.name.orEmpty(),
                            initialCoverUrl = known?.imageUrl,
                        ),
                    )
                }
                if (action.play) {
                    playFromShortcut {
                        settingsRepository.recordPlaylistPlayed(action.playlistId)
                        playerViewModel.playContext(contextUri = "spotify:playlist:${action.playlistId}")
                    }
                }
            }
            is PendingAppLaunchAction.OpenPodcastEpisode -> {
                if (action.showId.isNotBlank()) {
                    navController.navigate(
                        PodcastShowRoute(
                            showId = action.showId,
                            initialName = action.showName,
                        ),
                    )
                }
            }
            is PendingAppLaunchAction.OpenSharedText -> sharedLinkViewModel.open(action.text)
            is PendingAppLaunchAction.OpenAlbum -> {
                // Offene Ebenen würden die Albumseite verdecken
                closeEverythingAbovePages()
                if (!navController.isShowing<AlbumDetailRoute> { it.albumId == action.albumId }) {
                    navController.navigate(
                        AlbumDetailRoute(
                            albumId = action.albumId,
                            initialName = action.name,
                            initialArtist = action.artist,
                            initialCoverUrl = action.coverUrl,
                        ),
                    )
                }
            }
        }
    }

    val rulesViewModel: PlaybackRulesViewModel? = playbackRules?.let { viewModel(factory = PlaybackRulesViewModel.factory(it)) }
    val rulesState = rulesViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(rulesViewModel) {
        rulesViewModel?.messages?.collectLatest { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(playerViewModel) {
        playerViewModel.snackbarMessages.collectLatest { alert ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = alert.message,
                actionLabel = alert.actionLabel,
                duration = if (alert.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                when (alert.action) {
                    PlaybackAlertAction.OPEN_SPOTIFY_APP -> handleOpenOfficialSpotify()
                    PlaybackAlertAction.OPEN_CONNECT_HUB -> {
                        isNowPlayingExpanded = true
                        playerViewModel.refreshDevices()
                    }
                    null -> Unit
                }
            }
        }
    }

    var lastTopLevelTab by rememberSaveable { mutableStateOf(TopLevelDestination.HOME) }
    val detectedTab = when {
        currentDestination?.hasRoute<SearchRoute>() == true -> TopLevelDestination.SEARCH
        currentDestination?.hasRoute<StatsRoute>() == true -> TopLevelDestination.STATS
        currentDestination?.hasRoute<LibraryRoute>() == true -> TopLevelDestination.LIBRARY
        currentDestination?.hasRoute<HomeRoute>() == true -> TopLevelDestination.HOME
        else -> null
    }
    LaunchedEffect(detectedTab) {
        if (detectedTab != null) {
            lastTopLevelTab = detectedTab
        }
    }
    val activeTab = detectedTab ?: lastTopLevelTab

    // Jede Route außerhalb der 4 Haupt-Tabs ist eine Sub-Route (Detail-Ansichten, Einstellungen, Kategorien)
    val isOnSubRoute = currentDestination != null && !currentDestination.isTopLevelTabRoute()

    val songPlaylists = songPlaylistsViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    val songMenuHandler = remember(songNavigationViewModel, songPlaylistsViewModel, blocklistViewModel) {
        SongMenuHandler(
            onOpenArtist = songNavigationViewModel::openArtist,
            onOpenAlbum = songNavigationViewModel::openAlbum,
            onFindInPlaylists = songPlaylistsViewModel?.let { it::show },
            onToggleBlocked = blocklistViewModel?.let { it::toggleSong },
        )
    }

    val hasAnyModalOpen = showQueueSheet ||
        saveQueue.isOpen ||
        showEqualizerSheet ||
        showMusicAlarmSheet ||
        showBackupSheet ||
        changelogState.shouldShowWhatsNew ||
        trackToAddToPlaylist != null ||
        trackForCredits != null ||
        songNavigation != SongNavigationUiState.Idle ||
        songPlaylists?.track != null ||
        blocklistUi?.isSheetOpen == true ||
        sharedLink != SharedLinkUiState.Idle ||
        updateState !is UpdateState.Idle

    val openSongDestination: (SongDestination) -> Unit = { destination ->
        closeEverythingAbovePages()
        when (destination) {
            is SongDestination.Artist -> if (!navController.isShowing<ProfileDetailRoute> { it.profileId == destination.id }) {
                navController.navigate(
                    ProfileDetailRoute(
                        profileId = destination.id,
                        profileType = ProfileType.ARTIST.name,
                        initialName = destination.name,
                    ),
                )
            }
            is SongDestination.Album -> if (!navController.isShowing<AlbumDetailRoute> { it.albumId == destination.id }) {
                navController.navigate(
                    AlbumDetailRoute(
                        albumId = destination.id,
                        initialName = destination.name,
                        initialArtist = destination.artist,
                        initialCoverUrl = destination.coverUrl,
                    ),
                )
            }
        }
    }

    val openArtistRef: (PlayerArtistRef) -> Unit = { artistRef ->
        val directId = artistRef.id.ifBlank { SpotifyConfig.idFromUri(artistRef.uri).orEmpty() }
        if (directId.isNotBlank()) {
            navController.navigate(
                ProfileDetailRoute(
                    profileId = directId,
                    profileType = ProfileType.ARTIST.name,
                    initialName = artistRef.name,
                ),
            )
        } else {
            scope.launch {
                val trackId = playerState.trackId ?: SpotifyConfig.idFromUri(playerState.trackUri)
                val fromTrack = trackId?.let { id ->
                    libraryRepository.trackDetail(id).getOrNull()?.second?.let { refs ->
                        refs.firstOrNull { it.name.equals(artistRef.name, ignoreCase = true) }
                            ?: refs.firstOrNull()
                    }
                }
                val resolvedId = fromTrack?.id?.takeIf { it.isNotBlank() }
                    ?: SpotifyConfig.idFromUri(fromTrack?.uri)?.takeIf { it.isNotBlank() }
                if (resolvedId != null) {
                    navController.navigate(
                        ProfileDetailRoute(
                            profileId = resolvedId,
                            profileType = ProfileType.ARTIST.name,
                            initialName = fromTrack?.name?.ifBlank { artistRef.name } ?: artistRef.name,
                        ),
                    )
                } else {
                    val searchArtist = libraryRepository.search(artistRef.name).getOrNull()?.artists?.let { artists ->
                        artists.firstOrNull { it.name.equals(artistRef.name, ignoreCase = true) }
                            ?: artists.firstOrNull()
                    }
                    if (searchArtist != null) {
                        navController.navigate(
                            ProfileDetailRoute(
                                profileId = searchArtist.id,
                                profileType = ProfileType.ARTIST.name,
                                initialName = searchArtist.name,
                                initialSubtitle = searchArtist.subtitle,
                                initialImageUrl = searchArtist.imageUrl,
                            ),
                        )
                    } else {
                        snackbarHostState.showSnackbar(currentAppStrings.playerTexts.artistOpenFailed)
                    }
                }
            }
        }
    }

    val openCurrentAlbumOrShow: () -> Unit = {
        isNowPlayingExpanded = false
        if (playerState.isPodcastEpisode) {
            val showId = playerState.podcastShowId
            if (!showId.isNullOrBlank()) {
                navController.navigate(
                    PodcastShowRoute(
                        showId = showId,
                        initialName = playerState.podcastShowName ?: playerState.artist,
                        initialCoverUrl = playerState.coverUrl,
                    ),
                )
            } else {
                val query = (playerState.podcastShowName ?: playerState.artist).ifBlank { playerState.title }
                scope.launch {
                    val show = libraryRepository.search(query).getOrNull()?.shows?.firstOrNull()
                    if (show != null) {
                        navController.navigate(
                            PodcastShowRoute(
                                showId = show.id,
                                initialName = show.name,
                                initialCoverUrl = show.imageUrl,
                            ),
                        )
                    } else {
                        snackbarHostState.showSnackbar(currentAppStrings.playerTexts.showOpenFailed)
                    }
                }
            }
        } else {
            val directAlbumId = SpotifyConfig.idFromUri(playerState.albumUri)
            if (!directAlbumId.isNullOrBlank()) {
                navController.navigate(
                    AlbumDetailRoute(
                        albumId = directAlbumId,
                        initialName = playerState.album.ifBlank { playerState.title },
                        initialArtist = playerState.artist,
                        initialCoverUrl = playerState.coverUrl,
                    ),
                )
            } else {
                scope.launch {
                    val trackId = playerState.trackId ?: SpotifyConfig.idFromUri(playerState.trackUri)
                    val trackFromApi = trackId?.let { libraryRepository.trackDetail(it).getOrNull()?.first }
                    val apiAlbumId = SpotifyConfig.idFromUri(trackFromApi?.albumUri)
                    if (!apiAlbumId.isNullOrBlank()) {
                        navController.navigate(
                            AlbumDetailRoute(
                                albumId = apiAlbumId,
                                initialName = trackFromApi?.albumName?.ifBlank { playerState.album } ?: playerState.album,
                                initialArtist = trackFromApi?.artistLine?.ifBlank { playerState.artist } ?: playerState.artist,
                                initialCoverUrl = trackFromApi?.imageUrl ?: playerState.coverUrl,
                            ),
                        )
                    } else {
                        val query = listOf(playerState.album.ifBlank { playerState.title }, playerState.artist)
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                        val matchedAlbum = libraryRepository.search(query).getOrNull()?.albums?.firstOrNull()
                        if (matchedAlbum != null) {
                            navController.navigate(
                                AlbumDetailRoute(
                                    albumId = matchedAlbum.id,
                                    initialName = matchedAlbum.name,
                                    initialArtist = matchedAlbum.artistLine,
                                    initialCoverUrl = matchedAlbum.imageUrl,
                                ),
                            )
                        } else {
                            snackbarHostState.showSnackbar(currentAppStrings.playerTexts.albumOpenFailed)
                        }
                    }
                }
            }
        }
    }

    val motion = MaterialTheme.motionScheme
    val adaptiveLayout = computeAdaptiveLayout(LocalConfiguration.current.screenWidthDp)

    // Genug Platz am unteren Rand lassen, damit Scroll-Listen nicht hinter Mini-Player + FloatingToolbar verschwinden
    val bottomOverlayClearance = if (adaptiveLayout.useNavigationRail) {
        if (playerState.hasTrack) 98.dp else 24.dp
    } else {
        if (playerState.hasTrack) 168.dp else 96.dp
    }
    val snackbarBottomPadding = if (adaptiveLayout.useNavigationRail) {
        if (playerState.hasTrack) 86.dp else 12.dp
    } else {
        if (playerState.hasTrack) 150.dp else 72.dp
    }
    var selectionBarHeight by remember { mutableStateOf(0.dp) }
    val messageSpace = remember { MessageSpace() }
    SideEffect { messageSpace.bottom = snackbarBottomPadding }

    val playEpisodeAndRecord: (com.spotify.expressive.domain.model.PodcastEpisode) -> Unit = { episode ->
        settingsRepository.recordPodcastProgress(
            id = episode.id,
            uri = episode.uri,
            name = episode.name,
            showId = episode.showId,
            showName = episode.showName,
            imageUrl = episode.imageUrl,
            durationMs = episode.durationMs,
            resumePositionMs = episode.resumePositionMs.coerceAtLeast(1_000L),
            fullyPlayed = false,
        )
        playerViewModel.playEpisode(episode)
    }
    // Ist die Folge schon geladen, pausiert bzw. setzt der Button fort, statt sie neu zu starten
    val playOrToggleEpisode: (com.spotify.expressive.domain.model.PodcastEpisode) -> Unit = { episode ->
        if (episode.uri.isNotBlank() && episode.uri == playerState.trackUri) {
            playerViewModel.togglePlayPause()
        } else {
            playEpisodeAndRecord(episode)
        }
    }

    CompositionLocalProvider(
        LocalAdaptiveLayout provides adaptiveLayout,
        LocalSwipeToQueueHandler provides { req ->
            playerViewModel.addToQueue(req.uri, req.title)
        },
        LocalSongCreditsHandler provides if (songCreditsRepository != null) {
            { track -> trackForCredits = track }
        } else null,
        LocalSongMenuHandler provides songMenuHandler,
        LocalBlocklist provides (blocklistUi?.blocklist ?: Blocklist.EMPTY),
        LocalBlocklistActions provides blocklistViewModel?.actions,
    ) {
    Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) { innerPadding ->
        // Wir ignorieren top/bottom aus innerPadding absichtlich, da jeder Screen Edge-to-Edge mit eigenen Insets arbeitet
        val _unused = innerPadding

        val isPureOled = appSettings.themeMode == ThemeMode.OLED_BLACK
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // 120Hz Tiefen-Parallaxe hinter dem Vollbild-Player: reagiert live auf Predictive Back
                    val depth = (nowPlayingBgDepth * (1f - nowPlayingBackProgress.value)).coerceIn(0f, 1f)
                    if (depth > 0.001f) {
                        val bgScale = 1f - 0.045f * depth
                        scaleX = bgScale
                        scaleY = bgScale
                        alpha = 1f - 0.14f * depth
                        shape = RoundedCornerShape((24f * depth).dp)
                        clip = true
                    }
                }
                .then(
                    if (isPureOled) {
                        Modifier.background(Color.Black)
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.56f),
                                    MaterialTheme.colorScheme.background,
                                    MaterialTheme.colorScheme.background,
                                ),
                            ),
                        )
                    },
                ),
        ) {
            // App-weiter konfigurierbarer Ambient-Blur aus dem aktuellen Album-Cover (im Pure OLED Modus deaktiviert für echtes #000000)
            if (!isPureOled && appSettings.appBlurEnabled && appSettings.ambientBackgroundBlurDp > 0 && !playerState.coverUrl.isNullOrBlank()) {
                ArtworkImage(
                    imageUrl = playerState.coverUrl,
                    contentDescription = null,
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.25f
                            scaleY = 1.25f
                            alpha = 0.24f
                        }
                        .blur(appSettings.ambientBackgroundBlurDp.dp),
                )
            }
            Row(modifier = Modifier.fillMaxSize()) {
            if (adaptiveLayout.useNavigationRail) {
                ExpressiveNavigationRail(
                    activeDestination = activeTab,
                    glassBlurEnabled = appSettings.appBlurEnabled && appSettings.bottomBarGlassBlurDp > 0,
                    onSelectDestination = { destination ->
                        isNowPlayingExpanded = false
                        lastTopLevelTab = destination
                        navController.popBackStack<DesignStudioRoute>(inclusive = true)
                        navController.popBackStack<SettingsCategoryRoute>(inclusive = true)
                        navController.popBackStack<SettingsRoute>(inclusive = true)
                        navController.popBackStack<PlaylistDetailRoute>(inclusive = true)
                        navController.popBackStack<ProfileDetailRoute>(inclusive = true)
                        navController.popBackStack<AlbumDetailRoute>(inclusive = true)
                        navController.popBackStack<ArtistDiscographyRoute>(inclusive = true)
                        navController.popBackStack<PodcastShowRoute>(inclusive = true)
                        navController.popBackStack<SavedEpisodesRoute>(inclusive = true)
                        navController.popBackStack<PlaylistImportRoute>(inclusive = true)
                        navController.navigate(destination.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = false
                            }
                            launchSingleTop = true
                            restoreState = false
                        }
                    },
                    onOpenSettings = { navController.navigate(SettingsRoute) },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(start = 12.dp, top = 16.dp, bottom = 16.dp),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
            ) {
            NavHost(
                navController = navController,
                startDestination = HomeRoute,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // 120Hz Zero-Recomposition Predictive Back für Haupt-Tabs (Suche/Bibliothek/Statistiken -> Home)
                        val p = tabBackProgress.value
                        if (p > 0.001f) {
                            val scale = 1f - 0.085f * p
                            scaleX = scale
                            scaleY = scale
                            val dir = if (tabBackEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                            translationX = dir * 32.dp.toPx() * p
                            alpha = (1f - 0.18f * p).coerceIn(0f, 1f)
                            shape = RoundedCornerShape((28f * p).dp)
                            clip = true
                        }
                    },
                enterTransition = {
                    val isTabSwitch = initialState.destination.isTopLevelTabRoute() &&
                        targetState.destination.isTopLevelTabRoute()
                    if (isTabSwitch) {
                        fadeIn(animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)) +
                            scaleIn(
                                animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
                                initialScale = 0.96f,
                            )
                    } else {
                        slideInHorizontally(
                            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                            initialOffsetX = { fullWidth -> (fullWidth * 0.14f).toInt() },
                        ) + scaleIn(
                            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                            initialScale = 0.96f,
                        ) + fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
                    }
                },
                exitTransition = {
                    val isTabSwitch = initialState.destination.isTopLevelTabRoute() &&
                        targetState.destination.isTopLevelTabRoute()
                    if (isTabSwitch) {
                        fadeOut(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)) +
                            scaleOut(
                                animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
                                targetScale = 0.98f,
                            )
                    } else {
                        slideOutHorizontally(
                            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                            targetOffsetX = { fullWidth -> -(fullWidth * 0.06f).toInt() },
                        ) + scaleOut(
                            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                            targetScale = 0.96f,
                        ) + fadeOut(
                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                            targetAlpha = 0.78f,
                        )
                    }
                },
                popEnterTransition = {
                    slideInHorizontally(
                        animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth -> -(fullWidth * 0.08f).toInt() },
                    ) + scaleIn(
                        animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
                        initialScale = 0.95f,
                    ) + fadeIn(
                        animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
                        initialAlpha = 0.65f,
                    )
                },
                popExitTransition = {
                    slideOutHorizontally(
                        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> (fullWidth * 0.22f).toInt() },
                    ) + scaleOut(
                        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
                        targetScale = 0.91f,
                    ) + fadeOut(animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing))
                },
                // Android 17 / Navigation Compose 2.10 Predictive Back:
                // Explizit gesetzt (statt DefaultNavTransitions scaleOut(0.7f)), richtungsabhängig nach Wischkante & knackig schnell!
                predictivePopEnterTransition = { swipeEdge ->
                    val fromRightEdge = swipeEdge == BackEventCompat.EDGE_RIGHT
                    slideInHorizontally(
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth ->
                            val shift = (fullWidth * 0.08f).toInt()
                            if (fromRightEdge) shift else -shift
                        },
                    ) + scaleIn(
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                        initialScale = 0.95f,
                    ) + fadeIn(
                        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                        initialAlpha = 0.65f,
                    )
                },
                predictivePopExitTransition = { swipeEdge ->
                    val fromRightEdge = swipeEdge == BackEventCompat.EDGE_RIGHT
                    slideOutHorizontally(
                        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth ->
                            val shift = (fullWidth * 0.24f).toInt()
                            if (fromRightEdge) -shift else shift
                        },
                    ) + scaleOut(
                        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
                        targetScale = 0.90f,
                        transformOrigin = TransformOrigin(if (fromRightEdge) 0.18f else 0.82f, 0.5f),
                    ) + fadeOut(animationSpec = tween(durationMillis = 155, easing = FastOutSlowInEasing))
                },
            ) {
                composable<HomeRoute> {
                    val homeViewModel: HomeViewModel = viewModel(
                        factory = HomeViewModel.factory(libraryRepository, settingsRepository, newReleasesRepository),
                    )
                    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()

                    HomeScreen(
                        uiState = homeState,
                        currentPlayingTrackUri = playerState.trackUri,
                        isPlaying = !playerState.isPaused,
                        bottomContentPadding = bottomOverlayClearance,
                        onPlayTrack = { track, queue ->
                            val startIndex = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                            playerViewModel.playTracks(queue, startIndex)
                        },
                        onShuffleRecent = { songs ->
                            playerViewModel.playTracks(songs, startIndex = songs.indices.random(), shuffle = true)
                        },
                        onToggleLike = homeViewModel::toggleLike,
                        onOpenPlaylist = { playlist ->
                            navController.navigate(
                                PlaylistDetailRoute(
                                    playlistId = playlist.id,
                                    initialName = playlist.name,
                                    initialCoverUrl = playlist.imageUrl,
                                ),
                            )
                        },
                        onPlayPlaylist = { playlist ->
                            settingsRepository.recordPlaylistPlayed(playlist.id)
                            playerViewModel.playContext(contextUri = playlist.uri)
                        },
                        onOpenLikedSongs = {
                            navController.navigate(
                                PlaylistDetailRoute(
                                    playlistId = PlaylistDetailRoute.LIKED_SONGS_ID,
                                    initialName = currentAppStrings.likedSongs,
                                ),
                            )
                        },
                        onOpenSettings = {
                            navController.navigate(SettingsRoute)
                        },
                        onRefresh = { homeViewModel.refresh(isUserRefresh = true) },
                        onOpenDiagnostics = onOpenDiagnostics,
                        onLogout = { showLogoutConfirm = true },
                        loginReminder = loginState,
                        onRenewLogin = onReAuthenticate,
                        onDismissLoginReminder = { loginReminder?.dismiss() },
                        onAddToPlaylist = { trackToAddToPlaylist = it },
                        onPlayEpisode = playOrToggleEpisode,
                        onOpenShow = { show ->
                            navController.navigate(
                                PodcastShowRoute(
                                    showId = show.id,
                                    initialName = show.name,
                                    initialCoverUrl = show.imageUrl,
                                )
                            )
                        },
                        onSelectFilterTab = homeViewModel::setSelectedTab,
                        onToggleSaveEpisode = homeViewModel::toggleSaveEpisode,
                        onSeekToMs = playerViewModel::seekToMs,
                        onToggleFollowShow = homeViewModel::toggleFollowShow,
                        onCheckForUpdates = { updateManager?.openAvailableUpdateOrCheck() },
                        isUpdateAvailable = hasAvailableUpdate,
                        needsRemoteAuthorization = needsRemoteAuthorization && !isRemoteConnected,
                        isRemoteConnecting = isRemoteConnecting,
                        onAuthorizeRemote = handleAuthorizeAppRemote,
                        onOpenOfficialSpotify = handleOpenOfficialSpotify,
                        onAddToQueue = { track -> playerViewModel.addToQueue(track.uri, track.name, track) },
                        onPlaySmartMix = { mix, shuffle ->
                            if (mix.tracks.isNotEmpty()) {
                                val startIdx = if (shuffle) mix.tracks.indices.random() else 0
                                playerViewModel.playTracks(mix.tracks, startIndex = startIdx, shuffle = shuffle, isStartChosen = false)
                            }
                        },
                        onPlaySmartMixTrack = { mix, _, index ->
                            playerViewModel.playTracks(mix.tracks, startIndex = index, shuffle = false)
                        },
                        onSaveSmartMixAsPlaylist = { mix, onDone ->
                            homeViewModel.saveSmartMixAsPlaylist(
                                mix = mix,
                                onSaved = { created ->
                                    onDone()
                                    scope.launch {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        snackbarHostState.showSnackbar(currentAppStrings.playerTexts.savedAsSpotifyPlaylist.fill("name" to created.name))
                                    }
                                },
                                onError = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                },
                            )
                        },
                        onPlayPodcastQueue = { episodes ->
                            if (episodes.isNotEmpty()) {
                                playEpisodeAndRecord(episodes.first())
                                episodes.drop(1).forEach { ep ->
                                    playerViewModel.addToQueue(ep.uri, ep.name)
                                }
                                scope.launch {
                                    snackbarHostState.showSnackbar(currentAppStrings.playerTexts.continueQueueStarted.fill("count" to episodes.size))
                                }
                            }
                        },
                        onRemovePodcastFromQueue = { ep ->
                            settingsRepository.removePodcastProgress(ep.uri)
                        },
                        onMoveSection = homeViewModel::moveSection,
                        onResetSectionOrder = homeViewModel::resetSectionOrder,
                        onOpenAlbum = { album ->
                            navController.navigate(
                                AlbumDetailRoute(
                                    albumId = album.id,
                                    initialName = album.name,
                                    initialArtist = album.artistLine,
                                    initialCoverUrl = album.imageUrl,
                                ),
                            )
                        },
                    )
                }

                composable<SearchRoute> {
                    val searchViewModel: SearchViewModel = viewModel(
                        factory = SearchViewModel.factory(libraryRepository, searchHistoryRepository),
                    )
                    val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()
                    val searchHistory by searchViewModel.searchHistory.collectAsStateWithLifecycle()
                    LaunchedEffect(sharedSearchText) {
                        val text = sharedSearchText
                        // Eine gerade ausgeblendete ältere Suche darf den Text nicht übernehmen
                        if (text != null && navController.currentBackStackEntry?.id == it.id) {
                            sharedSearchText = null
                            searchViewModel.onQueryChange(text)
                        }
                    }

                    SearchScreen(
                        uiState = searchState,
                        searchHistory = searchHistory,
                        currentPlayingTrackUri = playerState.trackUri,
                        isPlaying = !playerState.isPaused,
                        bottomContentPadding = bottomOverlayClearance,
                        onQueryChange = searchViewModel::onQueryChange,
                        onClearQuery = searchViewModel::clearQuery,
                        onSelectHistoryQuery = { query -> searchViewModel.onQueryChange(query) },
                        onRemoveHistoryQuery = searchViewModel::removeHistoryQuery,
                        onClearHistory = searchViewModel::clearHistory,
                        onRefresh = searchViewModel::refresh,
                        onPlayTrack = { track, tracks ->
                            val idx = tracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                            playerViewModel.playTracks(tracks, idx)
                        },
                        onToggleLike = searchViewModel::toggleLike,
                        onOpenArtist = { artist ->
                            navController.navigate(
                                ProfileDetailRoute(
                                    profileId = artist.id,
                                    profileType = artist.type.name,
                                    initialName = artist.name,
                                    initialSubtitle = artist.subtitle,
                                    initialImageUrl = artist.imageUrl,
                                ),
                            )
                        },
                        onPlayAlbum = { album ->
                            playerViewModel.playContext(contextUri = album.uri)
                        },
                        onPlayPlaylist = { playlist ->
                            settingsRepository.recordPlaylistPlayed(playlist.id)
                            playerViewModel.playContext(contextUri = playlist.uri)
                        },
                        onOpenPlaylist = { playlist ->
                            navController.navigate(
                                PlaylistDetailRoute(
                                    playlistId = playlist.id,
                                    initialName = playlist.name,
                                    initialCoverUrl = playlist.imageUrl,
                                ),
                            )
                        },
                        onAddToPlaylist = { trackToAddToPlaylist = it },
                        onPlayEpisode = playOrToggleEpisode,
                        onOpenPodcastShow = { show ->
                            navController.navigate(
                                PodcastShowRoute(
                                    showId = show.id,
                                    initialName = show.name,
                                    initialCoverUrl = show.imageUrl,
                                )
                            )
                        },
                        onSeekToMs = playerViewModel::seekToMs,
                        onToggleSaveEpisode = searchViewModel::toggleSaveEpisode,
                        onSelectFilter = searchViewModel::setFilter,
                        onToggleLibraryOnly = searchViewModel::toggleLibraryOnlyMode,
                        onSelectYears = searchViewModel::setYears,
                        onSelectGenre = searchViewModel::setGenre,
                        onLoadMore = searchViewModel::loadMore,
                        onRetryLoadMore = searchViewModel::retryLoadMore,
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                    )
                }

                composable<LibraryRoute> {
                    val libraryViewModel: LibraryViewModel = viewModel(
                        factory = LibraryViewModel.factory(
                            libraryRepository = libraryRepository,
                            settingsRepository = settingsRepository,
                            listeningHistoryRepository = listeningHistoryRepository,
                        ),
                    )
                    val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
                    val folderPlayback by folderPlaybackViewModel.uiState.collectAsStateWithLifecycle()
                    val openShortcutSheet = rememberPlaylistShortcutOpener(
                        key = "library",
                        onMessage = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
                    )
                    var tabletPlaylistId by rememberSaveable { mutableStateOf(PlaylistDetailRoute.LIKED_SONGS_ID) }
                    var tabletPlaylistName by rememberSaveable { mutableStateOf(currentAppStrings.likedSongs) }
                    var tabletPlaylistCover by rememberSaveable { mutableStateOf<String?>(null) }

                    val libraryContent: @Composable (Modifier, Int, String?) -> Unit = { paneMod, cols, activeSelId ->
                        LibraryScreen(
                            uiState = libraryState,
                            bottomContentPadding = bottomOverlayClearance,
                            gridColumns = cols,
                            selectedDetailId = activeSelId,
                            onOpenLikedSongs = {
                                if (adaptiveLayout.useTwoPaneDetail) {
                                    tabletPlaylistId = PlaylistDetailRoute.LIKED_SONGS_ID
                                    tabletPlaylistName = currentAppStrings.likedSongs
                                    tabletPlaylistCover = null
                                } else {
                                    navController.navigate(
                                        PlaylistDetailRoute(
                                            playlistId = PlaylistDetailRoute.LIKED_SONGS_ID,
                                            initialName = currentAppStrings.likedSongs,
                                        ),
                                    )
                                }
                            },
                            onPlayLikedSongs = { tracks, shuffle ->
                                val startIdx = if (shuffle && tracks.isNotEmpty()) tracks.indices.random() else 0
                                playerViewModel.playTracks(tracks, startIndex = startIdx, shuffle = shuffle, isStartChosen = false)
                            },
                            onOpenPlaylist = { playlist ->
                                if (adaptiveLayout.useTwoPaneDetail) {
                                    tabletPlaylistId = playlist.id
                                    tabletPlaylistName = playlist.name
                                    tabletPlaylistCover = playlist.imageUrl
                                } else {
                                    navController.navigate(
                                        PlaylistDetailRoute(
                                            playlistId = playlist.id,
                                            initialName = playlist.name,
                                            initialCoverUrl = playlist.imageUrl,
                                        ),
                                    )
                                }
                            },
                            onPlayPlaylist = { playlist ->
                                settingsRepository.recordPlaylistPlayed(playlist.id)
                                playerViewModel.playContext(contextUri = playlist.uri)
                            },
                            onOpenProfile = { profile ->
                                navController.navigate(
                                    ProfileDetailRoute(
                                        profileId = profile.id,
                                        profileType = profile.type.name,
                                        initialName = profile.name,
                                        initialSubtitle = profile.subtitle,
                                        initialImageUrl = profile.imageUrl,
                                    ),
                                )
                            },
                            onSortOptionChange = libraryViewModel::setSortOption,
                            onRefresh = { libraryViewModel.refresh(isUserRefresh = true) },
                            onMoveSection = libraryViewModel::moveSection,
                            onResetSectionOrder = libraryViewModel::resetSectionOrder,
                            onOpenSavedEpisodes = {
                                navController.navigate(SavedEpisodesRoute)
                            },
                            onSelectFilterTab = libraryViewModel::setSelectedTab,
                            onOpenPodcastShow = { show ->
                                navController.navigate(
                                    PodcastShowRoute(
                                        showId = show.id,
                                        initialName = show.name,
                                        initialCoverUrl = show.imageUrl,
                                    ),
                                )
                            },
                            onPlayEpisode = playOrToggleEpisode,
                            onSeekToMs = playerViewModel::seekToMs,
                            onToggleSaveEpisode = libraryViewModel::toggleSaveEpisode,
                            onCreatePlaylist = { name, description, isPublic, onDone ->
                                libraryViewModel.createPlaylist(
                                    name = name,
                                    description = description,
                                    isPublic = isPublic,
                                    onCreated = { created ->
                                        onDone()
                                        scope.launch {
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            snackbarHostState.showSnackbar(currentAppStrings.playerTexts.playlistCreated)
                                        }
                                        if (adaptiveLayout.useTwoPaneDetail) {
                                            tabletPlaylistId = created.id
                                            tabletPlaylistName = created.name
                                            tabletPlaylistCover = created.imageUrl
                                        } else {
                                            navController.navigate(
                                                PlaylistDetailRoute(
                                                    playlistId = created.id,
                                                    initialName = created.name,
                                                    initialCoverUrl = created.imageUrl,
                                                ),
                                            )
                                        }
                                    },
                                )
                            },
                            onClearCreatePlaylistError = libraryViewModel::clearCreatePlaylistError,
                            onReAuthenticate = onReAuthenticate,
                            onImportPlaylist = { navController.navigate(PlaylistImportRoute) { launchSingleTop = true } },
                            onAddToHomeScreen = openShortcutSheet?.let { open ->
                                { playlist -> open(PlaylistShortcutTarget(playlist.id, playlist.name, playlist.imageUrl)) }
                            },
                            onToggleViewMode = libraryViewModel::toggleViewMode,
                            onSearchQueryChange = libraryViewModel::setSearchQuery,
                            onTogglePinPlaylist = libraryViewModel::togglePinPlaylist,
                            onOpenFolder = libraryViewModel::openFolder,
                            onCreateFolder = libraryViewModel::createFolder,
                            onRenameFolder = libraryViewModel::renameFolder,
                            onDeleteFolder = libraryViewModel::deleteFolder,
                            onAssignPlaylistToFolder = libraryViewModel::assignPlaylistToFolder,
                            onTogglePlaylistInFolder = libraryViewModel::togglePlaylistInFolder,
                            onOpenAlbum = { album ->
                                navController.navigate(
                                    AlbumDetailRoute(
                                        albumId = album.id,
                                        initialName = album.name,
                                        initialArtist = album.artistLine,
                                        initialCoverUrl = album.imageUrl,
                                    ),
                                )
                            },
                            onPlayAlbum = { album -> playerViewModel.playContext(contextUri = album.uri) },
                            folderPlayback = folderPlayback,
                            onPlayFolder = folderPlaybackViewModel::toggle,
                            modifier = paneMod,
                        )
                    }

                    if (adaptiveLayout.useTwoPaneDetail) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            libraryContent(Modifier.weight(0.44f), 2, tabletPlaylistId)
                            VerticalDivider(
                                modifier = Modifier.width(1.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                            )
                            Box(modifier = Modifier.weight(0.56f).fillMaxSize()) {
                                PlaylistDetailRouteContent(
                                    route = PlaylistDetailRoute(
                                        playlistId = tabletPlaylistId,
                                        initialName = tabletPlaylistName,
                                        initialCoverUrl = tabletPlaylistCover,
                                    ),
                                    libraryRepository = libraryRepository,
                                    settingsRepository = settingsRepository,
                                    playerViewModel = playerViewModel,
                                    playerState = playerState,
                                    bottomContentPadding = bottomOverlayClearance,
                                    onSelectionBarHeightChange = { selectionBarHeight = it },
                                    messageSpace = messageSpace,
                                    context = context,
                                    scope = scope,
                                    snackbarHostState = snackbarHostState,
                                    showBackButton = false,
                                    onBack = {},
                                    onNavigatePlaylist = { r ->
                                        tabletPlaylistId = r.playlistId
                                        tabletPlaylistName = r.initialName
                                        tabletPlaylistCover = r.initialCoverUrl
                                    },
                                    onAddToPlaylist = { trackToAddToPlaylist = it },
                                    onReAuthenticate = onReAuthenticate,
                                    listeningHistoryRepository = listeningHistoryRepository,
                                    playlistIndexRepository = playlistIndexRepository,
                                    playlistVersionRepository = playlistVersionRepository,
                                    playlistOrderSaver = playlistOrderSaver,
                                )
                            }
                        }
                    } else {
                        libraryContent(Modifier.fillMaxSize(), adaptiveLayout.libraryGridColumns, null)
                    }
                }

                composable<ProfileDetailRoute> { entry ->
                    val route = entry.toRoute<ProfileDetailRoute>()
                    val profileViewModel: ProfileDetailViewModel = viewModel(
                        key = "profile_detail_${route.profileType}_${route.profileId}",
                        factory = ProfileDetailViewModel.factory(route, libraryRepository),
                    )
                    val profileState by profileViewModel.uiState.collectAsStateWithLifecycle()

                    ProfileDetailScreen(
                        uiState = profileState,
                        currentPlayingTrackUri = playerState.trackUri,
                        bottomContentPadding = bottomOverlayClearance,
                        onBack = { navController.popBackStack() },
                        onToggleFollow = profileViewModel::toggleFollow,
                        onPlayAll = { shuffle ->
                            if (profileState.topTracks.isNotEmpty()) {
                                val startIdx = if (shuffle) profileState.topTracks.indices.random() else 0
                                playerViewModel.playTracks(
                                    tracks = profileState.topTracks,
                                    startIndex = startIdx,
                                    shuffle = shuffle,
                                    isStartChosen = false,
                                )
                            } else if (profileState.playlists.isNotEmpty()) {
                                playerViewModel.playContext(
                                    contextUri = profileState.playlists.first().uri,
                                    shuffle = shuffle,
                                )
                            } else if (profileState.uri.startsWith("spotify:artist:")) {
                                playerViewModel.playContext(contextUri = profileState.uri, shuffle = shuffle)
                            }
                        },
                        onPlayTrackAtIndex = { _, index ->
                            playerViewModel.playTracks(profileState.topTracks, startIndex = index, shuffle = false)
                        },
                        onPlayCustomTracks = { tracks, index ->
                            playerViewModel.playTracks(tracks, startIndex = index, shuffle = false)
                        },
                        onPlayLikedTracks = { tracks ->
                            playerViewModel.playTracks(tracks, startIndex = 0, isStartChosen = false)
                        },
                        onToggleLike = profileViewModel::toggleLike,
                        onOpenPlaylist = { playlist ->
                            navController.navigate(
                                PlaylistDetailRoute(
                                    playlistId = playlist.id,
                                    initialName = playlist.name,
                                    initialCoverUrl = playlist.imageUrl,
                                ),
                            )
                        },
                        onPlayPlaylist = { playlist ->
                            settingsRepository.recordPlaylistPlayed(playlist.id)
                            playerViewModel.playContext(contextUri = playlist.uri)
                        },
                        onPlayAlbum = { album ->
                            playerViewModel.playContext(contextUri = album.uri)
                        },
                        onOpenAlbum = { album ->
                            navController.navigate(
                                AlbumDetailRoute(
                                    albumId = album.id,
                                    initialName = album.name,
                                    initialArtist = album.artistLine,
                                    initialCoverUrl = album.imageUrl,
                                ),
                            )
                        },
                        onOpenDiscography = {
                            navController.navigate(
                                ArtistDiscographyRoute(
                                    artistId = profileState.profileId,
                                    artistName = profileState.name,
                                    artistImageUrl = profileState.imageUrl,
                                ),
                            )
                        },
                        onOpenProfile = { relatedProfile ->
                            navController.navigate(
                                ProfileDetailRoute(
                                    profileId = relatedProfile.id,
                                    profileType = relatedProfile.type.name,
                                    initialName = relatedProfile.name,
                                    initialSubtitle = relatedProfile.subtitle,
                                    initialImageUrl = relatedProfile.imageUrl,
                                ),
                            )
                        },
                        onRetry = profileViewModel::load,
                        onAddToPlaylist = { trackToAddToPlaylist = it },
                    )
                }

                composable<AlbumDetailRoute> { entry ->
                    val route = entry.toRoute<AlbumDetailRoute>()
                    val albumViewModel: AlbumDetailViewModel = viewModel(
                        key = "album_detail_${route.albumId}",
                        factory = AlbumDetailViewModel.factory(route, libraryRepository),
                    )
                    val albumState by albumViewModel.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(albumState.saveError) {
                        albumState.saveError?.let { message ->
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(message)
                            }
                            albumViewModel.onSaveErrorShown()
                        }
                    }

                    AlbumScreen(
                        uiState = albumState,
                        currentPlayingTrackUri = playerState.trackUri,
                        bottomContentPadding = bottomOverlayClearance,
                        onBack = { navController.popBackStack() },
                        onPlayAll = { shuffle ->
                            val albumUri = albumState.album?.uri
                            val tracks = albumState.tracks
                            if (albumUri != null) {
                                playerViewModel.playContext(
                                    contextUri = albumUri,
                                    index = if (shuffle) null else 0,
                                    shuffle = shuffle,
                                    tracks = tracks,
                                    isCompleteTrackList = tracks.size >= (albumState.album?.totalTracks ?: 0),
                                )
                            } else if (tracks.isNotEmpty()) {
                                val startIdx = if (shuffle) tracks.indices.random() else 0
                                playerViewModel.playTracks(tracks, startIndex = startIdx, shuffle = shuffle, isStartChosen = false)
                            }
                        },
                        onPlayTrackAtIndex = { track, index ->
                            val albumUri = albumState.album?.uri
                            val tracks = albumState.tracks
                            if (albumUri != null && tracks.isNotEmpty()) {
                                playerViewModel.playContext(
                                    contextUri = albumUri,
                                    trackUri = track.uri,
                                    index = index,
                                    shuffle = false,
                                    tracks = tracks,
                                    isCompleteTrackList = tracks.size >= (albumState.album?.totalTracks ?: 0),
                                )
                            } else if (tracks.isNotEmpty()) {
                                playerViewModel.playTracks(tracks, startIndex = index, shuffle = false)
                            }
                        },
                        onToggleLike = albumViewModel::toggleLike,
                        onOpenArtist = { artistRef -> openArtistRef(artistRef) },
                        onAddToPlaylist = { trackToAddToPlaylist = it },
                        onRefresh = albumViewModel::refresh,
                        onRetry = albumViewModel::load,
                        onToggleSaved = albumViewModel::toggleSaved,
                    )
                }

                composable<ArtistDiscographyRoute> { entry ->
                    val route = entry.toRoute<ArtistDiscographyRoute>()
                    val discographyViewModel: ArtistDiscographyViewModel = viewModel(
                        key = "artist_discography_${route.artistId}",
                        factory = ArtistDiscographyViewModel.factory(route, libraryRepository),
                    )
                    val discographyState by discographyViewModel.uiState.collectAsStateWithLifecycle()

                    ArtistDiscographyScreen(
                        uiState = discographyState,
                        bottomContentPadding = bottomOverlayClearance,
                        onBack = { navController.popBackStack() },
                        onSelectFilter = discographyViewModel::selectFilter,
                        onOpenAlbum = { album ->
                            navController.navigate(
                                AlbumDetailRoute(
                                    albumId = album.id,
                                    initialName = album.name,
                                    initialArtist = album.artistLine,
                                    initialCoverUrl = album.imageUrl,
                                ),
                            )
                        },
                        onPlayAlbum = { album ->
                            playerViewModel.playContext(contextUri = album.uri)
                        },
                        onRefresh = discographyViewModel::refresh,
                    )
                }

                composable<SettingsRoute> {
                    if (adaptiveLayout.useTwoPaneDetail) {
                        SettingsTwoPaneHost(
                            settings = appSettings,
                            settingsRepository = settingsRepository,
                            playerState = playerState,
                            isRemoteConnected = isRemoteConnected,
                            needsRemoteAuthorization = needsRemoteAuthorization,
                            bottomContentPadding = bottomOverlayClearance,
                            onBack = { navController.popBackStack() },
                            onReconnectRemote = handleReconnectAppRemote,
                            onAuthorizeRemote = handleAuthorizeAppRemote,
                            onOpenDiagnostics = onOpenDiagnostics,
                            onLogout = { showLogoutConfirm = true },
                            loginState = loginState,
                            onRenewLogin = onReAuthenticate,
                            onCheckForUpdates = { updateManager?.checkForUpdates(silent = false) },
                            onOpenEqualizer = { showEqualizerSheet = true },
                            onOpenWhatsNew = { changelogManager?.openWhatsNewManually() },
                            onOpenMusicAlarm = if (musicAlarmManager != null) {
                                { showMusicAlarmSheet = true }
                            } else null,
                            musicAlarmSummary = if (alarmConfig.enabled) {
                                String.format(Locale.US, "%02d:%02d", alarmConfig.hour, alarmConfig.minute)
                            } else {
                                LocalAppStrings.current.playerTexts.alarmOff
                            },
                            onTogglePodcastNotifications = { enabled ->
                                podcastEpisodeMonitor?.syncBackgroundSchedule(enabled)
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (enabled) currentAppStrings.playerTexts.podcastNotificationsOn
                                        else currentAppStrings.playerTexts.podcastNotificationsOff,
                                    )
                                }
                            },
                            onCheckPodcastsNow = if (podcastEpisodeMonitor != null) {
                                {
                                    scope.launch {
                                        podcastEpisodeMonitor.checkForNewEpisodes(postNotifications = true)
                                            .onSuccess { newEps ->
                                                val msg = if (newEps.isEmpty()) currentAppStrings.playerTexts.noNewEpisodes
                                                else currentAppStrings.playerTexts.newEpisodesFound(newEps.size)
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                            .onFailure { err ->
                                                snackbarHostState.showSnackbar(currentAppStrings.playerTexts.checkFailed.fill("error" to currentAppStrings.errorReason(err)))
                                            }
                                    }
                                }
                            } else null,
                            onShowMessage = { msg ->
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(msg)
                                }
                            },
                            onOpenBackup = if (backupRepository != null) {
                                { showBackupSheet = true }
                            } else null,
                        )
                    } else {
                        SettingsScreen(
                            settings = appSettings,
                            isRemoteConnected = isRemoteConnected,
                            needsRemoteAuthorization = needsRemoteAuthorization,
                            bottomContentPadding = bottomOverlayClearance,
                            onBack = { navController.popBackStack() },
                            onOpenDesignStudio = { navController.navigate(DesignStudioRoute) },
                            onOpenCategory = { category ->
                                navController.navigate(SettingsCategoryRoute(category.id))
                            },
                            onSelectLanguage = settingsRepository::setAppLanguage,
                            onOpenBackup = if (backupRepository != null) {
                                { showBackupSheet = true }
                            } else null,
                        )
                    }
                }

                composable<SettingsCategoryRoute> { entry ->
                    val route = entry.toRoute<SettingsCategoryRoute>()
                    val category = SettingsCategory.fromId(route.categoryId)
                    SettingsCategoryScreen(
                        category = category,
                        settings = appSettings,
                        settingsRepository = settingsRepository,
                        isRemoteConnected = isRemoteConnected,
                        needsRemoteAuthorization = needsRemoteAuthorization,
                        bottomContentPadding = bottomOverlayClearance,
                        onBack = { navController.popBackStack() },
                        onReconnectRemote = handleReconnectAppRemote,
                        onAuthorizeRemote = handleAuthorizeAppRemote,
                        onOpenDiagnostics = onOpenDiagnostics,
                        onLogout = { showLogoutConfirm = true },
                        loginState = loginState,
                        onRenewLogin = onReAuthenticate,
                        onCheckForUpdates = { updateManager?.checkForUpdates(silent = false) },
                        onOpenEqualizer = { showEqualizerSheet = true },
                        onOpenWhatsNew = { changelogManager?.openWhatsNewManually() },
                        onOpenMusicAlarm = if (musicAlarmManager != null) {
                            { showMusicAlarmSheet = true }
                        } else null,
                        musicAlarmSummary = if (alarmConfig.enabled) {
                            String.format(Locale.US, "%02d:%02d", alarmConfig.hour, alarmConfig.minute)
                        } else {
                            LocalAppStrings.current.playerTexts.alarmOff
                        },
                        onTogglePodcastNotifications = { enabled ->
                            podcastEpisodeMonitor?.syncBackgroundSchedule(enabled)
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (enabled) currentAppStrings.playerTexts.podcastNotificationsOn
                                    else currentAppStrings.playerTexts.podcastNotificationsOff,
                                )
                            }
                        },
                        onCheckPodcastsNow = if (podcastEpisodeMonitor != null) {
                            {
                                scope.launch {
                                    podcastEpisodeMonitor.checkForNewEpisodes(postNotifications = true)
                                        .onSuccess { newEps ->
                                            val msg = if (newEps.isEmpty()) currentAppStrings.playerTexts.noNewEpisodes
                                            else currentAppStrings.playerTexts.newEpisodesFound(newEps.size)
                                            snackbarHostState.showSnackbar(msg)
                                        }
                                        .onFailure { err ->
                                            snackbarHostState.showSnackbar(currentAppStrings.playerTexts.checkFailed.fill("error" to currentAppStrings.errorReason(err)))
                                        }
                                }
                            }
                        } else null,
                    )
                }

                composable<DesignStudioRoute> {
                    DesignStudioScreen(
                        settings = appSettings,
                        settingsRepository = settingsRepository,
                        playerState = playerState,
                        bottomContentPadding = bottomOverlayClearance,
                        onBack = { navController.popBackStack() },
                        onShowMessage = { msg ->
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(msg)
                            }
                        },
                    )
                }

                composable<StatsRoute> {
                    val statsViewModel: StatsViewModel = viewModel(
                        factory = StatsViewModel.factory(libraryRepository, listeningHistoryRepository),
                    )
                    val statsState by statsViewModel.uiState.collectAsStateWithLifecycle()

                    StatsScreen(
                        uiState = statsState,
                        currentPlayingTrackUri = playerState.trackUri,
                        onSelectTimeRange = statsViewModel::selectTimeRange,
                        onSelectRankingTab = statsViewModel::selectRankingTab,
                        onRefresh = statsViewModel::refresh,
                        onPlayTrack = { _, tracks, idx ->
                            playerViewModel.playTracks(tracks, startIndex = idx, shuffle = false)
                        },
                        onPlayAllTopTracks = { tracks ->
                            playerViewModel.playTracks(tracks, startIndex = 0, shuffle = false, isStartChosen = false)
                        },
                        onOpenArtist = { artist ->
                            navController.navigate(
                                ProfileDetailRoute(
                                    profileId = artist.id,
                                    profileType = artist.type.name,
                                    initialName = artist.name,
                                    initialSubtitle = artist.subtitle,
                                    initialImageUrl = artist.imageUrl,
                                ),
                            )
                        },
                        onAddToPlaylist = { trackToAddToPlaylist = it },
                        onShareWeeklyRecap = { recap, coverUrl ->
                            scope.launch {
                                ShareCardGenerator.shareWeeklyRecapCard(
                                    context = context,
                                    recap = recap,
                                    topTrackCoverUrl = coverUrl,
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
                        bottomContentPadding = PaddingValues(bottom = bottomOverlayClearance),
                    )
                }

                composable<PlaylistDetailRoute> { entry ->
                    val route = entry.toRoute<PlaylistDetailRoute>()
                    PlaylistDetailRouteContent(
                        route = route,
                        libraryRepository = libraryRepository,
                        settingsRepository = settingsRepository,
                        playerViewModel = playerViewModel,
                        playerState = playerState,
                        bottomContentPadding = bottomOverlayClearance,
                        onSelectionBarHeightChange = { selectionBarHeight = it },
                        messageSpace = messageSpace,
                        context = context,
                        scope = scope,
                        snackbarHostState = snackbarHostState,
                        showBackButton = true,
                        onBack = { navController.popBackStack() },
                        onNavigatePlaylist = { r -> navController.navigate(r) },
                        onAddToPlaylist = { trackToAddToPlaylist = it },
                        onReAuthenticate = onReAuthenticate,
                        listeningHistoryRepository = listeningHistoryRepository,
                        playlistIndexRepository = playlistIndexRepository,
                        playlistVersionRepository = playlistVersionRepository,
                        playlistOrderSaver = playlistOrderSaver,
                    )
                }

                composable<PodcastShowRoute> { entry ->
                    val route = entry.toRoute<PodcastShowRoute>()
                    val showViewModel: PodcastShowViewModel = viewModel(
                        key = "podcast_show_${route.showId}",
                        factory = PodcastShowViewModel.factory(route, libraryRepository),
                    )
                    val showState by showViewModel.uiState.collectAsStateWithLifecycle()

                    PodcastShowScreen(
                        uiState = showState,
                        currentPlayingEpisodeUri = playerState.trackUri,
                        isPlaying = !playerState.isPaused,
                        bottomContentPadding = bottomOverlayClearance,
                        onBack = { navController.popBackStack() },
                        onPlayEpisode = playOrToggleEpisode,
                        onToggleFollow = showViewModel::toggleFollow,
                        onToggleSaveEpisode = showViewModel::toggleSaveEpisode,
                        onSortOptionChange = showViewModel::setSortOption,
                        onRetry = showViewModel::load,
                        onSeekToMs = playerViewModel::seekToMs,
                        onShowMessage = { msg ->
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(msg)
                            }
                        },
                        showRule = rulesState?.shows?.get(route.showId),
                        onSaveShowRule = rulesViewModel?.let { rules -> { rule -> rules.saveShow(route.showId, rule) } },
                    )
                }

                composable<SavedEpisodesRoute> {
                    val savedEpisodesViewModel: SavedEpisodesViewModel = viewModel(
                        factory = SavedEpisodesViewModel.factory(libraryRepository),
                    )
                    val savedEpisodesState by savedEpisodesViewModel.uiState.collectAsStateWithLifecycle()

                    SavedEpisodesScreen(
                        uiState = savedEpisodesState,
                        currentPlayingTrackUri = playerState.trackUri,
                        isPlaying = !playerState.isPaused,
                        bottomContentPadding = bottomOverlayClearance,
                        onBack = { navController.popBackStack() },
                        onPlayEpisode = playOrToggleEpisode,
                        onPlayAll = { shuffle ->
                            if (savedEpisodesState.episodes.isNotEmpty()) {
                                val target = if (shuffle) savedEpisodesState.episodes.random() else savedEpisodesState.episodes.first()
                                playerViewModel.playEpisode(target)
                            }
                        },
                        onToggleSaveEpisode = savedEpisodesViewModel::toggleSaveEpisode,
                        onOpenShow = { show ->
                            navController.navigate(
                                PodcastShowRoute(
                                    showId = show.id,
                                    initialName = show.name,
                                    initialCoverUrl = show.imageUrl,
                                )
                            )
                        },
                        onSeekToMs = playerViewModel::seekToMs,
                        onRetry = savedEpisodesViewModel::load,
                    )
                }

                composable<PlaylistImportRoute> {
                    PlaylistImportScreen(
                        viewModel = playlistImportViewModel,
                        bottomContentPadding = bottomOverlayClearance,
                        onBack = { navController.popBackStack() },
                        onImported = { playlist, message ->
                            navController.navigate(
                                PlaylistDetailRoute(
                                    playlistId = playlist.id,
                                    initialName = playlist.name,
                                    initialCoverUrl = playlist.imageUrl,
                                ),
                            ) {
                                popUpTo<PlaylistImportRoute> { inclusive = true }
                            }
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                        onReAuthenticate = onReAuthenticate,
                    )
                }
            }

            // Strikte Rücksprung-Hierarchie Stufe 5 (NACH NavHost registriert, damit deterministisch):
            // Auf Haupt-Tabs abseits von Home (Suche, Bibliothek, Statistiken) folgt die Karte 1:1 dem Finger
            // und wechselt beim Loslassen federnd zurück auf Home; auf Home ist KEIN BackHandler aktiv (Android 17 Predictive Back).
            PredictiveBackHandler(
                enabled = !isDeskModeActive &&
                    !isNowPlayingExpanded &&
                    !hasAnyModalOpen &&
                    !isOnSubRoute &&
                    activeTab != TopLevelDestination.HOME,
            ) { progress ->
                try {
                    progress.collect { backEvent ->
                        tabBackEdge = backEvent.swipeEdge
                        tabBackProgress.snapTo(backEvent.progress)
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                    lastTopLevelTab = TopLevelDestination.HOME
                    navController.navigate(HomeRoute) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            inclusive = false
                            saveState = false
                        }
                        launchSingleTop = true
                        restoreState = false
                    }
                    scope.launch {
                        tabBackProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.86f,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                } catch (_: CancellationException) {
                    tabBackProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.76f,
                            stiffness = 580f,
                        ),
                    )
                }
            }

            // Schwebende Expressive-Leiste am unteren Bildschirmrand (Mini-Player + optional FloatingToolbar auf Compact)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(if (adaptiveLayout.useNavigationRail) Modifier.widthIn(max = 560.dp) else Modifier)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AnimatedVisibility(
                    visible = playerState.hasTrack && !isNowPlayingExpanded,
                    enter = slideInVertically(
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        initialOffsetY = { it },
                    ) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = slideOutVertically(
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        targetOffsetY = { it },
                    ) + fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                ) {
                    MiniPlayerBar(
                        playerState = playerState,
                        livePositionMsFlow = playerViewModel.livePositionMs,
                        isLiked = if (playerState.isPodcastEpisode) isCurrentEpisodeSaved else isCurrentTrackLiked,
                        onExpand = {
                            scope.launch { nowPlayingBackProgress.snapTo(0f) }
                            nowPlayingOpenCount++
                            isNowPlayingExpanded = true
                        },
                        onTogglePlayPause = playerViewModel::togglePlayPause,
                        onToggleLike = if (playerState.isPodcastEpisode) {
                            playerViewModel::toggleCurrentEpisodeSaved
                        } else {
                            playerViewModel::toggleCurrentTrackLike
                        },
                        onSkipNext = playerViewModel::skipNext,
                        onSkipPrevious = playerViewModel::skipPrevious,
                        onOpenQueue = { showQueueSheet = true },
                    )
                }

                if (!adaptiveLayout.useNavigationRail) {
                ExpressiveBottomFloatingToolbar(
                    activeDestination = activeTab,
                    glassBlurEnabled = appSettings.appBlurEnabled && appSettings.bottomBarGlassBlurDp > 0,
                    onSelectDestination = { destination ->
                        isNowPlayingExpanded = false
                        lastTopLevelTab = destination
                        navController.popBackStack<DesignStudioRoute>(inclusive = true)
                        navController.popBackStack<SettingsCategoryRoute>(inclusive = true)
                        navController.popBackStack<SettingsRoute>(inclusive = true)
                        navController.popBackStack<PlaylistDetailRoute>(inclusive = true)
                        navController.popBackStack<ProfileDetailRoute>(inclusive = true)
                        navController.popBackStack<AlbumDetailRoute>(inclusive = true)
                        navController.popBackStack<ArtistDiscographyRoute>(inclusive = true)
                        navController.popBackStack<PodcastShowRoute>(inclusive = true)
                        navController.popBackStack<SavedEpisodesRoute>(inclusive = true)
                        navController.popBackStack<PlaylistImportRoute>(inclusive = true)
                        navController.navigate(destination.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = false
                            }
                            launchSingleTop = true
                            restoreState = false
                        }
                    },
                )
                }
            }
            }
            }
        }
    }

    AnimatedVisibility(
        visible = isNowPlayingExpanded,
        enter = slideInVertically(
            animationSpec = motion.defaultSpatialSpec(),
            initialOffsetY = { (it * 0.92f).toInt() },
        ) + scaleIn(
            animationSpec = motion.defaultSpatialSpec(),
            initialScale = 0.94f,
            transformOrigin = TransformOrigin(0.5f, 0.85f),
        ) + fadeIn(motion.fastEffectsSpec()),
        exit = slideOutVertically(
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            targetOffsetY = { (it * 0.88f).toInt() },
        ) + scaleOut(
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            targetScale = 0.88f,
            transformOrigin = TransformOrigin(0.5f, 0.85f),
        ) + fadeOut(tween(durationMillis = 210, easing = FastOutSlowInEasing)),
    ) {
        key(nowPlayingOpenCount) {
            NowPlayingScreen(
            playerState = playerState,
            rulesState = rulesState,
            rulesActions = rulesViewModel,
            livePositionMsFlow = playerViewModel.livePositionMs,
            isLiked = isCurrentTrackLiked,
            isRemoteConnected = isRemoteConnected,
            devices = devices,
            lyricsState = lyricsState,
            onDismiss = { isNowPlayingExpanded = false },
            onTogglePlayPause = playerViewModel::togglePlayPause,
            onSkipNext = playerViewModel::skipNext,
            onSkipPrevious = playerViewModel::skipPrevious,
            onSeekToFraction = playerViewModel::seekToFraction,
            onSeekToMs = playerViewModel::seekToMs,
            onToggleShuffle = playerViewModel::toggleShuffle,
            onCycleRepeat = playerViewModel::cycleRepeatMode,
            onToggleLike = playerViewModel::toggleCurrentTrackLike,
            onOpenDevices = playerViewModel::refreshDevices,
            onSelectDevice = playerViewModel::transferToDevice,
            onReconnectRemote = handleReconnectAppRemote,
            onRetryLyrics = playerViewModel::loadLyricsForCurrentTrack,
            onAdjustLyricsOffset = settingsRepository::adjustLyricsOffsetMs,
            onResetLyricsOffset = { settingsRepository.setLyricsOffsetMs(0L) },
            onAddToPlaylist = { trackToAddToPlaylist = it },
            isEpisodeSaved = isCurrentEpisodeSaved,
            sleepTimerSecondsLeft = sleepTimerSecondsLeft,
            sleepTimerState = sleepTimerState,
            needsRemoteAuthorization = needsRemoteAuthorization,
            nextQueueCoverUrl = nextTrackCoverUrl,
            upcomingCoverUrls = upcomingCoverUrls,
            previousTrackCoverUrl = previousTrackCoverUrl,
            onPreviewThemeCover = onPreviewThemeCover,
            isBackHandlerEnabled = isNowPlayingExpanded && !isDeskModeActive && !hasAnyModalOpen,
            sheetBackProgress = nowPlayingBackProgress,
            lyricsTranslationManager = lyricsTranslationManager,
            onToggleLyricsTranslation = settingsRepository::setLyricsTranslationEnabled,
            onSelectLyricsTranslationLang = settingsRepository::setLyricsTranslationTargetLang,
            onAuthorizeRemote = handleAuthorizeAppRemote,
            isRemoteConnecting = isRemoteConnecting,
            onSwitchToThisPhone = handleSwitchToThisPhone,
            onOpenOfficialSpotify = handleOpenOfficialSpotify,
            onSeekForward15s = playerViewModel::seekForward15s,
            onSeekBack15s = playerViewModel::seekBack15s,
            onSetPlaybackSpeed = playerViewModel::setPlaybackSpeed,
            onToggleSaveEpisode = playerViewModel::toggleCurrentEpisodeSaved,
            onSetSleepTimer = { minutes ->
                playerViewModel.setSleepTimer(minutes)
                requestSleepTimerNotification()
            },
            onSetSleepTimerEndOfEpisode = {
                playerViewModel.setSleepTimerEndOfEpisode()
                requestSleepTimerNotification()
            },
            onSetSleepTimerFadeOutEnabled = playerViewModel::setSleepTimerFadeOutEnabled,
            onSetSleepTimerFadeOutDuration = playerViewModel::setSleepTimerFadeOutDuration,
            onCancelSleepTimer = playerViewModel::cancelSleepTimer,
            onOpenSongCredits = if (songCreditsRepository != null) {
                { track -> trackForCredits = track }
            } else null,
            onOpenPodcastShow = { showId ->
                isNowPlayingExpanded = false
                navController.navigate(PodcastShowRoute(showId))
            },
            onOpenQueue = { showQueueSheet = true },
            onOpenEqualizer = { showEqualizerSheet = true },
            onOpenArtist = { artistRef ->
                isNowPlayingExpanded = false
                openArtistRef(artistRef)
            },
            onOpenAlbum = openCurrentAlbumOrShow,
            onOpenDeskMode = { isDeskModeActive = true },
            onOpenMusicAlarm = if (musicAlarmManager != null) {
                { showMusicAlarmSheet = true }
            } else null,
            deviceSwitch = deviceSwitch,
            onStartDevicesPolling = playerViewModel::startDevicesPolling,
            onStopDevicesPolling = playerViewModel::stopDevicesPolling,
            onSetRemoteVolume = { vol -> playerViewModel.setRemoteVolume(vol, showOverlay = false) },
            onShowMessage = { msg ->
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(msg)
                }
            },
            )
        }
    }

    MainScaffoldOverlays(
        isDeskModeActive = isDeskModeActive,
        onCloseDeskMode = { isDeskModeActive = false },
        playerViewModel = playerViewModel,
        playerState = playerState,
        remoteVolumeOverlay = remoteVolumeOverlay,
        showQueueSheet = showQueueSheet,
        queueState = queueState,
        isQueueLoading = isQueueLoading,
        onDismissQueueSheet = { showQueueSheet = false },
        showEqualizerSheet = showEqualizerSheet,
        equalizerManager = equalizerManager,
        onDismissEqualizerSheet = { showEqualizerSheet = false },
        changelogState = changelogState,
        changelogManager = changelogManager,
        trackToAddToPlaylist = trackToAddToPlaylist,
        libraryRepository = libraryRepository,
        scope = scope,
        snackbarHostState = snackbarHostState,
        onDismissAddToPlaylist = { trackToAddToPlaylist = null },
        onReAuthenticate = onReAuthenticate,
        trackForCredits = trackForCredits,
        songCreditsRepository = songCreditsRepository,
        onDismissCredits = { trackForCredits = null },
        updateState = updateState,
        updateManager = updateManager,
        playlistIndexRepository = playlistIndexRepository,
        onSaveQueue = saveQueueViewModel::open,
    )

    SaveQueueHost(
        uiState = saveQueue,
        viewModel = saveQueueViewModel,
        onSaved = { playlist, message ->
            // Sonst läge die Meldung hinter dem Sheet
            showQueueSheet = false
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = currentAppStrings.settingsTexts.open,
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    closeEverythingAbovePages()
                    if (!navController.isShowing<PlaylistDetailRoute> { it.playlistId == playlist.id }) {
                        navController.navigate(PlaylistDetailRoute(playlist.id, playlist.name, playlist.imageUrl))
                    }
                }
            }
        },
    )

    if (songPlaylistsViewModel != null && songPlaylists?.track != null) {
        val openPlaylist: (PlaylistDetailRoute) -> Unit = { route ->
            closeEverythingAbovePages()
            if (!navController.isShowing<PlaylistDetailRoute> { it.playlistId == route.playlistId }) {
                navController.navigate(route)
            }
        }
        SongPlaylistsSheet(
            uiState = songPlaylists,
            onOpenPlaylist = { playlist ->
                openPlaylist(
                    PlaylistDetailRoute(
                        playlistId = playlist.id,
                        initialName = playlist.name,
                        initialCoverUrl = playlist.imageUrl,
                    ),
                )
            },
            onOpenLikedSongs = {
                openPlaylist(
                    PlaylistDetailRoute(
                        playlistId = PlaylistDetailRoute.LIKED_SONGS_ID,
                        initialName = currentAppStrings.likedSongs,
                    ),
                )
            },
            onDismiss = songPlaylistsViewModel::dismiss,
        )
    }

    FolderPlaybackHost(
        viewModel = folderPlaybackViewModel,
        onMessage = { message ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            }
        },
    )

    SongNavigationHost(
        uiState = songNavigation,
        onSelectArtist = songNavigationViewModel::selectArtist,
        onOpen = openSongDestination,
        onFailed = { message ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            }
        },
        onDismiss = songNavigationViewModel::dismiss,
    )

    SharedLinkHost(
        uiState = sharedLink,
        playerState = playerState,
        onOpenPage = { link ->
            closeEverythingAbovePages()
            navController.openSharedPage(link)
        },
        onSearch = { query ->
            closeEverythingAbovePages()
            sharedSearchText = query
            lastTopLevelTab = TopLevelDestination.SEARCH
            navController.navigate(SearchRoute) {
                popUpTo(navController.graph.findStartDestination().id)
                launchSingleTop = true
            }
        },
        onMessage = { message ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val webAddress = message.webAddress
                val result = snackbarHostState.showSnackbar(
                    message = message.text,
                    actionLabel = webAddress?.let { currentAppStrings.featureTexts.openInBrowser },
                    duration = if (webAddress != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed && webAddress != null && !openSpotifyPageInBrowser(context, webAddress)) {
                    snackbarHostState.showSnackbar(currentAppStrings.featureTexts.linkNotOpened)
                }
            }
        },
        onPlayTrack = { track -> playerViewModel.playTracks(listOf(track), startIndex = 0) },
        onAddToQueue = { track -> playerViewModel.addToQueue(track.uri, track.name, track) },
        onAddToPlaylist = { trackToAddToPlaylist = it },
        onPlayEpisode = playOrToggleEpisode,
        onSeekToMs = playerViewModel::seekToMs,
        onToggleEpisodeSaved = sharedLinkViewModel::toggleEpisodeSaved,
        onDismiss = sharedLinkViewModel::dismiss,
    )

    if (showMusicAlarmSheet && musicAlarmManager != null) {
        MusicAlarmSheet(
            alarmManager = musicAlarmManager,
            currentConfig = alarmConfig,
            isAlarmPlaying = isAlarmPlaying,
            libraryRepository = libraryRepository,
            onSaved = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onDismiss = { showMusicAlarmSheet = false },
        )
    }

    if (showBackupSheet && backupRepository != null) {
        BackupSheet(
            viewModel = viewModel(factory = BackupViewModel.factory(backupRepository)),
            isHapticsEnabled = appSettings.hapticFeedbackEnabled,
            onDismiss = { showBackupSheet = false },
        )
    }

    if (blocklistViewModel != null && blocklistUi != null) {
        BlocklistHost(blocklistViewModel, blocklistUi, snackbarHostState)
    }

    playlistOrderSaver?.let { PlaylistOrderResultHost(it, snackbarHostState) }

    ExpressiveSnackbarHost(
        hostState = snackbarHostState,
        bottomPadding = when {
            isNowPlayingExpanded -> 20.dp
            // Über der Leiste für die Mehrfachauswahl, sonst landet jeder Tipper auf deren Knöpfe in der Meldung
            selectionBarHeight > 0.dp -> bottomOverlayClearance + 18.dp + selectionBarHeight
            else -> snackbarBottomPadding
        },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding(),
        onHeightChange = { messageSpace.heightPx = it },
    )
    }
    }
}
