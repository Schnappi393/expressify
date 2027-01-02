package com.spotify.expressive.data.playback

import com.spotify.expressive.data.settings.MemoryPreferences
import com.spotify.expressive.data.settings.PlaybackRuleStore
import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.playback.LoopEnd
import com.spotify.expressive.domain.playback.PlaybackRuleEngine
import com.spotify.expressive.domain.playback.PlaybackTruth
import com.spotify.expressive.domain.playback.ShowRule
import com.spotify.expressive.domain.playback.SongRange
import com.spotify.expressive.domain.playback.SpeedMemory
import com.spotify.expressive.domain.repository.PlaybackController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList

/** Läuft in echter Zeit, weil die Beobachtung mit Wartezeiten arbeitet; die Entscheidungen prüft `PlaybackRuleEngineTest`. */
class PlaybackRuleRunnerTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val player = MutableStateFlow(PlayerUiState())
    private val connected = MutableStateFlow(true)
    private val timerWaits = MutableStateFlow(false)
    private val commands = CopyOnWriteArrayList<String>()
    private val needed = CopyOnWriteArrayList<Boolean>()

    @Volatile
    private var isAwaiting = false

    @Volatile
    private var skippedUri: String? = null

    @Volatile
    private var failsSpeed = false

    private val truth = object : PlaybackTruth {
        override val isAwaitingSpotify get() = isAwaiting
        override val isSwitchingDevice = false
        override fun refreshPlayerState() {
            commands += "refresh"
        }
    }

    private val controller = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(PlaybackController::class.java)) { _, method, args ->
        when (method.name) {
            "getPlayerState" -> player
            "isRemoteConnected" -> connected
            "seekTo" -> {
                commands += "seek ${args[0]}"
                player.value = player.value.copy(playbackPosition = args[0] as Long, positionTimestamp = now())
            }
            "skipNext" -> {
                commands += "next"
                Unit
            }
            "setPlaybackSpeed" -> {
                commands += "speed ${args[0]}"
                if (failsSpeed) error("keine Verbindung")
                player.value = player.value.copy(playbackSpeed = args[0] as Float, positionTimestamp = now())
            }
            else -> error("Unerwartet: ${method.name}")
        }
    } as PlaybackController

    private val store = PlaybackRuleStore(MemoryPreferences(), scope)
    private val runner = PlaybackRuleRunner(
        scope, controller, truth, store, PlaybackRuleEngine(), timerWaits, { needed += it }, { it == skippedUri }, ::now, {},
    )

    private fun now(): Long = System.nanoTime() / 1_000_000L

    private fun song(id: String, positionMs: Long = 0L, playing: Boolean = true) = PlayerUiState(
        trackUri = "spotify:track:$id",
        title = id,
        isPaused = !playing,
        playbackPosition = positionMs,
        duration = 200_000L,
        engine = PlaybackEngine.APP_REMOTE,
        positionTimestamp = now(),
    )

    private fun episode(id: String, showId: String, speed: Float) = song(id).copy(
        trackUri = "spotify:episode:$id",
        isPodcastEpisode = true,
        podcastShowId = showId,
        playbackSpeed = speed,
        duration = 1_800_000L,
    )

    private fun until(what: String, condition: () -> Boolean) = runBlocking {
        val end = now() + 5_000L
        while (!condition()) {
            if (now() > end) throw AssertionError("$what: $commands, $needed")
            delay(10L)
        }
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun withoutRulesThePlayerIsNotEvenObserved() = runBlocking {
        until("erste Meldung") { needed.toList() == listOf(false) }
        player.value = song("a")
        delay(300L)
        assertEquals(0, player.subscriptionCount.value)
        runner.startLoop("spotify:track:a", 10_000L, 20_000L)
        until("beobachtet") { player.subscriptionCount.value == 1 && needed.last() }
        runner.stopLoop()
        until("nicht mehr beobachtet") { player.subscriptionCount.value == 0 && !needed.last() }
    }

    @Test
    fun ownStartWaitsForSpotifyAndJumpsOnce() = runBlocking {
        runner.saveSong("spotify:track:b", SongRange(30_000L))
        player.value = song("a", positionMs = 100_000L)
        until("beobachtet") { player.subscriptionCount.value == 1 }
        delay(50L)
        isAwaiting = true
        player.value = song("b").copy(positionTimestamp = 0L)
        delay(700L)
        assertTrue(commands.toString(), commands.isEmpty())
        isAwaiting = false
        player.value = song("b")
        assertEquals(30_000L, runner.ownStartMs())
        until("gesprungen") { commands.isNotEmpty() }
        delay(1_000L)
        assertEquals(listOf("seek 30000"), commands.toList())
    }

    @Test
    fun rememberedSongFromTheLastSessionIsNotTouched() = runBlocking {
        runner.saveSong("spotify:track:a", SongRange(30_000L, 60_000L))
        player.value = song("a", positionMs = 59_990L).copy(engine = PlaybackEngine.NONE)
        delay(600L)
        assertTrue(commands.toString(), commands.isEmpty())
    }

    @Test
    fun endLeadsToTheNextSongUnlessTheSleepTimerStops() = runBlocking {
        runner.saveSong("spotify:track:a", SongRange(0L, 60_000L))
        timerWaits.value = true
        player.value = song("a", positionMs = 58_500L)
        delay(1_700L)
        assertTrue(commands.toString(), commands.isEmpty())
        timerWaits.value = false
        until("weiter") { commands.isNotEmpty() }
        delay(300L)
        assertEquals(listOf("next"), commands.toList())
    }

    @Test
    fun loopEndsWithItsSong() = runBlocking {
        val ends = CopyOnWriteArrayList<LoopEnd>()
        scope.launch { runner.loopEnded.collect { ends += it } }
        player.value = song("a", positionMs = 12_000L)
        runner.startLoop("spotify:track:a", 10_000L, 13_000L)
        until("zurück an den Anfang") { commands.toList() == listOf("seek 10000") }
        val id = runner.loop.value?.id
        runner.startLoop("spotify:track:a", 10_000L, 14_000L)
        assertEquals("verschoben, nicht neu gestartet", id, runner.loop.value?.id)
        player.value = song("b")
        until("beendet") { ends.toList() == listOf(LoopEnd.SONG_CHANGED) }
        assertNull(runner.loop.value)
    }

    @Test
    fun podcastSpeedDoesNotRubOffOnOthers() = runBlocking {
        runner.saveShow("s1", ShowRule(1.5f, 0L))
        player.value = episode("e1", "s1", speed = 1f)
        until("eigenes Tempo") { commands.toList() == listOf("speed 1.5") }
        until("gemerkt") { runner.saved.value.speedMemory == SpeedMemory(1f, 1.5f) }
        player.value = episode("e2", "s2", speed = 1.5f)
        until("allgemeines Tempo") { commands.toList() == listOf("speed 1.5", "speed 1.0") }
        until("vergessen") { runner.saved.value.speedMemory == null }
    }

    @Test
    fun speedIsLeftAloneOnOtherDevicesButTheIntroIsSkipped() = runBlocking {
        runner.saveShow("s1", ShowRule(1.5f, 60_000L))
        player.value = episode("e1", "s1", speed = 1f).copy(engine = PlaybackEngine.WEB_API)
        until("Intro") { commands.isNotEmpty() }
        delay(500L)
        assertEquals(listOf("seek 60000"), commands.toList())
        assertNull(runner.saved.value.speedMemory)
    }

    @Test
    fun rememberingAnAlreadyChosenSpeedKeepsTheOneFromBefore() = runBlocking {
        player.value = episode("e1", "s1", speed = 1f)
        runner.onSpeedChosen(1.5f)
        player.value = player.value.copy(playbackSpeed = 1.5f)
        runner.saveShow("s1", ShowRule(1.5f, 0L))
        until("Tempo davor") { runner.saved.value.speedMemory == SpeedMemory(1f, 1.5f) }
        runner.onSpeedChosen(2f)
        until("Einstellung zieht mit") { runner.saved.value.shows["s1"] == ShowRule(2f, 0L) }
        assertEquals(SpeedMemory(1f, 2f), runner.saved.value.speedMemory)
    }

    @Test
    fun songLeftByTheBlocklistIsNotTouched() = runBlocking {
        runner.saveSong("spotify:track:b", SongRange(30_000L))
        player.value = song("a", positionMs = 100_000L)
        until("beobachtet") { player.subscriptionCount.value == 1 }
        delay(50L)
        skippedUri = "spotify:track:b"
        player.value = song("b")
        delay(1_500L)
        assertTrue(commands.toString(), "seek 30000" !in commands)
    }

    @Test
    fun generalSpeedIsNotForgottenBeforeItIsSetAgain() = runBlocking {
        runner.saveShow("s1", ShowRule(1.5f, 0L))
        player.value = episode("e1", "s1", speed = 1f)
        until("gemerkt") { commands.isNotEmpty() && runner.saved.value.speedMemory == SpeedMemory(1f, 1.5f) }
        failsSpeed = true
        player.value = episode("e2", "s2", speed = 1.5f)
        until("versucht") { "speed 1.0" in commands }
        delay(300L)
        assertEquals(SpeedMemory(1f, 1.5f), runner.saved.value.speedMemory)
        failsSpeed = false
        player.value = episode("e3", "s2", speed = 1.5f)
        until("nachgeholt") { commands.count { it == "speed 1.0" } == 2 && runner.saved.value.speedMemory == null }
    }

    @Test
    fun speedZeroOfAPausedEpisodeIsNotTheGeneralSpeed() = runBlocking {
        player.value = episode("e1", "s1", speed = 0f).copy(isPaused = true)
        runner.onSpeedChosen(1.5f)
        player.value = player.value.copy(playbackSpeed = 1.5f)
        runner.saveShow("s1", ShowRule(1.5f, 0L))
        until("gewöhnliches Tempo") { runner.saved.value.speedMemory == SpeedMemory(1f, 1.5f) }
    }

    @Test
    fun seekingBackAcrossTheEndDoesNotActOnTheOldPosition() = runBlocking {
        runner.saveSong("spotify:track:a", SongRange(0L, 60_000L))
        player.value = song("a", positionMs = 50_000L)
        until("beobachtet") { player.subscriptionCount.value == 1 }
        delay(100L)
        runner.onUserSeek(61_000L)
        player.value = song("a", positionMs = 61_000L)
        delay(100L)
        runner.onUserSeek(59_000L)
        delay(200L)
        assertTrue(commands.toString(), commands.isEmpty())
        player.value = song("a", positionMs = 59_000L)
        until("weiter") { commands.toList() == listOf("next") }
    }
}
