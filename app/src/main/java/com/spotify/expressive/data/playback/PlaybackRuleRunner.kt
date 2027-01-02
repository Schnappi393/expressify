package com.spotify.expressive.data.playback

import com.spotify.expressive.data.remote.snapshotPositionAt
import com.spotify.expressive.data.settings.PlaybackRuleStore
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.RepeatMode
import com.spotify.expressive.domain.playback.LoopEnd
import com.spotify.expressive.domain.playback.PlaybackMoment
import com.spotify.expressive.domain.playback.PlaybackRuleEngine
import com.spotify.expressive.domain.playback.PlaybackRules
import com.spotify.expressive.domain.playback.PlaybackTruth
import com.spotify.expressive.domain.playback.PodcastSpeedKeeper
import com.spotify.expressive.domain.playback.RuleAction
import com.spotify.expressive.domain.playback.SavedRules
import com.spotify.expressive.domain.playback.ShowRule
import com.spotify.expressive.domain.playback.SongLoop
import com.spotify.expressive.domain.playback.SongRange
import com.spotify.expressive.domain.playback.SpeedMemory
import com.spotify.expressive.domain.playback.TitleRules
import com.spotify.expressive.domain.playback.isOnThisPhone
import com.spotify.expressive.domain.playback.playingShowId
import com.spotify.expressive.domain.repository.PlaybackController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Beobachtet die Wiedergabe und führt aus, was [engine] entscheidet. Ohne Regeln und ohne Schleife wird nichts beobachtet.
 *
 * @param stopsAtSongEnd der Sleep-Timer wartet auf das Ende des laufenden Titels.
 * @param onNeeded meldet, ob die App dafür im Hintergrund weiterlaufen muss.
 */
