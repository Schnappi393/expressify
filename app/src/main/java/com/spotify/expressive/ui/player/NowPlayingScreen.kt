@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
)

package com.spotify.expressive.ui.player

import android.os.SystemClock
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.spotify.expressive.domain.playback.SongLoop
import com.spotify.expressive.domain.playback.isOnThisPhone
import com.spotify.expressive.domain.playback.minLoopMs
import com.spotify.expressive.domain.playback.playingShowId
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playbackRuleTexts
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode as ComposeRepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.input.pointer.util.VelocityTracker
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.spotify.expressive.ui.theme.AlbumPaletteExtractor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import com.spotify.expressive.ui.components.ExpressiveDropdownMenu
import com.spotify.expressive.ui.components.ExpressiveMenuItem
import androidx.compose.runtime.DisposableEffect
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.ui.components.EpisodeDetailSheet
import java.util.Locale
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.data.audio.SleepTimerState
import com.spotify.expressive.data.lyrics.LyricsLine
import com.spotify.expressive.data.lyrics.LyricsTranslationManager
import com.spotify.expressive.data.lyrics.LyricsTranslationUiState
import com.spotify.expressive.data.lyrics.LyricsUiState
import com.spotify.expressive.data.lyrics.LyricsWord
import com.spotify.expressive.data.remote.openEpisodeVideoInSpotify
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.data.settings.LyricsTranslationLanguage
import com.spotify.expressive.data.settings.ThemeMode
import com.spotify.expressive.data.settings.VisualizerStyle
import com.spotify.expressive.domain.model.PlaybackDevice
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.RepeatMode
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ExpressiveLikeButton
import com.spotify.expressive.ui.components.MorphingPlayPauseButton
import com.spotify.expressive.ui.components.ShareCardGenerator
import com.spotify.expressive.ui.components.SongMenuItems
import com.spotify.expressive.ui.components.WavyLinearProgressIndicator
import com.spotify.expressive.ui.components.formatDuration
import com.spotify.expressive.ui.i18n.LocalAppStrings
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

@Immutable
private data class NowPlayingCoverSnapshot(
    val trackKey: String,
    val coverUrl: String?,
    val title: String,
)

/**
 * Vollbild-Player (`NowPlayingScreen`) mit:
 * - Leicht abgesetzter Statusleiste oben + abgerundeten oberen Sheet-Ecken (`36.dp`)
 * - Harmonisch aufgeteiltem Cover-Art-, Info-, Progress- und Button-Layout (deutlich höher platziert)
 * - 120Hz Zero-Recomposition Live-Lyrics (`graphicsLayer`-Only Wort-Highlighting ohne Text-Layout-Pass)
 */
