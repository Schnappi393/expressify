package com.spotify.expressive.widget

import com.spotify.expressive.ui.i18n.deviceTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.LruCache
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import com.spotify.expressive.MainActivity
import com.spotify.expressive.R
import com.spotify.expressive.data.repository.TrackCoverResolver
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object SpotifyWidgetUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Gesammelte Zeichenaufträge: Ein Songwechsel löst mehrere Meldungen aus, gezeichnet wird nur der letzte Stand. */
    private val renderRequests = Channel<Context>(Channel.CONFLATED)

    init {
        scope.launch {
            for (appContext in renderRequests) {
                delay(RENDER_DEBOUNCE_MS)
                runCatching { renderAllWidgets(appContext, WidgetConfigStore.getSnapshot(appContext)) }
            }
        }
    }

    private const val RENDER_DEBOUNCE_MS = 60L

    private val bitmapCache = object : LruCache<String, Bitmap>(12) {}

    @Volatile
    private var lastQueuePreview: List<WidgetQueueItemSnapshot> = emptyList()

    @Volatile
    private var lastSavedTrackIds: Set<String> = emptySet()

    @Volatile
    private var lastActiveDeviceName: String = ""

    fun updateQueuePreview(context: Context, tracks: List<Track>) {
        val preview = tracks.take(3).map { track ->
            WidgetQueueItemSnapshot(
                uri = track.uri,
                title = track.name,
                artist = track.artistLine
            )
        }
        if (preview == lastQueuePreview) return
        lastQueuePreview = preview
        val current = WidgetConfigStore.getSnapshot(context)
        val updated = current.copy(queueItems = lastQueuePreview)
        WidgetConfigStore.saveSnapshot(context, updated)
        refreshAllWidgetsAsync(context, updated)
    }

    fun updateSavedTrackIds(context: Context, savedIds: Set<String>) {
        lastSavedTrackIds = savedIds
        val current = WidgetConfigStore.getSnapshot(context)
        val isSaved = current.trackId.isNotBlank() && savedIds.contains(current.trackId)
        if (current.isSaved != isSaved) {
            val updated = current.copy(isSaved = isSaved)
            WidgetConfigStore.saveSnapshot(context, updated)
            refreshAllWidgetsAsync(context, updated)
        }
    }

    fun updateActiveDevice(context: Context, devices: List<PlaybackDevice>) {
        val active = devices.firstOrNull { it.isActive }?.name.orEmpty()
        if (active != lastActiveDeviceName) {
            lastActiveDeviceName = active
            val current = WidgetConfigStore.getSnapshot(context)
            val updated = current.copy(activeDeviceName = active)
            WidgetConfigStore.saveSnapshot(context, updated)
            refreshAllWidgetsAsync(context, updated)
        }
    }

    fun onPlayerStateChanged(context: Context, state: PlayerUiState) {
        val previous = WidgetConfigStore.getSnapshot(context)
        val queueToUse = if (lastQueuePreview.isNotEmpty()) lastQueuePreview else previous.queueItems
        val trackId = state.trackId ?: previous.trackId
        val isSaved = when {
            state.isPodcastEpisode -> state.isEpisodeSaved
            trackId.isNotBlank() && lastSavedTrackIds.isNotEmpty() -> lastSavedTrackIds.contains(trackId)
            else -> previous.isSaved
        }
        val snapshot = WidgetPlaybackSnapshot(
            trackId = trackId,
            trackUri = state.trackUri ?: previous.trackUri,
            title = state.title.ifBlank { previous.title },
            artist = state.artist.ifBlank { previous.artist },
            imageUrl = state.coverUrl ?: previous.imageUrl,
            isPlaying = state.isPlaying,
            isSaved = isSaved,
            shuffleEnabled = state.isShuffling,
            isEpisode = state.isPodcastEpisode,
            progressMs = state.playbackPosition,
            durationMs = state.duration.takeIf { it > 0L } ?: previous.durationMs.coerceAtLeast(1L),
            activeDeviceName = lastActiveDeviceName,
            queueItems = queueToUse
        )
        if (snapshot == previous) return
        WidgetConfigStore.saveSnapshot(context, snapshot)
        refreshAllWidgetsAsync(context, snapshot)
    }

    fun refreshAllWidgetsAsync(
        context: Context,
        snapshot: WidgetPlaybackSnapshot = WidgetConfigStore.getSnapshot(context)
    ) {
        WidgetConfigStore.saveSnapshot(context, snapshot)
        renderRequests.trySend(context.applicationContext)
    }

    private suspend fun renderAllWidgets(appContext: Context, snapshot: WidgetPlaybackSnapshot) {
        val activeWidgets = WidgetConfigStore.getAllActiveWidgetIds(appContext)
        if (activeWidgets.isEmpty()) return
        val coverBitmap = loadCoverBitmap(snapshot.imageUrl)
        val manager = AppWidgetManager.getInstance(appContext)
        for ((widgetId, format) in activeWidgets) {
            val config = WidgetConfigStore.getConfig(appContext, widgetId)
            val views = SpotifyWidgetRenderer.buildRemoteViews(
                context = appContext,
                appWidgetId = widgetId,
                format = format,
                config = config,
                snapshot = snapshot,
                coverBitmap = coverBitmap
            )
            runCatching { manager.updateAppWidget(widgetId, views) }
        }
    }

    fun refreshSingleWidgetAsync(context: Context, appWidgetId: Int) {
        val appContext = context.applicationContext
        scope.launch {
            val snapshot = WidgetConfigStore.getSnapshot(appContext)
            val coverBitmap = loadCoverBitmap(snapshot.imageUrl)
            val format = WidgetConfigStore.detectFormat(appContext, appWidgetId)
            val config = WidgetConfigStore.getConfig(appContext, appWidgetId)
            val views = SpotifyWidgetRenderer.buildRemoteViews(
                context = appContext,
                appWidgetId = appWidgetId,
                format = format,
                config = config,
                snapshot = snapshot,
                coverBitmap = coverBitmap
            )
            runCatching {
                AppWidgetManager.getInstance(appContext).updateAppWidget(appWidgetId, views)
            }
        }
    }

    suspend fun loadCoverBitmapForPreview(imageUrl: String?): Bitmap? = withContext(Dispatchers.IO) {
        loadCoverBitmap(imageUrl)
    }

    private suspend fun loadCoverBitmap(imageUrl: String?): Bitmap? {
        if (imageUrl.isNullOrBlank()) return null
        bitmapCache.get(imageUrl)?.let { return it }
        // Manche Songs tragen statt einer Bildadresse nur `spotify:track:…` – vorher in eine echte URL auflösen
        val loadableUrl = TrackCoverResolver.resolve(imageUrl) ?: return null
        return runCatching {
            val connection = (URL(loadableUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 4500
                doInput = true
            }
            connection.connect()
            connection.inputStream.use { stream ->
                val decoded = BitmapFactory.decodeStream(stream)
                if (decoded != null) {
                    val scaled = if (decoded.width > 384 || decoded.height > 384) {
                        Bitmap.createScaledBitmap(decoded, 320, 320, true)
                    } else {
                        decoded
                    }
                    bitmapCache.put(imageUrl, scaled)
                    scaled
                } else null
            }
        }.getOrNull()
    }
}

