@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.transfer

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.transfer.MAX_PLAYLIST_NAME_LENGTH
import com.spotify.expressive.domain.transfer.MatchQuality
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ConfirmDialog
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.PlaylistTransferStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.playlistTransferTexts
import com.spotify.expressive.ui.song.LoadingDialog

/**
 * Macht aus Text oder einer Datei eine Playlist, in zwei Schritten: Songliste eingeben, dann die gefundenen Songs prüfen.
 *
 * @param onImported Die Playlist ist fertig; dazu die Meldung für den Nutzer.
 */
@Composable
fun PlaylistImportScreen(
    viewModel: PlaylistImportViewModel,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onImported: (Playlist, message: String) -> Unit,
    onReAuthenticate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val texts = LocalAppStrings.current.playlistTransferTexts
    val haptics = LocalHapticFeedback.current
    val isHapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    var isDiscardAsked by rememberSaveable { mutableStateOf(false) }

    fun withFeedback(action: () -> Unit) {
        if (isHapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        action()
    }

    val currentOnImported by rememberUpdatedState(onImported)
    LaunchedEffect(state.finished) {
        val finished = state.finished ?: return@LaunchedEffect
        val rejected = finished.rejectedCount.takeIf { it > 0 }?.let(texts::rejected)
        currentOnImported(finished.playlist, listOfNotNull(texts.imported(finished.addedCount), rejected).joinToString(". "))
    }
    DisposableEffect(viewModel) {
        // Erst wenn die Seite ganz weg ist. Sonst stünde beim Ausblenden kurz wieder die leere Eingabe da
        onDispose { if (viewModel.uiState.value.finished != null) viewModel.onReset() }
    }

    // Während die Playlist entsteht, gibt es nichts abzubrechen
    val askToDiscard = { isDiscardAsked = viewModel.uiState.value.progress == null }
    BackHandler(enabled = state.isReviewing && state.finished == null, onBack = askToDiscard)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.50f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background,
                    ),
                ),
            )
            .imePadding(),
    ) {
        // Auf Tablets bleibt der Inhalt so schmal, dass sich die Zeilen noch gut lesen lassen
        val sidePadding = maxOf(20.dp, (maxWidth - MAX_CONTENT_WIDTH) / 2)
        val topPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp
        // [bottomContentPadding] rechnet mit der flachen Leiste der Gestensteuerung. Drei Tasten schieben den Mini-Player höher
        val navigationBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val overlayHeight = bottomContentPadding + (navigationBarHeight - GESTURE_BAR_HEIGHT).coerceAtLeast(0.dp)
        if (state.isReviewing) {
            var panelHeight by remember { mutableStateOf(0.dp) }
            ReviewList(
                state = state,
                contentPadding = PaddingValues(sidePadding, topPadding, sidePadding, overlayHeight + panelHeight + 28.dp),
                onBack = askToDiscard,
                onNameChange = viewModel::onNameChange,
                onRowClick = { viewModel.onSwapOpened(it.id) },
            )
            ReviewPanel(
                state = state,
                onPause = viewModel::onPauseSearch,
                onSearch = { withFeedback(viewModel::onSearch) },
                onCreate = { withFeedback(viewModel::onCreate) },
                onReAuthenticate = onReAuthenticate,
                onHeightChange = { panelHeight = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp)
                    // Ist die Tastatur offen, liegen Mini-Player und Navigation dahinter und brauchen hier keinen Platz
                    .windowInsetsPadding(WindowInsets(bottom = overlayHeight))
                    .padding(bottom = 8.dp)
                    .widthIn(max = MAX_CONTENT_WIDTH),
            )
        } else {
            InputPage(
                state = state,
                contentPadding = PaddingValues(sidePadding, topPadding, sidePadding, overlayHeight + 28.dp),
                onBack = onBack,
                onTextChange = viewModel::onTextChange,
                onTextRemoved = viewModel::onTextRemoved,
                onFileChosen = viewModel::onFileChosen,
                onPickerMissing = viewModel::onPickerMissing,
                onStart = { withFeedback(viewModel::onStart) },
            )
        }
    }

    state.swap?.let { swap ->
        state.rows.getOrNull(swap.rowId)?.let { row ->
            SongSwapSheet(
                row = row,
                swap = swap,
                onSearch = viewModel::onSwapSearch,
                onChoose = viewModel::onSongChosen,
                onToggleLeftOut = viewModel::onLeaveOutToggled,
                onDismiss = viewModel::onSwapClosed,
            )
        }
    }

    state.progress?.let { progress ->
        LoadingDialog(texts.addingSongs.fill("done" to progress.done, "total" to progress.total), onCancel = {})
    }

    if (isDiscardAsked && state.isReviewing) {
        ConfirmDialog(
            title = texts.discardTitle,
            message = state.unfinished?.let { texts.discardPartlyText.fill("name" to it.playlist.name) } ?: texts.discardText,
            confirmLabel = texts.discard,
            onConfirm = viewModel::onDiscard,
            onDismiss = { isDiscardAsked = false },
        )
    }
}

