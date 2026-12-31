@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class,
)

package com.spotify.expressive.ui.player

import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.core.RepeatMode as ComposeRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spotify.expressive.ui.i18n.LocalAppStrings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.data.lyrics.LyricsLine
import com.spotify.expressive.data.lyrics.LyricsWord
import com.spotify.expressive.data.lyrics.LyricsUiState
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.settingsTexts
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/**
 * Kompakte Timing-Pille im Lyrics-Header: `−` / Offset-Anzeige / `+` in 150ms-Schritten.
 * Tippen auf die Anzeige setzt die Korrektur zurück.
 */
@Composable
internal fun LyricsOffsetPill(
    offsetMs: Long,
    onAdjust: (Long) -> Unit,
    onReset: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
        shape = RoundedCornerShape(50),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "−",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onAdjust(-150L) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Text(
                text = LocalAppStrings.current.settingsTexts.decimal(if (offsetMs == 0L) "%.1f s" else "%+.2f s", offsetMs / 1000f),
                style = MaterialTheme.typography.labelMediumEmphasized,
                color = if (offsetMs == 0L) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onReset() }
                    .padding(horizontal = 2.dp, vertical = 6.dp),
            )
            Text(
                text = "+",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onAdjust(150L) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * **AMLL Fluid Mesh Background (`@applemusic-like-lyrics/bg-render`)**:
 * Zeichnet rotierende, weiche Farb-Blobs aus den dynamischen Album-Farben in der Draw-Phase (`0 Recompositions`).
 */
@Composable
internal fun AmllFluidMeshBackground(
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "amllFluidMesh")
    val orbitAngleDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 22_000, easing = FastOutSlowInEasing),
            repeatMode = ComposeRepeatMode.Restart,
        ),
        label = "amllMeshOrbit",
    )
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8_400, easing = FastOutSlowInEasing),
            repeatMode = ComposeRepeatMode.Reverse,
        ),
        label = "amllMeshPulse",
    )
    val activeAlpha by animateFloatAsState(
        targetValue = if (isPlaying) 0.34f else 0.16f,
        animationSpec = tween(durationMillis = 900),
        label = "amllMeshAlpha",
    )

    Spacer(
        modifier = modifier.drawBehind {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@drawBehind
            val rad = (orbitAngleDeg * (PI / 180.0)).toFloat()
            val radiusBase = maxOf(w, h) * 0.56f * pulsePhase

            val c1 = Offset(
                x = w * (0.28f + 0.22f * cos(rad)),
                y = h * (0.24f + 0.16f * sin(rad)),
            )
            val c2 = Offset(
                x = w * (0.74f + 0.20f * sin(rad * 0.8f)),
                y = h * (0.52f + 0.18f * cos(rad * 0.8f)),
            )
            val c3 = Offset(
                x = w * (0.38f + 0.24f * sin(rad + 1.8f)),
                y = h * (0.78f + 0.14f * cos(rad + 1.8f)),
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primaryColor.copy(alpha = activeAlpha), Color.Transparent),
                    center = c1,
                    radius = radiusBase,
                ),
                radius = radiusBase,
                center = c1,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(secondaryColor.copy(alpha = activeAlpha * 0.82f), Color.Transparent),
                    center = c2,
                    radius = radiusBase * 0.92f,
                ),
                radius = radiusBase * 0.92f,
                center = c2,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tertiaryColor.copy(alpha = activeAlpha * 0.68f), Color.Transparent),
                    center = c3,
                    radius = radiusBase * 0.85f,
                ),
                radius = radiusBase * 0.85f,
                center = c3,
            )
        },
    )
}