object SpotifyWidgetRenderer {

    data class WidgetPaletteColors(
        val surfacePrimary: Int,
        val surfaceSecondary: Int,
        val accentColor: Int,
        val onAccentColor: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val strokeColor: Int
    )

    fun resolveColors(
        context: Context,
        config: WidgetInstanceConfig,
        coverBitmap: Bitmap?
    ): WidgetPaletteColors {
        return when (config.colorSource) {
            WidgetColorSource.OLED_DARK -> WidgetPaletteColors(
                surfacePrimary = Color.parseColor("#07080A"),
                surfaceSecondary = Color.parseColor("#12151B"),
                accentColor = Color.parseColor("#1ED760"),
                onAccentColor = Color.parseColor("#041E0D"),
                textPrimary = Color.parseColor("#F5F7FA"),
                textSecondary = Color.parseColor("#B0B8C4"),
                strokeColor = Color.parseColor("#2A303C")
            )

            WidgetColorSource.MATERIAL_YOU -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val res = context.resources
                    val surface1 = runCatching {
                        res.getColor(android.R.color.system_neutral1_900, context.theme)
                    }.getOrDefault(Color.parseColor("#141820"))
                    val surface2 = runCatching {
                        res.getColor(android.R.color.system_accent2_800, context.theme)
                    }.getOrDefault(Color.parseColor("#1E2634"))
                    val accent = runCatching {
                        res.getColor(android.R.color.system_accent1_200, context.theme)
                    }.getOrDefault(Color.parseColor("#8CD8FF"))
                    val onAccent = runCatching {
                        res.getColor(android.R.color.system_accent1_900, context.theme)
                    }.getOrDefault(Color.parseColor("#082230"))
                    WidgetPaletteColors(
                        surfacePrimary = surface1,
                        surfaceSecondary = surface2,
                        accentColor = accent,
                        onAccentColor = onAccent,
                        textPrimary = Color.parseColor("#F5F7FA"),
                        textSecondary = Color.parseColor("#C5CDD9"),
                        strokeColor = ColorUtils.setAlphaComponent(accent, 75)
                    )
                } else {
                    WidgetPaletteColors(
                        surfacePrimary = Color.parseColor("#141923"),
                        surfaceSecondary = Color.parseColor("#1F293B"),
                        accentColor = Color.parseColor("#7CE38B"),
                        onAccentColor = Color.parseColor("#062912"),
                        textPrimary = Color.WHITE,
                        textSecondary = Color.parseColor("#C2CAD6"),
                        strokeColor = Color.parseColor("#337CE38B")
                    )
                }
            }

