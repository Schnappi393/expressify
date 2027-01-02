package com.spotify.expressive.domain.playback

import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerUiState
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** Alles dauerhaft Gemerkte, neueste Einträge zuerst. Schlüssel sind die Song-URI und die Kennung des Podcasts. */
data class SavedRules(
    val songs: Map<String, SongRange> = emptyMap(),
    val shows: Map<String, ShowRule> = emptyMap(),
    /** Gesetzt, solange noch das Tempo eines gemerkten Podcasts eingestellt ist. */
    val speedMemory: SpeedMemory? = null,
) {
    val isEmpty: Boolean get() = songs.isEmpty() && shows.isEmpty()
}

/** Schleife, eigener Start und Schluss je Song sowie Tempo und Intro je Podcast. */
interface PlaybackRules {
    val saved: StateFlow<SavedRules>

    /** Gilt nur für den laufenden Song und wird nicht gespeichert. */
    val loop: StateFlow<SongLoop?>
    val loopEnded: SharedFlow<LoopEnd>

    /** Läuft für diesen Song schon eine Schleife, wird sie nur verschoben. */
    fun startLoop(uri: String, startMs: Long, endMs: Long)
    fun stopLoop()

    /** `null` löscht den Eintrag. */
    suspend fun saveSong(uri: String, range: SongRange?): Result<Unit>
    suspend fun saveShow(showId: String, rule: ShowRule?): Result<Unit>

    /** Vor dem Spulen durch den Nutzer aufrufen, damit sein Wille gilt. */
    fun onUserSeek(targetMs: Long)

    /** Vor dem Setzen eines vom Nutzer gewählten Tempos aufrufen. */
    fun onSpeedChosen(speed: Float)

    /** Wo der laufende Song nach seiner Einstellung beginnt, sonst 0. */
    fun ownStartMs(): Long
}

/** Was die Regeln zusätzlich zur Anzeige über den wirklichen Stand wissen müssen. */
interface PlaybackTruth {
    /** Die App zeigt schon den gewünschten Song, Spotify hat ihn aber noch nicht bestätigt. */
    val isAwaitingSpotify: Boolean
    val isSwitchingDevice: Boolean

    /** Holt den tatsächlichen Stand, auch im Hintergrund. */
    fun refreshPlayerState()
}

/** Auf diesem Handy und direkt verbunden. */
fun PlayerUiState.isOnThisPhone(isRemoteConnected: Boolean): Boolean =
    engine == PlaybackEngine.APP_REMOTE && isRemoteConnected

/** Podcast der laufenden Folge. Die Spotify-App nennt ihn manchmal nur als „Album“. */
val PlayerUiState.playingShowId: String?
    get() = if (!isPodcastEpisode) null else podcastShowId?.ifBlank { null }
        ?: albumUri?.takeIf { it.startsWith(SHOW_URI_PREFIX) }?.removePrefix(SHOW_URI_PREFIX)?.ifBlank { null }

private const val SHOW_URI_PREFIX = "spotify:show:"
