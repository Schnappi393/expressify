@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.shortcut

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spotify.expressive.system.AndroidPlaylistShortcuts
import com.spotify.expressive.system.PlaylistIcon
import com.spotify.expressive.system.PlaylistShortcutTarget
import com.spotify.expressive.system.PlaylistShortcuts
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.homeScreenTexts
import com.spotify.expressive.ui.library.PlaylistDetailUiState
import com.spotify.expressive.ui.library.PlaylistMenuEntry
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Spotify erlaubt für Playlists höchstens so lange Namen. */
private const val MAX_LABEL_LENGTH = 100

/**
 * Bietet „Zum Startbildschirm hinzufügen“ an und zeigt das Blatt dazu.
 * @param key unterscheidet Stellen, die gleichzeitig zu sehen sein können
 * @return öffnet das Blatt; `null`, wenn der Startbildschirm keine Symbole aus Apps annimmt
 */
@Composable
internal fun rememberPlaylistShortcutOpener(
    key: String,
    onMessage: (String) -> Unit,
    shortcuts: PlaylistShortcuts? = null,
): ((PlaylistShortcutTarget) -> Unit)? {
    val context = LocalContext.current
    val viewModel: PlaylistShortcutViewModel = viewModel(
        key = "playlist_shortcut_$key",
        factory = remember(context, shortcuts) { PlaylistShortcutViewModel.factory(shortcuts ?: AndroidPlaylistShortcuts(context)) },
    )
    val isSupported by remember(viewModel) { viewModel.uiState.map { it.isSupported }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(initialValue = viewModel.uiState.value.isSupported)
    PlaylistShortcutHost(viewModel, onMessage)
    return remember(viewModel, isSupported) { if (isSupported) viewModel::open else null }
}

/** Menüeintrag für die Seite einer Playlist. Die Lieblingssongs haben keine eigene Adresse und deshalb keinen. */
@Composable
internal fun rememberPlaylistShortcutEntry(detailState: PlaylistDetailUiState, onMessage: (String) -> Unit): PlaylistMenuEntry? {
    val open = rememberPlaylistShortcutOpener(key = "page", onMessage = onMessage)
    val text = LocalAppStrings.current.homeScreenTexts.addToHomeScreen
    val playlist = PlaylistShortcutTarget(
        playlistId = detailState.playlistId,
        name = detailState.title,
        coverUrl = detailState.localCoverPreviewUri?.toString() ?: detailState.coverUrl,
    )
    val isOffered = !detailState.isLikedSongs && playlist.playlistId.isNotBlank() && playlist.name.isNotBlank()
    return remember(open, playlist, text, isOffered) {
        if (open != null && isOffered) PlaylistMenuEntry(text, Icons.AutoMirrored.Rounded.AddToHomeScreen) { open(playlist) } else null
    }
}

/** Liest den Zustand für sich, damit das Blatt nicht jedes Mal die ganze Seite darunter neu aufbaut. */
@Composable
private fun PlaylistShortcutHost(viewModel: PlaylistShortcutViewModel, onMessage: (String) -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val texts = LocalAppStrings.current.homeScreenTexts
    uiState.message?.let { message ->
        LaunchedEffect(message) {
            onMessage(
                when (message) {
                    PlaylistShortcutMessage.UPDATED -> texts.iconUpdated
                    PlaylistShortcutMessage.NOT_ACCEPTED -> texts.iconNotAccepted
                },
            )
            viewModel.consumeMessage()
        }
    }
    uiState.playlist?.let { playlist ->
        key(playlist.playlistId) {
            PlaylistShortcutSheet(uiState = uiState, onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss)
        }
    }
}

@Composable
internal fun PlaylistShortcutSheet(
    uiState: PlaylistShortcutUiState,
    onConfirm: (label: String, playsOnTap: Boolean, addsAnother: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.homeScreenTexts
    val haptics = LocalHapticFeedback.current
    var label by rememberSaveable { mutableStateOf(uiState.label) }
    var playsOnTap by rememberSaveable { mutableStateOf(uiState.playsOnTap) }
    val canConfirm = uiState.icon != null && label.isNotBlank()
    val confirm: (Boolean) -> Unit = { addsAnother ->
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        onConfirm(label, playsOnTap, addsAnother)
    }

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
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SheetHeader(title = texts.addToHomeScreen, subtitle = texts.addToHomeScreenSubtitle)
            IconPreview(icon = uiState.icon, label = label, description = texts.iconPreview)
            OutlinedTextField(
                value = label,
                onValueChange = { label = it.take(MAX_LABEL_LENGTH) },
                label = { Text(texts.iconName) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(text = texts.onTap, style = MaterialTheme.typography.titleSmallEmphasized)
            Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TapOption(texts.tapPlays, Icons.Rounded.PlayArrow, isSelected = playsOnTap) { playsOnTap = true }
                TapOption(texts.tapOpens, Icons.AutoMirrored.Rounded.OpenInNew, isSelected = !playsOnTap) { playsOnTap = false }
            }
            if (uiState.isOnHomeScreen) {
                Text(
                    text = texts.alreadyAdded,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = { confirm(false) },
                shapes = ButtonDefaults.shapes(),
                enabled = canConfirm,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Text(if (uiState.isOnHomeScreen) texts.updateIcon else texts.add)
            }
            // Für ein Symbol auf einem anderen Startbildschirm: Ob es dort schon liegt, verrät Android nicht
            if (uiState.isOnHomeScreen) {
                TextButton(
                    onClick = { confirm(true) },
                    shapes = ButtonDefaults.shapes(),
                    enabled = canConfirm,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(texts.addAnother)
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
            shape = MaterialShapes.Cookie9Sided.toShape(),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(46.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.AddToHomeScreen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Symbol und Name, wie sie nachher auf dem Startbildschirm liegen. */
@Composable
private fun IconPreview(icon: PlaylistIcon?, label: String, description: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
            if (icon == null) {
                LoadingIndicator()
            } else {
                Image(
                    bitmap = remember(icon) { icon.preview.asImageBitmap() },
                    contentDescription = description,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 160.dp),
        )
    }
}

@Composable
private fun TapOption(text: String, icon: ImageVector, isSelected: Boolean, onSelect: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val container = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(container)
            .selectable(selected = isSelected, role = Role.RadioButton) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onSelect()
            }
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Text(text = text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        RadioButton(selected = isSelected, onClick = null)
    }
}
