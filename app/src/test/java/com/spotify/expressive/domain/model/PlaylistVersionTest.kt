package com.spotify.expressive.domain.model

import com.spotify.expressive.domain.model.PlaylistVersionComparison.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistVersionTest {

    private fun track(id: String) = Track(
        id = id,
        uri = "spotify:track:$id",
        name = "Song $id",
        artists = listOf("Band"),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = 1_000L,
    )

    private fun tracks(ids: String) = ids.map { track(it.toString()) }

    private fun compare(version: String, today: String) = PlaylistVersionComparer(tracks(today))
        .compare(PlaylistVersion(id = 1, savedAt = 0, name = "Sommer", snapshotId = null, tracks = tracks(version)))

    private val PlaylistVersionComparison.missingIds get() = missing.joinToString("") { it.id }

    @Test
    fun identicalContentIsTheCurrentVersion() {
        assertEquals(PlaylistVersionComparison(Kind.SAME), compare(version = "abca", today = "abca"))
        assertEquals(PlaylistVersionComparison(Kind.SAME), compare(version = "", today = ""))
    }

    @Test
    fun onlyReorderedSongsAreNeitherMissingNorNew() {
        assertEquals(PlaylistVersionComparison(Kind.OTHER_ORDER), compare(version = "abc", today = "cab"))
        assertEquals(PlaylistVersionComparison(Kind.OTHER_ORDER), compare(version = "aabc", today = "abac"))
    }

    @Test
    fun missingSongsKeepTheirOrderAndNewOnesAreCounted() {
        val comparison = compare(version = "abcde", today = "xbydz")
        assertEquals(Kind.OTHER_SONGS, comparison.kind)
        assertEquals("ace", comparison.missingIds)
        assertEquals(3, comparison.newCount)
    }

    @Test
    fun aSongIsMissingOnlyWhenNoCopyIsLeft() {
        assertEquals(PlaylistVersionComparison(Kind.OTHER_COPIES), compare(version = "aab", today = "ab"))
        assertEquals(PlaylistVersionComparison(Kind.OTHER_COPIES), compare(version = "ab", today = "abb"))

        val allCopiesGone = compare(version = "abaca", today = "bc")
        assertEquals("Jeder fehlende Song zählt einmal", "a", allCopiesGone.missingIds)
        assertEquals(1, compare(version = "b", today = "baaa").newCount)
    }

    @Test
    fun emptySidesAreCompared() {
        val emptiedToday = compare(version = "abc", today = "")
        assertEquals("abc", emptiedToday.missingIds)
        assertEquals(0, emptiedToday.newCount)

        val startedEmpty = compare(version = "", today = "abc")
        assertEquals("", startedEmpty.missingIds)
        assertEquals(3, startedEmpty.newCount)
    }

    @Test(timeout = 10_000L)
    fun twentyVeryLargeVersionsAreComparedQuickly() {
        val all = List(11_000) { track("$it") }
        val comparer = PlaylistVersionComparer(all.drop(1_000).reversed())
        repeat(20) {
            val comparison = comparer.compare(PlaylistVersion(1, 0, "Alles", null, all.take(10_000)))
            assertEquals(all.take(1_000), comparison.missing)
            assertEquals(1_000, comparison.newCount)
        }
    }

    private fun loaded(tracks: Int, received: Int, reported: Int, hasGaps: Boolean = false) = LoadedPlaylist(
        playlist = Playlist("p", "spotify:playlist:p", "Sommer", null, null, null, reported),
        tracks = List(tracks) { track("$it") },
        receivedCount = received,
        reportedCount = reported,
        hasGaps = hasGaps,
        accountId = "me",
        startedAt = 1L,
    ).isComplete

    @Test
    fun onlyAFullyDeliveredPlaylistIsComplete() {
        assertTrue(loaded(tracks = 250, received = 250, reported = 250))
        assertTrue("Lokale Dateien zeigt die App nicht an", loaded(tracks = 247, received = 250, reported = 250))
        assertTrue("Gerade hinzugefügt, Spotify liefert es noch nicht", loaded(tracks = 251, received = 250, reported = 251))
        assertTrue("Wirklich leer", loaded(tracks = 0, received = 0, reported = 0))

        assertFalse("Eine Seite fehlt", loaded(tracks = 100, received = 100, reported = 250))
        assertFalse("Aus einer Ersatzquelle", loaded(tracks = 250, received = 250, reported = 250, hasGaps = true))
        assertFalse("Leere Antwort", loaded(tracks = 0, received = 0, reported = 12))
        assertFalse("Nur lokale Dateien", loaded(tracks = 0, received = 12, reported = 12))
    }
}
