@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)

package com.spotify.expressive.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ExpressiveLikeButton
import com.spotify.expressive.ui.components.MorphingPlayPauseButton
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlinx.coroutines.launch

@Immutable
private data class MiniPlayerTrackSnapshot(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String?,
)

/**
 * Schwebender, glasartiger und dynamisch zum Album-Cover eingefärbter Mini-Player:
 * - Kleines Cover (morpht zu `Cookie9Sided` bei Wiedergabe)
 * - Lauftext (`basicMarquee`) für Titel & Künstler
 * - Flüssige horizontale Swipe-Physik (Cover + Text gleiten mit Finger mit, haptischer Klick am Schwellenwert,
 *   AnimatedContent Slide-Übergang beim Skippen / Zurückgehen)
 * - Animierter Like-Button, Warteschlangen-Button, Play/Pause-Button mit Shape Morphing & Skip-Next
 * - Feiner `LinearWavyProgressIndicator` am unteren Rand (stoppt sofort bei Pause)
 */
@Composable
fun MiniPlayerBar(
    playerState: PlayerUiState,
    livePositionMsFlow: StateFlow<Long>,
    isLiked: Boolean,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleLike: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onOpenQueue: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val settings = LocalAppSettings.current
    val strings = LocalAppStrings.current
    val texts = strings.playerTexts
    val motion = MaterialTheme.motionScheme

    val swipeThresholdPx = 96f
    var rawDragX by remember { mutableFloatStateOf(0f) }
    var dragReturnJob by remember { mutableStateOf<Job?>(null) }
    val dragScope = rememberCoroutineScope()
    var crossedThreshold by remember { mutableStateOf(false) }
    // +1 = nächster Track (gleitet von rechts rein), -1 = vorheriger Track (gleitet von links rein)
    var slideDirection by remember { mutableIntStateOf(1) }

    val dragReturnSpec = motion.fastSpatialSpec<Float>()
    fun returnToRest() {
        dragReturnJob?.cancel()
        dragReturnJob = dragScope.launch {
            animate(
                initialValue = rawDragX,
                targetValue = 0f,
                animationSpec = dragReturnSpec,
            ) { value, _ -> rawDragX = value }
        }
    }
    val currentOnSkipNext by rememberUpdatedState(onSkipNext)
    val currentOnSkipPrevious by rememberUpdatedState(onSkipPrevious)
    val currentHapticsEnabled by rememberUpdatedState(settings.hapticFeedbackEnabled)

    val trackSnapshot = remember(
        playerState.trackUri,
        playerState.title,
        playerState.artist,
        playerState.album,
        playerState.coverUrl,
    ) {
        MiniPlayerTrackSnapshot(
            trackKey = playerState.trackUri ?: "${playerState.title}_${playerState.artist}",
            title = playerState.title.ifBlank { strings.readyToPlay },
            artist = playerState.artist.ifBlank { strings.tapToOpenPlayer },
            album = playerState.album,
            coverUrl = playerState.coverUrl,
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onExpand()
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragReturnJob?.cancel()
                        crossedThreshold = false
                        rawDragX = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val next = (rawDragX + dragAmount).coerceIn(-165f, 165f)
                        val nowCrossed = abs(next) >= swipeThresholdPx
                        if (nowCrossed && !crossedThreshold) {
                            crossedThreshold = true
                            if (currentHapticsEnabled) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        } else if (!nowCrossed && crossedThreshold) {
                            crossedThreshold = false
                        }
                        rawDragX = next
                    },
                    onDragEnd = {
                        val finalDrag = rawDragX
                        crossedThreshold = false
                        returnToRest()
                        if (finalDrag <= -swipeThresholdPx) {
                            slideDirection = 1
                            if (currentHapticsEnabled) {
                                haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                            }
                            currentOnSkipNext()
                        } else if (finalDrag >= swipeThresholdPx) {
                            slideDirection = -1
                            if (currentHapticsEnabled) {
                                haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                            }
                            currentOnSkipPrevious()
                        }
                    },
                    onDragCancel = {
                        crossedThreshold = false
                        returnToRest()
                    },
                )
            },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(
            alpha = if (settings.appBlurEnabled && settings.bottomBarGlassBlurDp > 0) 0.78f else 0.94f,
        ),
        tonalElevation = 8.dp,
        shadowElevation = 14.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.34f),
        ),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (settings.appBlurEnabled && settings.bottomBarGlassBlurDp > 0 && !playerState.coverUrl.isNullOrBlank()) {
                ArtworkImage(
                    imageUrl = playerState.coverUrl,
                    contentDescription = null,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .matchParentSize()
                        .blur(settings.bottomBarGlassBlurDp.dp)
                        .graphicsLayer { alpha = 0.42f },
                )
            }

            Column(
                modifier = Modifier
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(
                                    alpha = if (settings.appBlurEnabled && settings.bottomBarGlassBlurDp > 0) 0.52f else 0.48f,
                                ),
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(
                                    alpha = if (settings.appBlurEnabled && settings.bottomBarGlassBlurDp > 0) 0.72f else 0.92f,
                                ),
                            ),
                        ),
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Wisch- und animierter Song-Bereich (Cover + Titel + Künstler)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clipToBounds()
                            .graphicsLayer {
                                translationX = rawDragX * 0.65f
                                alpha = (1f - (abs(rawDragX) / 260f)).coerceIn(0.42f, 1f)
                            },
                    ) {
                        AnimatedContent(
                            targetState = trackSnapshot,
                            contentKey = { it.trackKey },
                            transitionSpec = {
                                val dir = slideDirection
                                (slideInHorizontally(
                                    animationSpec = motion.fastSpatialSpec(),
                                    initialOffsetX = { fullWidth -> dir * (fullWidth / 2) },
                                ) + fadeIn(animationSpec = motion.fastEffectsSpec())) togetherWith
                                    (slideOutHorizontally(
                                        animationSpec = motion.fastSpatialSpec(),
                                        targetOffsetX = { fullWidth -> -dir * (fullWidth / 2) },
                                    ) + fadeOut(animationSpec = motion.fastEffectsSpec())) using
                                    SizeTransform(clip = true)
                            },
                            label = "miniPlayerTrackSlide",
                        ) { snap ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(
                                    imageUrl = snap.coverUrl,
                                    contentDescription = snap.album,
                                    modifier = Modifier.size(48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                )

                                Spacer(Modifier.width(12.dp))

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = snap.title,
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = snap.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.width(4.dp))

                    ExpressiveLikeButton(
                        isLiked = isLiked,
                        onToggle = onToggleLike,
                        modifier = Modifier.size(36.dp),
                        isEpisode = playerState.isPodcastEpisode,
                    )

                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            onOpenQueue()
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = texts.openQueue,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp),
                        )
                    }

                    Spacer(Modifier.width(6.dp))

                    MorphingPlayPauseButton(
                        isPlaying = playerState.isPlaying,
                        onClick = onTogglePlayPause,
                        size = 44.dp,
                        iconSize = 24.dp,
                    )

                    IconButton(
                        onClick = {
                            slideDirection = 1
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            onSkipNext()
                        },
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = texts.nextSong,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                MiniPlayerProgressLine(
                    livePositionMsFlow = livePositionMsFlow,
                    durationMs = playerState.duration,
                    isPlaying = playerState.isPlaying,
                )
            }
        }
    }
}

