package com.spotify.expressive.domain.model

import androidx.compose.runtime.Immutable
import com.spotify.expressive.domain.search.SearchKind

/** Domain-Modell eines Songs – unabhängig von Web-API- oder App-Remote-DTOs. */
@Immutable
data class Track(
    val id: String,
    val uri: String,
    val name: String,
    val artists: List<String>,
    val albumName: String,
    val albumUri: String?,
    val imageUrl: String?,
    val durationMs: Long,
    val explicit: Boolean = false,
    val addedAt: String? = null,
    val popularity: Int? = null,
    val releaseYear: String? = null,
    /** IDs zu [artists] in derselben Reihenfolge; leer, wenn die Quelle nur Namen nennt. */
    val artistIds: List<String> = emptyList(),
) {
    val artistLine: String get() = artists.joinToString(", ")
}

@Immutable
data class Album(
    val id: String,
    val uri: String,
    val name: String,
    val artists: List<String>,
    val imageUrl: String?,
    val releaseYear: String?,
    val totalTracks: Int,
    val albumType: String = "album",
    val releaseDate: String? = null,
) {
    val artistLine: String get() = artists.joinToString(", ")
}

@Immutable
data class Playlist(
    val id: String,
    val uri: String,
    val name: String,
    val description: String?,
    val imageUrl: String?,
    val ownerName: String?,
    val trackCount: Int,
    val ownerId: String? = null,
    val collaborative: Boolean = false,
    val isPublic: Boolean? = null,
    val snapshotId: String? = null,
) {
    /**
     * Prüft, ob der aktuelle Nutzer Schreibberechtigung auf dieser Playlist hat
     * (Eigentümer `owner.id == currentUserId` oder kollaborative Playlist `collaborative == true`).
     */
    fun isEditableBy(userId: String?, userDisplayName: String? = null): Boolean {
        if (collaborative) return true
        if (!userId.isNullOrBlank() && !ownerId.isNullOrBlank()) {
            return ownerId.equals(userId, ignoreCase = true)
        }
        if (!userDisplayName.isNullOrBlank() && !ownerName.isNullOrBlank()) {
            return ownerName.equals(userDisplayName, ignoreCase = true)
        }
        return false
    }
}

@Immutable
data class UserProfile(
    val id: String,
    val displayName: String,
    val imageUrl: String?,
    val product: String?,
    val country: String?,
)

@Immutable
data class SearchResults(
    val tracks: List<Track> = emptyList(),
    val artists: List<FollowedProfile> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val shows: List<PodcastShow> = emptyList(),
    val episodes: List<PodcastEpisode> = emptyList(),
    /** Platz der nächsten Seite je Art. Fehlt eine Art, gibt es von ihr nicht mehr. */
    val nextOffsets: Map<SearchKind, Int> = emptyMap(),
) {
    val isEmpty: Boolean get() = tracks.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty() && shows.isEmpty() && episodes.isEmpty()
}

@Immutable
data class PodcastChapter(
    val title: String,
    val startMs: Long,
)

@Immutable
data class PodcastShow(
    val id: String,
    val uri: String,
    val name: String,
    val publisher: String,
    val description: String?,
    val htmlDescription: String?,
    val imageUrl: String?,
    val totalEpisodes: Int = 0,
    val mediaType: String? = null,
    val isFollowed: Boolean = false,
)

@Immutable
data class PodcastEpisode(
    val id: String,
    val uri: String,
    val name: String,
    val description: String?,
    val htmlDescription: String?,
    val durationMs: Long,
    val releaseDate: String?,
    val imageUrl: String?,
    val explicit: Boolean = false,
    val fullyPlayed: Boolean = false,
    val resumePositionMs: Long = 0L,
    val showId: String? = null,
    val showName: String? = null,
    val isSaved: Boolean = false,
) {
    val remainingMs: Long
        get() = (durationMs - resumePositionMs).coerceAtLeast(0L)
    val progress: Float
        get() = if (durationMs > 0) (resumePositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

/** Ein Spotify-Connect-Gerät (Remote-Device-Steuerung über die Web API). */
@Immutable
data class PlaybackDevice(
    val id: String,
    val name: String,
    val type: String,
    val isActive: Boolean,
    val volumePercent: Int?,
    val isRestricted: Boolean = false,
    val supportsVolume: Boolean = true,
    val isPrivateSession: Boolean = false,
)

@Immutable
data class QueueState(
    val currentlyPlaying: Track? = null,
    val queue: List<Track> = emptyList(),
)

@Immutable
data class RecentPlayEntry(
    val track: Track,
    val playedAtIso: String,
    val contextUri: String? = null,
)

@Immutable
data class Page<T>(
    val items: List<T>,
    val total: Int,
    val nextOffset: Int?,
    val rawPageSize: Int = items.size,
    /**
     * Gesetzt, wenn Spotify die Abfrage nicht beantwortet hat und die Einträge nur ein Ersatz sind: der zuletzt bekannte Stand oder ein Ausschnitt.
     * Ebenso, solange die Reihenfolge der Playlist gespeichert wird, denn dann passen ihre Seiten nicht zusammen.
     */
    val fallbackReason: Throwable? = null,
)

enum class ProfileType {
    ARTIST,
    USER,
}

/** Ein gefolgtes Spotify-Profil (Künstler oder Spotify-Nutzer/Freund). */
@Immutable
data class FollowedProfile(
    val id: String,
    val uri: String,
    val name: String,
    val subtitle: String,
    val imageUrl: String?,
    val type: ProfileType,
    val followersCount: Int? = null,
    val listenersLabel: String? = null,
    val genres: List<String> = emptyList(),
    val popularity: Int? = null,
)

/** Vollständige Profil-Detailansicht (wie auf Spotify) für Künstler oder Spotify-User. */
@Immutable
data class ProfileDetail(
    val profile: FollowedProfile,
    val isFollowing: Boolean = false,
    val topTracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val appearsOnAlbums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val relatedArtists: List<FollowedProfile> = emptyList(),
    val likedArtistTracks: List<Track> = emptyList(),
)

/** Detailansicht eines Albums inkl. Trackliste, Künstler-Referenzen und Label. */
@Immutable
data class AlbumDetail(
    val album: Album,
    val artistRefs: List<PlayerArtistRef> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val label: String? = null,
)
