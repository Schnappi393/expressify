package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.data.remote.PlaybackOptimisticPolicy
import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.ui.i18n.currentAppStrings
import java.io.IOException
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Die Songs, mit denen ein Ordner startet. */
data class FolderTracks(
    val tracks: List<Track>,
    /** So viele Playlists ließen sich nicht laden. */
    val unavailablePlaylists: Int = 0,
    /** Weshalb weniger als [FolderTrackPicker.MAX_FOLDER_TRACKS] Songs dabei sind; `null`, wenn es einfach nicht mehr gibt. */
    val error: Throwable? = null,
)

/** Eine Abfrage: bis zu hundert Songs einer Playlist ab [offset]. */
internal data class PlaylistPage(val playlistId: String, val offset: Int)

/** Alle Abfragen, aus denen [playlists] bestehen. Auch eine angeblich leere Playlist zählt: Spotify nennt die Anzahl nicht immer. */
internal fun pagesOf(playlists: List<Playlist>): List<PlaylistPage> = playlists.flatMap { playlist ->
    (0 until plannedSongs(playlist.trackCount) step PAGE_SIZE).map { PlaylistPage(playlist.id, it) }
}

private fun plannedSongs(trackCount: Int): Int = trackCount.coerceIn(1, MAX_PLAYLIST_SONGS)

/**
 * Stellt die Songs für den Start eines Ordners zusammen, ohne den ganzen Ordner zu laden:
 * Spotify nimmt je Start höchstens [MAX_FOLDER_TRACKS] Songs an.
 */
