package com.spotify.expressive.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.spotify.expressive.MainActivity
import com.spotify.expressive.R
import com.spotify.expressive.system.playlistLaunchIntent
import com.spotify.expressive.ui.i18n.HomeScreenStrings
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.homeScreenTexts
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Zeile mit dem Namen: 12 sp Schrift und der Abstand zum Cover. */
private const val NAME_DP = 20

/** Darunter bleibt beim Hinweis nur Platz für den Text. */
private const val MIN_HEIGHT_FOR_HINT_ICON_DP = 110

/** Baut das Widget für jede Größe, die der Startbildschirm braucht, zum Beispiel hochkant und quer. */
internal fun playlistWidgetViews(
    context: Context,
    content: PlaylistWidgetContent,
    sizes: List<SizeF>,
    covers: Map<String, Bitmap>,
): RemoteViews {
    val views = sizes.associateWith { viewsFor(context, content, it, covers) }
    return views.values.singleOrNull() ?: RemoteViews(views)
}

internal fun playlistWidgetGrid(context: Context, size: SizeF, playlistCount: Int): PlaylistWidgetGrid = playlistWidgetGrid(
    widthDp = size.width.toInt(),
    heightDp = size.height.toInt(),
    playlistCount = playlistCount,
    nameDp = ceil(NAME_DP * context.resources.configuration.fontScale).toInt(),
)

private fun viewsFor(
    context: Context,
    content: PlaylistWidgetContent,
    size: SizeF,
    covers: Map<String, Bitmap>,
): RemoteViews {
    val texts = currentAppStrings.homeScreenTexts
    val root = RemoteViews(context.packageName, R.layout.widget_playlists)
    val hint = when (content) {
        PlaylistWidgetContent.LoggedOut -> texts.widgetLoggedOut
        PlaylistWidgetContent.Empty -> texts.widgetEmpty
        is PlaylistWidgetContent.Playlists -> null
    }
    // Der Startbildschirm wendet eine neue Ansicht auf die alte an, die Zeilen von vorher lägen sonst noch darin
    root.removeAllViews(R.id.widget_playlists_grid)
    if (content is PlaylistWidgetContent.Playlists) root.addTiles(context, content.tiles, size, covers, texts)
    root.setViewVisibility(R.id.widget_playlists_grid, if (hint == null) View.VISIBLE else View.GONE)
    root.setViewVisibility(R.id.widget_playlists_hint, if (hint == null) View.GONE else View.VISIBLE)
    root.setViewVisibility(
        R.id.widget_playlists_hint_icon,
        if (size.height >= MIN_HEIGHT_FOR_HINT_ICON_DP) View.VISIBLE else View.GONE,
    )
    root.setTextViewText(R.id.widget_playlists_hint_text, hint.orEmpty())
    root.setContentDescription(android.R.id.background, hint ?: context.getString(R.string.app_name))
    val openApp = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    root.setOnClickPendingIntent(android.R.id.background, openApp.asPendingActivity(context))
    return root
}

private fun RemoteViews.addTiles(
    context: Context,
    tiles: List<PlaylistTile>,
    size: SizeF,
    covers: Map<String, Bitmap>,
    texts: HomeScreenStrings,
) {
    val grid = playlistWidgetGrid(context, size, tiles.size)
    val padding = (grid.paddingDp * context.resources.displayMetrics.density).roundToInt()
    setViewPadding(R.id.widget_playlists_grid, padding, padding, padding, padding)
    repeat(grid.rows) { rowIndex ->
        val row = RemoteViews(context.packageName, R.layout.widget_playlists_row)
        row.removeAllViews(R.id.widget_playlists_row)
        repeat(grid.columns) { columnIndex ->
            val tile = tiles.getOrNull(rowIndex * grid.columns + columnIndex)
            row.addView(
                R.id.widget_playlists_row,
                if (tile == null) {
                    RemoteViews(context.packageName, R.layout.widget_playlists_space)
                } else {
                    tileViews(context, tile, grid, covers[tile.id], texts)
                },
            )
        }
        addView(R.id.widget_playlists_grid, row)
    }
}

private fun tileViews(
    context: Context,
    tile: PlaylistTile,
    grid: PlaylistWidgetGrid,
    cover: Bitmap?,
    texts: HomeScreenStrings,
): RemoteViews = RemoteViews(context.packageName, R.layout.widget_playlists_tile).apply {
    setViewLayoutWidth(R.id.widget_playlist_cover, grid.coverDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
    setViewLayoutHeight(R.id.widget_playlist_cover, grid.coverDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
    // Ohne Bild bleibt das Symbol aus dem Layout stehen
    if (cover != null) setImageViewBitmap(R.id.widget_playlist_cover, cover)
    setTextViewText(R.id.widget_playlist_name, tile.name)
    setViewVisibility(R.id.widget_playlist_name, if (grid.showsNames) View.VISIBLE else View.GONE)
    setContentDescription(R.id.widget_playlist_tile, texts.playName.fill("name" to tile.name))
    setOnClickPendingIntent(
        R.id.widget_playlist_tile,
        playlistLaunchIntent(context, tile.id, play = true).asPendingActivity(context),
    )
}

private fun Intent.asPendingActivity(context: Context): PendingIntent =
    PendingIntent.getActivity(context, 0, this, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
