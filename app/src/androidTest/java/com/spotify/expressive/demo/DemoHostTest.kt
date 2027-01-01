package com.spotify.expressive.demo

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.data.audio.SleepTimerManager
import com.spotify.expressive.data.repository.BackgroundPlaylistOrderSaver
import com.spotify.expressive.data.repository.CachedPlaylistIndexRepository
import com.spotify.expressive.data.repository.LocalPlaylistVersionRepository
import com.spotify.expressive.ui.MainScaffold
import com.spotify.expressive.ui.diagnostics.DiagnosticsSheet
import com.spotify.expressive.ui.library.PlaylistSortOption
import com.spotify.expressive.ui.player.PlayerViewModel
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Hält die komplette App-Oberfläche mit Beispieldaten offen, damit man sie ohne Spotify-Login von Hand bedienen kann.
 * Läuft nur auf ausdrücklichen Wunsch, in normalen Testläufen wird sie übersprungen:
 *
 * `adb shell am instrument -w -e class com.spotify.expressive.demo.DemoHostTest -e demoMinutes 30 \
 *  com.spotify.expressive.test/androidx.test.runner.AndroidJUnitRunner`
 *
 * Mit `-e demoOffline true` schlagen alle Abrufe fehl.
 */
@RunWith(AndroidJUnit4::class)
class DemoHostTest {

    @Test
    fun keepDemoOpen() {
        val arguments = InstrumentationRegistry.getArguments()
        val minutes = arguments.getString("demoMinutes")?.toLongOrNull() ?: 0L
        assumeTrue("Nur mit -e demoMinutes <Minuten>", minutes > 0L)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val container = (context.applicationContext as SpotifyApplication).container
        val data = DemoData(context)
        val player = DemoPlaybackController(data, container.appScope)
        val library = DemoLibraryRepository(data, player, offline = arguments.getString("demoOffline") == "true")
        val sleepTimer = SleepTimerManager(context, player, container.appScope)
        val playlistIndex = CachedPlaylistIndexRepository(
            libraryRepository = library,
            directory = File(context.cacheDir, "demo_playlist_index").apply { deleteRecursively() },
            json = container.json,
            scope = container.appScope,
        )
        val playlistVersions = LocalPlaylistVersionRepository(
            libraryRepository = library,
            directory = File(context.cacheDir, "demo_playlist_versions").apply { deleteRecursively() },
            json = container.json,
            scope = container.appScope,
        )
        val newReleases = DemoNewReleasesRepository(data)
        val orderSaver = BackgroundPlaylistOrderSaver(library, container.appScope) { playlistId ->
            container.settingsRepository.setPlaylistSortOption(playlistId, PlaylistSortOption.DEFAULT.name)
        }
        container.listeningHistoryRepository.mergeSpotifyRecentPlays(data.recentPlays)

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                )
                activity.window.isNavigationBarContrastEnforced = false
                activity.setContent {
                    val playerViewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.factory(player, library, sleepTimer))
                    val playerState by playerViewModel.playerState.collectAsStateWithLifecycle()
                    val nextCover by playerViewModel.nextTrackCoverUrl.collectAsStateWithLifecycle()
                    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle()
                    var previewCover by remember { mutableStateOf<String?>(null) }
                    var showDiagnostics by remember { mutableStateOf(false) }
                    ExpressiveDynamicTheme(
                        coverUrl = previewCover ?: playerState.coverUrl,
                        nextCoverUrl = nextCover,
                        settings = settings,
                    ) {
                        MainScaffold(
                            playerViewModel = playerViewModel,
                            libraryRepository = library,
                            settingsRepository = container.settingsRepository,
                            onOpenDiagnostics = { showDiagnostics = true },
                            onLogout = {},
                            searchHistoryRepository = container.searchHistoryRepository,
                            equalizerManager = container.equalizerManager,
                            changelogManager = container.changelogManager,
                            songCreditsRepository = container.songCreditsRepository,
                            lyricsTranslationManager = container.lyricsTranslationManager,
                            listeningHistoryRepository = container.listeningHistoryRepository,
                            playlistIndexRepository = playlistIndex,
                            playlistVersionRepository = playlistVersions,
                            playlistOrderSaver = orderSaver,
                            musicAlarmManager = container.musicAlarmManager,
                            podcastEpisodeMonitor = container.podcastEpisodeMonitor,
                            backupRepository = container.backupRepository,
                            newReleasesRepository = newReleases,
                            onPreviewThemeCover = { previewCover = it },
                        )
                        if (showDiagnostics) DiagnosticsSheet(onDismiss = { showDiagnostics = false })
                    }
                }
            }
            SystemClock.sleep(TimeUnit.MINUTES.toMillis(minutes))
        }
    }
}
