package com.spotify.expressive

import com.spotify.expressive.system.computeNextAlarmTriggerMillis
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class MusicAlarmScheduleTest {

    @Test
    fun schedulesSameDayWhenInFutureAndNextDayWhenPassed() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 5, 11, 6, 30, 0, 0, zone) // Monday

        val sameDayMs = computeNextAlarmTriggerMillis(7, 0, emptySet(), now.toInstant().toEpochMilli(), zone)
        val sameDay = Instant.ofEpochMilli(sameDayMs).atZone(zone)
        assertEquals(11, sameDay.dayOfMonth)
        assertEquals(7, sameDay.hour)
        assertEquals(0, sameDay.minute)

        val nextDayMs = computeNextAlarmTriggerMillis(6, 0, emptySet(), now.toInstant().toEpochMilli(), zone)
        val nextDay = Instant.ofEpochMilli(nextDayMs).atZone(zone)
        assertEquals(12, nextDay.dayOfMonth)
        assertEquals(6, nextDay.hour)
    }

    @Test
    fun schedulesNextMatchingWeekdayForRepeatingAlarm() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 5, 11, 8, 0, 0, 0, zone) // Monday (1)

        // Repeat on Wednesday (3) and Friday (5)
        val triggerMs = computeNextAlarmTriggerMillis(7, 15, setOf(3, 5), now.toInstant().toEpochMilli(), zone)
        val trigger = Instant.ofEpochMilli(triggerMs).atZone(zone)
        assertEquals(13, trigger.dayOfMonth) // Wednesday
        assertEquals(7, trigger.hour)
        assertEquals(15, trigger.minute)
    }
}
