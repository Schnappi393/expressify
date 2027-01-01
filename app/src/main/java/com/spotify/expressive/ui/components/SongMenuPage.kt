package com.spotify.expressive.ui.components

import androidx.compose.runtime.Immutable
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.albumId
import com.spotify.expressive.domain.model.songId

/** Seite, auf der ein Song-Menü geöffnet ist. Ziele, die nur wieder dorthin führen würden, entfallen. */
@Immutable
data class SongMenuPage(
    val albumId: String? = null,
    val artistId: String? = null,
    val artistName: String = "",
) {
    fun offersAlbum(track: Track): Boolean =
        track.songId != null && (albumId == null || (track.albumId ?: albumId) != albumId)

    fun offersArtist(track: Track): Boolean =
        track.songId != null && !isOnlyArtist(track)

    /** Auf der Seite eines Künstlers bleiben nur die übrigen Beteiligten zur Wahl. */
    fun selectable(artists: List<PlayerArtistRef>): List<PlayerArtistRef> =
        artists.filterNot { it.id == artistId }.ifEmpty { artists }

    private fun isOnlyArtist(track: Track): Boolean =
        artistId != null && track.artists.singleOrNull()?.trim().equals(artistName.trim(), ignoreCase = true)
}
