@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.spotify.expressive.data.repository.sanitizePlaylistDescription
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.playlistActionTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import kotlinx.coroutines.delay

/**
 * Material 3 Expressive BottomSheet zum Erstellen einer neuen Playlist direkt in der Bibliothek:
 * - Name (Pflichtfeld, Autofokus)
 * - Optionale mehrzeilige Beschreibung
 * - Sichtbarkeits-Switch ("Öffentliche Playlist", Standard: false / Privat)
 */
@Composable
fun CreatePlaylistBottomSheet(
    isSubmitting: Boolean,
    errorMessage: String?,
    isPermissionError: Boolean,
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String, isPublic: Boolean) -> Unit,
    onReAuthenticate: (() -> Unit)? = null,
) {
    val strings = LocalAppStrings.current
    val actionTexts = strings.playlistActionTexts
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberExpandedModalSheetState()
    val nameFocusRequester = remember { FocusRequester() }

    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var isPublic by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(120L)
        runCatching { nameFocusRequester.requestFocus() }
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = actionTexts.createNewPlaylist,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = actionTexts.createdInAccount,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 100) name = it },
                label = { Text(actionTexts.playlistNameRequired) },
                placeholder = { Text(actionTexts.playlistNameExample) },
                singleLine = true,
                enabled = !isSubmitting,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(nameFocusRequester),
            )

            OutlinedTextField(
                value = description,
                onValueChange = { if (it.length <= 300) description = it },
                label = { Text(actionTexts.descriptionOptional) },
                placeholder = { Text(actionTexts.descriptionHint) },
                minLines = 2,
                maxLines = 4,
                enabled = !isSubmitting,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isSubmitting) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            isPublic = !isPublic
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isPublic) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPublic) Icons.Filled.Public else Icons.Filled.Lock,
                                contentDescription = null,
                                tint = if (isPublic) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = actionTexts.publicPlaylist,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isPublic) {
                                actionTexts.publicHint
                            } else {
                                actionTexts.privateHint
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = isPublic,
                        onCheckedChange = { checked ->
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            isPublic = checked
                        },
                        enabled = !isSubmitting,
                    )
                }
            }

            if (errorMessage != null) {
                PlaylistSheetErrorCard(
                    message = errorMessage,
                    actionLabel = if (isPermissionError && onReAuthenticate != null) {
                        strings.playlistTexts.reconnectPermission
                    } else null,
                    onAction = onReAuthenticate,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSubmitting,
                    modifier = Modifier.weight(0.38f),
                ) {
                    Text(strings.cancel)
                }

                Button(
                    onClick = {
                        val trimmed = name.trim()
                        if (trimmed.isEmpty() || isSubmitting) return@Button
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onCreate(trimmed, description.sanitizePlaylistDescription(), isPublic)
                    },
                    enabled = name.isNotBlank() && !isSubmitting,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .weight(0.62f)
                        .height(52.dp),
                ) {
                    if (isSubmitting) {
                        ContainedLoadingIndicator(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(actionTexts.creating)
                    } else {
                        Text(
                            text = actionTexts.createPlaylist,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Material 3 Expressive BottomSheet zum Bearbeiten eigener Playlists:
 * - Großes zentrales Cover mit "Cover ändern"-Overlay & modernem Android Photo Picker (`PickVisualMedia.ImageOnly`)
 * - Live-Vorschau des gewählten Bildes vor dem Upload
 * - Bearbeitbare Felder für Name & bereinigte Beschreibung (niemals `"null"`)
 * - Direkt-Button zum Aktualisieren der `ugc-image-upload`-Berechtigung bei HTTP 401/403
 */
@Composable
fun EditPlaylistBottomSheet(
    initialName: String,
    initialDescription: String,
    currentCoverUrl: String?,
    currentLocalCoverUri: Uri?,
    isSaving: Boolean,
    savingStatusText: String?,
    errorMessage: String?,
    isCoverPermissionError: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, newCoverUri: Uri?) -> Unit,
    onReAuthenticateForCover: (() -> Unit)? = null,
) {
    val strings = LocalAppStrings.current
    val actionTexts = strings.playlistActionTexts
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberExpandedModalSheetState()

    val sanitizedInitialDesc = remember(initialDescription) { initialDescription.sanitizePlaylistDescription() }
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    var description by rememberSaveable(sanitizedInitialDesc) { mutableStateOf(sanitizedInitialDesc) }
    var selectedCoverUri by remember { mutableStateOf<Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            selectedCoverUri = uri
        }
    }

    val hasChanges = name.trim() != initialName.trim() ||
        description.sanitizePlaylistDescription() != sanitizedInitialDesc ||
        selectedCoverUri != null

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(46.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = actionTexts.editPlaylist,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = actionTexts.editSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Großes zentrales Cover mit "Cover ändern"-Overlay
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val coverShape = RoundedCornerShape(26.dp)
                Box(
                    modifier = Modifier
                        .size(180.dp)
                        .clip(coverShape)
                        .clickable(enabled = !isSaving) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val previewUri = selectedCoverUri ?: currentLocalCoverUri
                    if (previewUri != null) {
                        AsyncImage(
                            model = previewUri,
                            contentDescription = actionTexts.newCover,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        ArtworkImage(
                            imageUrl = currentCoverUrl,
                            contentDescription = initialName,
                            shape = coverShape,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    // Sanfter Scrim + gut sichtbares "Cover ändern"-Overlay
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.50f to Color.Black.copy(alpha = 0.16f),
                                    1.0f to Color.Black.copy(alpha = 0.72f),
                                ),
                            ),
                    )

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoCamera,
                                contentDescription = actionTexts.changeCover,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = actionTexts.changeCover,
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }

                if (selectedCoverUri != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = actionTexts.newCoverPreview,
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        if (!isSaving) {
                            TextButton(
                                onClick = { selectedCoverUri = null },
                            ) {
                                Text(actionTexts.reset)
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 100) name = it },
                label = { Text(actionTexts.name) },
                placeholder = { Text(actionTexts.playlistNamePlaceholder) },
                singleLine = true,
                enabled = !isSaving,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = description,
                onValueChange = { if (it.length <= 300) description = it },
                label = { Text(actionTexts.description) },
                placeholder = { Text(actionTexts.descriptionPlaceholder) },
                minLines = 2,
                maxLines = 4,
                enabled = !isSaving,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (errorMessage != null) {
                PlaylistSheetErrorCard(
                    message = errorMessage,
                    actionLabel = if (isCoverPermissionError && onReAuthenticateForCover != null) {
                        actionTexts.updateCoverPermission
                    } else null,
                    onAction = onReAuthenticateForCover,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    modifier = Modifier.weight(0.36f),
                ) {
                    Text(strings.cancel)
                }

                Button(
                    onClick = {
                        val trimmed = name.trim()
                        if (trimmed.isEmpty() || isSaving || !hasChanges) return@Button
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onSave(trimmed, description.sanitizePlaylistDescription(), selectedCoverUri)
                    },
                    enabled = name.isNotBlank() && hasChanges && !isSaving,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .weight(0.64f)
                        .height(52.dp),
                ) {
                    if (isSaving) {
                        ContainedLoadingIndicator(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = savingStatusText ?: actionTexts.saving,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = actionTexts.save,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistSheetErrorCard(
    message: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    val haptics = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
            }
            if (actionLabel != null && onAction != null) {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onAction()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = actionLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
