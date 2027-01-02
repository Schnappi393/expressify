package com.spotify.expressive.data.backup

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.spotify.expressive.data.history.ListeningSessionRecord
import com.spotify.expressive.system.MusicAlarmConfig
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/** Beispielwerte, wie die App sie wirklich speichert. */
internal object BackupSamples {
    /** Freitag, 1. Januar 2027, 12:00 Uhr UTC. */
    const val NOW = 1_798_804_800_000L

    private val texts = mapOf(
        "app_language" to "fr",
        "theme_mode" to "LIGHT",
        "accent_preset" to "ROSE_GOLD",
        "visualizer_style" to "NEON_HALO_BARS",
        "visualizer_color_mode" to "NEON_SPECTRUM",
        "shake_sensitivity" to "STRONG",
        "lyrics_font_scale" to "LARGE",
        "lyrics_translation_target_lang" to "tr",
        "home_section_order" to "TOP_TRACKS,CONTINUE_LISTENING,RECENTLY_PLAYED,PODCASTS,SMART_MIXES,PLAYLISTS",
        "library_section_order" to "PODCASTS,PLAYLISTS,FOLLOWS,LIKED_AND_EPISODES",
        "library_view_mode" to "GRID",
        "library_playlist_sort" to "NAME_ASC",
        "playlist_sort_options" to "liked_songs\tTITLE_ASC\n37i9dQ\tMOST_PLAYED",
        "pinned_playlist_ids" to "37i9dQ\n5xYz",
        "library_folders" to """[{"id":"f1","name":"Sommer ☀️","playlistIds":["37i9dQ","5xYz"]},{"id":"f2","name":"Ruhig \"leise\"","playlistIds":[]}]""",
        "playlist_last_played" to "37i9dQ\t1798700000000\n5xYz\t1798600000000",
        "song_ranges" to "spotify:track:a\t30000\t150000\nspotify:track:b\t5000\t0",
        "podcast_rules" to "show1\t1.5\t45000",
        "playlist_play_counts" to "37i9dQ\t42\n5xYz\t7",
        "merged_recent_playlist_plays" to "37i9dQ@1798700000000\n5xYz@1798600000000",
        "local_podcast_progress" to "ep1\tspotify:episode:ep1\tFolge 1: Start\tshow1\tPodcast\thttps://i.scdn.co/image/1\t3600000\t120000\t1798700000000",
        "dismissed_podcast_episodes" to "spotify:episode:alt",
        "eq_active_preset_id" to "custom_1798000000000",
        "eq_band_gains_v2" to "1.50,-2.00,0.00,3.25,8.00",
        "eq_custom_presets_json" to """[{"id":"custom_1798000000000","name":"Mein Klang","subtitle":"","bandGainsDb":[1.5,-2.0,0.0,3.25,8.0],"bassBoostPercent":20.0,"virtualizerPercent":5.0,"isCustom":true}]""",
        "eq_auto_route_map_json" to """{"bluetooth":"custom_1798000000000","speaker":"flat"}""",
    )

    /** Ein gültiger Wert je Schlüssel. Ein neuer Schlüssel braucht hier nichts, für ihn genügt, was seine Regel annimmt. */
    fun valueFor(key: SavedKey<*>, flagValue: Boolean = false): Any? {
        val candidates = listOfNotNull(texts[key.name]) + key.rule.choices + listOf("a", "a\t1", "a@1", "[]", "{}")
        val others = listOf(JsonPrimitive(flagValue), JsonPrimitive(1), JsonArray(listOf(JsonPrimitive("a"))))
        return (candidates.map(::JsonPrimitive) + others).firstNotNullOfOrNull { key.rule.check(it, NOW) }
    }

    fun settings(flagValue: Boolean = false) = preferences(BackupCatalog.settings, flagValue)
    fun equalizer(flagValue: Boolean = false) = preferences(BackupCatalog.equalizer, flagValue)

    private fun preferences(keys: List<CatalogKey>, flagValue: Boolean): MutablePreferences =
        mutablePreferencesOf().apply {
            keys.filterIsInstance<SavedKey<*>>().forEach { key -> put(key, valueFor(key, flagValue)) }
            // Steht in keiner Liste und darf deshalb nie in einer Sicherung auftauchen
            listOf("access_token", "refresh_token", "pkce_code_verifier", "spotify_client_id").forEach {
                set(stringPreferencesKey(it), SECRET)
            }
        }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> MutablePreferences.put(key: SavedKey<T>, value: Any?) {
        if (value != null) set(key.rule.key(key.name), value as T)
    }

    const val SECRET = "GEHEIM-nicht-sichern"

    val alarm = MusicAlarmConfig(
        enabled = true,
        hour = 6,
        minute = 45,
        targetType = MusicAlarmConfig.TARGET_PLAYLIST,
        targetPlaylistId = "37i9dQ",
        targetPlaylistName = "Aufwachen",
        targetPlaylistUri = "spotify:playlist:37i9dQ",
        fadeInDurationSec = 60,
        repeatDays = setOf(1, 3, 5),
    )

    fun record(id: String, minutesAgo: Long = 10, uri: String = "spotify:track:$id", title: String = "Titel $id") =
        ListeningSessionRecord(
            id = id,
            trackId = id,
            uri = uri,
            title = title,
            artist = "Band",
            albumName = "Album",
            imageUrl = "https://i.scdn.co/image/$id",
            durationMs = 200_000L,
            listenedMs = 150_000L,
            startedAtEpochMs = NOW - minutesAgo * 60_000L,
        )

    val history = listOf(record("h1", minutesAgo = 10), record("h2", minutesAgo = 60), record("h3", minutesAgo = 600))
}

/** Werte der gesicherten Schlüssel nach Name; fehlende stehen als `null` darin. */
internal fun Preferences.savedValues(keys: List<CatalogKey>): Map<String, Any?> {
    val stored = asMap().mapKeys { it.key.name }
    return keys.filterIsInstance<SavedKey<*>>().associate { it.name to stored[it.name] }
}
