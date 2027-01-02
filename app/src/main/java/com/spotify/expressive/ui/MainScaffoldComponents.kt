@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.spotify.expressive.ui.components.FittingLabel
import com.spotify.expressive.ui.i18n.LocalAppStrings
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import com.spotify.expressive.ui.navigation.HomeRoute
import com.spotify.expressive.ui.navigation.LibraryRoute
import com.spotify.expressive.ui.navigation.SearchRoute
import com.spotify.expressive.ui.navigation.StatsRoute
import com.spotify.expressive.ui.navigation.TopLevelDestination
import com.spotify.expressive.ui.player.PlayerViewModel.RemoteVolumeOverlayState

@Composable
internal fun ExpressiveSnackbarHost(
    hostState: SnackbarHostState,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
    onHeightChange: (Int) -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    SnackbarHost(
        hostState = hostState,
        modifier = modifier
            .padding(bottom = bottomPadding, start = 16.dp, end = 16.dp)
            .onSizeChanged { onHeightChange(it.height) },
    ) { data ->
        val actionLabel = data.visuals.actionLabel
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        end = if (actionLabel != null) 6.dp else 16.dp,
                        top = if (actionLabel != null) 6.dp else 10.dp,
                        bottom = if (actionLabel != null) 6.dp else 10.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMediumEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (actionLabel != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                data.performAction()
                            },
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RemoteVolumeHudOverlay(
    remoteVolumeOverlay: RemoteVolumeOverlayState?,
) {
    AnimatedVisibility(
        visible = remoteVolumeOverlay != null,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
    ) {
        val hud = remoteVolumeOverlay
        if (hud != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 52.dp, start = 20.dp, end = 20.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
                    tonalElevation = 10.dp,
                    shadowElevation = 14.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Spotify Connect • ${hud.deviceName}",
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${hud.volumePercent}%",
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { (hud.volumePercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExpressiveBottomFloatingToolbar(
    activeDestination: TopLevelDestination,
    glassBlurEnabled: Boolean,
    onSelectDestination: (TopLevelDestination) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val strings = LocalAppStrings.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
            alpha = if (glassBlurEnabled) 0.84f else 0.96f,
        ),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val orderedDestinations = remember {
                listOf(
                    TopLevelDestination.HOME,
                    TopLevelDestination.SEARCH,
                    TopLevelDestination.LIBRARY,
                    TopLevelDestination.STATS,
                )
            }
            orderedDestinations.forEach { destination ->
                val selected = destination == activeDestination
                val slotWeight by animateFloatAsState(
                    targetValue = if (selected) 1.95f else 1.0f,
                    animationSpec = motion.fastSpatialSpec(),
                    label = "toolbarItemWeight_${destination.name}",
                )
                val pillColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.Transparent
                    },
                    animationSpec = motion.fastEffectsSpec(),
                    label = "toolbarItemContainer_${destination.name}",
                )
                val contentColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = motion.fastEffectsSpec(),
                    label = "toolbarItemContent_${destination.name}",
                )

                Box(
                    modifier = Modifier.weight(slotWeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = pillColor,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                onSelectDestination(destination)
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (selected) 12.dp else 8.dp,
                                    vertical = 10.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = destination.icon(selected),
                                contentDescription = strings.navLabel(destination),
                                tint = contentColor,
                                modifier = Modifier.size(22.dp),
                            )
                            if (selected) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = strings.navLabel(destination),
                                    style = MaterialTheme.typography.labelLargeEmphasized.let { style ->
                                        // Die Breite ist fest: Sehr große Systemschrift würde lange Namen abschneiden
                                        style.copy(fontSize = style.fontSize * (1.12f / LocalDensity.current.fontScale).coerceAtMost(1f))
                                    },
                                    color = contentColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Seitliche schwebende Material 3 Expressive Navigation-Rail für Foldables & Tablets (>= 600dp).
 */
@Composable
internal fun ExpressiveNavigationRail(
    activeDestination: TopLevelDestination,
    glassBlurEnabled: Boolean,
    onSelectDestination: (TopLevelDestination) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val strings = LocalAppStrings.current

    Surface(
        modifier = modifier
            .width(84.dp)
            .fillMaxHeight(),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
            alpha = if (glassBlurEnabled) 0.84f else 0.96f,
        ),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 8.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 8.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val orderedDestinations = remember {
                    listOf(
                        TopLevelDestination.HOME,
                        TopLevelDestination.SEARCH,
                        TopLevelDestination.LIBRARY,
                        TopLevelDestination.STATS,
                    )
                }
                orderedDestinations.forEach { destination ->
                    val selected = destination == activeDestination
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        animationSpec = motion.fastEffectsSpec(),
                        label = "railItemBg_${destination.name}",
                    )
                    val iconColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = motion.fastEffectsSpec(),
                        label = "railItemFg_${destination.name}",
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                onSelectDestination(destination)
                            }
                            .padding(vertical = 4.dp),
                    ) {
                        Surface(
                            color = pillColor,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .width(56.dp)
                                .height(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = destination.icon(selected),
                                    contentDescription = strings.navLabel(destination),
                                    tint = iconColor,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        FittingLabel(
                            text = strings.navLabel(destination),
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CircleShape,
            ) {
                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onOpenSettings()
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = strings.settings,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun TopLevelDestination.icon(selected: Boolean): ImageVector = when (this) {
    TopLevelDestination.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
    TopLevelDestination.SEARCH -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
    TopLevelDestination.LIBRARY -> if (selected) Icons.Filled.LibraryMusic else Icons.Outlined.LibraryMusic
    TopLevelDestination.STATS -> if (selected) Icons.Filled.AutoGraph else Icons.Outlined.AutoGraph
}

internal fun NavDestination?.isTopLevelTabRoute(): Boolean {
    if (this == null) return false
    return hasRoute<HomeRoute>() ||
        hasRoute<SearchRoute>() ||
        hasRoute<LibraryRoute>() ||
        hasRoute<StatsRoute>()
}

/** `true`, wenn genau diese Seite schon vorn liegt. Sie ein zweites Mal zu öffnen, ergäbe beim Zurückgehen dieselbe Seite doppelt. */
internal inline fun <reified T : Any> NavController.isShowing(matches: (T) -> Boolean): Boolean {
    val entry = currentBackStackEntry ?: return false
    return entry.destination.hasRoute<T>() && matches(entry.toRoute<T>())
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
