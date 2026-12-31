package com.spotify.expressive.data.lyrics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMatchTest {

    private fun matches(title: String, artist: String, foundTitle: String, vararg foundArtists: String) =
        LyricsMatch.matches(title, artist, foundTitle, foundArtists.toList())

    @Test
    fun acceptsSameSongInDifferentSpelling() {
        assertTrue(matches("Blinding Lights", "The Weeknd", "Blinding Lights", "The Weeknd"))
        assertTrue(matches("Déjà Vu", "Beyoncé", "Deja Vu (feat. Jay-Z)", "Beyonce", "JAY-Z"))
        assertTrue(matches("Don't Stop Me Now", "Queen", "Don’t Stop Me Now - Remastered 2011", "Queen"))
        assertTrue(matches("Under Pressure", "Queen", "Under Pressure", "Queen & David Bowie"))
        assertTrue(matches("夜曲", "周杰伦", "夜曲", "周杰伦"))
    }

    @Test
    fun rejectsOtherSongsAndArtists() {
        assertFalse(matches("Northern Drift", "Mira Holm", "Drift", "Mira Holm"))
        assertFalse(matches("Hello", "Adele", "Hello", "Lionel Richie"))
        assertFalse(matches("Alive", "Sia", "Alive", "Asia"))
        assertFalse(matches("Hello", "Adele", "Hello"))
        assertFalse(matches("Hello", "Adele", "", "Adele"))
    }

    @Test
    fun withoutArtistOnlyTheTitleCounts() {
        assertTrue(matches("Hello", "", "Hello", "Adele"))
        assertFalse(matches("Hello", "", "Goodbye", "Adele"))
    }

    @Test
    fun recognisesProviderNotes() {
        assertTrue(LyricsMatch.isInstrumentalNote(listOf("纯音乐，请欣赏")))
        assertTrue(LyricsMatch.isInstrumentalNote(listOf("此歌曲为没有填词的纯音乐，请您欣赏")))
        assertTrue(LyricsMatch.isMissingNote(listOf("暂无歌词")))
        assertFalse(LyricsMatch.isInstrumentalNote(listOf("Erste Zeile", "Zweite Zeile")))
        assertFalse(LyricsMatch.isInstrumentalNote(listOf("a", "b", "c 纯音乐")))
    }
}
