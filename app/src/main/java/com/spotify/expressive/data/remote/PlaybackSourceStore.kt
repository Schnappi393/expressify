package com.spotify.expressive.data.remote

import android.content.Context

/**
 * Überlebt einen Neustart der App: die laufende Playlist und welche Geräte Spotify ihren Song nennen.
 * Ohne diese Angaben wüsste Expressify nach dem Neustart nicht, was auf einem Drittanbieter-Player läuft.
 */
internal class PlaybackSourceStore(context: Context) {

    private val prefs = context.getSharedPreferences("playback_source", Context.MODE_PRIVATE)

    fun loadSource(): PlaybackSource? {
        val tracks = prefs.getString(KEY_TRACKS, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        val context = prefs.getString(KEY_CONTEXT, null)
        return if (tracks.isEmpty() && context == null) null else PlaybackSource(context, tracks)
    }

    fun saveSource(source: PlaybackSource) {
        prefs.edit()
            .putString(KEY_CONTEXT, source.contextUri)
            .putString(KEY_TRACKS, source.trackUris.joinToString("\n"))
            .apply()
    }

    fun loadReportingDevices(): Set<String> = prefs.getStringSet(KEY_DEVICES, null).orEmpty().toSet()

    fun saveReportingDevices(ids: Set<String>) {
        prefs.edit().putStringSet(KEY_DEVICES, ids.toSet()).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_CONTEXT = "context"
        const val KEY_TRACKS = "tracks"
        const val KEY_DEVICES = "reporting_devices"
    }
}
