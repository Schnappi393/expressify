package com.spotify.expressive.data.history

import org.junit.Assert.assertEquals
import org.junit.Test

class ListeningHistoryMergeTest {

    private val start = 1_790_000_000_000L

    private fun record(id: String, song: String = "a", offsetSec: Long = 0, listenedMs: Long = 100_000L) =
        ListeningSessionRecord(
            id = id,
            trackId = song,
            uri = "spotify:track:$song",
            title = "Titel $song",
            artist = "Band",
            durationMs = 200_000L,
            listenedMs = listenedMs,
            startedAtEpochMs = start + offsetSec * 1_000L,
        )

    private fun merge(existing: List<ListeningSessionRecord>, incoming: List<ListeningSessionRecord>) =
        mergeListeningHistory(existing, incoming).map { it.id }.sorted()

    @Test
    fun keepsEverythingAndAddsWhatIsMissing() {
        val existing = listOf(record("1"), record("2", song = "b", offsetSec = 300))
        val incoming = listOf(record("2", song = "b", offsetSec = 300), record("3", song = "c", offsetSec = 600))
        assertEquals(listOf("1", "2", "3"), merge(existing, incoming))
    }

    @Test
    fun anEmptySideChangesNothing() {
        val records = listOf(record("1"), record("2", song = "b"))
        assertEquals(records, mergeListeningHistory(records, emptyList()))
        assertEquals(records, mergeListeningHistory(emptyList(), records))
    }

    @Test
    fun mergingTwiceChangesNothingMore() {
        val existing = listOf(record("1"), record("sp_b_1", song = "b"), record("4", song = "d"))
        val incoming = listOf(record("2", song = "b", offsetSec = 30), record("3", song = "c"), record("5", song = "d", offsetSec = 10))
        val once = mergeListeningHistory(existing, incoming)
        assertEquals(once, mergeListeningHistory(once, incoming))
    }

    @Test
    fun sameEntryKeepsTheLongerListeningTime() {
        val shorter = record("1", listenedMs = 20_000L)
        val longer = record("1", listenedMs = 90_000L)
        assertEquals(listOf(longer), mergeListeningHistory(listOf(shorter), listOf(longer)))
        assertEquals(listOf(longer), mergeListeningHistory(listOf(longer), listOf(shorter)))
    }

    @Test
    fun samePlayUnderAnotherIdIsNotCountedTwice() {
        assertEquals(listOf("1"), merge(listOf(record("1")), listOf(record("2", offsetSec = 119))))
        assertEquals(listOf("1", "2"), merge(listOf(record("1")), listOf(record("2", offsetSec = 120))))
        assertEquals(listOf("1", "2"), merge(listOf(record("1")), listOf(record("2", song = "b"))))
    }

    @Test
    fun measuredListeningTimeReplacesTheEstimateFromSpotify() {
        val estimated = record("sp_a_1", listenedMs = 200_000L)
        val measured = record("1", offsetSec = 20, listenedMs = 45_000L)
        assertEquals(listOf(measured), mergeListeningHistory(listOf(estimated), listOf(measured)))
        assertEquals(listOf(measured), mergeListeningHistory(listOf(measured), listOf(estimated)))
    }

    @Test
    fun songsRepeatedRightAwayAreAllKept() {
        val repeats = listOf(record("1"), record("2", offsetSec = 40), record("3", offsetSec = 80))
        assertEquals(listOf("1", "2", "3"), merge(emptyList(), repeats))
        // Ein vorhandener Eintrag deckt nur eine der drei Wiedergaben ab
        assertEquals(listOf("1", "2", "3"), merge(listOf(record("sp_a_1", offsetSec = 35)), repeats))
    }

    @Test
    fun aFullHistoryMergesQuickly() {
        val existing = List(3_000) { record("e$it", song = "s${it % 40}", offsetSec = it * 200L) }
        val incoming = List(3_000) { record("i$it", song = "s${it % 40}", offsetSec = it * 200L + 5) }
        val begin = System.nanoTime()
        assertEquals(3_000, mergeListeningHistory(existing, incoming).size)
        assertEquals(true, (System.nanoTime() - begin) / 1_000_000L < 2_000L)
    }
}
