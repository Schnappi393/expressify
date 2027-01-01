package com.spotify.expressive.data.backup

import android.app.AlarmManager
import android.app.job.JobScheduler
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.data.audio.EqualizerUiState
import com.spotify.expressive.data.history.ListeningHistoryRepository
import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.data.settings.AccentPreset
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.data.settings.HomeSectionType
import com.spotify.expressive.data.settings.ThemeMode
import com.spotify.expressive.system.MusicAlarmConfig
import com.spotify.expressive.system.PodcastCheckJobService
import com.spotify.expressive.ui.i18n.ResolvedLanguage
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Sichert auf dem Gerät in eine echte Datei, ändert danach alles und stellt es wieder her, mit den echten Speichern
 * der laufenden App. Am Ende gilt wieder, was vor dem Test galt.
 */
@RunWith(AndroidJUnit4::class)
class BackupOnDeviceTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container = (context.applicationContext as SpotifyApplication).container
    private val settings = container.settingsRepository
    private val equalizer = container.equalizerManager
    private val alarms = container.musicAlarmManager
    private val folder = File(context.cacheDir, "backup-test")
    private val file = File(folder, "Sicherung.json")
    private val uri = Uri.fromFile(file).toString()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var settingsBefore: Preferences
    private lateinit var equalizerBefore: Preferences
    private lateinit var alarmBefore: MusicAlarmConfig

    @Before
    fun rememberPresentState() = runBlocking<Unit> {
        folder.deleteRecursively()
        folder.mkdirs()
        settingsBefore = settings.backupStore.data.first()
        equalizerBefore = equalizer.backupStore.data.first()
        alarmBefore = alarms.config.value
    }

    @After
    fun bringBackPresentState() = runBlocking<Unit> {
        settings.backupStore.updateData { settingsBefore }
        equalizer.backupStore.updateData { equalizerBefore }
        alarms.updateConfig(alarmBefore)
        scope.cancel()
        folder.deleteRecursively()
    }

    /** Eigener Hörverlauf je „Handy“: Der echte lässt sich nur ergänzen und danach nicht mehr zurücksetzen. */
    private fun historyIn(name: String) = ListeningHistoryRepository(
        context = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = File(folder, name).apply { mkdirs() }
        },
        json = container.json,
        scope = scope,
    )

    private fun repositoryWith(history: ListeningHistoryRepository) = BackupRepository(
        settingsStore = settings.backupStore,
        equalizerStore = equalizer.backupStore,
        app = AndroidBackupAccess(context, settings, history, alarms),
    )

    private fun record(id: String, minutesAgo: Long) = ListeningSessionRecord(
        id = id,
        trackId = id,
        uri = "spotify:track:$id",
        title = "Titel $id",
        artist = "Band",
        durationMs = 200_000L,
        listenedMs = 120_000L,
        startedAtEpochMs = System.currentTimeMillis() - minutesAgo * 60_000L,
    )

    private suspend fun waitUntil(what: String, condition: () -> Boolean) = runCatching {
        withTimeout(10_000L) { while (!condition()) delay(20L) }
    }.onFailure { throw AssertionError("Nicht eingetreten: $what", it) }

    private suspend fun waitForSettings(what: String, condition: (AppSettings) -> Boolean) =
        waitUntil(what) { condition(settings.settings.value) }

    private fun EqualizerUiState.sound() = listOf(
        enabled, activePresetId, bandGainsDb, bassBoostPercent, virtualizerPercent, customPresets, autoSwitchEnabled, autoRoutePresets,
    )

    @Test
    fun everythingReturnsAndAppliesWithoutARestart() = runBlocking<Unit> {
        val oldPhone = historyIn("alt")
        settings.setAppLanguage(AppLanguage.FRENCH)
        settings.setThemeMode(ThemeMode.LIGHT)
        settings.setAccentPreset(AccentPreset.SPOTIFY_GREEN)
        settings.setHapticFeedbackEnabled(false)
        settings.setHomeSectionOrder(HomeSectionType.entries.reversed())
        settings.createLibraryFolder("Sommer ☀", listOf("backuptest1", "backuptest2"))
        settings.togglePinnedPlaylist("backuptest1")
        settings.setPlaylistSortOption("backuptest1", "TITLE_ASC")
        settings.recordPlaylistPlayed("backuptest1")
        settings.setPodcastNotificationsEnabled(true)
        equalizer.saveCustomPreset("Testklang")
        equalizer.setBandGain(2, 3.5f)
        equalizer.setBassBoost(20f)
        val wake = MusicAlarmConfig(enabled = true, hour = 5, minute = 55, fadeInDurationSec = 45, repeatDays = setOf(2, 4))
        alarms.updateConfig(wake)
        oldPhone.mergeBackup(listOf(record("h1", minutesAgo = 300), record("h2", minutesAgo = 600)))
        waitForSettings("Ausgangslage gespeichert") { current ->
            current.appLanguage == AppLanguage.FRENCH && current.podcastNotificationsEnabled &&
                current.themeMode == ThemeMode.LIGHT && !current.hapticFeedbackEnabled
        }
        // Alle Schreibaufträge sind durch, wenn der letzte Stand unverändert bleibt
        delay(500L)
        val savedSettings = settings.settings.value
        val savedSound = equalizer.state.value.sound()
        val summary = repositoryWith(oldPhone).create(uri).getOrThrow()
        assertTrue(file.length() > 0L)
        assertEquals(2, summary.historyCount)
        assertTrue(summary.folderCount >= 1)

        // Neues Handy: andere Einstellungen, anderer Klang, kein Wecker, eigener Hörverlauf
        val newPhone = historyIn("neu")
        newPhone.mergeBackup(listOf(record("h3", minutesAgo = 5), record("h2", minutesAgo = 600)))
        settings.backupStore.updateData { it.toMutablePreferences().apply { clear() } }
        settings.setAppLanguage(AppLanguage.ITALIAN)
        settings.setThemeMode(ThemeMode.OLED_BLACK)
        equalizer.backupStore.updateData { it.toMutablePreferences().apply { clear() } }
        alarms.updateConfig(MusicAlarmConfig())
        waitUntil("Oberfläche auf Italienisch") { currentAppStrings.language == ResolvedLanguage.IT }
        waitForSettings("Dunkles Design") { it.themeMode == ThemeMode.OLED_BLACK }
        assertNotEquals(savedSound, equalizer.state.value.sound())
        waitUntil("Podcast-Prüfung abgeschaltet") { !isPodcastCheckPlanned() }

        val repository = repositoryWith(newPhone)
        val content = repository.read(uri).getOrThrow()
        assertEquals(AppLanguage.ITALIAN, settings.settings.value.appLanguage)
        val report = repository.restore(content).getOrThrow()
        // Welcher Zweig geprüft wird, hängt von den Erlaubnissen auf dem Gerät ab
        Log.i("BackupOnDeviceTest", "Wecker ${report.alarmOutcome}, Benachrichtigungen gesperrt: ${report.notificationsNotAllowed}")

        // Gilt sofort, ohne Neustart: Flows, Sprache, Klang, Wecker und Hintergrundprüfung
        val expected = savedSettings.copy(podcastNotificationsEnabled = !report.notificationsNotAllowed)
        waitForSettings("Einstellungen wieder da") { it == expected }
        waitUntil("Oberfläche auf Französisch") { currentAppStrings.language == ResolvedLanguage.FR }
        assertEquals(savedSound, equalizer.state.value.sound())
        assertEquals(setOf("h1", "h2", "h3"), newPhone.sessions.value.map { it.id }.toSet())
        assertEquals(1, report.addedHistoryCount)
        assertEquals(wake, alarms.config.value)
        if (alarms.canScheduleExactAlarms()) {
            assertEquals(AlarmOutcome.ACTIVE, report.alarmOutcome)
            assertNotNull(context.getSystemService(AlarmManager::class.java).nextAlarmClock)
        } else {
            assertEquals(AlarmOutcome.INEXACT, report.alarmOutcome)
        }
        if (report.notificationsNotAllowed) {
            assertFalse(isPodcastCheckPlanned())
        } else {
            waitUntil("Podcast-Prüfung wieder geplant") { isPodcastCheckPlanned() }
        }
    }

    /** Der Hörverlauf behält höchstens 3000 Einträge aus 180 Tagen, auch nach dem Zusammenführen. */
    @Test
    fun theMergedHistoryKeepsItsLimitsAndIsStored() = runBlocking<Unit> {
        val history = historyIn("voll")
        history.mergeBackup(List(2_999) { record("a$it", minutesAgo = 10L + it) })
        val added = history.mergeBackup(
            listOf(
                record("neu", minutesAgo = 5),
                record("zu viel", minutesAgo = 5_000),
                record("zu alt", minutesAgo = 200L * 24 * 60),
            ),
        )
        assertEquals(1, added)
        assertEquals(3_000, history.sessions.value.size)
        assertEquals("neu", history.sessions.value.first().id)
        assertEquals(history.sessions.value, historyIn("voll").loadedSessions())
    }

    @Test
    fun theAppItselfWritesAReadableFileWithoutCredentials() = runBlocking<Unit> {
        val summary = container.backupRepository.create(uri).getOrThrow()
        val content = container.backupRepository.read(uri).getOrThrow()
        assertEquals(summary, container.backupRepository.summaryOf(content))
        assertEquals(container.listeningHistoryRepository.loadedSessions().size, content.history.size)
        val text = file.readText()
        listOf("token", "verifier", "client_id", "device_id", "selected_app_icon_id").forEach {
            assertFalse("„$it“ steht in der Sicherung", text.contains(it, ignoreCase = true))
        }
    }

    @Test
    fun aShorterBackupFullyReplacesALongerFile() = runBlocking<Unit> {
        file.writeText("x".repeat(3_000_000))
        container.backupRepository.create(uri).getOrThrow()
        assertTrue(file.length() < 3_000_000L)
        assertTrue(container.backupRepository.read(uri).isSuccess)
    }

    @Test
    fun aFailedWriteLeavesEverythingAsItWas() = runBlocking<Unit> {
        val oldPhone = historyIn("alt")
        oldPhone.mergeBackup(listOf(record("h1", minutesAgo = 300)))
        settings.setThemeMode(ThemeMode.LIGHT)
        waitForSettings("Helles Design") { it.themeMode == ThemeMode.LIGHT }
        equalizer.setBandGain(1, -2.5f)
        repositoryWith(oldPhone).create(uri).getOrThrow()

        val newPhone = historyIn("neu")
        newPhone.mergeBackup(listOf(record("h2", minutesAgo = 5)))
        settings.setThemeMode(ThemeMode.OLED_BLACK)
        waitForSettings("Dunkles Design") { it.themeMode == ThemeMode.OLED_BLACK }
        equalizer.selectPreset("flat")
        val repository = repositoryWith(newPhone)
        val content = repository.read(uri).getOrThrow()
        val before = Triple(settings.backupStore.data.first(), equalizer.backupStore.data.first(), alarms.config.value)
        val soundBefore = equalizer.state.value.sound()

        // Ohne den Ordner lässt sich der Hörverlauf, der als Letztes an der Reihe ist, nicht schreiben
        File(folder, "neu").deleteRecursively()
        val problem = (repository.restore(content).exceptionOrNull() as BackupException).problem
        assertEquals(BackupProblem.NOT_RESTORED, problem)
        assertEquals(before, Triple(settings.backupStore.data.first(), equalizer.backupStore.data.first(), alarms.config.value))
        assertEquals(soundBefore, equalizer.state.value.sound())
        assertEquals(ThemeMode.OLED_BLACK, settings.settings.first().themeMode)
        assertEquals(listOf("h2"), newPhone.sessions.value.map { it.id })
    }

    private fun isPodcastCheckPlanned() = context.getSystemService(JobScheduler::class.java).allPendingJobs
        .any { it.service.className == PodcastCheckJobService::class.java.name }
}
