package com.spotify.expressive.data.backup

import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.data.settings.AppIconOption
import com.spotify.expressive.system.MusicAlarmConfig
import com.spotify.expressive.system.computeNextAlarmTriggerMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/** Alles, was die Sicherung außer den beiden Schlüssel-Wert-Speichern von der App braucht. */
interface BackupAppAccess {
    val appVersion: String
    val alarm: MusicAlarmConfig
    val appIcon: AppIconOption

    /** Für einen pünktlichen Wecker verlangt Android eine eigene Erlaubnis. */
    val canSetExactAlarms: Boolean
    val canPostNotifications: Boolean

    /** Speichert den Wecker und stellt ihn neu oder schaltet ihn ab. */
    fun applyAlarm(config: MusicAlarmConfig)
    fun applyAppIcon(icon: AppIconOption): Boolean
    suspend fun history(): List<ListeningSessionRecord>

    /** Ergänzt den Hörverlauf und liefert die Zahl der neuen Einträge. Wirft, ohne etwas zu ändern, wenn das Speichern scheitert. */
    suspend fun mergeHistory(records: List<ListeningSessionRecord>): Int
    fun openInput(uri: String): InputStream?
    fun openOutput(uri: String): OutputStream?
}

/** Was eine Sicherung enthält, zur Anzeige. */
@Immutable
data class BackupSummary(
    val createdAtMs: Long?,
    val appVersion: String,
    val hasSettings: Boolean,
    val folderCount: Int,
    val pinnedCount: Int,
    val hasEqualizer: Boolean,
    val soundProfileCount: Int,
    val podcastCount: Int,
    val alarm: MusicAlarmConfig?,
    val historyCount: Int,
    val unusableCount: Int,
)

/** Bereiche, die das Wiederherstellen leeren kann, ohne dass es in der Zusammenfassung sonst auffiele. */
enum class BackupPart { FOLDERS, PINNED_PLAYLISTS, SOUND_PROFILES }

enum class AlarmOutcome {
    /** War aus und bleibt aus, oder die Sicherung enthält keinen Wecker. */
    UNCHANGED,
    ACTIVE,
    TURNED_OFF,

    /** Aktiv, kann ohne die Erlaubnis für genaue Wecker aber etwas später klingeln, so wie beim Einschalten in der App. */
    INEXACT,

    /** Ein einmaliger Wecker, dessen Zeit seit der Sicherung schon vorbei ist. Er bleibt aus. */
    ALREADY_PASSED,

    /** Wie [ALREADY_PASSED], aber gerade ist ein anderer Wecker eingeschaltet. Der bleibt unverändert. */
    PRESENT_KEPT,
}

@Immutable
data class RestoreReport(
    val addedHistoryCount: Int,
    /** Wecker, so wie er jetzt gilt. */
    val alarm: MusicAlarmConfig,
    val alarmOutcome: AlarmOutcome,
    /** Podcast-Benachrichtigungen bleiben aus, weil Android sie der App nicht erlaubt. */
    val notificationsNotAllowed: Boolean,
    /** Gesichertes App-Symbol, falls gerade ein anderes gilt. Es wird nicht von selbst gewechselt, weil das die App schließen kann. */
    val otherAppIcon: AppIconOption?,
    val unusableCount: Int,
)

