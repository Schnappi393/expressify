package com.spotify.expressive.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import com.spotify.expressive.data.settings.AccentPreset
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.data.settings.ThemeMode
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings

/** Expressive Shape-Skala mit großzügigen Radien. */
val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** Standard-Schema (Spotify-Grün auf Tinte), solange kein Cover verfügbar ist. */
val DefaultExpressiveDarkScheme: ColorScheme = darkColorScheme(
    primary = SpotifyGreen,
    onPrimary = InkBlack,
    primaryContainer = SpotifyGreenDark,
    onPrimaryContainer = SpotifyGreenLight,
    inversePrimary = SpotifyGreenDark,
    secondary = SpotifyLime,
    onSecondary = InkBlack,
    secondaryContainer = Color(0xFF2C3A1A),
    onSecondaryContainer = SpotifyLime,
    tertiary = SpotifyCoral,
    onTertiary = InkBlack,
    tertiaryContainer = Color(0xFF5A2318),
    onTertiaryContainer = Color(0xFFFFDAD3),
    background = InkBlack,
    onBackground = OnInk,
    surface = InkBlack,
    onSurface = OnInk,
    surfaceVariant = InkSurfaceHigh,
    onSurfaceVariant = OnInkVariant,
    surfaceTint = SpotifyGreen,
    inverseSurface = OnInk,
    inverseOnSurface = InkBlack,
    error = ErrorRed,
    onError = OnErrorRed,
    outline = Color(0xFF6E737B),
    outlineVariant = Color(0xFF3A3D43),
    scrim = Color.Black,
    surfaceBright = InkSurfaceHighest,
    surfaceDim = InkBlack,
    surfaceContainerLowest = Color(0xFF040506),
    surfaceContainerLow = Color(0xFF0C0D10),
    surfaceContainer = InkSurface,
    surfaceContainerHigh = InkSurfaceHigh,
    surfaceContainerHighest = InkSurfaceHighest,
)

private fun Color.onColor(darkTone: Color = InkBlack): Color =
    if (luminance() > 0.36f) darkTone else Color.White

/**
 * Passt Helligkeit und Sättigung im HSL-Farbraum an, ohne kräftige Albumfarben durch Weiß-Mischung
 * auszuwaschen. Echte Graustufen-/Monochrom-Cover bleiben dabei bewusst neutral.
 */
private fun Color.tuneHsl(
    satBoost: Float = 1f,
    minSat: Float = 0f,
    maxSat: Float = 1f,
    minLight: Float = 0f,
    maxLight: Float = 1f,
): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(this.toArgb(), hsl)
    val isChromatic = hsl[1] >= 0.08f
    if (isChromatic) {
        hsl[1] = (hsl[1] * satBoost).coerceIn(minSat, maxSat)
    } else {
        hsl[1] = hsl[1].coerceAtMost(0.10f)
    }
    hsl[2] = hsl[2].coerceIn(minLight, maxLight)
    return Color(ColorUtils.HSLToColor(hsl))
}

