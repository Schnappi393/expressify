package com.spotify.expressive.domain.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedContentTest {

    private val id = "4uLU6hMCjMI75M1A2tKUQC"

    private fun link(type: SpotifyLinkType) = SharedContent.Link(SpotifyLink(type, id))

    private fun assertAll(expected: SharedContent, vararg texts: String) =
        texts.forEach { assertEquals(it, expected, parseSharedText(it)) }

    private fun query(text: String) = (parseSharedText(text) as SharedContent.SearchText).query

    @Test
    fun everyKindOfPageIsRecognized() = SpotifyLinkType.entries.forEach { type ->
        val name = type.name.lowercase()
        assertAll(
            link(type),
            "https://open.spotify.com/$name/$id",
            "https://open.spotify.com/$name/$id?si=1f2e3d4c&context=spotify%3Aplaylist%3A37i9dQZF1DX",
            "https://open.spotify.com/intl-de/$name/$id#login",
            "https://open.spotify.com/embed/$name/$id?utm_source=generator",
            "spotify:$name:$id",
        )
    }

    @Test
    fun linkIsFoundInTheMiddleOfAText() = assertAll(
        link(SpotifyLinkType.TRACK),
        "Hör dir das an: https://open.spotify.com/intl-de/track/$id?si=abc",
        "Kennst du https://open.spotify.com/track/$id, oder?",
        "(https://open.spotify.com/track/$id)",
        "*https://open.spotify.com/track/$id*",
        "[Song](https://open.spotify.com/track/$id).",
        "Link:https://open.spotify.com/track/$id",
        "schau mal open.spotify.com/track/$id",
        "HTTPS://Open.Spotify.com/track/$id",
        "http://open.spotify.com/track/$id",
        "Mein Song\nhttps://example.com/seite\nhttps://open.spotify.com/track/$id\n",
        "https://spotify.link/abc oder https://open.spotify.com/track/$id",
        "Hier: spotify:track:$id!",
    )

    @Test
    fun oldPlaylistLinksWithAUserNameWork() = assertAll(
        link(SpotifyLinkType.PLAYLIST),
        "https://open.spotify.com/user/max.muster/playlist/$id?si=abc",
        "spotify:user:max.muster:playlist:$id",
    )

    @Test
    fun foreignAndLookalikeAddressesAreRejected() = assertAll(
        SharedContent.UnsupportedLink(webAddress = null),
        "https://open.spotify.com.evil.tld/track/$id",
        "https://open.spotify.com@evil.tld/track/$id",
        "https://open.spotify.com:8443/track/$id",
        "https://notopen.spotify.com/track/$id",
        "https://open-spotify.com/track/$id",
        "https://open.spotify.co/track/$id",
        "https://оpen.spotify.com/track/$id", // kyrillisches „о“
        "https://evil.tld/open.spotify.com/track/$id",
        "https://evil.tld/?u=https://open.spotify.com/track/$id",
        "https://evil.tld/#spotify:track:$id",
        "https://spotify.link.evil.tld/abc",
        "https://evil.tld/spotify.link/abc",
        "https://name:wort@spotify.link/abc",
    )

    @Test
    fun otherSpotifyPagesKeepTheirAddressForTheBrowser() {
        listOf(
            "",
            "user/spotify",
            "user/spotify/playlist",
            "user/max.muster?si=1f2e3d4c",
            "collection/tracks",
            "intl-de/concert/abc#tickets",
            "track",
            "track/zukurz",
            "track/${id}X",
            "track/${id.dropLast(1)}ä",
        ).forEach { page -> assertAll(SharedContent.UnsupportedLink("https://open.spotify.com/$page"), "https://open.spotify.com/$page") }
        assertAll(
            SharedContent.UnsupportedLink("https://open.spotify.com/user/spotify"),
            "http://Open.Spotify.com/user/spotify",
            "open.spotify.com/user/spotify",
            "Mein Profil (https://open.spotify.com/user/spotify)!",
            "https://example.com/ und https://open.spotify.com/user/spotify.",
        )
        assertAll(
            SharedContent.UnsupportedLink("https://open.spotify.com/?u=https://evil.tld/"),
            "https://open.spotify.com?u=https://evil.tld/",
        )
        // Der fremde Teil hinter dem umgekehrten Schrägstrich fällt weg
        assertAll(SharedContent.UnsupportedLink("https://open.spotify.com/"), "https://open.spotify.com\\@evil.tld/track/$id")
    }

    @Test
    fun linksWithoutASpotifyPageAreReported() = assertAll(
        SharedContent.UnsupportedLink(webAddress = null),
        "https://spotify.link/",
        "spotify:local:Band:Album:Song:123",
        "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
    )

    @Test
    fun shortLinksAreReducedToTheirAddress() {
        assertAll(
            SharedContent.ShortLink("https://spotify.link/AbC_1-2"),
            "https://spotify.link/AbC_1-2",
            "Hör mal (https://spotify.link/AbC_1-2)!",
            "http://Spotify.link/AbC_1-2?_branch=1#x",
            "spotify.link/AbC_1-2",
        )
        assertAll(SharedContent.ShortLink("https://spoti.fi/3xYz"), "https://spoti.fi/3xYz.")
    }

    @Test
    fun plainTextBecomesASearch() {
        assertEquals("„Bohemian Rhapsody“ – Queen", query("\n ♪♪ \n  „Bohemian\u00A0Rhapsody“  –\tQueen \nAlbumversion"))
        assertEquals("Spotify:Playlist Sommer", query("Spotify:Playlist Sommer"))
        assertEquals("東京ノイズ", query("東京ノイズ"))
        assertAll(SharedContent.Empty, "", "  \n\t", "🎵 – !?")
    }

    @Test
    fun longTextIsCutBetweenWords() {
        val words = List(40) { "wort$it" }.joinToString(" ")
        val cut = query(words)
        assertTrue(cut.length in 80..100)
        assertTrue(words.startsWith("$cut "))
        assertEquals(100, query("a".repeat(300)).length)
        val exact = "a".repeat(49) + " " + "b".repeat(50)
        assertEquals(exact, query("$exact ccc"))
    }

    @Test
    fun linkIsFoundInPageSource() {
        assertEquals(
            SpotifyLink(SpotifyLinkType.ALBUM, id),
            findSpotifyLink("""<a href="https://open.spotify.com/">x</a><script>location='https://open.spotify.com/album/$id?si=1';go()</script>"""),
        )
        assertNull(findSpotifyLink("<html>nichts</html>"))
    }
}