/** Fortschritt 0..1; in Draw-Lambdas aufrufen, damit die laufende Position keine Recomposition auslöst. */
internal fun playbackFraction(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

@Composable
private fun MiniPlayerProgressLine(
    livePositionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
) {
    val density = LocalDensity.current
    val motion = MaterialTheme.motionScheme

    val waveAmplitude by animateFloatAsState(
        targetValue = if (isPlaying) 0.7f else 0f,
        animationSpec = motion.defaultEffectsSpec(),
        label = "miniPlayerWaveAmplitude",
    )
    val miniStroke = remember(density) {
        Stroke(width = with(density) { 2.5.dp.toPx() }, cap = StrokeCap.Round)
    }

    val livePositionMs = livePositionMsFlow.collectAsStateWithLifecycle()

    LinearWavyProgressIndicator(
        progress = { playbackFraction(livePositionMs.value, durationMs) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(6.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
        stroke = miniStroke,
        trackStroke = miniStroke,
        gapSize = 2.dp,
        stopSize = 0.dp,
        amplitude = { p ->
            if (isPlaying) {
                WavyProgressIndicatorDefaults.indicatorAmplitude(p) * waveAmplitude
            } else {
                0f
            }
        },
        wavelength = 20.dp,
        waveSpeed = if (isPlaying) 20.dp else 0.dp,
    )
}
