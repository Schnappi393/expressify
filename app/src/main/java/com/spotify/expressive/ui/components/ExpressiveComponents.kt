@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalFoundationApi::class,
)

package com.spotify.expressive.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.toPath
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import coil3.compose.AsyncImage
import com.spotify.expressive.data.repository.TrackCoverResolver
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.songId
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playerTexts
import java.util.Locale

/**
 * Echtes Polygon-Shape-Morphing auf Basis von [Morph] (`androidx.graphics.shapes`) und
 * [Morph.toPath] aus Material 3 Expressive.
 */
class MorphPolygonShape(
    private val morph: Morph,
    private val progress: Float,
    private val startAngle: Int = 0,
) : Shape {
    private val morphPath = Path()

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        morphPath.rewind()
        morph.toPath(progress = progress.coerceIn(0f, 1f), path = morphPath, startAngle = startAngle)
        val scaleMatrix = Matrix().apply { scale(x = size.width, y = size.height) }
        morphPath.transform(scaleMatrix)
        morphPath.translate(size.center - morphPath.getBounds().center)
        return Outline.Generic(Path().apply { addPath(morphPath) })
    }
}

/**
 * Play/Pause-Button mit echtem Shape Morphing:
 * - Pausiert (`isPlaying == false`): `CircleShape` / `MaterialShapes.Circle`
 * - Spielend (`isPlaying == true`): Squircle / `RoundedCornerShape(16.dp)` (`MaterialShapes.Square`)
 * - Beim Drücken federt der Button zusätzlich über `MaterialTheme.motionScheme.fastSpatialSpec()`.
 */
@Composable
fun MorphingPlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    iconSize: Dp = 34.dp,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val morph = remember {
        Morph(start = MaterialShapes.Circle, end = MaterialShapes.Square)
    }
    val morphProgress by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "playPauseMorphProgress",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = motion.fastSpatialSpec(),
        label = "playPausePressScale",
    )
    val animatedContainerColor by animateColorAsState(
        targetValue = if (isPlaying) containerColor else MaterialTheme.colorScheme.primaryContainer,
        animationSpec = motion.defaultEffectsSpec(),
        label = "playPauseContainerColor",
    )
    val animatedContentColor by animateColorAsState(
        targetValue = if (isPlaying) contentColor else MaterialTheme.colorScheme.onPrimaryContainer,
        animationSpec = motion.defaultEffectsSpec(),
        label = "playPauseContentColor",
    )

    val shape = remember(morph, morphProgress) {
        MorphPolygonShape(morph = morph, progress = morphProgress)
    }

    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            onClick()
        },
        modifier = modifier
            .size(size)
            .scale(pressScale),
        shape = shape,
        color = animatedContainerColor,
        contentColor = animatedContentColor,
        shadowElevation = if (isPlaying) 12.dp else 4.dp,
        interactionSource = interactionSource,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = LocalAppStrings.current.playerTexts.let { if (isPlaying) it.pause else it.playVerb },
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Expressiver Wellen-Fortschrittsbalken (`WavyLinearProgressIndicator`) auf Basis von
 * [LinearWavyProgressIndicator] mit interaktivem Scrubber/Seek-Support.
 *
 * [progress] wird erst beim Zeichnen gelesen – ein laufender Song löst damit keine Recomposition aus.
 */
