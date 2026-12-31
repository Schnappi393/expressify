package com.spotify.expressive.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class WidgetFormat {
    COMPACT_PILL,
    TURNTABLE_VINYL,
    PLAYER_CARD,
    EXPANDED_QUEUE
}

@Serializable
enum class WidgetColorSource {
    ALBUM_PALETTE,
    MATERIAL_YOU,
    OLED_DARK
}

@Serializable
enum class WidgetShapeStyle {
    EXPRESSIVE_SQUIRCLE,
    ROUND_VINYL,
    SHARP_EDGES
}

@Serializable
data class WidgetInstanceConfig(
    val appWidgetId: Int,
    val colorSource: WidgetColorSource = WidgetColorSource.ALBUM_PALETTE,
    val shapeStyle: WidgetShapeStyle = WidgetShapeStyle.EXPRESSIVE_SQUIRCLE,
    val backgroundOpacity: Float = 0.92f,
    val showLikeButton: Boolean = true,
    val showShuffleButton: Boolean = true,
    val showPodcastSeekButtons: Boolean = true
)

@Serializable
data class WidgetQueueItemSnapshot(
    val uri: String,
    val title: String,
    val artist: String
)

@Serializable
data class WidgetPlaybackSnapshot(
    val trackId: String = "",
    val trackUri: String = "",
    val title: String = "Expressify",
    val artist: String = "",
    val imageUrl: String? = null,
    val isPlaying: Boolean = false,
    val isSaved: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val isEpisode: Boolean = false,
    val progressMs: Long = 0L,
    val durationMs: Long = 1L,
    val activeDeviceName: String = "",
    val queueItems: List<WidgetQueueItemSnapshot> = emptyList()
)

object WidgetConfigStore {
    private const val PREFS_NAME = "spotify_expressive_widgets"
    private const val KEY_PREFIX_CONFIG = "widget_cfg_"
    private const val KEY_SNAPSHOT = "widget_playback_snapshot"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun getConfig(context: Context, appWidgetId: Int): WidgetInstanceConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("$KEY_PREFIX_CONFIG$appWidgetId", null) ?: return WidgetInstanceConfig(appWidgetId)
        return runCatching { json.decodeFromString<WidgetInstanceConfig>(raw) }
            .getOrDefault(WidgetInstanceConfig(appWidgetId))
    }

    fun saveConfig(context: Context, config: WidgetInstanceConfig) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString("$KEY_PREFIX_CONFIG${config.appWidgetId}", json.encodeToString(config))
            .apply()
    }

    fun deleteConfig(context: Context, appWidgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove("$KEY_PREFIX_CONFIG$appWidgetId").apply()
    }

    /** Zuletzt gespeicherter Stand – erspart das JSON-Lesen bei jeder Player-Meldung. */
    @Volatile
    private var cachedSnapshot: WidgetPlaybackSnapshot? = null

    fun getSnapshot(context: Context): WidgetPlaybackSnapshot {
        cachedSnapshot?.let { return it }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SNAPSHOT, null) ?: return WidgetPlaybackSnapshot()
        return runCatching { json.decodeFromString<WidgetPlaybackSnapshot>(raw) }
            .getOrDefault(WidgetPlaybackSnapshot())
            .also { cachedSnapshot = it }
    }

    fun saveSnapshot(context: Context, snapshot: WidgetPlaybackSnapshot) {
        if (cachedSnapshot == snapshot) return
        cachedSnapshot = snapshot
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_SNAPSHOT, json.encodeToString(snapshot))
            .apply()
    }

    fun detectFormat(context: Context, appWidgetId: Int): WidgetFormat {
        val manager = AppWidgetManager.getInstance(context)
        val info = manager.getAppWidgetInfo(appWidgetId)
        val providerClass = info?.provider?.className.orEmpty()
        return when {
            providerClass.contains("CompactPill") -> WidgetFormat.COMPACT_PILL
            providerClass.contains("TurntableVinyl") -> WidgetFormat.TURNTABLE_VINYL
            providerClass.contains("ExpandedQueue") -> WidgetFormat.EXPANDED_QUEUE
            else -> WidgetFormat.PLAYER_CARD
        }
    }

    fun getAllActiveWidgetIds(context: Context): List<Pair<Int, WidgetFormat>> {
        val manager = AppWidgetManager.getInstance(context)
        val result = mutableListOf<Pair<Int, WidgetFormat>>()
        val providers = listOf(
            CompactPillWidgetProvider::class.java to WidgetFormat.COMPACT_PILL,
            TurntableVinylWidgetProvider::class.java to WidgetFormat.TURNTABLE_VINYL,
            ExpressivePlayerCardWidgetProvider::class.java to WidgetFormat.PLAYER_CARD,
            ExpandedQueueWidgetProvider::class.java to WidgetFormat.EXPANDED_QUEUE
        )
        for ((cls, format) in providers) {
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(context, cls))
            }.getOrDefault(IntArray(0))
            for (id in ids) {
                result.add(id to format)
            }
        }
        return result
    }
}