class PlaybackRuleRunner(
    private val scope: CoroutineScope,
    private val controller: PlaybackController,
    private val truth: PlaybackTruth,
    private val store: PlaybackRuleStore,
    private val engine: PlaybackRuleEngine,
    private val stopsAtSongEnd: StateFlow<Boolean>,
    private val onNeeded: (Boolean) -> Unit,
    /** Die Sperrliste verlässt diesen Song gerade: Ein Befehl träfe schon den nächsten. */
    private val isBeingSkipped: (uri: String) -> Boolean = { false },
    private val now: () -> Long,
    private val log: (String) -> Unit,
) : PlaybackRules {

    override val saved: StateFlow<SavedRules> = store.saved

    private val _loop = MutableStateFlow<SongLoop?>(null)
    override val loop: StateFlow<SongLoop?> = _loop.asStateFlow()

    private val _loopEnded = MutableSharedFlow<LoopEnd>(extraBufferCapacity = 4)
    override val loopEnded: SharedFlow<LoopEnd> = _loopEnded.asSharedFlow()

    private val speedKeeper = PodcastSpeedKeeper()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Titel, für den gerade ein Befehl unterwegs ist. */
    @Volatile
    private var busyUri: String? = null

    /** Folge und das Tempo, bevor der Nutzer es darin geändert hat. */
    @Volatile
    private var speedBefore: Pair<String, Float>? = null

    init {
        scope.launch {
            combine(saved, _loop) { rules, loop -> Needs(!rules.isEmpty || loop != null, rules.speedMemory != null) }
                .distinctUntilChanged()
                .collectLatest { needs ->
                    onNeeded(needs.hasRules)
                    if (needs.hasRules || needs.mustRestoreSpeed) {
                        watch()
                    } else {
                        engine.reset()
                        speedKeeper.forget()
                    }
                }
        }
    }

    private data class Needs(val hasRules: Boolean, val mustRestoreSpeed: Boolean)

    override fun startLoop(uri: String, startMs: Long, endMs: Long) = _loop.update { current ->
        SongLoop(uri, startMs, endMs, id = current?.takeIf { it.uri == uri }?.id ?: now())
    }

    override fun stopLoop() {
        _loop.value = null
    }

    override suspend fun saveSong(uri: String, range: SongRange?): Result<Unit> = store.saveSong(uri, range)

    override suspend fun saveShow(showId: String, rule: ShowRule?): Result<Unit> {
        val state = controller.playerState.value
        val isPlayingHere = state.playingShowId == showId && state.isOnThisPhone(controller.isRemoteConnected.value)
        val general = speedBefore?.takeIf { it.first == state.trackUri }?.second ?: state.heardSpeed
        val memory = if (rule != null && general != null && isPlayingHere) SpeedMemory(general, rule.speed) else null
        return store.saveShow(showId, rule, memory)
    }

    override fun onUserSeek(targetMs: Long) {
        // Ohne sofort hinzusehen: Noch steht die alte Stelle da, das Spulen selbst meldet gleich die neue
        engine.onUserSeek(now(), targetMs)
    }

    override fun onSpeedChosen(speed: Float) {
        val state = controller.playerState.value
        val uri = state.trackUri ?: return
        val showId = state.playingShowId ?: return
        val isOnPhone = state.isOnThisPhone(controller.isRemoteConnected.value)
        if (showId !in saved.value.shows) {
            if (isOnPhone && speedBefore?.first != uri) speedBefore = uri to (state.heardSpeed ?: 1f)
            if (saved.value.speedMemory == null) return
        }
        scope.launch { store.chooseSpeed(showId, speed, isOnPhone).onFailure { log("Tempo nicht gemerkt: ${it.message}") } }
    }

    override fun ownStartMs(): Long {
        val state = controller.playerState.value
        if (state.isPodcastEpisode) return 0L
        return saved.value.songs[state.trackUri]?.fitting(state.duration)?.startMs ?: 0L
    }

    /** In der Pause meldet Spotify Tempo 0. */
    private val PlayerUiState.heardSpeed: Float? get() = playbackSpeed.takeIf { it > 0.1f }

    private suspend fun watch() = coroutineScope {
        val changes: Flow<Any?> = merge(controller.playerState, controller.isRemoteConnected, saved, _loop, stopsAtSongEnd)
        launch { changes.collect { wake.trySend(Unit) } }
        while (true) {
            val checkInMs = look()
            if (checkInMs == null) wake.receive() else withTimeoutOrNull(checkInMs.coerceAtLeast(1L)) { wake.receive() }
        }
    }

    /** Liefert, wann spätestens wieder hingesehen werden muss. */
    private fun look(): Long? {
        val at = now()
        val state = controller.playerState.value.snapshotOrRaw(at)
        val moment = momentOf(state)
        val rules = saved.value
        val loop = _loop.value
        val step = engine.step(at, moment, titleRules(state, rules), loop)
        if (step.loopEnd != null && loop != null && _loop.compareAndSet(loop, null)) {
            log("Schleife beendet: ${step.loopEnd}")
            _loopEnded.tryEmit(step.loopEnd)
        }
        if (step.needsFreshState) truth.refreshPlayerState()
        step.action?.let(::perform)
        return listOfNotNull(step.checkInMs, keepSpeed(at, state, moment, rules)).minOrNull()
    }

    /** Der Zeitstempel bleibt der gemeldete, damit das Alter der Meldung erkennbar ist. */
    private fun PlayerUiState.snapshotOrRaw(at: Long): PlayerUiState =
        snapshotPositionAt(at).copy(positionTimestamp = positionTimestamp)

    private fun momentOf(state: PlayerUiState) = PlaybackMoment(
        uri = state.trackUri,
        positionMs = state.playbackPosition,
        durationMs = state.duration,
        isPlaying = state.isPlaying,
        reportedAtMs = state.positionTimestamp,
        speed = state.playbackSpeed,
        isAnnounced = state.isRemembered || state.positionTimestamp <= 0L || truth.isAwaitingSpotify,
        isSwitchingDevice = truth.isSwitchingDevice,
        isOnPhone = state.isOnThisPhone(controller.isRemoteConnected.value),
        isEpisode = state.isPodcastEpisode,
        repeatsSong = state.repeatMode == RepeatMode.ONE,
        stopsAtEnd = stopsAtSongEnd.value,
        canSeek = state.canSeek,
        canSkipNext = state.canSkipNext,
    )

    private fun titleRules(state: PlayerUiState, rules: SavedRules): TitleRules? {
        if (!state.isPodcastEpisode) {
            val range = rules.songs[state.trackUri]
            return TitleRules(range?.startMs ?: 0L, range?.endMs)
        }
        return state.playingShowId?.let { TitleRules(startMs = rules.shows[it]?.introMs ?: 0L) }
    }

    /** In eigener Coroutine, damit ein hängender Befehl die Beobachtung nicht aufhält. */
    private fun perform(action: RuleAction) {
        if (busyUri == action.uri) return
        busyUri = action.uri
        scope.launch {
            try {
                // Bis hierher kann schon ein anderer Song laufen
                val state = controller.playerState.value
                if (state.trackUri != action.uri || !state.isPlaying || truth.isAwaitingSpotify || truth.isSwitchingDevice) return@launch
                if (isBeingSkipped(action.uri)) return@launch
                log("Regel: $action")
                when (action) {
                    is RuleAction.JumpTo -> controller.seekTo(action.positionMs)
                    is RuleAction.PlayNext -> controller.skipNext()
                }
                engine.onActionFinished(now(), action, succeeded = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Regel nicht ausgeführt: ${e.message}")
                engine.onActionFinished(now(), action, succeeded = false)
            } finally {
                if (busyUri == action.uri) busyUri = null
            }
        }
    }

    /** Auf anderen Geräten lässt sich das Tempo nicht ändern. */
    private fun keepSpeed(at: Long, state: PlayerUiState, moment: PlaybackMoment, rules: SavedRules): Long? {
        if (!moment.isEpisode || !moment.isOnPhone) {
            speedKeeper.forget()
            return null
        }
        if (moment.isAnnounced || moment.isSwitchingDevice || !moment.isPlaying) return null
        val uri = state.trackUri ?: return null
        val showId = state.playingShowId ?: return null
        val settlesIn = engine.settlesInMs(at, uri) ?: return null
        if (settlesIn > 0L) return settlesIn
        val decision = speedKeeper.decide(uri, rules.shows[showId]?.speed, state.playbackSpeed, rules.speedMemory) ?: return null
        scope.launch {
            if (decision.memory != null && decision.memory != rules.speedMemory) store.setSpeedMemory(decision.memory)
            val speed = decision.setTo
            if (speed != null) {
                if (controller.playerState.value.trackUri != uri || truth.isAwaitingSpotify) return@launch
                log("Podcast-Tempo: $speed")
                try {
                    controller.setPlaybackSpeed(speed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("Podcast-Tempo nicht gesetzt: ${e.message}")
                    return@launch
                }
            }
            // Erst nach dem Zurückstellen vergessen, sonst bliebe das Tempo des Podcasts an den folgenden hängen
            if (decision.memory == null) store.setSpeedMemory(null)
        }
        return null
    }
}
