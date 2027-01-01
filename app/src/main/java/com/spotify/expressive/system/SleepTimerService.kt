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
import android.os.PowerManager
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import com.spotify.expressive.MainActivity
import com.spotify.expressive.R
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.data.audio.SleepTimerState
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.releaseTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Date

/**
 * Zeigt den laufenden Sleep-Timer als Live-Benachrichtigung und hält die App dafür im Vordergrund. Android 17 ignoriert
 * Lautstärkeänderungen aus dem Hintergrund sonst, und das sanfte Ausblenden bliebe wirkungslos.
 *
 * Den Timer führt allein der `SleepTimerManager`; der Dienst spiegelt dessen Zustand und endet mit ihm.
 */
class SleepTimerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val timer by lazy { (application as SpotifyApplication).container.sleepTimerManager }
    private val notificationManager by lazy { getSystemService(NotificationManager::class.java) }

    /** Spielt ein Lautsprecher im Netz, schläft das Handy sonst ein und der Timer käme zu spät. */
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:SleepTimer")
            .apply { setReferenceCounted(false) }
    }

    /** Ende der laufenden Wachhalte-Frist nach `SystemClock.elapsedRealtime`. */
    private var awakeUntil = 0L

    private var mirror: Job? = null
    private var lastStartId = 0

    /** Beim System nachgefragt: Ist der Akkuverbrauch der App eingeschränkt, übergeht es `startForeground` ohne Fehler. */
    private val isForeground: Boolean get() = foregroundServiceType != ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE

    /** Weggewischt heißt: Der Timer läuft weiter, seine Anzeige kommt aber nicht ungefragt zurück. */
    private var dismissedTimerId: Long? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        when (intent?.action) {
            ACTION_EXTEND -> timer.extend(EXTEND_MINUTES)
            ACTION_END -> timer.cancel()
            ACTION_DISMISSED -> dismissedTimerId = timer.state.value.toNotice()?.timerId
            else -> enterForeground()
        }
        if (!isForeground) stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        letSleep()
        notificationManager.cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    private fun enterForeground() {
        val notice = timer.state.value.toNotice() ?: return
        ensureChannel()
        runCatching {
            startForeground(NOTIFICATION_ID, buildNotification(this, notice))
            check(isForeground) { "Vordergrunddienst nicht erlaubt" }
        }.onFailure {
            logUnavailable(it)
            return
        }
        stayAwake(timer.state.value)
        if (mirror == null) {
            mirror = scope.launch {
                launch { timer.state.collect(::stayAwake) }
                timer.state.map { it.toNotice() }.distinctUntilChanged().collect(::showOrStop)
            }
        }
    }

    private fun showOrStop(notice: SleepTimerNotice?) {
        if (notice == null || !isForeground) {
            letSleep()
            stopForeground(STOP_FOREGROUND_REMOVE)
            // Mit der Nummer, damit ein im selben Moment neu gestellter Timer seinen Dienst behält
            stopSelf(lastStartId)
            return
        }
        if (notice.timerId != dismissedTimerId) notificationManager.notify(NOTIFICATION_ID, buildNotification(this, notice))
    }

    private fun stayAwake(state: SleepTimerState) {
        val now = SystemClock.elapsedRealtime()
        awakeUntil = state.longerAwakeUntil(now, awakeUntil) ?: return
        wakeLock.acquire(awakeUntil - now)
    }

    private fun letSleep() {
        awakeUntil = 0L
        if (wakeLock.isHeld) wakeLock.release()
    }

    private fun ensureChannel() {
        val strings = currentAppStrings
        val channel = NotificationChannel(CHANNEL_ID, strings.playerTexts.sleepTimer, NotificationManager.IMPORTANCE_LOW)
            .apply { description = strings.releaseTexts.timerChannelDescription }
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        private const val ACTION_EXTEND = "com.spotify.expressive.ACTION_EXTEND_SLEEP_TIMER"
        private const val ACTION_END = "com.spotify.expressive.ACTION_END_SLEEP_TIMER"
        private const val ACTION_DISMISSED = "com.spotify.expressive.ACTION_SLEEP_TIMER_DISMISSED"
        private const val CHANNEL_ID = "sleep_timer"
        internal const val NOTIFICATION_ID = 5401
        private const val EXTEND_MINUTES = 5

        /** Gelingt nur, solange die App sichtbar ist. Sonst läuft der Timer ohne Anzeige weiter. */
        fun start(context: Context) {
            runCatching { context.startService(Intent(context, SleepTimerService::class.java)) }.onFailure(::logUnavailable)
        }

        internal fun buildNotification(context: Context, notice: SleepTimerNotice): Notification {
            val strings = currentAppStrings
            val endTimeMs = notice.endRealtimeMs?.let { System.currentTimeMillis() + it - SystemClock.elapsedRealtime() }
            val endTime = endTimeMs?.let { DateFormat.getTimeFormat(context).format(Date(it)) }.orEmpty()
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_sleep_timer)
                .setContentTitle(strings.playerTexts.sleepTimer)
                .setContentText(notice.text(strings, endTime))
                .setContentIntent(openAppIntent(context))
                .setDeleteIntent(serviceIntent(context, ACTION_DISMISSED))
                .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setRequestPromotedOngoing(true)
                .setShortCriticalText(notice.chipText(strings))
                .setShowWhen(endTimeMs != null)
            if (endTimeMs != null) {
                val extend = strings.releaseTexts.timerExtend.fill("minutes" to EXTEND_MINUTES)
                builder.setWhen(endTimeMs).setUsesChronometer(true).setChronometerCountDown(true)
                builder.addAction(0, extend, serviceIntent(context, ACTION_EXTEND))
            }
            builder.addAction(0, strings.releaseTexts.timerEnd, serviceIntent(context, ACTION_END))
            return builder.build()
        }

        private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun serviceIntent(context: Context, action: String): PendingIntent = PendingIntent.getService(
            context,
            NOTIFICATION_ID,
            Intent(context, SleepTimerService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun logUnavailable(error: Throwable) {
            DiagnosticsLogger.logWarn(
                category = LogCategory.PLAYBACK,
                message = "Sleep-Timer läuft ohne Live-Anzeige: ${error.message}",
            )
        }
    }
}
