package com.spotify.expressive.ui.library

import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistMostPlayedHelperTest {

    private fun track(
        id: String,
        name: String,
        artists: List<String> = listOf("Artist"),
        durationMs: Long = 180_000L,
    ) = Track(
        id = id,
        uri = "spotify:track:$id",
        name = name,
        artists = artists,
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = durationMs,
    )

    private fun session(
        id: String,
        trackId: String,
        title: String,
        artist: String = "Artist",
        listenedMs: Long = 180_000L,
        startedAtEpochMs: Long = 1_000L,
    ) = ListeningSessionRecord(
        id = id,
        trackId = trackId,
        uri = "spotify:track:$trackId",
        title = title,
        artist = artist,
        listenedMs = listenedMs,
        startedAtEpochMs = startedAtEpochMs,
    )

    @Test
    fun localPlayCountsSortFirstAndUnplayedKeepOriginalOrder() {
        val t1 = track("t1", "Unplayed One")
        val t2 = track("t2", "Played Twice")
        val t3 = track("t3", "Unplayed Two")
        val t4 = track("t4", "Played Four Times")

        val sessions = listOf(
            session("s1", "t2", "Played Twice"),
            session("s2", "t2", "Played Twice"),
            session("s3", "t4", "Played Four Times"),
            session("s4", "t4", "Played Four Times"),
            session("s5", "t4", "Played Four Times"),
            session("s6", "t4", "Played Four Times"),
        )
        val index = PlaylistMostPlayedHelper.buildIndex(sessions)
        val sorted = PlaylistMostPlayedHelper.sortByMostPlayed(listOf(t1, t2, t3, t4), index)

        assertEquals(listOf("t4", "t2", "t1", "t3"), sorted.map { it.id })
    }

    @Test
    fun spotifyTopTracksBoostUnplayedSongs() {
        val t1 = track("t1", "Unplayed Normal")
        val t2 = track("t2", "Medium Top")
        val t3 = track("t3", "Long Term #1")

        val index = PlaylistMostPlayedHelper.buildIndex(
            sessions = emptyList(),
            longTermTop = listOf(t3),
            mediumTermTop = listOf(t2),
            shortTermTop = emptyList(),
        )
        val sorted = PlaylistMostPlayedHelper.sortByMostPlayed(listOf(t1, t2, t3), index)

        assertEquals(listOf("t3", "t2", "t1"), sorted.map { it.id })
    }

    @Test
    fun titleAndPrimaryArtistFallbackMatchesDifferentTrackIds() {
        val albumVersion = track("album_id", "My Song", listOf("Cool Band", "Guest"))
        val other = track("other_id", "Other Song", listOf("Another Band"))

        val sessions = listOf(
            session("s1", "single_id", "  my song ", artist = "Cool Band, Someone Else"),
            session("s2", "single_id", "MY SONG", artist = "cool band"),
        )
        val index = PlaylistMostPlayedHelper.buildIndex(sessions)
        val sorted = PlaylistMostPlayedHelper.sortByMostPlayed(listOf(other, albumVersion), index)

        assertEquals(listOf("album_id", "other_id"), sorted.map { it.id })
    }

    @Test
    fun emptyListAndBlankArtistEdgeCases() {
        val index = PlaylistMostPlayedHelper.buildIndex(emptyList())
        assertTrue(PlaylistMostPlayedHelper.sortByMostPlayed(emptyList(), index).isEmpty())
        assertNull(PlaylistMostPlayedHelper.normalizeTitleArtistKey("Title", "   "))
        assertNull(PlaylistMostPlayedHelper.normalizeTitleArtistKey("", "Artist"))

        val blankArtistTrack = track("b1", "No Artist", artists = emptyList())
        val scored = PlaylistMostPlayedHelper.scoreTrack(blankArtistTrack, index)
        assertEquals(0L, scored.combinedScore)
    }
}
