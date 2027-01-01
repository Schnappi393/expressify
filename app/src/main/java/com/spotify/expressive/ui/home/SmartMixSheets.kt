@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.mixes.SmartMix
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ExpressivePlayShuffleSplitButton
import com.spotify.expressive.ui.components.LocalSongMenuHandler
import com.spotify.expressive.ui.components.TrackRowItem
import com.spotify.expressive.ui.components.formatTotalDurationGerman
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts

@Composable
fun SmartMixCarouselCard(
    mix: SmartMix,
    onOpen: () -> Unit,
    onQuickPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val accent = Color(mix.accentColorHex)
    val totalMs = mix.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
    val durationLabel = formatTotalDurationGerman(totalMs)

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .width(196.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            },
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.28f),
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                    ),
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
            ) {
                SmartMixArtworkMosaic(
                    coverUrls = mix.coverUrls,
                    title = texts.smartMixTitle(mix),
                    modifier = Modifier.fillMaxSize(),
                )

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                ) {
                    Text(
                        text = texts.smartMixBadge(mix),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }

                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onQuickPlay()
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = texts.playMix,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = texts.smartMixTitle(mix),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(texts.songCount(mix.tracks.size))
                        if (durationLabel.isNotEmpty()) {
                            append(" • ")
                            append(durationLabel)
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = texts.smartMixSubtitle(mix),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SmartMixArtworkMosaic(
    coverUrls: List<String>,
    title: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    if (coverUrls.size >= 4) {
        Column(
            modifier = modifier.clip(shape),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ArtworkImage(
                    imageUrl = coverUrls[0],
                    contentDescription = title,
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                )
                ArtworkImage(
                    imageUrl = coverUrls[1],
                    contentDescription = title,
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ArtworkImage(
                    imageUrl = coverUrls[2],
                    contentDescription = title,
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                )
                ArtworkImage(
                    imageUrl = coverUrls[3],
                    contentDescription = title,
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                )
            }
        }
    } else {
        ArtworkImage(
            imageUrl = coverUrls.firstOrNull(),
            contentDescription = title,
            shape = shape,
            modifier = modifier,
        )
    }
}

@Composable
fun SmartMixDetailSheet(
    mix: SmartMix,
    currentPlayingTrackUri: String?,
    isSavingPlaylist: Boolean,
    onPlayAll: (shuffle: Boolean) -> Unit,
    onPlayTrack: (Track, Int) -> Unit,
    onSaveAsPlaylist: () -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberExpandedModalSheetState()
    val totalMs = mix.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
    val durationLabel = formatTotalDurationGerman(totalMs)

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = { if (!isSavingPlaylist) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SmartMixArtworkMosaic(
                    coverUrls = mix.coverUrls,
                    title = texts.smartMixTitle(mix),
                    modifier = Modifier.size(86.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = texts.smartMixBadge(mix),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(mix.accentColorHex),
                    )
                    Text(
                        text = texts.smartMixTitle(mix),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOf(texts.songCount(mix.tracks.size), durationLabel).filter { it.isNotEmpty() }.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressivePlayShuffleSplitButton(
                    onPlayClick = { onPlayAll(false) },
                    onShuffleClick = { onPlayAll(true) },
                )

                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onSaveAsPlaylist()
                    },
                    enabled = !isSavingPlaylist,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (isSavingPlaylist) {
                        ContainedLoadingIndicator(modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(texts.savingPlaylist, maxLines = 1)
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(texts.saveAsPlaylist, maxLines = 1)
                    }
                }
            }

            val menuHandler = LocalSongMenuHandler.current
            val currentOnDismiss by rememberUpdatedState(onDismiss)
            CompositionLocalProvider(
                LocalSongMenuHandler provides remember(menuHandler) { menuHandler?.closingFirst { currentOnDismiss() } },
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(mix.tracks, key = { idx, t -> "mix_${mix.id}_${t.id}_$idx" }) { index, track ->
                        TrackRowItem(
                            track = track,
                            isPlayingThisTrack = track.uri == currentPlayingTrackUri,
                            isLiked = null,
                            indexBadge = index + 1,
                            onClick = { onPlayTrack(track, index) },
                            swipeEnabled = false,
                        )
                    }
                }
            }
        }
    }
}
