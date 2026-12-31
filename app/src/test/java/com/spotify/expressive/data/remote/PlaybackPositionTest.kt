package com.spotify.expressive.data.remote

import com.spotify.expressive.domain.model.PlayerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test

class PlaybackPositionTest {

    private val playing = PlayerUiState(
        trackUri = "spotify:track:a",
        isPaused = false,
        playbackPosition = 60_000L,
        positionTimestamp = 1_000L,
        duration = 200_000L,
    )

    @Test
    fun resumingDoesNotCountThePause() {
        // Bei 1:01 pausiert, 40 s später fortgesetzt: Es geht bei 1:01 weiter, nicht bei 1:41
        val paused = playing.snapshotPositionAt(2_000L).copy(isPaused = true)
        val resumed = paused.asPlayingAt(42_000L)

        assertFalse(resumed.isPaused)
        assertEquals(61_000L, resumed.playbackPosition)
        assertEquals(61_100L, resumed.snapshotPositionAt(42_100L).playbackPosition)
    }

    @Test
    fun runningSongKeepsItsMeasurement() {
        assertSame(playing, playing.asPlayingAt(9_000L))
    }

    @Test
    fun loadingSongStaysAtItsStart() {
        val loading = playing.copy(playbackPosition = 0L, positionTimestamp = POSITION_AWAITING_START)
        assertEquals(0L, loading.snapshotPositionAt(5_000_000L).playbackPosition)
        assertSame(loading, loading.asPlayingAt(5_000_000L))
    }

    @Test
    fun positionFollowsSpeedAndStopsAtTheEnd() {
        assertEquals(75_000L, playing.copy(playbackSpeed = 1.5f).snapshotPositionAt(11_000L).playbackPosition)
        assertEquals(200_000L, playing.snapshotPositionAt(900_000L).playbackPosition)
    }
}
