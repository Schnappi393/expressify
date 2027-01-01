package com.spotify.expressive.ui.cover

import com.spotify.expressive.domain.model.CoverContent
import com.spotify.expressive.domain.model.CoverDesign
import com.spotify.expressive.domain.model.CoverShape
import com.spotify.expressive.domain.model.CoverTextPosition
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.min

/** Rechteck auf dem Cover; alle Angaben sind Anteile seiner Kantenlänge. */
internal data class CoverBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    companion object {
        /** Waagerecht mittiges Quadrat. */
        fun square(centerY: Float, size: Float) =
            CoverBox(0.5f - size / 2f, centerY - size / 2f, 0.5f + size / 2f, centerY + size / 2f)
    }
}

/** @property top Oberkante der ersten Zeile. */
internal data class CoverText(val lines: List<String>, val size: Float, val top: Float)

/** Maße der Schrift bei Schriftgröße 1. Merkt sich die Breiten, weil beim Anpassen viele Zeilen mehrfach vorkommen. */
internal class CoverFont(val lineHeight: Float, private val measure: (String) -> Float) {
    private val widths = HashMap<String, Float>()
    fun widthOf(text: String): Float = widths.getOrPut(text) { measure(text) }
}

/** Anordnung, bei der Text und Motiv sich nie überdecken und nichts über den Rand ragt. */
internal data class CoverLayout(
    /** Bei einem Foto ohne Form das ganze Cover. */
    val shape: CoverBox?,
    /** Symbol oder Emoji. */
    val motif: CoverBox?,
    val text: CoverText?,
    /** Schild unter dem Text, wenn er auf der Form oder einem Foto liegt; sonst wäre er dort nicht sicher lesbar. */
    val plate: CoverBox?,
)

private const val MARGIN = 0.07f
private const val SUBJECT_MARGIN = 0.06f
private const val GAP = 0.05f
private const val PLATE_PADDING = 0.035f
private const val SMALLEST_MOTIF = 0.07f

internal fun layoutCover(design: CoverDesign, font: CoverFont): CoverLayout {
    val hasShape = design.shape != CoverShape.NONE
    val isPhotoOnly = !hasShape && design.content == CoverContent.PHOTO
    val hasMotif = design.content == CoverContent.SYMBOL || design.content == CoverContent.EMOJI && design.emoji.isNotBlank()
    val isInMiddle = design.textPosition == CoverTextPosition.MIDDLE
    val isOnPlate = isPhotoOnly || hasShape && isInMiddle
    val padding = if (isOnPlate) PLATE_PADDING else 0f

    val isTextAlone = !hasShape && !isPhotoOnly && !hasMotif
    val text = design.visibleText?.let {
        fitCoverText(
            text = it,
            font = font,
            maxWidth = 1f - 2f * (MARGIN + padding),
            maxHeight = if (isTextAlone) 1f - 2f * MARGIN else 0.34f,
            maxSize = if (isTextAlone) 0.2f else 0.13f,
        )
    }
    val textHeight = text?.let { it.lines.size * it.size * font.lineHeight } ?: 0f
    val sizeShare = design.shapeSize.coerceIn(0f, 1f)

    // Ohne Form steht das Motiv direkt über dem Text, beide zusammen in der Mitte
    if (text != null && isInMiddle && !hasShape && hasMotif) {
        val motifSize = (1f - 2f * SUBJECT_MARGIN - GAP - textHeight) * between(0.4f, 0.95f, sizeShare)
        val top = (1f - motifSize - GAP - textHeight) / 2f
        return CoverLayout(
            shape = null,
            motif = CoverBox.square(centerY = top + motifSize / 2f, size = motifSize),
            text = text.copy(top = top + motifSize + GAP),
            plate = null,
        )
    }

    val textTop = when (design.textPosition) {
        CoverTextPosition.TOP -> MARGIN + padding
        CoverTextPosition.MIDDLE -> (1f - textHeight) / 2f
        CoverTextPosition.BOTTOM -> 1f - MARGIN - padding - textHeight
    }
    val subjectTop = if (text != null && design.textPosition == CoverTextPosition.TOP) textTop + textHeight + GAP else SUBJECT_MARGIN
    val subjectBottom = if (text != null && design.textPosition == CoverTextPosition.BOTTOM) textTop - GAP else 1f - SUBJECT_MARGIN
    val subjectCenter = (subjectTop + subjectBottom) / 2f
    val subjectRoom = subjectBottom - subjectTop

    val shape = when {
        isPhotoOnly -> CoverBox(0f, 0f, 1f, 1f)
        hasShape -> CoverBox.square(subjectCenter, subjectRoom * between(if (isInMiddle) 0.7f else 0.45f, 1f, sizeShare))
        else -> null
    }
    val motif = when {
        !hasMotif -> null
        shape == null -> CoverBox.square(subjectCenter, subjectRoom * between(0.4f, 0.95f, sizeShare))
        text != null && isOnPlate -> {
            val room = textTop - padding - shape.top
            CoverBox.square(shape.top + room * 0.56f, min(shape.width * 0.5f, room * 0.7f)).takeIf { it.width >= SMALLEST_MOTIF }
        }
        else -> CoverBox.square(shape.centerY, shape.width * 0.5f)
    }
    val plate = if (text != null && isOnPlate) {
        val halfWidth = text.lines.maxOf(font::widthOf) * text.size / 2f + 1.6f * padding
        CoverBox(
            left = (0.5f - halfWidth).coerceAtLeast(MARGIN / 2f),
            top = textTop - padding,
            right = (0.5f + halfWidth).coerceAtMost(1f - MARGIN / 2f),
            bottom = textTop + textHeight + padding,
        )
    } else {
        null
    }
    return CoverLayout(shape = shape, motif = motif, text = text?.copy(top = textTop), plate = plate)
}

