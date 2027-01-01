package com.spotify.expressive.data.transfer

import com.spotify.expressive.domain.model.Page
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class WholePlaylistLoaderTest {
    private val library = TransferLibrary()
    private val loader = WholePlaylistLoader(library, pauseMs = 0L, retryMs = 0L)

    @Test
    fun `lädt alle Seiten in der Reihenfolge bei Spotify`() = runBlocking {
        val songs = (1..250).map { song(it) }
        library.contents["a"] = songs.toMutableList()
        assertEquals(WholePlaylist(songs, missingCount = 0), loader.playlist("a").getOrThrow())
        assertEquals(listOf(0, 100, 200), library.pageLoads)
        library.liked += songs.take(120)
        assertEquals(songs.take(120), loader.likedSongs().getOrThrow().tracks)
    }

    @Test
    fun `leere Playlists und lokale Dateien`() = runBlocking {
        library.contents["leer"] = ArrayList()
        assertEquals(WholePlaylist(emptyList(), 0), loader.playlist("leer").getOrThrow())
        library.contents["a"] = (1..150).map { song(it) }.toMutableList()
        library.localFileCount = 3
        val loaded = loader.playlist("a").getOrThrow()
        assertEquals(150, loaded.tracks.size)
        assertEquals(3, loaded.missingCount)
    }

    @Test
    fun `ein kurzer Aussetzer wird überbrückt, ein längerer gemeldet`() = runBlocking {
        library.contents["a"] = (1..150).map { song(it) }.toMutableList()
        var failures = 1
        library.onPage = { offset -> if (offset == 100 && failures-- > 0) IOException("kurz weg") else null }
        assertEquals(150, loader.playlist("a").getOrThrow().tracks.size)
        library.onPage = { offset -> if (offset == 100) IOException("weg") else null }
        assertTrue(loader.playlist("a").exceptionOrNull() is IOException)
    }

    /** Liefert nur vorbereitete Seiten. */
    private fun loaderFor(vararg pages: Page<Track>) = WholePlaylistLoader(
        object : LibraryRepository by TransferLibrary() {
            private val queue = ArrayDeque(pages.toList())
            override suspend fun playlistTracks(id: String, offset: Int, limit: Int, forceRefresh: Boolean) = Result.success(queue.removeFirst())
            override suspend fun likedTracks(offset: Int, limit: Int) = Result.success(queue.removeFirst())
        },
        pauseMs = 0L,
        retryMs = 0L,
    )

    @Test
    fun `eine unvollständige Liste ist ein Fehler`() = runBlocking {
        val songs = (1..50).map { song(it) }
        val message = currentAppStrings.playlistTransferTexts.incomplete
        // Ersatzseite ohne Fortsetzung, obwohl die Playlist größer ist
        assertEquals(message, loaderFor(Page(songs, total = 120, nextOffset = null)).playlist("a").exceptionOrNull()?.message)
        // Die erste Seite war schon eine Minute alt: Dazwischen kam ein Song hinzu, einer stünde doppelt da
        val stale = loaderFor(Page(songs, total = 80, nextOffset = 50), Page(songs.take(31), total = 81, nextOffset = null))
        assertEquals(message, stale.likedSongs().exceptionOrNull()?.message)
        // Dieselbe Seite immer wieder
        assertEquals(message, loaderFor(Page(songs, total = 120, nextOffset = 0)).playlist("a").exceptionOrNull()?.message)
    }

    @Test
    fun `ein Ersatz aus dem Zwischenspeicher zählt nicht`() = runBlocking {
        val reason = IOException("ohne Netz")
        val page = Page((1..5).map { song(it) }, total = 5, nextOffset = null, fallbackReason = reason)
        assertEquals(reason, loaderFor(page, page).likedSongs().exceptionOrNull())
    }

    @Test
    fun `frisch hinzugefügte Songs, die Spotify noch nicht mitzählt`() = runBlocking {
        val page = Page((1..6).map { song(it) }, total = 6, nextOffset = null, rawPageSize = 5)
        assertEquals(WholePlaylist(page.items, 0), loaderFor(page).playlist("a").getOrThrow())
    }
}
