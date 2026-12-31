package com.spotify.expressive.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackOptimisticPolicyTest {

    @Test
    fun shouldAcceptWebStateRespectsHoldWindow() {
        assertTrue(PlaybackOptimisticPolicy.shouldAcceptWebState("spotify:track:a", null, 1_000L, 0L))
        assertFalse(PlaybackOptimisticPolicy.shouldAcceptWebState("spotify:track:old", "spotify:track:new", 1_000L, 2_500L))
        assertTrue(PlaybackOptimisticPolicy.shouldAcceptWebState("spotify:track:new", "spotify:track:new", 1_000L, 2_500L))
        assertTrue(PlaybackOptimisticPolicy.shouldAcceptWebState("spotify:track:old", "spotify:track:new", 2_500L, 2_500L))
        assertTrue(PlaybackOptimisticPolicy.shouldAcceptWebState("spotify:track:old", "spotify:track:new", 3_000L, 2_500L))
    }

    @Test
    fun isWebStateSyncedChecksExpectedThenPreviousUri() {
        assertTrue(PlaybackOptimisticPolicy.isWebStateSynced("spotify:track:new", "spotify:track:new", "spotify:track:old"))
        assertFalse(PlaybackOptimisticPolicy.isWebStateSynced("spotify:track:old", "spotify:track:new", "spotify:track:old"))
        assertTrue(PlaybackOptimisticPolicy.isWebStateSynced("spotify:track:next", null, "spotify:track:old"))
        assertFalse(PlaybackOptimisticPolicy.isWebStateSynced("spotify:track:old", null, "spotify:track:old"))
        assertFalse(PlaybackOptimisticPolicy.isWebStateSynced(null, null, "spotify:track:old"))
        assertTrue(PlaybackOptimisticPolicy.isWebStateSynced("spotify:track:any", null, null))
    }

    @Test
    fun shouldSendShuffleCommandOnlyWhenChanged() {
        assertFalse(PlaybackOptimisticPolicy.shouldSendShuffleCommand(false, false))
        assertFalse(PlaybackOptimisticPolicy.shouldSendShuffleCommand(true, true))
        assertTrue(PlaybackOptimisticPolicy.shouldSendShuffleCommand(false, true))
        assertTrue(PlaybackOptimisticPolicy.shouldSendShuffleCommand(true, false))
    }

    @Test
    fun shouldWaitForAppRemoteWakeChecksAllPreconditions() {
        assertTrue(PlaybackOptimisticPolicy.shouldWaitForAppRemoteWake(autoReconnectSuppressed = false, isSpotifyInstalled = true, isRemoteConnected = false))
        assertFalse(PlaybackOptimisticPolicy.shouldWaitForAppRemoteWake(autoReconnectSuppressed = true, isSpotifyInstalled = true, isRemoteConnected = false))
        assertFalse(PlaybackOptimisticPolicy.shouldWaitForAppRemoteWake(autoReconnectSuppressed = false, isSpotifyInstalled = false, isRemoteConnected = false))
        assertFalse(PlaybackOptimisticPolicy.shouldWaitForAppRemoteWake(autoReconnectSuppressed = false, isSpotifyInstalled = true, isRemoteConnected = true))
    }

    @Test
    fun estimateWallRemainingMsHandlesSpeedUnknownDurationAndPastEnd() {
        // 1.0x speed: 100s total, 90s at t=1000ms, now=3000ms -> 8s remaining
        assertEquals(
            8_000L,
            PlaybackOptimisticPolicy.estimateWallRemainingMs(
                durationMs = 100_000L,
                playbackPositionMs = 90_000L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 1.0f,
                nowMs = 3_000L,
            ),
        )
        // 2.0x podcast speed: 100s total, 80s at t=1000ms, now=3000ms -> 84s track pos -> 16s track rem -> 8s wall rem
        assertEquals(
            8_000L,
            PlaybackOptimisticPolicy.estimateWallRemainingMs(
                durationMs = 100_000L,
                playbackPositionMs = 80_000L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 2.0f,
                nowMs = 3_000L,
            ),
        )
        // Unknown duration or timestamp -> null
        assertNull(
            PlaybackOptimisticPolicy.estimateWallRemainingMs(
                durationMs = 0L,
                playbackPositionMs = 5_000L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 1.0f,
                nowMs = 2_000L,
            ),
        )
        assertNull(
            PlaybackOptimisticPolicy.estimateWallRemainingMs(
                durationMs = 100_000L,
                playbackPositionMs = 5_000L,
                positionTimestampMs = 0L,
                playbackSpeed = 1.0f,
                nowMs = 2_000L,
            ),
        )
        // Past end -> negative remaining
        assertEquals(
            -2_000L,
            PlaybackOptimisticPolicy.estimateWallRemainingMs(
                durationMs = 100_000L,
                playbackPositionMs = 98_000L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 1.0f,
                nowMs = 5_000L,
            ),
        )
    }

    @Test
    fun computeNextWebPollDelayMsAdaptsNearTrackEndAndGuardsBurst() {
        // Paused -> normal interval
        assertEquals(
            PlaybackOptimisticPolicy.NORMAL_POLL_INTERVAL_MS,
            PlaybackOptimisticPolicy.computeNextWebPollDelayMs(
                isPlaying = false,
                durationMs = 100_000L,
                playbackPositionMs = 99_000L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 1.0f,
                nowMs = 1_000L,
                consecutiveEndOfTrackPolls = 0,
            ),
        )
        // Mid-song (30s left) -> normal interval
        assertEquals(
            PlaybackOptimisticPolicy.NORMAL_POLL_INTERVAL_MS,
            PlaybackOptimisticPolicy.computeNextWebPollDelayMs(
                isPlaying = true,
                durationMs = 100_000L,
                playbackPositionMs = 70_000L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 1.0f,
                nowMs = 1_000L,
                consecutiveEndOfTrackPolls = 0,
            ),
        )
        // 2000ms left -> 2100ms (remaining + settle)
        assertEquals(
            2_100L,
            PlaybackOptimisticPolicy.computeNextWebPollDelayMs(
                isPlaying = true,
                durationMs = 100_000L,
                playbackPositionMs = 98_000L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 1.0f,
                nowMs = 1_000L,
                consecutiveEndOfTrackPolls = 0,
            ),
        )
        // 80ms left -> clamped to minimum burst interval (280ms)
        assertEquals(
            PlaybackOptimisticPolicy.END_OF_TRACK_BURST_INTERVAL_MS,
            PlaybackOptimisticPolicy.computeNextWebPollDelayMs(
                isPlaying = true,
                durationMs = 100_000L,
                playbackPositionMs = 99_920L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 1.0f,
                nowMs = 1_000L,
                consecutiveEndOfTrackPolls = 0,
            ),
        )
        // At/past end with burst attempts remaining -> 280ms
        assertEquals(
            PlaybackOptimisticPolicy.END_OF_TRACK_BURST_INTERVAL_MS,
            PlaybackOptimisticPolicy.computeNextWebPollDelayMs(
                isPlaying = true,
                durationMs = 100_000L,
                playbackPositionMs = 100_000L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 1.0f,
                nowMs = 1_500L,
                consecutiveEndOfTrackPolls = 0,
            ),
        )
        assertEquals(
            PlaybackOptimisticPolicy.END_OF_TRACK_BURST_INTERVAL_MS,
            PlaybackOptimisticPolicy.computeNextWebPollDelayMs(
                isPlaying = true,
                durationMs = 100_000L,
                playbackPositionMs = 100_000L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 1.0f,
                nowMs = 1_500L,
                consecutiveEndOfTrackPolls = 9,
            ),
        )
        // Burst exhausted (10) -> fallback to normal interval
        assertEquals(
            PlaybackOptimisticPolicy.NORMAL_POLL_INTERVAL_MS,
            PlaybackOptimisticPolicy.computeNextWebPollDelayMs(
                isPlaying = true,
                durationMs = 100_000L,
                playbackPositionMs = 100_000L,
                positionTimestampMs = 1_000L,
                playbackSpeed = 1.0f,
                nowMs = 1_500L,
                consecutiveEndOfTrackPolls = 10,
            ),
        )
    }

    @Test
    fun parseSpotifyRestrictionClassifiesReasonsAccurately() {
        val alreadyPlaying = PlaybackOptimisticPolicy.parseSpotifyRestriction(
            """{"error":{"status":403,"message":"Player command failed: Restriction violated","reason":"ALREADY_PLAYING"}}""",
        )
        assertTrue(alreadyPlaying.isRestriction)
        assertTrue(alreadyPlaying.isAlreadyInState)
        assertFalse(alreadyPlaying.isPremiumRequired)
        assertEquals("ALREADY_PLAYING", alreadyPlaying.reason)

        val alreadyPaused = PlaybackOptimisticPolicy.parseSpotifyRestriction(
            """{"error":{"status":403,"message":"Restriction violated","reason":"ALREADY_PAUSED"}}""",
        )
        assertTrue(alreadyPaused.isAlreadyInState)

        val noPrev = PlaybackOptimisticPolicy.parseSpotifyRestriction(
            """{"error":{"status":403,"message":"Restriction violated","reason":"NO_PREV_TRACK"}}""",
        )
        assertTrue(noPrev.isAlreadyInState)

        val premium = PlaybackOptimisticPolicy.parseSpotifyRestriction(
            """{"error":{"status":403,"message":"Premium required","reason":"PREMIUM_REQUIRED"}}""",
        )
        assertTrue(premium.isRestriction)
        assertTrue(premium.isPremiumRequired)
        assertFalse(premium.isAlreadyInState)

        val generic = PlaybackOptimisticPolicy.parseSpotifyRestriction(
            """{"error":{"status":403,"message":"Player command failed: Restriction violated","reason":"UNKNOWN"}}""",
        )
        assertTrue(generic.isRestriction)
        assertFalse(generic.isAlreadyInState)
        assertFalse(generic.isPremiumRequired)
        assertEquals("UNKNOWN", generic.reason)

        val other = PlaybackOptimisticPolicy.parseSpotifyRestriction("""{"error":{"status":403,"message":"Forbidden"}}""")
        assertFalse(other.isRestriction)
        assertFalse(other.isAlreadyInState)
        assertFalse(other.isPremiumRequired)
        assertNull(other.reason)
    }

    @Test
    fun filterPlayableTrackUrisDropsLocalAndBlankEntriesAndRespectsStartIndex() {
        val uris = listOf(
            "spotify:local:artist:album:title:123",
            "spotify:track:1",
            "",
            "spotify:track:2",
            "spotify:episode:3",
            "spotify:track:4",
        )
        assertEquals(
            listOf("spotify:track:2", "spotify:episode:3", "spotify:track:4"),
            PlaybackOptimisticPolicy.filterPlayableTrackUris(uris, startIndex = 3, maxCount = 80),
        )
        assertEquals(
            listOf("spotify:track:1", "spotify:track:2", "spotify:episode:3", "spotify:track:4"),
            PlaybackOptimisticPolicy.filterPlayableTrackUris(uris, startIndex = 0, maxCount = 80),
        )
        assertEquals(
            listOf("spotify:track:1", "spotify:track:2"),
            PlaybackOptimisticPolicy.filterPlayableTrackUris(uris, startIndex = 0, maxCount = 2),
        )
        assertEquals(
            listOf("spotify:track:1", "spotify:track:2", "spotify:episode:3", "spotify:track:4"),
            PlaybackOptimisticPolicy.filterPlayableTrackUris(
                listOf("spotify:track:1", "spotify:track:2", "spotify:episode:3", "spotify:track:4", "spotify:local:a:b:c:1"),
                startIndex = 4,
                maxCount = 80,
            ),
        )
    }

    @Test
    fun trackEndCheckBacksOffAndGivesUp() {
        assertEquals(10_450L, PlaybackOptimisticPolicy.trackEndCheckDelayMs(wallRemainingMs = 10_000L, checksDone = 0))
        assertEquals(450L, PlaybackOptimisticPolicy.trackEndCheckDelayMs(wallRemainingMs = -10L, checksDone = 0))
        assertEquals(1_450L, PlaybackOptimisticPolicy.trackEndCheckDelayMs(wallRemainingMs = -10L, checksDone = 1))
        assertEquals(4_450L, PlaybackOptimisticPolicy.trackEndCheckDelayMs(wallRemainingMs = -10L, checksDone = 2))
        assertNull(
            PlaybackOptimisticPolicy.trackEndCheckDelayMs(
                wallRemainingMs = -10L,
                checksDone = PlaybackOptimisticPolicy.MAX_TRACK_END_CHECKS,
            ),
        )
    }

    @Test
    fun differsFromDisplayedIgnoresSmallDriftOnly() {
        fun differs(uri: String = "a", paused: Boolean = false, positionMs: Long = 10_000L) =
            PlaybackOptimisticPolicy.differsFromDisplayed(
                pulledUri = uri,
                pulledPaused = paused,
                pulledPositionMs = positionMs,
                displayedUri = "a",
                displayedPaused = false,
                displayedPositionMs = 10_000L,
            )
        assertFalse(differs())
        assertFalse(differs(positionMs = 11_000L))
        assertTrue(differs(positionMs = 0L))
        assertTrue(differs(uri = "b"))
        assertTrue(differs(paused = true))
    }

    @Test
    fun stableCoverUrlKeepsSameArtworkAndUpgradesThumbnails() {
        val hash = "0123456789abcdef01234567"
        val large = "https://i.scdn.co/image/ab67616d0000b273$hash"
        val medium = "https://i.scdn.co/image/ab67616d00001e02$hash"
        val other = "https://i.scdn.co/image/ab67616d0000b273ffffffffffffffffffffffff"

        assertEquals(large, PlaybackOptimisticPolicy.stableCoverUrl(sameTrack = true, currentUrl = large, incomingUrl = medium))
        assertEquals(large, PlaybackOptimisticPolicy.stableCoverUrl(sameTrack = true, currentUrl = medium, incomingUrl = large))
        assertEquals(large, PlaybackOptimisticPolicy.stableCoverUrl(sameTrack = true, currentUrl = large, incomingUrl = null))
        assertEquals(large, PlaybackOptimisticPolicy.stableCoverUrl(sameTrack = true, currentUrl = large, incomingUrl = "spotify:track:1"))
        assertEquals(other, PlaybackOptimisticPolicy.stableCoverUrl(sameTrack = true, currentUrl = large, incomingUrl = other))
        assertEquals(other, PlaybackOptimisticPolicy.stableCoverUrl(sameTrack = false, currentUrl = large, incomingUrl = other))
        assertNull(PlaybackOptimisticPolicy.stableCoverUrl(sameTrack = false, currentUrl = large, incomingUrl = null))
    }
}
