@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.song

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.LikedSongsCoverArtwork
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistTexts

/** „In welchen Playlists?“: Treffer erscheinen laufend, Schließen beendet die Suche. */
@Composable
internal fun SongPlaylistsSheet(
    uiState: SongPlaylistsUiState,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenLikedSongs: () -> Unit,
    onDismiss: () -> Unit,
) {
    val track = uiState.track ?: return
    val strings = LocalAppStrings.current
    val texts = strings.featureTexts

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
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SongSheetHeader(track = track, label = texts.findInPlaylists)

            SearchStatus(uiState)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (uiState.isLiked == true) {
                    item(key = "liked") {
                        PlaceRow(
                            title = strings.likedSongs,
                            onClick = onOpenLikedSongs,
                            modifier = Modifier.animateItem(),
                            artwork = {
                                LikedSongsCoverArtwork(
                                    shape = RoundedCornerShape(10.dp),
                                    iconSize = 22.dp,
                                    modifier = Modifier.size(44.dp),
                                )
                            },
                        )
                    }
                }
                items(uiState.playlists, key = { it.id }) { playlist ->
                    PlaceRow(
                        title = playlist.name,
                        subtitle = strings.playlistTexts.songCount(playlist.trackCount),
                        onClick = { onOpenPlaylist(playlist) },
                        modifier = Modifier.animateItem(),
                        artwork = {
                            ArtworkImage(
                                imageUrl = playlist.imageUrl,
                                contentDescription = null,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.size(44.dp),
                            )
                        },
                    )
                }
            }
        }
    }
}

/** Fortschritt während der Suche, danach das Ergebnis in Worten. */
@Composable
private fun ColumnScope.SearchStatus(uiState: SongPlaylistsUiState) {
    val texts = LocalAppStrings.current.featureTexts
    if (uiState.isSearching) {
        val isCounting = uiState.totalCount > 0
        val progress by animateFloatAsState(
            targetValue = if (isCounting) uiState.checkedCount.toFloat() / uiState.totalCount else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "playlistSearchProgress",
        )
        StatusText(
            if (isCounting) {
                texts.playlistsSearched.fill("checked" to uiState.checkedCount, "total" to uiState.totalCount)
            } else {
                texts.searchingPlaylists
            },
        )
        if (isCounting) {
            LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        return
    }

    val unchecked = uiState.uncheckedCount.takeIf { it > 0 }?.let(texts::uncheckedPlaylists)
    val gaps = listOfNotNull(unchecked, uiState.errorReason).joinToString(" ")
    if (uiState.playlists.isEmpty() && gaps.isEmpty()) StatusText(texts.inNoPlaylist)
    if (uiState.isLiked == false) StatusText(texts.notInLiked)
    if (gaps.isNotEmpty()) StatusText(gaps)
}

@Composable
private fun StatusText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PlaceRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    artwork: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    Surface(
        onClick = {
            if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 60.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            artwork()
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
