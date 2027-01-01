package com.spotify.expressive.ui.player

import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.QueueState
import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavableQueueTest {

    private fun track(uri: String) = Track(
        id = uri.substringAfterLast(':'),
        uri = uri,
        name = uri,
        artists = listOf("Band"),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = 1L,
    )

    private fun songs(vararg ids: String) = ids.map { track("spotify:track:$it") }

    private fun playing(uri: String?) = PlayerUiState(
        trackUri = uri,
        title = "Läuft",
        artist = "Band",
        engine = PlaybackEngine.APP_REMOTE,
    )

    private val SavableQueue.ids get() = tracks.map { it.id }

    @Test
    fun currentSongComesFirstAndTheOrderStays() {
        val saved = savableQueue(
            playing("spotify:track:a"),
            QueueState(currentlyPlaying = songs("a").single(), queue = songs("c", "b", "d")),
        )
        assertEquals(listOf("a", "c", "b", "d"), saved.ids)
        assertTrue(saved.startsWithCurrent)
        assertEquals(4, saved.totalCount)
    }

    @Test
    fun shownSongWinsOverAnOutdatedQueue() {
        // Der Song ist schon weitergesprungen, die Warteschlange kennt noch den alten Stand
        val saved = savableQueue(
            playing("spotify:track:b"),
            QueueState(currentlyPlaying = songs("a").single(), queue = songs("b", "c")),
        )
        assertEquals(listOf("b", "c"), saved.ids)
        assertEquals("Läuft", saved.tracks.first().name)
        assertTrue(saved.startsWithCurrent)
    }

    @Test
    fun localFilesAdsAndRepeatsAreLeftOut() {
        val mixed = listOf(
            track("spotify:local:Band:Album:Lied:200"),
            track("spotify:track:b"),
            track("spotify:ad:x"),
            track("spotify:track:a"),
            track("spotify:track:b"),
            track("spotify:episode:e"),
            track(""),
        )
        val saved = savableQueue(playing("spotify:track:a"), QueueState(currentlyPlaying = null, queue = mixed))
        assertEquals(listOf("a", "b", "e"), saved.ids)

        val duringAd = savableQueue(playing("spotify:ad:x"), QueueState(currentlyPlaying = null, queue = mixed))
        assertEquals(listOf("b", "a", "e"), duringAd.ids)
        assertFalse("Werbung ist nicht der erste Song", duringAd.startsWithCurrent)
    }

    @Test
    fun rememberedSongIsNotCalledTheRunningOne() {
        val remembered = PlayerUiState(trackUri = "spotify:track:a", title = "Zuletzt", engine = PlaybackEngine.NONE)
        val saved = savableQueue(remembered, QueueState(queue = songs("b")))
        assertEquals(listOf("a", "b"), saved.ids)
        assertFalse(saved.startsWithCurrent)
    }

    @Test
    fun emptyAndVeryLongQueues() {
        assertTrue(savableQueue(PlayerUiState(), QueueState()).tracks.isEmpty())
        assertEquals(listOf("a"), savableQueue(PlayerUiState(), QueueState(currentlyPlaying = songs("a").single())).ids)
        assertTrue(savableQueue(playing("spotify:local:x"), QueueState()).tracks.isEmpty())

        val long = List(1500) { track("spotify:track:$it") }
        val saved = savableQueue(playing("spotify:track:0"), QueueState(currentlyPlaying = long.first(), queue = long.drop(1)))
        assertEquals(long.take(1000), saved.tracks)
        assertEquals(1500, saved.totalCount)
    }
}
