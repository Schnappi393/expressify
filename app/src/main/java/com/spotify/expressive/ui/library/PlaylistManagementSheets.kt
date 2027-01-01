@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.ui.components.FittingLabel
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorText
import com.spotify.expressive.data.repository.DuplicateTrackOccurrence
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.ui.components.AlreadyInPlaylist
import com.spotify.expressive.ui.components.AlreadyInPlaylistDialog
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.support
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * Zeigt alle gefundenen Duplikate einer Playlist (das jeweils erste Vorkommen bleibt erhalten)
 * und erlaubt das Entfernen aller Duplikate mit einem Tipp.
 */
@Composable
fun PlaylistDuplicatesSheet(
    duplicates: List<DuplicateTrackOccurrence>,
    isBusy: Boolean,
    onRemoveAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val actionTexts = strings.playlistActionTexts
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberExpandedModalSheetState()

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = { if (!isBusy) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (duplicates.isEmpty()) actionTexts.noDuplicates else actionTexts.duplicatesFound(duplicates.size),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (duplicates.isEmpty()) {
                            actionTexts.everySongOnce
                        } else {
                            actionTexts.firstOccurrenceKept
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (duplicates.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(duplicates, key = { "dup_${it.index}_${it.track.id}" }) { occ ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ArtworkImage(
                                    imageUrl = occ.track.imageUrl,
                                    contentDescription = occ.track.name,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(44.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = occ.track.name,
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = actionTexts.duplicatePosition.fill(
                                            "artist" to occ.track.artistLine,
                                            "position" to occ.index + 1,
                                            "original" to occ.firstOccurrenceIndex + 1,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = if (occ.reason.name == "EXACT_URI") actionTexts.reasonExact else actionTexts.reasonTitle,
                                        style = MaterialTheme.typography.labelSmallEmphasized,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onRemoveAll()
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    if (isBusy) {
                        ContainedLoadingIndicator(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(actionTexts.removingDuplicates(duplicates.size))
                    } else {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(actionTexts.removeAllDuplicates(duplicates.size))
                    }
                }
            } else {
                FilledTonalButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(strings.support.close)
                }
            }
        }
    }
}

/**
 * Sheet zum Zusammenführen der aktuellen Playlist mit einer anderen Playlist aus der Bibliothek
 * (entweder anhängen in die aktuelle Playlist oder als neue kombinierte Playlist erstellen).
 */
@Composable
fun MergePlaylistSheet(
    currentPlaylistId: String,
    currentPlaylistName: String,
    canModifyCurrent: Boolean,
    libraryRepository: LibraryRepository,
    isBusy: Boolean,
    onMerge: (otherPlaylist: Playlist, createNewMerged: Boolean, newName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val actionTexts = strings.playlistActionTexts
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberExpandedModalSheetState()
    var isLoading by remember { mutableStateOf(true) }
    var availablePlaylists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var selectedPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var createNewMerged by remember(canModifyCurrent) { mutableStateOf(!canModifyCurrent) }
    var newMergedName by remember { mutableStateOf("") }

    LaunchedEffect(currentPlaylistId) {
        isLoading = true
        libraryRepository.playlists(offset = 0, limit = 50)
            .onSuccess { page ->
                availablePlaylists = page.items.filterNot { it.id == currentPlaylistId }
            }
        isLoading = false
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = { if (!isBusy) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                            imageVector = Icons.Filled.MergeType,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = actionTexts.mergeTitle,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                    Text(
                        text = actionTexts.mergeSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (canModifyCurrent) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !createNewMerged,
                        onClick = { createNewMerged = false },
                        label = { Text(actionTexts.mergeIntoThis) },
                        leadingIcon = if (!createNewMerged) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                    )
                    FilterChip(
                        selected = createNewMerged,
                        onClick = { createNewMerged = true },
                        label = { Text(actionTexts.newPlaylist) },
                        leadingIcon = if (createNewMerged) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                    )
                }
            }

            if (createNewMerged) {
                val placeholderName = selectedPlaylist?.let { "$currentPlaylistName + ${it.name}" }
                    ?: actionTexts.mixName.fill("name" to currentPlaylistName)
                OutlinedTextField(
                    value = newMergedName,
                    onValueChange = { if (it.length <= 100) newMergedName = it },
                    label = { Text(actionTexts.newPlaylistName) },
                    placeholder = { Text(placeholderName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ContainedLoadingIndicator()
                }
            } else if (availablePlaylists.isEmpty()) {
                Text(
                    text = actionTexts.noOtherPlaylists,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 18.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(availablePlaylists, key = { it.id }) { playlist ->
                        val isSelected = selectedPlaylist?.id == playlist.id
                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                selectedPlaylist = playlist
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(
                                    imageUrl = playlist.imageUrl,
                                    contentDescription = playlist.name,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(42.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.bodyLargeEmphasized,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = strings.playlistTexts.songCount(playlist.trackCount),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = actionTexts.selected,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val chosen = selectedPlaylist ?: return@Button
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onMerge(chosen, createNewMerged, newMergedName.trim())
                },
                enabled = selectedPlaylist != null && !isBusy,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                if (isBusy) {
                    ContainedLoadingIndicator(modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(actionTexts.merging)
                } else {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (createNewMerged) actionTexts.createNewPlaylist else actionTexts.addSongs)
                }
            }
        }
    }
}

/**
 * Sheet zum Hinzufügen mehrerer ausgewählter Songs (Multi-Select) in eine beschreibbare Playlist.
 */
@Composable
fun BatchAddTracksToPlaylistSheet(
    tracks: List<Track>,
    libraryRepository: LibraryRepository,
    onAdded: (playlistName: String, count: Int) -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
    playlistIndex: PlaylistIndexRepository? = null,
) {
    val strings = LocalAppStrings.current
    val actionTexts = strings.playlistActionTexts
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberExpandedModalSheetState()
    var isLoading by remember { mutableStateOf(true) }
    var isSubmitting by remember { mutableStateOf(false) }
    var writablePlaylists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var alreadyIn by remember { mutableStateOf<AlreadyInPlaylist?>(null) }
    // Weggewischt, während noch geprüft oder hinzugefügt wird: Das läuft zu Ende, danach muss das Sheet ganz weg
    var isSwipedAway by remember { mutableStateOf(false) }

    suspend fun addTo(playlist: Playlist, chosenTracks: List<Track>) {
        libraryRepository.addTracksToPlaylistBatch(playlist.id, chosenTracks)
            .onSuccess {
                isSubmitting = false
                onAdded(playlist.name, chosenTracks.size)
                onDismiss()
            }
            .onFailure { err ->
                isSubmitting = false
                onError(currentAppStrings.errorText(err, actionTexts.songsNotAdded))
                if (isSwipedAway) onDismiss()
            }
    }

    LaunchedEffect(Unit) {
        isLoading = true
        val userDeferred = async { libraryRepository.currentUser().getOrNull() }
        val playlistsDeferred = async { libraryRepository.playlists(offset = 0, limit = 50) }
        val user = userDeferred.await()
        val page = playlistsDeferred.await().getOrNull()
        writablePlaylists = page?.items.orEmpty().filter { it.isEditableBy(user?.id, user?.displayName) }
        isLoading = false
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = { if (isSubmitting) isSwipedAway = true else onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = actionTexts.addSongsTo(tracks.size),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ContainedLoadingIndicator()
                }
            } else if (writablePlaylists.isEmpty()) {
                Text(
                    text = actionTexts.noEditablePlaylists,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 18.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(writablePlaylists, key = { it.id }) { playlist ->
                        Surface(
                            onClick = {
                                if (isSubmitting) return@Surface
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                isSubmitting = true
                                val checkedTracks = tracks
                                scope.launch {
                                    // Lässt sich der Inhalt nicht prüfen, wird ohne Rückfrage hinzugefügt
                                    val existing = playlistIndex?.findExisting(playlist, checkedTracks)?.getOrNull().orEmpty()
                                    if (existing.isEmpty()) {
                                        addTo(playlist, checkedTracks)
                                    } else {
                                        isSubmitting = false
                                        alreadyIn = AlreadyInPlaylist(playlist, checkedTracks, existing)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(
                                    imageUrl = playlist.imageUrl,
                                    contentDescription = playlist.name,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(42.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.bodyLargeEmphasized,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = strings.playlistTexts.songCount(playlist.trackCount),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (isSubmitting) {
                                    ContainedLoadingIndicator(modifier = Modifier.size(18.dp))
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = actionTexts.add,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    alreadyIn?.let { (playlist, checkedTracks, existing) ->
        AlreadyInPlaylistDialog(
            playlistName = playlist.name,
            tracks = checkedTracks,
            existing = existing,
            onAdd = { chosenTracks ->
                alreadyIn = null
                if (!isSubmitting) {
                    isSubmitting = true
                    scope.launch { addTo(playlist, chosenTracks) }
                }
            },
            onDismiss = {
                alreadyIn = null
                if (isSwipedAway) onDismiss()
            },
        )
    }
}

/** Expressive Kontext-Aktionsleiste im Multi-Select-Modus. */
@Composable
fun MultiSelectActionBar(
    selectedCount: Int,
    allSelected: Boolean,
    canRemove: Boolean,
    onToggleSelectAll: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val actionTexts = strings.playlistActionTexts
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = actionTexts.endSelection,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Text(
                        text = actionTexts.selectedCount(selectedCount),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                TextButton(onClick = onToggleSelectAll) {
                    Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (allSelected) actionTexts.selectNone else actionTexts.selectAll)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onAddToQueue,
                    enabled = selectedCount > 0,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    FittingLabel(strings.queueLabel)
                }
                FilledTonalButton(
                    onClick = onAddToPlaylist,
                    enabled = selectedCount > 0,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    FittingLabel("Playlist")
                }
                if (canRemove) {
                    Button(
                        onClick = onRemove,
                        enabled = selectedCount > 0,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        FittingLabel(strings.delete)
                    }
                }
            }
        }
    }
}

/** Dezenter Banner im Drag-and-Drop-Sortiermodus. */
@Composable
fun ReorderModeBanner(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val actionTexts = strings.playlistActionTexts
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.DragIndicator,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = actionTexts.reorderTitle,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = actionTexts.reorderHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                )
            }
            Button(
                onClick = onDone,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(actionTexts.done)
            }
        }
    }
}
