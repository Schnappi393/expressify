package com.spotify.expressive.data.audio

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
) {
    val secondsLeftOrNull: Int? get() = if (isActive) remainingSeconds else null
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

    fun startMinutes(
        minutes: Int,
        activeExternalDevice: PlaybackDevice?,
    ) {
        val safeMinutes = minutes.coerceIn(1, 360)
        val totalSec = safeMinutes * 60
        stopAndRestoreIfNeeded(emitCancelMessage = false)

        val currentSettings = _state.value
        _state.value = currentSettings.copy(
            isActive = true,
            remainingSeconds = totalSec,
            totalSeconds = totalSec,
            endOfTrackMode = false,
            isFadingOut = false,
            fadeProgress = 0f,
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

    fun startEndOfCurrentTrack(
        activeExternalDevice: PlaybackDevice?,
    ) {
        val snap = playbackController.playerState.value
        val trackUri = snap.trackUri
        val currentPosMs = computeLivePositionMs(snap)
        val remainingMs = (snap.duration - currentPosMs).coerceAtLeast(1_000L)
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

    fun cancel(userMessage: String? = currentAppStrings.deviceTexts.sleepCancelled) {
        stopAndRestoreIfNeeded(emitCancelMessage = true, customMessage = userMessage)
    }

    /**
     * Wird aufgerufen, wenn der Nutzer während des Fade-Outs manuell auf Play tippt
     * oder die Lauter-Taste drückt: bricht das Ausblenden sofort ab und stellt die Ausgangslautstärke her.
     */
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
        _state.update {
            it.copy(
                isActive = false,
                remainingSeconds = 0,
                totalSeconds = 0,
                endOfTrackMode = false,
                isFadingOut = false,
                fadeProgress = 0f,
            )
        }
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
        _state.update {
            it.copy(
                isActive = false,
                remainingSeconds = 0,
                totalSeconds = 0,
                endOfTrackMode = false,
                isFadingOut = false,
                fadeProgress = 0f,
            )
        }
        if (emitCancelMessage && wasActive && !customMessage.isNullOrBlank()) {
            _snackbarEvents.tryEmit(customMessage)
        }
    }

    private suspend fun runCountdownLoop(
        initialRemainingMs: Long,
        endOfTrackMode: Boolean,
        initialTrackUri: String?,
        externalDevice: PlaybackDevice?,
    ) {
        try {
            val startRealtime = SystemClock.elapsedRealtime()
            val targetEndRealtime = startRealtime + initialRemainingMs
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
                val now = SystemClock.elapsedRealtime()
                val currentPlayer = playbackController.playerState.value

                val remainingMs: Long = if (endOfTrackMode) {
                    if (initialTrackUri != null && currentPlayer.trackUri != null && currentPlayer.trackUri != initialTrackUri) {
                        0L
                    } else {
                        val livePos = computeLivePositionMs(currentPlayer)
                        val dur = currentPlayer.duration
                        if (dur > 0L) (dur - livePos).coerceAtLeast(0L) else (targetEndRealtime - now).coerceAtLeast(0L)
                    }
                } else {
                    (targetEndRealtime - now).coerceAtLeast(0L)
                }

                val remainingSec = ((remainingMs + 999L) / 1_000L).toInt().coerceAtLeast(0)
                val settingsSnap = _state.value
                val configuredFadeMs = if (settingsSnap.fadeOutEnabled) {
                    (settingsSnap.fadeOutDurationSec * 1_000L).coerceAtMost(initialRemainingMs.coerceAtLeast(3_000L))
                } else {
                    0L
                }

                if (remainingMs <= 0L) {
                    // Ziel erreicht: Wiedergabe sofort pausieren, 600ms warten, Ausgangslautstärke wiederherstellen
                    if (fadeStarted) {
                        if (!useRemoteConnectFade && initialLocalVolume != null) {
                            runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0) }
                        }
                    }
                    runCatching { playbackController.pause() }
                    delay(600L)
                    restoreVolumesNow()
                    _state.update {
                        it.copy(
                            isActive = false,
                            remainingSeconds = 0,
                            totalSeconds = 0,
                            endOfTrackMode = false,
                            isFadingOut = false,
                            fadeProgress = 0f,
                        )
                    }
                    _snackbarEvents.tryEmit(
                        if (endOfTrackMode) currentAppStrings.deviceTexts.sleepTrackEnded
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
                            activeFadeRemoteDeviceId = externalDevice.id
                            initialRemoteVolume = externalDevice.volumePercent?.coerceIn(0, 100)
                            DiagnosticsLogger.logInfo(
                                LogCategory.PLAYBACK,
                                "Starte Spotify-Connect Fade-Out auf ${externalDevice.name} (Start-Lautstärke=${initialRemoteVolume}%)",
                            )
                        } else {
                            val currentVol = runCatching {
                                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            }.getOrDefault(0)
                            initialLocalVolume = currentVol
                            lastAppliedLocalVolume = currentVol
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

                    if (useRemoteConnectFade && externalDevice != null) {
                        val initRemote = initialRemoteVolume ?: 50
                        if (lastRemoteVolumeStepRealtime == 0L || now - lastRemoteVolumeStepRealtime >= 5_000L) {
                            lastRemoteVolumeStepRealtime = now
                            val targetPercent = (initRemote * perceptualFactor).roundToInt().coerceIn(0, initRemote)
                            runCatching { playbackController.setVolume(targetPercent, externalDevice.id) }
                        }
                    } else {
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
                                runCatching {
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
                                }
                                lastAppliedLocalVolume = targetStep
                            }
                        }
                    }

                    _state.update {
                        it.copy(
                            remainingSeconds = remainingSec,
                            isFadingOut = true,
                            fadeProgress = progress,
                        )
                    }
                    delay(250L)
                } else {
                    _state.update {
                        it.copy(
                            remainingSeconds = remainingSec,
                            isFadingOut = false,
                            fadeProgress = 0f,
                        )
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
            restoreVolumesNow()
            _state.update {
                it.copy(
                    isActive = false,
                    remainingSeconds = 0,
                    totalSeconds = 0,
                    endOfTrackMode = false,
                    isFadingOut = false,
                    fadeProgress = 0f,
                )
            }
        }
    }

    private fun restoreVolumesNow() {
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
        restoreRemoteVolumeOnly()
    }

    private fun restoreRemoteVolumeOnly() {
        val remoteDevId = activeFadeRemoteDeviceId
        val remoteVol = initialRemoteVolume
        activeFadeRemoteDeviceId = null
        initialRemoteVolume = null
        if (remoteDevId != null && remoteVol != null) {
            scope.launch(Dispatchers.IO) {
                runCatching { playbackController.setVolume(remoteVol, remoteDevId) }
            }
        }
    }

    private fun computeLivePositionMs(state: com.spotify.expressive.domain.model.PlayerUiState): Long {
        if (!state.isPlaying || state.positionTimestamp <= 0L) {
            return state.playbackPosition.coerceAtLeast(0L)
        }
        val elapsed = ((SystemClock.elapsedRealtime() - state.positionTimestamp) * state.playbackSpeed).toLong()
        val cap = state.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        return (state.playbackPosition + elapsed).coerceIn(0L, cap)
    }
}
