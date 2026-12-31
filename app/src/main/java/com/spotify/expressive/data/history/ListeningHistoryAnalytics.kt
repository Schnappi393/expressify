package com.spotify.expressive.data.history

import androidx.compose.runtime.Immutable
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@Serializable
data class ListeningSessionRecord(
    val id: String,
    val trackId: String,
    val uri: String,
    val title: String,
    val artist: String,
    val albumName: String = "",
    val imageUrl: String? = null,
    val durationMs: Long = 0L,
    val listenedMs: Long = 0L,
    val startedAtEpochMs: Long,
    val isPodcast: Boolean = false,
)

@Immutable
data class DailyListeningStat(
    val epochDay: Long,
    val minutes: Int,
    val tracksCount: Int,
) {
    /** Kurzer Wochentagsname in der aktuellen App-Sprache. */
    val dayLabel: String
        get() = currentAppStrings.browseTexts.weekdayShort(LocalDate.ofEpochDay(epochDay).dayOfWeek.value - 1)
}

@Immutable
data class WeeklyRecapSummary(
    val totalMinutesThisWeek: Int = 0,
    val totalTracksThisWeek: Int = 0,
    val totalMinutesToday: Int = 0,
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val peakHour: Int? = null,
    val dailyStats: List<DailyListeningStat> = emptyList(),
    /** 7 Wochentage (0 = Mo .. 6 = So) × 24 Stunden (0 .. 23) = gehörte Minuten. */
    val hourlyHeatmap: List<List<Int>> = List(7) { List(24) { 0 } },
    val topTrackTitle: String? = null,
    val topTrackArtist: String? = null,
    val topTrackImageUrl: String? = null,
    val topArtistName: String? = null,
    val topArtistPlays: Int = 0,
    val totalTrackedSessions: Int = 0,
) {
    /** Uhrzeitfenster mit der meisten Hörzeit in der aktuellen App-Sprache. */
    val peakHourLabel: String get() = currentAppStrings.browseTexts.peakHourLabel(peakHour)
}

/**
 * Reine Kotlin-Analyse-Engine für lokale Hörzeiten, Tages-Streaks,
 * 7×24-Stunden-Heatmap und den teilbaren Wochenrückblick (Wrapped).
 */
object ListeningHistoryAnalytics {

