@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.PlayabilityCheck
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.UnplayableSong
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ConfirmDialog
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.formatDuration
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.AppStrings
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistCareTexts
import com.spotify.expressive.ui.i18n.playlistTexts

/** Was nach der Rückfrage passieren soll. */
private sealed interface PendingChange {
    class Remove(val songs: List<UnplayableSong>) : PendingChange
    class Replace(val song: UnplayableSong, val replacement: Track) : PendingChange
}

/** Songs einer Playlist oder der Lieblingssongs, die Spotify nicht mehr abspielt. */
@Composable
internal fun UnplayableSongsSheet(
    uiState: UnplayableSongsUiState,
    isLikedSongs: Boolean,
    onCheckAgain: () -> Unit,
    onToggleReplacements: (UnplayableSong) -> Unit,
    onReplace: (UnplayableSong, Track) -> Unit,
    onRemove: (List<UnplayableSong>) -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.playlistCareTexts
    val haptic = rememberClickHaptic()
    var pendingChange by remember { mutableStateOf<PendingChange?>(null) }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedModalSheetState(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = texts.unplayableSongs, style = MaterialTheme.typography.titleLargeEmphasized)

            CheckStatus(uiState, onCheckAgain)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(uiState.songs, key = { it.track.uri }) { song ->
                    UnplayableSongCard(
                        song = song,
                        search = uiState.replacementSearch?.takeIf { it.songUri == song.track.uri },
                        isEnabled = uiState.canChange,
                        onToggleReplacements = { onToggleReplacements(song) },
                        onReplace = { pendingChange = PendingChange.Replace(song, it) },
                        onRemove = { pendingChange = PendingChange.Remove(listOf(song)) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            if (uiState.songs.size > 1 && uiState.check.isFinished) {
                Button(
                    onClick = {
                        haptic()
                        pendingChange = PendingChange.Remove(uiState.songs)
                    },
                    shapes = ButtonDefaults.shapes(),
                    enabled = uiState.canChange,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(texts.removeAll)
                }
            }
        }
    }

    pendingChange?.let { change ->
        ChangeConfirmation(
            change = change,
            isLikedSongs = isLikedSongs,
            onConfirm = {
                when (change) {
                    is PendingChange.Remove -> onRemove(change.songs)
                    is PendingChange.Replace -> onReplace(change.song, change.replacement)
                }
            },
            onDismiss = { pendingChange = null },
        )
    }
}

@Composable
private fun ChangeConfirmation(
    change: PendingChange,
    isLikedSongs: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistCareTexts
    val title: String
    val message: String
    val action: String
    when (change) {
        is PendingChange.Replace -> {
            val replacement = change.replacement
            title = texts.replaceTitle
            message = (if (isLikedSongs) texts.replaceLikedMessage else texts.replaceMessage)
                .fill("name" to replacement.name, "album" to replacement.albumName.ifBlank { replacement.artistLine })
            action = texts.replace
        }
        is PendingChange.Remove -> {
            val single = change.songs.singleOrNull()
            title = if (single != null) texts.removeTitle else texts.removeAllTitle.fill("count" to change.songs.size)
            message = when {
                single == null -> if (isLikedSongs) texts.removeAllLikedMessage else texts.removeAllMessage
                isLikedSongs -> texts.removeLikedMessage.fill("name" to single.track.title(strings))
                else -> texts.removeMessage.fill("name" to single.track.title(strings))
            }
            action = strings.playlistTexts.remove
        }
    }
    ConfirmDialog(title = title, message = message, confirmLabel = action, onConfirm = onConfirm, onDismiss = onDismiss)
}

/** Fortschritt der Prüfung, danach das Ergebnis in Worten. */
@Composable
private fun ColumnScope.CheckStatus(uiState: UnplayableSongsUiState, onCheckAgain: () -> Unit) {
    val strings = LocalAppStrings.current
    val check = uiState.check
    if (!check.isFinished) {
        val progress by animateFloatAsState(
            targetValue = check.checkedCount.toFloat() / check.totalCount.coerceAtLeast(1),
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "playabilityProgress",
        )
        if (check.totalCount > 0) {
            StatusText(strings.playlistCareTexts.checkProgress.fill("done" to check.checkedCount, "total" to check.totalCount))
            LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        return
    }

    uiState.message?.let { StatusText(it, color = MaterialTheme.colorScheme.onSurface) }
    AnimatedVisibility(visible = uiState.isChanging, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        LoadingIndicator()
    }
    resultLines(check, remaining = uiState.songs.size, strings).forEach { StatusText(it) }
    if (!check.isComplete || check.isWithoutInfo) {
        val haptic = rememberClickHaptic()
        TextButton(
            onClick = {
                haptic()
                onCheckAgain()
            },
            shapes = ButtonDefaults.shapes(),
            enabled = !uiState.isChanging,
        ) {
            Text(strings.retry)
        }
    }
}

private val PlayabilityCheck.isComplete: Boolean get() = error == null && checkedCount >= totalCount

/** Spotify hat zu keinem einzigen Song gesagt, ob es ihn abspielt. */
private val PlayabilityCheck.isWithoutInfo: Boolean get() = songCount > 0 && unknownCount == songCount

/** Das Ergebnis der Prüfung; [remaining] Treffer sind noch nicht entfernt oder ersetzt. */
internal fun resultLines(check: PlayabilityCheck, remaining: Int, strings: AppStrings): List<String> {
    val texts = strings.playlistCareTexts
    return buildList {
        when {
            check.isWithoutInfo -> add(texts.noPlayabilityInfo)
            check.unplayable.isNotEmpty() -> if (remaining > 0) add(texts.unplayable(remaining))
            !check.isComplete -> Unit
            check.songCount == 0 -> add(texts.nothingToCheck)
            check.unknownCount == 0 -> add(texts.allPlayable(check.songCount))
        }
        if (check.unknownCount > 0 && !check.isWithoutInfo) {
            add(texts.unknown(check.unknownCount))
            if (check.unplayable.isEmpty() && check.isComplete) add(texts.othersPlayable)
        }
        if (check.emptyCount > 0) add(texts.emptyEntries(check.emptyCount))
        if (!check.isComplete) {
            if (check.totalCount > 0) add(texts.checkedPartly.fill("done" to check.checkedCount, "total" to check.totalCount))
            check.error?.let { add(strings.errorText(it, texts.checkFailed)) }
        }
    }
}

@Composable
private fun StatusText(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = color)
}

@Composable
private fun UnplayableSongCard(
    song: UnplayableSong,
    search: ReplacementSearch?,
    isEnabled: Boolean,
    onToggleReplacements: () -> Unit,
    onReplace: (Track) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistCareTexts
    val haptic = rememberClickHaptic()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SongLine(track = song.track, detail = song.track.artistLine) {
                Text(
                    text = texts.reason(song.reason),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Zu Podcast-Folgen und ohne Titel lässt sich keine andere Fassung finden
                if (song.track.uri.startsWith("spotify:track:") && song.track.name.isNotBlank()) {
                    FilledTonalButton(
                        onClick = {
                            haptic()
                            onToggleReplacements()
                        },
                        shapes = ButtonDefaults.shapes(),
                        enabled = isEnabled,
                    ) {
                        Text(texts.findReplacement)
                    }
                }
                TextButton(
                    onClick = {
                        haptic()
                        onRemove()
                    },
                    shapes = ButtonDefaults.shapes(),
                    enabled = isEnabled,
                ) {
                    Text(strings.playlistTexts.remove)
                }
            }
            if (search != null) Replacements(search, isEnabled, onReplace)
        }
    }
}

