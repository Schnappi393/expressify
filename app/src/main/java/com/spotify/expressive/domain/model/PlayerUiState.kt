package com.spotify.expressive.domain.model

import androidx.compose.runtime.Immutable

/** Wiederholungsmodus – identisch zu den Werten des App Remote SDK (`Repeat.OFF/ONE/ALL`). */
enum class RepeatMode {
    OFF, ALL, ONE;

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

/** Welche Engine aktuell den Player-Zustand liefert. */
enum class PlaybackEngine { APP_REMOTE, WEB_API, NONE }

/** Kompakter Verweis auf einen Künstler des aktuell laufenden Songs (für Direkt-Navigation). */
@Immutable
data class PlayerArtistRef(
    val id: String,
    val name: String,
    val uri: String = "spotify:artist:$id",
)

/**
 * Reaktiver Player-Zustand, der von [com.spotify.expressive.data.remote.SpotifyRemoteManager]
 * veröffentlicht wird.
 */
@Immutable
data class PlayerUiState(
    val trackUri: String? = null,
    val trackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val artistRefs: List<PlayerArtistRef> = emptyList(),
    val album: String = "",
    val albumUri: String? = null,
    val coverUrl: String? = null,
    val isPaused: Boolean = true,
    val playbackPosition: Long = 0L,
    val duration: Long = 0L,
    val isShuffling: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val engine: PlaybackEngine = PlaybackEngine.NONE,
    /** Zeitpunkt (elapsedRealtime), zu dem [playbackPosition] gemessen wurde – für Interpolation. */
    val positionTimestamp: Long = 0L,
    val playbackSpeed: Float = 1f,
    val canSkipNext: Boolean = true,
    val canSkipPrevious: Boolean = true,
    val canSeek: Boolean = true,
    val isPodcastEpisode: Boolean = false,
    val episodeDescription: String? = null,
    val episodeHtmlDescription: String? = null,
    val podcastShowName: String? = null,
    val podcastShowId: String? = null,
    val chapters: List<PodcastChapter> = emptyList(),
    val isEpisodeSaved: Boolean = false,
) {
    val hasTrack: Boolean get() = trackUri != null
    val isPlaying: Boolean get() = hasTrack && !isPaused

    /** Nur aus der letzten Sitzung gemerkt; Spotify hat noch nicht gemeldet, was wirklich läuft. */
    val isRemembered: Boolean get() = hasTrack && engine == PlaybackEngine.NONE
}
