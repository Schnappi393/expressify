package com.spotify.expressive.data.remote

import com.spotify.expressive.domain.model.PlayerUiState

/** Zeitstempel „Song lädt noch“: Die Anzeige bleibt stehen, bis Spotify die Wiedergabe meldet. */
internal const val POSITION_AWAITING_START = 0L

/** Rechnet die Position auf [nowMs] um. Pausiert oder noch nicht gestartet bleibt sie stehen. */
internal fun PlayerUiState.snapshotPositionAt(nowMs: Long): PlayerUiState {
    if (isPaused || positionTimestamp <= POSITION_AWAITING_START) return copy(positionTimestamp = nowMs)
    val elapsed = ((nowMs - positionTimestamp) * playbackSpeed).toLong()
    return copy(
        playbackPosition = (playbackPosition + elapsed).coerceAtMost(duration.takeIf { it > 0 } ?: Long.MAX_VALUE),
        positionTimestamp = nowMs,
    )
}

/** Schaltet auf „spielt“, ohne die Dauer der Pause in die Position einzurechnen. */
internal fun PlayerUiState.asPlayingAt(nowMs: Long): PlayerUiState =
    if (isPaused) snapshotPositionAt(nowMs).copy(isPaused = false) else this

/**
 * Spotify nennt ein aktives Gerät, aber keinen Song. Der angezeigte Song bleibt stehen, denn manche Player
 * melden ihn nie, obwohl sie spielen. Nur bei Geräten, die sonst Songs melden ([deviceReportsTracks]),
 * ist die Angabe zu Pause oder Wiedergabe verlässlich.
 */
internal fun PlayerUiState.withoutReportedTrack(
    reportedPlaying: Boolean,
    deviceReportsTracks: Boolean,
    nowMs: Long,
): PlayerUiState = when {
    !deviceReportsTracks -> this
    reportedPlaying -> asPlayingAt(nowMs)
    else -> snapshotPositionAt(nowMs).copy(isPaused = true)
}

/** Der angezeigte Song müsste rechnerisch zu Ende sein. */
internal fun PlayerUiState.isPastEnd(nowMs: Long): Boolean =
    !isPaused && duration > 0L && snapshotPositionAt(nowMs).playbackPosition >= duration
