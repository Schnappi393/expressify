package com.spotify.expressive.domain.transfer

import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistExportTest {
    private fun id(number: Int) = "0exampleTrackId" + number.toString().padStart(7, '0')

    private fun track(number: Int, name: String, vararg artists: String, type: String = "track", album: String = "Album", explicit: Boolean = false) =
        Track(
            id = id(number),
            uri = "spotify:$type:${id(number)}",
            name = name,
            artists = artists.toList(),
            albumName = album,
            albumUri = null,
            imageUrl = null,
            durationMs = 180_000L + number,
            explicit = explicit,
            addedAt = "2024-05-06T07:08:09Z",
            releaseYear = "1999",
        )

    private val difficult = listOf(
        track(1, "Glühwürmchen", "Ällä & die Überflieger"),
        track(2, "Say \"Yes\", Please", "Tyler, The Creator", "Kali Uchis", album = "Zeile\nUmbruch"),
        track(3, "=SUM(A1:A9)", "-M-", "@home"),
        track(4, "'Til Dawn", "'N Sync"),
        track(5, "東京の夜", "東京ノイズ"),
        track(6, "Folge 12: Anfang – Ende", "Ein Podcast", type = "episode"),
        track(7, "", ""),
        track(8, "+", "Ed; Sheeran\tTab"),
        track(9, "Titel", "Artist", album = "Album", explicit = true),
        track(10, "; , \t", "Trennzeichen"),
    )

    @Test
    fun `die Tabelle hat die üblichen Spalten`() {
        val bytes = exportBytes(listOf(track(1, "Stan, der Song", "Eminem", "Dido", explicit = true)), ExportFormat.CSV)
        assertEquals(listOf(0xEF, 0xBB, 0xBF), bytes.take(3).map { it.toInt() and 0xFF })
        assertEquals(
            "Track URI,Track Name,Artist Name(s),Album Name,Release Year,Track Duration (ms),Explicit,Added At\r\n" +
                "spotify:track:${id(1)},\"Stan, der Song\",\"Eminem, Dido\",Album,1999,180001,true,2024-05-06T07:08:09Z\r\n",
            bytes.drop(3).toByteArray().decodeToString(),
        )
    }

    @Test
    fun `eine exportierte Tabelle ergibt dieselben Songs in derselben Reihenfolge ohne Suche`() {
        val tracks = difficult + (11..400).map { track(it, "Titel $it", "Künstler ${it % 7}") }
        val list = parseSongList(decodeText(exportBytes(tracks, ExportFormat.CSV))!!)
        assertEquals(tracks.map { it.uri }, list.songs.map { it.uri })
        assertEquals(0, list.searchCount)
        assertTrue(list.unreadable.isEmpty())
        assertEquals(tracks.map { it.uri }, list.songs.map { it.knownTrack()!!.uri })
        assertEquals("=SUM(A1:A9)", list.songs[2].knownTrack()!!.name)
        assertEquals(listOf("Tyler, The Creator, Kali Uchis"), list.songs[1].knownTrack()!!.artists)
        assertEquals(tracks.map { it.durationMs }, list.songs.map { it.durationMs })
    }

    @Test
    fun `auch aus einer Tabellenkalkulation mit Semikolon zurück`() {
        val text = exportCsv(difficult.filterNot { ';' in it.name || ';' in it.artistLine })
        val rows = parseCsv(text, ',')
        val resaved = rows.joinToString("\n") { row -> row.cells.joinToString(";") { "\"${it.replace("\"", "\"\"")}\"" } }
        assertEquals(rows.drop(1).map { it.cells.first() }, parseSongList(resaved).songs.map { it.uri })
    }

    @Test
    fun `textzeilen lassen sich wieder lesen`() {
        val tracks = listOf(track(1, "Waterloo", "ABBA"), track(2, "Stan", "Eminem", "Dido"), track(3, "Zeile\numbruch", "X"))
        val text = exportText(tracks)
        assertEquals(listOf("ABBA - Waterloo", "Eminem, Dido - Stan", "X - Zeile umbruch"), text.trim().lines())
        assertEquals(listOf("ABBA", "Eminem, Dido", "X"), parseSongList(text).songs.map { it.readings.first().artist })
    }

    @Test
    fun `dateinamen ohne verbotene Zeichen`() {
        assertEquals("Sommer _ Sonne_ 50%.csv", exportFileName("Sommer / Sonne: 50%", ExportFormat.CSV))
        assertEquals("Playlist.txt", exportFileName(" ... ", ExportFormat.TEXT))
        assertEquals("Playlist.csv", exportFileName("", ExportFormat.CSV))
        assertTrue(exportFileName("😀".repeat(200), ExportFormat.CSV).length <= 84)
    }

    @Test
    fun `playlist-Name aus dem Dateinamen`() {
        assertEquals("Sommerhits 2024", playlistNameFrom("Sommerhits 2024.csv"))
        assertEquals("meine liste", playlistNameFrom("meine_liste.txt"))
        assertNull(playlistNameFrom(".csv"))
        assertTrue(playlistNameFrom("x".repeat(300))!!.length <= MAX_PLAYLIST_NAME_LENGTH)
    }
}
