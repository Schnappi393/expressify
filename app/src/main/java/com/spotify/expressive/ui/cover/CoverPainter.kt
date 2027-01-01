@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.cover

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import com.spotify.expressive.domain.model.CoverBackground
import com.spotify.expressive.domain.model.CoverContent
import com.spotify.expressive.domain.model.CoverDesign
import com.spotify.expressive.domain.model.CoverShape
import com.spotify.expressive.domain.model.CoverSymbol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

internal val CoverShape.polygon: RoundedPolygon?
    get() = when (this) {
        CoverShape.NONE -> null
        CoverShape.CIRCLE -> MaterialShapes.Circle
        CoverShape.SQUARE -> MaterialShapes.Square
        CoverShape.COOKIE -> MaterialShapes.Cookie9Sided
        CoverShape.FLOWER -> MaterialShapes.Flower
        CoverShape.CLOVER -> MaterialShapes.Clover4Leaf
        CoverShape.SUNNY -> MaterialShapes.Sunny
        CoverShape.BURST -> MaterialShapes.SoftBurst
        CoverShape.HEART -> MaterialShapes.Heart
        CoverShape.PENTAGON -> MaterialShapes.Pentagon
        CoverShape.GEM -> MaterialShapes.Gem
    }

internal val CoverSymbol.icon: ImageVector
    get() = when (this) {
        CoverSymbol.MUSIC_NOTE -> Icons.Rounded.MusicNote
        CoverSymbol.HEADPHONES -> Icons.Rounded.Headphones
        CoverSymbol.MICROPHONE -> Icons.Rounded.Mic
        CoverSymbol.PIANO -> Icons.Rounded.Piano
        CoverSymbol.HEART -> Icons.Rounded.Favorite
        CoverSymbol.STAR -> Icons.Rounded.Star
        CoverSymbol.BOLT -> Icons.Rounded.Bolt
        CoverSymbol.FLAME -> Icons.Rounded.LocalFireDepartment
        CoverSymbol.SUN -> Icons.Rounded.WbSunny
        CoverSymbol.MOON -> Icons.Rounded.Bedtime
        CoverSymbol.SNOWFLAKE -> Icons.Rounded.AcUnit
        CoverSymbol.FLOWER -> Icons.Rounded.LocalFlorist
        CoverSymbol.TREE -> Icons.Rounded.Park
        CoverSymbol.BEACH -> Icons.Rounded.BeachAccess
        CoverSymbol.PLANE -> Icons.Rounded.Flight
        CoverSymbol.CAR -> Icons.Rounded.DirectionsCar
        CoverSymbol.DUMBBELL -> Icons.Rounded.FitnessCenter
        CoverSymbol.PARTY -> Icons.Rounded.Celebration
        CoverSymbol.COFFEE -> Icons.Rounded.Coffee
        CoverSymbol.GAMEPAD -> Icons.Rounded.SportsEsports
    }

/** Kantenlänge der Zeichenfläche; erst die Leinwand skaliert sie auf die wirkliche Größe. */
private const val UNIT = 1000f
private const val MEASURED_SIZE = 200f

private fun textPaint() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
    typeface = Typeface.create(Typeface.SANS_SERIF, 800, false)
    textSize = MEASURED_SIZE
}

internal fun systemCoverFont(): CoverFont {
    val paint = textPaint()
    val metrics = paint.fontMetrics
    return CoverFont(lineHeight = (metrics.descent - metrics.ascent) / MEASURED_SIZE) { paint.measureText(it) / MEASURED_SIZE }
}

/**
 * Zeichnet ein Cover. Vorschau und Bilddatei benutzen dieselbe Anordnung und skalieren nur die Leinwand, deshalb
 * stimmen sie bis zum Zeilenumbruch überein.
 */
