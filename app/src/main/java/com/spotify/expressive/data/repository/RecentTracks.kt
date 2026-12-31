package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Track

internal const val RECENT_HISTORY_SIZE = 50

/**
 * Spotify liefert Wiedergaben, nicht Songs: Wer wenige Songs oft hört, bekäme sonst nur diese angezeigt.
 * Früher gehörte Songs aus [previous] füllen die Liste deshalb auf.
 */
internal fun mergeRecentTracks(fresh: List<Track>, previous: List<Track>, max: Int = RECENT_HISTORY_SIZE): List<Track> =
    (fresh + previous).distinctBy { it.id }.take(max)