            WidgetColorSource.ALBUM_PALETTE -> {
                val extracted = extractDominantAndVibrant(coverBitmap)
                val darkBase = ColorUtils.blendARGB(extracted.first, Color.parseColor("#0B0E14"), 0.52f)
                val darkSecondary = ColorUtils.blendARGB(extracted.second, Color.parseColor("#131822"), 0.42f)
                val vibrantAccent = ensureBrightAccent(extracted.second)
                val onAccent = if (ColorUtils.calculateLuminance(vibrantAccent) > 0.42) {
                    Color.parseColor("#091118")
                } else {
                    Color.WHITE
                }
                WidgetPaletteColors(
                    surfacePrimary = darkBase,
                    surfaceSecondary = darkSecondary,
                    accentColor = vibrantAccent,
                    onAccentColor = onAccent,
                    textPrimary = Color.WHITE,
                    textSecondary = Color.parseColor("#D8E0EB"),
                    strokeColor = ColorUtils.setAlphaComponent(vibrantAccent, 95)
                )
            }
        }
    }

    private fun extractDominantAndVibrant(bitmap: Bitmap?): Pair<Int, Int> {
        if (bitmap == null || bitmap.isRecycled) {
            return Color.parseColor("#152A22") to Color.parseColor("#1ED760")
        }
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        var bestVibrant = Color.parseColor("#1ED760")
        var bestScore = -1f
        val hsv = FloatArray(3)
        val stepX = (bitmap.width / 16).coerceAtLeast(1)
        val stepY = (bitmap.height / 16).coerceAtLeast(1)

        for (x in 0 until bitmap.width step stepX) {
            for (y in 0 until bitmap.height step stepY) {
                val pixel = bitmap.getPixel(x, y)
                val a = Color.alpha(pixel)
                if (a < 180) continue
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                rSum += r
                gSum += g
                bSum += b
                count++
                Color.RGBToHSV(r, g, b, hsv)
                val sat = hsv[1]
                val value = hsv[2]
                val score = sat * 1.4f + (1f - kotlin.math.abs(value - 0.72f))
                if (score > bestScore && value in 0.25f..0.96f) {
                    bestScore = score
                    bestVibrant = pixel
                }
            }
        }
        val avg = if (count > 0) {
            Color.rgb((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt())
        } else {
            Color.parseColor("#152A22")
        }
        return avg to bestVibrant
    }

    private fun ensureBrightAccent(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[1] = hsv[1].coerceIn(0.45f, 0.88f)
        hsv[2] = hsv[2].coerceIn(0.75f, 0.96f)
        return Color.HSVToColor(hsv)
    }

    fun buildRemoteViews(
        context: Context,
        appWidgetId: Int,
        format: WidgetFormat,
        config: WidgetInstanceConfig,
        snapshot: WidgetPlaybackSnapshot,
        coverBitmap: Bitmap?
    ): RemoteViews {
        val manager = AppWidgetManager.getInstance(context)
        val options = runCatching { manager.getAppWidgetOptions(appWidgetId) }.getOrNull()
        val minW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)?.takeIf { it > 0 } ?: 320
        val minH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)?.takeIf { it > 0 } ?: 240

        if (format == WidgetFormat.EXPANDED_QUEUE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            val exactSizes = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    options?.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
                } else {
                    options?.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                }
            }.getOrNull()

            if (!exactSizes.isNullOrEmpty()) {
                val sizeMap = HashMap<SizeF, RemoteViews>(exactSizes.size)
                for (size in exactSizes) {
                    val wDp = size.width.toInt().coerceAtLeast(100)
                    val hDp = size.height.toInt().coerceAtLeast(80)
                    sizeMap[size] = buildRemoteViewsForExactSize(
                        context = context,
                        appWidgetId = appWidgetId,
                        format = format,
                        config = config,
                        snapshot = snapshot,
                        coverBitmap = coverBitmap,
                        widthDp = wDp,
                        heightDp = hDp,
                    )
                }
                if (sizeMap.isNotEmpty()) {
                    return RemoteViews(sizeMap)
                }
            }
        }

        return buildRemoteViewsForExactSize(
            context = context,
            appWidgetId = appWidgetId,
            format = format,
            config = config,
            snapshot = snapshot,
            coverBitmap = coverBitmap,
            widthDp = minW,
            heightDp = minH,
        )
    }

    private fun buildRemoteViewsForExactSize(
        context: Context,
        appWidgetId: Int,
        format: WidgetFormat,
        config: WidgetInstanceConfig,
        snapshot: WidgetPlaybackSnapshot,
        coverBitmap: Bitmap?,
        widthDp: Int,
        heightDp: Int,
    ): RemoteViews {
        val colors = resolveColors(context, config, coverBitmap)
        val layoutRes = when (format) {
            WidgetFormat.COMPACT_PILL -> R.layout.widget_compact_pill
            WidgetFormat.TURNTABLE_VINYL -> R.layout.widget_turntable_vinyl
            WidgetFormat.PLAYER_CARD -> R.layout.widget_expressive_player_card
            WidgetFormat.EXPANDED_QUEUE -> R.layout.widget_expanded_queue
        }
        val views = RemoteViews(context.packageName, layoutRes)

        // Root click opens app
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            context,
            appWidgetId * 10,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, openAppPending)

        // Background card (aspect-ratio accurate so resizing never distorts rounded corners)
        val (bgW, bgH) = when (format) {
            WidgetFormat.COMPACT_PILL -> 640 to 160
            WidgetFormat.TURNTABLE_VINYL -> 360 to 360
            WidgetFormat.PLAYER_CARD -> 720 to 320
            WidgetFormat.EXPANDED_QUEUE -> {
                val scaledW = (widthDp * 2.2f).toInt().coerceIn(280, 960)
                val scaledH = (heightDp * 2.2f).toInt().coerceIn(180, 840)
                scaledW to scaledH
            }
        }
        val bgBitmap = renderBackgroundBitmap(bgW, bgH, config, colors)
        views.setImageViewBitmap(R.id.widget_bg, bgBitmap)

        // Cover art
        val coverSize = when (format) {
            WidgetFormat.COMPACT_PILL -> 140
            WidgetFormat.TURNTABLE_VINYL -> 320
            WidgetFormat.PLAYER_CARD -> 192
            WidgetFormat.EXPANDED_QUEUE -> 180
        }
        val renderedCover = renderShapedCoverBitmap(
            size = coverSize,
            source = coverBitmap,
            format = format,
            config = config,
            colors = colors,
            isPlaying = snapshot.isPlaying
        )
        views.setImageViewBitmap(R.id.widget_cover, renderedCover)

        // Title & Artist
        views.setTextViewText(R.id.widget_title, snapshot.title.ifBlank { "Expressify" })
        views.setTextColor(R.id.widget_title, colors.textPrimary)
        val texts = currentAppStrings.deviceTexts
        views.setTextViewText(R.id.widget_artist, texts.widgetArtist(snapshot.artist, snapshot.trackId.isNotBlank()))
        views.setTextColor(R.id.widget_artist, colors.textSecondary)

        // Feste Texte des Layouts in der App-Sprache (die Ressourcen folgen nur der Systemsprache)
        views.setTextViewText(R.id.widget_queue_header, texts.widgetQueueHeader)
        views.setContentDescription(R.id.widget_btn_play_pause, texts.playPause)
        views.setContentDescription(R.id.widget_btn_prev, texts.widgetPrevious)
        views.setContentDescription(R.id.widget_btn_next, texts.widgetNext)
        views.setContentDescription(R.id.widget_btn_like, texts.widgetLikeCd)
        val seekButtons = snapshot.isEpisode && config.showPodcastSeekButtons
        views.setContentDescription(
            R.id.widget_btn_extra_left,
            if (seekButtons) texts.widgetBack15 else texts.widgetShuffleCd
        )
        views.setContentDescription(R.id.widget_btn_extra_right, texts.widgetForward15)

        // Play / Pause morphing button
        val playPauseBtn = renderMorphingPlayPauseBitmap(
            size = 144,
            isPlaying = snapshot.isPlaying,
            shapeStyle = config.shapeStyle,
            colors = colors
        )
        views.setImageViewBitmap(R.id.widget_btn_play_pause, playPauseBtn)
        views.setOnClickPendingIntent(
            R.id.widget_btn_play_pause,
            buildActionPendingIntent(context, appWidgetId, 1, SpotifyWidgetActionReceiver.ACTION_PLAY_PAUSE)
        )

        // Format-specific controls
        when (format) {
            WidgetFormat.COMPACT_PILL -> {
                if (config.showLikeButton) {
                    views.setViewVisibility(R.id.widget_btn_like, View.VISIBLE)
                    views.setImageViewBitmap(
                        R.id.widget_btn_like,
                        renderActionIconBitmap(96, IconType.LIKE, snapshot.isSaved, colors)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_btn_like,
                        buildActionPendingIntent(context, appWidgetId, 2, SpotifyWidgetActionReceiver.ACTION_TOGGLE_LIKE)
                    )
                } else {
                    views.setViewVisibility(R.id.widget_btn_like, View.GONE)
                }
                views.setImageViewBitmap(
                    R.id.widget_btn_next,
                    renderActionIconBitmap(96, IconType.NEXT, false, colors)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_next,
                    buildActionPendingIntent(context, appWidgetId, 4, SpotifyWidgetActionReceiver.ACTION_NEXT)
                )
            }

            WidgetFormat.TURNTABLE_VINYL -> {
                if (config.showLikeButton) {
                    views.setViewVisibility(R.id.widget_btn_like, View.VISIBLE)
                    views.setImageViewBitmap(
                        R.id.widget_btn_like,
                        renderActionIconBitmap(96, IconType.LIKE, snapshot.isSaved, colors, withBadgeBg = true)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_btn_like,
                        buildActionPendingIntent(context, appWidgetId, 2, SpotifyWidgetActionReceiver.ACTION_TOGGLE_LIKE)
                    )
                } else {
                    views.setViewVisibility(R.id.widget_btn_like, View.GONE)
                }
            }

            WidgetFormat.PLAYER_CARD -> {
                val progressFraction = (snapshot.progressMs.toFloat() / snapshot.durationMs.coerceAtLeast(1L).toFloat())
                    .coerceIn(0f, 1f)
                views.setImageViewBitmap(
                    R.id.widget_progress,
                    renderWavyProgressBitmap(440, 32, progressFraction, snapshot.isPlaying, colors)
                )

                // Like button
                if (config.showLikeButton) {
                    views.setViewVisibility(R.id.widget_btn_like, View.VISIBLE)
                    views.setImageViewBitmap(
                        R.id.widget_btn_like,
                        renderActionIconBitmap(104, IconType.LIKE, snapshot.isSaved, colors, withBadgeBg = true)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_btn_like,
                        buildActionPendingIntent(context, appWidgetId, 2, SpotifyWidgetActionReceiver.ACTION_TOGGLE_LIKE)
                    )
                } else {
                    views.setViewVisibility(R.id.widget_btn_like, View.GONE)
                }

                // Prev & Next
                views.setImageViewBitmap(
                    R.id.widget_btn_prev,
                    renderActionIconBitmap(112, IconType.PREVIOUS, false, colors, withBadgeBg = true)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_prev,
                    buildActionPendingIntent(context, appWidgetId, 3, SpotifyWidgetActionReceiver.ACTION_PREVIOUS)
                )

                views.setImageViewBitmap(
                    R.id.widget_btn_next,
                    renderActionIconBitmap(112, IconType.NEXT, false, colors, withBadgeBg = true)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_next,
                    buildActionPendingIntent(context, appWidgetId, 4, SpotifyWidgetActionReceiver.ACTION_NEXT)
                )

                // Extra left & right (Podcast -15s/+15s or Shuffle)
                if (snapshot.isEpisode && config.showPodcastSeekButtons) {
                    views.setViewVisibility(R.id.widget_btn_extra_left, View.VISIBLE)
                    views.setImageViewBitmap(
                        R.id.widget_btn_extra_left,
                        renderActionIconBitmap(104, IconType.SEEK_BACK_15, false, colors, withBadgeBg = true)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_btn_extra_left,
                        buildActionPendingIntent(context, appWidgetId, 5, SpotifyWidgetActionReceiver.ACTION_SEEK_BACK_15)
                    )

                    views.setViewVisibility(R.id.widget_btn_extra_right, View.VISIBLE)
                    views.setImageViewBitmap(
                        R.id.widget_btn_extra_right,
                        renderActionIconBitmap(104, IconType.SEEK_FWD_15, false, colors, withBadgeBg = true)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_btn_extra_right,
                        buildActionPendingIntent(context, appWidgetId, 6, SpotifyWidgetActionReceiver.ACTION_SEEK_FORWARD_15)
                    )
                } else if (config.showShuffleButton) {
                    views.setViewVisibility(R.id.widget_btn_extra_left, View.VISIBLE)
                    views.setImageViewBitmap(
                        R.id.widget_btn_extra_left,
                        renderActionIconBitmap(104, IconType.SHUFFLE, snapshot.shuffleEnabled, colors, withBadgeBg = true)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_btn_extra_left,
                        buildActionPendingIntent(context, appWidgetId, 5, SpotifyWidgetActionReceiver.ACTION_TOGGLE_SHUFFLE)
                    )
                    if (config.showPodcastSeekButtons) {
                        views.setViewVisibility(R.id.widget_btn_extra_right, View.VISIBLE)
                        views.setImageViewBitmap(
                            R.id.widget_btn_extra_right,
                            renderActionIconBitmap(104, IconType.SEEK_FWD_15, false, colors, withBadgeBg = true)
                        )
                        views.setOnClickPendingIntent(
                            R.id.widget_btn_extra_right,
                            buildActionPendingIntent(context, appWidgetId, 6, SpotifyWidgetActionReceiver.ACTION_SEEK_FORWARD_15)
                        )
                    } else {
                        views.setViewVisibility(R.id.widget_btn_extra_right, View.GONE)
                    }
                } else {
                    views.setViewVisibility(R.id.widget_btn_extra_left, View.GONE)
                    views.setViewVisibility(R.id.widget_btn_extra_right, View.GONE)
                }
            }

            WidgetFormat.EXPANDED_QUEUE -> {
                // Responsive Größenstufen (SizeMode.Exact):
                // - Groß (height >= 220dp): Header, aktueller Song mit Cover & Controls + bis zu 3 Queue-Songs
                // - Mittel (height 140..219dp): Reduziertes Padding, sekundäres Output-Badge ausgeblendet, max 1-2 Queue-Songs
                // - Klein (height < 140dp): Queue-Liste komplett ausgeblendet, kompaktes Player-Card-Layout
                // - Schmal (width < 220dp): Neben-Buttons (Like/Prev) & Queue-Artist ausgeblendet
                val isLargeHeight = heightDp >= 220
                val isMediumHeight = heightDp in 140..219
                val isSmallHeight = heightDp < 140
                val isNarrowWidth = widthDp < 220

                val density = context.resources.displayMetrics.density
                val hPadPx = ((if (isNarrowWidth) 8 else if (isLargeHeight) 14 else 11) * density).toInt()
                val vPadPx = ((if (isSmallHeight) 8 else if (isMediumHeight) 9 else 13) * density).toInt()
                views.setViewPadding(R.id.widget_content_container, hPadPx, vPadPx, hPadPx, vPadPx)

                // Text sizes responsive adjustment
                views.setTextViewTextSize(
                    R.id.widget_title,
                    TypedValue.COMPLEX_UNIT_SP,
                    if (isSmallHeight || isNarrowWidth) 13.5f else 15f
                )
                views.setTextViewTextSize(
                    R.id.widget_artist,
                    TypedValue.COMPLEX_UNIT_SP,
                    if (isSmallHeight || isNarrowWidth) 11f else 12f
                )

                val progressFraction = (snapshot.progressMs.toFloat() / snapshot.durationMs.coerceAtLeast(1L).toFloat())
                    .coerceIn(0f, 1f)
                if (heightDp < 105) {
                    views.setViewVisibility(R.id.widget_progress, View.GONE)
                } else {
                    views.setViewVisibility(R.id.widget_progress, View.VISIBLE)
                    views.setImageViewBitmap(
                        R.id.widget_progress,
                        renderWavyProgressBitmap(520, 28, progressFraction, snapshot.isPlaying, colors)
                    )
                }

                // Secondary Output Badge only shown when Large (>= 220dp) and not Narrow
                if (isLargeHeight && !isNarrowWidth) {
                    views.setViewVisibility(R.id.widget_output_badge, View.VISIBLE)
                    views.setTextViewText(
                        R.id.widget_output_badge,
                        "● ${texts.widgetDevice(snapshot.activeDeviceName).uppercase()}"
                    )
                    views.setTextColor(R.id.widget_output_badge, colors.accentColor)
                } else {
                    views.setViewVisibility(R.id.widget_output_badge, View.GONE)
                }

                // Like button hidden when narrow (< 220dp)
                if (config.showLikeButton && !isNarrowWidth) {
                    views.setViewVisibility(R.id.widget_btn_like, View.VISIBLE)
                    views.setImageViewBitmap(
                        R.id.widget_btn_like,
                        renderActionIconBitmap(96, IconType.LIKE, snapshot.isSaved, colors, withBadgeBg = true)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_btn_like,
                        buildActionPendingIntent(context, appWidgetId, 2, SpotifyWidgetActionReceiver.ACTION_TOGGLE_LIKE)
                    )
                } else {
                    views.setViewVisibility(R.id.widget_btn_like, View.GONE)
                }

                // Previous button hidden when narrow (< 220dp) so Cover + Title + Play/Next have space
                if (!isNarrowWidth) {
                    views.setViewVisibility(R.id.widget_btn_prev, View.VISIBLE)
                    views.setImageViewBitmap(
                        R.id.widget_btn_prev,
                        renderActionIconBitmap(100, IconType.PREVIOUS, false, colors, withBadgeBg = true)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_btn_prev,
                        buildActionPendingIntent(context, appWidgetId, 3, SpotifyWidgetActionReceiver.ACTION_PREVIOUS)
                    )
                } else {
                    views.setViewVisibility(R.id.widget_btn_prev, View.GONE)
                }

                views.setImageViewBitmap(
                    R.id.widget_btn_next,
                    renderActionIconBitmap(100, IconType.NEXT, false, colors, withBadgeBg = true)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_next,
                    buildActionPendingIntent(context, appWidgetId, 4, SpotifyWidgetActionReceiver.ACTION_NEXT)
                )

                val visibleQueueCount = when {
                    isSmallHeight -> 0
                    isMediumHeight -> if (heightDp >= 175) 2 else 1
                    else -> 3
                }

                views.setViewVisibility(
                    R.id.widget_queue_header,
                    if (visibleQueueCount > 0) View.VISIBLE else View.GONE
                )

                val queueRowIds = listOf(
                    Triple(R.id.widget_queue_item_1, R.id.widget_queue_title_1, R.id.widget_queue_artist_1),
                    Triple(R.id.widget_queue_item_2, R.id.widget_queue_title_2, R.id.widget_queue_artist_2),
                    Triple(R.id.widget_queue_item_3, R.id.widget_queue_title_3, R.id.widget_queue_artist_3)
                )
                for (index in 0..2) {
                    val (rowId, titleId, artistId) = queueRowIds[index]
                    if (index >= visibleQueueCount) {
                        views.setViewVisibility(rowId, View.GONE)
                        continue
                    }
                    views.setViewVisibility(rowId, View.VISIBLE)
                    views.setViewVisibility(artistId, if (isNarrowWidth) View.GONE else View.VISIBLE)
                    val item = snapshot.queueItems.getOrNull(index)
                    if (item != null) {
                        views.setTextViewText(titleId, item.title)
                        views.setTextColor(titleId, colors.textPrimary)
                        views.setTextViewText(artistId, item.artist)
                        views.setTextColor(artistId, colors.textSecondary)
                        views.setOnClickPendingIntent(
                            rowId,
                            buildQueuePlayPendingIntent(context, appWidgetId, 10 + index, item.uri)
                        )
                    } else {
                        views.setTextViewText(
                            titleId,
                            if (index == 0) texts.widgetQueueSyncing else "—"
                        )
                        views.setTextColor(titleId, colors.textSecondary)
                        views.setTextViewText(artistId, "")
                        views.setOnClickPendingIntent(rowId, openAppPending)
                    }
                }
            }
        }

        return views
    }

    private fun buildActionPendingIntent(
        context: Context,
        appWidgetId: Int,
        slot: Int,
        action: String
    ): PendingIntent {
        val intent = Intent(context, SpotifyWidgetActionReceiver::class.java).apply {
            this.action = action
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        return PendingIntent.getBroadcast(
            context,
            appWidgetId * 100 + slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildQueuePlayPendingIntent(
        context: Context,
        appWidgetId: Int,
        slot: Int,
        uri: String
    ): PendingIntent {
        val intent = Intent(context, SpotifyWidgetActionReceiver::class.java).apply {
            action = SpotifyWidgetActionReceiver.ACTION_PLAY_URI
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(SpotifyWidgetActionReceiver.EXTRA_TRACK_URI, uri)
        }
        return PendingIntent.getBroadcast(
            context,
            appWidgetId * 100 + slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun renderBackgroundBitmap(
        width: Int,
        height: Int,
        config: WidgetInstanceConfig,
        colors: WidgetPaletteColors
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val alpha = (config.backgroundOpacity.coerceIn(0f, 1f) * 255).toInt()
        if (alpha <= 2) return bmp

        val canvas = Canvas(bmp)
        val rect = RectF(2f, 2f, width - 2f, height - 2f)
        val cornerRadius = when (config.shapeStyle) {
            WidgetShapeStyle.ROUND_VINYL -> (min(width, height) * 0.16f).coerceIn(22f, 36f)
            WidgetShapeStyle.EXPRESSIVE_SQUIRCLE -> (min(width, height) * 0.11f).coerceIn(16f, 28f)
            WidgetShapeStyle.SHARP_EDGES -> 10f
        }

        val c1 = ColorUtils.setAlphaComponent(colors.surfacePrimary, alpha)
        val c2 = ColorUtils.setAlphaComponent(colors.surfaceSecondary, alpha)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                c1,
                c2,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)

        val strokeAlpha = ((config.backgroundOpacity.coerceIn(0f, 1f)) * 110).toInt()
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = ColorUtils.setAlphaComponent(colors.accentColor, strokeAlpha)
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint)
        return bmp
    }

    private fun renderShapedCoverBitmap(
        size: Int,
        source: Bitmap?,
        format: WidgetFormat,
        config: WidgetInstanceConfig,
        colors: WidgetPaletteColors,
        isPlaying: Boolean
    ): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cx = size / 2f
        val cy = size / 2f
        val radius = size * 0.46f

        val clipPath = Path()
        val useVinylStyle = format == WidgetFormat.TURNTABLE_VINYL || config.shapeStyle == WidgetShapeStyle.ROUND_VINYL
        val useScallop = config.shapeStyle == WidgetShapeStyle.EXPRESSIVE_SQUIRCLE &&
            format == WidgetFormat.TURNTABLE_VINYL

        when {
            useScallop -> {
                // 12-lobed expressive scallop polygon
                val lobes = 12
                val steps = 180
                for (i in 0..steps) {
                    val angle = (i.toFloat() / steps) * (2.0 * PI)
                    val wave = 1.0 + 0.055 * cos(lobes * angle)
                    val r = (radius * wave).toFloat()
                    val x = cx + r * cos(angle).toFloat()
                    val y = cy + r * sin(angle).toFloat()
                    if (i == 0) clipPath.moveTo(x, y) else clipPath.lineTo(x, y)
                }
                clipPath.close()
            }

            useVinylStyle -> {
                clipPath.addCircle(cx, cy, radius, Path.Direction.CW)
            }

            config.shapeStyle == WidgetShapeStyle.SHARP_EDGES -> {
                val pad = size * 0.04f
                clipPath.addRoundRect(
                    RectF(pad, pad, size - pad, size - pad),
                    10f,
                    10f,
                    Path.Direction.CW
                )
            }

            else -> {
                val pad = size * 0.04f
                val corner = size * 0.14f
                clipPath.addRoundRect(
                    RectF(pad, pad, size - pad, size - pad),
                    corner,
                    corner,
                    Path.Direction.CW
                )
            }
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (source != null && !source.isRecycled) {
            val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = size.toFloat() / min(source.width, source.height).toFloat()
            val matrix = Matrix().apply {
                setScale(scale, scale)
                postTranslate(
                    (size - source.width * scale) / 2f,
                    (size - source.height * scale) / 2f
                )
            }
            shader.setLocalMatrix(matrix)
            paint.shader = shader
            canvas.drawPath(clipPath, paint)
        } else {
            paint.shader = LinearGradient(
                0f,
                0f,
                size.toFloat(),
                size.toFloat(),
                colors.surfaceSecondary,
                colors.accentColor,
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(clipPath, paint)
        }

        // Vinyl grooves & center spindle when Turntable or Round Vinyl
        if (useVinylStyle) {
            val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = Color.argb(55, 255, 255, 255)
            }
            canvas.drawCircle(cx, cy, radius * 0.82f, groovePaint)
            canvas.drawCircle(cx, cy, radius * 0.64f, groovePaint)

            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = colors.accentColor
            }
            canvas.drawCircle(cx, cy, radius * 0.24f, labelPaint)

            val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = colors.surfacePrimary
            }
            canvas.drawCircle(cx, cy, radius * 0.09f, holePaint)
        }

        // Subtle accent outline
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
            color = ColorUtils.setAlphaComponent(colors.accentColor, 170)
        }
        canvas.drawPath(clipPath, borderPaint)
        return out
    }

    private fun renderMorphingPlayPauseBitmap(
        size: Int,
        isPlaying: Boolean,
        shapeStyle: WidgetShapeStyle,
        colors: WidgetPaletteColors
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f
        val radius = size * 0.44f

        val bgPath = Path()
        if (isPlaying && shapeStyle != WidgetShapeStyle.SHARP_EDGES) {
            // Morphs into a 9-sided expressive scallop cookie when playing
            val lobes = 9
            val steps = 140
            for (i in 0..steps) {
                val angle = (i.toFloat() / steps) * (2.0 * PI)
                val wave = 1.0 + 0.075 * cos(lobes * angle)
                val r = (radius * wave).toFloat()
                val x = cx + r * cos(angle).toFloat()
                val y = cy + r * sin(angle).toFloat()
                if (i == 0) bgPath.moveTo(x, y) else bgPath.lineTo(x, y)
            }
            bgPath.close()
        } else {
            val pad = size * 0.07f
            val corner = when (shapeStyle) {
                WidgetShapeStyle.ROUND_VINYL -> size / 2f
                WidgetShapeStyle.EXPRESSIVE_SQUIRCLE -> size * 0.30f
                WidgetShapeStyle.SHARP_EDGES -> 16f
            }
            bgPath.addRoundRect(
                RectF(pad, pad, size - pad, size - pad),
                corner,
                corner,
                Path.Direction.CW
            )
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = colors.accentColor
        }
        canvas.drawPath(bgPath, bgPaint)

        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = colors.onAccentColor
        }

        if (isPlaying) {
            val barW = size * 0.095f
            val barH = size * 0.34f
            val gap = size * 0.065f
            val top = cy - barH / 2f
            val bottom = cy + barH / 2f
            canvas.drawRoundRect(
                RectF(cx - gap - barW, top, cx - gap, bottom),
                barW / 2f,
                barW / 2f,
                iconPaint
            )
            canvas.drawRoundRect(
                RectF(cx + gap, top, cx + gap + barW, bottom),
                barW / 2f,
                barW / 2f,
                iconPaint
            )
        } else {
            val tri = Path()
            val halfH = size * 0.19f
            val left = cx - size * 0.12f
            val right = cx + size * 0.19f
            tri.moveTo(left, cy - halfH)
            tri.lineTo(right, cy)
            tri.lineTo(left, cy + halfH)
            tri.close()
            canvas.drawPath(tri, iconPaint)
        }

        return bmp
    }

    enum class IconType {
        PREVIOUS, NEXT, LIKE, SHUFFLE, SEEK_BACK_15, SEEK_FWD_15
    }

    private fun renderActionIconBitmap(
        size: Int,
        type: IconType,
        isActive: Boolean,
        colors: WidgetPaletteColors,
        withBadgeBg: Boolean = false
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f

        if (withBadgeBg) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (isActive) {
                    ColorUtils.setAlphaComponent(colors.accentColor, 65)
                } else {
                    ColorUtils.setAlphaComponent(colors.surfaceSecondary, 185)
                }
            }
            canvas.drawCircle(cx, cy, size * 0.44f, bgPaint)
        }

        val tint = if (isActive) colors.accentColor else colors.textPrimary
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            strokeWidth = size * 0.075f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        when (type) {
            IconType.PREVIOUS -> {
                paint.style = Paint.Style.FILL
                val barLeft = cx - size * 0.20f
                val barRight = barLeft + size * 0.06f
                canvas.drawRoundRect(
                    RectF(barLeft, cy - size * 0.17f, barRight, cy + size * 0.17f),
                    4f,
                    4f,
                    paint
                )
                val tri = Path().apply {
                    moveTo(cx + size * 0.18f, cy - size * 0.17f)
                    lineTo(barRight + size * 0.02f, cy)
                    lineTo(cx + size * 0.18f, cy + size * 0.17f)
                    close()
                }
                canvas.drawPath(tri, paint)
            }

            IconType.NEXT -> {
                paint.style = Paint.Style.FILL
                val barRight = cx + size * 0.20f
                val barLeft = barRight - size * 0.06f
                canvas.drawRoundRect(
                    RectF(barLeft, cy - size * 0.17f, barRight, cy + size * 0.17f),
                    4f,
                    4f,
                    paint
                )
                val tri = Path().apply {
                    moveTo(cx - size * 0.18f, cy - size * 0.17f)
                    lineTo(barLeft - size * 0.02f, cy)
                    lineTo(cx - size * 0.18f, cy + size * 0.17f)
                    close()
                }
                canvas.drawPath(tri, paint)
            }

            IconType.LIKE -> {
                paint.style = if (isActive) Paint.Style.FILL else Paint.Style.STROKE
                paint.strokeWidth = size * 0.065f
                val s = size * 0.22f
                val path = Path().apply {
                    moveTo(cx, cy + s * 0.95f)
                    cubicTo(cx - s * 1.35f, cy + s * 0.2f, cx - s * 1.15f, cy - s * 0.95f, cx, cy - s * 0.35f)
                    cubicTo(cx + s * 1.15f, cy - s * 0.95f, cx + s * 1.35f, cy + s * 0.2f, cx, cy + s * 0.95f)
                    close()
                }
                canvas.drawPath(path, paint)
            }

            IconType.SHUFFLE -> {
                paint.style = Paint.Style.STROKE
                val left = cx - size * 0.18f
                val right = cx + size * 0.18f
                val top = cy - size * 0.12f
                val bottom = cy + size * 0.12f
                canvas.drawLine(left, top, right, bottom, paint)
                canvas.drawLine(left, bottom, right, top, paint)
                if (isActive) {
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(cx, cy + size * 0.24f, size * 0.045f, paint)
                }
            }

            IconType.SEEK_BACK_15, IconType.SEEK_FWD_15 -> {
                paint.style = Paint.Style.FILL
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = size * 0.27f
                paint.isFakeBoldText = true
                val label = if (type == IconType.SEEK_BACK_15) "-15" else "+15"
                val yPos = cy - (paint.descent() + paint.ascent()) / 2f
                canvas.drawText(label, cx, yPos, paint)
            }
        }
        return bmp
    }

    private fun renderWavyProgressBitmap(
        width: Int,
        height: Int,
        progress: Float,
        isPlaying: Boolean,
        colors: WidgetPaletteColors
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cy = height / 2f
        val pad = 8f
        val usableW = (width - pad * 2f).coerceAtLeast(1f)
        val activeX = pad + usableW * progress.coerceIn(0f, 1f)

        // Inactive track
        val inactivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            color = ColorUtils.setAlphaComponent(colors.textSecondary, 75)
        }
        canvas.drawLine(activeX, cy, width - pad, cy, inactivePaint)

        // Active wavy track
        val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
            color = colors.accentColor
        }
        val wavePath = Path()
        val amp = if (isPlaying) height * 0.25f else 1.5f
        val wavelength = 34f
        var x = pad
        wavePath.moveTo(x, cy)
        while (x <= activeX) {
            val y = cy + amp * sin(((x - pad) / wavelength) * 2.0 * PI).toFloat()
            wavePath.lineTo(x, y)
            x += 3f
        }
        canvas.drawPath(wavePath, activePaint)

        // Expressive thumb
        val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = colors.accentColor
        }
        canvas.drawRoundRect(
            RectF(activeX - 5f, cy - height * 0.36f, activeX + 5f, cy + height * 0.36f),
            5f,
            5f,
            thumbPaint
        )
        return bmp
    }
}
