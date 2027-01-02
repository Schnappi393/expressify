package com.spotify.expressive.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import com.spotify.expressive.R
import com.spotify.expressive.data.cover.loadPlaylistCover
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/** Playlist, für die es ein Symbol auf dem Startbildschirm geben soll. */
data class PlaylistShortcutTarget(val playlistId: String, val name: String, val coverUrl: String?)

/** Symbol einer Playlist auf dem Startbildschirm; ein Tipp spielt sie ab oder öffnet sie nur. */
data class PlaylistShortcut(val playlistId: String, val label: String, val playsOnTap: Boolean)

/**
 * @property bitmap ganze Fläche für das System
 * @property preview so zugeschnitten, wie dieses Gerät App-Symbole zeigt
 */
class PlaylistIcon(val bitmap: Bitmap, val preview: Bitmap)

interface PlaylistShortcuts {
    /** `false`, wenn der Startbildschirm keine Symbole aus Apps annimmt. */
    suspend fun isSupported(): Boolean

    /** Das schon angelegte Symbol dieser Playlist. */
    suspend fun find(playlistId: String): PlaylistShortcut?

    /** Zeichnet das Symbol aus dem Cover, ohne Cover ein schlichtes eigenes. */
    suspend fun icon(coverUrl: String?): PlaylistIcon

    /** Ändert ein schon angelegtes Symbol an Ort und Stelle; `false`, wenn das nicht ging. */
    suspend fun update(shortcut: PlaylistShortcut, icon: PlaylistIcon): Boolean

    /** Lässt den Startbildschirm nach einem neuen Symbol fragen; `false`, wenn er das ablehnt. */
    suspend fun request(shortcut: PlaylistShortcut, icon: PlaylistIcon): Boolean
}

class AndroidPlaylistShortcuts(context: Context) : PlaylistShortcuts {
    private val context = context.applicationContext

    override suspend fun isSupported(): Boolean =
        attempt(false) { ShortcutManagerCompat.isRequestPinShortcutSupported(context) }

    override suspend fun find(playlistId: String): PlaylistShortcut? = attempt(null) {
        ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
            .firstOrNull { it.id == shortcutId(playlistId) }
            ?.let { PlaylistShortcut(playlistId, it.shortLabel.toString(), it.intent.playsPlaylist) }
    }

    override suspend fun icon(coverUrl: String?): PlaylistIcon {
        val size = (ICON_DP * context.resources.displayMetrics.density).roundToInt()
        val cover = loadPlaylistCover(context, coverUrl, size)
        return withContext(Dispatchers.Default) {
            val bitmap = drawPlaylistIcon(context, size, cover)
            val visible = (size * VISIBLE_SHARE).roundToInt()
            PlaylistIcon(
                bitmap = bitmap,
                preview = AdaptiveIconDrawable(BitmapDrawable(context.resources, bitmap), null).toBitmap(visible, visible),
            )
        }
    }

    override suspend fun update(shortcut: PlaylistShortcut, icon: PlaylistIcon): Boolean =
        attempt(false) { ShortcutManagerCompat.updateShortcuts(context, listOf(infoOf(shortcut, icon))) }

    override suspend fun request(shortcut: PlaylistShortcut, icon: PlaylistIcon): Boolean = attempt(false) {
        val info = infoOf(shortcut, icon)
        // Gibt es das Symbol schon, böte der Dialog sonst seinen alten Stand an
        ShortcutManagerCompat.updateShortcuts(context, listOf(info))
        ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }

    private fun infoOf(shortcut: PlaylistShortcut, icon: PlaylistIcon): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, shortcutId(shortcut.playlistId))
            .setShortLabel(shortcut.label)
            .setLongLabel(shortcut.label)
            .setIcon(IconCompat.createWithAdaptiveBitmap(icon.bitmap))
            .setIntent(playlistLaunchIntent(context, shortcut.playlistId, shortcut.playsOnTap))
            .build()

    /** Manches lehnt das System mit einer Ausnahme ab, zum Beispiel, wenn die App nicht mehr im Vordergrund ist. */
    private suspend fun <T> attempt(fallback: T, block: () -> T): T = withContext(Dispatchers.IO) {
        runCatching(block)
            .onFailure { DiagnosticsLogger.logError(LogCategory.SYSTEM, "Playlist-Symbol: $it") }
            .getOrDefault(fallback)
    }

    private fun shortcutId(playlistId: String) = "playlist_$playlistId"
}

/**
 * Startbildschirme zeigen von 108 dp nur die mittleren 72 und schneiden sie nach ihrer eigenen Form zu. Dort liegt das
 * ganze Cover. Der Rand darum ist höchstens beim Bewegen kurz zu sehen und zeigt eine größere, abgedunkelte Kopie.
 */
internal fun drawPlaylistIcon(context: Context, size: Int, cover: Bitmap?): Bitmap {
    val icon = createBitmap(size, size)
    val canvas = Canvas(icon)
    canvas.drawColor(ICON_BACKGROUND)
    if (cover == null) {
        val inset = (size * (1 - GLYPH_SHARE) / 2).roundToInt()
        ContextCompat.getDrawable(context, R.drawable.ic_shortcut_playlist)?.run {
            setBounds(inset, inset, size - inset, size - inset)
            draw(canvas)
        }
        return icon
    }
    val side = min(cover.width, cover.height)
    val left = (cover.width - side) / 2
    val top = (cover.height - side) / 2
    val middle = Rect(left, top, left + side, top + side)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    canvas.drawBitmap(cover, middle, RectF(0f, 0f, size.toFloat(), size.toFloat()), paint)
    canvas.drawColor(ICON_SHADE)
    val margin = size * ICON_MARGIN_SHARE
    canvas.drawBitmap(cover, middle, RectF(margin, margin, size - margin, size - margin), paint)
    return icon
}

private const val ICON_DP = 108
private const val VISIBLE_SHARE = 72f / ICON_DP

/** Einen Punkt weniger als der unsichtbare Rand, damit dort durch Runden keine Kante entsteht. */
private const val ICON_MARGIN_SHARE = 17f / ICON_DP
private const val GLYPH_SHARE = 42f / ICON_DP
private val ICON_BACKGROUND = Color.rgb(0x12, 0x15, 0x1B)
private val ICON_SHADE = Color.argb(0x73, 0, 0, 0)
