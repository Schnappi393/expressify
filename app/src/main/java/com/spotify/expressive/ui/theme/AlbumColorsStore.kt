package com.spotify.expressive.ui.theme

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.spotify.expressive.data.repository.TrackCoverResolver

/**
 * Merkt sich die Farben des letzten Covers, damit die App beim Öffnen sofort in den Farben des Songs erscheint.
 * Ohne diese Angaben müsste sie erst das Cover laden und auswerten.
 */
internal class AlbumColorsStore(context: Context) {

    private val prefs = context.getSharedPreferences("album_colors", Context.MODE_PRIVATE)

    /** Macht die gemerkten Farben für [AlbumPaletteExtractor.getCached] verfügbar. */
    fun restore() {
        val coverUrl = prefs.getString(KEY_COVER, null) ?: return
        val argb = prefs.getString(KEY_COLORS, null)?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        if (argb.size != COLOR_COUNT) return
        val colors = argb.map(::Color)
        val imageUrl = prefs.getString(KEY_IMAGE, null) ?: coverUrl
        TrackCoverResolver.remember(coverUrl, imageUrl)
        AlbumPaletteExtractor.remember(
            urls = setOf(coverUrl, imageUrl),
            colors = AlbumColors(
                vibrant = colors[0],
                lightVibrant = colors[1],
                darkVibrant = colors[2],
                muted = colors[3],
                darkMuted = colors[4],
                dominant = colors[5],
            ),
        )
    }

    fun save(coverUrl: String, colors: AlbumColors) {
        val argb = with(colors) { listOf(vibrant, lightVibrant, darkVibrant, muted, darkMuted, dominant) }.map { it.toArgb() }
        prefs.edit()
            .putString(KEY_COVER, coverUrl)
            // Manche Songs tragen statt einer Bildadresse nur `spotify:track:…`
            .putString(KEY_IMAGE, TrackCoverResolver.getCached(coverUrl) ?: coverUrl)
            .putString(KEY_COLORS, argb.joinToString(","))
            .apply()
    }

    private companion object {
        const val KEY_COVER = "cover"
        const val KEY_IMAGE = "image"
        const val KEY_COLORS = "colors"
        const val COLOR_COUNT = 6
    }
}
