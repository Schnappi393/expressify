package com.spotify.expressive.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

abstract class BaseSpotifyWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        for (id in appWidgetIds) {
            SpotifyWidgetUpdater.refreshSingleWidgetAsync(context, id)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        SpotifyWidgetUpdater.refreshSingleWidgetAsync(context, appWidgetId)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (id in appWidgetIds) {
            WidgetConfigStore.deleteConfig(context, id)
        }
    }
}

class CompactPillWidgetProvider : BaseSpotifyWidgetProvider()
class TurntableVinylWidgetProvider : BaseSpotifyWidgetProvider()
class ExpressivePlayerCardWidgetProvider : BaseSpotifyWidgetProvider()
class ExpandedQueueWidgetProvider : BaseSpotifyWidgetProvider()

class SpotifyWidgetActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_PLAY_PAUSE = "com.spotify.expressive.widget.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.spotify.expressive.widget.ACTION_NEXT"
        const val ACTION_PREVIOUS = "com.spotify.expressive.widget.ACTION_PREVIOUS"
        const val ACTION_TOGGLE_LIKE = "com.spotify.expressive.widget.ACTION_TOGGLE_LIKE"
        const val ACTION_TOGGLE_SHUFFLE = "com.spotify.expressive.widget.ACTION_TOGGLE_SHUFFLE"
        const val ACTION_SEEK_BACK_15 = "com.spotify.expressive.widget.ACTION_SEEK_BACK_15"
        const val ACTION_SEEK_FORWARD_15 = "com.spotify.expressive.widget.ACTION_SEEK_FORWARD_15"
        const val ACTION_PLAY_URI = "com.spotify.expressive.widget.ACTION_PLAY_URI"

        const val EXTRA_TRACK_URI = "extra_track_uri"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext as? SpotifyApplication ?: return
        val container = app.container
        val pendingResult = goAsync()

        scope.launch {
            try {
                runCatching {
                    val snapshot = WidgetConfigStore.getSnapshot(context)
                    when (action) {
                        ACTION_PLAY_PAUSE -> {
                            val nextPlaying = !snapshot.isPlaying
                            val optimistic = snapshot.copy(isPlaying = nextPlaying)
                            WidgetConfigStore.saveSnapshot(context, optimistic)
                            SpotifyWidgetUpdater.refreshAllWidgetsAsync(context, optimistic)
                            if (snapshot.isPlaying) {
                                container.playbackController.pause()
                            } else {
                                container.playbackController.resume()
                            }
                        }

                        ACTION_NEXT -> {
                            container.playbackController.skipNext()
                        }

                        ACTION_PREVIOUS -> {
                            container.playbackController.skipPrevious()
                        }

                        ACTION_TOGGLE_LIKE -> {
                            val trackId = snapshot.trackId
                            if (trackId.isNotBlank()) {
                                val nextSaved = !snapshot.isSaved
                                val optimistic = snapshot.copy(isSaved = nextSaved)
                                WidgetConfigStore.saveSnapshot(context, optimistic)
                                SpotifyWidgetUpdater.refreshAllWidgetsAsync(context, optimistic)
                                container.libraryRepository.setLiked(trackId, nextSaved)
                            }
                        }

                        ACTION_TOGGLE_SHUFFLE -> {
                            val nextShuffle = !snapshot.shuffleEnabled
                            val optimistic = snapshot.copy(shuffleEnabled = nextShuffle)
                            WidgetConfigStore.saveSnapshot(context, optimistic)
                            SpotifyWidgetUpdater.refreshAllWidgetsAsync(context, optimistic)
                            container.playbackController.setShuffle(nextShuffle)
                        }

                        ACTION_SEEK_BACK_15 -> {
                            val target = (snapshot.progressMs - 15_000L).coerceAtLeast(0L)
                            val optimistic = snapshot.copy(progressMs = target)
                            WidgetConfigStore.saveSnapshot(context, optimistic)
                            SpotifyWidgetUpdater.refreshAllWidgetsAsync(context, optimistic)
                            container.seekByOrTo(offsetMs = -15_000L, fallbackTargetMs = target)
                        }

                        ACTION_SEEK_FORWARD_15 -> {
                            val target = (snapshot.progressMs + 15_000L).coerceAtMost(snapshot.durationMs)
                            val optimistic = snapshot.copy(progressMs = target)
                            WidgetConfigStore.saveSnapshot(context, optimistic)
                            SpotifyWidgetUpdater.refreshAllWidgetsAsync(context, optimistic)
                            container.seekByOrTo(offsetMs = 15_000L, fallbackTargetMs = target)
                        }

                        ACTION_PLAY_URI -> {
                            val uri = intent.getStringExtra(EXTRA_TRACK_URI).orEmpty()
                            if (uri.isNotBlank()) {
                                container.blockedSongGuard.onSongChosen(uri)
                                container.playbackController.playUri(uri)
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/** Springt von der laufenden Position aus; der Widget-Stand zeigt nur die Position der letzten Player-Meldung. */
private suspend fun AppContainer.seekByOrTo(offsetMs: Long, fallbackTargetMs: Long) {
    if (playbackController.playerState.value.run { hasTrack && !isRemembered }) {
        playbackController.seekToRelative(offsetMs)
    } else {
        playbackController.seekTo(fallbackTargetMs)
    }
}
