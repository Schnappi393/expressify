package com.spotify.expressive.data.settings

import com.spotify.expressive.data.settings.LibrarySectionType.ALBUMS
import com.spotify.expressive.data.settings.LibrarySectionType.FOLLOWS
import com.spotify.expressive.data.settings.LibrarySectionType.LIKED_AND_EPISODES
import com.spotify.expressive.data.settings.LibrarySectionType.PLAYLISTS
import com.spotify.expressive.data.settings.LibrarySectionType.PODCASTS
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySectionOrderTest {

    @Test
    fun albumsFollowThePlaylistsInOrdersFromOlderVersions() {
        assertEquals(
            listOf(LIKED_AND_EPISODES, PLAYLISTS, ALBUMS, FOLLOWS, PODCASTS),
            decodeLibrarySectionOrder("LIKED_AND_EPISODES,PLAYLISTS,FOLLOWS,PODCASTS"),
        )
        assertEquals(
            listOf(PODCASTS, PLAYLISTS, ALBUMS, LIKED_AND_EPISODES, FOLLOWS),
            decodeLibrarySectionOrder("PODCASTS,PLAYLISTS,LIKED_AND_EPISODES,FOLLOWS"),
        )
        assertEquals(
            listOf(FOLLOWS, LIKED_AND_EPISODES, PODCASTS, PLAYLISTS, ALBUMS),
            decodeLibrarySectionOrder("FOLLOWS,LIKED_AND_EPISODES,PODCASTS,PLAYLISTS"),
        )
    }

    @Test
    fun ownOrderWithAlbumsIsKept() {
        val own = listOf(ALBUMS, PODCASTS, FOLLOWS, PLAYLISTS, LIKED_AND_EPISODES)
        assertEquals(own, decodeLibrarySectionOrder(own.joinToString(",") { it.name }))
    }

    @Test
    fun missingAndUnknownEntriesDoNotHideASection() {
        val defaults = LibrarySectionType.entries.toList()
        listOf(null, "", "SPAETER_ERFUNDEN", "PODCASTS", "PLAYLISTS, PLAYLISTS").forEach { raw ->
            assertEquals("$raw", defaults, decodeLibrarySectionOrder(raw))
        }
    }
}
