package com.spotify.expressive.demo

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.data.audio.SleepTimerManager
import com.spotify.expressive.data.blocklist.BlockedSongGuard
import com.spotify.expressive.data.blocklist.LocalBlocklistRepository
import com.spotify.expressive.data.playback.PlaybackRuleRunner
import com.spotify.expressive.data.repository.BackgroundPlaylistOrderSaver
import com.spotify.expressive.data.repository.CachedPlaylistIndexRepository
import com.spotify.expressive.data.repository.LocalPlaylistVersionRepository
import com.spotify.expressive.data.settings.PlaybackRuleStore
import com.spotify.expressive.di.AppContainer
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.domain.link.ShortLinkResolver
import com.spotify.expressive.domain.link.SpotifyLink
import com.spotify.expressive.domain.link.SpotifyLinkType
import com.spotify.expressive.system.LoginReminder
import com.spotify.expressive.domain.playback.PlaybackRuleEngine
import com.spotify.expressive.domain.playback.PlaybackTruth
import com.spotify.expressive.ui.MainScaffold
import com.spotify.expressive.ui.components.computeAdaptiveLayout
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.library.PlaylistSortOption
import com.spotify.expressive.ui.player.PlayerViewModel
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/**
 * Bedient die komplette Oberfläche mit Beispieldaten in einem Compose-Test (ohne Login und Netz).
 * Die Uhr läuft von Hand, weil manche Animationen nie enden; [waitFor] lässt sie zusammen mit der echten Zeit weiterlaufen.
 */
