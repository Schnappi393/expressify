package com.spotify.expressive.data.blocklist

import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.PlayerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedSongRulesTest {

    private val rules = BlockedSongRules()
    private val blocked = Blocklist(blockedSongs("x", "y"))
    private var nowMs = 1_000_000L

    private fun moment(id: String, isPlaying: Boolean = true, canSkipNext: Boolean = true, isWebApi: Boolean = false, artistId: String = "id") =
        SongMoment("spotify:track:$id", "Song $id", listOf(PlayerArtistRef(artistId, "Band $id")), isPlaying, canSkipNext, isWebApi)

    /** Der Song erscheint, läuft kurz und wird dann beurteilt; er endet erst in drei Minuten. */
    private fun play(id: String, canSkipNext: Boolean = true): SkipStep {
        val moment = moment(id, canSkipNext = canSkipNext)
        nowMs += 1_000L
        rules.onState(moment, endsAtMs = nowMs + 180_000L, nowMs)
        nowMs += rules.waitMs(moment, nowMs).coerceAtLeast(0L)
        return rules.onSong(moment, blocked.blocks(song(id)), nowMs)
    }

    private fun waitFor(moment: SongMoment): Long {
        rules.onState(moment, null, nowMs)
        return rules.waitMs(moment, nowMs)
    }

    @Test
    fun `jeder Auftritt löst nur einen Sprung aus`() {
        assertEquals(SkipStep.NONE, play("a"))
        assertEquals(SkipStep.NEXT, play("x"))
        assertEquals("verspätete Meldung", SkipStep.NONE, play("x"))
        assertEquals(SkipStep.NONE, play("b"))
        nowMs += 180_000L
        assertEquals("neuer Auftritt", SkipStep.NEXT, play("x"))
    }

    @Test
    fun `zurück geht an gesperrten Songs weiter zurück`() {
        listOf("a", "x", "y", "b").forEach { play(it) }
        rules.onSkipPressed(isBack = true, nowMs)
        assertEquals(SkipStep.PREVIOUS, play("y"))
        assertEquals(SkipStep.PREVIOUS, play("x"))
        assertEquals(SkipStep.NONE, play("a"))
        assertEquals("danach wieder vorwärts", SkipStep.NEXT, play("x"))
    }

    @Test
    fun `zurück am Kopfhörer verrät sich durch den Weg`() {
        listOf("a", "x", "b").forEach { play(it) }
        nowMs += 20_000L
        assertEquals(SkipStep.PREVIOUS, play("x"))
        assertEquals(SkipStep.NONE, play("a"))
    }

    @Test
    fun `zurück und gleich wieder vor bleibt nicht hängen`() {
        listOf("a", "x", "b").forEach { play(it) }
        rules.onSkipPressed(isBack = true, nowMs)
        assertEquals(SkipStep.PREVIOUS, play("x"))
        assertEquals(SkipStep.NONE, play("a"))
        // „Weiter“ am Kopfhörer meldet niemand
        assertEquals(SkipStep.NEXT, play("x"))
        assertEquals(SkipStep.NONE, play("b"))
    }

    @Test
    fun `zu Ende gespielter Song führt vorwärts, auch wenn der vorletzte folgt`() {
        listOf("x", "b").forEach { play(it) }
        nowMs += 180_000L
        assertEquals(SkipStep.NEXT, play("x"))
    }

    @Test
    fun `nach fünfzehn Sprüngen ist Schluss`() {
        play("a")
        repeat(BlockedSongRules.MAX_SKIPS_IN_ROW) { assertEquals("Sprung $it", SkipStep.NEXT, play(if (it % 2 == 0) "x" else "y")) }
        assertEquals(SkipStep.STOP_TOO_MANY, play("y"))
        assertEquals("Play spielt ihn dann", SkipStep.NONE, play("y"))
    }

    @Test
    fun `ein spielbarer Song setzt den Zähler zurück, Werbung nicht`() {
        repeat(10) { play(if (it % 2 == 0) "x" else "y") }
        val ad = SongMoment("spotify:ad:1", "", emptyList(), isPlaying = true, canSkipNext = false, isWebApi = false)
        rules.onState(ad, null, nowMs)
        assertEquals(SkipStep.NONE, rules.onSong(ad, isBlocked = false, nowMs))
        repeat(5) { assertEquals(SkipStep.NEXT, play(if (it % 2 == 0) "x" else "y")) }
        assertEquals(SkipStep.STOP_TOO_MANY, play("y"))
        play("a")
        assertEquals(SkipStep.NEXT, play("x"))
    }

    @Test
    fun `am Ende der Liste wird angehalten`() {
        play("a")
        assertEquals(SkipStep.STOP_NO_NEXT, play("x", canSkipNext = false))
        assertEquals(SkipStep.NONE, play("x", canSkipNext = false))
    }

    @Test
    fun `angetippter Song läuft genau einmal`() {
        rules.onStarted(song("x").blockCandidate(), shownUri = "spotify:track:a", nowMs)
        assertEquals(SkipStep.NONE, play("x"))
        play("b")
        nowMs += 200_000L
        assertEquals(SkipStep.NEXT, play("x"))
    }

    @Test
    fun `der Wunsch gilt auch, wenn Spotify eine andere ID meldet`() {
        rules.onStarted(song("x2", name = "Song x", artist = "Band x").blockCandidate(), null, nowMs)
        assertEquals(SkipStep.NONE, play("x"))
    }

    @Test
    fun `ein alter Wunsch verfällt und ein neuer Start ersetzt ihn`() {
        rules.onStarted(song("x").blockCandidate(), null, nowMs)
        nowMs += 61_000L
        assertEquals(SkipStep.NEXT, play("x"))
        rules.onStarted(song("y").blockCandidate(), null, nowMs)
        rules.onStarted(null, null, nowMs)
        assertEquals(SkipStep.NEXT, play("y"))
    }

    @Test
    fun `eingereihter Song läuft einmal, auch viel später`() {
        rules.onQueued(song("x").blockCandidate())
        play("a")
        nowMs += 600_000L
        assertEquals(SkipStep.NONE, play("x"))
        play("b")
        nowMs += 200_000L
        assertEquals(SkipStep.NEXT, play("x"))
    }

    @Test
    fun `eine neue Sperre schlägt den älteren Wunsch`() {
        rules.onStarted(song("x").blockCandidate(), null, nowMs)
        rules.onQueued(song("x").blockCandidate())
        assertEquals(SkipStep.NONE, play("x"))
        rules.onBlocked(Blocklist(blockedSongs("x")))
        assertEquals(SkipStep.NEXT, play("x"))
    }

    @Test
    fun `in der Pause passiert nichts`() {
        val paused = moment("x", isPlaying = false)
        rules.onState(paused, null, nowMs)
        assertEquals(SkipStep.NONE, rules.onSong(paused, isBlocked = true, nowMs))
    }

    @Test
    fun `ein Song, der nicht mehr zu sehen ist, wird nicht übersprungen`() {
        rules.onState(moment("x"), null, nowMs)
        rules.onState(moment("a"), null, nowMs)
        assertEquals(SkipStep.NONE, rules.onSong(moment("x"), isBlocked = true, nowMs))
    }

    @Test
    fun `Wartezeiten passen zur Lage`() {
        assertEquals(BlockedSongRules.SETTLE_MS, waitFor(moment("a")))
        assertEquals(BlockedSongRules.NO_NEXT_MS, waitFor(moment("b", canSkipNext = false)))
        assertEquals(BlockedSongRules.SILENT_DEVICE_MS, waitFor(moment("c", isWebApi = true, artistId = "")))

        rules.onStarted(null, shownUri = "spotify:track:d", nowMs)
        assertEquals("der alte Song steht noch da", BlockedSongRules.STARTED_MS, waitFor(moment("d")))
        assertEquals(BlockedSongRules.SETTLE_MS, waitFor(moment("e")))

        rules.onState(moment("e", isPlaying = false), null, nowMs)
        nowMs += 60_000L
        assertEquals("nach langer Pause", BlockedSongRules.RESUMED_MS, waitFor(moment("e")))
    }

    @Test
    fun `im Netz nochmal gemeldeter alter Song wartet länger`() {
        val skipped = moment("x", isWebApi = true)
        nowMs += waitFor(skipped)
        assertEquals(SkipStep.NEXT, rules.onSong(skipped, isBlocked = true, nowMs))
        rules.onState(moment("a", isWebApi = true), null, nowMs)
        assertEquals(BlockedSongRules.STALE_MS, waitFor(skipped))
    }

    @Test
    fun `nur bestätigte Songs zählen`() {
        val running = PlayerUiState(
            trackUri = "spotify:track:x", title = "Song x", artist = "Band x", duration = 200_000L,
            engine = PlaybackEngine.APP_REMOTE, positionTimestamp = 5L, isPaused = false,
        )
        assertTrue(checkNotNull(running.toSongMoment()).isPlaying)
        assertEquals(listOf(PlayerArtistRef("", "Band x")), running.toSongMoment()?.artists)
        assertNull("vorweggenommen", running.copy(positionTimestamp = 0L).toSongMoment())
        assertNull("nur gemerkt", running.copy(engine = PlaybackEngine.NONE).toSongMoment())
        assertFalse(checkNotNull(running.copy(isPaused = true).toSongMoment()).isPlaying)
        assertEquals(200_005L, running.endsAtMs())
        assertNotNull(running.copy(isPaused = true).endsAtMs())
        assertNull("fast vorbei", running.copy(playbackPosition = 190_000L).endsAtMs())
    }
}
