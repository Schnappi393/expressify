package com.spotify.expressive.data.remote

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.expressive.domain.playback.PlaybackTruth
import com.spotify.expressive.domain.repository.HasUserMessage
import com.spotify.expressive.data.SpotifyConfig
import com.spotify.expressive.data.api.SpotifyApiService
import com.spotify.expressive.data.api.model.PlayOffset
import com.spotify.expressive.data.api.model.PlayRequest
import com.spotify.expressive.data.api.model.PlaybackDisallowsDto
import com.spotify.expressive.data.api.model.PlaybackStateDto
import com.spotify.expressive.data.api.model.TransferPlaybackRequest
import com.spotify.expressive.data.repository.bestUrl
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.model.DeviceSwitchTarget
import com.spotify.expressive.domain.model.DeviceSwitchTracker
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.PodcastChapter
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.RepeatMode
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.isSamePhoneName
import com.spotify.expressive.domain.repository.AuthState
import com.spotify.expressive.domain.repository.NoActivePlaybackDeviceException
import com.spotify.expressive.domain.repository.PlaybackAlert
import com.spotify.expressive.domain.repository.PlaybackAlertAction
import com.spotify.expressive.domain.repository.PlaybackController
import com.spotify.expressive.domain.repository.PlaybackRestrictionException
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.widget.SpotifyWidgetUpdater
import com.spotify.protocol.client.CallResult
import com.spotify.protocol.client.Subscription
import com.spotify.protocol.types.PlaybackSpeed
import com.spotify.protocol.types.PlayerState
import com.spotify.protocol.types.Repeat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Brücke zum lokalen Spotify App Remote SDK mit nahtlosem Web-API-Fallback.
 *
 * - Verbunden: Steuerbefehle gehen latenzfrei über `SpotifyAppRemote.playerApi`, der Player-Zustand
 *   kommt in Echtzeit über `subscribeToPlayerState()`.
 * - Nicht verbunden: Befehle laufen über `/me/player/...`, der Zustand wird per Polling von
 *   `GET /me/player` aktualisiert.
 */
