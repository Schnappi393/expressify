package com.spotify.expressive.ui.player

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.spotify.expressive.data.settings.VisualizerColorMode
import com.spotify.expressive.data.settings.VisualizerStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Hält die geglätteten Frequenzbänder des Audio-Visualizers.
 * Die Werte werden pro Frame in-place aktualisiert; nur [frameTick] (gelesen in der Draw-Phase)
 * signalisiert Compose ein Neuzeichnen -> **0 Recompositions** pro Frame.
 */
@Stable
class AudioVisualizerState(barCount: Int) {
    val bands = FloatArray(barCount.coerceIn(8, 128))
    internal val rawFft = FloatArray(OutputMixSpectrum.BAND_COUNT)
    @Volatile internal var lastRealFftRealtimeMs = 0L
    @Volatile internal var lastNonSilentRealtimeMs = 0L

    var frameTick by mutableLongStateOf(0L)
        internal set

    /** Geglättete Bass-Energie (0..1) – z. B. für den Beat-Bounce des Covers. */
    var bassEnergy by mutableFloatStateOf(0f)
        internal set

    /** Geglättete Gesamtaudio-Energie (0..1) – für reaktiven Musik-Glow hinter dem Cover. */
    var audioEnergy by mutableFloatStateOf(0f)
        internal set

    val isUsingRealAudio: Boolean
        get() {
            val now = SystemClock.elapsedRealtime()
            return now - lastRealFftRealtimeMs < 400L && now - lastNonSilentRealtimeMs < 1_500L
        }
}

/**
 * Erzeugt den Visualizer-State. [keepCapturing] hält den Audio-Abgriff offen, während die Anzeige über [enabled]
 * nur vorübergehend ausgeblendet ist (z. B. in der Lyrics-Ansicht):
 * 1. Versucht – sofern `RECORD_AUDIO` erteilt ist – den globalen Output-Mix (`audioSession = 0`) per FFT abzugreifen.
 * 2. Liefert die echte Quelle keine Daten (Berechtigung fehlt / Gerät blockiert / Stille), wird ein
 *    beat-synchrones, organisch animiertes Spektrum erzeugt, damit der Visualizer immer lebendig wirkt.
 */
