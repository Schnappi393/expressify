package com.spotify.expressive

import com.spotify.expressive.data.history.ListeningHistoryAnalytics
import com.spotify.expressive.data.history.ListeningSessionRecord
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ListeningHistoryAnalyticsTest {

    @Test
    fun computesStreaksWeeklyMinutesAndPeakHour() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 5, 10, 18, 0, 0, 0, zone)

        val records = listOf(
            ListeningSessionRecord(
                id = "a",
                trackId = "t1",
                uri = "spotify:track:t1",
                title = "Song 1",
                artist = "Artist A",
                listenedMs = 10 * 60_000L,
                startedAtEpochMs = now.minusHours(2).toInstant().toEpochMilli(),
            ),
            ListeningSessionRecord(
                id = "b",
                trackId = "t1",
                uri = "spotify:track:t1",
                title = "Song 1",
                artist = "Artist A",
                listenedMs = 5 * 60_000L,
                startedAtEpochMs = now.minusDays(1).withHour(16).toInstant().toEpochMilli(),
            ),
            ListeningSessionRecord(
                id = "c",
                trackId = "t2",
                uri = "spotify:track:t2",
                title = "Song 2",
                artist = "Artist B",
                listenedMs = 20 * 60_000L,
                startedAtEpochMs = now.minusDays(2).withHour(16).toInstant().toEpochMilli(),
            ),
        )

        val summary = ListeningHistoryAnalytics.computeWeeklyRecap(
            records = records,
            nowEpochMs = now.toInstant().toEpochMilli(),
            zoneId = zone,
        )

        assertEquals(35, summary.totalMinutesThisWeek)
        assertEquals(10, summary.totalMinutesToday)
        assertEquals(3, summary.currentStreakDays)
        assertEquals(3, summary.longestStreakDays)
        assertEquals(16, summary.peakHour)
        assertEquals("Artist A", summary.topArtistName)
        assertEquals(7, summary.dailyStats.size)
    }
}
