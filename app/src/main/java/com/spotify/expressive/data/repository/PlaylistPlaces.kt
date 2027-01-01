package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.model.PlaylistTrackDto
import com.spotify.expressive.domain.model.PlaylistEntry
import com.spotify.expressive.domain.model.Track
import java.util.concurrent.ConcurrentHashMap

/** Der Song, wie ihn die App zeigt; `null` bei lokalen Dateien und leeren Einträgen. */
internal fun PlaylistTrackDto?.shownTrack(): Track? = this?.resolved
    ?.takeIf { (it.type == "track" || it.type == "episode") && !it.isLocal }
    ?.toDomain(addedAt = addedAt)

internal fun PlaylistTrackDto?.toEntry(): PlaylistEntry {
    val track = shownTrack()
    return PlaylistEntry(
        uri = track?.uri ?: this?.resolved?.uri,
        isLocal = this?.isLocal == true || this?.resolved?.isLocal == true,
        track = track,
    )
}

/**
 * Merkt sich beim Laden, an welchen Plätzen Einträge stehen, die die App nicht zeigt. Ohne solche Einträge stimmen die
 * Plätze der Anzeige mit denen bei Spotify überein, und es ist keine zusätzliche Abfrage nötig.
 */
internal class HiddenPlaylistPlaces {
    private val placesByPlaylist = ConcurrentHashMap<String, Set<Int>>()

    fun note(playlistId: String, offset: Int, items: List<PlaylistTrackDto?>, isLastPage: Boolean) {
        val end = offset + items.size
        val hiddenHere = items.indices.filter { items[it].shownTrack() == null }.map { offset + it }
        placesByPlaylist.compute(playlistId) { _, known ->
            known.orEmpty().filterTo(HashSet(hiddenHere)) { it < offset || (it >= end && !isLastPage) }
        }
    }

    /** `false` auch dann, wenn die Playlist noch nie geladen wurde. */
    fun hasNone(playlistId: String): Boolean = placesByPlaylist[playlistId]?.isEmpty() == true
}
