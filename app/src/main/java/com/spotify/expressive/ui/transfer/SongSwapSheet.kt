@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.transfer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.transfer.SongRequest
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.formatDuration
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistTransferTexts

/** Tauscht den Song einer Zeile gegen einen anderen Vorschlag oder lässt ihn weg. */
@Composable
internal fun SongSwapSheet(
    row: ImportRow,
    swap: SongSwap,
    onSearch: (String) -> Unit,
    onChoose: (Track) -> Unit,
    onToggleLeftOut: () -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.playlistTransferTexts
    val haptics = LocalHapticFeedback.current
    val isHapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    val focusManager = LocalFocusManager.current
    var words by rememberSaveable(row.id) { mutableStateOf(row.request.searchWords()) }

    fun search() {
        focusManager.clearFocus()
        onSearch(words)
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedModalSheetState(),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (row.track == null) texts.chooseSong else texts.changeSong,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = texts.originalLine.fill("text" to row.request.text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = words,
                    onValueChange = { words = it },
                    label = { Text(texts.searchWords) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalIconButton(
                    onClick = ::search,
                    enabled = words.isNotBlank() && !swap.isSearching,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.padding(top = 8.dp).size(52.dp),
                ) {
                    if (swap.isSearching) {
                        LoadingIndicator(modifier = Modifier.size(30.dp))
                    } else {
                        Icon(imageVector = Icons.Filled.Search, contentDescription = texts.searchAgain)
                    }
                }
            }
            swap.error?.let { Notice(it, isProblem = true) }

            val songs = swap.results ?: row.suggestions
            if (songs.isEmpty() && !swap.isSearching && (swap.results != null || row.quality != null)) Notice(texts.noSuggestions)
            Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                songs.forEach { song ->
                    SuggestionRow(
                        song = song,
                        isSelected = song.uri == row.track?.uri && !row.isLeftOut,
                        onClick = {
                            if (isHapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onChoose(song)
                        },
                    )
                }
            }
            WideButton(
                text = if (row.isLeftOut) texts.takeBack else texts.leaveOut,
                icon = if (row.isLeftOut) Icons.Filled.Add else Icons.Filled.RemoveCircleOutline,
                onClick = onToggleLeftOut,
            )
        }
    }
}

@Composable
private fun SuggestionRow(song: Track, isSelected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = isSelected,
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (isSelected) colors.secondaryContainer else colors.surfaceContainerHigh,
        contentColor = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton },
    ) {
        Row(
            modifier = Modifier.heightIn(min = 64.dp).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(song.imageUrl, contentDescription = null, modifier = Modifier.size(48.dp), shape = RoundedCornerShape(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(song.name, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    text = listOf(song.artistLine, song.albumName).filter(String::isNotBlank).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Live- und gekürzte Fassungen erkennt man oft nur an der Länge
            if (song.durationMs > 0) Text(formatDuration(song.durationMs), style = MaterialTheme.typography.labelMedium)
            if (isSelected) Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(22.dp))
        }
    }
}

private fun SongRequest.searchWords(): String =
    readings.firstOrNull()?.let { "${it.artist} ${it.title}".trim() }?.ifEmpty { null } ?: text