private fun between(min: Float, max: Float, share: Float): Float = min + (max - min) * share

/** Erst darunter werden lange Wörter getrennt statt noch weiter verkleinert. */
private const val LARGEST_BROKEN_SIZE = 0.055f
private val WHITESPACE = Regex("\\s+")

/** Größte Schrift, in der [text] vollständig Platz hat; kürzt nie. Die Zeilen werden möglichst gleich lang. */
internal fun fitCoverText(text: String, font: CoverFont, maxWidth: Float, maxHeight: Float, maxSize: Float): CoverText {
    val segments = text.trim().replace(WHITESPACE, " ").split(BreakIterator.getLineInstance(Locale.ROOT))
    var size = maxSize
    while (true) {
        val mayBreakWords = size <= LARGEST_BROKEN_SIZE
        val lines = wrapLines(segments, font, maxWidth / size, mayBreakWords)
        if (lines != null && lines.size * font.lineHeight * size <= maxHeight) {
            return CoverText(balanceLines(lines, segments, font, maxWidth / size, mayBreakWords), size, top = 0f)
        }
        size *= 0.95f
    }
}

/** Dieselbe Zeilenzahl in der schmalsten möglichen Spalte; so bleibt kein einzelnes Wort allein am Ende stehen. */
private fun balanceLines(
    lines: List<String>,
    segments: List<String>,
    font: CoverFont,
    maxWidth: Float,
    mayBreakWords: Boolean,
): List<String> {
    if (lines.size < 2) return lines
    var best = lines
    var tooNarrow = 0f
    var wideEnough = maxWidth
    repeat(10) {
        val width = (tooNarrow + wideEnough) / 2f
        val candidate = wrapLines(segments, font, width, mayBreakWords)
        if (candidate != null && candidate.size <= lines.size) {
            best = candidate
            wideEnough = width
        } else {
            tooNarrow = width
        }
    }
    return best
}

/** `null`, wenn ein Wort allein schon zu breit ist und nicht getrennt werden darf. */
private fun wrapLines(segments: List<String>, font: CoverFont, maxWidth: Float, mayBreakWords: Boolean): List<String>? {
    val lines = ArrayList<String>()
    var line = ""
    for (segment in segments) {
        if (font.widthOf((line + segment).trimEnd()) <= maxWidth) {
            line += segment
            continue
        }
        if (line.isNotBlank()) lines += line.trimEnd()
        line = segment
        if (font.widthOf(segment.trimEnd()) <= maxWidth) continue
        if (!mayBreakWords) return null
        line = ""
        for (character in segment.split(BreakIterator.getCharacterInstance(Locale.ROOT))) {
            if (line.isNotEmpty() && font.widthOf((line + character).trimEnd()) > maxWidth) {
                lines += line
                line = ""
            }
            line += character
        }
    }
    if (line.isNotBlank()) lines += line.trimEnd()
    return lines
}

private fun String.split(boundaries: BreakIterator): List<String> {
    boundaries.setText(this)
    return generateSequence(0) { boundaries.next().takeIf { it != BreakIterator.DONE } }
        .zipWithNext { start, end -> substring(start, end) }
        .toList()
}

/** Das zuletzt eingegebene sichtbare Zeichen; ein Emoji aus mehreren Teilen bleibt ganz. */
internal fun lastCharacterOf(text: String): String =
    text.filterNot(Char::isWhitespace).split(BreakIterator.getCharacterInstance(Locale.ROOT)).lastOrNull().orEmpty()
