package com.spotify.expressive.data.remote

object PlaybackOptimisticPolicy {

    const val NORMAL_POLL_INTERVAL_MS = 3_000L
    const val END_OF_TRACK_WINDOW_MS = 3_400L
    const val END_OF_TRACK_SETTLE_MS = 100L
    const val END_OF_TRACK_BURST_INTERVAL_MS = 280L
    const val END_OF_TRACK_BURST_THRESHOLD_MS = 350L
    const val MAX_END_OF_TRACK_BURST_POLLS = 10
    const val TRACK_END_GRACE_MS = 450L
    const val MAX_TRACK_END_CHECKS = 4
    private const val TRACK_END_RETRY_BASE_MS = 1_000L
    private const val POSITION_DRIFT_TOLERANCE_MS = 1_500L
    private const val LOW_RES_COVER_300 = "ab67616d00001e02"
    private const val LOW_RES_COVER_64 = "ab67616d00004851"
    private const val COVER_HASH_LENGTH = 24

    fun shouldAcceptWebState(
        returnedUri: String?,
        optimisticTargetUri: String?,
        nowMs: Long,
        optimisticExpiresAtMs: Long,
    ): Boolean {
        if (optimisticTargetUri.isNullOrBlank()) return true
        if (nowMs >= optimisticExpiresAtMs) return true
        return returnedUri == optimisticTargetUri
    }

    fun isWebStateSynced(
        returnedUri: String?,
        expectedUri: String?,
        previousUri: String?,
    ): Boolean = when {
        !expectedUri.isNullOrBlank() -> returnedUri == expectedUri
        !previousUri.isNullOrBlank() -> !returnedUri.isNullOrBlank() && returnedUri != previousUri
        else -> true
    }

    fun shouldSendShuffleCommand(
        currentShuffling: Boolean,
        targetShuffling: Boolean,
    ): Boolean = currentShuffling != targetShuffling

    fun shouldWaitForAppRemoteWake(
        autoReconnectSuppressed: Boolean,
        isSpotifyInstalled: Boolean,
        isRemoteConnected: Boolean,
    ): Boolean = !autoReconnectSuppressed && isSpotifyInstalled && !isRemoteConnected

    data class SpotifyRestrictionInfo(
        val isRestriction: Boolean,
        val reason: String?,
        val isAlreadyInState: Boolean,
        val isPremiumRequired: Boolean,
    )

