package com.spotify.expressive.ui.player

import android.app.Activity
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.spotify.expressive.data.SpotifyConfig
import com.spotify.expressive.data.audio.SleepTimerManager
import com.spotify.expressive.data.audio.SleepTimerState
import com.spotify.expressive.data.blocklist.BlockedSongGuard
import com.spotify.expressive.data.blocklist.PlayableTracks
import com.spotify.expressive.data.lyrics.LrcLibRepository
import com.spotify.expressive.data.lyrics.LyricsUiState
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.model.ConnectDeviceList
import com.spotify.expressive.domain.model.DeviceSwitchTarget
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.QueueState
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.playback.PlaybackRules
import com.spotify.expressive.domain.playback.restartPositionMs
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaybackAlert
import com.spotify.expressive.domain.repository.PlaybackController
import com.spotify.expressive.ui.i18n.blocklistTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Zentrales ViewModel für Mini-Player, Vollbild-NowPlayingScreen, LRCLIB Synced Lyrics
 * und globale Playback-Aktionen. Interpoliert die aktuelle Songposition mit 50ms-Auflösung
 * für den `WavyLinearProgressIndicator` und das Wort-für-Wort-Karaoke-Highlighting.
 */
class PlayerViewModel(
    private val playbackController: PlaybackController,
    private val libraryRepository: LibraryRepository,
    private val sleepTimerManager: SleepTimerManager? = null,
    private val lrcLibRepository: LrcLibRepository = LrcLibRepository(),
    private val blockedSongs: BlockedSongGuard? = null,
    private val playbackRules: PlaybackRules? = null,
) : ViewModel() {

    val playerState: StateFlow<PlayerUiState> = playbackController.playerState
    val isRemoteConnected: StateFlow<Boolean> = playbackController.isRemoteConnected
    val isRemoteConnecting: StateFlow<Boolean> = playbackController.isRemoteConnecting
    val needsRemoteAuthorization: StateFlow<Boolean> = playbackController.needsRemoteAuthorization

    private val _livePositionMs = MutableStateFlow(0L)
    val livePositionMs: StateFlow<Long> = _livePositionMs.asStateFlow()
    private var livePositionTrackUri: String? = null

    private val _isCurrentTrackLiked = MutableStateFlow(false)
    val isCurrentTrackLiked: StateFlow<Boolean> = _isCurrentTrackLiked.asStateFlow()

    private val _isCurrentEpisodeSaved = MutableStateFlow(false)
    val isCurrentEpisodeSaved: StateFlow<Boolean> = _isCurrentEpisodeSaved.asStateFlow()

    private val fallbackSleepTimerState = MutableStateFlow(SleepTimerState())
    val sleepTimerState: StateFlow<SleepTimerState> = sleepTimerManager?.state ?: fallbackSleepTimerState.asStateFlow()

    private val _sleepTimerSecondsLeft = MutableStateFlow<Int?>(null)
    val sleepTimerSecondsLeft: StateFlow<Int?> = _sleepTimerSecondsLeft.asStateFlow()

    private var sleepTimerJob: Job? = null

    private val _lyricsState = MutableStateFlow<LyricsUiState>(LyricsUiState.Idle)
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _devices = MutableStateFlow<List<PlaybackDevice>>(emptyList())
    val devices: StateFlow<List<PlaybackDevice>> = _devices.asStateFlow()

    /** Nur vom Main-Thread aus verwenden. */
    private val connectDevices = ConnectDeviceList()
    private var deviceSwitchJob: Job? = null

    /** Laufender oder gescheiterter Gerätewechsel für den Connect Hub. */
    @Immutable
    data class DeviceSwitchUiState(
        val targetId: String? = null,
        val isRunning: Boolean = false,
        val errorMessage: String? = null,
    )

    private val _deviceSwitch = MutableStateFlow(DeviceSwitchUiState())
    val deviceSwitch: StateFlow<DeviceSwitchUiState> = _deviceSwitch.asStateFlow()

    private val _queueState = MutableStateFlow(QueueState())
    val queueState: StateFlow<QueueState> = _queueState.asStateFlow()

    private val _isQueueLoading = MutableStateFlow(false)
    val isQueueLoading: StateFlow<Boolean> = _isQueueLoading.asStateFlow()

    /** Cover-URL des vorherigen Songs (aus Session-Verlauf oder aktivem Kontext) für verzögerungsfreies Zurück-Swipen. */
    private val _previousTrackCoverUrl = MutableStateFlow<String?>(null)
    val previousTrackCoverUrl: StateFlow<String?> = _previousTrackCoverUrl.asStateFlow()

    /** Cover-URL des nächsten Songs (aus echter Spotify-Queue, Forward-Verlauf oder Kontext) für verzögerungsfreies Vorwärts-Swipen. */
    private val _nextTrackCoverUrl = MutableStateFlow<String?>(null)
    val nextTrackCoverUrl: StateFlow<String?> = _nextTrackCoverUrl.asStateFlow()

    /** Bis zu 3 kommende Cover-URLs zum Vorabladen in Coil & AlbumPaletteExtractor. */
    private val _upcomingCoverUrls = MutableStateFlow<List<String>>(emptyList())
    val upcomingCoverUrls: StateFlow<List<String>> = _upcomingCoverUrls.asStateFlow()

    private val previousTrackHistory = ArrayDeque<Pair<String, String?>>()
    private val forwardTrackHistory = ArrayDeque<Pair<String, String?>>()
    private var lastTrackedUri: String? = null
    private var isLastTrackedConfirmed = false
    private var lastTrackedCoverUrl: String? = null
    private var queueRefreshJob: Job? = null
    private var contextTracksFetchJob: Job? = null
    private var devicesRefreshJob: Job? = null
    private var likedStatusJob: Job? = null
    private var lastLyricsRequestedUri: String? = null

    /** Vom Nutzer explizit zur Warteschlange hinzugefügte Songs (stehen VOR den kommenden Playlist-Songs). */
    private val userQueuedTracks = MutableStateFlow<List<Track>>(emptyList())

    /** Aktuelle Playlist- / Kontext-Trackliste in Wiedergabereihenfolge (für UI-Vorschau & Stale-Queue-Schutz). */
    private val contextTracks = MutableStateFlow<List<Track>>(emptyList())

    /** Schnelles Lookup-Set aller URIs der aktuell gestarteten Playlist / Liste. */
    @Volatile
    private var activeContextTrackUris: Set<String> = emptySet()

    /**
     * Titel der aktiven Liste. Spotify ersetzt Songs je nach Region durch eine gleichnamige Ausgabe mit anderer
     * URI; ohne den Titelvergleich gälte so ein Song als fremd und würde mitten im Start neu gestartet.
     */
    @Volatile
    private var activeContextTitles: Set<String> = emptySet()

    /**
     * `true`, wenn [activeContextTrackUris] die komplette Playlist abdeckt. Bei einer erst teilweise geladenen
     * Liste ist ein unbekannter Song kein Beweis für einen alten Queue-Rest, sondern meist nur noch nicht geladen.
     */
    @Volatile
    private var isActiveContextComplete: Boolean = false

    /** URIs der direkt zuvor abgespielten Playlist / Lieblingssongs zur Erkennung alter Queue-Reste. */
    @Volatile
    private var previousSessionTrackUris: Set<String> = emptySet()

    @Volatile
    private var activeSessionShuffle: Boolean = false

    private val shuffledContextOrder = ArrayDeque<Track>()

    /** Zuletzt von Spotify (`GET /v1/me/player/queue`) gemeldeter nächster Track am Kopf der Warteschlange. */
    @Volatile
    private var lastRemoteQueueHeadUri: String? = null

    @Volatile
    private var lastSkipNextRealtimeMs: Long = 0L

    @Volatile
    private var lastStaleRedirectRealtimeMs: Long = 0L

    @Volatile
    private var activeContextUri: String? = null

    @Volatile
    private var currentContextIndex: Int = -1

    /** Lokaler Metadaten-Cache (URI -> Track), damit eingereihte Songs sofort mit Cover & Künstler angezeigt werden. */
    private val trackCatalog = java.util.concurrent.ConcurrentHashMap<String, Track>()

    data class RemoteVolumeOverlayState(
        val deviceName: String,
        val deviceType: String,
        val volumePercent: Int,
        val timestamp: Long = SystemClock.elapsedRealtime(),
    )

    private val _remoteVolumeOverlay = MutableStateFlow<RemoteVolumeOverlayState?>(null)
    val remoteVolumeOverlay: StateFlow<RemoteVolumeOverlayState?> = _remoteVolumeOverlay.asStateFlow()

    private val _playbackStarts = MutableStateFlow(0)

    /** Zählt jeden Start durch den Nutzer. Wer Songs erst noch lädt, erkennt daran, dass er inzwischen etwas anderes hören will. */
    val playbackStarts: StateFlow<Int> = _playbackStarts.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<PlaybackAlert>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<PlaybackAlert> = _snackbarMessages.asSharedFlow()

    /** Laufende Play-/Skip-Befehle in Eingabereihenfolge. Nur vom Main-Thread aus verwenden. */
    private val transportJobs = ArrayDeque<Job>()
    private var playCommandJob: Job? = null
    private var transportSequence = 0L

    private var lyricsJob: Job? = null
    private var devicesPollingJob: Job? = null
    private var volumeDebounceJob: Job? = null
    private var volumeOverlayHideJob: Job? = null

    init {
        // Flüssige Positions-Interpolation während der Wiedergabe (nur wenn App aktiv im Vordergrund ist)
        viewModelScope.launch(Dispatchers.Main.immediate) {
            ProcessLifecycleOwner.get().lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                playerState.collectLatest { state ->
                    updateLivePosition(state)
                    while (state.isPlaying && state.positionTimestamp > 0L) {
                        delay(LIVE_POSITION_TICK_MS)
                        updateLivePosition(state)
                    }
                }
            }
        }

        // Prüfe bei jedem Wechsel Like- / Saved-Status, synchronisiere Queue & lade Synced Lyrics (nur bei Musik)
        viewModelScope.launch {
            playerState
                .map { Triple(it.trackUri, it.title, it.isPodcastEpisode) }
                .distinctUntilChanged()
                .collect { (trackUri, title, isPodcast) ->
                    if (!trackUri.isNullOrBlank()) {
                        // Schutz gegen veraltete Spotify-Warteschlangen-Einträge beim Playlist-Wechsel:
                        // Wenn der Nutzer von Lieblingssongs / Playlist A auf Playlist B gewechselt hat und Spotify
                        // nach dem ersten Song trotzdem noch einen alten Song aus der vorherigen Queue zieht,
                        // wird dieser sofort abgefangen und direkt durch den echten nächsten Song aus Playlist B ersetzt.
                        val nowMs = SystemClock.elapsedRealtime()
                        val isExplicitUserQueued = userQueuedTracks.value.any { it.uri == trackUri }
                        // Solange ein Play-Befehl noch unterwegs ist, kann die Meldung vom bisherigen Song stammen
                        val isPlayCommandInFlight = playCommandJob?.isActive == true
                        val isForeignToActiveContext = !isPodcast &&
                            !isPlayCommandInFlight &&
                            activeContextTrackUris.isNotEmpty() &&
                            !belongsToActiveContext(trackUri, title) &&
                            !isExplicitUserQueued
                        val cameFromPreviousSession = isActiveContextComplete && trackUri in previousSessionTrackUris
                        val wasRecentSkipInApp = isActiveContextComplete && nowMs - lastSkipNextRealtimeMs < 2_500L
                        val canRedirect = nowMs - lastStaleRedirectRealtimeMs > 1_200L

                        if (isForeignToActiveContext && (cameFromPreviousSession || wasRecentSkipInApp) && canRedirect) {
                            val nextTarget = pickNextTrackFromActiveContext(lastTrackedUri)
                            if (nextTarget != null) {
                                DiagnosticsLogger.logInfo(
                                    LogCategory.PLAYBACK,
                                    "Alter Queue-Track ($trackUri) aus vorheriger Liste abgefangen – spiele stattdessen '${nextTarget.first.name}' aus aktiver Playlist",
                                )
                                launchPlaySpecificTrackInActiveSession(nextTarget.first, nextTarget.second)
                                return@collect
                            }
                        } else if (isForeignToActiveContext && !cameFromPreviousSession && !wasRecentSkipInApp && nowMs - lastStaleRedirectRealtimeMs > 2_500L) {
                            // Externe Wiedergabe (z. B. offizielle Spotify-App oder PC) respektieren und alten Kontext freigeben
                            contextTracksFetchJob?.cancel()
                            activeContextUri = null
                            activeContextTrackUris = emptySet()
                            activeContextTitles = emptySet()
                            isActiveContextComplete = false
                            contextTracks.value = emptyList()
                            currentContextIndex = -1
                            shuffledContextOrder.clear()
                        }

                        updatePreviousTrackHistory(trackUri, playerState.value.coverUrl)
                        onTrackUriChangedForQueue(trackUri)
                        refreshDevicesDebounced()
                    }
                    val trackId = playerState.value.trackId
                    refreshSavedStatus(trackId, isPodcast)
                    if (!isPodcast && !trackUri.isNullOrBlank() && title.isNotBlank()) {
                        loadLyricsForCurrentTrack()
                    } else {
                        lyricsJob?.cancel()
                        _lyricsState.value = LyricsUiState.Idle
                    }
                }
        }

        // Cover-URL nachziehen, falls sie erst einen Tick nach trackUri eintrifft
        viewModelScope.launch {
            playerState
                .map { it.trackUri to it.coverUrl }
                .distinctUntilChanged()
                .collect { (uri, cover) ->
                    if (!uri.isNullOrBlank() && uri == lastTrackedUri && !cover.isNullOrBlank()) {
                        lastTrackedCoverUrl = cover
                    }
                }
        }

        // Der Song aus der letzten Sitzung zählt erst als gespielt, wenn Spotify ihn bestätigt
        viewModelScope.launch {
            playerState
                .map { it.trackUri.takeUnless { _ -> it.isRemembered } }
                .distinctUntilChanged()
                .collect { uri -> if (uri != null && uri == lastTrackedUri) isLastTrackedConfirmed = true }
        }

        // Synchronisiere Like-Änderungen aus anderen Screens
        viewModelScope.launch {
            libraryRepository.likedChanges.collect { (changedTrackId, liked) ->
                if (changedTrackId == playerState.value.trackId) {
                    _isCurrentTrackLiked.value = liked
                }
            }
        }

        // Synchronisiere Episode-Saved-Änderungen aus anderen Screens
        viewModelScope.launch {
            libraryRepository.episodeSavedChanges.collect { (changedEpisodeId, saved) ->
                if (changedEpisodeId == playerState.value.trackId) {
                    _isCurrentEpisodeSaved.value = saved
                }
            }
        }

        // SleepTimerManager-Events & Rückwärtskompatibilität für sleepTimerSecondsLeft
        if (sleepTimerManager != null) {
            viewModelScope.launch {
                sleepTimerManager.state.collect { timerState ->
                    _sleepTimerSecondsLeft.value = timerState.secondsLeftOrNull
                }
            }
            viewModelScope.launch {
                sleepTimerManager.snackbarEvents.collect { msg ->
                    _snackbarMessages.tryEmit(PlaybackAlert(msg))
                }
            }
        }

        viewModelScope.launch {
            playbackController.remoteAlerts.collect { alert ->
                _snackbarMessages.tryEmit(alert)
            }
        }
    }

    private fun updateLivePosition(state: PlayerUiState) {
        _livePositionMs.value = nextLivePositionMs(
            displayedMs = _livePositionMs.value,
            measuredMs = interpolatedPositionMs(state),
            isSameTrack = state.trackUri == livePositionTrackUri,
        )
        livePositionTrackUri = state.trackUri
    }

    private fun interpolatedPositionMs(state: PlayerUiState): Long {
        val base = state.playbackPosition.coerceAtLeast(0L)
        if (!state.isPlaying || state.positionTimestamp <= 0L) return base
        val elapsed = ((SystemClock.elapsedRealtime() - state.positionTimestamp) * state.playbackSpeed).toLong()
        val durationCap = state.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        return (state.playbackPosition + elapsed).coerceIn(0L, durationCap)
    }

    /**
     * Lädt den Herz-/Gespeichert-Status in einem eigenen Job: Eine langsame Antwort darf weder die Lyrics noch
     * die Verarbeitung des nächsten Songwechsels aufhalten.
     */
    private fun refreshSavedStatus(trackId: String?, isPodcast: Boolean) {
        likedStatusJob?.cancel()
        if (isPodcast) {
            _isCurrentTrackLiked.value = false
        } else {
            _isCurrentEpisodeSaved.value = false
        }
        if (trackId.isNullOrBlank()) {
            _isCurrentTrackLiked.value = false
            _isCurrentEpisodeSaved.value = false
            return
        }
        likedStatusJob = viewModelScope.launch {
            if (isPodcast) {
                libraryRepository.isEpisodeSaved(trackId).onSuccess { saved ->
                    if (playerState.value.trackId == trackId) _isCurrentEpisodeSaved.value = saved
                }
            } else {
                libraryRepository.isLiked(listOf(trackId)).onSuccess { list ->
                    if (playerState.value.trackId == trackId) {
                        _isCurrentTrackLiked.value = list.firstOrNull() == true
                    }
                }
            }
        }
    }

    /**
     * Startet einen neuen Song oder Kontext. Ältere Play-/Skip-Befehle sind damit überholt und werden verworfen.
     */
    private fun launchPlayCommand(block: suspend () -> Unit) {
        transportJobs.forEach { it.cancel() }
        transportJobs.clear()
        playCommandJob = launchTransport(previous = null, block = block)
    }

    /**
     * Hängt ein „Weiter“/„Zurück“ hinten an. Schnelles Mehrfach-Tippen wird so der Reihe nach ausgeführt, statt
     * dass jeder Tipp den vorherigen noch laufenden Sprung abbricht.
     */
    private fun launchSkipCommand(block: suspend () -> Unit) {
        transportJobs.removeAll { it.isCompleted }
        launchTransport(previous = transportJobs.lastOrNull(), block = block)
    }

    private fun launchTransport(previous: Job?, block: suspend () -> Unit): Job {
        val sequence = ++transportSequence
        val job = viewModelScope.launch {
            previous?.join()
            runPlaybackCatching { block() }.onFailure {
                // Nur zurückrollen, wenn inzwischen kein neuerer Befehl die Anzeige bestimmt
                if (sequence == transportSequence) playbackController.revertOptimisticState()
                emitError(it)
            }
        }
        transportJobs.addLast(job)
        return job
    }

    fun loadLyricsForCurrentTrack() {
        val state = playerState.value
        val uri = state.trackUri ?: return
        if (state.title.isBlank()) return
        if (lyricsJob?.isActive == true && lastLyricsRequestedUri == uri) return
        lastLyricsRequestedUri = uri
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _lyricsState.value = LyricsUiState.Loading
            _lyricsState.value = lrcLibRepository.getLyrics(
                trackUri = uri,
                trackName = state.title,
                artistName = state.artist,
                albumName = state.album,
                durationMs = state.duration,
            )
        }
    }

    fun togglePlayPause() {
        if (sleepTimerState.value.isFadingOut) {
            sleepTimerManager?.onManualPlaybackOrVolumeUp(restoreLocalVolume = true)
        }
        viewModelScope.launch {
            runPlaybackCatching { playbackController.togglePlayPause() }
                .onFailure { emitError(it) }
        }
    }

    fun onUserVolumeUpPressed() {
        if (sleepTimerState.value.isFadingOut) {
            sleepTimerManager?.onManualPlaybackOrVolumeUp(restoreLocalVolume = false)
        }
    }

    fun authorizeAppRemote(activity: Activity) {
        val started = playbackController.authorizeAppRemote(activity)
        if (!started) {
            _snackbarMessages.tryEmit(
                PlaybackAlert(currentAppStrings.playerTexts.spotifyMissingForRemote),
            )
        }
    }

    fun markSpotifyAppLaunchedForWake() {
        playbackController.markSpotifyAppLaunchedForWake()
    }

    fun switchToThisPhone(activity: Activity? = null) {
        startDeviceSwitch(
            uiTargetId = THIS_PHONE_ID,
            target = DeviceSwitchTarget(id = null, type = "Smartphone"),
            announcement = currentAppStrings.playerTexts.switchingToPhone,
        ) { playbackController.switchToLocalDevice(activity) }
    }

    fun skipNext() {
        blockedSongs?.onSkipPressed(isBack = false)
        val currentUri = playerState.value.trackUri
        lastSkipNextRealtimeMs = SystemClock.elapsedRealtime()

        // Prüfen, ob am Kopf der Spotify-Queue noch ein veralteter Song aus Lieblingssongs / einer vorherigen
        // Playlist hängt (z. B. nach Wechsel von `uris`-Liste auf `context_uri`). Wenn keine manuelle
        // Nutzer-Warteschlange aktiv ist, überspringen wir den Fremd-Track direkt und spielen exakt den
        // nächsten Song der aktuell ausgewählten Playlist ab!
        val hasUserQueued = userQueuedTracks.value.isNotEmpty()
        val remoteHead = lastRemoteQueueHeadUri
        val isRemoteHeadStale = !hasUserQueued &&
            isActiveContextComplete &&
            activeContextTrackUris.isNotEmpty() &&
            remoteHead != null &&
            remoteHead != currentUri &&
            !belongsToActiveContext(remoteHead, trackCatalog[remoteHead]?.name)

        if (isRemoteHeadStale) {
            val nextTarget = pickNextTrackFromActiveContext(currentUri)
            if (nextTarget != null) {
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "skipNext(): veraltete Fremd-Queue ($remoteHead) übersprungen -> spiele '${nextTarget.first.name}' aus aktiver Playlist",
                )
                forwardTrackHistory.clear()
                launchPlaySpecificTrackInActiveSession(nextTarget.first, nextTarget.second)
                return
            }
        }

        val optimisticNextTrack: Track? =
            forwardTrackHistory.lastOrNull()?.first?.let { trackCatalog[it] }
                ?: _queueState.value.queue.dropWhile { it.uri == currentUri }.firstOrNull()
                ?: run {
                    val ctx = contextTracks.value
                    if (ctx.isNotEmpty() && !(activeSessionShuffle || playerState.value.isShuffling)) {
                        val curIdx = currentUri?.let { u -> ctx.indexOfFirst { it.uri == u }.takeIf { it >= 0 } } ?: currentContextIndex
                        if (curIdx in ctx.indices) ctx[(curIdx + 1) % ctx.size] else null
                    } else null
                }

        if (optimisticNextTrack != null) {
            playbackController.applyOptimisticTrack(optimisticNextTrack)
            _livePositionMs.value = 0L
        } else {
            // Optimistisch den Kopf der Queue/Forward-History vorrücken, damit auch schnelle Mehrfach-Swipes
            // nach vorne sofort das korrekte nächste Cover vorgeladen haben (0ms Lag!).
            if (forwardTrackHistory.isNotEmpty()) {
                forwardTrackHistory.removeLast()
            } else {
                val currentQ = _queueState.value.queue
                val filtered = currentQ.dropWhile { it.uri == currentUri }
                if (filtered.isNotEmpty()) {
                    _queueState.value = _queueState.value.copy(queue = filtered.drop(1))
                }
            }
            refreshUpcomingCoverUrls(currentUri)
        }

        launchSkipCommand { playbackController.skipNext() }
    }

    fun skipPrevious() {
        val livePositionMs = _livePositionMs.value
        val restartMs = restartPositionMs(livePositionMs, playbackRules?.ownStartMs() ?: 0L, RESTART_INSTEAD_OF_PREVIOUS_MS)
        if (restartMs != null) {
            // Ausdrücklich an den Anfang spulen: „Zurück“ der Web API ginge hier zum vorherigen Song
            _livePositionMs.value = restartMs
            playbackRules?.onUserSeek(restartMs)
            launchSkipCommand { playbackController.seekTo(restartMs) }
            return
        }
        blockedSongs?.onSkipPressed(isBack = true)
        if (livePositionMs >= RESTART_INSTEAD_OF_PREVIOUS_MS && playerState.value.engine == PlaybackEngine.APP_REMOTE) {
            // Kurz nach einem eigenen Start: Die Spotify-App hält das für mitten im Song und spränge nur an den Anfang
            playbackRules?.onUserSeek(0L)
            launchSkipCommand {
                playbackController.seekTo(0L)
                showPreviousTrack()
                playbackController.skipPrevious()
            }
            return
        }
        showPreviousTrack()
        launchSkipCommand { playbackController.skipPrevious() }
    }

    private fun showPreviousTrack() {
        val currentUri = playerState.value.trackUri
        val optimisticPrevTrack: Track? = previousTrackHistory.lastOrNull()?.first?.let { trackCatalog[it] }
            ?: run {
                val ctx = contextTracks.value
                if (ctx.isNotEmpty()) {
                    val curIdx = currentUri?.let { u -> ctx.indexOfFirst { it.uri == u }.takeIf { it >= 0 } } ?: currentContextIndex
                    if (curIdx > 0 && curIdx - 1 in ctx.indices) ctx[curIdx - 1] else null
                } else null
            }
        if (optimisticPrevTrack != null) {
            playbackController.applyOptimisticTrack(optimisticPrevTrack)
            _livePositionMs.value = 0L
        }
    }

    fun seekToFraction(fraction: Float) {
        val duration = playerState.value.duration
        if (duration <= 0L) return
        val targetMs = (duration * fraction.coerceIn(0f, 1f)).toLong()
        seekToMs(targetMs)
    }

    fun seekToMs(targetMs: Long) {
        val safeTarget = targetMs.coerceAtLeast(0L)
        playbackRules?.onUserSeek(safeTarget)
        _livePositionMs.value = safeTarget
        viewModelScope.launch {
            runPlaybackCatching { playbackController.seekTo(safeTarget) }
                .onFailure { emitError(it) }
        }
    }

    fun toggleShuffle() {
        val next = !playerState.value.isShuffling
        activeSessionShuffle = next
        shuffledContextOrder.clear()
        if (next && contextTracks.value.isNotEmpty()) {
            val currentUri = playerState.value.trackUri
            shuffledContextOrder.addAll(contextTracks.value.filter { it.uri != currentUri }.shuffled())
        }
        viewModelScope.launch {
            runPlaybackCatching { playbackController.setShuffle(next) }
                .onFailure { emitError(it) }
        }
    }

    fun cycleRepeatMode() {
        val next = playerState.value.repeatMode.next()
        viewModelScope.launch {
            runPlaybackCatching { playbackController.setRepeat(next) }
                .onFailure { emitError(it) }
        }
    }

    fun toggleCurrentTrackLike() {
        val trackId = playerState.value.trackId ?: return
        val target = !_isCurrentTrackLiked.value
        _isCurrentTrackLiked.value = target
        viewModelScope.launch {
            libraryRepository.setLiked(trackId, target)
                .onFailure {
                    _isCurrentTrackLiked.value = !target
                    emitError(it)
                }
        }
    }

    fun seekForward15s() {
        playbackRules?.onUserSeek(_livePositionMs.value + 15_000L)
        viewModelScope.launch {
            runPlaybackCatching { playbackController.seekToRelative(15000L) }
                .onFailure { emitError(it) }
        }
    }

    fun seekBack15s() {
        playbackRules?.onUserSeek((_livePositionMs.value - 15_000L).coerceAtLeast(0L))
        viewModelScope.launch {
            runPlaybackCatching { playbackController.seekToRelative(-15000L) }
                .onFailure { emitError(it) }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        playbackRules?.onSpeedChosen(speed)
        viewModelScope.launch {
            runPlaybackCatching { playbackController.setPlaybackSpeed(speed) }
                .onFailure { emitError(it) }
        }
    }

    fun playEpisode(episode: PodcastEpisode) {
        beginNewPlaybackSession(
            newContextUri = null,
            tracks = emptyList(),
            startIndex = -1,
            shuffle = false,
        )
        val startPos = if (episode.fullyPlayed) 0L else episode.resumePositionMs.coerceAtLeast(0L)
        playbackController.applyOptimisticEpisode(episode, startPos)
        _livePositionMs.value = startPos
        launchPlayCommand { playbackController.playUriWithPosition(episode.uri, startPos) }
    }

    fun toggleCurrentEpisodeSaved() {
        val episodeId = playerState.value.trackId ?: return
        val target = !_isCurrentEpisodeSaved.value
        _isCurrentEpisodeSaved.value = target
        viewModelScope.launch {
            libraryRepository.setEpisodeSaved(episodeId, target)
                .onFailure {
                    _isCurrentEpisodeSaved.value = !target
                    emitError(it)
                }
        }
    }

    fun setSleepTimerFadeOutEnabled(enabled: Boolean) {
        sleepTimerManager?.setFadeOutEnabled(enabled)
    }

    fun setSleepTimerFadeOutDuration(seconds: Int) {
        sleepTimerManager?.setFadeOutDuration(seconds)
    }

    fun setSleepTimer(minutes: Int) {
        val manager = sleepTimerManager
        if (manager != null) {
            val activeExt = _devices.value.firstOrNull { it.isActive && !it.type.equals("Smartphone", ignoreCase = true) }
            manager.startMinutes(minutes, activeExt)
            return
        }
        sleepTimerJob?.cancel()
        _sleepTimerSecondsLeft.value = minutes * 60
        _snackbarMessages.tryEmit(PlaybackAlert(currentAppStrings.playerTexts.timerSet.fill("minutes" to minutes)))
        sleepTimerJob = viewModelScope.launch {
            var remaining = minutes * 60
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                _sleepTimerSecondsLeft.value = remaining
            }
            _sleepTimerSecondsLeft.value = null
            playbackController.pause()
            _snackbarMessages.tryEmit(PlaybackAlert(currentAppStrings.playerTexts.timerExpired))
        }
    }

    fun setSleepTimerEndOfEpisode() {
        val manager = sleepTimerManager
        if (manager != null) {
            val activeExt = _devices.value.firstOrNull { it.isActive && !it.type.equals("Smartphone", ignoreCase = true) }
            manager.startEndOfCurrentTrack(activeExt)
            return
        }
        sleepTimerJob?.cancel()
        val duration = playerState.value.duration
        val currentPos = livePositionMs.value
        val remainingMs = (duration - currentPos).coerceAtLeast(0L)
        val remainingSec = (remainingMs / 1000L).toInt().coerceAtLeast(1)
        _sleepTimerSecondsLeft.value = remainingSec
        _snackbarMessages.tryEmit(PlaybackAlert(currentAppStrings.playerTexts.timerEndOfEpisode))
        sleepTimerJob = viewModelScope.launch {
            var remaining = remainingSec
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                _sleepTimerSecondsLeft.value = remaining
                val cur = livePositionMs.value
                val dur = playerState.value.duration
                if (dur > 0 && cur >= dur - 1500L) {
                    break
                }
            }
            _sleepTimerSecondsLeft.value = null
            playbackController.pause()
            _snackbarMessages.tryEmit(PlaybackAlert(currentAppStrings.playerTexts.episodeEnded))
        }
    }

    fun cancelSleepTimer() {
        if (sleepTimerManager != null) {
            sleepTimerManager.cancel()
            return
        }
        sleepTimerJob?.cancel()
        _sleepTimerSecondsLeft.value = null
        _snackbarMessages.tryEmit(PlaybackAlert(currentAppStrings.playerTexts.timerCancelled))
    }

    private fun beginNewPlaybackSession(
        newContextUri: String?,
        tracks: List<Track>,
        startIndex: Int,
        shuffle: Boolean,
        isCompleteTrackList: Boolean = true,
    ) {
        _playbackStarts.value++
        contextTracksFetchJob?.cancel()
        val oldTracks = contextTracks.value
        val isSwitchingSession = oldTracks.isNotEmpty() && (
            newContextUri == null ||
                activeContextUri == null ||
                newContextUri != activeContextUri
            )
        if (isSwitchingSession) {
            previousSessionTrackUris = oldTracks.mapTo(HashSet(oldTracks.size)) { it.uri }
        }

        forwardTrackHistory.clear()
        userQueuedTracks.value = emptyList()
        lastRemoteQueueHeadUri = null
        shuffledContextOrder.clear()
        activeContextUri = newContextUri
        isActiveContextComplete = isCompleteTrackList && tracks.isNotEmpty()
        activeSessionShuffle = shuffle

        if (tracks.isNotEmpty()) {
            tracks.forEach { trackCatalog[it.uri] = it }
            val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
            contextTracks.value = tracks
            activeContextTrackUris = tracks.mapTo(HashSet(tracks.size)) { it.uri }
            activeContextTitles = tracks.mapTo(HashSet(tracks.size)) { it.name }
            currentContextIndex = safeIdx
            playbackController.rememberSession(newContextUri, tracks.map { it.uri })
            if (shuffle) {
                shuffledContextOrder.addAll(
                    tracks.filterIndexed { idx, _ -> idx != safeIdx }.shuffled(),
                )
            }
        } else {
            contextTracks.value = emptyList()
            activeContextTrackUris = emptySet()
            activeContextTitles = emptySet()
            currentContextIndex = -1
            playbackController.rememberSession(newContextUri, emptyList())

            // Wenn eine Playlist direkt über eine Kachel (Home/Bibliothek/Suche) ohne vorgeladene Trackliste
            // gestartet wurde, Trackliste im Hintergrund laden, damit der Stale-Queue-Schutz auch dort greift.
            val playlistId = newContextUri
                ?.takeIf { it.startsWith("spotify:playlist:") }
                ?.substringAfter("spotify:playlist:")
                ?.takeIf { it.isNotBlank() }
            if (playlistId != null) {
                contextTracksFetchJob = viewModelScope.launch {
                    val firstPage = libraryRepository.playlistTracks(
                        id = playlistId,
                        offset = 0,
                        limit = 100,
                        forceRefresh = false,
                    ).getOrNull() ?: return@launch
                    if (activeContextUri != newContextUri || firstPage.items.isEmpty()) return@launch

                    val accumulated = firstPage.items.toMutableList()
                    publishContextTracks(accumulated.toList())

                    val visitedOffsets = HashSet<Int>().apply { add(0) }
                    var nextOff = firstPage.nextOffset
                    while (nextOff != null && activeContextUri == newContextUri && accumulated.size < 2_000) {
                        if (!visitedOffsets.add(nextOff)) break
                        val page = libraryRepository.playlistTracks(
                            id = playlistId,
                            offset = nextOff,
                            limit = 100,
                            forceRefresh = false,
                        ).getOrNull() ?: break
                        if (page.rawPageSize <= 0 || page.items.isEmpty()) break
                        if (activeContextUri != newContextUri) return@launch
                        accumulated.addAll(page.items)
                        publishContextTracks(accumulated.toList())
                        nextOff = page.nextOffset
                    }
                    if (nextOff == null && activeContextUri == newContextUri) isActiveContextComplete = true
                }
            }
        }
    }

    private fun pickNextTrackFromActiveContext(currentUri: String?): Pair<Track, Int>? {
        val ctx = contextTracks.value
        if (ctx.isEmpty()) return null
        val useShuffle = activeSessionShuffle || playerState.value.isShuffling
        if (useShuffle) {
            while (shuffledContextOrder.isNotEmpty()) {
                val candidate = shuffledContextOrder.removeFirst()
                if (candidate.uri != currentUri || ctx.size == 1) {
                    val idx = ctx.indexOfFirst { it.uri == candidate.uri }.coerceAtLeast(0)
                    return candidate to idx
                }
            }
            val refilled = ctx.filter { it.uri != currentUri }.shuffled().ifEmpty { ctx }
            shuffledContextOrder.addAll(refilled)
            val candidate = shuffledContextOrder.removeFirstOrNull() ?: return null
            val idx = ctx.indexOfFirst { it.uri == candidate.uri }.coerceAtLeast(0)
            return candidate to idx
        } else {
            val curIdx = when {
                currentUri != null -> ctx.indexOfFirst { it.uri == currentUri }.takeIf { it >= 0 } ?: currentContextIndex
                else -> currentContextIndex
            }
            val nextIdx = if (curIdx in ctx.indices) {
                (curIdx + 1) % ctx.size
            } else {
                0
            }
            return ctx[nextIdx] to nextIdx
        }
    }

    private fun launchPlaySpecificTrackInActiveSession(targetTrack: Track, targetIndex: Int) {
        currentContextIndex = targetIndex
        lastStaleRedirectRealtimeMs = SystemClock.elapsedRealtime()
        rebuildQueueState(targetTrack.uri)
        val ctxUri = activeContextUri
        val useShuffle = activeSessionShuffle || playerState.value.isShuffling
        val allTracks = contextTracks.value
        playbackController.applyOptimisticTrack(targetTrack)
        _livePositionMs.value = 0L
        launchPlayCommand {
            if (!ctxUri.isNullOrBlank()) {
                playbackController.playInContext(
                    contextUri = ctxUri,
                    trackUri = targetTrack.uri,
                    index = if (useShuffle) null else targetIndex,
                    shuffle = useShuffle,
                )
            } else if (allTracks.isNotEmpty()) {
                playbackController.playTracks(allTracks.map { it.uri }, targetIndex)
            } else {
                playbackController.playUri(targetTrack.uri)
            }
        }
    }

    fun playTrack(track: Track) {
        blockedSongs?.onSongChosen(track.uri, track)
        trackCatalog[track.uri] = track
        beginNewPlaybackSession(
            newContextUri = null,
            tracks = listOf(track),
            startIndex = 0,
            shuffle = false,
        )
        rebuildQueueState(track.uri)
        playbackController.applyOptimisticTrack(track)
        _livePositionMs.value = 0L
        launchPlayCommand { playbackController.playUri(track.uri) }
    }

    /** Die Songs ohne die gesperrten, für Listen, die Expressify selbst zusammenstellt. */
    fun withoutBlocked(tracks: List<Track>): List<Track> =
        blockedSongs?.playable(tracks, startIndex = 0, isStartChosen = false)?.tracks ?: tracks

    /**
     * Spielt eine selbst zusammengestellte Liste ohne die gesperrten Songs.
     *
     * @param isStartChosen Der Nutzer hat genau den Song an [startIndex] angetippt; er läuft dann auch, wenn er gesperrt ist.
     * @return `false`, wenn nichts startet, weil die Liste leer oder alles darin gesperrt ist.
     */
    fun playTracks(
        tracks: List<Track>,
        startIndex: Int,
        shuffle: Boolean = false,
        isStartChosen: Boolean = !shuffle,
    ): Boolean {
        if (tracks.isEmpty()) return false
        val playable = blockedSongs?.playable(tracks, startIndex, isStartChosen) ?: PlayableTracks(tracks, startIndex)
        val songs = playable.tracks
        if (songs.isEmpty()) {
            _snackbarMessages.tryEmit(PlaybackAlert(currentAppStrings.blocklistTexts.allBlocked))
            return false
        }
        val safeIndex = playable.startIndex.coerceIn(0, songs.lastIndex)
        if (isStartChosen) {
            blockedSongs?.onSongChosen(songs[safeIndex].uri, songs[safeIndex])
        } else {
            blockedSongs?.onListStarted()
        }
        val ordered = if (shuffle && songs.size > 1) {
            val first = songs[safeIndex]
            val rest = songs.filterIndexed { idx, _ -> idx != safeIndex }.shuffled()
            listOf(first) + rest
        } else {
            songs
        }
        val targetStartIndex = if (shuffle && songs.size > 1) 0 else safeIndex
        beginNewPlaybackSession(
            newContextUri = null,
            tracks = ordered,
            startIndex = targetStartIndex,
            shuffle = false, // `ordered` ist bereits in exakter Wunsch-Reihenfolge (oder bereits vorgemischt)
        )
        rebuildQueueState(ordered[targetStartIndex].uri)
        playbackController.applyOptimisticTrack(ordered[targetStartIndex])
        _livePositionMs.value = 0L

        launchPlayCommand { playbackController.playTracks(ordered.map { it.uri }, targetStartIndex) }
        return true
    }

    fun playContext(
        contextUri: String,
        trackUri: String? = null,
        index: Int? = null,
        shuffle: Boolean = false,
        tracks: List<Track> = emptyList(),
        isCompleteTrackList: Boolean = true,
    ) {
        val resolvedIndex = if (tracks.isNotEmpty()) {
            index
                ?: trackUri?.let { uri -> tracks.indexOfFirst { it.uri == uri }.takeIf { it >= 0 } }
                ?: 0
        } else {
            -1
        }
        if (trackUri != null) {
            blockedSongs?.onSongChosen(trackUri, tracks.firstOrNull { it.uri == trackUri })
        } else {
            blockedSongs?.onListStarted()
        }
        beginNewPlaybackSession(
            newContextUri = contextUri,
            tracks = tracks,
            startIndex = resolvedIndex,
            shuffle = shuffle,
            isCompleteTrackList = isCompleteTrackList,
        )
        if (tracks.isNotEmpty() && resolvedIndex in tracks.indices) {
            rebuildQueueState(trackUri ?: tracks[resolvedIndex].uri)
            if (!shuffle) {
                playbackController.applyOptimisticTrack(tracks[resolvedIndex])
                _livePositionMs.value = 0L
            }
        }

        // Immer den echten Spotify-Kontext (context_uri + offset) abspielen, damit Spotify nativ
        // lückenlos (Gapless) ohne 1-Sekunden-Fremdsong zwischen Titeln weiterspielt.
        launchPlayCommand {
            playbackController.playInContext(
                contextUri = contextUri,
                trackUri = trackUri,
                index = index,
                shuffle = shuffle,
            )
        }
    }

    /**
     * Reicht nachgeladene Songs der laufenden Playlist nach, damit Warteschlange, Cover-Vorschau und
     * Queue-Schutz die ganze Liste kennen, auch wenn die Wiedergabe vor dem letzten Ladeschritt begann.
     */
    fun onContextTracksLoaded(contextUri: String, tracks: List<Track>, isComplete: Boolean) {
        if (activeContextUri != contextUri || contextTracksFetchJob?.isActive == true) return
        if (tracks.size < contextTracks.value.size) return
        if (tracks.size > contextTracks.value.size) publishContextTracks(tracks)
        isActiveContextComplete = isComplete
    }

    private fun belongsToActiveContext(uri: String, title: String?): Boolean =
        uri in activeContextTrackUris || (!title.isNullOrBlank() && title in activeContextTitles)

    private fun publishContextTracks(tracks: List<Track>) {
        tracks.forEach { trackCatalog[it.uri] = it }
        val activeUri = playerState.value.trackUri
        val matchedIdx = activeUri?.let { uri ->
            tracks.indexOfFirst { it.uri == uri }.takeIf { it >= 0 }
        } ?: 0
        contextTracks.value = tracks
        activeContextTrackUris = tracks.mapTo(HashSet(tracks.size)) { it.uri }
        activeContextTitles = tracks.mapTo(HashSet(tracks.size)) { it.name }
        currentContextIndex = matchedIdx
        playbackController.rememberSession(activeContextUri, tracks.map { it.uri })
        if (activeSessionShuffle || playerState.value.isShuffling) {
            shuffledContextOrder.clear()
            shuffledContextOrder.addAll(tracks.filter { it.uri != activeUri }.shuffled())
        }
        rebuildQueueState(activeUri ?: tracks[matchedIdx].uri)
    }

    fun refreshDevices() = refreshDevices(delayMs = 0L)

    private fun refreshDevicesDebounced() = refreshDevices(delayMs = 220L)

    private fun refreshDevices(delayMs: Long) {
        devicesRefreshJob?.cancel()
        devicesRefreshJob = viewModelScope.launch {
            delay(delayMs)
            loadDevices()
        }
    }

    private suspend fun loadDevices() {
        libraryRepository.devices().onSuccess { list ->
            _devices.value = connectDevices.merge(
                incoming = list,
                current = _devices.value,
                nowMs = SystemClock.elapsedRealtime(),
            )
            playbackController.syncActiveDevice(list)
        }
    }

    fun startDevicesPolling() {
        if (devicesPollingJob?.isActive == true) return
        if (!isRemoteConnected.value && !needsRemoteAuthorization.value) {
            playbackController.connect(allowAuthView = false, forceBypassCooldown = true)
        }
        devicesPollingJob = viewModelScope.launch {
            while (isActive) {
                loadDevices()
                delay(3_000L)
            }
        }
    }

    fun stopDevicesPolling() {
        devicesPollingJob?.cancel()
        devicesPollingJob = null
        if (!_deviceSwitch.value.isRunning) _deviceSwitch.value = DeviceSwitchUiState()
    }

    fun transferToDevice(deviceId: String) {
        val device = _devices.value.firstOrNull { it.id == deviceId } ?: return refreshDevices()
        if (device.isRestricted) return
        val running = _deviceSwitch.value
        if (running.isRunning && running.targetId == deviceId) return
        if (device.isActive && !running.isRunning) {
            // Das Gerät spielt schon hier; ein erneuter Wechsel würde die Musik nur unterbrechen
            if (playerState.value.isPaused) togglePlayPause()
            return
        }
        startDeviceSwitch(
            uiTargetId = deviceId,
            target = DeviceSwitchTarget(id = device.id, name = device.name, type = device.type),
            announcement = currentAppStrings.playerTexts.switchingToDevice.fill("name" to device.name),
        ) { playbackController.transferToDevice(device) }
    }

    /** Startet einen Gerätewechsel. Ein noch laufender wird abgebrochen, es zählt immer die letzte Auswahl. */
    private fun startDeviceSwitch(
        uiTargetId: String,
        target: DeviceSwitchTarget,
        announcement: String,
        transfer: suspend () -> Unit,
    ) {
        deviceSwitchJob?.cancel()
        val previousActive = _devices.value.firstOrNull { it.isActive }
        val token = connectDevices.beginSwitch(target, _devices.value, SystemClock.elapsedRealtime())
        _devices.value = connectDevices.mark(_devices.value, target)
        _deviceSwitch.value = DeviceSwitchUiState(targetId = uiTargetId, isRunning = true)
        // Im geöffneten Hub zeigt die Gerätezeile den Fortschritt, eine Snackbar läge unsichtbar dahinter
        if (!isConnectHubOpen) _snackbarMessages.tryEmit(PlaybackAlert(announcement))
        deviceSwitchJob = viewModelScope.launch {
            runPlaybackCatching { transfer() }
                .onSuccess {
                    connectDevices.confirmSwitch(token, SystemClock.elapsedRealtime())
                    _deviceSwitch.value = DeviceSwitchUiState()
                    refreshDevices()
                }
                .onFailure { error ->
                    connectDevices.cancelSwitch(token)
                    _devices.value = _devices.value.map { it.copy(isActive = it.id == previousActive?.id) }
                    if (isConnectHubOpen) {
                        val alert = PlaybackErrorFormatter.toAlert(error)
                        DiagnosticsLogger.logError(
                            category = LogCategory.PLAYBACK,
                            message = "Gerätewechsel fehlgeschlagen: ${alert.message}",
                            throwable = error,
                        )
                        _deviceSwitch.value = DeviceSwitchUiState(targetId = uiTargetId, errorMessage = alert.message)
                    } else {
                        _deviceSwitch.value = DeviceSwitchUiState()
                        emitError(error)
                    }
                    refreshDevices()
                }
        }
    }

    private val isConnectHubOpen: Boolean get() = devicesPollingJob?.isActive == true

    fun setRemoteVolume(volumePercent: Int, showOverlay: Boolean = false) {
        val clamped = volumePercent.coerceIn(0, 100)
        val currentList = _devices.value
        val active = currentList.firstOrNull { it.isActive } ?: return
        connectDevices.holdVolume(active.id, clamped, SystemClock.elapsedRealtime())
        _devices.value = currentList.map {
            if (it.id == active.id) it.copy(volumePercent = clamped) else it
        }
        if (showOverlay) {
            showRemoteVolumeHud(active.name, active.type, clamped)
        }
        volumeDebounceJob?.cancel()
        volumeDebounceJob = viewModelScope.launch {
            delay(200L)
            libraryRepository.setDeviceVolume(volumePercent = clamped, deviceId = active.id)
        }
    }

    /**
     * Wird von [com.spotify.expressive.MainActivity] bei Hardware-Lautstärketasten (`KEYCODE_VOLUME_UP` /
     * `KEYCODE_VOLUME_DOWN`) aufgerufen. Gibt `true` zurück, wenn ein externes Connect-Gerät aktiv ist
     * und dessen Lautstärke in 5%-Schritten angepasst wurde.
     */
    fun adjustRemoteVolumeByStep(deltaPercent: Int): Boolean {
        val active = _devices.value.firstOrNull { it.isActive } ?: return false
        if (active.isRestricted || !active.supportsVolume) return false
        val isLocalPhone = active.type.equals("Smartphone", ignoreCase = true) && isRemoteConnected.value
        if (isLocalPhone) return false

        val currentVol = active.volumePercent ?: 50
        val nextVol = (currentVol + deltaPercent).coerceIn(0, 100)
        setRemoteVolume(nextVol, showOverlay = true)
        return true
    }

    private fun showRemoteVolumeHud(deviceName: String, deviceType: String, volumePercent: Int) {
        _remoteVolumeOverlay.value = RemoteVolumeOverlayState(
            deviceName = deviceName,
            deviceType = deviceType,
            volumePercent = volumePercent,
        )
        volumeOverlayHideJob?.cancel()
        volumeOverlayHideJob = viewModelScope.launch {
            delay(2_200L)
            _remoteVolumeOverlay.value = null
        }
    }

    private fun updatePreviousTrackHistory(newUri: String, newCoverUrl: String?) {
        val prevUri = lastTrackedUri
        val prevCover = lastTrackedCoverUrl
        if (prevUri != null && prevUri != newUri && isLastTrackedConfirmed) {
            if (previousTrackHistory.lastOrNull()?.first == newUri) {
                // Nutzer ist zum vorherigen Song zurückgesprungen → alten Song für direktes Wieder-Vorswipen merken
                previousTrackHistory.removeLast()
                forwardTrackHistory.addLast(prevUri to prevCover)
                while (forwardTrackHistory.size > 10) {
                    forwardTrackHistory.removeFirst()
                }
            } else {
                if (forwardTrackHistory.lastOrNull()?.first == newUri) {
                    forwardTrackHistory.removeLast()
                } else {
                    forwardTrackHistory.clear()
                }
                previousTrackHistory.addLast(prevUri to prevCover)
                while (previousTrackHistory.size > 20) {
                    previousTrackHistory.removeFirst()
                }
            }
        }
        lastTrackedUri = newUri
        isLastTrackedConfirmed = !playerState.value.isRemembered
        lastTrackedCoverUrl = newCoverUrl ?: trackCatalog[newUri]?.imageUrl
        refreshPreviousCoverUrl(newUri)
        refreshUpcomingCoverUrls(newUri)
    }

    private fun refreshPreviousCoverUrl(currentUri: String? = playerState.value.trackUri) {
        val fromHistory = previousTrackHistory.lastOrNull()?.second?.takeIf { it.isNotBlank() }
        val fromContext = run {
            val ctx = contextTracks.value
            if (ctx.isEmpty()) return@run null
            val idx = when {
                currentContextIndex in ctx.indices && (currentUri == null || ctx[currentContextIndex].uri == currentUri) -> currentContextIndex
                currentUri != null -> ctx.indexOfFirst { it.uri == currentUri }.takeIf { it >= 0 } ?: currentContextIndex
                else -> currentContextIndex
            }
            if (idx > 0 && idx - 1 in ctx.indices) ctx[idx - 1].imageUrl else null
        }
        _previousTrackCoverUrl.value = fromHistory ?: fromContext
    }

    private fun refreshUpcomingCoverUrls(currentUri: String? = playerState.value.trackUri) {
        val urls = buildList {
            forwardTrackHistory.asReversed().forEach { (uri, cover) ->
                if (uri != currentUri && !cover.isNullOrBlank()) {
                    add(cover)
                }
            }
            _queueState.value.queue.forEach { track ->
                if (track.uri != currentUri) {
                    val img = track.imageUrl ?: trackCatalog[track.uri]?.imageUrl
                    if (!img.isNullOrBlank()) add(img)
                }
            }
        }.distinct().take(3)
        _upcomingCoverUrls.value = urls
        _nextTrackCoverUrl.value = urls.firstOrNull()
    }

    private fun onTrackUriChangedForQueue(newUri: String) {
        val currentQueued = userQueuedTracks.value
        if (currentQueued.isNotEmpty() && currentQueued.first().uri == newUri) {
            userQueuedTracks.value = currentQueued.drop(1)
        } else {
            val ctx = contextTracks.value
            if (ctx.isNotEmpty()) {
                val foundIdx = ctx.indexOfFirst { it.uri == newUri }
                if (foundIdx >= 0) {
                    currentContextIndex = foundIdx
                }
            }
        }
        // Veralteten Kopf der Remote-Queue sofort entfernen, falls der neue Song bereits am Anfang stand
        val remoteQ = _queueState.value.queue
        if (remoteQ.isNotEmpty() && remoteQ.first().uri == newUri) {
            _queueState.value = _queueState.value.copy(queue = remoteQ.drop(1))
        }
        rebuildQueueState(newUri)
        refreshPreviousCoverUrl(newUri)
        refreshUpcomingCoverUrls(newUri)
        // Echte Spotify-Warteschlange im Hintergrund synchronisieren (wichtig für Connect-Geräte & Shuffle!),
        // damit das nächste Cover beim Vorwärts-Swipen immer sofort vorgeladen bereitsteht.
        refreshQueueSilent()
    }

    private fun refreshQueueSilent() {
        queueRefreshJob?.cancel()
        queueRefreshJob = viewModelScope.launch {
            delay(280L)
            libraryRepository.userQueue()
                .onSuccess { remoteQueue ->
                    remoteQueue.currentlyPlaying?.let { trackCatalog[it.uri] = it }
                    remoteQueue.queue.forEach { trackCatalog[it.uri] = it }
                    val activeUri = playerState.value.trackUri
                    val cleanRemote = remoteQueue.queue.dropWhile { it.uri == activeUri }
                    lastRemoteQueueHeadUri = cleanRemote.firstOrNull()?.uri

                    // Veraltete Fremd-Tracks aus einer vorherigen Playlist nicht in die UI-Queue oder Cover-Vorschau übernehmen
                    val userQueuedUris = userQueuedTracks.value.mapTo(HashSet()) { it.uri }
                    val filteredRemote = if (isActiveContextComplete && activeContextTrackUris.isNotEmpty()) {
                        cleanRemote.filter { belongsToActiveContext(it.uri, it.name) || it.uri in userQueuedUris }
                    } else {
                        cleanRemote
                    }
                    if (filteredRemote.isNotEmpty()) {
                        _queueState.value = QueueState(
                            currentlyPlaying = remoteQueue.currentlyPlaying ?: _queueState.value.currentlyPlaying,
                            queue = filteredRemote,
                        )
                        refreshUpcomingCoverUrls(activeUri)
                    } else {
                        rebuildQueueState(activeUri)
                    }
                }
        }
    }

    private fun rebuildQueueState(currentUri: String? = playerState.value.trackUri) {
        val userQueued = userQueuedTracks.value
        val ctx = contextTracks.value
        val upcomingFromContext = if (ctx.isNotEmpty()) {
            val idx = when {
                currentContextIndex in ctx.indices && (currentUri == null || ctx[currentContextIndex].uri == currentUri) -> currentContextIndex
                currentUri != null -> ctx.indexOfFirst { it.uri == currentUri }.takeIf { it >= 0 } ?: currentContextIndex
                else -> currentContextIndex
            }
            if (idx in ctx.indices) {
                ctx.drop(idx + 1)
            } else {
                ctx
            }
        } else {
            emptyList()
        }

        val combined = userQueued + upcomingFromContext
        val currentTrack = currentUri?.let { uri ->
            trackCatalog[uri] ?: ctx.firstOrNull { it.uri == uri }
        } ?: _queueState.value.currentlyPlaying

        if (combined.isNotEmpty() || ctx.isNotEmpty() || userQueued.isNotEmpty()) {
            _queueState.value = QueueState(
                currentlyPlaying = currentTrack,
                queue = combined,
            )
        }
        refreshPreviousCoverUrl(currentUri)
        refreshUpcomingCoverUrls(currentUri)
    }

    fun refreshQueue() {
        rebuildQueueState()
        queueRefreshJob?.cancel()
        queueRefreshJob = viewModelScope.launch {
            _isQueueLoading.value = true
            libraryRepository.userQueue()
                .onSuccess { remoteQueue ->
                    remoteQueue.currentlyPlaying?.let { trackCatalog[it.uri] = it }
                    remoteQueue.queue.forEach { trackCatalog[it.uri] = it }
                    val userQueued = userQueuedTracks.value
                    val activeUri = playerState.value.trackUri
                    val cleanRemote = remoteQueue.queue.dropWhile { it.uri == activeUri }
                    lastRemoteQueueHeadUri = cleanRemote.firstOrNull()?.uri
                    val userQueuedUris = userQueued.mapTo(HashSet()) { it.uri }
                    val filteredRemote = if (isActiveContextComplete && activeContextTrackUris.isNotEmpty()) {
                        cleanRemote.filter { belongsToActiveContext(it.uri, it.name) || it.uri in userQueuedUris }
                    } else {
                        cleanRemote
                    }
                    val merged = if (filteredRemote.isNotEmpty()) {
                        filteredRemote
                    } else {
                        userQueued + _queueState.value.queue.filterNot { r ->
                            userQueued.any { it.uri == r.uri }
                        }
                    }
                    _queueState.value = QueueState(
                        currentlyPlaying = remoteQueue.currentlyPlaying ?: _queueState.value.currentlyPlaying,
                        queue = merged,
                    )
                    refreshUpcomingCoverUrls(activeUri)
                }
            _isQueueLoading.value = false
        }
    }

    fun addToQueue(uri: String, title: String = "", track: Track? = null) {
        if (uri.isBlank()) return
        val resolvedTrack = track
            ?: trackCatalog[uri]
            ?: contextTracks.value.firstOrNull { it.uri == uri }
            ?: _queueState.value.queue.firstOrNull { it.uri == uri }
            ?: Track(
                id = SpotifyConfig.idFromUri(uri) ?: uri,
                uri = uri,
                name = title.ifBlank { currentAppStrings.playerTexts.queuedSongFallback },
                artists = emptyList(),
                albumName = "",
                albumUri = null,
                imageUrl = null,
                durationMs = 0L,
                explicit = false,
            )
        trackCatalog[uri] = resolvedTrack
        blockedSongs?.onQueued(resolvedTrack)

        // Sofort vor die kommenden Playlist-Songs schieben (wie bei Spotify)
        userQueuedTracks.value = userQueuedTracks.value + resolvedTrack
        rebuildQueueState()

        val label = if (title.isNotBlank()) {
            currentAppStrings.playerTexts.addedNamedToQueue.fill("title" to title)
        } else if (resolvedTrack.name.isNotBlank()) {
            currentAppStrings.playerTexts.addedNamedToQueue.fill("title" to resolvedTrack.name)
        } else {
            currentAppStrings.playerTexts.addedToQueue
        }
        _snackbarMessages.tryEmit(PlaybackAlert(label))

        viewModelScope.launch {
            runPlaybackCatching {
                playbackController.addToQueue(uri)
            }.onFailure { emitError(it) }
        }
    }

    fun playQueueTrack(track: Track, index: Int) {
        blockedSongs?.onSongChosen(track.uri, track)
        _playbackStarts.value++
        val currentQueue = _queueState.value.queue
        val userQueued = userQueuedTracks.value
        val activeCtx = activeContextUri

        if (index >= userQueued.size && !activeCtx.isNullOrBlank()) {
            val ctx = contextTracks.value
            val ctxIdx = ctx.indexOfFirst { it.uri == track.uri }
            if (ctxIdx >= 0) {
                userQueuedTracks.value = emptyList()
                currentContextIndex = ctxIdx
                rebuildQueueState(track.uri)
                playbackController.applyOptimisticTrack(track)
                _livePositionMs.value = 0L
                launchPlayCommand {
                    playbackController.playInContext(
                        contextUri = activeCtx,
                        trackUri = track.uri,
                        index = ctxIdx,
                        shuffle = playerState.value.isShuffling,
                    )
                }
                return
            }
        }

        // Was der Nutzer selbst eingereiht hat, bleibt auch gesperrt drin
        val remaining = currentQueue.drop(index).filterIndexed { offset, song ->
            offset == 0 || index + offset < userQueued.size || blockedSongs?.blocks(song) != true
        }
        val remainingUris = remaining.map { it.uri }.ifEmpty { listOf(track.uri) }
        userQueuedTracks.value = if (index < userQueued.size) userQueued.drop(index + 1) else emptyList()
        if (remaining.isNotEmpty()) {
            contextTracks.value = remaining
            currentContextIndex = 0
            rebuildQueueState(track.uri)
        }
        playbackController.applyOptimisticTrack(track)
        _livePositionMs.value = 0L
        launchPlayCommand { playbackController.playTracks(remainingUris, 0) }
    }

    /** Stellt nur die lokale Verbindung her; die Musik bleibt auf dem Gerät, auf dem sie gerade läuft. */
    fun reconnectAppRemote(activity: Activity? = null) {
        playbackController.connect(
            allowAuthView = false,
            activity = activity,
            forceBypassCooldown = true,
        )
    }

    private inline fun <T> runPlaybackCatching(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }

    private fun emitError(throwable: Throwable) {
        if (PlaybackErrorFormatter.isCancellation(throwable)) return
        val alert = PlaybackErrorFormatter.toAlert(throwable)
        DiagnosticsLogger.logError(
            category = LogCategory.PLAYBACK,
            message = "Playback-Fehler: ${alert.message}",
            throwable = throwable,
        )
        _snackbarMessages.tryEmit(alert)
    }

    companion object {
        private const val LIVE_POSITION_TICK_MS = 50L

        /** Platzhalter für „Dieses Smartphone“, solange Spotify dafür keine Geräte-ID nennt. */
        const val THIS_PHONE_ID = "this-phone"

        fun factory(
            playbackController: PlaybackController,
            libraryRepository: LibraryRepository,
            sleepTimerManager: SleepTimerManager? = null,
            blockedSongs: BlockedSongGuard? = null,
            playbackRules: PlaybackRules? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = PlayerViewModel(
                playbackController,
                libraryRepository,
                sleepTimerManager,
                blockedSongs = blockedSongs,
                playbackRules = playbackRules,
            ) as T
        }
    }
}
