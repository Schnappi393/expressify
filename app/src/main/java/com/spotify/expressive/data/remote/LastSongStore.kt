package com.spotify.expressive.data.remote

import android.content.Context
import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.RepeatMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Merkt sich den zuletzt gezeigten Song über das Beenden der App hinaus, damit Mini-Player und Farben beim
 * nächsten Öffnen sofort da sind und nicht erst, wenn Spotify geantwortet hat.
 */
internal class LastSongStore(context: Context) {

    private val prefs = context.getSharedPreferences("last_song", Context.MODE_PRIVATE)

    fun load(): PlayerUiState? = decodeLastSong(prefs.getString(KEY_SONG, null))

    fun save(state: PlayerUiState) {
        if (state.hasTrack && state.title.isNotBlank()) prefs.edit().putString(KEY_SONG, encodeLastSong(state)).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_SONG = "song"
    }
}

/** Alles, was eine neue Speicherung lohnt. Die Position zählt nicht dazu, sie ändert sich laufend. */
internal fun PlayerUiState.withoutPosition(): PlayerUiState =
    copy(playbackPosition = 0L, positionTimestamp = 0L, engine = PlaybackEngine.NONE)

internal fun encodeLastSong(state: PlayerUiState): String = json.encodeToString(
    StoredSong(
        uri = state.trackUri.orEmpty(),
        id = state.trackId,
        title = state.title,
        artist = state.artist,
        artists = state.artistRefs.map { StoredArtist(it.id, it.name, it.uri) },
        album = state.album,
        albumUri = state.albumUri,
        coverUrl = state.coverUrl,
        positionMs = state.playbackPosition,
        durationMs = state.duration,
        shuffling = state.isShuffling,
        repeat = state.repeatMode.name,
        episode = state.isPodcastEpisode,
        showName = state.podcastShowName,
        showId = state.podcastShowId,
    ),
)

/** Pausiert und ohne [PlaybackEngine]: Ob der Song gerade läuft, weiß erst Spotify, siehe [PlayerUiState.isRemembered]. */
internal fun decodeLastSong(raw: String?): PlayerUiState? {
    val song = raw?.let { runCatching { json.decodeFromString<StoredSong>(it) }.getOrNull() } ?: return null
    if (song.uri.isBlank() || song.title.isBlank()) return null
    val isFinished = song.durationMs > 0L && song.positionMs >= song.durationMs - FINISHED_BELOW_MS
    return PlayerUiState(
        trackUri = song.uri,
        trackId = song.id,
        title = song.title,
        artist = song.artist,
        artistRefs = song.artists.map { PlayerArtistRef(id = it.id, name = it.name, uri = it.uri) },
        album = song.album,
        albumUri = song.albumUri,
        coverUrl = song.coverUrl,
        isPaused = true,
        playbackPosition = if (isFinished) 0L else song.positionMs.coerceAtLeast(0L),
        duration = song.durationMs,
        isShuffling = song.shuffling,
        repeatMode = RepeatMode.entries.firstOrNull { it.name == song.repeat } ?: RepeatMode.OFF,
        engine = PlaybackEngine.NONE,
        isPodcastEpisode = song.episode,
        podcastShowName = song.showName,
        podcastShowId = song.showId,
    )
}

private const val FINISHED_BELOW_MS = 2_000L

private val json = Json { ignoreUnknownKeys = true }

@Serializable
private data class StoredSong(
    val uri: String,
    val id: String? = null,
    val title: String = "",
    val artist: String = "",
    val artists: List<StoredArtist> = emptyList(),
    val album: String = "",
    val albumUri: String? = null,
    val coverUrl: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffling: Boolean = false,
    val repeat: String = "",
    val episode: Boolean = false,
    val showName: String? = null,
    val showId: String? = null,
)

@Serializable
private data class StoredArtist(val id: String = "", val name: String = "", val uri: String = "")
