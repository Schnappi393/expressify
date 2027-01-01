package com.spotify.expressive.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.ui.components.OnLeaveForGood
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.collectionTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.support

private const val MAX_NAME_LENGTH = 100

/** Dialog zum Speichern der Warteschlange und die Meldung danach. */
@Composable
internal fun SaveQueueHost(
    uiState: SaveQueueUiState,
    viewModel: SaveQueueViewModel,
    onSaved: (playlist: Playlist, message: String) -> Unit,
) {
    LaunchedEffect(uiState.saved) {
        uiState.saved?.let { saved ->
            viewModel.savedShown()
            onSaved(saved.playlist, currentAppStrings.collectionTexts.queueSaved(saved.playlist.name, saved.tracks.size))
        }
    }
    OnLeaveForGood(viewModel::reset)
    if (uiState.isOpen) {
        SaveQueueDialog(
            uiState = uiState,
            onSave = viewModel::save,
            onRetry = viewModel::retry,
            onStartOver = viewModel::startOver,
            onDismiss = viewModel::dismiss,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SaveQueueDialog(
    uiState: SaveQueueUiState,
    onSave: (String) -> Unit,
    onRetry: () -> Unit,
    onStartOver: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val actionTexts = strings.playlistActionTexts
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    val unfinished = uiState.unfinished
    var name by rememberSaveable(uiState.name, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(uiState.name, TextRange(0, uiState.name.length)))
    }
    val isReady = !uiState.isSaving && (unfinished != null || name.text.isNotBlank())
    val submit = {
        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        if (unfinished != null) onRetry() else onSave(name.text)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = strings.collectionTexts.saveQueue,
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                if (unfinished != null) {
                    Text(strings.collectionTexts.queueUnfinished.fill("playlist" to unfinished.playlist.name))
                } else {
                    QueueNameField(
                        name = name,
                        isEnabled = !uiState.isSaving,
                        onNameChange = { name = it },
                        onDone = { if (isReady) submit() },
                    )
                    QueueSummary(uiState.queue)
                }
                uiState.errorMessage?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = submit, enabled = isReady, shapes = ButtonDefaults.shapes()) {
                if (uiState.isSaving) {
                    LoadingIndicator(color = LocalContentColor.current, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    when {
                        uiState.isSaving -> actionTexts.saving
                        unfinished != null -> strings.retry
                        else -> strings.playlistTexts.save
                    },
                )
            }
        },
        dismissButton = {
            Row {
                if (unfinished != null && !uiState.isSaving) {
                    TextButton(onClick = onStartOver, shapes = ButtonDefaults.shapes()) {
                        Text(actionTexts.newPlaylist)
                    }
                }
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                    // Schließen hält das Speichern nicht auf
                    Text(if (uiState.isSaving || unfinished != null) strings.support.close else strings.cancel)
                }
            }
        },
    )
}

@Composable
private fun QueueNameField(
    name: TextFieldValue,
    isEnabled: Boolean,
    onNameChange: (TextFieldValue) -> Unit,
    onDone: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    OutlinedTextField(
        value = name,
        onValueChange = { if (it.text.length <= MAX_NAME_LENGTH) onNameChange(it) },
        enabled = isEnabled,
        label = { Text(LocalAppStrings.current.playlistActionTexts.playlistName) },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
    )
}

@Composable
private fun QueueSummary(queue: SavableQueue) {
    val strings = LocalAppStrings.current
    val texts = strings.collectionTexts
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = if (queue.totalCount > queue.tracks.size) {
                texts.queueLimited.fill("count" to queue.tracks.size, "total" to queue.totalCount)
            } else {
                strings.playerTexts.songCount(queue.tracks.size)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (queue.startsWithCurrent) {
            Text(
                text = texts.currentSongFirst,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
