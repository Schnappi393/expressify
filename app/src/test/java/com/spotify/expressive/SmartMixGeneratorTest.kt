package com.spotify.expressive

import com.spotify.expressive.data.mixes.SmartMixGenerator
import com.spotify.expressive.data.mixes.SmartMixType
import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartMixGeneratorTest {

    private fun track(
        id: String,
        artist: String,
        year: String,
        addedAt: String,
    ) = Track(
        id = id,
        uri = "spotify:track:$id",
        name = "Track $id",
        artists = listOf(artist),
        albumName = "Album $id",
        albumUri = "spotify:album:$id",
        imageUrl = "https://img/$id.jpg",
        durationMs = 200_000L,
        addedAt = addedAt,
        releaseYear = year,
    )

    @Test
    fun buildsForgottenFavoritesDecadeAndArtistMixes() {
        val liked = listOf(
            track("1", "Daft Punk", "2001", "2020-01-01T00:00:00Z"),
            track("2", "Daft Punk", "2005", "2020-02-01T00:00:00Z"),
            track("3", "Daft Punk", "2007", "2020-03-01T00:00:00Z"),
            track("4", "Other", "2022", "2026-01-01T00:00:00Z"),
        )
        val recent = listOf(liked[3])
        val top = listOf(liked[0], liked[1])

        val mixes = SmartMixGenerator.generateMixes(
            likedTracks = liked,
            topTracks = top,
            recentTracks = recent,
        )
        assertTrue(mixes.any { it.type == SmartMixType.DECADE_MIX && it.decade == 2000 })
        assertTrue(mixes.any { it.type == SmartMixType.ARTIST_MIX && it.artistName == "Daft Punk" })
        val decadeMix = mixes.first { it.decade == 2000 }
        assertEquals(3, decadeMix.tracks.size)
    }
}
