package com.spotify.expressive.data.settings

import com.spotify.expressive.ui.i18n.resolveAppLanguage
import com.spotify.expressive.ui.i18n.settingsTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.settingsDataStore by preferencesDataStore(name = "spotify_expressive_settings")

enum class AppLanguage(val code: String, val nativeLabel: String, val shortCode: String) {
    SYSTEM("system", "System", "AUTO"),
    ENGLISH("en", "English", "EN"),
    GERMAN("de", "Deutsch", "DE"),
    SPANISH("es", "Español", "ES"),
    FRENCH("fr", "Français", "FR"),
    PORTUGUESE("pt", "Português", "PT"),
    ITALIAN("it", "Italiano", "IT"),
    ;

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SYSTEM
    }
}

enum class ThemeMode {
    DARK,
    OLED_BLACK,
    LIGHT,
    SYSTEM,
}

enum class AccentPreset(val colorHex: Long) {
    DYNAMIC_ALBUM(0xFF1ED760),
    SPOTIFY_GREEN(0xFF1DB954),
    MATERIAL_YOU(0xFF8CD867),
    CYBER_VIOLET(0xFFB388FF),
    SUNSET_CORAL(0xFFFF6E40),
    OCEAN_CYAN(0xFF18FFFF),
    ROSE_GOLD(0xFFFF80AB),
}

enum class ShakeSensitivity(val gThreshold: Float) {
    GENTLE(2.0f),
    MEDIUM(2.6f),
    STRONG(3.3f),
}

enum class LyricsTranslationLanguage(val code: String, val shortCode: String) {
    GERMAN("de", "DE"),
    ENGLISH("en", "EN"),
    SPANISH("es", "ES"),
    FRENCH("fr", "FR"),
    ITALIAN("it", "IT"),
    PORTUGUESE("pt", "PT"),
    TURKISH("tr", "TR"),
    ;

    val label: String get() = currentAppStrings.settingsTexts.label(this)

    companion object {
        fun fromCode(code: String?): LyricsTranslationLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: GERMAN

        /** Solange nichts gewählt ist, werden Lyrics in die Sprache der App übersetzt. */
        fun defaultFor(appLanguage: AppLanguage): LyricsTranslationLanguage =
            fromCode(resolveAppLanguage(appLanguage).code)
    }
}

enum class LyricsFontScale(val multiplier: Float) {
    SMALL(0.86f),
    NORMAL(1.0f),
    LARGE(1.16f),
    EXTRA_LARGE(1.32f),
}

enum class VisualizerStyle {
    NONE,
    RADIAL_SPECTRUM,
    SOUND_WAVE_AURA,
    NEON_HALO_BARS,
    BASS_PULSE_ORBS,
}

enum class VisualizerColorMode {
    ALBUM_DYNAMIC,
    NEON_SPECTRUM,
    MONOCHROME_GLOW,
}

enum class LibrarySectionType {
    LIKED_AND_EPISODES,
    PLAYLISTS,
    ALBUMS,
    FOLLOWS,
    PODCASTS;

    val label: String get() = currentAppStrings.settingsTexts.label(this)
    val subtitle: String get() = currentAppStrings.settingsTexts.subtitle(this)
}

enum class LibraryViewMode {
    LIST,
    GRID,
}

@Immutable
@Serializable
data class LibraryFolder(
    val id: String,
    val name: String,
    val playlistIds: List<String> = emptyList(),
)

enum class HomeSectionType {
    CONTINUE_LISTENING,
    RECENTLY_PLAYED,
    NEW_RELEASES,
    TOP_TRACKS,
    PODCASTS,
    SMART_MIXES,
    PLAYLISTS;

    val label: String get() = currentAppStrings.settingsTexts.label(this)
    val subtitle: String get() = currentAppStrings.settingsTexts.subtitle(this)
}

@Immutable
data class LocalPodcastProgress(
    val id: String,
    val uri: String,
    val name: String,
    val showId: String?,
    val showName: String?,
    val imageUrl: String?,
    val durationMs: Long,
    val resumePositionMs: Long,
    val updatedAtMs: Long,
)

@Immutable
data class AppSettings(
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentPreset: AccentPreset = AccentPreset.DYNAMIC_ALBUM,
    val expressiveShapes: Boolean = true,
    val compactTrackList: Boolean = false,
    val wavyProgressBar: Boolean = true,
    val coverSpringAnimation: Boolean = true,
    val showExplicitBadges: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val gaplessPlayback: Boolean = true,
    val seamlessOverlapSeconds: Int = 0,
    val autoLoadLyrics: Boolean = true,
    val wordByWordHighlight: Boolean = true,
    val autoScrollLyrics: Boolean = true,
    val lyricsFontScale: LyricsFontScale = LyricsFontScale.NORMAL,
    val lyricsOffsetMs: Long = 0L,
    val lyricsGlowEnabled: Boolean = true,
    val lyricsBouncyPhysics: Boolean = true,
    val lyricsTranslationFeatureEnabled: Boolean = true,
    val lyricsTranslationEnabled: Boolean = false,
    val lyricsTranslationTargetLang: String = LyricsTranslationLanguage.GERMAN.code,
    // Sensor-Gesten (standardmäßig deaktiviert, akkuschonend)
    val flipToPauseEnabled: Boolean = false,
    val shakeToSkipEnabled: Boolean = false,
    val shakeSensitivity: ShakeSensitivity = ShakeSensitivity.MEDIUM,
    // App-Icon-Wechsler
    val selectedAppIconId: String = "expressive",
    // Audio Visualizer hinter dem Cover-Art
    val visualizerEnabled: Boolean = true,
    val visualizerStyle: VisualizerStyle = VisualizerStyle.RADIAL_SPECTRUM,
    val visualizerColorMode: VisualizerColorMode = VisualizerColorMode.ALBUM_DYNAMIC,
    val visualizerSensitivity: Float = 1.15f,
    val visualizerSmoothing: Float = 0.65f,
    val visualizerBarCount: Int = 48,
    val visualizerBeatBounce: Boolean = true,
    val visualizerCoverGlow: Boolean = true,
    // Individuell einstellbarer App-Blur
    val appBlurEnabled: Boolean = true,
    val nowPlayingBackdropBlurDp: Int = 52,
    val ambientBackgroundBlurDp: Int = 40,
    val bottomBarGlassBlurDp: Int = 22,
    val lyricsDepthBlurDp: Int = 3,
    // Podcast-Benachrichtigungen für neue Folgen
    val podcastNotificationsEnabled: Boolean = false,
    // Benachrichtigungen für Neuerscheinungen gefolgter Künstler
    val newReleaseNotificationsEnabled: Boolean = false,
)

