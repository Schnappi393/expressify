package com.spotify.expressive.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.spotify.expressive.MainActivity
import com.spotify.expressive.R
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playbackRuleTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Vordergrunddienst ohne eigene Aufgabe: Er sorgt nur dafür, dass Android die App nicht einfriert. Siehe [PlaybackWatch]. */
class PlaybackWatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var end: Job? = null
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (end?.isActive == true) return START_NOT_STICKY
        val watch = (application as SpotifyApplication).container.playbackWatch
        if (!watch.isHeld.value || !enterForeground()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        end = scope.launch {
            watch.isHeld.first { !it }
            stopForeground(STOP_FOREGROUND_REMOVE)
            // Mit der Nummer, damit ein im selben Moment neu gestarteter Dienst weiterläuft
            stopSelf(lastStartId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun enterForeground(): Boolean = runCatching {
        startForeground(NOTIFICATION_ID, buildNotification())
        check(foregroundServiceType != ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE) { "Vordergrunddienst nicht erlaubt" }
    }.onFailure(::logUnavailable).isSuccess

    private fun buildNotification(): Notification {
        val texts = currentAppStrings.playbackRuleTexts
        val channel = NotificationChannel(CHANNEL_ID, texts.watchChannel, NotificationManager.IMPORTANCE_MIN).apply {
            description = texts.watchChannelDescription
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val openApp = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_playback_watch)
            .setContentTitle(texts.watchTitle)
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setShowWhen(false)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "playback_watch"
        internal const val NOTIFICATION_ID = 5402

        fun start(context: Context) {
            runCatching { context.startService(Intent(context, PlaybackWatchService::class.java)) }.onFailure(::logUnavailable)
        }

        private fun logUnavailable(error: Throwable) {
            DiagnosticsLogger.logWarn(
                category = LogCategory.PLAYBACK,
                message = "Wiedergabe-Regeln ohne Hintergrunddienst: ${error.message}",
            )
        }
    }
}