@Composable
fun rememberAudioVisualizerState(
    enabled: Boolean,
    isPlaying: Boolean,
    barCount: Int,
    sensitivity: Float,
    smoothing: Float,
    hasAudioPermission: Boolean,
    keepCapturing: Boolean = enabled,
    playbackPositionProvider: () -> Long,
): AudioVisualizerState {
    val state = remember(barCount) { AudioVisualizerState(barCount) }
    val currentPositionProvider by rememberUpdatedState(playbackPositionProvider)

    // 1. Echte FFT-Daten vom globalen Output-Mix
    val shouldCapture = (enabled || keepCapturing) && hasAudioPermission
    DisposableEffect(shouldCapture, state) {
        if (!shouldCapture) return@DisposableEffect onDispose { }
        val listener = SpectrumListener { bands, capturedAtMs, isSilent ->
            bands.copyInto(state.rawFft)
            state.lastRealFftRealtimeMs = capturedAtMs
            if (!isSilent) state.lastNonSilentRealtimeMs = capturedAtMs
        }
        OutputMixSpectrum.attach(listener)
        onDispose { OutputMixSpectrum.detach(listener) }
    }

    // 2. Frame-Loop (120Hz): Glättung + Beat-Sync-Fallback, nur Draw-Invalidierung
    LaunchedEffect(enabled, isPlaying, state, sensitivity, smoothing) {
        if (!enabled) return@LaunchedEffect
        val bands = state.bands
        val n = bands.size
        val smooth = smoothing.coerceIn(0f, 0.95f)
        val phases = FloatArray(n) { i -> (i * 2.399963f) % (2f * PI.toFloat()) }
        var idleFrames = 0
        while (true) {
            withFrameNanos { nanos ->
                val useReal = state.isUsingRealAudio
                val t = currentPositionProvider().toFloat() / 1000f
                // Simulierter Beat bei ~118 BPM für den Fallback-Modus
                val beatPhase = (t * (118f / 60f)) % 1f
                val kick = exp(-beatPhase * 7.5f)
                val offBeat = exp(-(((beatPhase + 0.5f) % 1f)) * 11f) * 0.45f

                var bassSum = 0f
                var bassCount = 0
                var totalSum = 0f
                for (i in 0 until n) {
                    val frac = i.toFloat() / max(1, n - 1)
                    val target = if (!isPlaying) {
                        0.02f
                    } else if (useReal) {
                        val raw = state.rawFft
                        val src = frac * (raw.size - 1)
                        val i0 = src.toInt().coerceIn(0, raw.size - 1)
                        val i1 = (i0 + 1).coerceAtMost(raw.size - 1)
                        val f = src - i0
                        val v = raw[i0] * (1f - f) + raw[i1] * f
                        // Höhen leicht anheben, damit das Spektrum ausgeglichen wirkt
                        (v * (0.85f + frac * 0.55f) * sensitivity).coerceIn(0f, 1f)
                    } else {
                        val lowWeight = (1f - frac).pow(2.2f)
                        val wobble = 0.5f + 0.5f * sin(t * (2.2f + frac * 7.5f) + phases[i])
                        val shimmer = 0.5f + 0.5f * sin(t * (5.3f + frac * 13f) + phases[i] * 1.7f)
                        val value = lowWeight * (0.30f + 0.70f * kick) +
                            (1f - lowWeight) * (0.16f + 0.42f * wobble * (0.55f + offBeat)) +
                            0.12f * shimmer * frac
                        (value * 0.82f * sensitivity).coerceIn(0f, 1f)
                    }
                    // Schneller Attack, konfigurierbarer Release (Glättung)
                    val prev = bands[i]
                    bands[i] = if (target > prev) {
                        prev + (target - prev) * (1f - smooth * 0.55f)
                    } else {
                        prev * smooth + target * (1f - smooth)
                    }
                    totalSum += bands[i]
                    if (frac < 0.22f) {
                        bassSum += bands[i]
                        bassCount++
                    }
                }
                val rawBass = if (bassCount > 0) bassSum / bassCount else 0f
                state.bassEnergy = if (rawBass > state.bassEnergy) {
                    state.bassEnergy * 0.25f + rawBass * 0.75f
                } else {
                    state.bassEnergy * 0.82f + rawBass * 0.18f
                }

                val avgTotal = if (n > 0) totalSum / n else 0f
                state.audioEnergy = if (avgTotal > state.audioEnergy) {
                    state.audioEnergy * 0.35f + avgTotal * 0.65f
                } else {
                    state.audioEnergy * 0.85f + avgTotal * 0.15f
                }

                if (!isPlaying) idleFrames++ else idleFrames = 0
                state.frameTick = nanos
            }
            // Bei Pause nach dem Ausklingen keine Frames mehr verbrauchen
            if (!isPlaying && idleFrames > 90) {
                break
            }
        }
    }

    return state
}

/**
 * **Audio-Visualizer hinter dem Cover-Art** in 4 Stilen und 3 Farbmodi.
 * [coverHalfSizeFraction] = halbe Cover-Kantenlänge relativ zur Canvas-Breite, gelesen beim Zeichnen.
 */
