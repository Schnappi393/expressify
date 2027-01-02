@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.blocklist

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.domain.model.BlockedEntry
import com.spotify.expressive.domain.model.BlockedKind
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ConfirmDialog
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberActionFeedback
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.BlocklistStrings
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.blocklistTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.song.SongSheetHeader

private const val SHORT_BLOCK_DAYS = 30

/** Fragt, was nicht mehr laufen soll; die Dauer ist zugleich die Bestätigung. */
@Composable
internal fun BlockSheet(
    request: BlockRequest,
    onBlock: (artist: PlayerArtistRef?, days: Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.blocklistTexts
    val feedback = rememberActionFeedback()
    // `null` steht für den Song
    var selectedArtistId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedArtist = if (request.track == null) {
        request.artists.firstOrNull()
    } else {
        request.artists.firstOrNull { it.id == selectedArtistId }
    }
    val block = { days: Int? -> feedback(HapticFeedbackType.Confirm) { onBlock(selectedArtist, days) } }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedModalSheetState(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (request.track != null) {
                SongSheetHeader(track = request.track, label = texts.block)
                Column(
                    modifier = Modifier
                        .selectableGroup()
                        .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ChoiceRow(
                        text = texts.thisSong,
                        isSelected = selectedArtist == null,
                        onClick = { feedback(HapticFeedbackType.ContextClick) { selectedArtistId = null } },
                    )
                    request.artists.forEach { artist ->
                        ChoiceRow(
                            text = texts.allBy.fill("name" to artist.name),
                            isSelected = selectedArtist?.id == artist.id,
                            onClick = { feedback(HapticFeedbackType.ContextClick) { selectedArtistId = artist.id } },
                        )
                    }
                    if (request.isLoadingArtists) {
                        LoadingIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                    }
                }
                if (request.hasArtistError) InfoText(texts.artistsNotLoaded)
            } else {
                ArtistHeader(name = selectedArtist?.name.orEmpty(), imageUrl = request.imageUrl, label = texts.block)
            }
            InfoText(texts.blockInfo)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = { block(SHORT_BLOCK_DAYS) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp),
                ) {
                    Text(texts.days30, style = MaterialTheme.typography.titleMediumEmphasized)
                }
                Button(
                    onClick = { block(null) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp),
                ) {
                    Text(texts.forever, style = MaterialTheme.typography.titleMediumEmphasized)
                }
            }
        }
    }
}

@Composable
private fun ArtistHeader(name: String, imageUrl: String?, label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ArtworkImage(imageUrl = imageUrl, contentDescription = null, shape = CircleShape, modifier = Modifier.size(54.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                text = name,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ChoiceRow(text: String, isSelected: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "blockChoice",
    )
    Surface(shape = RoundedCornerShape(18.dp), color = color) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RadioButton(selected = isSelected, onClick = null)
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLargeEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun InfoText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Alles Gesperrte mit Restzeit, einzeln oder ganz aufhebbar. */
@Composable
internal fun BlocklistSheet(
    uiState: BlocklistUiState,
    onUnblock: (BlockedEntry) -> Unit,
    onUnblockAll: () -> Unit,
    onUndo: (BlocklistMessage) -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.blocklistTexts
    val feedback = rememberActionFeedback()
    val entries = uiState.blocklist.entries
    val nowMs = remember(entries) { System.currentTimeMillis() }
    var isAskingForAll by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedModalSheetState(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = texts.title, style = MaterialTheme.typography.titleLargeEmphasized)
            InfoText(texts.info)
            uiState.message?.let { MessageBar(message = it, onUndo = { feedback(HapticFeedbackType.ContextClick) { onUndo(it) } }) }
            if (entries.isEmpty()) {
                EmptyBlocklist(texts)
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(entries, key = { it.key }) { entry ->
                        BlockedEntryRow(
                            entry = entry,
                            nowMs = nowMs,
                            onUnblock = { feedback(HapticFeedbackType.ContextClick) { onUnblock(entry) } },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
            if (entries.size > 1) {
                TextButton(
                    onClick = { feedback(HapticFeedbackType.ContextClick) { isAskingForAll = true } },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text(texts.unblockAll)
                }
            }
        }
    }

    if (isAskingForAll) {
        ConfirmDialog(
            title = texts.unblockAllTitle,
            message = texts.unblockAllMessage,
            confirmLabel = texts.unblockAll,
            onConfirm = onUnblockAll,
            onDismiss = { isAskingForAll = false },
        )
    }
}

@Composable
private fun MessageBar(message: BlocklistMessage, onUndo: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyMediumEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 14.dp),
            )
            if (message.change != null) {
                TextButton(
                    onClick = onUndo,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary),
                ) {
                    Text(LocalAppStrings.current.playerTexts.undo)
                }
            }
        }
    }
}

@Composable
private fun EmptyBlocklist(texts: BlocklistStrings) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = MaterialShapes.Cookie9Sided.toShape(),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(80.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(imageVector = Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(36.dp))
            }
        }
        Text(text = texts.emptyTitle, style = MaterialTheme.typography.titleMediumEmphasized, textAlign = TextAlign.Center)
        Text(
            text = texts.emptyHint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BlockedEntryRow(entry: BlockedEntry, nowMs: Long, onUnblock: () -> Unit, modifier: Modifier = Modifier) {
    val texts = LocalAppStrings.current.blocklistTexts
    val isArtist = entry.kind == BlockedKind.ARTIST
    val description = texts.unblockDescription.fill("name" to entry.name)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArtworkImage(
            imageUrl = entry.imageUrl,
            contentDescription = null,
            shape = if (isArtist) CircleShape else RoundedCornerShape(10.dp),
            modifier = Modifier.size(48.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(
                    if (isArtist) texts.artist else texts.song,
                    entry.artists.joinToString().ifBlank { null },
                    entry.daysLeft(nowMs)?.let(texts::daysLeft) ?: texts.forever,
                ).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(
            onClick = onUnblock,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.semantics { contentDescription = description },
        ) {
            Text(texts.unblock)
        }
    }
}
