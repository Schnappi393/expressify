package com.spotify.expressive.data.backup

import com.spotify.expressive.data.settings.AccentPreset
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.data.settings.HomeSectionType
import com.spotify.expressive.data.settings.LibrarySectionType
import com.spotify.expressive.data.settings.LibraryViewMode
import com.spotify.expressive.data.settings.LyricsFontScale
import com.spotify.expressive.data.settings.LyricsTranslationLanguage
import com.spotify.expressive.data.settings.ShakeSensitivity
import com.spotify.expressive.data.settings.ThemeMode
import com.spotify.expressive.data.settings.VisualizerColorMode
import com.spotify.expressive.data.settings.VisualizerStyle

internal sealed interface CatalogKey {
    val name: String
}

internal class SavedKey<T : Any>(override val name: String, val rule: ValueRule<T>) : CatalogKey

internal class SkippedKey(override val name: String, val reason: String) : CatalogKey

private fun <T : Any> saved(name: String, rule: ValueRule<T>) = SavedKey(name, rule)

private fun skipped(name: String, reason: String) = SkippedKey(name, reason)

/**
 * Hier steht für jeden gespeicherten Schlüssel, ob er in die Sicherung kommt.
 *
 * Neuer Schlüssel in `SettingsRepository` oder `EqualizerManager`? Eine Zeile in der passenden Liste genügt:
 * - `saved("name", flag)` sichert ihn. Die Regeln für andere Arten stehen in `BackupRules.kt`: `int(0..12)`, `long(…)`,
 *   `float(…)`, `oneOf(ThemeMode.entries)`, `ids` (eine Kennung je Zeile), `text()` (beliebiger Text), `textSet`.
 * - `skipped("name", "Grund")` lässt ihn bewusst weg.
 *
 * `BackupCatalogTest` schlägt fehl, solange ein Schlüssel hier fehlt oder seine Art nicht stimmt.
 */
internal object BackupCatalog {
    const val FOLDERS = "library_folders"
    const val PINNED_PLAYLISTS = "pinned_playlist_ids"
    const val PODCAST_PROGRESS = "local_podcast_progress"
    const val PODCAST_NOTIFICATIONS = "podcast_notifications_enabled"
    const val NEW_RELEASE_NOTIFICATIONS = "new_release_notifications_enabled"

    /** Schalter, die ohne Benachrichtigungs-Erlaubnis nichts bewirken und dann aus bleiben. */
    val notificationSwitches = listOf(PODCAST_NOTIFICATIONS, NEW_RELEASE_NOTIFICATIONS)

    const val SOUND_PROFILES = "eq_custom_presets_json"

    /** Schlüssel aus `SettingsRepository`. */
    val settings: List<CatalogKey> = listOf(
        // Sprache und Design
        saved("app_language", code(AppLanguage.entries.map { it.code })),
        saved("theme_mode", oneOf(ThemeMode.entries)),
        saved("accent_preset", oneOf(AccentPreset.entries)),
        saved("expressive_shapes", flag),
        saved("compact_track_list", flag),
        saved("wavy_progress", flag),
        saved("cover_spring", flag),
        saved("show_explicit", flag),
        saved("haptics", flag),
        skipped("selected_app_icon_id", "Steht als eigenes Feld „appIcon“ in der Datei, weil der Wechsel die App schließen kann"),
        // Unschärfe
        saved("app_blur_enabled", flag),
        saved("np_backdrop_blur_dp", int(0..90)),
        saved("ambient_blur_dp", int(0..80)),
        saved("bottom_bar_blur_dp", int(0..40)),
        saved("lyrics_depth_blur_dp", int(0..10)),
        // Visualizer
        saved("visualizer_enabled", flag),
        saved("visualizer_style", oneOf(VisualizerStyle.entries)),
        saved("visualizer_color_mode", oneOf(VisualizerColorMode.entries)),
        saved("visualizer_sensitivity", float(0.4f..2.0f)),
        saved("visualizer_smoothing", float(0.2f..0.92f)),
        saved("visualizer_bar_count", int(24..96)),
        saved("visualizer_beat_bounce", flag),
        saved("visualizer_cover_glow", flag),
        // Wiedergabe, Gesten und Benachrichtigungen
        saved("blocked_music", blockedMusic),
        saved("gapless_playback", flag),
        saved("seamless_overlap_sec", int(0..12)),
        saved("flip_to_pause_enabled", flag),
        saved("shake_to_skip_enabled", flag),
        saved("shake_sensitivity", oneOf(ShakeSensitivity.entries)),
        saved(PODCAST_NOTIFICATIONS, flag),
        saved(NEW_RELEASE_NOTIFICATIONS, flag),
        // Songtexte
        saved("auto_lyrics", flag),
        saved("word_by_word", flag),
        saved("auto_scroll_lyrics", flag),
        saved("lyrics_font_scale", oneOf(LyricsFontScale.entries)),
        saved("lyrics_offset_ms", long(-3_000L..3_000L)),
        saved("lyrics_glow", flag),
        saved("lyrics_bouncy", flag),
        saved("lyrics_translation_feature_enabled", flag),
        saved("lyrics_translation_enabled", flag),
        saved("lyrics_translation_target_lang", code(LyricsTranslationLanguage.entries.map { it.code })),
        // Startseite und Bibliothek
        saved("home_section_order", order(HomeSectionType.entries)),
        saved("library_section_order", order(LibrarySectionType.entries)),
        saved("library_view_mode", oneOf(LibraryViewMode.entries)),
        saved("library_playlist_sort", word),
        saved("playlist_sort_options", pairs),
        saved(PINNED_PLAYLISTS, ids),
        saved(FOLDERS, folders),
        saved("playlist_last_played", timestamps),
        saved("playlist_play_counts", counters),
        // Gehört zu den Spielzahlen: ohne diese Liste würden schon gezählte Wiedergaben noch einmal gezählt
        saved("merged_recent_playlist_plays", countedPlays),
        // Podcasts
        saved(PODCAST_PROGRESS, podcastProgress),
        saved("dismissed_podcast_episodes", ids),
        // Eigene Wiedergabe-Regeln
        saved("song_ranges", songRanges),
        saved("podcast_rules", podcastRules),
        skipped("podcast_speed_memory", "Merkt sich nur, welches Tempo in der Spotify-App auf diesem Handy gerade eingestellt ist"),
    )

    /** Schlüssel aus `EqualizerManager`. */
    val equalizer: List<CatalogKey> = listOf(
        saved("eq_enabled", flag),
        saved("eq_active_preset_id", word),
        saved("eq_band_gains_v2", bandGains),
        saved("eq_bass_boost_v2", float(0f..100f)),
        saved("eq_virtualizer_v2", float(0f..100f)),
        saved("eq_auto_switch_v2", flag),
        saved(SOUND_PROFILES, soundProfiles),
        saved("eq_auto_route_map_json", soundRoutes),
    )
}
