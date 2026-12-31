package com.spotify.expressive.system

import com.spotify.expressive.ui.i18n.deviceTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.spotify.expressive.MainActivity
import com.spotify.expressive.SpotifyApplication
import com.spotify.expressive.domain.repository.AuthState
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Android Quick Settings Kachel (`TileService`) zum sofortigen Umschalten von Play/Pause
 * inklusive Live-Anzeige des laufenden Titels und eines aktiven Sleep-Timer-Countdowns.
 */
class SpotifyQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? SpotifyApplication ?: return
        val container = app.container

        if (container.authManager.authState.value != AuthState.LoggedIn) {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }

        container.appScope.launch {
            runCatching { container.playbackController.togglePlayPause() }
            updateTileState()
        }
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val app = applicationContext as? SpotifyApplication ?: return
        val container = app.container
        val ps = container.remoteManager.playerState.value
        val sleepState = container.sleepTimerManager.state.value

        tile.state = if (ps.isPlaying) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = ps.title.ifBlank { "Expressify" }
        val subtitleText = when {
            sleepState.isActive -> {
                val sec = sleepState.remainingSeconds.coerceAtLeast(0)
                val mm = sec / 60
                val ss = sec % 60
                currentAppStrings.deviceTexts.tileSleepTime(String.format(Locale.US, "%02d:%02d", mm, ss))
            }
            ps.isPlaying && ps.artist.isNotBlank() -> ps.artist
            ps.hasTrack -> currentAppStrings.paused
            else -> currentAppStrings.deviceTexts.playPause
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitleText
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, SpotifyQuickSettingsTileService::class.java),
                )
            }
        }
    }
}
