package com.spotify.expressive

import com.spotify.expressive.data.repository.computeNextPagingOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaginationOffsetTest {

    @Test
    fun extractsExactOffsetFromNextUrl() {
        val next = computeNextPagingOffset(
            requestedOffset = 0,
            responseOffset = 0,
            rawItemCount = 100,
            total = 350,
            nextUrl = "https://api.spotify.com/v1/playlists/abc/items?limit=100&offset=100&additional_types=track,episode",
        )
        assertEquals(100, next)
    }

    @Test
    fun fallsBackToTotalWhenNextUrlMissing() {
        val next = computeNextPagingOffset(
            requestedOffset = 100,
            responseOffset = 100,
            rawItemCount = 100,
            total = 250,
            nextUrl = null,
        )
        assertEquals(200, next)
    }

    @Test
    fun returnsNullOnFinalPage() {
        val next = computeNextPagingOffset(
            requestedOffset = 200,
            responseOffset = 200,
            rawItemCount = 50,
            total = 250,
            nextUrl = null,
        )
        assertNull(next)
    }

    @Test
    fun guardsAgainstEmptyPageAndNonAdvancingOffset() {
        assertNull(
            computeNextPagingOffset(
                requestedOffset = 100,
                responseOffset = 100,
                rawItemCount = 0,
                total = 500,
                nextUrl = "https://api.spotify.com/v1/playlists/abc/items?offset=200",
            ),
        )
        assertNull(
            computeNextPagingOffset(
                requestedOffset = 100,
                responseOffset = 100,
                rawItemCount = 100,
                total = 500,
                nextUrl = "https://api.spotify.com/v1/playlists/abc/items?offset=100",
            ),
        )
    }

    @Test
    fun usesRequestedOffsetWhenResponseOffsetIsZero() {
        val next = computeNextPagingOffset(
            requestedOffset = 200,
            responseOffset = 0,
            rawItemCount = 100,
            total = 450,
            nextUrl = null,
        )
        assertEquals(300, next)
    }
}
