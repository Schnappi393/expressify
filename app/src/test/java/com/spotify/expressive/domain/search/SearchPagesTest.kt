package com.spotify.expressive.domain.search

import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.SearchResults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchPagesTest {

    @Test
    fun pagesEndWhenSpotifySaysSoOrHasNothingMore() {
        assertEquals(10, nextSearchOffset(offset = 0, rawCount = 10, hasNext = true))
        assertEquals("auch nach einer halb leeren Seite", 30, nextSearchOffset(offset = 20, rawCount = 3, hasNext = true))
        assertNull(nextSearchOffset(offset = 20, rawCount = 10, hasNext = false))
        assertNull("leere Seite", nextSearchOffset(offset = 20, rawCount = 0, hasNext = true))
        assertEquals("letzte erlaubte Seite", 990, nextSearchOffset(offset = 980, rawCount = 10, hasNext = true))
        assertNull("weiter geht es bei Spotify nicht", nextSearchOffset(offset = 990, rawCount = 10, hasNext = true))
    }

    @Test
    fun nextPageIsAppendedWithoutDuplicates() {
        val first = albums("a", "b", next = 10).let { it.copy(albums = it.albums.map { album -> album.copy(totalTracks = 99) }) }
        val both = first.withPage(SearchKind.ALBUMS, albums("b", "c", "c", "d", next = 20))

        assertEquals(listOf("a", "b", "c", "d"), both.albums.map { it.id })
        assertEquals("Gezeigtes bleibt, wie es war", 99, both.albums[1].totalTracks)
        assertEquals(mapOf(SearchKind.ALBUMS to 20), both.nextOffsets)
        assertEquals(4, both.count(SearchKind.ALBUMS))
    }

    @Test
    fun otherKindsStayUntouched() {
        val first = albums("a", next = 10).let { it.copy(nextOffsets = it.nextOffsets + (SearchKind.TRACKS to 10)) }
        val both = first.withPage(SearchKind.TRACKS, albums("fremd", next = 50))

        assertEquals(listOf("a"), both.albums.map { it.id })
        assertEquals("nur die eigene Art ist zu Ende", mapOf(SearchKind.ALBUMS to 10), both.nextOffsets)
    }

    @Test
    fun lastPageEndsTheKind() {
        val first = albums("a", next = 10)
        assertEquals(emptyMap<SearchKind, Int>(), first.withPage(SearchKind.ALBUMS, albums("b", next = null)).nextOffsets)
        assertEquals("nie zweimal dieselbe Seite", emptyMap<SearchKind, Int>(), first.withPage(SearchKind.ALBUMS, albums("b", next = 10)).nextOffsets)
    }

    @Test
    fun firstPageLosesItsDuplicates() {
        val clean = albums("a", "b", "a", next = 10).withoutDuplicates()
        assertEquals(listOf("a", "b"), clean.albums.map { it.id })
        assertEquals(mapOf(SearchKind.ALBUMS to 10), clean.nextOffsets)
    }

    private fun albums(vararg ids: String, next: Int?) = SearchResults(
        albums = ids.map { Album(it, "spotify:album:$it", it, listOf("Band"), imageUrl = null, releaseYear = null, totalTracks = 1) },
        nextOffsets = if (next == null) emptyMap() else mapOf(SearchKind.ALBUMS to next),
    )
}
