package com.spotify.expressive.system

import android.content.Context
import android.content.Intent
import com.spotify.expressive.MainActivity
import com.spotify.expressive.di.PendingAppLaunchAction
import com.spotify.expressive.domain.link.SpotifyLink
import com.spotify.expressive.domain.link.SpotifyLinkType
import com.spotify.expressive.domain.link.findSpotifyLink

internal const val ACTION_OPEN_PLAYLIST = "com.spotify.expressive.ACTION_OPEN_PLAYLIST"
private const val EXTRA_PLAYLIST_ID = "playlist_id"
private const val EXTRA_PLAY = "play"

/** Aufruf vom Startbildschirm: öffnet die Playlist in Expressify und spielt sie mit [play] gleich ab. */
internal fun playlistLaunchIntent(context: Context, playlistId: String, play: Boolean): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(ACTION_OPEN_PLAYLIST)
        .putExtra(EXTRA_PLAYLIST_ID, playlistId)
        .putExtra(EXTRA_PLAY, play)
        // Extras unterscheiden PendingIntents nicht, ohne Kennung spielten alle Kacheln eines Widgets dieselbe Playlist
        .setIdentifier("$playlistId/$play")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** Ob ein Symbol mit diesem Aufruf die Playlist abspielt oder nur öffnet. */
internal val Intent.playsPlaylist: Boolean get() = getBooleanExtra(EXTRA_PLAY, false)

/** Diesen Aufruf kann jede App schicken. Deshalb zählen nur eine echte Playlist-ID und der Schalter, alles andere bleibt unbeachtet. */
internal fun Intent.playlistLaunch(): PendingAppLaunchAction.OpenPlaylist? {
    if (action != ACTION_OPEN_PLAYLIST) return null
    // Aus „Zuletzt verwendet“ kommt derselbe Aufruf noch einmal, ohne dass jemand auf die Playlist getippt hat
    if (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    // Fremde Extras können schon beim Auspacken scheitern, das darf die App nicht beenden
    return runCatching {
        getStringExtra(EXTRA_PLAYLIST_ID)
            ?.takeIf { findSpotifyLink("spotify:playlist:$it") == SpotifyLink(SpotifyLinkType.PLAYLIST, it) }
            ?.let { PendingAppLaunchAction.OpenPlaylist(it, play = playsPlaylist) }
    }.getOrNull()
}
