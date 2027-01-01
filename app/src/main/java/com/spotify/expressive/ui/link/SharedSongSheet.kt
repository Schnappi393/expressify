@file:OptIn(ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.link

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.components.songMenuEntries
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.library.PlaylistTrackOptionRow
import com.spotify.expressive.ui.song.SongSheetHeader

/** Ein geteilter Song mit allem, was sich damit tun lässt. */
@Composable
internal fun SharedSongSheet(
    track: Track,
    artists: List<PlayerArtistRef>,
    onPlay: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = strings.featureTexts
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    val closeThen: (HapticFeedbackType, () -> Unit) -> Unit = { feedback, action ->
        if (hapticsEnabled) haptics.performHapticFeedback(feedback)
        onDismiss()
        action()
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SongSheetHeader(track = track, label = texts.sharedSong)
            PlaylistTrackOptionRow(
                icon = Icons.Rounded.PlayArrow,
                title = strings.browseTexts.playAction,
                subtitle = texts.playSongHint,
                onClick = { closeThen(HapticFeedbackType.Confirm, onPlay) },
            )
            PlaylistTrackOptionRow(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                title = strings.addToQueue,
                subtitle = strings.playlistTexts.playNextSubtitle,
                onClick = { closeThen(HapticFeedbackType.Confirm, onAddToQueue) },
            )
            PlaylistTrackOptionRow(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                title = strings.addToPlaylist,
                subtitle = texts.addToPlaylistHint,
                onClick = { closeThen(HapticFeedbackType.ContextClick, onAddToPlaylist) },
            )
            songMenuEntries(track, knownArtists = artists).forEach { entry ->
                PlaylistTrackOptionRow(
                    icon = entry.icon,
                    title = entry.text,
                    subtitle = entry.hint,
                    onClick = { closeThen(HapticFeedbackType.ContextClick, entry.onClick) },
                )
            }
        }
    }
}
