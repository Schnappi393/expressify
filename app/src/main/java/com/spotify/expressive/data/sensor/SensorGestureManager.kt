package com.spotify.expressive.data.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.spotify.expressive.data.settings.AppSettings
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.model.PlayerUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Akkuschonender, Lifecycle- und Playback-bewusster Sensor-Gesten-Manager:
 * - **Flip-to-Pause**: Erkennt den stabilen Übergang von Display nach oben (`z > 5 m/s²`) zu
 *   flach Display nach unten (`z < -8.5 m/s²` für >= 600ms, abgesichert gegen Hosentaschen-Fehlauslösungen
 *   über vorherigen Face-Up-Zustand + optionalen Näherungssensor) und pausiert genau 1× mit Haptik.
 * - **Shake-to-Skip**: Isoliert per Tiefpassfilter die lineare Beschleunigung ohne Schwerkraft,
 *   löst oberhalb des gewählten Schwellenwerts (2.0g / 2.6g / 3.3g) `skipNext()` mit Haptik aus und
 *   erzwingt einen strengen Cooldown von 1500ms gegen Mehrfach-Skips.
 * - **Zero-Drain**: Listener werden nur registriert, wenn mindestens eine Geste aktiv ist UND gerade
 *   Wiedergabe läuft. Sobald pausiert oder deaktiviert wird, erfolgt sofort `unregisterListener`.
 */