/** Baut aus den Album-Swatches ein lebendiges, dynamisches Material 3 Expressive Dark-Mode-[ColorScheme]. */
fun AlbumColors.toDarkColorScheme(): ColorScheme {
    val primary = vibrant.tuneHsl(
        satBoost = 1.16f,
        minSat = 0.52f,
        maxSat = 0.92f,
        minLight = 0.58f,
        maxLight = 0.75f,
    )
    val onPrimaryDarkTone = vibrant.tuneHsl(
        satBoost = 0.90f,
        minSat = 0.25f,
        maxSat = 0.60f,
        minLight = 0.06f,
        maxLight = 0.13f,
    )
    val primaryContainer = vibrant.tuneHsl(
        satBoost = 1.05f,
        minSat = 0.38f,
        maxSat = 0.78f,
        minLight = 0.22f,
        maxLight = 0.32f,
    )
    val onPrimaryContainer = vibrant.tuneHsl(
        satBoost = 0.92f,
        minSat = 0.30f,
        maxSat = 0.80f,
        minLight = 0.87f,
        maxLight = 0.95f,
    )

    val secondary = lightVibrant.tuneHsl(
        satBoost = 1.08f,
        minSat = 0.42f,
        maxSat = 0.86f,
        minLight = 0.64f,
        maxLight = 0.80f,
    )
    val secondaryContainer = lerp(darkVibrant, muted, 0.35f).tuneHsl(
        satBoost = 0.95f,
        minSat = 0.28f,
        maxSat = 0.64f,
        minLight = 0.18f,
        maxLight = 0.28f,
    )
    val onSecondaryContainer = secondary.tuneHsl(
        satBoost = 0.85f,
        minSat = 0.25f,
        maxSat = 0.75f,
        minLight = 0.88f,
        maxLight = 0.95f,
    )

    val tertiary = lerp(muted, lightVibrant, 0.45f).tuneHsl(
        satBoost = 1.06f,
        minSat = 0.36f,
        maxSat = 0.82f,
        minLight = 0.60f,
        maxLight = 0.76f,
    )
    val tertiaryContainer = tertiary.tuneHsl(
        satBoost = 0.88f,
        minSat = 0.26f,
        maxSat = 0.60f,
        minLight = 0.18f,
        maxLight = 0.27f,
    )
    val onTertiaryContainer = tertiary.tuneHsl(
        satBoost = 0.82f,
        minSat = 0.24f,
        maxSat = 0.74f,
        minLight = 0.88f,
        maxLight = 0.95f,
    )

    val surfaceTintSeed = lerp(darkVibrant, vibrant, 0.38f).tuneHsl(
        satBoost = 0.85f,
        minSat = 0.24f,
        maxSat = 0.56f,
        minLight = 0.14f,
        maxLight = 0.23f,
    )

    val background = lerp(InkBlack, surfaceTintSeed, 0.34f)
    val containerLowest = lerp(Color(0xFF040506), surfaceTintSeed, 0.20f)
    val containerLow = lerp(InkBlack, surfaceTintSeed, 0.44f)
    val container = lerp(InkSurface, surfaceTintSeed, 0.52f)
    val containerHigh = lerp(InkSurfaceHigh, surfaceTintSeed, 0.58f)
    val containerHighest = lerp(InkSurfaceHighest, surfaceTintSeed, 0.64f)

    return DefaultExpressiveDarkScheme.copy(
        primary = primary,
        onPrimary = primary.onColor(onPrimaryDarkTone),
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = primaryContainer,
        secondary = secondary,
        onSecondary = secondary.onColor(onPrimaryDarkTone),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = tertiary.onColor(onPrimaryDarkTone),
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        surface = background,
        surfaceVariant = containerHigh,
        onSurfaceVariant = lerp(OnInkVariant, onPrimaryContainer, 0.14f),
        surfaceTint = primary,
        surfaceDim = background,
        surfaceBright = containerHighest,
        surfaceContainerLowest = containerLowest,
        surfaceContainerLow = containerLow,
        surfaceContainer = container,
        surfaceContainerHigh = containerHigh,
        surfaceContainerHighest = containerHighest,
        outline = lerp(Color(0xFF6E737B), primary, 0.22f),
        outlineVariant = lerp(Color(0xFF3A3D43), primary, 0.26f),
    )
}

