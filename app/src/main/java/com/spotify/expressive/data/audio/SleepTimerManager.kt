package com.spotify.expressive.data.audio

import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.ui.i18n.deviceTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.repository.PlaybackController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.pow
import kotlin.math.roundToInt

@Immutable
data class SleepTimerState(
    val isActive: Boolean = false,
    val remainingSeconds: Int = 0,
    val totalSeconds: Int = 0,
    val endOfTrackMode: Boolean = false,
    val fadeOutEnabled: Boolean = true,
    val fadeOutDurationSec: Int = 30,
    val isFadingOut: Boolean = false,
    val fadeProgress: Float = 0f,
    /** Beginn nach `SystemClock.elapsedRealtime`; bleibt beim Verlängern gleich. */
    val startRealtimeMs: Long = 0L,
    /** Ende nach `SystemClock.elapsedRealtime`; 0, solange es vom laufenden Titel abhängt. */
    val endRealtimeMs: Long = 0L,
    /** Ob [endOfTrackMode] auf das Ende einer Podcast-Folge statt eines Songs wartet. */
    val isEpisode: Boolean = false,
) {
    val secondsLeftOrNull: Int? get() = if (isActive) remainingSeconds else null

    /** Nach dem Ende bleibt nur die Wahl zum Ausblenden übrig. */
    fun stopped(): SleepTimerState = SleepTimerState(fadeOutEnabled = fadeOutEnabled, fadeOutDurationSec = fadeOutDurationSec)
}

/** So lange darf die Wiedergabe bei „Ende des Songs“ pausieren, bevor der Timer als vergessen gilt. */
internal const val MAX_TRACK_END_PAUSE_MS = 10L * 60_000L

/**
 * Wartet auf das Ende des Titels [trackUri]. Schläft das Handy, kann zwischen zwei Aufrufen von [remainingMs] eine ganze
 * Nacht liegen; die Uhr läuft dabei weiter.
 */
internal class TrackEndWatch(private val trackUri: String?, startedAt: Long) {

    /** Bei laufender Wiedergabe das erwartete Titelende, sonst der Beginn der Pause. */
    private var dueAt = startedAt

    /** Restzeit bis zum Anhalten; `null`, wenn der Timer überholt ist und enden soll, ohne die Wiedergabe anzufassen. */
    fun remainingMs(now: Long, currentUri: String?, isPlaying: Boolean, leftInTrackMs: Long): Long? {
        // Zuerst: Was nach so langer Zeit spielt, hat jemand neu gestartet, etwa der Musik-Wecker
        if (now - dueAt > MAX_TRACK_END_PAUSE_MS) return null
        if (trackUri != null && currentUri != null && currentUri != trackUri) return 0L
        dueAt = if (isPlaying) now + leftInTrackMs else minOf(dueAt, now)
        return leftInTrackMs
    }
}

/**
 * Zuverlässiger, ohrenfreundlicher **SleepTimerManager** mit sanftem Einschlaf-Fade-Out:
 * - Lokale Wiedergabe (Smartphone / Bluetooth / USB-DAC): Logarithmisch/ease-out getaktete
 *   Lautstärkereduktion auf `AudioManager.STREAM_MUSIC` mit `flags = 0` (ohne störendes System-Popup).
 * - Spotify Connect (externes Gerät): Sanft sinkende Lautstärke in 5-Sekunden-Schritten über
 *   `PUT /v1/me/player/volume` (schont API-Rate-Limits).
 * - Automatisches Stoppen bei 00:00, 600ms Stille-Wartezeit und automatische Wiederherstellung von
 *   `initialVolume`, damit die Medienlautstärke am nächsten Morgen nicht auf 0 % steht.
 * - Sofortige Abbruch-Sicherheit bei manuellem Play, Lauter-Taste oder Timer-Abbruch.
 */
