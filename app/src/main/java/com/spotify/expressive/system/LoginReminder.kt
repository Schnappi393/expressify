package com.spotify.expressive.system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.spotify.expressive.MainActivity
import com.spotify.expressive.R
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.domain.login.LoginReminderProgress
import com.spotify.expressive.domain.login.LoginReminderStage
import com.spotify.expressive.domain.login.LoginReminderState
import com.spotify.expressive.domain.login.SavedLogin
import com.spotify.expressive.domain.login.dueLoginNotification
import com.spotify.expressive.domain.login.loginReminderState
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.loginReminderTexts
import com.spotify.expressive.ui.i18n.loginReminderTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Erinnert daran, den Spotify-Login zu erneuern, bevor Spotify ihn beendet. Liest die Anmeldung nur und ändert nie etwas
 * daran; gespeichert wird hier allein, welche Erinnerungen schon erledigt sind.
 *
 * @param login bestehender Login oder `null`, wenn niemand angemeldet ist
 */
class LoginReminder(
    context: Context,
    private val login: Flow<SavedLogin?>,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val appContext = context.applicationContext
    private val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val firstInstalledAt by lazy {
        runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0).firstInstallTime }.getOrElse { clock() }
    }

    private val storeLock = Mutex()

    /** `null`, solange noch nichts gelesen ist. */
    private val progress = MutableStateFlow<LoginReminderProgress?>(null)
    private val now = MutableStateFlow(clock())

    val state: StateFlow<LoginReminderState> = combine(login, progress.filterNotNull(), now) { login, progress, now ->
        loginReminderState(login, firstInstalledAt, progress, now)
    }.stateIn(scope, SharingStarted.Eagerly, LoginReminderState())

    init {
        scope.launch(Dispatchers.IO) {
            storeLock.withLock { progress.value = load() }
            // Nach einer neuen Anmeldung ist die Benachrichtigung zur alten erledigt
            login.filterNotNull().distinctUntilChanged().collect {
                if (it.loggedInAt != progress.value?.loggedInAt) cancelNotification()
            }
        }
    }

    /** Rechnet mit der aktuellen Uhrzeit neu, etwa wenn die App nach Tagen wieder nach vorn kommt. */
    fun refresh() {
        now.value = clock()
    }

    /** Schließt die Karte bis zur nächsten Erinnerung. Die Benachrichtigung zur selben wäre dann überflüssig. */
    fun dismiss() {
        val stage = state.value.stage ?: return
        scope.launch {
            val current = login.first() ?: return@launch
            update { it.forLogin(current).copy(dismissed = stage, notified = stage) }
            cancelNotification()
        }
    }

    fun schedule() {
        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        // Erneutes Planen würde den laufenden Rhythmus bei jedem App-Start von vorn beginnen
        if (scheduler.getPendingJob(JOB_ID)?.intervalMillis == CHECK_INTERVAL_MS) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(appContext, LoginCheckJobService::class.java))
            .setPeriodic(CHECK_INTERVAL_MS)
            .setPersisted(true)
            .build()
        runCatching { scheduler.schedule(job) }
    }

    /** Nach dem Abmelden: Für ein anderes Konto gilt nichts davon weiter. */
    suspend fun clear() {
        (appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler)?.cancel(JOB_ID)
        update { LoginReminderProgress() }
        cancelNotification()
    }

    /** Meldet die fällige Erinnerung, falls Benachrichtigungen erlaubt sind und sie noch nicht kam. */
    suspend fun notifyIfDue() {
        refresh()
        val current = login.first() ?: return
        if (!notificationManager.areNotificationsEnabled()) return
        val saved = progress.filterNotNull().first()
        val state = loginReminderState(current, firstInstalledAt, saved, clock())
        val stage = dueLoginNotification(current, state, saved) ?: return
        // Erst merken, dann melden: lieber einmal zu wenig als doppelt
        if (update { it.forLogin(current).copy(notified = stage) }) show(state)
    }

    private fun show(state: LoginReminderState) {
        val texts = currentAppStrings.loginReminderTexts
        val channel = NotificationChannel(CHANNEL_ID, texts.channel, NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = texts.channelDescription }
        val openApp = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            Intent(appContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_spotify_tile)
            .setContentTitle(currentAppStrings.loginReminderTitle(state))
            .setContentText(texts.notificationText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texts.notificationText))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        runCatching {
            notificationManager.createNotificationChannel(channel)
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun cancelNotification() {
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
    }

    /** `false`, wenn der neue Stand nicht gespeichert werden konnte. */
    private suspend fun update(change: (LoginReminderProgress) -> LoginReminderProgress): Boolean = withContext(Dispatchers.IO) {
        storeLock.withLock {
            val new = change(progress.value ?: load())
            progress.value = new
            runCatching {
                prefs.edit()
                    .clear()
                    .apply {
                        new.loggedInAt?.let { putLong(KEY_LOGGED_IN_AT, it) }
                        new.dismissed?.let { putInt(KEY_DISMISSED_DAYS, it.daysBefore) }
                        new.notified?.let { putInt(KEY_NOTIFIED_DAYS, it.daysBefore) }
                    }
                    .commit()
            }.getOrDefault(false)
        }
    }

    private fun load(): LoginReminderProgress = runCatching {
        fun stage(key: String) = prefs.getInt(key, 0).let { days -> LoginReminderStage.entries.firstOrNull { it.daysBefore == days } }
        LoginReminderProgress(
            loggedInAt = if (prefs.contains(KEY_LOGGED_IN_AT)) prefs.getLong(KEY_LOGGED_IN_AT, 0L) else null,
            dismissed = stage(KEY_DISMISSED_DAYS),
            notified = stage(KEY_NOTIFIED_DAYS),
        )
    }.getOrDefault(LoginReminderProgress())

    companion object {
        const val NOTIFICATION_ID = 5410
        private const val PREFS_NAME = "spotify_login_reminder_v1"
        private const val KEY_LOGGED_IN_AT = "logged_in_at"
        private const val KEY_DISMISSED_DAYS = "dismissed_days"
        private const val KEY_NOTIFIED_DAYS = "notified_days"
        private const val CHANNEL_ID = "login_reminder"
        private const val JOB_ID = 5401
        private const val CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
    }
}

/** Prüft im Hintergrund, ob eine Erinnerung fällig ist; braucht dafür kein Netz. */
class LoginCheckJobService : JobService() {

    private var check: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val container = (applicationContext as? SpotifyApplication)?.container ?: return false
        check = container.appScope.launch {
            container.awaitStartData()
            container.loginReminder.notifyIfDue()
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        check?.cancel()
        return false
    }
}