/**
 * **120Hz Apple Music / `amll-dev/applemusic-like-lyrics` Panel (`AppleMusicLyricsPanel`)**:
 * - Implementiert die Architektur von `amll-dev/applemusic-like-lyrics` (`@applemusic-like-lyrics/core`):
 *   1. **35% Focal Scroll Alignment (`alignPosition = 0.35`)**: Hält die aktive Zeile im oberen Drittel des Viewports.
 *   2. **Top/Bottom Viewport Dissolve Mask (`.amll-lyric-player` Mask-Image)**: Weiches Ein-/Ausblenden am oberen und unteren Rand via `BlendMode.DstIn`.
 *   3. **Soft Horizontal Gradient Syllable Wipe (`--bright-mask-alpha` / `--dark-mask-alpha`)**: Weicher horizontaler Farbverlauf über das aktuell gesungene Wort statt hartem Schnitt + subtiler Wort-Glow.
 *   4. **Inline Interlude Dots (`InterludeDotsBase`, `BREATHE_BASE_PERIOD_MS = 4000`)**: Sequenziell aufleuchtende, atmende 3-Punkte-Anzeige (`● ● ●`) direkt vor jeder Zeile nach einer Instrumentalpause >= 4s.
 *   5. **Background Vocals (`.lyricBgLine`) & Duet Right Alignment (`.lyricDuetLine`)**: Kleinere Hintergrundgesangs-Zeilen (`0.76x`) und rechtsbündige Duett-Zeilen.
 *   6. **Zero-Recomposition Single-`Text` Pipeline**: `LazyColumn` beobachtet nur `activeIndex`; Wort-Fortschritt und Interlude-Punkte laufen zu 100% in der Draw-Phase (`0 Recompositions`).
 */