@Composable
private fun PageHead(icon: ImageVector, title: String, subtitle: String, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        FilledTonalIconButton(
            onClick = onBack,
            shapes = IconButtonDefaults.shapes(shape = CircleShape),
            modifier = Modifier.size(44.dp),
        ) {
            Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = LocalAppStrings.current.back)
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(68.dp),
                shadowElevation = 6.dp,
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// --- Schritt 1: Songliste eingeben ---

@Composable
private fun InputPage(
    state: PlaylistImportUiState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onTextChange: (String) -> Unit,
    onTextRemoved: () -> Unit,
    onFileChosen: (String) -> Unit,
    onPickerMissing: () -> Unit,
    onStart: () -> Unit,
) {
    val texts = LocalAppStrings.current.playlistTransferTexts
    var isPickerOpen by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        isPickerOpen = false
        if (uri != null) onFileChosen(uri.toString())
    }

    fun chooseFile() {
        if (isPickerOpen) return
        isPickerOpen = true
        // Viele Dateimanager melden für CSV einen falschen Typ und würden die Datei sonst ausgrauen
        runCatching { picker.launch(arrayOf("*/*")) }.onFailure {
            isPickerOpen = false
            onPickerMissing()
        }
    }

    val songCount = state.songList.songs.size - state.beyondLimitCount
    val searchCount = state.songList.searchCount - state.beyondLimitCount
    LazyColumn(contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
        item(key = "head") { PageHead(Icons.AutoMirrored.Filled.PlaylistAdd, texts.importTitle, texts.importIntro, onBack) }
        item(key = "text") {
            if (state.isHeldText) {
                HeldTextCard(state.fileName ?: texts.pastedText, onTextRemoved)
            } else {
                SongListField(state, onTextChange, onTextRemoved)
            }
        }
        item(key = "file") {
            WideButton(texts.chooseFile, Icons.Filled.FileOpen, ::chooseFile, enabled = !state.isReadingFile)
        }
        state.inputError?.let { error -> item(key = "error") { Notice(error, isProblem = true) } }
        when {
            state.isReadingFile || state.isRecognizing && state.songList.songs.isEmpty() -> item(key = "working") {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) { ContainedLoadingIndicator() }
            }
            state.isNothingRecognized -> item(key = "nothing") { Notice(texts.nothingRecognized) }
        }
        if (state.songList.songs.isNotEmpty()) {
            item(key = "recognized") { Notice(texts.recognized(state.songList.songs.size), icon = Icons.Filled.CheckCircle) }
            if (state.beyondLimitCount > 0) {
                item(key = "limit") { Notice(texts.beyondLimit(state.beyondLimitCount, MAX_SEARCHES)) }
            }
            item(key = "start") {
                WideButton(
                    text = if (searchCount > 0) texts.search(searchCount) else texts.next,
                    icon = if (searchCount > 0) Icons.Filled.Search else null,
                    onClick = onStart,
                    isMainAction = true,
                    enabled = songCount > 0 && !state.isRecognizing && !state.isReadingFile,
                )
            }
        }
        unreadableLines(state, texts)
        if (state.text.isBlank()) item(key = "examples") { Examples(texts) }
    }
}

