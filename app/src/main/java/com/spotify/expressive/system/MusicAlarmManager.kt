package com.spotify.expressive.system

import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.i18n.deviceTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.spotify.expressive.MainActivity
import com.spotify.expressive.R
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaybackController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

@Serializable
data class MusicAlarmConfig(
    val enabled: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 0,
    val targetType: String = TARGET_LIKED_SONGS,
    val targetPlaylistId: String? = null,
    val targetPlaylistName: String = "Lieblingssongs",
    val targetPlaylistUri: String? = null,
    val fadeInDurationSec: Int = 30,
    /** 1 = Montag .. 7 = Sonntag (leer = einmaliger Wecker). */
    val repeatDays: Set<Int> = emptySet(),
) {
    companion object {
        const val TARGET_LIKED_SONGS = "LIKED_SONGS"
        const val TARGET_PLAYLIST = "PLAYLIST"
    }
}

/**
 * Berechnet den nächsten Auslöse-Zeitstempel (Epoch-ms) für einen Musik-Wecker.
 * Reine Kotlin-Funktion für deterministische Unit-Tests.
 */
fun computeNextAlarmTriggerMillis(
    hour: Int,
    minute: Int,
    repeatDays: Set<Int>,
    nowMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): Long {
    val safeHour = hour.coerceIn(0, 23)
    val safeMinute = minute.coerceIn(0, 59)
    val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
    val candidateToday = now
        .withHour(safeHour)
        .withMinute(safeMinute)
        .withSecond(0)
        .withNano(0)

    if (repeatDays.isEmpty()) {
        val next: ZonedDateTime = if (candidateToday.isAfter(now)) {
            candidateToday
        } else {
            candidateToday.plusDays(1)
        }
        return next.toInstant().toEpochMilli()
    }

    val validDays = repeatDays.filter { it in 1..7 }.toSet()
    if (validDays.isEmpty()) {
        val next = if (candidateToday.isAfter(now)) candidateToday else candidateToday.plusDays(1)
        return next.toInstant().toEpochMilli()
    }

    for (dayOffset in 0L..7L) {
        val candidate = candidateToday.plusDays(dayOffset)
        if (candidate.dayOfWeek.value in validDays && candidate.isAfter(now)) {
            return candidate.toInstant().toEpochMilli()
        }
    }
    return candidateToday.plusDays(1).toInstant().toEpochMilli()
}

/**
 * Verwaltet den Musik-Wecker mit sanftem Lautstärke-Fade-In über `AlarmManager`.
 */
