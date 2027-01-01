package com.spotify.expressive.data.transfer

import androidx.compose.runtime.Immutable
import com.spotify.expressive.data.repository.recordingKey
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.UserMessageException
import kotlinx.coroutines.delay
import retrofit2.HttpException

/**
 * Stand beim Füllen einer neuen Playlist. Nach einem Fehler geht es genau hier weiter.
 *
 * @param pending Songs, die noch fehlen, in ihrer Reihenfolge.
 * @param addedCount So viele sind sicher drin.
 * @param rejected Songs, die es bei Spotify nicht gibt.
 * @param unconfirmedCount So viele der ersten [pending] sind vielleicht angekommen: Die Antwort ging verloren.
 */
@Immutable
data class PlaylistFill(
    val playlist: Playlist,
    val pending: List<Track>,
    val addedCount: Int = 0,
    val rejected: List<Track> = emptyList(),
    val unconfirmedCount: Int = 0,
) {
    val totalCount: Int get() = addedCount + pending.size
}

/** @param error `null`, wenn alles hinzugefügt ist. */
class PlaylistFillResult(val fill: PlaylistFill, val error: Throwable?)

/** Füllt eine neue Playlist in der richtigen Reihenfolge, ohne je einen Song doppelt hinzuzufügen. */
class PlaylistFiller(
    private val library: LibraryRepository,
    private val pauseMs: Long = 250L,
    private val settleMs: Long = 2_500L,
) {

    suspend fun fill(start: PlaylistFill, onProgress: (PlaylistFill) -> Unit = {}): PlaylistFillResult {
        var fill = start
        if (fill.unconfirmedCount > 0) fill = confirm(fill).getOrElse { return PlaylistFillResult(fill, it) }
        // Ein Bündel je Aufruf: Nur so ist nach einem Fehler klar, was schon angekommen ist
        var bundleSize = BUNDLE_SIZE
        // Nach einer Ablehnung: So viele der nächsten Songs enthalten sicher einen ungültigen
        var suspects = 0
        var refusals = 0
        var isFirst = true
        // Nach jedem Bündel laden Bibliothek und Startseite ihre Playlists neu. Bei langen Listen wäre sonst das Kontingent weg
        val pause = if (fill.pending.size > MANY_SONGS) pauseMs * 4 else pauseMs
        while (fill.pending.isNotEmpty()) {
            if (!isFirst) delay(pause)
            isFirst = false
            val songs = fill.pending.take(if (suspects > 0) maxOf(1, suspects / 2) else bundleSize)
            val error = library.addTracksToPlaylistBatch(fill.playlist.id, songs).exceptionOrNull()
            when {
                error == null -> {
                    suspects = (suspects - songs.size).coerceAtLeast(0)
                    bundleSize = (bundleSize * 2).coerceAtMost(BUNDLE_SIZE)
                    fill = fill.copy(pending = fill.pending.drop(songs.size), addedCount = fill.addedCount + songs.size)
                }
                error !is HttpException || error.code() != HTTP_BAD_REQUEST -> {
                    val isUnclear = (error as? HttpException)?.let { it.code() >= 500 } ?: (error !is UserMessageException)
                    return PlaylistFillResult(if (isUnclear) fill.copy(unconfirmedCount = songs.size) else fill, error)
                }
                songs.size > 1 -> suspects = songs.size
                else -> {
                    // Ein ungültiger Song kommt selten allein, deshalb erst langsam wieder größere Bündel
                    suspects = 0
                    bundleSize = 1
                    fill = fill.copy(pending = fill.pending.drop(1), rejected = fill.rejected + songs)
                }
            }
            onProgress(fill)
            // Sind fast alle Adressen ungültig, soll das nicht hunderte Anfragen kosten. Ein neuer Versuch macht weiter
            if (error != null && ++refusals >= MAX_REFUSALS && fill.pending.isNotEmpty()) return PlaylistFillResult(fill, error)
        }
        awaitVisible(fill)
        return PlaylistFillResult(fill, null)
    }

    /** Spotify zeigt frische Änderungen mit etwas Verzögerung. Ohne Warten öffnete sich die neue Playlist halb leer. */
    private suspend fun awaitVisible(fill: PlaylistFill) {
        repeat(MAX_LOOKS) {
            val page = library.playlistTracks(fill.playlist.id, offset = 0, limit = 1, forceRefresh = true).getOrNull() ?: return
            if (page.total >= fill.addedCount) return
            delay(settleMs / 3)
        }
    }

    /** Sieht nach, ob das letzte Bündel trotz Fehler angekommen ist. */
    private suspend fun confirm(fill: PlaylistFill): Result<PlaylistFill> {
        // Auch hier gilt: Zu früh gefragt, sähe es aus, als fehlten die Songs noch
        delay(settleMs)
        val page = library.playlistTracks(fill.playlist.id, offset = 0, limit = 1, forceRefresh = true)
            .getOrElse { return Result.failure(it) }
        return when (val arrived = page.total - fill.addedCount) {
            0 -> Result.success(fill.copy(unconfirmedCount = 0))
            fill.unconfirmedCount -> Result.success(
                fill.copy(pending = fill.pending.drop(arrived), addedCount = fill.addedCount + arrived, unconfirmedCount = 0),
            )
            // Jemand hat die Playlist inzwischen geändert: Dann zählt, was wirklich drinsteht
            else -> WholePlaylistLoader(library).playlist(fill.playlist.id).map { present ->
                val uris = present.tracks.mapTo(HashSet()) { it.uri }
                // Spotify ersetzt manche Songs durch dieselbe Aufnahme mit anderer Adresse
                val recordings = present.tracks.mapNotNullTo(HashSet()) { it.recordingKey() }
                val open = fill.pending.take(fill.unconfirmedCount).filterNot { it.uri in uris || it.recordingKey() in recordings }
                fill.copy(
                    pending = open + fill.pending.drop(fill.unconfirmedCount),
                    addedCount = fill.addedCount + fill.unconfirmedCount - open.size,
                    unconfirmedCount = 0,
                )
            }
        }
    }

    private companion object {
        /** Passt in eine einzige Anfrage von [LibraryRepository.addTracksToPlaylistBatch]. */
        const val BUNDLE_SIZE = 90
        const val MANY_SONGS = 900
        const val MAX_REFUSALS = 60
        const val MAX_LOOKS = 4
        const val HTTP_BAD_REQUEST = 400
    }
}
