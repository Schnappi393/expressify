@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spotify.expressive.data.SpotifyConfig
import com.spotify.expressive.data.cover.CoverFiles
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.repository.AuthState
import com.spotify.expressive.system.ACTION_OPEN_PLAYLIST
import com.spotify.expressive.system.NewReleaseMonitor
import com.spotify.expressive.system.PodcastEpisodeMonitor
import com.spotify.expressive.system.forwardedSharedTextIntent
import com.spotify.expressive.system.isForwardedSharedText
import com.spotify.expressive.system.playlistLaunch
import com.spotify.expressive.system.sharedText
import com.spotify.expressive.ui.MainScaffold
import com.spotify.expressive.ui.diagnostics.CrashReportDialog
import com.spotify.expressive.ui.diagnostics.DiagnosticsSheet
import com.spotify.expressive.ui.login.LoginScreen
import com.spotify.expressive.ui.player.PlayerViewModel
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme
import com.spotify.expressive.widget.SpotifyWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Single-Activity-Einstiegspunkt für den Spotify Material 3 Expressive Client:
 * - Aktiviert durchgehendes Edge-to-Edge-Rendering (`enableEdgeToEdge()`)
 * - Nimmt den OAuth 2.0 PKCE-Redirect (`spotifyexpressive://callback`) in `onCreate` & `onNewIntent`
 *   entgegen (`launchMode="singleTask"`)
 * - Umhüllt alle Screens mit `ExpressiveDynamicTheme`, das zur Laufzeit die Farben aus dem aktuellen
 *   Album-Cover extrahiert und animiert überblendet.
 */
class MainActivity : ComponentActivity() {

    private val appContainer by lazy { (application as SpotifyApplication).container }
    private var activePlayerViewModel: PlayerViewModel? = null

    /** `true`, sobald Anmeldung und Einstellungen gelesen sind. */
    private val isStartReady = MutableStateFlow(false)
    private var isContentShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (continuesInOwnTask()) return
        // Auf Foldables & Tablets (>= 600dp) freie Drehung erlauben; Smartphones bleiben im Hochformat
        if (resources.configuration.smallestScreenWidthDp >= 600) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        handleAuthRedirectIntent(intent)
        // Nach einem Prozess-Neustart bringt Android den Intent vom ersten Start erneut mit, erledigt ist er aber längst
        if (savedInstanceState == null) handleAppShortcutOrDeepLinkIntent(intent)
        when {
            // Drehen oder Prozess-Neustart: Android liefert den alten Intent erneut, offen ist nur der gesicherte Rest
            savedInstanceState != null -> openSharedText(savedInstanceState.getString(STATE_SHARED_TEXT))
            // Auch der Start aus „Zuletzt verwendet“ bringt den alten Intent wieder mit
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 -> openSharedText(intent.sharedText())
        }

        lifecycleScope.launch(Dispatchers.Main.immediate) {
            withTimeoutOrNull(START_HOLD_MAX_MS) { appContainer.awaitStartData() }
            isStartReady.value = true
        }
        holdFirstFrame()

