package com.spotify.expressive.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.os.Bundle
import com.spotify.expressive.SpotifyApplication
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** So lange hält Android die App für ein Widget höchstens wach. */
private const val WORK_LIMIT_MS = 8_000L

/** Widget mit Lieblings-Playlists: ein Tipp auf ein Cover öffnet Expressify und spielt die Playlist ab. */
class PlaylistWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) =
        update(context, appWidgetIds)

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) = update(context, intArrayOf(appWidgetId))

    private fun update(context: Context, ids: IntArray) {
        val container = (context.applicationContext as SpotifyApplication).container
        val pending: BroadcastReceiver.PendingResult? = goAsync()
        container.appScope.launch {
            try {
                withTimeoutOrNull(WORK_LIMIT_MS) { container.playlistWidgets.update(ids) }
            } finally {
                pending?.finish()
            }
        }
    }
}
