package com.spotify.expressive.data.remote

import com.spotify.expressive.data.api.model.PlayOffset
import com.spotify.expressive.data.api.model.PlayRequest

/**
 * Woraus gerade gespielt wird: Playlist/Album ([contextUri]) oder eine freie Songliste ([trackUris]).
 *
 * Manche Connect-Player geben beim Wechsel zurück aufs Handy nur den laufenden Song weiter. Damit „Weiter“
 * und „Zurück“ danach ein Ziel haben, startet Expressify die Quelle an derselben Stelle neu.
 */
internal data class PlaybackSource(val contextUri: String?, val trackUris: List<String>) {

    operator fun contains(uri: String?): Boolean = uri != null && uri in trackUris

    /** `null`, wenn [uri] nicht zur Quelle gehört oder es neben diesem Song nichts zu spielen gibt. */
    fun requestAt(uri: String, positionMs: Long, maxTracks: Int): PlayRequest? {
        if (uri !in this) return null
        contextRequestAt(uri, positionMs)?.let { return it }
        val position = positionMs.takeIf { it > 0L }
        val playable = trackUris.filter { it == uri || PlaybackOptimisticPolicy.isPlayableTrackOrEpisodeUri(it) }
        if (playable.size < 2) return null
        val index = playable.indexOf(uri)
        val first = (index - TRACKS_BEFORE).coerceAtLeast(0)
        return PlayRequest(
            uris = playable.drop(first).take(maxTracks),
            offset = PlayOffset(position = index - first),
            positionMs = position,
        )
    }

    /** Start innerhalb der echten Playlist oder des Albums; `null` bei freien Songlisten. */
    fun contextRequestAt(uri: String, positionMs: Long): PlayRequest? {
        if (uri !in this || contextUri == null || !isRestartableContext(contextUri)) return null
        return PlayRequest(
            contextUri = contextUri,
            offset = PlayOffset(uri = uri),
            positionMs = positionMs.takeIf { it > 0L },
        )
    }

    /** Der Song [step] Plätze weiter (negativ: davor) oder `null` am Rand der Liste. */
    fun neighbor(uri: String?, step: Int): String? {
        val index = trackUris.indexOf(uri)
        if (index < 0) return null
        return generateSequence(index + step) { it + step }
            .takeWhile { it in trackUris.indices }
            .map(trackUris::get)
            .firstOrNull(PlaybackOptimisticPolicy::isPlayableTrackOrEpisodeUri)
    }

    /** Die nächsten [count] Songs nach [uri]. */
    fun following(uri: String?, count: Int): List<String> {
        val index = trackUris.indexOf(uri)
        if (index < 0) return emptyList()
        return trackUris.drop(index + 1).filter(PlaybackOptimisticPolicy::isPlayableTrackOrEpisodeUri).take(count)
    }

    /** Ob dem Gerät nach dem Wechsel die Warteschlange fehlt. Selbst gewählte andere Musik bleibt unangetastet. */
    fun isQueueLost(currentUri: String, reportedContextUri: String?, queueUris: List<String>): Boolean {
        val upcoming = queueUris.filter { it != currentUri }
        if (upcoming.isEmpty()) return true
        if (upcoming.any { it in this }) return false
        return reportedContextUri.isNullOrBlank() || reportedContextUri.startsWith("spotify:track:")
    }

    companion object {
        fun isRestartableContext(uri: String): Boolean = SUPPORTED_CONTEXTS.any(uri::startsWith)

        /** Nur hier erlaubt Spotify, mit einem bestimmten Song zu beginnen. */
        private val SUPPORTED_CONTEXTS = listOf("spotify:playlist:", "spotify:album:")
        private const val TRACKS_BEFORE = 20
    }
}
