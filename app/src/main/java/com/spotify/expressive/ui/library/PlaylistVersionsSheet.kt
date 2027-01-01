@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spotify.expressive.data.repository.MAX_PLAYLIST_VERSIONS
import com.spotify.expressive.domain.model.PlaylistVersionComparison
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.PlaylistVersionRepository
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ErrorBanner
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberActionFeedback
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.playlistVersionTexts

/** „Frühere Stände“: erst die Liste aller gemerkten Stände, nach einem Tipp die Songs des gewählten Stands. */
@Composable
internal fun PlaylistVersionsSheet(
    detailState: PlaylistDetailUiState,
    repository: PlaylistVersionRepository,
    onReload: () -> Unit,
    onFinished: (PlaylistVersionsOutcome) -> Unit,
    onDismiss: () -> Unit,
) {
    val viewModel: PlaylistVersionsViewModel = viewModel(
        key = "playlist_versions_${detailState.playlistId}",
        factory = PlaylistVersionsViewModel.factory(detailState.playlistId, repository),
    )
    val today = detailState.originalTracks.takeIf { detailState.isContentConfirmed }
    LaunchedEffect(viewModel, today) { viewModel.onTodayChanged(today) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val outcome = state.outcome
    LaunchedEffect(outcome) {
        if (outcome != null) {
            viewModel.onClosed()
            onFinished(outcome)
        }
    }

    val isBusy by rememberUpdatedState(state.busyText != null)
    fun close() {
        if (isBusy) return
        viewModel.onClosed()
        onDismiss()
    }

    val sheetState = rememberExpandedModalSheetState(
        confirmValueChange = remember { { target -> target != SheetValue.Hidden || !isBusy } },
    )
    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = ::close,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val selected = state.selected
            if (selected == null) {
                VersionList(
                    state = state,
                    playlistName = detailState.title,
                    isReloading = detailState.isLoading || detailState.isLoadingMoreTracks || detailState.isRefreshing,
                    onReload = onReload,
                    onSelect = viewModel::onVersionSelected,
                )
            } else {
                BackHandler(onBack = viewModel::onBackToList)
                VersionDetail(
                    item = selected,
                    state = state,
                    playlistName = detailState.title,
                    onBack = viewModel::onBackToList,
                    onAdd = viewModel::onAddConfirmed,
                    onCreate = viewModel::onCreateConfirmed,
                )
            }
        }
    }
}

@Composable
private fun VersionList(
    state: PlaylistVersionsUiState,
    playlistName: String,
    isReloading: Boolean,
    onReload: () -> Unit,
    onSelect: (Long) -> Unit,
) {
    val texts = LocalAppStrings.current.playlistVersionTexts
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = MaterialShapes.Cookie9Sided.toShape(),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(46.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = texts.title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = playlistName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.isLoading) {
            item(key = "loading") { LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) }
            return@LazyColumn
        }
        if (state.items.any { it.comparison == null }) {
            item(key = "not_compared") {
                if (isReloading) SupportingText(texts.comparingSoon) else ErrorBanner(texts.notComparable, onRetry = onReload)
            }
        }
        items(state.items, key = { it.version.id }) { item ->
            VersionRow(item = item, onClick = { onSelect(item.version.id) }, modifier = Modifier.animateItem())
        }
        if (state.hasNoEarlierVersion) {
            item(key = "empty") { NoEarlierVersion() }
        }
        item(key = "hint") {
            SupportingText(texts.storageHint.fill("count" to MAX_PLAYLIST_VERSIONS), Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun NoEarlierVersion() {
    val texts = LocalAppStrings.current.playlistVersionTexts
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = texts.emptyTitle, style = MaterialTheme.typography.titleSmallEmphasized)
            SupportingText(texts.emptyText)
        }
    }
}

