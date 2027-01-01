package com.spotify.expressive.system

import android.Manifest
import android.app.Notification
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
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.spotify.expressive.MainActivity
import com.spotify.expressive.R
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.releaseTexts
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Plant die Hintergrundprüfung auf Neuerscheinungen und zeigt für jede eine Benachrichtigung, die das Album öffnet.
 * Was neu ist, entscheidet das Repository; hier wird nur angezeigt.
 */
class NewReleaseMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun syncBackgroundSchedule(enabled: Boolean) {
        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (!enabled) {
            scheduler.cancel(JOB_ID)
            return
        }
        // Erneutes Planen würde den laufenden Rhythmus bei jedem App-Start von vorn beginnen
        if (scheduler.getPendingJob(JOB_ID)?.intervalMillis == CHECK_INTERVAL_MS) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(appContext, NewReleaseCheckJobService::class.java))
            .setPeriodic(CHECK_INTERVAL_MS)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        runCatching { scheduler.schedule(job) }
    }

    /** Eine Benachrichtigung je Veröffentlichung, als Gruppe zusammengefasst und mit nur einem Ton. */
    fun notifyNewReleases(releases: List<Album>) {
        if (releases.isEmpty() || !hasNotificationPermission()) return
        ensureChannel()
        val texts = currentAppStrings.releaseTexts
        val added = releases.associate { album ->
            album.id to builder()
                .setContentTitle(album.artistLine.ifBlank { texts.channel })
                .setContentText(texts.newRelease(album.albumType, album.name))
                .setContentIntent(openAlbumIntent(album))
                .build()
        }
        // Vorher gelesen: Eben gesendete liefert das System manchmal erst kurz danach zurück
        val stillShown = notificationManager.activeNotifications
            .filter { it.id == RELEASE_NOTIFICATION_ID }
            .associate { it.tag to it.notification }
        added.forEach { (albumId, notification) -> notificationManager.notify(albumId, RELEASE_NOTIFICATION_ID, notification) }
        showSummary((stillShown + added).values)
    }

    /** Entfernt alle gezeigten Meldungen samt Zusammenfassung, etwa weil sie zu einem abgemeldeten Konto gehören. */
    fun cancelNotifications() {
        notificationManager.activeNotifications
            .filter { it.id == RELEASE_NOTIFICATION_ID }
            .forEach { notificationManager.cancel(it.tag, it.id) }
        notificationManager.cancel(SUMMARY_NOTIFICATION_ID)
    }

    private fun showSummary(notifications: Collection<Notification>) {
        val lines = notifications.map {
            "${it.extras.getCharSequence(Notification.EXTRA_TITLE)}: ${it.extras.getCharSequence(Notification.EXTRA_TEXT)}"
        }
        val title = currentAppStrings.releaseTexts.newReleases(lines.size)
        val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
        lines.take(MAX_SUMMARY_LINES).forEach(style::addLine)
        val summary = builder()
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(style)
            .setContentIntent(openAppIntent())
            .setGroupSummary(true)
            .setOnlyAlertOnce(true)
            .build()
        notificationManager.notify(SUMMARY_NOTIFICATION_ID, summary)
    }

    private fun builder() = NotificationCompat.Builder(appContext, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_qs_spotify_tile)
        .setSubText(currentAppStrings.releaseTexts.channel)
        .setGroup(GROUP_KEY)
        .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
        .setAutoCancel(true)

    private fun openAlbumIntent(album: Album): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java)
            .setAction(ACTION_OPEN_ALBUM)
            .putExtra(EXTRA_ALBUM_ID, album.id)
            .putExtra(EXTRA_ALBUM_NAME, album.name)
            .putExtra(EXTRA_ALBUM_ARTIST, album.artistLine)
            .putExtra(EXTRA_ALBUM_COVER, album.imageUrl)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            appContext,
            album.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        appContext,
        SUMMARY_NOTIFICATION_ID,
        Intent(appContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun ensureChannel() {
        val texts = currentAppStrings.releaseTexts
        val channel = NotificationChannel(CHANNEL_ID, texts.channel, NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = texts.channelDescription }
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_OPEN_ALBUM = "com.spotify.expressive.ACTION_OPEN_ALBUM"
        const val EXTRA_ALBUM_ID = "extra_album_id"
        const val EXTRA_ALBUM_NAME = "extra_album_name"
        const val EXTRA_ALBUM_ARTIST = "extra_album_artist"
        const val EXTRA_ALBUM_COVER = "extra_album_cover"

        /** Künstler je Hintergrundlauf; mit vier Läufen am Tag ist das Tagesbudget damit ausgeschöpft. */
        const val ARTISTS_PER_RUN = 20
        private const val CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
        private const val CHANNEL_ID = "new_releases"
        private const val GROUP_KEY = "com.spotify.expressive.NEW_RELEASES"
        private const val JOB_ID = 5301
        private const val RELEASE_NOTIFICATION_ID = 5310
        private const val SUMMARY_NOTIFICATION_ID = 5311
        private const val MAX_SUMMARY_LINES = 6
    }
}

/** Regelmäßige Prüfung im Hintergrund; läuft nur, solange die Benachrichtigungen an sind. */
class NewReleaseCheckJobService : JobService() {

    private var check: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val container = (applicationContext as? SpotifyApplication)?.container ?: return false
        check = container.appScope.launch {
            container.awaitStartData()
            // Ob angemeldet, prüft das Repository selbst
            if (container.settingsRepository.settings.value.newReleaseNotificationsEnabled) {
                container.newReleasesRepository.checkNext(NewReleaseMonitor.ARTISTS_PER_RUN)
            }
            jobFinished(params, false)
        }
        return true
    }

    /** Bereits geprüfte Künstler sind gespeichert, der Rest folgt beim nächsten Lauf. */
    override fun onStopJob(params: JobParameters): Boolean {
        check?.cancel()
        return false
    }
}
