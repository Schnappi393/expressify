@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.TrackListSkeleton
import com.spotify.expressive.ui.components.EpisodeDetailSheet
import com.spotify.expressive.ui.components.ExpressivePlayShuffleSplitButton
import com.spotify.expressive.ui.components.ExpressivePullToRefreshBox
import com.spotify.expressive.ui.components.formatDuration
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.releaseDateText
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme

@Composable
fun SavedEpisodesScreen(
    uiState: SavedEpisodesUiState,
    currentPlayingTrackUri: String?,
    isPlaying: Boolean,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onToggleSaveEpisode: (PodcastEpisode) -> Unit,
    onOpenShow: (PodcastShow) -> Unit,
    onSeekToMs: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val firstCover = uiState.episodes.firstOrNull()?.imageUrl
    var selectedEpisodeForSheet by remember { mutableStateOf<PodcastEpisode?>(null) }

    ExpressiveDynamicTheme(coverUrl = firstCover) {
        val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.50f),
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.background,
                        ),
                    ),
                ),
        ) {
            ExpressivePullToRefreshBox(
                isRefreshing = uiState.isLoading && uiState.episodes.isNotEmpty(),
                onRefresh = onRetry,
                modifier = Modifier.fillMaxSize(),
            ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = statusBarTopPadding + 14.dp,
                    bottom = bottomContentPadding + 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header mit Zurück-Button
                item(key = "header_section") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        FilledTonalIconButton(
                            onClick = onBack,
                            shapes = IconButtonDefaults.shapes(shape = CircleShape),
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = strings.back,
                            )
                        }
                        Spacer(Modifier.height(18.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(68.dp),
                                shadowElevation = 6.dp,
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(
                                        imageVector = Icons.Filled.Bookmark,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondary,
                                        modifier = Modifier.size(34.dp),
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = strings.yourEpisodes,
                                    style = MaterialTheme.typography.headlineMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = texts.savedEpisodeCount(uiState.episodes.size),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (uiState.episodes.isNotEmpty()) {
                            Spacer(Modifier.height(16.dp))
                            ExpressivePlayShuffleSplitButton(
                                onPlayClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onPlayAll(false)
                                },
                                onShuffleClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onPlayAll(true)
                                },
                                playLabel = texts.playAllEpisodes,
                            )
                        }
                    }
                }

                when {
                    uiState.isLoading && uiState.episodes.isEmpty() -> {
                        item(key = "loading_state") {
                            TrackListSkeleton(
                                count = 7,
                                horizontalPadding = 16.dp,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }

                    uiState.errorMessage != null && uiState.episodes.isEmpty() -> {
                        item(key = "error_state") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = uiState.errorMessage,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Spacer(Modifier.height(12.dp))
                                Button(onClick = onRetry) {
                                    Text(strings.retry)
                                }
                            }
                        }
                    }

                    uiState.episodes.isEmpty() -> {
                        item(key = "empty_state") {
                            SavedEpisodesEmptyCard(
                                onBack = onBack,
                                modifier = Modifier.padding(vertical = 24.dp),
                            )
                        }
                    }

                    else -> {
                        itemsIndexed(
                            items = uiState.episodes,
                            key = { index, episode -> if (episode.id.isNotBlank()) "saved_${episode.id}_$index" else "saved_$index" },
                            contentType = { _, _ -> "saved_episode_item" },
                        ) { _, episode ->
                            val isThisPlaying = episode.uri == currentPlayingTrackUri && isPlaying
                            SavedEpisodeCard(
                                episode = episode,
                                isPlaying = isThisPlaying,
                                onPlay = {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onPlayEpisode(episode)
                                },
                                onToggleSave = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                                    onToggleSaveEpisode(episode)
                                },
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    selectedEpisodeForSheet = episode
                                },
                            )
                        }
                    }
                }
            }
            }

            // Episode Detail Sheet
            selectedEpisodeForSheet?.let { ep ->
                EpisodeDetailSheet(
                    episode = ep,
                    isPlaying = isPlaying && ep.uri == currentPlayingTrackUri,
                    isCurrentPlaying = ep.uri == currentPlayingTrackUri,
                    isSaved = true,
                    onPlayEpisode = { episode ->
                        onPlayEpisode(episode)
                        selectedEpisodeForSheet = null
                    },
                    onSeekToMs = onSeekToMs,
                    onToggleSave = { episode ->
                        onToggleSaveEpisode(episode)
                    },
                    onOpenShow = { showId ->
                        selectedEpisodeForSheet = null
                        onOpenShow(
                            PodcastShow(
                                id = showId,
                                name = ep.showName.orEmpty(),
                                publisher = "",
                                description = "",
                                htmlDescription = null,
                                imageUrl = ep.imageUrl,
                                totalEpisodes = 0,
                                uri = "spotify:show:$showId",
                            )
                        )
                    },
                    onDismiss = { selectedEpisodeForSheet = null },
                )
            }
        }
    }
}

@Composable
private fun SavedEpisodeCard(
    episode: PodcastEpisode,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onToggleSave: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    com.spotify.expressive.ui.components.SwipeToQueueBox(
        uri = episode.uri,
        title = episode.name,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
    ) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isPlaying) {
                MaterialTheme.colorScheme.primaryContainer
                    .copy(alpha = 0.28f)
                    .compositeOver(MaterialTheme.colorScheme.surface)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
                    .copy(alpha = 0.75f)
                    .compositeOver(MaterialTheme.colorScheme.surface)
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    imageUrl = episode.imageUrl,
                    contentDescription = episode.name,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(62.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = episode.name,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    episode.showName?.takeIf { it.isNotBlank() }?.let { showName ->
                        Text(
                            text = showName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val subtitleParts = listOfNotNull(
                        formatDuration(episode.durationMs).takeIf { it.isNotBlank() },
                        strings.releaseDateText(episode.releaseDate).takeIf { it.isNotBlank() },
                    )
                    Text(
                        text = subtitleParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (episode.resumePositionMs > 0L && !episode.fullyPlayed) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LinearProgressIndicator(
                        progress = { episode.progress },
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = strings.formatRemaining(formatDuration(episode.remainingMs)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onToggleSave,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bookmark,
                        contentDescription = texts.removeFromYourEpisodes,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                FilledIconButton(
                    onClick = onPlay,
                    shapes = IconButtonDefaults.shapes(shape = CircleShape),
                    modifier = Modifier.size(42.dp),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) texts.pauseAction else texts.playEpisode,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun SavedEpisodesEmptyCard(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Filled.BookmarkBorder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = texts.noSavedEpisodes,
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = texts.noSavedEpisodesHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onBack,
                shape = RoundedCornerShape(50),
            ) {
                Icon(
                    imageVector = Icons.Filled.Podcasts,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(texts.browsePodcasts)
            }
        }
    }
}
