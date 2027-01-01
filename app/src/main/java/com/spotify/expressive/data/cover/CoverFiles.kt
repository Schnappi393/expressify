package com.spotify.expressive.data.cover

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.roundToInt

/** Ein für den Cover-Gestalter vorbereitetes Foto. */
class CoverPhoto(val name: String, val bitmap: Bitmap)

/** Fotos und fertige Bilder des Cover-Gestalters im Cache. Was älter als ein Tag ist, räumt er selbst auf. */
class CoverFiles(private val context: Context) {

    private val directory = File(context.cacheDir, "cover_designer")

    /**
     * Legt das Foto quadratisch zugeschnitten, richtig gedreht und verkleinert ab. Die eigene Kopie bleibt auch
     * lesbar, wenn Android die App zwischendurch beendet; der Zugriff auf [uri] gilt dann nicht mehr.
     */
    suspend fun importPhoto(uri: Uri): Result<CoverPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            val photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val shortSide = min(info.size.width, info.size.height)
                val scale = min(1f, PHOTO_SIZE.toFloat() / shortSide)
                val width = (info.size.width * scale).roundToInt().coerceAtLeast(1)
                val height = (info.size.height * scale).roundToInt().coerceAtLeast(1)
                val side = min(width, height)
                decoder.setTargetSize(width, height)
                decoder.crop = Rect(0, 0, side, side).apply { offset((width - side) / 2, (height - side) / 2) }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }
            CoverPhoto(write(photo, Bitmap.CompressFormat.WEBP_LOSSY, PHOTO_TYPE).name, photo)
        }
    }

    suspend fun loadPhoto(name: String): Result<CoverPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            val source = ImageDecoder.createSource(File(directory, name))
            CoverPhoto(name, ImageDecoder.decodeBitmap(source) { decoder, _, _ -> decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE })
        }
    }

    /** Speichert das fertige Cover als JPEG in hoher Qualität. */
    suspend fun saveCover(cover: Bitmap): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching { Uri.fromFile(write(cover, Bitmap.CompressFormat.JPEG, COVER_TYPE)) }
    }

    /** Jüngere Dateien bleiben: Eine Seite kann ihr neues Cover noch zeigen, bis Spotify es ausliefert. */
    suspend fun removeOutdated() = withContext(Dispatchers.IO) {
        val limit = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
        directory.listFiles().orEmpty().filter { it.lastModified() < limit }.forEach { it.delete() }
    }

    suspend fun clear() {
        withContext(Dispatchers.IO) { directory.deleteRecursively() }
    }

    private fun write(bitmap: Bitmap, format: Bitmap.CompressFormat, type: String): File {
        directory.mkdirs()
        val file = File(directory, "${UUID.randomUUID()}.$type")
        val isWritten = runCatching { file.outputStream().use { bitmap.compress(format, QUALITY, it) } }.getOrDefault(false)
        if (!isWritten) {
            file.delete()
            throw IOException("Bild ließ sich nicht speichern")
        }
        return file
    }

    private companion object {
        const val PHOTO_SIZE = 1080
        const val QUALITY = 95
        const val PHOTO_TYPE = "webp"
        const val COVER_TYPE = "jpg"
    }
}
