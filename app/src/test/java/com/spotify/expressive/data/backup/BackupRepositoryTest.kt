package com.spotify.expressive.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.spotify.expressive.data.backup.BackupSamples.NOW
import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.data.history.mergeListeningHistory
import com.spotify.expressive.data.settings.AppIconOption
import com.spotify.expressive.system.MusicAlarmConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Sichert und stellt mit echten DataStore-Dateien wieder her; nur Wecker, Verlauf und Dateiauswahl sind nachgestellt. */
class BackupRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings = FlakyStore("settings")
    private val equalizer = FlakyStore("equalizer")
    private val app = FakeApp()
    private val repository = BackupRepository(settings, equalizer, app, now = { app.nowMs })

    @After
    fun tearDown() = scope.cancel()

    /** Echter DataStore, dessen Schreiben sich auf Wunsch verhindern lässt. */
    private inner class FlakyStore(name: String) : DataStore<Preferences> {
        private val store = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name.preferences_pb") }
        var writesUntilFailure = Int.MAX_VALUE

        override val data: Flow<Preferences> get() = store.data
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (writesUntilFailure-- <= 0) throw IOException("Speicher voll")
            return store.updateData(transform)
        }

        suspend fun fill(content: Preferences) = store.updateData { content }
    }

    private class FakeApp : BackupAppAccess {
        var nowMs = NOW
        val files = mutableMapOf<String, ByteArray>()
        var records = emptyList<ListeningSessionRecord>()
        var historyFails = false
        var alarmFailsOnce = false
        var iconChanges = 0
        var alarmChanges = 0
        var beforeHistory: suspend () -> Unit = {}

        override val appVersion = "1.10.13"
        override var alarm = MusicAlarmConfig()
        override var appIcon = AppIconOption.EXPRESSIVE
        override var canSetExactAlarms = true
        override var canPostNotifications = true

        override fun applyAlarm(config: MusicAlarmConfig) {
            alarm = config
            alarmChanges++
            if (alarmFailsOnce) {
                alarmFailsOnce = false
                throw IllegalStateException("Kein Wecker")
            }
        }

        override fun applyAppIcon(icon: AppIconOption): Boolean {
            appIcon = icon
            iconChanges++
            return true
        }

        override suspend fun history() = records

        override suspend fun mergeHistory(records: List<ListeningSessionRecord>): Int {
            beforeHistory()
            if (historyFails) throw IOException("Speicher voll")
            val before = this.records.size
            this.records = mergeListeningHistory(this.records, records)
            return this.records.size - before
        }

        override fun openInput(uri: String): InputStream? = when (uri) {
            "endlos" -> object : InputStream() {
                override fun read() = ' '.code
            }
            "verboten" -> throw SecurityException("Keine Berechtigung")
            else -> files[uri]?.inputStream()
        }

        override fun openOutput(uri: String): OutputStream? = when (uri) {
            "nichts" -> null
            "verboten" -> throw FileNotFoundException("Keine Berechtigung")
            "voll" -> object : ByteArrayOutputStream() {
                override fun close() = throw IOException("Speicher voll")
            }
            else -> object : ByteArrayOutputStream() {
                override fun close() {
                    files[uri] = toByteArray()
                }
            }
        }
    }

    private suspend fun fillWithSamples() {
        settings.fill(BackupSamples.settings())
        equalizer.fill(BackupSamples.equalizer())
        app.alarm = BackupSamples.alarm
        app.appIcon = AppIconOption.NEON_MIDNIGHT
        app.records = BackupSamples.history
    }

    private suspend fun savedSettings() = settings.data.first().savedValues(BackupCatalog.settings)
    private suspend fun savedEqualizer() = equalizer.data.first().savedValues(BackupCatalog.equalizer)

    private suspend fun restore(uri: String = "datei") = repository.read(uri).mapCatching { repository.restore(it).getOrThrow() }

    private fun problemOf(result: Result<*>) = (result.exceptionOrNull() as? BackupException)?.problem

    @Test
    fun everythingIsBackAfterARestore() = runBlocking {
        fillWithSamples()
        val before = Triple(savedSettings(), savedEqualizer(), app.alarm)
        val summary = repository.create("datei").getOrThrow()
        assertEquals(2, summary.folderCount)
        assertEquals(2, summary.pinnedCount)
        assertEquals(1, summary.soundProfileCount)
        assertEquals(1, summary.podcastCount)
        assertEquals(3, summary.historyCount)
        assertEquals(6 to 45, summary.alarm?.run { hour to minute })
        assertEquals(NOW, summary.createdAtMs)

        // Alles anders: neue Installation mit eigenen Werten und eigenem Verlauf
        settings.fill(BackupSamples.settings(flagValue = true))
        settings.edit { it[stringPreferencesKey("theme_mode")] = "DARK" }
        equalizer.edit { it.clear() }
        app.alarm = MusicAlarmConfig()
        app.records = listOf(BackupSamples.record("neu", minutesAgo = 1))

        val report = restore().getOrThrow()
        assertEquals(before, Triple(savedSettings(), savedEqualizer(), app.alarm))
        assertEquals(setOf("h1", "h2", "h3", "neu"), app.records.map { it.id }.toSet())
        assertEquals(3, report.addedHistoryCount)
        assertEquals(AlarmOutcome.ACTIVE, report.alarmOutcome)
        assertEquals(0, report.unusableCount)
    }

    @Test
    fun valuesChangedAfterTheBackupReturnToTheirDefault() = runBlocking {
        val haptics = booleanPreferencesKey("haptics")
        repository.create("datei").getOrThrow()
        settings.edit { it[haptics] = false }
        restore().getOrThrow()
        assertNull(settings.data.first()[haptics])
    }

    @Test
    fun keysOutsideTheBackupStayUntouched() = runBlocking {
        fillWithSamples()
        app.files["datei"] = """{"type":"expressify-backup","format":1,"settings":{"theme_mode":"DARK"}}""".encodeToByteArray()
        val before = savedSettings()
        val report = restore().getOrThrow()
        assertEquals(before + ("theme_mode" to "DARK"), savedSettings())
        assertEquals(BackupSamples.SECRET, settings.data.first()[stringPreferencesKey("access_token")])
        assertEquals(BackupSamples.equalizer().savedValues(BackupCatalog.equalizer), savedEqualizer())
        assertEquals(BackupSamples.alarm, app.alarm)
        assertEquals(AlarmOutcome.UNCHANGED, report.alarmOutcome)
        assertNull(report.otherAppIcon)
    }

    @Test
    fun credentialsInTheStoresNeverReachTheFile() = runBlocking {
        fillWithSamples()
        repository.create("datei").getOrThrow()
        assertFalse(BackupSamples.SECRET in app.files.getValue("datei").decodeToString())
    }

    // --- Ganz oder gar nicht ---

    @Test
    fun aFailureAtAnyStepBringsBackTheOldState() = runBlocking {
        fillWithSamples()
        repository.create("datei").getOrThrow()
        mapOf<String, FakeApp.() -> Unit>(
            "Einstellungen" to { settings.writesUntilFailure = 0 },
            "Equalizer" to { equalizer.writesUntilFailure = 0 },
            "Wecker" to { alarmFailsOnce = true },
            "Hörverlauf" to { historyFails = true },
        ).forEach { (step, breakIt) ->
            app.historyFails = false
            settings.fill(BackupSamples.settings(flagValue = true))
            equalizer.fill(BackupSamples.equalizer(flagValue = true))
            val oldAlarm = MusicAlarmConfig(enabled = true, hour = 9, repeatDays = setOf(7))
            val oldRecords = listOf(BackupSamples.record("alt"))
            app.alarm = oldAlarm
            app.records = oldRecords
            val before = savedSettings() to savedEqualizer()

            app.breakIt()
            assertEquals(step, BackupProblem.NOT_RESTORED, problemOf(restore()))
            settings.writesUntilFailure = Int.MAX_VALUE
            equalizer.writesUntilFailure = Int.MAX_VALUE
            assertEquals(step, before, savedSettings() to savedEqualizer())
            assertEquals(step, oldAlarm, app.alarm)
            assertEquals(step, oldRecords, app.records)
        }
    }

    @Test
    fun aFailedRollbackIsReportedHonestly() = runBlocking {
        fillWithSamples()
        repository.create("datei").getOrThrow()
        equalizer.fill(BackupSamples.equalizer(flagValue = true))
        val before = savedEqualizer()
        // Der erste Schreibvorgang der Einstellungen klappt, das Zurückholen nicht mehr
        settings.writesUntilFailure = 1
        app.historyFails = true
        assertEquals(BackupProblem.PARTLY_RESTORED, problemOf(restore()))
        // Was sich zurückholen ließ, ist trotzdem zurück
        assertEquals(before, savedEqualizer())
    }

    @Test
    fun aRestoreRunsToTheEndEvenIfTheScreenIsGone() = runBlocking {
        fillWithSamples()
        repository.create("datei").getOrThrow()
        app.records = emptyList()
        val reached = CompletableDeferred<Unit>()
        val goOn = CompletableDeferred<Unit>()
        app.beforeHistory = {
            reached.complete(Unit)
            goOn.await()
        }
        val content = repository.read("datei").getOrThrow()
        val screen = launch(Dispatchers.Default) { repository.restore(content) }
        reached.await()
        screen.cancel()
        goOn.complete(Unit)
        screen.cancelAndJoin()
        assertEquals(3, app.records.size)
    }

    // --- Wecker, Benachrichtigungen, App-Symbol ---

    private suspend fun restoreAlarm(saved: MusicAlarmConfig, current: MusicAlarmConfig = MusicAlarmConfig()): RestoreReport {
        app.alarm = saved
        repository.create("datei").getOrThrow()
        app.alarm = current
        return restore().getOrThrow()
    }

    private val presentAlarm = MusicAlarmConfig(enabled = true, hour = 8, minute = 15)

    /** Genau wie beim Einschalten in der App: Ohne die Erlaubnis klingelt er nur etwas ungenauer. */
    @Test
    fun withoutThePermissionTheAlarmIsSetAnyway() = runBlocking {
        app.canSetExactAlarms = false
        listOf(MusicAlarmConfig(), presentAlarm).forEach { current ->
            val report = restoreAlarm(BackupSamples.alarm, current)
            assertEquals(AlarmOutcome.INEXACT, report.alarmOutcome)
            assertEquals(BackupSamples.alarm, report.alarm)
            assertEquals(BackupSamples.alarm, app.alarm)
        }
    }

    @Test
    fun aPresentAlarmSurvivesAnOldOneTimeAlarm() = runBlocking {
        listOf(true, false).forEach { canSetExactAlarms ->
            app.nowMs = NOW
            app.canSetExactAlarms = canSetExactAlarms
            app.alarm = BackupSamples.alarm.copy(repeatDays = emptySet())
            repository.create("datei").getOrThrow()
            app.alarm = presentAlarm
            app.nowMs = NOW + 3 * DAY_MS
            val changesBefore = app.alarmChanges
            val report = restore().getOrThrow()
            assertEquals(AlarmOutcome.PRESENT_KEPT, report.alarmOutcome)
            assertEquals(presentAlarm, report.alarm)
            assertEquals(presentAlarm, app.alarm)
            assertEquals("Der laufende Wecker darf gar nicht angefasst werden", changesBefore, app.alarmChanges)
        }
    }

    @Test
    fun anOldOneTimeAlarmDoesNotRingAgain() = runBlocking {
        val once = BackupSamples.alarm.copy(repeatDays = emptySet())
        assertEquals(AlarmOutcome.ACTIVE, restoreAlarm(once).alarmOutcome)
        assertTrue(app.alarm.enabled)

        app.alarm = once
        repository.create("datei").getOrThrow()
        app.alarm = MusicAlarmConfig()
        app.nowMs = NOW + 3 * DAY_MS
        assertEquals(AlarmOutcome.ALREADY_PASSED, restore().getOrThrow().alarmOutcome)
        assertEquals(once.copy(enabled = false), app.alarm)
    }

    @Test
    fun aRepeatingAlarmStaysActiveHoweverOldTheBackupIs() = runBlocking {
        app.alarm = BackupSamples.alarm
        repository.create("datei").getOrThrow()
        app.alarm = MusicAlarmConfig()
        app.nowMs = NOW + 300 * DAY_MS
        assertEquals(AlarmOutcome.ACTIVE, restore().getOrThrow().alarmOutcome)
        assertEquals(BackupSamples.alarm, app.alarm)
    }

    @Test
    fun switchingOffAPresentAlarmIsReported() = runBlocking {
        val off = BackupSamples.alarm.copy(enabled = false)
        assertEquals(AlarmOutcome.TURNED_OFF, restoreAlarm(off, current = BackupSamples.alarm).alarmOutcome)
        assertEquals(AlarmOutcome.UNCHANGED, restoreAlarm(off, current = off).alarmOutcome)
        assertFalse(app.alarm.enabled)
    }

    @Test
    fun podcastNotificationsNeedThePermission() = runBlocking {
        val notifications = booleanPreferencesKey("podcast_notifications_enabled")
        settings.edit { it[notifications] = true }
        repository.create("datei").getOrThrow()

        settings.edit { it.clear() }
        app.canPostNotifications = false
        assertTrue(restore().getOrThrow().notificationsNotAllowed)
        assertEquals(false, settings.data.first()[notifications])

        app.canPostNotifications = true
        assertFalse(restore().getOrThrow().notificationsNotAllowed)
        assertEquals(true, settings.data.first()[notifications])
    }

    @Test
    fun newReleaseNotificationsNeedThePermissionToo() = runBlocking {
        val podcasts = booleanPreferencesKey("podcast_notifications_enabled")
        val newReleases = booleanPreferencesKey("new_release_notifications_enabled")
        settings.edit {
            it[podcasts] = false
            it[newReleases] = true
        }
        repository.create("datei").getOrThrow()

        settings.edit { it.clear() }
        app.canPostNotifications = false
        assertTrue(restore().getOrThrow().notificationsNotAllowed)
        assertEquals(false, settings.data.first()[newReleases])
        assertEquals(false, settings.data.first()[podcasts])

        app.canPostNotifications = true
        assertFalse(restore().getOrThrow().notificationsNotAllowed)
        assertEquals(true, settings.data.first()[newReleases])
        assertEquals(false, settings.data.first()[podcasts])
    }

    @Test
    fun theAppIconIsOfferedButNeverChangedByItself() = runBlocking {
        app.appIcon = AppIconOption.OLED_MINIMAL
        repository.create("datei").getOrThrow()
        assertNull(restore().getOrThrow().otherAppIcon)

        app.appIcon = AppIconOption.EXPRESSIVE
        assertEquals(AppIconOption.OLED_MINIMAL, restore().getOrThrow().otherAppIcon)
        assertEquals(0, app.iconChanges)
        assertTrue(repository.applyAppIcon(AppIconOption.OLED_MINIMAL))
        assertEquals(AppIconOption.OLED_MINIMAL, app.appIcon)
    }

    // --- Was danach leer wäre ---

    private suspend fun emptiedParts() = repository.emptiedParts(repository.read("datei").getOrThrow()).getOrThrow()

    @Test
    fun partsThatWouldBecomeEmptyAreNamed() = runBlocking {
        // Nie benutzt und wieder geleert steht verschieden im Speicher, ist aber beides leer
        repository.create("nie").getOrThrow()
        settings.edit {
            it[stringPreferencesKey("library_folders")] = "[]"
            it[stringPreferencesKey("pinned_playlist_ids")] = ""
        }
        equalizer.edit { it[stringPreferencesKey("eq_custom_presets_json")] = "[]" }
        repository.create("geleert").getOrThrow()
        fillWithSamples()
        listOf("nie", "geleert").forEach {
            app.files["datei"] = app.files.getValue(it)
            assertEquals(it, BackupPart.entries.toSet(), emptiedParts())
        }

        // Genau diese Bereiche sind danach auch wirklich leer
        restore().getOrThrow()
        assertEquals(0, repository.create("danach").getOrThrow().run { folderCount + pinnedCount + soundProfileCount })
        assertEquals("Was jetzt schon leer ist, geht nicht verloren", emptySet<BackupPart>(), emptiedParts())
    }

    @Test
    fun partsWithContentOrMissingInTheFileAreNotNamed() = runBlocking {
        fillWithSamples()
        repository.create("datei").getOrThrow()
        assertEquals(emptySet<BackupPart>(), emptiedParts())

        app.files["datei"] = """{"type":"expressify-backup","format":1,"settings":{"theme_mode":"DARK","library_folders":7}}""".encodeToByteArray()
        assertEquals(emptySet<BackupPart>(), emptiedParts())
        val before = savedSettings()
        restore().getOrThrow()
        assertEquals(before + ("theme_mode" to "DARK"), savedSettings())
    }

    // --- Dateien ---

    @Test
    fun anUnwritableTargetIsReported() = runBlocking {
        listOf("nichts", "verboten", "voll").forEach {
            assertEquals(it, BackupProblem.CANNOT_WRITE, problemOf(repository.create(it)))
        }
    }

    @Test
    fun anUnreadableOrEndlessSourceIsReported() = runBlocking {
        listOf("gibt es nicht", "verboten").forEach {
            assertEquals(it, BackupProblem.CANNOT_READ, problemOf(repository.read(it)))
        }
        assertEquals(BackupProblem.TOO_LARGE, problemOf(repository.read("endlos")))
    }

    @Test
    fun readingAloneChangesNothing() = runBlocking {
        fillWithSamples()
        repository.create("datei").getOrThrow()
        val file = app.files.getValue("datei")
        settings.fill(BackupSamples.settings(flagValue = true))
        val before = savedSettings()
        repository.read("datei").getOrThrow()
        assertEquals(before, savedSettings())
        assertArrayEquals(file, app.files.getValue("datei"))
    }
}
