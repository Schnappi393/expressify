package com.spotify.expressive.system

import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackWatchTest {

    private val player = MutableStateFlow(PlayerUiState())
    private val connected = MutableStateFlow(true)
    private val visible = MutableStateFlow(true)
    private val waits = mutableListOf<Long>()
    private val awake = mutableListOf<Long>()
    private val waitOver = Channel<Unit>(Channel.UNLIMITED)
    private var refreshes = 0
    private var starts = 0
    private var clock = 1_000_000L

    private val watch = PlaybackWatch(
        scope = CoroutineScope(Dispatchers.Unconfined),
        playerState = player,
        isRemoteConnected = connected,
        isAppVisible = visible,
        refresh = { refreshes++ },
        startService = { starts++ },
        keepAwake = { awake += it },
        now = { clock },
        wait = { ms ->
            waits += ms
            waitOver.receive()
            clock += ms
        },
    )

    private fun play(engine: PlaybackEngine = PlaybackEngine.APP_REMOTE, positionMs: Long = 0L) {
        player.value = PlayerUiState(
            trackUri = "a", isPaused = false, playbackPosition = positionMs, duration = 200_000L, engine = engine, positionTimestamp = clock,
        )
    }

    private fun pause() {
        player.value = player.value.copy(isPaused = true)
    }

    private fun letWaitPass(times: Int = 1) = repeat(times) { waitOver.trySend(Unit) }

    @Test
    fun nothingHappensWithoutNeed() {
        play()
        assertFalse(watch.isHeld.value)
        assertEquals(0, player.subscriptionCount.value)
        assertEquals(0, starts)
    }

    @Test
    fun holdsWhileSomeoneNeedsItAndMusicPlays() {
        watch.setNeeded("a", true)
        assertFalse("ohne Musik", watch.isHeld.value)
        play()
        assertTrue(watch.isHeld.value)
        assertEquals(1, starts)
        watch.setNeeded("b", true)
        watch.setNeeded("a", false)
        assertTrue("b braucht es noch", watch.isHeld.value)
        watch.setNeeded("b", false)
        assertFalse(watch.isHeld.value)
        assertEquals("auf dem Handy nie nachfragen oder wachhalten", 0, refreshes + awake.size + waits.size)
    }

    @Test
    fun rememberedSongDoesNotCount() {
        watch.setNeeded("a", true)
        play(engine = PlaybackEngine.NONE)
        assertFalse(watch.isHeld.value)
    }

    @Test
    fun letsGoTenMinutesAfterAPause() {
        watch.setNeeded("a", true)
        play()
        pause()
        letWaitPass(9)
        assertTrue(watch.isHeld.value)
        play()
        pause()
        letWaitPass(9)
        assertTrue("nach dem Weiterspielen zählt die Pause neu", watch.isHeld.value)
        // Eine weitere Meldung in der Pause verlängert sie nicht
        player.value = player.value.copy(title = "neu")
        letWaitPass(2)
        assertFalse(watch.isHeld.value)
        assertEquals(0, refreshes)
        play()
        assertTrue(watch.isHeld.value)
    }

    @Test
    fun startIsTriedAgainWhenTheAppOpens() {
        visible.value = false
        watch.setNeeded("a", true)
        play()
        val before = starts
        visible.value = true
        assertEquals(before + 1, starts)
    }

    @Test
    fun otherDevicesAreAskedRarelyAndOnlyInTheBackground() {
        watch.setNeeded("a", true, alsoElsewhere = true)
        play(engine = PlaybackEngine.WEB_API, positionMs = 170_000L)
        assertEquals(listOf(31_500L), waits)
        letWaitPass()
        assertEquals("in der App wird ohnehin abgefragt", 0, refreshes)
        visible.value = false
        letWaitPass(3)
        assertEquals(3, refreshes)
        assertEquals(listOf(31_500L, 5_000L, 15_000L, 60_000L, 60_000L), waits)
        assertTrue(awake.zip(waits).all { (awakeMs, waitMs) -> awakeMs > waitMs })
        // Neuer Song: wieder passend zu dessen Ende
        play(engine = PlaybackEngine.WEB_API, positionMs = 190_000L)
        assertEquals(11_500L, waits.last())
    }

    @Test
    fun givesUpWhenAnotherDeviceStaysSilent() {
        visible.value = false
        watch.setNeeded("a", true, alsoElsewhere = true)
        play(engine = PlaybackEngine.WEB_API, positionMs = 199_000L)
        letWaitPass(PlaybackWatch.MAX_OVERDUE_LOOKS)
        assertTrue(watch.isHeld.value)
        letWaitPass(5)
        assertFalse(watch.isHeld.value)
        assertEquals(PlaybackWatch.MAX_OVERDUE_LOOKS + 1, refreshes)
        // Dieselbe alte Stelle noch einmal gemeldet ändert nichts, ein neuer Song schon
        play(engine = PlaybackEngine.WEB_API, positionMs = 200_000L)
        assertFalse(watch.isHeld.value)
        play(engine = PlaybackEngine.WEB_API)
        assertTrue(watch.isHeld.value)
    }

    @Test
    fun lostConnectionToThePhoneIsNoticed() {
        visible.value = false
        watch.setNeeded("a", true)
        play()
        assertTrue(waits.isEmpty())
        connected.value = false
        letWaitPass()
        assertEquals(1, refreshes)
    }

    @Test
    fun musicOnAnotherDeviceDoesNotKeepThePhoneAwake() {
        visible.value = false
        watch.setNeeded("a", true)
        play(engine = PlaybackEngine.WEB_API)
        assertFalse(watch.isHeld.value)
        // Erst wer es ausdrücklich verlangt, etwa eine Schleife, hält die App dafür wach
        watch.setNeeded("b", true, alsoElsewhere = true)
        assertTrue(watch.isHeld.value)
        watch.setNeeded("b", false)
        assertFalse(watch.isHeld.value)
    }

    @Test
    fun waitsTenMinutesForThePhoneToReturn() {
        visible.value = false
        watch.setNeeded("a", true)
        play()
        connected.value = false
        letWaitPass(3)
        assertTrue(watch.isHeld.value)
        play(engine = PlaybackEngine.WEB_API)
        letWaitPass(3)
        connected.value = true
        play()
        assertTrue(watch.isHeld.value)
        // Gleich danach läuft die Musik ganz woanders weiter
        repeat(4) {
            play(engine = PlaybackEngine.WEB_API)
            letWaitPass(3)
        }
        assertFalse(watch.isHeld.value)
    }
}
