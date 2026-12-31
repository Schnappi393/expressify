package com.spotify.expressive.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.spotify.expressive.data.history.WeeklyRecapSummary
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.sin

/**
 * Rendert hochauflösende (1080×1440 PNG) Material 3 Expressive Share-Cards mit
 * dynamischer Farbpalette aus dem Cover-Art und teilt sie via `FileProvider` + `ACTION_SEND`.
 */
object ShareCardGenerator {

    private const val CARD_WIDTH = 1080
    private const val CARD_HEIGHT = 1440
    private const val MAX_CACHED_CARDS = 6

    suspend fun shareTrackCard(
        context: Context,
        title: String,
        artist: String,
        album: String,
        coverUrl: String?,
        spotifyUrl: String?,
        onResult: (Result<Unit>) -> Unit,
    ) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val cover = loadCoverBitmap(context, coverUrl)
                val (primaryColor, darkColor) = extractColors(cover)
                val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)

                drawCardBackdrop(canvas, primaryColor, darkColor)

                // Badge oben
                drawBadge(canvas, currentAppStrings.playerTexts.badgeOnSpotify, 84f, 92f, primaryColor)

                // Großes abgerundetes Cover
                val coverRect = RectF(165f, 200f, 915f, 950f)
                drawRoundedArtwork(canvas, cover, coverRect, 64f)

                // Titel & Künstler
                drawMultilineText(
                    canvas = canvas,
                    text = title.ifBlank { currentAppStrings.playerTexts.unknownTitle },
                    x = 88f,
                    y = 1015f,
                    maxWidth = 904,
                    textSize = 64f,
                    color = Color.WHITE,
                    bold = true,
                    maxLines = 2,
                )
                drawMultilineText(
                    canvas = canvas,
                    text = buildString {
                        append(artist.ifBlank { currentAppStrings.playerTexts.artistFallback })
                        if (album.isNotBlank() && !album.equals(title, ignoreCase = true)) {
                            append(" • ")
                            append(album)
                        }
                    },
                    x = 88f,
                    y = 1175f,
                    maxWidth = 904,
                    textSize = 36f,
                    color = Color.argb(215, 255, 255, 255),
                    bold = false,
                    maxLines = 1,
                )

                drawCardFooter(canvas, primaryColor, spotifyUrl ?: "open.spotify.com")
                bitmap
            }
        }
        shareOrReport(
            context = context,
            bitmapResult = result,
            filePrefix = "track_card",
            shareText = spotifyUrl?.takeIf { it.isNotBlank() } ?: "$title – $artist",
            onResult = onResult,
        )
    }

    suspend fun sharePlaylistCard(
        context: Context,
        name: String,
        description: String,
        ownerName: String?,
        trackCount: Int,
        durationText: String,
        coverUrl: String?,
        spotifyUrl: String?,
        onResult: (Result<Unit>) -> Unit,
    ) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val cover = loadCoverBitmap(context, coverUrl)
                val (primaryColor, darkColor) = extractColors(cover)
                val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)

                drawCardBackdrop(canvas, primaryColor, darkColor)
                drawBadge(canvas, "PLAYLIST", 84f, 92f, primaryColor)

                val coverRect = RectF(195f, 200f, 885f, 890f)
                drawRoundedArtwork(canvas, cover, coverRect, 60f)

                drawMultilineText(
                    canvas = canvas,
                    text = name.ifBlank { "Playlist" },
                    x = 88f,
                    y = 955f,
                    maxWidth = 904,
                    textSize = 62f,
                    color = Color.WHITE,
                    bold = true,
                    maxLines = 2,
                )
                val meta = buildString {
                    if (!ownerName.isNullOrBlank()) {
                        append(currentAppStrings.playerTexts.byOwner.fill("name" to ownerName))
                        append(" • ")
                    }
                    append(currentAppStrings.playerTexts.songCount(trackCount))
                    if (durationText.isNotBlank()) {
                        append(" • $durationText")
                    }
                }
                drawMultilineText(
                    canvas = canvas,
                    text = meta,
                    x = 88f,
                    y = 1110f,
                    maxWidth = 904,
                    textSize = 34f,
                    color = primaryColor,
                    bold = true,
                    maxLines = 1,
                )
                if (description.isNotBlank()) {
                    drawMultilineText(
                        canvas = canvas,
                        text = description,
                        x = 88f,
                        y = 1170f,
                        maxWidth = 904,
                        textSize = 30f,
                        color = Color.argb(200, 255, 255, 255),
                        bold = false,
                        maxLines = 2,
                    )
                }

                drawCardFooter(canvas, primaryColor, spotifyUrl ?: "open.spotify.com")
                bitmap
            }
        }
        shareOrReport(
            context = context,
            bitmapResult = result,
            filePrefix = "playlist_card",
            shareText = spotifyUrl?.takeIf { it.isNotBlank() } ?: name,
            onResult = onResult,
        )
    }

    suspend fun shareLyricsQuoteCard(
        context: Context,
        quoteLines: List<String>,
        trackTitle: String,
        artist: String,
        coverUrl: String?,
        spotifyUrl: String?,
        onResult: (Result<Unit>) -> Unit,
    ) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val cover = loadCoverBitmap(context, coverUrl)
                val (primaryColor, darkColor) = extractColors(cover)
                val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)

                drawCardBackdrop(canvas, primaryColor, darkColor)

                // Mini-Header mit Cover + Song
                val thumbRect = RectF(88f, 92f, 208f, 212f)
                drawRoundedArtwork(canvas, cover, thumbRect, 24f)
                drawMultilineText(
                    canvas = canvas,
                    text = trackTitle,
                    x = 240f,
                    y = 104f,
                    maxWidth = 752,
                    textSize = 40f,
                    color = Color.WHITE,
                    bold = true,
                    maxLines = 1,
                )
                drawMultilineText(
                    canvas = canvas,
                    text = artist,
                    x = 240f,
                    y = 160f,
                    maxWidth = 752,
                    textSize = 30f,
                    color = Color.argb(210, 255, 255, 255),
                    bold = false,
                    maxLines = 1,
                )

                // Zitat-Zeichen
                val quoteMarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = primaryColor
                    textSize = 180f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    alpha = 180
                }
                canvas.drawText("„", 72f, 410f, quoteMarkPaint)

                val cleanQuote = quoteLines.filter { it.isNotBlank() }.joinToString("\n")
                val quoteFontSize = when {
                    cleanQuote.length > 170 -> 46f
                    cleanQuote.length > 110 -> 54f
                    else -> 64f
                }
                drawMultilineText(
                    canvas = canvas,
                    text = cleanQuote,
                    x = 92f,
                    y = 430f,
                    maxWidth = 896,
                    textSize = quoteFontSize,
                    color = Color.WHITE,
                    bold = true,
                    maxLines = 9,
                )

                drawCardFooter(canvas, primaryColor, spotifyUrl ?: "open.spotify.com")
                bitmap
            }
        }
        shareOrReport(
            context = context,
            bitmapResult = result,
            filePrefix = "lyrics_quote",
            shareText = "${quoteLines.joinToString(" / ")} — $trackTitle ($artist)",
            onResult = onResult,
        )
    }

    suspend fun shareWeeklyRecapCard(
        context: Context,
        recap: WeeklyRecapSummary,
        topTrackCoverUrl: String?,
        onResult: (Result<Unit>) -> Unit,
    ) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val cover = loadCoverBitmap(context, topTrackCoverUrl)
                val (primaryColor, darkColor) = extractColors(cover)
                val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)

                drawCardBackdrop(canvas, primaryColor, darkColor)
                drawBadge(canvas, currentAppStrings.playerTexts.badgeWeeklyRecap, 84f, 92f, primaryColor)

                val durText = formatTotalDurationGerman(recap.totalMinutesThisWeek * 60_000L).ifEmpty { currentAppStrings.playerTexts.durationZero }
                drawMultilineText(
                    canvas = canvas,
                    text = durText,
                    x = 88f,
                    y = 200f,
                    maxWidth = 904,
                    textSize = 94f,
                    color = Color.WHITE,
                    bold = true,
                    maxLines = 1,
                )
                drawMultilineText(
                    canvas = canvas,
                    text = listOf(
                        currentAppStrings.playerTexts.songCount(recap.totalTracksThisWeek),
                        currentAppStrings.playerTexts.streakDays(recap.currentStreakDays),
                        currentAppStrings.playerTexts.peakAt.fill("hour" to recap.peakHourLabel),
                    ).joinToString(" • "),
                    x = 88f,
                    y = 328f,
                    maxWidth = 904,
                    textSize = 32f,
                    color = primaryColor,
                    bold = true,
                    maxLines = 2,
                )

                // Balkenchart der letzten 7 Tage
                val chartRect = RectF(88f, 450f, 992f, 820f)
                val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(46, 255, 255, 255)
                }
                canvas.drawRoundRect(chartRect, 40f, 40f, cardBg)

                val maxMin = recap.dailyStats.maxOfOrNull { it.minutes }?.coerceAtLeast(1) ?: 1
                val barWidth = 76f
                val gap = (chartRect.width() - 96f - barWidth * 7f) / 6f
                val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(220, 255, 255, 255)
                    textSize = 28f
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }

                recap.dailyStats.forEachIndexed { idx, stat ->
                    val left = chartRect.left + 48f + idx * (barWidth + gap)
                    val frac = (stat.minutes.toFloat() / maxMin.toFloat()).coerceIn(0f, 1f)
                    val barH = (frac * 220f).coerceAtLeast(16f)
                    val barTop = chartRect.bottom - 76f - barH
                    val isToday = idx == recap.dailyStats.lastIndex
                    barPaint.color = if (isToday) primaryColor else Color.argb(150, 255, 255, 255)
                    canvas.drawRoundRect(
                        RectF(left, barTop, left + barWidth, chartRect.bottom - 76f),
                        22f,
                        22f,
                        barPaint,
                    )
                    canvas.drawText(stat.dayLabel, left + barWidth / 2f, chartRect.bottom - 28f, labelPaint)
                }

                // Top-Track Kachel
                if (!recap.topTrackTitle.isNullOrBlank()) {
                    val topRect = RectF(88f, 880f, 992f, 1140f)
                    canvas.drawRoundRect(topRect, 40f, 40f, cardBg)
                    drawRoundedArtwork(
                        canvas = canvas,
                        bitmap = cover,
                        rect = RectF(topRect.left + 32f, topRect.top + 32f, topRect.left + 228f, topRect.top + 228f),
                        radius = 30f,
                    )
                    drawMultilineText(
                        canvas = canvas,
                        text = currentAppStrings.playerTexts.topSongOfWeek,
                        x = topRect.left + 260f,
                        y = topRect.top + 48f,
                        maxWidth = 600,
                        textSize = 24f,
                        color = primaryColor,
                        bold = true,
                        maxLines = 1,
                    )
                    drawMultilineText(
                        canvas = canvas,
                        text = recap.topTrackTitle,
                        x = topRect.left + 260f,
                        y = topRect.top + 96f,
                        maxWidth = 600,
                        textSize = 44f,
                        color = Color.WHITE,
                        bold = true,
                        maxLines = 1,
                    )
                    drawMultilineText(
                        canvas = canvas,
                        text = recap.topTrackArtist.orEmpty(),
                        x = topRect.left + 260f,
                        y = topRect.top + 162f,
                        maxWidth = 600,
                        textSize = 32f,
                        color = Color.argb(210, 255, 255, 255),
                        bold = false,
                        maxLines = 1,
                    )
                }

                drawCardFooter(canvas, primaryColor, currentAppStrings.playerTexts.myWrapped)
                bitmap
            }
        }
        shareOrReport(
            context = context,
            bitmapResult = result,
            filePrefix = "weekly_recap",
            shareText = currentAppStrings.playerTexts.recapShareText,
            onResult = onResult,
        )
    }

    private fun drawCardBackdrop(canvas: Canvas, primary: Int, dark: Int) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                CARD_WIDTH.toFloat(),
                CARD_HEIGHT.toFloat(),
                intArrayOf(primary, dark, Color.rgb(12, 13, 16)),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, CARD_WIDTH.toFloat(), CARD_HEIGHT.toFloat(), bgPaint)

        // Subtile abgerundete Glanzfläche
        val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(95, 0, 0, 0)
        }
        canvas.drawRoundRect(
            RectF(36f, 36f, CARD_WIDTH - 36f, CARD_HEIGHT - 36f),
            56f,
            56f,
            scrimPaint,
        )
    }

    private fun drawBadge(canvas: Canvas, text: String, x: Float, y: Float, accent: Int) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val tw = textPaint.measureText(text)
        val rect = RectF(x, y, x + tw + 48f, y + 58f)
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(72, Color.red(accent), Color.green(accent), Color.blue(accent))
        }
        canvas.drawRoundRect(rect, 29f, 29f, pillPaint)
        canvas.drawText(text, x + 24f, y + 39f, textPaint)
    }

    private fun drawRoundedArtwork(canvas: Canvas, bitmap: Bitmap?, rect: RectF, radius: Float) {
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 0, 0, 0)
        }
        canvas.drawRoundRect(
            RectF(rect.left + 8f, rect.top + 18f, rect.right + 8f, rect.bottom + 18f),
            radius,
            radius,
            shadowPaint,
        )

        if (bitmap != null) {
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                rect.width().toInt().coerceAtLeast(1),
                rect.height().toInt().coerceAtLeast(1),
                true,
            )
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            canvas.save()
            canvas.translate(rect.left, rect.top)
            canvas.drawRoundRect(RectF(0f, 0f, rect.width(), rect.height()), radius, radius, paint)
            canvas.restore()
            if (scaled != bitmap) {
                scaled.recycle()
            }
        } else {
            val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(36, 38, 46)
            }
            canvas.drawRoundRect(rect, radius, radius, fallbackPaint)
        }
    }

    private fun drawMultilineText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        maxWidth: Int,
        textSize: Float,
        color: Int,
        bold: Boolean,
        maxLines: Int,
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = textSize
            this.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, maxWidth.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawCardFooter(canvas: Canvas, accent: Int, linkHint: String) {
        val y = 1320f
        // Dekorative Wellenform-Balken
        val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
        }
        for (i in 0 until 22) {
            val amp = 14f + 22f * kotlin.math.abs(sin(i * 0.65)).toFloat()
            val left = 88f + i * 14f
            canvas.drawRoundRect(
                RectF(left, y - amp / 2f, left + 7f, y + amp / 2f),
                4f,
                4f,
                wavePaint,
            )
        }

        val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 255, 255, 255)
            textSize = 26f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val shortHint = linkHint.removePrefix("https://").removePrefix("http://").take(40)
        canvas.drawText(shortHint, 992f, y + 9f, hintPaint)
    }

    private suspend fun loadCoverBitmap(context: Context, coverUrl: String?): Bitmap? {
        if (coverUrl.isNullOrBlank()) return null
        return runCatching {
            val loader = SingletonImageLoader.get(context)
            val request = ImageRequest.Builder(context)
                .data(coverUrl)
                .size(640)
                .allowHardware(false)
                .build()
            val res = loader.execute(request)
            (res as? SuccessResult)?.image?.toBitmap()
        }.getOrNull()
    }

    private fun extractColors(bitmap: Bitmap?): Pair<Int, Int> {
        val defaultPrimary = Color.rgb(30, 215, 96)
        val defaultDark = Color.rgb(18, 42, 30)
        if (bitmap == null) return defaultPrimary to defaultDark
        val palette = runCatching { Palette.from(bitmap).generate() }.getOrNull() ?: return defaultPrimary to defaultDark
        val vibrant = palette.getVibrantColor(palette.getDominantColor(defaultPrimary))
        val darkMuted = palette.getDarkMutedColor(palette.getDarkVibrantColor(defaultDark))
        return vibrant to darkMuted
    }

    private suspend fun shareOrReport(
        context: Context,
        bitmapResult: Result<Bitmap>,
        filePrefix: String,
        shareText: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        val shareOutcome = withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = bitmapResult.getOrThrow()
                val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
                // Alte Karten aufräumen
                dir.listFiles()
                    ?.sortedByDescending { it.lastModified() }
                    ?.drop(MAX_CACHED_CARDS)
                    ?.forEach { it.delete() }

                val outFile = File(dir, "${filePrefix}_${System.currentTimeMillis()}.png")
                FileOutputStream(outFile).use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)
                }
                bitmap.recycle()

                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile,
                )
                withContext(Dispatchers.Main) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TEXT, shareText)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(shareIntent, currentAppStrings.playerTexts.shareCardChooser).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                }
                Unit
            }
        }
        onResult(shareOutcome)
    }
}
