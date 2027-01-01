package com.spotify.expressive.ui.library

import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.domain.model.Track
import java.util.Locale

data class TrackListenMetrics(
    val playCount: Int = 0,
    val totalListenedMs: Long = 0L,
    val lastPlayedEpochMs: Long = 0L,
)

data class MostPlayedIndex(
    val byTrackId: Map<String, TrackListenMetrics> = emptyMap(),
    val byTitleArtistKey: Map<String, TrackListenMetrics> = emptyMap(),
    val spotifyTopScoreByTrackId: Map<String, Int> = emptyMap(),
    val spotifyTopScoreByTitleArtistKey: Map<String, Int> = emptyMap(),
)

data class TrackMostPlayedScore(
    val combinedScore: Long,
    val playCount: Int,
    val listenedMs: Long,
    val lastPlayedEpochMs: Long,
    val spotifyTopScore: Int,
)

object PlaylistMostPlayedHelper {

    internal fun normalizeTitleArtistKey(title: String?, primaryArtist: String?): String? {
        val cleanTitle = title?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val cleanArtist = primaryArtist?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (cleanTitle.isEmpty() || cleanArtist.isEmpty()) return null
        return "$cleanTitle|$cleanArtist"
    }

    fun buildIndex(
        sessions: List<ListeningSessionRecord>,
        longTermTop: List<Track> = emptyList(),
        mediumTermTop: List<Track> = emptyList(),
        shortTermTop: List<Track> = emptyList(),
    ): MostPlayedIndex {
        val byTrackId = HashMap<String, TrackListenMetrics>()
        val byTitleArtistKey = HashMap<String, TrackListenMetrics>()

        sessions.forEach { rec ->
            val listened = rec.listenedMs.coerceAtLeast(0L)
            val id = rec.trackId.ifBlank { rec.uri.substringAfterLast(':') }.trim()
            if (id.isNotEmpty()) {
                val prev = byTrackId[id]
                byTrackId[id] = TrackListenMetrics(
                    playCount = (prev?.playCount ?: 0) + 1,
                    totalListenedMs = (prev?.totalListenedMs ?: 0L) + listened,
                    lastPlayedEpochMs = maxOf(prev?.lastPlayedEpochMs ?: 0L, rec.startedAtEpochMs),
                )
            }
            val taKey = normalizeTitleArtistKey(rec.title, rec.artist.substringBefore(','))
            if (taKey != null) {
                val prev = byTitleArtistKey[taKey]
                byTitleArtistKey[taKey] = TrackListenMetrics(
                    playCount = (prev?.playCount ?: 0) + 1,
                    totalListenedMs = (prev?.totalListenedMs ?: 0L) + listened,
                    lastPlayedEpochMs = maxOf(prev?.lastPlayedEpochMs ?: 0L, rec.startedAtEpochMs),
                )
            }
        }

        val topByTrackId = HashMap<String, Int>()
        val topByTitleArtistKey = HashMap<String, Int>()
        val ranges = listOf(
            longTermTop to 3,
            mediumTermTop to 2,
            shortTermTop to 1,
        )

        ranges.forEach { (tracks, multiplier) ->
            val rangeMaxById = HashMap<String, Int>()
            val rangeMaxByTa = HashMap<String, Int>()
            tracks.forEachIndexed { index, track ->
                val weight = ((50 - index).coerceAtLeast(1)) * multiplier
                val cleanId = track.id.trim()
                if (cleanId.isNotEmpty()) {
                    val prev = rangeMaxById[cleanId] ?: 0
                    if (weight > prev) rangeMaxById[cleanId] = weight
                }
                val taKey = normalizeTitleArtistKey(track.name, track.artists.firstOrNull())
                if (taKey != null) {
                    val prev = rangeMaxByTa[taKey] ?: 0
                    if (weight > prev) rangeMaxByTa[taKey] = weight
                }
            }
            rangeMaxById.forEach { (id, weight) ->
                topByTrackId[id] = (topByTrackId[id] ?: 0) + weight
            }
            rangeMaxByTa.forEach { (taKey, weight) ->
                topByTitleArtistKey[taKey] = (topByTitleArtistKey[taKey] ?: 0) + weight
            }
        }

        return MostPlayedIndex(
            byTrackId = byTrackId,
            byTitleArtistKey = byTitleArtistKey,
            spotifyTopScoreByTrackId = topByTrackId,
            spotifyTopScoreByTitleArtistKey = topByTitleArtistKey,
        )
    }

    fun scoreTrack(track: Track, index: MostPlayedIndex): TrackMostPlayedScore {
        val taKey = normalizeTitleArtistKey(track.name, track.artists.firstOrNull())
        val metrics = index.byTrackId[track.id] ?: taKey?.let { index.byTitleArtistKey[it] }
        val topScore = index.spotifyTopScoreByTrackId[track.id]
            ?: taKey?.let { index.spotifyTopScoreByTitleArtistKey[it] }
            ?: 0
        val playCount = metrics?.playCount ?: 0
        val listenedMs = metrics?.totalListenedMs ?: 0L
        val lastPlayed = metrics?.lastPlayedEpochMs ?: 0L
        val combinedScore = playCount * 35L + (listenedMs / 60_000L) * 2L + topScore.toLong()
        return TrackMostPlayedScore(
            combinedScore = combinedScore,
            playCount = playCount,
            listenedMs = listenedMs,
            lastPlayedEpochMs = lastPlayed,
            spotifyTopScore = topScore,
        )
    }

    private data class ScoredTrack(
        val index: Int,
        val track: Track,
        val score: TrackMostPlayedScore,
    )

    fun sortByMostPlayed(tracks: List<Track>, index: MostPlayedIndex): List<Track> =
        indicesByMostPlayed(tracks, index).map { tracks[it] }

    /** Wie [sortByMostPlayed], nennt aber die bisherigen Plätze. */
    fun indicesByMostPlayed(tracks: List<Track>, index: MostPlayedIndex): List<Int> {
        if (tracks.isEmpty()) return emptyList()
        val scored = tracks.mapIndexed { idx, track ->
            ScoredTrack(
                index = idx,
                track = track,
                score = scoreTrack(track, index),
            )
        }
        return scored.sortedWith(
            compareByDescending<ScoredTrack> { it.score.combinedScore }
                .thenByDescending { it.score.playCount }
                .thenByDescending { it.score.listenedMs }
                .thenByDescending { it.score.spotifyTopScore }
                .thenByDescending { it.score.lastPlayedEpochMs }
                .thenBy { it.index },
        ).map { it.index }
    }
}
