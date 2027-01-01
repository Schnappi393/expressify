@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.library

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.ui.components.ExpressiveMenuItem
import com.spotify.expressive.ui.components.FittingLabel
import com.spotify.expressive.ui.components.OnLeaveForGood
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.collectionTexts
import com.spotify.expressive.ui.i18n.playerTexts
import com.spotify.expressive.ui.i18n.playlistTexts

/** Zeigt die Meldungen zum Start eines Ordners und verwirft alles Offene beim Abmelden. */
@Composable
internal fun FolderPlaybackHost(
    viewModel: FolderPlaybackViewModel,
    onMessage: (String) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(uiState.message) {
        uiState.message?.let { message ->
            viewModel.messageShown()
            onMessage(message)
        }
    }
    OnLeaveForGood(viewModel::reset)
}

/** „Abspielen“ und „Mischen“ für den geöffneten Ordner. Während des Ladens bricht derselbe Knopf ab. */
@Composable
internal fun FolderPlayButtons(
    folderId: String,
    playback: FolderPlaybackUiState,
    onPlay: (shuffle: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    val strings = LocalAppStrings.current
    SplitButtonLayout(
        modifier = modifier,
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = {
                    if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlay(false)
                },
            ) {
                FolderPlayLabel(
                    text = strings.playerTexts.playVerb,
                    icon = Icons.Rounded.PlayArrow,
                    isLoading = playback.isLoading(folderId, shuffle = false),
                )
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                onClick = {
                    if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlay(true)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                FolderPlayLabel(
                    text = strings.collectionTexts.shuffle,
                    icon = Icons.Rounded.Shuffle,
                    isLoading = playback.isLoading(folderId, shuffle = true),
                )
            }
        },
    )
}

@Composable
private fun FolderPlayLabel(
    text: String,
    icon: ImageVector,
    isLoading: Boolean,
) {
    if (isLoading) {
        LoadingIndicator(
            modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize),
            color = LocalContentColor.current,
        )
    } else {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize),
        )
    }
    Spacer(Modifier.width(8.dp))
    FittingLabel(
        text = if (isLoading) LocalAppStrings.current.cancel else text,
        style = MaterialTheme.typography.labelLargeEmphasized,
    )
}

/** Dieselben Aktionen als Einträge im Menü einer Ordner-Karte. */
@Composable
internal fun FolderPlayMenuItems(
    folderId: String,
    playback: FolderPlaybackUiState,
    onPlay: (shuffle: Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    val strings = LocalAppStrings.current
    listOf(
        Triple(false, strings.playerTexts.playVerb, Icons.Rounded.PlayArrow),
        Triple(true, strings.collectionTexts.shuffle, Icons.Rounded.Shuffle),
    ).forEach { (shuffle, text, icon) ->
        val isLoading = playback.isLoading(folderId, shuffle)
        ExpressiveMenuItem(
            text = if (isLoading) strings.cancel else text,
            icon = if (isLoading) Icons.Rounded.Close else icon,
            highlighted = true,
            onClick = {
                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onPlay(shuffle)
            },
        )
    }
}

/** Symbol des ⋮-Knopfs einer Ordner-Karte; zeigt an, wenn die Songs des Ordners gerade geladen werden. */
@Composable
internal fun FolderOptionsIcon(
    isLoading: Boolean,
    size: Dp,
) {
    val description = LocalAppStrings.current.playlistTexts.folderOptions
    if (isLoading) {
        LoadingIndicator(
            modifier = Modifier
                .size(size)
                .semantics { contentDescription = description },
        )
    } else {
        Icon(
            imageVector = Icons.Rounded.MoreVert,
            contentDescription = description,
            modifier = Modifier.size(size),
        )
    }
}
