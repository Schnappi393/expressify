package com.spotify.expressive

import com.spotify.expressive.data.SpotifyConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun spotifyConfig_resolvesImageUriAndTrackId() {
        assertEquals(
            "https://i.scdn.co/image/ab67616d0000b273123456",
            SpotifyConfig.imageUriToUrl("spotify:image:ab67616d0000b273123456"),
        )
        assertEquals(
            "4uLU6hMCjMI75M1A2tKUQC",
            SpotifyConfig.idFromUri("spotify:track:4uLU6hMCjMI75M1A2tKUQC"),
        )
        assertTrue(SpotifyConfig.SCOPES.contains("user-read-playback-state"))
    }
}