        setContent {
            // Erst zeichnen, wenn das erste Bild stimmt – sonst blitzen Ladeanzeige und Standardfarben auf
            val startReady by isStartReady.collectAsStateWithLifecycle()
            if (!startReady) return@setContent
            SideEffect { isContentShown = true }

            val authState by appContainer.authRepository.authState.collectAsStateWithLifecycle()
            val savedClientId by appContainer.authRepository.savedClientId.collectAsStateWithLifecycle()
            val playerViewModel: PlayerViewModel = viewModel(
                factory = PlayerViewModel.factory(
                    playbackController = appContainer.playbackController,
                    libraryRepository = appContainer.libraryRepository,
                    sleepTimerManager = appContainer.sleepTimerManager,
                    blockedSongs = appContainer.blockedSongGuard,
                    playbackRules = appContainer.playbackRules,
                ),
            )
            activePlayerViewModel = playerViewModel
            val playerState by playerViewModel.playerState.collectAsStateWithLifecycle()
            val queueState by playerViewModel.queueState.collectAsStateWithLifecycle()
            val nextTrackCoverUrl by playerViewModel.nextTrackCoverUrl.collectAsStateWithLifecycle()
            val isRemoteConnected by playerViewModel.isRemoteConnected.collectAsStateWithLifecycle()
            val settings by appContainer.settingsRepository.settings.collectAsStateWithLifecycle()
            val lastCrash by DiagnosticsLogger.lastCrash.collectAsStateWithLifecycle()

            val authError by appContainer.authRepository.authError.collectAsStateWithLifecycle()
            var showDiagnosticsSheet by remember { mutableStateOf(false) }
            var showCrashDialog by remember { mutableStateOf(true) }
            var previewThemeCoverUrl by remember { mutableStateOf<String?>(null) }

            // Sobald der echte Trackwechsel eintrifft, sofort wieder das echte Cover für das Theme verwenden
            LaunchedEffect(playerState.trackUri, playerState.coverUrl) {
                previewThemeCoverUrl = null
            }

            // Sicherheits-Timeout, falls ein optimistischer Swipe keinen Trackwechsel auslöst
            LaunchedEffect(previewThemeCoverUrl) {
                if (previewThemeCoverUrl != null) {
                    kotlinx.coroutines.delay(2_200L)
                    previewThemeCoverUrl = null
                }
            }

            LaunchedEffect(authState) {
                if (authState == AuthState.LoggedIn) {
                    appContainer.playbackController.connect()
                    appContainer.updateManager.checkForUpdates(silent = true)
                }
            }

            LaunchedEffect(queueState.queue) {
                if (queueState.queue.isNotEmpty()) {
                    SpotifyWidgetUpdater.updateQueuePreview(applicationContext, queueState.queue)
                }
            }

            ExpressiveDynamicTheme(
                coverUrl = previewThemeCoverUrl ?: playerState.coverUrl,
                nextCoverUrl = nextTrackCoverUrl,
                settings = settings,
            ) {
                Crossfade(
                    targetState = authState,
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "rootAuthStateCrossfade",
                ) { state ->
                    when (state) {
                        AuthState.Loading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background),
                                contentAlignment = Alignment.Center,
                            ) {
                                ContainedLoadingIndicator()
                            }
                        }

                        AuthState.LoggedOut -> {
                            val pendingAction by appContainer.pendingLaunchAction.collectAsStateWithLifecycle()
                            LoginScreen(
                                savedClientId = savedClientId,
                                selectedLanguage = settings.appLanguage,
                                onSelectLanguage = appContainer.settingsRepository::setAppLanguage,
                                error = authError,
                                hasSharedContent = pendingAction is PendingAppLaunchAction.OpenSharedText,
                                onClientIdEdited = appContainer.authRepository::clearAuthError,
                                onOpenDiagnostics = { showDiagnosticsSheet = true },
                                onLoginClick = { clientId ->
                                    lifecycleScope.launch {
                                        appContainer.authRepository.startLogin(
                                            activity = this@MainActivity,
                                            clientIdOverride = clientId,
                                        )
                                    }
                                },
                            )
                        }

                        AuthState.LoggedIn -> {
                            MainScaffold(
                                playerViewModel = playerViewModel,
                                libraryRepository = appContainer.libraryRepository,
                                settingsRepository = appContainer.settingsRepository,
                                searchHistoryRepository = appContainer.searchHistoryRepository,
                                updateManager = appContainer.updateManager,
                                equalizerManager = appContainer.equalizerManager,
                                changelogManager = appContainer.changelogManager,
                                songCreditsRepository = appContainer.songCreditsRepository,
                                lyricsTranslationManager = appContainer.lyricsTranslationManager,
                                listeningHistoryRepository = appContainer.listeningHistoryRepository,
                                playlistIndexRepository = appContainer.playlistIndexRepository,
                                playlistVersionRepository = appContainer.playlistVersionRepository,
                                playlistOrderSaver = appContainer.playlistOrderSaver,
                                musicAlarmManager = appContainer.musicAlarmManager,
                                podcastEpisodeMonitor = appContainer.podcastEpisodeMonitor,
                                backupRepository = appContainer.backupRepository,
                                newReleasesRepository = appContainer.newReleasesRepository,
                                loginReminder = appContainer.loginReminder,
                                blocklistRepository = appContainer.blocklistRepository,
                                blockedSongGuard = appContainer.blockedSongGuard,
                                pendingLaunchActionFlow = appContainer.pendingLaunchAction,
                                onConsumeLaunchAction = appContainer::consumeLaunchAction,
                                shortLinkResolver = appContainer.shortLinkResolver,
                                playbackRules = appContainer.playbackRules,
                                onPreviewThemeCover = { previewThemeCoverUrl = it },
                                onOpenDiagnostics = { showDiagnosticsSheet = true },
                                onReAuthenticate = {
                                    lifecycleScope.launch {
                                        DiagnosticsLogger.logInfo(
                                            LogCategory.AUTH,
                                            "Starte PKCE-Neuverbindung zur Berechtigungsaktualisierung",
                                        )
                                        appContainer.authRepository.startLogin(this@MainActivity)
                                    }
                                },
                                onLogout = {
                                    lifecycleScope.launch {
                                        DiagnosticsLogger.logInfo(LogCategory.AUTH, "Benutzer hat sich abgemeldet")
                                        appContainer.playbackController.disconnect()
                                        appContainer.authRepository.logout()
                                        // Nur beim Abmelden selbst: Läuft die Anmeldung bloß ab, bleiben die Stände für die nächste erhalten
                                        appContainer.playlistVersionRepository.clear()
                                        CoverFiles(applicationContext).clear()
                                    }
                                },
                            )
                        }
                    }
                }

                val activeCrash = lastCrash
                if (activeCrash != null && showCrashDialog && !showDiagnosticsSheet) {
                    CrashReportDialog(
                        crashReport = activeCrash,
                        onOpenConsole = {
                            showCrashDialog = false
                            showDiagnosticsSheet = true
                        },
                        onDismiss = { showCrashDialog = false },
                    )
                }

                if (showDiagnosticsSheet) {
                    val stateSummary = remember(authState, isRemoteConnected, playerState) {
                        buildString {
                            appendLine("AuthState: $authState")
                            appendLine("AppRemote verbunden: $isRemoteConnected")
                            appendLine("Aktive Playback-Engine: ${playerState.engine}")
                            appendLine("Aktueller Track: ${playerState.title.ifBlank { "(keiner)" }} (${playerState.trackUri ?: "-"})")
                            appendLine("isPaused: ${playerState.isPaused}")
                        }
                    }
                    DiagnosticsSheet(
                        extraStateSummary = stateSummary,
                        onDismiss = { showDiagnosticsSheet = false },
                    )
                }
            }
        }
    }

    /** Lässt den Startbildschirm des Systems stehen, bis die Oberfläche fertig aufgebaut ist. */
    private fun holdFirstFrame() {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (isContentShown) content.viewTreeObserver.removeOnPreDrawListener(this)
                    return isContentShown
                }
            },
        )
    }

    override fun onStart() {
        super.onStart()
        appContainer.loginReminder.refresh()
        if (appContainer.authRepository.authState.value == AuthState.LoggedIn) {
            appContainer.playbackController.onAppReturnedToForeground()
            activePlayerViewModel?.refreshDevices()
        } else {
            appContainer.playbackController.setForeground(true)
        }
    }

    override fun onResume() {
        super.onResume()
        appContainer.updateManager.checkAndResumeInstall()
    }

    override fun onStop() {
        super.onStop()
        // Hintergrund-Web-API-Polling bei gesperrtem Display pausieren, aber App Remote verbunden lassen
        appContainer.playbackController.setForeground(false)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val vm = activePlayerViewModel
        if (vm != null) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    vm.onUserVolumeUpPressed()
                    if (vm.adjustRemoteVolumeByStep(+5)) {
                        return true
                    }
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (vm.adjustRemoteVolumeByStep(-5)) {
                        return true
                    }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthRedirectIntent(intent)
        handleAppShortcutOrDeepLinkIntent(intent)
        openSharedText(intent.sharedText())
    }

    /** Ein noch nicht geöffneter Link übersteht so auch ein Beenden der App, während die Anmeldung im Browser läuft. */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val pending = appContainer.pendingLaunchAction.value as? PendingAppLaunchAction.OpenSharedText
        if (pending != null) outState.putString(STATE_SHARED_TEXT, pending.text)
    }

    /** Öffnet sich, sobald die Hauptansicht da ist – ohne Anmeldung also erst danach. */
    private fun openSharedText(text: String?) {
        if (text != null) appContainer.enqueueLaunchAction(PendingAppLaunchAction.OpenSharedText(text))
    }

    /**
     * Erwartet die andere App ein Ergebnis (bei markiertem Text immer), legt Android trotz `singleTask` eine zweite
     * MainActivity in deren Aufgabe an. Sie reicht den Text nur an die eigene Aufgabe weiter und schließt sich.
     */
    private fun continuesInOwnTask(): Boolean {
        if (isTaskRoot || intent.isForwardedSharedText) return false
        val text = intent.sharedText() ?: return false
        startActivity(forwardedSharedTextIntent(this, text))
        finish()
        return true
    }

    private fun handleAppShortcutOrDeepLinkIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_SHUFFLE_LIKED -> {
                appContainer.enqueueLaunchAction(PendingAppLaunchAction.ShuffleLikedSongs)
                intent.action = null
            }
            ACTION_PLAY_LAST_PLAYLIST -> {
                appContainer.enqueueLaunchAction(PendingAppLaunchAction.PlayLastPlaylist)
                intent.action = null
            }
            ACTION_OPEN_PLAYLIST -> {
                intent.playlistLaunch()?.let(appContainer::enqueueLaunchAction)
                intent.action = null
            }
            PodcastEpisodeMonitor.ACTION_OPEN_EPISODE -> {
                val showId = intent.getStringExtra(PodcastEpisodeMonitor.EXTRA_SHOW_ID).orEmpty()
                val showName = intent.getStringExtra(PodcastEpisodeMonitor.EXTRA_SHOW_NAME).orEmpty()
                val epUri = intent.getStringExtra(PodcastEpisodeMonitor.EXTRA_EPISODE_URI).orEmpty()
                appContainer.enqueueLaunchAction(
                    PendingAppLaunchAction.OpenPodcastEpisode(
                        showId = showId,
                        showName = showName,
                        episodeUri = epUri,
                    ),
                )
                intent.action = null
            }
            NewReleaseMonitor.ACTION_OPEN_ALBUM -> {
                val albumId = intent.getStringExtra(NewReleaseMonitor.EXTRA_ALBUM_ID).orEmpty()
                // Aus der Liste der letzten Apps kommt derselbe Intent noch einmal, dann zählt der zuletzt offene Stand
                val isRelaunch = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
                if (albumId.isNotBlank() && !isRelaunch) {
                    appContainer.enqueueLaunchAction(
                        PendingAppLaunchAction.OpenAlbum(
                            albumId = albumId,
                            name = intent.getStringExtra(NewReleaseMonitor.EXTRA_ALBUM_NAME).orEmpty(),
                            artist = intent.getStringExtra(NewReleaseMonitor.EXTRA_ALBUM_ARTIST).orEmpty(),
                            coverUrl = intent.getStringExtra(NewReleaseMonitor.EXTRA_ALBUM_COVER),
                        ),
                    )
                }
                intent.action = null
            }
        }
    }

    companion object {
        const val ACTION_SHUFFLE_LIKED = "com.spotify.expressive.ACTION_SHUFFLE_LIKED"
        const val ACTION_PLAY_LAST_PLAYLIST = "com.spotify.expressive.ACTION_PLAY_LAST_PLAYLIST"
        private const val START_HOLD_MAX_MS = 1_500L
        private const val STATE_SHARED_TEXT = "shared_text"
    }

    private fun handleAuthRedirectIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == SpotifyConfig.REDIRECT_SCHEME && data.host == SpotifyConfig.REDIRECT_HOST) {
            // Nicht an die Activity binden: Beim Drehen des Geräts ginge der Token-Austausch sonst verloren
            appContainer.appScope.launch {
                appContainer.authRepository.handleRedirect(data)
            }
            intent.data = null
        }
    }
}
