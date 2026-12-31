package com.spotify.expressive

import com.spotify.expressive.data.repository.DuplicateReason
import com.spotify.expressive.data.repository.computeSpotifyInsertBefore
import com.spotify.expressive.data.repository.entriesToRestore
import com.spotify.expressive.data.repository.findPlaylistDuplicates
import com.spotify.expressive.data.repository.playlistPositionsOf
import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistToolsTest {

    private fun track(id: String, name: String, artist: String, uri: String = "spotify:track:$id") = Track(
        id = id,
        uri = uri,
        name = name,
        artists = listOf(artist),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = 180_000L,
    )

    @Test
    fun findsExactUriAndNormalizedTitleArtistDuplicates() {
        val list = listOf(
            track("1", "Midnight City", "M83"),
            track("2", "Starboy", "The Weeknd"),
            track("1", "Midnight City", "M83"),
            track("3", "midnight city!", "M83"),
        )
        val duplicates = findPlaylistDuplicates(list)
        assertEquals(2, duplicates.size)
        assertEquals(2, duplicates[0].index)
        assertEquals(0, duplicates[0].firstOccurrenceIndex)
        assertEquals(DuplicateReason.EXACT_URI, duplicates[0].reason)
        assertEquals(3, duplicates[1].index)
        assertEquals(0, duplicates[1].firstOccurrenceIndex)
        assertEquals(DuplicateReason.SAME_TITLE_AND_ARTIST, duplicates[1].reason)
    }

    @Test
    fun returnsEmptyWhenNoDuplicates() {
        val list = listOf(
            track("1", "Song A", "Artist 1"),
            track("2", "Song B", "Artist 2"),
        )
        assertTrue(findPlaylistDuplicates(list).isEmpty())
    }

    @Test
    fun computesSpotifyInsertBeforeCorrectly() {
        assertEquals(5, computeSpotifyInsertBefore(fromIndex = 1, toIndex = 4))
        assertEquals(1, computeSpotifyInsertBefore(fromIndex = 4, toIndex = 1))
        assertEquals(2, computeSpotifyInsertBefore(fromIndex = 2, toIndex = 2))
    }

    @Test
    fun selectedCopyIsFoundAtItsOwnPosition() {
        val list = listOf(track("1", "A", "X"), track("2", "B", "X"), track("1", "A", "X"), track("1", "A", "X"))
        assertEquals(listOf(2), playlistPositionsOf(list, listOf(list[2])))
        assertEquals(listOf(0, 3), playlistPositionsOf(list, listOf(list[3], list[0])))
        // Neu geladene Songs sind andere Objekte; jede Kopie wird trotzdem nur einmal vergeben
        assertEquals(listOf(0, 2), playlistPositionsOf(list, listOf(track("1", "A", "X"), track("1", "A", "X"))))
        assertTrue(playlistPositionsOf(list, listOf(track("9", "Z", "X"))).isEmpty())
    }

    @Test
    fun undoRestoresEveryRemovedCopyOnce() {
        val a = track("1", "A", "X")
        val b = track("2", "B", "X")
        val removed = listOf(0 to a, 2 to a)
        assertEquals(removed, entriesToRestore(listOf(b), removed, emptyMap()))
        // Eine dritte Kopie blieb stehen und darf nicht als „schon zurück“ zählen
        assertEquals(removed, entriesToRestore(listOf(b, a), removed, mapOf("1" to 1)))
        // Eine Kopie ist durch ein Neuladen bereits wieder da
        assertEquals(1, entriesToRestore(listOf(b, a), removed, emptyMap()).size)
        assertTrue(entriesToRestore(listOf(a, b, a), removed, emptyMap()).isEmpty())
    }
}