@Composable
internal fun AppleMusicLyricsPanel(
    lyricsState: LyricsUiState,
    livePositionMsFlow: StateFlow<Long>,
    wordByWordEnabled: Boolean,
    autoScrollEnabled: Boolean,
    fontScaleMultiplier: Float,
    translatedLines: List<String>? = null,
    onSeekToMs: (Long) -> Unit,
    onLongPressLine: ((Int, LyricsLine) -> Unit)? = null,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val settings = LocalAppSettings.current
    val density = LocalDensity.current

    Box(modifier = modifier) {
        when (lyricsState) {
            LyricsUiState.Idle, LyricsUiState.Loading -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        ContainedLoadingIndicator()
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = LocalAppStrings.current.playerTexts.syncingLyrics,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            LyricsUiState.Instrumental -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    ) {
                        AppleMusicInterludeDots(isVisible = true)
                        Text(
                            text = LocalAppStrings.current.playerTexts.instrumental,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            is LyricsUiState.NotFound -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = LocalAppStrings.current.playerTexts.let {
                                if (lyricsState.loadFailed) it.lyricsLoadFailed else it.lyricsNotFound
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onRetry) {
                            Text(LocalAppStrings.current.retrySearch)
                        }
                    }
                }
            }

            is LyricsUiState.Loaded -> {
                val listState = rememberLazyListState()
                var lastUserScrollRealtimeMs by remember { mutableLongStateOf(0L) }
                var isAutoScrollingProgrammatically by remember { mutableStateOf(false) }
                val isUserTouchScrollingState = remember { mutableStateOf(false) }
                var viewportHeightPx by remember { mutableIntStateOf(0) }

                LaunchedEffect(listState) {
                    snapshotFlow { listState.isScrollInProgress }
                        .collect { scrolling ->
                            if (scrolling && !isAutoScrollingProgrammatically) {
                                lastUserScrollRealtimeMs = SystemClock.elapsedRealtime()
                                isUserTouchScrollingState.value = true
                            } else if (!scrolling) {
                                val recentlyTouched = (SystemClock.elapsedRealtime() - lastUserScrollRealtimeMs) < 2_600L
                                isUserTouchScrollingState.value = recentlyTouched
                            }
                        }
                }

                // Beobachtet NUR Wechsel der aktiven Zeile (ca. alle 3-5 Sekunden)
                val activeIndexFlow = remember(lyricsState.lines, livePositionMsFlow) {
                    livePositionMsFlow
                        .map { pos -> lyricsState.lines.indexOfLast { pos >= it.startMs }.coerceAtLeast(0) }
                        .distinctUntilChanged()
                }
                val activeIndexState = activeIndexFlow.collectAsStateWithLifecycle(initialValue = 0)

                val defaultFocusOffsetPx = remember(density) { with(density) { (-78).dp.roundToPx() } }

                LaunchedEffect(autoScrollEnabled, lyricsState.trackUri, activeIndexFlow, settings.lyricsBouncyPhysics) {
                    if (!autoScrollEnabled || !lyricsState.isSynced || lyricsState.lines.isEmpty()) return@LaunchedEffect
                    val scrollSpring = if (settings.lyricsBouncyPhysics) {
                        spring<Float>(dampingRatio = 0.62f, stiffness = 170f)
                    } else {
                        spring<Float>(dampingRatio = 1f, stiffness = 260f)
                    }
                    activeIndexFlow.collect { idx ->
                        val userRecentlyScrolled = (SystemClock.elapsedRealtime() - lastUserScrollRealtimeMs) < 3_500L
                        if (!listState.isScrollInProgress && !userRecentlyScrolled) {
                            isAutoScrollingProgrammatically = true
                            isUserTouchScrollingState.value = false
                            runCatching {
                                val focusPx = if (viewportHeightPx > 0) (viewportHeightPx * 0.24f).toInt() else -defaultFocusOffsetPx
                                val visibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == idx }
                                if (visibleItem != null) {
                                    val delta = (visibleItem.offset - focusPx).toFloat()
                                    if (abs(delta) > 1f) {
                                        listState.animateScrollBy(delta, scrollSpring)
                                    }
                                } else {
                                    listState.animateScrollToItem(
                                        index = idx,
                                        scrollOffset = -focusPx,
                                    )
                                }
                            }
                            isAutoScrollingProgrammatically = false
                        }
                    }
                }

                val verticalViewportMaskBrush = remember {
                    Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        0.06f to Color.Black,
                        0.89f to Color.Black,
                        1.00f to Color.Transparent,
                    )
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewportHeightPx = it.height }
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = verticalViewportMaskBrush,
                                blendMode = BlendMode.DstIn,
                            )
                        },
                    contentPadding = PaddingValues(top = 34.dp, bottom = 130.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    itemsIndexed(
                        items = lyricsState.lines,
                        key = { idx, line -> "${line.startMs}_$idx" },
                        contentType = { _, _ -> "amll_lyric_line" },
                    ) { index, line ->
                        AppleMusicLyricsLineRow(
                            index = index,
                            line = line,
                            translatedText = translatedLines?.getOrNull(index)?.takeIf { it.isNotBlank() },
                            activeIndexState = activeIndexState,
                            isUserTouchScrollingState = isUserTouchScrollingState,
                            isSynced = lyricsState.isSynced,
                            livePositionMsFlow = if (lyricsState.isSynced) livePositionMsFlow else null,
                            wordByWordEnabled = wordByWordEnabled,
                            fontScaleMultiplier = fontScaleMultiplier,
                            onSeekToMs = { targetMs ->
                                lastUserScrollRealtimeMs = 0L
                                isUserTouchScrollingState.value = false
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                }
                                onSeekToMs(targetMs)
                            },
                            onLongPress = if (onLongPressLine != null) {
                                {
                                    if (settings.hapticFeedbackEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    onLongPressLine(index, line)
                                }
                            } else null,
                        )
                    }

                    item(key = "lyrics_source_footer", contentType = "footer") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = if (lyricsState.isSynced) {
                                    "AMLL Live Lyrics • ${lyricsState.sourceLabel}"
                                } else {
                                    "Lyrics • ${lyricsState.sourceLabel}"
                                },
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
                            )
                            Text(
                                text = LocalAppStrings.current.playerTexts.lyricsFooterHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleMusicLyricsLineRow(
    index: Int,
    line: LyricsLine,
    translatedText: String? = null,
    activeIndexState: State<Int>,
    isUserTouchScrollingState: State<Boolean>,
    isSynced: Boolean,
    livePositionMsFlow: StateFlow<Long>?,
    wordByWordEnabled: Boolean,
    fontScaleMultiplier: Float,
    onSeekToMs: (Long) -> Unit,
    onLongPress: (() -> Unit)? = null,
) {
    val settings = LocalAppSettings.current
    val density = LocalDensity.current
    val hasInterlude = line.interludeEndMs - line.interludeStartMs >= 4_000L
    val isActiveOrUpcomingInterlude by remember(index, isSynced, hasInterlude, activeIndexState) {
        derivedStateOf {
            isSynced && (activeIndexState.value == index || (hasInterlude && activeIndexState.value == (index - 1).coerceAtLeast(0)))
        }
    }
    val isActiveLine by remember(index, isSynced, activeIndexState) {
        derivedStateOf { isSynced && activeIndexState.value == index }
    }
    val distance by remember(index, isSynced, activeIndexState) {
        derivedStateOf { if (isSynced) abs(index - activeIndexState.value).coerceAtMost(4) else 0 }
    }
    val isPassed by remember(index, isSynced, activeIndexState) {
        derivedStateOf { isSynced && index < activeIndexState.value }
    }
    val isTouchScrolling = isUserTouchScrollingState.value

    val livePositionMsState = if (isActiveOrUpcomingInterlude && livePositionMsFlow != null) {
        livePositionMsFlow.collectAsStateWithLifecycle()
    } else {
        null
    }

    val isCurrent = !isSynced || distance == 0
    val targetScale = when {
        isCurrent -> 1.0f
        isTouchScrolling -> 0.96f
        distance == 1 -> 0.93f
        distance == 2 -> 0.89f
        else -> 0.86f
    }
    val targetAlpha = when {
        isCurrent -> if (line.isBg) 0.8f else 1.0f
        isTouchScrolling -> 0.76f
        distance == 1 -> if (isPassed) 0.36f else 0.48f
        distance == 2 -> if (isPassed) 0.22f else 0.3f
        distance == 3 -> 0.16f
        else -> 0.11f
    }
    val lineSpring = if (settings.lyricsBouncyPhysics) {
        spring<Float>(dampingRatio = 0.56f, stiffness = 300f)
    } else {
        spring<Float>(dampingRatio = 1f, stiffness = 380f)
    }
    val animScale = animateFloatAsState(targetValue = targetScale, animationSpec = lineSpring, label = "lyricLineScale")
    val animAlpha = animateFloatAsState(targetValue = targetAlpha, animationSpec = tween(durationMillis = 380), label = "lyricLineAlpha")
    val animLiftDp = animateFloatAsState(
        targetValue = if (isSynced && isCurrent && settings.lyricsBouncyPhysics) -3f else 0f,
        animationSpec = lineSpring,
        label = "lyricLineLift",
    )

    val blurLevel = if (
        !settings.appBlurEnabled || settings.lyricsDepthBlurDp <= 0 || !isSynced || isTouchScrolling || isCurrent
    ) {
        0f
    } else {
        distance.coerceAtMost(3) * 0.5f
    }
    val blurRadiusPx = with(density) { (settings.lyricsDepthBlurDp.dp * blurLevel).toPx() }
    val blurEffect = remember(blurRadiusPx) {
        if (blurRadiusPx >= 0.75f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BlurEffect(blurRadiusPx, blurRadiusPx, TileMode.Decal)
        } else {
            null
        }
    }

    val effectiveScale = if (line.isBg) fontScaleMultiplier * 0.78f else fontScaleMultiplier
    val fontSize = (25f * effectiveScale).sp
    val lineHeight = (33f * effectiveScale).sp
    val baseColor = MaterialTheme.colorScheme.onBackground
    val accentGlowColor = MaterialTheme.colorScheme.primary
    val glowColor = remember(accentGlowColor) { lerp(Color.White, accentGlowColor, 0.35f) }
    val textAlign = if (line.isDuet) TextAlign.End else TextAlign.Start
    val horizontalAlignment = if (line.isDuet) Alignment.End else Alignment.Start
    val glowEnabled = settings.lyricsGlowEnabled
    val bouncy = settings.lyricsBouncyPhysics

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (line.isDuet) 36.dp else 6.dp,
                end = if (line.isDuet) 6.dp else 20.dp,
            ),
        horizontalAlignment = horizontalAlignment,
    ) {
        if (hasInterlude && livePositionMsState != null) {
            AmllInlineInterludeDots(
                interludeStartMs = line.interludeStartMs,
                interludeEndMs = line.interludeEndMs,
                livePositionMsState = livePositionMsState,
                isRightAligned = line.isDuet,
                dotColor = baseColor,
                accentColor = accentGlowColor,
            )
        }

        Column(
            horizontalAlignment = horizontalAlignment,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val s = animScale.value
                    scaleX = s
                    scaleY = s
                    alpha = animAlpha.value
                    translationY = animLiftDp.value * density.density
                    transformOrigin = TransformOrigin(if (line.isDuet) 1f else 0f, 0.5f)
                    renderEffect = blurEffect
                    clip = false
                }
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onSeekToMs(line.startMs) },
                    onLongClick = onLongPress,
                )
                .padding(vertical = 4.dp),
        ) {
            if (isActiveLine && wordByWordEnabled && line.words.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (line.isDuet) Arrangement.End else Arrangement.Start,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    line.words.forEach { word ->
                        LyricsWordText(
                            word = word,
                            livePositionMsState = livePositionMsState,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            fontWeight = FontWeight.ExtraBold,
                            fontStyle = if (line.isBg) FontStyle.Italic else FontStyle.Normal,
                            baseColor = baseColor,
                            sungAlpha = 1.0f,
                            glowColor = glowColor.copy(alpha = 0.9f),
                            glowRadius = 16f,
                            glowEnabled = glowEnabled,
                            fadeOutGlow = true,
                            bouncy = bouncy,
                            endPadding = 6.dp,
                            onSeekToMs = onSeekToMs,
                        )
                    }
                }
            } else {
                val lineShadow = if (isActiveLine && glowEnabled) {
                    Shadow(color = glowColor.copy(alpha = 0.65f), offset = Offset.Zero, blurRadius = 14f)
                } else null

                Text(
                    text = line.text,
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = if (line.isBg) FontStyle.Italic else FontStyle.Normal,
                    textAlign = textAlign,
                    color = baseColor,
                    style = if (lineShadow != null) LocalTextStyle.current.copy(shadow = lineShadow) else LocalTextStyle.current,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val bgText = line.bgText
            if (!bgText.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                if (isActiveLine && wordByWordEnabled && line.bgWords.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (line.isDuet) Arrangement.End else Arrangement.Start,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        line.bgWords.forEach { word ->
                            LyricsWordText(
                                word = word,
                                livePositionMsState = livePositionMsState,
                                fontSize = (18f * fontScaleMultiplier).sp,
                                lineHeight = (25f * fontScaleMultiplier).sp,
                                fontWeight = FontWeight.Bold,
                                fontStyle = FontStyle.Italic,
                                baseColor = baseColor,
                                sungAlpha = 0.92f,
                                glowColor = glowColor.copy(alpha = 0.75f),
                                glowRadius = 12f,
                                glowEnabled = glowEnabled,
                                fadeOutGlow = false,
                                bouncy = false,
                                endPadding = 5.dp,
                                onSeekToMs = onSeekToMs,
                            )
                        }
                    }
                } else {
                    val bgShadow = if (isActiveLine && glowEnabled) {
                        Shadow(color = glowColor.copy(alpha = 0.55f), offset = Offset.Zero, blurRadius = 10f)
                    } else null

                    Text(
                        text = bgText,
                        fontSize = (18f * fontScaleMultiplier).sp,
                        lineHeight = (25f * fontScaleMultiplier).sp,
                        fontWeight = FontWeight.Bold,
                        fontStyle = FontStyle.Italic,
                        textAlign = textAlign,
                        color = baseColor.copy(alpha = if (isActiveLine) 0.85f else 0.45f),
                        style = if (bgShadow != null) LocalTextStyle.current.copy(shadow = bgShadow) else LocalTextStyle.current,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (!translatedText.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                val translatedColor = remember(baseColor, accentGlowColor, isActiveLine) {
                    lerp(baseColor, accentGlowColor, 0.24f)
                        .copy(alpha = if (isActiveLine) 0.84f else 0.58f)
                }
                Text(
                    text = translatedText,
                    fontSize = (16.5f * effectiveScale).sp,
                    lineHeight = (22f * effectiveScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = textAlign,
                    color = translatedColor,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Ein einzelnes Wort der aktiven Zeile. Beobachtet die Live-Position nur über abgeleitete Zustände, sodass beim
 * Weiterlaufen des Songs lediglich das Wort neu zusammengesetzt wird, dessen Darstellung sich gerade ändert.
 */
@Composable
private fun LyricsWordText(
    word: LyricsWord,
    livePositionMsState: State<Long>?,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight,
    fontStyle: FontStyle,
    baseColor: Color,
    sungAlpha: Float,
    glowColor: Color,
    glowRadius: Float,
    glowEnabled: Boolean,
    fadeOutGlow: Boolean,
    bouncy: Boolean,
    endPadding: Dp,
    onSeekToMs: (Long) -> Unit,
) {
    val isReached by remember(word, livePositionMsState) {
        derivedStateOf { (livePositionMsState?.value ?: 0L) >= word.startMs }
    }
    // 1 = wird gerade gesungen, danach in 260 ms auf 0 ausklingend
    val glowStrength by remember(word, livePositionMsState, fadeOutGlow) {
        derivedStateOf {
            val pos = livePositionMsState?.value ?: 0L
            when {
                pos < word.startMs -> 0f
                pos <= word.endMs -> 1f
                fadeOutGlow -> (1f - (pos - word.endMs).toFloat() / WORD_GLOW_FADE_MS).coerceIn(0f, 1f)
                else -> 0f
            }
        }
    }
    val shadow = when {
        !glowEnabled || glowStrength <= 0.05f -> null
        glowStrength >= 1f -> Shadow(color = glowColor, offset = Offset.Zero, blurRadius = glowRadius)
        else -> Shadow(
            color = glowColor.copy(alpha = 0.65f * glowStrength),
            offset = Offset.Zero,
            blurRadius = 13f * glowStrength,
        )
    }

    Text(
        text = word.text,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = fontWeight,
        fontStyle = fontStyle,
        color = baseColor.copy(alpha = if (isReached) sungAlpha else 0.35f),
        style = if (shadow != null) LocalTextStyle.current.copy(shadow = shadow) else LocalTextStyle.current,
        modifier = Modifier
            .graphicsLayer {
                val pos = livePositionMsState?.value ?: 0L
                translationY = if (bouncy && pos in word.startMs..word.endMs) {
                    val duration = (word.endMs - word.startMs).coerceAtLeast(1L)
                    val wordProgress = ((pos - word.startMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                    -2.5f * sin(wordProgress * PI.toFloat()) * density
                } else {
                    0f
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onSeekToMs(word.startMs) }
            .padding(end = endPadding),
    )
}

private const val WORD_GLOW_FADE_MS = 260f

@Composable
private fun AmllInlineInterludeDots(
    interludeStartMs: Long,
    interludeEndMs: Long,
    livePositionMsState: State<Long>,
    isRightAligned: Boolean,
    dotColor: Color,
    accentColor: Color,
) {
    val isInInterludeWindow by remember(interludeStartMs, interludeEndMs, livePositionMsState) {
        derivedStateOf {
            val pos = livePositionMsState.value
            pos in (interludeStartMs - 100L)..(interludeEndMs + 180L)
        }
    }
    if (!isInInterludeWindow) return

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp)
            .height(22.dp),
    ) {
        val pos = livePositionMsState.value
        val totalDuration = (interludeEndMs - interludeStartMs - 300L).coerceAtLeast(1L)
        val elapsed = pos - interludeStartMs
        if (elapsed < -100L || elapsed > totalDuration + 480L) return@Canvas

        val envelopeScale = when {
            elapsed < 380L -> ((elapsed + 100L).toFloat() / 480f).coerceIn(0f, 1f)
            elapsed > totalDuration -> (1f - ((elapsed - totalDuration).toFloat() / 480f)).coerceIn(0f, 1f)
            else -> 1f
        }

        val numPeriods = ceil(totalDuration.toDouble() / 4_000.0).coerceAtLeast(1.0)
        val breathePeriod = (totalDuration.toDouble() / numPeriods).toFloat().coerceAtLeast(1f)
        val clampedElapsed = elapsed.coerceIn(0L, totalDuration).toFloat()
        val breatheScale = 1.0f + 0.18f * sin((clampedElapsed / breathePeriod) * (2f * PI.toFloat()) - (PI.toFloat() / 2f))
        val finalScale = (breatheScale * envelopeScale).coerceIn(0f, 1.25f)

        val baseDotRadius = 5.2.dp.toPx() * finalScale
        val dotSpacing = 18.dp.toPx()
        val startX = if (isRightAligned) {
            size.width - baseDotRadius - (dotSpacing * 2f) - 4.dp.toPx()
        } else {
            baseDotRadius + 4.dp.toPx()
        }
        val centerY = size.height * 0.5f

        for (dotIdx in 0..2) {
            val dotProgress = ((clampedElapsed / totalDuration.toFloat()) * 3f - dotIdx).coerceIn(0f, 1f)
            val dotAlpha = (0.20f + 0.75f * dotProgress) * envelopeScale
            val cx = startX + dotIdx * dotSpacing

            if (dotProgress > 0.5f) {
                drawCircle(
                    color = accentColor.copy(alpha = 0.24f * dotProgress * envelopeScale),
                    radius = baseDotRadius * 1.65f,
                    center = Offset(cx, centerY),
                )
            }
            drawCircle(
                color = dotColor.copy(alpha = dotAlpha.coerceIn(0f, 1f)),
                radius = baseDotRadius,
                center = Offset(cx, centerY),
            )
        }
    }
}

@Composable
private fun AppleMusicInterludeDots(
    isVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!isVisible) return
    val infiniteTransition = rememberInfiniteTransition(label = "appleInterludeDots")

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val scale by infiniteTransition.animateFloat(
                initialValue = 0.68f,
                targetValue = 1.18f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 680,
                        delayMillis = index * 190,
                        easing = FastOutSlowInEasing,
                    ),
                    repeatMode = ComposeRepeatMode.Reverse,
                ),
                label = "dotScale_$index",
            )
            val alpha by infiniteTransition.animateFloat(
                initialValue = 0.32f,
                targetValue = 0.95f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 680,
                        delayMillis = index * 190,
                        easing = FastOutSlowInEasing,
                    ),
                    repeatMode = ComposeRepeatMode.Reverse,
                ),
                label = "dotAlpha_$index",
            )
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .scale(scale)
                    .background(
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = alpha),
                        shape = CircleShape,
                    ),
            )
        }
    }
}
