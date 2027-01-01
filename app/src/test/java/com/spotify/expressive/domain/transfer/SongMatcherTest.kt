package com.spotify.expressive.domain.transfer

import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongMatcherTest {
    private fun track(title: String, artist: String, album: String = "Album", ms: Long = 200_000L, id: String = "$title/$artist/$album") =
        Track(id, "spotify:track:$id", title, artist.split(" + "), album, null, null, ms)

    private fun request(line: String, ms: Long? = null, album: String = "") =
        parseSongList(line).songs.single().copy(durationMs = ms, album = album)

    private fun quality(line: String, title: String, artist: String, album: String = "Album", ms: Long? = null, foundMs: Long = 200_000L) =
        rankTracks(request(line, ms), listOf(track(title, artist, album, foundMs))).single().quality

    private fun assertQuality(expected: MatchQuality, vararg cases: Triple<String, String, String>) =
        cases.forEach { (line, title, artist) -> assertEquals("$line → $title / $artist", expected, quality(line, title, artist)) }

    @Test
    fun `schreibweisen machen keinen Unterschied`() = assertQuality(
        MatchQuality.SURE,
        Triple("queen - bohemian rhapsody", "Bohemian Rhapsody", "Queen"),
        Triple("Beyonce - Halo", "Halo", "Beyoncé"),
        Triple("Die Aerzte - Maenner sind Schweine", "Männer sind Schweine", "Die Ärzte"),
        Triple("Beatles - Let it be", "Let It Be", "The Beatles"),
        Triple("Simon and Garfunkel - The Boxer", "The Boxer", "Simon & Garfunkel"),
        Triple("ACDC - Thunderstruck", "Thunderstruck", "AC/DC"),
        Triple("Pink - So What", "So What", "P!nk"),
        Triple("Guns N Roses - Dont Cry", "Don’t Cry", "Guns N' Roses"),
        Triple("Sigur Ros - Hoppipolla", "Hoppípolla", "Sigur Rós"),
        Triple("東京ノイズ - 夜", "夜", "東京ノイズ"),
        Triple("Queen - Bohemian Rhapsodie", "Bohemian Rhapsody", "Queen").let { Triple("Queen - Bohemian Rapsody", it.second, it.third) },
    )

    @Test
    fun `gäste, Remaster und belanglose Zusätze`() = assertQuality(
        MatchQuality.SURE,
        Triple("Eminem - Stan", "Stan (feat. Dido)", "Eminem + Dido"),
        Triple("Eminem feat. Dido - Stan", "Stan", "Eminem + Dido"),
        Triple("Eminem ft. Dido - Stan (Official Video)", "Stan (feat. Dido)", "Eminem"),
        Triple("Queen - Bohemian Rhapsody", "Bohemian Rhapsody - Remastered 2011", "Queen"),
        Triple("Queen - Bohemian Rhapsody (Remastered 2011)", "Bohemian Rhapsody", "Queen"),
        Triple("Queen - Bohemian Rhapsody", "Bohemian Rhapsody - 2011 Remaster", "Queen"),
        Triple("ABBA - Dancing Queen", "Dancing Queen - Radio Edit", "ABBA"),
        Triple("ABBA - Dancing Queen", "Dancing Queen (Album Version)", "ABBA"),
        Triple("Céline Dion - My Heart Will Go On", "My Heart Will Go On - Love Theme from \"Titanic\"", "Céline Dion").let {
            Triple(it.first, "My Heart Will Go On - From \"Titanic\"", it.third)
        },
    )

    @Test
    fun `beide Reihenfolgen`() = assertQuality(
        MatchQuality.SURE,
        Triple("Bohemian Rhapsody - Queen", "Bohemian Rhapsody", "Queen"),
        Triple("Waterloo by ABBA", "Waterloo", "ABBA"),
        Triple("Waterloo von ABBA", "Waterloo", "ABBA"),
        Triple("Boléro von Herbert von Karajan", "Boléro", "Herbert von Karajan"),
    )

    @Test
    fun `andere Fassungen sind nie ungefragt sicher`() {
        assertQuality(
            MatchQuality.UNSURE,
            Triple("Queen - Bohemian Rhapsody", "Bohemian Rhapsody - Live Aid", "Queen"),
            Triple("Queen - Bohemian Rhapsody", "Bohemian Rhapsody - Live at Wembley / 2011 Remastered Version", "Queen"),
            Triple("Queen - Bohemian Rhapsody", "Bohemian Rhapsody (Karaoke Version)", "Queen"),
            Triple("Daft Punk - One More Time", "One More Time - Short Remix", "Daft Punk"),
            Triple("Daft Punk - One More Time", "One More Time (Slowed + Reverb)", "Daft Punk"),
            Triple("Nirvana - Lithium", "Lithium - Acoustic", "Nirvana"),
            Triple("Taylor Swift - Love Story", "Love Story (Taylor’s Version)", "Taylor Swift"),
            Triple("Queen - Bohemian Rhapsody", "Bohemian Rhapsody - Instrumental", "Queen"),
            Triple("Queen - Bohemian Rhapsody (Live)", "Bohemian Rhapsody", "Queen"),
            Triple("Coldplay - Yellow", "Yellow - Recorded at Spotify Studios NYC", "Coldplay"),
            Triple("The Kinks - Lola", "Lola (BBC Session)", "The Kinks"),
            Triple("Metallica - One", "One - Commentary", "Metallica"),
        )
        assertEquals(MatchQuality.UNSURE, quality("Queen - Innuendo", "Innuendo", "Queen", album = "Live at Wembley"))
        assertEquals(MatchQuality.UNSURE, quality("Queen - Innuendo", "Innuendo", "Queen", album = "Innuendo (Live)"))
        assertEquals(MatchQuality.SURE, quality("Queen - Innuendo", "Innuendo", "Queen", album = "How We Live"))
        assertTrue(quality("Queen - Innuendo", "Innuendo", "Queen Karaoke Band", album = "Karaoke Hits") != MatchQuality.SURE)
        assertTrue(quality("Queen - Innuendo", "Innuendo", "Ein Coverduo") != MatchQuality.SURE)
    }

    @Test
    fun `verlangte Fassungen sind sicher`() = assertQuality(
        MatchQuality.SURE,
        Triple("Queen - Bohemian Rhapsody (Live)", "Bohemian Rhapsody - Live", "Queen"),
        Triple("Daft Punk - One More Time (Short Remix)", "One More Time - Short Remix", "Daft Punk"),
        Triple("Oasis - Live Forever", "Live Forever", "Oasis"),
        Triple("Paul McCartney - Live and Let Die", "Live And Let Die", "Paul McCartney"),
    )

    @Test
    fun `die Länge entlarvt andere Fassungen`() {
        assertEquals(MatchQuality.SURE, quality("Queen - Innuendo", "Innuendo", "Queen", ms = 391_000L, foundMs = 393_000L))
        assertEquals(MatchQuality.UNSURE, quality("Queen - Innuendo", "Innuendo", "Queen", ms = 391_000L, foundMs = 210_000L))
    }

    @Test
    fun `gleicher Titel von anderen ist höchstens unsicher, ganz andere Songs passen nicht`() {
        assertEquals(MatchQuality.UNSURE, quality("Jeff Buckley - Hallelujah", "Hallelujah", "Leonard Cohen"))
        assertQuality(
            MatchQuality.NONE,
            Triple("Queen - Innuendo", "Waterloo", "ABBA"),
            Triple("Nena - Leuchtturm", "Lighthouse", "Jemand"),
        )
        assertTrue(quality("Metallica - Nothing Else Matters Part I", "Nothing Else Matters Part II", "Metallica") != MatchQuality.SURE)
        assertTrue(quality("Kraftwerk - ???", "!!!", "Kraftwerk") != MatchQuality.SURE)
    }

    @Test
    fun `nur der Titel genügt nicht für sicher`() {
        assertEquals(MatchQuality.UNSURE, quality("Waterloo", "Waterloo", "ABBA"))
    }

    @Test
    fun `die Studiofassung steht vor Live und Karaoke`() {
        val found = rankTracks(
            request("Queen - Bohemian Rhapsody"),
            listOf(
                track("Bohemian Rhapsody (Karaoke Version)", "Karaoke Stars"),
                track("Bohemian Rhapsody - Live Aid", "Queen"),
                track("Bohemian Rhapsody - Remastered 2011", "Queen"),
            ),
        )
        assertEquals("Bohemian Rhapsody - Remastered 2011", found.first().track.name)
        assertEquals("Bohemian Rhapsody - Live Aid", found[1].track.name)
        // Bei Gleichstand zählt Spotifys Reihenfolge
        val same = rankTracks(request("Queen - Innuendo"), listOf(track("Innuendo", "Queen", "Erstes"), track("Innuendo", "Queen", "Zweites")))
        assertEquals("Erstes", same.first().track.albumName)
    }

    @Test
    fun `eine ISRC ist eindeutig, außer es passt gar nichts`() {
        val request = request("ABBA - Waterloo").copy(isrc = "SEAYD7401010")
        assertEquals(MatchQuality.SURE, rankTracks(request, listOf(track("Waterloo - Live", "ABBA")), isSameRecording = true).single().quality)
        assertEquals(MatchQuality.UNSURE, rankTracks(request, listOf(track("Innuendo", "Queen")), isSameRecording = true).single().quality)
    }

    @Test
    fun `suchanfragen ohne Sonderzeichen und unter der Längengrenze`() {
        assertEquals("track:\"bohemian rhapsody\" artist:\"queen\"", fieldQuery(SongReading("Bohemian Rhapsody (Remastered 2011)", "Queen")))
        assertEquals("track:\"stan\" artist:\"eminem\"", fieldQuery(SongReading("Stan (feat. Dido)", "Eminem, Dido")))
        assertEquals("queen say yes not no", freeQuery(SongReading("Say \"Yes\" NOT: No*", "Queen")))
        assertNull(fieldQuery(SongReading("Waterloo", "")))
        val long = SongReading("Sehr langer Titel ".repeat(40), "Sehr langer Künstler ".repeat(40))
        assertTrue(fieldQuery(long)!!.length <= 250)
        assertTrue(freeQuery(long).length <= 250)
    }
}
