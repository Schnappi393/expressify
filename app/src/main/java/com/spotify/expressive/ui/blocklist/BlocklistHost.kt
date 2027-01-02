@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.blocklist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spotify.expressive.data.blocklist.BlockedSongGuard
import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.repository.BlocklistRepository
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.ui.components.ExpressiveDropdownMenu
import com.spotify.expressive.ui.components.ExpressiveMenuItem
import com.spotify.expressive.ui.components.rememberActionFeedback
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.blocklistTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playerTexts

/** Was gerade gesperrt ist, damit Menüs „Nicht mehr spielen“ oder „Wieder spielen“ anbieten können. */
val LocalBlocklist = compositionLocalOf { Blocklist.EMPTY }

@Immutable
class BlocklistActions(
    val onOpenList: () -> Unit,
    val onToggleArtist: (artist: PlayerArtistRef, imageUrl: String?) -> Unit,
)

/** Fehlt, wo es keine Sperrliste gibt; die Knöpfe dazu erscheinen dann nicht. */
val LocalBlocklistActions = staticCompositionLocalOf<BlocklistActions?> { null }

@Composable
internal fun rememberBlocklistViewModel(
    repository: BlocklistRepository?,
    libraryRepository: LibraryRepository,
    guard: BlockedSongGuard?,
): BlocklistViewModel? = repository?.let {
    viewModel<BlocklistViewModel>(factory = BlocklistViewModel.factory(it, libraryRepository, guard))
}

/** Die Blätter der Sperrliste und ihre Meldungen mit „Rückgängig“. */
@Composable
internal fun BlocklistHost(
    viewModel: BlocklistViewModel,
    uiState: BlocklistUiState,
    snackbarHostState: SnackbarHostState,
) {
    uiState.request?.let { request ->
        BlockSheet(request = request, onBlock = viewModel::block, onDismiss = viewModel::dismissRequest)
    }
    if (uiState.isListOpen) {
        // Die Liste verdeckt die Snackbar und zeigt Meldungen deshalb selbst
        BlocklistSheet(
            uiState = uiState,
            onUnblock = { viewModel.unblock(listOf(it)) },
            onUnblockAll = viewModel::unblockAll,
            onUndo = viewModel::undo,
            onDismiss = viewModel::closeList,
        )
        return
    }
    val message = uiState.message ?: return
    LaunchedEffect(message.id) {
        snackbarHostState.currentSnackbarData?.dismiss()
        val canUndo = message.change != null
        val result = snackbarHostState.showSnackbar(
            message = message.text,
            actionLabel = if (canUndo) currentAppStrings.playerTexts.undo else null,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undo(message) else viewModel.messageShown(message)
    }
}

/** Eintrag in den Einstellungen bei der Wiedergabe. */
@Composable
internal fun BlocklistSettingsButton() {
    val actions = LocalBlocklistActions.current ?: return
    val count = LocalBlocklist.current.entries.size
    val feedback = rememberActionFeedback()
    Spacer(Modifier.height(10.dp))
    FilledTonalButton(
        onClick = { feedback(HapticFeedbackType.ContextClick, actions.onOpenList) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
    ) {
        Icon(imageVector = Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(LocalAppStrings.current.blocklistTexts.button(count))
    }
}

/** Drei-Punkte-Menü der Künstlerseite. */
@Composable
internal fun ArtistBlockMenu(artist: PlayerArtistRef, imageUrl: String?) {
    val actions = LocalBlocklistActions.current ?: return
    if (artist.id.isBlank() || artist.name.isBlank()) return
    val texts = LocalAppStrings.current.blocklistTexts
    val isBlocked = LocalBlocklist.current.artistEntry(artist.id) != null
    val feedback = rememberActionFeedback()
    var isOpen by remember { mutableStateOf(false) }
    Box {
        FilledTonalIconButton(
            onClick = { feedback(HapticFeedbackType.ContextClick) { isOpen = true } },
            shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(12.dp)),
        ) {
            Icon(imageVector = Icons.Rounded.MoreVert, contentDescription = texts.artistMenu)
        }
        ExpressiveDropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            ExpressiveMenuItem(
                text = if (isBlocked) texts.playAgain else texts.block,
                icon = if (isBlocked) Icons.Rounded.PlayCircle else Icons.Rounded.Block,
                onClick = {
                    isOpen = false
                    feedback(HapticFeedbackType.ContextClick) { actions.onToggleArtist(artist, imageUrl) }
                },
            )
        }
    }
}