class FolderTrackPicker(
    private val random: Random = Random.Default,
    private val isQuotaExceeded: () -> Boolean = { QuotaManager.isQuotaExceeded },
    private val loadPage: suspend (playlistId: String, offset: Int) -> Result<Page<Track>>,
) {
    /** Playlist für Playlist, Seite für Seite, bis genug verschiedene Songs beisammen sind. */
    suspend fun inOrder(playlists: List<Playlist>): FolderTracks {
        val found = Found()
        for (playlist in playlists) {
            var nextOffset: Int? = 0
            while (found.tracks.size < MAX_FOLDER_TRACKS && !mustStop(found)) {
                val offset = nextOffset ?: break
                val page = loadPage(playlist.id, offset)
                found.add(playlist.id, page)
                nextOffset = page.getOrNull()?.nextOffset?.takeIf { it > offset }
            }
        }
        return result(found, found.tracks.values.take(MAX_FOLDER_TRACKS))
    }

    /**
     * Zieht zufällig höchstens [MAX_SHUFFLE_PAGES] Seiten aus dem ganzen Ordner und daraus die Songs. Jede Seite wird
     * mit derselben Wahrscheinlichkeit gezogen, so kommt auch das Ende einer riesigen Playlist an die Reihe.
     */
    suspend fun shuffled(playlists: List<Playlist>): FolderTracks {
        val found = Found()
        val waiting = pagesOf(playlists).shuffled(random).toMutableList()
        val planned = playlists.associateTo(HashMap()) { it.id to plannedSongs(it.trackCount) }
        var filledPages = 0
        var requests = 0
        while (
            waiting.isNotEmpty() && filledPages < MAX_SHUFFLE_PAGES && !mustStop(found) &&
            (requests < MAX_SHUFFLE_REQUESTS || found.tracks.isEmpty())
        ) {
            val batch = List(minOf(PARALLEL_LOADS, MAX_SHUFFLE_PAGES - filledPages, waiting.size)) { waiting.removeAt(0) }
            requests += batch.size
            val loaded = coroutineScope {
                batch.map { page -> async { loadPage(page.playlistId, page.offset) } }.awaitAll()
            }
            batch.zip(loaded).forEach { (page, result) ->
                if (found.add(page.playlistId, result)) filledPages++
                result.fold(
                    onSuccess = { waiting.adjustTo(it, page, planned) },
                    // Nach einem Netzfehler können andere Seiten noch klappen, eine gesperrte Playlist bleibt gesperrt
                    onFailure = { error -> if (error !is IOException) waiting.removeAll { it.playlistId == page.playlistId } },
                )
            }
        }
        return result(found, found.tracks.values.shuffled(random).take(MAX_FOLDER_TRACKS))
    }

    /** Gleicht die noch wartenden Seiten mit der wirklichen Länge der Playlist ab. */
    private fun MutableList<PlaylistPage>.adjustTo(
        loaded: Page<Track>,
        page: PlaylistPage,
        planned: MutableMap<String, Int>,
    ) {
        val total = loaded.total.coerceAtMost(MAX_PLAYLIST_SONGS)
        // Für gesperrte Playlists kommt statt der gewünschten Seite immer dieselbe Vorschau
        val isPreview = loaded.items.isNotEmpty() && loaded.total <= page.offset
        removeAll { it.playlistId == page.playlistId && (isPreview || it.offset >= total) }
        if (isPreview) return
        val firstMissing = (planned.getValue(page.playlistId) + PAGE_SIZE - 1) / PAGE_SIZE * PAGE_SIZE
        for (offset in firstMissing until total step PAGE_SIZE) {
            add(random.nextInt(size + 1), PlaylistPage(page.playlistId, offset))
        }
        planned[page.playlistId] = maxOf(planned.getValue(page.playlistId), total)
    }

    /** Ist das Kontingent erschöpft oder das Netz weg, würde jede weitere Abfrage nur Zeit kosten. */
    private fun mustStop(found: Found): Boolean = isQuotaExceeded() || found.networkFailuresInARow >= MAX_NETWORK_FAILURES

    private fun result(found: Found, tracks: List<Track>) = FolderTracks(
        tracks = tracks,
        unavailablePlaylists = (found.failedPlaylists - found.loadedPlaylists).size,
        error = when {
            tracks.size >= MAX_FOLDER_TRACKS -> null
            isQuotaExceeded() -> UserMessageException(currentAppStrings.errRateLimit)
            else -> found.error
        },
    )

    private class Found {
        /** Nach URI, damit ein Song aus mehreren Playlists nur einmal vorkommt. */
        val tracks = LinkedHashMap<String, Track>()
        val loadedPlaylists = HashSet<String>()
        val failedPlaylists = HashSet<String>()
        var error: Throwable? = null
        var networkFailuresInARow = 0

        /** `true`, wenn die Seite abspielbare Songs enthielt. */
        fun add(playlistId: String, page: Result<Page<Track>>): Boolean = page.fold(
            onSuccess = { loaded ->
                loadedPlaylists += playlistId
                networkFailuresInARow = 0
                val playable = loaded.items.filter { PlaybackOptimisticPolicy.isPlayableTrackOrEpisodeUri(it.uri) }
                playable.forEach { tracks.putIfAbsent(it.uri, it) }
                playable.isNotEmpty()
            },
            onFailure = { failure ->
                failedPlaylists += playlistId
                error = failure
                if (failure is IOException) networkFailuresInARow++ else networkFailuresInARow = 0
                false
            },
        )
    }

    companion object {
        /** Mehr nimmt Spotify je Start nicht an (siehe `SpotifyRemoteManager.MAX_URIS`). */
        const val MAX_FOLDER_TRACKS = 80
        const val MAX_SHUFFLE_PAGES = 12

        /** Leere und gesperrte Playlists zählen nicht als gezogene Seite, sollen den Start aber auch nicht endlos aufhalten. */
        const val MAX_SHUFFLE_REQUESTS = 24
        private const val PARALLEL_LOADS = 3
        private const val MAX_NETWORK_FAILURES = 2
    }
}

private const val PAGE_SIZE = 100

/** Länger kann eine Playlist bei Spotify nicht werden. Schützt auch vor unsinnigen Angaben. */
private const val MAX_PLAYLIST_SONGS = 10_000
