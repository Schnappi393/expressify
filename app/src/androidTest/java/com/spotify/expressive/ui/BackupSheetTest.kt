package com.spotify.expressive.ui

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.data.backup.BackupAppAccess
import com.spotify.expressive.data.backup.BackupRepository
import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.data.settings.AccentPreset
import com.spotify.expressive.data.settings.AppIconOption
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.system.MusicAlarmConfig
import com.spotify.expressive.ui.settings.BackupSheet
import com.spotify.expressive.ui.settings.BackupViewModel
import com.spotify.expressive.ui.settings.SettingsCategory
import com.spotify.expressive.ui.settings.SettingsScreen
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * Bedient das Fenster „Sicherung“ mit echten Dateien und Speichern in einem Testordner. Nur die Android-Dateiauswahl
 * und der Wecker sind nachgestellt. Die Uhr läuft manuell, weil der Ladekreis endlos ist.
 */
@RunWith(AndroidJUnit4::class)
class BackupSheetTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "backup-sheet-test")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val theme = stringPreferencesKey("theme_mode")
    private val settingsStore by lazy { PreferenceDataStoreFactory.create(scope = scope) { File(folder, "a.preferences_pb") } }
    private val equalizerStore by lazy { PreferenceDataStoreFactory.create(scope = scope) { File(folder, "b.preferences_pb") } }
    private val app = TestApp()
    private val repository by lazy { BackupRepository(settingsStore, equalizerStore, app) }
    private val picker = FakePicker()
    private var isOpen by mutableStateOf(true)
    private lateinit var scenario: ActivityScenario<ComponentActivity>

    @Before
    fun setUp() {
        folder.deleteRecursively()
        folder.mkdirs()
        compose.mainClock.autoAdvance = false
    }

    @After
    fun tearDown() {
        if (::scenario.isInitialized) scenario.close()
        scope.cancel()
        folder.deleteRecursively()
    }

    private class TestApp : BackupAppAccess {
        var restoreCount = 0
        var createGate: CompletableDeferred<Unit>? = null
        var restoreGate: CompletableDeferred<Unit>? = null
        override val appVersion = "1.10.13"
        override var alarm = MusicAlarmConfig(enabled = true, hour = 6, minute = 30, repeatDays = setOf(1))
        override var appIcon = AppIconOption.NEON_MIDNIGHT
        override val canSetExactAlarms = false
        override val canPostNotifications = true

        override fun applyAlarm(config: MusicAlarmConfig) {
            alarm = config
        }

        override fun applyAppIcon(icon: AppIconOption): Boolean {
            appIcon = icon
            return true
        }

        override suspend fun history(): List<ListeningSessionRecord> {
            createGate?.await()
            return listOf(
                ListeningSessionRecord(
                    id = "h1", trackId = "h1", uri = "spotify:track:h1", title = "Titel", artist = "Band",
                    durationMs = 200_000L, listenedMs = 100_000L, startedAtEpochMs = System.currentTimeMillis() - 60_000L,
                ),
            )
        }

        override suspend fun mergeHistory(records: List<ListeningSessionRecord>): Int {
            restoreCount++
            restoreGate?.await()
            return records.size
        }

        private val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        override fun openInput(uri: String) = offMainThread { resolver.openInputStream(Uri.parse(uri)) }
        override fun openOutput(uri: String) = offMainThread { resolver.openOutputStream(Uri.parse(uri), "wt") }

        private fun <T> offMainThread(block: () -> T): T {
            check(!Looper.getMainLooper().isCurrentThread) { "Dateizugriff auf dem Hauptthread" }
            return block()
        }
    }

    /** Antwortet wie die Android-Dateiauswahl; `answer = null` heißt abgebrochen. */
    private class FakePicker : ActivityResultRegistry(), ActivityResultRegistryOwner {
        val inputs = mutableListOf<Any?>()
        var answer: Uri? = null
        var isAnsweringAtOnce = true
        var isMissing = false
        private var lastRequest = -1

        override val activityResultRegistry: ActivityResultRegistry get() = this

        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            if (isMissing) throw ActivityNotFoundException("Keine Dateiauswahl")
            inputs += input
            lastRequest = requestCode
            if (isAnsweringAtOnce) deliver()
        }

        fun deliver() = dispatchResult(lastRequest, answer)
    }

    private fun file(name: String) = File(folder, name)

    private fun open() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        showContent()
        waitFor("Sicherung erstellen")
    }

    private fun showContent() = scenario.onActivity { activity ->
        activity.setContent {
            ExpressiveDynamicTheme(
                coverUrl = null,
                settings = AppSettings(appLanguage = AppLanguage.GERMAN, accentPreset = AccentPreset.SPOTIFY_GREEN),
            ) {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                    if (isOpen) {
                        BackupSheet(
                            viewModel = viewModel(factory = BackupViewModel.factory(repository)),
                            isHapticsEnabled = true,
                            onDismiss = { isOpen = false },
                        )
                    }
                }
            }
        }
    }

    private fun isShown(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String) = waitUntil("„$text“ erscheint nicht") { isShown(text) }

    private fun waitUntil(problem: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (!condition()) {
            assertTrue(problem, SystemClock.elapsedRealtime() < deadline)
            settle(100L)
        }
        settle(600L)
    }

    private fun settle(millis: Long) {
        compose.mainClock.advanceTimeBy(millis)
        SystemClock.sleep(20L)
    }

    /** Quer oder mit großer Schrift muss wirklich gerollt werden; mit angehaltener Uhr käme das nie an. */
    private fun scrollTo(text: String): SemanticsNodeInteraction {
        compose.mainClock.autoAdvance = true
        try {
            return compose.onNodeWithText(text, substring = true).performScrollTo().assertIsDisplayed()
        } finally {
            compose.mainClock.autoAdvance = false
        }
    }

    private fun tap(text: String) {
        scrollTo(text).assertHeightIsAtLeast(48.dp).performClick()
        settle(100L)
    }

    private fun pressBack() = InstrumentationRegistry.getInstrumentation().uiAutomation
        .performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)

    private fun storedTheme() = runBlocking { settingsStore.data.first()[theme] }

    private fun storeTheme(value: String) = runBlocking { settingsStore.edit { it[theme] = value } }

    @Test
    fun creatingSuggestsANameAndSavesTheFile() {
        storeTheme("LIGHT")
        picker.answer = Uri.fromFile(file("neu.json"))
        open()
        tap("Sicherung erstellen")
        waitFor("Sicherung gespeichert")
        assertEquals(listOf<Any?>("Expressify-Sicherung-${LocalDate.now()}.json"), picker.inputs)
        assertTrue("\"theme_mode\":\"LIGHT\"" in file("neu.json").readText())
        scrollTo("1 Eintrag im Hörverlauf")
        scrollTo("Musik-Wecker: 06:30")
        tap("Fertig")
        assertFalse(isOpen)
    }

    @Test
    fun restoringChangesNothingBeforeTheConfirmation() {
        storeTheme("LIGHT")
        runBlocking { repository.create(Uri.fromFile(file("a.json")).toString()).getOrThrow() }
        storeTheme("DARK")
        app.alarm = MusicAlarmConfig()
        app.appIcon = AppIconOption.EXPRESSIVE
        picker.answer = Uri.fromFile(file("a.json"))
        open()
        tap("Sicherung wiederherstellen")
        waitFor("Diese Sicherung wiederherstellen?")
        scrollTo("Expressify 1.10.13")
        scrollTo("Was davon in der Sicherung leer ist, ist danach auch hier leer.")
        assertFalse(isShown("Keine Ordner"))
        assertEquals("DARK", storedTheme())
        assertEquals(0, app.restoreCount)

        tap("Wiederherstellen")
        waitFor("Sicherung wiederhergestellt")
        assertEquals("LIGHT", storedTheme())
        assertEquals(1, app.restoreCount)
        // Ohne Erlaubnis gilt der Wecker trotzdem, mit Hinweis
        assertTrue(app.alarm.enabled)
        scrollTo("Musik-Wecker gestellt auf 06:30. Er kann etwas später klingeln")

        // Das App-Icon wechselt erst auf Wunsch
        assertEquals(AppIconOption.EXPRESSIVE, app.appIcon)
        tap("Dieses Icon verwenden")
        waitFor("App-Icon aktualisiert")
        assertEquals(AppIconOption.NEON_MIDNIGHT, app.appIcon)
        tap("Fertig")
        assertFalse(isOpen)
    }

    @Test
    fun emptyPartsOfTheBackupAreNamedBeforeRestoring() {
        runBlocking {
            repository.create(Uri.fromFile(file("a.json")).toString()).getOrThrow()
            settingsStore.edit { it[stringPreferencesKey("library_folders")] = """[{"id":"f1","name":"Sommer","playlistIds":[]}]""" }
            equalizerStore.edit { it[stringPreferencesKey("eq_custom_presets_json")] = """[{"id":"c1","name":"Mein Klang","subtitle":"","bandGainsDb":[1,2,0,0,0]}]""" }
        }
        picker.answer = Uri.fromFile(file("a.json"))
        open()
        tap("Sicherung wiederherstellen")
        waitFor("Diese Sicherung wiederherstellen?")
        scrollTo("Keine Ordner enthalten")
        scrollTo("Keine eigenen Klangprofile enthalten")
        assertFalse(isShown("Keine angepinnten Playlists"))
    }

    @Test
    fun aPresentAlarmStaysOnWhenTheSavedOneHasPassed() {
        file("alt.json").writeText(
            """{"type":"expressify-backup","format":1,"createdAt":"2026-01-01T00:00:00Z","alarm":{"enabled":true,"hour":6,"minute":30}}""",
        )
        val present = MusicAlarmConfig(enabled = true, hour = 7, minute = 15)
        app.alarm = present
        picker.answer = Uri.fromFile(file("alt.json"))
        open()
        tap("Sicherung wiederherstellen")
        waitFor("Diese Sicherung wiederherstellen?")
        tap("Wiederherstellen")
        waitFor("Sicherung wiederhergestellt")
        scrollTo("Dein jetziger Wecker um 07:15 bleibt an")
        scrollTo("Keine neuen Einträge für deinen Hörverlauf")
        assertEquals(present, app.alarm)
    }

    @Test
    fun cancellingLeavesEverythingAsItIs() {
        storeTheme("LIGHT")
        runBlocking { repository.create(Uri.fromFile(file("a.json")).toString()).getOrThrow() }
        storeTheme("DARK")
        picker.answer = Uri.fromFile(file("a.json"))
        open()
        tap("Sicherung wiederherstellen")
        waitFor("Diese Sicherung wiederherstellen?")
        tap("Abbrechen")
        waitFor("Sicherung erstellen")
        assertEquals("DARK", storedTheme())
        assertEquals(0, app.restoreCount)
    }

    @Test
    fun aCancelledFilePickerIsNoError() {
        open()
        tap("Sicherung erstellen")
        tap("Sicherung wiederherstellen")
        tap("Sicherung erstellen")
        assertEquals(3, picker.inputs.size)
        listOf("ließ sich", "keine Sicherung", "gibt es keine").forEach { assertFalse(it, isShown(it)) }
        assertTrue(isOpen)
    }

    @Test
    fun aSecondTapOpensNoSecondFilePicker() {
        picker.isAnsweringAtOnce = false
        open()
        tap("Sicherung erstellen")
        tap("Sicherung erstellen")
        tap("Sicherung wiederherstellen")
        assertEquals(1, picker.inputs.size)
    }

    @Test
    fun aForeignFileIsExplainedUntilTheNextTry() {
        file("fremd.json").writeText("""{"name":"etwas anderes"}""")
        picker.answer = Uri.fromFile(file("fremd.json"))
        open()
        tap("Sicherung wiederherstellen")
        waitFor("Das ist keine Sicherung von Expressify")
        picker.answer = null
        tap("Sicherung wiederherstellen")
        waitUntil("Der alte Fehler steht noch da") { !isShown("Das ist keine Sicherung von Expressify") }
    }

    @Test
    fun withoutAFilePickerTheSheetSaysSo() {
        picker.isMissing = true
        open()
        tap("Sicherung wiederherstellen")
        waitFor("keine App zum Auswählen von Dateien")
        // Die Sperre gegen Doppeltippen darf danach nicht hängen bleiben
        picker.isMissing = false
        tap("Sicherung wiederherstellen")
        assertEquals(1, picker.inputs.size)
    }

    @Test
    fun aRecreatedActivityKeepsARunningRestoreAndRunsItOnce() {
        runBlocking { repository.create(Uri.fromFile(file("a.json")).toString()).getOrThrow() }
        picker.answer = Uri.fromFile(file("a.json"))
        val gate = CompletableDeferred<Unit>()
        app.restoreGate = gate
        open()
        tap("Sicherung wiederherstellen")
        waitFor("Diese Sicherung wiederherstellen?")
        tap("Wiederherstellen")
        waitFor("Sicherung wird wiederhergestellt")

        // Zurück darf das Wiederherstellen nicht verstecken
        pressBack()
        SystemClock.sleep(500L)
        settle(1_000L)
        assertTrue(isOpen)
        assertTrue(isShown("Sicherung wird wiederhergestellt"))

        scenario.recreate()
        showContent()
        waitFor("Sicherung wird wiederhergestellt")
        gate.complete(Unit)
        waitFor("Sicherung wiederhergestellt")
        assertEquals(1, app.restoreCount)
    }

    @Test
    fun aFileChosenDuringRecreationStillArrives() {
        picker.isAnsweringAtOnce = false
        picker.answer = Uri.fromFile(file("spaet.json"))
        open()
        tap("Sicherung erstellen")
        scenario.recreate()
        showContent()
        waitFor("Sicherung erstellen")
        scenario.onActivity { picker.deliver() }
        waitFor("Sicherung gespeichert")
        assertTrue(file("spaet.json").length() > 0L)
    }

    @Test
    fun backClosesTheSheetAndTheNextVisitStartsFresh() {
        picker.answer = Uri.fromFile(file("neu.json"))
        open()
        tap("Sicherung erstellen")
        waitFor("Sicherung gespeichert")
        pressBack()
        waitUntil("Zurück schließt das Fenster nicht") { !isOpen }
        scenario.onActivity { isOpen = true }
        waitFor("Sicherung erstellen")
    }

    @Test
    fun aSlowSaveMayBeClosedAndShowsItsResultLater() {
        val gate = CompletableDeferred<Unit>()
        app.createGate = gate
        picker.answer = Uri.fromFile(file("langsam.json"))
        open()
        tap("Sicherung erstellen")
        waitFor("Sicherung wird erstellt")
        pressBack()
        waitUntil("Zurück schließt das Fenster nicht") { !isOpen }
        scenario.onActivity { isOpen = true }
        waitFor("Sicherung wird erstellt")
        gate.complete(Unit)
        waitFor("Sicherung gespeichert")
        assertTrue(file("langsam.json").length() > 0L)
        assertEquals(1, picker.inputs.size)
    }

    @Test
    fun theSettingsPageOffersTheBackup() = assertBackupCardOpens { settings, onOpenBackup ->
        SettingsScreen(
            settings = settings,
            isRemoteConnected = true,
            bottomContentPadding = 0.dp,
            onBack = {},
            onOpenDesignStudio = {},
            onOpenCategory = {},
            onOpenBackup = onOpenBackup,
        )
    }

    @Test
    fun theTwoPaneSettingsOfferTheBackupToo() = assertBackupCardOpens { settings, onOpenBackup ->
        SettingsTwoPaneHost(
            settings = settings,
            settingsRepository = (context.applicationContext as SpotifyApplication).container.settingsRepository,
            playerState = PlayerUiState(),
            isRemoteConnected = true,
            needsRemoteAuthorization = false,
            bottomContentPadding = 0.dp,
            onBack = {},
            onReconnectRemote = {},
            onAuthorizeRemote = {},
            onOpenDiagnostics = {},
            onLogout = {},
            onCheckForUpdates = {},
            onOpenEqualizer = {},
            onOpenWhatsNew = {},
            onOpenMusicAlarm = null,
            musicAlarmSummary = "",
            onTogglePodcastNotifications = {},
            onCheckPodcastsNow = null,
            onShowMessage = {},
            onOpenBackup = onOpenBackup,
        )
    }

    private fun assertBackupCardOpens(page: @Composable (settings: AppSettings, onOpenBackup: () -> Unit) -> Unit) {
        var openings = 0
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity ->
            activity.setContent {
                val settings = AppSettings(appLanguage = AppLanguage.GERMAN, accentPreset = AccentPreset.SPOTIFY_GREEN)
                ExpressiveDynamicTheme(coverUrl = null, settings = settings) { page(settings) { openings++ } }
            }
        }
        settle(500L)
        // Kopf, Sprache, Design-Studio und alle Kategorien stehen davor
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(3 + SettingsCategory.entries.size)
        settle(500L)
        compose.onNodeWithText("Einstellungen, Ordner und Hörverlauf als Datei sichern").assertIsDisplayed().performClick()
        settle(100L)
        assertEquals(1, openings)
    }
}
