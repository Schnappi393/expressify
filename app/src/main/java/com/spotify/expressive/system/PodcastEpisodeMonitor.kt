package com.spotify.expressive.system

import com.spotify.expressive.ui.i18n.deviceTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import android.Manifest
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
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.repository.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Reine Kotlin-Logik zur Erkennung neuer Podcast-Folgen.
 * Beim ersten Bekanntwerden einer Show wird nur die Basislinie gesetzt (kein Benachrichtigungs-Spam).
 */
fun detectNewPodcastEpisodes(
    latestByShow: Map<String, PodcastEpisode>,
    lastSeenIds: Map<String, String>,
): Pair<List<PodcastEpisode>, Map<String, String>> {
    val updatedSeen = lastSeenIds.toMutableMap()
    val newEpisodes = mutableListOf<PodcastEpisode>()

    latestByShow.forEach { (showId, latestEpisode) ->
        if (showId.isBlank() || latestEpisode.id.isBlank()) return@forEach
        val previousId = lastSeenIds[showId]
        if (previousId == null) {
            updatedSeen[showId] = latestEpisode.id
        } else if (previousId != latestEpisode.id) {
            newEpisodes.add(latestEpisode)
            updatedSeen[showId] = latestEpisode.id
        }
    }

    return newEpisodes to updatedSeen
}

/**
 * Prüft abonnierte Podcasts per leichtgewichtigem Android `JobScheduler` (0 KB Zusatz-Abhängigkeit)
 * und sendet saubere Benachrichtigungen für neu erschienene Folgen mit Deep-Link in die App.
 */
class PodcastEpisodeMonitor(
    context: Context,
    private val libraryRepository: LibraryRepository,
    private val json: Json,
    @Suppress("unused") private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        ensureNotificationChannel()
    }

    fun syncBackgroundSchedule(enabled: Boolean) {
        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (!enabled) {
            scheduler.cancel(JOB_ID)
            return
        }
        val component = ComponentName(appContext, PodcastCheckJobService::class.java)
        val jobInfo = JobInfo.Builder(JOB_ID, component)
            .setPeriodic(6L * 60L * 60L * 1000L) // alle 6 Stunden
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        runCatching { scheduler.schedule(jobInfo) }
    }

    suspend fun checkForNewEpisodes(postNotifications: Boolean = true): Result<List<PodcastEpisode>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val shows = libraryRepository.savedShows(offset = 0, limit = 15)
                    .getOrNull()?.items.orEmpty()
                if (shows.isEmpty()) return@runCatching emptyList()

                val latestByShow = LinkedHashMap<String, PodcastEpisode>()
                shows.forEach { show ->
                    val episodes = libraryRepository.showEpisodes(show.id, offset = 0, limit = 2)
                        .getOrNull()?.items.orEmpty()
                    val latest = episodes.maxByOrNull { it.releaseDate.orEmpty() }
                    if (latest != null) {
                        latestByShow[show.id] = latest.copy(
                            showId = latest.showId ?: show.id,
                            showName = latest.showName ?: show.name,
                            imageUrl = latest.imageUrl ?: show.imageUrl,
                        )
                    }
                }

                val previousSeen = loadLastSeenMap()
                val (newEpisodes, updatedSeen) = detectNewPodcastEpisodes(latestByShow, previousSeen)
                saveLastSeenMap(updatedSeen)

                if (postNotifications && newEpisodes.isNotEmpty() && hasNotificationPermission()) {
                    newEpisodes.take(5).forEachIndexed { idx, ep ->
                        postEpisodeNotification(ep, NOTIFICATION_BASE_ID + idx)
                    }
                }
                newEpisodes
            }
        }

    private fun hasNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    private fun postEpisodeNotification(episode: PodcastEpisode, notificationId: Int) {
        ensureNotificationChannel()
        val intent = Intent(appContext, MainActivity::class.java).apply {
            action = ACTION_OPEN_EPISODE
            putExtra(EXTRA_SHOW_ID, episode.showId.orEmpty())
            putExtra(EXTRA_SHOW_NAME, episode.showName.orEmpty())
            putExtra(EXTRA_EPISODE_URI, episode.uri)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_spotify_tile)
            .setContentTitle(episode.showName?.takeIf { it.isNotBlank() } ?: currentAppStrings.deviceTexts.podcastNewEpisode)
            .setContentText(episode.name)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        runCatching { notificationManager.notify(notificationId, notification) }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                currentAppStrings.deviceTexts.podcastChannel,
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = currentAppStrings.deviceTexts.podcastChannelDesc
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun loadLastSeenMap(): Map<String, String> = runCatching {
        val raw = prefs.getString(KEY_LAST_SEEN, null) ?: return emptyMap()
        json.decodeFromString<Map<String, String>>(raw)
    }.getOrDefault(emptyMap())

    private fun saveLastSeenMap(map: Map<String, String>) {
        runCatching {
            prefs.edit().putString(KEY_LAST_SEEN, json.encodeToString(map)).apply()
        }
    }

    companion object {
        const val ACTION_OPEN_EPISODE = "com.spotify.expressive.ACTION_OPEN_EPISODE"
        const val EXTRA_SHOW_ID = "extra_show_id"
        const val EXTRA_SHOW_NAME = "extra_show_name"
        const val EXTRA_EPISODE_URI = "extra_episode_uri"
        private const val PREFS_NAME = "spotify_podcast_monitor_v1"
        private const val KEY_LAST_SEEN = "last_seen_episode_ids_json"
        private const val CHANNEL_ID = "podcast_new_episodes"
        private const val JOB_ID = 5201
        private const val NOTIFICATION_BASE_ID = 5210
    }
}

class PodcastCheckJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        val app = applicationContext as? SpotifyApplication ?: return false
        app.container.appScope.launch {
            runCatching {
                app.container.podcastEpisodeMonitor.checkForNewEpisodes(postNotifications = true)
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}