@Composable
private fun VersionRow(item: PlaylistVersionItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistVersionTexts
    val isCurrent = item.comparison?.kind == PlaylistVersionComparison.Kind.SAME
    val feedback = rememberActionFeedback()
    Surface(
        onClick = { feedback(HapticFeedbackType.ContextClick, onClick) },
        shape = RoundedCornerShape(18.dp),
        color = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = remember(texts, item.version) { texts.savedAt(item.version.savedAt) },
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                Text(
                    text = listOfNotNull(
                        strings.playlistTexts.songCount(item.version.tracks.size),
                        item.comparison?.let(texts::difference),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Icon(imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
        }
    }
}

private enum class VersionQuestion { ADD, CREATE }

@Composable
private fun VersionDetail(
    item: PlaylistVersionItem,
    state: PlaylistVersionsUiState,
    playlistName: String,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onCreate: (String) -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistVersionTexts
    val version = item.version
    val missing = item.comparison?.missing.orEmpty()
    val kept = remember(item) {
        val missingUris = missing.mapTo(HashSet()) { it.uri }
        version.tracks.filter { it.uri !in missingUris }
    }
    var question by rememberSaveable(version.id) { mutableStateOf<VersionQuestion?>(null) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, enabled = state.busyText == null) {
            Icon(imageVector = Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.back)
        }
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = remember(texts, version) { texts.savedAt(version.savedAt) },
                style = MaterialTheme.typography.titleMediumEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = listOfNotNull(
                    strings.playlistTexts.songCount(version.tracks.size),
                    item.comparison?.let(texts::difference),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (state.problem != null) {
            item(key = "problem") { ProblemCard(state.problem) }
        }
        item(key = "actions") {
            if (state.busyText != null) {
                BusyRow(state.busyText)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        version.tracks.isEmpty() -> SupportingText(texts.wasEmpty)
                        missing.isNotEmpty() -> ActionButton(
                            text = texts.addMissing,
                            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            isPrimary = true,
                            onClick = { question = VersionQuestion.ADD },
                        )
                        item.comparison != null -> SupportingText(texts.nothingMissing)
                    }
                    if (version.tracks.isNotEmpty()) {
                        ActionButton(
                            text = texts.create,
                            icon = Icons.Rounded.LibraryAdd,
                            isPrimary = false,
                            onClick = { question = VersionQuestion.CREATE },
                        )
                    }
                }
            }
        }
        if (missing.isNotEmpty()) {
            songSection("missing", texts.missingHeading.fill("count" to missing.size), missing, isMissing = true)
        }
        if (kept.isNotEmpty()) {
            songSection("kept", texts.keptHeading.fill("count" to kept.size).takeIf { item.comparison != null }, kept, isMissing = false)
        }
    }

    when (question) {
        VersionQuestion.ADD -> QuestionDialog(
            title = texts.addTitle(missing.size),
            text = texts.addText.fill("playlist" to playlistName),
            confirmLabel = texts.addConfirm,
            onConfirm = onAdd,
            onDismiss = { question = null },
        )

        VersionQuestion.CREATE -> {
            val newName = remember(texts, version, playlistName) {
                texts.copyName(version.name.ifBlank { playlistName }, version.savedAt)
            }
            QuestionDialog(
                title = texts.createTitle,
                text = texts.createText(version.tracks.size).fill("playlist" to playlistName, "name" to newName),
                confirmLabel = texts.createConfirm,
                onConfirm = { onCreate(newName) },
                onDismiss = { question = null },
            )
        }

        null -> Unit
    }
}

private fun LazyListScope.songSection(key: String, heading: String?, songs: List<Track>, isMissing: Boolean) {
    if (heading != null) {
        item(key = "${key}_heading") {
            Text(
                text = heading,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 2.dp)
                    .semantics { heading() },
            )
        }
    }
    // Ein Song kann mehrfach vorkommen, deshalb zählt die Position
    itemsIndexed(songs, key = { index, _ -> "${key}_$index" }) { _, track -> SongRow(track, isMissing) }
}

@Composable
private fun SongRow(track: Track, isMissing: Boolean) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isMissing) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (isMissing) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(
                imageUrl = track.imageUrl,
                contentDescription = null,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.size(40.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.name,
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artistLine,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isMissing) {
                Icon(
                    imageVector = Icons.Rounded.RemoveCircleOutline,
                    contentDescription = LocalAppStrings.current.playlistVersionTexts.missingToday,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ActionButton(text: String, icon: ImageVector, isPrimary: Boolean, onClick: () -> Unit) {
    val feedback = rememberActionFeedback()
    val modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    val content: @Composable () -> Unit = {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text = text, textAlign = TextAlign.Center)
    }
    val onTap = { feedback(HapticFeedbackType.ContextClick, onClick) }
    if (isPrimary) {
        Button(onClick = onTap, shapes = ButtonDefaults.shapes(), modifier = modifier) { content() }
    } else {
        FilledTonalButton(onClick = onTap, shapes = ButtonDefaults.shapes(), modifier = modifier) { content() }
    }
}

@Composable
private fun BusyRow(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
    ) {
        ContainedLoadingIndicator(modifier = Modifier.size(44.dp))
        Text(text = text, style = MaterialTheme.typography.titleSmallEmphasized)
    }
}

@Composable
private fun ProblemCard(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(imageVector = Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SupportingText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** Rückfrage vor einer Aktion, die nichts löscht; deshalb ohne die Warnfarbe von `ConfirmDialog`. */
@Composable
private fun QuestionDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val feedback = rememberActionFeedback()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title) },
        text = { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        confirmButton = {
            Button(
                onClick = {
                    feedback(HapticFeedbackType.Confirm) {
                        onDismiss()
                        onConfirm()
                    }
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(LocalAppStrings.current.cancel) }
        },
    )
}
