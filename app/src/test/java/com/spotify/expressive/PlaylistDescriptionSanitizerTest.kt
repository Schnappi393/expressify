package com.spotify.expressive

import com.spotify.expressive.data.repository.sanitizePlaylistDescription
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistDescriptionSanitizerTest {

    @Test
    fun returnsEmptyForNullBlankAndLiteralNullVariants() {
        assertEquals("", (null as String?).sanitizePlaylistDescription())
        assertEquals("", "".sanitizePlaylistDescription())
        assertEquals("", "   \t\n  ".sanitizePlaylistDescription())
        assertEquals("", "null".sanitizePlaylistDescription())
        assertEquals("", "NULL".sanitizePlaylistDescription())
        assertEquals("", "  Null  ".sanitizePlaylistDescription())
    }

    @Test
    fun decodesCommonHtmlEntitiesAndStripsTags() {
        assertEquals(
            "Rock & Roll '26 \"Best\"",
            "Rock &amp; Roll &#x27;26 &quot;Best&quot;".sanitizePlaylistDescription(),
        )
        assertEquals(
            "It's a vibe",
            "It&#39;s a vibe".sanitizePlaylistDescription(),
        )
        assertEquals(
            "Folge mir auf Spotify",
            "Folge mir auf <a href=\"https://open.spotify.com\">Spotify</a>".sanitizePlaylistDescription(),
        )
    }

    @Test
    fun preservesNormalTextAndEmojis() {
        assertEquals(
            "Late Night Drives 🌙🔥",
            "  Late Night Drives 🌙🔥  ".sanitizePlaylistDescription(),
        )
    }

    @Test
    fun stripsTagsThatLeaveOnlyLiteralNull() {
        assertEquals("", "<b>null</b>".sanitizePlaylistDescription())
    }
}
