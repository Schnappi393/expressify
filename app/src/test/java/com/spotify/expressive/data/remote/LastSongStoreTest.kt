package com.spotify.expressive.data.remote

import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LastSongStoreTest {

    private val playing = PlayerUiState(
        trackUri = "spotify:track:a",
        trackId = "a",
        title = "Titel \"mit\" Zeichen\n",
        artist = "Eins, Zwei",
        artistRefs = listOf(PlayerArtistRef("1", "Eins"), PlayerArtistRef("2", "Zwei")),
        album = "Album",
        albumUri = "spotify:album:x",
        coverUrl = "https://example.com/a",
        isPaused = false,
        playbackPosition = 60_000L,
        duration = 200_000L,
        isShuffling = true,
        repeatMode = RepeatMode.ALL,
        engine = PlaybackEngine.APP_REMOTE,
        positionTimestamp = 5_000L,
    )

    @Test
    fun `song comes back paused and unconfirmed`() {
        val restored = decodeLastSong(encodeLastSong(playing))!!
        assertEquals(playing.copy(isPaused = true, engine = PlaybackEngine.NONE, positionTimestamp = 0L), restored)
        assertTrue(restored.isRemembered)
        assertFalse(playing.isRemembered)
    }

    @Test
    fun `podcast episode keeps its show`() {
        val episode = playing.copy(isPodcastEpisode = true, podcastShowName = "Show", podcastShowId = "s")
        val restored = decodeLastSong(encodeLastSong(episode))!!
        assertTrue(restored.isPodcastEpisode)
        assertEquals("Show" to "s", restored.podcastShowName to restored.podcastShowId)
    }

    @Test
    fun `finished song starts from the beginning`() {
        assertEquals(0L, decodeLastSong(encodeLastSong(playing.copy(playbackPosition = 199_500L)))!!.playbackPosition)
    }

    @Test
    fun `missing or damaged data is ignored`() {
        listOf(null, "", "{", "[]", "{}", """{"uri":"","title":"x"}""", """{"uri":"spotify:track:a"}""").forEach {
            assertNull(decodeLastSong(it))
        }
    }

    @Test
    fun `only the position is no reason to save again`() {
        assertEquals(playing.withoutPosition(), playing.copy(playbackPosition = 9L, positionTimestamp = 9L).withoutPosition())
        assertNotEquals(playing.withoutPosition(), playing.copy(isPaused = true).withoutPosition())
    }
}
