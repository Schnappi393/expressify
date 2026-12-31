package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentTracksTest {

    private fun track(id: String) = Track(id, "spotify:track:$id", id, emptyList(), "", null, null, 1L)

    @Test
    fun repeatedSongsAreFilledUpWithEarlierOnes() {
        val fresh = List(50) { track(if (it % 2 == 0) "a" else "b") }
        val previous = listOf("b", "c", "d", "e").map(::track)
        assertEquals(listOf("a", "b", "c", "d", "e"), mergeRecentTracks(fresh, previous).map { it.id })
    }

    @Test
    fun newestComeFirstAndSizeIsLimited() {
        val merged = mergeRecentTracks(listOf(track("neu")), List(80) { track("alt$it") })
        assertEquals("neu", merged.first().id)
        assertEquals(RECENT_HISTORY_SIZE, merged.size)
    }
}
