package com.spotify.expressive.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyConfigTest {

    @Test
    fun normalizeClientIdTrimsAndLowercases() {
        assertEquals(
            "0123456789abcdef0123456789abcdef",
            SpotifyConfig.normalizeClientId("  0123456789ABCDEF0123456789abcdef \n"),
        )
    }

    @Test
    fun isValidClientIdAccepts32HexCharsOnly() {
        assertTrue(SpotifyConfig.isValidClientId("0123456789abcdef0123456789abcdef"))
        assertTrue(SpotifyConfig.isValidClientId("  0123456789ABCDEF0123456789ABCDEF  "))

        assertFalse(SpotifyConfig.isValidClientId(""))
        assertFalse(SpotifyConfig.isValidClientId("   "))
        assertFalse(SpotifyConfig.isValidClientId("0123456789abcdef0123456789abcde"))
        assertFalse(SpotifyConfig.isValidClientId("0123456789abcdef0123456789abcdef0"))
        assertFalse(SpotifyConfig.isValidClientId("0123456789abcdef0123456789abcdeg"))
        assertFalse(SpotifyConfig.isValidClientId("https://developer.spotify.com/dashboard"))
    }
}
