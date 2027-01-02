package com.spotify.expressive.di

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.spotify.expressive.BuildConfig
import com.spotify.expressive.data.SpotifyConfig
import com.spotify.expressive.data.api.RateLimitInterceptor
import com.spotify.expressive.data.api.SpotifyAccountsService
import com.spotify.expressive.data.api.SpotifyApiService
import com.spotify.expressive.data.auth.AuthInterceptor
import com.spotify.expressive.data.auth.SpotifyAuthManager
import com.spotify.expressive.data.auth.TokenManager
import com.spotify.expressive.data.auth.TokenRefreshAuthenticator
import com.spotify.expressive.data.audio.EqualizerManager
import com.spotify.expressive.data.audio.SleepTimerManager
import com.spotify.expressive.data.backup.AndroidBackupAccess
import com.spotify.expressive.data.backup.BackupRepository
import com.spotify.expressive.data.blocklist.BlockedSongGuard
import com.spotify.expressive.data.blocklist.LocalBlocklistRepository
import com.spotify.expressive.data.blocklist.blocks
import com.spotify.expressive.data.credits.SongCreditsRepository
import com.spotify.expressive.data.history.ListeningHistoryRepository
import com.spotify.expressive.data.link.HttpShortLinkResolver
import com.spotify.expressive.data.lyrics.LyricsTranslationManager
import com.spotify.expressive.data.playback.PlaybackRuleRunner
import com.spotify.expressive.data.remote.SpotifyRemoteManager
import com.spotify.expressive.data.repository.BackgroundPlaylistOrderSaver
import com.spotify.expressive.data.repository.CachedPlaylistIndexRepository
import com.spotify.expressive.data.repository.LocalPlaylistVersionRepository
import com.spotify.expressive.data.repository.PrefsNewReleasesStore
import com.spotify.expressive.data.repository.SpotifyLibraryRepository
import com.spotify.expressive.data.repository.SpotifyNewReleasesRepository
import com.spotify.expressive.data.repository.SpotifyNewReleasesSource
import com.spotify.expressive.data.sensor.SensorGestureManager
import com.spotify.expressive.data.settings.AccentPreset
import com.spotify.expressive.data.settings.PlaybackRuleStore
import com.spotify.expressive.data.settings.SettingsRepository
import com.spotify.expressive.data.transfer.AndroidSongListFiles
import com.spotify.expressive.data.update.ChangelogManager
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.DiagnosticsNetworkInterceptor
import com.spotify.expressive.domain.link.ShortLinkResolver
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.playback.PlaybackRuleEngine
import com.spotify.expressive.domain.playback.PlaybackRules
import com.spotify.expressive.domain.repository.AuthRepository
import com.spotify.expressive.domain.repository.AuthState
import com.spotify.expressive.domain.login.SavedLogin
import com.spotify.expressive.system.LoginReminder
import com.spotify.expressive.domain.repository.BlocklistRepository
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.NewReleasesRepository
import com.spotify.expressive.domain.repository.PlaybackController
import com.spotify.expressive.domain.repository.PlaylistVersionRepository
import com.spotify.expressive.system.MusicAlarmManager
import com.spotify.expressive.system.NewReleaseMonitor
import com.spotify.expressive.system.PlaybackWatch
import com.spotify.expressive.system.PlaybackWatchService
import com.spotify.expressive.system.PodcastEpisodeMonitor
import com.spotify.expressive.system.SleepTimerService
import com.spotify.expressive.system.SpotifyQuickSettingsTileService
import com.spotify.expressive.ui.library.PlaylistSortOption
import com.spotify.expressive.ui.theme.AlbumColorsStore
import com.spotify.expressive.ui.theme.AlbumPaletteExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit
import com.spotify.expressive.widget.PlaylistWidgetUpdater
import com.spotify.expressive.widget.playlistWidgetContents

sealed interface PendingAppLaunchAction {
    data object ShuffleLikedSongs : PendingAppLaunchAction
    data object PlayLastPlaylist : PendingAppLaunchAction

    /** Playlist vom Startbildschirm. Keine Datenklasse: Zweimal auf dieselbe zu tippen sind zwei Aufrufe. */
    class OpenPlaylist(val playlistId: String, val play: Boolean) : PendingAppLaunchAction

    data class OpenPodcastEpisode(
        val showId: String,
        val showName: String,
        val episodeUri: String,
    ) : PendingAppLaunchAction