@Composable
fun WavyLinearProgressIndicator(
    progress: () -> Float,
    isPlaying: Boolean,
    onSeek: ((Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    wavelength: Dp = 28.dp,
    strokeWidth: Dp = 5.dp,
) {
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val density = LocalDensity.current

    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }

    val settings = LocalAppSettings.current
    val currentProgress by rememberUpdatedState(progress)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val displayedProgress = remember {
        { (if (isDragging) dragProgress else currentProgress()).coerceIn(0f, 1f) }
    }
    val shouldWave = isPlaying && !isDragging && settings.wavyProgressBar
    val animatedWaveAmplitude by animateFloatAsState(
        targetValue = if (shouldWave) 1f else 0f,
        animationSpec = motion.defaultEffectsSpec(),
        label = "wavyAmplitude",
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.35f else 1f,
        animationSpec = motion.fastSpatialSpec(),
        label = "scrubberThumbScale",
    )

    val stroke = remember(strokeWidth, density) {
        Stroke(width = with(density) { strokeWidth.toPx() }, cap = StrokeCap.Round)
    }

    val gestureModifier = if (onSeek != null) {
        Modifier
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val initialProgress = (down.position.x / widthPx).coerceIn(0f, 1f)
                    dragProgress = initialProgress
                    isDragging = true
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                    val pointerId = down.id
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (change.changedToUp()) {
                                change.consume()
                                val target = (change.position.x / widthPx).coerceIn(0f, 1f)
                                dragProgress = target
                                isDragging = false
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                currentOnSeek?.invoke(target)
                                break
                            } else if (change.isConsumed) {
                                break
                            } else {
                                change.consume()
                                val target = (change.position.x / widthPx).coerceIn(0f, 1f)
                                dragProgress = target
                            }
                        }
                    } finally {
                        isDragging = false
                    }
                }
            }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .then(gestureModifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        LinearWavyProgressIndicator(
            progress = displayedProgress,
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp),
            color = color,
            trackColor = trackColor,
            stroke = stroke,
            trackStroke = stroke,
            gapSize = 6.dp,
            stopSize = 4.dp,
            amplitude = { p ->
                if (shouldWave) {
                    WavyProgressIndicatorDefaults.indicatorAmplitude(p) * animatedWaveAmplitude
                } else {
                    0f
                }
            },
            wavelength = wavelength,
            waveSpeed = if (shouldWave) wavelength else 0.dp,
        )

        if (onSeek != null) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer {
                        val thumbPx = 16.dp.toPx()
                        val halfThumbPx = thumbPx / 2f
                        translationX = (widthPx * displayedProgress() - halfThumbPx).coerceIn(0f, (widthPx - thumbPx).coerceAtLeast(0f))
                        scaleX = thumbScale
                        scaleY = thumbScale
                    }
                    .background(color, CircleShape),
            )
        }
    }
}

/** Überladung für feste Fortschrittswerte. */
@Composable
fun WavyLinearProgressIndicator(
    progress: Float,
    isPlaying: Boolean,
    onSeek: ((Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    wavelength: Dp = 28.dp,
    strokeWidth: Dp = 5.dp,
) {
    WavyLinearProgressIndicator(
        progress = { progress },
        isPlaying = isPlaying,
        onSeek = onSeek,
        modifier = modifier,
        color = color,
        trackColor = trackColor,
        wavelength = wavelength,
        strokeWidth = strokeWidth,
    )
}

/**
 * Expressiver SplitButton für Playlists & Lieblingssongs:
 * Primäraktion "Abspielen", Sekundäraktion "Shuffle".
 */
@Composable
fun ExpressivePlayShuffleSplitButton(
    onPlayClick: () -> Unit,
    onShuffleClick: () -> Unit,
    modifier: Modifier = Modifier,
    playLabel: String = LocalAppStrings.current.playerTexts.playVerb,
) {
    val haptics = LocalHapticFeedback.current
    SplitButtonLayout(
        modifier = modifier,
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlayClick()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize),
                )
                Spacer(Modifier.width(8.dp))
                FittingLabel(
                    text = playLabel,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onShuffleClick()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.Shuffle,
                    contentDescription = LocalAppStrings.current.playerTexts.playShuffled,
                    modifier = Modifier.size(SplitButtonDefaults.TrailingIconSize),
                )
            }
        },
    )
}

