package com.spotify.expressive.domain.model

import kotlinx.serialization.Serializable
import kotlin.random.Random

private const val OPAQUE = 0xFF shl 24

/**
 * Farben eines Covers in Tonwerten nach Material 3, als RGB angegeben und als ARGB lesbar. [text] ist auf
 * [background], [backgroundEnd] und [pattern] gut zu lesen, [onShape] auf [shape].
 */
enum class CoverPalette(background: Int, backgroundEnd: Int, pattern: Int, shape: Int, onShape: Int, text: Int) {
    /** Die Farben der App. */
    EXPRESSIFY(0x101114, 0x0E6B32, 0x26292E, 0x1ED760, 0x07080A, 0xF2F3F5),

    CORAL(0xFED3CB, 0xFECF99, 0xFEB8AC, 0xC73839, 0xFFF8F6, 0x4E1212),
    HONEY(0xFCDD7E, 0xFFB467, 0xF7C554, 0x963F0C, 0xFFF6DF, 0x361E08),
    MINT(0xB4EFD4, 0x88D9E2, 0x92DEBD, 0x00614F, 0xE6FFF3, 0x00281F),
    SKY(0xB6E3FE, 0xC2C1FF, 0x94D1F5, 0x0B5FC9, 0xF5FAFE, 0x052451),
    LILAC(0xE6D2FF, 0xFFB8D8, 0xD9B9FE, 0x793CC3, 0xFBF8FE, 0x311851),

    NIGHT(0x1B1B4D, 0x5A308F, 0x282A63, 0xF9CB66, 0x1C2052, 0xEAEDFF),
    OCEAN(0x003245, 0x005F5C, 0x004458, 0x67E2DA, 0x002B34, 0xD9F6F8),
    FOREST(0x0F301F, 0x375923, 0x1A4029, 0xBCDF52, 0x132B0D, 0xEBF5D0),
    BERRY(0x61183B, 0x782B89, 0x7B214D, 0xFFB7BB, 0x540A30, 0xFFECF2),
    EMBER(0x3C1D16, 0x8E3121, 0x512A21, 0xFFB869, 0x3C1A09, 0xFFEED8),
    ;

    val background: Int = background or OPAQUE

    /** Zweite Farbe des Verlaufs. */
    val backgroundEnd: Int = backgroundEnd or OPAQUE

    /** Punkte, Wellen und Strahlen auf [background]. */
    val pattern: Int = pattern or OPAQUE
    val shape: Int = shape or OPAQUE
    val onShape: Int = onShape or OPAQUE
    val text: Int = text or OPAQUE
}

enum class CoverBackground { SOLID, GRADIENT, DOTS, WAVES, RAYS }

enum class CoverShape { NONE, CIRCLE, SQUARE, COOKIE, FLOWER, CLOVER, SUNNY, BURST, HEART, PENTAGON, GEM }

enum class CoverContent { NONE, SYMBOL, EMOJI, PHOTO }

enum class CoverSymbol {
    MUSIC_NOTE,
    HEADPHONES,
    MICROPHONE,
    PIANO,
    HEART,
    STAR,
    BOLT,
    FLAME,
    SUN,
    MOON,
    SNOWFLAKE,
    FLOWER,
    TREE,
    BEACH,
    PLANE,
    CAR,
    DUMBBELL,
    PARTY,
    COFFEE,
    GAMEPAD,
}

enum class CoverTextPosition { TOP, MIDDLE, BOTTOM }

/** Alles, was ein selbst gestaltetes Playlist-Cover ausmacht. */
@Serializable
data class CoverDesign(
    val palette: CoverPalette = CoverPalette.EXPRESSIFY,
    val background: CoverBackground = CoverBackground.GRADIENT,
    val shape: CoverShape = CoverShape.COOKIE,
    /** 0 bis 1 zwischen der kleinsten und der größten Form, die neben dem Text Platz hat. */
    val shapeSize: Float = 0.75f,
    val content: CoverContent = CoverContent.SYMBOL,
    val symbol: CoverSymbol = CoverSymbol.MUSIC_NOTE,
    val emoji: String = "🎧",
    /** Name der vorbereiteten Fotodatei. */
    val photoFile: String? = null,
    val isTextShown: Boolean = true,
    val text: String = "",
    val textPosition: CoverTextPosition = CoverTextPosition.BOTTOM,
) {
    val visibleText: String? get() = text.trim().takeIf { isTextShown && it.isNotEmpty() }

    /** Andere Farben, Form und Anordnung. Text, eigenes Emoji und eigenes Foto bleiben, wie sie sind. */
    fun shuffled(random: Random = Random.Default): CoverDesign = copy(
        palette = (CoverPalette.entries - palette).random(random),
        background = CoverBackground.entries.random(random),
        shape = (CoverShape.entries - CoverShape.NONE - shape).random(random),
        shapeSize = 0.5f + random.nextFloat() / 2f,
        content = if (content == CoverContent.NONE) CoverContent.SYMBOL else content,
        symbol = (CoverSymbol.entries - symbol).random(random),
        textPosition = CoverTextPosition.entries.random(random),
    )
}
