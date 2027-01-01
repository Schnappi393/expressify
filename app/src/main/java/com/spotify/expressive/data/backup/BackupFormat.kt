package com.spotify.expressive.data.backup

import androidx.datastore.preferences.core.Preferences
import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.data.settings.AppIconOption
import com.spotify.expressive.system.MusicAlarmConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Gründe, aus denen Sichern oder Wiederherstellen scheitert. Den Text dazu wählt die Oberfläche in der App-Sprache. */
enum class BackupProblem {
    /** Auf dem Gerät gibt es keine Dateiauswahl. */
    NO_FILE_PICKER,
    CANNOT_WRITE,
    CANNOT_READ,
    TOO_LARGE,

    /** Beschädigt oder gar keine Sicherung von Expressify. */
    NOT_A_BACKUP,

    /** Aus einer neueren App-Version, die das Format geändert hat. */
    NEWER_FORMAT,

    /** Das Wiederherstellen ist gescheitert, alles ist wie vorher. */
    NOT_RESTORED,

    /** Das Wiederherstellen ist gescheitert, und der alte Stand ließ sich nicht ganz zurückholen. */
    PARTLY_RESTORED,
}

class BackupException(val problem: BackupProblem, cause: Throwable? = null) : Exception(problem.name, cause)

/**
 * Inhalt einer geprüften Sicherung.
 *
 * In [settings] und [equalizer] bedeutet `null`, dass beim Sichern der Standardwert galt. Schlüssel, die in der Datei
 * fehlen oder unbrauchbar sind, stehen gar nicht darin und bleiben beim Wiederherstellen unverändert.
 */
data class BackupContent(
    val createdAtMs: Long?,
    val appVersion: String,
    val settings: Map<String, Any?>,
    val equalizer: Map<String, Any?>,
    val alarm: JsonObject?,
    val appIcon: AppIconOption?,
    val history: List<ListeningSessionRecord>,
    /** Angaben, die zwar in der Datei stehen, aber nicht zu gebrauchen sind. */
    val unusableCount: Int,
)

/** Schreibt und prüft Sicherungsdateien. Kennt nur Texte und Werte, keine Android-Klassen und keine Speicherorte. */
internal object BackupFormat {
    /**
     * Nur erhöhen, wenn ältere App-Versionen die Datei falsch verstehen würden. Für neue Schlüssel ist das nicht nötig:
     * Unbekannte Felder werden überlesen, fehlende lassen den jetzigen Wert stehen.
     */
    const val VERSION = 1

    /** Ein voller Hörverlauf mit 3000 Einträgen braucht etwa 1,3 MB, selbst mit sehr langen Titeln unter 5 MB. */
    const val MAX_BYTES = 8 * 1024 * 1024

    private const val FILE_TYPE = "expressify-backup"
    private const val MAX_LISTENED_MS = 7 * DAY_MS

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(
        createdAtMs: Long,
        appVersion: String,
        settings: Preferences,
        equalizer: Preferences,
        alarm: MusicAlarmConfig,
        appIcon: AppIconOption,
        history: List<ListeningSessionRecord>,
    ): ByteArray = json.encodeToString(
        buildJsonObject {
            put("type", FILE_TYPE)
            put("format", VERSION)
            put("appVersion", appVersion)
            put("createdAt", Instant.ofEpochMilli(createdAtMs).truncatedTo(ChronoUnit.SECONDS).toString())
            put("settings", savedValues(BackupCatalog.settings, settings, createdAtMs))
            put("equalizer", savedValues(BackupCatalog.equalizer, equalizer, createdAtMs))
            put("alarm", json.encodeToJsonElement(alarm))
            put("appIcon", appIcon.id)
            put("history", json.encodeToJsonElement(history.filter { it.isPlausible(createdAtMs) }))
        },
    ).encodeToByteArray()

    /**
     * Nur Schlüssel aus dem Katalog: So gelangt nichts in die Datei, was dort nicht ausdrücklich freigegeben ist.
     * Ein Wert, den das Wiederherstellen ablehnen würde, bleibt gleich draußen.
     */
    private fun savedValues(keys: List<CatalogKey>, prefs: Preferences, nowMs: Long): JsonObject {
        val stored = prefs.asMap().mapKeys { it.key.name }
        return buildJsonObject {
            keys.filterIsInstance<SavedKey<*>>().forEach { key ->
                val element = jsonOf(stored[key.name]) ?: return@forEach
                if (element is JsonNull || key.rule.check(element, nowMs) != null) put(key.name, element)
            }
        }
    }

