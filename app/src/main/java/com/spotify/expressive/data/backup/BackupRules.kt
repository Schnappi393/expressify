package com.spotify.expressive.data.backup

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.spotify.expressive.data.audio.EqualizerManager
import com.spotify.expressive.data.audio.EqualizerPreset
import com.spotify.expressive.data.settings.LibraryFolder
import com.spotify.expressive.domain.model.BlockedEntry
import com.spotify.expressive.data.settings.showRuleOf
import com.spotify.expressive.data.settings.songRangeOf
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Prüfregel für einen gespeicherten Wert: [check] liefert ihn bereinigt zurück oder `null`, wenn er unbrauchbar ist.
 *
 * [type] heißt wie die Schlüsselart im Quelltext, also „boolean“ für `booleanPreferencesKey`. [choices] nennt bei einer
 * festen Auswahl die erlaubten Werte.
 */
internal class ValueRule<T : Any>(
    val type: String,
    val key: (name: String) -> Preferences.Key<T>,
    val choices: List<String> = emptyList(),
    val check: (value: JsonElement, nowMs: Long) -> T?,
)

/** So steht ein gespeicherter Wert in der Datei; `null` bei einer Art, die es dort nicht gibt. */
internal fun jsonOf(value: Any?): JsonElement? = when (value) {
    null -> JsonNull
    is Boolean -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is String -> JsonPrimitive(value)
    is Set<*> -> JsonArray(value.map { JsonPrimitive(it.toString()) })
    else -> null
}

internal const val DAY_MS = 86_400_000L
private const val MAX_PLAY_COUNT = 1_000_000_000L
private val GAIN_RANGE = -8f..8f
private val PERCENT_RANGE = 0f..100f

private val rulesJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** Zahl oder Ja/Nein; ein Text in Anführungszeichen hat den falschen Typ. */
private val JsonElement.bare: String? get() = (this as? JsonPrimitive)?.takeUnless { it.isString }?.content

private val JsonElement.quoted: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Schalter an/aus. */
internal val flag = ValueRule("boolean", ::booleanPreferencesKey) { value, _ -> value.bare?.toBooleanStrictOrNull() }

/** Ganze Zahl; zu große und zu kleine Werte rücken an die erlaubte Grenze. */
internal fun int(range: IntRange) =
    ValueRule("int", ::intPreferencesKey) { value, _ -> value.bare?.toIntOrNull()?.coerceIn(range) }

internal fun long(range: LongRange) =
    ValueRule("long", ::longPreferencesKey) { value, _ -> value.bare?.toLongOrNull()?.coerceIn(range) }

internal fun float(range: ClosedFloatingPointRange<Float>) =
    ValueRule("float", ::floatPreferencesKey) { value, _ ->
        value.bare?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(range)
    }

/** Text. Ohne eigene Prüfung ist jeder Inhalt erlaubt. */
internal fun text(choices: List<String> = emptyList(), check: (raw: String, nowMs: Long) -> String? = { raw, _ -> raw }) =
    ValueRule("string", ::stringPreferencesKey, choices) { value, nowMs -> value.quoted?.let { check(it, nowMs) } }

/** Menge von Texten aus `stringSetPreferencesKey`. */
internal val textSet = ValueRule("stringSet", ::stringSetPreferencesKey) { value, _ ->
    (value as? JsonArray)?.map { it.quoted }?.takeIf { null !in it }?.filterNotNull()?.toSet()
}

/** Name eines Enum-Eintrags, zum Beispiel `oneOf(ThemeMode.entries)`. */
internal fun oneOf(entries: List<Enum<*>>) = code(entries.map { it.name })

/** Einer von mehreren festen Texten. */
internal fun code(allowed: List<String>) = text(allowed) { raw, _ -> raw.takeIf { it in allowed } }

/** Kennung, deren unbekannte Werte die App selbst ignoriert. */
internal val word = text { raw, _ -> raw.takeIf { Regex("""[\w-]{1,80}""").matches(it) } }

/** Mit Komma getrennte Reihenfolge. Unbekannte Namen fallen weg, fehlende ergänzt die App beim Lesen. */
internal fun order(entries: List<Enum<*>>): ValueRule<String> {
    val known = entries.map { it.name }
    return text(known) { raw, _ ->
        raw.split(',').map { it.trim() }.filter { it in known }.distinct().joinToString(",").ifEmpty { null }
    }
}

/** Eine Angabe je Zeile. Unbrauchbare Zeilen fallen weg; bleibt keine einzige übrig, gilt der ganze Wert als kaputt. */
private fun lines(keep: (line: String, nowMs: Long) -> Boolean) = text { raw, nowMs ->
    val all = raw.split('\n').filter { it.isNotBlank() }
    val usable = all.filter { keep(it, nowMs) }
    usable.joinToString("\n").takeIf { usable.isNotEmpty() || all.isEmpty() }
}

