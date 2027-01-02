package com.spotify.expressive.domain.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongRangeTest {

    @Test
    fun rangeKeepsOnlyWhatFitsAShorterSong() {
        val range = SongRange(30_000L, 150_000L)
        assertEquals(range, range.fitting(200_000L))
        assertEquals(range, range.fitting(0L))
        assertEquals(SongRange(30_000L, null), range.fitting(120_000L))
        assertEquals(SongRange(0L, null), range.fitting(31_000L))
        assertEquals(SongRange(0L, null), range.fitting(20_000L))
    }

    @Test
    fun endRightBeforeTheRealEndIsIgnored() {
        assertEquals(null, SongRange(0L, 199_500L).fitting(200_000L).endMs)
        assertEquals(199_000L, SongRange(0L, 199_000L).fitting(200_000L).endMs)
    }

    @Test
    fun onlyRangesThatCutSomethingAreWorthRemembering() {
        assertTrue(RangeDraft.of(null, 200_000L).toRange().isWholeSong)
        assertFalse(RangeDraft.of(null, 200_000L).moveStart(5_000L).toRange().isWholeSong)
        assertEquals(SongRange(5_000L, null), RangeDraft.of(null, 200_000L).moveStart(5_000L).toRange())
        assertEquals(SongRange(0L, 60_000L), RangeDraft.of(null, 200_000L).moveEnd(60_000L).toRange())
    }

    @Test
    fun handlesStayApartAndInsideTheSong() {
        val draft = RangeDraft(60_000L, 90_000L, 200_000L)
        assertEquals(87_000L, draft.moveStart(120_000L).startMs)
        assertEquals(0L, draft.moveStart(-1_000L).startMs)
        assertEquals(63_000L, draft.moveEnd(1_000L).endMs)
        assertEquals(200_000L, draft.moveEnd(999_000L).endMs)
    }

    @Test
    fun currentPositionWinsOverTheOtherHandle() {
        val draft = RangeDraft(60_000L, 90_000L, 200_000L)
        assertEquals(RangeDraft(70_000L, 90_000L, 200_000L), draft.startAt(70_000L))
        assertEquals(RangeDraft(120_000L, 200_000L, 200_000L), draft.startAt(120_000L))
        assertEquals(RangeDraft(0L, 30_000L, 200_000L), draft.endAt(30_000L))
        assertEquals(RangeDraft(197_000L, 200_000L, 200_000L), draft.startAt(200_000L))
        assertEquals(RangeDraft(0L, 3_000L, 200_000L), draft.endAt(0L))
    }

    @Test
    fun veryShortSongsDoNotBreakTheHandles() {
        val draft = RangeDraft.of(SongRange(30_000L, 60_000L), 2_000L)
        assertEquals(RangeDraft(0L, 2_000L, 2_000L), draft)
        listOf(draft.moveStart(1_500L), draft.moveEnd(100L), draft.startAt(1_900L), draft.endAt(10L)).forEach {
            assertEquals(draft, it)
        }
    }

    @Test
    fun introSnapsToFiveSeconds() {
        assertEquals(45_000L, introStep(44_000L))
        assertEquals(45_000L, introStep(47_400L))
        assertEquals(0L, introStep(-9_000L))
        assertEquals(300_000L, introStep(999_000L))
    }

    @Test
    fun previousLeadsToTheOwnStartUnlessTheUserListensBeforeIt() {
        assertEquals(null, restartPositionMs(2_400L, ownStartMs = 0L, restartAfterMs = 2_500L))
        assertEquals(0L, restartPositionMs(2_500L, ownStartMs = 0L, restartAfterMs = 2_500L))
        assertEquals(30_000L, restartPositionMs(90_000L, ownStartMs = 30_000L, restartAfterMs = 2_500L))
        assertEquals(null, restartPositionMs(31_000L, ownStartMs = 30_000L, restartAfterMs = 2_500L))
        assertEquals(null, restartPositionMs(29_800L, ownStartMs = 30_000L, restartAfterMs = 2_500L))
        assertEquals(0L, restartPositionMs(20_000L, ownStartMs = 30_000L, restartAfterMs = 2_500L))
        assertEquals(null, restartPositionMs(1_000L, ownStartMs = 30_000L, restartAfterMs = 2_500L))
    }
}
