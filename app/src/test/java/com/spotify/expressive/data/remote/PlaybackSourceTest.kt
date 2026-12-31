package com.spotify.expressive.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSourceTest {

    private fun uri(n: Int) = "spotify:track:$n"
    private val songs = List(100, ::uri)
    private val list = PlaybackSource(null, songs)
    private val playlist = PlaybackSource("spotify:playlist:p", songs)

    @Test
    fun playlistContinuesAtTheCurrentSong() {
        val request = playlist.requestAt(uri(60), 28_000L, maxTracks = 80)!!
        assertEquals("spotify:playlist:p", request.contextUri)
        assertEquals(uri(60), request.offset?.uri)
        assertEquals(28_000L, request.positionMs)
        assertNull(request.uris)
    }

    @Test
    fun songListKeepsSongsBeforeAndAfter() {
        val request = list.requestAt(uri(60), 0L, maxTracks = 30)!!
        assertEquals(30, request.uris?.size)
        assertEquals(uri(60), request.uris!![request.offset!!.position!!])
        assertEquals(uri(59), request.uris!![request.offset!!.position!! - 1])
        assertNull(request.positionMs)
    }

    @Test
    fun unsupportedContextFallsBackToTheSongs() {
        val request = PlaybackSource("spotify:artist:a", songs).requestAt(uri(0), 0L, maxTracks = 80)!!
        assertNull(request.contextUri)
        assertEquals(0, request.offset?.position)
    }

    @Test
    fun foreignOrSingleSongIsNotRestarted() {
        assertNull(playlist.requestAt("spotify:track:fremd", 0L, 80))
        assertNull(PlaybackSource(null, listOf(uri(1))).requestAt(uri(1), 0L, 80))
    }

    @Test
    fun recognizesLostQueue() {
        assertTrue(list.isQueueLost(uri(1), null, emptyList()))
        assertTrue(list.isQueueLost(uri(1), null, listOf(uri(1), uri(1))))
        assertTrue(list.isQueueLost(uri(1), "spotify:track:1", listOf("spotify:track:fremd")))
        assertFalse(list.isQueueLost(uri(1), null, listOf(uri(2))))
        assertFalse(list.isQueueLost(uri(1), "spotify:playlist:andere", listOf("spotify:track:fremd")))
    }

    @Test
    fun neighborsSkipUnplayableSongsAndStopAtTheEnds() {
        val source = PlaybackSource(null, listOf(uri(1), "spotify:local:x", uri(2)))
        assertEquals(uri(2), source.neighbor(uri(1), 1))
        assertEquals(uri(1), source.neighbor(uri(2), -1))
        assertNull(source.neighbor(uri(2), 1))
        assertNull(source.neighbor(uri(1), -1))
        assertNull(source.neighbor("spotify:track:fremd", 1))
    }

    @Test
    fun followingSongsStartAfterTheCurrentOne() {
        assertEquals(listOf(uri(5), uri(6)), list.following(uri(4), 2))
        assertEquals(emptyList<String>(), list.following(uri(99), 5))
        assertEquals(emptyList<String>(), list.following(null, 5))
    }

    @Test
    fun onlyRealPlaylistsStartAsContext() {
        assertEquals(uri(3), playlist.contextRequestAt(uri(3), 0L)?.offset?.uri)
        assertNull(list.contextRequestAt(uri(3), 0L))
        assertNull(playlist.contextRequestAt("spotify:track:fremd", 0L))
    }
}