/** Wert einer Zeile „Kennung⇥Wert“. */
private fun pairValue(line: String): String? =
    line.substringAfter('\t', "").takeIf { it.isNotBlank() && line.substringBefore('\t').isNotBlank() }

/** Kennungen, eine je Zeile. */
internal val ids = lines { line, _ -> '\t' !in line }

/** Zeilen „Kennung⇥Wert“. */
internal val pairs = lines { line, _ -> pairValue(line) != null }

/** Zeilen „Kennung⇥Anzahl“. */
internal val counters = lines { line, _ -> (pairValue(line)?.toLongOrNull() ?: -1L) in 0L..MAX_PLAY_COUNT }

/** Zeilen „Kennung⇥Zeitpunkt“. Ein Zeitpunkt weit in der Zukunft würde sich nie mehr überholen lassen. */
internal val timestamps = lines { line, nowMs -> (pairValue(line)?.toLongOrNull() ?: -1L) in 0L..nowMs + DAY_MS }

/** Zeilen „Playlist@Zeitpunkt“ der schon gezählten Wiedergaben. */
internal val countedPlays = lines { line, _ -> line.substringAfterLast('@', "").toLongOrNull() != null }

/** Angefangene Podcast-Folgen, Aufbau wie in `SettingsRepository.encodeLocalPodcastProgress`. */
internal val podcastProgress = lines { line, nowMs ->
    val fields = line.split('\t')
    fields.size >= 9 && fields.take(3).none { it.isBlank() } &&
        fields.subList(6, 9).all { (it.toLongOrNull() ?: -1L) >= 0L } &&
        fields[8].toLong() <= nowMs + DAY_MS
}

/** Eigener Start und Schluss je Song, Aufbau wie in `PlaybackRuleStore`. */
internal val songRanges = lines { line, _ -> songRangeOf(line) != null }

/** Tempo und Intro je Podcast, Aufbau wie in `PlaybackRuleStore`. */
internal val podcastRules = lines { line, _ -> showRuleOf(line) != null }

/** Als JSON gespeicherte Liste. Ein unveränderter Wert behält seinen ursprünglichen Text. */
private inline fun <reified T> jsonList(crossinline clean: (List<T>) -> List<T>) = text { raw, _ ->
    runCatching { rulesJson.decodeFromString<List<T>>(raw) }.getOrNull()?.let { stored ->
        val usable = clean(stored)
        when {
            usable == stored -> raw
            usable.isEmpty() -> null
            else -> rulesJson.encodeToString(usable)
        }
    }
}

/** Ordner. Doppelte Kennungen würden die Liste in der Bibliothek abstürzen lassen. */
internal val folders = jsonList<LibraryFolder> { folders ->
    folders.filter { it.id.isNotBlank() && it.name.isNotBlank() }.distinctBy { it.id }
}

/** Sperrliste. Auch hier dürfen Kennungen nicht doppelt sein. */
internal val blockedMusic = jsonList<BlockedEntry> { entries ->
    entries.filter { it.id.isNotBlank() && it.name.isNotBlank() }.distinctBy { it.key }
}

/** Eigene Klangprofile, auf dieselben Grenzen gebracht wie im Equalizer. */
internal val soundProfiles = jsonList<EqualizerPreset> { profiles ->
    val builtInIds = EqualizerManager.BUILT_IN_PRESETS.map { it.id }
    profiles
        .filter { it.id.isNotBlank() && it.id !in builtInIds && it.name.isNotBlank() }
        .distinctBy { it.id }
        .map { profile ->
            profile.copy(
                bandGainsDb = List(EqualizerManager.BAND_COUNT) { band ->
                    profile.bandGainsDb.getOrElse(band) { 0f }.coerceIn(GAIN_RANGE)
                },
                bassBoostPercent = profile.bassBoostPercent.coerceIn(PERCENT_RANGE),
                virtualizerPercent = profile.virtualizerPercent.coerceIn(PERCENT_RANGE),
                isCustom = true,
            )
        }
}

/** Klangprofil je Audio-Ausgang. */
internal val soundRoutes = text { raw, _ ->
    raw.takeIf { runCatching { rulesJson.decodeFromString<Map<String, String>>(it) }.isSuccess }
}

/** Die fünf Regler des Equalizers in dB, mit Komma getrennt. Die Grenzen zieht der Equalizer beim Laden. */
internal val bandGains = text { raw, _ ->
    val gains = raw.split(',').map { it.toFloatOrNull() }
    raw.takeIf { gains.size == EqualizerManager.BAND_COUNT && gains.all { it != null && it.isFinite() } }
}