    fun computeWeeklyRecap(
        records: List<ListeningSessionRecord>,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WeeklyRecapSummary {
        if (records.isEmpty()) {
            val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
            val emptyDays = (6L downTo 0L).map { offset ->
                val day = today.minusDays(offset)
                DailyListeningStat(
                    epochDay = day.toEpochDay(),
                    minutes = 0,
                    tracksCount = 0,
                )
            }
            return WeeklyRecapSummary(dailyStats = emptyDays)
        }

        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val weekStartDay = today.minusDays(6L)
        val weekStartEpochDay = weekStartDay.toEpochDay()
        val todayEpochDay = today.toEpochDay()

        val minutesByDay = mutableMapOf<Long, Long>()
        val tracksByDay = mutableMapOf<Long, Int>()
        val activeDays = HashSet<Long>()
        val heatmapMs = Array(7) { LongArray(24) }
        val hourTotalsMs = LongArray(24)
        val weeklyRecords = mutableListOf<ListeningSessionRecord>()

        records.forEach { rec ->
            val effectiveMs = rec.listenedMs.coerceAtLeast(0L)
            if (effectiveMs <= 0L) return@forEach
            val zdt = Instant.ofEpochMilli(rec.startedAtEpochMs).atZone(zoneId)
            val epDay = zdt.toLocalDate().toEpochDay()
            activeDays.add(epDay)
            minutesByDay[epDay] = (minutesByDay[epDay] ?: 0L) + effectiveMs
            tracksByDay[epDay] = (tracksByDay[epDay] ?: 0) + 1

            val dayOfWeekIdx = (zdt.dayOfWeek.value - 1).coerceIn(0, 6)
            val hourIdx = zdt.hour.coerceIn(0, 23)
            heatmapMs[dayOfWeekIdx][hourIdx] += effectiveMs
            hourTotalsMs[hourIdx] += effectiveMs

            if (epDay in weekStartEpochDay..todayEpochDay) {
                weeklyRecords.add(rec)
            }
        }

        val dailyStats = (6L downTo 0L).map { offset ->
            val day = today.minusDays(offset)
            val ep = day.toEpochDay()
            DailyListeningStat(
                epochDay = ep,
                minutes = ((minutesByDay[ep] ?: 0L) / 60_000L).toInt(),
                tracksCount = tracksByDay[ep] ?: 0,
            )
        }

        val totalWeekMs = weeklyRecords.sumOf { it.listenedMs.coerceAtLeast(0L) }
        val totalMinutesThisWeek = (totalWeekMs / 60_000L).toInt()
        val totalMinutesToday = ((minutesByDay[todayEpochDay] ?: 0L) / 60_000L).toInt()

        // Streak-Berechnung (aufeinanderfolgende Tage mit mindestens einer Hör-Session)
        val currentStreak = computeCurrentStreak(activeDays, todayEpochDay)
        val longestStreak = computeLongestStreak(activeDays)

        val heatmapMinutes = heatmapMs.map { row ->
            row.map { ms -> ((ms + 29_999L) / 60_000L).toInt() }
        }

        val bestHourIdx = hourTotalsMs.indices.maxByOrNull { hourTotalsMs[it] }
            ?.takeIf { hourTotalsMs[it] > 0L }

        // Top-Track & Top-Künstler der letzten 7 Tage (Fallback auf Gesamt-Historie, falls Woche leer)
        val rankingSource = if (weeklyRecords.isNotEmpty()) weeklyRecords else records
        val topTrackEntry = rankingSource
            .filter { it.title.isNotBlank() }
            .groupBy { it.uri.ifBlank { it.trackId } }
            .maxByOrNull { (_, list) -> list.sumOf { it.listenedMs.coerceAtLeast(0L) } }
            ?.value
            ?.firstOrNull()

        val topArtistEntry = rankingSource
            .filter { it.artist.isNotBlank() }
            .groupBy { it.artist.substringBefore(',').trim().lowercase(Locale.ROOT) }
            .maxByOrNull { (_, list) -> list.size }

        val topArtistDisplay = topArtistEntry?.value?.firstOrNull()?.artist?.substringBefore(',')?.trim()
        val topArtistCount = topArtistEntry?.value?.size ?: 0

        return WeeklyRecapSummary(
            totalMinutesThisWeek = totalMinutesThisWeek,
            totalTracksThisWeek = weeklyRecords.size,
            totalMinutesToday = totalMinutesToday,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            peakHour = bestHourIdx,
            dailyStats = dailyStats,
            hourlyHeatmap = heatmapMinutes,
            topTrackTitle = topTrackEntry?.title,
            topTrackArtist = topTrackEntry?.artist,
            topTrackImageUrl = topTrackEntry?.imageUrl,
            topArtistName = topArtistDisplay,
            topArtistPlays = topArtistCount,
            totalTrackedSessions = records.size,
        )
    }

    private fun computeCurrentStreak(activeDays: Set<Long>, todayEpochDay: Long): Int {
        var anchor = when {
            todayEpochDay in activeDays -> todayEpochDay
            (todayEpochDay - 1L) in activeDays -> todayEpochDay - 1L
            else -> return 0
        }
        var streak = 0
        while (anchor in activeDays) {
            streak++
            anchor--
        }
        return streak
    }

    private fun computeLongestStreak(activeDays: Set<Long>): Int {
        if (activeDays.isEmpty()) return 0
        val sorted = activeDays.sorted()
        var best = 1
        var current = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] == sorted[i - 1] + 1L) {
                current++
                if (current > best) best = current
            } else {
                current = 1
            }
        }
        return best
    }
}
