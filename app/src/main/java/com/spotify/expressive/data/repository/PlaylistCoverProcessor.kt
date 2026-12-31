package com.spotify.expressive.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistActionTexts
import java.io.ByteArrayOutputStream
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Bereitet ein über den Android Photo Picker ausgewähltes Bild für Spotifys
 * `PUT /v1/playlists/{playlist_id}/images`-Endpunkt auf:
 * - EXIF-korrektes Dekodieren über [ImageDecoder] (Android 12+ / minSdk 31)
 * - Zentrierter quadratischer Zuschnitt (z. B. 640×640 px) auf deckendem Hintergrund
 * - Schrittweise JPEG-Komprimierung, bis die finale Base64-Payload garantiert unter 245.000 Bytes liegt
 *   (Spotify-Limit: 256 KB Base64 ohne Data-URI-Prefix und ohne Zeilenumbrüche).
 */
object PlaylistCoverProcessor {

    private const val MAX_BASE64_BYTES = 245_000
    private val DIMENSION_STEPS = intArrayOf(640, 512, 400, 320)
    private val QUALITY_STEPS = intArrayOf(85, 75, 65, 50, 40, 30)

    suspend fun encodeToBase64Jpeg(
        context: Context,
        imageUri: Uri,
    ): String = withContext(Dispatchers.IO) {
        val source = ImageDecoder.createSource(context.contentResolver, imageUri)
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val srcW = info.size.width.coerceAtLeast(1)
            val srcH = info.size.height.coerceAtLeast(1)
            val minSide = min(srcW, srcH)
            val maxInitialSide = DIMENSION_STEPS.first()
            if (minSide > maxInitialSide) {
                val scale = maxInitialSide.toFloat() / minSide.toFloat()
                decoder.setTargetSize(
                    (srcW * scale).roundToInt().coerceAtLeast(maxInitialSide),
                    (srcH * scale).roundToInt().coerceAtLeast(maxInitialSide),
                )
            }
        }

        val squareSource = centerCropSquareOpaque(decoded)
        if (squareSource !== decoded) {
            decoded.recycle()
        }

        try {
            var bestBase64: String? = null
            for (targetDim in DIMENSION_STEPS) {
                val working = if (squareSource.width != targetDim || squareSource.height != targetDim) {
                    Bitmap.createScaledBitmap(squareSource, targetDim, targetDim, true)
                } else {
                    squareSource
                }
                try {
                    for (quality in QUALITY_STEPS) {
                        val out = ByteArrayOutputStream()
                        working.compress(Bitmap.CompressFormat.JPEG, quality, out)
                        val jpegBytes = out.toByteArray()
                        val estimatedBase64Bytes = ((jpegBytes.size + 2) / 3) * 4
                        if (estimatedBase64Bytes < MAX_BASE64_BYTES) {
                            val encoded = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                            if (encoded.toByteArray(Charsets.US_ASCII).size < MAX_BASE64_BYTES) {
                                return@withContext encoded
                            }
                        }
                        if (bestBase64 == null) {
                            bestBase64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                        }
                    }
                } finally {
                    if (working !== squareSource) {
                        working.recycle()
                    }
                }
            }
            val fallback = bestBase64 ?: throw UserMessageException(currentAppStrings.playlistActionTexts.coverNotEncoded)
            if (fallback.toByteArray(Charsets.US_ASCII).size >= MAX_BASE64_BYTES) {
                throw UserMessageException(currentAppStrings.playlistActionTexts.coverTooLarge)
            }
            fallback
        } finally {
            squareSource.recycle()
        }
    }

    private fun centerCropSquareOpaque(source: Bitmap): Bitmap {
        val side = min(source.width, source.height).coerceAtLeast(1)
        val left = (source.width - side) / 2
        val top = (source.height - side) / 2
        val target = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(target)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(source, -left.toFloat(), -top.toFloat(), null)
        return target
    }
}
