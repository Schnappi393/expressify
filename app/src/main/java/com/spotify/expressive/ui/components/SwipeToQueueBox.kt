package com.spotify.expressive.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.playerTexts

/**
 * Globaler Handler für Swipe-to-Queue-Aktionen, bereitgestellt im [com.spotify.expressive.ui.MainScaffold].
 */
data class SwipeToQueueRequest(
    val uri: String,
    val title: String,
)

val LocalSwipeToQueueHandler = compositionLocalOf<(SwipeToQueueRequest) -> Unit> { {} }

/**
 * Wiederverwendbarer Material 3 Expressive Wrapper für alle Song- und Episoden-Zeilen:
 * - Ein Wisch nach rechts (`StartToEnd`) enthüllt einen exakt auf die Kachel-Form geclippten
 *   Expressive-Hintergrund mit wachsendem & rotierendem `PlaylistAdd`-Icon.
 * - Der Hintergrund-Inhalt wird erst eingeblendet, wenn tatsächlich ein positiver horizontaler Offset
 *   vorliegt (`offset > 1f` oder `targetValue != Settled`), sodass im Ruhezustand und beim Verschieben
 *   über 100% deckende Vordergrund-Kacheln keinerlei Text-Überlappungen auftreten.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SwipeToQueueBox(
    uri: String,
    title: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = uri.isNotBlank(),
    shape: Shape = RoundedCornerShape(18.dp),
    onQueued: ((SwipeToQueueRequest) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier = modifier) { content() }
        return
    }

    val haptic = LocalHapticFeedback.current
    val globalHandler = LocalSwipeToQueueHandler.current
    val motionScheme = MaterialTheme.motionScheme

    var hasTriggeredInGesture by remember { mutableStateOf(false) }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { targetValue ->
            if (targetValue == SwipeToDismissBoxValue.StartToEnd && !hasTriggeredInGesture) {
                hasTriggeredInGesture = true
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val request = SwipeToQueueRequest(uri = uri, title = title)
                if (onQueued != null) {
                    onQueued(request)
                } else {
                    globalHandler(request)
                }
            }
            // Immer per Feder-Animation zurückschnappen lassen
            false
        },
        positionalThreshold = { totalDistance -> totalDistance * 0.28f },
    )

    val hasPositiveSwipeOffset by remember(dismissState) {
        derivedStateOf {
            val offset = runCatching { dismissState.requireOffset() }.getOrDefault(0f)
            offset > 2f
        }
    }
    val targetReached = dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd
    val isSwipingRight = (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd && hasPositiveSwipeOffset) ||
        targetReached

    LaunchedEffect(hasPositiveSwipeOffset, dismissState.currentValue) {
        if (!hasPositiveSwipeOffset && dismissState.currentValue == SwipeToDismissBoxValue.Settled) {
            hasTriggeredInGesture = false
        }
    }

    val iconScale by animateFloatAsState(
        targetValue = when {
            targetReached -> 1.22f
            isSwipingRight -> 0.94f
            else -> 0.55f
        },
        animationSpec = motionScheme.fastSpatialSpec(),
        label = "swipeQueueScale",
    )

    val iconRotation by animateFloatAsState(
        targetValue = when {
            targetReached -> 0f
            isSwipingRight -> -16f
            else -> -32f
        },
        animationSpec = motionScheme.fastSpatialSpec(),
        label = "swipeQueueRot",
    )

    val containerColor by animateColorAsState(
        targetValue = if (targetReached) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "swipeQueueBg",
    )

    val contentColor by animateColorAsState(
        targetValue = if (targetReached) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "swipeQueueFg",
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier.clip(shape),
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            if (isSwipingRight) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .background(containerColor)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = MaterialShapes.Cookie9Sided.toShape(),
                            color = contentColor.copy(alpha = 0.18f),
                            modifier = Modifier
                                .size(38.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                    rotationZ = iconRotation
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    contentDescription = LocalAppStrings.current.playerTexts.swipeToQueue,
                                    tint = contentColor,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }

                        Text(
                            text = LocalAppStrings.current.playerTexts.let {
                                if (targetReached) it.swipeRelease else it.swipeToQueue
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = contentColor,
                        )
                    }
                }
            }
        },
        content = {
            content()
        },
    )
}
