package com.spotify.expressive.data.blocklist

import com.spotify.expressive.domain.model.BlockMatch
import com.spotify.expressive.domain.model.BlockedEntry
import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.model.PlayerArtistRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocklistTest {

    private val list = (1..5).map { song("s$it") }

    private fun Blocklist.match(uri: String, title: String, artist: PlayerArtistRef) =
        match(blockCandidateOf(uri, title, listOf(artist)))

    @Test
    fun `gesperrter Song wird auch unter anderer ID erkannt`() {
        val blocked = Blocklist(blockedSongs("a"))
        assertTrue(blocked.blocks(song("a")))
        assertTrue(blocked.blocks(song("single", name = "Song a", artist = "Band a")))
        assertFalse("gleicher Titel, anderer Künstler", blocked.blocks(song("cover", name = "Song a", artist = "Band b")))
        assertFalse(blocked.blocks(song("b")))
    }

    @Test
    fun `Künstler zählt über die ID, nur ohne ID über den Namen`() {
        val blocked = blocklistOf(blockedArtist("Nova"))
        assertEquals(BlockMatch.BLOCKED, blocked.match("spotify:track:x", "X", PlayerArtistRef("id-Nova", "Nova")))
        assertEquals(BlockMatch.NONE, blocked.match("spotify:track:x", "X", PlayerArtistRef("andere", "Nova")))
        assertEquals(BlockMatch.UNSURE, blocked.match("spotify:track:x", "X", PlayerArtistRef("", "nova")))
    }

    @Test
    fun `mitwirkender Künstler zählt auch`() {
        val duet = song("d").copy(artists = listOf("Band d", "Nova"), artistIds = listOf("id-Band d", "id-Nova"))
        assertTrue(blocklistOf(blockedArtist("Nova")).blocks(duet))
    }

    @Test
    fun `Folgen und lokale Dateien lassen sich nicht sperren`() {
        val blocked = blocklistOf(blockedArtist("Nova"))
        listOf("spotify:episode:x", "spotify:local:Nova::X:200", "spotify:ad:x").forEach { uri ->
            assertEquals(uri, BlockMatch.NONE, blocked.match(uri, "X", PlayerArtistRef("id-Nova", "Nova")))
        }
    }

    @Test
    fun `alle Sperren eines Songs werden gefunden`() {
        val blocked = Blocklist(blockedSongs("a", "b") + blockedArtist("Band a"))
        assertEquals(listOf("SONG:a", "ARTIST:id-Band a"), blocked.entriesFor(song("a").blockCandidate()).map { it.key })
        assertEquals(emptyList<BlockedEntry>(), blocked.entriesFor(song("c").blockCandidate()))
    }

    @Test
    fun `Restzeit zählt den angebrochenen Tag mit`() {
        val day = BlockedEntry.DAY_MS
        val entry = blockedSongs("a", untilMs = 30 * day).single()
        assertEquals(30, entry.daysLeft(0L))
        assertEquals(30, entry.daysLeft(1L))
        assertEquals(1, entry.daysLeft(30 * day - 1))
        assertTrue(entry.isActiveAt(30 * day - 1))
        assertFalse(entry.isActiveAt(30 * day))
        assertNull(blockedSongs("a").single().daysLeft(0L))
    }

    @Test
    fun `ohne Sperren bleibt die Liste dieselbe`() {
        val playable = Blocklist.EMPTY.playable(list, startIndex = 3, isStartChosen = false)
        assertSame(list, playable.tracks)
        assertEquals(3, playable.startIndex)
    }

    @Test
    fun `Startindex zeigt nach dem Herausnehmen auf denselben Song`() {
        val playable = Blocklist(blockedSongs("s1", "s3")).playable(list, startIndex = 3, isStartChosen = true)
        assertEquals(listOf("s2", "s4", "s5"), playable.tracks.map { it.id })
        assertEquals("s4", playable.tracks[playable.startIndex].id)
    }

    @Test
    fun `angetippter Song bleibt auch gesperrt drin`() {
        val playable = Blocklist(blockedSongs("s1", "s3")).playable(list, startIndex = 2, isStartChosen = true)
        assertEquals(listOf("s2", "s3", "s4", "s5"), playable.tracks.map { it.id })
        assertEquals("s3", playable.tracks[playable.startIndex].id)
    }

    @Test
    fun `gesperrter Startsong einer Liste rückt zum nächsten spielbaren`() {
        val middle = Blocklist(blockedSongs("s2", "s3")).playable(list, startIndex = 1, isStartChosen = false)
        assertEquals("s4", middle.tracks[middle.startIndex].id)
        val end = Blocklist(blockedSongs("s4", "s5")).playable(list, startIndex = 3, isStartChosen = false)
        assertEquals("s1", end.tracks[end.startIndex].id)
    }

    @Test
    fun `ganz gesperrte Liste ist leer`() {
        val all = Blocklist(blockedSongs("s1", "s2", "s3", "s4", "s5"))
        assertTrue(all.playable(list, startIndex = 2, isStartChosen = false).tracks.isEmpty())
        assertEquals(listOf("s3"), all.playable(list, startIndex = 2, isStartChosen = true).tracks.map { it.id })
        assertTrue(all.playable(emptyList(), startIndex = 0, isStartChosen = false).tracks.isEmpty())
    }
}