class MusicAlarmManager(
    context: Context,
    private val playbackController: PlaybackController,
    private val libraryRepository: LibraryRepository,
    private val json: Json,
    private val scope: CoroutineScope,
    /** Steht der Song auf der Sperrliste? */
    private val isBlocked: (Track) -> Boolean = { false },
    /** Läuft, bevor der Wecker Lautstärke und Wiedergabe anfasst. */
    private val onAlarmStart: () -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<MusicAlarmConfig> = _config.asStateFlow()

    private val _isAlarmPlaying = MutableStateFlow(false)
    val isAlarmPlaying: StateFlow<Boolean> = _isAlarmPlaying.asStateFlow()

    private var fadeInJob: Job? = null

    init {
        ensureNotificationChannel()
    }

    fun canScheduleExactAlarms(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

    fun updateConfig(newConfig: MusicAlarmConfig) {
        _config.value = newConfig
        saveConfig(newConfig)
        if (newConfig.enabled) {
            scheduleAlarm(newConfig)
        } else {
            cancelAlarm()
        }
    }

    fun rescheduleIfEnabled() {
        val current = _config.value
        if (current.enabled) {
            scheduleAlarm(current)
        }
    }

    private fun scheduleAlarm(cfg: MusicAlarmConfig) {
        val triggerAt = computeNextAlarmTriggerMillis(
            hour = cfg.hour,
            minute = cfg.minute,
            repeatDays = cfg.repeatDays,
        )
        val pending = createTriggerPendingIntent()
        runCatching {
            if (canScheduleExactAlarms()) {
                val showIntent = PendingIntent.getActivity(
                    appContext,
                    REQ_SHOW,
                    Intent(appContext, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAt, showIntent),
                    pending,
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pending,
                )
            }
            DiagnosticsLogger.logInfo(
                LogCategory.PLAYBACK,
                "Musik-Wecker geplant für %02d:%02d (target=%s, fadeIn=%ds)".format(
                    cfg.hour,
                    cfg.minute,
                    cfg.targetPlaylistName,
                    cfg.fadeInDurationSec,
                ),
            )
        }.onFailure { err ->
            DiagnosticsLogger.logWarn(LogCategory.PLAYBACK, "Musik-Wecker Scheduling fehlgeschlagen: ${err.message}", throwable = err)
        }
    }

    private fun cancelAlarm() {
        runCatching {
            alarmManager.cancel(createTriggerPendingIntent())
        }
        DiagnosticsLogger.logInfo(LogCategory.PLAYBACK, "Musik-Wecker deaktiviert")
    }

    fun triggerAlarmPlayback() {
        val cfg = _config.value
        onAlarmStart()
        _isAlarmPlaying.value = true
        postAlarmNotification(cfg)

        fadeInJob?.cancel()
        fadeInJob = scope.launch(Dispatchers.IO) {
            val maxVol = runCatching { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(15)
            val savedVol = runCatching { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault((maxVol * 0.5f).roundToInt())
            val targetVol = maxOf(savedVol, (maxVol * 0.45f).roundToInt()).coerceIn(1, maxVol)

            // Leise starten für sanftes Aufwachen
            runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0) }

            runCatching {
                playbackController.connect()
                if (cfg.targetType == MusicAlarmConfig.TARGET_PLAYLIST && !cfg.targetPlaylistUri.isNullOrBlank()) {
                    playbackController.playInContext(
                        contextUri = cfg.targetPlaylistUri,
                        trackUri = null,
                        index = null,
                        shuffle = true,
                    )
                } else {
                    val liked = libraryRepository.likedTracks(offset = 0, limit = 50).getOrNull()?.items.orEmpty()
                    if (liked.isNotEmpty()) {
                        // Klingeln geht vor: Nur wenn sonst nichts übrig bliebe, sind gesperrte dabei
                        val shuffled = liked.filterNot(isBlocked).ifEmpty { liked }.shuffled().map { it.uri }
                        playbackController.playTracks(shuffled, startIndex = 0)
                    } else {
                        playbackController.resume()
                    }
                }
            }.onFailure { err ->
                DiagnosticsLogger.logWarn(LogCategory.PLAYBACK, "Musik-Wecker Start fehlgeschlagen: ${err.message}", throwable = err)
            }

            // Sanftes Lautstärke-Fade-In
            val totalSteps = (cfg.fadeInDurationSec.coerceIn(5, 120) * 2)
            val stepDelayMs = 500L
            for (step in 1..totalSteps) {
                val frac = step.toFloat() / totalSteps.toFloat()
                val nextVol = (1 + (targetVol - 1) * frac).roundToInt().coerceIn(1, targetVol)
                runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0) }
                delay(stepDelayMs)
            }
        }

        // Einmaligen Wecker nach Auslösung ausschalten, wiederkehrende neu planen
        if (cfg.repeatDays.isEmpty()) {
            val disabled = cfg.copy(enabled = false)
            _config.value = disabled
            saveConfig(disabled)
        } else {
            scheduleAlarm(cfg)
        }
    }

    fun stopAlarmPlayback() {
        fadeInJob?.cancel()
        fadeInJob = null
        _isAlarmPlaying.value = false
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
        scope.launch {
            runCatching { playbackController.pause() }
        }
    }

    private fun postAlarmNotification(cfg: MusicAlarmConfig) {
        ensureNotificationChannel()
        val openIntent = PendingIntent.getActivity(
            appContext,
            REQ_SHOW,
            Intent(appContext, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getBroadcast(
            appContext,
            REQ_STOP,
            Intent(appContext, MusicAlarmReceiver::class.java).apply {
                action = ACTION_MUSIC_ALARM_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val texts = currentAppStrings.deviceTexts
        // Gespeichert ist für Lieblingssongs ein fester Name, angezeigt wird er übersetzt
        val targetName = if (cfg.targetType == MusicAlarmConfig.TARGET_LIKED_SONGS) {
            currentAppStrings.likedSongs
        } else {
            cfg.targetPlaylistName
        }
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_spotify_tile)
            .setContentTitle(texts.alarmNotificationTitle)
            .setContentText(texts.alarmPlayingText(targetName))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .addAction(0, texts.alarmStop, stopIntent)
            .build()
        runCatching { notificationManager.notify(NOTIFICATION_ID, notification) }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                currentAppStrings.deviceTexts.alarmTitle,
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = currentAppStrings.deviceTexts.alarmChannelDesc
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun createTriggerPendingIntent(): PendingIntent {
        val intent = Intent(appContext, MusicAlarmReceiver::class.java).apply {
            action = ACTION_MUSIC_ALARM_TRIGGER
        }
        return PendingIntent.getBroadcast(
            appContext,
            REQ_TRIGGER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun loadConfig(): MusicAlarmConfig = runCatching {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return MusicAlarmConfig()
        json.decodeFromString<MusicAlarmConfig>(raw)
    }.getOrDefault(MusicAlarmConfig())

    private fun saveConfig(cfg: MusicAlarmConfig) {
        runCatching {
            prefs.edit().putString(KEY_CONFIG, json.encodeToString(cfg)).apply()
        }
    }

    companion object {
        const val ACTION_MUSIC_ALARM_TRIGGER = "com.spotify.expressive.ACTION_MUSIC_ALARM_TRIGGER"
        const val ACTION_MUSIC_ALARM_STOP = "com.spotify.expressive.ACTION_MUSIC_ALARM_STOP"
        private const val PREFS_NAME = "spotify_music_alarm_v1"
        private const val KEY_CONFIG = "alarm_config_json"
        private const val CHANNEL_ID = "music_alarm"
        private const val NOTIFICATION_ID = 4101
        private const val REQ_TRIGGER = 4102
        private const val REQ_STOP = 4103
        private const val REQ_SHOW = 4104
    }
}

class MusicAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? SpotifyApplication ?: return
        val manager = app.container.musicAlarmManager
        when (intent.action) {
            MusicAlarmManager.ACTION_MUSIC_ALARM_TRIGGER -> manager.triggerAlarmPlayback()
            MusicAlarmManager.ACTION_MUSIC_ALARM_STOP -> manager.stopAlarmPlayback()
            Intent.ACTION_BOOT_COMPLETED -> manager.rescheduleIfEnabled()
        }
    }
}
