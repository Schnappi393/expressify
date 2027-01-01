@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.transfer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.data.transfer.AndroidSongListFiles
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.transfer.ExportFormat
import com.spotify.expressive.domain.transfer.exportFileName
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.playlistTransferTexts

/** Nimmt die Songs einer eigenen Playlist oder die Lieblingssongs als Datei oder Text mit. */
@Composable
fun PlaylistExportSheet(
    source: ExportSource,
    playlistName: String,
    libraryRepository: LibraryRepository,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    PlaylistExportSheet(
        viewModel = viewModel(
            key = "playlist_export_${source.playlistId}",
            factory = PlaylistExportViewModel.factory(source, libraryRepository, AndroidSongListFiles(context)),
        ),
        playlistName = playlistName,
        onDismiss = onDismiss,
    )
}

@Composable
fun PlaylistExportSheet(viewModel: PlaylistExportViewModel, playlistName: String, onDismiss: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val texts = strings.playlistTransferTexts
    val haptics = LocalHapticFeedback.current
    val isHapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    var format by rememberSaveable { mutableStateOf(ExportFormat.CSV) }
    var isPickerOpen by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) { viewModel.onOpened() }

    // Eine Auswahl je Format: Nach der Rückkehr steht so fest, was hineingehört, auch wenn Android die App beendet hatte
    val targets = ExportFormat.entries.associateWith { target ->
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(target.mimeType)) { uri ->
            isPickerOpen = false
            if (uri != null) viewModel.onTargetChosen(uri.toString(), target)
        }
    }

    fun withFeedback(action: () -> Unit) {
        if (isHapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        action()
    }

    fun chooseTarget() {
        // Schnelles Doppeltippen soll keine zweite Dateiauswahl öffnen
        if (isPickerOpen) return
        isPickerOpen = true
        viewModel.onPickerOpened()
        runCatching { targets.getValue(format).launch(exportFileName(playlistName, format)) }.onFailure {
            isPickerOpen = false
            viewModel.onPickerMissing()
        }
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = {
            viewModel.onClosed()
            onDismiss()
        },
        sheetState = rememberExpandedModalSheetState(),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val contents = state.contents
            ExportHead(
                title = texts.exportTitle,
                subtitle = when {
                    contents != null -> "$playlistName · ${strings.playlistTexts.songCount(contents.tracks.size)}"
                    state.isLoading -> texts.loadingSongs
                    else -> playlistName
                },
                isLoading = state.isLoading || state.isWorking,
            )

            Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormatChoice(texts.formatCsv, texts.formatCsvHint, format == ExportFormat.CSV) { format = ExportFormat.CSV }
                FormatChoice(texts.formatText, texts.formatTextHint, format == ExportFormat.TEXT) { format = ExportFormat.TEXT }
            }

            if (contents != null && contents.tracks.isEmpty()) {
                Notice(texts.nothingToExport)
            } else if (contents != null && contents.missingCount > 0) {
                Notice(texts.missing(contents.missingCount))
            }

            state.loadError?.let { error ->
                Notice(error, isProblem = true)
                WideButton(strings.retry, Icons.Filled.Refresh, viewModel::onRetry)
            }

            WideButton(
                text = texts.saveFile,
                icon = Icons.Filled.Save,
                onClick = { withFeedback(::chooseTarget) },
                isMainAction = true,
                enabled = state.canExport,
            )
            WideButton(
                text = texts.shareTitle,
                icon = Icons.Filled.Share,
                onClick = { withFeedback { viewModel.onShare(playlistName, format) } },
                enabled = state.canExport,
            )
            if (format == ExportFormat.TEXT) {
                WideButton(
                    text = texts.copyText,
                    icon = Icons.Filled.ContentCopy,
                    onClick = { withFeedback { viewModel.onCopy(playlistName) } },
                    enabled = state.canExport,
                )
            }
            state.message?.let { message ->
                Notice(message, isProblem = state.isProblem, icon = if (state.isProblem) null else Icons.Filled.CheckCircle)
            }
        }
    }
}

@Composable
private fun ExportHead(title: String, subtitle: String, isLoading: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(bottom = 6.dp),
    ) {
        Surface(
            shape = MaterialShapes.Cookie9Sided.toShape(),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isLoading) {
                    LoadingIndicator(color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(34.dp))
                } else {
                    Icon(
                        imageVector = Icons.Filled.Upload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FormatChoice(title: String, hint: String, isSelected: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = isSelected,
        onClick = onSelect,
        shape = RoundedCornerShape(20.dp),
        color = if (isSelected) colors.secondaryContainer else colors.surfaceContainerHigh,
        contentColor = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RadioButton(selected = isSelected, onClick = null)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(text = hint, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
