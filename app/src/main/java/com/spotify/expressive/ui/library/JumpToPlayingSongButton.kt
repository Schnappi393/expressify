@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.playlistCareTexts
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Zeile, zu der der Knopf springt. */
internal data class JumpTarget(val row: Int, val isAbove: Boolean)

/**
 * Die nächstgelegene Zeile des laufenden Songs; `null`, wenn er nicht in der Liste steht oder gerade zu sehen ist.
 * [playingRows] ist aufsteigend, [visibleRows] sind die Zeilen, die weder Kopfleiste noch Mini-Player verdecken.
 */
internal fun jumpTarget(playingRows: List<Int>, visibleRows: IntRange): JumpTarget? {
    if (visibleRows.isEmpty() || playingRows.any { it in visibleRows }) return null
    val above = playingRows.lastOrNull { it < visibleRows.first }
    val below = playingRows.firstOrNull { it > visibleRows.last }
    return when {
        above == null -> below?.let { JumpTarget(it, isAbove = false) }
        below == null || visibleRows.first - above <= below - visibleRows.last -> JumpTarget(above, isAbove = true)
        else -> JumpTarget(below, isAbove = false)
    }
}

/** Zeilen, deren Mitte zwischen Kopfleiste und Mini-Player liegt. */
private fun LazyListState.uncoveredRows(): IntRange {
    val layout = layoutInfo
    val uncovered = 0..(layout.viewportEndOffset - layout.afterContentPadding)
    val rows = layout.visibleItemsInfo.filter { it.offset + it.size / 2 in uncovered }
    return if (rows.isEmpty()) IntRange.EMPTY else rows.first().index..rows.last().index
}

/**
 * Schwebender Knopf, der zum laufenden Song scrollt, solange dessen Zeile nicht zu sehen ist.
 *
 * @param bottomPx Abstand zum unteren Rand. Ändert er sich, etwa durch eine Meldung, gleitet der Knopf dorthin.
 */
@Composable
internal fun JumpToPlayingSongButton(
    listState: LazyListState,
    playingRows: List<Int>,
    bottomPx: () -> Int,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.playlistCareTexts
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    val scope = rememberCoroutineScope()
    // Liest das Layout bei jedem Scroll-Bild, meldet sich aber nur, wenn sich das Ziel ändert
    val target by remember(listState, playingRows) {
        derivedStateOf { jumpTarget(playingRows, listState.uncoveredRows()) }
    }
    val latestBottomPx by rememberUpdatedState(bottomPx)
    val bottomTarget by remember { derivedStateOf { latestBottomPx() } }
    val bottom = animateIntAsState(
        targetValue = bottomTarget,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "jumpButtonBottom",
    )
    AnimatedVisibility(
        visible = target != null,
        // Erst beim Platzieren gelesen, damit sich während des Gleitens nichts neu aufbaut
        modifier = modifier.offset { IntOffset(x = 0, y = -bottom.value) },
        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
            scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec(), initialScale = 0.6f),
        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
            scaleOut(MaterialTheme.motionScheme.fastSpatialSpec(), targetScale = 0.6f),
    ) {
        // Beim Ausblenden gibt es kein Ziel mehr, der Pfeil soll dann nicht noch umspringen
        val isAbove = rememberLast(target?.isAbove) ?: return@AnimatedVisibility
        val rotation by animateFloatAsState(
            targetValue = if (isAbove) 0f else 180f,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "jumpArrow",
        )
        SmallFloatingActionButton(
            onClick = {
                val row = target?.row ?: return@SmallFloatingActionButton
                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                scope.launch { listState.scrollIntoUpperThird(row) }
            },
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = if (isAbove) texts.jumpUpToPlaying else texts.jumpDownToPlaying,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { rotationZ = rotation },
            )
        }
    }
}

/** Der letzte Wert, der nicht `null` war. */
@Composable
private fun <T : Any> rememberLast(value: T?): T? {
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T?
}

private suspend fun LazyListState.scrollIntoUpperThird(row: Int) {
    val height = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    val offset = -height / 5
    // Weite Strecken nicht durchscrollen: erst in die Nähe springen, dann das letzte Stück sanft
    val distance = row - firstVisibleItemIndex
    if (abs(distance) > NEARBY_ROWS) {
        val nearby = if (distance > 0) row - NEARBY_ROWS else row + NEARBY_ROWS
        scrollToItem(nearby.coerceAtMost(layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
    }
    animateScrollToItem(row, offset)
}

private const val NEARBY_ROWS = 12
