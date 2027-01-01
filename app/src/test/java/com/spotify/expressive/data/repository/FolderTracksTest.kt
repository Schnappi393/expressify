package com.spotify.expressive.data.repository

import com.spotify.expressive.data.repository.FolderTrackPicker.Companion.MAX_FOLDER_TRACKS
import com.spotify.expressive.data.repository.FolderTrackPicker.Companion.MAX_SHUFFLE_PAGES
import com.spotify.expressive.data.repository.FolderTrackPicker.Companion.MAX_SHUFFLE_REQUESTS
import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.PlaylistRestrictedException
import com.spotify.expressive.domain.repository.UserMessageException
import java.io.IOException
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTracksTest {

    private fun track(id: String, uri: String = "spotify:track:$id") = Track(
        id = id,
        uri = uri,
        name = "Song $id",
        artists = listOf("Band"),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = 200_000L,
    )

    private fun songs(playlist: String, count: Int) = List(count) { track("$playlist-$it") }

    private fun playlist(id: String, trackCount: Int) = Playlist(
        id = id,
        uri = "spotify:playlist:$id",
        name = id,
        description = null,
        imageUrl = null,
        ownerName = null,
        trackCount = trackCount,
    )

    /** Liefert Seiten wie Spotify und merkt sich, was wann abgefragt wurde. */
    private inner class Spotify(
        private val contents: Map<String, List<Track>>,
        private val failures: Map<String, Throwable> = emptyMap(),
        /** Playlists, von denen es unabhängig vom Offset immer nur dieselbe Vorschau gibt. */
        private val previews: Set<String> = emptySet(),
    ) {
        val requests: MutableList<PlaylistPage> = Collections.synchronizedList(mutableListOf())
        val mostAtOnce = AtomicInteger()
        private val running = AtomicInteger()
        var isQuotaExceeded = false
        var afterRequest: (Int) -> Unit = {}

        private suspend fun page(id: String, offset: Int): Result<Page<Track>> {
            requests += PlaylistPage(id, offset)
            mostAtOnce.accumulateAndGet(running.incrementAndGet(), ::maxOf)
            delay(1)
            running.decrementAndGet()
            afterRequest(requests.size)
            failures[id]?.let { return Result.failure(it) }
            val all = contents.getValue(id)
            if (id in previews) return Result.success(Page(all.take(50), total = minOf(50, all.size), nextOffset = null))
            val items = all.drop(offset).take(100)
            return Result.success(
                Page(items, total = maxOf(all.size, offset + items.size), nextOffset = (offset + 100).takeIf { it < all.size }),
            )
        }

        fun picker(seed: Int = 1) = FolderTrackPicker(Random(seed), { isQuotaExceeded }, ::page)
    }

    // ------------------------------------------------------------ Der Reihe nach

    @Test
    fun manySmallPlaylistsPlayInFolderOrderUntilTheLimit() = runBlocking {
        val contents = (1..20).associate { "p$it" to songs("p$it", 15) }
        val spotify = Spotify(contents)
        val found = spotify.picker().inOrder(contents.keys.map { playlist(it, 15) })

        assertEquals(contents.values.flatten().take(MAX_FOLDER_TRACKS), found.tracks)
        assertEquals("Nur so viele Playlists wie nötig laden", 6, spotify.requests.size)
        assertEquals(1, spotify.mostAtOnce.get())
        assertNull(found.error)
    }

    @Test
    fun hugePlaylistNeedsOneRequestInOrder() = runBlocking {
        val spotify = Spotify(mapOf("riese" to songs("riese", 5_000)))
        val found = spotify.picker().inOrder(listOf(playlist("riese", 5_000)))

        assertEquals(songs("riese", MAX_FOLDER_TRACKS), found.tracks)
        assertEquals(listOf(PlaylistPage("riese", 0)), spotify.requests)
    }

    @Test
    fun orderedStartSkipsDuplicatesAndUnplayableSongsAndReadsOn() = runBlocking {
        val local = List(95) { track("lokal$it", uri = "spotify:local:Band:Album:lokal$it:200") }
        val contents = mapOf(
            "a" to local + songs("a", 20),
            "b" to songs("a", 20) + songs("b", 10),
        )
        val spotify = Spotify(contents)
        val found = spotify.picker().inOrder(listOf(playlist("a", 115), playlist("b", 30)))

        assertEquals(songs("a", 20) + songs("b", 10), found.tracks)
        assertEquals(listOf(PlaylistPage("a", 0), PlaylistPage("a", 100), PlaylistPage("b", 0)), spotify.requests)
    }

    @Test
    fun wronglyReportedEmptyPlaylistIsPlayedAnyway() = runBlocking {
        val spotify = Spotify(mapOf("leer" to emptyList(), "doch" to songs("doch", 12)))
        val playlists = listOf(playlist("leer", 0), playlist("doch", 0))

        assertEquals(songs("doch", 12), spotify.picker().inOrder(playlists).tracks)
        assertEquals(songs("doch", 12).toSet(), spotify.picker().shuffled(playlists).tracks.toSet())
    }

    @Test
    fun unavailablePlaylistIsSkippedAndCounted() = runBlocking {
        val contents = mapOf("a" to songs("a", 10), "gesperrt" to emptyList(), "b" to songs("b", 10))
        val spotify = Spotify(contents, failures = mapOf("gesperrt" to PlaylistRestrictedException("gesperrt")))
        val playlists = listOf(playlist("a", 10), playlist("gesperrt", 900), playlist("b", 10))

        val ordered = spotify.picker().inOrder(playlists)
        assertEquals(songs("a", 10) + songs("b", 10), ordered.tracks)
        assertEquals(1, ordered.unavailablePlaylists)
        assertTrue(ordered.error is PlaylistRestrictedException)

        val shuffled = spotify.picker().shuffled(playlists)
        assertEquals((songs("a", 10) + songs("b", 10)).toSet(), shuffled.tracks.toSet())
        assertEquals(1, shuffled.unavailablePlaylists)
    }

    @Test
    fun exhaustedQuotaStopsAtOnceAndKeepsWhatIsThere() = runBlocking {
        val contents = (1..30).associate { "p$it" to songs("p$it", 10) }
        val playlists = contents.keys.map { playlist(it, 10) }
        val spotify = Spotify(contents).apply { afterRequest = { if (it == 3) isQuotaExceeded = true } }

        val ordered = spotify.picker().inOrder(playlists)
        assertEquals(30, ordered.tracks.size)
        assertEquals(3, spotify.requests.size)
        assertTrue(ordered.error is UserMessageException)

        // Schon vorher erschöpft: gar nicht erst fragen
        val shuffled = spotify.picker().shuffled(playlists)
        assertTrue(shuffled.tracks.isEmpty())
        assertTrue(shuffled.error is UserMessageException)
        assertEquals(3, spotify.requests.size)
    }

    @Test
    fun withoutNetworkItDoesNotTryEveryPlaylist() = runBlocking {
        val ids = (1..30).map { "p$it" }
        val offline = Spotify(ids.associateWith { emptyList() }, failures = ids.associateWith { IOException("offline") })

        val ordered = offline.picker().inOrder(ids.map { playlist(it, 10) })
        assertTrue(ordered.tracks.isEmpty())
        assertTrue(ordered.error is IOException)
        assertEquals(2, offline.requests.size)

        offline.requests.clear()
        assertTrue(offline.picker().shuffled(ids.map { playlist(it, 10) }).error is IOException)
        assertEquals(3, offline.requests.size)
    }

    // ------------------------------------------------------------ Gemischt

    @Test
    fun hugeFolderIsShuffledWithFewRequests() = runBlocking {
        val contents = mapOf("riese" to songs("riese", 9_000), "klein" to songs("klein", 30))
        val spotify = Spotify(contents)
        val found = spotify.picker().shuffled(listOf(playlist("riese", 9_000), playlist("klein", 30)))

        assertEquals(MAX_FOLDER_TRACKS, found.tracks.size)
        assertEquals(MAX_FOLDER_TRACKS, found.tracks.distinctBy { it.uri }.size)
        assertEquals(MAX_SHUFFLE_PAGES, spotify.requests.size)
        assertEquals(MAX_SHUFFLE_PAGES, spotify.requests.distinct().size)
        assertEquals(3, spotify.mostAtOnce.get())
        assertTrue("Songs aus mehreren Seiten", found.tracks.map { it.id.substringAfter('-').toInt() / 100 }.distinct().size > 5)
    }

    @Test
    fun smallFolderIsShuffledCompletely() = runBlocking {
        val contents = mapOf("a" to songs("a", 30), "b" to songs("a", 5) + songs("b", 25))
        val playlists = listOf(playlist("a", 30), playlist("b", 30))
        val found = Spotify(contents).picker().shuffled(playlists)

        assertEquals((songs("a", 30) + songs("b", 25)).toSet(), found.tracks.toSet())
        assertEquals(55, found.tracks.size)
        assertTrue("Die Reihenfolge muss gemischt sein", found.tracks != songs("a", 30) + songs("b", 25))
    }

    @Test
    fun everyPageHasTheSameChance() = runBlocking {
        // 24 Seiten, davon werden 12 gezogen: jede also in etwa der Hälfte der Fälle
        val contents = mapOf("lang" to songs("lang", 2_000)) + (1..4).associate { "p$it" to songs("p$it", 20) }
        val playlists = contents.map { (id, songs) -> playlist(id, songs.size) }
        val runs = 600
        val drawn = HashMap<PlaylistPage, Int>()
        repeat(runs) { seed ->
            val spotify = Spotify(contents)
            spotify.picker(seed).shuffled(playlists)
            spotify.requests.forEach { drawn.merge(it, 1, Int::plus) }
        }
        assertEquals(24, drawn.size)
        drawn.forEach { (page, count) -> assertTrue("$page: $count von $runs", count in (runs * 0.4).toInt()..(runs * 0.6).toInt()) }
    }

    @Test
    fun wrongTrackCountsAreCorrected() = runBlocking {
        // Zu klein gemeldet: Die hinteren Seiten kommen trotzdem an die Reihe
        val tooSmall = Spotify(mapOf("a" to songs("a", 750)))
        tooSmall.picker().shuffled(listOf(playlist("a", 50)))
        assertEquals((0..700 step 100).toSet(), tooSmall.requests.map { it.offset }.toSet())

        // Zu groß gemeldet: Seiten hinter dem Ende werden gestrichen, sobald die wahre Länge bekannt ist
        val tooBig = Spotify(mapOf("a" to songs("a", 40)))
        val found = tooBig.picker().shuffled(listOf(playlist("a", 3_000)))
        assertEquals(songs("a", 40).toSet(), found.tracks.toSet())
        assertTrue("${tooBig.requests}", tooBig.requests.size <= MAX_SHUFFLE_REQUESTS)

        assertEquals("Unsinnige Angaben dürfen den Speicher nicht füllen", 100, pagesOf(listOf(playlist("a", Int.MAX_VALUE))).size)
        assertEquals(listOf(PlaylistPage("a", 0)), pagesOf(listOf(playlist("a", -5))))
    }

    @Test
    fun previewOfARestrictedPlaylistIsNotLoadedAgainAndAgain() = runBlocking {
        val spotify = Spotify(mapOf("fremd" to songs("fremd", 3_000), "a" to songs("a", 20)), previews = setOf("fremd"))
        val found = spotify.picker().shuffled(listOf(playlist("fremd", 3_000), playlist("a", 20)))

        assertEquals((songs("fremd", 50) + songs("a", 20)).toSet(), found.tracks.toSet())
        assertTrue("${spotify.requests}", spotify.requests.size <= 4)
    }

    @Test
    fun emptyPlaylistsDoNotHideTheOnlyFullOne() = runBlocking {
        val contents = (1..60).associate { "leer$it" to emptyList<Track>() } + ("voll" to songs("voll", 10))
        val playlists = contents.keys.map { playlist(it, 0) }
        repeat(20) { seed ->
            assertEquals(songs("voll", 10).toSet(), Spotify(contents).picker(seed).shuffled(playlists).tracks.toSet())
        }

        val nothing = Spotify(mapOf("leer" to emptyList())).picker()
        assertEquals(FolderTracks(emptyList()), nothing.shuffled(listOf(playlist("leer", 0))))
        assertEquals(FolderTracks(emptyList()), nothing.inOrder(listOf(playlist("leer", 0))))
        assertEquals(FolderTracks(emptyList()), nothing.shuffled(emptyList()))
    }

    @Test
    fun singleNetworkFailureDoesNotCostTheWholePlaylist() = runBlocking {
        val all = songs("a", 600)
        var failed = false
        val picker = FolderTrackPicker(Random(3), { false }) { _, offset ->
            if (!failed) {
                failed = true
                Result.failure(IOException("Aussetzer"))
            } else {
                Result.success(Page(all.drop(offset).take(100), total = 600, nextOffset = null))
            }
        }
        val found = picker.shuffled(listOf(playlist("a", 600)))
        assertEquals(MAX_FOLDER_TRACKS, found.tracks.size)
        assertEquals("Der Rest der Playlist ist da", 0, found.unavailablePlaylists)
    }
}
