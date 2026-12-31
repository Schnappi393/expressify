package com.spotify.expressive.data.remote

import com.spotify.expressive.data.remote.OptimisticPlaybackGate.RemoteVerdict
import com.spotify.expressive.domain.model.PlayerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimisticPlaybackGateTest {

    private val songA = "spotify:track:a"
    private val songB = "spotify:track:b"
    private val songC = "spotify:track:c"
    private val songD = "spotify:track:d"

    private fun gate() = OptimisticPlaybackGate(holdMs = 2_000L, maxInFlightHoldMs = 10_000L)
    private fun playing(uri: String?) = PlayerUiState(trackUri = uri, isPaused = false)

    private fun OptimisticPlaybackGate.report(
        uri: String?,
        positionMs: Long,
        nowMs: Long,
        isPaused: Boolean = false,
    ) = evaluateRemoteState(uri, positionMs, isPaused, nowMs)

    private fun OptimisticPlaybackGate.shouldAcceptRemoteState(uri: String?, nowMs: Long) =
        report(uri, positionMs = 0L, nowMs = nowMs) != RemoteVerdict.REJECT

    @Test
    fun acceptsEverythingWithoutPendingAction() {
        val gate = gate()
        assertTrue(gate.shouldAcceptRemoteState(songA, 0L))
        assertTrue(gate.shouldAcceptRemoteState(null, 0L))
        assertTrue(gate.shouldAcceptWebState(songA, isPlaying = false, progressMs = 0L, nowMs = 0L))
    }

    @Test
    fun lateEventsOfPreviousSongDoNotOverrideNewSong() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)

        assertFalse(gate.shouldAcceptRemoteState(songA, 1_100L))
        assertFalse(gate.shouldAcceptRemoteState(null, 1_100L))
        assertTrue(gate.shouldAcceptRemoteState(songB, 1_100L))
    }

    @Test
    fun unexpectedNewSongFromSpotifyWinsImmediately() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        // Shuffle: Spotify wählt einen anderen Song als vorhergesagt
        assertTrue(gate.shouldAcceptRemoteState(songD, 1_100L))
    }

    @Test
    fun rapidSkipsIgnoreIntermediateSongs() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        gate.begin(songC, playing(songB), nowMs = 1_200L)

        assertFalse(gate.shouldAcceptRemoteState(songA, 1_300L))
        assertFalse(gate.shouldAcceptRemoteState(songB, 1_300L))
        assertTrue(gate.shouldAcceptRemoteState(songC, 1_300L))
    }

    @Test
    fun skippingBackMakesTheOriginalSongTheTargetAgain() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        gate.begin(songA, playing(songB), nowMs = 1_200L)

        assertTrue(gate.shouldAcceptRemoteState(songA, 1_300L))
        assertFalse(gate.shouldAcceptRemoteState(songB, 1_300L))
    }

    @Test
    fun truthWinsAfterHoldWindow() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        assertTrue(gate.shouldAcceptRemoteState(songA, 3_000L))
        assertTrue(gate.shouldAcceptWebState(songA, isPlaying = true, progressMs = 0L, nowMs = 3_000L))
    }

    @Test
    fun holdLastsWhileCommandIsInFlightButNotForever() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        gate.commandStarted(1_000L)

        assertFalse("Befehl läuft noch", gate.shouldAcceptRemoteState(songA, 6_000L))
        assertTrue("Obergrenze erreicht", gate.shouldAcceptRemoteState(songA, 11_000L))
    }

    @Test
    fun hasFullHoldWindowAfterSlowCommandFinished() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        gate.commandStarted(1_000L)
        gate.commandFinished(nowMs = 6_000L)

        assertEquals(1_500L, gate.remainingHoldMs(6_500L))
        assertFalse(gate.shouldAcceptRemoteState(songA, 7_900L))
        assertTrue(gate.shouldAcceptRemoteState(songA, 8_000L))
    }

    @Test
    fun webStateMustMatchTargetWhileHolding() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        assertFalse(gate.shouldAcceptWebState(songA, isPlaying = true, progressMs = 0L, nowMs = 1_500L))
        assertFalse(gate.shouldAcceptWebState(songD, isPlaying = true, progressMs = 0L, nowMs = 1_500L))
        assertFalse("lädt noch", gate.shouldAcceptWebState(songB, isPlaying = false, progressMs = 0L, nowMs = 1_500L))
        assertTrue(gate.shouldAcceptWebState(songB, isPlaying = true, progressMs = 0L, nowMs = 1_500L))
    }

    @Test
    fun staleWebAnswerDoesNotFlipPauseButton() {
        val gate = gate()
        gate.expectPaused(true, nowMs = 1_000L)
        assertFalse(gate.shouldAcceptWebState(songA, isPlaying = true, progressMs = 0L, nowMs = 1_300L))
        assertTrue(gate.shouldAcceptWebState(songA, isPlaying = false, progressMs = 0L, nowMs = 1_300L))
        assertTrue("Fenster vorbei", gate.shouldAcceptWebState(songA, isPlaying = true, progressMs = 0L, nowMs = 3_000L))
    }

    @Test
    fun staleWebAnswerDoesNotUndoSeek() {
        val gate = gate()
        gate.expectSeek(positionMs = 90_000L, nowMs = 1_000L)
        assertFalse(gate.shouldAcceptWebState(songA, isPlaying = true, progressMs = 10_000L, nowMs = 1_500L))
        assertTrue(gate.shouldAcceptWebState(songA, isPlaying = true, progressMs = 90_400L, nowMs = 1_500L))
        assertTrue("Fenster vorbei", gate.shouldAcceptWebState(songA, isPlaying = true, progressMs = 10_000L, nowMs = 3_000L))
    }

    @Test
    fun emptyPlayerIsIgnoredWhileStarting() {
        val gate = gate()
        assertFalse(gate.isExpectingPlayback(0L))
        gate.expectPaused(false, nowMs = 1_000L)
        assertTrue(gate.isExpectingPlayback(1_500L))
        assertFalse(gate.isExpectingPlayback(3_000L))
        gate.expectPaused(true, nowMs = 4_000L)
        assertFalse(gate.isExpectingPlayback(4_100L))
    }

    @Test
    fun rollbackRestoresTheSongFromBeforeTheFirstSkip() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        gate.begin(songC, playing(songB), nowMs = 1_200L)

        assertEquals(songA, gate.rollback()?.trackUri)
        assertNull(gate.target)
        assertNull("nur einmal", gate.rollback())
        assertTrue(gate.shouldAcceptRemoteState(songB, 1_300L))
    }

    @Test
    fun nextThenPreviousDoesNotFlashTheSkippedSong() {
        val gate = gate()
        // A → „Weiter“ (B) → sofort „Zurück“ (A): Spotify meldet erst noch A, dann B, dann wieder A
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        gate.commandStarted(1_000L)
        gate.begin(songA, playing(songB), nowMs = 1_040L)

        assertEquals(RemoteVerdict.ACCEPT, gate.report(songA, 0L, 1_050L))
        assertEquals(RemoteVerdict.REJECT, gate.report(songB, 0L, 1_070L))
        gate.commandFinished(1_080L)
        gate.commandStarted(1_081L)
        assertEquals(RemoteVerdict.REJECT, gate.report(songB, 0L, 1_100L))
        gate.commandFinished(1_120L)
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songA, 0L, 1_150L))
        assertFalse("alles bestätigt", gate.finishHold(1_720L))
    }

    @Test
    fun previousSongIsAcceptedAgainOnceTheChangeHasSettled() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songB, 0L, 1_100L))
        assertNull("bestätigt", gate.target)
        assertEquals(RemoteVerdict.REJECT, gate.report(songA, 0L, 1_600L))
        // Später springt der Nutzer per Widget zurück – ohne Vorwegnahme
        gate.commandStarted(5_000L)
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songA, 0L, 5_050L))
        gate.commandFinished(5_060L)
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songA, 100L, 5_160L))
    }

    @Test
    fun discardedReportAfterConfirmationTriggersOneSync() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        gate.report(songB, 0L, 1_100L)
        gate.report(songA, 0L, 1_300L)
        assertTrue(gate.finishHold(1_700L))
        assertFalse("nur einmal", gate.finishHold(1_701L))
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songA, 0L, 1_710L))
    }

    @Test
    fun unconfirmedTargetTriggersSync() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        assertTrue(gate.finishHold(3_000L))
        assertNull(gate.target)
    }

    @Test
    fun newSongDoesNotInheritThePositionOfTheOldOne() {
        val gate = gate()
        // Im Log vom Gerät: neuer Song wird kurz mit der Position des alten gemeldet, dann mit 0
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        assertEquals(RemoteVerdict.ACCEPT_KEEP_POSITION, gate.report(songB, 95_000L, 1_150L))
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songB, 0L, 1_160L))
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songB, 14L, 1_400L))
    }

    @Test
    fun restartingTheSameSongIgnoresItsOldPosition() {
        val gate = gate()
        gate.begin(songA, playing(songA), nowMs = 1_000L)
        assertEquals(RemoteVerdict.ACCEPT_KEEP_POSITION, gate.report(songA, 150_000L, 1_100L))
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songA, 0L, 1_200L))
    }

    @Test
    fun episodesMayResumeAnywhere() {
        val gate = gate()
        val episode = "spotify:episode:e"
        gate.begin(episode, playing(songA), nowMs = 1_000L)
        assertEquals(RemoteVerdict.ACCEPT, gate.report(episode, 900_000L, 1_200L))
    }

    @Test
    fun lateRemoteReportDoesNotUndoSeek() {
        val gate = gate()
        gate.expectSeek(positionMs = 90_000L, nowMs = 1_000L, uri = songA)
        assertEquals(RemoteVerdict.ACCEPT_KEEP_POSITION, gate.report(songA, 10_000L, 1_050L))
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songA, 90_010L, 1_200L))
        assertFalse(gate.finishHold(2_200L))
    }

    @Test
    fun rejectedSeekIsCorrectedAfterwards() {
        val gate = gate()
        gate.expectSeek(positionMs = 90_000L, nowMs = 1_000L, uri = songA)
        gate.report(songA, 10_000L, 1_050L)
        assertTrue(gate.finishHold(2_200L))
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songA, 11_200L, 2_210L))
    }

    @Test
    fun songChangeRightAfterSeekStartsAtZero() {
        val gate = gate()
        gate.expectSeek(positionMs = 199_000L, nowMs = 1_000L, uri = songA)
        assertEquals(RemoteVerdict.ACCEPT, gate.report(songB, 0L, 1_900L))
        assertTrue(gate.shouldAcceptWebState(songB, isPlaying = true, progressMs = 100L, nowMs = 2_000L))
    }

    @Test
    fun seekResyncKeepsProtectionAgainstLateWebAnswers() {
        val gate = gate()
        gate.expectSeek(positionMs = 90_000L, nowMs = 1_000L, uri = songA)
        assertFalse(gate.finishHold(2_200L))
        assertFalse(gate.shouldAcceptWebState(songA, isPlaying = true, progressMs = 10_000L, nowMs = 2_300L))
    }

    @Test
    fun laggingWebAnswerDoesNotBringBackTheOldSongAfterConfirmation() {
        val gate = gate()
        gate.begin(songB, playing(songA), nowMs = 1_000L)
        assertTrue(gate.shouldAcceptWebState(songB, isPlaying = true, progressMs = 200L, nowMs = 1_400L))
        gate.webStateAccepted(1_400L)
        assertFalse(gate.shouldAcceptWebState(songA, isPlaying = true, progressMs = 60_000L, nowMs = 2_600L))
        assertTrue("anderer Song ist erlaubt", gate.shouldAcceptWebState(songD, isPlaying = true, progressMs = 0L, nowMs = 2_600L))
        assertTrue("Fenster vorbei", gate.shouldAcceptWebState(songA, isPlaying = true, progressMs = 0L, nowMs = 3_100L))
    }

    @Test
    fun reconnectBudgetStopsEndlessReconnects() {
        val budget = ReconnectBudget(maxAttempts = 2, windowMs = 1_000L)
        assertTrue(budget.tryAcquire(0L))
        assertTrue(budget.tryAcquire(100L))
        assertFalse(budget.tryAcquire(200L))
        assertTrue("ältester Versuch ist aus dem Fenster gefallen", budget.tryAcquire(1_000L))
        assertFalse(budget.tryAcquire(1_050L))
        budget.reset()
        assertTrue(budget.tryAcquire(1_060L))
    }
}
