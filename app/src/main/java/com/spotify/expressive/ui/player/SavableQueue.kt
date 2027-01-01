package com.spotify.expressive.ui.player

import androidx.compose.runtime.Immutable
import com.spotify.expressive.data.remote.PlaybackOptimisticPolicy
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.QueueState
import com.spotify.expressive.domain.model.Track

/** Mehr Songs bekommt eine gespeicherte Warteschlange nicht. */
internal const val MAX_QUEUE_PLAYLIST_TRACKS = 1000

/** Die angezeigte Warteschlange, wie sie als Playlist gespeichert wird. */
@Immutable
internal data class SavableQueue(
    val tracks: List<Track> = emptyList(),
    /** Der erste Song ist der gerade laufende. */
    val startsWithCurrent: Boolean = false,
    /** Anzahl vor der Begrenzung auf [MAX_QUEUE_PLAYLIST_TRACKS]. */
    val totalCount: Int = tracks.size,
)

/** Zuerst der Song oben in der Warteschlange, dann alle folgenden; ohne lokale Dateien, Werbung und Wiederholungen. */
internal fun savableQueue(player: PlayerUiState, queue: QueueState): SavableQueue {
    val current = queue.currentlyPlaying?.takeIf { !player.hasTrack || it.uri == player.trackUri } ?: player.toTrack()
    val savable = (listOfNotNull(current) + queue.queue)
        .filter { PlaybackOptimisticPolicy.isPlayableTrackOrEpisodeUri(it.uri) }
        .distinctBy { it.uri }
    return SavableQueue(
        tracks = savable.take(MAX_QUEUE_PLAYLIST_TRACKS),
        startsWithCurrent = player.hasTrack && !player.isRemembered && savable.firstOrNull()?.uri == player.trackUri,
        totalCount = savable.size,
    )
}

private fun PlayerUiState.toTrack(): Track? = trackUri?.let { uri ->
    Track(
        id = trackId ?: uri.substringAfterLast(':'),
        uri = uri,
        name = title,
        artists = listOfNotNull(artist.takeIf { it.isNotBlank() }),
        albumName = album,
        albumUri = albumUri,
        imageUrl = coverUrl,
        durationMs = duration,
    )
}
