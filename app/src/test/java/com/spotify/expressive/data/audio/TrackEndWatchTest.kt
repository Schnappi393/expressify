package com.spotify.expressive.data.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackEndWatchTest {

    private val minute = 60_000L
    private val hour = 60L * minute
    private var now = 5L * hour
    private val watch = TrackEndWatch("song", startedAt = now)

    private fun playing(uri: String = "song", left: Long = 2L * minute) = watch.remainingMs(now, uri, isPlaying = true, leftInTrackMs = left)
    private fun paused(left: Long = 2L * minute) = watch.remainingMs(now, "song", isPlaying = false, leftInTrackMs = left)

    @Test
    fun `am Ende und beim naechsten Song wird angehalten`() {
        assertEquals(2L * minute, playing())
        now += 2L * minute
        assertEquals(0L, playing(left = 0L))
        assertEquals(0L, playing(uri = "anderer"))
    }

    @Test
    fun `nach kurzer Pause gilt der Timer weiter`() {
        playing()
        repeat(3) {
            paused()
            now += 9L * minute
            assertEquals(2L * minute, paused())
            assertEquals(2L * minute, playing())
        }
        now += 2L * minute
        assertEquals(0L, playing(uri = "anderer"))
    }

    @Test
    fun `nach langer Pause endet er ohne anzuhalten`() {
        playing()
        repeat(21) {
            assertEquals(2L * minute, paused())
            now += minute / 2
        }
        assertNull(paused())
    }

    @Test
    fun `der Wecker am Morgen wird nicht angehalten`() {
        playing()
        paused()
        // Das Handy schlief, der nächste Aufruf kommt erst mit dem Song des Weckers
        now += 8L * hour
        assertNull(playing(uri = "wecker"))
    }

    @Test
    fun `auch von Anfang an pausiert endet er irgendwann`() {
        paused()
        now += 8L * hour
        assertNull(playing(uri = "wecker"))
    }

    @Test
    fun `verschlafene Zeit mitten in einer langen Folge zaehlt nicht als Pause`() {
        playing(left = 50L * minute)
        now += 20L * minute
        assertEquals(30L * minute, playing(left = 30L * minute))
        // Erst lange nach dem erwarteten Ende ist der Timer überholt
        now += 8L * hour
        assertNull(playing(uri = "wecker"))
    }
}