class SpotifyRemoteManager(
    context: Context,
    private val api: SpotifyApiService,
    private val authState: StateFlow<AuthState>,
    private val settingsFlow: StateFlow<AppSettings>,
    private val scope: CoroutineScope,
    private val clientIdProvider: () -> String,
) : PlaybackController, PlaybackTruth {

    private val appContext = context.applicationContext

    private val lastSongStore = LastSongStore(appContext)

    // Sofort geladen statt im Hintergrund: Schon das erste Bild der App soll den letzten Song zeigen
    private val _playerState = MutableStateFlow(lastSongStore.load() ?: PlayerUiState())
    override val playerState: StateFlow<PlayerUiState> = _playerState.asStateFlow()

    private val _isRemoteConnected = MutableStateFlow(false)
    override val isRemoteConnected: StateFlow<Boolean> = _isRemoteConnected.asStateFlow()

    private val _isRemoteConnecting = MutableStateFlow(false)
    override val isRemoteConnecting: StateFlow<Boolean> = _isRemoteConnecting.asStateFlow()

    private val _needsRemoteAuthorization = MutableStateFlow(false)
    override val needsRemoteAuthorization: StateFlow<Boolean> = _needsRemoteAuthorization.asStateFlow()

    private val _remoteAlerts = MutableSharedFlow<PlaybackAlert>(extraBufferCapacity = 4)
    override val remoteAlerts: SharedFlow<PlaybackAlert> = _remoteAlerts.asSharedFlow()

    private val isForeground = MutableStateFlow(false)
    private val isExternalDeviceActive = MutableStateFlow(false)

    @Volatile
    private var autoReconnectSuppressed = false

    @Volatile
    private var silentReconnectBlockedUntilMs: Long = 0L

    @Volatile
    private var isConnectingInteractive = false

    @Volatile
    private var interactiveAttemptStartedAtMs: Long = 0L

    @Volatile
    private var spotifyLaunchedForWakeAtMs: Long = 0L

    @Volatile
    private var connectionAttemptId: Long = 0L

    @Volatile
    private var activeConnectDeviceId: String? = null

    /** Zuletzt gemeldete Connect-ID dieses Smartphones – spart bei „kein aktives Gerät“ die Gerätesuche. */
    @Volatile
    private var knownPhoneDeviceId: String? = null

    /** Geräte, die in dieser Sitzung mindestens einmal einen Song gemeldet haben. */
    private val trackReportingDeviceIds: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private var silentTrackLookupJob: Job? = null

    @Volatile
    private var lastSilentTrackLookupMs: Long = 0L

    @Volatile
    private var loggedSilentDeviceId: String? = null

    /** Hält während eines Gerätewechsels verspätete Meldungen vom alten Gerät zurück. */
    private val deviceSwitch = DeviceSwitchTracker()

    @Volatile
    private var appRemote: SpotifyAppRemote? = null
    private var playerSubscription: Subscription<PlayerState>? = null
    private var isConnecting = false
    private var connectionTimeoutJob: Job? = null
    private var pollingJob: Job? = null
    private var appRemoteEndWatchdogJob: Job? = null
    private var broadcastRefreshJob: Job? = null
    private var webRefreshJob: Job? = null
    private var optimisticResyncJob: Job? = null
    private var seekResyncJob: Job? = null
    private var truthSyncJob: Job? = null
    private var reconnectJob: Job? = null
    private var connectionProbeJob: Job? = null
    private val pollWakeChannel = Channel<Unit>(Channel.CONFLATED)
    private var spotifyBroadcastReceiver: BroadcastReceiver? = null

    @Volatile
    private var lastWebFetchRealtimeMs: Long = 0L

    @Volatile
    private var lastWebDisallows: PlaybackDisallowsDto? = null

    /** Zählt jede Nutzeraktion; Web-Antworten aus der Zeit davor werden verworfen. */
    private val playbackCommandEpoch = AtomicLong(0L)

    private val optimisticGate = OptimisticPlaybackGate(
        holdMs = OPTIMISTIC_HOLD_MS,
        maxInFlightHoldMs = OPTIMISTIC_MAX_IN_FLIGHT_MS,
    )
    private val reconnectBudget = ReconnectBudget(
        maxAttempts = MAX_RECONNECTS_PER_WINDOW,
        windowMs = SILENT_RECONNECT_COOLDOWN_MS,
    )

    /** Letzte Meldung des SDK, unabhängig davon, ob sie angezeigt wurde – dient als Ausführungsnachweis. */
    private class RemoteReport(val uri: String?, val isPaused: Boolean, val receivedAtMs: Long)

    @Volatile
    private var lastRemoteReport: RemoteReport? = null

    /**
     * Lokale Fallback-Trackliste (nur befüllt, wenn `playTracks` ohne Web API über App Remote
     * gestartet werden musste) – verhindert jegliche Verschmutzung der persistenten Spotify-User-Queue
     * durch `playerApi.queue()`.
     */
    @Volatile
    private var managedFallbackUris: List<String> = emptyList()

    /** Laufende Playlist oder Songliste, siehe [PlaybackSource]. */
    @Volatile
    private var playbackSource: PlaybackSource? = null
    private val sourceStore = PlaybackSourceStore(appContext)

    /** Zählt nur Befehle, die selbst etwas starten oder anhalten – anders als [playbackCommandEpoch]. */
    private val startEpoch = AtomicLong(0L)

    /** Offen, solange ein Gerätewechsel läuft. „Weiter“ und „Zurück“ warten darauf, statt ins Leere zu gehen. */
    @Volatile
    private var runningSwitch: CompletableDeferred<Unit>? = null

    /** Songs, die einem stummen Player nachgereicht wurden, damit er nach dem laufenden Song weiterspielt. */
    @Volatile
    private var queuedOnSilentDevice: List<String> = emptyList()
    private var topUpJob: Job? = null

    /** Der stumme Player kennt nur einzelne Songs statt einer Playlist und braucht deshalb laufend Nachschub. */
    @Volatile
    private var silentDeviceNeedsSongs = false

    @Volatile
    private var activeDeviceName: String? = null

    /** Von Hand eingereihte, noch nicht gespielte Songs. Ein direkter Start leert die Warteschlange des Geräts. */
    @Volatile
    private var userQueuedUris: List<String> = emptyList()
    private var skipRepairJob: Job? = null

    @Volatile
    private var lastSilentSkipUri: String? = null

    @Volatile
    private var lastSilentSkipAtMs: Long = 0L

    /** Zuletzt gezeigter Song aus [playbackSource]; dort geht es nach einem eingereihten Fremdsong weiter. */
    @Volatile
    private var sourceAnchorUri: String? = null

    /** Song auf einem stummen Player, dessen Startzeit nur geschätzt ist. */
    @Volatile
    private var guessedTrackUri: String? = null

    @Volatile
    private var managedFallbackIndex: Int = -1

    private data class EpisodeMetadata(
        val description: String?,
        val htmlDescription: String?,
        val showName: String?,
        val showId: String?,
        val chapters: List<PodcastChapter>,
        val imageUrl: String?,
    )

    private val episodeMetadataCache = java.util.concurrent.ConcurrentHashMap<String, EpisodeMetadata>()

    private fun fetchEpisodeMetadataAsync(episodeId: String) {
        if (episodeMetadataCache.containsKey(episodeId)) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val dto = api.getEpisode(episodeId)
                val desc = dto.description
                val htmlDesc = dto.htmlDescription ?: desc
                val chapters = PodcastChapterParser.parseChapters(desc ?: htmlDesc)
                val meta = EpisodeMetadata(
                    description = desc,
                    htmlDescription = htmlDesc,
                    showName = dto.show?.name,
                    showId = dto.show?.id,
                    chapters = chapters,
                    imageUrl = dto.images.bestUrl() ?: dto.show?.images.bestUrl(),
                )
                episodeMetadataCache[episodeId] = meta
                val current = _playerState.value
                if (current.trackId == episodeId) {
                    _playerState.update { state ->
                        if (state.trackId == episodeId) {
                            state.copy(
                                episodeDescription = desc,
                                episodeHtmlDescription = htmlDesc,
                                podcastShowName = dto.show?.name ?: state.podcastShowName,
                                podcastShowId = dto.show?.id ?: state.podcastShowId,
                                chapters = chapters,
                                coverUrl = state.coverUrl ?: meta.imageUrl,
                            )
                        } else state
                    }
                }
            }
        }
    }

    init {
        scope.launch(Dispatchers.IO) {
            trackReportingDeviceIds += sourceStore.loadReportingDevices()
            sourceStore.loadSource()?.let { stored ->
                if (playbackSource == null) {
                    playbackSource = stored
                    _playerState.value.trackUri?.takeIf { it in stored }?.let { sourceAnchorUri = it }
                }
            }
        }
        scope.launch {
            authState.collect { state ->
                if (state == AuthState.LoggedOut) {
                    playbackSource = null
                    sourceStore.clear()
                    _playerState.value = PlayerUiState()
                    lastSongStore.clear()
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            _playerState
                .distinctUntilChanged { old, new -> old.withoutPosition() == new.withoutPosition() }
                .collect { state -> if (!state.isRemembered) rememberSong(state) }
        }
        scope.launch {
            _playerState.map { it.trackUri }.distinctUntilChanged().collect { uri ->
                if (playbackSource?.contains(uri) == true) sourceAnchorUri = uri
                val queued = userQueuedUris.indexOf(uri)
                if (queued >= 0) userQueuedUris = userQueuedUris.drop(queued + 1)
            }
        }

        // Echtzeit-Synchronisation aller aktiven Home-Screen-Widgets
        scope.launch {
            _playerState.collect { state ->
                SpotifyWidgetUpdater.onPlayerStateChanged(appContext, state)
            }
        }

        // Polling der Web API nur, wenn eingeloggt, im Vordergrund und (App Remote nicht verbunden ODER externes Gerät aktiv).
        // Bei aktiver lokaler App-Remote-Verbindung läuft stattdessen ein lautloser End-of-Track-Watchdog als Sicherheitsnetz.
        scope.launch {
            combine(authState, isForeground, _isRemoteConnected, isExternalDeviceActive) { auth, foreground, remote, external ->
                val active = auth == AuthState.LoggedIn && foreground
                val shouldPoll = active && (!remote || external)
                val shouldWatchRemoteEnd = active && remote && !external
                shouldPoll to shouldWatchRemoteEnd
            }.distinctUntilChanged().collect { (shouldPoll, shouldWatchRemoteEnd) ->
                pollingJob?.cancel()
                pollingJob = if (shouldPoll) scope.launch { pollWebPlayback() } else null

                appRemoteEndWatchdogJob?.cancel()
                appRemoteEndWatchdogJob = if (shouldWatchRemoteEnd) scope.launch { watchAppRemoteTrackEnd() } else null
            }
        }

        // Zurück vom externen Gerät: SDK-Events wurden bis eben ignoriert, daher einmal aktiv nachfragen
        scope.launch {
            isExternalDeviceActive.drop(1).collect { external ->
                if (!external && _isRemoteConnected.value) requestTruthSync()
            }
        }

        // Optionale Broadcast-Nudges der offiziellen Spotify-App (nur im Vordergrund) für verzögerungsfreie Trackwechsel
        scope.launch {
            combine(authState, isForeground) { auth, foreground ->
                auth == AuthState.LoggedIn && foreground
            }.distinctUntilChanged().collect { active ->
                if (active) {
                    registerSpotifyBroadcastReceiver()
                } else {
                    unregisterSpotifyBroadcastReceiver()
                }
            }
        }
    }

    // -------------------------------------------------------------------------------------------
    // Verbindung
    // -------------------------------------------------------------------------------------------

    override fun connect(
        allowAuthView: Boolean,
        activity: Activity?,
        forceBypassCooldown: Boolean,
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post {
                connect(
                    allowAuthView = allowAuthView,
                    activity = activity,
                    forceBypassCooldown = forceBypassCooldown,
                )
            }
            return
        }
        if (!allowAuthView) {
            if (appRemote?.isConnected == true || isConnecting) return
            if (autoReconnectSuppressed) {
                // Stille Hintergrund-Reconnect-Loops unterbinden, solange eine einmalige Nutzer-Autorisierung aussteht
                return
            }
            val nowMs = SystemClock.elapsedRealtime()
            if (!forceBypassCooldown && nowMs < silentReconnectBlockedUntilMs) {
                return
            }
        }

        // Android 17 blockiert Activity-Starts (showAuthView=true) aus Non-Activity-Contexts zwingend!
        val connectContext: Context = if (allowAuthView) {
            if (activity == null) {
                DiagnosticsLogger.logWarn(
                    category = LogCategory.APP_REMOTE,
                    message = "SpotifyAppRemote Freigabe (showAuthView=true) abgebrochen – kein Activity-Context übergeben",
                )
                return
            }
            activity
        } else {
            activity ?: appContext
        }

        if (!SpotifyAppRemote.isSpotifyInstalled(connectContext)) {
            Log.i(TAG, "Offizielle Spotify-App nicht installiert – nutze Web-API-Engine")
            DiagnosticsLogger.logWarn(
                category = LogCategory.APP_REMOTE,
                message = "Offizielle Spotify-App (com.spotify.music) nicht installiert – App Remote nicht verfügbar, Web-API-Fallback aktiv",
            )
            if (!allowAuthView) {
                silentReconnectBlockedUntilMs = SystemClock.elapsedRealtime() + SILENT_RECONNECT_COOLDOWN_MS
            }
            return
        }

        val clientId = SpotifyConfig.normalizeClientId(clientIdProvider())
        if (!SpotifyConfig.isValidClientId(clientId)) {
            _isRemoteConnecting.value = false
            DiagnosticsLogger.logInfo(
                category = LogCategory.APP_REMOTE,
                message = "SpotifyAppRemote nicht gestartet – keine gültige Client-ID konfiguriert",
            )
            return
        }

        val attemptId = ++connectionAttemptId
        isConnecting = true
        isConnectingInteractive = allowAuthView
        _isRemoteConnecting.value = true
        if (allowAuthView) {
            interactiveAttemptStartedAtMs = SystemClock.elapsedRealtime()
        }
        val timeoutMs = if (allowAuthView) INTERACTIVE_CONNECT_TIMEOUT_MS else SILENT_CONNECT_TIMEOUT_MS
        DiagnosticsLogger.logInfo(
            category = LogCategory.APP_REMOTE,
            message = "Verbinde mit SpotifyAppRemote (Client-ID ${clientId.take(8)}…, showAuthView=$allowAuthView, context=${connectContext.javaClass.simpleName}, timeout=${timeoutMs}ms)",
        )

        connectionTimeoutJob?.cancel()
        connectionTimeoutJob = scope.launch {
            if (allowAuthView) {
                delay(INTERACTIVE_DIALOG_APPEAR_TIMEOUT_MS)
                if (connectionAttemptId == attemptId && isConnecting && appRemote?.isConnected != true && isForeground.value) {
                    isConnecting = false
                    isConnectingInteractive = false
                    _isRemoteConnecting.value = false
                    DiagnosticsLogger.logWarn(
                        category = LogCategory.APP_REMOTE,
                        message = "Spotify hat innerhalb von ${INTERACTIVE_DIALOG_APPEAR_TIMEOUT_MS}ms keinen Freigabe-Dialog geöffnet (App blieb im Vordergrund)",
                    )
                    _remoteAlerts.tryEmit(
                        PlaybackAlert(
                            message = currentAppStrings.playerTexts.dialogNotOpened,
                            actionLabel = currentAppStrings.errOpenSpotify,
                            action = PlaybackAlertAction.OPEN_SPOTIFY_APP,
                        ),
                    )
                    return@launch
                }
                delay((INTERACTIVE_CONNECT_TIMEOUT_MS - INTERACTIVE_DIALOG_APPEAR_TIMEOUT_MS).coerceAtLeast(1_000L))
            } else {
                delay(timeoutMs)
            }
            if (connectionAttemptId == attemptId && isConnecting && appRemote?.isConnected != true) {
                isConnecting = false
                isConnectingInteractive = false
                _isRemoteConnecting.value = false
                if (!allowAuthView) {
                    silentReconnectBlockedUntilMs = SystemClock.elapsedRealtime() + SILENT_RECONNECT_COOLDOWN_MS
                } else {
                    _remoteAlerts.tryEmit(
                        PlaybackAlert(
                            message = currentAppStrings.playerTexts.remoteTimeout,
                            actionLabel = currentAppStrings.errOpenSpotify,
                            action = PlaybackAlertAction.OPEN_SPOTIFY_APP,
                        ),
                    )
                }
                DiagnosticsLogger.logWarn(
                    category = LogCategory.APP_REMOTE,
                    message = "SpotifyAppRemote Verbindungsversuch Zeitüberschreitung nach ${timeoutMs}ms (showAuthView=$allowAuthView) – isConnecting zurückgesetzt" +
                        if (!allowAuthView) " (Cooldown 60s aktiv)" else "",
                )
            }
        }

        val params = ConnectionParams.Builder(clientId)
            .setRedirectUri(SpotifyConfig.REDIRECT_URI)
            .showAuthView(allowAuthView)
            .build()

        SpotifyAppRemote.connect(connectContext, params, object : Connector.ConnectionListener {
            private var wasEstablished = false

            override fun onConnected(remote: SpotifyAppRemote) {
                if (connectionAttemptId != attemptId) {
                    runCatching { SpotifyAppRemote.disconnect(remote) }
                    return
                }
                // Das SDK meldet sich bei jedem UserStatus-Event erneut – bestehende Verbindung nicht neu aufsetzen
                if (appRemote === remote && _isRemoteConnected.value) return
                wasEstablished = true
                connectionTimeoutJob?.cancel()
                connectionTimeoutJob = null
                isConnecting = false
                isConnectingInteractive = false
                _isRemoteConnecting.value = false
                autoReconnectSuppressed = false
                silentReconnectBlockedUntilMs = 0L
                _needsRemoteAuthorization.value = false
                appRemote = remote
                _isRemoteConnected.value = true
                Log.i(TAG, "App Remote verbunden (showAuthView=$allowAuthView)")
                DiagnosticsLogger.logInfo(
                    category = LogCategory.APP_REMOTE,
                    message = "SpotifyAppRemote erfolgreich verbunden (showAuthView=$allowAuthView)",
                )
                if (allowAuthView) {
                    _remoteAlerts.tryEmit(PlaybackAlert(currentAppStrings.playerTexts.remoteConnectedAlert))
                }
                subscribeToPlayerState(remote)
            }

            override fun onFailure(error: Throwable) {
                if (connectionAttemptId != attemptId) {
                    return
                }
                connectionTimeoutJob?.cancel()
                connectionTimeoutJob = null
                isConnecting = false
                isConnectingInteractive = false
                playerSubscription = null
                appRemote = null
                _isRemoteConnected.value = false
                _isRemoteConnecting.value = false

                val errorClass = error::class.simpleName ?: error.javaClass.simpleName
                val errorMsg = error.message?.takeIf { it.isNotBlank() } ?: "ohne Detailmeldung"
                val isNotLoggedIn = error is com.spotify.android.appremote.api.error.NotLoggedInException ||
                    errorClass.contains("NotLoggedIn", ignoreCase = true)
                val isNotInstalled = error is com.spotify.android.appremote.api.error.CouldNotFindSpotifyApp ||
                    errorClass.contains("CouldNotFindSpotify", ignoreCase = true)
                val isAuthFailure = error is com.spotify.android.appremote.api.error.UserNotAuthorizedException ||
                    error is com.spotify.android.appremote.api.error.AuthenticationFailedException ||
                    errorClass.contains("UserNotAuthorized", ignoreCase = true) ||
                    errorClass.contains("AuthenticationFailed", ignoreCase = true)

                val lostEstablishedConnection = wasEstablished && !isAuthFailure && !isNotLoggedIn && !isNotInstalled
                if (lostEstablishedConnection) {
                    // Spotify-Prozess wurde neu gestartet oder beendet: sofort wieder verbinden statt 60s zu warten
                    wasEstablished = false
                    Log.w(TAG, "App Remote Verbindung verloren ($errorClass) – verbinde neu")
                    DiagnosticsLogger.logInfo(
                        category = LogCategory.APP_REMOTE,
                        message = "SpotifyAppRemote Verbindung verloren ($errorClass: $errorMsg) – automatische Wiederverbindung",
                    )
                    scheduleReconnect()
                    return
                }
                silentReconnectBlockedUntilMs = SystemClock.elapsedRealtime() + SILENT_RECONNECT_COOLDOWN_MS

                if (isAuthFailure) {
                    autoReconnectSuppressed = true
                    _needsRemoteAuthorization.value = true
                    Log.w(TAG, "App Remote erfordert einmalige Autorisierung ($errorClass: $errorMsg) – automatische Reconnects pausiert")
                    DiagnosticsLogger.logInfo(
                        category = LogCategory.APP_REMOTE,
                        message = "App Remote erfordert einmalige Autorisierung ($errorClass: $errorMsg, showAuthView=$allowAuthView) – Web-API-Fallback aktiv, Reconnect-Loop gestoppt",
                    )
                } else {
                    Log.w(TAG, "App Remote Verbindung fehlgeschlagen ($errorClass: $errorMsg)")
                    DiagnosticsLogger.logWarn(
                        category = LogCategory.APP_REMOTE,
                        message = "SpotifyAppRemote Verbindung fehlgeschlagen ($errorClass: $errorMsg, showAuthView=$allowAuthView) – Web-API-Fallback aktiv (Cooldown 60s)",
                        throwable = error,
                    )
                }

                if (allowAuthView) {
                    val alert = when {
                        isNotLoggedIn -> PlaybackAlert(
                            message = currentAppStrings.playerTexts.logInToSpotifyFirst,
                            actionLabel = currentAppStrings.errOpenSpotify,
                            action = PlaybackAlertAction.OPEN_SPOTIFY_APP,
                        )

                        isNotInstalled -> PlaybackAlert(
                            message = currentAppStrings.playerTexts.spotifyNotInstalled,
                        )

                        isAuthFailure -> PlaybackAlert(
                            message = currentAppStrings.playerTexts.remoteNotAuthorized,
                        )

                        else -> PlaybackAlert(
                            message = currentAppStrings.playerTexts.remoteConnectFailed,
                            actionLabel = currentAppStrings.errOpenSpotify,
                            action = PlaybackAlertAction.OPEN_SPOTIFY_APP,
                        )
                    }
                    _remoteAlerts.tryEmit(alert)
                }
            }
        })
    }

    override fun authorizeAppRemote(activity: Activity): Boolean {
        if (!SpotifyAppRemote.isSpotifyInstalled(activity)) {
            DiagnosticsLogger.logWarn(
                category = LogCategory.APP_REMOTE,
                message = "Manuelle App-Remote-Freigabe (showAuthView=true) nicht möglich: Offizielle Spotify-App (com.spotify.music) ist nicht installiert",
            )
            return false
        }
        val nowMs = SystemClock.elapsedRealtime()
        if (isConnecting && isConnectingInteractive && (nowMs - interactiveAttemptStartedAtMs) < INTERACTIVE_TAP_DEBOUNCE_MS) {
            DiagnosticsLogger.logInfo(
                category = LogCategory.APP_REMOTE,
                message = "Manuelle App-Remote-Freigabe läuft bereits – doppelten Tipp ignoriert",
            )
            return true
        }
        val runInteractiveConnect = {
            DiagnosticsLogger.logInfo(
                category = LogCategory.APP_REMOTE,
                message = "Nutzer startet manuelle App-Remote-Freigabe (showAuthView=true, Activity=${activity.javaClass.simpleName})",
            )
            // Laufende stille Hintergrund-Versuche & alte Instanzen sofort abbrechen – nie von isConnecting blockieren lassen
            reconnectJob?.cancel()
            reconnectJob = null
            connectionTimeoutJob?.cancel()
            connectionTimeoutJob = null
            releaseRemote()
            isConnecting = false
            isConnectingInteractive = true
            interactiveAttemptStartedAtMs = SystemClock.elapsedRealtime()
            _isRemoteConnecting.value = true
            autoReconnectSuppressed = false
            silentReconnectBlockedUntilMs = 0L
            connect(allowAuthView = true, activity = activity, forceBypassCooldown = true)
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post(runInteractiveConnect)
        } else {
            runInteractiveConnect()
        }
        return true
    }

    override fun markSpotifyAppLaunchedForWake() {
        spotifyLaunchedForWakeAtMs = SystemClock.elapsedRealtime()
    }

    override fun onAppReturnedToForeground() {
        isForeground.value = true
        val launchedAt = spotifyLaunchedForWakeAtMs
        val nowMs = SystemClock.elapsedRealtime()
        if (launchedAt > 0L && (nowMs - launchedAt) < SPOTIFY_WAKE_WINDOW_MS) {
            spotifyLaunchedForWakeAtMs = 0L
            silentReconnectBlockedUntilMs = 0L
            if (authState.value == AuthState.LoggedIn && !autoReconnectSuppressed) {
                connect(allowAuthView = false, forceBypassCooldown = true)
            }
        } else if (authState.value == AuthState.LoggedIn) {
            connect()
        }
        // Eine im Hintergrund gestorbene Verbindung meldet sich nicht von selbst ab – jetzt prüfen, nicht erst beim ersten Tipp
        probeRemoteConnection()
    }

    override fun disconnect() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { disconnect() }
            return
        }
        connectionAttemptId++
        reconnectJob?.cancel()
        reconnectJob = null
        connectionProbeJob?.cancel()
        connectionProbeJob = null
        optimisticResyncJob?.cancel()
        optimisticResyncJob = null
        truthSyncJob?.cancel()
        truthSyncJob = null
        optimisticGate.clear()
        unregisterSpotifyBroadcastReceiver()
        appRemoteEndWatchdogJob?.cancel()
        appRemoteEndWatchdogJob = null
        broadcastRefreshJob?.cancel()
        broadcastRefreshJob = null
        connectionTimeoutJob?.cancel()
        connectionTimeoutJob = null
        releaseRemote()
        isConnecting = false
        isConnectingInteractive = false
        _isRemoteConnecting.value = false
    }

    /** Gibt die aktuelle App-Remote-Instanz samt Subscription frei. Nur auf dem Main-Thread aufrufen. */
    private fun releaseRemote() {
        val subscription = playerSubscription
        playerSubscription = null
        val remote = appRemote
        appRemote = null
        _isRemoteConnected.value = false
        runCatching { subscription?.cancel() }
        if (remote != null) {
            runCatching { SpotifyAppRemote.disconnect(remote) }
        }
    }

    /**
     * Baut eine verlorene Verbindung mit wachsendem Abstand wieder auf. Läuft nur im Vordergrund; im
     * Hintergrund verbindet der nächste Befehl oder die Rückkehr in die App, ohne Spotify wachzuhalten.
     */
    private fun scheduleReconnect() {
        silentReconnectBlockedUntilMs = 0L
        if (autoReconnectSuppressed || authState.value != AuthState.LoggedIn || !isForeground.value) return
        if (reconnectJob?.isActive == true) return
        if (!reconnectBudget.tryAcquire(SystemClock.elapsedRealtime())) {
            silentReconnectBlockedUntilMs = SystemClock.elapsedRealtime() + SILENT_RECONNECT_COOLDOWN_MS
            DiagnosticsLogger.logWarn(
                category = LogCategory.APP_REMOTE,
                message = "SpotifyAppRemote verliert wiederholt die Verbindung – Web-API übernimmt für 60s",
            )
            return
        }
        reconnectJob = scope.launch(Dispatchers.Main) {
            for (backoffMs in RECONNECT_BACKOFF_MS) {
                delay(backoffMs)
                if (appRemote?.isConnected == true || autoReconnectSuppressed || !isForeground.value) return@launch
                connect(allowAuthView = false, forceBypassCooldown = true)
                _isRemoteConnecting.first { connecting -> !connecting }
                if (_isRemoteConnected.value) return@launch
            }
        }
    }

    /**
     * Fragt Spotify einmal nach dem Player-Zustand. Antwortet die App nicht, ist die Verbindung tot und
     * wird erneuert, bevor der nächste Befehl ins Leere läuft.
     */
    private fun probeRemoteConnection() {
        if (connectionProbeJob?.isActive == true) return
        connectionProbeJob = scope.launch(Dispatchers.Main) {
            val remote = appRemote?.takeIf { it.isConnected } ?: return@launch
            val pulled = pullRemoteState(remote, CONNECTION_PROBE_TIMEOUT_MS)
            if (appRemote !== remote) return@launch
            if (pulled != null) {
                publishRemoteState(pulled)
                return@launch
            }
            DiagnosticsLogger.logWarn(
                category = LogCategory.APP_REMOTE,
                message = "SpotifyAppRemote antwortet nicht mehr – Verbindung wird erneuert",
            )
            connectionAttemptId++
            releaseRemote()
            scheduleReconnect()
        }
    }

    private suspend fun pullRemoteState(
        remote: SpotifyAppRemote,
        timeoutMs: Long = APP_REMOTE_TRANSPORT_TIMEOUT_MS,
    ): PlayerState? = withContext(Dispatchers.Main.immediate) {
        try {
            remote.playerApi.playerState.awaitResult(timeoutMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "App-Remote-PlayerState nicht abrufbar: ${e.message}")
            null
        }
    }

    /** App Remote, sofern verbunden und die Wiedergabe nicht auf einem externen Gerät läuft. */
    private fun localRemoteOrNull(): SpotifyAppRemote? =
        if (isExternalDeviceActive.value) null else appRemote?.takeIf { it.isConnected }

    override val isAwaitingSpotify: Boolean get() = optimisticGate.target != null

    override val isSwitchingDevice: Boolean get() = deviceSwitch.isHolding(SystemClock.elapsedRealtime())

    override fun refreshPlayerState() = requestTruthSync()

    /** Holt den tatsächlichen Zustand, nachdem eine Vorwegnahme verworfen wurde oder unbestätigt blieb. */
    private fun requestTruthSync() {
        truthSyncJob?.cancel()
        truthSyncJob = scope.launch {
            val pulled = localRemoteOrNull()?.let { pullRemoteState(it) }
            if (pulled != null) {
                publishRemoteState(pulled)
            } else {
                fetchWebPlaybackState(force = true)
                pollWakeChannel.trySend(Unit)
            }
        }
    }

    /** Bleibt der vorweggenommene Song unbestätigt, zeigt die UI nach dem Haltefenster wieder die Realität. */
    private fun scheduleOptimisticResync() {
        optimisticResyncJob?.cancel()
        optimisticResyncJob = scope.launch {
            while (true) {
                val remainingMs = optimisticGate.remainingHoldMs(SystemClock.elapsedRealtime())
                if (remainingMs <= 0L) break
                delay(remainingMs.coerceIn(100L, 1_000L))
            }
            if (optimisticGate.finishHold(SystemClock.elapsedRealtime())) requestTruthSync()
        }
    }

    /** Passte nach dem Spulen keine Meldung zur neuen Position, gilt am Ende doch wieder Spotifys Stand. */
    private fun scheduleSeekResync() {
        seekResyncJob?.cancel()
        seekResyncJob = scope.launch {
            delay(OptimisticPlaybackGate.REMOTE_SEEK_HOLD_MS)
            if (optimisticGate.isHolding(SystemClock.elapsedRealtime())) return@launch
            if (optimisticGate.finishHold(SystemClock.elapsedRealtime())) requestTruthSync()
        }
    }

    /**
     * „Zurück“ startet ohne Vorgänger nur den laufenden Song neu. Meldet Spotify kurz nach dem Befehl noch
     * immer diesen Song, war die Vorhersage falsch – dann nicht erst das ganze Haltefenster abwarten.
     */
    private fun verifySkipPreviousSoon(sentAtMs: Long) {
        val epoch = playbackCommandEpoch.get()
        scope.launch {
            delay(SKIP_PREVIOUS_VERIFY_DELAY_MS)
            val target = optimisticGate.target
            if (target == null || playbackCommandEpoch.get() != epoch) return@launch
            val report = lastRemoteReport ?: return@launch
            // Gehört das Ziel zur Playlist, startet repairSkipIfStuck den Song gleich gezielt
            if (playbackSource?.contains(target) == true) return@launch
            if (report.receivedAtMs >= sentAtMs && report.uri != target) {
                optimisticResyncJob?.cancel()
                optimisticGate.clear()
                requestTruthSync()
            }
        }
    }

    override fun setForeground(foreground: Boolean) {
        isForeground.value = foreground
        // Die Position wird sonst nur bei Songwechsel und Pause gespeichert
        if (!foreground) scope.launch(Dispatchers.IO) { rememberSong(_playerState.value) }
    }

    private fun rememberSong(state: PlayerUiState) {
        if (authState.value != AuthState.LoggedOut) lastSongStore.save(state.snapshotPosition())
    }

    override fun syncActiveDevice(devices: List<PlaybackDevice>) {
        val now = SystemClock.elapsedRealtime()
        // Nur eindeutig zuordenbar, wenn genau ein Smartphone gemeldet ist
        knownPhoneDeviceId = devices.singleOrNull { it.type.equals("Smartphone", ignoreCase = true) && !it.isRestricted }?.id
        val active = devices.firstOrNull { it.isActive }
        if (!deviceSwitch.accepts(active?.id, active?.name, active?.type, now)) return
        if (active == null) {
            isExternalDeviceActive.value = false
            if (activeConnectDeviceId != null && devices.none { it.id == activeConnectDeviceId }) {
                activeConnectDeviceId = null
            }
            return
        }
        activeConnectDeviceId = active.id
        isExternalDeviceActive.value = !active.type.equals("Smartphone", ignoreCase = true)
    }

    override suspend fun switchToLocalDevice(activity: Activity?) {
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "switchToLocalDevice()")
        val phone = findThisPhone()
        if (phone != null) {
            try {
                transferToDevice(phone)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val remote = appRemote?.takeIf { it.isConnected } ?: throw e
                if (switchLocallyViaAppRemote(remote)) return
                throw e
            }
        }

        // Spotify führt das Handy gerade nicht als Gerät; App Remote erreicht es trotzdem
        appRemote?.takeIf { it.isConnected }?.let { if (switchLocallyViaAppRemote(it)) return }

        val canWakeLocal = PlaybackOptimisticPolicy.shouldWaitForAppRemoteWake(
            autoReconnectSuppressed = autoReconnectSuppressed,
            isSpotifyInstalled = SpotifyAppRemote.isSpotifyInstalled(activity ?: appContext),
            isRemoteConnected = appRemote?.isConnected == true,
        )
        if (canWakeLocal) {
            connect(allowAuthView = false, activity = activity, forceBypassCooldown = true)
            val remote = withTimeoutOrNull(LOCAL_WAKE_MAX_WAIT_MS) {
                while (appRemote?.isConnected != true) delay(LOCAL_WAKE_POLL_MS)
                appRemote
            }
            if (remote != null && switchLocallyViaAppRemote(remote)) return
            findThisPhone()?.let {
                transferToDevice(it)
                return
            }
        }
        throw NoActivePlaybackDeviceException(currentAppStrings.playerTexts.phoneDormant)
    }

    /** Dieses Handy in Spotifys Geräteliste; bei mehreren Smartphones entscheidet der Name. */
    private suspend fun findThisPhone(): PlaybackDevice? {
        val phones = withContext(Dispatchers.IO) {
            try {
                api.getDevices().devices
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Geräteliste nicht verfügbar: ${e.message}")
                emptyList()
            }
        }.filter { it.id != null && !it.isRestricted && it.type.equals("Smartphone", ignoreCase = true) }
        val names = localPhoneNames(appContext)
        val phone = phones.firstOrNull { isSamePhoneName(it.name, names) } ?: phones.firstOrNull() ?: return null
        return PlaybackDevice(
            id = phone.id!!,
            name = phone.name,
            type = phone.type,
            isActive = phone.isActive,
            volumePercent = phone.volumePercent,
            isRestricted = phone.isRestricted,
            supportsVolume = phone.supportsVolume,
            isPrivateSession = phone.isPrivateSession,
        )
    }

    /** `false`, wenn die Wiedergabe trotz App Remote nicht hier ankam – dann hilft der Weg über die Web API. */
    private suspend fun switchLocallyViaAppRemote(remote: SpotifyAppRemote): Boolean {
        val switch = beginDeviceSwitch(
            target = DeviceSwitchTarget(id = knownPhoneDeviceId, type = "Smartphone"),
            external = false,
        )
        return try {
            withContext(Dispatchers.Main.immediate) {
                remote.connectApi.connectSwitchToLocalDevice().awaitResult()
                remote.playerApi.resume().awaitResult()
            }
            completeDeviceSwitch(switch, awaitDeviceSwitch(switch, checks = DeviceSwitchPolicy.LOCAL_CHECKS))
            restoreQueueIfLost(switch, knownPhoneDeviceId)
            true
        } catch (e: CancellationException) {
            deviceSwitch.cancel(switch.token)
            throw e
        } catch (e: Exception) {
            DiagnosticsLogger.logWarn(
                category = LogCategory.PLAYBACK,
                message = "Wechsel auf dieses Handy über App Remote fehlgeschlagen – versuche Web API",
                throwable = e,
            )
            rollbackDeviceSwitch(switch)
            false
        }
    }

    /** Ein laufender Wechsel samt dem Stand davor, falls er scheitert. */
    private class DeviceSwitch(
        val token: Long,
        val target: DeviceSwitchTarget,
        val epoch: Long,
        val startEpoch: Long,
        val startedAtMs: Long,
        val before: PlayerUiState,
        val previousDeviceId: String?,
        val previousExternal: Boolean,
    ) {
        /** Das Zielgerät hat die Playlist schon mit dem Startbefehl bekommen. */
        @Volatile
        var queueRestored = false

        /** Playlist und Song wurden direkt gestartet statt von Spotify übergeben. */
        @Volatile
        var direct = false

        /** Song und Stelle, an der es auf dem Zielgerät weitergehen soll. */
        @Volatile
        var resumeUri: String? = before.trackUri

        @Volatile
        var resumePositionMs: Long = before.playbackPosition
    }

    /** Letzte Antwort zum Zielgerät; ohne [body] war Spotify nicht erreichbar oder nichts geladen. */
    private class DeviceSwitchResult(val body: PlaybackStateDto?, val capturedAtMs: Long)

    private fun beginDeviceSwitch(target: DeviceSwitchTarget, external: Boolean): DeviceSwitch {
        val nowMs = SystemClock.elapsedRealtime()
        val previousDeviceId = activeConnectDeviceId
        val previousExternal = isExternalDeviceActive.value
        val switch = DeviceSwitch(
            token = deviceSwitch.begin(
                target = target,
                previousDeviceId = previousDeviceId ?: knownPhoneDeviceId.takeIf { !previousExternal },
                nowMs = nowMs,
            ),
            target = target,
            // Antworten, die noch unterwegs sind, beschreiben das alte Gerät
            epoch = playbackCommandEpoch.incrementAndGet(),
            startEpoch = startEpoch.get(),
            startedAtMs = nowMs,
            before = _playerState.value.snapshotPosition(),
            previousDeviceId = previousDeviceId,
            previousExternal = previousExternal,
        )
        stopTopUp()
        skipRepairJob?.cancel()
        activeConnectDeviceId = target.id
        activeDeviceName = target.name
        optimisticGate.expectPaused(false, nowMs)
        optimistic { it.asPlaying() }
        isExternalDeviceActive.value = external
        return switch
    }

    /**
     * Wartet, bis Spotify das Zielgerät als aktiv meldet, und hilft höchstens je einmal nach. Der Song wird
     * dabei nicht neu gestartet, solange Spotify noch eine Wiedergabe kennt – das risse Playlist und
     * Warteschlange ab und ließe die Musik hörbar stocken.
     */
    private suspend fun awaitDeviceSwitch(
        switch: DeviceSwitch,
        checks: Int = DeviceSwitchPolicy.CHECK_DELAYS_MS.size,
        device: PlaybackDevice? = null,
    ): DeviceSwitchResult = withContext(Dispatchers.IO) {
        val progress = DeviceSwitchPolicy.Progress()
        var last: DeviceSwitchResult? = null
        repeat(checks) { index ->
            delay(DeviceSwitchPolicy.CHECK_DELAYS_MS[index])
            val requestStartMs = SystemClock.elapsedRealtime()
            val response = try {
                api.getPlaybackState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Kontrolle nach Gerätewechsel nicht möglich: ${e.message}")
                return@repeat
            }
            if (!response.isSuccessful) return@repeat
            val body = response.body()?.withActiveDevice()
            val active = body?.device
            val result = DeviceSwitchResult(body, requestStartMs + (SystemClock.elapsedRealtime() - requestStartMs) / 2L)
            last = result
            val onTarget = switch.target.matches(active?.id, active?.name, active?.type)
            val userActed = startEpoch.get() != switch.startEpoch
            if (onTarget && userActed) return@withContext result
            // Ein altes Gerät ohne Songangabe heißt nur, dass der Wechsel noch nicht angekommen ist
            val hasContent = body?.item != null || (active != null && !onTarget)
            when (progress.next(onTarget = onTarget, isPlaying = body?.isPlaying == true, hasContent = hasContent)) {
                DeviceSwitchPolicy.Step.DONE -> return@withContext result
                DeviceSwitchPolicy.Step.WAIT -> Unit
                DeviceSwitchPolicy.Step.RESUME -> tryDeviceCommand("Fortsetzen") { api.play(PlayRequest(), active?.id) }
                DeviceSwitchPolicy.Step.RESEND -> if (device != null && switch.direct) {
                    if (!userActed) startOnTarget(switch, device)
                } else if (device != null) {
                    tryDeviceCommand("Erneuter Wechsel") {
                        api.transferPlayback(TransferPlaybackRequest(deviceIds = listOf(device.id), play = !userActed))
                    }
                }

                DeviceSwitchPolicy.Step.START_TRACK -> {
                    if (device != null && !userActed) startOnTarget(switch, device)
                }
            }
        }
        val result = last ?: return@withContext DeviceSwitchResult(body = null, capturedAtMs = SystemClock.elapsedRealtime())
        val active = result.body?.device
        val stillElsewhere = active != null &&
            !switch.target.matches(active.id, active.name, active.type) &&
            (deviceSwitch.isSuperseded(active.id) || switch.target.id == null)
        if (stillElsewhere) {
            throw UserMessageException(
                currentAppStrings.playerTexts.deviceNotResponding.fill(
                    "name" to (switch.target.name ?: currentAppStrings.playerTexts.thisPhone),
                ),
            )
        }
        result
    }

    /** Ergänzt das aktive Gerät aus der Geräteliste, falls die Antwort es zusammen mit dem Song weglässt. */
    private suspend fun PlaybackStateDto.withActiveDevice(): PlaybackStateDto {
        if (device != null || item != null) return this
        return try {
            copy(device = api.getDevices().devices.firstOrNull { it.isActive })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            this
        }
    }

    /**
     * Startet Song und Playlist direkt auf dem Zielgerät. Spotifys eigene Übergabe verliert die Playlist,
     * sobald ein Player beteiligt ist, der sie nicht weitergibt.
     */
    private suspend fun startOnTarget(switch: DeviceSwitch, device: PlaybackDevice): Boolean {
        val uri = switch.resumeUri?.takeIf { it.isNotBlank() } ?: return false
        val elapsedMs = if (switch.before.isPaused) 0L else SystemClock.elapsedRealtime() - switch.startedAtMs
        val positionMs = switch.resumePositionMs + elapsedMs
        if (isSilent(device.id, device.type)) return startOnSilentDevice(device.id, uri, positionMs)
        val inSource = playbackSource?.requestAt(uri, positionMs, MAX_URIS)
        if (inSource != null && tryDeviceCommand("Start mit Playlist") { api.play(inSource, device.id) }) {
            switch.queueRestored = true
            fillQueue(device.id, after = uri, userSongs = userQueuedAfter(uri), withSource = false)
            return true
        }
        return tryDeviceCommand("Start des Songs") { api.play(singleItemRequest(uri, positionMs), device.id) }
    }

    /**
     * Klärt vor dem Wechsel, welcher Song wo weiterlaufen soll und aus welcher Playlist er stammt.
     * `true`, wenn das genau genug bekannt ist, um direkt auf dem Zielgerät zu starten.
     */
    private suspend fun prepareSwitch(switch: DeviceSwitch, device: PlaybackDevice): Boolean {
        val shown = switch.before.trackUri?.takeIf { it.isNotBlank() }
        val leavingSilent = switch.previousExternal && isSilent(switch.previousDeviceId, type = null)
        // Ein nur gemerkter Song darf nicht starten, solange vielleicht längst ein anderer läuft
        val isConfirmed = !switch.before.isRemembered
        var positionKnown = isConfirmed
        if (leavingSilent) {
            val queue = withTimeoutOrNull(SILENT_QUEUE_TIMEOUT_MS) { queueOrNull() }
            val playing = queue?.currentlyPlaying?.uri
            if (playing != null && playing != shown) {
                switch.resumeUri = playing
                switch.resumePositionMs = 0L
                positionKnown = false
            } else {
                positionKnown = isConfirmed && shown != null && shown != guessedTrackUri && !switch.before.isPastEnd(SystemClock.elapsedRealtime())
            }
            val uri = switch.resumeUri
            if (uri != null && playbackSource?.contains(uri) != true) {
                val upcoming = queue?.queue?.mapNotNull { it.uri }?.filter { it != uri }.orEmpty()
                if (upcoming.isNotEmpty()) updateSource(PlaybackSource(null, listOf(uri) + upcoming))
            }
        } else if (shown != null) {
            // In der Spotify-App kann inzwischen eine andere Playlist gestartet worden sein
            val context = currentContextUri(shown)?.takeIf(PlaybackSource::isRestartableContext)
            val source = playbackSource
            if (context != null && (source == null || shown !in source || (source.contextUri != null && source.contextUri != context))) {
                updateSource(PlaybackSource(context, listOf(shown)))
            }
        }
        val involvesSilentDevice = leavingSilent || isSilent(device.id, device.type)
        val direct = involvesSilentDevice && positionKnown && playbackSource?.contains(switch.resumeUri) == true
        DiagnosticsLogger.logInfo(
            LogCategory.PLAYBACK,
            "Wechselplan: direkt=$direct, stummer Player=$involvesSilentDevice, Position bekannt=$positionKnown, " +
                "Song=${switch.resumeUri}, Quelle=${playbackSource?.contextUri ?: "Liste"} (${playbackSource?.trackUris?.size ?: 0})",
        )
        return direct
    }

    // ------------------------------------------------------------------ Player ohne Songangabe

    /** Player, die Spotify ihren Song nicht nennen. Unbekannte Geräte gelten bis zur ersten Meldung als solche. */
    private fun isSilent(deviceId: String?, type: String?): Boolean =
        !type.equals("Smartphone", ignoreCase = true) && (deviceId == null || deviceId !in trackReportingDeviceIds)

    private fun silentDeviceIdOrNull(): String? =
        activeConnectDeviceId?.takeIf { isExternalDeviceActive.value && isSilent(it, type = null) }

    /**
     * Solche Player nehmen eine Playlist an, aus einer freien Songliste aber nur den ersten Song. Die nächsten
     * Songs werden deshalb einzeln nachgereicht.
     */
    private suspend fun startOnSilentDevice(deviceId: String, uri: String, positionMs: Long): Boolean {
        stopTopUp()
        val inContext = playbackSource?.contextRequestAt(uri, positionMs)
        val started = inContext != null && tryDeviceCommand("Start in der Playlist") { api.play(inContext, deviceId) }
        if (!started && !tryDeviceCommand("Start als Songliste") { api.play(listFrom(uri, positionMs), deviceId) }) {
            return false
        }
        guessedTrackUri = null
        startSilentClock()
        silentDeviceNeedsSongs = !started
        fillQueue(deviceId, after = uri, userSongs = userQueuedAfter(uri), withSource = !started)
        return true
    }

    private fun listFrom(uri: String, positionMs: Long): PlayRequest {
        val songs = playbackSource?.let { it.following(uri.takeIf(it::contains) ?: sourceAnchorUri, MAX_URIS - 1) }.orEmpty()
        if (songs.isEmpty()) return singleItemRequest(uri, positionMs)
        return PlayRequest(uris = listOf(uri) + songs, positionMs = positionMs.takeIf { it > 0L })
    }

    /** Ohne Rückmeldung vom Gerät läuft die Position ab dem Startbefehl. */
    private fun startSilentClock() {
        val nowMs = SystemClock.elapsedRealtime()
        optimistic { if (!it.isPaused && it.positionTimestamp <= POSITION_AWAITING_START) it.copy(positionTimestamp = nowMs) else it }
    }

    private fun noteNewStart() {
        startEpoch.incrementAndGet()
        guessedTrackUri = null
        userQueuedUris = emptyList()
        stopTopUp()
    }

    private fun stopTopUp() {
        topUpJob?.cancel()
        queuedOnSilentDevice = emptyList()
        silentDeviceNeedsSongs = false
        lastSilentSkipUri = null
    }

    private fun userQueuedAfter(uri: String): List<String> = userQueuedUris.drop(userQueuedUris.indexOf(uri) + 1)

    /** Reicht nach einem Startbefehl die eingereihten Songs nach und bei [withSource] auch die nächsten der Liste. */
    private fun fillQueue(
        deviceId: String,
        after: String,
        userSongs: List<String> = emptyList(),
        withSource: Boolean = true,
        delayMs: Long = TOP_UP_DELAY_MS,
    ) {
        val source = playbackSource?.takeIf { withSource }
        val anchor = after.takeIf { source?.contains(it) == true } ?: sourceAnchorUri
        val sourceSongs = source?.following(anchor, SILENT_QUEUE_SIZE - queuedOnSilentDevice.size).orEmpty()
        if (userSongs.isEmpty() && sourceSongs.isEmpty()) return
        topUpJob?.cancel()
        topUpJob = scope.launch(Dispatchers.IO) {
            // Erst wenn der Song läuft; ein Startbefehl leert die Warteschlange des Players
            delay(delayMs)
            for (song in userSongs) {
                if (!queueOnDevice(song, deviceId)) return@launch
            }
            if (sourceSongs.isEmpty() || reportsItsTrack(deviceId)) return@launch
            for (song in sourceSongs) {
                if (!queueOnDevice(song, deviceId)) break
                queuedOnSilentDevice = queuedOnSilentDevice + song
            }
            DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "Nachgereichte Songs: ${queuedOnSilentDevice.size}")
        }
    }

    /** Geräte, die ihren Song nennen, haben die ganze Liste übernommen und brauchen keine Hilfe. */
    private suspend fun reportsItsTrack(deviceId: String): Boolean = deviceId in trackReportingDeviceIds || try {
        val body = api.getPlaybackState().body()
        body?.item != null && body.device?.id == deviceId
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        true
    }

    private suspend fun queueOnDevice(uri: String, deviceId: String): Boolean {
        val accepted = try {
            ServerErrorRetry.send(
                delaysMs = ServerErrorRetry.BACKGROUND_DELAYS_MS,
                wasExecuted = { isInQueue(uri) },
            ) { api.addToQueue(uri = uri, deviceId = deviceId) }.isSuccessful
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Song konnte nicht nachgereicht werden: ${e.message}")
            false
        }
        delay(TOP_UP_GAP_MS)
        return accepted
    }

    private suspend fun isInQueue(uri: String): Boolean? = queueOrNull()?.queue?.any { it.uri == uri }

    /** Was das aktive Gerät gerade spielt; stumme Player verraten es nur über die Warteschlange. */
    private suspend fun playingUriOrNull(): String? = try {
        api.getPlaybackState().body()?.item?.uri
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    } ?: queueOrNull()?.currentlyPlaying?.uri

    /** Ob ein mit Serverfehler beantwortetes „Weiter“ oder „Zurück“ trotzdem gewirkt hat. */
    private suspend fun wasSkipExecuted(before: String?, target: String?): Boolean? {
        val playing = playingUriOrNull() ?: return null
        return playing == target || (before != null && playing != before)
    }


    /** Der Player ist von selbst weitergegangen: Vorrat wieder auffüllen. */
    private fun onSilentDeviceAdvanced(uri: String) {
        val queued = queuedOnSilentDevice
        val index = queued.indexOf(uri)
        // Kam zuletzt kein Song mehr an, hier neu ansetzen
        val ranDry = queued.isEmpty() && silentDeviceNeedsSongs
        if (index < 0 && !ranDry) return
        val rest = queued.drop(index + 1)
        queuedOnSilentDevice = rest
        val deviceId = silentDeviceIdOrNull() ?: return
        if (topUpJob?.isActive == true) return
        if (rest.size < SILENT_QUEUE_REFILL_BELOW) fillQueue(deviceId, after = rest.lastOrNull() ?: uri, delayMs = 0L)
    }

    /** Startet den gewünschten Song gezielt, weil „Weiter“ auf solchen Playern nur im besten Fall ankommt. */
    private suspend fun skipOnSilentDevice(step: Int): Boolean {
        val deviceId = silentDeviceIdOrNull() ?: return false
        val source = playbackSource ?: return false
        val shown = _playerState.value.trackUri
        val expected = optimisticGate.target
        if (expected == null && _playerState.value.isRemembered) return false
        // Ohne Vorgabe kennt bei Zufallswiedergabe oder eingereihten Songs nur der Player den nächsten
        if (expected == null && (_playerState.value.isShuffling || (step > 0 && userQueuedUris.isNotEmpty()))) return false
        val anchor = shown.takeIf { it in source } ?: sourceAnchorUri
        val wanted = expected
            ?: (if (step < 0 && previousRestartsSong()) anchor else source.neighbor(anchor, step))
            ?: return false
        // Schnelles Mehrfach-Tippen: Der erste Befehl hat schon den zuletzt angezeigten Song gestartet
        val nowMs = SystemClock.elapsedRealtime()
        if (expected != null && wanted == lastSilentSkipUri && nowMs - lastSilentSkipAtMs < SILENT_SKIP_REPEAT_MS) return true
        playbackCommandEpoch.incrementAndGet()
        val sentStartEpoch = startEpoch.incrementAndGet()
        var started = false
        trackingTrackChange {
            withContext(Dispatchers.IO) {
                started = startOnSilentDevice(deviceId, wanted, positionMs = 0L) ||
                    // Trotz Fehlermeldung angekommen? Dann nicht noch einmal weiterschalten
                    (wanted != shown && queueOrNull()?.currentlyPlaying?.uri == wanted)
            }
        }
        // Inzwischen gilt ein neuerer Befehl, z. B. Pause
        if (!started && startEpoch.get() != sentStartEpoch) return true
        if (!started) return false
        lastSilentSkipUri = wanted
        lastSilentSkipAtMs = SystemClock.elapsedRealtime()
        // Titel und Cover des neuen Songs sind noch unbekannt
        if (expected == null) scope.launch {
            delay(SKIP_REPAIR_DELAY_MS)
            lastSilentTrackLookupMs = 0L
            pollWakeChannel.trySend(Unit)
        }
        return true
    }

    /** „Zurück“ springt mitten im Song nur an dessen Anfang, z. B. aus dem Widget. */
    private fun previousRestartsSong(): Boolean {
        val state = _playerState.value
        return optimisticGate.target == null && state.snapshotPosition().playbackPosition >= PREVIOUS_RESTARTS_AFTER_MS
    }

    /** Wartet einen laufenden Gerätewechsel ab, damit der Sprung auf dem richtigen Gerät ankommt. */
    private suspend fun awaitRunningSwitch() {
        val running = runningSwitch ?: return
        withTimeoutOrNull(SKIP_SWITCH_WAIT_MS) { running.await() }
    }

    private fun songBeforeSkip(reportedUri: String?, shownUri: String?): String? =
        reportedUri?.takeIf { localRemoteOrNull() != null } ?: shownUri ?: optimisticGate.uriBefore

    /**
     * Prüft kurz nach „Weiter“ oder „Zurück“ auf dem Handy, ob wirklich ein anderer Song läuft. Hat die
     * Spotify-App keine Warteschlange, bliebe sonst derselbe Song stehen.
     */
    private fun repairSkipIfStuck(priorUri: String?, step: Int) {
        val source = playbackSource ?: return
        val shuffling = _playerState.value.isShuffling
        val wanted = optimisticGate.target ?: source.neighbor(priorUri, step).takeIf { !shuffling } ?: return
        if (priorUri == null || wanted == priorUri || wanted !in source) return
        val epoch = playbackCommandEpoch.get()
        skipRepairJob?.cancel()
        skipRepairJob = scope.launch {
            delay(SKIP_REPAIR_DELAY_MS)
            fun outdated() = playbackCommandEpoch.get() != epoch || isExternalDeviceActive.value || _playerState.value.isPaused
            if (outdated()) return@launch
            val actual = if (localRemoteOrNull() != null) {
                lastRemoteReport?.uri
            } else {
                withContext(Dispatchers.IO) {
                    try {
                        api.getPlaybackState().body()?.item?.uri
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                }
            } ?: return@launch
            if (actual == wanted) return@launch
            if (actual != priorUri) {
                val queue = withContext(Dispatchers.IO) { queueOrNull() } ?: return@launch
                if (actual in source || !source.isQueueLost(actual, null, queue.queue.mapNotNull { it.uri })) return@launch
            }
            if (outdated()) return@launch
            val request = source.requestAt(wanted, 0L, MAX_URIS) ?: return@launch
            DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "Sprung ohne Wirkung – starte $wanted aus der Playlist")
            try {
                trackingTrackChange {
                    withContext(Dispatchers.IO) {
                        withActiveDevice(allowRestrictionRecovery = true) { deviceId -> api.play(request, deviceId) }
                    }
                }
                refreshWebStateSoon(expectedUri = wanted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DiagnosticsLogger.logWarn(LogCategory.PLAYBACK, "Playlist ließ sich nicht wiederherstellen", throwable = e)
            }
        }
    }

    /** Zufall und Wiederholung hängen am Gerät und gehen beim direkten Start nicht mit über. */
    private suspend fun applyModes(switch: DeviceSwitch, device: PlaybackDevice, body: PlaybackStateDto?) {
        if (startEpoch.get() != switch.startEpoch) return
        val reported = body?.takeIf { it.item != null }
        val repeat = when (switch.before.repeatMode) {
            RepeatMode.OFF -> "off"
            RepeatMode.ALL -> "context"
            RepeatMode.ONE -> "track"
        }
        if (reported?.shuffleState != switch.before.isShuffling) {
            tryDeviceCommand("Zufallswiedergabe") { api.setShuffle(switch.before.isShuffling, device.id) }
        }
        if (reported?.repeatState != repeat) {
            tryDeviceCommand("Wiederholung") { api.setRepeat(repeat, device.id) }
        }
    }

    private suspend fun queueOrNull() = try {
        api.getQueue()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.d(TAG, "Warteschlange nicht verfügbar: ${e.message}")
        null
    }

    /**
     * Zurück auf dem Handy: Fehlt der Spotify-App die restliche Playlist, wird sie an derselben Stelle neu
     * gestartet. Sonst hätten „Weiter“ und „Zurück“ kein Ziel und nach dem Song wäre Schluss.
     */
    private suspend fun restoreQueueIfLost(switch: DeviceSwitch, deviceId: String?) {
        val source = playbackSource
        if (!switch.previousExternal || switch.queueRestored || source == null) return
        // Player, die Spotify keinen Song nennen, geben erfahrungsgemäß auch die Warteschlange nicht weiter
        val fromSilentDevice = isSilent(switch.previousDeviceId, type = null)
        withContext(Dispatchers.IO) {
            var lostReads = 0
            repeat(QUEUE_CHECKS) {
                delay(QUEUE_CHECK_DELAY_MS)
                if (!deviceSwitch.isCurrent(switch.token) || startEpoch.get() != switch.startEpoch) return@withContext
                val body = try {
                    api.getPlaybackState().body()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, "Warteschlange nach Gerätewechsel nicht prüfbar: ${e.message}")
                    null
                }
                val readAtMs = SystemClock.elapsedRealtime()
                val playingUri = body?.item?.uri
                if (playingUri == null || !body.isPlaying || body.device?.type.equals("Smartphone", ignoreCase = true).not()) {
                    return@repeat
                }
                if (playingUri !in source) return@withContext
                val queueUris = if (fromSilentDevice) emptyList() else queueOrNull()?.queue?.mapNotNull { it.uri } ?: return@repeat
                if (!source.isQueueLost(playingUri, body.context?.uri, queueUris)) return@withContext
                lostReads++
                if (!fromSilentDevice && lostReads < 2) return@repeat
                val positionMs = (body.progressMs ?: 0L) + (SystemClock.elapsedRealtime() - readAtMs)
                val request = source.requestAt(playingUri, positionMs, MAX_URIS) ?: return@withContext
                if (source.contextUri != null && switch.before.isShuffling && !body.shuffleState) {
                    tryDeviceCommand("Zufallswiedergabe") { api.setShuffle(true, deviceId) }
                }
                if (tryDeviceCommand("Playlist wiederhergestellt") { api.play(request, deviceId ?: body.device?.id) }) {
                    switch.queueRestored = true
                    pollWakeChannel.trySend(Unit)
                    return@withContext
                }
            }
        }
    }

    /** Die laufende Playlist, solange Spotify sie noch kennt. Darf den Wechsel nicht spürbar aufhalten. */
    private suspend fun currentContextUri(trackUri: String?): String? {
        if (trackUri.isNullOrBlank()) return null
        return withTimeoutOrNull(CONTEXT_LOOKUP_TIMEOUT_MS) {
            try {
                api.getPlaybackState().body()?.takeIf { it.item?.uri == trackUri }?.context?.uri
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    private suspend fun tryDeviceCommand(label: String, block: suspend () -> retrofit2.Response<Unit>): Boolean {
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "Gerätebefehl: $label")
        val sentStartEpoch = startEpoch.get()
        return try {
            ServerErrorRetry.send(isObsolete = { startEpoch.get() != sentStartEpoch }, block = block).isSuccessful
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "$label fehlgeschlagen: ${e.message}")
            false
        }
    }

    private fun completeDeviceSwitch(switch: DeviceSwitch, result: DeviceSwitchResult) {
        if (!deviceSwitch.isCurrent(switch.token)) return
        deviceSwitch.confirm(switch.token, SystemClock.elapsedRealtime())
        val active = result.body?.device
        // Zwischenzeitliche Befehle können die Zuordnung zurückgesetzt haben
        if (active != null) {
            activeConnectDeviceId = active.id?.takeIf { !active.isRestricted }
            isExternalDeviceActive.value = !active.type.equals("Smartphone", ignoreCase = true)
        }
        if (playbackCommandEpoch.get() == switch.epoch) {
            if (localRemoteOrNull() != null) {
                requestTruthSync()
            } else if (result.body != null) {
                applyWebPlaybackState(result.body, result.capturedAtMs)
            }
        }
        pollWakeChannel.trySend(Unit)
    }

    /** Stellt den Stand vor dem Wechsel wieder her, sofern kein neuerer Wechsel läuft. */
    private fun rollbackDeviceSwitch(switch: DeviceSwitch) {
        if (!deviceSwitch.cancel(switch.token)) return
        activeConnectDeviceId = switch.previousDeviceId
        isExternalDeviceActive.value = switch.previousExternal
        if (playbackCommandEpoch.get() == switch.epoch) {
            optimisticGate.expectPaused(switch.before.isPaused, SystemClock.elapsedRealtime())
            _playerState.update { current ->
                if (current.trackUri == switch.before.trackUri && switch.before.isPaused) {
                    current.copy(
                        isPaused = true,
                        playbackPosition = switch.before.playbackPosition,
                        positionTimestamp = switch.before.positionTimestamp,
                    )
                } else {
                    current
                }
            }
        }
        requestTruthSync()
    }

    private fun singleItemRequest(uri: String, positionMs: Long): PlayRequest {
        val isSingle = uri.startsWith("spotify:track:") || uri.startsWith("spotify:episode:")
        return PlayRequest(
            uris = if (isSingle) listOf(uri) else null,
            contextUri = if (isSingle) null else uri,
            positionMs = positionMs.takeIf { it > 0L },
        )
    }

    private fun subscribeToPlayerState(remote: SpotifyAppRemote) {
        playerSubscription?.cancel()
        val subscription = remote.playerApi.subscribeToPlayerState()
        playerSubscription = subscription
        subscription.setEventCallback { state ->
            // Ausschließlich Zustand spiegeln – keinerlei eigene play()/skip()-Eingriffe bei Track-Wechseln,
            // damit Spotifys native Gapless-Audio-Engine lückenlos arbeitet.
            publishRemoteState(state)
        }
        subscription.setErrorCallback { error ->
            Log.w(TAG, "PlayerState-Subscription beendet", error)
            if (playerSubscription === subscription && appRemote === remote) {
                // Ohne Subscription käme kein Songwechsel mehr an, obwohl die Verbindung noch als aktiv gilt
                connectionAttemptId++
                releaseRemote()
                scheduleReconnect()
            }
        }
    }

    /** Übernimmt eine App-Remote-Meldung, sofern sie nicht noch den Stand vor der letzten Nutzeraktion zeigt. */
    private fun publishRemoteState(state: PlayerState): Boolean {
        val nowMs = SystemClock.elapsedRealtime()
        val uri = state.track?.uri
        lastRemoteReport = RemoteReport(uri = uri, isPaused = state.isPaused, receivedAtMs = nowMs)
        if (isExternalDeviceActive.value) return false
        // Bei der Übergabe an dieses Handy meldet Spotify kurz „pausiert“, bevor der Ton hier ankommt
        if (state.isPaused && deviceSwitch.isPending(nowMs)) return false
        val verdict = optimisticGate.evaluateRemoteState(
            uri = uri,
            positionMs = state.playbackPosition,
            isPaused = state.isPaused,
            nowMs = nowMs,
        )
        if (verdict == OptimisticPlaybackGate.RemoteVerdict.REJECT) return false
        val keepPosition = verdict == OptimisticPlaybackGate.RemoteVerdict.ACCEPT_KEEP_POSITION
        val incoming = state.toUiState()
        _playerState.update { current ->
            // Frisch gestartet kennt die Spotify-App oft noch keinen Song. Der letzte bleibt dann sichtbar
            if (!incoming.hasTrack && current.hasTrack) {
                return@update current.snapshotPosition().copy(isPaused = true, engine = PlaybackEngine.NONE)
            }
            val merged = if (keepPosition && current.trackUri == incoming.trackUri) {
                incoming.copy(
                    playbackPosition = current.playbackPosition,
                    positionTimestamp = current.positionTimestamp,
                )
            } else {
                incoming
            }
            merged.withStableCover(current)
        }
        return true
    }

    private fun PlayerUiState.withStableCover(current: PlayerUiState): PlayerUiState {
        val stable = PlaybackOptimisticPolicy.stableCoverUrl(
            sameTrack = trackUri != null && trackUri == current.trackUri,
            currentUrl = current.coverUrl,
            incomingUrl = coverUrl,
        )
        return if (stable == coverUrl) this else copy(coverUrl = stable)
    }

    private fun PlayerState.toUiState(): PlayerUiState {
        val t = track
        val options = playbackOptions
        val restrictions = playbackRestrictions
        val isPodcast = t?.isPodcast == true || t?.isEpisode == true || t?.uri?.startsWith("spotify:episode:") == true
        val epId = if (isPodcast) SpotifyConfig.idFromUri(t.uri) else null
        if (isPodcast && epId != null) {
            fetchEpisodeMetadataAsync(epId)
        }
        val cachedMeta = epId?.let { episodeMetadataCache[it] }

        val resolvedArtistRefs = if (isPodcast) {
            emptyList()
        } else {
            val fromList = t?.artists.orEmpty().mapNotNull { a ->
                val aName = a?.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val aUri = a.uri?.takeIf { it.isNotBlank() } ?: ""
                val aId = SpotifyConfig.idFromUri(aUri).orEmpty()
                PlayerArtistRef(id = aId, name = aName, uri = aUri)
            }
            if (fromList.isNotEmpty()) {
                fromList.distinctBy { it.id.ifBlank { it.name.lowercase() } }
            } else {
                val primaryName = t?.artist?.name?.trim()?.takeIf { it.isNotEmpty() }
                if (primaryName != null) {
                    val primaryUri = t.artist.uri.orEmpty()
                    listOf(
                        PlayerArtistRef(
                            id = SpotifyConfig.idFromUri(primaryUri).orEmpty(),
                            name = primaryName,
                            uri = primaryUri,
                        ),
                    )
                } else {
                    emptyList()
                }
            }
        }

        return PlayerUiState(
            trackUri = t?.uri,
            trackId = SpotifyConfig.idFromUri(t?.uri),
            title = t?.name.orEmpty(),
            artist = if (isPodcast) (cachedMeta?.showName ?: t.album?.name.orEmpty().ifBlank { t.artist?.name.orEmpty() })
                     else (t?.artists?.mapNotNull { it.name }?.filter { it.isNotBlank() }?.joinToString(", ")?.ifBlank { null } ?: t?.artist?.name.orEmpty()),
            artistRefs = resolvedArtistRefs,
            album = if (isPodcast) (cachedMeta?.showName ?: t.album?.name.orEmpty()) else t?.album?.name.orEmpty(),
            albumUri = t?.album?.uri,
            coverUrl = SpotifyConfig.imageUriToUrl(t?.imageUri?.raw)
                ?: cachedMeta?.imageUrl
                ?: t?.uri?.takeIf { it.startsWith("spotify:track:") },
            isPaused = isPaused,
            playbackPosition = playbackPosition,
            duration = t?.duration ?: 0L,
            isShuffling = options?.isShuffling ?: false,
            repeatMode = when (options?.repeatMode) {
                Repeat.ONE -> RepeatMode.ONE
                Repeat.ALL -> RepeatMode.ALL
                else -> RepeatMode.OFF
            },
            engine = PlaybackEngine.APP_REMOTE,
            positionTimestamp = SystemClock.elapsedRealtime(),
            playbackSpeed = playbackSpeed,
            canSkipNext = restrictions?.canSkipNext ?: true,
            canSkipPrevious = restrictions?.canSkipPrev ?: true,
            canSeek = restrictions?.canSeek ?: true,
            isPodcastEpisode = isPodcast,
            episodeDescription = cachedMeta?.description,
            episodeHtmlDescription = cachedMeta?.htmlDescription,
            podcastShowName = cachedMeta?.showName ?: t?.album?.name.orEmpty(),
            podcastShowId = cachedMeta?.showId,
            chapters = cachedMeta?.chapters.orEmpty(),
        )
    }

    // -------------------------------------------------------------------------------------------
    // Steuerbefehle (App Remote first, Web API fallback)
    // -------------------------------------------------------------------------------------------

    override fun applyOptimisticTrack(track: Track, startPositionMs: Long) {
        val now = SystemClock.elapsedRealtime()
        playbackCommandEpoch.incrementAndGet()
        val prev = _playerState.value
        optimisticGate.begin(track.uri, prev, now, startPositionMs)
        _playerState.value = prev.copy(
            trackUri = track.uri,
            trackId = track.id,
            title = track.name,
            artist = track.artistLine,
            artistRefs = track.artists.map { PlayerArtistRef(id = "", name = it, uri = "") },
            album = track.albumName,
            albumUri = track.albumUri,
            coverUrl = track.imageUrl,
            isPaused = false,
            playbackPosition = startPositionMs.coerceAtLeast(0L),
            duration = track.durationMs,
            engine = if (_isRemoteConnected.value && !isExternalDeviceActive.value) PlaybackEngine.APP_REMOTE else PlaybackEngine.WEB_API,
            positionTimestamp = POSITION_AWAITING_START,
            isPodcastEpisode = false,
            episodeDescription = null,
            episodeHtmlDescription = null,
            podcastShowName = null,
            podcastShowId = null,
            chapters = emptyList(),
        )
        pollWakeChannel.trySend(Unit)
        scheduleOptimisticResync()
    }

    override fun applyOptimisticEpisode(episode: PodcastEpisode, startPositionMs: Long) {
        val now = SystemClock.elapsedRealtime()
        playbackCommandEpoch.incrementAndGet()
        val prev = _playerState.value
        optimisticGate.begin(episode.uri, prev, now, startPositionMs)
        _playerState.value = prev.copy(
            trackUri = episode.uri,
            trackId = episode.id,
            title = episode.name,
            artist = episode.showName.orEmpty().ifBlank { "Podcast" },
            artistRefs = emptyList(),
            album = episode.showName.orEmpty(),
            albumUri = null,
            coverUrl = episode.imageUrl,
            isPaused = false,
            playbackPosition = startPositionMs.coerceAtLeast(0L),
            duration = episode.durationMs,
            engine = if (_isRemoteConnected.value && !isExternalDeviceActive.value) PlaybackEngine.APP_REMOTE else PlaybackEngine.WEB_API,
            positionTimestamp = POSITION_AWAITING_START,
            isPodcastEpisode = true,
            podcastShowName = episode.showName,
            podcastShowId = episode.showId,
        )
        pollWakeChannel.trySend(Unit)
        scheduleOptimisticResync()
    }

    override fun revertOptimisticState() {
        optimisticResyncJob?.cancel()
        optimisticGate.rollback()?.let { previous -> _playerState.value = previous }
        // Ob der bisherige Song noch läuft, weiß nur Spotify – nachfragen statt pauschal „pausiert“ anzuzeigen
        requestTruthSync()
    }

    override suspend fun playUri(uri: String) {
        if (uri.isBlank()) {
            DiagnosticsLogger.logWarn(LogCategory.PLAYBACK, "playUri() mit leerer URI ignoriert")
            return
        }
        playbackCommandEpoch.incrementAndGet()
        noteNewStart()
        managedFallbackUris = emptyList()
        managedFallbackIndex = -1
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "playUri($uri)")
        executeTrackChange(
            expectedUri = uri,
            wasApplied = { report -> report.uri == uri && !report.isPaused },
            remote = { it.playerApi.play(uri).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS) },
            web = {
                val body = if (uri.startsWith("spotify:track:") || uri.startsWith("spotify:episode:")) {
                    PlayRequest(uris = listOf(uri))
                } else {
                    PlayRequest(contextUri = uri)
                }
                withActiveDevice(allowRestrictionRecovery = true) { deviceId -> api.play(body, deviceId) }
            },
        )
    }

    override suspend fun playQueuedTrackNow(uri: String) {
        if (uri.isBlank()) {
            DiagnosticsLogger.logWarn(LogCategory.PLAYBACK, "playQueuedTrackNow() mit leerer URI ignoriert")
            return
        }
        playbackCommandEpoch.incrementAndGet()
        noteNewStart()
        managedFallbackUris = emptyList()
        managedFallbackIndex = -1
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "playQueuedTrackNow($uri)")
        executeTrackChange(
            expectedUri = uri,
            wasApplied = { report -> report.uri == uri && !report.isPaused },
            remote = { it.playerApi.play(uri).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS) },
            web = {
                val body = PlayRequest(uris = listOf(uri))
                withActiveDevice(allowRestrictionRecovery = true) { deviceId -> api.play(body, deviceId) }
            },
        )
    }

    override suspend fun playUriWithPosition(uri: String, positionMs: Long) {
        if (uri.isBlank()) {
            DiagnosticsLogger.logWarn(LogCategory.PLAYBACK, "playUriWithPosition() mit leerer URI ignoriert")
            return
        }
        playbackCommandEpoch.incrementAndGet()
        noteNewStart()
        managedFallbackUris = emptyList()
        managedFallbackIndex = -1
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "playUriWithPosition($uri, pos=$positionMs)")
        executeTrackChange(
            expectedUri = uri,
            remote = { remote ->
                remote.playerApi.play(uri).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS)
                if (positionMs > 0L) {
                    delay(120L)
                    runCatching { remote.playerApi.seekTo(positionMs).awaitResult() }
                }
            },
            web = {
                val body = PlayRequest(
                    uris = listOf(uri),
                    positionMs = if (positionMs > 0L) positionMs else null,
                )
                withActiveDevice(allowRestrictionRecovery = true) { deviceId -> api.play(body, deviceId) }
            },
        )
    }

    override suspend fun playInContext(contextUri: String, trackUri: String?, index: Int?, shuffle: Boolean) =
        trackingTrackChange { startInContext(contextUri, trackUri, index, shuffle) }

    private suspend fun startInContext(contextUri: String, trackUri: String?, index: Int?, shuffle: Boolean) {
        val epoch = playbackCommandEpoch.incrementAndGet()
        noteNewStart()
        managedFallbackUris = emptyList()
        managedFallbackIndex = -1
        DiagnosticsLogger.logInfo(
            LogCategory.PLAYBACK,
            "playInContext(context=$contextUri, track=$trackUri, index=$index, shuffle=$shuffle)",
        )
        val isCollection = contextUri.startsWith("spotify:collection") || contextUri.contains(":collection") || contextUri.isBlank()
        val needsShuffleChange = PlaybackOptimisticPolicy.shouldSendShuffleCommand(
            currentShuffling = _playerState.value.isShuffling,
            targetShuffling = shuffle,
        )

        // Primärpfad für echte Playlists, Alben & Künstler: Web API PUT /v1/me/player/play mit context_uri + offset,
        // damit Spotify nativ die gesamte Liste lückenlos (Gapless) ohne 1s-Autoplay-Fremdsongs dazwischen abspielt.
        if (!isCollection) {
            val offset = when {
                !trackUri.isNullOrBlank() -> PlayOffset(uri = trackUri)
                index != null && !shuffle -> PlayOffset(position = index)
                else -> null
            }
            val webResult = withContext(Dispatchers.IO) {
                runCatching {
                    withActiveDevice(allowRestrictionRecovery = true) { deviceId ->
                        if (needsShuffleChange) {
                            runCatching { api.setShuffle(shuffle, deviceId) }
                        }
                        api.play(PlayRequest(contextUri = contextUri, offset = offset), deviceId)
                    }
                }
            }
            if (webResult.isSuccess) {
                optimistic { it.asPlaying().copy(isShuffling = shuffle) }
                refreshWebStateSoon(expectedUri = trackUri ?: optimisticGate.target)
                return
            }
            val webErr = webResult.exceptionOrNull()
            if (webErr is CancellationException) throw webErr
            // Bei Restriktion auf dem Kontext-Start (nicht PREMIUM_REQUIRED) einmalig den konkreten Track direkt starten
            if (webErr is PlaybackRestrictionException && !webErr.isPremiumRequired && !trackUri.isNullOrBlank()) {
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "playInContext(): Restriktion (${webErr.reason ?: webErr.message}) – versuche Einzeltrack $trackUri",
                )
                val singleTrackResult = withContext(Dispatchers.IO) {
                    runCatching {
                        withActiveDevice(allowRestrictionRecovery = true) { deviceId ->
                            api.play(PlayRequest(uris = listOf(trackUri)), deviceId)
                        }
                    }
                }
                if (singleTrackResult.isSuccess) {
                    optimistic { it.asPlaying().copy(isShuffling = shuffle) }
                    refreshWebStateSoon(expectedUri = trackUri)
                    return
                }
                val singleErr = singleTrackResult.exceptionOrNull()
                if (singleErr is CancellationException) throw singleErr
            }
            val localOk = tryLocalAppRemoteFallback { remote ->
                if (needsShuffleChange) {
                    runCatching { remote.playerApi.setShuffle(shuffle).awaitResult() }
                }
                if (index != null && !shuffle) {
                    val skipResult = runCatching {
                        remote.playerApi.skipToIndex(contextUri, index).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS)
                    }
                    val skipError = skipResult.exceptionOrNull()
                    if (skipError is CancellationException) throw skipError
                    if (skipError != null) {
                        remote.playerApi.play(contextUri).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS)
                    }
                } else {
                    remote.playerApi.play(contextUri).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS)
                }
            }
            if (localOk) {
                optimistic { it.asPlaying().copy(isShuffling = shuffle) }
                return
            }
            revertIfCurrent(epoch)
            throw webErr ?: PlaybackRestrictionException()
        }

        // Fallback für Sammlungs-Kontext: App Remote nativ oder Web-API Einzeltrack
        execute(
            expectedUri = trackUri,
            remote = { remote ->
                if (needsShuffleChange) {
                    runCatching { remote.playerApi.setShuffle(shuffle).awaitResult() }
                }
                if (!trackUri.isNullOrBlank()) {
                    remote.playerApi.play(trackUri).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS)
                } else {
                    DiagnosticsLogger.logWarn(LogCategory.PLAYBACK, "Sammlungs-Kontext ohne konkrete Track-URI: $contextUri")
                }
            },
            web = {
                if (!trackUri.isNullOrBlank()) {
                    withActiveDevice(allowRestrictionRecovery = true) { deviceId ->
                        api.play(PlayRequest(uris = listOf(trackUri)), deviceId)
                    }
                } else {
                    DiagnosticsLogger.logWarn(LogCategory.PLAYBACK, "Sammlungs-Kontext ohne konkrete Track-URI für Web-API: $contextUri")
                }
            },
        )
    }

    override fun rememberSession(contextUri: String?, trackUris: List<String>) {
        updateSource(PlaybackSource(contextUri?.takeIf { it.isNotBlank() }, trackUris))
    }

    private fun updateSource(source: PlaybackSource) {
        if (source == playbackSource) return
        playbackSource = source
        _playerState.value.trackUri?.takeIf { it in source }?.let { sourceAnchorUri = it }
        scope.launch(Dispatchers.IO) { sourceStore.saveSource(source) }
    }

    /**
     * Spielt eine Track-Liste ohne eigene Spotify-Kontext-URI (Lieblingssongs, Top-Tracks, Zuletzt gehört,
     * Suche, benutzerdefiniert sortierte Playlists oder Warteschlangen-Auszüge):
     * - Primär immer über Web API `PUT /v1/me/player/play` mit `uris`, damit die native
     *   Spotify-Audio-Engine die komplette Liste lückenlos (Gapless) abspielt.
     * - Filtert nicht abspielbare URIs (`spotify:local:`) vorab heraus.
     * - Bei `HTTP 403 Restriction violated` oder `400` erfolgt zuerst Geräte-Recovery in `withActiveDevice`
     *   und danach ein Einzeltrack-Retry mit `target`, bevor lokal auf App Remote ausgewichen wird.
     */
    override suspend fun playTracks(trackUris: List<String>, startIndex: Int) {
        val orderedUris = PlaybackOptimisticPolicy.filterPlayableTrackUris(
            trackUris = trackUris,
            startIndex = startIndex,
            maxCount = MAX_URIS,
        )
        if (orderedUris.isEmpty()) return
        trackingTrackChange { startTracks(orderedUris, startIndex) }
    }

    private suspend fun startTracks(orderedUris: List<String>, startIndex: Int) {
        val epoch = playbackCommandEpoch.incrementAndGet()
        noteNewStart()
        val target = orderedUris.first()
        val wasShuffling = _playerState.value.isShuffling
        val needsShuffleOff = PlaybackOptimisticPolicy.shouldSendShuffleCommand(wasShuffling, false)
        managedFallbackUris = emptyList()
        managedFallbackIndex = -1

        DiagnosticsLogger.logInfo(
            LogCategory.PLAYBACK,
            "playTracks(target=$target, index=$startIndex, orderedCount=${orderedUris.size})",
        )

        val webResult = withContext(Dispatchers.IO) {
            runCatching {
                withActiveDevice(allowRestrictionRecovery = true) { deviceId ->
                    if (needsShuffleOff) {
                        runCatching { api.setShuffle(false, deviceId) }
                        delay(50L)
                    }
                    api.play(PlayRequest(uris = orderedUris), deviceId)
                }
            }
        }
        if (webResult.isSuccess) {
            // Drittanbieter-Player übernehmen nur den ersten Song einer Liste
            silentDeviceIdOrNull()?.let { deviceId ->
                startSilentClock()
                silentDeviceNeedsSongs = true
                fillQueue(deviceId, after = target)
            }
            optimistic { it.asPlaying().copy(isShuffling = false) }
            refreshWebStateSoon(expectedUri = target)
            return
        }

        val webErr = webResult.exceptionOrNull()
        if (webErr is CancellationException) throw webErr

        // Wenn Spotify eine mehr-elementige `uris`-Liste ablehnt (z. B. 400/403 wegen ungültigem/gesperrtem Track
        // weiter hinten in der Liste), gezielt den angeklickten Ziel-Track einzeln starten und Rest lokal verwalten.
        val canRetrySingleTrack = orderedUris.size > 1 && (
            (webErr is PlaybackRestrictionException && !webErr.isPremiumRequired) ||
                (webErr is retrofit2.HttpException && (webErr.code() == 400 || webErr.code() == 403))
            )
        if (canRetrySingleTrack) {
            DiagnosticsLogger.logInfo(
                LogCategory.PLAYBACK,
                "playTracks(): Listen-Start abgelehnt (${webErr.message}) – versuche Einzeltrack $target",
            )
            val singleResult = withContext(Dispatchers.IO) {
                runCatching {
                    withActiveDevice(allowRestrictionRecovery = true) { deviceId ->
                        api.play(PlayRequest(uris = listOf(target)), deviceId)
                    }
                }
            }
            if (singleResult.isSuccess) {
                managedFallbackUris = orderedUris
                managedFallbackIndex = 0
                optimistic { it.asPlaying().copy(isShuffling = false) }
                refreshWebStateSoon(expectedUri = target)
                return
            }
            val singleErr = singleResult.exceptionOrNull()
            if (singleErr is CancellationException) throw singleErr
        }

        // Kein doppelter identischer Web-API-Aufruf mehr – nur noch lokaler App-Remote-Fallback, falls verbunden!
        managedFallbackUris = orderedUris
        managedFallbackIndex = 0
        val localOk = tryLocalAppRemoteFallback { remote ->
            if (needsShuffleOff) {
                runCatching { remote.playerApi.setShuffle(false).awaitResult() }
            }
            remote.playerApi.play(target).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS)
        }
        if (localOk) {
            optimistic { it.asPlaying().copy(isShuffling = false) }
            return
        }
        managedFallbackUris = emptyList()
        managedFallbackIndex = -1
        revertIfCurrent(epoch)
        throw webErr ?: PlaybackRestrictionException()
    }

    override suspend fun togglePlayPause() {
        if (_playerState.value.isPaused) resume() else pause()
    }

    override suspend fun resume() {
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "resume()")
        playbackCommandEpoch.incrementAndGet()
        val localState = _playerState.value
        val hasValidLocalTrack = !localState.trackUri.isNullOrBlank() && !localState.isRemembered
        var rememberedStart: PlayRequest? = null
        val connectedRemote = appRemote?.takeIf { it.isConnected }

        if (isExternalDeviceActive.value || !hasValidLocalTrack || connectedRemote == null) {
            var resolvedTrackUri = localState.trackUri?.takeIf { it.isNotBlank() }
            var resolvedPosMs = localState.playbackPosition.coerceAtLeast(0L)

            // Nur wenn wir lokal noch gar keinen Track kennen, vorab GET /v1/me/player aufrufen.
            // Sonst sofort Play() feuern und einen ganzen Roundtrip sparen!
            if (!hasValidLocalTrack) {
                val webResponse = withContext(Dispatchers.IO) { runCatching { api.getPlaybackState() }.getOrNull() }
                val webPlayback = webResponse?.body()
                val isNothingLoaded = webResponse?.isSuccessful == true && webPlayback?.item == null
                if (webPlayback != null) {
                    val remoteDev = webPlayback.device
                    if (remoteDev?.id != null && !remoteDev.isRestricted) {
                        activeConnectDeviceId = remoteDev.id
                        isExternalDeviceActive.value = !remoteDev.type.equals("Smartphone", ignoreCase = true)
                    } else if (remoteDev?.isRestricted == true) {
                        activeConnectDeviceId = null
                        isExternalDeviceActive.value = false
                    }
                    if (webPlayback.item != null) _playerState.value = webPlayback.toUiState()
                    resolvedTrackUri = webPlayback.item?.uri?.takeIf { it.isNotBlank() } ?: resolvedTrackUri
                    if (webPlayback.item != null) resolvedPosMs = (webPlayback.progressMs ?: resolvedPosMs).coerceAtLeast(0L)
                }
                // Spotify hat nichts mehr geladen: den angezeigten Song samt Playlist wieder starten
                if (isNothingLoaded && localState.isRemembered && !isExternalDeviceActive.value) {
                    val uri = localState.trackUri.orEmpty()
                    noteNewStart()
                    rememberedStart = playbackSource?.requestAt(uri, resolvedPosMs, MAX_URIS) ?: singleItemRequest(uri, resolvedPosMs)
                }
            }

            optimistic { it.asPlaying() }
            optimisticGate.expectPaused(false, SystemClock.elapsedRealtime())
            pollWakeChannel.trySend(Unit)
            var resumeError: Throwable? = null
            withContext(Dispatchers.IO) {
                val resumeOutcome = runCatching {
                    withActiveDevice(allowRestrictionRecovery = true) { deviceId ->
                        api.play(rememberedStart ?: PlayRequest(), deviceId)
                    }
                }
                if (resumeOutcome.isFailure) {
                    val err = resumeOutcome.exceptionOrNull()
                    if (err is CancellationException) throw err
                    if (err is PlaybackRestrictionException && err.isAlreadyInState) {
                        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "resume(): Wiedergabe läuft bereits (${err.reason ?: err.message})")
                    } else {
                        // Erst im Fehlerfall aktuellen Web-PlaybackState nachladen (z. B. nach Smartwatch-Session)
                        if (hasValidLocalTrack) {
                            val fetched = runCatching { api.getPlaybackState().body() }.getOrNull()
                            if (fetched != null) {
                                val remoteDev = fetched.device
                                if (remoteDev?.id != null && !remoteDev.isRestricted) {
                                    activeConnectDeviceId = remoteDev.id
                                    isExternalDeviceActive.value = !remoteDev.type.equals("Smartphone", ignoreCase = true)
                                } else if (remoteDev?.isRestricted == true) {
                                    activeConnectDeviceId = null
                                    isExternalDeviceActive.value = false
                                }
                                resolvedTrackUri = fetched.item?.uri?.takeIf { it.isNotBlank() } ?: resolvedTrackUri
                                resolvedPosMs = (fetched.progressMs ?: resolvedPosMs).coerceAtLeast(0L)
                            }
                        }
                        if (!resolvedTrackUri.isNullOrBlank()) {
                            val playBody = if (resolvedTrackUri!!.startsWith("spotify:track:") || resolvedTrackUri!!.startsWith("spotify:episode:")) {
                                PlayRequest(
                                    uris = listOf(resolvedTrackUri!!),
                                    positionMs = resolvedPosMs.takeIf { it > 0L },
                                )
                            } else {
                                PlayRequest(
                                    contextUri = resolvedTrackUri,
                                    positionMs = resolvedPosMs.takeIf { it > 0L },
                                )
                            }
                            val fallbackOutcome = runCatching {
                                withActiveDevice(allowRestrictionRecovery = true) { deviceId -> api.play(playBody, deviceId) }
                            }
                            if (fallbackOutcome.isFailure) {
                                val fallbackErr = fallbackOutcome.exceptionOrNull()
                                if (fallbackErr is CancellationException) throw fallbackErr
                                if (!(fallbackErr is PlaybackRestrictionException && fallbackErr.isAlreadyInState)) {
                                    resumeError = fallbackErr ?: err
                                }
                            }
                        } else {
                            resumeError = err
                        }
                    }
                }
            }
            val finalErr = resumeError
            if (finalErr != null) {
                val localOk = tryLocalAppRemoteFallback { remote ->
                    if (!resolvedTrackUri.isNullOrBlank()) {
                        remote.playerApi.play(resolvedTrackUri).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS)
                    } else {
                        remote.playerApi.resume().awaitResult()
                    }
                }
                if (!localOk) {
                    optimisticGate.expectPaused(true, SystemClock.elapsedRealtime())
                    optimistic { it.copy(isPaused = true) }
                    throw finalErr
                }
                return
            }
            refreshWebStateSoon(expectedUri = resolvedTrackUri)
            return
        }

        optimistic { it.asPlaying() }
        optimisticGate.expectPaused(false, SystemClock.elapsedRealtime())
        pollWakeChannel.trySend(Unit)
        execute(
            expectedUri = localState.trackUri,
            wasApplied = { report -> !report.isPaused },
            remote = { it.playerApi.resume().awaitResult() },
            web = {
                val fallbackUri = _playerState.value.trackUri?.takeIf { it.isNotBlank() }
                val fallbackPos = _playerState.value.playbackPosition.coerceAtLeast(0L)
                val resumeRes = runCatching {
                    withActiveDevice(allowRestrictionRecovery = true) { deviceId -> api.play(PlayRequest(), deviceId) }
                }
                if (resumeRes.isFailure) {
                    val err = resumeRes.exceptionOrNull()
                    if (err is CancellationException) throw err
                    if (err is PlaybackRestrictionException && err.isAlreadyInState) {
                        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "resume(): bereits aktiv (${err.reason ?: err.message})")
                    } else if (fallbackUri != null) {
                        val body = if (fallbackUri.startsWith("spotify:track:") || fallbackUri.startsWith("spotify:episode:")) {
                            PlayRequest(uris = listOf(fallbackUri), positionMs = fallbackPos.takeIf { it > 0L })
                        } else {
                            PlayRequest(contextUri = fallbackUri, positionMs = fallbackPos.takeIf { it > 0L })
                        }
                        val fallbackRes = runCatching {
                            withActiveDevice(allowRestrictionRecovery = true) { deviceId -> api.play(body, deviceId) }
                        }
                        if (fallbackRes.isFailure) {
                            val fallbackErr = fallbackRes.exceptionOrNull()
                            if (fallbackErr is CancellationException) throw fallbackErr
                            if (!(fallbackErr is PlaybackRestrictionException && fallbackErr.isAlreadyInState)) {
                                throw (fallbackErr ?: err!!)
                            }
                        }
                    } else if (err != null) {
                        throw err
                    }
                }
            },
        )
    }

    override suspend fun pause() {
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "pause()")
        playbackCommandEpoch.incrementAndGet()
        startEpoch.incrementAndGet()
        val wasAlreadyPaused = _playerState.value.isPaused && freshWebDisallows()?.pausing == true
        optimistic { it.snapshotPosition().copy(isPaused = true) }
        optimisticGate.expectPaused(true, SystemClock.elapsedRealtime())
        execute(
            wasApplied = { report -> report.isPaused },
            remote = { it.playerApi.pause().awaitResult() },
            web = {
                if (wasAlreadyPaused) {
                    DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "pause(): bereits pausiert – überspringe 403-Aufruf")
                    return@execute
                }
                runCatching { withActiveDevice { deviceId -> api.pause(deviceId) } }
                    .onFailure { err ->
                        if (err is PlaybackRestrictionException) {
                            DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "pause(): bereits pausiert (${err.message})")
                        } else {
                            throw err
                        }
                    }
            },
        )
    }

    override suspend fun skipNext() {
        awaitRunningSwitch()
        if (skipOnSilentDevice(step = 1)) return
        playbackCommandEpoch.incrementAndGet()
        val priorUri = if (optimisticGate.target == null) _playerState.value.takeUnless { it.isRemembered }?.trackUri else null
        val reportedUriBefore = lastRemoteReport?.uri
        val fallbackList = managedFallbackUris
        val curIdx = managedFallbackIndex
        if (fallbackList.isNotEmpty() && curIdx in fallbackList.indices) {
            val nextIdx = curIdx + 1
            if (nextIdx in fallbackList.indices) {
                managedFallbackIndex = nextIdx
                val nextUri = fallbackList[nextIdx]
                DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "skipNext() über lokale Fallback-Liste -> $nextUri")
                executeTrackChange(
                    expectedUri = nextUri,
                    wasApplied = { report -> report.uri == nextUri },
                    remote = { it.playerApi.play(nextUri).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS) },
                    web = { withActiveDevice { deviceId -> api.play(PlayRequest(uris = fallbackList.drop(nextIdx)), deviceId) } },
                )
                return
            } else {
                managedFallbackUris = emptyList()
                managedFallbackIndex = -1
            }
        }
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "skipNext()")
        executeTrackChange(
            expectedUri = optimisticGate.target,
            previousUri = priorUri,
            wasApplied = { report -> report.uri != reportedUriBefore },
            remote = { it.playerApi.skipNext().awaitResult() },
            web = {
                if (freshWebDisallows()?.skippingNext == true) {
                    DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "skipNext(): Ende der Warteschlange / Restriktion aktiv")
                    return@executeTrackChange
                }
                val target = optimisticGate.target
                val before = songBeforeSkip(reportedUriBefore, priorUri)
                runCatching {
                    withActiveDevice(wasExecuted = { wasSkipExecuted(before, target) }) { deviceId -> api.next(deviceId) }
                }
                    .onFailure { err ->
                        if (err is PlaybackRestrictionException) {
                            DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "skipNext(): Restriktion (${err.message})")
                        } else {
                            throw err
                        }
                    }
            },
        )
        if (!isExternalDeviceActive.value) repairSkipIfStuck(songBeforeSkip(reportedUriBefore, priorUri), step = 1)
    }

    override suspend fun skipPrevious() {
        awaitRunningSwitch()
        if (skipOnSilentDevice(step = -1)) return
        val reportedUriBefore = lastRemoteReport?.uri
        val restartsSong = previousRestartsSong()
        playbackCommandEpoch.incrementAndGet()
        val priorUri = if (optimisticGate.target == null) _playerState.value.takeUnless { it.isRemembered }?.trackUri else null
        val fallbackList = managedFallbackUris
        val curIdx = managedFallbackIndex
        if (fallbackList.isNotEmpty() && curIdx in fallbackList.indices) {
            val prevIdx = (curIdx - 1).coerceAtLeast(0)
            managedFallbackIndex = prevIdx
            val prevUri = fallbackList[prevIdx]
            DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "skipPrevious() über lokale Fallback-Liste -> $prevUri")
            executeTrackChange(
                expectedUri = prevUri,
                wasApplied = { report -> report.uri == prevUri },
                remote = { it.playerApi.play(prevUri).awaitResult(APP_REMOTE_PLAY_TIMEOUT_MS) },
                web = { withActiveDevice { deviceId -> api.play(PlayRequest(uris = fallbackList.drop(prevIdx)), deviceId) } },
            )
            return
        }
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "skipPrevious()")
        val sentAtMs = SystemClock.elapsedRealtime()
        executeTrackChange(
            expectedUri = optimisticGate.target,
            previousUri = priorUri,
            // „Zurück“ startet oft nur den laufenden Song neu – jede Meldung danach gilt als Ausführung
            wasApplied = { true },
            remote = { it.playerApi.skipPrevious().awaitResult() },
            web = {
                // Wenn Spotify explizit `disallows.skipping_prev == true` meldet (z. B. erster Song),
                // direkt sauber auf 0:00 zurückspulen statt einen HTTP 403 auszulösen.
                if (freshWebDisallows()?.skippingPrev == true) {
                    DiagnosticsLogger.logInfo(
                        LogCategory.PLAYBACK,
                        "skipPrevious(): kein vorheriger Song – starte aktuellen Titel sauber bei 0:00 neu",
                    )
                    optimistic { it.copy(playbackPosition = 0L, positionTimestamp = SystemClock.elapsedRealtime()) }
                    runCatching { withActiveDevice { deviceId -> api.seek(0L, deviceId) } }
                    return@executeTrackChange
                }
                val target = optimisticGate.target
                val before = songBeforeSkip(reportedUriBefore, priorUri)
                runCatching {
                    // Sprang „Zurück“ nur an den Songanfang, ist nicht erkennbar, ob es gewirkt hat
                    withActiveDevice(wasExecuted = { if (restartsSong) null else wasSkipExecuted(before, target) }) { deviceId ->
                        api.previous(deviceId)
                    }
                }
                    .onFailure { err ->
                        if (err is PlaybackRestrictionException) {
                            // Kein Vorgänger-Track im Spotify-Verlauf → aktuellen Track bei 0:00 neu starten statt Fehler!
                            DiagnosticsLogger.logInfo(
                                LogCategory.PLAYBACK,
                                "skipPrevious(): Restriktion abgefangen – starte aktuellen Titel bei 0:00 neu",
                            )
                            optimistic { it.copy(playbackPosition = 0L, positionTimestamp = SystemClock.elapsedRealtime()) }
                            runCatching { withActiveDevice { deviceId -> api.seek(0L, deviceId) } }
                        } else {
                            throw err
                        }
                    }
            },
        )
        if (!isExternalDeviceActive.value && !restartsSong) repairSkipIfStuck(songBeforeSkip(reportedUriBefore, priorUri), step = -1)
        verifySkipPreviousSoon(sentAtMs)
    }

    override suspend fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "seekTo(${target}ms)")
        playbackCommandEpoch.incrementAndGet()
        val nowMs = SystemClock.elapsedRealtime()
        optimistic { it.copy(playbackPosition = target, positionTimestamp = nowMs) }
        optimisticGate.expectSeek(target, nowMs, uri = _playerState.value.trackUri)
        scheduleSeekResync()
        pollWakeChannel.trySend(Unit)
        execute(
            wasApplied = { true },
            remote = { it.playerApi.seekTo(target).awaitResult() },
            web = { withActiveDevice { deviceId -> api.seek(target, deviceId) } },
        )
    }

    override suspend fun seekToRelative(offsetMs: Long) {
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "seekToRelative($offsetMs)")
        playbackCommandEpoch.incrementAndGet()
        // Von der tatsächlich laufenden Position aus springen, nicht von der zuletzt gemeldeten
        val current = _playerState.value.snapshotPosition()
        val target = (current.playbackPosition + offsetMs).coerceIn(0L, current.duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        val nowMs = SystemClock.elapsedRealtime()
        optimistic { it.copy(playbackPosition = target, positionTimestamp = nowMs) }
        optimisticGate.expectSeek(target, nowMs, uri = _playerState.value.trackUri)
        scheduleSeekResync()
        pollWakeChannel.trySend(Unit)
        execute(
            wasApplied = { true },
            remote = { it.playerApi.seekToRelativePosition(offsetMs).awaitResult() },
            web = { withActiveDevice { deviceId -> api.seek(target, deviceId) } },
        )
    }

    override suspend fun setPlaybackSpeed(speed: Float) {
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "setPlaybackSpeed($speed)")
        optimistic { it.snapshotPosition().copy(playbackSpeed = speed) }
        pollWakeChannel.trySend(Unit)
        val sdkSpeed = mapSpeedToSdk(speed)
        val connected = appRemote?.takeIf { it.isConnected }
        if (connected != null) {
            withContext(Dispatchers.Main.immediate) {
                runCatching { connected.playerApi.setPodcastPlaybackSpeed(sdkSpeed).awaitResult() }
            }
        }
    }

    private fun mapSpeedToSdk(speed: Float): PlaybackSpeed.PodcastPlaybackSpeed = when {
        speed <= 0.65f -> PlaybackSpeed.PodcastPlaybackSpeed.PLAYBACK_SPEED_50
        speed <= 0.9f -> PlaybackSpeed.PodcastPlaybackSpeed.PLAYBACK_SPEED_80
        speed <= 1.1f -> PlaybackSpeed.PodcastPlaybackSpeed.PLAYBACK_SPEED_100
        speed <= 1.35f -> PlaybackSpeed.PodcastPlaybackSpeed.PLAYBACK_SPEED_120
        speed <= 1.75f -> PlaybackSpeed.PodcastPlaybackSpeed.PLAYBACK_SPEED_150
        speed <= 2.5f -> PlaybackSpeed.PodcastPlaybackSpeed.PLAYBACK_SPEED_200
        else -> PlaybackSpeed.PodcastPlaybackSpeed.PLAYBACK_SPEED_300
    }

    override suspend fun setShuffle(enabled: Boolean) {
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "setShuffle($enabled)")
        playbackCommandEpoch.incrementAndGet()
        optimistic { it.copy(isShuffling = enabled) }

        if (!isExternalDeviceActive.value) {
            val connected = appRemote?.takeIf { it.isConnected }
            if (connected != null) {
                val applied = withContext(Dispatchers.Main.immediate) {
                    runCatching { connected.playerApi.setShuffle(enabled).awaitResult() }
                }
                if (applied.isSuccess) return
                (applied.exceptionOrNull() as? CancellationException)?.let { throw it }
                probeRemoteConnection()
            }
        }
        withContext(Dispatchers.IO) {
            runCatching { withActiveDevice { deviceId -> api.setShuffle(enabled, deviceId) } }
        }
    }

    override suspend fun setRepeat(mode: RepeatMode) {
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "setRepeat($mode)")
        playbackCommandEpoch.incrementAndGet()
        optimistic { it.copy(repeatMode = mode) }

        if (!isExternalDeviceActive.value) {
            val connected = appRemote?.takeIf { it.isConnected }
            if (connected != null) {
                val applied = withContext(Dispatchers.Main.immediate) {
                    val value = when (mode) {
                        RepeatMode.OFF -> Repeat.OFF
                        RepeatMode.ALL -> Repeat.ALL
                        RepeatMode.ONE -> Repeat.ONE
                    }
                    runCatching { connected.playerApi.setRepeat(value).awaitResult() }
                }
                if (applied.isSuccess) return
                (applied.exceptionOrNull() as? CancellationException)?.let { throw it }
                probeRemoteConnection()
            }
        }
        withContext(Dispatchers.IO) {
            val state = when (mode) {
                RepeatMode.OFF -> "off"
                RepeatMode.ALL -> "context"
                RepeatMode.ONE -> "track"
            }
            runCatching { withActiveDevice { deviceId -> api.setRepeat(state, deviceId) } }
        }
    }

    override suspend fun isUriInLibrary(uri: String): Boolean? {
        val connected = appRemote?.takeIf { it.isConnected } ?: return null
        return withContext(Dispatchers.Main.immediate) {
            runCatching {
                connected.userApi.getLibraryState(uri).awaitResult().isAdded
            }.getOrNull()
        }
    }

    override suspend fun setUriInLibrary(uri: String, added: Boolean): Boolean {
        val connected = appRemote?.takeIf { it.isConnected } ?: return false
        return withContext(Dispatchers.Main.immediate) {
            runCatching {
                if (added) {
                    connected.userApi.addToLibrary(uri).awaitResult()
                } else {
                    connected.userApi.removeFromLibrary(uri).awaitResult()
                }
                true
            }.getOrDefault(false)
        }
    }

    override suspend fun addToQueue(uri: String) {
        if (uri.isBlank()) return
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "addToQueue($uri)")
        execute(
            remote = { it.playerApi.queue(uri).awaitResult() },
            web = {
                withActiveDevice(wasExecuted = { isInQueue(uri) }) { deviceId ->
                    api.addToQueue(uri = uri, deviceId = deviceId)
                }
            },
        )
        userQueuedUris = userQueuedUris + uri
    }

    override suspend fun transferToDevice(device: PlaybackDevice) {
        DiagnosticsLogger.logInfo(
            LogCategory.PLAYBACK,
            "transferToDevice(id=${device.id}, name=${device.name}, type=${device.type})",
        )
        val external = !device.type.equals("Smartphone", ignoreCase = true)
        val finished = CompletableDeferred<Unit>()
        runningSwitch = finished
        val switch = beginDeviceSwitch(DeviceSwitchTarget(device.id, device.name, device.type), external)
        if (!external) connect()
        try {
            withContext(Dispatchers.IO) {
                switch.direct = prepareSwitch(switch, device) && startOnTarget(switch, device)
                if (!switch.direct) sendTransfer(device)
            }
            val result = awaitDeviceSwitch(switch, device = device)
            completeDeviceSwitch(switch, result)
            if (!external) restoreQueueIfLost(switch, device.id)
            if (switch.direct) withContext(Dispatchers.IO) { applyModes(switch, device, result.body) }
        } catch (e: CancellationException) {
            deviceSwitch.cancel(switch.token)
            throw e
        } catch (e: Exception) {
            rollbackDeviceSwitch(switch)
            throw e
        } finally {
            finished.complete(Unit)
            if (runningSwitch === finished) runningSwitch = null
        }
    }

    private suspend fun sendTransfer(device: PlaybackDevice) {
        val request = TransferPlaybackRequest(deviceIds = listOf(device.id), play = true)
        var networkError: IOException? = null
        repeat(TRANSFER_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(TRANSFER_RETRY_DELAY_MS * attempt)
            try {
                val response = api.transferPlayback(request)
                if (response.isSuccessful) return
                if (DeviceSwitchPolicy.isFinalFailure(response.code())) response.requireOk()
                networkError = null
            } catch (e: IOException) {
                networkError = e
            }
        }
        throw networkError
            ?: UserMessageException(currentAppStrings.playerTexts.deviceNotResponding.fill("name" to device.name))
    }

    override suspend fun setVolume(volumePercent: Int, deviceId: String?) {
        val clamped = volumePercent.coerceIn(0, 100)
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "setVolume($clamped%, device=$deviceId)")
        withContext(Dispatchers.IO) {
            runCatching {
                api.setVolume(volumePercent = clamped, deviceId = deviceId ?: activeConnectDeviceId).requireOk()
            }.onFailure { e ->
                DiagnosticsLogger.logWarn(
                    category = LogCategory.PLAYBACK,
                    message = "setVolume fehlgeschlagen",
                    throwable = e,
                )
            }
        }
    }

    // -------------------------------------------------------------------------------------------
    // Interna
    // -------------------------------------------------------------------------------------------

    /** Hält das optimistische Fenster offen, solange [block] einen Song-Wechsel zu Spotify überträgt. */
    private suspend fun trackingTrackChange(block: suspend () -> Unit) {
        optimisticGate.commandStarted(SystemClock.elapsedRealtime())
        try {
            block()
        } finally {
            optimisticGate.commandFinished(SystemClock.elapsedRealtime())
        }
    }

    private suspend fun executeTrackChange(
        expectedUri: String?,
        previousUri: String? = null,
        wasApplied: (RemoteReport) -> Boolean = { false },
        remote: suspend (SpotifyAppRemote) -> Unit,
        web: suspend () -> Unit,
    ) = trackingTrackChange {
        execute(
            expectedUri = expectedUri,
            previousUri = previousUri,
            wasApplied = wasApplied,
            remote = remote,
            web = web,
        )
    }

    /**
     * Sendet einen Befehl über App Remote und weicht bei Fehler oder ausbleibender Antwort auf die Web API aus.
     *
     * [wasApplied] prüft nach einer Zeitüberschreitung anhand der seit dem Befehl eingegangenen
     * SDK-Meldung, ob er doch ausgeführt wurde – sonst würde z. B. ein „Weiter“ doppelt springen.
     */
    private suspend fun execute(
        expectedUri: String? = optimisticGate.target,
        previousUri: String? = null,
        wasApplied: (RemoteReport) -> Boolean = { false },
        remote: suspend (SpotifyAppRemote) -> Unit,
        web: suspend () -> Unit,
    ) {
        val epoch = playbackCommandEpoch.get()
        if (!isExternalDeviceActive.value) {
            val connected = appRemote?.takeIf { it.isConnected }
            if (connected != null) {
                val sentAtMs = SystemClock.elapsedRealtime()
                try {
                    withContext(Dispatchers.Main.immediate) { remote(connected) }
                    return
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (e is AppRemoteTimeoutException) {
                        val report = lastRemoteReport
                        if (report != null && report.receivedAtMs >= sentAtMs && wasApplied(report)) return
                        probeRemoteConnection()
                    }
                    Log.w(TAG, "App-Remote-Befehl fehlgeschlagen – Web-API-Fallback", e)
                    DiagnosticsLogger.logWarn(
                        category = LogCategory.PLAYBACK,
                        message = "App-Remote-Befehl fehlgeschlagen, wechsle auf Web-API-Fallback",
                        throwable = e,
                    )
                }
            } else {
                // Stiller Reconnect ohne Öffnen der offiziellen Spotify-App (showAuthView(false))
                connect()
            }
        }
        try {
            withContext(Dispatchers.IO) { web() }
        } catch (e: NoActivePlaybackDeviceException) {
            val localOk = tryLocalAppRemoteFallback(remote)
            if (localOk) {
                return
            }
            revertIfCurrent(epoch)
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            revertIfCurrent(epoch)
            throw e
        }
        refreshWebStateSoon(expectedUri = expectedUri, previousUri = previousUri)
    }

    /** Macht die Vorwegnahme nur rückgängig, wenn der Nutzer inzwischen nichts Neues angestoßen hat. */
    private fun revertIfCurrent(epoch: Long) {
        if (playbackCommandEpoch.get() == epoch) revertOptimisticState()
    }

    /** Einschränkungen aus der letzten Web-Antwort – nur solange sie noch zum laufenden Song gehören können. */
    private fun freshWebDisallows(): PlaybackDisallowsDto? =
        lastWebDisallows.takeIf { SystemClock.elapsedRealtime() - lastWebFetchRealtimeMs < WEB_DISALLOWS_MAX_AGE_MS }

    private suspend fun tryLocalAppRemoteFallback(
        remoteAction: suspend (SpotifyAppRemote) -> Unit,
    ): Boolean {
        activeConnectDeviceId = null
        isExternalDeviceActive.value = false
        val connected = appRemote?.takeIf { it.isConnected } ?: return false
        return try {
            withContext(Dispatchers.Main.immediate) {
                runCatching { connected.connectApi.connectSwitchToLocalDevice().awaitResult() }
                remoteAction(connected)
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DiagnosticsLogger.logWarn(
                category = LogCategory.PLAYBACK,
                message = "Lokaler App-Remote-Fallback fehlgeschlagen",
                throwable = e,
            )
            false
        }
    }

    /** Bleibt es auch nach den Wiederholungen beim Serverfehler, liegt es am Gerät – das soll die Meldung sagen. */
    private fun commandFailure(response: retrofit2.Response<Unit>): Exception {
        val name = activeDeviceName
        if (!ServerErrorRetry.isTransient(response.code()) || name.isNullOrBlank()) return retrofit2.HttpException(response)
        return UserMessageException(currentAppStrings.playerTexts.deviceNotResponding.fill("name" to name))
    }

    /**
     * Führt einen Web-Player-Befehl aus; bei „kein aktives Gerät“ (404) wird sauber ein verfügbares
     * Gerät per Web API (z. B. Smartphone) ausgewählt und transferiert – ohne jemals die offizielle
     * Spotify-App per Intent in den Vordergrund zu holen oder eine fest hinterlegte URI zu starten.
     */
    private suspend fun withActiveDevice(
        allowRestrictionRecovery: Boolean = false,
        wasExecuted: suspend () -> Boolean? = { false },
        block: suspend (deviceId: String?) -> retrofit2.Response<Unit>,
    ) {
        val sentStartEpoch = startEpoch.get()
        val send: suspend (String?) -> retrofit2.Response<Unit> = { deviceId ->
            ServerErrorRetry.send(
                isObsolete = { startEpoch.get() != sentStartEpoch },
                wasExecuted = wasExecuted,
            ) { block(deviceId) }
        }
        val preferredId = activeConnectDeviceId
        val first = send(preferredId)
        if (first.isSuccessful) return

        var restrictionRecoveryTriggered = false
        var failedDeviceId: String? = null

        if (first.code() == 403) {
            val errBody = runCatching { first.errorBody()?.string() }.getOrNull().orEmpty()
            val info = PlaybackOptimisticPolicy.parseSpotifyRestriction(errBody)
            if (info.isPremiumRequired) {
                throw PlaybackRestrictionException(
                    message = errBody.ifBlank { "Premium required" },
                    reason = info.reason ?: "PREMIUM_REQUIRED",
                    isPremiumRequired = true,
                )
            }
            if (info.isAlreadyInState || (!allowRestrictionRecovery && info.isRestriction)) {
                throw PlaybackRestrictionException(
                    message = errBody.ifBlank { "Restriction violated" },
                    reason = info.reason,
                    isAlreadyInState = info.isAlreadyInState,
                )
            }
            if (allowRestrictionRecovery && info.isRestriction) {
                DiagnosticsLogger.logWarn(
                    category = LogCategory.PLAYBACK,
                    message = "PUT/Play HTTP 403 auf device=$preferredId (${info.reason ?: "Restriction violated"}) – starte Geräte-Recovery",
                    details = errBody.take(500),
                )
                restrictionRecoveryTriggered = true
                failedDeviceId = preferredId
                activeConnectDeviceId = null
                isExternalDeviceActive.value = false
            }
        }

        if (preferredId != null && (first.code() == 404 || first.code() == 403)) {
            if (first.code() == 404) {
                activeConnectDeviceId = null
                isExternalDeviceActive.value = false
            }
            val fallbackFirst = send(null)
            if (fallbackFirst.isSuccessful) return
            if (fallbackFirst.code() == 403) {
                val fbBody = runCatching { fallbackFirst.errorBody()?.string() }.getOrNull().orEmpty()
                val fbInfo = PlaybackOptimisticPolicy.parseSpotifyRestriction(fbBody)
                if (fbInfo.isPremiumRequired || fbInfo.isAlreadyInState || (!allowRestrictionRecovery && fbInfo.isRestriction)) {
                    throw PlaybackRestrictionException(
                        message = fbBody.ifBlank { "Restriction violated" },
                        reason = fbInfo.reason,
                        isAlreadyInState = fbInfo.isAlreadyInState,
                        isPremiumRequired = fbInfo.isPremiumRequired,
                    )
                }
                if (allowRestrictionRecovery && fbInfo.isRestriction) {
                    restrictionRecoveryTriggered = true
                    failedDeviceId = failedDeviceId ?: preferredId
                } else {
                    throw commandFailure(fallbackFirst)
                }
            } else if (fallbackFirst.code() != 404) {
                throw commandFailure(fallbackFirst)
            }
        } else if (first.code() != 404 && !restrictionRecoveryTriggered) {
            throw commandFailure(first)
        }

        // „Kein aktives Gerät“: Spotify startet auf einem genannten Gerät auch ohne vorherigen Transfer.
        // Das spart bei jedem Start aus dem Ruhezustand die Gerätesuche und die Umschaltpause.
        val canStartDirectly = allowRestrictionRecovery && !restrictionRecoveryTriggered
        val phoneId = knownPhoneDeviceId
        if (canStartDirectly && phoneId != null && phoneId != preferredId) {
            if (send(phoneId).isSuccessful) {
                activeConnectDeviceId = phoneId
                isExternalDeviceActive.value = false
                return
            }
            knownPhoneDeviceId = null
        }

        val allInitialDevices = runCatching { api.getDevices().devices }.getOrDefault(emptyList())
        val restrictedInitial = allInitialDevices.filter { it.id == null || it.isRestricted }
        if (restrictedInitial.isNotEmpty()) {
            DiagnosticsLogger.logInfo(
                category = LogCategory.PLAYBACK,
                message = "Eingeschränkte Connect-Geräte übersprungen: ${restrictedInitial.joinToString { "${it.name} (${it.type})" }}",
            )
        }
        var devices = allInitialDevices.filter { it.id != null && !it.isRestricted }
        var device = pickRecoveryDevice(
            devices = devices,
            preferredId = preferredId,
            failedDeviceId = failedDeviceId,
            restrictionRecoveryTriggered = restrictionRecoveryTriggered,
        )

        if (device == null) {
            val canWakeLocal = PlaybackOptimisticPolicy.shouldWaitForAppRemoteWake(
                autoReconnectSuppressed = autoReconnectSuppressed,
                isSpotifyInstalled = SpotifyAppRemote.isSpotifyInstalled(appContext),
                isRemoteConnected = appRemote?.isConnected == true,
            )
            if (canWakeLocal) {
                DiagnosticsLogger.logInfo(
                    category = LogCategory.PLAYBACK,
                    message = "Kein aktives Spotify-Gerät gemeldet – versuche stillen AppRemote-Reconnect",
                )
                connect(allowAuthView = false, forceBypassCooldown = true)
                var waitedMs = 0L
                while (waitedMs < DEVICE_WAKE_POLL_MAX_MS && device == null && appRemote?.isConnected != true) {
                    delay(250L)
                    waitedMs += 250L
                    if (waitedMs == 1_000L || waitedMs == DEVICE_WAKE_POLL_MAX_MS) {
                        val polled = runCatching { api.getDevices().devices }.getOrDefault(emptyList())
                        devices = polled.filter { it.id != null && !it.isRestricted }
                        device = pickRecoveryDevice(
                            devices = devices,
                            preferredId = preferredId,
                            failedDeviceId = failedDeviceId,
                            restrictionRecoveryTriggered = restrictionRecoveryTriggered,
                        )
                    }
                }
            }
        }

        val chosenDevice = device
        if (chosenDevice != null) {
            activeConnectDeviceId = chosenDevice.id
            isExternalDeviceActive.value = !chosenDevice.type.equals("Smartphone", ignoreCase = true)
            if (!chosenDevice.isActive || restrictionRecoveryTriggered) {
                if (canStartDirectly && chosenDevice.id != phoneId && send(chosenDevice.id).isSuccessful) return
                runCatching {
                    api.transferPlayback(TransferPlaybackRequest(deviceIds = listOf(chosenDevice.id!!), play = false))
                }
                delay(TRANSFER_SETTLE_MS)
            }
            val retryResp = send(chosenDevice.id)
            if (retryResp.isSuccessful) return
            if (retryResp.code() == 403) {
                val retryBody = runCatching { retryResp.errorBody()?.string() }.getOrNull().orEmpty()
                val retryInfo = PlaybackOptimisticPolicy.parseSpotifyRestriction(retryBody)
                throw PlaybackRestrictionException(
                    message = retryBody.ifBlank { "Restriction violated" },
                    reason = retryInfo.reason,
                    isAlreadyInState = retryInfo.isAlreadyInState,
                    isPremiumRequired = retryInfo.isPremiumRequired,
                )
            }
            retryResp.requireOk()
        } else if (restrictionRecoveryTriggered) {
            throw PlaybackRestrictionException(
                message = "Restriction violated",
                reason = "RESTRICTED_OR_NO_DEVICE",
            )
        } else {
            throw NoActivePlaybackDeviceException(currentAppStrings.errNoActiveDevice)
        }
    }

    private fun pickRecoveryDevice(
        devices: List<com.spotify.expressive.data.api.model.DeviceDto>,
        preferredId: String?,
        failedDeviceId: String?,
        restrictionRecoveryTriggered: Boolean,
    ): com.spotify.expressive.data.api.model.DeviceDto? {
        if (restrictionRecoveryTriggered) {
            val alternatives = if (failedDeviceId != null) devices.filter { it.id != failedDeviceId } else devices
            return alternatives.firstOrNull { it.type.equals("Smartphone", ignoreCase = true) }
                ?: alternatives.firstOrNull { it.isActive }
                ?: alternatives.firstOrNull()
                ?: devices.firstOrNull { it.id == failedDeviceId }
        }
        return (preferredId?.let { pid -> devices.firstOrNull { it.id == pid } })
            ?: devices.firstOrNull { it.isActive }
            ?: devices.firstOrNull { it.type.equals("Smartphone", ignoreCase = true) }
            ?: devices.firstOrNull()
    }

    private fun optimistic(transform: (PlayerUiState) -> PlayerUiState) {
        _playerState.update { current -> if (current.hasTrack) transform(current) else current }
    }

    private fun PlayerUiState.asPlaying(): PlayerUiState = asPlayingAt(SystemClock.elapsedRealtime())

    private fun PlayerUiState.snapshotPosition(): PlayerUiState = snapshotPositionAt(SystemClock.elapsedRealtime())

    private fun refreshWebStateSoon(
        expectedUri: String? = optimisticGate.target,
        previousUri: String? = null,
    ) {
        if (_isRemoteConnected.value && !isExternalDeviceActive.value) return
        val epoch = playbackCommandEpoch.get()
        webRefreshJob?.cancel()
        webRefreshJob = scope.launch {
            delay(WEB_REFRESH_FIRST_DELAY_MS)
            if (playbackCommandEpoch.get() != epoch) return@launch
            if (fetchWebPlaybackState(force = true, expectedUri = expectedUri, previousUri = previousUri)) {
                pollWakeChannel.trySend(Unit)
                return@launch
            }
            delay(WEB_REFRESH_RETRY_DELAY_MS)
            if (playbackCommandEpoch.get() != epoch) return@launch
            if (fetchWebPlaybackState(force = true, expectedUri = expectedUri, previousUri = previousUri)) {
                pollWakeChannel.trySend(Unit)
                return@launch
            }
            delay(WEB_REFRESH_FINAL_DELAY_MS)
            if (playbackCommandEpoch.get() != epoch) return@launch
            optimisticGate.clear()
            fetchWebPlaybackState(force = true)
            pollWakeChannel.trySend(Unit)
        }
    }

    private suspend fun pollWebPlayback() {
        var consecutiveEndOfTrackPolls = 0
        var lastEndOfTrackUri: String? = null

        fetchWebPlaybackState()

        while (scope.isActive) {
            val stateBefore = _playerState.value
            val nowBefore = SystemClock.elapsedRealtime()
            val delayMs = PlaybackOptimisticPolicy.computeNextWebPollDelayMs(
                isPlaying = stateBefore.isPlaying,
                durationMs = stateBefore.duration,
                playbackPositionMs = stateBefore.playbackPosition,
                positionTimestampMs = stateBefore.positionTimestamp,
                playbackSpeed = stateBefore.playbackSpeed,
                nowMs = nowBefore,
                consecutiveEndOfTrackPolls = consecutiveEndOfTrackPolls,
            )

            val wokenEarly = withTimeoutOrNull(delayMs) {
                pollWakeChannel.receive()
                true
            } == true
            if (wokenEarly) {
                consecutiveEndOfTrackPolls = 0
                lastEndOfTrackUri = null
                continue
            }

            val currentBeforeFetch = _playerState.value
            val uriBeforeFetch = currentBeforeFetch.trackUri
            val remainingBeforeFetch = PlaybackOptimisticPolicy.estimateWallRemainingMs(
                durationMs = currentBeforeFetch.duration,
                playbackPositionMs = currentBeforeFetch.playbackPosition,
                positionTimestampMs = currentBeforeFetch.positionTimestamp,
                playbackSpeed = currentBeforeFetch.playbackSpeed,
                nowMs = SystemClock.elapsedRealtime(),
            )
            val isBoundaryFetch = delayMs != PlaybackOptimisticPolicy.NORMAL_POLL_INTERVAL_MS ||
                (remainingBeforeFetch != null && remainingBeforeFetch <= PlaybackOptimisticPolicy.END_OF_TRACK_BURST_THRESHOLD_MS)

            fetchWebPlaybackState(
                minIntervalMs = if (isBoundaryFetch) {
                    BOUNDARY_WEB_FETCH_MIN_INTERVAL_MS
                } else {
                    DEFAULT_WEB_FETCH_MIN_INTERVAL_MS
                },
            )

            val stateAfter = _playerState.value
            val remainingAfter = PlaybackOptimisticPolicy.estimateWallRemainingMs(
                durationMs = stateAfter.duration,
                playbackPositionMs = stateAfter.playbackPosition,
                positionTimestampMs = stateAfter.positionTimestamp,
                playbackSpeed = stateAfter.playbackSpeed,
                nowMs = SystemClock.elapsedRealtime(),
            )
            val stillWaitingAtEnd = stateAfter.isPlaying &&
                !stateAfter.trackUri.isNullOrBlank() &&
                stateAfter.trackUri == uriBeforeFetch &&
                remainingAfter != null &&
                remainingAfter <= PlaybackOptimisticPolicy.END_OF_TRACK_BURST_THRESHOLD_MS
            if (stillWaitingAtEnd) {
                if (lastEndOfTrackUri == stateAfter.trackUri) {
                    consecutiveEndOfTrackPolls++
                } else {
                    lastEndOfTrackUri = stateAfter.trackUri
                    consecutiveEndOfTrackPolls = 1
                }
            } else {
                consecutiveEndOfTrackPolls = 0
                lastEndOfTrackUri = null
            }
        }
    }

    /**
     * Sicherheitsnetz für verschluckte SDK-Events am Songende. Fragt höchstens
     * [PlaybackOptimisticPolicy.MAX_TRACK_END_CHECKS]-mal pro Song mit wachsendem Abstand nach und schreibt
     * nur echte Abweichungen – eine identische Antwort darf die Überwachung nicht neu anstoßen.
     */
    private suspend fun watchAppRemoteTrackEnd() {
        var watchedUri: String? = null
        var checksDone = 0
        _playerState.collectLatest { state ->
            if (!state.isPlaying || state.duration <= 0L || state.positionTimestamp <= 0L) {
                return@collectLatest
            }
            if (state.trackUri != watchedUri) {
                watchedUri = state.trackUri
                checksDone = 0
            }
            while (true) {
                val wallRemainingMs = PlaybackOptimisticPolicy.estimateWallRemainingMs(
                    durationMs = state.duration,
                    playbackPositionMs = state.playbackPosition,
                    positionTimestampMs = state.positionTimestamp,
                    playbackSpeed = state.playbackSpeed,
                    nowMs = SystemClock.elapsedRealtime(),
                ) ?: return@collectLatest
                // Zurückgespult oder wiederholt: Das nächste Songende bekommt wieder alle Kontrollen
                if (wallRemainingMs > TRACK_END_REARM_MS) checksDone = 0
                val waitMs = PlaybackOptimisticPolicy.trackEndCheckDelayMs(wallRemainingMs, checksDone)
                    ?: return@collectLatest
                delay(waitMs)
                checksDone++

                val remote = localRemoteOrNull() ?: return@collectLatest
                val pulled = pullRemoteState(remote)
                if (pulled == null) {
                    probeRemoteConnection()
                    fetchWebPlaybackState(force = true)
                    continue
                }
                val shown = state.snapshotPosition()
                val differs = PlaybackOptimisticPolicy.differsFromDisplayed(
                    pulledUri = pulled.track?.uri,
                    pulledPaused = pulled.isPaused,
                    pulledPositionMs = pulled.playbackPosition,
                    displayedUri = shown.trackUri,
                    displayedPaused = shown.isPaused,
                    displayedPositionMs = shown.playbackPosition,
                )
                if (differs) publishRemoteState(pulled)
            }
        }
    }

    private fun registerSpotifyBroadcastReceiver() {
        if (spotifyBroadcastReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (authState.value != AuthState.LoggedIn || !isForeground.value || isExternalDeviceActive.value) {
                    return
                }
                val action = intent?.action ?: return
                if (action == SPOTIFY_BROADCAST_METADATA) {
                    val broadcastTrackUri = intent.getStringExtra("id")
                    if (broadcastTrackUri.isNullOrBlank() || broadcastTrackUri == _playerState.value.trackUri) {
                        return
                    }
                    scheduleBroadcastRefresh()
                } else if (action == SPOTIFY_BROADCAST_PLAYBACK_STATE) {
                    val isPlayingExtra = if (intent.hasExtra("playing")) intent.getBooleanExtra("playing", true) else null
                    val playbackChanged = isPlayingExtra != null && isPlayingExtra != _playerState.value.isPlaying
                    val idExtra = intent.getStringExtra("id")
                    val uriChanged = !idExtra.isNullOrBlank() && idExtra != _playerState.value.trackUri
                    if (playbackChanged || uriChanged) {
                        scheduleBroadcastRefresh()
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(SPOTIFY_BROADCAST_METADATA)
            addAction(SPOTIFY_BROADCAST_PLAYBACK_STATE)
        }
        val registered = runCatching {
            ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            true
        }.getOrDefault(false)
        if (registered) {
            spotifyBroadcastReceiver = receiver
        }
    }

    private fun unregisterSpotifyBroadcastReceiver() {
        broadcastRefreshJob?.cancel()
        broadcastRefreshJob = null
        val receiver = spotifyBroadcastReceiver ?: return
        spotifyBroadcastReceiver = null
        runCatching { appContext.unregisterReceiver(receiver) }
    }

    private fun scheduleBroadcastRefresh() {
        broadcastRefreshJob?.cancel()
        broadcastRefreshJob = scope.launch {
            delay(60L)
            if (authState.value != AuthState.LoggedIn || !isForeground.value || isExternalDeviceActive.value) {
                return@launch
            }
            val connected = appRemote?.takeIf { it.isConnected }
            if (connected != null) {
                val pulled = pullRemoteState(connected)
                if (pulled != null) {
                    publishRemoteState(pulled)
                    return@launch
                }
            }
            fetchWebPlaybackState(force = true)
            pollWakeChannel.trySend(Unit)
        }
    }

    private suspend fun fetchWebPlaybackState(
        force: Boolean = false,
        expectedUri: String? = null,
        previousUri: String? = null,
        minIntervalMs: Long = DEFAULT_WEB_FETCH_MIN_INTERVAL_MS,
    ): Boolean {
        if (!force && _isRemoteConnected.value && !isExternalDeviceActive.value) return true
        val nowMs = SystemClock.elapsedRealtime()
        if (!force && nowMs - lastWebFetchRealtimeMs < minIntervalMs) return false
        lastWebFetchRealtimeMs = nowMs
        val fetchEpoch = playbackCommandEpoch.get()
        return try {
            val requestStartMs = SystemClock.elapsedRealtime()
            val response = withContext(Dispatchers.IO) { api.getPlaybackState() }
            val responseEndMs = SystemClock.elapsedRealtime()
            val capturedAtMs = requestStartMs + ((responseEndMs - requestStartMs) / 2L)
            if (playbackCommandEpoch.get() != fetchEpoch) return false
            // App Remote hat sich während der Abfrage verbunden und liefert ab jetzt den genaueren Stand
            if (!force && _isRemoteConnected.value && !isExternalDeviceActive.value) return true
            if (response.code() == 204) {
                if (deviceSwitch.isHolding(SystemClock.elapsedRealtime())) return false
                if (optimisticGate.isExpectingPlayback(SystemClock.elapsedRealtime())) {
                    return false
                }
                lastWebDisallows = null
                activeConnectDeviceId = null
                isExternalDeviceActive.value = false
                _playerState.update {
                    it.snapshotPosition().copy(
                        isPaused = true,
                        engine = if (it.isRemembered) PlaybackEngine.NONE else PlaybackEngine.WEB_API,
                    )
                }
                return true
            }
            val body = response.body() ?: return false
            applyWebPlaybackState(body, capturedAtMs, expectedUri = expectedUri, previousUri = previousUri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Web-PlaybackState nicht verfügbar: ${e.message}")
            false
        }
    }

    /** `false`, wenn die Antwort noch den Stand vor der letzten Nutzeraktion oder dem Gerätewechsel zeigt. */
    private fun applyWebPlaybackState(
        body: PlaybackStateDto,
        capturedAtMs: Long,
        expectedUri: String? = null,
        previousUri: String? = null,
    ): Boolean {
        val nowMs = SystemClock.elapsedRealtime()
        val device = body.device
        if (!deviceSwitch.accepts(device?.id, device?.name, device?.type, nowMs)) return false
        if (device?.id != null && !deviceSwitch.isPending(nowMs)) {
            activeConnectDeviceId = device.id.takeIf { !device.isRestricted }
            isExternalDeviceActive.value = !device.isRestricted && !device.type.equals("Smartphone", ignoreCase = true)
        }
        lastWebDisallows = body.actions?.disallows
        device?.name?.let { activeDeviceName = it }
        if (body.item == null) {
            onTrackNotReported(body, nowMs)
            return true
        }
        device?.id?.let { id ->
            if (trackReportingDeviceIds.add(id)) sourceStore.saveReportingDevices(trackReportingDeviceIds)
        }
        val returnedUri = body.item.uri
        val accept = optimisticGate.shouldAcceptWebState(
            uri = returnedUri,
            isPlaying = body.isPlaying,
            progressMs = body.progressMs ?: 0L,
            nowMs = nowMs,
        )
        if (!accept) return false
        optimisticGate.webStateAccepted(nowMs)
        val incoming = body.toUiState(capturedAtMs = capturedAtMs)
        _playerState.update { current -> incoming.withStableCover(current) }
        return PlaybackOptimisticPolicy.isWebStateSynced(
            returnedUri = returnedUri,
            expectedUri = expectedUri,
            previousUri = previousUri,
        )
    }

    /** Aktives Gerät ohne Song: Anzeige behalten und den Song über die Warteschlange zu ermitteln versuchen. */
    private fun onTrackNotReported(body: PlaybackStateDto, nowMs: Long) {
        val deviceId = body.device?.id
        val reportsTracks = body.device?.type.equals("Smartphone", ignoreCase = true)
        if (!reportsTracks && deviceId != null && trackReportingDeviceIds.remove(deviceId)) {
            sourceStore.saveReportingDevices(trackReportingDeviceIds)
        }
        if (deviceId != loggedSilentDeviceId) {
            loggedSilentDeviceId = deviceId
            DiagnosticsLogger.logInfo(
                LogCategory.PLAYBACK,
                "Gerät ohne Songangabe: ${body.device?.name ?: "unbekannt"} (${body.device?.type ?: "-"}), " +
                    "is_playing=${body.isPlaying}, Typ=${body.currentlyPlayingType ?: "-"}, " +
                    "Fortschritt=${body.progressMs ?: "-"}, Kontext=${body.context?.uri != null}",
            )
        }
        _playerState.update { it.withoutReportedTrack(body.isPlaying, reportsTracks, nowMs) }
        if (!reportsTracks) {
            startSilentClock()
            lookUpSilentTrack(body, nowMs)
        }
    }

    private fun lookUpSilentTrack(body: PlaybackStateDto, nowMs: Long) {
        val shown = _playerState.value
        val isUnknown = !shown.hasTrack || shown.isRemembered
        val intervalMs = if (isUnknown || shown.isPastEnd(nowMs)) SILENT_LOOKUP_URGENT_MS else SILENT_LOOKUP_INTERVAL_MS
        if (silentTrackLookupJob?.isActive == true || nowMs - lastSilentTrackLookupMs < intervalMs) return
        lastSilentTrackLookupMs = nowMs
        val epoch = playbackCommandEpoch.get()
        silentTrackLookupJob = scope.launch {
            val track = try {
                withContext(Dispatchers.IO) { api.getQueue().currentlyPlaying }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Song des Geräts nicht ermittelbar: ${e.message}")
                null
            }
            val uri = track?.uri ?: return@launch
            val foundAtMs = SystemClock.elapsedRealtime()
            if (playbackCommandEpoch.get() != epoch) return@launch
            if (uri == _playerState.value.trackUri) {
                if (_playerState.value.isRemembered) {
                    guessedTrackUri = uri
                    _playerState.update { it.asPlaying().copy(engine = PlaybackEngine.WEB_API) }
                }
                return@launch
            }
            if (!optimisticGate.shouldAcceptWebState(uri, isPlaying = true, progressMs = 0L, nowMs = foundAtMs)) return@launch
            optimisticGate.webStateAccepted(foundAtMs)
            val incoming = body.copy(item = track, isPlaying = true, progressMs = 0L).toUiState(foundAtMs)
            guessedTrackUri = uri
            _playerState.update { current ->
                incoming.copy(isShuffling = current.isShuffling, repeatMode = current.repeatMode)
            }
            onSilentDeviceAdvanced(uri)
        }
    }

    private fun PlaybackStateDto.toUiState(capturedAtMs: Long = SystemClock.elapsedRealtime()): PlayerUiState {
        val track = item
        val isEpisode = currentlyPlayingType == "episode" || track?.type == "episode" || track?.uri?.startsWith("spotify:episode:") == true
        val epId = if (isEpisode) (track?.id ?: SpotifyConfig.idFromUri(track?.uri)) else null
        if (isEpisode && epId != null) {
            fetchEpisodeMetadataAsync(epId)
        }
        val cachedMeta = epId?.let { episodeMetadataCache[it] }
        val desc = track?.description ?: cachedMeta?.description
        val htmlDesc = track?.htmlDescription ?: cachedMeta?.htmlDescription
        val chapters = cachedMeta?.chapters ?: PodcastChapterParser.parseChapters(desc ?: htmlDesc)

        val resolvedWebArtists = if (isEpisode) {
            emptyList()
        } else {
            track?.artists.orEmpty().mapNotNull { a ->
                val aName = a.name.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val aId = a.id?.takeIf { it.isNotBlank() } ?: SpotifyConfig.idFromUri(a.uri).orEmpty()
                val aUri = a.uri?.takeIf { it.isNotBlank() } ?: if (aId.isNotBlank()) "spotify:artist:$aId" else ""
                PlayerArtistRef(id = aId, name = aName, uri = aUri)
            }.distinctBy { it.id.ifBlank { it.name.lowercase() } }
        }

        return PlayerUiState(
            trackUri = track?.uri,
            trackId = track?.id ?: epId,
            title = track?.name.orEmpty(),
            artist = if (isEpisode) (track?.show?.name ?: cachedMeta?.showName ?: track?.album?.name.orEmpty().ifBlank { "Podcast" })
                     else (track?.artists?.joinToString(", ") { it.name }.orEmpty()),
            artistRefs = resolvedWebArtists,
            album = if (isEpisode) (track?.show?.name ?: cachedMeta?.showName ?: track?.album?.name.orEmpty()) else track?.album?.name.orEmpty(),
            albumUri = track?.album?.uri,
            coverUrl = track?.images.bestUrl() ?: track?.show?.images.bestUrl() ?: cachedMeta?.imageUrl ?: track?.album?.images.bestUrl(),
            isPaused = !isPlaying,
            playbackPosition = progressMs ?: 0L,
            duration = track?.durationMs ?: 0L,
            isShuffling = shuffleState,
            repeatMode = when (repeatState) {
                "track" -> RepeatMode.ONE
                "context" -> RepeatMode.ALL
                else -> RepeatMode.OFF
            },
            engine = if (_isRemoteConnected.value && !isExternalDeviceActive.value) PlaybackEngine.APP_REMOTE else PlaybackEngine.WEB_API,
            positionTimestamp = capturedAtMs,
            canSkipNext = !(actions?.disallows?.skippingNext == true),
            canSkipPrevious = true,
            canSeek = !(actions?.disallows?.seeking == true),
            isPodcastEpisode = isEpisode,
            episodeDescription = desc,
            episodeHtmlDescription = htmlDesc,
            podcastShowName = track?.show?.name ?: cachedMeta?.showName ?: track?.album?.name.orEmpty(),
            podcastShowId = track?.show?.id ?: cachedMeta?.showId,
            chapters = chapters,
        )
    }

    private fun retrofit2.Response<Unit>.requireOk() {
        if (!isSuccessful) throw retrofit2.HttpException(this)
    }

    private companion object {
        const val TAG = "SpotifyRemoteManager"
        const val DEFAULT_WEB_FETCH_MIN_INTERVAL_MS = 350L
        const val BOUNDARY_WEB_FETCH_MIN_INTERVAL_MS = 120L
        const val SPOTIFY_BROADCAST_METADATA = "com.spotify.music.metadatachanged"
        const val SPOTIFY_BROADCAST_PLAYBACK_STATE = "com.spotify.music.playbackstatechanged"
        const val WEB_REFRESH_FIRST_DELAY_MS = 300L
        const val WEB_REFRESH_RETRY_DELAY_MS = 480L
        const val WEB_REFRESH_FINAL_DELAY_MS = 750L
        const val OPTIMISTIC_HOLD_MS = 2_200L
        const val SKIP_PREVIOUS_VERIFY_DELAY_MS = 700L
        const val OPTIMISTIC_MAX_IN_FLIGHT_MS = 12_000L
        const val WEB_DISALLOWS_MAX_AGE_MS = 10_000L
        const val TRACK_END_REARM_MS = 5_000L
        const val CONNECTION_PROBE_TIMEOUT_MS = 2_000L
        const val MAX_RECONNECTS_PER_WINDOW = 4
        val RECONNECT_BACKOFF_MS = longArrayOf(350L, 1_500L, 4_000L)
        const val TRANSFER_SETTLE_MS = 600L
        const val SILENT_CONNECT_TIMEOUT_MS = 10_000L
        const val INTERACTIVE_DIALOG_APPEAR_TIMEOUT_MS = 12_000L
        const val INTERACTIVE_CONNECT_TIMEOUT_MS = 60_000L
        const val INTERACTIVE_TAP_DEBOUNCE_MS = 8_000L
        const val SILENT_RECONNECT_COOLDOWN_MS = 60_000L
        const val SPOTIFY_WAKE_WINDOW_MS = 120_000L
        const val DEVICE_WAKE_POLL_MAX_MS = 2_000L
        const val LOCAL_WAKE_MAX_WAIT_MS = 2_400L
        const val LOCAL_WAKE_POLL_MS = 100L
        const val TRANSFER_ATTEMPTS = 3
        const val CONTEXT_LOOKUP_TIMEOUT_MS = 400L
        const val SILENT_QUEUE_TIMEOUT_MS = 800L
        const val SILENT_QUEUE_SIZE = 15
        const val SILENT_QUEUE_REFILL_BELOW = 8
        const val TOP_UP_DELAY_MS = 1_500L
        const val TOP_UP_GAP_MS = 350L
        const val SKIP_SWITCH_WAIT_MS = 8_000L
        const val SILENT_SKIP_REPEAT_MS = 2_500L
        const val PREVIOUS_RESTARTS_AFTER_MS = 3_000L
        const val SKIP_REPAIR_DELAY_MS = 1_200L
        const val QUEUE_CHECKS = 4
        const val QUEUE_CHECK_DELAY_MS = 350L

        /** Zusatzabfragen für Geräte ohne Songangabe; sparsam, damit Spotifys Anfragelimit nicht greift. */
        const val SILENT_LOOKUP_INTERVAL_MS = 12_000L
        const val SILENT_LOOKUP_URGENT_MS = 5_000L
        const val TRANSFER_RETRY_DELAY_MS = 400L
        const val MAX_URIS = 80
    }
}

/** Bedienbefehle quittiert Spotify in wenigen Millisekunden; danach ist die Verbindung verdächtig. */
private const val APP_REMOTE_TRANSPORT_TIMEOUT_MS = 2_500L

/** Song-Starts können auf das Netz warten und dürfen deshalb länger brauchen. */
private const val APP_REMOTE_PLAY_TIMEOUT_MS = 4_500L

/**
 * Spotify hat einen App-Remote-Aufruf nicht rechtzeitig beantwortet.
 *
 * Bewusst eine normale Exception: `TimeoutCancellationException` ist eine `CancellationException` und
 * würde als „Coroutine abgebrochen“ durchgereicht – der Befehl verschwände ohne Fallback und ohne Meldung.
 */
private class AppRemoteTimeoutException(timeoutMs: Long) :
    IOException(currentAppStrings.playerTexts.remoteNoResponse.fill("millis" to timeoutMs)),
    HasUserMessage

/** Unterscheidet ein Ergebnis `null` von der Zeitüberschreitung in [withTimeoutOrNull]. */
private class CallOutcome<T>(val value: T)

/**
 * Wandelt ein App-Remote-[CallResult] nicht-blockierend in eine suspendierende Funktion um.
 * Wichtig: Darf NICHT `await` heißen, da `PendingResultBase.await()` eine blockierende
 * Java-Member-Methode (`CountDownLatch.await()`) ist, die auf dem Main-Thread zu einem Deadlock/ANR
 * führt!
 */
private suspend fun <T> CallResult<T>.awaitResult(timeoutMs: Long = APP_REMOTE_TRANSPORT_TIMEOUT_MS): T {
    val outcome = withTimeoutOrNull(timeoutMs) {
        CallOutcome(
            suspendCancellableCoroutine<T> { continuation ->
                setResultCallback { result -> if (continuation.isActive) continuation.resume(result) }
                setErrorCallback { error -> if (continuation.isActive) continuation.resumeWithException(error) }
                continuation.invokeOnCancellation { cancel() }
            },
        )
    } ?: throw AppRemoteTimeoutException(timeoutMs)
    return outcome.value
}