class DemoApp(
    private val compose: AndroidComposeTestRule<*, ComponentActivity>,
    offline: Boolean = false,
) {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    val container: AppContainer = (context.applicationContext as SpotifyApplication).container
    val data = DemoData(context)
    val player = DemoPlaybackController(data, container.appScope)
    val library = DemoLibraryRepository(data, player, offline)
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
    val orderSaver = BackgroundPlaylistOrderSaver(library, container.appScope) { playlistId ->
        container.settingsRepository.setPlaylistSortOption(playlistId, PlaylistSortOption.DEFAULT.name)
    }
    val blocklist = LocalBlocklistRepository(
        store = PreferenceDataStoreFactory.create(scope = container.appScope) {
            context.cacheDir.listFiles { file -> file.name.startsWith("demo_blocklist") }?.forEach { it.delete() }
            File(context.cacheDir, "demo_blocklist_${SystemClock.elapsedRealtimeNanos()}.preferences_pb")
        },
        scope = container.appScope,
    )
    val blockedSongs = BlockedSongGuard(
        playerState = player.playerState,
        blocklist = blocklist.blocklist,
        skipNext = player::skipNext,
        skipPrevious = player::skipPrevious,
        pause = player::pause,
        loadArtists = { songId -> library.trackDetail(songId).getOrNull()?.second },
        scope = container.appScope,
    )
    private val sleepTimer = SleepTimerManager(context, player, container.appScope)

    /** Wiedergabe-Regeln mit eigenem, leerem Speicher. */
    val rules = PlaybackRuleRunner(
        scope = container.appScope,
        controller = player,
        truth = object : PlaybackTruth {
            override val isAwaitingSpotify = false
            override val isSwitchingDevice = false
            override fun refreshPlayerState() = Unit
        },
        store = PlaybackRuleStore(
            PreferenceDataStoreFactory.create(scope = container.appScope) {
                File(context.cacheDir, "demo_rules_${System.nanoTime()}.preferences_pb")
            },
            container.appScope,
        ),
        engine = PlaybackRuleEngine(),
        stopsAtSongEnd = MutableStateFlow(false),
        onNeeded = {},
        now = SystemClock::elapsedRealtime,
        log = {},
    )
    private val launchAction = MutableStateFlow<PendingAppLaunchAction?>(null)

    /** Vor [start] zu setzen: Erinnerung vor dem Ende des Logins und was „Jetzt erneuern“ auslöst. */
    var loginReminder: LoginReminder? = null
    var onReAuthenticate: () -> Unit = {}

    /** Kurzlinks wie `https://spotify.link/album-album2` führen zu den Beispieldaten, `…/nirgends` zu nichts. */
    private val shortLinks = ShortLinkResolver { url ->
        val parts = url.substringAfterLast('/').split('-')
        Result.success(if (parts.size == 2) SpotifyLink(SpotifyLinkType.valueOf(parts[0].uppercase()), parts[1]) else null)
    }

    /** Wie das Teilen aus einer anderen App. */
    fun share(text: String) = launch(PendingAppLaunchAction.OpenSharedText(text))

    /** Wie ein App-Kurzbefehl oder eine angetippte Benachrichtigung. */
    fun launch(action: PendingAppLaunchAction) {
        launchAction.value = action
        settle()
    }

    /** @param isTablet ordnet die Oberfläche wie auf einem Tablet im Querformat an, verkleinert auf den Bildschirm. */
    fun start(isTablet: Boolean = false) = show {
        if (isTablet) {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(DpSize(1280.dp, 800.dp))) {
                check(computeAdaptiveLayout(LocalConfiguration.current.screenWidthDp).useTwoPaneDetail)
                Scaffold()
            }
        } else {
            Scaffold()
        }
    }

    @Composable
    private fun Scaffold() {
        val playerViewModel: PlayerViewModel =
            viewModel(factory = PlayerViewModel.factory(player, library, sleepTimer, blockedSongs, rules))
        MainScaffold(
            playerViewModel = playerViewModel,
            libraryRepository = library,
            settingsRepository = container.settingsRepository,
            onOpenDiagnostics = {},
            onLogout = {},
            listeningHistoryRepository = container.listeningHistoryRepository,
            playlistIndexRepository = playlistIndex,
            playlistVersionRepository = playlistVersions,
            playlistOrderSaver = orderSaver,
            pendingLaunchActionFlow = launchAction,
            onConsumeLaunchAction = { launchAction.value.also { launchAction.value = null } },
            shortLinkResolver = shortLinks,
            loginReminder = loginReminder,
            onReAuthenticate = onReAuthenticate,
            blocklistRepository = blocklist,
            blockedSongGuard = blockedSongs,
            playbackRules = rules,
        )
    }

    /** Zeigt nur [content], aber mit denselben Beispieldaten und Hilfen. */
    fun show(content: @Composable () -> Unit) {
        // Sonst legt sich beim Öffnen des Players die Mikrofon-Abfrage des Visualizers vor die App
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.RECORD_AUDIO,
        )
        compose.mainClock.autoAdvance = false
        container.changelogManager.markCurrentVersionAsSeen()
        compose.setContent {
            val settings by container.settingsRepository.settings.collectAsStateWithLifecycle()
            ExpressiveDynamicTheme(coverUrl = null, settings = settings, content = content)
        }
        advance(500L)
    }

    /** Lässt Animationen weiterlaufen. */
    fun advance(ms: Long) {
        var elapsed = 0L
        while (elapsed < ms) {
            compose.mainClock.advanceTimeBy(STEP_MS)
            elapsed += STEP_MS
        }
    }

    /** Lässt Abläufe im Hintergrund und Animationen zur Ruhe kommen. */
    fun settle() {
        repeat((SETTLE_MS / STEP_MS).toInt()) {
            SystemClock.sleep(STEP_MS)
            advance(STEP_MS)
        }
    }

    fun waitFor(what: String, timeoutMs: Long = 10_000L, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (!condition()) {
            if (SystemClock.elapsedRealtime() > deadline) throw AssertionError("Nicht erschienen: $what\nSichtbar: ${visibleTexts()}")
            SystemClock.sleep(STEP_MS)
            advance(STEP_MS)
        }
    }

    private fun visibleTexts(): List<String> =
        compose.onAllNodes(SemanticsMatcher("alle") { true }).fetchSemanticsNodes().flatMap { node ->
            node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } +
                node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.map { "[$it]" }
        }

    fun count(text: String): Int = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size
    fun isShown(text: String): Boolean = count(text) > 0
    fun isDescribed(description: String): Boolean =
        compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty()

    fun waitForText(text: String): SemanticsNodeInteraction {
        waitFor(text) { isShown(text) }
        return compose.onAllNodes(hasText(text)).onFirst()
    }

    fun waitForDescription(description: String): SemanticsNodeInteraction {
        waitFor(description) { isDescribed(description) }
        return compose.onAllNodes(hasContentDescription(description)).onFirst()
    }

    fun tapText(text: String) {
        waitForText(text).performClick()
        settle()
    }

    fun tapDescription(description: String) {
        waitForDescription(description).performClick()
        settle()
    }

    /** Für Sheets, Menüs und den Mini-Player: Sie liegen in der Lesereihenfolge hinter den Listen mit gleichem Text. */
    fun tapLastText(text: String) {
        waitForText(text)
        compose.onAllNodes(hasText(text)).onLast().performClick()
        settle()
    }

    /**
     * Blättert die vorderste Liste weiter, bis [text] in ihrer oberen Hälfte steht, also nicht hinter dem
     * Mini-Player, oder bis zu ihrem Ende. `performScrollToNode` wartet bei angehaltener Uhr endlos.
     */
    fun scrollTo(text: String) {
        var index = 0
        waitFor(text) {
            val list = compose.onAllNodes(hasScrollToIndexAction()).onFirst()
            val top = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
            if (top != null && top < list.fetchSemanticsNode().boundsInRoot.center.y) return@waitFor true
            val atEnd = runCatching { list.performScrollToIndex(index++) }.isFailure
            atEnd && top != null
        }
        settle()
    }

    /** Öffnet den Vollbild-Player über den Mini-Player. */
    fun openPlayer() {
        settle()
        tapLastText(player.playerState.value.title)
        waitForDescription(currentAppStrings.playerTexts.moreOptions)
    }

    fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    /** „Zurück“ für das vorderste Fenster, also auch für offene Menüs, Dialoge und Sheets. */
    fun backInFrontWindow() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        settle()
    }

    private companion object {
        const val STEP_MS = 16L
        const val SETTLE_MS = 700L
    }
}
