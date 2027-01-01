package com.spotify.expressive.ui.cover

import com.spotify.expressive.domain.model.CoverBackground
import com.spotify.expressive.domain.model.CoverContent
import com.spotify.expressive.domain.model.CoverDesign
import com.spotify.expressive.domain.model.CoverPalette
import com.spotify.expressive.domain.model.CoverShape
import com.spotify.expressive.domain.model.CoverTextPosition
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

class CoverLayoutTest {

    /** Jedes Zeichen ist gut halb so breit wie hoch, ähnlich wie in einer fetten Schrift. */
    private val font = CoverFont(lineHeight = 1.17f) { it.length * 0.58f }

    private val names = listOf(
        "Sommer",
        "Mein großer Mix",
        "Songs, die ich seit Jahren sortieren wollte und nie dazu gekommen bin",
        "Donaudampfschifffahrtsgesellschaftskapitänsmütze",
        "W".repeat(100),
        "夏の夜に聴きたい音楽とドライブのためのプレイリスト二〇二七年版",
        "🎧",
    )

    private fun channel(color: Int, shift: Int): Double {
        val value = (color shr shift and 0xFF) / 255.0
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }

    private fun contrast(first: Int, second: Int): Double {
        val (a, b) = listOf(first, second).map { 0.2126 * channel(it, 16) + 0.7152 * channel(it, 8) + 0.0722 * channel(it, 0) }
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    private fun mixed(from: Int, to: Int, share: Double): Int = listOf(16, 8, 0).sumOf { shift ->
        val start = from shr shift and 0xFF
        (start + ((to shr shift and 0xFF) - start) * share).toInt() shl shift
    }

    @Test
    fun textAndSymbolAreReadableOnEveryPalette() {
        CoverPalette.entries.forEach { palette ->
            val grounds = (0..20).flatMap {
                listOf(
                    mixed(palette.background, palette.backgroundEnd, it / 20.0),
                    mixed(palette.background, palette.pattern, it / 20.0),
                )
            }
            assertTrue("$palette: Text", grounds.minOf { contrast(palette.text, it) } >= 4.5)
            assertTrue("$palette: Symbol auf der Form", contrast(palette.onShape, palette.shape) >= 4.5)
            assertTrue("$palette: Form auf dem Hintergrund", grounds.minOf { contrast(palette.shape, it) } >= 3.0)
            listOf(palette.background, palette.backgroundEnd, palette.pattern, palette.shape, palette.onShape, palette.text)
                .forEach { assertEquals("$palette ist deckend", 0xFF, it ushr 24) }
        }
    }

    @Test
    fun longNamesAreWrappedButNeverCut() {
        names.forEach { name ->
            val text = fitCoverText(name, font, maxWidth = 0.86f, maxHeight = 0.34f, maxSize = 0.13f)
            assertEquals(name.filterNot { it == ' ' }, text.lines.joinToString("").filterNot { it == ' ' })
            assertTrue(name, text.lines.all { font.widthOf(it) * text.size <= 0.8601f })
            assertTrue(name, text.lines.size * font.lineHeight * text.size <= 0.3401f)
        }
    }

    @Test
    fun wordsStayWholeAsLongAsTheyAreReadable() {
        val text = fitCoverText(names[3], font, maxWidth = 0.86f, maxHeight = 0.34f, maxSize = 0.13f)
        assertTrue("${text.size}", text.size > 0.045f)
        val sentence = fitCoverText(names[2], font, maxWidth = 0.86f, maxHeight = 0.34f, maxSize = 0.13f)
        assertEquals(names[2], sentence.lines.joinToString(" "))
    }

    @Test
    fun linesAreBalanced() {
        val text = fitCoverText("Mein großer bunter Mix", font, maxWidth = 0.86f, maxHeight = 0.34f, maxSize = 0.13f)
        assertEquals(listOf("Mein großer", "bunter Mix"), text.lines)
        assertEquals(listOf("Sommer"), fitCoverText("  Sommer \n", font, 0.86f, 0.34f, 0.13f).lines)
    }

    @Test
    fun nothingOverlapsOrLeavesTheCover() {
        forEachCombination { design ->
            val layout = layoutCover(design, font)
            val text = layout.text?.let {
                CoverBox(0f, it.top, 1f, it.top + it.lines.size * it.size * font.lineHeight)
            }
            listOfNotNull(layout.shape, layout.motif, layout.plate, text).forEach { box ->
                assertTrue("$design\n$box", box.left >= -0.0001f && box.top >= -0.0001f && box.right <= 1.0001f && box.bottom <= 1.0001f)
            }
            assertEquals("$design", design.visibleText != null, text != null)
            val plate = layout.plate
            val label = plate ?: text
            if (label != null) {
                layout.motif?.let { assertTrue("Motiv unter dem Text: $design", it.bottom <= label.top || it.top >= label.bottom) }
                if (plate == null) {
                    layout.shape?.let { assertTrue("Form unter dem Text ohne Schild: $design", it.bottom <= label.top || it.top >= label.bottom) }
                } else {
                    val widest = layout.text!!.lines.maxOf(font::widthOf) * layout.text.size
                    assertTrue("Text ragt über das Schild: $design", widest <= plate.width && plate.top < text!!.top && plate.bottom > text.bottom)
                }
            }
            val shape = layout.shape
            layout.motif?.let { motif ->
                if (shape != null) assertTrue("$design", motif.top >= shape.top && motif.bottom <= shape.bottom && motif.width < shape.width)
            }
        }
    }

    @Test
    fun theSizeChangesTheShape() {
        CoverTextPosition.entries.forEach { position ->
            val sizes = listOf(0f, 0.5f, 1f).map { size ->
                layoutCover(CoverDesign(text = "Sommer", textPosition = position, shapeSize = size), font).shape!!.width
            }
            assertTrue("$position: $sizes", sizes[0] < sizes[1] && sizes[1] < sizes[2])
        }
    }

    @Test
    fun blankOrHiddenTextLeavesTheRoomToTheShape() {
        val full = layoutCover(CoverDesign(text = "Sommer", isTextShown = false), font)
        assertNull(full.text)
        assertEquals(full, layoutCover(CoverDesign(text = "  "), font))
        assertTrue(full.shape!!.width > layoutCover(CoverDesign(text = "Sommer"), font).shape!!.width)
    }

    @Test
    fun shufflingKeepsWhatTheUserEntered() {
        var design = CoverDesign(text = "Sommer", content = CoverContent.PHOTO, photoFile = "foto.webp", emoji = "🌊")
        val random = Random(7)
        val seen = HashSet<CoverPalette>()
        repeat(200) {
            val next = design.shuffled(random)
            assertTrue("andere Farben", next.palette != design.palette)
            assertTrue("andere Form", next.shape != design.shape && next.shape != CoverShape.NONE)
            assertEquals(
                listOf("Sommer", CoverContent.PHOTO, "foto.webp", "🌊", true),
                listOf(next.text, next.content, next.photoFile, next.emoji, next.isTextShown),
            )
            assertTrue(next.shapeSize in 0f..1f)
            seen += next.palette
            design = next
        }
        assertEquals(CoverPalette.entries.toSet(), seen)
        assertEquals(CoverContent.SYMBOL, CoverDesign(content = CoverContent.NONE).shuffled(random).content)
    }

    @Test
    fun onlyTheLastCharacterBecomesTheEmoji() {
        assertEquals("🎸", lastCharacterOf("🎧🎸"))
        assertEquals("🏳️‍🌈", lastCharacterOf("🎧🏳️‍🌈"))
        assertEquals("👍🏽", lastCharacterOf("👍🏽 "))
        assertEquals("A", lastCharacterOf("🎧A"))
        assertEquals("", lastCharacterOf(" "))
    }

    @Test
    fun aDesignSurvivesBeingSaved() {
        val design = CoverDesign(text = "„Sommer“ 🌊", photoFile = "a.webp", shapeSize = 0.3f).shuffled(Random(1))
        assertEquals(design, Json.decodeFromString<CoverDesign>(Json.encodeToString(design)))
    }

    private fun forEachCombination(check: (CoverDesign) -> Unit) {
        for (name in names + "") for (position in CoverTextPosition.entries) for (content in CoverContent.entries) {
            for (shape in listOf(CoverShape.NONE, CoverShape.COOKIE)) for (size in listOf(0f, 0.5f, 1f)) {
                check(
                    CoverDesign(
                        background = CoverBackground.SOLID,
                        shape = shape,
                        shapeSize = size,
                        content = content,
                        text = name,
                        textPosition = position,
                    ),
                )
            }
        }
    }
}
