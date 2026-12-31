package com.spotify.expressive.ui.player

import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow

/** Empfängt das normalisierte Spektrum (0..1 je Band). Läuft auf dem Audio-Thread, nicht auf dem Main-Thread. */
internal fun interface SpectrumListener {
    fun onSpectrum(bands: FloatArray, capturedAtMs: Long, isSilent: Boolean)
}

/**
 * Gemeinsamer FFT-Abgriff des globalen Ausgabe-Mixes (`audioSession = 0`) für alle Visualizer der App.
 *
 * Das An- und Abkoppeln eines Effekts am Ausgabe-Mix lässt manche Geräte den Audio-Pfad neu aufbauen, was als
 * kurzer Aussetzer in der Musik hörbar ist. Deshalb gibt es genau eine Instanz, die beim Wechsel zwischen Cover,
 * Lyrics und Desk-Modus bestehen bleibt und erst einige Zeit nach dem letzten Nutzer freigegeben wird.
 */
internal object OutputMixSpectrum {

    const val BAND_COUNT = 128
    private const val MAX_CAPTURE_SIZE = 1024
    private const val RELEASE_DELAY_MS = 45_000L
    private const val SILENCE_THRESHOLD = 0.6f

    private val handler: Handler by lazy {
        Handler(HandlerThread("output-mix-spectrum").apply { start() }.looper)
    }
    private val releaseTask = Runnable { release() }

    // Ausschließlich auf dem Handler-Thread verändert
    private var visualizer: Visualizer? = null
    private val listeners = LinkedHashSet<SpectrumListener>()

    private val bands = FloatArray(BAND_COUNT)
    private var binStarts = IntArray(0)
    private var binEnds = IntArray(0)
    private var binsForSize = 0

    fun attach(listener: SpectrumListener) {
        handler.post {
            handler.removeCallbacks(releaseTask)
            listeners += listener
            if (visualizer == null) visualizer = createVisualizer()
        }
    }

    fun detach(listener: SpectrumListener) {
        handler.post {
            listeners -= listener
            if (listeners.isEmpty()) {
                handler.removeCallbacks(releaseTask)
                handler.postDelayed(releaseTask, RELEASE_DELAY_MS)
            }
        }
    }

    private fun release() {
        if (listeners.isNotEmpty()) return
        val active = visualizer ?: return
        visualizer = null
        runCatching { active.enabled = false }
        runCatching { active.release() }
    }

    private fun createVisualizer(): Visualizer? {
        var created: Visualizer? = null
        return runCatching {
            Visualizer(0).apply {
                created = this
                val range = Visualizer.getCaptureSizeRange()
                captureSize = min(MAX_CAPTURE_SIZE, range[1]).coerceAtLeast(range[0])
                setDataCaptureListener(captureListener, Visualizer.getMaxCaptureRate(), false, true)
                enabled = true
            }
        }.onFailure { error ->
            runCatching { created?.release() }
            DiagnosticsLogger.logInfo(
                category = LogCategory.SYSTEM,
                message = "Audio-Visualizer: globaler Output-Mix nicht verfügbar (${error.javaClass.simpleName}) – nutze Beat-Sync-Modus",
            )
        }.getOrNull()
    }

    private val captureListener = object : Visualizer.OnDataCaptureListener {
        override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit

        override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
            if (fft == null || fft.size < 4 || listeners.isEmpty()) return
            val total = computeBands(fft)
            val now = SystemClock.elapsedRealtime()
            listeners.forEach { it.onSpectrum(bands, now, isSilent = total <= SILENCE_THRESHOLD) }
        }
    }

    private fun computeBands(fft: ByteArray): Float {
        val n = fft.size / 2
        if (binsForSize != n) prepareBins(n)
        var total = 0f
        for (b in 0 until BAND_COUNT) {
            var peak = 0f
            for (k in binStarts[b] until binEnds[b]) {
                val mag = hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())
                if (mag > peak) peak = mag
            }
            val db = if (peak > 0f) (20f * ln(peak) / ln(10f)) else 0f
            val normalized = (db / 42f).coerceIn(0f, 1f)
            bands[b] = normalized
            total += normalized
        }
        return total
    }

    /** Logarithmisches Binning: Tiefe Frequenzen bekommen mehr Bänder (wie das menschliche Gehör). */
    private fun prepareBins(n: Int) {
        binStarts = IntArray(BAND_COUNT)
        binEnds = IntArray(BAND_COUNT)
        for (b in 0 until BAND_COUNT) {
            val startFrac = (b.toFloat() / BAND_COUNT).pow(2.1f)
            val endFrac = ((b + 1).toFloat() / BAND_COUNT).pow(2.1f)
            val start = (1 + startFrac * (n - 2)).toInt().coerceIn(1, n - 1)
            binStarts[b] = start
            binEnds[b] = (1 + endFrac * (n - 2)).toInt().coerceIn(start + 1, n)
        }
        binsForSize = n
    }
}
