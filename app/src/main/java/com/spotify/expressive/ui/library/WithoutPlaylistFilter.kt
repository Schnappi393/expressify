package com.spotify.expressive.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FilterListOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.collectionTexts
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.support

/** Was der Filter zur Seite der Lieblingssongs beiträgt. */
internal class WithoutPlaylistFilter(
    /** Die Seite mit genau den Songs, die der Filter übrig lässt. */
    val shownState: PlaylistDetailUiState,
    val menuEntry: PlaylistMenuEntry?,
    val notice: (@Composable () -> Unit)?,
    val onTracksAdded: (List<Track>) -> Unit,
    val onRefresh: () -> Unit,
)

@Composable
internal fun rememberWithoutPlaylistFilter(
    detailViewModel: PlaylistDetailViewModel,
    detailState: PlaylistDetailUiState,
    libraryRepository: LibraryRepository,
    playlistIndex: PlaylistIndexRepository,
): WithoutPlaylistFilter {
    val viewModel: WithoutPlaylistViewModel = viewModel(
        key = "without_playlist",
        factory = WithoutPlaylistViewModel.factory(playlistIndex, libraryRepository, detailViewModel),
    )
    val filter by viewModel.uiState.collectAsStateWithLifecycle()

    // Auf dem Tablet wechselt daneben nur die Playlist, die Seite selbst bleibt aktiv: Auch das beendet den Filter.
    // Drehen und das Öffnen einer weiteren Seite nicht.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        onDispose {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) viewModel.stop()
        }
    }

    val texts = LocalAppStrings.current.collectionTexts
    val isActive = filter.phase != WithoutPlaylistPhase.OFF
    val hasSongs = detailState.originalTracks.isNotEmpty()
    val shownState = remember(detailState, filter.remainingUris) { detailState.keepOnly(filter.remainingUris) }
    return WithoutPlaylistFilter(
        shownState = shownState,
        menuEntry = PlaylistMenuEntry(
            text = if (isActive) texts.showAllLiked else texts.onlyWithoutPlaylist,
            icon = if (isActive) Icons.Rounded.FilterListOff else Icons.Rounded.FilterList,
            onClick = viewModel::toggle,
        ).takeIf { hasSongs },
        notice = if (isActive && hasSongs) {
            {
                WithoutPlaylistNotice(
                    filter = filter,
                    shownCount = shownState.originalTracks.size,
                    loadedCount = detailState.originalTracks.size,
                    totalCount = detailState.totalTrackCount,
                    onCheckAgain = viewModel::checkAgain,
                    onClose = viewModel::stop,
                )
            }
        } else {
            null
        },
        onTracksAdded = viewModel::onTracksAdded,
        onRefresh = viewModel::onRefresh,
    )
}

/** Anzahl und Dauer im Kopf passen damit zur gezeigten Liste; den Ladefortschritt zeigt der Hinweis. */
internal fun PlaylistDetailUiState.keepOnly(uris: Set<String>?): PlaylistDetailUiState {
    if (uris == null) return this
    val kept = originalTracks.filter { it.uri in uris }
    return copy(
        originalTracks = kept,
        tracks = tracks.filter { it.uri in uris },
        totalTrackCount = kept.size,
        isLoadingMoreTracks = false,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WithoutPlaylistNotice(
    filter: WithoutPlaylistUiState,
    shownCount: Int,
    loadedCount: Int,
    totalCount: Int,
    onCheckAgain: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = strings.collectionTexts
    val isFiltered = filter.remainingUris != null
    val isFailed = filter.phase == WithoutPlaylistPhase.FAILED
    val isWorking = filter.phase == WithoutPlaylistPhase.CHECKING_PLAYLISTS ||
        filter.phase == WithoutPlaylistPhase.LOADING_LIKED_SONGS
    val gaps = if (isWorking) {
        ""
    } else {
        listOfNotNull(
            filter.uncheckedCount.takeIf { it > 0 }?.let(strings.featureTexts::uncheckedPlaylists),
            filter.errorReason,
            texts.likedIncomplete.takeIf { filter.hasMissingLikedSongs },
        ).joinToString(" ")
    }
    val title = when (filter.phase) {
        WithoutPlaylistPhase.CHECKING_PLAYLISTS -> if (filter.totalCount > 0) {
            strings.featureTexts.playlistsSearched.fill("checked" to filter.checkedCount, "total" to filter.totalCount)
        } else {
            strings.featureTexts.searchingPlaylists
        }
        WithoutPlaylistPhase.LOADING_LIKED_SONGS ->
            strings.playlistTexts.loadingMoreProgress.fill("loaded" to loadedCount, "total" to maxOf(loadedCount, totalCount))
        WithoutPlaylistPhase.FAILED -> gaps
        else -> if (shownCount == 0) texts.allInPlaylists else texts.songsWithoutPlaylist(shownCount)
    }
    val canCheckAgain = gaps.isNotEmpty()

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (isFailed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (isFailed) Icons.Rounded.ErrorOutline else Icons.Rounded.FilterList,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp)
                        // Den Fortschritt liest schon der Balken vor
                        .then(if (isWorking) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite }),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(text = title, style = MaterialTheme.typography.labelLargeEmphasized)
                    if (!isFailed && gaps.isNotEmpty()) {
                        Text(text = gaps, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!canCheckAgain) NoticeButton(closeLabel(isWorking, isFiltered), onClose)
            }
            if (isWorking) {
                CheckProgress(filter, loadedCount, totalCount)
            }
            if (canCheckAgain) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    NoticeButton(closeLabel(isWorking, isFiltered), onClose)
                    NoticeButton(texts.checkAgain, onCheckAgain)
                }
            }
        }
    }
}

@Composable
private fun closeLabel(isWorking: Boolean, isFiltered: Boolean): String {
    val strings = LocalAppStrings.current
    return when {
        isFiltered -> strings.collectionTexts.showAllLiked
        isWorking -> strings.cancel
        else -> strings.support.close
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NoticeButton(text: String, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    TextButton(
        onClick = {
            if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        shapes = ButtonDefaults.shapes(),
        colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
    ) {
        Text(text)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CheckProgress(filter: WithoutPlaylistUiState, loadedCount: Int, totalCount: Int) {
    val (done, all) = if (filter.phase == WithoutPlaylistPhase.LOADING_LIKED_SONGS) {
        loadedCount to totalCount
    } else {
        filter.checkedCount to filter.totalCount
    }
    val modifier = Modifier
        .fillMaxWidth()
        .padding(end = 8.dp, bottom = 10.dp)
    if (all <= 0) {
        LinearWavyProgressIndicator(modifier = modifier)
        return
    }
    val progress by animateFloatAsState(
        targetValue = (done.toFloat() / all).coerceIn(0f, 1f),
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "withoutPlaylistProgress",
    )
    LinearWavyProgressIndicator(progress = { progress }, modifier = modifier)
}
