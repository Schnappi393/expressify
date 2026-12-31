package com.spotify.expressive.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.spotify.expressive.data.SpotifyConfig
import com.spotify.expressive.data.repository.TrackCoverResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/** Aus einem Album-Cover extrahierte Swatches. */
data class AlbumColors(
    val vibrant: Color,
    val lightVibrant: Color,
    val darkVibrant: Color,
    val muted: Color,
    val darkMuted: Color,
    val dominant: Color,
)

/**
 * Lädt ein Cover (über Coils Singleton-ImageLoader inkl. Cache) als Software-Bitmap und extrahiert
 * via [Palette] die aussagekräftigsten Farbswatches (`Vibrant`, `LightVibrant`, `DarkVibrant`,
 * `Muted`, `DarkMuted`, `Dominant`). Unterstützt Preloading & synchronen RAM-Cache-Zugriff,
 * damit Farbwechsel beim Songwechsel verzögerungsfrei starten.
 */
object AlbumPaletteExtractor {

    private val cache = LruCache<String, AlbumColors>(64)

    /** Synchroner Cache-Lookup (ohne Suspend), ideal für sofortige Übergänge beim Songwechsel. */
    fun getCached(url: String?): AlbumColors? {
        if (url.isNullOrBlank()) return null
        cache.get(url)?.let { return it }
        val normalized = normalizeCachedUrl(url) ?: return null
        return cache.get(normalized)
    }

    /** Übernimmt früher ausgewertete Farben, siehe [AlbumColorsStore]. */
    internal fun remember(urls: Set<String>, colors: AlbumColors) = urls.forEach { cache.put(it, colors) }

    /** Wärmt Palette & Cache im Hintergrund vor (z. B. für das nächste Cover in der Warteschlange). */
    suspend fun preload(context: Context, url: String?) {
        if (url.isNullOrBlank() || getCached(url) != null) return
        runCatching { extract(context, url) }
    }

    suspend fun extract(context: Context, url: String?): AlbumColors? {
        if (url.isNullOrBlank()) return null
        getCached(url)?.let { return it }

        val normalizedInput = SpotifyConfig.imageUriToUrl(url) ?: url
        val resolvedUrl = TrackCoverResolver.resolve(normalizedInput) ?: return null
        cache.get(resolvedUrl)?.let { cached ->
            cache.put(url, cached)
            return cached
        }

        val request = ImageRequest.Builder(context)
            .data(resolvedUrl)
            .size(SAMPLE_SIZE_PX, SAMPLE_SIZE_PX)
            .allowHardware(false)
            .build()
        val result = runCatching {
            SingletonImageLoader.get(context).execute(request) as? SuccessResult
        }.getOrNull() ?: return null

        val bitmap = runCatching {
            val raw = result.image.toBitmap()
            if (raw.config == Bitmap.Config.HARDWARE || raw.config != Bitmap.Config.ARGB_8888) {
                raw.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                raw
            }
        }.getOrNull() ?: return null

        val colors = withContext(Dispatchers.Default) {
            val primaryPalette = Palette.from(bitmap)
                .maximumColorCount(24)
                .generate()
            primaryPalette.toAlbumColors()
                ?: Palette.from(bitmap)
                    .clearFilters()
                    .maximumColorCount(16)
                    .generate()
                    .toAlbumColors()
                ?: extractAverageFallback(bitmap)
        } ?: return null

        cache.put(resolvedUrl, colors)
        if (url != resolvedUrl) {
            cache.put(url, colors)
        }
        return colors
    }

    private fun normalizeCachedUrl(url: String): String? {
        val cdn = SpotifyConfig.imageUriToUrl(url) ?: url
        return TrackCoverResolver.getCached(cdn) ?: cdn
    }

