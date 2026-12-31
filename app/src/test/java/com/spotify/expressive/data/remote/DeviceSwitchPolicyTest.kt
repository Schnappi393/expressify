package com.spotify.expressive.data.remote

import com.spotify.expressive.data.remote.DeviceSwitchPolicy.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSwitchPolicyTest {

    private val progress = DeviceSwitchPolicy.Progress()
    private fun oldDevice() = progress.next(onTarget = false, isPlaying = true, hasContent = true)
    private fun pausedOnTarget() = progress.next(onTarget = true, isPlaying = false, hasContent = true)
    private fun empty() = progress.next(onTarget = false, isPlaying = false, hasContent = false)

    @Test
    fun slowDeviceIsWaitedForAndSongIsNeverRestarted() {
        val steps = List(7) { oldDevice() }
        assertEquals(1, steps.count { it == Step.RESEND })
        assertEquals(listOf(Step.WAIT, Step.WAIT, Step.WAIT, Step.RESEND), steps.take(4))
        assertFalse(Step.START_TRACK in steps)
        assertEquals(Step.DONE, progress.next(onTarget = true, isPlaying = true, hasContent = true))
    }

    @Test
    fun pausedTargetIsResumedOnce() {
        assertEquals(listOf(Step.WAIT, Step.RESUME, Step.WAIT, Step.WAIT), List(4) { pausedOnTarget() })
    }

    @Test
    fun songIsStartedOnlyWhenSpotifyKnowsNoPlayback() {
        assertEquals(listOf(Step.WAIT, Step.WAIT, Step.START_TRACK, Step.WAIT), List(4) { empty() })
    }

    @Test
    fun playerThatNamesNoTrackIsAcceptedWithoutRestart() {
        // Drittanbieter-Player am PC: Gerät aktiv, Musik läuft, aber Spotify nennt weder Song noch Wiedergabe
        val steps = List(2) { progress.next(onTarget = true, isPlaying = false, hasContent = false) }
        assertEquals(listOf(Step.WAIT, Step.DONE), steps)
    }

    @Test
    fun permissionAndRateLimitAreNotRetried() {
        assertTrue(listOf(401, 403, 429).all(DeviceSwitchPolicy::isFinalFailure))
        assertFalse(listOf(404, 500, 502).any(DeviceSwitchPolicy::isFinalFailure))
    }

    @Test
    fun localCheckFitsIntoSchedule() {
        assertTrue(DeviceSwitchPolicy.LOCAL_CHECKS <= DeviceSwitchPolicy.CHECK_DELAYS_MS.size)
    }
}