/** Baut aus den Album-Swatches ein harmonisches, dynamisch getöntes Light-Mode-[ColorScheme]. */
fun AlbumColors.toLightColorScheme(): ColorScheme {
    val primary = vibrant.tuneHsl(
        satBoost = 1.08f,
        minSat = 0.48f,
        maxSat = 0.88f,
        minLight = 0.32f,
        maxLight = 0.43f,
    )
    val primaryContainer = vibrant.tuneHsl(
        satBoost = 0.92f,
        minSat = 0.38f,
        maxSat = 0.78f,
        minLight = 0.84f,
        maxLight = 0.91f,
    )
    val onPrimaryContainer = vibrant.tuneHsl(
        satBoost = 0.95f,
        minSat = 0.40f,
        maxSat = 0.82f,
        minLight = 0.13f,
        maxLight = 0.22f,
    )
    val secondary = lerp(muted, lightVibrant, 0.4f).tuneHsl(
        satBoost = 0.95f,
        minSat = 0.34f,
        maxSat = 0.72f,
        minLight = 0.34f,
        maxLight = 0.45f,
    )
    val secondaryContainer = secondary.tuneHsl(
        satBoost = 0.85f,
        minSat = 0.28f,
        maxSat = 0.65f,
        minLight = 0.86f,
        maxLight = 0.92f,
    )
    val tertiary = lightVibrant.tuneHsl(
        satBoost = 1.0f,
        minSat = 0.38f,
        maxSat = 0.78f,
        minLight = 0.36f,
        maxLight = 0.48f,
    )
    val surfaceTintSeed = vibrant.tuneHsl(
        satBoost = 0.70f,
        minSat = 0.16f,
        maxSat = 0.42f,
        minLight = 0.76f,
        maxLight = 0.86f,
    )

    val background = lerp(Color(0xFFFAFBFB), surfaceTintSeed, 0.12f)
    val containerLow = lerp(Color(0xFFF3F5F6), surfaceTintSeed, 0.18f)
    val container = lerp(Color(0xFFECEFF1), surfaceTintSeed, 0.23f)
    val containerHigh = lerp(Color(0xFFE4E8EB), surfaceTintSeed, 0.28f)
    val containerHighest = lerp(Color(0xFFDCE1E5), surfaceTintSeed, 0.34f)

    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = vibrant.tuneHsl(minLight = 0.64f, maxLight = 0.76f),
        secondary = secondary,
        onSecondary = Color.White,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onPrimaryContainer,
        tertiary = tertiary,
        onTertiary = Color.White,
        tertiaryContainer = tertiary.tuneHsl(minLight = 0.86f, maxLight = 0.92f),
        onTertiaryContainer = onPrimaryContainer,
        background = background,
        onBackground = Color(0xFF111315),
        surface = background,
        onSurface = Color(0xFF111315),
        surfaceVariant = containerHigh,
        onSurfaceVariant = Color(0xFF42474D),
        surfaceTint = primary,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = containerLow,
        surfaceContainer = container,
        surfaceContainerHigh = containerHigh,
        surfaceContainerHighest = containerHighest,
        outline = lerp(Color(0xFF72777F), primary, 0.20f),
        outlineVariant = lerp(Color(0xFFC2C7CE), primary, 0.22f),
    )
}

/**
 * Morpht weich zum neuen Farbschema, sobald sich [target] ändert.
 *
 * Jeder Zwischenschritt zeichnet alles unterhalb des Themes neu. Deshalb treibt genau eine Animation alle Farben
 * gemeinsam und gibt höchstens alle [COLOR_MORPH_STEP_NANOS] einen neuen Stand aus: Der Übergang wirkt fließend,
 * nimmt dem gleichzeitig einfliegenden Cover aber keine Frames weg.
 */
@Composable
private fun rememberMorphingColorScheme(target: ColorScheme): ColorScheme {
    var displayed by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        val start = displayed
        if (start === target) return@LaunchedEffect
        if (!start.hasSameColorsAs(target)) {
            var lastStepNanos = 0L
            AnimationState(initialValue = 0f).animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = COLOR_MORPH_DURATION_MS, easing = FastOutSlowInEasing),
            ) {
                if (value < 1f && lastFrameTimeNanos - lastStepNanos >= COLOR_MORPH_STEP_NANOS) {
                    lastStepNanos = lastFrameTimeNanos
                    displayed = lerpColorScheme(start, target, value)
                }
            }
        }
        displayed = target
    }
    return displayed
}

private const val COLOR_MORPH_DURATION_MS = 650
private const val COLOR_MORPH_STEP_NANOS = 32_000_000L

private val MORPHED_COLORS: List<(ColorScheme) -> Color> = listOf(
    { it.primary },
    { it.onPrimary },
    { it.primaryContainer },
    { it.onPrimaryContainer },
    { it.inversePrimary },
    { it.secondary },
    { it.onSecondary },
    { it.secondaryContainer },
    { it.onSecondaryContainer },
    { it.tertiary },
    { it.onTertiary },
    { it.tertiaryContainer },
    { it.onTertiaryContainer },
    { it.background },
    { it.onBackground },
    { it.surface },
    { it.onSurface },
    { it.surfaceVariant },
    { it.onSurfaceVariant },
    { it.surfaceTint },
    { it.surfaceDim },
    { it.surfaceBright },
    { it.surfaceContainerLowest },
    { it.surfaceContainerLow },
    { it.surfaceContainer },
    { it.surfaceContainerHigh },
    { it.surfaceContainerHighest },
    { it.outline },
    { it.outlineVariant },
)

