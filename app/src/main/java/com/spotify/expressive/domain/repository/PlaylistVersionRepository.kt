package com.spotify.expressive.domain.repository

import androidx.compose.runtime.Immutable
import com.spotify.expressive.domain.model.LoadedPlaylist
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PlaylistVersion
import kotlinx.coroutines.flow.Flow

/**
 * Frühere Stände der bearbeitbaren Playlists. Spotify bietet dafür keine Abfrage, deshalb merkt sich die App selbst,
 * was sie geladen hat. Keine dieser Funktionen entfernt oder ersetzt etwas in einer Playlist.
 */
interface PlaylistVersionRepository {

    /** Merkt sich den Inhalt, wenn er vollständig ist und sich vom zuletzt gemerkten Stand unterscheidet. */
    suspend fun remember(loaded: LoadedPlaylist)

    /** Alle gemerkten Stände, der neueste zuerst. */
    fun versions(playlistId: String): Flow<List<PlaylistVersion>>

    /**
     * Vergleicht [version] mit der frisch geladenen Playlist und hängt an, was dort fehlt. Läuft zu Ende, auch wenn
     * die Seite geschlossen wird. Ein Fehlschlag bedeutet, dass nichts geändert wurde.
     */
    suspend fun addMissingTracks(playlistId: String, version: PlaylistVersion): Result<TrackTransfer>

    /** Legt eine neue private Playlist mit genau den Songs aus [version] an. */
    suspend fun createPlaylistFrom(version: PlaylistVersion, name: String): Result<PlaylistCopy>

    suspend fun clear()
}

/** Wie viele Songs wirklich in einer Playlist angekommen sind. */
@Immutable
data class TrackTransfer(
    val requestedCount: Int,
    /** Von Spotify bestätigt. */
    val addedCount: Int,
    /** Von Spotify abgelehnt, etwa weil es den Song dort nicht mehr gibt. */
    val rejectedCount: Int = 0,
    /** Grund, warum die übrigen Songs nicht mehr an die Reihe kamen. */
    val error: Throwable? = null,
)

@Immutable
data class PlaylistCopy(val playlist: Playlist, val transfer: TrackTransfer)