    private val REASON_JSON_REGEX = Regex(""""reason"\s*:\s*"([^"]+)"""")
    private val ALREADY_IN_STATE_REASONS = setOf(
        "ALREADY_PAUSED",
        "ALREADY_PLAYING",
        "NO_PREV_TRACK",
        "NO_NEXT_TRACK",
    )

    fun parseSpotifyRestriction(errorBody: String): SpotifyRestrictionInfo {
        val reason = REASON_JSON_REGEX.find(errorBody)?.groupValues?.getOrNull(1)?.trim()
        val isPremiumRequired = reason.equals("PREMIUM_REQUIRED", ignoreCase = true) ||
            errorBody.contains("PREMIUM_REQUIRED", ignoreCase = true)
        val isAlreadyInState = (reason != null && ALREADY_IN_STATE_REASONS.any { it.equals(reason, ignoreCase = true) }) ||
            ALREADY_IN_STATE_REASONS.any { errorBody.contains(it, ignoreCase = true) }
        val isRestriction = isPremiumRequired ||
            isAlreadyInState ||
            errorBody.contains("Restriction violated", ignoreCase = true)
        return SpotifyRestrictionInfo(
            isRestriction = isRestriction,
            reason = reason,
            isAlreadyInState = isAlreadyInState,
            isPremiumRequired = isPremiumRequired,
        )
    }

    fun isPlayableTrackOrEpisodeUri(uri: String): Boolean =
        uri.startsWith("spotify:track:") || uri.startsWith("spotify:episode:")

    fun filterPlayableTrackUris(
        trackUris: List<String>,
        startIndex: Int,
        maxCount: Int,
    ): List<String> {
        if (trackUris.isEmpty() || maxCount <= 0) return emptyList()
        val safeStart = startIndex.coerceIn(0, trackUris.lastIndex)
        val fromStart = trackUris.drop(safeStart).filter(::isPlayableTrackOrEpisodeUri)
        if (fromStart.isNotEmpty()) {
            return fromStart.take(maxCount)
        }
        return trackUris.filter(::isPlayableTrackOrEpisodeUri).take(maxCount)
    }

    fun estimateWallRemainingMs(
        durationMs: Long,
        playbackPositionMs: Long,
        positionTimestampMs: Long,
        playbackSpeed: Float,
        nowMs: Long,
    ): Long? {
        if (durationMs <= 0L || positionTimestampMs <= 0L) return null
        val safeSpeed = playbackSpeed.coerceIn(0.25f, 4.0f)
        val elapsedTrackMs = ((nowMs - positionTimestampMs).coerceAtLeast(0L) * safeSpeed).toLong()
        val estimatedTrackPosMs = playbackPositionMs.coerceAtLeast(0L) + elapsedTrackMs
        val remainingTrackMs = durationMs - estimatedTrackPosMs
        return (remainingTrackMs / safeSpeed).toLong()
    }

    fun computeNextWebPollDelayMs(
        isPlaying: Boolean,
        durationMs: Long,
        playbackPositionMs: Long,
        positionTimestampMs: Long,
        playbackSpeed: Float,
        nowMs: Long,
        consecutiveEndOfTrackPolls: Int,
    ): Long {
        if (!isPlaying) return NORMAL_POLL_INTERVAL_MS
        val wallRemainingMs = estimateWallRemainingMs(
            durationMs = durationMs,
            playbackPositionMs = playbackPositionMs,
            positionTimestampMs = positionTimestampMs,
            playbackSpeed = playbackSpeed,
            nowMs = nowMs,
        ) ?: return NORMAL_POLL_INTERVAL_MS

        return when {
            wallRemainingMs > END_OF_TRACK_WINDOW_MS -> NORMAL_POLL_INTERVAL_MS
            wallRemainingMs > 0L -> (wallRemainingMs + END_OF_TRACK_SETTLE_MS)
                .coerceIn(END_OF_TRACK_BURST_INTERVAL_MS, END_OF_TRACK_WINDOW_MS + END_OF_TRACK_SETTLE_MS)
            consecutiveEndOfTrackPolls < MAX_END_OF_TRACK_BURST_POLLS -> END_OF_TRACK_BURST_INTERVAL_MS
            else -> NORMAL_POLL_INTERVAL_MS
        }
    }

    /**
     * Wartezeit bis zur nächsten Kontrolle, ob Spotify am Songende wirklich weitergeschaltet hat.
     * `null` bedeutet: Für diesen Song wurde oft genug nachgesehen – keine weiteren Abfragen.
     */
    fun trackEndCheckDelayMs(wallRemainingMs: Long, checksDone: Int): Long? = when {
        checksDone >= MAX_TRACK_END_CHECKS -> null
        wallRemainingMs > 0L -> wallRemainingMs + TRACK_END_GRACE_MS
        else -> TRACK_END_GRACE_MS + TRACK_END_RETRY_BASE_MS * checksDone * checksDone
    }

    /** Weicht der bei Spotify abgefragte Zustand so weit ab, dass die Anzeige korrigiert werden muss? */
    fun differsFromDisplayed(
        pulledUri: String?,
        pulledPaused: Boolean,
        pulledPositionMs: Long,
        displayedUri: String?,
        displayedPaused: Boolean,
        displayedPositionMs: Long,
    ): Boolean = pulledUri != displayedUri ||
        pulledPaused != displayedPaused ||
        kotlin.math.abs(pulledPositionMs - displayedPositionMs) > POSITION_DRIFT_TOLERANCE_MS

    /**
     * Behält beim selben Song die bereits angezeigte Cover-URL, wenn die neue dasselbe Bild meint oder
     * gar keine ladbare Adresse ist. Sonst würden Cover und Farbschema ohne sichtbaren Grund neu geladen.
     */
    fun stableCoverUrl(
        sameTrack: Boolean,
        currentUrl: String?,
        incomingUrl: String?,
    ): String? {
        if (!sameTrack || currentUrl == null || !currentUrl.startsWith("http")) return incomingUrl
        if (incomingUrl == null || !incomingUrl.startsWith("http")) return currentUrl
        if (currentUrl == incomingUrl) return currentUrl
        val isLowRes = LOW_RES_COVER_300 in currentUrl || LOW_RES_COVER_64 in currentUrl
        val sameImage = currentUrl.length >= COVER_HASH_LENGTH &&
            currentUrl.takeLast(COVER_HASH_LENGTH) == incomingUrl.takeLast(COVER_HASH_LENGTH)
        return if (sameImage && !isLowRes) currentUrl else incomingUrl
    }
}
