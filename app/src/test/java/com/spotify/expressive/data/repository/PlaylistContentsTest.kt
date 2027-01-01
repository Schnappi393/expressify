package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.PlaylistMatch
import com.spotify.expressive.domain.repository.PlaylistTrackChangeEvent
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistContentsTest {

    private fun track(id: String, name: String = "Song $id", artist: String = "Band") = Track(
        id = id,
        uri = "spotify:track:$id",
        name = name,
        artists = listOf(artist),
        albumName = "Album",
        albumUri = null,
        imageUrl = null,
        durationMs = 1_000L,
    )

    private fun playlist(snapshotId: String?, trackCount: Int) = Playlist(
        id = "p",
        uri = "spotify:playlist:p",
        name = "Liste",
        description = null,
        imageUrl = null,
        ownerName = "Ich",
        trackCount = trackCount,
        ownerId = "me",
        snapshotId = snapshotId,
    )

    private fun contentsOf(vararg tracks: Track, snapshotId: String = "s0", hidden: Int = 0) = PlaylistContents(
        snapshotId = snapshotId,
        uris = tracks.map { it.uri },
        recordings = tracks.map { it.recordingKey().orEmpty() },
        hiddenCount = hidden,
    )

    private fun added(track: Track, snapshotId: String?) =
        PlaylistTrackChangeEvent("p", track.uri, added = true, track = track, snapshotId = snapshotId)

    private fun removed(track: Track, snapshotId: String?) =
        PlaylistTrackChangeEvent("p", track.uri, added = false, snapshotId = snapshotId)

    @Test
    fun sameAddressAndSameRecordingAreRecognized() {
        val contents = contentsOf(track("1", "Midnight City", "M83"))
        assertEquals(PlaylistMatch.SAME_SONG, contents.reasonFor(track("1")))
        assertEquals(PlaylistMatch.SAME_RECORDING, contents.reasonFor(track("2", "midnight city!", "M83")))
        assertNull(contents.reasonFor(track("3", "Midnight City", "Coverband")))
        assertNull("Titel ohne Künstler sagt nichts aus", contentsOf(track("4", "Intro", "")).reasonFor(track("5", "Intro", "")))
    }

    @Test
    fun unchangedPlaylistStaysCurrentAndForeignChangeDoesNot() {
        val contents = contentsOf(track("1"))
        assertTrue(contents.isCurrent(playlist("s0", 1)))
        assertFalse(contents.isCurrent(playlist("s1", 1)))
        assertFalse("ohne Stand lässt sich nichts vergleichen", contents.isCurrent(playlist(null, 1)))
        assertFalse(contentsOf(track("1"), snapshotId = "").isCurrent(playlist("", 1)))
    }

    @Test
    fun ownAddIsKnownBeforeAndAfterSpotifyReportsTheNewState() {
        val contents = contentsOf(track("1"), hidden = 2).withChange(added(track("2"), "s1"))
        assertEquals(PlaylistMatch.SAME_SONG, contents.reasonFor(track("2")))
        assertTrue("Liste noch mit altem Stand", contents.isCurrent(playlist("s0", 4)))
        assertTrue("Liste mit neuem Stand", contents.isCurrent(playlist("s1", 4)))
    }

    @Test
    fun foreignChangeJustBeforeTheOwnOneIsNoticedByTheSongCount() {
        val contents = contentsOf(track("1")).withChange(added(track("2"), "s2"))
        assertFalse(contents.isCurrent(playlist("s2", 3)))
    }

    @Test
    fun ownChangeIsOnlyCarriedOverFromAKnownState() {
        val contents = contentsOf(track("1")).withChange(added(track("2"), "s1"))
        fun follows(previous: String?) = contents.isStateBefore(added(track("3"), "s2").copy(previousSnapshotId = previous))
        assertTrue("nach der eigenen Änderung", follows("s1"))
        assertTrue("Liste noch mit altem Stand", follows("s0"))
        assertFalse("am PC geändert", follows("fremd"))
        assertFalse("unbekannt", follows(null))
        assertFalse(contentsOf(track("1"), snapshotId = "").isStateBefore(added(track("2"), "s1").copy(previousSnapshotId = "")))
    }

    @Test
    fun ownChangeWithoutReportedStateNeedsReloadingLater() {
        val contents = contentsOf(track("1")).withChange(added(track("2"), snapshotId = null))
        assertFalse(contents.isCurrent(playlist("s1", 2)))
    }

    @Test
    fun removingDropsEveryCopyButKeepsOtherVersions() {
        val album = track("1", "Lied", "Band")
        val single = track("2", "Lied", "Band")
        val contents = contentsOf(album, single, album).withChange(removed(album, "s1"))
        assertEquals(listOf(single.uri), contents.uris)
        assertEquals(PlaylistMatch.SAME_RECORDING, contents.reasonFor(album))
        assertTrue(contents.isCurrent(playlist("s1", 1)))
        assertNull(contents.withChange(removed(single, "s2")).reasonFor(album))
    }

    @Test
    fun contentsSurviveStorageAndUnknownFields() {
        val json = Json { ignoreUnknownKeys = true }
        val contents = contentsOf(track("1"), track("2"), hidden = 1).withChange(added(track("3"), "s1"))
        assertEquals(contents, json.decodeFromString<PlaylistContents>(json.encodeToString(contents)))
        val newer = """{"snapshotId":"s0","uris":["spotify:track:1"],"somethingNew":true}"""
        assertEquals(PlaylistMatch.SAME_SONG, json.decodeFromString<PlaylistContents>(newer).reasonFor(track("1")))
    }

    @Test
    fun onlyNewSongsOnceEach() {
        val tracks = listOf(track("1"), track("2"), track("3"), track("2"))
        val existing = mapOf(0 to PlaylistMatch.SAME_SONG)
        assertEquals(listOf("2", "3"), newTracks(tracks, existing).map { it.id })
        assertTrue(newTracks(tracks.take(1), existing).isEmpty())
    }
}