@Composable
fun NowPlayingScreen(
    playerState: PlayerUiState,
    livePositionMsFlow: StateFlow<Long>,
    isLiked: Boolean,
    isRemoteConnected: Boolean,
    devices: List<PlaybackDevice>,
    lyricsState: LyricsUiState,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekToFraction: (Float) -> Unit,
    onSeekToMs: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenDevices: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onReconnectRemote: () -> Unit,
    onRetryLyrics: () -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit = {},
    onResetLyricsOffset: () -> Unit = {},
    onAddToPlaylist: ((Track) -> Unit)? = null,
    isEpisodeSaved: Boolean = false,
    sleepTimerSecondsLeft: Int? = null,
    sleepTimerState: SleepTimerState = SleepTimerState(),
    needsRemoteAuthorization: Boolean = false,
    nextQueueCoverUrl: String? = null,
    upcomingCoverUrls: List<String> = emptyList(),
    previousTrackCoverUrl: String? = null,
    onPreviewThemeCover: (String?) -> Unit = {},
    isBackHandlerEnabled: Boolean = true,
    sheetBackProgress: Animatable<Float, AnimationVector1D> = remember { Animatable(0f) },
    lyricsTranslationManager: LyricsTranslationManager? = null,
    onToggleLyricsTranslation: (Boolean) -> Unit = {},
    onSelectLyricsTranslationLang: (String) -> Unit = {},
    onAuthorizeRemote: () -> Unit = onReconnectRemote,
    isRemoteConnecting: Boolean = false,
    onSwitchToThisPhone: () -> Unit = onReconnectRemote,
    onOpenOfficialSpotify: () -> Unit = {},
    onSeekForward15s: () -> Unit = {},
    onSeekBack15s: () -> Unit = {},
    onSetPlaybackSpeed: (Float) -> Unit = {},
    onToggleSaveEpisode: () -> Unit = {},
    onSetSleepTimer: (Int) -> Unit = {},
    onSetSleepTimerEndOfEpisode: () -> Unit = {},
    onSetSleepTimerFadeOutEnabled: (Boolean) -> Unit = {},
    onSetSleepTimerFadeOutDuration: (Int) -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onOpenSongCredits: ((Track) -> Unit)? = null,
    onOpenPodcastShow: ((String) -> Unit)? = null,
    onOpenQueue: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onOpenArtist: (PlayerArtistRef) -> Unit = {},
    onOpenAlbum: () -> Unit = {},
    onOpenDeskMode: () -> Unit = {},
    onOpenMusicAlarm: (() -> Unit)? = null,
    deviceSwitch: PlayerViewModel.DeviceSwitchUiState = PlayerViewModel.DeviceSwitchUiState(),
    onStartDevicesPolling: () -> Unit = {},
    onStopDevicesPolling: () -> Unit = {},
    onSetRemoteVolume: (Int) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    rulesState: PlaybackRulesUiState? = null,
    rulesActions: PlaybackRulesActions? = null,
) {
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val settings = LocalAppSettings.current
    val strings = LocalAppStrings.current
    val texts = strings.playerTexts
    val context = LocalContext.current

    val currentTrack = remember(playerState.trackUri, playerState.title, playerState.artist, playerState.coverUrl) {
        if (playerState.hasTrack && !playerState.isPodcastEpisode) {
            Track(
                id = playerState.trackId ?: (playerState.trackUri?.substringAfterLast(':') ?: ""),
                uri = playerState.trackUri.orEmpty(),
                name = playerState.title,
                artists = if (playerState.artist.isNotBlank()) listOf(playerState.artist) else emptyList(),
                albumName = playerState.album,
                albumUri = playerState.albumUri,
                imageUrl = playerState.coverUrl,
                durationMs = playerState.duration,
            )
        } else null
    }

    val currentPodcastEpisode = remember(playerState, isEpisodeSaved) {
        if (playerState.isPodcastEpisode) {
            PodcastEpisode(
                id = playerState.trackId ?: (playerState.trackUri?.substringAfterLast(':') ?: ""),
                uri = playerState.trackUri.orEmpty(),
                name = playerState.title,
                description = playerState.episodeDescription,
                htmlDescription = playerState.episodeHtmlDescription,
                durationMs = playerState.duration,
                releaseDate = null,
                imageUrl = playerState.coverUrl,
                resumePositionMs = playerState.playbackPosition,
                showId = playerState.podcastShowId,
                showName = playerState.podcastShowName ?: playerState.artist,
                isSaved = isEpisodeSaved,
            )
        } else null
    }

    var showDeviceDialog by remember { mutableStateOf(false) }
    var showLyricsView by rememberSaveable { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    // Gehört zu genau diesem Song und schließt sich beim Wechsel
    var showSongSpotSheet by remember(playerState.trackUri) { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showEpisodeDetailSheet by remember { mutableStateOf(false) }
    var showArtistPickerSheet by remember { mutableStateOf(false) }
    var showTranslationLangMenu by remember { mutableStateOf(false) }
    var showPodcastOptionsMenu by remember { mutableStateOf(false) }
    var showTopOptionsMenu by remember { mutableStateOf(false) }
    var quoteSheetInitialIndex by remember { mutableStateOf<Int?>(null) }
    var translationState by remember { mutableStateOf<LyricsTranslationUiState>(LyricsTranslationUiState.Off) }

    // On-Device Live-Übersetzung (Google ML Kit) für die geladenen Lyrics
    LaunchedEffect(
        lyricsState,
        settings.lyricsTranslationFeatureEnabled,
        settings.lyricsTranslationEnabled,
        settings.lyricsTranslationTargetLang,
        showLyricsView,
        lyricsTranslationManager,
    ) {
        if (!settings.lyricsTranslationFeatureEnabled || !settings.lyricsTranslationEnabled || lyricsTranslationManager == null) {
            translationState = LyricsTranslationUiState.Off
            return@LaunchedEffect
        }
        if (!showLyricsView) return@LaunchedEffect
        val loaded = lyricsState as? LyricsUiState.Loaded ?: run {
            translationState = LyricsTranslationUiState.Off
            return@LaunchedEffect
        }
        val trackKey = playerState.trackId ?: loaded.trackUri.ifBlank { playerState.title }
        lyricsTranslationManager.translateLyrics(
            trackId = trackKey,
            lines = loaded.lines,
            targetLangCode = settings.lyricsTranslationTargetLang,
            onStateChange = { next -> translationState = next },
        )
    }

    val artistChoices = remember(playerState.artistRefs, playerState.artist) {
        if (playerState.artistRefs.isNotEmpty()) {
            playerState.artistRefs
        } else {
            playerState.artist
                .split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
                .map { name -> PlayerArtistRef(id = "", name = name, uri = "") }
        }
    }

    val handleArtistTap: () -> Unit = {
        if (playerState.hasTrack && !playerState.isPodcastEpisode && artistChoices.isNotEmpty()) {
            if (settings.hapticFeedbackEnabled) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            }
            if (artistChoices.size == 1) {
                onOpenArtist(artistChoices.first())
            } else {
                showArtistPickerSheet = true
            }
        }
    }

    val handleTitleTap: () -> Unit = {
        if (playerState.hasTrack) {
            if (settings.hapticFeedbackEnabled) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            }
            if (playerState.isPodcastEpisode) {
                playerState.podcastShowId?.let { showId ->
                    onOpenPodcastShow?.invoke(showId)
                    onDismiss()
                } ?: onOpenAlbum()
            } else {
                onOpenAlbum()
            }
        }
    }
    // Wird ausschließlich in Draw-Phase und Gesten gelesen → keine Recomposition beim Ziehen der Karte
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var dragReturnJob by remember { mutableStateOf<Job?>(null) }

    // 120Hz Zero-Recomposition Cover-Swipe-Physik:
    // Animatable(0f) wird ausschließlich in der Draw-Phase (Modifier.graphicsLayer) gelesen → 0 Recompositions beim Ziehen!
    // Alle Cover-Animationen laufen exklusiv über einen einzelnen `coverAnimJob` im `coverSwipeScope`,
    // damit Metadaten-Updates (coverUrl/title) niemals eine laufende Animation mitten im Flug abbrechen können.
    val coverSwipeScope = rememberCoroutineScope()
    val coverOffsetX = remember { Animatable(0f) }
    var coverAnimJob by remember { mutableStateOf<Job?>(null) }
    var coverWidthPx by remember { mutableFloatStateOf(0f) }
    // +1 = neuer Song fliegt von rechts ein (Skip Next), -1 = von links (Skip Prev), 0 = kein aktiver Swipe
    var pendingIncomingDirection by remember { mutableIntStateOf(0) }
    var isCoverExiting by remember { mutableStateOf(false) }
    var isOptimisticEntering by remember { mutableStateOf(false) }
    var displayedCoverUrl by remember { mutableStateOf(playerState.coverUrl) }
    var displayedCoverTitle by remember { mutableStateOf(playerState.title) }
    val currentTrackKey = playerState.trackUri ?: "${playerState.title}_${playerState.artist}"
    var lastCoverTrackKey by remember { mutableStateOf(currentTrackKey) }

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnSkipNext by rememberUpdatedState(onSkipNext)
    val currentOnSkipPrevious by rememberUpdatedState(onSkipPrevious)
    val currentCanSkipNext by rememberUpdatedState(playerState.canSkipNext)
    val currentCanSkipPrevious by rememberUpdatedState(playerState.canSkipPrevious)
    val currentHapticsEnabled by rememberUpdatedState(settings.hapticFeedbackEnabled)
    val currentNextQueueCoverUrl by rememberUpdatedState(nextQueueCoverUrl)
    val currentPreviousTrackCoverUrl by rememberUpdatedState(previousTrackCoverUrl)
    val currentLivePositionMsFlow by rememberUpdatedState(livePositionMsFlow)
    val currentCoverUrl by rememberUpdatedState(playerState.coverUrl)
    val currentCoverTitle by rememberUpdatedState(playerState.title)
    val currentOnPreviewThemeCover by rememberUpdatedState(onPreviewThemeCover)

    fun runCoverAnim(block: suspend () -> Unit) {
        coverAnimJob?.cancel()
        coverAnimJob = coverSwipeScope.launch {
            block()
        }
    }

    // Preload der nächsten 3 & des vorherigen Album-Covers (Coil) UND deren dynamischer Farbpaletten im Hintergrund
    LaunchedEffect(nextQueueCoverUrl, upcomingCoverUrls, previousTrackCoverUrl) {
        (listOfNotNull(nextQueueCoverUrl, previousTrackCoverUrl) + upcomingCoverUrls)
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { url ->
                if (url.startsWith("http")) {
                    runCatching {
                        val request = ImageRequest.Builder(context)
                            .data(url)
                            .build()
                        SingletonImageLoader.get(context).enqueue(request)
                    }
                }
                AlbumPaletteExtractor.preload(context, url)
            }
    }

    // Lautlose Metadaten-Synchronisation (rührt `coverOffsetX` und `coverAnimJob` niemals an!)
    LaunchedEffect(playerState.coverUrl, playerState.title) {
        if (!isCoverExiting && !isOptimisticEntering) {
            displayedCoverUrl = playerState.coverUrl
            displayedCoverTitle = playerState.title
        }
    }

    // Reagiert strikt NUR auf echte Trackwechsel (`currentTrackKey`):
    // Startet Animationen stets im überlebenden `coverSwipeScope` (über `runCoverAnim`),
    // sodass nachfolgende State-Updates die Einflug-Animation niemals abbrechen oder einfrieren!
    LaunchedEffect(currentTrackKey) {
        if (currentTrackKey == lastCoverTrackKey) return@LaunchedEffect
        lastCoverTrackKey = currentTrackKey
        currentOnPreviewThemeCover(null)

        val incomingDir = pendingIncomingDirection
        val alreadyEnteredOptimistically = isOptimisticEntering
        isOptimisticEntering = false
        isCoverExiting = false
        pendingIncomingDirection = 0

        if (alreadyEnteredOptimistically) {
            // Cover fliegt bereits optimistisch mit vollem Schwung herein → Laufenden Job NICHT unterbrechen!
            displayedCoverUrl = currentCoverUrl
            displayedCoverTitle = currentCoverTitle
            if (coverAnimJob?.isActive != true && abs(coverOffsetX.value) > 0.5f) {
                runCoverAnim {
                    coverOffsetX.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.84f,
                            stiffness = 850f,
                        ),
                    )
                }
            }
        } else if (incomingDir != 0) {
            runCoverAnim {
                val refW = coverWidthPx.takeIf { it > 0f } ?: 360f
                val exitDist = (refW * 1.08f).coerceAtLeast(360f)
                val enterDist = (refW * 0.96f).coerceAtLeast(320f)
                val remainingExitFraction = (1f - (abs(coverOffsetX.value) / exitDist)).coerceIn(0f, 1f)
                if (remainingExitFraction > 0.12f) {
                    val exitMs = (115f * remainingExitFraction).roundToInt().coerceIn(35, 115)
                    coverOffsetX.animateTo(
                        targetValue = -incomingDir * exitDist,
                        animationSpec = tween(durationMillis = exitMs, easing = FastOutLinearInEasing),
                    )
                }
                displayedCoverUrl = currentCoverUrl
                displayedCoverTitle = currentCoverTitle
                coverOffsetX.snapTo(incomingDir * enterDist)
                coverOffsetX.animateTo(
                    targetValue = 0f,
                    initialVelocity = -incomingDir * 1_800f,
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = 850f,
                    ),
                )
            }
        } else {
            displayedCoverUrl = currentCoverUrl
            displayedCoverTitle = currentCoverTitle
            if (abs(coverOffsetX.value) > 0.5f) {
                runCoverAnim {
                    coverOffsetX.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.84f,
                            stiffness = 850f,
                        ),
                    )
                }
            }
        }
    }

    // RECORD_AUDIO für den echten Audio-Visualizer (einmal pro Sitzung anfragen)
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var askedAudioPermission by rememberSaveable { mutableStateOf(false) }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted -> hasAudioPermission = granted }
    LaunchedEffect(settings.visualizerEnabled) {
        if (settings.visualizerEnabled && !hasAudioPermission && !askedAudioPermission) {
            askedAudioPermission = true
            runCatching { audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
        }
    }

    val visualizerState = rememberAudioVisualizerState(
        enabled = settings.visualizerEnabled && !showLyricsView,
        isPlaying = playerState.isPlaying,
        barCount = settings.visualizerBarCount,
        sensitivity = settings.visualizerSensitivity,
        smoothing = settings.visualizerSmoothing,
        hasAudioPermission = hasAudioPermission,
        keepCapturing = settings.visualizerEnabled,
        playbackPositionProvider = { livePositionMsFlow.value },
    )

    // Lyrics-Timing-Korrektur (Einstellungen) direkt auf die Live-Position anwenden
    val lyricsOffsetMs = settings.lyricsOffsetMs
    val lyricsPositionFlow = remember { MutableStateFlow(livePositionMsFlow.value) }
    LaunchedEffect(livePositionMsFlow, lyricsOffsetMs) {
        livePositionMsFlow.collect { pos ->
            lyricsPositionFlow.value = (pos + lyricsOffsetMs).coerceAtLeast(0L)
        }
    }

    // Strikte Rücksprung-Hierarchie Stufe 3 (120Hz Predictive Back ohne Recomposition):
    // Nur aktiv, wenn NowPlayingScreen tatsächlich sichtbar und kein lokales Modal-Sheet offen ist.
    // Bei offenen Lyrics zieht Zurück nur die Lyrics-Ansicht zum Cover zurück; sonst schrumpft und gleitet
    // der Vollbild-Player live mit dem Finger Richtung Mini-Player, während der Hintergrund aufsteigt.
    val hasLocalModalOpen = showDeviceDialog ||
        showSpeedSheet ||
        showSongSpotSheet ||
        showSleepTimerSheet ||
        showEpisodeDetailSheet ||
        showArtistPickerSheet ||
        showTranslationLangMenu ||
        showPodcastOptionsMenu ||
        showTopOptionsMenu ||
        quoteSheetInitialIndex != null
    val lyricsBackProgress = remember { Animatable(0f) }
    var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    LaunchedEffect(showLyricsView) {
        if (showLyricsView) {
            lyricsBackProgress.snapTo(0f)
        }
    }
    PredictiveBackHandler(enabled = isBackHandlerEnabled && !hasLocalModalOpen) { progress ->
        val startedInLyrics = showLyricsView
        val activeProgress = if (startedInLyrics) lyricsBackProgress else sheetBackProgress
        try {
            progress.collect { backEvent ->
                backSwipeEdge = backEvent.swipeEdge
                activeProgress.snapTo(backEvent.progress)
            }
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            if (startedInLyrics) {
                showLyricsView = false
            } else {
                onDismiss()
            }
        } catch (_: CancellationException) {
            activeProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.76f,
                    stiffness = 580f,
                ),
            )
        }
    }

    // Federnde Cover-Skalierung: 0.88f bei Pause -> 1.0f bei Play
    val coverScale by animateFloatAsState(
        targetValue = if (!settings.coverSpringAnimation || playerState.isPlaying) 1.0f else 0.88f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "nowPlayingCoverScale",
    )
    val coverShadowElevation by animateDpAsState(
        targetValue = if (playerState.isPlaying) 32.dp else 8.dp,
        animationSpec = motion.defaultSpatialSpec(),
        label = "nowPlayingCoverElevation",
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (!settings.coverSpringAnimation) 0.25f else if (playerState.isPlaying) 0.52f else 0.16f,
        animationSpec = motion.defaultEffectsSpec(),
        label = "nowPlayingGlowAlpha",
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val primaryContainerColor = MaterialTheme.colorScheme.primaryContainer
    val secondaryContainerColor = MaterialTheme.colorScheme.secondaryContainer
    val surfaceLowColor = MaterialTheme.colorScheme.surfaceContainerLow
    val backgroundColor = MaterialTheme.colorScheme.background

    // Oben wieder exakt wie davor: abgerundete 36dp-Player-Karte unterhalb der Statusleiste mit
    // dezentem Statusbar-Streifen. Beim Herunterziehen blendet der Streifen sofort aus, sodass
    // MainScaffold hinter der sich synchron verschiebenden Karte jederzeit sichtbar bleibt.
    val statusBarBackdropColor = remember(backgroundColor, primaryContainerColor) {
        lerp(backgroundColor, primaryContainerColor, 0.22f)
    }
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val sheetTopShape = remember { RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp) }

    val sheetReturnSpec = motion.fastSpatialSpec<Float>()
    fun returnSheetToTop() {
        dragReturnJob?.cancel()
        dragReturnJob = coverSwipeScope.launch {
            animate(
                initialValue = dragOffsetY,
                targetValue = 0f,
                animationSpec = sheetReturnSpec,
            ) { value, _ -> dragOffsetY = value }
        }
    }

    val sheetDragModifier = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragStart = { dragReturnJob?.cancel() },
            onVerticalDrag = { change, dragAmount ->
                val next = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                if (next > 0f || dragOffsetY > 0f) {
                    change.consume()
                    dragOffsetY = next
                }
            },
            onDragEnd = {
                if (dragOffsetY > 220f) {
                    currentOnDismiss()
                } else {
                    returnSheetToTop()
                }
            },
            onDragCancel = { returnSheetToTop() },
        )
    }

    val predictiveSheetShape = remember { RoundedCornerShape(36.dp) }
    val coverShape = remember { RoundedCornerShape(32.dp) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val p = sheetBackProgress.value
                val scrimAlpha = 0.42f * (1f - (dragOffsetY / 720f).coerceIn(0f, 1f))
                val effectiveScrim = (scrimAlpha * (1f - p * 0.82f)).coerceIn(0f, 0.42f)
                if (effectiveScrim > 0.001f) {
                    drawRect(Color.Black.copy(alpha = effectiveScrim))
                }
            },
    ) {
        // Nur der obere Statusbar-Streifen (hinter den abgerundeten oberen Ecken) – blendet beim Ziehen/Back sofort aus
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusBarTopPadding + 42.dp)
                .graphicsLayer {
                    val dragAlpha = 1f - (dragOffsetY / 64f).coerceIn(0f, 1f)
                    alpha = dragAlpha * (1f - sheetBackProgress.value * 2.2f).coerceIn(0f, 1f)
                }
                .background(statusBarBackdropColor),
        )

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 4.dp)
                .graphicsLayer {
                    val p = sheetBackProgress.value
                    val scale = 1f - p * 0.13f
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 0.78f)
                    val dir = if (backSwipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                    translationX = dir * p * 28.dp.toPx()
                    translationY = dragOffsetY + p * 116.dp.toPx()
                    alpha = (1f - p * 0.18f).coerceIn(0f, 1f)
                    if (p > 0.001f) {
                        shape = predictiveSheetShape
                        clip = true
                    }
                }
                .then(if (!showLyricsView) sheetDragModifier else Modifier),
            shape = sheetTopShape,
            color = backgroundColor,
            contentColor = MaterialTheme.colorScheme.onBackground,
            tonalElevation = 4.dp,
            shadowElevation = 16.dp,
        ) {
            val isPureOledNowPlaying = settings.themeMode == ThemeMode.OLED_BLACK
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isPureOledNowPlaying) {
                            Modifier.background(Color.Black)
                        } else {
                            Modifier.background(
                                Brush.verticalGradient(
                                    colors = if (showLyricsView) {
                                        listOf(
                                            primaryContainerColor.copy(alpha = 0.86f),
                                            secondaryContainerColor.copy(alpha = 0.48f),
                                            backgroundColor,
                                        )
                                    } else {
                                        listOf(
                                            primaryContainerColor.copy(alpha = 0.72f),
                                            surfaceLowColor,
                                            backgroundColor,
                                        )
                                    },
                                ),
                            )
                        },
                    ),
            ) {
                // Konfigurierbarer Vollbild-Blur aus dem aktuellen Album-Cover (im Pure OLED Modus deaktiviert)
                val backdropCoverUrl = displayedCoverUrl ?: playerState.coverUrl
                if (!isPureOledNowPlaying && settings.appBlurEnabled && settings.nowPlayingBackdropBlurDp > 0 && !backdropCoverUrl.isNullOrBlank()) {
                    ArtworkImage(
                        imageUrl = backdropCoverUrl,
                        contentDescription = null,
                        shape = RoundedCornerShape(0.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = 1.35f
                                scaleY = 1.35f
                                alpha = if (showLyricsView) 0.62f else 0.5f
                            }
                            .blur(settings.nowPlayingBackdropBlurDp.dp),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        backgroundColor.copy(alpha = 0.18f),
                                        backgroundColor.copy(alpha = 0.42f),
                                        backgroundColor.copy(alpha = 0.82f),
                                    ),
                                ),
                            ),
                    )
                }

                if (showLyricsView) {
                    AmllFluidMeshBackground(
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        tertiaryColor = MaterialTheme.colorScheme.tertiary,
                        isPlaying = playerState.isPlaying,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp)
                        .padding(
                            top = 10.dp,
                            bottom = 36.dp,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Dezenter Sheet-Griff oben in der abgerundeten Karte (auch im Lyrics-Modus ziehbar)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (showLyricsView) sheetDragModifier else Modifier)
                            .padding(bottom = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)),
                        )
                    }

                    // Aufgeräumte Top-Leiste: Minimieren (+ Sleep-Timer-Pill nur wenn aktiv) | View-Toggle & 3-Punkte-Menü
                    val effectiveTimerSeconds = sleepTimerState.secondsLeftOrNull ?: sleepTimerSecondsLeft
                    val isTimerActive = effectiveTimerSeconds != null
                    val isFadingNow = sleepTimerState.isFadingOut
                    val activeDeviceName = remember(devices, isRemoteConnected) {
                        devices.firstOrNull { it.isActive }?.name?.takeIf { it.isNotBlank() }
                            ?: if (isRemoteConnected) "App Remote" else null
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    if (settings.hapticFeedbackEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    }
                                    onDismiss()
                                },
                                shapes = IconButtonDefaults.shapes(
                                    shape = CircleShape,
                                    pressedShape = RoundedCornerShape(12.dp),
                                ),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = texts.minimize,
                                )
                            }

                            // Sleep-Timer Live-Countdown-Pill erscheint nur, wenn ein Timer aktiv läuft oder ausblendet
                            AnimatedVisibility(
                                visible = isTimerActive || isFadingNow,
                                enter = fadeIn(animationSpec = motion.fastEffectsSpec()),
                                exit = fadeOut(animationSpec = motion.fastEffectsSpec()),
                            ) {
                                val fadePulseTransition = rememberInfiniteTransition(label = "sleepFadePulse")
                                val fadePulseAlpha by fadePulseTransition.animateFloat(
                                    initialValue = 0.62f,
                                    targetValue = 1.0f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                                        repeatMode = ComposeRepeatMode.Reverse,
                                    ),
                                    label = "sleepFadePulseAlpha",
                                )
                                Surface(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        showSleepTimerSheet = true
                                    },
                                    shape = RoundedCornerShape(50),
                                    color = if (isFadingNow) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    modifier = Modifier
                                        .height(40.dp)
                                        .graphicsLayer {
                                            alpha = if (isFadingNow) fadePulseAlpha else 1f
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Timer,
                                            contentDescription = texts.sleepTimer,
                                            tint = if (isFadingNow) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            },
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = if (isFadingNow) {
                                                texts.fadingOut
                                            } else {
                                                formatTimerCountdown(effectiveTimerSeconds ?: 0)
                                            },
                                            style = MaterialTheme.typography.labelSmallEmphasized,
                                            color = if (isFadingNow) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            },
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val lyricsButtonContainer by animateColorAsState(
                                targetValue = if (showLyricsView) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                animationSpec = motion.fastEffectsSpec(),
                                label = "lyricsBtnContainer",
                            )
                            val lyricsButtonContent by animateColorAsState(
                                targetValue = if (showLyricsView) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                animationSpec = motion.fastEffectsSpec(),
                                label = "lyricsBtnContent",
                            )

                            if (playerState.isPodcastEpisode) {
                                FilledTonalIconButton(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        showEpisodeDetailSheet = true
                                    },
                                    shapes = IconButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(12.dp),
                                    ),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.GraphicEq,
                                        contentDescription = texts.chaptersAndNotes,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            } else {
                                FilledTonalIconButton(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        showLyricsView = !showLyricsView
                                    },
                                    shapes = IconButtonDefaults.shapes(
                                        shape = if (showLyricsView) RoundedCornerShape(14.dp) else CircleShape,
                                        pressedShape = RoundedCornerShape(12.dp),
                                    ),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = lyricsButtonContainer,
                                        contentColor = lyricsButtonContent,
                                    ),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = if (showLyricsView) Icons.Filled.Album else Icons.Filled.Lyrics,
                                        contentDescription = if (showLyricsView) strings.showCoverCd else strings.showSyncedLyricsCd,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            // Zentrales 3-Punkte-Menü für alle weiteren Player-Funktionen
                            Box {
                                FilledTonalIconButton(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        showTopOptionsMenu = true
                                    },
                                    shapes = IconButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(12.dp),
                                    ),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = texts.moreOptions,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                ExpressiveDropdownMenu(
                                    expanded = showTopOptionsMenu,
                                    onDismissRequest = { showTopOptionsMenu = false },
                                ) {
                                    if (!playerState.isPodcastEpisode) {
                                        // Bleibt beim Tippen offen, damit der neue Modus sichtbar ist
                                        ExpressiveMenuItem(
                                            text = when (playerState.repeatMode) {
                                                RepeatMode.OFF -> texts.repeatOff
                                                RepeatMode.ALL -> texts.repeatAll
                                                RepeatMode.ONE -> texts.repeatOne
                                            },
                                            icon = if (playerState.repeatMode == RepeatMode.ONE) {
                                                Icons.Rounded.RepeatOne
                                            } else {
                                                Icons.Rounded.Repeat
                                            },
                                            highlighted = playerState.repeatMode != RepeatMode.OFF,
                                            onClick = {
                                                if (settings.hapticFeedbackEnabled) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                }
                                                onCycleRepeat()
                                            },
                                        )
                                    }

                                    ExpressiveMenuItem(
                                        text = if (activeDeviceName != null) {
                                            texts.playbackDeviceNamed.fill("name" to activeDeviceName)
                                        } else {
                                            texts.playbackDevice
                                        },
                                        icon = Icons.Rounded.Devices,
                                        highlighted = activeDeviceName != null,
                                        onClick = {
                                            showTopOptionsMenu = false
                                            onOpenDevices()
                                            showDeviceDialog = true
                                        },
                                    )

                                    ExpressiveMenuItem(
                                        text = if (effectiveTimerSeconds != null) {
                                            texts.sleepTimerRunning.fill("time" to formatTimerCountdown(effectiveTimerSeconds))
                                        } else {
                                            texts.sleepTimer
                                        },
                                        icon = Icons.Rounded.Timer,
                                        highlighted = isTimerActive,
                                        onClick = {
                                            showTopOptionsMenu = false
                                            showSleepTimerSheet = true
                                        },
                                    )

                                    if (onOpenMusicAlarm != null) {
                                        ExpressiveMenuItem(
                                            text = strings.musicAlarm,
                                            icon = Icons.Rounded.Alarm,
                                            onClick = {
                                                showTopOptionsMenu = false
                                                onOpenMusicAlarm()
                                            },
                                        )
                                    }

                                    ExpressiveMenuItem(
                                        text = strings.equalizer,
                                        icon = Icons.Rounded.Equalizer,
                                        onClick = {
                                            showTopOptionsMenu = false
                                            onOpenEqualizer()
                                        },
                                    )

                                    ExpressiveMenuItem(
                                        text = strings.oledDeskMode,
                                        icon = Icons.Rounded.Bedtime,
                                        onClick = {
                                            showTopOptionsMenu = false
                                            onOpenDeskMode()
                                        },
                                    )

                                    if (currentTrack != null) {
                                        SongMenuItems(
                                            track = currentTrack,
                                            onClose = { showTopOptionsMenu = false },
                                            knownArtists = playerState.artistRefs,
                                        )
                                    }

                                    if (currentTrack != null && rulesActions != null && playerState.duration >= MIN_SONG_FOR_RANGE_MS) {
                                        ExpressiveMenuItem(
                                            text = strings.playbackRuleTexts.songSpot,
                                            icon = Icons.Rounded.ContentCut,
                                            highlighted = rulesState?.songs?.containsKey(currentTrack.uri) == true,
                                            onClick = {
                                                showTopOptionsMenu = false
                                                showSongSpotSheet = true
                                            },
                                        )
                                    }

                                    if (!playerState.isPodcastEpisode && onOpenSongCredits != null && currentTrack != null) {
                                        ExpressiveMenuItem(
                                            text = strings.songCredits,
                                            icon = Icons.Rounded.Info,
                                            onClick = {
                                                showTopOptionsMenu = false
                                                onOpenSongCredits(currentTrack)
                                            },
                                        )
                                    }

                                    ExpressiveMenuItem(
                                        text = strings.shareAsCard,
                                        icon = Icons.Rounded.Share,
                                        onClick = {
                                            showTopOptionsMenu = false
                                            val spotifyUrl = playerState.trackUri?.let { uri ->
                                                val parts = uri.split(':')
                                                if (parts.size >= 3) "https://open.spotify.com/${parts[1]}/${parts[2]}" else null
                                            }
                                            coverSwipeScope.launch {
                                                ShareCardGenerator.shareTrackCard(
                                                    context = context,
                                                    title = playerState.title,
                                                    artist = playerState.artist,
                                                    album = playerState.album,
                                                    coverUrl = playerState.coverUrl,
                                                    spotifyUrl = spotifyUrl,
                                                    onResult = { res ->
                                                        res.onFailure { err ->
                                                            onShowMessage(texts.shareCardFailed.fill("error" to err.message))
                                                        }
                                                    },
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Fester, stabiler Mittelbereich (weight = 1f): Cover + Titel/Künstler ODER
                    // Lyrics-Header + 120Hz Apple-Music-Lyrics mit reinem Crossfade (AnimatedContent),
                    // sodass sich die Y-Position des Covers beim Ein-/Ausblenden der Lyrics nicht um 1 px verschiebt.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedContent(
                            targetState = showLyricsView,
                            transitionSpec = {
                                if (targetState) {
                                    // Expressive Lyrics-Öffnen-Animation (weiches Hochgleiten + Scale + Fade)
                                    (fadeIn(animationSpec = tween(durationMillis = 340)) +
                                        scaleIn(
                                            initialScale = 0.92f,
                                            animationSpec = motion.defaultSpatialSpec(),
                                        ) +
                                        slideInVertically(
                                            animationSpec = motion.defaultSpatialSpec(),
                                            initialOffsetY = { fullHeight -> fullHeight / 12 },
                                        )) togetherWith
                                        (fadeOut(animationSpec = tween(durationMillis = 220)) +
                                            scaleOut(
                                                targetScale = 0.88f,
                                                animationSpec = motion.fastSpatialSpec(),
                                            ))
                                } else {
                                    // Lyrics schließen: Cover blendet zentriert ohne vertikalen Sprung wieder ein
                                    (fadeIn(animationSpec = tween(durationMillis = 280)) +
                                        scaleIn(
                                            initialScale = 0.94f,
                                            animationSpec = motion.defaultSpatialSpec(),
                                        )) togetherWith
                                        (fadeOut(animationSpec = tween(durationMillis = 200)) +
                                            scaleOut(
                                                targetScale = 0.92f,
                                                animationSpec = motion.fastSpatialSpec(),
                                            ) +
                                            slideOutVertically(
                                                animationSpec = motion.fastSpatialSpec(),
                                                targetOffsetY = { fullHeight -> fullHeight / 14 },
                                            ))
                                } using SizeTransform(clip = false)
                            },
                            label = "nowPlayingCoverLyricsCrossfade",
                            modifier = Modifier.fillMaxSize(),
                        ) { lyricsVisible ->
                            if (lyricsVisible) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val p = lyricsBackProgress.value
                                            if (p > 0.001f) {
                                                val scale = 1f - p * 0.085f
                                                scaleX = scale
                                                scaleY = scale
                                                val dir = if (backSwipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                                                translationX = dir * p * 30.dp.toPx()
                                                translationY = p * 26.dp.toPx()
                                                alpha = (1f - p * 0.38f).coerceIn(0f, 1f)
                                            }
                                        },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    // Apple-Music-Kompakt-Header im Lyrics-Modus
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ArtworkImage(
                                            imageUrl = playerState.coverUrl,
                                            contentDescription = playerState.title,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .size(48.dp)
                                                .shadow(6.dp, RoundedCornerShape(12.dp))
                                                .clickable { showLyricsView = false },
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = playerState.title.ifBlank { texts.noActiveTitle },
                                                style = MaterialTheme.typography.titleMediumEmphasized,
                                                color = MaterialTheme.colorScheme.onBackground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable(enabled = playerState.hasTrack) { handleTitleTap() },
                                            )
                                            Text(
                                                text = playerState.artist.ifBlank { "Expressify" },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable(enabled = playerState.hasTrack && artistChoices.isNotEmpty()) { handleArtistTap() },
                                            )
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        ExpressiveLikeButton(
                                            isLiked = isLiked,
                                            onToggle = onToggleLike,
                                            modifier = Modifier.size(40.dp),
                                        )
                                        if (onAddToPlaylist != null && currentTrack != null) {
                                            Spacer(Modifier.width(4.dp))
                                            IconButton(
                                                onClick = {
                                                    if (settings.hapticFeedbackEnabled) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                    }
                                                    onAddToPlaylist(currentTrack)
                                                },
                                                modifier = Modifier.size(40.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                                    contentDescription = strings.addToPlaylist,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }

                                    // Zweite Zeile, damit Titel und Künstler auch auf schmalen Displays lesbar bleiben
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 6.dp),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        // On-Device Live-Übersetzungs-Toggle (Tippen überall auf dem Button = Ein/Aus; Gedrückthalten = Sprache / Aus)
                                        if (lyricsTranslationManager != null && settings.lyricsTranslationFeatureEnabled) {
                                            val targetLangOption = remember(settings.lyricsTranslationTargetLang) {
                                                LyricsTranslationLanguage.fromCode(settings.lyricsTranslationTargetLang)
                                            }
                                            val isTranslateActive = settings.lyricsTranslationEnabled
                                            Box {
                                                Surface(
                                                    color = if (isTranslateActive) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                                    },
                                                    shape = CircleShape,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .combinedClickable(
                                                            onClick = {
                                                                if (settings.hapticFeedbackEnabled) {
                                                                    haptics.performHapticFeedback(
                                                                        if (isTranslateActive) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
                                                                    )
                                                                }
                                                                val nextActive = !isTranslateActive
                                                                if (!nextActive) {
                                                                    translationState = LyricsTranslationUiState.Off
                                                                }
                                                                onToggleLyricsTranslation(nextActive)
                                                            },
                                                            onLongClick = {
                                                                if (settings.hapticFeedbackEnabled) {
                                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                }
                                                                showTranslationLangMenu = true
                                                            },
                                                        ),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(
                                                            horizontal = if (isTranslateActive) 10.dp else 9.dp,
                                                            vertical = 7.dp,
                                                        ),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Translate,
                                                            contentDescription = if (isTranslateActive) {
                                                                texts.translationOffHint
                                                            } else {
                                                                texts.translateHint
                                                            },
                                                            tint = if (isTranslateActive) {
                                                                MaterialTheme.colorScheme.onPrimary
                                                            } else {
                                                                MaterialTheme.colorScheme.onSurfaceVariant
                                                            },
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                        if (isTranslateActive) {
                                                            Text(
                                                                text = targetLangOption.shortCode,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.ExtraBold,
                                                                color = MaterialTheme.colorScheme.onPrimary,
                                                            )
                                                        }
                                                    }
                                                }

                                                ExpressiveDropdownMenu(
                                                    expanded = showTranslationLangMenu,
                                                    onDismissRequest = { showTranslationLangMenu = false },
                                                ) {
                                                    if (isTranslateActive) {
                                                        ExpressiveMenuItem(
                                                            text = strings.disableTranslation,
                                                            icon = Icons.Rounded.Close,
                                                            destructive = true,
                                                            onClick = {
                                                                showTranslationLangMenu = false
                                                                translationState = LyricsTranslationUiState.Off
                                                                onToggleLyricsTranslation(false)
                                                            },
                                                        )
                                                    }
                                                    LyricsTranslationLanguage.entries.forEach { lang ->
                                                        val selected = settings.lyricsTranslationTargetLang.equals(lang.code, ignoreCase = true)
                                                        ExpressiveMenuItem(
                                                            text = "${lang.label} (${lang.shortCode})",
                                                            selected = selected,
                                                            showTrailingCheck = true,
                                                            onClick = {
                                                                showTranslationLangMenu = false
                                                                onSelectLyricsTranslationLang(lang.code)
                                                                if (!settings.lyricsTranslationEnabled) {
                                                                    onToggleLyricsTranslation(true)
                                                                }
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        LyricsOffsetPill(
                                            offsetMs = settings.lyricsOffsetMs,
                                            onAdjust = { delta ->
                                                if (settings.hapticFeedbackEnabled) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                }
                                                onAdjustLyricsOffset(delta)
                                            },
                                            onReset = onResetLyricsOffset,
                                        )
                                    }

                                    // Dezenter Live-Status-Hinweis für ML-Kit-Sprachpaket / Übersetzung
                                    AnimatedVisibility(
                                        visible = settings.lyricsTranslationFeatureEnabled &&
                                            settings.lyricsTranslationEnabled &&
                                            translationState !is LyricsTranslationUiState.Off &&
                                            translationState !is LyricsTranslationUiState.Translated,
                                    ) {
                                        val pillText = when (val st = translationState) {
                                            is LyricsTranslationUiState.DownloadingModel -> texts.downloadingLanguagePack.fill("language" to st.targetLabel)
                                            is LyricsTranslationUiState.Translating -> texts.translatingLyrics
                                            is LyricsTranslationUiState.SameLanguage -> texts.lyricsAlreadyIn.fill("language" to st.languageLabel)
                                            is LyricsTranslationUiState.Error -> st.message
                                            else -> ""
                                        }
                                        val showSpinner = translationState is LyricsTranslationUiState.DownloadingModel ||
                                            translationState is LyricsTranslationUiState.Translating
                                        if (pillText.isNotBlank()) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                                modifier = Modifier.padding(bottom = 6.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    if (showSpinner) {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(13.dp),
                                                            strokeWidth = 2.dp,
                                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Translate,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            modifier = Modifier.size(14.dp),
                                                        )
                                                    }
                                                    Text(
                                                        text = pillText,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    val translatedLines = (translationState as? LyricsTranslationUiState.Translated)?.lines

                                    AppleMusicLyricsPanel(
                                        lyricsState = lyricsState,
                                        livePositionMsFlow = lyricsPositionFlow,
                                        wordByWordEnabled = settings.wordByWordHighlight,
                                        autoScrollEnabled = settings.autoScrollLyrics,
                                        fontScaleMultiplier = settings.lyricsFontScale.multiplier,
                                        translatedLines = if (settings.lyricsTranslationFeatureEnabled && settings.lyricsTranslationEnabled) translatedLines else null,
                                        onSeekToMs = { target -> onSeekToMs((target - settings.lyricsOffsetMs).coerceAtLeast(0L)) },
                                        onLongPressLine = { idx, _ -> quoteSheetInitialIndex = idx },
                                        onRetry = onRetryLyrics,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    BoxWithConstraints(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .pointerInput(Unit) {
                                                val velocityTracker = VelocityTracker()
                                                var crossedThreshold = false
                                                var dragX = 0f
                                                detectHorizontalDragGestures(
                                                    onDragStart = {
                                                        velocityTracker.resetTracking()
                                                        crossedThreshold = false
                                                        coverAnimJob?.cancel()
                                                        coverAnimJob = null
                                                        isCoverExiting = false
                                                        isOptimisticEntering = false
                                                        pendingIncomingDirection = 0
                                                        dragX = coverOffsetX.value
                                                        coverSwipeScope.launch { coverOffsetX.stop() }
                                                    },
                                                    onHorizontalDrag = { change, dragAmount ->
                                                        change.consume()
                                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                        val refWidth = coverWidthPx.takeIf { it > 0f }
                                                            ?: (size.width * 0.84f).coerceAtLeast(300f)
                                                        val maxDrag = refWidth * 0.95f
                                                        val threshold = (refWidth * 0.23f).coerceIn(80f, 220f)
                                                        val next = (dragX + dragAmount).coerceIn(-maxDrag, maxDrag)
                                                        dragX = next
                                                        val canTrigger = (next <= -threshold && currentCanSkipNext) ||
                                                            (next >= threshold && currentCanSkipPrevious)
                                                        if (canTrigger && !crossedThreshold) {
                                                            crossedThreshold = true
                                                            if (currentHapticsEnabled) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                        } else if (!canTrigger && crossedThreshold) {
                                                            crossedThreshold = false
                                                        }
                                                        coverSwipeScope.launch { coverOffsetX.snapTo(next) }
                                                    },
                                                    onDragEnd = {
                                                        val velocityX = velocityTracker.calculateVelocity().x
                                                        val finalOffset = dragX
                                                        val refWidth = coverWidthPx.takeIf { it > 0f }
                                                            ?: (size.width * 0.84f).coerceAtLeast(300f)
                                                        val threshold = (refWidth * 0.23f).coerceIn(80f, 220f)
                                                        val exitDist = refWidth * 1.08f
                                                        val enterDist = refWidth * 0.96f

                                                        val triggerNext = (finalOffset <= -threshold || (velocityX < -700f && finalOffset < 20f)) &&
                                                            currentCanSkipNext
                                                        val triggerPrev = (finalOffset >= threshold || (velocityX > 700f && finalOffset > -20f)) &&
                                                            currentCanSkipPrevious

                                                        crossedThreshold = false
                                                        when {
                                                            triggerNext -> {
                                                                isCoverExiting = true
                                                                isOptimisticEntering = false
                                                                pendingIncomingDirection = 1
                                                                if (currentHapticsEnabled) {
                                                                    haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                                                }
                                                                val preloadedNextUrl = currentNextQueueCoverUrl
                                                                currentOnSkipNext()
                                                                runCoverAnim {
                                                                    // Blitzschnelles Hinausgleiten (proportional zur Reststrecke, max. 115ms)
                                                                    val rem = (1f - (abs(coverOffsetX.value) / exitDist)).coerceIn(0.25f, 1f)
                                                                    val exitMs = (115f * rem).roundToInt().coerceIn(40, 115)
                                                                    coverOffsetX.animateTo(
                                                                        targetValue = -exitDist,
                                                                        animationSpec = tween(
                                                                            durationMillis = exitMs,
                                                                            easing = FastOutLinearInEasing,
                                                                        ),
                                                                    )
                                                                    // Wenn das nächste Cover bereits aus der Queue vorgeladen ist,
                                                                    // sofort knackig von rechts einfliegen lassen – ohne auf Web-API-Latenz zu warten!
                                                                    if (isCoverExiting && !preloadedNextUrl.isNullOrBlank()) {
                                                                        displayedCoverUrl = preloadedNextUrl
                                                                        isCoverExiting = false
                                                                        isOptimisticEntering = true
                                                                        pendingIncomingDirection = 0
                                                                        // Theme-Morph erst beim Einfliegen starten (vermeidet Jank im Loslass-Frame)
                                                                        currentOnPreviewThemeCover(preloadedNextUrl)
                                                                        coverOffsetX.snapTo(enterDist)
                                                                        coverOffsetX.animateTo(
                                                                            targetValue = 0f,
                                                                            initialVelocity = -1_800f,
                                                                            animationSpec = spring(
                                                                                dampingRatio = 0.84f,
                                                                                stiffness = 850f,
                                                                            ),
                                                                        )
                                                                        // Falls Spotify den Skip verworfen hat (z. B. Ende der Liste),
                                                                        // nach 1,8s lautlos das echte aktuelle Cover/Theme wiederherstellen
                                                                        delay(1_800L)
                                                                        if (isOptimisticEntering) {
                                                                            isOptimisticEntering = false
                                                                            currentOnPreviewThemeCover(null)
                                                                            displayedCoverUrl = currentCoverUrl
                                                                            displayedCoverTitle = currentCoverTitle
                                                                        }
                                                                    } else {
                                                                        // Kurzes Sicherheitsfenster (240ms, identisch zu Zurück-Swipe) falls Queue noch leer war
                                                                        delay(240L)
                                                                        if (isCoverExiting) {
                                                                            isCoverExiting = false
                                                                            pendingIncomingDirection = 0
                                                                            currentOnPreviewThemeCover(null)
                                                                            coverOffsetX.snapTo(enterDist)
                                                                            coverOffsetX.animateTo(
                                                                                targetValue = 0f,
                                                                                initialVelocity = -1_800f,
                                                                                animationSpec = spring(
                                                                                    dampingRatio = 0.84f,
                                                                                    stiffness = 850f,
                                                                                ),
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            triggerPrev -> {
                                                                isCoverExiting = true
                                                                isOptimisticEntering = false
                                                                pendingIncomingDirection = -1
                                                                if (currentHapticsEnabled) {
                                                                    haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                                                }
                                                                val livePosMs = currentLivePositionMsFlow.value
                                                                val willRestartSameTrack = livePosMs >= RESTART_INSTEAD_OF_PREVIOUS_MS
                                                                val preloadedPrevUrl = if (willRestartSameTrack) {
                                                                    currentCoverUrl
                                                                } else {
                                                                    currentPreviousTrackCoverUrl
                                                                }
                                                                currentOnSkipPrevious()
                                                                runCoverAnim {
                                                                    val rem = (1f - (abs(coverOffsetX.value) / exitDist)).coerceIn(0.25f, 1f)
                                                                    val exitMs = (115f * rem).roundToInt().coerceIn(40, 115)
                                                                    coverOffsetX.animateTo(
                                                                        targetValue = exitDist,
                                                                        animationSpec = tween(
                                                                            durationMillis = exitMs,
                                                                            easing = FastOutLinearInEasing,
                                                                        ),
                                                                    )
                                                                    // Symmetrisches, verzögerungsfreies Einfliegen von links:
                                                                    // - später im Song startet er von 0:00 neu → Cover sofort wieder von links reinfliegen lassen
                                                                    // - am Songanfang mit vorgeladenem Vorgänger-Cover → sofort reinfliegen lassen ohne auf Spotify-Latenz zu warten
                                                                    if (isCoverExiting && (!preloadedPrevUrl.isNullOrBlank() || willRestartSameTrack)) {
                                                                        if (!preloadedPrevUrl.isNullOrBlank()) {
                                                                            displayedCoverUrl = preloadedPrevUrl
                                                                        }
                                                                        isCoverExiting = false
                                                                        isOptimisticEntering = true
                                                                        pendingIncomingDirection = 0
                                                                        if (!willRestartSameTrack && !preloadedPrevUrl.isNullOrBlank()) {
                                                                            currentOnPreviewThemeCover(preloadedPrevUrl)
                                                                        }
                                                                        coverOffsetX.snapTo(-enterDist)
                                                                        coverOffsetX.animateTo(
                                                                            targetValue = 0f,
                                                                            initialVelocity = 1_800f,
                                                                            animationSpec = spring(
                                                                                dampingRatio = 0.84f,
                                                                                stiffness = 850f,
                                                                            ),
                                                                        )
                                                                        if (willRestartSameTrack) {
                                                                            isOptimisticEntering = false
                                                                        } else {
                                                                            delay(1_800L)
                                                                            if (isOptimisticEntering) {
                                                                                isOptimisticEntering = false
                                                                                currentOnPreviewThemeCover(null)
                                                                                displayedCoverUrl = currentCoverUrl
                                                                                displayedCoverTitle = currentCoverTitle
                                                                            }
                                                                        }
                                                                    } else {
                                                                        // Kurzes Sicherheitsfenster (240ms) falls kein Vorgänger-Cover im Verlauf war
                                                                        delay(240L)
                                                                        if (isCoverExiting) {
                                                                            isCoverExiting = false
                                                                            pendingIncomingDirection = 0
                                                                            currentOnPreviewThemeCover(null)
                                                                            coverOffsetX.snapTo(-enterDist)
                                                                            coverOffsetX.animateTo(
                                                                                targetValue = 0f,
                                                                                initialVelocity = 1_800f,
                                                                                animationSpec = spring(
                                                                                    dampingRatio = 0.84f,
                                                                                    stiffness = 850f,
                                                                                ),
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            else -> {
                                                                runCoverAnim {
                                                                    coverOffsetX.animateTo(
                                                                        targetValue = 0f,
                                                                        animationSpec = spring(
                                                                            dampingRatio = 0.84f,
                                                                            stiffness = 850f,
                                                                        ),
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onDragCancel = {
                                                        crossedThreshold = false
                                                        runCoverAnim {
                                                            coverOffsetX.animateTo(
                                                                targetValue = 0f,
                                                                animationSpec = spring(
                                                                    dampingRatio = 0.84f,
                                                                    stiffness = 850f,
                                                                ),
                                                            )
                                                        }
                                                    },
                                                )
                                            },
                                    ) {
                                        val coverSize = minOf(maxWidth * 0.84f, maxHeight * 0.94f).coerceAtLeast(160.dp)
                                        val visualizerSize = minOf(maxWidth, maxHeight).coerceAtLeast(coverSize)
                                        val glowSize = minOf(maxWidth, maxHeight).coerceAtLeast(coverSize)
                                        val coverHalfFraction = ((coverSize.value / visualizerSize.value.coerceAtLeast(1f)) * 0.5f)
                                            .coerceIn(0.32f, 0.45f)

                                        Box(
                                            modifier = Modifier
                                                .size(glowSize)
                                                .drawBehind {
                                                    @Suppress("UNUSED_VARIABLE")
                                                    val tick = visualizerState.frameTick
                                                    val isReactiveGlow = settings.visualizerEnabled && settings.visualizerCoverGlow && playerState.isPlaying
                                                    val musicEnergy = if (isReactiveGlow) visualizerState.audioEnergy else 0f
                                                    val bass = if (isReactiveGlow) visualizerState.bassEnergy else 0f

                                                    val dynamicScale = coverScale * (1f + if (isReactiveGlow) (bass * 0.18f + musicEnergy * 0.10f) else 0f)
                                                    val effectiveAlpha = if (isReactiveGlow) {
                                                        (0.24f + bass * 0.42f + musicEnergy * 0.22f).coerceIn(0.15f, 0.90f)
                                                    } else {
                                                        glowAlpha
                                                    }
                                                    val radius = (size.minDimension / 2f) * dynamicScale
                                                    if (radius > 4f) {
                                                        drawCircle(
                                                            brush = Brush.radialGradient(
                                                                colors = listOf(
                                                                    primaryColor.copy(alpha = effectiveAlpha),
                                                                    secondaryColor.copy(alpha = effectiveAlpha * 0.50f),
                                                                    Color.Transparent,
                                                                ),
                                                                center = center,
                                                                radius = radius,
                                                            ),
                                                            radius = radius,
                                                            center = center,
                                                        )
                                                    }
                                                },
                                        )

                                        // Audio-Visualizer hinter dem Cover (Einstellungen -> Audio-Visualizer)
                                        if (settings.visualizerEnabled && settings.visualizerStyle != VisualizerStyle.NONE) {
                                            CoverAudioVisualizer(
                                                state = visualizerState,
                                                style = settings.visualizerStyle,
                                                colorMode = settings.visualizerColorMode,
                                                primaryColor = primaryColor,
                                                secondaryColor = secondaryColor,
                                                tertiaryColor = MaterialTheme.colorScheme.tertiary,
                                                coverHalfSizeFraction = { coverHalfFraction * coverScale },
                                                modifier = Modifier.size(visualizerSize),
                                            )
                                        }

                                        ArtworkImage(
                                            imageUrl = displayedCoverUrl,
                                            contentDescription = displayedCoverTitle,
                                            shape = coverShape,
                                            modifier = Modifier
                                                .size(coverSize)
                                                .onSizeChanged { coverWidthPx = it.width.toFloat() }
                                                .graphicsLayer {
                                                    @Suppress("UNUSED_VARIABLE")
                                                    val tick = visualizerState.frameTick
                                                    val isBounceActive = settings.visualizerEnabled && settings.visualizerBeatBounce && playerState.isPlaying
                                                    val bass = if (isBounceActive) visualizerState.bassEnergy else 0f
                                                    val bounceScale = 1f + bass * 0.075f
                                                    val bounceOffsetPx = -bass * 10.dp.toPx()

                                                    val offsetX = coverOffsetX.value
                                                    val widthRef = size.width.coerceAtLeast(300f)
                                                    val swipeFraction = (offsetX / widthRef).coerceIn(-1.5f, 1.5f)
                                                    val dragScale = (1f - abs(swipeFraction) * 0.08f).coerceIn(0.86f, 1f)

                                                    scaleX = coverScale * bounceScale * dragScale
                                                    scaleY = coverScale * bounceScale * dragScale
                                                    translationX = offsetX
                                                    translationY = bounceOffsetPx
                                                    rotationZ = (swipeFraction * 7.5f).coerceIn(-6.5f, 6.5f)
                                                    alpha = (1f - abs(swipeFraction) * 0.55f).coerceIn(0f, 1f)
                                                }
                                                .graphicsLayer {
                                                    // Entspricht `Modifier.shadow`, liest die animierte Höhe aber erst beim Zeichnen
                                                    shadowElevation = coverShadowElevation.toPx()
                                                    shape = coverShape
                                                    clip = true
                                                    ambientShadowColor = primaryColor
                                                    spotShadowColor = primaryColor
                                                },
                                        )
                                    }

                                    Spacer(Modifier.height(12.dp))

                                    if (playerState.isPodcastEpisode) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text(
                                                    text = playerState.title.ifBlank { texts.podcastEpisodeFallback },
                                                    style = MaterialTheme.typography.headlineMediumEmphasized,
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                    maxLines = 1,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable(enabled = playerState.hasTrack) { handleTitleTap() }
                                                        .basicMarquee(iterations = Int.MAX_VALUE),
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                val showTitle = playerState.podcastShowName?.ifBlank { null }
                                                    ?: playerState.artist.ifBlank { "Podcast" }
                                                Text(
                                                    text = showTitle,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = if (playerState.podcastShowId != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontWeight = if (playerState.podcastShowId != null) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.clickable(enabled = playerState.podcastShowId != null) {
                                                        playerState.podcastShowId?.let { showId ->
                                                            if (settings.hapticFeedbackEnabled) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                            }
                                                            onOpenPodcastShow?.invoke(showId)
                                                            onDismiss()
                                                        }
                                                    },
                                                )
                                            }

                                            Spacer(Modifier.width(10.dp))

                                            val currentEpisodeUri = playerState.trackUri?.takeIf { it.startsWith("spotify:episode:") }
                                                ?: playerState.trackId?.takeIf { it.isNotBlank() }?.let { "spotify:episode:$it" }
                                                ?: ""
                                            val openCurrentPodcastVideo: () -> Unit = {
                                                if (settings.hapticFeedbackEnabled) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                val currentPosMs = livePositionMsFlow.value.takeIf { it > 0L }
                                                    ?: playerState.playbackPosition
                                                openEpisodeVideoInSpotify(
                                                    context = context,
                                                    episodeUri = currentEpisodeUri,
                                                    positionMs = currentPosMs,
                                                    onFallbackMessage = onShowMessage,
                                                )
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Surface(
                                                    onClick = {
                                                        if (settings.hapticFeedbackEnabled) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                                                        }
                                                        onToggleSaveEpisode()
                                                    },
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    shape = CircleShape,
                                                    modifier = Modifier.size(44.dp),
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = if (isEpisodeSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                                            contentDescription = if (isEpisodeSaved) texts.removeFromYourEpisodes else texts.addToYourEpisodes,
                                                            tint = if (isEpisodeSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                            modifier = Modifier.size(22.dp),
                                                        )
                                                    }
                                                }

                                                Box {
                                                    Surface(
                                                        onClick = {
                                                            if (settings.hapticFeedbackEnabled) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                            }
                                                            showPodcastOptionsMenu = true
                                                        },
                                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        shape = CircleShape,
                                                        modifier = Modifier.size(44.dp),
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.MoreVert,
                                                                contentDescription = texts.podcastOptions,
                                                                tint = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(22.dp),
                                                            )
                                                        }
                                                    }

                                                    ExpressiveDropdownMenu(
                                                        expanded = showPodcastOptionsMenu,
                                                        onDismissRequest = { showPodcastOptionsMenu = false },
                                                    ) {
                                                        if (currentEpisodeUri.isNotBlank()) {
                                                            ExpressiveMenuItem(
                                                                text = strings.openVideoInSpotify,
                                                                icon = Icons.Rounded.Videocam,
                                                                highlighted = true,
                                                                onClick = {
                                                                    showPodcastOptionsMenu = false
                                                                    openCurrentPodcastVideo()
                                                                },
                                                            )
                                                        }
                                                        ExpressiveMenuItem(
                                                            text = if (playerState.chapters.isNotEmpty()) texts.chaptersAndNotes else texts.showShowNotes,
                                                            icon = Icons.Rounded.GraphicEq,
                                                            onClick = {
                                                                showPodcastOptionsMenu = false
                                                                showEpisodeDetailSheet = true
                                                            },
                                                        )
                                                        ExpressiveMenuItem(
                                                            text = strings.speedLabel(playerState.playbackSpeed),
                                                            icon = Icons.Rounded.Speed,
                                                            onClick = {
                                                                showPodcastOptionsMenu = false
                                                                showSpeedSheet = true
                                                            },
                                                        )
                                                        if (playerState.podcastShowId != null && onOpenPodcastShow != null) {
                                                            ExpressiveMenuItem(
                                                                text = strings.goToPodcastShow,
                                                                icon = Icons.Rounded.Podcasts,
                                                                onClick = {
                                                                    showPodcastOptionsMenu = false
                                                                    onOpenPodcastShow.invoke(playerState.podcastShowId)
                                                                    onDismiss()
                                                                },
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(Modifier.height(10.dp))

                                        // Podcast Actions Bar: Speed, Sleep-Timer, Chapters
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Surface(
                                                onClick = {
                                                    if (settings.hapticFeedbackEnabled) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                    }
                                                    showSpeedSheet = true
                                                },
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                shape = RoundedCornerShape(14.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Speed,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Text(
                                                        text = "${playerState.playbackSpeed}x",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                            }

                                            val isTimerActive = sleepTimerSecondsLeft != null
                                            Surface(
                                                onClick = {
                                                    if (settings.hapticFeedbackEnabled) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                    }
                                                    showSleepTimerSheet = true
                                                },
                                                color = if (isTimerActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                shape = RoundedCornerShape(14.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Bedtime,
                                                        contentDescription = null,
                                                        tint = if (isTimerActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Text(
                                                        text = if (isTimerActive) formatTimerCountdown(sleepTimerSecondsLeft) else texts.sleepTimer,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = if (isTimerActive) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isTimerActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                            }

                                            Surface(
                                                onClick = {
                                                    if (settings.hapticFeedbackEnabled) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                    }
                                                    showEpisodeDetailSheet = true
                                                },
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                shape = RoundedCornerShape(14.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.GraphicEq,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Text(
                                                        text = if (playerState.chapters.isNotEmpty()) texts.chaptersCount.fill("count" to playerState.chapters.size) else texts.showNotes,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text(
                                                    text = playerState.title.ifBlank { strings.readyToPlay },
                                                    style = MaterialTheme.typography.headlineMediumEmphasized,
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                    maxLines = 1,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable(enabled = playerState.hasTrack) { handleTitleTap() }
                                                        .basicMarquee(iterations = Int.MAX_VALUE),
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = playerState.artist.ifBlank { strings.tapToOpenPlayer },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable(enabled = playerState.hasTrack && artistChoices.isNotEmpty()) { handleArtistTap() },
                                                )
                                            }

                                            Spacer(Modifier.width(12.dp))

                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                if (onAddToPlaylist != null && currentTrack != null) {
                                                    Surface(
                                                        onClick = {
                                                            if (settings.hapticFeedbackEnabled) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                            }
                                                            onAddToPlaylist(currentTrack)
                                                        },
                                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        shape = CircleShape,
                                                    ) {
                                                        Box(
                                                            modifier = Modifier.size(48.dp),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                                                contentDescription = strings.addToPlaylist,
                                                                tint = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(24.dp),
                                                            )
                                                        }
                                                    }
                                                }

                                                Surface(
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    shape = MaterialShapes.Cookie9Sided.toShape(),
                                                ) {
                                                    ExpressiveLikeButton(
                                                        isLiked = isLiked,
                                                        onToggle = onToggleLike,
                                                        modifier = Modifier.size(48.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Expressive "Video in Spotify"-Pill ausschließlich für Podcast-Folgen (sprungfrei per AnimatedVisibility)
                                    val isPodcastVideoAvailable = (playerState.isPodcastEpisode ||
                                        playerState.trackUri?.startsWith("spotify:episode:") == true) &&
                                        (!playerState.trackUri.isNullOrBlank() || !playerState.trackId.isNullOrBlank())
                                    AnimatedVisibility(
                                        visible = isPodcastVideoAvailable,
                                        enter = expandVertically(animationSpec = motion.defaultSpatialSpec()) +
                                            fadeIn(animationSpec = motion.fastEffectsSpec()),
                                        exit = shrinkVertically(animationSpec = motion.fastSpatialSpec()) +
                                            fadeOut(animationSpec = motion.fastEffectsSpec()),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Surface(
                                                onClick = {
                                                    if (settings.hapticFeedbackEnabled) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                    val episodeUri = playerState.trackUri
                                                        ?.takeIf { it.startsWith("spotify:episode:") }
                                                        ?: playerState.trackId?.let { "spotify:episode:$it" }
                                                        ?: ""
                                                    val currentPosMs = livePositionMsFlow.value.takeIf { it > 0L }
                                                        ?: playerState.playbackPosition
                                                    openEpisodeVideoInSpotify(
                                                        context = context,
                                                        episodeUri = episodeUri,
                                                        positionMs = currentPosMs,
                                                        onFallbackMessage = onShowMessage,
                                                    )
                                                },
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                shape = CircleShape,
                                                tonalElevation = 2.dp,
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Videocam,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                    Text(
                                                        text = strings.videoInSpotify,
                                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(8.dp))
                                }
                            }
                        }
                    }

                    // Untere Steuerungs-Sektion: immer exakt konstante Höhe (kein Layout-Shift beim Lyrics-Wechsel)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {

                        // Isolierte Progress-Sektion
                        NowPlayingProgressSection(
                            livePositionMsFlow = livePositionMsFlow,
                            durationMs = playerState.duration,
                            isPlaying = playerState.isPlaying,
                            onSeekToFraction = onSeekToFraction,
                            loop = rulesState?.loop?.takeIf { it.uri == playerState.trackUri },
                            onStopLoop = { rulesActions?.stopLoop() },
                        )

                        // Expressive Controls
                        if (playerState.isPodcastEpisode) {
                            // Podcast: Replay 15s, SkipPrev, Morphing Play/Pause, SkipNext, Forward 15s
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilledTonalIconButton(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        onSeekBack15s()
                                    },
                                    shapes = IconButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(14.dp),
                                    ),
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Replay10,
                                            contentDescription = texts.rewind15,
                                            modifier = Modifier.size(28.dp),
                                        )
                                        Text(
                                            text = "15",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 8.sp,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
                                }

                                FilledIconButton(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        pendingIncomingDirection = -1
                                        onSkipPrevious()
                                    },
                                    enabled = playerState.canSkipPrevious,
                                    shapes = IconButtonDefaults.shapes(
                                        shape = RoundedCornerShape(22.dp),
                                        pressedShape = RoundedCornerShape(12.dp),
                                    ),
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    modifier = Modifier.size(62.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SkipPrevious,
                                        contentDescription = texts.previousEpisode,
                                        modifier = Modifier.size(30.dp),
                                    )
                                }

                                MorphingPlayPauseButton(
                                    isPlaying = playerState.isPlaying,
                                    onClick = onTogglePlayPause,
                                    size = 84.dp,
                                    iconSize = 40.dp,
                                )

                                FilledIconButton(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        pendingIncomingDirection = 1
                                        onSkipNext()
                                    },
                                    enabled = playerState.canSkipNext,
                                    shapes = IconButtonDefaults.shapes(
                                        shape = RoundedCornerShape(22.dp),
                                        pressedShape = RoundedCornerShape(12.dp),
                                    ),
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    modifier = Modifier.size(62.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SkipNext,
                                        contentDescription = texts.nextEpisode,
                                        modifier = Modifier.size(30.dp),
                                    )
                                }

                                FilledTonalIconButton(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        onSeekForward15s()
                                    },
                                    shapes = IconButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(14.dp),
                                    ),
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Forward10,
                                            contentDescription = texts.forward15,
                                            modifier = Modifier.size(28.dp),
                                        )
                                        Text(
                                            text = "15",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 8.sp,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
                                }
                            }
                        } else {
                            // Musik Controls: Shuffle, SkipPrev, Morphing Play/Pause, SkipNext, Warteschlange
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilledTonalIconToggleButton(
                                    checked = playerState.isShuffling,
                                    onCheckedChange = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                                        }
                                        onToggleShuffle()
                                    },
                                    shapes = IconButtonDefaults.toggleableShapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(14.dp),
                                        checkedShape = RoundedCornerShape(16.dp),
                                    ),
                                    colors = expressiveToggleColors(),
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Shuffle,
                                        contentDescription = texts.shuffle,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }

                                FilledIconButton(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        pendingIncomingDirection = -1
                                        onSkipPrevious()
                                    },
                                    enabled = playerState.canSkipPrevious,
                                    shapes = IconButtonDefaults.shapes(
                                        shape = RoundedCornerShape(22.dp),
                                        pressedShape = RoundedCornerShape(12.dp),
                                    ),
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    modifier = Modifier.size(62.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SkipPrevious,
                                        contentDescription = texts.previousTrack,
                                        modifier = Modifier.size(30.dp),
                                    )
                                }

                                MorphingPlayPauseButton(
                                    isPlaying = playerState.isPlaying,
                                    onClick = onTogglePlayPause,
                                    size = 84.dp,
                                    iconSize = 40.dp,
                                )

                                FilledIconButton(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        pendingIncomingDirection = 1
                                        onSkipNext()
                                    },
                                    enabled = playerState.canSkipNext,
                                    shapes = IconButtonDefaults.shapes(
                                        shape = RoundedCornerShape(22.dp),
                                        pressedShape = RoundedCornerShape(12.dp),
                                    ),
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    modifier = Modifier.size(62.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SkipNext,
                                        contentDescription = texts.nextTrack,
                                        modifier = Modifier.size(30.dp),
                                    )
                                }

                                FilledTonalIconButton(
                                    onClick = {
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        onOpenQueue()
                                    },
                                    shapes = IconButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(14.dp),
                                    ),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                        contentDescription = texts.openQueue,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeviceDialog) {
        ConnectHubSheet(
            devices = devices,
            deviceSwitch = deviceSwitch,
            isPlaying = playerState.isPlaying,
            isRemoteConnected = isRemoteConnected,
            isRemoteConnecting = isRemoteConnecting,
            needsRemoteAuthorization = needsRemoteAuthorization,
            onDismiss = { showDeviceDialog = false },
            onSelectDevice = onSelectDevice,
            onSwitchToThisPhone = onSwitchToThisPhone,
            onReconnectRemote = onReconnectRemote,
            onAuthorizeRemote = onAuthorizeRemote,
            onOpenOfficialSpotify = onOpenOfficialSpotify,
            onStartPolling = onStartDevicesPolling,
            onStopPolling = onStopDevicesPolling,
            onSetVolume = onSetRemoteVolume,
        )
    }

    // In der Pause meldet Spotify Tempo 0, das darf sich kein Podcast merken
    val heardSpeed = remember(playerState.trackUri) { floatArrayOf(1f) }
    if (playerState.playbackSpeed > 0.1f) heardSpeed[0] = playerState.playbackSpeed
    if (showSpeedSheet) {
        PlaybackSpeedSheet(
            currentSpeed = playerState.playbackSpeed,
            onSelectSpeed = onSetPlaybackSpeed,
            onDismiss = { showSpeedSheet = false },
            showRuleSection = playerState.playingShowId?.let { showId ->
                rulesActions?.let { actions ->
                    {
                        ShowRuleSection(
                            rule = rulesState?.shows?.get(showId),
                            speedForNewRule = heardSpeed[0],
                            onSave = { rule -> actions.saveShow(showId, rule) },
                            livePositionMsFlow = livePositionMsFlow,
                        )
                    }
                }
            },
        )
    }

    if (showSongSpotSheet && currentTrack != null && rulesActions != null) {
        SongSpotSheet(
            track = currentTrack,
            durationMs = playerState.duration,
            livePositionMsFlow = livePositionMsFlow,
            state = rulesState ?: PlaybackRulesUiState(),
            minLoopMs = minLoopMs(playerState.isOnThisPhone(isRemoteConnected)),
            actions = rulesActions,
            onDismiss = { showSongSpotSheet = false },
        )
    }

    if (showSleepTimerSheet) {
        SleepTimerSheet(
            timerState = sleepTimerState,
            fallbackSecondsLeft = sleepTimerSecondsLeft,
            isPodcast = playerState.isPodcastEpisode,
            onSetMinutes = onSetSleepTimer,
            onSetEndOfTrack = onSetSleepTimerEndOfEpisode,
            onSetFadeOutEnabled = onSetSleepTimerFadeOutEnabled,
            onSetFadeOutDuration = onSetSleepTimerFadeOutDuration,
            onCancel = onCancelSleepTimer,
            onDismiss = { showSleepTimerSheet = false },
            onOpenMusicAlarm = onOpenMusicAlarm,
        )
    }

    if (showEpisodeDetailSheet && currentPodcastEpisode != null) {
        EpisodeDetailSheet(
            episode = currentPodcastEpisode,
            chapters = playerState.chapters,
            isPlaying = playerState.isPlaying,
            isCurrentPlaying = true,
            isSaved = isEpisodeSaved,
            onPlayEpisode = { onTogglePlayPause() },
            onSeekToMs = onSeekToMs,
            onToggleSave = { onToggleSaveEpisode() },
            onOpenShow = { showId ->
                onOpenPodcastShow?.invoke(showId)
                onDismiss()
            },
            onOpenVideoInSpotify = {
                val epUri = currentPodcastEpisode.uri.ifBlank { "spotify:episode:${currentPodcastEpisode.id}" }
                val posMs = livePositionMsFlow.value.takeIf { it > 0L } ?: playerState.playbackPosition
                openEpisodeVideoInSpotify(
                    context = context,
                    episodeUri = epUri,
                    positionMs = posMs,
                    onFallbackMessage = onShowMessage,
                )
            },
            onDismiss = { showEpisodeDetailSheet = false },
        )
    }

    if (showArtistPickerSheet && artistChoices.size > 1) {
        ArtistPickerSheet(
            trackTitle = playerState.title,
            artists = artistChoices,
            hapticsEnabled = settings.hapticFeedbackEnabled,
            onSelectArtist = onOpenArtist,
            onDismiss = { showArtistPickerSheet = false },
        )
    }

    val loadedLyrics = lyricsState as? LyricsUiState.Loaded
    val initialQuoteIdx = quoteSheetInitialIndex
    if (loadedLyrics != null && initialQuoteIdx != null) {
        val spotifyUrl = playerState.trackUri?.let { uri ->
            val parts = uri.split(':')
            if (parts.size >= 3) "https://open.spotify.com/${parts[1]}/${parts[2]}" else null
        }
        ShareLyricsQuoteSheet(
            lines = loadedLyrics.lines,
            initialSelectedIndex = initialQuoteIdx,
            trackTitle = playerState.title,
            artist = playerState.artist,
            coverUrl = playerState.coverUrl,
            spotifyUrl = spotifyUrl,
            onResultMessage = onShowMessage,
            onDismiss = { quoteSheetInitialIndex = null },
        )
    }
}

@Composable
private fun NowPlayingProgressSection(
    livePositionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    onSeekToFraction: (Float) -> Unit,
    loop: SongLoop?,
    onStopLoop: () -> Unit,
) {
    val livePositionMs = livePositionMsFlow.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxWidth()) {
        WavyLinearProgressIndicator(
            progress = { playbackFraction(livePositionMs.value, durationMs) },
            isPlaying = isPlaying,
            onSeek = onSeekToFraction,
            wavelength = 30.dp,
            strokeWidth = 5.dp,
        )

        Spacer(Modifier.height(4.dp))

        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IsolatedElapsedDurationText(livePositionMsFlow = livePositionMsFlow)
                Text(
                    text = formatDuration(durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (loop != null) {
                // Ragt in den Abstand zu den Knöpfen, damit sich die Höhe des Bereichs nicht ändert
                LoopChip(
                    loop = loop,
                    onStop = onStopLoop,
                    modifier = Modifier.matchParentSize().offset(y = 6.dp).wrapContentSize(unbounded = true),
                )
            }
        }
    }
}

@Composable
private fun IsolatedElapsedDurationText(
    livePositionMsFlow: StateFlow<Long>,
    modifier: Modifier = Modifier,
) {
    val displayedSecondFlow = remember(livePositionMsFlow) {
        livePositionMsFlow.map { it / 1000L }.distinctUntilChanged()
    }
    val displayedSecond by displayedSecondFlow.collectAsStateWithLifecycle(initialValue = livePositionMsFlow.value / 1000L)
    Text(
        text = formatDuration(displayedSecond * 1000L),
        style = MaterialTheme.typography.labelMediumEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier,
    )
}


@Composable
private fun expressiveToggleColors(): IconToggleButtonColors {
    val activeContainer by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.primaryContainer,
        label = "toggleActiveContainer",
    )
    val activeContent by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.primary,
        label = "toggleActiveContent",
    )
    return IconButtonDefaults.filledTonalIconToggleButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = activeContainer,
        checkedContentColor = activeContent,
    )
}
