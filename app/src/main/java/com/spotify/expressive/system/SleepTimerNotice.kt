package com.spotify.expressive.system

import com.spotify.expressive.data.audio.MAX_TRACK_END_PAUSE_MS
import com.spotify.expressive.data.audio.SleepTimerState
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.releaseTexts

/**
 * Was die laufende Anzeige vom Sleep-Timer braucht. Solange nur Zeit vergeht, bleibt der Wert gleich und nichts wird neu
 * gesendet, denn das Herunterzählen übernimmt das System.
 */
internal data class SleepTimerNotice(
    /** Startzeitpunkt; unterscheidet einen neu gestellten Timer von einem verlängerten. */
    val timerId: Long,
    /** Ende nach `SystemClock.elapsedRealtime`; `null`, wenn es vom laufenden Song oder der Folge abhängt. */
    val endRealtimeMs: Long?,
    val isEpisode: Boolean,
    val isFading: Boolean,
) {
    /** [endTime] ist die Uhrzeit, zu der die Wiedergabe stoppt. */
    fun text(strings: AppStrings, endTime: String): String = when {
        isFading -> strings.playerTexts.fadingMusic
        endRealtimeMs != null -> strings.releaseTexts.timerStopsAt.fill("time" to endTime)
        isEpisode -> strings.releaseTexts.timerStopsAfterEpisode
        else -> strings.releaseTexts.timerStopsAfterSong
    }

    /** Text im Status-Symbol; `null`, wenn dort der Countdown steht. */
    fun chipText(strings: AppStrings): String? = when {
        endRealtimeMs != null -> null
        isEpisode -> strings.releaseTexts.timerChipEpisode
        else -> strings.releaseTexts.timerChipSong
    }
}

internal fun SleepTimerState.toNotice(): SleepTimerNotice? {
    if (!isActive) return null
    return SleepTimerNotice(
        timerId = startRealtimeMs,
        endRealtimeMs = endRealtimeMs.takeIf { !endOfTrackMode },
        isEpisode = isEpisode,
        isFading = isFadingOut,
    )
}

/**
 * Bis wann das Handy wach bleiben muss; `null`, solange [currentUntil] reicht. Nach dem Zurückspulen oder Weiterhören rückt
 * das Ende nach hinten. In einer Pause bleibt die Restzeit gleich und damit auch die Frist, die Reserve deckt die längste ab.
 */
internal fun SleepTimerState.longerAwakeUntil(now: Long, currentUntil: Long): Long? {
    if (!isActive) return null
    val until = now + remainingSeconds * 1_000L + MAX_TRACK_END_PAUSE_MS + AWAKE_MARGIN_MS
    return until.takeIf { it - currentUntil > AWAKE_MARGIN_MS / 2 }
}

private const val AWAKE_MARGIN_MS = 60_000L
