package com.spotify.expressive.data.transfer

import androidx.compose.runtime.Immutable
import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistRestrictedException
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import kotlinx.coroutines.delay

/**
 * Alle Songs in der Reihenfolge bei Spotify.
 *
 * @param missingCount Einträge ohne Adresse: lokale Dateien und Songs, die es bei Spotify nicht mehr gibt.
 */
@Immutable
data class WholePlaylist(val tracks: List<Track>, val missingCount: Int)

/**
 * Lädt eine Playlist immer vollständig, egal was eine Seite davon schon zeigt. Fehlt am Ende etwas, ist das ein Fehler:
 * Eine Datei, der unbemerkt Songs fehlen, wäre schlimmer als keine.
 */
class WholePlaylistLoader(
    private val library: LibraryRepository,
    private val pauseMs: Long = 100L,
    private val retryMs: Long = 600L,
) {

    /** @param acceptsPreview Von fremden Playlists gibt Spotify oft nur eine Vorschau heraus. Sie gilt dann als ganze Playlist. */
    suspend fun playlist(id: String, acceptsPreview: Boolean = false): Result<WholePlaylist> =
        load(acceptsPreview = acceptsPreview) { offset ->
            library.playlistTracks(id, offset = offset, limit = 100, forceRefresh = true)
        }

    /** Ihre erste Seite kann bis zu einer Minute alt sein. Ändert sich dadurch die Gesamtzahl, passen die Seiten nicht zusammen. */
    suspend fun likedSongs(): Result<WholePlaylist> =
        load(isTotalFixed = true) { offset -> library.likedTracks(offset = offset, limit = 50) }

    private suspend fun load(
        isTotalFixed: Boolean = false,
        acceptsPreview: Boolean = false,
        page: suspend (offset: Int) -> Result<Page<Track>>,
    ): Result<WholePlaylist> {
        val tracks = ArrayList<Track>()
        val totals = HashSet<Int>()
        val visited = HashSet<Int>()
        var entries = 0
        var offset: Int? = 0
        while (offset != null && visited.add(offset)) {
            if (offset > 0) delay(pauseMs)
            val loaded = completePage(offset, acceptsPreview && offset == 0, page).getOrElse { return Result.failure(it) }
            tracks += loaded.items
            totals += loaded.total
            entries += loaded.rawPageSize
            offset = loaded.nextOffset
        }
        // Gerade erst hinzugefügte Songs stehen schon in der Liste, zählen bei Spotify aber noch nicht mit
        val isComplete = offset == null && maxOf(entries, tracks.size) >= totals.max() && (!isTotalFixed || totals.size == 1)
        if (!isComplete) return Result.failure(UserMessageException(currentAppStrings.playlistTransferTexts.incomplete))
        return Result.success(WholePlaylist(tracks, missingCount = (entries - tracks.size).coerceAtLeast(0)))
    }

    /** Ein kurzer Aussetzer soll nicht alles abbrechen. Ersatz aus dem Zwischenspeicher zählt als Fehler. */
    private suspend fun completePage(
        offset: Int,
        acceptsPreview: Boolean,
        page: suspend (offset: Int) -> Result<Page<Track>>,
    ): Result<Page<Track>> {
        fun Result<Page<Track>>.strict(): Result<Page<Track>> {
            val fallbackReason = getOrNull()?.fallbackReason?.takeUnless { acceptsPreview && it is PlaylistRestrictedException }
            return if (fallbackReason != null) Result.failure(fallbackReason) else this
        }
        val first = page(offset).strict()
        if (first.isSuccess || QuotaManager.isQuotaExceeded) return first
        delay(retryMs)
        return page(offset).strict()
    }
}