    /** Geteilter oder markierter Text bzw. ein Spotify-Link aus einer anderen App. */
    data class OpenSharedText(val text: String) : PendingAppLaunchAction

    data class OpenAlbum(
        val albumId: String,
        val name: String,
        val artist: String,
        val coverUrl: String?,
    ) : PendingAppLaunchAction
}

/** Manuelle Dependency Injection – ein Container pro Prozess. */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    private val _pendingLaunchAction = MutableStateFlow<PendingAppLaunchAction?>(null)
    val pendingLaunchAction: StateFlow<PendingAppLaunchAction?> = _pendingLaunchAction.asStateFlow()

    fun enqueueLaunchAction(action: PendingAppLaunchAction) {
        _pendingLaunchAction.value = action
    }

    fun consumeLaunchAction(): PendingAppLaunchAction? {
        val current = _pendingLaunchAction.value
        _pendingLaunchAction.value = null
        return current
    }

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        coerceInputValues = true
        isLenient = true
    }

    private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        redactHeader("Authorization")
    }

    private val httpCache = Cache(
        directory = File(context.cacheDir, "http_cache"),
        maxSize = 50L * 1024 * 1024, // 50 MB Disk-Cache für Web-API-Antworten
    )

    /** Basis-Client (ohne Auth) für Accounts-Service, Updates und Credits; teilt seine Verbindungen mit allen anderen. */
    val baseOkHttpClient: OkHttpClient = OkHttpClient.Builder()
        .cache(httpCache)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(DiagnosticsNetworkInterceptor())
        .addInterceptor(loggingInterceptor)
        .build()

    /**
     * Eigener Client für Cover: Coil hat bereits einen Bild-Cache, und eine scrollende Liste soll weder den
     * API-Cache verdrängen noch das Diagnose-Protokoll füllen oder Player-Befehle hinter sich einreihen.
     */
    val imageOkHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(baseOkHttpClient.connectionPool)
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = IMAGE_REQUESTS_PER_HOST })
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Eigener Client ohne Anmeldung: Eine Sperre des Kurzlink-Servers darf nicht als aufgebrauchtes Spotify-Kontingent zählen. */
    val shortLinkResolver: ShortLinkResolver = HttpShortLinkResolver(
        OkHttpClient.Builder()
            .connectionPool(baseOkHttpClient.connectionPool)
            .callTimeout(10, TimeUnit.SECONDS)
            .build(),
    )

    private val accountsService: SpotifyAccountsService = Retrofit.Builder()
        .baseUrl(SpotifyConfig.ACCOUNTS_BASE_URL)
        .client(baseOkHttpClient)
        .addConverterFactory(json.asConverterFactory(jsonMediaType))
        .build()
        .create(SpotifyAccountsService::class.java)

    val tokenManager = TokenManager(context, appScope)

    val authManager = SpotifyAuthManager(tokenManager, accountsService, appScope)

    private val apiOkHttpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .addInterceptor(AuthInterceptor(tokenManager, authManager))
        .addInterceptor(com.spotify.expressive.data.api.RateLimitInterceptor())
        .authenticator(TokenRefreshAuthenticator(authManager))
        .build()

    val apiService: SpotifyApiService = createApiService(apiOkHttpClient)

    /**
     * Eigene Überholspur für Play, Skip und Player-Status: OkHttp erlaubt je Dispatcher nur wenige gleichzeitige
     * Anfragen pro Host, sonst wartet ein Tipp auf „Weiter“, bis die Bibliothek fertig geladen hat.
     */
    private val playbackApiService: SpotifyApiService = createApiService(
        apiOkHttpClient.newBuilder()
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = PLAYBACK_REQUESTS_PER_HOST })
            .cache(null)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build(),
    )

    private fun createApiService(client: OkHttpClient): SpotifyApiService = Retrofit.Builder()
        .baseUrl(SpotifyConfig.API_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory(jsonMediaType))
        .build()
        .create(SpotifyApiService::class.java)

    val authRepository: AuthRepository get() = authManager

    val settingsRepository = SettingsRepository(context = context, scope = appScope)

    val searchHistoryRepository = com.spotify.expressive.data.history.SearchHistoryRepository(context = context, scope = appScope)

    val updateManager = com.spotify.expressive.data.update.UpdateManager(
        context = context,
        okHttpClient = baseOkHttpClient,
        json = json,
        scope = appScope,
    ).apply {
        cleanupOldUpdates()
    }

    val changelogManager = ChangelogManager(
        context = context,
        okHttpClient = baseOkHttpClient,
        json = json,
        scope = appScope,
    )

    val equalizerManager = EqualizerManager(
        context = context,
        scope = appScope,
        json = json,
    )

    val remoteManager = SpotifyRemoteManager(
        context = context,
        api = playbackApiService,
        authState = authManager.authState,
        settingsFlow = settingsRepository.settings,
        scope = appScope,
        clientIdProvider = { tokenManager.cachedClientId() },
    )

    val playbackController: PlaybackController get() = remoteManager

    private val playbackRuleEngine = PlaybackRuleEngine()

    val sleepTimerManager = SleepTimerManager(
        context = context,
        playbackController = remoteManager,
        scope = appScope,
        songEndMs = { playbackRuleEngine.endOf(it.trackUri, it.duration) },
    )

    private val playbackWakeLock by lazy {
        appContext.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "${appContext.packageName}:PlaybackWatch")
            .apply { setReferenceCounted(false) }
    }

    /** Hält die App im Hintergrund am Leben, solange sie in die Wiedergabe eingreifen soll. */
    val playbackWatch = PlaybackWatch(
        scope = appScope,
        playerState = remoteManager.playerState,
        isRemoteConnected = remoteManager.isRemoteConnected,
        isAppVisible = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
            .map { it.isAtLeast(Lifecycle.State.STARTED) }
            .stateIn(appScope, SharingStarted.Eagerly, false),
        refresh = remoteManager::refreshPlayerState,
        startService = { PlaybackWatchService.start(appContext) },
        keepAwake = { playbackWakeLock.acquire(it) },
        now = SystemClock::elapsedRealtime,
    )

    val songCreditsRepository = SongCreditsRepository(
        spotifyApi = apiService,
        okHttpClient = baseOkHttpClient,
        json = json,
    )

    val lyricsTranslationManager = LyricsTranslationManager()

    val sensorGestureManager = SensorGestureManager(
        context = context,
        settingsFlow = settingsRepository.settings,
        playerStateFlow = remoteManager.playerState,
        scope = appScope,
        onFlipPause = {
            appScope.launch { runCatching { remoteManager.pause() } }
        },
        onShakeSkipNext = {
            appScope.launch { runCatching { remoteManager.skipNext() } }
        },
    )

    val libraryRepository: LibraryRepository = SpotifyLibraryRepository(
        context = context,
        api = apiService,
        playbackController = remoteManager,
        appScope = appScope,
        httpCache = httpCache,
        authManager = authManager,
    )

    val playlistIndexRepository = CachedPlaylistIndexRepository(
        libraryRepository = libraryRepository,
        directory = File(context.cacheDir, "playlist_index"),
        json = json,
        scope = appScope,
    )

    /** Dauerhaft und nicht nur zwischengespeichert: Diese Stände lassen sich nirgends neu abfragen. */
    val playlistVersionRepository: PlaylistVersionRepository = LocalPlaylistVersionRepository(
        libraryRepository = libraryRepository,
        directory = File(context.filesDir, "playlist_versions"),
        json = json,
        scope = appScope,
    )

    val playlistOrderSaver = BackgroundPlaylistOrderSaver(
        libraryRepository = libraryRepository,
        scope = appScope,
        onSaved = { playlistId -> settingsRepository.setPlaylistSortOption(playlistId, PlaylistSortOption.DEFAULT.name) },
    )

    val listeningHistoryRepository = ListeningHistoryRepository(
        context = context,
        json = json,
        scope = appScope,
    )

    val blocklistRepository: BlocklistRepository = LocalBlocklistRepository(
        store = settingsRepository.backupStore,
        scope = appScope,
    )

    /** Überspringt, was auf der Sperrliste steht. */
    val blockedSongGuard = BlockedSongGuard(
        playerState = remoteManager.playerState,
        blocklist = blocklistRepository.blocklist,
        skipNext = remoteManager::skipNext,
        skipPrevious = remoteManager::skipPrevious,
        pause = remoteManager::pause,
        loadArtists = { songId -> libraryRepository.trackDetail(songId).getOrNull()?.second },
        scope = appScope,
        mustKeepPlaying = { isAlarmRinging() },
    )

    val playbackRules: PlaybackRules = PlaybackRuleRunner(
        scope = appScope,
        controller = remoteManager,
        truth = remoteManager,
        store = PlaybackRuleStore(settingsRepository.backupStore, appScope),
        engine = playbackRuleEngine,
        stopsAtSongEnd = sleepTimerManager.state
            .map { it.isActive && it.endOfTrackMode }
            .stateIn(appScope, SharingStarted.Eagerly, false),
        onNeeded = { playbackWatch.setNeeded("rules", it) },
        isBeingSkipped = { blockedSongGuard.skippingUri == it },
        now = SystemClock::elapsedRealtime,
        log = { DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, it) },
    )

    val musicAlarmManager = MusicAlarmManager(
        context = context,
        playbackController = remoteManager,
        libraryRepository = libraryRepository,
        json = json,
        scope = appScope,
        isBlocked = { track -> blocklistRepository.blocklist.value.blocks(track) },
        // Ein noch laufender Sleep-Timer würde den Wecker sonst wieder anhalten
        onAlarmStart = { sleepTimerManager.cancel(userMessage = null) },
    )

    private fun isAlarmRinging(): Boolean = musicAlarmManager.isAlarmPlaying.value

    val podcastEpisodeMonitor = PodcastEpisodeMonitor(
        context = context,
        libraryRepository = libraryRepository,
        json = json,
        scope = appScope,
    )

    val backupRepository = BackupRepository(
        settingsStore = settingsRepository.backupStore,
        equalizerStore = equalizerManager.backupStore,
        app = AndroidBackupAccess(context, settingsRepository, listeningHistoryRepository, musicAlarmManager),
    )

    /** Erst nach dem Laden der Einstellungen, damit der Standardwert nicht kurz als „ausgeschaltet“ zählt. */
    private val newReleaseNotificationsEnabled: Flow<Boolean> = flow {
        awaitStartData()
        emitAll(settingsRepository.settings.map { it.newReleaseNotificationsEnabled }.distinctUntilChanged())
    }

    private val newReleaseMonitor = NewReleaseMonitor(context)

    /** Erinnert vor dem Ende des Spotify-Logins; liest die Anmeldung nur. */
    val loginReminder = LoginReminder(
        context = context,
        login = tokenManager.tokens.map { snapshot ->
            (snapshot as? TokenManager.TokenSnapshot.Loaded)?.takeIf { it.tokens != null }?.let { SavedLogin(it.loggedInAt) }
        },
        scope = appScope,
    )

    val newReleasesRepository: NewReleasesRepository = SpotifyNewReleasesRepository(
        source = SpotifyNewReleasesSource(apiService),
        store = PrefsNewReleasesStore(context),
        authState = authManager.authState,
        followChanges = libraryRepository.followChanges,
        notificationsEnabled = newReleaseNotificationsEnabled,
        scope = appScope,
        onNewReleases = newReleaseMonitor::notifyNewReleases,
        log = { DiagnosticsLogger.logInfo(LogCategory.HTTP, it) },
    )

    /** Widgets mit Lieblings-Playlists auf dem Startbildschirm. */
    val playlistWidgets = PlaylistWidgetUpdater(
        context = appContext,
        contents = playlistWidgetContents(
            authState = authManager.authState,
            pinnedIds = settingsRepository.savedPinnedPlaylistIds,
            known = libraryRepository.knownPlaylists.filterNotNull(),
        ),
        languages = flow {
            settingsRepository.isLoaded.first { it }
            emitAll(settingsRepository.settings.map { it.appLanguage }.distinctUntilChanged())
        },
        scope = appScope,
    )

    private val albumColorsStore = AlbumColorsStore(appContext).apply { restore() }

    /** Wartet, bis Anmeldung und Einstellungen gelesen sind und das erste Bild richtig aussehen kann. */
    suspend fun awaitStartData() {
        settingsRepository.isLoaded.first { it }
        authManager.authState.first { it != AuthState.Loading }
    }

    init {
        appScope.launch {
            blocklistRepository.blocklist
                .map { !it.isEmpty }
                .distinctUntilChanged()
                .collect { hasEntries -> playbackWatch.setNeeded("sperrliste", hasEntries) }
        }
        appScope.launch {
            playbackRules.loop.map { it != null }.distinctUntilChanged()
                .collect { isLooping -> playbackWatch.setNeeded("schleife", isLooping, alsoElsewhere = true) }
        }
        // Auch im Hintergrund, damit die gespeicherten Farben immer zum gespeicherten Song gehören
        appScope.launch {
            combine(remoteManager.playerState, settingsRepository.settings) { state, settings ->
                state.coverUrl.takeIf { settings.accentPreset == AccentPreset.DYNAMIC_ALBUM }
            }
                .distinctUntilChanged()
                .collectLatest { coverUrl ->
                    if (coverUrl.isNullOrBlank()) return@collectLatest
                    AlbumPaletteExtractor.extract(appContext, coverUrl)?.let { albumColorsStore.save(coverUrl, it) }
                }
        }
        appScope.launch {
            remoteManager.playerState
                .map { Triple(it.isPlaying, it.trackUri, it.isRemembered) }
                .distinctUntilChanged()
                .collect { (playing, _, _) ->
                    val ps = remoteManager.playerState.value
                    SpotifyQuickSettingsTileService.requestTileUpdate(appContext)
                    // Ein nur gemerkter Song wird gerade nicht gehört
                    listeningHistoryRepository.onPlaybackSnapshot(if (ps.isRemembered) PlayerUiState() else ps)
                    if (ps.isRemembered) return@collect
                    if (playing) {
                        equalizerManager.bindIfActive(0)
                    }
                    if (ps.isPodcastEpisode && !ps.trackUri.isNullOrBlank() && ps.title.isNotBlank()) {
                        settingsRepository.recordPodcastProgress(
                            id = ps.trackId ?: ps.trackUri.substringAfterLast(':'),
                            uri = ps.trackUri,
                            name = ps.title,
                            showId = ps.podcastShowId,
                            showName = ps.podcastShowName ?: ps.artist.ifBlank { null },
                            imageUrl = ps.coverUrl,
                            durationMs = ps.duration,
                            resumePositionMs = ps.playbackPosition.coerceAtLeast(1_000L),
                        )
                    }
                }
        }
        // Zyklische Hörzeit-Aktualisierung während laufender Wiedergabe (für exakte Minuten & Streaks)
        appScope.launch {
            while (isActive) {
                delay(15_000L)
                val ps = remoteManager.playerState.value
                if (ps.isPlaying && !ps.isRemembered) {
                    listeningHistoryRepository.onPlaybackSnapshot(ps)
                }
            }
        }
        // Quick Settings Tile bei Sleep-Timer-Statuswechseln und nach dem Verlängern aktualisieren
        appScope.launch {
            sleepTimerManager.state
                .map { it.isActive to it.endRealtimeMs }
                .distinctUntilChanged()
                .collect {
                    SpotifyQuickSettingsTileService.requestTileUpdate(appContext)
                }
        }
        appScope.launch {
            authManager.authState.collect { if (it == AuthState.LoggedOut) playlistIndexRepository.clear() }
        }
        appScope.launch {
            authManager.authState.collect { if (it == AuthState.LoggedOut) AndroidSongListFiles(appContext).deleteSharedFiles() }
        }
        appScope.launch {
            authManager.authState.collect { if (it == AuthState.LoggedOut) playlistOrderSaver.clear() }
        }
        // Für jeden neu gestellten Sleep-Timer die Live-Anzeige starten; sie endet von selbst mit ihm
        appScope.launch {
            sleepTimerManager.state
                .map { timer -> timer.startRealtimeMs.takeIf { timer.isActive } }
                .distinctUntilChanged()
                .collect { if (it != null) SleepTimerService.start(appContext) }
        }
        // Hintergrund-Job für Podcast-Benachrichtigungen über App-Neustarts hinweg synchron halten
        appScope.launch {
            settingsRepository.settings
                .map { it.podcastNotificationsEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    podcastEpisodeMonitor.syncBackgroundSchedule(enabled)
                }
        }
        // Neuerscheinungen nur prüfen, solange der Schalter an und jemand angemeldet ist
        appScope.launch {
            combine(newReleaseNotificationsEnabled, authManager.authState) { enabled, auth ->
                enabled && auth == AuthState.LoggedIn
            }
                .distinctUntilChanged()
                .collect(newReleaseMonitor::syncBackgroundSchedule)
        }
        appScope.launch {
            authManager.authState.collect { if (it == AuthState.LoggedOut) newReleaseMonitor.cancelNotifications() }
        }
        appScope.launch {
            authManager.authState.collect {
                when (it) {
                    AuthState.LoggedIn -> loginReminder.schedule()
                    AuthState.LoggedOut -> loginReminder.clear()
                    AuthState.Loading -> Unit
                }
            }
        }
    }

    private companion object {
        const val IMAGE_REQUESTS_PER_HOST = 16
        const val PLAYBACK_REQUESTS_PER_HOST = 8
    }
}