/** Sichert die Daten der App in eine Datei und stellt sie daraus ganz oder gar nicht wieder her. */
class BackupRepository(
    private val settingsStore: DataStore<Preferences>,
    private val equalizerStore: DataStore<Preferences>,
    private val app: BackupAppAccess,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Eine Sicherung soll nie einen halb wiederhergestellten Stand festhalten. */
    private val mutex = Mutex()

    /** Schreibt eine Sicherung nach [targetUri] und liefert, was sie enthält. */
    suspend fun create(targetUri: String): Result<BackupSummary> = toTheEnd(BackupProblem.CANNOT_WRITE) {
        val createdAtMs = now()
        val bytes = BackupFormat.encode(
            createdAtMs = createdAtMs,
            appVersion = app.appVersion,
            settings = settingsStore.data.first(),
            equalizer = equalizerStore.data.first(),
            alarm = app.alarm,
            appIcon = app.appIcon,
            history = app.history(),
        )
        // Erst prüfen, dann schreiben: So überschreibt nie eine unlesbare Datei eine ältere Sicherung
        val summary = summaryOf(BackupFormat.decode(bytes, createdAtMs))
        val output = app.openOutput(targetUri) ?: throw BackupException(BackupProblem.CANNOT_WRITE)
        output.use { it.write(bytes) }
        summary
    }

    /** Liest und prüft eine Sicherung, ohne etwas zu ändern. */
    suspend fun read(sourceUri: String): Result<BackupContent> = attempt(BackupProblem.CANNOT_READ) {
        val input = app.openInput(sourceUri) ?: throw BackupException(BackupProblem.CANNOT_READ)
        BackupFormat.decode(input.use { it.readAtMost(BackupFormat.MAX_BYTES + 1) }, now())
    }

    fun summaryOf(content: BackupContent) = BackupSummary(
        createdAtMs = content.createdAtMs,
        appVersion = content.appVersion,
        hasSettings = content.settings.isNotEmpty(),
        folderCount = BackupFormat.listSize(content.settings[BackupCatalog.FOLDERS]),
        pinnedCount = lineCount(content.settings[BackupCatalog.PINNED_PLAYLISTS]),
        hasEqualizer = content.equalizer.isNotEmpty(),
        soundProfileCount = BackupFormat.listSize(content.equalizer[BackupCatalog.SOUND_PROFILES]),
        podcastCount = lineCount(content.settings[BackupCatalog.PODCAST_PROGRESS]),
        alarm = content.alarm?.let { BackupFormat.restoredAlarm(MusicAlarmConfig(), it) },
        historyCount = content.history.size,
        unusableCount = content.unusableCount,
    )

    /** Bereiche, die in [content] leer sind, während es gerade welche gibt. Was in der Datei ganz fehlt, bleibt und zählt nicht. */
    suspend fun emptiedParts(content: BackupContent): Result<Set<BackupPart>> = attempt(BackupProblem.CANNOT_READ) {
        fun isEmptied(key: String, saved: Map<String, Any?>, present: Map<String, Any?>, count: (Any?) -> Int) =
            key in saved && count(saved[key]) == 0 && count(present[key]) > 0

        val settings = settingsStore.data.first().byName()
        val equalizer = equalizerStore.data.first().byName()
        buildSet {
            if (isEmptied(BackupCatalog.FOLDERS, content.settings, settings, BackupFormat::listSize)) add(BackupPart.FOLDERS)
            if (isEmptied(BackupCatalog.PINNED_PLAYLISTS, content.settings, settings, ::lineCount)) add(BackupPart.PINNED_PLAYLISTS)
            if (isEmptied(BackupCatalog.SOUND_PROFILES, content.equalizer, equalizer, BackupFormat::listSize)) add(BackupPart.SOUND_PROFILES)
        }
    }

    /** Ersetzt den jetzigen Stand durch [content]. Scheitert ein Schritt, kommt alles davor wieder zurück. */
    suspend fun restore(content: BackupContent): Result<RestoreReport> = toTheEnd(BackupProblem.NOT_RESTORED) {
        val blockedSwitches = BackupCatalog.notificationSwitches
            .filter { content.settings[it] == true && !app.canPostNotifications }
        val settings = content.settings + blockedSwitches.associateWith { false }
        val previousAlarm = app.alarm
        val savedAlarm = content.alarm?.let { BackupFormat.restoredAlarm(previousAlarm, it) }
        val alarmOutcome = savedAlarm?.let { outcomeOf(it, previousAlarm, content.createdAtMs) } ?: AlarmOutcome.UNCHANGED
        val newAlarm = savedAlarm?.takeUnless { alarmOutcome == AlarmOutcome.PRESENT_KEPT }
            ?.copy(enabled = alarmOutcome == AlarmOutcome.ACTIVE || alarmOutcome == AlarmOutcome.INEXACT)

        var addedHistoryCount = 0
        allOrNothing { undo ->
            undo.add(settingsStore.replace(BackupCatalog.settings, settings))
            undo.add(equalizerStore.replace(BackupCatalog.equalizer, content.equalizer))
            if (newAlarm != null) {
                undo.add { app.applyAlarm(previousAlarm) }
                app.applyAlarm(newAlarm)
            }
            // Zuletzt, weil der Verlauf sich selbst ganz oder gar nicht speichert und deshalb nie zurückgeholt werden muss
            if (content.history.isNotEmpty()) addedHistoryCount = app.mergeHistory(content.history)
        }
        RestoreReport(
            addedHistoryCount = addedHistoryCount,
            alarm = newAlarm ?: previousAlarm,
            alarmOutcome = alarmOutcome,
            notificationsNotAllowed = blockedSwitches.isNotEmpty(),
            otherAppIcon = content.appIcon?.takeIf { it != app.appIcon },
            unusableCount = content.unusableCount,
        )
    }

    suspend fun applyAppIcon(icon: AppIconOption): Boolean = withContext(Dispatchers.IO) { app.applyAppIcon(icon) }

    private fun outcomeOf(saved: MusicAlarmConfig, previous: MusicAlarmConfig, createdAtMs: Long?): AlarmOutcome = when {
        !saved.enabled -> if (previous.enabled) AlarmOutcome.TURNED_OFF else AlarmOutcome.UNCHANGED
        saved.repeatDays.isEmpty() && hasRungSince(createdAtMs ?: 0L, saved) ->
            if (previous.enabled) AlarmOutcome.PRESENT_KEPT else AlarmOutcome.ALREADY_PASSED
        !app.canSetExactAlarms -> AlarmOutcome.INEXACT
        else -> AlarmOutcome.ACTIVE
    }

    private fun hasRungSince(createdAtMs: Long, alarm: MusicAlarmConfig): Boolean =
        computeNextAlarmTriggerMillis(alarm.hour, alarm.minute, alarm.repeatDays, nowMillis = createdAtMs) <= now()

    /** Für alles, was schreibt: läuft auch dann zu Ende, wenn die Oberfläche zwischendurch verschwindet. */
    private suspend fun <T> toTheEnd(otherwise: BackupProblem, block: suspend () -> T): Result<T> =
        withContext(NonCancellable) { attempt(otherwise) { mutex.withLock { block() } } }

    private suspend fun <T> attempt(otherwise: BackupProblem, block: suspend () -> T): Result<T> =
        withContext(Dispatchers.IO) {
            try {
                Result.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                Result.failure(e)
            } catch (e: Throwable) {
                Result.failure(BackupException(otherwise, e))
            }
        }
}

