@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.errorReason
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import retrofit2.HttpException

/**
 * Expressiver Modal-Bottom-Sheet zum Hinzufügen eines Songs zu einer Spotify-Playlist
 * oder zum Erstellen einer neuen Playlist mit sofortiger Spotify-Synchronisation.
 */
@Composable
fun AddToPlaylistSheet(
    track: Track,
    libraryRepository: LibraryRepository,
    actionScope: CoroutineScope,
    onDismiss: () -> Unit,
    onTrackAdded: (playlistName: String) -> Unit,
    modifier: Modifier = Modifier,
    onReAuthenticate: (() -> Unit)? = null,
    playlistIndex: PlaylistIndexRepository? = null,
    onNotAddedAgain: (playlistName: String) -> Unit = {},
) {
    val strings = LocalAppStrings.current
    val actionTexts = strings.playlistActionTexts
    val haptics = LocalHapticFeedback.current
    val settings = LocalAppSettings.current
    val sheetUiScope = rememberCoroutineScope()
    val sheetState = rememberExpandedModalSheetState()

    var allPlaylists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var currentUserId by remember { mutableStateOf<String?>(null) }
    var currentUserName by remember { mutableStateOf<String?>(null) }
    var showReadOnlyPlaylists by remember { mutableStateOf(false) }

    var isLoadingPlaylists by remember { mutableStateOf(true) }
    var addingToPlaylistId by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isPermissionError by remember { mutableStateOf(false) }

    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var isCreatingPlaylist by remember { mutableStateOf(false) }

    var readOnlyPlaylistToCopy by remember { mutableStateOf<Playlist?>(null) }
    var isCopyingReadOnlyPlaylist by remember { mutableStateOf(false) }

    // Playlists, in denen der Song nach bereits bekanntem Stand schon ist
    var playlistIdsWithTrack by remember { mutableStateOf<Set<String>>(emptySet()) }
    var alreadyIn by remember { mutableStateOf<AlreadyInPlaylist?>(null) }
    var isSheetOpen by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { isSheetOpen = false } }

    // Playlists & Nutzerprofil parallel laden
    LaunchedEffect(Unit) {
        isLoadingPlaylists = true
        val userDeferred = async { libraryRepository.currentUser().getOrNull() }
        val playlistsDeferred = async { libraryRepository.playlists(offset = 0, limit = 50) }

        val user = userDeferred.await()
        currentUserId = user?.id
        currentUserName = user?.displayName

        playlistsDeferred.await()
            .onSuccess { page ->
                allPlaylists = page.items
                isLoadingPlaylists = false
            }
            .onFailure { error ->
                isLoadingPlaylists = false
                errorMessage = actionTexts.playlistsLoadFailed.fill("error" to currentAppStrings.errorReason(error))
            }
    }

    LaunchedEffect(allPlaylists, playlistIndex) {
        playlistIdsWithTrack = playlistIndex?.knownPlaylistsWith(track, allPlaylists).orEmpty()
    }

    suspend fun addTo(playlist: Playlist) {
        libraryRepository.addTrackToPlaylist(
            playlistId = playlist.id,
            trackUri = track.uri,
            track = track,
        ).onSuccess {
            if (settings.hapticFeedbackEnabled) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            }
            onTrackAdded(playlist.name)
            sheetUiScope.launch {
                runCatching { sheetState.hide() }
                onDismiss()
            }
        }.onFailure { err ->
            addingToPlaylistId = null
            if (err is HttpException && (err.code() == 403 || err.code() == 401)) {
                isPermissionError = true
                errorMessage = actionTexts.addDenied.fill("code" to err.code())
            } else {
                errorMessage = actionTexts.addFailed.fill("error" to currentAppStrings.errorReason(err))
            }
        }
    }

    val writablePlaylists = remember(allPlaylists, currentUserId, currentUserName) {
        allPlaylists.filter { it.isEditableBy(currentUserId, currentUserName) }
    }
    val readOnlyPlaylists = remember(allPlaylists, currentUserId, currentUserName) {
        allPlaylists.filterNot { it.isEditableBy(currentUserId, currentUserName) }
    }
    val displayedPlaylists = remember(writablePlaylists, readOnlyPlaylists, showReadOnlyPlaylists) {
        if (showReadOnlyPlaylists) writablePlaylists + readOnlyPlaylists else writablePlaylists
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            // Header: Ausgewählter Song
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    imageUrl = track.imageUrl,
                    contentDescription = track.name,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(54.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.addToPlaylist,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = track.name,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artistLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Button: Neue Playlist erstellen
            Surface(
                onClick = {
                    if (settings.hapticFeedbackEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    }
                    newPlaylistName = ""
                    showCreateDialog = true
                },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = actionTexts.createNewPlaylist,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = actionTexts.createNewPlaylist,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = actionTexts.songGoesIntoNew,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Fehleranzeige (inkl. HTTP 403 Scope-Upgrade Banner)
            if (errorMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (isPermissionError && onReAuthenticate != null) {
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    if (settings.hapticFeedbackEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    }
                                    onDismiss()
                                    onReAuthenticate()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(strings.playlistTexts.reconnectPermission)
                            }
                        }
                    }
                }
            }

            // Filter-Header zwischen eigenen/kollaborativen und schreibgeschützten Fremd-Playlists
            if (!isLoadingPlaylists && allPlaylists.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (showReadOnlyPlaylists) {
                            actionTexts.allPlaylistsCount.fill("count" to displayedPlaylists.size)
                        } else {
                            actionTexts.writablePlaylistsCount.fill("count" to writablePlaylists.size)
                        },
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (readOnlyPlaylists.isNotEmpty()) {
                        FilterChip(
                            selected = showReadOnlyPlaylists,
                            onClick = {
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                }
                                showReadOnlyPlaylists = !showReadOnlyPlaylists
                            },
                            label = {
                                Text(
                                    text = if (showReadOnlyPlaylists) {
                                        actionTexts.ownOnly
                                    } else {
                                        actionTexts.plusOthers.fill("count" to readOnlyPlaylists.size)
                                    },
                                    style = MaterialTheme.typography.labelSmallEmphasized,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (showReadOnlyPlaylists) Icons.Filled.Check else Icons.Filled.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                        )
                    }
                }
            }

            // Playlist-Liste
            if (isLoadingPlaylists) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ContainedLoadingIndicator()
                }
            } else if (displayedPlaylists.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = actionTexts.noWritablePlaylists,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (readOnlyPlaylists.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = { showReadOnlyPlaylists = true },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(actionTexts.showFollowed.fill("count" to readOnlyPlaylists.size))
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(displayedPlaylists, key = { it.id }) { playlist ->
                        val isAdding = addingToPlaylistId == playlist.id
                        val isWritable = playlist.isEditableBy(currentUserId, currentUserName)
                        val isAlreadyInside = isWritable && playlist.id in playlistIdsWithTrack
                        Surface(
                            onClick = {
                                if (addingToPlaylistId != null || isCopyingReadOnlyPlaylist) return@Surface
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                }
                                if (!isWritable) {
                                    readOnlyPlaylistToCopy = playlist
                                    return@Surface
                                }
                                addingToPlaylistId = playlist.id
                                errorMessage = null
                                isPermissionError = false
                                // Ausführung strikt im langlebigen actionScope (nie im schließenden Sheet-Scope)
                                actionScope.launch {
                                    // Lässt sich der Inhalt nicht prüfen, wird ohne Rückfrage hinzugefügt
                                    val existing = playlistIndex?.findExisting(playlist, listOf(track))?.getOrNull().orEmpty()
                                    when {
                                        existing.isEmpty() -> addTo(playlist)
                                        isSheetOpen -> {
                                            addingToPlaylistId = null
                                            playlistIdsWithTrack = playlistIdsWithTrack + playlist.id
                                            alreadyIn = AlreadyInPlaylist(playlist, listOf(track), existing)
                                        }
                                        else -> onNotAddedAgain(playlist.name)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isWritable) {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (isWritable) 1f else 0.85f),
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
                                    modifier = Modifier.size(44.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.bodyLargeEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = buildString {
                                            append(strings.playlistTexts.songCount(playlist.trackCount))
                                            if (isAlreadyInside) append(" • ${strings.featureTexts.alreadyInside}")
                                            if (playlist.collaborative) {
                                                append(" • ${actionTexts.collaborative}")
                                            } else if (!isWritable) {
                                                append(" • ${actionTexts.readOnly}")
                                                if (!playlist.ownerName.isNullOrBlank()) {
                                                    append(" (${playlist.ownerName})")
                                                }
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isWritable) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.tertiary
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                if (isAdding) {
                                    Box(
                                        modifier = Modifier.size(24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ContainedLoadingIndicator(modifier = Modifier.size(20.dp))
                                    }
                                } else if (!isWritable) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = actionTexts.readOnlyForeign,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isAlreadyInside) Icons.Filled.Check else Icons.Filled.Add,
                                        contentDescription = if (isAlreadyInside) null else actionTexts.add,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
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
            onAdd = {
                alreadyIn = null
                if (addingToPlaylistId == null) {
                    addingToPlaylistId = playlist.id
                    actionScope.launch { addTo(playlist) }
                }
            },
            onDismiss = { alreadyIn = null },
        )
    }

    // Dialog: Schreibgeschützte Fremd-Playlist als eigene Playlist kopieren & Song hinzufügen
    readOnlyPlaylistToCopy?.let { sourcePlaylist ->
        AlertDialog(
            onDismissRequest = {
                if (!isCopyingReadOnlyPlaylist) readOnlyPlaylistToCopy = null
            },
            icon = {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            title = {
                Text(
                    text = actionTexts.readOnlyTitle,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Text(
                    text = actionTexts.copyExplanation.fill(
                        "playlist" to sourcePlaylist.name,
                        "owner" to (sourcePlaylist.ownerName ?: actionTexts.anotherUser),
                        "track" to track.name,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isCopyingReadOnlyPlaylist) return@Button
                        isCopyingReadOnlyPlaylist = true
                        errorMessage = null
                        isPermissionError = false
                        actionScope.launch {
                            libraryRepository.copyPlaylistAndAddTrack(
                                sourcePlaylist = sourcePlaylist,
                                trackUri = track.uri,
                                track = track,
                            ).onSuccess { copied ->
                                isCopyingReadOnlyPlaylist = false
                                readOnlyPlaylistToCopy = null
                                if (settings.hapticFeedbackEnabled) {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                }
                                onTrackAdded(copied.name)
                                sheetUiScope.launch {
                                    runCatching { sheetState.hide() }
                                    onDismiss()
                                }
                            }.onFailure { err ->
                                isCopyingReadOnlyPlaylist = false
                                readOnlyPlaylistToCopy = null
                                if (err is HttpException && (err.code() == 403 || err.code() == 401)) {
                                    isPermissionError = true
                                    errorMessage = actionTexts.copyPermissionMissing
                                } else {
                                    errorMessage = actionTexts.copyFailed.fill("error" to currentAppStrings.errorReason(err))
                                }
                            }
                        }
                    },
                    enabled = !isCopyingReadOnlyPlaylist,
                ) {
                    if (isCopyingReadOnlyPlaylist) {
                        ContainedLoadingIndicator(modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(actionTexts.copyAndAdd)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { readOnlyPlaylistToCopy = null },
                    enabled = !isCopyingReadOnlyPlaylist,
                ) {
                    Text(strings.cancel)
                }
            },
            shape = RoundedCornerShape(24.dp),
        )
    }

    // Dialog: Neue Playlist anlegen & Song hinzufügen
    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isCreatingPlaylist) showCreateDialog = false
            },
            title = {
                Text(
                    text = actionTexts.createNewPlaylist,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Column {
                    Text(
                        text = actionTexts.createAndAddExplanation.fill("track" to track.name),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text(actionTexts.playlistName) },
                        placeholder = { Text(actionTexts.favoritesExample) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newPlaylistName.trim()
                        if (name.isBlank() || isCreatingPlaylist) return@Button
                        isCreatingPlaylist = true
                        actionScope.launch {
                            libraryRepository.createPlaylist(name = name)
                                .onSuccess { newPlaylist ->
                                    libraryRepository.addTrackToPlaylist(
                                        playlistId = newPlaylist.id,
                                        trackUri = track.uri,
                                        track = track,
                                    ).onSuccess {
                                        isCreatingPlaylist = false
                                        showCreateDialog = false
                                        if (settings.hapticFeedbackEnabled) {
                                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                        }
                                        onTrackAdded(newPlaylist.name)
                                        sheetUiScope.launch {
                                            runCatching { sheetState.hide() }
                                            onDismiss()
                                        }
                                    }.onFailure { err ->
                                        isCreatingPlaylist = false
                                        showCreateDialog = false
                                        if (err is HttpException && (err.code() == 403 || err.code() == 401)) {
                                            isPermissionError = true
                                            errorMessage = actionTexts.permissionMissing
                                        } else {
                                            errorMessage = actionTexts.createdButNotAdded.fill("error" to currentAppStrings.errorReason(err))
                                        }
                                    }
                                }
                                .onFailure { err ->
                                    isCreatingPlaylist = false
                                    showCreateDialog = false
                                    if (err is HttpException && (err.code() == 403 || err.code() == 401)) {
                                        isPermissionError = true
                                        errorMessage = actionTexts.createPermissionMissing
                                    } else {
                                        errorMessage = actionTexts.createFailedWith.fill("error" to currentAppStrings.errorReason(err))
                                    }
                                }
                        }
                    },
                    enabled = newPlaylistName.isNotBlank() && !isCreatingPlaylist,
                ) {
                    if (isCreatingPlaylist) {
                        ContainedLoadingIndicator(modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(actionTexts.createAndAdd)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCreateDialog = false },
                    enabled = !isCreatingPlaylist,
                ) {
                    Text(strings.cancel)
                }
            },
            shape = RoundedCornerShape(24.dp),
        )
    }
}