/** Hochauflösendes Album-/Playlist-Cover mit expressivem Fallback & On-Demand-Track-Cover-Auflösung. */
@Composable
fun ArtworkImage(
    imageUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
) {
    val cachedImmediate = remember(imageUrl) { TrackCoverResolver.getCached(imageUrl) }
    val resolvedAsync by produceState<String?>(
        initialValue = cachedImmediate,
        key1 = imageUrl,
    ) {
        val currentCached = TrackCoverResolver.getCached(imageUrl)
        if (currentCached != null || imageUrl.isNullOrBlank()) {
            value = currentCached
        } else {
            value = null
            value = TrackCoverResolver.resolve(imageUrl)
        }
    }
    val finalImageUrl = cachedImmediate ?: resolvedAsync

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    ),
                    start = Offset.Zero,
                    end = Offset(300f, 300f),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(28.dp),
        )
        if (!finalImageUrl.isNullOrBlank()) {
            AsyncImage(
                model = finalImageUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Animierter Herz-Button mit federnder Skalierung und Haptik. */
@Composable
fun ExpressiveLikeButton(
    isLiked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    tintLiked: Color = MaterialTheme.colorScheme.primary,
    tintUnliked: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    isEpisode: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val scale by animateFloatAsState(
        targetValue = if (isLiked) 1.18f else 1.0f,
        animationSpec = motion.fastSpatialSpec(),
        label = "likeHeartScale",
    )
    val tint by animateColorAsState(
        targetValue = if (isLiked) tintLiked else tintUnliked,
        animationSpec = motion.fastEffectsSpec(),
        label = "likeHeartColor",
    )

    IconButton(
        onClick = {
            haptics.performHapticFeedback(
                if (isLiked) HapticFeedbackType.Reject else HapticFeedbackType.Confirm,
            )
            onToggle()
        },
        modifier = modifier.scale(scale),
    ) {
        Icon(
            imageVector = when {
                isEpisode -> if (isLiked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder
                else -> if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder
            },
            contentDescription = LocalAppStrings.current.playerTexts.let {
                when {
                    isEpisode -> if (isLiked) it.removeFromYourEpisodes else it.addToYourEpisodes
                    else -> if (isLiked) it.removeFromLiked else it.addToLiked
                }
            },
            tint = tint,
        )
    }
}

/** Globaler Handler für Song-Credits & Hintergrund-Infos, bereitgestellt im MainScaffold. */
val LocalSongCreditsHandler = compositionLocalOf<((Track) -> Unit)?> { null }

/** Wiederverwendbare, expressive Track-Zeile mit Playing-Indikator, Cover, Like-Toggle, Playlist-Aktion und Dauer. */
@Composable
fun TrackRowItem(
    track: Track,
    isPlayingThisTrack: Boolean,
    isLiked: Boolean?,
    onClick: () -> Unit,
    onLikeToggle: (() -> Unit)? = null,
    onAddToPlaylist: ((Track) -> Unit)? = null,
    onOpenMoreOptions: ((Track) -> Unit)? = null,
    indexBadge: Int? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    trailingAccessory: (@Composable () -> Unit)? = null,
    swipeEnabled: Boolean = true,
    menuPage: SongMenuPage = SongMenuPage(),
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.playerTexts
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val settings = LocalAppSettings.current
    val creditsHandler = LocalSongCreditsHandler.current
    val hasSongMenuEntries = LocalSongMenuHandler.current != null && track.songId != null
    val swipeQueueHandler = LocalSwipeToQueueHandler.current
    var showInlineOptionsMenu by remember { mutableStateOf(false) }
    val cornerRadius by animateDpAsState(
        targetValue = if (isPlayingThisTrack || isSelected) 24.dp else 18.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "trackRowCorner",
    )
    // 100% deckende Mischfarbe (Alpha zwingend 1.0f), damit beim Swipe-to-Queue niemals Text durchscheint
    val opaqueSurfaceBase = MaterialTheme.colorScheme.surface
    val opaqueSelectedHighlight = MaterialTheme.colorScheme.primaryContainer
        .copy(alpha = 0.78f)
        .compositeOver(opaqueSurfaceBase)
    val opaquePlayingHighlight = MaterialTheme.colorScheme.primaryContainer
        .copy(alpha = 0.55f)
        .compositeOver(opaqueSurfaceBase)
    val opaqueDefaultContainer = MaterialTheme.colorScheme.surfaceContainerLow
        .compositeOver(opaqueSurfaceBase)
    val containerColor by animateColorAsState(
        targetValue = when {
            isSelected -> opaqueSelectedHighlight
            isPlayingThisTrack -> opaquePlayingHighlight
            else -> opaqueDefaultContainer
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "trackRowContainer",
    )

    val rowContent: @Composable () -> Unit = {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cornerRadius))
                .combinedClickable(
                    onClick = {
                        if (settings.hapticFeedbackEnabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        }
                        onClick()
                    },
                    onLongClick = when {
                        onLongClick != null -> {
                            {
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                onLongClick()
                            }
                        }
                        onOpenMoreOptions != null -> {
                            {
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                onOpenMoreOptions(track)
                            }
                        }
                        else -> null
                    },
                ),
            shape = RoundedCornerShape(cornerRadius),
            color = containerColor,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 12.dp,
                        vertical = if (settings.compactTrackList) 6.dp else 10.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .width(32.dp)
                            .padding(end = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                            contentDescription = if (isSelected) texts.selected else texts.notSelected,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else if (indexBadge != null) {
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .padding(end = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isPlayingThisTrack) {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = texts.isPlayingCd,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        } else {
                            Text(
                                text = indexBadge.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                ArtworkImage(
                    imageUrl = track.imageUrl,
                    contentDescription = track.albumName,
                    modifier = Modifier.size(if (settings.compactTrackList) 42.dp else 52.dp),
                    shape = if (isPlayingThisTrack && settings.expressiveShapes) {
                        MaterialShapes.Cookie9Sided.toShape()
                    } else {
                        RoundedCornerShape(14.dp)
                    },
                )

                Spacer(Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.name,
                        style = if (isPlayingThisTrack) {
                            MaterialTheme.typography.titleMediumEmphasized
                        } else {
                            MaterialTheme.typography.titleMedium
                        },
                        color = if (isPlayingThisTrack) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (track.explicit && settings.showExplicitBadges) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.padding(end = 6.dp),
                            ) {
                                Text(
                                    text = "E",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Text(
                            text = buildString {
                                append(track.artistLine)
                                if (track.albumName.isNotBlank()) {
                                    append(" • ")
                                    append(track.albumName)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (trailingAccessory != null) {
                    Text(
                        text = formatDuration(track.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, end = 6.dp),
                    )
                    trailingAccessory()
                } else if (isSelectionMode) {
                    Text(
                        text = formatDuration(track.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                } else {
                    if (onLikeToggle != null && isLiked != null) {
                        ExpressiveLikeButton(
                            isLiked = isLiked,
                            onToggle = onLikeToggle,
                        )
                    }

                    Text(
                        text = formatDuration(track.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )

                    if (onOpenMoreOptions != null) {
                        IconButton(
                            onClick = {
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                }
                                onOpenMoreOptions(track)
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = texts.songOptions,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else if (onAddToPlaylist != null || creditsHandler != null || hasSongMenuEntries) {
                        Box {
                            IconButton(
                                onClick = {
                                    if (settings.hapticFeedbackEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    }
                                    showInlineOptionsMenu = true
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = texts.songOptions,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            ExpressiveDropdownMenu(
                                expanded = showInlineOptionsMenu,
                                onDismissRequest = { showInlineOptionsMenu = false },
                            ) {
                                if (onAddToPlaylist != null) {
                                    ExpressiveMenuItem(
                                        text = LocalAppStrings.current.addToPlaylist,
                                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                        onClick = {
                                            showInlineOptionsMenu = false
                                            onAddToPlaylist(track)
                                        },
                                    )
                                }
                                ExpressiveMenuItem(
                                    text = LocalAppStrings.current.addToQueue,
                                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                    onClick = {
                                        showInlineOptionsMenu = false
                                        swipeQueueHandler(SwipeToQueueRequest(track.uri, track.name))
                                    },
                                )
                                SongMenuItems(track = track, onClose = { showInlineOptionsMenu = false }, page = menuPage)
                                if (creditsHandler != null) {
                                    ExpressiveMenuItem(
                                        text = LocalAppStrings.current.songCredits,
                                        icon = Icons.Rounded.Info,
                                        onClick = {
                                            showInlineOptionsMenu = false
                                            creditsHandler(track)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (swipeEnabled && !isSelectionMode && trailingAccessory == null) {
        SwipeToQueueBox(
            uri = track.uri,
            title = track.name,
            modifier = modifier,
            shape = RoundedCornerShape(cornerRadius),
            content = rowContent,
        )
    } else {
        Box(modifier = modifier) {
            rowContent()
        }
    }
}

/**
 * Reine, unit-testbare Platzierungslogik für [ExpressiveDropdownMenu].
 * Berücksichtigt Statusbar-Insets in Edge-to-Edge-Layouts, richtet rechtsstehende
 * Menüs sauber an der rechten Kante des 3-Punkte-Buttons aus und öffnet sie mit
 * definiertem Abstand unterhalb (bzw. bei Platzmangel oberhalb) des Ankers.
 */
object ExpressiveMenuPositionCalculator {
    data class ComputedMenuPlacement(
        val x: Int,
        val y: Int,
        val pivotX: Float,
        val pivotY: Float,
    )

    fun calculatePlacement(
        anchorBounds: IntRect,
        windowSize: IntSize,
        popupContentSize: IntSize,
        statusBarTopPx: Int,
        verticalGapPx: Int,
        horizontalMarginPx: Int,
        verticalMarginPx: Int,
    ): ComputedMenuPlacement {
        val safeTop = statusBarTopPx + verticalMarginPx
        val safeBottom = (statusBarTopPx + windowSize.height - verticalMarginPx).coerceAtLeast(safeTop + 1)

        val belowY = anchorBounds.bottom + verticalGapPx
        val aboveY = anchorBounds.top - verticalGapPx - popupContentSize.height
        val y = when {
            belowY >= safeTop && belowY + popupContentSize.height <= safeBottom -> belowY
            aboveY >= safeTop && aboveY + popupContentSize.height <= safeBottom -> aboveY
            else -> {
                val maxY = (safeBottom - popupContentSize.height).coerceAtLeast(safeTop)
                val preferred = if (safeBottom - anchorBounds.bottom >= anchorBounds.top - safeTop) {
                    belowY
                } else {
                    aboveY
                }
                preferred.coerceIn(safeTop, maxY)
            }
        }

        val rawX = if (anchorBounds.center.x >= windowSize.width / 2) {
            anchorBounds.right - popupContentSize.width
        } else {
            anchorBounds.left
        }
        val maxX = (windowSize.width - horizontalMarginPx - popupContentSize.width)
            .coerceAtLeast(horizontalMarginPx)
        val x = rawX.coerceIn(horizontalMarginPx, maxX)

        val pivotX = ((anchorBounds.center.x - x).toFloat() / popupContentSize.width.coerceAtLeast(1))
            .coerceIn(0f, 1f)
        val pivotY = when {
            y >= anchorBounds.bottom -> 0f
            y + popupContentSize.height <= anchorBounds.top -> 1f
            else -> ((anchorBounds.center.y - y).toFloat() / popupContentSize.height.coerceAtLeast(1))
                .coerceIn(0f, 1f)
        }

        return ComputedMenuPlacement(
            x = x,
            y = y,
            pivotX = pivotX,
            pivotY = pivotY,
        )
    }
}

private class ExpressiveDropdownMenuPositionProvider(
    private val statusBarTopPx: Int,
    private val verticalGapPx: Int,
    private val horizontalMarginPx: Int,
    private val verticalMarginPx: Int,
) : DropdownMenuPopupPositionProvider {
    override var transformOrigin: TransformOrigin by mutableStateOf(TransformOrigin.Center)
        private set

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val placement = ExpressiveMenuPositionCalculator.calculatePlacement(
            anchorBounds = anchorBounds,
            windowSize = windowSize,
            popupContentSize = popupContentSize,
            statusBarTopPx = statusBarTopPx,
            verticalGapPx = verticalGapPx,
            horizontalMarginPx = horizontalMarginPx,
            verticalMarginPx = verticalMarginPx,
        )
        transformOrigin = TransformOrigin(placement.pivotX, placement.pivotY)
        return IntOffset(placement.x, placement.y)
    }
}

/**
 * Einheitliches Material 3 Expressive Dropdown-Menü für alle 3-Punkte-, Sortier- und Kontext-Menüs.
 * Öffnet sich mit sauberem Abstand unterhalb des Buttons (nie zu hoch in der Statusbar).
 */
@Composable
fun ExpressiveDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    verticalGap: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    val verticalGapPx = with(density) { verticalGap.roundToPx() }
    val horizontalMarginPx = with(density) { 12.dp.roundToPx() }
    val verticalMarginPx = with(density) { 12.dp.roundToPx() }
    val positionProvider = remember(statusBarTopPx, verticalGapPx, horizontalMarginPx, verticalMarginPx) {
        ExpressiveDropdownMenuPositionProvider(
            statusBarTopPx = statusBarTopPx,
            verticalGapPx = verticalGapPx,
            horizontalMarginPx = horizontalMarginPx,
            verticalMarginPx = verticalMarginPx,
        )
    }

    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        popupPositionProvider = positionProvider,
    ) {
        Surface(
            modifier = modifier.widthIn(min = 212.dp, max = 304.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f),
            ),
        ) {
            Column(
                modifier = Modifier
                    .padding(vertical = 8.dp)
                    .width(IntrinsicSize.Max)
                    .verticalScroll(rememberScrollState()),
                content = content,
            )
        }
    }
}

/**
 * Einheitlicher Menü-Eintrag mit konsistenten `Icons.Rounded.*`-Größen, Farben und Abständen.
 */
@Composable
fun ExpressiveMenuItem(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    selected: Boolean = false,
    highlighted: Boolean = false,
    destructive: Boolean = false,
    showTrailingCheck: Boolean = false,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected || highlighted) FontWeight.SemiBold else FontWeight.Medium,
                color = when {
                    destructive -> MaterialTheme.colorScheme.error
                    selected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = if (icon != null) {
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = when {
                        destructive -> MaterialTheme.colorScheme.error
                        selected || highlighted -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
        } else null,
        trailingIcon = if (showTrailingCheck && selected) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else null,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
        onClick = onClick,
    )
}

/**
 * Einheitliches Material 3 Expressive Cover-Symbol für die „Lieblingssongs“-Sammlung
 * mit diagonalem Farbverlauf aus der aktiven App-Palette, dezentem Lichthof und Herz-Icon.
 */
@Composable
fun LikedSongsCoverArtwork(
    shape: Shape,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val gradientColors = listOf(
        lerp(primary, Color.White, 0.08f),
        primary,
        lerp(primary, tertiary, 0.42f),
    )

    Surface(
        shape = shape,
        color = primary,
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(colors = gradientColors)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                onPrimary.copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = LocalAppStrings.current.likedSongs,
                tint = onPrimary,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/** Leisten-Symbole der BottomSheets passend zum App-Design; ohne Angabe wären sie im dunklen Design unlesbar dunkel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun expressiveSheetProperties(): ModalBottomSheetProperties {
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    return remember(isLight) {
        ModalBottomSheetProperties(
            isAppearanceLightStatusBars = isLight,
            isAppearanceLightNavigationBars = isLight,
        )
    }
}

/** Einzeilige Beschriftung für Knöpfe mit fester Breite: Lange Wörter werden kleiner statt abgeschnitten. */
@Composable
fun FittingLabel(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        style = style,
        color = color,
        fontWeight = fontWeight,
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Fehlerhinweis mit „Erneut versuchen“ für Bereiche, die nicht geladen werden konnten. */
@Composable
fun ErrorBanner(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(24.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onRetry) {
                Text(LocalAppStrings.current.retry)
            }
        }
    }
}

/** Rückfrage vor Aktionen, die sich nicht ohne Weiteres zurücknehmen lassen. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title) },
        text = { Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                shape = RoundedCornerShape(50),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(LocalAppStrings.current.cancel)
            }
        },
    )
}

/** Verdeckt Inhalte, die beim Scrollen unter die Statusleiste laufen, damit Uhrzeit und Symbole lesbar bleiben. */
fun Modifier.statusBarScrim(color: Color, height: Dp): Modifier = drawWithContent {
    drawContent()
    val solid = height.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            0f to color,
            0.7f to color.copy(alpha = 0.92f),
            1f to color.copy(alpha = 0f),
            endY = solid * 1.25f,
        ),
        size = Size(size.width, solid * 1.25f),
    )
}

/**
 * Zentraler Ersatz für das veraltete `rememberModalBottomSheetState(skipPartiallyExpanded = true)`
 * in Material 3 1.5+: Öffnet BottomSheets direkt im [SheetValue.Expanded]-Zustand.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberExpandedModalSheetState(
    confirmValueChange: (SheetValue) -> Boolean = { true },
): SheetState = rememberBottomSheetState(
    initialValue = SheetValue.Hidden,
    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    confirmValueChange = confirmValueChange,
)

fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L).toInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}

/**
 * Formatiert eine Gesamtlaufzeit (z. B. für Playlisten, Alben & Lieblingssongs) in der App-Sprache,
 * auf Deutsch etwa `"3 Std. 24 Min."`, `"42 Min."` oder `"< 1 Min."`. Der Name stammt aus der Zeit, als die App nur Deutsch sprach.
 */
fun formatTotalDurationGerman(totalMs: Long): String = currentAppStrings.playerTexts.totalDuration(totalMs)