@Composable
fun CoverAudioVisualizer(
    state: AudioVisualizerState,
    style: VisualizerStyle,
    colorMode: VisualizerColorMode,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    coverHalfSizeFraction: () -> Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        // Lesen von frameTick -> nur Draw-Invalidierung
        @Suppress("UNUSED_VARIABLE")
        val tick = state.frameTick
        val bands = state.bands
        val n = bands.size
        if (n == 0 || size.minDimension <= 0f) return@Canvas
        val center = Offset(size.width / 2f, size.height / 2f)
        val half = size.width * coverHalfSizeFraction()
        val maxExtent = (size.minDimension / 2f - half).coerceAtLeast(8f)

        fun colorAt(frac: Float, alpha: Float): Color = when (colorMode) {
            VisualizerColorMode.ALBUM_DYNAMIC -> {
                val c = if (frac < 0.5f) lerp(primaryColor, secondaryColor, frac * 2f) else lerp(secondaryColor, tertiaryColor, (frac - 0.5f) * 2f)
                c.copy(alpha = alpha)
            }
            VisualizerColorMode.NEON_SPECTRUM -> Color.hsv((frac * 300f + 180f) % 360f, 0.85f, 1f, alpha)
            VisualizerColorMode.MONOCHROME_GLOW -> Color.White.copy(alpha = alpha)
        }

        when (style) {
            VisualizerStyle.NONE -> Unit
            VisualizerStyle.RADIAL_SPECTRUM -> drawRadialSpectrum(bands, center, half * 1.06f, maxExtent, ::colorAt)
            VisualizerStyle.SOUND_WAVE_AURA -> drawSoundWaveAura(bands, center, half * 1.02f, maxExtent, ::colorAt)
            VisualizerStyle.NEON_HALO_BARS -> drawNeonHaloBars(bands, center, half, maxExtent, ::colorAt)
            VisualizerStyle.BASS_PULSE_ORBS -> drawBassPulseOrbs(bands, state.bassEnergy, center, half, maxExtent, ::colorAt)
        }
    }
}

private inline fun DrawScope.drawRadialSpectrum(
    bands: FloatArray,
    center: Offset,
    innerRadius: Float,
    maxExtent: Float,
    colorAt: (Float, Float) -> Color,
) {
    val total = bands.size * 2
    val halfCount = total / 2
    val strokeW = (2f * PI.toFloat() * innerRadius / total * 0.55f).coerceIn(2f, 14f)
    for (i in 0 until total) {
        // Symmetrisch: linke und rechte Hälfte spiegeln die Bänder (Bass oben, Höhen unten)
        val mirrored = if (i < halfCount) i else total - 1 - i
        val frac = mirrored.toFloat() / max(1, halfCount - 1)
        val v = bands[(frac * (bands.size - 1)).toInt().coerceIn(0, bands.size - 1)]
        val angle = (i.toFloat() / total) * 2f * PI.toFloat() - PI.toFloat() / 2f
        val len = 4f + v * maxExtent * 0.95f
        val dx = cos(angle)
        val dy = sin(angle)
        val start = Offset(center.x + dx * innerRadius, center.y + dy * innerRadius)
        val end = Offset(center.x + dx * (innerRadius + len), center.y + dy * (innerRadius + len))
        // Glow-Schicht + Kern
        drawLine(colorAt(frac, 0.22f * (0.4f + v)), start, end, strokeWidth = strokeW * 2.4f, cap = StrokeCap.Round)
        drawLine(colorAt(frac, 0.55f + 0.45f * v), start, end, strokeWidth = strokeW, cap = StrokeCap.Round)
    }
}