private fun ColorScheme.hasSameColorsAs(other: ColorScheme): Boolean =
    MORPHED_COLORS.all { color -> color(this) == color(other) }

private fun lerpColorScheme(from: ColorScheme, to: ColorScheme, fraction: Float): ColorScheme = to.copy(
    primary = lerp(from.primary, to.primary, fraction),
    onPrimary = lerp(from.onPrimary, to.onPrimary, fraction),
    primaryContainer = lerp(from.primaryContainer, to.primaryContainer, fraction),
    onPrimaryContainer = lerp(from.onPrimaryContainer, to.onPrimaryContainer, fraction),
    inversePrimary = lerp(from.inversePrimary, to.inversePrimary, fraction),
    secondary = lerp(from.secondary, to.secondary, fraction),
    onSecondary = lerp(from.onSecondary, to.onSecondary, fraction),
    secondaryContainer = lerp(from.secondaryContainer, to.secondaryContainer, fraction),
    onSecondaryContainer = lerp(from.onSecondaryContainer, to.onSecondaryContainer, fraction),
    tertiary = lerp(from.tertiary, to.tertiary, fraction),
    onTertiary = lerp(from.onTertiary, to.onTertiary, fraction),
    tertiaryContainer = lerp(from.tertiaryContainer, to.tertiaryContainer, fraction),
    onTertiaryContainer = lerp(from.onTertiaryContainer, to.onTertiaryContainer, fraction),
    background = lerp(from.background, to.background, fraction),
    onBackground = lerp(from.onBackground, to.onBackground, fraction),
    surface = lerp(from.surface, to.surface, fraction),
    onSurface = lerp(from.onSurface, to.onSurface, fraction),
    surfaceVariant = lerp(from.surfaceVariant, to.surfaceVariant, fraction),
    onSurfaceVariant = lerp(from.onSurfaceVariant, to.onSurfaceVariant, fraction),
    surfaceTint = lerp(from.surfaceTint, to.surfaceTint, fraction),
    surfaceDim = lerp(from.surfaceDim, to.surfaceDim, fraction),
    surfaceBright = lerp(from.surfaceBright, to.surfaceBright, fraction),
    surfaceContainerLowest = lerp(from.surfaceContainerLowest, to.surfaceContainerLowest, fraction),
    surfaceContainerLow = lerp(from.surfaceContainerLow, to.surfaceContainerLow, fraction),
    surfaceContainer = lerp(from.surfaceContainer, to.surfaceContainer, fraction),
    surfaceContainerHigh = lerp(from.surfaceContainerHigh, to.surfaceContainerHigh, fraction),
    surfaceContainerHighest = lerp(from.surfaceContainerHighest, to.surfaceContainerHighest, fraction),
    outline = lerp(from.outline, to.outline, fraction),
    outlineVariant = lerp(from.outlineVariant, to.outlineVariant, fraction),
)

