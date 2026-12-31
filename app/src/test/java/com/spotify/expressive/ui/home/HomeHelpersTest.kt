package com.spotify.expressive.ui.home

import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.PodcastEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeHelpersTest {

    @Test
    fun computeTimeOfDayGreeting_coversAllPeriods() {
        assertEquals(DayPeriod.MORNING, computeTimeOfDayGreeting(7).period)
        assertEquals(DayPeriod.MIDDAY, computeTimeOfDayGreeting(12).period)
        assertEquals(DayPeriod.AFTERNOON, computeTimeOfDayGreeting(16).period)
        assertEquals(DayPeriod.EVENING, computeTimeOfDayGreeting(19).period)
        assertEquals(DayPeriod.NIGHT, computeTimeOfDayGreeting(23).period)
        assertEquals(DayPeriod.NIGHT, computeTimeOfDayGreeting(2).period)
    }

    @Test
    fun buildContinueListeningItems_respectsActiveFilterTab() {
        val playlist = Playlist(
            id = "p1",
            uri = "spotify:playlist:p1",
            name = "Focus",
            description = "",
            imageUrl = null,
            ownerId = "u",
            ownerName = "Me",
            trackCount = 12,
        )
        val episode = PodcastEpisode(
            id = "e1",
            uri = "spotify:episode:e1",
            name = "Folge 1",
            description = null,
            htmlDescription = null,
            durationMs = 3600_000L,
            releaseDate = null,
            imageUrl = null,
            resumePositionMs = 120_000L,
            showId = "s1",
            showName = "Show",
        )

        val allItems = buildContinueListeningItems(
            recentPlaylists = listOf(playlist),
            playlistTimestamps = mapOf("p1" to 5_000_000L),
            podcastEpisodes = listOf(episode),
            selectedTab = HomeFilterTab.ALL,
        )
        assertEquals(2, allItems.size)
        assertTrue(allItems.first() is ContinueListeningItem.PlaylistItem)

        val musicOnly = buildContinueListeningItems(
            recentPlaylists = listOf(playlist),
            playlistTimestamps = mapOf("p1" to 5_000_000L),
            podcastEpisodes = listOf(episode),
            selectedTab = HomeFilterTab.MUSIC,
        )
        assertEquals(1, musicOnly.size)
        assertTrue(musicOnly.first() is ContinueListeningItem.PlaylistItem)

        val podcastsOnly = buildContinueListeningItems(
            recentPlaylists = listOf(playlist),
            playlistTimestamps = mapOf("p1" to 5_000_000L),
            podcastEpisodes = listOf(episode),
            selectedTab = HomeFilterTab.PODCASTS,
        )
        assertEquals(1, podcastsOnly.size)
        assertTrue(podcastsOnly.first() is ContinueListeningItem.EpisodeItem)
    }
}