class SensorGestureManager(
    context: Context,
    private val settingsFlow: StateFlow<AppSettings>,
    private val playerStateFlow: StateFlow<PlayerUiState>,
    private val scope: CoroutineScope,
    private val onFlipPause: () -> Unit,
    private val onShakeSkipNext: () -> Unit,
) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gravitySensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val proximitySensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    @Volatile
    private var isRegistered = false

    @Volatile
    private var activeFlipEnabled = false

    @Volatile
    private var activeShakeEnabled = false

    @Volatile
    private var activeShakeThresholdG = 2.6f

    @Volatile
    private var activeHapticsEnabled = true

    // Flip-to-Pause Zustand
    private var wasFaceUp = false
    private var faceDownStartRealtimeMs = 0L
    private var flipTriggeredWhileDown = false
    private var isProximityNear = false
    private var wasProximityNearWhileFaceUp = false

    // Shake-to-Skip Zustand (Tiefpass-Schwerkraft-Isolation)
    private val gravity = FloatArray(3)
    private var accelSamplesSeen = 0
    private var lastShakeTriggerRealtimeMs = 0L

    private data class SensorConfig(
        val flipEnabled: Boolean,
        val shakeEnabled: Boolean,
        val shakeThresholdG: Float,
        val hapticsEnabled: Boolean,
        val isPlaying: Boolean,
    )

    init {
        scope.launch {
            combine(settingsFlow, playerStateFlow) { settings, player ->
                SensorConfig(
                    flipEnabled = settings.flipToPauseEnabled,
                    shakeEnabled = settings.shakeToSkipEnabled,
                    shakeThresholdG = settings.shakeSensitivity.gThreshold,
                    hapticsEnabled = settings.hapticFeedbackEnabled,
                    isPlaying = player.isPlaying,
                )
            }
                .distinctUntilChanged()
                .collect { cfg ->
                    activeFlipEnabled = cfg.flipEnabled
                    activeShakeEnabled = cfg.shakeEnabled
                    activeShakeThresholdG = cfg.shakeThresholdG
                    activeHapticsEnabled = cfg.hapticsEnabled

                    val shouldListen = (cfg.flipEnabled || cfg.shakeEnabled) && cfg.isPlaying
                    if (shouldListen) {
                        ensureRegistered(needFlip = cfg.flipEnabled, needShake = cfg.shakeEnabled)
                    } else {
                        unregisterAll()
                    }
                }
        }
    }

    @Synchronized
    private fun ensureRegistered(needFlip: Boolean, needShake: Boolean) {
        val sm = sensorManager ?: return
        if (isRegistered) {
            // Re-register sauber, falls z. B. Flip erst nachträglich aktiviert wurde
            sm.unregisterListener(this)
            isRegistered = false
        }

        resetTrackingState()

        var anyRegistered = false
        if (needShake && accelerometer != null) {
            anyRegistered = sm.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME) || anyRegistered
        }
        if (needFlip) {
            val orientationSensor = gravitySensor ?: accelerometer
            if (orientationSensor != null && (!needShake || orientationSensor !== accelerometer)) {
                anyRegistered = sm.registerListener(this, orientationSensor, SensorManager.SENSOR_DELAY_UI) || anyRegistered
            } else if (orientationSensor === accelerometer && needShake && accelerometer != null) {
                anyRegistered = true
            }
            if (proximitySensor != null) {
                sm.registerListener(this, proximitySensor, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }

        isRegistered = anyRegistered
        if (isRegistered) {
            DiagnosticsLogger.logInfo(
                LogCategory.SYSTEM,
                "Sensor-Gesten aktiviert (Flip=$needFlip, Shake=$needShake, Schwelle=${activeShakeThresholdG}g)",
            )
        }
    }

    @Synchronized
    private fun unregisterAll() {
        if (!isRegistered) return
        sensorManager?.unregisterListener(this)
        isRegistered = false
        resetTrackingState()
    }

    private fun resetTrackingState() {
        wasFaceUp = false
        faceDownStartRealtimeMs = 0L
        flipTriggeredWhileDown = false
        isProximityNear = false
        wasProximityNearWhileFaceUp = false
        gravity[0] = 0f
        gravity[1] = 0f
        gravity[2] = 0f
        accelSamplesSeen = 0
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                val maxRange = (proximitySensor?.maximumRange ?: 5f).coerceAtMost(5f)
                isProximityNear = event.values[0] < maxRange
                if (wasFaceUp && !isProximityNear) {
                    wasProximityNearWhileFaceUp = false
                }
            }

            Sensor.TYPE_GRAVITY -> {
                if (activeFlipEnabled) {
                    processFlipOrientation(event.values[0], event.values[1], event.values[2])
                }
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val ax = event.values[0]
                val ay = event.values[1]
                val az = event.values[2]

                if (accelSamplesSeen == 0) {
                    gravity[0] = ax
                    gravity[1] = ay
                    gravity[2] = az
                } else {
                    gravity[0] = GRAVITY_ALPHA * gravity[0] + (1f - GRAVITY_ALPHA) * ax
                    gravity[1] = GRAVITY_ALPHA * gravity[1] + (1f - GRAVITY_ALPHA) * ay
                    gravity[2] = GRAVITY_ALPHA * gravity[2] + (1f - GRAVITY_ALPHA) * az
                }
                accelSamplesSeen++

                if (activeFlipEnabled && gravitySensor == null) {
                    processFlipOrientation(gravity[0], gravity[1], gravity[2])
                }

                if (activeShakeEnabled && accelSamplesSeen > 4) {
                    processShakeAcceleration(
                        lx = ax - gravity[0],
                        ly = ay - gravity[1],
                        lz = az - gravity[2],
                    )
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun processFlipOrientation(gx: Float, gy: Float, gz: Float) {
        val now = SystemClock.elapsedRealtime()
        if (gz > FACE_UP_Z_THRESHOLD) {
            // Telefon liegt / wird sichtbar nach oben gehalten
            wasFaceUp = true
            faceDownStartRealtimeMs = 0L
            flipTriggeredWhileDown = false
            wasProximityNearWhileFaceUp = isProximityNear
            return
        }

        val isFlatFaceDown = gz < FACE_DOWN_Z_THRESHOLD && abs(gx) < FLAT_TILT_MAX_XY && abs(gy) < FLAT_TILT_MAX_XY
        if (isFlatFaceDown && wasFaceUp && !flipTriggeredWhileDown) {
            // Schutz gegen Hosentasche: war der Näherungssensor schon während Face-Up verdeckt,
            // ignorieren wir die Bewegung als Taschen-Umlagerung.
            if (proximitySensor != null && wasProximityNearWhileFaceUp) {
                return
            }
            if (faceDownStartRealtimeMs == 0L) {
                faceDownStartRealtimeMs = now
            } else if (now - faceDownStartRealtimeMs >= FLIP_STABLE_DURATION_MS) {
                flipTriggeredWhileDown = true
                wasFaceUp = false
                faceDownStartRealtimeMs = 0L
                if (playerStateFlow.value.isPlaying) {
                    DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "Sensor-Geste: Flip-to-Pause ausgelöst")
                    performHapticPulse(isDouble = false)
                    onFlipPause()
                }
            }
        } else if (!isFlatFaceDown) {
            faceDownStartRealtimeMs = 0L
        }
    }

    private fun processShakeAcceleration(lx: Float, ly: Float, lz: Float) {
        val linearMagnitude = sqrt(lx * lx + ly * ly + lz * lz)
        val gForce = linearMagnitude / SensorManager.GRAVITY_EARTH
        if (gForce < activeShakeThresholdG) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastShakeTriggerRealtimeMs < SHAKE_COOLDOWN_MS) return

        if (playerStateFlow.value.isPlaying) {
            lastShakeTriggerRealtimeMs = now
            DiagnosticsLogger.logInfo(
                LogCategory.PLAYBACK,
                "Sensor-Geste: Shake-to-Skip ausgelöst (${String.format(java.util.Locale.US, "%.2f", gForce)}g >= ${activeShakeThresholdG}g)",
            )
            performHapticPulse(isDouble = true)
            onShakeSkipNext()
        }
    }

    private fun performHapticPulse(isDouble: Boolean) {
        if (!activeHapticsEnabled) return
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return
            val effect = if (isDouble) {
                VibrationEffect.createWaveform(longArrayOf(0L, 35L, 55L, 45L), intArrayOf(0, 180, 0, 220), -1)
            } else {
                VibrationEffect.createOneShot(45L, 190)
            }
            vibrator.vibrate(effect)
        }
    }

    private companion object {
        const val GRAVITY_ALPHA = 0.80f
        const val FACE_UP_Z_THRESHOLD = 5.0f
        const val FACE_DOWN_Z_THRESHOLD = -8.5f
        const val FLAT_TILT_MAX_XY = 4.6f
        const val FLIP_STABLE_DURATION_MS = 600L
        const val SHAKE_COOLDOWN_MS = 1_500L
    }
}
