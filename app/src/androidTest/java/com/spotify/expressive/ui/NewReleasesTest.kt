package com.spotify.expressive.ui

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Context
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.data.audio.SleepTimerManager
import com.spotify.expressive.data.settings.AccentPreset
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.demo.DemoData
import com.spotify.expressive.demo.DemoLibraryRepository
import com.spotify.expressive.demo.DemoNewReleasesRepository
import com.spotify.expressive.demo.DemoPlaybackController
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.system.NewReleaseMonitor
import com.spotify.expressive.ui.home.HomeScreen
import com.spotify.expressive.ui.home.HomeUiState
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.releaseDateText
import com.spotify.expressive.ui.i18n.releaseTexts
import com.spotify.expressive.ui.player.PlayerViewModel
import com.spotify.expressive.ui.settings.SettingsCategory
import com.spotify.expressive.ui.settings.SettingsCategoryScreen
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Neuerscheinungen auf der Startseite, in den Einstellungen und als Benachrichtigung – mit Beispieldaten ohne Login. */
@RunWith(AndroidJUnit4::class)
class NewReleasesTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container = (context.applicationContext as SpotifyApplication).container
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val data = DemoData(context)
    private val demoReleases = DemoNewReleasesRepository(data)
    private val texts = AppStrings.de.releaseTexts

    @Before
    fun setUp() {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        compose.mainClock.autoAdvance = false
    }

    @After
    fun tearDown() {
        notifications.cancelAll()
        container.settingsRepository.setNewReleaseNotificationsEnabled(false)
        NewReleaseMonitor(context).syncBackgroundSchedule(false)
        container.consumeLaunchAction()
    }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            ExpressiveDynamicTheme(
                coverUrl = null,
                settings = AppSettings(appLanguage = AppLanguage.GERMAN, accentPreset = AccentPreset.SPOTIFY_GREEN),
                content = content,
            )
        }
        advance()
    }

    private fun advance(ms: Long = 1_500L) = compose.mainClock.advanceTimeBy(ms)

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 10_000L
        while (!condition()) {
            assertTrue("Zeit abgelaufen: $what", SystemClock.elapsedRealtime() < end)
            SystemClock.sleep(50L)
            compose.mainClock.advanceTimeBy(50L)
        }
    }

    private fun isShown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** Nicht `performScrollToNode`: Das scrollt animiert und sucht bei angehaltener Uhr endlos weiter. */
    private fun scrollToItem(key: String) {
        compose.onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToKey(key)
        advance()
    }

    /** Den Speichern-Knopf gibt es nur auf der Albumseite. */
    private fun waitForAlbumPage() = waitUntil("Albumseite") {
        val texts = currentAppStrings.featureTexts
        listOf(texts.saveAlbum, texts.removeAlbum).any {
            compose.onAllNodes(hasContentDescription(it)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun showHome(state: HomeUiState, onOpenAlbum: (Album) -> Unit = {}) = show {
        HomeScreen(
            uiState = state,
            currentPlayingTrackUri = null,
            isPlaying = false,
            bottomContentPadding = 0.dp,
            onPlayTrack = { _, _ -> },
            onToggleLike = {},
            onOpenPlaylist = {},
            onPlayPlaylist = {},
            onOpenLikedSongs = {},
            onOpenSettings = {},
            onRefresh = {},
            onOpenDiagnostics = {},
            onLogout = {},
            onOpenAlbum = onOpenAlbum,
        )
    }

    private fun showApp(launchAction: MutableStateFlow<PendingAppLaunchAction?> = MutableStateFlow(null)) {
        val player = DemoPlaybackController(data, container.appScope)
        val library = DemoLibraryRepository(data, player, offline = false)
        val sleepTimer = SleepTimerManager(context, player, container.appScope)
        show {
            val playerViewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.factory(player, library, sleepTimer))
            MainScaffold(
                playerViewModel = playerViewModel,
                libraryRepository = library,
                settingsRepository = container.settingsRepository,
                onOpenDiagnostics = {},
                onLogout = {},
                newReleasesRepository = demoReleases,
                pendingLaunchActionFlow = launchAction,
                onConsumeLaunchAction = { launchAction.value.also { launchAction.value = null } },
            )
        }
    }

    @Test
    fun homeShowsReleasesAndReactsToTaps() {
        val opened = mutableListOf<Album>()
        val releases = demoReleases.releases.value
        showHome(HomeUiState(isLoading = false, newReleases = releases), onOpenAlbum = { opened += it })

        compose.onNodeWithText(texts.sectionTitle).assertIsDisplayed()
        compose.onNodeWithText(releases[0].name).assertIsDisplayed().performClick()
        assertEquals(listOf(releases[0]), opened)
    }

    @Test
    fun homeHidesTheSectionWithoutReleases() {
        showHome(HomeUiState(isLoading = false, topTracks = data.tracks.take(3)))
        compose.onNodeWithText(AppStrings.de.yourTopTracks).assertExists()
        compose.onNodeWithText(texts.sectionTitle).assertDoesNotExist()
    }

    @Test
    fun tappingAReleaseOpensTheAlbumPage() {
        showApp()
        waitUntil("Startseite geladen") { isShown(currentAppStrings.recentlyPlayed) }
        scrollToItem("new_releases_section")
        val release = demoReleases.releases.value[0]
        compose.onNode(hasText(release.name) and hasText(currentAppStrings.releaseDateText(release.releaseDate))).performClick()
        waitForAlbumPage()
        assertTrue(isShown(release.name))
    }

    @Test
    fun notificationActionOpensTheAlbumPage() {
        val album = demoReleases.releases.value[0]
        val action = MutableStateFlow<PendingAppLaunchAction?>(
            PendingAppLaunchAction.OpenAlbum(album.id, album.name, album.artistLine, album.imageUrl),
        )
        showApp(action)
        waitForAlbumPage()
        assertTrue(isShown(album.name))
        assertNull(action.value)
    }

    @Test
    fun sectionCanBeMovedInTheCustomizeSheet() {
        val moves = mutableListOf<Pair<Int, Int>>()
        val state = HomeUiState(isLoading = false, newReleases = demoReleases.releases.value)
        show {
            HomeScreen(
                uiState = state,
                currentPlayingTrackUri = null,
                isPlaying = false,
                bottomContentPadding = 0.dp,
                onPlayTrack = { _, _ -> },
                onToggleLike = {},
                onOpenPlaylist = {},
                onPlayPlaylist = {},
                onOpenLikedSongs = {},
                onOpenSettings = {},
                onRefresh = {},
                onOpenDiagnostics = {},
                onLogout = {},
                onMoveSection = { from, to -> moves += from to to },
            )
        }
        compose.onNodeWithContentDescription(AppStrings.de.customizeHome).performClick()
        advance()
        assertEquals("Startseite und Liste", 2, compose.onAllNodesWithText(texts.sectionTitle).fetchSemanticsNodes().size)
        compose.onAllNodes(hasContentDescription(AppStrings.de.browseTexts.moveDown))[2].performClick()
        assertEquals(listOf(2 to 3), moves)
    }

    @Test
    fun switchInTheSettingsTurnsNotificationsOnAndOff() {
        val settings = container.settingsRepository
        show {
            val current by settings.settings.collectAsStateWithLifecycle()
            SettingsCategoryScreen(
                category = SettingsCategory.PLAYBACK,
                settings = current,
                settingsRepository = settings,
                isRemoteConnected = false,
                bottomContentPadding = 0.dp,
                onBack = {},
                onReconnectRemote = {},
                onOpenDiagnostics = {},
                onLogout = {},
            )
        }
        scrollToItem("section_playback")
        val row = hasText(texts.notifications)
        compose.onNode(row).performScrollTo()
        advance()
        // Der Schalter ist ein eigener Knoten in der antippbaren Zeile
        val switch = compose.onNode(isToggleable() and hasParent(row))
        switch.assertIsOff().performClick()
        waitUntil("eingeschaltet") { settings.settings.value.newReleaseNotificationsEnabled }
        advance()
        switch.assertIsOn().performClick()
        waitUntil("ausgeschaltet") { !settings.settings.value.newReleaseNotificationsEnabled }
    }

    @Test
    fun severalReleasesAreGroupedAndEachOpensItsAlbum() {
        val releases = demoReleases.releases.value.take(3)
        val monitor = NewReleaseMonitor(context)
        monitor.notifyNewReleases(releases.take(1))
        monitor.notifyNewReleases(releases.drop(1))
        waitUntil("Benachrichtigungen") { notifications.activeNotifications.size == 4 }

        val active = notifications.activeNotifications.associateBy { it.tag }
        val summary = active.getValue(null).notification
        assertTrue(summary.flags and Notification.FLAG_GROUP_SUMMARY != 0)
        assertEquals(currentAppStrings.releaseTexts.newReleases(3), summary.extras.getString(Notification.EXTRA_TITLE))

        val album = releases[1]
        val notification = active.getValue(album.id).notification
        assertEquals(album.artistLine, notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(summary.group, notification.group)

        // Erst bei geschlossener, dann bei laufender App
        listOf(releases[1], releases[0]).forEach { release ->
            assertEquals(
                PendingAppLaunchAction.OpenAlbum(release.id, release.name, release.artistLine, release.imageUrl),
                actionAfterTapping(active.getValue(release.id).notification),
            )
        }
    }

    /** Unconfined liest jede Änderung sofort mit; die offene App holt die Aktion sonst vor der Prüfung ab. */
    private fun actionAfterTapping(notification: Notification): PendingAppLaunchAction = runBlocking {
        val action = async(Dispatchers.Unconfined) { container.pendingLaunchAction.filterNotNull().first() }
        notification.contentIntent.send()
        withTimeout(10_000L) { action.await() }.also { container.consumeLaunchAction() }
    }

    @Test
    fun backgroundCheckIsScheduledOnceAndCancelled() {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        val monitor = NewReleaseMonitor(context)
        monitor.syncBackgroundSchedule(true)
        val job = scheduler.allPendingJobs.single { it.service.className.endsWith("NewReleaseCheckJobService") }
        assertTrue(job.isPeriodic && job.isPersisted)
        monitor.syncBackgroundSchedule(true)
        assertNotNull(scheduler.getPendingJob(job.id))
        monitor.syncBackgroundSchedule(false)
        assertNull(scheduler.getPendingJob(job.id))
    }
}