@Composable
private fun Replacements(search: ReplacementSearch, isEnabled: Boolean, onReplace: (Track) -> Unit) {
    val texts = LocalAppStrings.current.playlistCareTexts
    val haptic = rememberClickHaptic()
    if (search.isSearching) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingIndicator() }
    }
    search.message?.let { StatusText(it) }
    search.suggestions.forEach { track ->
        SongLine(
            track = track,
            detail = listOfNotNull(track.albumName.ifBlank { null }, track.releaseYear, formatDuration(track.durationMs))
                .joinToString(" • "),
            trailing = {
                TextButton(
                    onClick = {
                        haptic()
                        onReplace(track)
                    },
                    shapes = ButtonDefaults.shapes(),
                    enabled = isEnabled,
                ) {
                    Text(texts.replace)
                }
            },
        )
    }
}

/** Aus dem Katalog gelöschte Songs haben keinen Titel mehr. */
private fun Track.title(strings: AppStrings): String = name.ifBlank { strings.playerTexts.unknownTitle }

@Composable
private fun SongLine(
    track: Track,
    detail: String,
    trailing: @Composable () -> Unit = {},
    note: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArtworkImage(
            imageUrl = track.imageUrl,
            contentDescription = null,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.size(44.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title(LocalAppStrings.current),
                style = MaterialTheme.typography.bodyLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            note()
        }
        trailing()
    }
}

@Composable
private fun rememberClickHaptic(): () -> Unit {
    val haptics = LocalHapticFeedback.current
    val isEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    return remember(haptics, isEnabled) {
        { if (isEnabled) haptics.performHapticFeedback(HapticFeedbackType.ContextClick) }
    }
}
