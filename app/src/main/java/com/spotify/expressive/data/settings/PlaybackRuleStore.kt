package com.spotify.expressive.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.spotify.expressive.domain.playback.MAX_INTRO_MS
import com.spotify.expressive.domain.playback.SavedRules
import com.spotify.expressive.domain.playback.ShowRule
import com.spotify.expressive.domain.playback.SongRange
import com.spotify.expressive.domain.playback.SpeedMemory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.IOException

/** Gemerkte Ausschnitte und Podcast-Einstellungen, im selben Speicher wie die übrigen Einstellungen. */
class PlaybackRuleStore(private val dataStore: DataStore<Preferences>, scope: CoroutineScope) {

    val saved: StateFlow<SavedRules> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs ->
            SavedRules(
                songs = decodeSongRanges(prefs[KEY_SONG_RANGES]),
                shows = decodeShowRules(prefs[KEY_PODCAST_RULES]),
                speedMemory = decodeSpeedMemory(prefs[KEY_SPEED_MEMORY]),
            )
        }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, SavedRules())

    /** `null` löscht den Eintrag. */
    suspend fun saveSong(uri: String, range: SongRange?): Result<Unit> = write { prefs ->
        val songs = decodeSongRanges(prefs[KEY_SONG_RANGES]).withNewest(uri, range?.takeUnless { it.isWholeSong })
        prefs.putOrRemove(KEY_SONG_RANGES, encodeSongRanges(songs))
    }

    /** [memoryIfMissing] hält fest, welches Tempo ohne die neue Einstellung gilt. */
    suspend fun saveShow(showId: String, rule: ShowRule?, memoryIfMissing: SpeedMemory? = null): Result<Unit> = write { prefs ->
        val shows = decodeShowRules(prefs[KEY_PODCAST_RULES]).withNewest(showId, rule)
        prefs.putOrRemove(KEY_PODCAST_RULES, encodeShowRules(shows))
        if (memoryIfMissing != null && prefs[KEY_SPEED_MEMORY] == null) {
            prefs[KEY_SPEED_MEMORY] = encodeSpeedMemory(memoryIfMissing)
        }
    }

    suspend fun setSpeedMemory(memory: SpeedMemory?): Result<Unit> = write { prefs ->
        prefs.putOrRemove(KEY_SPEED_MEMORY, memory?.let(::encodeSpeedMemory))
    }

    /**
     * Der Nutzer hat in einer Folge dieses Podcasts ein Tempo gewählt: Ein gemerktes zieht mit, sonst gilt es ab jetzt
     * allgemein. Auf anderen Geräten wirkt es nicht und sagt deshalb nichts über das allgemeine Tempo.
     */
    suspend fun chooseSpeed(showId: String, speed: Float, isOnPhone: Boolean): Result<Unit> = write { prefs ->
        val shows = decodeShowRules(prefs[KEY_PODCAST_RULES])
        val memory = decodeSpeedMemory(prefs[KEY_SPEED_MEMORY])
        val rule = shows[showId]
        if (rule != null) prefs[KEY_PODCAST_RULES] = encodeShowRules(shows + (showId to rule.copy(speed = speed))).orEmpty()
        if (isOnPhone && memory != null) {
            prefs.putOrRemove(KEY_SPEED_MEMORY, rule?.let { encodeSpeedMemory(memory.copy(applied = speed)) })
        }
    }

    private suspend fun write(change: (MutablePreferences) -> Unit): Result<Unit> = try {
        dataStore.edit { change(it) }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun MutablePreferences.putOrRemove(key: Preferences.Key<String>, value: String?) {
        if (value == null) remove(key) else set(key, value)
    }

    private companion object {
        val KEY_SONG_RANGES = stringPreferencesKey("song_ranges")
        val KEY_PODCAST_RULES = stringPreferencesKey("podcast_rules")
        val KEY_SPEED_MEMORY = stringPreferencesKey("podcast_speed_memory")
    }
}

internal const val MAX_SONG_RANGES = 500
internal const val MAX_SHOW_RULES = 200
private val SPEED_RANGE = 0.5f..3.5f

private fun <T : Any> Map<String, T>.withNewest(key: String, value: T?): Map<String, T> =
    if (value == null) this - key else mapOf(key to value) + (this - key)

/** Zeile „URI⇥Start⇥Ende“ in Millisekunden; Ende 0 steht für das Songende. */
internal fun encodeSongRanges(songs: Map<String, SongRange>): String? = songs.entries.take(MAX_SONG_RANGES)
    .joinToString("\n") { (uri, range) -> "$uri\t${range.startMs}\t${range.endMs ?: 0L}" }
    .ifEmpty { null }

internal fun decodeSongRanges(raw: String?): Map<String, SongRange> = raw.decodeLines(MAX_SONG_RANGES, ::songRangeOf)

/** Zeile „Podcast⇥Tempo⇥Intro in Millisekunden“. */
internal fun encodeShowRules(shows: Map<String, ShowRule>): String? = shows.entries.take(MAX_SHOW_RULES)
    .joinToString("\n") { (showId, rule) -> "$showId\t${rule.speed}\t${rule.introMs}" }
    .ifEmpty { null }

internal fun decodeShowRules(raw: String?): Map<String, ShowRule> = raw.decodeLines(MAX_SHOW_RULES, ::showRuleOf)

internal fun songRangeOf(line: String): Pair<String, SongRange>? {
    val (uri, start, end) = line.split('\t').takeIf { it.size == 3 && it[0].isNotBlank() } ?: return null
    val startMs = start.toLongOrNull()?.takeIf { it >= 0L } ?: return null
    val endMs = end.toLongOrNull()?.takeIf { it == 0L || it > startMs } ?: return null
    return (uri to SongRange(startMs, endMs.takeIf { it > 0L })).takeUnless { it.second.isWholeSong }
}

internal fun showRuleOf(line: String): Pair<String, ShowRule>? {
    val (showId, speed, intro) = line.split('\t').takeIf { it.size == 3 && it[0].isNotBlank() } ?: return null
    val rule = ShowRule(
        speed = speed.toFloatOrNull()?.takeIf { it in SPEED_RANGE } ?: return null,
        introMs = intro.toLongOrNull()?.takeIf { it in 0L..MAX_INTRO_MS } ?: return null,
    )
    return showId to rule
}

private fun encodeSpeedMemory(memory: SpeedMemory) = "${memory.general}\t${memory.applied}"

private fun decodeSpeedMemory(raw: String?): SpeedMemory? {
    val speeds = raw?.split('\t')?.mapNotNull { text -> text.toFloatOrNull()?.takeIf { it in SPEED_RANGE } }
    return speeds?.takeIf { it.size == 2 }?.let { (general, applied) -> SpeedMemory(general, applied) }
}

private fun <T : Any> String?.decodeLines(limit: Int, parse: (String) -> Pair<String, T>?): Map<String, T> =
    orEmpty().lineSequence().mapNotNull(parse).take(limit).toMap()
