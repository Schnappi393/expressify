package com.spotify.expressive.data.transfer

import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class PlaylistFillerTest {
    private val library = TransferLibrary()
    private val filler = PlaylistFiller(library, pauseMs = 0L, settleMs = 0L)
    private val playlist = Playlist("p", "spotify:playlist:p", "Neu", null, null, null, 0)
    private val inPlaylist: List<Track> get() = library.contents.getValue("p")

    init {
        library.contents["p"] = ArrayList()
    }

    private fun songs(count: Int) = (1..count).map { song(it) }
    private fun start(songs: List<Track>) = PlaylistFill(playlist, songs)

    @Test
    fun `alle Songs in der richtigen Reihenfolge`() = runBlocking {
        val progress = ArrayList<Int>()
        val result = filler.fill(start(songs(200))) { progress += it.addedCount }
        assertNull(result.error)
        assertEquals(songs(200), inPlaylist)
        assertEquals(listOf(90, 90, 20), library.batches.map { it.size })
        assertEquals(listOf(90, 180, 200), progress)
        assertEquals(200, result.fill.addedCount)
    }

    @Test
    fun `einzelne ungültige Adressen halten den Rest nicht auf`() = runBlocking {
        val bad = setOf(37, 38, 150).map { song(it) }
        library.onAdd = { songs -> httpError(400).takeIf { songs.any { it in bad } } }
        val result = filler.fill(start(songs(200)))
        assertNull(result.error)
        assertEquals(songs(200) - bad.toSet(), inPlaylist)
        assertEquals(bad, result.fill.rejected)
        assertEquals(197, result.fill.addedCount)
        assertTrue("${library.batches.size} Anfragen", library.batches.size < 45)
    }

    @Test
    fun `lauter ungültige Adressen enden ehrlich und ein neuer Versuch macht weiter`() = runBlocking {
        library.onAdd = { httpError(400) }
        val first = filler.fill(start(songs(100)))
        assertNotNull(first.error)
        assertTrue(library.batches.size <= 60)
        assertTrue(first.fill.rejected.isNotEmpty())
        var result = first
        repeat(5) { if (result.error != null) result = filler.fill(result.fill) }
        assertNull(result.error)
        assertEquals(songs(100), result.fill.rejected)
        assertTrue(inPlaylist.isEmpty())
    }

    @Test
    fun `nach einer verlorenen Antwort wird nichts doppelt hinzugefügt`() = runBlocking {
        var failures = 1
        library.onAdd = { songs ->
            if (library.batches.size == 2 && failures-- > 0) {
                inPlaylist as MutableList += songs
                IOException("Antwort verloren")
            } else {
                null
            }
        }
        val first = filler.fill(start(songs(200)))
        assertTrue(first.error is IOException)
        assertEquals(90, first.fill.unconfirmedCount)
        val second = filler.fill(first.fill)
        assertNull(second.error)
        assertEquals(songs(200), inPlaylist)
        assertEquals(200, second.fill.addedCount)
    }

    @Test
    fun `kam das Bündel nicht an, folgt es beim nächsten Versuch`() = runBlocking {
        var failures = 1
        library.onAdd = { if (library.batches.size == 2 && failures-- > 0) httpError(503) else null }
        val first = filler.fill(start(songs(200)))
        assertEquals(90, first.fill.unconfirmedCount)
        assertNull(filler.fill(first.fill).error)
        assertEquals(songs(200), inPlaylist)
    }

    @Test
    fun `inzwischen selbst geändert zählt, was wirklich drinsteht`() = runBlocking {
        var failures = 1
        library.onAdd = { songs ->
            if (failures-- > 0) {
                // Nur ein Teil kam an, und einer davon unter einer anderen Adresse
                inPlaylist as MutableList += songs.take(10).map { if (it == song(3)) it.copy(uri = "spotify:track:ersatz") else it }
                IOException("weg")
            } else {
                null
            }
        }
        val first = filler.fill(start(songs(40)))
        val second = filler.fill(first.fill)
        assertNull(second.error)
        assertEquals(songs(40).map { it.name }, inPlaylist.map { it.name })
    }

    @Test
    fun `eine klare Ablehnung hinterlässt nichts Ungewisses`() = runBlocking {
        library.onAdd = { if (library.batches.size == 2) httpError(429) else null }
        val first = filler.fill(start(songs(200)))
        assertEquals(0, first.fill.unconfirmedCount)
        assertEquals(songs(200).drop(90), first.fill.pending)
        assertNull(filler.fill(first.fill).error)
        assertEquals(songs(200), inPlaylist)
    }

    @Test
    fun `scheitert schon das Nachsehen, bleibt der Stand erhalten`() = runBlocking {
        library.onPage = { IOException("weg") }
        val fill = start(songs(10)).copy(unconfirmedCount = 10)
        val result = filler.fill(fill)
        assertEquals(fill, result.fill)
        assertNotNull(result.error)
        assertTrue(library.batches.isEmpty())
    }
}