private typealias Undo = suspend () -> Unit

/** Führt [block] aus. Scheitert er, laufen die bis dahin gesammelten Rücknahmen in umgekehrter Reihenfolge. */
private suspend fun allOrNothing(block: suspend (undo: MutableList<Undo>) -> Unit) {
    val undo = mutableListOf<Undo>()
    try {
        block(undo)
    } catch (e: Throwable) {
        // Jede Rücknahme bekommt ihre Chance, auch wenn eine andere scheitert
        val undone = undo.asReversed().map { step -> runCatching { step() }.isSuccess }.all { it }
        throw BackupException(if (undone) BackupProblem.NOT_RESTORED else BackupProblem.PARTLY_RESTORED, e)
    }
}

/** Schreibt alle [values] in einem Zug und liefert die Rücknahme dazu. */
private suspend fun DataStore<Preferences>.replace(keys: List<CatalogKey>, values: Map<String, Any?>): Undo {
    val affected = keys.filterIsInstance<SavedKey<*>>().filter { it.name in values }
    var previous = emptyMap<String, Any?>()
    edit { prefs ->
        previous = affected.associate { it.name to it.readFrom(prefs) }
        affected.forEach { it.writeTo(prefs, values[it.name]) }
    }
    return { edit { prefs -> affected.forEach { it.writeTo(prefs, previous[it.name]) } } }
}

private fun <T : Any> SavedKey<T>.readFrom(prefs: Preferences): T? = prefs[rule.key(name)]

/** [value] kommt immer aus der Regel dieses Schlüssels oder aus dem Speicher selbst und hat deshalb die passende Art. */
@Suppress("UNCHECKED_CAST")
private fun <T : Any> SavedKey<T>.writeTo(prefs: MutablePreferences, value: Any?) {
    if (value == null) prefs.remove(rule.key(name)) else prefs[rule.key(name)] = value as T
}

private fun Preferences.byName(): Map<String, Any?> = asMap().mapKeys { it.key.name }

private fun lineCount(raw: Any?): Int = (raw as? String).orEmpty().split('\n').count { it.isNotBlank() }

private fun InputStream.readAtMost(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (out.size() < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (count < 0) break
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}
