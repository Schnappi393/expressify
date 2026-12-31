package com.spotify.expressive.ui

import android.Manifest
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.data.lyrics.LyricsLine
import com.spotify.expressive.data.lyrics.LyricsUiState
import com.spotify.expressive.data.lyrics.LyricsWord
import com.spotify.expressive.data.settings.AccentPreset
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.library.AlbumDetailUiState
import com.spotify.expressive.ui.library.AlbumScreen
import com.spotify.expressive.ui.library.PlaylistDetailScreen
import com.spotify.expressive.ui.library.PlaylistDetailUiState
import com.spotify.expressive.ui.library.PlaylistLoadState
import com.spotify.expressive.ui.player.MiniPlayerBar
import com.spotify.expressive.ui.player.NowPlayingScreen
import com.spotify.expressive.ui.player.OledDeskModeScreen
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Bedient die wichtigsten Wiedergabe-Ansichten mit festen Testdaten (ohne Login und Netzwerk).
 * Die Uhr läuft manuell: Visualizer und Wellen-Animationen sind endlos, die Oberfläche käme sonst nie zur Ruhe.
 */
@RunWith(AndroidJUnit4::class)
class PlayerScreensTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val position = MutableStateFlow(30_000L)
    private var settings by mutableStateOf(
        AppSettings(appLanguage = AppLanguage.GERMAN, accentPreset = AccentPreset.SPOTIFY_GREEN),
    )

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            Manifest.permission.RECORD_AUDIO,
        )
        compose.mainClock.autoAdvance = false
    }

    private fun playerState(id: String = "a", title: String = "Testsong", playing: Boolean = true) = PlayerUiState(
        trackUri = "spotify:track:$id",
        trackId = id,
        title = title,
        artist = "Testband",
        album = "Testalbum",
        isPaused = !playing,
        playbackPosition = 30_000L,
        duration = 200_000L,
        engine = PlaybackEngine.APP_REMOTE,
        positionTimestamp = SystemClock.elapsedRealtime(),
    )

    private fun tracks(count: Int) = List(count) { i ->
        Track(
            id = "t$i",
            uri = "spotify:track:t$i",
            name = "Titel $i",
            artists = listOf("Band ${i % 7}"),
            albumName = "Album ${i % 11}",
            albumUri = null,
            imageUrl = null,
            durationMs = 180_000L + i,
        )
    }

    private fun lyrics(): LyricsUiState.Loaded {
        val lines = List(12) { l ->
            val start = l * 4_000L
            val words = List(6) { w ->
                LyricsWord(text = "Wort$l-$w", startMs = start + w * 600L, endMs = start + w * 600L + 550L)
            }
            LyricsLine(startMs = start, endMs = start + 4_000L, text = words.joinToString(" ") { it.text }, words = words)
        }
        return LyricsUiState.Loaded(
            trackUri = "spotify:track:a",
            isSynced = true,
            isEnhancedWordSynced = true,
            lines = lines,
        )
    }

    private class Calls {
        var dismiss = 0
        var next = 0
        var previous = 0
        var seekFraction: Float? = null
    }

    private fun showNowPlaying(calls: Calls, state: () -> PlayerUiState = { playerState() }) {
        compose.setContent {
            ExpressiveDynamicTheme(coverUrl = null, settings = settings) {
                NowPlayingScreen(
                    playerState = state(),
                    livePositionMsFlow = position,
                    isLiked = false,
                    isRemoteConnected = true,
                    devices = emptyList(),
                    lyricsState = lyrics(),
                    onDismiss = { calls.dismiss++ },
                    onTogglePlayPause = {},
                    onSkipNext = { calls.next++ },
                    onSkipPrevious = { calls.previous++ },
                    onSeekToFraction = { calls.seekFraction = it },
                    onSeekToMs = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onToggleLike = {},
                    onOpenDevices = {},
                    onSelectDevice = {},
                    onReconnectRemote = {},
                    onRetryLyrics = {},
                )
            }
        }
        advance(600)
    }

    /** Lässt die Oberfläche in 120-Hz-Schritten laufen und bewegt dabei die Wiedergabeposition weiter. */
    private fun advance(ms: Long, movePosition: Boolean = false) {
        var elapsed = 0L
        while (elapsed < ms) {
            if (movePosition) position.value += 16L
            compose.mainClock.advanceTimeBy(16L)
            elapsed += 16L
        }
    }

    private fun mainThreadCpuMs(block: () -> Unit): Long {
        var start = 0L
        var end = 0L
        compose.runOnUiThread { start = Debug.threadCpuTimeNanos() }
        block()
        compose.runOnUiThread { end = Debug.threadCpuTimeNanos() }
        return (end - start) / 1_000_000L
    }

    private fun report(name: String, cpuMs: Long) {
        Log.i("PlayerScreensTest", "CPU $name: $cpuMs ms")
    }

    @Test
    fun nowPlaying_smallDragReturns_largeDragDismisses() {
        val calls = Calls()
        showNowPlaying(calls)
        compose.onNodeWithText("Testsong").assertIsDisplayed()

        compose.onRoot().performTouchInput {
            down(Offset(centerX, height * 0.09f))
            repeat(6) { moveBy(Offset(0f, 20f)) }
            up()
        }
        advance(800)
        assertEquals(0, calls.dismiss)

        compose.onRoot().performTouchInput {
            down(Offset(centerX, height * 0.09f))
            repeat(12) { moveBy(Offset(0f, 40f)) }
            up()
        }
        advance(100)
        assertEquals(1, calls.dismiss)
    }

    @Test
    fun nowPlaying_coverSwipeSkips() {
        val calls = Calls()
        showNowPlaying(calls)
        val cover = Offset(0.5f, 0.35f)
        compose.onRoot().performTouchInput {
            down(Offset(width * cover.x, height * cover.y))
            repeat(12) { moveBy(Offset(-40f, 0f)) }
            up()
        }
        advance(600)
        assertEquals(1, calls.next)
        assertEquals(0, calls.dismiss)
    }

    @Test
    fun nowPlaying_playbackRunsAndPauses() {
        var state by mutableStateOf(playerState())
        showNowPlaying(Calls()) { state }
        compose.onNodeWithText("0:30").assertIsDisplayed()
        report("Player 3 s", mainThreadCpuMs { advance(3_000, movePosition = true) })
        compose.onNodeWithText("0:33").assertIsDisplayed()

        state = playerState(id = "b", title = "Zweiter Song")
        advance(800)
        compose.onNodeWithText("Zweiter Song").assertIsDisplayed()
        state = playerState(id = "b", title = "Zweiter Song", playing = false)
        advance(800)
        compose.onNodeWithText("Zweiter Song").assertIsDisplayed()
    }

    @Test
    fun nowPlaying_lyricsFollowThePosition() {
        position.value = 0L
        showNowPlaying(Calls())
        compose.onNodeWithContentDescription("Lyrics", substring = true).performClick()
        advance(600)
        compose.onNodeWithText("Wort0-0").assertIsDisplayed()
        report("Lyrics 5 s", mainThreadCpuMs { advance(5_000, movePosition = true) })
        compose.onNodeWithText("Wort1-0").assertIsDisplayed()
    }

    @Test
    fun miniPlayer_swipesSkipInBothDirections() {
        val calls = Calls()
        compose.setContent {
            ExpressiveDynamicTheme(coverUrl = null, settings = settings) {
                MiniPlayerBar(
                    playerState = playerState(),
                    livePositionMsFlow = position,
                    isLiked = false,
                    onExpand = {},
                    onTogglePlayPause = {},
                    onToggleLike = {},
                    onSkipNext = { calls.next++ },
                    onSkipPrevious = { calls.previous++ },
                )
            }
        }
        advance(300)
        compose.onNodeWithText("Testsong").performTouchInput {
            down(Offset(centerX, centerY)); repeat(8) { moveBy(Offset(-30f, 0f)) }; up()
        }
        advance(500)
        assertEquals(1, calls.next)
        compose.onNodeWithText("Testsong").performTouchInput {
            down(Offset(centerX, centerY)); repeat(8) { moveBy(Offset(30f, 0f)) }; up()
        }
        advance(500)
        assertEquals(1, calls.previous)
        compose.onNodeWithText("Testsong").performTouchInput {
            down(Offset(centerX, centerY)); repeat(3) { moveBy(Offset(-15f, 0f)) }; up()
        }
        advance(500)
        assertEquals("kurzes Wischen darf nicht springen", 1, calls.next)
        report("Mini-Player 3 s", mainThreadCpuMs { advance(3_000, movePosition = true) })
    }

    @Test
    fun theme_morphsToNewAccentAndEndsExactlyThere() {
        var primary = Color.Unspecified
        compose.setContent {
            ExpressiveDynamicTheme(coverUrl = null, settings = settings) {
                primary = MaterialTheme.colorScheme.primary
            }
        }
        advance(100)
        val before = primary
        settings = settings.copy(accentPreset = AccentPreset.entries.last())
        advance(320)
        val halfway = primary
        advance(700)
        val after = primary
        assertNotEquals(before, after)
        assertNotEquals(before, halfway)
        assertNotEquals(after, halfway)
        settings = settings.copy(accentPreset = AccentPreset.SPOTIFY_GREEN)
        advance(1_000)
        assertEquals(before, primary)
    }

    @Test
    fun theme_morphWithPlayerOpen() {
        showNowPlaying(Calls())
        settings = settings.copy(accentPreset = AccentPreset.entries.last())
        report("Farbwechsel im Player", mainThreadCpuMs { advance(700) })
        compose.onNodeWithText("Testsong").assertIsDisplayed()
    }

    @Test
    fun playlist_scrollsAndShowsPinnedTitle() {
        val all = tracks(400)
        compose.setContent {
            ExpressiveDynamicTheme(coverUrl = null, settings = settings) {
                PlaylistDetailScreen(
                    uiState = PlaylistDetailUiState(
                        playlistId = "p",
                        title = "Testliste",
                        isLoading = false,
                        loadState = PlaylistLoadState.Loaded,
                        originalTracks = all,
                        tracks = all,
                        totalTrackCount = all.size,
                    ),
                    currentPlayingTrackUri = "spotify:track:t3",
                    bottomContentPadding = 0.dp,
                    onBack = {},
                    onPlayAll = { _, _ -> },
                    onPlayTrackAtIndex = { _, _, _ -> },
                    onToggleLike = {},
                    onSortOptionChange = {},
                    onRetry = {},
                )
            }
        }
        advance(500)
        assertEquals(1, compose.onAllNodesWithText("Testliste").fetchSemanticsNodes().size)
        val cpu = mainThreadCpuMs {
            compose.onRoot().performTouchInput {
                down(Offset(centerX, height * 0.8f))
                repeat(40) { moveBy(Offset(0f, -16f), delayMillis = 16) }
                up()
            }
            advance(600)
        }
        report("Playlist scrollen", cpu)
        compose.onAllNodesWithText("Testliste").onFirst().assertIsDisplayed()
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(200)
        advance(300)
        assertTrue(compose.onAllNodesWithText("Titel 19", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun album_scrolls() {
        val all = tracks(40)
        compose.setContent {
            ExpressiveDynamicTheme(coverUrl = null, settings = settings) {
                AlbumScreen(
                    uiState = AlbumDetailUiState(albumId = "x", title = "Albumtitel", tracks = all, isLoading = false),
                    currentPlayingTrackUri = null,
                    bottomContentPadding = 0.dp,
                    onBack = {},
                    onPlayAll = {},
                    onPlayTrackAtIndex = { _, _ -> },
                    onToggleLike = {},
                    onOpenArtist = {},
                    onRefresh = {},
                    onRetry = {},
                )
            }
        }
        advance(500)
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(20)
        advance(300)
        compose.onNodeWithText("Albumtitel").assertIsDisplayed()
    }

    @Test
    fun deskMode_rendersWhilePlaying() {
        compose.setContent {
            ExpressiveDynamicTheme(coverUrl = null, settings = settings) {
                OledDeskModeScreen(
                    playerState = playerState(),
                    livePositionMsFlow = position,
                    onTogglePlayPause = {},
                    onSkipNext = {},
                    onSkipPrevious = {},
                    onClose = {},
                )
            }
        }
        compose.onNodeWithText("Testsong").assertExists()
        // Der Desk-Modus dreht den Bildschirm; die Test-Activity startet dabei neu und verliert ihren Inhalt
        advance(1_000, movePosition = true)
    }
}
