@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)

package com.spotify.expressive.ui.player

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.WindowManager
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val OledPureBlack = Color(0xFF000000)

private val BURN_IN_SHIFT_STEPS_DP = listOf(
    0f to 0f,
    4f to -3f,
    6f to 2f,
    2f to 6f,
    -4f to 4f,
    -6f to -1f,
    -3f to -6f,
    3f to -5f,
)

/**
 * Vollbild-OLED-Tischuhr & Visualisierung (`OledDeskModeScreen`):
 * - Echtes tiefschwarzes `#000000`-OLED-Layout mit `FLAG_KEEP_SCREEN_ON` & ausgeblendeten Systemleisten
 * - Programmatischer Querformat-Wechsel (`SCREEN_ORIENTATION_SENSOR_LANDSCAPE`), im `onDispose`-Block
 *   zwingend sofort zurück auf `SCREEN_ORIENTATION_PORTRAIT`
 * - Große expressive Digitaluhr + Datum in dynamischer Akzentfarbe des aktuellen Album-Covers
 * - Schwebendes Album-Cover, Songtitel, Künstler & 60/120Hz-reaktive Audio-Balken-Visualisierung
 * - Einbrennschutz (Pixel-Shift alle 60s um bis zu ±6.dp)
 * - Minimale Touch-Steuerung (Tap zum Einblenden, Auto-Hide nach 4 Sekunden Inaktivität)
 */
