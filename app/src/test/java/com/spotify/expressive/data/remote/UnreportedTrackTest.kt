package com.spotify.expressive.data.remote

import com.spotify.expressive.domain.model.PlayerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnreportedTrackTest {

    private val playing = PlayerUiState(
        trackUri = "spotify:track:a",
        title = "Repeat",
        isPaused = false,
        playbackPosition = 28_000L,
        duration = 114_000L,
        positionTimestamp = 1_000L,
    )

    @Test
    fun songStaysAndKeepsPlayingWhenDeviceNeverNamesTracks() {
        val shown = playing.withoutReportedTrack(reportedPlaying = false, deviceReportsTracks = false, nowMs = 3_000L)
        assertEquals(playing, shown)
        assertEquals(30_000L, shown.snapshotPositionAt(3_000L).playbackPosition)
    }

    @Test
    fun pausePressedOnThePhoneIsKept() {
        val paused = playing.copy(isPaused = true)
        assertEquals(paused, paused.withoutReportedTrack(false, deviceReportsTracks = false, nowMs = 3_000L))
    }

    @Test
    fun normalDeviceMayStillReportPause() {
        val shown = playing.withoutReportedTrack(reportedPlaying = false, deviceReportsTracks = true, nowMs = 3_000L)
        assertTrue(shown.isPaused)
        assertEquals("spotify:track:a", shown.trackUri)
        assertEquals(30_000L, shown.playbackPosition)
    }

    @Test
    fun recognizesFinishedSong() {
        assertFalse(playing.isPastEnd(3_000L))
        assertTrue(playing.isPastEnd(200_000L))
        assertFalse(playing.copy(isPaused = true).isPastEnd(200_000L))
    }
}