internal class CoverPainter(
    private val design: CoverDesign,
    private val photo: Bitmap?,
    font: CoverFont = systemCoverFont(),
) {
    private val palette = design.palette
    private val lineHeight = font.lineHeight
    private val isPhotoShown = design.content == CoverContent.PHOTO && photo != null
    private val layout = layoutCover(
        design = if (design.content == CoverContent.PHOTO && photo == null) design.copy(content = CoverContent.NONE) else design,
        font = font,
    )

    fun draw(canvas: Canvas, size: Float) = canvas.withScale(size / UNIT, size / UNIT) {
        clipRect(0f, 0f, UNIT, UNIT)
        drawBackground()
        layout.shape?.let { drawShape(it) }
        layout.motif?.let { if (design.content == CoverContent.EMOJI) drawEmoji(it) else drawSymbol(it) }
        layout.text?.let { drawText(it) }
    }

    private fun Canvas.drawBackground() {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.background }
        if (design.background == CoverBackground.GRADIENT) {
            paint.shader = LinearGradient(0f, 0f, UNIT, UNIT, palette.background, palette.backgroundEnd, Shader.TileMode.CLAMP)
        }
        drawRect(0f, 0f, UNIT, UNIT, paint)
        paint.color = palette.pattern
        when (design.background) {
            CoverBackground.SOLID, CoverBackground.GRADIENT -> Unit
            CoverBackground.DOTS -> for (row in 0..10) {
                for (column in 0..10) drawCircle(column * 100f + row % 2 * 50f, row * 100f, 19f, paint)
            }
            CoverBackground.WAVES -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 40f
                for (row in 0..8) {
                    val wave = Path().apply { moveTo(-100f, row * 125f) }
                    repeat(5) {
                        wave.rQuadTo(62.5f, -75f, 125f, 0f)
                        wave.rQuadTo(62.5f, 75f, 125f, 0f)
                    }
                    drawPath(wave, paint)
                }
            }
            CoverBackground.RAYS -> {
                val centerY = ((layout.shape ?: layout.motif)?.centerY ?: 0.5f) * UNIT
                val rays = Path()
                repeat(RAY_COUNT) { ray ->
                    val start = 2 * PI * ray / RAY_COUNT
                    val end = start + PI / RAY_COUNT
                    rays.moveTo(UNIT / 2f, centerY)
                    rays.lineTo(UNIT / 2f + RAY_LENGTH * cos(start).toFloat(), centerY + RAY_LENGTH * sin(start).toFloat())
                    rays.lineTo(UNIT / 2f + RAY_LENGTH * cos(end).toFloat(), centerY + RAY_LENGTH * sin(end).toFloat())
                    rays.close()
                }
                drawPath(rays, paint)
            }
        }
    }

    private fun Canvas.drawShape(box: CoverBox) {
        val path = design.shape.polygon?.toPath()?.apply { transform(box.matrix(sourceSize = 1f)) }
            ?: Path().apply { addRect(0f, 0f, UNIT, UNIT, Path.Direction.CW) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = palette.shape }
        if (isPhotoShown && photo != null) {
            val scale = box.width * UNIT / minOf(photo.width, photo.height)
            paint.shader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(
                    Matrix().apply {
                        setScale(scale, scale)
                        postTranslate(
                            box.centerX * UNIT - photo.width * scale / 2f,
                            box.centerY * UNIT - photo.height * scale / 2f,
                        )
                    },
                )
            }
            // Durchsichtige Stellen des Fotos zeigen die Farbe der Form
            drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.shape })
        }
        drawPath(path, paint)
    }

    /** Ohne Form liegt das Motiv auf dem Hintergrund. */
    private val motifColor get() = if (layout.shape == null) palette.text else palette.onShape

    private fun Canvas.drawSymbol(box: CoverBox) {
        val icon = design.symbol.icon
        val path = Path()
        for (node in icon.root) if (node is VectorPath) path.addPath(node.pathData.toPath().asAndroidPath())
        path.transform(box.matrix(sourceSize = icon.viewportWidth))
        drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = motifColor })
    }

    private fun Canvas.drawEmoji(box: CoverBox) {
        val paint = textPaint().apply { color = motifColor }
        val bounds = Rect().also { paint.getTextBounds(design.emoji, 0, design.emoji.length, it) }
        if (bounds.isEmpty) return
        val scale = box.width * UNIT / max(bounds.width(), bounds.height())
        paint.textSize = MEASURED_SIZE * scale
        drawText(
            design.emoji,
            box.centerX * UNIT - bounds.exactCenterX() * scale,
            box.centerY * UNIT - bounds.exactCenterY() * scale,
            paint,
        )
    }

    private fun Canvas.drawText(text: CoverText) {
        val plate = layout.plate
        if (plate != null) {
            val corner = minOf(70f, (plate.bottom - plate.top) * UNIT / 2f)
            drawRoundRect(
                plate.left * UNIT,
                plate.top * UNIT,
                plate.right * UNIT,
                plate.bottom * UNIT,
                corner,
                corner,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.text },
            )
        }
        val paint = textPaint().apply {
            color = if (plate == null) palette.text else palette.background
            textAlign = Paint.Align.CENTER
            textSize = text.size * UNIT
        }
        text.lines.forEachIndexed { index, line ->
            drawText(line, UNIT / 2f, (text.top + index * lineHeight * text.size) * UNIT - paint.fontMetrics.ascent, paint)
        }
    }

    private fun CoverBox.matrix(sourceSize: Float) = Matrix().apply {
        setScale(width * UNIT / sourceSize, width * UNIT / sourceSize)
        postTranslate(left * UNIT, top * UNIT)
    }

    companion object {
        private const val RAY_COUNT = 14
        private const val RAY_LENGTH = 1600f

        /** Spotify zeigt Cover mit bis zu 640 Pixeln; etwas größer bleibt nach dem Verkleinern alles scharf. */
        private const val IMAGE_SIZE = 1080

        suspend fun render(design: CoverDesign, photo: Bitmap?): Bitmap = withContext(Dispatchers.Default) {
            createBitmap(IMAGE_SIZE, IMAGE_SIZE).also { CoverPainter(design, photo).draw(Canvas(it), IMAGE_SIZE.toFloat()) }
        }
    }
}