@Composable
fun OledDeskModeScreen(
    playerState: PlayerUiState,
    livePositionMsFlow: StateFlow<Long>,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onClose: () -> Unit,
    isActive: Boolean = true,
    isBackHandlerEnabled: Boolean = true,
) {
    val texts = LocalAppStrings.current.playerTexts
    val context = LocalContext.current
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val settings = LocalAppSettings.current
    val activity = remember(context) { context.findActivity() }

    val configuration = LocalConfiguration.current
    val isPortraitLayout = configuration.orientation == Configuration.ORIENTATION_PORTRAIT &&
        configuration.screenHeightDp >= configuration.screenWidthDp
    val isLandscapeLayout = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
        configuration.screenWidthDp > configuration.screenHeightDp
    val isPortraitLayoutState = rememberUpdatedState(isPortraitLayout)
    val isLandscapeLayoutState = rememberUpdatedState(isLandscapeLayout)
    val latestOnClose by rememberUpdatedState(onClose)

    var isContentVisible by remember { mutableStateOf(false) }
    var isExiting by remember { mutableStateOf(false) }
    val isExitingState = rememberUpdatedState(isExiting)

    // Minimale Touch-Steuerung: Ein Tap blendet Controls ein, nach 4s Inaktivität wieder aus
    var controlsVisible by remember { mutableStateOf(false) }
    var lastInteractionTick by remember { mutableIntStateOf(0) }

    val requestClose: () -> Unit = {
        if (!isExiting) {
            isExiting = true
            controlsVisible = false
        }
    }

    LaunchedEffect(isActive) {
        if (isActive && isExiting) {
            isExiting = false
        }
    }

    val backProgress = remember { Animatable(0f) }
    var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    PredictiveBackHandler(enabled = isBackHandlerEnabled) { progress ->
        if (isExiting) {
            progress.collect {}
            return@PredictiveBackHandler
        }
        try {
            progress.collect { backEvent ->
                backSwipeEdge = backEvent.swipeEdge
                backProgress.snapTo(backEvent.progress)
            }
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            requestClose()
        } catch (_: CancellationException) {
            backProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.76f,
                    stiffness = 580f,
                ),
            )
        }
    }

    // Eingangssequenz: erst schwarzen Vorhang deckend zeigen, dann Querformat + Content-Fade-In
    LaunchedEffect(isActive) {
        if (!isActive || isExitingState.value) return@LaunchedEffect
        delay(120L)
        if (isExitingState.value) return@LaunchedEffect
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insetsController = window?.let { WindowCompat.getInsetsController(it, view) }
        insetsController?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        var waitedMs = 0L
        while (!isLandscapeLayoutState.value && !isExitingState.value && waitedMs < 550L) {
            delay(16L)
            waitedMs += 16L
        }
        if (!isExitingState.value) {
            delay(60L)
            isContentVisible = true
        }
    }

    // Ausgangssequenz: erst Inhalt zu reinem Schwarz ausblenden, dann zurück auf Hochformat rotieren,
    // kurz auf das Ende der System-Rotation warten und erst danach den Overlay schließen
    LaunchedEffect(isExiting) {
        if (!isExiting) return@LaunchedEffect
        delay(95L)
        val window = activity?.window
        window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insetsController = window?.let { WindowCompat.getInsetsController(it, view) }
        insetsController?.show(WindowInsetsCompat.Type.systemBars())
        val restoreOrientation = if ((activity?.resources?.configuration?.smallestScreenWidthDp ?: 0) >= 600) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        activity?.requestedOrientation = restoreOrientation
        var waitedMs = 0L
        while (restoreOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT && !isPortraitLayoutState.value && waitedMs < 800L) {
            delay(16L)
            waitedMs += 16L
        }
        delay(180L)
        latestOnClose()
    }

    // Defensives Cleanup, falls das Overlay unerwartet entfernt wird (z. B. Logout)
    DisposableEffect(activity, view) {
        onDispose {
            val window = activity?.window
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val insetsController = window?.let { WindowCompat.getInsetsController(it, view) }
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            val restoreOrientation = if ((activity?.resources?.configuration?.smallestScreenWidthDp ?: 0) >= 600) {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            activity?.requestedOrientation = restoreOrientation
        }
    }

    // Live-Uhrzeit & Datum (aktualisiert sekündlich)
    var currentTimeMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            currentTimeMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val dateLocale = Locale.forLanguageTag(LocalAppStrings.current.language.code)
    val timeFormatter = remember { SimpleDateFormat("HH:mm", dateLocale) }
    val secondsFormatter = remember { SimpleDateFormat("ss", dateLocale) }
    val dateFormatter = remember(texts) { SimpleDateFormat(texts.deskDatePattern, dateLocale) }
    val formattedTime = remember(currentTimeMs / 1000L) { timeFormatter.format(Date(currentTimeMs)) }
    val formattedSeconds = remember(currentTimeMs / 1000L) { secondsFormatter.format(Date(currentTimeMs)) }
    val formattedDate = remember(currentTimeMs / 60_000L, texts) { dateFormatter.format(Date(currentTimeMs)) }

    // Einbrennschutz (Pixel-Shift alle 60 Sekunden um bis zu ±6.dp)
    var shiftStepIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            shiftStepIndex = (shiftStepIndex + 1) % BURN_IN_SHIFT_STEPS_DP.size
        }
    }
    val targetShift = BURN_IN_SHIFT_STEPS_DP[shiftStepIndex]
    val animatedShiftX by animateDpAsState(
        targetValue = targetShift.first.dp,
        animationSpec = tween(durationMillis = 1_800),
        label = "oledPixelShiftX",
    )
    val animatedShiftY by animateDpAsState(
        targetValue = targetShift.second.dp,
        animationSpec = tween(durationMillis = 1_800),
        label = "oledPixelShiftY",
    )

    // Hebt den Inhalt über die eingeblendete Steuerung, damit sie den Fortschrittsbalken nicht verdeckt
    val contentBottomInset by animateDpAsState(
        targetValue = if (controlsVisible && !isExiting) 104.dp else 24.dp,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "deskContentInset",
    )

    LaunchedEffect(controlsVisible, lastInteractionTick) {
        if (controlsVisible) {
            delay(4_000L)
            controlsVisible = false
        }
    }

    // 60/120Hz-reaktive Visualisierung (nutzt globale FFT oder beat-synchrones Spektrum, flacht bei Pause sanft ab)
    val hasAudioPermission = remember(context) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val visualizerState = rememberAudioVisualizerState(
        enabled = true,
        isPlaying = playerState.isPlaying,
        barCount = 28,
        sensitivity = settings.visualizerSensitivity,
        smoothing = settings.visualizerSmoothing,
        hasAudioPermission = hasAudioPermission,
        playbackPositionProvider = { livePositionMsFlow.value },
    )
    val visualizerActivity by animateFloatAsState(
        targetValue = if (playerState.isPlaying) 1f else 0.08f,
        animationSpec = tween(durationMillis = 550),
        label = "oledVisualizerActivity",
    )
    val coverScale by animateFloatAsState(
        targetValue = if (playerState.isPlaying) 1.0f else 0.93f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "oledCoverScale",
    )
    // Sanftes Schweben für das Album-Cover
    val floatTransition = rememberInfiniteTransition(label = "oledCoverFloat")
    val coverFloatDp by floatTransition.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3_600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "oledCoverFloatY",
    )

    val accentPrimary = MaterialTheme.colorScheme.primary
    val accentSecondary = MaterialTheme.colorScheme.tertiary
    val accentSoft = remember(accentPrimary) { lerp(accentPrimary, Color.White, 0.25f) }

    val livePositionMs = livePositionMsFlow.collectAsStateWithLifecycle()

    val contentAlpha by animateFloatAsState(
        targetValue = if (isContentVisible && !isExiting) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isExiting) 90 else 240,
            easing = FastOutSlowInEasing,
        ),
        label = "oledContentAlpha",
    )
    val contentScale by animateFloatAsState(
        targetValue = if (isContentVisible && !isExiting) 1f else 0.96f,
        animationSpec = tween(
            durationMillis = if (isExiting) 90 else 260,
            easing = FastOutSlowInEasing,
        ),
        label = "oledContentScale",
    )

    // Äußerer Vorhang bleibt stets voll deckend #000000 (keine Skalierung/Transparenz -> kein Durchblitzen)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledPureBlack)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (!isExiting && isContentVisible) {
                    controlsVisible = !controlsVisible
                    if (controlsVisible) lastInteractionTick++
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = backProgress.value
                    val backScale = 1f - p * 0.10f
                    val backAlpha = (1f - p * 0.55f).coerceIn(0f, 1f)
                    scaleX = contentScale * backScale
                    scaleY = contentScale * backScale
                    if (p > 0.001f) {
                        val dir = if (backSwipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                        translationX = dir * p * 28.dp.toPx()
                    }
                    alpha = (contentAlpha * backAlpha).coerceIn(0f, 1f)
                },
        ) {
        // Hauptinhalt mit 60s-Burn-In-Pixel-Shift (±6.dp) & Display-Cutout-Schutz im Querformat
        Row(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding()
                .offset(x = animatedShiftX, y = animatedShiftY)
                .padding(start = 36.dp, end = 36.dp, top = 24.dp, bottom = contentBottomInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            // Linke Hälfte: Große, expressive OLED-Digitaluhr & Datum in dynamischer Cover-Akzentfarbe
            Column(
                modifier = Modifier
                    .weight(1.05f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start,
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = formattedTime,
                        fontSize = 96.sp,
                        lineHeight = 96.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-3).sp,
                        color = accentSoft,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formattedSeconds,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentPrimary.copy(alpha = 0.62f),
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                }

                Spacer(Modifier.height(6.dp))

                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(Modifier.height(24.dp))

                // 60/120Hz OLED Audio-Balken-Visualisierung
                OledReactiveSpectrumBars(
                    state = visualizerState,
                    activity = visualizerActivity,
                    primaryColor = accentPrimary,
                    secondaryColor = accentSecondary,
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .height(54.dp),
                )
            }

            // Rechte Hälfte: Schwebendes Album-Cover, Songtitel, Künstler & dezenter Fortschrittsbalken
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (playerState.hasTrack) {
                    ArtworkImage(
                        imageUrl = playerState.coverUrl,
                        contentDescription = playerState.title,
                        shape = RoundedCornerShape(26.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .sizeIn(maxWidth = 164.dp, maxHeight = 164.dp)
                            .aspectRatio(1f, matchHeightConstraintsFirst = true)
                            .graphicsLayer {
                                @Suppress("UNUSED_VARIABLE")
                                val tick = visualizerState.frameTick
                                val bassBounce = if (playerState.isPlaying) visualizerState.bassEnergy * 0.045f else 0f
                                val s = coverScale + bassBounce
                                scaleX = s
                                scaleY = s
                                translationY = if (playerState.isPlaying) coverFloatDp.dp.toPx() else 0f
                            }
                            .shadow(
                                elevation = if (playerState.isPlaying) 28.dp else 6.dp,
                                shape = RoundedCornerShape(26.dp),
                                ambientColor = accentPrimary,
                                spotColor = accentPrimary,
                            ),
                    )

                    Spacer(Modifier.height(18.dp))

                    Text(
                        text = playerState.title.ifBlank { texts.noActiveTitle },
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = Color.White.copy(alpha = 0.94f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .basicMarquee(iterations = Int.MAX_VALUE),
                    )

                    Spacer(Modifier.height(4.dp))

                    Text(
                        text = playerState.artist.ifBlank { "Expressify" },
                        style = MaterialTheme.typography.titleMedium,
                        color = accentSoft.copy(alpha = 0.80f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(Modifier.height(14.dp))

                    // Feiner OLED-Fortschrittsbalken
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .drawBehind {
                                val filledWidth = size.width * playbackFraction(livePositionMs.value, playerState.duration)
                                drawRoundRect(
                                    color = accentPrimary,
                                    size = Size(filledWidth, size.height),
                                    cornerRadius = CornerRadius(size.height / 2f),
                                )
                            },
                    )
                } else {
                    Text(
                        text = texts.readyForMusic,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White.copy(alpha = 0.55f),
                    )
                }
            }
        }

        // Minimale Touch-Steuerung (blendet nach 4 Sekunden Inaktivität automatisch aus)
        AnimatedVisibility(
            visible = controlsVisible && !isExiting,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(320)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Schließen-Button oben rechts
                FilledTonalIconButton(
                    onClick = {
                        if (settings.hapticFeedbackEnabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        }
                        requestClose()
                    },
                    shapes = IconButtonDefaults.shapes(
                        shape = CircleShape,
                        pressedShape = RoundedCornerShape(12.dp),
                    ),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(24.dp)
                        .size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = texts.closeDeskMode,
                    )
                }

                // Dezente Play/Pause & Skip Controls unten mittig
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF141414).copy(alpha = 0.88f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 22.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                lastInteractionTick++
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                }
                                onSkipPrevious()
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.White.copy(alpha = 0.10f),
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipPrevious,
                                contentDescription = texts.previousTrack,
                            )
                        }

                        FilledIconButton(
                            onClick = {
                                lastInteractionTick++
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                }
                                onTogglePlayPause()
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = accentPrimary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier.size(56.dp),
                        ) {
                            Icon(
                                imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playerState.isPlaying) texts.pause else texts.playAction,
                                modifier = Modifier.size(30.dp),
                            )
                        }

                        FilledTonalIconButton(
                            onClick = {
                                lastInteractionTick++
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                }
                                onSkipNext()
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.White.copy(alpha = 0.10f),
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = texts.nextTrack,
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun OledReactiveSpectrumBars(
    state: AudioVisualizerState,
    activity: Float,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        @Suppress("UNUSED_VARIABLE")
        val tick = state.frameTick
        val bands = state.bands
        val count = bands.size
        if (count == 0 || size.width <= 0f || size.height <= 0f) return@Canvas

        val gapPx = 5.dp.toPx()
        val totalGap = gapPx * (count - 1)
        val barWidth = ((size.width - totalGap) / count).coerceAtLeast(3f)
        val minBarHeight = 3.dp.toPx()
        val maxBarHeight = size.height
        val cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)

        for (i in 0 until count) {
            val fraction = i.toFloat() / (count - 1).coerceAtLeast(1).toFloat()
            val amp = (bands[i].coerceIn(0f, 1f) * activity).coerceIn(0f, 1f)
            val barHeight = (minBarHeight + (maxBarHeight - minBarHeight) * amp).coerceIn(minBarHeight, maxBarHeight)
            val x = i * (barWidth + gapPx)
            val y = (size.height - barHeight) / 2f

            val barColor = lerp(primaryColor, secondaryColor, fraction)
                .copy(alpha = (0.35f + amp * 0.65f).coerceIn(0.28f, 1f))

            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(barColor, barColor.copy(alpha = 0.55f)),
                    startY = y,
                    endY = y + barHeight,
                ),
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = cornerRadius,
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
