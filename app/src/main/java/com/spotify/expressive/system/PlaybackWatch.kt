package com.spotify.expressive.system

import com.spotify.expressive.data.remote.snapshotPositionAt
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.playback.isOnThisPhone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Hält die App im Hintergrund am Leben, solange jemand etwas braucht ([setNeeded]) und Musik läuft; Android friert sie
 * sonst ein. Die Arbeit macht [PlaybackWatchService], der sich nach [isHeld] richtet.
 *
 * Andere Geräte melden sich im Hintergrund nicht von selbst. Deshalb wird ihr Stand dann selten, aber passend zum
 * erwarteten Songende nachgefragt. Das hält das Handy wach und gilt darum nur für Aufgaben, die es ausdrücklich
 * verlangen, etwa eine laufende Schleife.
 */
class PlaybackWatch(
    scope: CoroutineScope,
    private val playerState: StateFlow<PlayerUiState>,
    private val isRemoteConnected: StateFlow<Boolean>,
    private val isAppVisible: StateFlow<Boolean>,
    private val refresh: () -> Unit,
    /** Darf scheitern: Aus dem Hintergrund verbietet Android den Start, beim nächsten Öffnen klappt er. */
    private val startService: () -> Unit,
    /** Hält das Handy so viele Millisekunden wach. */
    private val keepAwake: (Long) -> Unit,
    private val now: () -> Long,
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    /** Wer etwas braucht und ob das auch für andere Geräte gilt. */
    private val needs = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    private val _isHeld = MutableStateFlow(false)
    internal val isHeld: StateFlow<Boolean> = _isHeld.asStateFlow()

    init {
        scope.launch {
            needs.map { all -> all.isNotEmpty() to all.containsValue(true) }.distinctUntilChanged()
                .collectLatest { (isNeeded, alsoElsewhere) -> if (isNeeded) follow(alsoElsewhere) else _isHeld.value = false }
        }
        scope.launch {
            combine(_isHeld, isAppVisible) { held, _ -> held }.collect { if (it) startService() }
        }
    }

    fun setNeeded(who: String, isNeeded: Boolean, alsoElsewhere: Boolean = false) =
        needs.update { if (isNeeded) it + (who to alsoElsewhere) else it - who }

    private suspend fun follow(alsoElsewhere: Boolean) {
        var pausedSince: Long? = null
        var overdueLooks = 0
        var wasHere = false
        var awaySince: Long? = null
        combine(playerState, isRemoteConnected, ::Pair).collectLatest { (state, connected) ->
            val reportsItself = state.isOnThisPhone(connected)
            if (reportsItself) {
                wasHere = true
                awaySince = null
            } else if (awaySince == null) {
                awaySince = now()
            }
            if (state.isPlaying && !state.isRemembered) {
                pausedSince = null
                if (reportsItself) _isHeld.value = true
                while (!reportsItself) {
                    val leftMs = state.duration - state.snapshotPositionAt(now()).playbackPosition
                    if (leftMs > 0L) overdueLooks = 0
                    // Seit Minuten nichts Neues, etwa ohne Netz: Dann soll das Handy nicht die ganze Nacht wach bleiben
                    // Vielleicht ist nur die Verbindung zur Spotify-App kurz weg, und der Dienst darf später nicht neu starten
                    val mayReturn = wasHere && now() - (awaySince ?: now()) < HOLD_AFTER_PAUSE_MS
                    _isHeld.value = (alsoElsewhere || mayReturn) && overdueLooks < MAX_OVERDUE_LOOKS
                    if (!_isHeld.value) break
                    val waitMs = nextLookMs(leftMs, overdueLooks)
                    if (leftMs <= 0L) overdueLooks++
                    keepAwake(waitMs + AWAKE_MARGIN_MS)
                    wait(waitMs)
                    if (!isAppVisible.value) refresh()
                }
            } else {
                val since = pausedSince ?: now().also { pausedSince = it }
                while (_isHeld.value) {
                    val leftMs = since + HOLD_AFTER_PAUSE_MS - now()
                    if (leftMs <= 0L) {
                        _isHeld.value = false
                    } else {
                        // In Schritten, denn im Tiefschlaf bleibt die Uhr von `delay` stehen
                        wait(leftMs.coerceAtMost(LOOK_EVERY_MS))
                        if (!reportsItself && !isAppVisible.value) refresh()
                    }
                }
            }
        }
    }

    internal companion object {
        const val HOLD_AFTER_PAUSE_MS = 10L * 60_000L
        const val LOOK_EVERY_MS = 60_000L
        const val MAX_OVERDUE_LOOKS = 10
        private const val AFTER_SONG_MS = 1_500L
        private const val AWAKE_MARGIN_MS = 10_000L

        /** Nach dem erwarteten Songende rasch nachsehen, ohne Neuigkeiten aber immer seltener. */
        fun nextLookMs(leftInSongMs: Long, overdueLooks: Int): Long = when {
            leftInSongMs > 0L -> (leftInSongMs + AFTER_SONG_MS).coerceAtMost(LOOK_EVERY_MS)
            overdueLooks == 0 -> 5_000L
            overdueLooks == 1 -> 15_000L
            else -> LOOK_EVERY_MS
        }
    }
}
