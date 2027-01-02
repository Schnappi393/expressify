package com.spotify.expressive.data.cover

import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import com.spotify.expressive.data.repository.TrackCoverResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

private const val LOAD_LIMIT_MS = 5_000L

/**
 * Lädt ein Playlist-Cover in Kantenlänge [sizePx] über den Bild-Zwischenspeicher der App, für Stellen außerhalb der Oberfläche.
 * `null`, wenn es keins gibt oder es nicht rechtzeitig zu laden ist.
 */
internal suspend fun loadPlaylistCover(context: Context, coverUrl: String?, sizePx: Int): Bitmap? = try {
    withTimeoutOrNull(LOAD_LIMIT_MS) {
        TrackCoverResolver.resolve(coverUrl)?.let { address ->
            val request = ImageRequest.Builder(context)
                .data(address)
                .size(sizePx)
                .scale(Scale.FILL)
                .allowHardware(false)
                .build()
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        }
    }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
