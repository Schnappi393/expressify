@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ErrorBanner
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.searchTexts
import kotlinx.coroutines.flow.filterNotNull

/** Überschrift einer Art; mit [onShowAll] führt „Alle anzeigen“ zu ihrem Reiter, sonst steht dort [detail]. */
@Composable
internal fun SearchSectionHeader(
    title: String,
    onShowAll: (() -> Unit)?,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    val showAll = LocalAppStrings.current.browseTexts.showAll
    val tap = rememberTap()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp),
        )
        if (onShowAll != null) {
            TextButton(onClick = { tap(onShowAll) }, modifier = Modifier.semantics { contentDescription = "$showAll: $title" }) {
                Text(showAll)
            }
        } else if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
    }
}

/** Album, Playlist oder Podcast als Zeile, wenn nur diese Art gezeigt wird. */
@Composable
internal fun SearchCollectionRow(
    imageUrl: String?,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPlay: (() -> Unit)? = null,
) {
    val tap = rememberTap()
    val startPlayback = rememberTap(HapticFeedbackType.Confirm)
    Surface(
        onClick = { tap(onClick) },
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                imageUrl = imageUrl,
                // Der Name steht direkt daneben und würde sonst doppelt vorgelesen
                contentDescription = null,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onPlay != null) {
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = { startPlayback(onPlay) },
                    shapes = IconButtonDefaults.shapes(
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        pressedShape = CircleShape,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = LocalAppStrings.current.browseTexts.playPlaylistNow,
                    )
                }
            }
        }
    }
}

/** Ende der Liste, solange es noch mehr gibt. Der Knopf hilft, wenn alles auf den Bildschirm passt und nichts zu scrollen ist. */
@Composable
internal fun LoadMoreFooter(
    state: LoadMoreState?,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.searchTexts
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            LoadMoreState.Loading -> LoadingIndicator(
                modifier = Modifier
                    .size(44.dp)
                    .semantics { contentDescription = texts.loadingMore },
            )
            is LoadMoreState.Failed -> ErrorBanner(message = state.message, onRetry = onRetry)
            null -> FilledTonalButton(onClick = onLoadMore) { Text(texts.loadMore) }
        }
    }
}

/**
 * Meldet sich, sobald beim Scrollen das Ende naht. Ohne Scrollen passiert nichts, und jede Länge der Liste zählt nur einmal,
 * sonst lösten dieselben letzten Zeilen gleich die übernächste Seite mit aus.
 */
@Composable
internal fun LoadMoreOnScroll(listState: LazyListState, onLoadMore: () -> Unit) {
    val loadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            layout.totalItemsCount.takeIf { listState.canScrollBackward && lastVisible >= it - ITEMS_BEFORE_END }
        }
            .filterNotNull()
            .collect { loadMore() }
    }
}

/** Holt einen Reiter ins Bild, den „Alle anzeigen“ gewählt hat und der in der Zeile noch nicht ganz zu sehen ist. */
internal suspend fun LazyListState.showTab(index: Int) {
    val tab = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    val isVisible = tab != null && tab.offset >= 0 && tab.offset + tab.size <= layoutInfo.viewportEndOffset
    if (index >= 0 && !isVisible) animateScrollToItem(maxOf(index - 1, 0))
}

private const val ITEMS_BEFORE_END = 3