private fun buildSeedDarkScheme(seed: Color): ColorScheme {
    val primary = seed.tuneHsl(satBoost = 1.08f, minSat = 0.50f, maxSat = 0.90f, minLight = 0.56f, maxLight = 0.72f)
    val secondary = lerp(seed, Color.White, 0.26f)
    val tertiary = lerp(seed, SpotifyCoral, 0.45f).tuneHsl(minLight = 0.54f, maxLight = 0.70f)
    val darkTint = lerp(seed, InkBlack, 0.78f)
    return DefaultExpressiveDarkScheme.copy(
        primary = primary,
        onPrimary = primary.onColor(),
        primaryContainer = lerp(seed, InkBlack, 0.62f),
        onPrimaryContainer = lerp(seed, Color.White, 0.65f),
        inversePrimary = darkTint,
        secondary = secondary,
        onSecondary = secondary.onColor(),
        secondaryContainer = lerp(seed, InkSurfaceHigh, 0.68f),
        onSecondaryContainer = lerp(seed, Color.White, 0.70f),
        tertiary = tertiary,
        onTertiary = tertiary.onColor(),
        tertiaryContainer = lerp(tertiary, InkBlack, 0.65f),
        onTertiaryContainer = lerp(tertiary, Color.White, 0.68f),
        background = lerp(InkBlack, darkTint, 0.18f),
        surface = lerp(InkBlack, darkTint, 0.18f),
        surfaceTint = primary,
        surfaceContainerLowest = lerp(Color(0xFF040506), darkTint, 0.12f),
        surfaceContainerLow = lerp(InkBlack, darkTint, 0.24f),
        surfaceContainer = lerp(InkSurface, darkTint, 0.30f),
        surfaceContainerHigh = lerp(InkSurfaceHigh, darkTint, 0.36f),
        surfaceContainerHighest = lerp(InkSurfaceHighest, darkTint, 0.42f),
    )
}

private fun ColorScheme.toOledPitchBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = lerp(Color(0xFF060709), primaryContainer, 0.10f),
    surfaceContainer = lerp(Color(0xFF0C0E12), primaryContainer, 0.15f),
    surfaceContainerHigh = lerp(Color(0xFF13161C), primaryContainer, 0.20f),
    surfaceContainerHighest = lerp(Color(0xFF1B1F27), primaryContainer, 0.24f),
)

private fun buildLightScheme(seed: Color): ColorScheme {
    val primary = seed.tuneHsl(satBoost = 1.05f, minSat = 0.45f, maxSat = 0.85f, minLight = 0.32f, maxLight = 0.44f)
    val tint = seed.tuneHsl(satBoost = 0.65f, minSat = 0.16f, maxSat = 0.40f, minLight = 0.78f, maxLight = 0.86f)
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = lerp(seed, Color.White, 0.72f),
        onPrimaryContainer = lerp(seed, Color.Black, 0.65f),
        secondary = lerp(seed, Color.Black, 0.38f),
        onSecondary = Color.White,
        secondaryContainer = lerp(seed, Color.White, 0.80f),
        onSecondaryContainer = lerp(seed, Color.Black, 0.68f),
        tertiary = lerp(seed, SpotifyCoral, 0.5f),
        background = lerp(Color(0xFFFAFBFB), tint, 0.10f),
        onBackground = Color(0xFF111412),
        surface = lerp(Color(0xFFFAFBFB), tint, 0.10f),
        onSurface = Color(0xFF111412),
        surfaceVariant = lerp(Color(0xFFE6EAEC), tint, 0.24f),
        onSurfaceVariant = Color(0xFF404843),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = lerp(Color(0xFFF2F5F6), tint, 0.16f),
        surfaceContainer = lerp(Color(0xFFEBEEF0), tint, 0.21f),
        surfaceContainerHigh = lerp(Color(0xFFE3E7EA), tint, 0.26f),
        surfaceContainerHighest = lerp(Color(0xFFDBE0E4), tint, 0.31f),
    )
}