val LocalAppSettings = staticCompositionLocalOf { AppSettings() }

class SettingsRepository(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val dataStore = context.applicationContext.settingsDataStore

    /** Nur für `data/backup` und die Sperrliste. Jeder Schlüssel unten im `companion object` steht auch in `BackupCatalog.settings`. */
    internal val backupStore: DataStore<Preferences> get() = dataStore

    private val storedSettings: Flow<AppSettings> = dataStore.data
        .map { prefs ->
            AppSettings(
                appLanguage = AppLanguage.fromCode(prefs[KEY_APP_LANGUAGE]),
                themeMode = prefs[KEY_THEME_MODE]
                    ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                    ?: ThemeMode.DARK,
                accentPreset = prefs[KEY_ACCENT_PRESET]
                    ?.let { runCatching { AccentPreset.valueOf(it) }.getOrNull() }
                    ?: AccentPreset.DYNAMIC_ALBUM,
                expressiveShapes = prefs[KEY_EXPRESSIVE_SHAPES] ?: true,
                compactTrackList = prefs[KEY_COMPACT_TRACK_LIST] ?: false,
                wavyProgressBar = prefs[KEY_WAVY_PROGRESS] ?: true,
                coverSpringAnimation = prefs[KEY_COVER_SPRING] ?: true,
                showExplicitBadges = prefs[KEY_SHOW_EXPLICIT] ?: true,
                hapticFeedbackEnabled = prefs[KEY_HAPTICS] ?: true,
                gaplessPlayback = prefs[KEY_GAPLESS_PLAYBACK] ?: true,
                seamlessOverlapSeconds = (prefs[KEY_SEAMLESS_OVERLAP_SEC] ?: 0).coerceIn(0, 12),
                autoLoadLyrics = prefs[KEY_AUTO_LYRICS] ?: true,
                wordByWordHighlight = prefs[KEY_WORD_BY_WORD] ?: true,
                autoScrollLyrics = prefs[KEY_AUTO_SCROLL_LYRICS] ?: true,
                lyricsFontScale = prefs[KEY_LYRICS_FONT_SCALE]
                    ?.let { runCatching { LyricsFontScale.valueOf(it) }.getOrNull() }
                    ?: LyricsFontScale.NORMAL,
                lyricsOffsetMs = (prefs[KEY_LYRICS_OFFSET_MS] ?: 0L).coerceIn(-3_000L, 3_000L),
                lyricsGlowEnabled = prefs[KEY_LYRICS_GLOW] ?: true,
                lyricsBouncyPhysics = prefs[KEY_LYRICS_BOUNCY] ?: true,
                lyricsTranslationFeatureEnabled = prefs[KEY_LYRICS_TRANSLATION_FEATURE_ENABLED] ?: true,
                lyricsTranslationEnabled = prefs[KEY_LYRICS_TRANSLATION_ENABLED] ?: false,
                lyricsTranslationTargetLang = prefs[KEY_LYRICS_TRANSLATION_TARGET_LANG]
                    ?: LyricsTranslationLanguage.defaultFor(AppLanguage.fromCode(prefs[KEY_APP_LANGUAGE])).code,
                flipToPauseEnabled = prefs[KEY_FLIP_TO_PAUSE] ?: false,
                shakeToSkipEnabled = prefs[KEY_SHAKE_TO_SKIP] ?: false,
                shakeSensitivity = prefs[KEY_SHAKE_SENSITIVITY]
                    ?.let { runCatching { ShakeSensitivity.valueOf(it) }.getOrNull() }
                    ?: ShakeSensitivity.MEDIUM,
                selectedAppIconId = prefs[KEY_APP_ICON_ID] ?: "expressive",
                visualizerEnabled = prefs[KEY_VISUALIZER_ENABLED] ?: true,
                visualizerStyle = prefs[KEY_VISUALIZER_STYLE]
                    ?.let { runCatching { VisualizerStyle.valueOf(it) }.getOrNull() }
                    ?: VisualizerStyle.RADIAL_SPECTRUM,
                visualizerColorMode = prefs[KEY_VISUALIZER_COLOR_MODE]
                    ?.let { runCatching { VisualizerColorMode.valueOf(it) }.getOrNull() }
                    ?: VisualizerColorMode.ALBUM_DYNAMIC,
                visualizerSensitivity = (prefs[KEY_VISUALIZER_SENSITIVITY] ?: 1.15f).coerceIn(0.4f, 2.0f),
                visualizerSmoothing = (prefs[KEY_VISUALIZER_SMOOTHING] ?: 0.65f).coerceIn(0.2f, 0.92f),
                visualizerBarCount = (prefs[KEY_VISUALIZER_BAR_COUNT] ?: 48).coerceIn(24, 96),
                visualizerBeatBounce = prefs[KEY_VISUALIZER_BEAT_BOUNCE] ?: true,
                visualizerCoverGlow = prefs[KEY_VISUALIZER_COVER_GLOW] ?: true,
                appBlurEnabled = prefs[KEY_APP_BLUR_ENABLED] ?: true,
                nowPlayingBackdropBlurDp = (prefs[KEY_NP_BACKDROP_BLUR_DP] ?: 52).coerceIn(0, 90),
                ambientBackgroundBlurDp = (prefs[KEY_AMBIENT_BLUR_DP] ?: 40).coerceIn(0, 80),
                bottomBarGlassBlurDp = (prefs[KEY_BOTTOM_BAR_BLUR_DP] ?: 22).coerceIn(0, 40),
                lyricsDepthBlurDp = (prefs[KEY_LYRICS_DEPTH_BLUR_DP] ?: 3).coerceIn(0, 10),
                podcastNotificationsEnabled = prefs[KEY_PODCAST_NOTIFICATIONS_ENABLED] ?: false,
                newReleaseNotificationsEnabled = prefs[KEY_NEW_RELEASE_NOTIFICATIONS_ENABLED] ?: false,
            )
        }

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)

    /** `false`, solange [settings] nur die Standardwerte enthält. */
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    init {
        scope.launch {
            storedSettings.collect { stored ->
                _settings.value = stored
                _isLoaded.value = true
            }
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        scope.launch { dataStore.edit { it[KEY_APP_LANGUAGE] = language.code } }
    }

    fun setThemeMode(mode: ThemeMode) {
        scope.launch { dataStore.edit { it[KEY_THEME_MODE] = mode.name } }
    }

    fun setAccentPreset(preset: AccentPreset) {
        scope.launch { dataStore.edit { it[KEY_ACCENT_PRESET] = preset.name } }
    }

    fun setExpressiveShapes(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_EXPRESSIVE_SHAPES] = enabled } }
    }

    fun setCompactTrackList(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_COMPACT_TRACK_LIST] = enabled } }
    }

    fun setWavyProgressBar(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_WAVY_PROGRESS] = enabled } }
    }

    fun setCoverSpringAnimation(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_COVER_SPRING] = enabled } }
    }

    fun setShowExplicitBadges(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_SHOW_EXPLICIT] = enabled } }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_HAPTICS] = enabled } }
    }

    fun setGaplessPlayback(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_GAPLESS_PLAYBACK] = enabled } }
    }

    fun setSeamlessOverlapSeconds(seconds: Int) {
        scope.launch { dataStore.edit { it[KEY_SEAMLESS_OVERLAP_SEC] = seconds.coerceIn(0, 12) } }
    }

    fun setAutoLoadLyrics(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_AUTO_LYRICS] = enabled } }
    }

    fun setWordByWordHighlight(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_WORD_BY_WORD] = enabled } }
    }

    fun setAutoScrollLyrics(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_AUTO_SCROLL_LYRICS] = enabled } }
    }

    fun setLyricsFontScale(scale: LyricsFontScale) {
        scope.launch { dataStore.edit { it[KEY_LYRICS_FONT_SCALE] = scale.name } }
    }

    fun setLyricsOffsetMs(offsetMs: Long) {
        scope.launch { dataStore.edit { it[KEY_LYRICS_OFFSET_MS] = offsetMs.coerceIn(-3_000L, 3_000L) } }
    }

    /** Verschiebt relativ zum gespeicherten Wert, damit bei schnellem Tippen kein Schritt verloren geht. */
    fun adjustLyricsOffsetMs(deltaMs: Long) {
        scope.launch {
            dataStore.edit {
                it[KEY_LYRICS_OFFSET_MS] = ((it[KEY_LYRICS_OFFSET_MS] ?: 0L) + deltaMs).coerceIn(-3_000L, 3_000L)
            }
        }
    }

    fun setLyricsGlowEnabled(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_LYRICS_GLOW] = enabled } }
    }

    fun setLyricsBouncyPhysics(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_LYRICS_BOUNCY] = enabled } }
    }

    fun setLyricsTranslationFeatureEnabled(enabled: Boolean) {
        scope.launch {
            dataStore.edit {
                it[KEY_LYRICS_TRANSLATION_FEATURE_ENABLED] = enabled
                if (!enabled) {
                    it[KEY_LYRICS_TRANSLATION_ENABLED] = false
                }
            }
        }
    }

    fun setLyricsTranslationEnabled(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_LYRICS_TRANSLATION_ENABLED] = enabled } }
    }

    fun setLyricsTranslationTargetLang(langCode: String) {
        val valid = LyricsTranslationLanguage.fromCode(langCode).code
        scope.launch { dataStore.edit { it[KEY_LYRICS_TRANSLATION_TARGET_LANG] = valid } }
    }

    fun setFlipToPauseEnabled(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_FLIP_TO_PAUSE] = enabled } }
    }

    fun setShakeToSkipEnabled(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_SHAKE_TO_SKIP] = enabled } }
    }

    fun setShakeSensitivity(sensitivity: ShakeSensitivity) {
        scope.launch { dataStore.edit { it[KEY_SHAKE_SENSITIVITY] = sensitivity.name } }
    }

    fun setSelectedAppIconId(iconId: String) {
        scope.launch { dataStore.edit { it[KEY_APP_ICON_ID] = iconId } }
    }

    fun applyDesignPreset(themeMode: ThemeMode, accentPreset: AccentPreset) {
        scope.launch {
            dataStore.edit {
                it[KEY_THEME_MODE] = themeMode.name
                it[KEY_ACCENT_PRESET] = accentPreset.name
            }
        }
    }

    fun setVisualizerEnabled(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_VISUALIZER_ENABLED] = enabled } }
    }

    fun setVisualizerStyle(style: VisualizerStyle) {
        scope.launch { dataStore.edit { it[KEY_VISUALIZER_STYLE] = style.name } }
    }

    fun setVisualizerColorMode(mode: VisualizerColorMode) {
        scope.launch { dataStore.edit { it[KEY_VISUALIZER_COLOR_MODE] = mode.name } }
    }

    fun setVisualizerSensitivity(value: Float) {
        scope.launch { dataStore.edit { it[KEY_VISUALIZER_SENSITIVITY] = value.coerceIn(0.4f, 2.0f) } }
    }

    fun setVisualizerSmoothing(value: Float) {
        scope.launch { dataStore.edit { it[KEY_VISUALIZER_SMOOTHING] = value.coerceIn(0.2f, 0.92f) } }
    }

    fun setVisualizerBarCount(count: Int) {
        scope.launch { dataStore.edit { it[KEY_VISUALIZER_BAR_COUNT] = count.coerceIn(24, 96) } }
    }

    fun setVisualizerBeatBounce(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_VISUALIZER_BEAT_BOUNCE] = enabled } }
    }

    fun setVisualizerCoverGlow(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_VISUALIZER_COVER_GLOW] = enabled } }
    }

    fun setAppBlurEnabled(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_APP_BLUR_ENABLED] = enabled } }
    }

    fun setNowPlayingBackdropBlurDp(dp: Int) {
        scope.launch { dataStore.edit { it[KEY_NP_BACKDROP_BLUR_DP] = dp.coerceIn(0, 90) } }
    }

    fun setAmbientBackgroundBlurDp(dp: Int) {
        scope.launch { dataStore.edit { it[KEY_AMBIENT_BLUR_DP] = dp.coerceIn(0, 80) } }
    }

    fun setBottomBarGlassBlurDp(dp: Int) {
        scope.launch { dataStore.edit { it[KEY_BOTTOM_BAR_BLUR_DP] = dp.coerceIn(0, 40) } }
    }

    fun setLyricsDepthBlurDp(dp: Int) {
        scope.launch { dataStore.edit { it[KEY_LYRICS_DEPTH_BLUR_DP] = dp.coerceIn(0, 10) } }
    }

    fun setPodcastNotificationsEnabled(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_PODCAST_NOTIFICATIONS_ENABLED] = enabled } }
    }

    fun setNewReleaseNotificationsEnabled(enabled: Boolean) {
        scope.launch { dataStore.edit { it[KEY_NEW_RELEASE_NOTIFICATIONS_ENABLED] = enabled } }
    }

    fun removePodcastProgress(uriOrId: String) {
        val target = uriOrId.trim()
        if (target.isEmpty()) return
        scope.launch {
            dataStore.edit { prefs ->
                val current = decodeLocalPodcastProgress(prefs[KEY_LOCAL_PODCAST_PROGRESS]).toMutableList()
                current.removeAll { it.uri == target || it.id == target }
                prefs[KEY_LOCAL_PODCAST_PROGRESS] = encodeLocalPodcastProgress(current)
                val dismissed = decodeDismissedEpisodes(prefs[KEY_DISMISSED_EPISODES]) - target
                prefs[KEY_DISMISSED_EPISODES] = (listOf(target) + dismissed).take(200).joinToString("\n")
            }
        }
    }

    fun resetBlurSettings() {
        scope.launch {
            dataStore.edit {
                it[KEY_APP_BLUR_ENABLED] = true
                it[KEY_NP_BACKDROP_BLUR_DP] = 52
                it[KEY_AMBIENT_BLUR_DP] = 40
                it[KEY_BOTTOM_BAR_BLUR_DP] = 22
                it[KEY_LYRICS_DEPTH_BLUR_DP] = 3
            }
        }
    }

    /** Dauerhaft gespeicherte Sortier-Einstellung pro Playlist (Playlist-ID -> PlaylistSortOption.name). */
    val playlistSortOptions: StateFlow<Map<String, String>> = dataStore.data
        .map { prefs -> decodeSortOptionsMap(prefs[KEY_PLAYLIST_SORT_OPTIONS]) }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun getPlaylistSortOption(playlistKey: String): String? =
        playlistSortOptions.value[playlistKey]

    fun setPlaylistSortOption(playlistKey: String, optionName: String) {
        if (playlistKey.isBlank()) return
        scope.launch {
            dataStore.edit { prefs ->
                val current = decodeSortOptionsMap(prefs[KEY_PLAYLIST_SORT_OPTIONS]).toMutableMap()
                current[playlistKey] = optionName
                prefs[KEY_PLAYLIST_SORT_OPTIONS] = encodeSortOptionsMap(current)
            }
        }
    }

    private fun decodeSortOptionsMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        raw.split('\n').forEach { line ->
            val sep = line.indexOf('\t')
            if (sep > 0 && sep < line.lastIndex) {
                val key = line.substring(0, sep)
                val value = line.substring(sep + 1)
                if (key.isNotBlank() && value.isNotBlank()) {
                    result[key] = value
                }
            }
        }
        return result
    }

    private fun encodeSortOptionsMap(map: Map<String, String>): String =
        map.entries.joinToString("\n") { (k, v) -> "${k.replace('\t', ' ').replace('\n', ' ')}\t${v.replace('\t', ' ').replace('\n', ' ')}" }

    /** Anpassbare Reihenfolge der Hauptsektionen in der Bibliothek (dauerhaft in DataStore). */
    val librarySectionOrder: StateFlow<List<LibrarySectionType>> = dataStore.data
        .map { prefs -> decodeLibrarySectionOrder(prefs[KEY_LIBRARY_SECTION_ORDER]) }
        .stateIn(scope, SharingStarted.Eagerly, LibrarySectionType.entries)

    /** Ansicht der Bibliothek (Liste oder Raster). */
    val libraryViewMode: StateFlow<LibraryViewMode> = dataStore.data
        .map { prefs ->
            prefs[KEY_LIBRARY_VIEW_MODE]
                ?.let { runCatching { LibraryViewMode.valueOf(it) }.getOrNull() }
                ?: LibraryViewMode.LIST
        }
        .stateIn(scope, SharingStarted.Eagerly, LibraryViewMode.LIST)

    fun setLibraryViewMode(mode: LibraryViewMode) {
        scope.launch { dataStore.edit { it[KEY_LIBRARY_VIEW_MODE] = mode.name } }
    }

    /** Angeheftete Playlist-IDs in der Bibliothek (in der Reihenfolge des Anheftens). */
    val pinnedPlaylistIds: StateFlow<List<String>> = dataStore.data
        .map { prefs -> decodeIdList(prefs[KEY_PINNED_PLAYLIST_IDS]) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Wie [pinnedPlaylistIds], aber ohne die leere Liste, solange die Einstellungen noch nicht gelesen sind. */
    val savedPinnedPlaylistIds: Flow<List<String>> = dataStore.data
        .map { prefs -> decodeIdList(prefs[KEY_PINNED_PLAYLIST_IDS]) }
        .distinctUntilChanged()

    fun togglePinnedPlaylist(playlistId: String) {
        val clean = playlistId.trim()
        if (clean.isEmpty()) return
        scope.launch {
            dataStore.edit { prefs ->
                val current = decodeIdList(prefs[KEY_PINNED_PLAYLIST_IDS]).toMutableList()
                if (clean in current) {
                    current.remove(clean)
                } else {
                    current.add(0, clean)
                }
                prefs[KEY_PINNED_PLAYLIST_IDS] = current.distinct().joinToString("\n")
            }
        }
    }

    /** Lokale Ordner zur Strukturierung eigener Playlists in der Bibliothek. */
    val libraryFolders: StateFlow<List<LibraryFolder>> = dataStore.data
        .map { prefs -> decodeFolders(prefs[KEY_LIBRARY_FOLDERS]) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun createLibraryFolder(name: String, initialPlaylistIds: List<String> = emptyList()): String {
        val cleanName = name.trim().ifEmpty { currentAppStrings.settingsTexts.newFolder }
        val newId = UUID.randomUUID().toString()
        val distinctIds = initialPlaylistIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        scope.launch {
            dataStore.edit { prefs ->
                val current = decodeFolders(prefs[KEY_LIBRARY_FOLDERS]).map { folder ->
                    if (distinctIds.isEmpty()) folder
                    else folder.copy(playlistIds = folder.playlistIds.filterNot { it in distinctIds })
                }
                val updated = current + LibraryFolder(id = newId, name = cleanName, playlistIds = distinctIds)
                prefs[KEY_LIBRARY_FOLDERS] = encodeFolders(updated)
            }
        }
        return newId
    }

    fun renameLibraryFolder(folderId: String, newName: String) {
        val cleanName = newName.trim()
        if (folderId.isBlank() || cleanName.isEmpty()) return
        scope.launch {
            dataStore.edit { prefs ->
                val updated = decodeFolders(prefs[KEY_LIBRARY_FOLDERS]).map { folder ->
                    if (folder.id == folderId) folder.copy(name = cleanName) else folder
                }
                prefs[KEY_LIBRARY_FOLDERS] = encodeFolders(updated)
            }
        }
    }

    fun deleteLibraryFolder(folderId: String) {
        if (folderId.isBlank()) return
        scope.launch {
            dataStore.edit { prefs ->
                val updated = decodeFolders(prefs[KEY_LIBRARY_FOLDERS]).filterNot { it.id == folderId }
                prefs[KEY_LIBRARY_FOLDERS] = encodeFolders(updated)
            }
        }
    }

    fun assignPlaylistToFolder(playlistId: String, folderId: String?) {
        val cleanId = playlistId.trim()
        if (cleanId.isEmpty()) return
        scope.launch {
            dataStore.edit { prefs ->
                val updated = decodeFolders(prefs[KEY_LIBRARY_FOLDERS]).map { folder ->
                    val stripped = folder.playlistIds.filterNot { it == cleanId }
                    if (folderId != null && folder.id == folderId) {
                        folder.copy(playlistIds = stripped + cleanId)
                    } else {
                        folder.copy(playlistIds = stripped)
                    }
                }
                prefs[KEY_LIBRARY_FOLDERS] = encodeFolders(updated)
            }
        }
    }

    fun togglePlaylistInFolder(folderId: String, playlistId: String) {
        val cleanId = playlistId.trim()
        if (folderId.isBlank() || cleanId.isEmpty()) return
        scope.launch {
            dataStore.edit { prefs ->
                val existing = decodeFolders(prefs[KEY_LIBRARY_FOLDERS])
                val targetHasIt = existing.firstOrNull { it.id == folderId }?.playlistIds?.contains(cleanId) == true
                val updated = existing.map { folder ->
                    val stripped = folder.playlistIds.filterNot { it == cleanId }
                    if (folder.id == folderId && !targetHasIt) {
                        folder.copy(playlistIds = stripped + cleanId)
                    } else {
                        folder.copy(playlistIds = stripped)
                    }
                }
                prefs[KEY_LIBRARY_FOLDERS] = encodeFolders(updated)
            }
        }
    }

    /** Anpassbare Reihenfolge der Hauptsektionen auf dem HomeScreen. */
    val homeSectionOrder: StateFlow<List<HomeSectionType>> = dataStore.data
        .map { prefs -> decodeHomeSectionOrder(prefs[KEY_HOME_SECTION_ORDER]) }
        .stateIn(scope, SharingStarted.Eagerly, HomeSectionType.entries)

    fun setHomeSectionOrder(order: List<HomeSectionType>) {
        val normalized = completeHomeSectionOrder(order)
        scope.launch {
            dataStore.edit { prefs ->
                prefs[KEY_HOME_SECTION_ORDER] = normalized.joinToString(",") { it.name }
            }
        }
    }

    private fun decodeIdList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private fun decodeFolders(raw: String?): List<LibraryFolder> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { foldersJson.decodeFromString<List<LibraryFolder>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun encodeFolders(folders: List<LibraryFolder>): String =
        runCatching { foldersJson.encodeToString(folders) }.getOrDefault("[]")

    fun setLibrarySectionOrder(order: List<LibrarySectionType>) {
        val normalized = (order + LibrarySectionType.entries).distinct()
        scope.launch {
            dataStore.edit { prefs ->
                prefs[KEY_LIBRARY_SECTION_ORDER] = normalized.joinToString(",") { it.name }
            }
        }
    }

    /** Gespeicherte Sortieroption der Playlisten in der Bibliothek. */
    val libraryPlaylistSortOption: StateFlow<String> = dataStore.data
        .map { prefs -> prefs[KEY_LIBRARY_PLAYLIST_SORT] ?: "DEFAULT" }
        .stateIn(scope, SharingStarted.Eagerly, "DEFAULT")

    fun setLibraryPlaylistSortOption(optionName: String) {
        scope.launch {
            dataStore.edit { it[KEY_LIBRARY_PLAYLIST_SORT] = optionName }
        }
    }

    /** Lokale + abgeglichene Zeitstempel (playlistId -> epochMs) für "Zuletzt gehört"-Sortierung. */
    val playlistLastPlayedTimestamps: StateFlow<Map<String, Long>> = dataStore.data
        .map { prefs -> decodeLongMap(prefs[KEY_PLAYLIST_LAST_PLAYED]) }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Zuletzt gespielte Playlist, direkt aus dem Speicher: [playlistLastPlayedTimestamps] ist kurz nach dem App-Start noch leer. */
    suspend fun lastPlayedPlaylistId(): String? =
        decodeLongMap(dataStore.data.first()[KEY_PLAYLIST_LAST_PLAYED]).maxByOrNull { it.value }?.key

    /** Lokale + dedupliziert abgeglichene Wiedergabezähler (playlistId -> count) für "Meist gehört". */
    val playlistPlayCounts: StateFlow<Map<String, Long>> = dataStore.data
        .map { prefs -> decodeLongMap(prefs[KEY_PLAYLIST_PLAY_COUNTS]) }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun recordPlaylistPlayed(playlistId: String, timestampMs: Long = System.currentTimeMillis()) {
        val cleanId = playlistId.trim()
        if (cleanId.isBlank()) return
        scope.launch {
            dataStore.edit { prefs ->
                val map = decodeLongMap(prefs[KEY_PLAYLIST_LAST_PLAYED]).toMutableMap()
                val existing = map[cleanId] ?: 0L
                if (timestampMs >= existing) {
                    map[cleanId] = timestampMs
                    prefs[KEY_PLAYLIST_LAST_PLAYED] = encodeLongMap(map)
                }
                val counts = decodeLongMap(prefs[KEY_PLAYLIST_PLAY_COUNTS]).toMutableMap()
                counts[cleanId] = (counts[cleanId] ?: 0L) + 1L
                prefs[KEY_PLAYLIST_PLAY_COUNTS] = encodeLongMap(counts)
            }
        }
    }

    fun mergePlaylistRecentPlays(entries: List<Pair<String, Long>>) {
        if (entries.isEmpty()) return
        scope.launch {
            dataStore.edit { prefs ->
                val lastPlayed = decodeLongMap(prefs[KEY_PLAYLIST_LAST_PLAYED]).toMutableMap()
                val counts = decodeLongMap(prefs[KEY_PLAYLIST_PLAY_COUNTS]).toMutableMap()
                val seenKeysRaw = prefs[KEY_MERGED_RECENT_PLAY_KEYS].orEmpty()
                val seenKeys = seenKeysRaw.split('\n')
                    .filter { it.isNotBlank() }
                    .toMutableList()
                val seenSet = seenKeys.toHashSet()

                var lastPlayedChanged = false
                var countsChanged = false
                var seenChanged = false

                entries.forEach { (rawId, ts) ->
                    val id = rawId.trim().replace('\t', ' ').replace('\n', ' ')
                    if (id.isBlank() || ts <= 0L) return@forEach
                    if (ts > (lastPlayed[id] ?: 0L)) {
                        lastPlayed[id] = ts
                        lastPlayedChanged = true
                    }
                    val dedupKey = "$id@$ts"
                    if (seenSet.add(dedupKey)) {
                        seenKeys.add(0, dedupKey)
                        counts[id] = (counts[id] ?: 0L) + 1L
                        countsChanged = true
                        seenChanged = true
                    }
                }

                if (lastPlayedChanged) {
                    prefs[KEY_PLAYLIST_LAST_PLAYED] = encodeLongMap(lastPlayed)
                }
                if (countsChanged) {
                    prefs[KEY_PLAYLIST_PLAY_COUNTS] = encodeLongMap(counts)
                }
                if (seenChanged) {
                    prefs[KEY_MERGED_RECENT_PLAY_KEYS] = seenKeys.take(250).joinToString("\n")
                }
            }
        }
    }

    fun mergePlaylistLastPlayed(entries: Map<String, Long>) {
        if (entries.isEmpty()) return
        scope.launch {
            dataStore.edit { prefs ->
                val map = decodeLongMap(prefs[KEY_PLAYLIST_LAST_PLAYED]).toMutableMap()
                var changed = false
                entries.forEach { (id, ts) ->
                    if (id.isNotBlank() && ts > (map[id] ?: 0L)) {
                        map[id] = ts
                        changed = true
                    }
                }
                if (changed) {
                    prefs[KEY_PLAYLIST_LAST_PLAYED] = encodeLongMap(map)
                }
            }
        }
    }

    private fun decodeLongMap(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, Long>()
        raw.split('\n').forEach { line ->
            val sep = line.indexOf('\t')
            if (sep > 0 && sep < line.lastIndex) {
                val key = line.substring(0, sep)
                val value = line.substring(sep + 1).toLongOrNull()
                if (key.isNotBlank() && value != null) out[key] = value
            }
        }
        return out
    }

    private fun encodeLongMap(map: Map<String, Long>): String =
        map.entries
            .sortedByDescending { it.value }
            .take(200)
            .joinToString("\n") { (k, v) -> "${k.replace('\t', ' ').replace('\n', ' ')}\t$v" }

    /** Lokal gestartete / angefangene Podcast-Folgen für "Zuletzt gehört" auf dem HomeScreen. */
    val localPodcastProgress: StateFlow<List<LocalPodcastProgress>> = dataStore.data
        .map { prefs -> decodeLocalPodcastProgress(prefs[KEY_LOCAL_PODCAST_PROGRESS]) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Folgen (URI oder ID), die aus „Weiterhören“ entfernt wurden, auch wenn Spotify noch einen Fortschritt meldet. */
    val dismissedEpisodes: StateFlow<Set<String>> = dataStore.data
        .map { prefs -> decodeDismissedEpisodes(prefs[KEY_DISMISSED_EPISODES]).toSet() }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    private fun decodeDismissedEpisodes(raw: String?): List<String> =
        raw.orEmpty().split('\n').filter { it.isNotBlank() }

    fun recordPodcastProgress(
        id: String,
        uri: String,
        name: String,
        showId: String?,
        showName: String?,
        imageUrl: String?,
        durationMs: Long,
        resumePositionMs: Long,
        fullyPlayed: Boolean = false,
    ) {
        if (uri.isBlank() || name.isBlank()) return
        scope.launch {
            dataStore.edit { prefs ->
                val current = decodeLocalPodcastProgress(prefs[KEY_LOCAL_PODCAST_PROGRESS]).toMutableList()
                current.removeAll { it.uri == uri || (id.isNotBlank() && it.id == id) }
                // Wer eine entfernte Folge wieder abspielt, möchte sie auch wieder weiterhören
                val dismissed = decodeDismissedEpisodes(prefs[KEY_DISMISSED_EPISODES])
                if (uri in dismissed || id in dismissed) {
                    prefs[KEY_DISMISSED_EPISODES] = (dismissed - uri - id).joinToString("\n")
                }
                val isFinished = fullyPlayed || (durationMs > 10_000L && resumePositionMs >= durationMs - 5_000L)
                if (!isFinished) {
                    current.add(
                        0,
                        LocalPodcastProgress(
                            id = id.ifBlank { uri.substringAfterLast(':') },
                            uri = uri,
                            name = name,
                            showId = showId,
                            showName = showName,
                            imageUrl = imageUrl,
                            durationMs = durationMs.coerceAtLeast(0L),
                            resumePositionMs = resumePositionMs.coerceAtLeast(1_000L),
                            updatedAtMs = System.currentTimeMillis(),
                        ),
                    )
                }
                prefs[KEY_LOCAL_PODCAST_PROGRESS] = encodeLocalPodcastProgress(current.take(12))
            }
        }
    }

    private fun decodeLocalPodcastProgress(raw: String?): List<LocalPodcastProgress> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val p = line.split('\t')
            if (p.size >= 9) {
                LocalPodcastProgress(
                    id = p[0],
                    uri = p[1],
                    name = p[2],
                    showId = p[3].ifBlank { null },
                    showName = p[4].ifBlank { null },
                    imageUrl = p[5].ifBlank { null },
                    durationMs = p[6].toLongOrNull() ?: 0L,
                    resumePositionMs = p[7].toLongOrNull() ?: 0L,
                    updatedAtMs = p[8].toLongOrNull() ?: 0L,
                )
            } else null
        }
    }

    private fun encodeLocalPodcastProgress(items: List<LocalPodcastProgress>): String =
        items.joinToString("\n") { item ->
            fun clean(s: String?) = s.orEmpty().replace('\t', ' ').replace('\n', ' ')
            listOf(
                clean(item.id),
                clean(item.uri),
                clean(item.name),
                clean(item.showId),
                clean(item.showName),
                clean(item.imageUrl),
                item.durationMs.toString(),
                item.resumePositionMs.toString(),
                item.updatedAtMs.toString(),
            ).joinToString("\t")
        }

    fun resetToDefaults() {
        scope.launch { dataStore.edit { it.clear() } }
    }

    private companion object {
        val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val KEY_EXPRESSIVE_SHAPES = booleanPreferencesKey("expressive_shapes")
        val KEY_COMPACT_TRACK_LIST = booleanPreferencesKey("compact_track_list")
        val KEY_WAVY_PROGRESS = booleanPreferencesKey("wavy_progress")
        val KEY_COVER_SPRING = booleanPreferencesKey("cover_spring")
        val KEY_SHOW_EXPLICIT = booleanPreferencesKey("show_explicit")
        val KEY_HAPTICS = booleanPreferencesKey("haptics")
        val KEY_GAPLESS_PLAYBACK = booleanPreferencesKey("gapless_playback")
        val KEY_SEAMLESS_OVERLAP_SEC = intPreferencesKey("seamless_overlap_sec")
        val KEY_AUTO_LYRICS = booleanPreferencesKey("auto_lyrics")
        val KEY_WORD_BY_WORD = booleanPreferencesKey("word_by_word")
        val KEY_AUTO_SCROLL_LYRICS = booleanPreferencesKey("auto_scroll_lyrics")
        val KEY_LYRICS_FONT_SCALE = stringPreferencesKey("lyrics_font_scale")
        val KEY_LYRICS_OFFSET_MS = longPreferencesKey("lyrics_offset_ms")
        val KEY_LYRICS_GLOW = booleanPreferencesKey("lyrics_glow")
        val KEY_LYRICS_BOUNCY = booleanPreferencesKey("lyrics_bouncy")
        val KEY_LYRICS_TRANSLATION_FEATURE_ENABLED = booleanPreferencesKey("lyrics_translation_feature_enabled")
        val KEY_LYRICS_TRANSLATION_ENABLED = booleanPreferencesKey("lyrics_translation_enabled")
        val KEY_LYRICS_TRANSLATION_TARGET_LANG = stringPreferencesKey("lyrics_translation_target_lang")
        val KEY_FLIP_TO_PAUSE = booleanPreferencesKey("flip_to_pause_enabled")
        val KEY_SHAKE_TO_SKIP = booleanPreferencesKey("shake_to_skip_enabled")
        val KEY_SHAKE_SENSITIVITY = stringPreferencesKey("shake_sensitivity")
        val KEY_APP_ICON_ID = stringPreferencesKey("selected_app_icon_id")
        val KEY_VISUALIZER_ENABLED = booleanPreferencesKey("visualizer_enabled")
        val KEY_VISUALIZER_STYLE = stringPreferencesKey("visualizer_style")
        val KEY_VISUALIZER_COLOR_MODE = stringPreferencesKey("visualizer_color_mode")
        val KEY_VISUALIZER_SENSITIVITY = floatPreferencesKey("visualizer_sensitivity")
        val KEY_VISUALIZER_SMOOTHING = floatPreferencesKey("visualizer_smoothing")
        val KEY_VISUALIZER_BAR_COUNT = intPreferencesKey("visualizer_bar_count")
        val KEY_VISUALIZER_BEAT_BOUNCE = booleanPreferencesKey("visualizer_beat_bounce")
        val KEY_VISUALIZER_COVER_GLOW = booleanPreferencesKey("visualizer_cover_glow")
        val KEY_APP_BLUR_ENABLED = booleanPreferencesKey("app_blur_enabled")
        val KEY_NP_BACKDROP_BLUR_DP = intPreferencesKey("np_backdrop_blur_dp")
        val KEY_AMBIENT_BLUR_DP = intPreferencesKey("ambient_blur_dp")
        val KEY_BOTTOM_BAR_BLUR_DP = intPreferencesKey("bottom_bar_blur_dp")
        val KEY_LYRICS_DEPTH_BLUR_DP = intPreferencesKey("lyrics_depth_blur_dp")
        val KEY_PLAYLIST_SORT_OPTIONS = stringPreferencesKey("playlist_sort_options")
        val KEY_LIBRARY_SECTION_ORDER = stringPreferencesKey("library_section_order")
        val KEY_LIBRARY_PLAYLIST_SORT = stringPreferencesKey("library_playlist_sort")
        val KEY_LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        val KEY_PINNED_PLAYLIST_IDS = stringPreferencesKey("pinned_playlist_ids")
        val KEY_LIBRARY_FOLDERS = stringPreferencesKey("library_folders")
        val KEY_HOME_SECTION_ORDER = stringPreferencesKey("home_section_order")
        val KEY_PLAYLIST_LAST_PLAYED = stringPreferencesKey("playlist_last_played")
        val KEY_PLAYLIST_PLAY_COUNTS = stringPreferencesKey("playlist_play_counts")
        val KEY_MERGED_RECENT_PLAY_KEYS = stringPreferencesKey("merged_recent_playlist_plays")
        val KEY_LOCAL_PODCAST_PROGRESS = stringPreferencesKey("local_podcast_progress")
        val KEY_DISMISSED_EPISODES = stringPreferencesKey("dismissed_podcast_episodes")
        val KEY_PODCAST_NOTIFICATIONS_ENABLED = booleanPreferencesKey("podcast_notifications_enabled")
        val KEY_NEW_RELEASE_NOTIFICATIONS_ENABLED = booleanPreferencesKey("new_release_notifications_enabled")
        val foldersJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