private fun LazyListScope.unreadableLines(state: PlaylistImportUiState, texts: PlaylistTransferStrings) {
    val lines = state.songList.unreadable
    if (lines.isEmpty()) return
    item(key = "unreadable") {
        Column(modifier = Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = texts.unreadable(lines.size),
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onBackground,
            )
            lines.take(MAX_SHOWN_LINES).forEach { line ->
                Text(
                    text = texts.lineOfText.fill("line" to line.line, "text" to line.text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (lines.size > MAX_SHOWN_LINES) Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SongListField(state: PlaylistImportUiState, onTextChange: (String) -> Unit, onTextRemoved: () -> Unit) {
    val strings = LocalAppStrings.current
    // Eigener Stand, damit beim schnellen Tippen kein Zeichen verloren geht
    var text by remember(state.textVersion) { mutableStateOf(state.text) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onTextChange(it)
        },
        label = { Text(strings.playlistTransferTexts.listLabel) },
        trailingIcon = if (text.isEmpty()) {
            null
        } else {
            {
                IconButton(onClick = onTextRemoved) {
                    Icon(Icons.Filled.Close, contentDescription = strings.playlistTransferTexts.removeList)
                }
            }
        },
        enabled = !state.isReadingFile,
        minLines = 5,
        maxLines = 12,
        shape = RoundedCornerShape(20.dp),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun HeldTextCard(name: String, onRemove: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Filled.Description, contentDescription = null)
            Text(
                text = name,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = LocalAppStrings.current.playlistTransferTexts.removeList)
            }
        }
    }
}

@Composable
private fun Examples(texts: PlaylistTransferStrings) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(texts.examplesTitle, style = MaterialTheme.typography.titleMediumEmphasized)
            listOf(texts.exampleArtistFirst, texts.exampleTitleFirst, texts.exampleLinks, texts.exampleFiles).forEach { example ->
                Text("• $example", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// --- Schritt 2: Songs prüfen ---

private enum class RowFilter { ALL, SURE, UNSURE, NOT_FOUND }

@Composable
private fun ReviewList(
    state: PlaylistImportUiState,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onRowClick: (ImportRow) -> Unit,
) {
    val texts = LocalAppStrings.current.playlistTransferTexts
    var filter by rememberSaveable(state.reviewId) { mutableStateOf(RowFilter.ALL) }
    val rows = remember(state.rows, filter) {
        when (filter) {
            RowFilter.ALL -> state.rows
            RowFilter.SURE -> state.rows.filter { it.quality == MatchQuality.SURE }
            RowFilter.UNSURE -> state.rows.filter { it.quality == MatchQuality.UNSURE }
            RowFilter.NOT_FOUND -> state.rows.filter { it.quality == MatchQuality.NONE }
        }
    }
    LazyColumn(contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        item(key = "head") {
            PageHead(Icons.AutoMirrored.Filled.PlaylistAddCheck, texts.importTitle, state.fileName ?: texts.pastedText, onBack)
        }
        item(key = "name") { NameField(state, onNameChange) }
        if (state.counts.duplicates > 0) item(key = "duplicates") { Notice(texts.duplicates(state.counts.duplicates), icon = Icons.Filled.ContentCopy) }
        if (state.beyondLimitCount > 0) item(key = "limit") { Notice(texts.beyondLimit(state.beyondLimitCount, MAX_SEARCHES)) }
        if (state.beyondPlaylistSizeCount > 0) {
            item(key = "size") { Notice(texts.beyondPlaylistSize(state.beyondPlaylistSizeCount, MAX_PLAYLIST_SONGS)) }
        }
        item(key = "filter") {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple(RowFilter.ALL, texts.all, state.rows.size),
                    Triple(RowFilter.SURE, texts.sure, state.counts.sure),
                    Triple(RowFilter.UNSURE, texts.unsure, state.counts.unsure),
                    Triple(RowFilter.NOT_FOUND, texts.notFound, state.counts.notFound),
                ).forEach { (option, label, count) ->
                    FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text("$label · $count") })
                }
            }
        }
        if (rows.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = texts.nothingInFilter,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
        items(rows, key = { it.id }, contentType = { "song" }) { row ->
            ImportRowCard(row, isLocked = state.isLocked, onClick = { onRowClick(row) })
        }
    }
}

@Composable
private fun NameField(state: PlaylistImportUiState, onNameChange: (String) -> Unit) {
    var name by remember(state.reviewId) { mutableStateOf(state.name) }
    OutlinedTextField(
        value = name,
        onValueChange = {
            name = it.take(MAX_PLAYLIST_NAME_LENGTH)
            onNameChange(name)
        },
        label = { Text(LocalAppStrings.current.playlistActionTexts.playlistNameRequired) },
        singleLine = true,
        isError = name.isBlank(),
        enabled = !state.isLocked,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ImportRowCard(row: ImportRow, isLocked: Boolean, onClick: () -> Unit) {
    val texts = LocalAppStrings.current.playlistTransferTexts
    val colors = MaterialTheme.colorScheme
    val isPlain = row.isIncluded && row.quality == MatchQuality.SURE
    Surface(
        onClick = onClick,
        enabled = !isLocked,
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.heightIn(min = 68.dp).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val track = row.track
            if (track != null) {
                ArtworkImage(track.imageUrl, contentDescription = null, modifier = Modifier.size(48.dp), shape = RoundedCornerShape(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track?.name ?: row.request.text,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (track != null && track.artists.isNotEmpty()) {
                    Text(
                        text = track.artistLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (track != null && row.quality == MatchQuality.UNSURE) {
                    Text(
                        text = texts.originalLine.fill("text" to row.request.text),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val (icon, label, tint) = row.mark(texts)
            if (isPlain) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 96.dp)) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                    Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun ImportRow.mark(texts: PlaylistTransferStrings): Triple<ImageVector, String, Color> {
    val colors = MaterialTheme.colorScheme
    return when {
        isLeftOut -> Triple(Icons.Filled.RemoveCircleOutline, texts.leftOut, colors.onSurfaceVariant)
        isDuplicate -> Triple(Icons.Filled.ContentCopy, texts.duplicate, colors.onSurfaceVariant)
        quality == MatchQuality.SURE -> Triple(Icons.Filled.CheckCircle, texts.sure, colors.primary)
        quality == MatchQuality.UNSURE -> Triple(Icons.AutoMirrored.Filled.HelpOutline, texts.unsure, colors.tertiary)
        quality == MatchQuality.NONE -> Triple(Icons.Filled.SearchOff, texts.notFound, colors.error)
        else -> Triple(Icons.Filled.Schedule, texts.notSearchedYet, colors.onSurfaceVariant)
    }
}

/** Steht fest am unteren Rand, damit Fortschritt und nächster Schritt auch in langen Listen sichtbar bleiben. */
@Composable
private fun ReviewPanel(
    state: PlaylistImportUiState,
    onPause: () -> Unit,
    onSearch: () -> Unit,
    onCreate: () -> Unit,
    onReAuthenticate: () -> Unit,
    onHeightChange: (Dp) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistTransferTexts
    val density = LocalDensity.current
    val unfinished = state.unfinished
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth().onSizeChanged { onHeightChange(with(density) { it.height.toDp() }) },
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val searchable = state.rows.count { it.request.uri == null && !it.isLeftOut }
            if (state.isSearching) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                        Text(texts.searching, style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(
                            text = texts.progress.fill("done" to searchable - state.counts.waiting, "total" to searchable),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    TextButton(onClick = onPause) {
                        Icon(Icons.Filled.Pause, contentDescription = null)
                        Text(texts.stop, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                LinearWavyProgressIndicator(
                    progress = { if (searchable == 0) 0f else 1f - state.counts.waiting / searchable.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (state.counts.waiting > 0 && unfinished == null) {
                val open = texts.openSongs(state.counts.waiting)
                Notice(
                    text = listOf(state.searchError ?: "${texts.searchStopped}.", open).joinToString(" "),
                    isProblem = state.searchError != null,
                    icon = if (state.searchError == null) Icons.Filled.Pause else null,
                )
                WideButton(texts.continueSearch, Icons.Filled.Search, onSearch, enabled = !state.isLocked)
            }
            state.createError?.let { Notice(it, isProblem = true) }
            if (state.isPermissionError) WideButton(strings.playlistTexts.reconnectPermission, null, onReAuthenticate)
            if (unfinished != null) {
                Text(
                    text = texts.partlyFilled.fill(
                        "name" to unfinished.playlist.name,
                        "done" to unfinished.addedCount,
                        "total" to unfinished.totalCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
            if (!state.isSearching) {
                WideButton(
                    text = if (unfinished != null) texts.continueFilling else texts.create(state.playlistSongCount),
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    onClick = onCreate,
                    isMainAction = true,
                    enabled = state.progress == null && (unfinished != null || state.playlistSongCount > 0 && state.name.isNotBlank()),
                )
            }
        }
    }
}

private val MAX_CONTENT_WIDTH = 720.dp
private val GESTURE_BAR_HEIGHT = 24.dp
private const val MAX_SHOWN_LINES = 20
