package com.spotify.expressive

import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.system.detectNewPodcastEpisodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastMonitorLogicTest {

    private fun episode(id: String) = PodcastEpisode(
        id = id,
        uri = "spotify:episode:$id",
        name = "Episode $id",
        description = null,
        htmlDescription = null,
        durationMs = 1_800_000L,
        releaseDate = "2026-05-10",
        imageUrl = null,
    )

    @Test
    fun seedsBaselineWithoutNotifyingAndDetectsSubsequentNewEpisode() {
        val latest = mapOf("show1" to episode("ep1"))
        val (firstRunNew, firstSeen) = detectNewPodcastEpisodes(latest, emptyMap())
        assertTrue(firstRunNew.isEmpty())
        assertEquals("ep1", firstSeen["show1"])

        val updated = mapOf("show1" to episode("ep2"))
        val (secondRunNew, secondSeen) = detectNewPodcastEpisodes(updated, firstSeen)
        assertEquals(1, secondRunNew.size)
        assertEquals("ep2", secondRunNew.first().id)
        assertEquals("ep2", secondSeen["show1"])
    }
}
