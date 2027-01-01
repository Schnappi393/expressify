package com.spotify.expressive.data.audio

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.demo.DemoData
import com.spotify.expressive.demo.DemoLibraryRepository
import com.spotify.expressive.demo.DemoPlaybackController
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.repository.PlaybackController
import com.spotify.expressive.system.MusicAlarmManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/** Abläufe des Sleep-Timers, die in echt Stunden dauern, mit vorgestellter Uhr. */
@RunWith(AndroidJUnit4::class)
class SleepTimerManagerTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var skippedMs = 0L

    private val demo = DemoPlaybackController(DemoData(context), scope)
    private val player = Player(demo)
    private val timer = SleepTimerManager(context, player, scope) { SystemClock.elapsedRealtime() + skippedMs }

    private class Player(demo: PlaybackController) : PlaybackController by demo {
        override val playerState = MutableStateFlow(
            PlayerUiState(
                trackUri = "spotify:track:abend",
                title = "Abendlied",
                isPaused = true,
                playbackPosition = 60_000L,
                duration = 200_000L,
                engine = PlaybackEngine.APP_REMOTE,
            ),
        )

        @Volatile
        var pauses = 0
        val volumes = CopyOnWriteArrayList<Int>()

        /** Hält das Zurückstellen auf die Ausgangslautstärke auf, bis es abgeschlossen wird. */
        val restoreAnswer = CompletableDeferred<Unit>()

        override suspend fun pause() {
            pauses++
            playerState.update { it.copy(isPaused = true) }
        }

        override suspend fun setVolume(volumePercent: Int, deviceId: String?) {
            volumes += volumePercent
            if (pauses > 0) restoreAnswer.await()
        }
    }

    @After
    fun tearDown() {
        timer.cancel()
        scope.cancel()
    }

    private fun waitUntil(what: String, timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (!condition()) {
            assertTrue("Zeit abgelaufen: $what", SystemClock.elapsedRealtime() < end)
            SystemClock.sleep(20L)
        }
    }

    private fun letItRun() = SystemClock.sleep(1_200L)

    private fun startEndOfSong() {
        timer.setFadeOutEnabled(false)
        timer.startEndOfCurrentTrack(activeExternalDevice = null)
        letItRun()
        assertTrue(timer.state.value.isActive)
    }

    @Test
    fun alarmAfterAPausedNightKeepsPlaying() {
        startEndOfSong()

        skippedMs += 8L * 60L * 60_000L
        player.playerState.update { it.copy(trackUri = "spotify:track:wecker", isPaused = false, playbackPosition = 0L) }

        waitUntil("Timer beendet") { !timer.state.value.isActive }
        letItRun()
        assertEquals(0, player.pauses)
        assertTrue(player.playerState.value.isPlaying)
    }

    @Test
    fun musicAlarmEndsARunningTimer() {
        val audio = context.getSystemService(AudioManager::class.java)
        val volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val alarm = MusicAlarmManager(
            context = context,
            playbackController = player,
            libraryRepository = DemoLibraryRepository(DemoData(context), demo),
            json = Json { ignoreUnknownKeys = true },
            scope = scope,
            onAlarmStart = { timer.cancel(userMessage = null) },
        )
        timer.setFadeOutEnabled(false)
        timer.startMinutes(5, activeExternalDevice = null)
        try {
            alarm.triggerAlarmPlayback()
            assertFalse(timer.state.value.isActive)

            skippedMs += 10L * 60_000L
            letItRun()
            assertEquals(0, player.pauses)
        } finally {
            alarm.stopAlarmPlayback()
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
        }
    }

    @Test
    fun shortPauseDoesNotEndTheTimer() {
        startEndOfSong()

        skippedMs += 9L * 60_000L
        letItRun()
        assertTrue(timer.state.value.isActive)
        player.playerState.update { it.copy(isPaused = false) }
        letItRun()
        assertTrue(timer.state.value.isActive)

        player.playerState.update { it.copy(trackUri = "spotify:track:naechster") }
        waitUntil("angehalten") { player.pauses == 1 && !timer.state.value.isActive }
    }

    private fun runIntoTheEndOnAnExternalDevice() {
        val speaker = PlaybackDevice(id = "box", name = "Box", type = "Speaker", isActive = true, volumePercent = 60)
        timer.setFadeOutEnabled(true)
        timer.setFadeOutDuration(15)
        timer.startMinutes(1, activeExternalDevice = speaker)
        skippedMs += 50_000L
        waitUntil("leiser") { timer.state.value.isFadingOut && player.volumes.isNotEmpty() }
        skippedMs += 15_000L
        waitUntil("Zurückstellen angefragt") { player.pauses == 1 && player.volumes.last() == 60 }
    }

    @Test
    fun timerEndsOnlyAfterTheExternalVolumeIsBack() {
        runIntoTheEndOnAnExternalDevice()
        letItRun()
        assertTrue(timer.state.value.isActive)
        player.restoreAnswer.complete(Unit)
        waitUntil("beendet", timeoutMs = 1_000L) { !timer.state.value.isActive }
    }

    @Test
    fun hangingVolumeRequestDoesNotBlockTheEnd() {
        runIntoTheEndOnAnExternalDevice()
        waitUntil("trotzdem beendet", timeoutMs = 7_000L) { !timer.state.value.isActive }
        assertFalse(timer.state.value.isFadingOut)
    }
}
