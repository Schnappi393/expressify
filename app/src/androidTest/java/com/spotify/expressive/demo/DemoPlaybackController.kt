package com.spotify.expressive.demo

import android.app.Activity
import android.os.SystemClock
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.PlaybackEngine
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.RepeatMode
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.PlaybackAlert
import com.spotify.expressive.domain.repository.PlaybackController
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Simuliert die Wiedergabe ohne Spotify: Position läuft mit, am Songende folgt der nächste Titel. */
class DemoPlaybackController(
    private val data: DemoData,
    private val scope: CoroutineScope,
) : PlaybackController {

    private var queue: List<Track> = data.tracks.take(30)
    private var index = 0

    private val _playerState = MutableStateFlow(stateOf(queue.first(), positionMs = 42_000L, paused = true))
    override val playerState: StateFlow<PlayerUiState> = _playerState.asStateFlow()

    private val _isRemoteConnected = MutableStateFlow(true)
    override val isRemoteConnected: StateFlow<Boolean> = _isRemoteConnected.asStateFlow()
    override val isRemoteConnecting: StateFlow<Boolean> = MutableStateFlow(false)
    override val needsRemoteAuthorization: StateFlow<Boolean> = MutableStateFlow(false)
    private val _remoteAlerts = MutableSharedFlow<PlaybackAlert>(extraBufferCapacity = 4)
    override val remoteAlerts: SharedFlow<PlaybackAlert> = _remoteAlerts.asSharedFlow()

    init {
        scope.launch {
            while (isActive) {
                delay(500L)
                val state = _playerState.value
                if (state.isPlaying && currentPosition(state) >= state.duration) skipNext()
            }
        }
    }

    /** Anstehende Titel für die simulierte Warteschlange. */
    fun upcoming(): List<Track> = queue.drop(index + 1).take(20)
    fun current(): Track? = queue.getOrNull(index)

    private fun currentPosition(state: PlayerUiState): Long =
        if (state.isPlaying) {
            state.playbackPosition + ((SystemClock.elapsedRealtime() - state.positionTimestamp) * state.playbackSpeed).toLong()
        } else {
            state.playbackPosition
        }

    private fun stateOf(track: Track, positionMs: Long = 0L, paused: Boolean = false) = PlayerUiState(
        trackUri = track.uri,
        trackId = track.id,
        title = track.name,
        artist = track.artistLine,
        artistRefs = track.artists.map { name ->
            PlayerArtistRef(id = data.artists.firstOrNull { it.name == name }?.id.orEmpty(), name = name)
        },
        album = track.albumName,
        albumUri = track.albumUri,
        coverUrl = track.imageUrl,
        isPaused = paused,
        playbackPosition = positionMs,
        duration = track.durationMs,
        engine = PlaybackEngine.APP_REMOTE,
        positionTimestamp = SystemClock.elapsedRealtime(),
    )

    private fun stateOf(episode: PodcastEpisode, positionMs: Long) = PlayerUiState(
        trackUri = episode.uri,
        trackId = episode.id,
        title = episode.name,
        artist = episode.showName.orEmpty(),
        coverUrl = episode.imageUrl,
        isPaused = false,
        playbackPosition = positionMs,
        duration = episode.durationMs,
        engine = PlaybackEngine.APP_REMOTE,
        positionTimestamp = SystemClock.elapsedRealtime(),
        isPodcastEpisode = true,
        episodeDescription = episode.description,
        podcastShowName = episode.showName,
        podcastShowId = episode.showId,
        isEpisodeSaved = episode.isSaved,
    )

    private fun show(newIndex: Int) {
        if (queue.isEmpty()) return
        index = newIndex.mod(queue.size)
        val previous = _playerState.value
        _playerState.value = stateOf(queue[index]).copy(isShuffling = previous.isShuffling, repeatMode = previous.repeatMode)
    }

    private fun rebase(transform: (PlayerUiState) -> PlayerUiState) = _playerState.update { state ->
        transform(state.copy(playbackPosition = currentPosition(state), positionTimestamp = SystemClock.elapsedRealtime()))
    }

    override fun connect(allowAuthView: Boolean, activity: Activity?, forceBypassCooldown: Boolean) {
        _isRemoteConnected.value = true
    }

    override fun authorizeAppRemote(activity: Activity): Boolean = true
    override fun markSpotifyAppLaunchedForWake() = Unit
    override fun onAppReturnedToForeground() = Unit
    override fun disconnect() {
        _isRemoteConnected.value = false
    }

    override fun setForeground(foreground: Boolean) = Unit
    override fun syncActiveDevice(devices: List<PlaybackDevice>) = Unit
    override suspend fun switchToLocalDevice(activity: Activity?) = transferToDevice(data.devices.first())

    override suspend fun playUri(uri: String) = playUriWithPosition(uri, 0L)
    override suspend fun playQueuedTrackNow(uri: String) = playUriWithPosition(uri, 0L)

    override suspend fun playUriWithPosition(uri: String, positionMs: Long) {
        delay(COMMAND_DELAY_MS)
        data.episodes.firstOrNull { it.uri == uri }?.let {
            _playerState.value = stateOf(it, positionMs)
            return
        }
        val inQueue = queue.indexOfFirst { it.uri == uri }
        if (inQueue >= 0) {
            show(inQueue)
        } else {
            data.tracks.firstOrNull { it.uri == uri }?.let { track ->
                queue = listOf(track) + data.tracks.shuffled().take(20)
                show(0)
            }
        }
    }

    /** Lässt das Abspielen ganzer Playlists scheitern, zum Beispiel ohne Netz. */
    var contextFailure: Exception? = null

    /** Wie oft eine Playlist oder ein Album gestartet wurde. */
    var contextStarts = 0
        private set

    override suspend fun playInContext(contextUri: String, trackUri: String?, index: Int?, shuffle: Boolean) {
        contextStarts++
        delay(COMMAND_DELAY_MS)
        contextFailure?.let { throw it }
        val id = contextUri.substringAfterLast(':')
        val tracks = data.tracksOf(id).ifEmpty { data.tracks.filter { it.albumUri == contextUri }.take(12) }.ifEmpty { data.tracks }
        queue = if (shuffle) tracks.shuffled() else tracks
        show(trackUri?.let { uri -> queue.indexOfFirst { it.uri == uri }.takeIf { it >= 0 } } ?: index ?: 0)
        rebase { it.copy(isShuffling = shuffle) }
    }

    var rememberedSession: Pair<String?, List<String>>? = null
        private set

    override fun rememberSession(contextUri: String?, trackUris: List<String>) {
        rememberedSession = contextUri to trackUris
    }

    override suspend fun playTracks(trackUris: List<String>, startIndex: Int) {
        delay(COMMAND_DELAY_MS)
        val byUri = data.tracks.associateBy { it.uri }
        queue = trackUris.mapNotNull(byUri::get)
        show(startIndex)
    }

    override fun applyOptimisticTrack(track: Track, startPositionMs: Long) {
        _playerState.value = stateOf(track, startPositionMs)
    }

    override fun applyOptimisticEpisode(episode: PodcastEpisode, startPositionMs: Long) {
        _playerState.value = stateOf(episode, startPositionMs)
    }

    override fun revertOptimisticState() = Unit
    /** Der Fernseher antwortet nie; bei allen anderen meldet Spotify nach dem Wechsel noch kurz das alte Gerät. */
    override suspend fun transferToDevice(device: PlaybackDevice) {
        delay(DEVICE_SWITCH_MS)
        if (device.id == "tv") {
            throw UserMessageException(currentAppStrings.playerTexts.deviceNotResponding.fill("name" to device.name))
        }
        scope.launch {
            delay(DEVICE_REPORT_LAG_MS)
            data.reportedDeviceId = device.id
        }
    }
    override suspend fun togglePlayPause() = if (_playerState.value.isPaused) resume() else pause()
    override suspend fun resume() = rebase { it.copy(isPaused = false) }
    override suspend fun pause() = rebase { it.copy(isPaused = true) }

    override suspend fun skipNext() {
        delay(COMMAND_DELAY_MS)
        show(index + 1)
    }

    override suspend fun skipPrevious() {
        delay(COMMAND_DELAY_MS)
        show(index - 1)
    }

    override suspend fun seekTo(positionMs: Long) = rebase { it.copy(playbackPosition = positionMs.coerceIn(0L, it.duration)) }
    override suspend fun seekToRelative(offsetMs: Long) =
        rebase { it.copy(playbackPosition = (it.playbackPosition + offsetMs).coerceIn(0L, it.duration)) }

    override suspend fun setPlaybackSpeed(speed: Float) = rebase { it.copy(playbackSpeed = speed) }
    override suspend fun setShuffle(enabled: Boolean) = rebase { it.copy(isShuffling = enabled) }
    override suspend fun setRepeat(mode: RepeatMode) = rebase { it.copy(repeatMode = mode) }

    override suspend fun addToQueue(uri: String) {
        val track = data.tracks.firstOrNull { it.uri == uri } ?: return
        queue = queue.take(index + 1) + track + queue.drop(index + 1)
    }

    override suspend fun setVolume(volumePercent: Int, deviceId: String?) = Unit
    override suspend fun isUriInLibrary(uri: String): Boolean? = null
    override suspend fun setUriInLibrary(uri: String, added: Boolean): Boolean = false

    private companion object {
        const val COMMAND_DELAY_MS = 180L
        const val DEVICE_SWITCH_MS = 2_000L
        const val DEVICE_REPORT_LAG_MS = 2_000L
    }
}
