package com.spotify.expressive.widget

import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.repository.AuthState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNot
import kotlin.math.max
import kotlin.math.min

/** Eine Playlist im Widget. */
data class PlaylistTile(val id: String, val name: String, val imageUrl: String?)

/** Was das Widget mit Lieblings-Playlists zeigt. */
sealed interface PlaylistWidgetContent {
    data object LoggedOut : PlaylistWidgetContent
    data object Empty : PlaylistWidgetContent
    data class Playlists(val tiles: List<PlaylistTile>) : PlaylistWidgetContent
}

/** So viele passen in das größte Raster. */
const val MAX_PLAYLIST_TILES = 10

/** Erst die angehefteten Playlists in ihrer Reihenfolge, dann die übrigen in der von Spotify. */
fun playlistTiles(pinnedIds: List<String>, known: List<Playlist>): List<PlaylistTile> {
    val byId = known.associateBy { it.id }
    return (pinnedIds.mapNotNull { byId[it] } + known)
        .distinctBy { it.id }
        .take(MAX_PLAYLIST_TILES)
        .map { PlaylistTile(it.id, it.name, it.imageUrl) }
}

/** Meldet genau die Änderungen, die im Widget zu sehen sind. */
fun playlistWidgetContents(
    authState: Flow<AuthState>,
    pinnedIds: Flow<List<String>>,
    known: Flow<List<Playlist>>,
): Flow<PlaylistWidgetContent> =
    // Solange die Anmeldung noch gelesen wird, bleibt stehen, was das Widget schon zeigt
    combine(authState.filterNot { it == AuthState.Loading }, pinnedIds, known) { auth, pinned, playlists ->
        if (auth == AuthState.LoggedIn) {
            val tiles = playlistTiles(pinned, playlists)
            if (tiles.isEmpty()) PlaylistWidgetContent.Empty else PlaylistWidgetContent.Playlists(tiles)
        } else {
            PlaylistWidgetContent.LoggedOut
        }
    }.distinctUntilChanged()

/**
 * Aufteilung des Widgets.
 * @property coverDp Kantenlänge der Cover
 * @property paddingDp Rand um alle Kacheln
 */
data class PlaylistWidgetGrid(
    val columns: Int,
    val rows: Int,
    val coverDp: Int,
    val showsNames: Boolean,
    val paddingDp: Int,
) {
    val tileCount: Int get() = columns * rows
}

/** Rand innerhalb einer Kachel, wie in `widget_playlists_tile.xml`. */
private const val TILE_PADDING_DP = 4
private const val MIN_ROW_DP = 76
private const val MIN_COVER_DP = 54
private const val MIN_COVER_WITH_NAME_DP = 40

/** Schmaler als so viel von der möglichen Höhe sollen die Cover nicht werden, sonst stehen sie verloren in hohen Zeilen. */
private const val MIN_COVER_TO_HEIGHT = 0.6f

/**
 * Teilt die Fläche auf ein bis zwei Reihen und zwei bis fünf Spalten auf. Gibt es weniger Playlists als Plätze, werden
 * die Kacheln größer.
 * @param nameDp Höhe einer Zeile mit dem Namen bei der eingestellten Schriftgröße
 */
fun playlistWidgetGrid(widthDp: Int, heightDp: Int, playlistCount: Int, nameDp: Int): PlaylistWidgetGrid {
    // In kleinen Widgets zählt jeder Punkt, damit sich die Kacheln noch gut treffen lassen
    val padding = if (widthDp < 128 || heightDp < 96) 0 else 8
    val width = widthDp - 2 * padding
    val height = heightDp - 2 * padding

    fun coverWidth(columns: Int) = width / columns - 2 * TILE_PADDING_DP
    fun grid(columns: Int, rows: Int): PlaylistWidgetGrid {
        val tileHeight = height / rows - 2 * TILE_PADDING_DP
        val showsNames = tileHeight - nameDp >= MIN_COVER_WITH_NAME_DP
        val coverHeight = if (showsNames) tileHeight - nameDp else tileHeight
        return PlaylistWidgetGrid(columns, rows, min(coverWidth(columns), coverHeight).coerceAtLeast(1), showsNames, padding)
    }

    val rows = if (height / 2 >= MIN_ROW_DP) 2 else 1
    val minCoverWidth = max(MIN_COVER_DP, ((height / rows - 2 * TILE_PADDING_DP - nameDp) * MIN_COVER_TO_HEIGHT).toInt())
    val columns = (5 downTo 2).firstOrNull { coverWidth(it) >= minCoverWidth } ?: 2
    val needed = min(playlistCount, columns * rows)
    return (2..columns)
        .flatMap { c -> (1..rows).map { r -> grid(c, r) } }
        .filter { it.tileCount >= needed }
        .maxWith(compareBy({ it.coverDp }, { -it.tileCount }))
}