class SleepTimerManager(
    context: Context,
    private val playbackController: PlaybackController,
    private val scope: CoroutineScope,
    /** Wo der laufende Titel endet, falls er einen eigenen Schluss hat. */
    private val songEndMs: (PlayerUiState) -> Long = { it.duration },
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private var timerJob: Job? = null

    @Volatile
    private var initialLocalVolume: Int? = null

    @Volatile
    private var lastAppliedLocalVolume: Int? = null

    @Volatile
    private var activeFadeRemoteDeviceId: String? = null

    @Volatile
    private var initialRemoteVolume: Int? = null

    fun setFadeOutEnabled(enabled: Boolean) {
        _state.update { it.copy(fadeOutEnabled = enabled) }
    }

    fun setFadeOutDuration(seconds: Int) {
        val clamped = when {
            seconds <= 15 -> 15
            seconds <= 30 -> 30
            else -> 60
        }
        _state.update { it.copy(fadeOutDurationSec = clamped) }
    }

    @Synchronized
    fun startMinutes(
        minutes: Int,
        activeExternalDevice: PlaybackDevice?,
    ) {
        val safeMinutes = minutes.coerceIn(1, MAX_MINUTES)
        val totalSec = safeMinutes * 60
        stopAndRestoreIfNeeded(emitCancelMessage = false)

        val currentSettings = _state.value
        val now = elapsedRealtime()
        _state.value = currentSettings.copy(
            isActive = true,
            remainingSeconds = totalSec,
            totalSeconds = totalSec,
            endOfTrackMode = false,
            isFadingOut = false,
            fadeProgress = 0f,
            startRealtimeMs = now,
            endRealtimeMs = now + totalSec * 1_000L,
        )
        _snackbarEvents.tryEmit(
            if (currentSettings.fadeOutEnabled) {
                currentAppStrings.deviceTexts.sleepTimerSetFade(safeMinutes, currentSettings.fadeOutDurationSec)
            } else {
                currentAppStrings.deviceTexts.sleepTimerSet(safeMinutes)
            },
        )
        DiagnosticsLogger.logInfo(
            LogCategory.PLAYBACK,
            "Sleep-Timer gestartet: ${safeMinutes}m, fadeOut=${currentSettings.fadeOutEnabled} (${currentSettings.fadeOutDurationSec}s)",
        )

        timerJob = scope.launch(Dispatchers.Default) {
            runCountdownLoop(
                initialRemainingMs = totalSec * 1_000L,
                endOfTrackMode = false,
                initialTrackUri = null,
                externalDevice = activeExternalDevice,
            )
        }
    }

    @Synchronized
    fun startEndOfCurrentTrack(
        activeExternalDevice: PlaybackDevice?,
    ) {
        val snap = playbackController.playerState.value
        val trackUri = snap.trackUri
        val currentPosMs = computeLivePositionMs(snap)
        val remainingMs = (songEndMs(snap) - currentPosMs).coerceAtLeast(1_000L)
        val totalSec = ((remainingMs + 999L) / 1_000L).toInt().coerceAtLeast(1)

        stopAndRestoreIfNeeded(emitCancelMessage = false)

        val currentSettings = _state.value
        _state.value = currentSettings.copy(
            isActive = true,
            remainingSeconds = totalSec,
            totalSeconds = totalSec,
            endOfTrackMode = true,
            isFadingOut = false,
            fadeProgress = 0f,
            startRealtimeMs = elapsedRealtime(),
            isEpisode = snap.isPodcastEpisode,
        )
        val texts = currentAppStrings.deviceTexts
        _snackbarEvents.tryEmit(if (snap.isPodcastEpisode) texts.sleepEndEpisode else texts.sleepEndSong)
        DiagnosticsLogger.logInfo(
            LogCategory.PLAYBACK,
            "Sleep-Timer (Ende des Tracks) gestartet: verbleibend=${totalSec}s, uri=$trackUri",
        )

        timerJob = scope.launch(Dispatchers.Default) {
            runCountdownLoop(
                initialRemainingMs = remainingMs,
                endOfTrackMode = true,
                initialTrackUri = trackUri,
                externalDevice = activeExternalDevice,
            )
        }
    }

    /** Verschiebt das Ende eines Timers mit fester Zeit. Ein begonnenes Ausblenden nimmt die Zählschleife dann zurück. */
    @Synchronized
    fun extend(minutes: Int) {
        val now = elapsedRealtime()
        val timer = _state.value
        if (!timer.isActive || timer.endOfTrackMode || now >= timer.endRealtimeMs) return
        val end = (timer.endRealtimeMs + minutes * 60_000L).coerceAtMost(now + MAX_MINUTES * 60_000L)
        _state.update {
            it.copy(
                remainingSeconds = wholeSeconds(end - now),
                totalSeconds = wholeSeconds(end - it.startRealtimeMs),
                endRealtimeMs = end,
            )
        }
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "Sleep-Timer um ${minutes}m verlängert")
    }

    @Synchronized
    fun cancel(userMessage: String? = currentAppStrings.deviceTexts.sleepCancelled) {
        stopAndRestoreIfNeeded(emitCancelMessage = true, customMessage = userMessage)
    }

    /**
     * Wird aufgerufen, wenn der Nutzer während des Fade-Outs manuell auf Play tippt
     * oder die Lauter-Taste drückt: bricht das Ausblenden sofort ab und stellt die Ausgangslautstärke her.
     */
    @Synchronized
    fun onManualPlaybackOrVolumeUp(restoreLocalVolume: Boolean = true) {
        if (!_state.value.isFadingOut) return
        DiagnosticsLogger.logInfo(
            LogCategory.PLAYBACK,
            "Sleep-Timer Fade-Out durch manuelle Nutzeraktion abgebrochen",
        )
        timerJob?.cancel()
        timerJob = null
        if (restoreLocalVolume) {
            restoreVolumesNow()
        } else {
            // Nutzer hat die Hardware-Lauter-Taste gedrückt – neue Lautstärke beibehalten, Marker löschen
            initialLocalVolume = null
            lastAppliedLocalVolume = null
            restoreRemoteVolumeOnly()
        }
        _state.update { it.stopped() }
        _snackbarEvents.tryEmit(currentAppStrings.deviceTexts.sleepFadeCancelled)
    }

    private fun stopAndRestoreIfNeeded(
        emitCancelMessage: Boolean,
        customMessage: String? = null,
    ) {
        val wasActive = _state.value.isActive
        timerJob?.cancel()
        timerJob = null
        restoreVolumesNow()
        _state.update { it.stopped() }
        if (emitCancelMessage && wasActive && !customMessage.isNullOrBlank()) {
            _snackbarEvents.tryEmit(customMessage)
        }
    }

    /** Führt [step] nur aus, solange dieser Timer noch gilt: Ein abgebrochener fasst Lautstärke und Zustand nicht mehr an. */
    private inline fun <T> whileRunning(timer: Job, step: () -> T): T = synchronized(this) {
        timer.ensureActive()
        step()
    }

    private suspend fun runCountdownLoop(
        initialRemainingMs: Long,
        endOfTrackMode: Boolean,
        initialTrackUri: String?,
        externalDevice: PlaybackDevice?,
    ) {
        val timer = currentCoroutineContext().job
        try {
            val startRealtime = elapsedRealtime()
            val targetEndRealtime = startRealtime + initialRemainingMs
            val trackEnd = TrackEndWatch(initialTrackUri, startRealtime)
            var fadeStarted = false
            var fadeStartRealtime = 0L
            var fadeDurationMs = 0L
            var lastRemoteVolumeStepRealtime = 0L

            val useRemoteConnectFade = externalDevice != null &&
                !externalDevice.type.equals("Smartphone", ignoreCase = true) &&
                externalDevice.supportsVolume &&
                !externalDevice.isRestricted &&
                externalDevice.volumePercent != null

            while (scope.isActive) {
                val now = elapsedRealtime()
                val currentPlayer = playbackController.playerState.value
                val settingsSnap = whileRunning(timer) { _state.value }

                val remainingMs: Long = if (endOfTrackMode) {
                    val livePos = computeLivePositionMs(currentPlayer)
                    val dur = songEndMs(currentPlayer)
                    val left = if (dur > 0L) dur - livePos else targetEndRealtime - now
                    trackEnd.remainingMs(now, currentPlayer.trackUri, currentPlayer.isPlaying, left.coerceAtLeast(0L)) ?: run {
                        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "Sleep-Timer nach langer Pause ohne Anhalten beendet")
                        finish(timer, currentAppStrings.deviceTexts.sleepCancelled)
                        return
                    }
                } else {
                    (settingsSnap.endRealtimeMs - now).coerceAtLeast(0L)
                }

                val remainingSec = wholeSeconds(remainingMs)
                val configuredFadeMs = if (settingsSnap.fadeOutEnabled) {
                    (settingsSnap.fadeOutDurationSec * 1_000L).coerceAtMost(initialRemainingMs.coerceAtLeast(3_000L))
                } else {
                    0L
                }

                if (remainingMs <= 0L) {
                    // Ziel erreicht: Wiedergabe sofort pausieren, 600ms warten, Ausgangslautstärke wiederherstellen
                    if (fadeStarted && !useRemoteConnectFade) {
                        whileRunning(timer) {
                            if (initialLocalVolume != null) {
                                runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0) }
                            }
                        }
                    }
                    runCatching { playbackController.pause() }
                    delay(600L)
                    finish(
                        timer = timer,
                        message = if (endOfTrackMode) currentAppStrings.deviceTexts.sleepTrackEnded
                        else currentAppStrings.deviceTexts.sleepExpired,
                    )
                    return
                }

                // Fade-Out-Phase betreten?
                if (configuredFadeMs > 0L && remainingMs <= configuredFadeMs) {
                    if (!fadeStarted) {
                        fadeStarted = true
                        fadeStartRealtime = now
                        fadeDurationMs = remainingMs.coerceAtLeast(1_000L)
                        lastRemoteVolumeStepRealtime = 0L

                        if (useRemoteConnectFade && externalDevice != null) {
                            whileRunning(timer) {
                                activeFadeRemoteDeviceId = externalDevice.id
                                initialRemoteVolume = externalDevice.volumePercent?.coerceIn(0, 100)
                            }
                            DiagnosticsLogger.logInfo(
                                LogCategory.PLAYBACK,
                                "Starte Spotify-Connect Fade-Out auf ${externalDevice.name} (Start-Lautstärke=${initialRemoteVolume}%)",
                            )
                        } else {
                            val currentVol = runCatching {
                                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            }.getOrDefault(0)
                            whileRunning(timer) {
                                initialLocalVolume = currentVol
                                lastAppliedLocalVolume = currentVol
                            }
                            DiagnosticsLogger.logInfo(
                                LogCategory.PLAYBACK,
                                "Starte lokales Einschlaf-Fade-Out (Start-Lautstärke=$currentVol, Dauer=${fadeDurationMs / 1000}s)",
                            )
                        }
                    }

                    val elapsedFade = (now - fadeStartRealtime).coerceAtLeast(0L)
                    val progress = (elapsedFade.toFloat() / fadeDurationMs.toFloat()).coerceIn(0f, 1f)
                    // Logarithmisch/Ease-Out abgestimmte Kurve für angenehmes, gleichmäßiges Ausblenden
                    val perceptualFactor = (1f - progress).pow(1.65f).coerceIn(0f, 1f)

                    whileRunning(timer) {
                        _state.update {
                            it.copy(
                                remainingSeconds = remainingSec,
                                isFadingOut = true,
                                fadeProgress = progress,
                            )
                        }
                    }

                    if (useRemoteConnectFade && externalDevice != null) {
                        val initRemote = initialRemoteVolume ?: 50
                        if (lastRemoteVolumeStepRealtime == 0L || now - lastRemoteVolumeStepRealtime >= 5_000L) {
                            lastRemoteVolumeStepRealtime = now
                            val targetPercent = (initRemote * perceptualFactor).roundToInt().coerceIn(0, initRemote)
                            runCatching { playbackController.setVolume(targetPercent, externalDevice.id) }
                        }
                    } else {
                        whileRunning(timer) {
                            val initLocal = initialLocalVolume ?: 0
                            if (initLocal > 0) {
                                val observedVol = runCatching {
                                    audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                }.getOrDefault(initLocal)
                                val lastApplied = lastAppliedLocalVolume
                                if (lastApplied != null && observedVol > lastApplied) {
                                    // Nutzer hat manuell lauter gestellt → Fade-Out & Timer sauber abbrechen
                                    onManualPlaybackOrVolumeUp(restoreLocalVolume = false)
                                    return
                                }
                                val targetStep = (initLocal * perceptualFactor).roundToInt().coerceIn(0, initLocal)
                                if (targetStep != lastApplied) {
                                    // Zurückgelesen: Ignoriert das System die Änderung, sähe sie sonst wie „lauter gestellt“ aus
                                    lastAppliedLocalVolume = runCatching {
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
                                        audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    }.getOrDefault(targetStep)
                                }
                            }
                        }
                    }
                    delay(250L)
                } else {
                    whileRunning(timer) {
                        if (fadeStarted) {
                            // Verlängert oder Ausblenden verkürzt: erst kurz vor dem neuen Ende wieder leiser werden
                            fadeStarted = false
                            restoreVolumesNow()
                        }
                        _state.update {
                            it.copy(
                                remainingSeconds = remainingSec,
                                isFadingOut = false,
                                fadeProgress = 0f,
                            )
                        }
                    }
                    delay(500L)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DiagnosticsLogger.logWarn(
                LogCategory.PLAYBACK,
                "Sleep-Timer Fehler: ${e.message}",
                throwable = e,
            )
            whileRunning(timer) {
                restoreVolumesNow()
                _state.update { it.stopped() }
            }
        }
    }

    /** Gewartet wird, weil der Dienst das Handy nur bis zum Ende des Timers wach hält. Eine hängende Anfrage hält nichts auf. */
    private suspend fun finish(timer: Job, message: String) {
        val remoteRestore = whileRunning(timer) { restoreVolumesNow() }
        withTimeoutOrNull(REMOTE_RESTORE_WAIT_MS) { remoteRestore?.join() }
        whileRunning(timer) { _state.update { it.stopped() } }
        _snackbarEvents.tryEmit(message)
    }

    /** Liefert die laufende Anfrage an das externe Gerät, falls dort ausgeblendet wurde. */
    private fun restoreVolumesNow(): Job? {
        val localVol = initialLocalVolume
        initialLocalVolume = null
        lastAppliedLocalVolume = null
        if (localVol != null) {
            runCatching {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, localVol, 0)
                DiagnosticsLogger.logInfo(
                    LogCategory.PLAYBACK,
                    "Medienlautstärke nach Sleep-Timer sauber auf $localVol wiederhergestellt",
                )
            }
        }
        return restoreRemoteVolumeOnly()
    }

    private fun restoreRemoteVolumeOnly(): Job? {
        val remoteDevId = activeFadeRemoteDeviceId
        val remoteVol = initialRemoteVolume
        activeFadeRemoteDeviceId = null
        initialRemoteVolume = null
        if (remoteDevId == null || remoteVol == null) return null
        return scope.launch(Dispatchers.IO) {
            runCatching { playbackController.setVolume(remoteVol, remoteDevId) }
        }
    }

    private fun computeLivePositionMs(state: com.spotify.expressive.domain.model.PlayerUiState): Long {
        if (!state.isPlaying || state.positionTimestamp <= 0L) {
            return state.playbackPosition.coerceAtLeast(0L)
        }
        val elapsed = ((elapsedRealtime() - state.positionTimestamp) * state.playbackSpeed).toLong()
        val cap = state.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        return (state.playbackPosition + elapsed).coerceIn(0L, cap)
    }

    private fun wholeSeconds(ms: Long): Int = ((ms + 999L) / 1_000L).toInt().coerceAtLeast(0)

    private companion object {
        const val MAX_MINUTES = 360
        const val REMOTE_RESTORE_WAIT_MS = 5_000L
    }
}
