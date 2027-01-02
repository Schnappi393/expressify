@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
)

package com.spotify.expressive.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import com.spotify.expressive.domain.playback.ShowRule
import com.spotify.expressive.ui.components.ExpressiveDropdownMenu
import com.spotify.expressive.ui.components.ExpressiveMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spotify.expressive.data.remote.openEpisodeVideoInSpotify
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.domain.model.PodcastShow
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.TrackListSkeleton
import com.spotify.expressive.ui.components.EpisodeDetailSheet
import com.spotify.expressive.ui.components.ExpressivePullToRefreshBox
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.hoursAndMinutes
import com.spotify.expressive.ui.i18n.releaseDateText
import com.spotify.expressive.ui.player.ShowRuleSection
import com.spotify.expressive.ui.theme.ExpressiveDynamicTheme
import java.util.Locale

/**
 * Detailansicht einer Podcast-Serie (Show):
 * - Expressiver Header mit dynamischer Farbpalette, Show-Cover, Titel, Publisher und ausklappbarer Beschreibung.
 * - Aktionsleiste: "Neueste Folge abspielen", "Folgen/Abonnieren"-Pill-Button.
 * - Filter-Chips (Neueste, Älteste, Ungespielt).
 * - Paginierte Episodenliste mit Fortschrittsbalken für angefangene Folgen und Play/Save-Buttons.
 */