    private fun Palette.toAlbumColors(): AlbumColors? {
        val allSwatches = swatches
        val dominantSwatchObj = dominantSwatch ?: allSwatches.maxByOrNull { it.population } ?: return null
        val dominant = Color(dominantSwatchObj.rgb)
        val totalPopulation = max(1, allSwatches.sumOf { it.population })

        // Wählt das chromatisch ausdrucksstärkste Swatch mit spürbarer Fläche,
        // damit kräftige Album-Farben nicht von matten Grautönen verdrängt werden.
        val bestChromatic = allSwatches
            .filter { swatch ->
                val hsl = swatch.hsl
                hsl[1] >= 0.22f && hsl[2] in 0.14f..0.86f
            }
            .maxByOrNull { swatch ->
                val hsl = swatch.hsl
                val popFraction = swatch.population.toFloat() / totalPopulation.toFloat()
                val lightnessBalance = 1f - kotlin.math.abs(hsl[2] - 0.50f) * 1.15f
                (hsl[1] * 1.45f) * lightnessBalance * (0.28f + kotlin.math.sqrt(popFraction))
            }

        val secondaryChromatic = allSwatches
            .filter { it != bestChromatic }
            .filter { swatch ->
                val hsl = swatch.hsl
                hsl[1] >= 0.18f && hsl[2] in 0.16f..0.88f
            }
            .maxByOrNull { swatch ->
                val hsl = swatch.hsl
                val hueDistance = bestChromatic?.let { primary ->
                    val diff = kotlin.math.abs(hsl[0] - primary.hsl[0])
                    kotlin.math.min(diff, 360f - diff) / 180f
                } ?: 0.5f
                val popFraction = swatch.population.toFloat() / totalPopulation.toFloat()
                (hsl[1] + hueDistance * 0.65f) * (0.3f + kotlin.math.sqrt(popFraction))
            }

        val vibrantColor = vibrantSwatch?.rgb?.let(::Color)
            ?: bestChromatic?.rgb?.let(::Color)
            ?: lightVibrantSwatch?.rgb?.let(::Color)
            ?: darkVibrantSwatch?.rgb?.let(::Color)
            ?: dominant

        val lightVibrantColor = lightVibrantSwatch?.rgb?.let(::Color)
            ?: secondaryChromatic?.rgb?.let(::Color)?.adjustLightness(minLight = 0.62f, maxLight = 0.82f)
            ?: vibrantColor.adjustLightness(minLight = 0.66f, maxLight = 0.84f)

        val darkVibrantColor = darkVibrantSwatch?.rgb?.let(::Color)
            ?: bestChromatic?.rgb?.let(::Color)?.adjustLightness(minLight = 0.16f, maxLight = 0.30f)
            ?: dominant.adjustLightness(minLight = 0.14f, maxLight = 0.28f)

        val mutedColor = mutedSwatch?.rgb?.let(::Color)
            ?: secondaryChromatic?.rgb?.let(::Color)
            ?: dominant

        val darkMutedColor = darkMutedSwatch?.rgb?.let(::Color)
            ?: darkVibrantColor.adjustLightness(minLight = 0.12f, maxLight = 0.24f)

        return AlbumColors(
            vibrant = vibrantColor,
            lightVibrant = lightVibrantColor,
            darkVibrant = darkVibrantColor,
            muted = mutedColor,
            darkMuted = darkMutedColor,
            dominant = dominant,
        )
    }

    private fun Color.adjustLightness(minLight: Float, maxLight: Float): Color {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(
            android.graphics.Color.rgb(
                (red * 255f).toInt().coerceIn(0, 255),
                (green * 255f).toInt().coerceIn(0, 255),
                (blue * 255f).toInt().coerceIn(0, 255),
            ),
            hsl,
        )
        hsl[2] = hsl[2].coerceIn(minLight, maxLight)
        return Color(ColorUtils.HSLToColor(hsl))
    }

    private fun extractAverageFallback(bitmap: Bitmap): AlbumColors? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val stepX = max(1, bitmap.width / 16)
        val stepY = max(1, bitmap.height / 16)
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0L
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val px = bitmap.getPixel(x, y)
                sumR += android.graphics.Color.red(px)
                sumG += android.graphics.Color.green(px)
                sumB += android.graphics.Color.blue(px)
                count++
                x += stepX
            }
            y += stepY
        }
        if (count == 0L) return null
        val avg = Color(
            red = (sumR / count).toInt().coerceIn(0, 255),
            green = (sumG / count).toInt().coerceIn(0, 255),
            blue = (sumB / count).toInt().coerceIn(0, 255),
        )
        return AlbumColors(
            vibrant = avg.adjustLightness(0.55f, 0.72f),
            lightVibrant = avg.adjustLightness(0.68f, 0.84f),
            darkVibrant = avg.adjustLightness(0.16f, 0.28f),
            muted = avg.adjustLightness(0.36f, 0.56f),
            darkMuted = avg.adjustLightness(0.12f, 0.22f),
            dominant = avg,
        )
    }

    private const val SAMPLE_SIZE_PX = 128
}
