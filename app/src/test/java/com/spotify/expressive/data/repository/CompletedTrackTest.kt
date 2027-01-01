package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Songs der Künstlerseite kommen ohne Album und werden aus Suchtreffern ergänzt. */
class CompletedTrackTest {

    private val plain = Track(
        id = "echt",
        uri = "spotify:track:echt",
        name = "Lied",
        artists = listOf("Band"),
        albumName = "Band",
        albumUri = null,
        imageUrl = "spotify:track:echt",
        durationMs = 0L,
    )

    private fun found(id: String, album: String, name: String = "Lied") = plain.copy(
        id = id,
        uri = "spotify:track:$id",
        name = name,
        albumName = album,
        albumUri = "spotify:album:$album",
        imageUrl = "https://i.scdn.co/$album",
        durationMs = 180_000L,
        explicit = true,
    )

    @Test
    fun theSongItselfWinsOverAnotherVersionFoundFirst() {
        val completed = plain.completedFrom(listOf(found("live", "Live"), found("echt", "Studio")))
        assertEquals("spotify:album:Studio", completed.albumUri)
        assertEquals("Studio", completed.albumName)
        assertEquals("https://i.scdn.co/Studio", completed.imageUrl)
    }

    @Test
    fun anotherVersionGivesCoverAndLengthButNoAlbumAddress() {
        val completed = plain.completedFrom(listOf(found("andere", "Andere", name = "Anderes Lied"), found("live", "Live", name = "LIED")))
        assertNull(completed.albumUri)
        assertEquals("https://i.scdn.co/Live", completed.imageUrl)
        assertEquals("Live", completed.albumName)
        assertEquals(180_000L, completed.durationMs)
        assertEquals(true, completed.explicit)
        assertEquals("echt", completed.id)
    }

    @Test
    fun withoutAMatchNothingChanges() {
        assertSame(plain, plain.completedFrom(listOf(found("x", "X", name = "Etwas anderes"))))
        assertEquals(90_000L, plain.copy(durationMs = 90_000L).completedFrom(listOf(found("echt", "Studio"))).durationMs)
    }
}