@Composable
fun PodcastShowScreen(
    uiState: PodcastShowUiState,
    currentPlayingEpisodeUri: String?,
    isPlaying: Boolean,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    onToggleFollow: () -> Unit,
    onToggleSaveEpisode: (PodcastEpisode) -> Unit,
    onSortOptionChange: (PodcastEpisodeSortOption) -> Unit,
    onRetry: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onShowMessage: (String) -> Unit = {},
    showRule: ShowRule? = null,
    onSaveShowRule: ((ShowRule?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val coverUrl = uiState.show?.imageUrl ?: uiState.initialCoverUrl

    var selectedEpisodeForSheet by remember { mutableStateOf<PodcastEpisode?>(null) }

    ExpressiveDynamicTheme(coverUrl = coverUrl) {
        ExpressivePullToRefreshBox(
            isRefreshing = uiState.isLoading && uiState.episodes.isNotEmpty(),
            onRefresh = onRetry,
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.background,
                        ),
                    ),
                ),
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = statusBarTopPadding + 12.dp,
                bottom = bottomContentPadding + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            item(key = "podcast_header", contentType = "header") {
                PodcastHeaderSection(
                    uiState = uiState,
                    onBack = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onBack()
                    },
                    onPlayLatest = {
                        val latest = uiState.episodes.firstOrNull()
                        if (latest != null) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onPlayEpisode(latest)
                        }
                    },
                    onToggleFollow = {
                        haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                        onToggleFollow()
                    },
                    onSortOptionChange = onSortOptionChange,
                )
            }

            if (onSaveShowRule != null && uiState.show != null) {
                item(key = "podcast_rule", contentType = "rule") {
                    ShowRuleSection(
                        rule = showRule,
                        speedForNewRule = 1f,
                        onSave = onSaveShowRule,
                        showsSpeeds = true,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            // Loading / Error States
            when {
                uiState.isLoading && uiState.episodes.isEmpty() -> {
                    item(key = "loading_indicator", contentType = "loading") {
                        TrackListSkeleton(
                            count = 6,
                            horizontalPadding = 16.dp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                uiState.errorMessage != null && uiState.episodes.isEmpty() -> {
                    item(key = "error_message", contentType = "error") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = texts.episodesLoadFailed,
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
                else -> {
                    // Episodenliste
                    itemsIndexed(
                        items = uiState.episodes,
                        key = { index, episode -> if (episode.id.isNotBlank()) "show_ep_${episode.id}_$index" else "show_ep_$index" },
                        contentType = { _, _ -> "episode_item" },
                    ) { _, episode ->
                        val isThisPlaying = episode.uri == currentPlayingEpisodeUri && isPlaying
                        val isSaved = episode.id in uiState.savedEpisodeIds

                        PodcastEpisodeCard(
                            episode = episode,
                            isPlaying = isThisPlaying,
                            isSaved = isSaved,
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
                            onOpenVideoInSpotify = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                openEpisodeVideoInSpotify(
                                    context = context,
                                    episodeUri = episode.uri.ifBlank { "spotify:episode:${episode.id}" },
                                    positionMs = episode.resumePositionMs,
                                    onFallbackMessage = onShowMessage,
                                )
                            },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
        }

        // Episode Detail Sheet
        selectedEpisodeForSheet?.let { episode ->
            val isCurrentActive = episode.uri == currentPlayingEpisodeUri
            val isSaved = episode.id in uiState.savedEpisodeIds

            EpisodeDetailSheet(
                episode = episode,
                isPlaying = isPlaying,
                isCurrentPlaying = isCurrentActive,
                isSaved = isSaved,
                onPlayEpisode = onPlayEpisode,
                onSeekToMs = onSeekToMs,
                onToggleSave = onToggleSaveEpisode,
                onOpenVideoInSpotify = {
                    openEpisodeVideoInSpotify(
                        context = context,
                        episodeUri = episode.uri.ifBlank { "spotify:episode:${episode.id}" },
                        positionMs = episode.resumePositionMs,
                        onFallbackMessage = onShowMessage,
                    )
                },
                onDismiss = { selectedEpisodeForSheet = null },
            )
        }
    }
}

@Composable
private fun PodcastHeaderSection(
    uiState: PodcastShowUiState,
    onBack: () -> Unit,
    onPlayLatest: () -> Unit,
    onToggleFollow: () -> Unit,
    onSortOptionChange: (PodcastEpisodeSortOption) -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    var isDescriptionExpanded by remember { mutableStateOf(false) }

    val show = uiState.show
    val title = show?.name?.ifBlank { null } ?: uiState.initialName.ifBlank { texts.podcast }
    val publisher = show?.publisher.orEmpty()
    val description = show?.description.orEmpty()
    val coverUrl = show?.imageUrl ?: uiState.initialCoverUrl

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        // Back Button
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

        Spacer(Modifier.height(16.dp))

        // Cover & Title Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            ArtworkImage(
                imageUrl = coverUrl,
                contentDescription = title,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.size(136.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = texts.badgePodcast,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (publisher.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = publisher,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Expandable Description
        if (description.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Column(modifier = Modifier.animateContentSize()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (isDescriptionExpanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = MaterialTheme.typography.bodyMedium.lineHeight * 1.25f,
                    modifier = Modifier.clickable {
                        isDescriptionExpanded = !isDescriptionExpanded
                    },
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (isDescriptionExpanded) texts.showLess else texts.showMore,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        isDescriptionExpanded = !isDescriptionExpanded
                    },
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Primary Actions Row: Play Latest + Follow Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = onPlayLatest,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = texts.latestEpisode,
                    fontWeight = FontWeight.Bold,
                )
            }

            FilledTonalButton(
                onClick = onToggleFollow,
                shape = RoundedCornerShape(22.dp),
            ) {
                if (uiState.isFollowed) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(strings.followLabel(true))
                } else {
                    Text(strings.followLabel(false))
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Sort Chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(PodcastEpisodeSortOption.entries.toTypedArray()) { option ->
                val selected = option == uiState.sortOption
                FilterChip(
                    selected = selected,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onSortOptionChange(option)
                    },
                    label = { Text(texts.label(option)) },
                    shape = RoundedCornerShape(12.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
            }
        }
    }
}

@Composable
private fun PodcastEpisodeCard(
    episode: PodcastEpisode,
    isPlaying: Boolean,
    isSaved: Boolean,
    onPlay: () -> Unit,
    onToggleSave: () -> Unit,
    onClick: () -> Unit,
    onOpenVideoInSpotify: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    var showOptionsMenu by remember { mutableStateOf(false) }

    com.spotify.expressive.ui.components.SwipeToQueueBox(
        uri = episode.uri,
        title = episode.name,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
    ) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                .copy(alpha = 0.75f)
                .compositeOver(MaterialTheme.colorScheme.surface),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            // Title & Date
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = episode.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    val date = strings.releaseDateText(episode.releaseDate)
                    val dur = strings.hoursAndMinutes(episode.durationMs)
                    Text(
                        text = listOf(date, dur).filter { it.isNotBlank() }.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Description preview
            val desc = episode.description
            if (!desc.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Progress bar if started
            if (episode.progress > 0.02f && !episode.fullyPlayed) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { episode.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }

            Spacer(Modifier.height(10.dp))

            // Bottom Actions Row: Play, Save, Info
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Play Button
                    Surface(
                        onClick = onPlay,
                        shape = CircleShape,
                        color = if (isPlaying) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) texts.pauseAction else texts.playAction,
                                tint = if (isPlaying) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    // Remaining / Duration label
                    val remainingText = if (episode.resumePositionMs > 10_000L && !episode.fullyPlayed) {
                        strings.formatRemaining(strings.hoursAndMinutes(episode.remainingMs))
                    } else {
                        strings.hoursAndMinutes(episode.durationMs)
                    }
                    Text(
                        text = remainingText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Save Button
                    Surface(
                        onClick = onToggleSave,
                        shape = CircleShape,
                        color = Color.Transparent,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = if (isSaved) texts.saved else texts.save,
                                tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    // Info Button
                    Surface(
                        onClick = onClick,
                        shape = CircleShape,
                        color = Color.Transparent,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = texts.showDetails,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    // 3-Punkte-Menü (inkl. "Video in Spotify öffnen")
                    Box {
                        Surface(
                            onClick = { showOptionsMenu = true },
                            shape = CircleShape,
                            color = Color.Transparent,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = texts.episodeOptions,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        ExpressiveDropdownMenu(
                            expanded = showOptionsMenu,
                            onDismissRequest = { showOptionsMenu = false },
                        ) {
                            ExpressiveMenuItem(
                                text = strings.openVideoInSpotify,
                                icon = Icons.Rounded.Videocam,
                                highlighted = true,
                                onClick = {
                                    showOptionsMenu = false
                                    onOpenVideoInSpotify()
                                },
                            )
                            ExpressiveMenuItem(
                                text = texts.detailsAndChapters,
                                icon = Icons.Rounded.Info,
                                onClick = {
                                    showOptionsMenu = false
                                    onClick()
                                },
                            )
                            ExpressiveMenuItem(
                                text = if (isSaved) texts.removeFromYourEpisodes else texts.addToYourEpisodes,
                                icon = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                highlighted = isSaved,
                                onClick = {
                                    showOptionsMenu = false
                                    onToggleSave()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
    }
}
