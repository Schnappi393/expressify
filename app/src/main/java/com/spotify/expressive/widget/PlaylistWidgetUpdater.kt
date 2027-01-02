package com.spotify.expressive.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.util.SizeF
import androidx.core.os.BundleCompat
import com.spotify.expressive.data.cover.loadPlaylistCover
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.ceil

/** Direkt nach dem Start und beim Nachladen ändert sich die Liste mehrmals kurz hintereinander. */
private const val SETTLE_MS = 300L

/** Mit zehn Covern bleibt das weit unter dem, was Android einem Widget an Bildern erlaubt. */
private const val MAX_COVER_PX = 320

/** Mehr Größen nimmt ein Widget nicht an. */
private const val MAX_SIZES = 16

/** Falls der Startbildschirm keine Größe nennt: ungefähr 4x2. */
private val DEFAULT_SIZE = SizeF(276f, 180f)

/**
 * Zeichnet die Widgets mit Lieblings-Playlists, einmal nach dem Start der App und danach nur, wenn sich etwas ändert,
 * das darauf zu sehen ist. Nutzt nur, was die App schon weiß, und fragt selbst nichts bei Spotify ab.
 */
class PlaylistWidgetUpdater(
    private val context: Context,
    contents: Flow<PlaylistWidgetContent>,
    languages: Flow<AppLanguage>,
    scope: CoroutineScope,
    private val loadCover: suspend (imageUrl: String?, sizePx: Int) -> Bitmap? = { url, size -> loadPlaylistCover(context, url, size) },
) {
    private data class Picture(val content: PlaylistWidgetContent, val language: AppLanguage, val sizes: List<SizeF>)

    private val manager: AppWidgetManager? = AppWidgetManager.getInstance(context)
    private val drawLock = Mutex()

    private val shown: StateFlow<Pair<PlaylistWidgetContent, AppLanguage>?> =
        combine(contents, languages) { content, language -> content to language }
            .stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch {
            shown.filterNotNull().collectLatest {
                update(manager?.getAppWidgetIds(ComponentName(context, PlaylistWidgetProvider::class.java)) ?: IntArray(0))
            }
        }
    }

    /** Kehrt zurück, wenn die Widgets [ids] den neuesten Stand zeigen. */
    suspend fun update(ids: IntArray) {
        if (ids.isEmpty()) return
        delay(SETTLE_MS)
        ids.forEach { draw(it) }
    }

    private suspend fun draw(id: Int) {
        do {
            val picture = pictureOf(id)
            val covers = loadCovers(picture)
            // Während die Cover luden, kann sich jemand abgemeldet haben. Dann darf das alte Bild nicht mehr erscheinen
            val isCurrent = drawLock.withLock {
                (picture == pictureOf(id)).also { if (it) show(id, picture, covers) }
            }
        } while (!isCurrent)
    }

    private suspend fun pictureOf(id: Int): Picture {
        val (content, language) = shown.filterNotNull().first()
        return Picture(content, language, widgetSizes(manager?.getAppWidgetOptions(id) ?: Bundle.EMPTY))
    }

    private fun show(id: Int, picture: Picture, covers: Map<String, Bitmap>) {
        runCatching { manager?.updateAppWidget(id, playlistWidgetViews(context, picture.content, picture.sizes, covers)) }
            .onFailure { error ->
                DiagnosticsLogger.logError(LogCategory.SYSTEM, "Widget mit Playlists: $error")
                // Lieber ohne Cover als mit einem alten Stand
                runCatching { manager?.updateAppWidget(id, playlistWidgetViews(context, picture.content, picture.sizes, emptyMap())) }
            }
    }

    private suspend fun loadCovers(picture: Picture): Map<String, Bitmap> {
        val tiles = (picture.content as? PlaylistWidgetContent.Playlists)?.tiles ?: return emptyMap()
        val grids = picture.sizes.map { playlistWidgetGrid(context, it, tiles.size) }
        val sizePx = ceil(grids.maxOf { it.coverDp } * context.resources.displayMetrics.density).toInt().coerceAtMost(MAX_COVER_PX)
        return coroutineScope {
            tiles.take(grids.maxOf { it.tileCount })
                .map { tile -> async { loadCover(tile.imageUrl, sizePx)?.let { tile.id to it } } }
                .awaitAll()
                .filterNotNull()
                .toMap()
        }
    }
}

/** Größen, in denen der Startbildschirm das Widget zeigt. Ältere nennen nur die Spanne zwischen hochkant und quer. */
internal fun widgetSizes(options: Bundle): List<SizeF> {
    fun dp(key: String) = options.getInt(key).toFloat()
    val exact = BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java).orEmpty()
    val range = listOf(
        SizeF(dp(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), dp(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)),
        SizeF(dp(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH), dp(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)),
    )
    return listOf(exact, range)
        .map { sizes -> sizes.filter { it.width > 0 && it.height > 0 }.distinct().take(MAX_SIZES) }
        .firstOrNull { it.isNotEmpty() }
        ?: listOf(DEFAULT_SIZE)
}