    /** Liest und prüft eine Datei vollständig, ohne etwas zu verändern. Wirft [BackupException], wenn sie nicht zu gebrauchen ist. */
    fun decode(bytes: ByteArray, nowMs: Long, supportedVersion: Int = VERSION): BackupContent {
        if (bytes.size > MAX_BYTES) throw BackupException(BackupProblem.TOO_LARGE)
        val root = runCatching {
            val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
            // Fremde Dateien gar nicht erst zerlegen: Millionen kleiner Werte könnten den Speicher des Handys füllen
            require(FILE_TYPE in text) { "Kennzeichen fehlt" }
            json.parseToJsonElement(text).jsonObject
        }.getOrElse { throw BackupException(BackupProblem.NOT_A_BACKUP, it) }

        val version = root.number("format")
        if (root.string("type") != FILE_TYPE || version == null || version < 1) {
            throw BackupException(BackupProblem.NOT_A_BACKUP)
        }
        if (version > supportedVersion) throw BackupException(BackupProblem.NEWER_FORMAT)

        val reader = SectionReader(root, nowMs)
        val content = BackupContent(
            createdAtMs = root.string("createdAt")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
            appVersion = root.string("appVersion").orEmpty().take(20),
            settings = reader.values("settings", BackupCatalog.settings),
            equalizer = reader.values("equalizer", BackupCatalog.equalizer),
            alarm = reader.alarm(),
            appIcon = reader.appIcon(),
            history = reader.history(),
            unusableCount = reader.unusableCount,
        )
        val isEmpty = content.settings.isEmpty() && content.equalizer.isEmpty() && content.alarm == null &&
            content.appIcon == null && content.history.isEmpty()
        if (isEmpty) throw BackupException(BackupProblem.NOT_A_BACKUP)
        return content
    }

    /** Wecker nach dem Wiederherstellen: Felder, die in der Sicherung fehlen, behalten ihren Wert aus [current]. */
    fun restoredAlarm(current: MusicAlarmConfig, saved: JsonObject): MusicAlarmConfig =
        json.decodeFromJsonElement(JsonObject(json.encodeToJsonElement(current).jsonObject + saved))

    /** Anzahl der Einträge eines Werts, der als JSON-Liste gespeichert ist. */
    fun listSize(raw: Any?): Int =
        (raw as? String)?.let { runCatching { json.parseToJsonElement(it) as JsonArray }.getOrNull()?.size } ?: 0

    private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.number(name: String): Int? =
        (this[name] as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toIntOrNull()

    /** Liest die einzelnen Abschnitte und zählt dabei, was unbrauchbar ist. */
    private class SectionReader(private val root: JsonObject, private val nowMs: Long) {
        var unusableCount = 0
            private set

        /** Ein Abschnitt, der fehlt, ist in Ordnung; einer mit falscher Art zählt als unbrauchbar. */
        private inline fun <reified T : JsonElement> section(name: String): T? = when (val element = root[name]) {
            null, JsonNull -> null
            is T -> element
            else -> null.also { unusableCount++ }
        }

        fun values(name: String, keys: List<CatalogKey>): Map<String, Any?> {
            val stored = section<JsonObject>(name) ?: return emptyMap()
            val usable = LinkedHashMap<String, Any?>()
            keys.filterIsInstance<SavedKey<*>>().forEach { key ->
                val element = stored[key.name] ?: return@forEach
                val value = element.takeUnless { it is JsonNull }?.let { key.rule.check(it, nowMs) }
                if (value != null || element is JsonNull) usable[key.name] = value else unusableCount++
            }
            return usable
        }

        fun alarm(): JsonObject? {
            val saved = section<JsonObject>("alarm") ?: return null
            val isUsable = runCatching { json.decodeFromJsonElement<MusicAlarmConfig>(saved).isPlausible() }.getOrDefault(false)
            if (!isUsable) unusableCount++
            return saved.takeIf { isUsable }
        }

        fun appIcon(): AppIconOption? {
            val saved = section<JsonPrimitive>("appIcon") ?: return null
            val icon = AppIconOption.entries.firstOrNull { it.id == saved.content }
            if (icon == null) unusableCount++
            return icon
        }

        fun history(): List<ListeningSessionRecord> = section<JsonArray>("history").orEmpty()
            .mapNotNull { element ->
                val record = runCatching { json.decodeFromJsonElement<ListeningSessionRecord>(element) }.getOrNull()
                if (record?.isPlausible(nowMs) == true) record else null.also { unusableCount++ }
            }
            .distinctBy { it.id }
    }

    /** Ein Wecker mit nur einer falschen Angabe klingelt zur falschen Zeit, deshalb gilt er ganz oder gar nicht. */
    private fun MusicAlarmConfig.isPlausible(): Boolean =
        hour in 0..23 && minute in 0..59 && fadeInDurationSec in 5..120 && repeatDays.all { it in 1..7 } &&
            targetType in setOf(MusicAlarmConfig.TARGET_LIKED_SONGS, MusicAlarmConfig.TARGET_PLAYLIST) &&
            (targetPlaylistUri.isNullOrBlank() || targetPlaylistUri.startsWith("spotify:"))

    private fun ListeningSessionRecord.isPlausible(nowMs: Long): Boolean =
        id.isNotBlank() && uri.isNotBlank() && startedAtEpochMs in 1L..nowMs + DAY_MS &&
            durationMs in 0L..MAX_LISTENED_MS && listenedMs in 0L..MAX_LISTENED_MS
}