/**
 * Root-Theme der App: [MaterialExpressiveTheme] mit [MotionScheme.expressive],
 * dynamischem Album-Cover-Theming (inkl. Preloading des nächsten Songs für verzögerungsfreie
 * Farbübergänge beim Songwechsel) sowie Echtzeit-Unterstützung für [AppSettings]
 * (OLED Pitch-Black, Hell/Dunkel, Akzentfarben, Material You, Expressive Shapes).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveDynamicTheme(
    coverUrl: String?,
    // Verschachtelte Themes (z. B. Podcast-Seiten) übernehmen Sprache, Hell/Dunkel und Akzent der App
    settings: AppSettings = LocalAppSettings.current,
    nextCoverUrl: String? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val motionScheme = remember { MotionScheme.expressive() }

    val useDark = when (settings.themeMode) {
        ThemeMode.DARK, ThemeMode.OLED_BLACK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    // Symbole von Status- und Navigationsleiste folgen dem App-Design, nicht dem Systemdesign
    val window = LocalView.current.context.findActivity()?.window
    if (window != null) {
        SideEffect {
            WindowCompat.getInsetsController(window, window.decorView).run {
                isAppearanceLightStatusBars = !useDark
                isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    // Synchroner Cache-Treffer für das aktuelle Cover (0ms Verzögerung wenn vorgeladen),
    // ansonsten bleiben die Farben des vorherigen Songs weich erhalten bis die Extraktion fertig ist.
    val immediateAlbumColors = remember(coverUrl, settings.accentPreset) {
        if (settings.accentPreset == AccentPreset.DYNAMIC_ALBUM) {
            AlbumPaletteExtractor.getCached(coverUrl)
        } else null
    }
    var activeAlbumColors by remember { mutableStateOf<AlbumColors?>(immediateAlbumColors) }

    LaunchedEffect(coverUrl, settings.accentPreset) {
        if (settings.accentPreset != AccentPreset.DYNAMIC_ALBUM) return@LaunchedEffect
        if (coverUrl.isNullOrBlank()) {
            activeAlbumColors = null
            return@LaunchedEffect
        }
        val cached = AlbumPaletteExtractor.getCached(coverUrl)
        if (cached != null) {
            activeAlbumColors = cached
        } else {
            val extracted = AlbumPaletteExtractor.extract(context, coverUrl)
            if (extracted != null) {
                activeAlbumColors = extracted
            }
        }
    }

    // Nächstes Cover aus der Warteschlange bereits im Hintergrund extrahieren,
    // sodass die App-Farben exakt beim Songwechsel sofort in die neuen Farben übergehen
    LaunchedEffect(nextCoverUrl, settings.accentPreset) {
        if (settings.accentPreset == AccentPreset.DYNAMIC_ALBUM && !nextCoverUrl.isNullOrBlank()) {
            AlbumPaletteExtractor.preload(context, nextCoverUrl)
        }
    }

    val effectiveAlbumColors = immediateAlbumColors ?: activeAlbumColors

    val baseScheme: ColorScheme = remember(
        effectiveAlbumColors,
        settings.accentPreset,
        useDark,
        context,
    ) {
        when {
            settings.accentPreset == AccentPreset.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            !useDark -> {
                if (settings.accentPreset == AccentPreset.DYNAMIC_ALBUM) {
                    effectiveAlbumColors?.toLightColorScheme() ?: buildLightScheme(SpotifyGreen)
                } else {
                    buildLightScheme(Color(settings.accentPreset.colorHex))
                }
            }
            settings.accentPreset == AccentPreset.DYNAMIC_ALBUM -> {
                effectiveAlbumColors?.toDarkColorScheme() ?: DefaultExpressiveDarkScheme
            }
            settings.accentPreset == AccentPreset.SPOTIFY_GREEN -> {
                DefaultExpressiveDarkScheme.copy(
                    primary = SpotifyClassicGreen,
                    onPrimary = Color(0xFF04140A),
                    primaryContainer = Color(0xFF0B4D22),
                    onPrimaryContainer = Color(0xFFB4F8C8),
                    surfaceTint = SpotifyClassicGreen,
                    secondary = Color(0xFF5AE286),
                    onSecondary = Color(0xFF04140A),
                    secondaryContainer = Color(0xFF153621),
                    onSecondaryContainer = Color(0xFFC5FAD5),
                )
            }
            else -> {
                buildSeedDarkScheme(Color(settings.accentPreset.colorHex))
            }
        }
    }

    val target = remember(baseScheme, settings.themeMode, useDark) {
        if (settings.themeMode == ThemeMode.OLED_BLACK && useDark) {
            baseScheme.toOledPitchBlack()
        } else {
            baseScheme
        }
    }

    // Fließende, sichtbare Farbmorphing-Animation (650ms) beim Songwechsel quer durch die ganze App
    val colorScheme = rememberMorphingColorScheme(target)
    val appStrings = remember(settings.appLanguage) {
        AppStrings.forLanguage(settings.appLanguage).also { currentAppStrings = it }
    }

    CompositionLocalProvider(
        LocalAppSettings provides settings,
        LocalAppStrings provides appStrings,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            shapes = ExpressiveShapes,
            typography = ExpressiveTypography,
            content = content,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
