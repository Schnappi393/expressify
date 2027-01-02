package com.spotify.expressive.data.blocklist

import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.PlayerUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Der Beobachter an einem nachgestellten Player; die Uhr läuft nur über [advance]. */
class BlockedSongGuardTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val clock = MutableStateFlow(1_000_000L)
    private val blocklist = MutableStateFlow(Blocklist.EMPTY)

    private var songs = listOf("a", "x", "b")
    private var index = 0
    private var engine = PlaybackEngine.APP_REMOTE
    private val state = MutableStateFlow(PlayerUiState())
    private val commands = mutableListOf<String>()
    private var onNext: () -> Unit = { show((index + 1) % songs.size) }
    private var onPrevious: () -> Unit = { show(maxOf(index - 1, 0)) }
    private var artistLookups = 0
    private var artistId = "id"
    private var isAlarmRinging = false

    private val guard = BlockedSongGuard(
        playerState = state,
        blocklist = blocklist,
        skipNext = { commands += "next"; onNext() },
        skipPrevious = { commands += "previous"; onPrevious() },
        pause = { commands += "pause"; state.value = state.value.copy(isPaused = true) },
        loadArtists = { artistLookups++; listOf(PlayerArtistRef("andere", "Band x")) },
        scope = scope,
        mustKeepPlaying = { isAlarmRinging },
        nowMs = { clock.value },
        wait = { ms -> val end = clock.value + ms; clock.first { it >= end } },
        log = {},
    )

    @After
    fun tearDown() = scope.cancel()

    private fun stateOf(id: String, positionTimestamp: Long = clock.value) = PlayerUiState(
        trackUri = "spotify:track:$id",
        title = "Song $id",
        artist = "Band $id",
        artistRefs = listOf(PlayerArtistRef(artistId, "Band $id")),
        isPaused = false,
        duration = 200_000L,
        canSkipNext = true,
        engine = engine,
        positionTimestamp = positionTimestamp,
    )

    private fun show(newIndex: Int) {
        index = newIndex
        state.value = stateOf(songs[index])
    }

    private fun advance(ms: Long) = repeat((ms / 100L).toInt()) { clock.value += 100L }

    @Test
    fun `ohne Sperren hört niemand zu`() {
        show(1)
        advance(10_000L)
        assertEquals(0, state.subscriptionCount.value)
        assertEquals(emptyList<String>(), commands)

        blocklist.value = Blocklist(blockedSongs("x"))
        assertEquals(1, state.subscriptionCount.value)
        blocklist.value = Blocklist.EMPTY
        assertEquals(0, state.subscriptionCount.value)
    }

    @Test
    fun `gesperrter Song wird einmal übersprungen`() {
        blocklist.value = Blocklist(blockedSongs("x"))
        show(0)
        advance(5_000L)
        assertEquals(emptyList<String>(), commands)
        show(1)
        advance(20_000L)
        assertEquals(listOf("next"), commands)
        assertEquals("spotify:track:b", state.value.trackUri)
        assertNull(guard.notice.value)
    }

    @Test
    fun `der laufende Song wird gesperrt`() {
        show(1)
        blocklist.value = Blocklist(blockedSongs("x"))
        advance(1_000L)
        assertEquals(listOf("next"), commands)
    }

    @Test
    fun `in der Pause wartet der Sprung bis zum Weiterspielen`() {
        show(1)
        state.value = state.value.copy(isPaused = true)
        blocklist.value = Blocklist(blockedSongs("x"))
        advance(30_000L)
        assertEquals(emptyList<String>(), commands)
        state.value = state.value.copy(isPaused = false)
        advance(3_000L)
        assertEquals(listOf("next"), commands)
    }

    @Test
    fun `vorweggenommene Anzeige löst nichts aus`() {
        blocklist.value = Blocklist(blockedSongs("x"))
        show(0)
        advance(1_000L)
        guard.onListStarted()
        state.value = stateOf("x", positionTimestamp = 0L)
        advance(5_000L)
        assertEquals(emptyList<String>(), commands)
        show(1)
        advance(1_000L)
        assertEquals(listOf("next"), commands)
    }

    @Test
    fun `nach einem Start trifft der Sprung nicht den alten Song`() {
        show(1)
        blocklist.value = Blocklist(blockedSongs("x"))
        // Noch bevor der Sprung fällig ist, startet der Nutzer etwas anderes; der alte Song steht kurz weiter da
        guard.onSongChosen("spotify:track:b")
        advance(2_500L)
        show(2)
        advance(10_000L)
        assertEquals(emptyList<String>(), commands)
    }

    @Test
    fun `angetippter gesperrter Song läuft`() {
        blocklist.value = Blocklist(blockedSongs("x"))
        show(0)
        guard.onSongChosen("spotify:track:x", song("x"))
        show(1)
        advance(30_000L)
        assertEquals(emptyList<String>(), commands)
    }

    @Test
    fun `der Wunsch zählt auch, solange die Sperrliste noch lädt`() {
        guard.onSongChosen("spotify:track:x")
        advance(200L)
        blocklist.value = Blocklist(blockedSongs("x"))
        show(1)
        advance(30_000L)
        assertEquals(emptyList<String>(), commands)
    }

    @Test
    fun `die erste Sperre schlägt einen Wunsch davor`() {
        advance(60_000L)
        guard.onSongChosen("spotify:track:x")
        show(1)
        advance(5_000L)
        blocklist.value = Blocklist(blockedSongs("x"))
        advance(5_000L)
        assertEquals(listOf("next"), commands)
    }

    @Test
    fun `ganz gesperrte Liste hält nach fünfzehn Sprüngen an`() {
        songs = (1..4).map { "s$it" }
        blocklist.value = Blocklist(blockedSongs("s1", "s2", "s3", "s4"))
        show(0)
        advance(120_000L)
        assertEquals(List(BlockedSongRules.MAX_SKIPS_IN_ROW) { "next" } + "pause", commands)
        assertEquals(BlockedSongNotice.TOO_MANY, guard.notice.value)
        guard.noticeShown()
        assertNull(guard.notice.value)
    }

    @Test
    fun `der Wecker verstummt nicht, auch wenn alles gesperrt ist`() {
        isAlarmRinging = true
        songs = (1..4).map { "s$it" }
        blocklist.value = Blocklist(blockedSongs("s1", "s2", "s3", "s4"))
        show(0)
        advance(120_000L)
        assertEquals(List(BlockedSongRules.MAX_SKIPS_IN_ROW) { "next" }, commands)
        assertTrue(state.value.isPlaying)
        assertNull(guard.notice.value)
    }

    @Test
    fun `bei zwei gesperrten Songs hintereinander bleibt der zweite gemeldet`() {
        songs = (1..4).map { "s$it" }
        blocklist.value = Blocklist(blockedSongs("s1", "s2"))
        show(0)
        advance(3_600L)
        assertEquals(listOf("next", "next"), commands)
        assertEquals("spotify:track:s2", guard.skippingUri)
        advance(1_000L)
        assertNull(guard.skippingUri)
    }

    @Test
    fun `wirkungsloser Sprung wird nur einmal wiederholt`() {
        onNext = {}
        blocklist.value = Blocklist(blockedSongs("x"))
        show(1)
        advance(60_000L)
        assertEquals(listOf("next", "next", "pause"), commands)
        assertEquals(BlockedSongNotice.NO_NEXT, guard.notice.value)
    }

    @Test
    fun `nach einem Fehler wird nicht gehämmert`() {
        onNext = { throw IOException("offline") }
        blocklist.value = Blocklist(blockedSongs("x"))
        show(1)
        advance(60_000L)
        assertEquals(listOf("next"), commands)
        assertEquals(BlockedSongNotice.SKIP_FAILED, guard.notice.value)
    }

    @Test
    fun `verspätete Anzeige eines anderen Geräts führt nicht zum doppelten Sprung`() {
        engine = PlaybackEngine.WEB_API
        onNext = {}
        blocklist.value = Blocklist(blockedSongs("x"))
        show(1)
        advance(6_000L)
        // Alte Meldung, kurz der neue Song, noch einmal der alte, dann endgültig der neue
        show(2)
        advance(200L)
        show(1)
        advance(2_000L)
        show(2)
        advance(60_000L)
        assertEquals(listOf("next"), commands)
    }

    @Test
    fun `zurück am Anfang der Liste führt wieder nach vorn`() {
        songs = listOf("x", "b")
        blocklist.value = Blocklist(blockedSongs("x"))
        show(1)
        advance(5_000L)
        guard.onSkipPressed(isBack = true)
        show(0)
        advance(30_000L)
        assertEquals(listOf("previous", "next"), commands)
        assertEquals("spotify:track:b", state.value.trackUri)
    }

    @Test
    fun `nur der Name passt, Spotify kennt einen anderen Künstler`() {
        artistId = ""
        blocklist.value = blocklistOf(blockedArtist("Band x"))
        show(1)
        advance(30_000L)
        assertEquals(emptyList<String>(), commands)
        assertEquals(1, artistLookups)
    }
}
