package com.spotify.expressive.domain.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongListTest {
    private val rick = "4uLU6hMCjMI75M1A2tKUQC"
    private val queen = "7tFiyTwD0nx5a1eklYtX2J"

    private fun songs(text: String) = parseSongList(text).songs

    /** „Künstler|Titel“ der wahrscheinlichsten Deutung. */
    private fun first(text: String) = songs(text).map { song -> song.readings.firstOrNull()?.let { "${it.artist}|${it.title}" } }

    private fun assertFirst(text: String, vararg expected: String) = assertEquals(text, expected.toList(), first(text))

    // ------------------------------------------------ Tabellen mit Kopfzeile

    @Test
    fun `exportify in der klassischen Form`() {
        val song = songs(
            """
            "Track URI","Track Name","Artist URI(s)","Artist Name(s)","Album URI","Album Name","Album Artist URI(s)","Album Artist Name(s)","Album Release Date","Album Image URL","Disc Number","Track Number","Track Duration (ms)","Track Preview URL","Explicit","Popularity","ISRC","Added By","Added At"
            "spotify:track:$rick","Tyler, the Song","spotify:artist:1, spotify:artist:2","Tyler\, The Creator, Kali Uchis","spotify:album:6XhjNHCyCDyyGJRM5mg40G","Album","spotify:artist:9","Various Artists","2017","https://i.scdn.co/image/x","1","3","213573","","false","77","GBARL9300135","spotify:user:x","2024-01-02T03:04:05Z"
            """.trimIndent(),
        ).single()
        assertEquals(SongReading("Tyler, the Song", "Tyler, The Creator, Kali Uchis"), song.readings.single())
        assertEquals("spotify:track:$rick", song.uri)
        assertEquals("GBARL9300135", song.isrc)
        assertEquals("Album", song.album)
        assertEquals(213_573L, song.durationMs)
    }

    @Test
    fun `exportify in der neuen Form ohne Anführungszeichen`() {
        val song = songs(
            "\uFEFFTrack URI,ISRC,Track Name,Album Name,Artist Name(s),Release Date,Duration (ms),Popularity,Explicit,Added By,Added At,Genres,Record Label\n" +
                "spotify:track:$queen,GBUM71029604,Bohemian Rhapsody - Remastered 2011,A Night At The Opera,Queen;Gast,1975-11-21,354320,80,false,me,2024-01-01T00:00:00Z,rock,EMI\n",
        ).single()
        assertEquals("spotify:track:$queen", song.uri)
        assertEquals(SongReading("Bohemian Rhapsody - Remastered 2011", "Queen;Gast"), song.readings.single())
        assertEquals(354_320L, song.durationMs)
    }

    @Test
    fun `spaltennamen in sechs Sprachen`() {
        val headers = listOf(
            "Track-URI,Track-Name,Künstler-URI(s),Künstlername(n),Album-Name,Track-Dauer (ms)",
            "URI de la canción,Nombre de la canción,URI(s) del artista,Nombre(s) del artista,Nombre del álbum,Duración de la canción (ms)",
            "URI du titre,Nom du titre,URI(s) de l'artiste,Nom(s) de l'artiste,Nom de l'album,Durée du titre (ms)",
            "URI della traccia,Nome della traccia,URI dell'artista,Nome dell'artista,Nome dell'album,Durata della traccia (ms)",
            "URI da faixa,Nome da faixa,URI(s) do artista,Nome(s) do artista,Nome do álbum,Duração da faixa (ms)",
        )
        headers.forEach { header ->
            val song = songs("$header\nspotify:track:$queen,Innuendo,spotify:artist:1,Queen,Innuendo LP,391000").single()
            assertEquals(header, listOf(SongReading("Innuendo", "Queen")), song.readings)
            assertEquals(header, "spotify:track:$queen", song.uri)
            assertEquals(header, "Innuendo LP", song.album)
            assertEquals(header, 391_000L, song.durationMs)
        }
        listOf("Titel;Interpret", "Titre;Artiste", "Título;Artista", "Canción;Artista", "Música;Artista", "Titolo;Artista", "Song;Artist", "Lied;Künstler")
            .forEach { assertFirst("$it\nInnuendo;Queen\nWaterloo;ABBA", "Queen|Innuendo", "ABBA|Waterloo") }
    }

    @Test
    fun `soundiiz von Spotify und von einem anderen Dienst`() {
        val header = "title,artist,album,isrc,platform,trackId,duration,addedDate,addedBy,url\n"
        val spotify = songs("${header}Waterloo,ABBA,Waterloo,SEAYD7401010,spotify,$rick,157s,,,https://open.spotify.com/track/$rick").single()
        assertEquals("spotify:track:$rick", spotify.uri)
        assertEquals(157_000L, spotify.durationMs)
        val deezer = songs("${header}Waterloo,ABBA,Waterloo,SEAYD7401010,deezer,3135556,157s,,,https://www.deezer.com/track/3135556").single()
        assertNull(deezer.uri)
        assertEquals("SEAYD7401010", deezer.isrc)
        assertEquals("ABBA - Waterloo", deezer.text)
    }

    @Test
    fun `tuneMyMusic mit und ohne Spotify-ID`() {
        val withId = songs("Track name,Artist name,Album,Playlist name,Type,ISRC,Spotify - id\nWaterloo,ABBA,Waterloo,Party,Playlist,SEAYD7401010,$rick").single()
        assertEquals("spotify:track:$rick", withId.uri)
        val without = songs("Track name,Artist name,Album,Playlist name,Type,ISRC,Apple - id\nWaterloo,ABBA,Waterloo,Party,Playlist,SEAYD7401010,1422648513").single()
        assertNull(without.uri)
        assertEquals("SEAYD7401010", without.isrc)
    }

    @Test
    fun `apple Music aus der deutschen und englischen App`() {
        val german = "Name\tInterpret\tKomponist\tAlbum\tWerk\tDauer\tJahr\rWaterloo\tABBA\tBenny\tWaterloo\t\t165\t1974\r99 Luftballons\tNena\t\tNena\t\t231\t1983\r"
        assertFirst(german, "ABBA|Waterloo", "Nena|99 Luftballons")
        assertEquals(listOf(165_000L, 231_000L), songs(german).map { it.durationMs })
        assertFirst("Name\tArtist\tComposer\tAlbum\tTime\r\nWaterloo\tABBA\t\tWaterloo\t165", "ABBA|Waterloo")
    }

    @Test
    fun `shazam schreibt eine Überschrift vor die Kopfzeile`() {
        val list = parseSongList(
            "Shazam Library\nIndex,TagTime,Title,Artist,URL,TrackKey\n1,2023-04-23,\"Blinding Lights\",\"The Weeknd\",https://www.shazam.com/track/499151029,499151029\n",
        )
        assertEquals(listOf(SongReading("Blinding Lights", "The Weeknd")), list.songs.single().readings)
        assertNull(list.songs.single().uri)
        assertTrue(list.unreadable.isEmpty())
    }

    @Test
    fun `excel-Tabelle mit Trennzeichen-Angabe`() {
        assertFirst("sep=;\r\nKünstler;Titel\r\nDie Ärzte;Westerland\r\n", "Die Ärzte|Westerland")
        assertFirst("sep=;\r\nWesterland;Die Ärzte\r\n", "Die Ärzte|Westerland")
    }

    @Test
    fun `mehrere Spalten mit Künstlern und fehlende Angaben`() {
        assertFirst("Title,Artist Name 1,Artist Name 2\nStan,Eminem,Dido\nYesterday,The Beatles,", "Eminem, Dido|Stan", "The Beatles|Yesterday")
        val list = parseSongList("Titel,Künstler\nWaterloo,ABBA\n,ABBA\nYesterday,")
        assertEquals(listOf(2, 4), list.songs.map { it.line })
        assertEquals(listOf(3), list.unreadable.map { it.line })
    }

    @Test
    fun `entschärfte Formeln kommen ohne Hochkomma zurück`() {
        assertFirst("Track Name,Artist Name(s)\n'+1,Martin Solveig\n'@home,'-M-\n'Til Dawn,Here", "Martin Solveig|+1", "-M-|@home", "Here|'Til Dawn")
    }

    // ------------------------------------------------ Tabellen ohne Kopfzeile

    @Test
    fun `ohne Kopfzeile verrät der Inhalt die Spalten`() {
        val list = songs("spotify:track:$rick,Never Gonna Give You Up,Rick Astley,3:33\nspotify:track:$queen,Innuendo,Queen,6:31")
        assertEquals(listOf("spotify:track:$rick", "spotify:track:$queen"), list.map { it.uri })
        assertEquals(listOf(213_000L, 391_000L), list.map { it.durationMs })
        assertEquals(SongReading("Innuendo", "Queen"), list[1].readings.first())
    }

    @Test
    fun `ohne Kopfzeile bleibt die umgekehrte Reihenfolge möglich`() {
        val list = songs("Queen;Innuendo\nQueen;Bohemian Rhapsody\nABBA;Waterloo\nABBA;Fernando")
        assertEquals(listOf(SongReading("Innuendo", "Queen"), SongReading("Queen", "Innuendo")), list.first().readings)
        assertEquals("ABBA|Fernando", first("Queen;Innuendo\nQueen;Bohemian Rhapsody\nABBA;Waterloo\nABBA;Fernando").last())
    }

    // ------------------------------------------------ Text

    @Test
    fun `künstler und Titel mit allen Strichen`() {
        listOf("-", "–", "—", "--", "−").forEach { dash ->
            val song = songs("Queen $dash Bohemian Rhapsody").single()
            assertEquals(dash, listOf(SongReading("Bohemian Rhapsody", "Queen"), SongReading("Queen", "Bohemian Rhapsody")), song.readings)
        }
        assertFirst("Queen–Innuendo\nABBA—Waterloo\nNena- 99 Luftballons", "Queen|Innuendo", "ABBA|Waterloo", "Nena|99 Luftballons")
    }

    @Test
    fun `titel von Künstler auf Deutsch und Englisch`() {
        assertFirst("Waterloo von ABBA\nInnuendo by Queen", "ABBA|Waterloo", "Queen|Innuendo")
        assertEquals(
            listOf(SongReading("Boléro von Herbert", "Karajan"), SongReading("Boléro", "Herbert von Karajan"), SongReading("Boléro von Herbert von Karajan", "")),
            songs("Boléro von Herbert von Karajan\nA by B").first().readings,
        )
        // Der ganze Titel bleibt möglich
        assertTrue(SongReading("Stand by Me", "") in songs("Stand by Me\nWaterloo by ABBA").first().readings)
    }

    @Test
    fun `bindestriche in Namen trennen nicht`() {
        assertFirst("JAY-Z - 99 Problems\nA-ha - Take On Me\nBlink-182 - I Miss You", "JAY-Z|99 Problems", "A-ha|Take On Me", "Blink-182|I Miss You")
    }

    @Test
    fun `nummerierungen und Aufzählungszeichen`() {
        val expected = arrayOf("Queen|Innuendo", "ABBA|Waterloo", "Nena|99 Luftballons")
        listOf("1. |2. |3. ", "1) |2) |3) ", "01 - |02 - |03 - ", "1 |2 |3 ", "#1 |#2 |#3 ", "(1) |(2) |(3) ", "• |• |• ", "- |- |- ", "1.|2.|3.", "[ ] |[x] |[ ] ")
            .forEach { style ->
                val (a, b, c) = style.split('|')
                assertFirst("${a}Queen - Innuendo\n${b}ABBA - Waterloo\n${c}Nena - 99 Luftballons", *expected)
            }
    }

    @Test
    fun `zahlen im Namen sind keine Nummerierung`() {
        assertFirst("50 Cent - In Da Club\n2Pac - Changes\n3 Doors Down - Kryptonite", "50 Cent|In Da Club", "2Pac|Changes", "3 Doors Down|Kryptonite")
        assertFirst("1999 - Prince\nABBA - Waterloo", "1999|Prince", "ABBA|Waterloo")
        assertFirst("1. 99 Problems - JAY-Z\n2. 1979 - The Smashing Pumpkins\n3. 7 Years - Lukas Graham", "99 Problems|JAY-Z", "1979|The Smashing Pumpkins", "7 Years|Lukas Graham")
    }

    @Test
    fun `zeiten gehören nicht zum Titel`() {
        val list = songs("Queen - Innuendo (6:31)\nABBA - Waterloo 2:48\n0:00 Nena - 99 Luftballons\n[3:52] Falco - Jeanny")
        assertEquals(listOf("Innuendo", "Waterloo", "99 Luftballons", "Jeanny"), list.map { it.readings.first().title })
        assertEquals(listOf(391_000L, 168_000L, null, null), list.map { it.durationMs })
        assertFirst("JAY-Z - 4:44", "JAY-Z|4:44")
    }

    @Test
    fun `spotify-Links und Adressen`() {
        val list = parseSongList(
            """
            https://open.spotify.com/track/$rick?si=abc123
            spotify:track:$queen
            Queen - Innuendo https://open.spotify.com/intl-de/track/$queen
            https://open.spotify.com/album/6XhjNHCyCDyyGJRM5mg40G
            """.trimIndent(),
        )
        assertEquals(listOf("spotify:track:$rick", "spotify:track:$queen", "spotify:track:$queen"), list.songs.map { it.uri })
        assertEquals(listOf(4), list.unreadable.map { it.line })
        assertEquals(0, list.searchCount)
        // So kopiert Spotify am Computer mehrere markierte Songs
        assertEquals(2, songs("https://open.spotify.com/track/$rick\nhttps://open.spotify.com/track/$queen").size)
    }

    @Test
    fun `überschriften und Leerzeilen sind keine Songs`() {
        val list = parseSongList("# Sommer 2024\n\nSeite A:\nQueen - Innuendo\n\n[Seite B]\n=== Zugabe ===\nABBA - Waterloo\n----\n")
        assertEquals(listOf(4, 8), list.songs.map { it.line })
        assertTrue(list.unreadable.toString(), list.unreadable.isEmpty())
    }

    @Test
    fun `unklare Zeilen zwischen Songs werden gemeldet`() {
        val list = parseSongList("Queen - Innuendo\nmeine Lieblinge\nABBA - Waterloo\nNena - Leuchtturm")
        assertEquals(3, list.songs.size)
        assertEquals(listOf(UnreadableLine(2, "meine Lieblinge")), list.unreadable)
    }

    @Test
    fun `reine Titellisten`() {
        val list = songs("Bohemian Rhapsody\nWaterloo\nLeuchtturm")
        assertEquals(listOf("Bohemian Rhapsody", "Waterloo", "Leuchtturm"), list.map { it.readings.single().title })
        assertEquals(listOf("Waterloo"), songs("Waterloo").map { it.readings.single().title })
    }

    @Test
    fun `kommas in gewöhnlichen Listen machen noch keine Tabelle`() {
        assertFirst("Eminem, Dido - Stan\nEarth, Wind & Fire - September\nCrosby, Stills - Helpless", "Eminem, Dido|Stan", "Earth, Wind & Fire|September", "Crosby, Stills|Helpless")
    }

    @Test
    fun `nichts und Unsinn`() {
        listOf("", "   \n\n\t", "----\n****", "https://example.com/seite").forEach { assertTrue(it, songs(it).isEmpty()) }
    }

    @Test
    fun `sehr große und bösartige Eingaben bleiben schnell`() {
        val started = System.nanoTime()
        assertEquals(20_000, songs((1..20_000).joinToString("\n") { "$it. Künstler $it - Titel Nummer $it (3:45)" }).size)
        assertEquals(20_000, songs("Title,Artist\n" + (1..20_000).joinToString("\n") { "\"Titel, Nummer $it\",Künstler $it" }).size)
        parseSongList("\"".repeat(200_000))
        parseSongList("a - ".repeat(100_000))
        parseSongList("(".repeat(200_000))
        parseSongList(" by ".repeat(50_000))
        parseSongList((1..2_000).joinToString("\n") { "\"offen $it" })
        parseSongList("=".repeat(200_000) + "x")
        parseSongList("a" + " ".repeat(200_000) + "b,c")
        parseSongList("Titel,Künstler\n" + "x (feat. ".repeat(30_000) + "," + " - ".repeat(30_000))
        parseSongList("1:".repeat(100_000))
        parseSongList("https://open.spotify.com/track/".repeat(20_000))
        val seconds = (System.nanoTime() - started) / 1e9
        assertTrue("$seconds s", seconds < 20)
    }

    @Test
    fun `die Ausgabe einer leeren Playlist ergibt keinen Song`() {
        assertEquals(SongList(), parseSongList(exportCsv(emptyList())))
    }
}
