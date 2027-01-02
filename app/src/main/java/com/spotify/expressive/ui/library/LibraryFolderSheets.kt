@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.LibraryFolder
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.homeScreenTexts
import com.spotify.expressive.ui.i18n.playlistTexts

@Composable
fun CreateOrRenameFolderDialog(
    title: String,
    initialName: String = "",
    confirmLabel: String = LocalAppStrings.current.playlistTexts.save,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistTexts
    var folderName by remember { mutableStateOf(initialName) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = Icons.Filled.CreateNewFolder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
        },
        text = {
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                label = { Text(texts.folderName) },
                placeholder = { Text(texts.folderNamePlaceholder) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = folderName.trim()
                    if (clean.isNotEmpty()) {
                        onConfirm(clean)
                    }
                },
                enabled = folderName.isNotBlank(),
                shape = RoundedCornerShape(50),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        },
    )
}

@Composable
fun LibraryPlaylistActionSheet(
    playlist: Playlist,
    isPinned: Boolean,
    currentFolder: LibraryFolder?,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onMoveToFolder: () -> Unit,
    onAddToHomeScreen: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistTexts
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberExpandedModalSheetState()

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    imageUrl = playlist.imageUrl,
                    contentDescription = playlist.name,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(56.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(texts.songCount(playlist.trackCount))
                            currentFolder?.let { append(" • ${texts.inFolder.fill("name" to it.name)}") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            ActionOptionRow(
                icon = Icons.Rounded.PlayArrow,
                title = texts.playPlaylist,
                subtitle = texts.startsPlayback,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onDismiss()
                    onPlay()
                },
            )
            ActionOptionRow(
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                title = texts.openPlaylist,
                subtitle = texts.openPlaylistSubtitle,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onDismiss()
                    onOpen()
                },
            )
            ActionOptionRow(
                icon = Icons.Rounded.PushPin,
                title = if (isPinned) texts.unpin else texts.pinToTop,
                subtitle = if (isPinned) texts.unpinSubtitle else texts.pinSubtitle,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onDismiss()
                    onTogglePin()
                },
            )
            ActionOptionRow(
                icon = Icons.Rounded.Folder,
                title = if (currentFolder != null) texts.changeFolder.fill("name" to currentFolder.name) else texts.moveToFolder,
                subtitle = texts.moveToFolderSubtitle,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onDismiss()
                    onMoveToFolder()
                },
            )
            if (onAddToHomeScreen != null) {
                ActionOptionRow(
                    icon = Icons.AutoMirrored.Rounded.AddToHomeScreen,
                    title = strings.homeScreenTexts.addToHomeScreen,
                    subtitle = strings.homeScreenTexts.addToHomeScreenSubtitle,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onDismiss()
                        onAddToHomeScreen()
                    },
                )
            }
        }
    }
}

@Composable
fun AssignPlaylistToFolderSheet(
    playlist: Playlist,
    folders: List<LibraryFolder>,
    currentFolderId: String?,
    onSelectFolder: (String?) -> Unit,
    onCreateNewFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistTexts
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberExpandedModalSheetState()

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = texts.folderFor.fill("name" to playlist.name),
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            FilledTonalButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onDismiss()
                    onCreateNewFolder()
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(texts.createNewFolder)
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "no_folder") {
                    FolderPickRow(
                        label = texts.noFolder,
                        subtitle = texts.noFolderSubtitle,
                        selected = currentFolderId == null,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onSelectFolder(null)
                            onDismiss()
                        },
                    )
                }

                items(items = folders, key = { it.id }) { folder ->
                    FolderPickRow(
                        label = folder.name,
                        subtitle = texts.playlistCount(folder.playlistIds.size),
                        selected = folder.id == currentFolderId,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onSelectFolder(folder.id)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun ManageFolderPlaylistsSheet(
    folder: LibraryFolder,
    allPlaylists: List<Playlist>,
    onTogglePlaylist: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = strings.playlistTexts
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberExpandedModalSheetState()
    val memberIds = remember(folder.playlistIds) { folder.playlistIds.toSet() }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = texts.playlistsInFolder.fill("name" to folder.name),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            Text(
                text = texts.playlistsInFolderHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = allPlaylists, key = { it.id }) { playlist ->
                    val checked = playlist.id in memberIds
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (checked) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                onTogglePlaylist(playlist.id)
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ArtworkImage(
                                imageUrl = playlist.imageUrl,
                                contentDescription = playlist.name,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.size(44.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = texts.songCount(playlist.trackCount),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onTogglePlaylist(playlist.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderPickRow(
    label: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (selected) Icons.Filled.FolderOpen else Icons.Filled.Folder,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) {
                Box(modifier = Modifier.padding(start = 8.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
