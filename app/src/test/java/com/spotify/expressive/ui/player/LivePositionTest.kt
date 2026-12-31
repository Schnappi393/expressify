package com.spotify.expressive.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class LivePositionTest {

    @Test
    fun runsForwardNormally() {
        assertEquals(1_050L, nextLivePositionMs(displayedMs = 1_000L, measuredMs = 1_050L, isSameTrack = true))
        assertEquals(60_000L, nextLivePositionMs(displayedMs = 1_000L, measuredMs = 60_000L, isSameTrack = true))
    }

    @Test
    fun waitsInsteadOfJumpingBackALittle() {
        // Spotify meldet nach dem Puffern eine etwas frühere Stelle: stehen bleiben, bis sie eingeholt ist
        val measured = listOf(14L, 200L, 400L, 600L, 650L)
        var displayed = 500L
        val shown = measured.map { m ->
            displayed = nextLivePositionMs(displayed, m, isSameTrack = true)
            displayed
        }
        assertEquals(listOf(500L, 500L, 500L, 600L, 650L), shown)
    }

    @Test
    fun followsRealJumpsBack() {
        assertEquals(0L, nextLivePositionMs(displayedMs = 150_000L, measuredMs = 0L, isSameTrack = true))
        assertEquals(45_000L, nextLivePositionMs(displayedMs = 60_000L, measuredMs = 45_000L, isSameTrack = true))
    }

    @Test
    fun newSongAlwaysStartsAtItsOwnPosition() {
        assertEquals(0L, nextLivePositionMs(displayedMs = 1_200L, measuredMs = 0L, isSameTrack = false))
    }
}
