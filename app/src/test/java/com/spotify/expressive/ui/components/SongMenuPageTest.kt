package com.spotify.expressive.ui.components

import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.albumId
import com.spotify.expressive.domain.model.songId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongMenuPageTest {

    private fun track(
        uri: String = "spotify:track:t1",
        artists: List<String> = listOf("Band"),
        albumUri: String? = "spotify:album:a1",
    ) = Track(
        id = uri.substringAfterLast(':'),
        uri = uri,
        name = "Song",
        artists = artists,
        albumName = "Album",
        albumUri = albumUri,
        imageUrl = null,
        durationMs = 1_000L,
    )

    @Test
    fun idsComeOnlyFromMatchingUris() {
        assertEquals("t1", track().songId)
        assertEquals("a1", track().albumId)
        assertNull(track(albumUri = null).albumId)
        // Bei Podcast-Folgen steht im Album-Feld die Show
        assertNull(track(uri = "spotify:episode:e1", albumUri = "spotify:show:s1").albumId)
        assertNull(track(uri = "spotify:episode:e1").songId)
        assertNull(track(uri = "spotify:local:Band:Album:Song:120").songId)
        assertNull(track(uri = "spotify:track:").songId)
    }

    @Test
    fun ordinaryPagesOfferBothTargets() {
        val page = SongMenuPage()
        assertTrue(page.offersArtist(track()))
        assertTrue(page.offersAlbum(track()))
        assertTrue("fehlende Angaben werden erst beim Antippen geladen", page.offersAlbum(track(albumUri = null)))
        assertTrue(page.offersArtist(track(artists = emptyList())))
    }

    @Test
    fun episodesAndLocalFilesOfferNothing() {
        val page = SongMenuPage()
        listOf("spotify:episode:e1", "spotify:local:Band:Album:Song:120", "").forEach { uri ->
            assertFalse(uri, page.offersArtist(track(uri = uri)))
            assertFalse(uri, page.offersAlbum(track(uri = uri)))
        }
    }

    @Test
    fun albumPageHidesItself() {
        val page = SongMenuPage(albumId = "a1")
        assertFalse(page.offersAlbum(track()))
        assertFalse("ohne Album-URI gehört der Song zu dieser Seite", page.offersAlbum(track(albumUri = null)))
        assertTrue(page.offersAlbum(track(albumUri = "spotify:album:other")))
        assertTrue(page.offersArtist(track()))
    }

    @Test
    fun artistPageHidesOnlyItsSoloSongs() {
        val page = SongMenuPage(artistId = "b1", artistName = "Band")
        assertFalse(page.offersArtist(track()))
        assertFalse("Groß- und Kleinschreibung zählt nicht", page.offersArtist(track(artists = listOf("BAND "))))
        assertTrue(page.offersArtist(track(artists = listOf("Band", "Gast"))))
        assertTrue(page.offersArtist(track(artists = listOf("Gast"))))
        assertTrue(page.offersArtist(track(artists = emptyList())))
        assertTrue(page.offersAlbum(track()))
    }

    @Test
    fun artistPageOffersTheOtherArtists() {
        val band = PlayerArtistRef(id = "b1", name = "Band")
        val guest = PlayerArtistRef(id = "g1", name = "Gast")
        val page = SongMenuPage(artistId = "b1", artistName = "Band")
        assertEquals(listOf(guest), page.selectable(listOf(band, guest)))
        assertEquals(listOf(band), page.selectable(listOf(band)))
        assertEquals(listOf(band, guest), SongMenuPage().selectable(listOf(band, guest)))
    }
}