private inline fun DrawScope.drawSoundWaveAura(
    bands: FloatArray,
    center: Offset,
    baseRadius: Float,
    maxExtent: Float,
    colorAt: (Float, Float) -> Color,
) {
    val points = 120
    for (layer in 2 downTo 0) {
        val path = Path()
        val layerScale = 1f - layer * 0.28f
        for (p in 0..points) {
            val angle = (p.toFloat() / points) * 2f * PI.toFloat()
            val bandPos = abs(((p.toFloat() / points) * 2f) - 1f) // gespiegelt
            val src = (1f - bandPos) * (bands.size - 1)
            val i0 = src.toInt().coerceIn(0, bands.size - 1)
            val i1 = (i0 + 1).coerceAtMost(bands.size - 1)
            val f = src - i0
            val v = bands[i0] * (1f - f) + bands[i1] * f
            val r = baseRadius + v * maxExtent * 0.9f * layerScale + layer * 6f
            val x = center.x + cos(angle - PI.toFloat() / 2f) * r
            val y = center.y + sin(angle - PI.toFloat() / 2f) * r
            if (p == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        val frac = layer / 2f
        drawPath(
            path = path,
            brush = Brush.radialGradient(
                colors = listOf(colorAt(frac, 0.0f), colorAt(frac, 0.30f - layer * 0.07f)),
                center = center,
                radius = baseRadius + maxExtent,
            ),
        )
        drawPath(path = path, color = colorAt(frac, 0.75f - layer * 0.2f), style = Stroke(width = 3f + (2 - layer) * 1.5f))
    }
}

private inline fun DrawScope.drawNeonHaloBars(
    bands: FloatArray,
    center: Offset,
    half: Float,
    maxExtent: Float,
    colorAt: (Float, Float) -> Color,
) {
    val perSide = (bands.size / 2).coerceAtLeast(6)
    val gap = half * 2f / perSide
    val strokeW = (gap * 0.52f).coerceIn(2f, 16f)
    val inset = half * 0.12f
    for (side in 0 until 4) {
        for (j in 0 until perSide) {
            // Symmetrisch je Kante: Mitte = Bass, Ränder = Höhen
            val centered = abs((j + 0.5f) / perSide * 2f - 1f)
            val bandIdx = (centered * (bands.size - 1)).toInt().coerceIn(0, bands.size - 1)
            val v = bands[bandIdx]
            val along = -half + inset + (j + 0.5f) * ((half - inset) * 2f / perSide)
            val len = 3f + v * maxExtent * 0.92f
            val start = when (side) {
                0 -> Offset(center.x + along, center.y - half)
                1 -> Offset(center.x + half, center.y + along)
                2 -> Offset(center.x - along, center.y + half)
                else -> Offset(center.x - half, center.y - along)
            }
            val end = when (side) {
                0 -> Offset(start.x, start.y - len)
                1 -> Offset(start.x + len, start.y)
                2 -> Offset(start.x, start.y + len)
                else -> Offset(start.x - len, start.y)
            }
            val frac = centered
            drawLine(colorAt(frac, 0.20f + 0.25f * v), start, end, strokeWidth = strokeW * 2.6f, cap = StrokeCap.Round)
            drawLine(colorAt(frac, 0.65f + 0.35f * v), start, end, strokeWidth = strokeW, cap = StrokeCap.Round)
        }
    }
}

private inline fun DrawScope.drawBassPulseOrbs(
    bands: FloatArray,
    bassEnergy: Float,
    center: Offset,
    half: Float,
    maxExtent: Float,
    colorAt: (Float, Float) -> Color,
) {
    val baseR = half * 1.05f
    // Konzentrische Bass-Ringe
    for (ring in 0 until 4) {
        val r = baseR + ring * maxExtent * 0.22f + bassEnergy * maxExtent * 0.55f
        val alpha = (0.42f - ring * 0.09f) * (0.35f + bassEnergy)
        drawCircle(color = colorAt(ring / 3f, alpha.coerceIn(0f, 1f)), radius = r, center = center, style = Stroke(width = 6f - ring))
    }
    // Weicher Glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(colorAt(0f, 0.38f * (0.3f + bassEnergy)), Color.Transparent),
            center = center,
            radius = baseR + maxExtent,
        ),
        radius = baseR + maxExtent,
        center = center,
    )
    // Orbitierende Energie-Orbs, Größe nach Frequenzband
    val orbCount = 8
    val time = (SystemClock.elapsedRealtime() % 60_000L) / 1000f
    for (o in 0 until orbCount) {
        val bandIdx = ((o.toFloat() / orbCount) * (bands.size - 1)).toInt()
        val v = bands[bandIdx]
        val angle = time * (0.35f + o * 0.04f) + o * (2f * PI.toFloat() / orbCount)
        val r = baseR + maxExtent * (0.35f + 0.45f * v)
        val pos = Offset(center.x + cos(angle) * r, center.y + sin(angle) * r)
        val orbR = 4f + v * maxExtent * 0.22f
        drawCircle(color = colorAt(o.toFloat() / orbCount, 0.25f), radius = orbR * 2.2f, center = pos)
        drawCircle(color = colorAt(o.toFloat() / orbCount, 0.85f), radius = orbR, center = pos)
    }
}
