package com.spotify.expressive.system

import com.spotify.expressive.data.audio.SleepTimerState
import com.spotify.expressive.ui.i18n.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerNoticeTest {

    private val languages = listOf(AppStrings.en, AppStrings.de, AppStrings.es, AppStrings.fr, AppStrings.pt, AppStrings.it)

    private val fixedTime = SleepTimerState(
        isActive = true,
        remainingSeconds = 600,
        totalSeconds = 600,
        startRealtimeMs = 1_000L,
        endRealtimeMs = 601_000L,
    )
    private val endOfSong = SleepTimerState(
        isActive = true,
        remainingSeconds = 120,
        totalSeconds = 120,
        endOfTrackMode = true,
        startRealtimeMs = 1_000L,
    )

    @Test
    fun `ohne laufenden Timer gibt es nichts anzuzeigen`() {
        assertNull(SleepTimerState().toNotice())
        assertNull(fixedTime.stopped().toNotice())
        assertNull(endOfSong.stopped().toNotice())
    }

    @Test
    fun `solange nur Zeit vergeht wird nichts neu gesendet`() {
        assertEquals(fixedTime.toNotice(), fixedTime.copy(remainingSeconds = 599).toNotice())
        assertEquals(endOfSong.toNotice(), endOfSong.copy(remainingSeconds = 5).toNotice())
        val fading = fixedTime.copy(isFadingOut = true, remainingSeconds = 20, fadeProgress = 0.3f)
        assertEquals(fading.toNotice(), fading.copy(remainingSeconds = 10, fadeProgress = 0.6f).toNotice())
    }

    @Test
    fun `verlaengern verschiebt nur das Ende desselben Timers`() {
        val before = fixedTime.toNotice()
        val after = fixedTime.copy(endRealtimeMs = 901_000L).toNotice()
        assertEquals(before?.copy(endRealtimeMs = 901_000L), after)
        assertEquals(before?.timerId, after?.timerId)
    }

    @Test
    fun `mit fester Zeit steht die Uhrzeit im Text und der Countdown im Symbol`() {
        val notice = checkNotNull(fixedTime.toNotice())
        assertEquals("Wiedergabe stoppt um 23:45", notice.text(AppStrings.de, "23:45"))
        assertNull(notice.chipText(AppStrings.de))
    }

    @Test
    fun `am Ende von Song oder Folge gibt es keinen Countdown`() {
        val song = checkNotNull(endOfSong.toNotice())
        assertNull(song.endRealtimeMs)
        assertEquals("Wiedergabe stoppt nach diesem Song", song.text(AppStrings.de, ""))
        assertEquals("1 Song", song.chipText(AppStrings.de))

        val episode = checkNotNull(endOfSong.copy(isEpisode = true).toNotice())
        assertNull(episode.endRealtimeMs)
        assertEquals("Wiedergabe stoppt nach dieser Folge", episode.text(AppStrings.de, ""))
        assertEquals("1 Folge", episode.chipText(AppStrings.de))
    }

    @Test
    fun `beim Ausblenden sagt der Text das auch`() {
        listOf(fixedTime, endOfSong).forEach { state ->
            val fading = checkNotNull(state.copy(isFadingOut = true).toNotice())
            assertEquals("Blendet Musik sanft aus…", fading.text(AppStrings.de, "23:45"))
        }
    }

    @Test
    fun `der Text im Symbol passt in jeder Sprache`() {
        languages.forEach { strings ->
            listOf(endOfSong, endOfSong.copy(isEpisode = true)).forEach { state ->
                val chip = state.toNotice()?.chipText(strings)
                assertNotNull(chip)
                assertTrue("„$chip“ ist zu lang", checkNotNull(chip).length <= 7)
            }
        }
    }

    @Test
    fun `das Handy bleibt wach bis der Timer sicher vorbei ist`() {
        val minute = 60_000L
        var now = 1_000L
        val until = checkNotNull(endOfSong.longerAwakeUntil(now, currentUntil = 0L))
        // Reicht für die zwei Minuten Rest und eine Pause von zehn Minuten
        assertTrue(until > now + 12L * minute)

        // Solange der Song normal läuft, bleibt die Frist gleich
        now += minute
        assertNull(endOfSong.copy(remainingSeconds = 60).longerAwakeUntil(now, until))
        // Zurückgespult oder nach einer Pause weitergehört: das Ende rückt nach hinten
        assertEquals(until + minute, endOfSong.copy(remainingSeconds = 120).longerAwakeUntil(now, until))
        // Vorgespult: die längere Frist schadet nicht, denn am Ende wird ohnehin freigegeben
        assertNull(endOfSong.copy(remainingSeconds = 5).longerAwakeUntil(now, until))
        assertNull(endOfSong.stopped().longerAwakeUntil(now, currentUntil = 0L))
    }

    @Test
    fun `nach dem Ende bleibt die Wahl zum Ausblenden`() {
        val stopped = fixedTime.copy(fadeOutEnabled = false, fadeOutDurationSec = 60, isFadingOut = true).stopped()
        assertEquals(SleepTimerState(fadeOutEnabled = false, fadeOutDurationSec = 60), stopped)
    }
}
