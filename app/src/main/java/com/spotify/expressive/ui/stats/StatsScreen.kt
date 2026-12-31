package com.spotify.expressive.ui.stats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.history.WeeklyRecapSummary
import com.spotify.expressive.domain.model.FollowedProfile
import com.spotify.expressive.domain.model.RecentPlayEntry
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ErrorBanner
import com.spotify.expressive.ui.components.StatsScreenSkeleton
import com.spotify.expressive.ui.components.ExpressivePullToRefreshBox
import com.spotify.expressive.ui.components.TrackRowItem
import com.spotify.expressive.ui.components.formatDuration
import com.spotify.expressive.ui.components.formatTotalDurationGerman
import com.spotify.expressive.ui.i18n.BrowseStrings
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.fill
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatsScreen(
    uiState: StatsUiState,
    currentPlayingTrackUri: String?,
    onSelectTimeRange: (StatsTimeRange) -> Unit,
    onSelectRankingTab: (StatsRankingTab) -> Unit,
    onRefresh: () -> Unit,
    onPlayTrack: (Track, List<Track>, Int) -> Unit,
    onPlayAllTopTracks: (List<Track>) -> Unit,
    onOpenArtist: (FollowedProfile) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onShareWeeklyRecap: ((WeeklyRecapSummary, String?) -> Unit)? = null,
    bottomContentPadding: PaddingValues = PaddingValues(bottom = 160.dp),
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val hasContent = uiState.topTracks.isNotEmpty() || uiState.topArtists.isNotEmpty()

    ExpressivePullToRefreshBox(
        isRefreshing = uiState.isLoading && hasContent,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 18.dp,
            end = 18.dp,
            top = 12.dp,
            bottom = bottomContentPadding.calculateBottomPadding()
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header ("Wrapped auf Abruf")
        item(key = "stats_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoGraph,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = LocalAppStrings.current.wrappedOnDemand,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = LocalAppStrings.current.yourStats,
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                FilledTonalIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onRefresh()
                    }
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = texts.refresh)
                }
            }
        }

        // Time-Range Filter Pills (4 Wochen | 6 Monate | Gesamt)
        item(key = "stats_time_range_pills") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatsTimeRange.entries.forEach { range ->
                        val selected = uiState.selectedRange == range
                        val bg by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.Transparent
                            },
                            label = "rangePillBg"
                        )
                        val fg by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            label = "rangePillFg"
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = bg,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onSelectTimeRange(range)
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 10.dp)
                            ) {
                                Text(
                                    text = texts.label(range),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = fg
                                )
                            }
                        }
                    }
                }
            }
        }

        if (uiState.isLoading && uiState.topTracks.isEmpty() && uiState.topArtists.isEmpty()) {
            item(key = "stats_loading") {
                StatsScreenSkeleton()
            }
        } else {
            uiState.errorMessage?.takeIf { !hasContent }?.let { message ->
                item(key = "stats_error") {
                    ErrorBanner(message = message, onRetry = onRefresh)
                }
            }

            // Bento Hero Row: #1 Track & #1 Artist
            val topTrack = uiState.topTracks.firstOrNull()
            val topArtist = uiState.topArtists.firstOrNull()
            if (topTrack != null || topArtist != null) {
                item(key = "stats_hero_bento") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (topTrack != null) {
                            HeroStatBentoCard(
                                badge = texts.heroSong,
                                title = topTrack.name,
                                subtitle = topTrack.artistLine,
                                imageUrl = topTrack.imageUrl,
                                accentColor = MaterialTheme.colorScheme.primaryContainer,
                                onClick = { onPlayTrack(topTrack, uiState.topTracks, 0) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (topArtist != null) {
                            HeroStatBentoCard(
                                badge = texts.heroArtist,
                                title = topArtist.name,
                                subtitle = topArtist.genres.take(2).joinToString(" • ")
                                    .ifBlank { topArtist.subtitle },
                                imageUrl = topArtist.imageUrl,
                                accentColor = MaterialTheme.colorScheme.secondaryContainer,
                                onClick = { onOpenArtist(topArtist) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Top Genres Breakdown Card
            if (uiState.topGenres.isNotEmpty()) {
                item(key = "stats_genres_bento") {
                    TopGenresBentoCard(genres = uiState.topGenres)
                }
            }

            // Audio-DNA & Vibe-Score Bento Grid
            if (hasContent) {
                item(key = "stats_audio_dna_bento") {
                    AudioDnaBentoGrid(dna = uiState.audioDna)
                }
            }

            // Lokale Hörzeit, Streak, 7-Tage-Balkendiagramm & teilbarer Wochenrückblick
            item(key = "stats_weekly_recap") {
                WeeklyListeningRecapCard(
                    recap = uiState.weeklyRecap,
                    topTrackCoverUrl = uiState.weeklyRecap.topTrackImageUrl ?: uiState.topTracks.firstOrNull()?.imageUrl,
                    onShareRecap = onShareWeeklyRecap,
                )
            }

            // 7x24 Stunden-Heatmap (Wochentage × Uhrzeiten)
            if (uiState.weeklyRecap.totalTrackedSessions > 0) {
                item(key = "stats_hourly_heatmap") {
                    HourlyListeningHeatmapCard(recap = uiState.weeklyRecap)
                }
            }

            // Chronological Recently Played History with exact clock time
            if (uiState.recentPlays.isNotEmpty()) {
                item(key = "stats_recent_history") {
                    RecentHistoryCarouselCard(
                        entries = uiState.recentPlays.take(15),
                        onPlayTrack = { entry ->
                            onPlayTrack(entry.track, uiState.recentPlays.map { it.track }, 0)
                        }
                    )
                }
            }

            // Switchable Top 50 Tracks & Artists Header + "Als Playlist / Warteschlange abspielen" Button
            item(key = "stats_leaderboard_header") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatsRankingTab.entries.forEach { tab ->
                            val selected = uiState.selectedTab == tab
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                border = if (selected) {
                                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        onSelectRankingTab(tab)
                                    }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                ) {
                                    Text(
                                        text = texts.label(tab),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.selectedTab == StatsRankingTab.TRACKS && uiState.topTracks.isNotEmpty()) {
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                onPlayAllTopTracks(uiState.topTracks)
                            },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = LocalAppStrings.current.playTopLabel(uiState.topTracks.size),
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // Top 50 List
            if (uiState.selectedTab == StatsRankingTab.TRACKS) {
                itemsIndexed(
                    items = uiState.topTracks,
                    key = { idx, track -> "stat_trk_${track.id}_$idx" }
                ) { index, track ->
                    TrackRowItem(
                        track = track,
                        isPlayingThisTrack = track.uri == currentPlayingTrackUri,
                        isLiked = null,
                        indexBadge = index + 1,
                        onClick = { onPlayTrack(track, uiState.topTracks, index) },
                        onAddToPlaylist = onAddToPlaylist
                    )
                }
            } else {
                itemsIndexed(
                    items = uiState.topArtists,
                    key = { idx, artist -> "stat_art_${artist.id}_$idx" }
                ) { index, artist ->
                    TopArtistRankRow(
                        rank = index + 1,
                        artist = artist,
                        onClick = { onOpenArtist(artist) }
                    )
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeroStatBentoCard(
    badge: String,
    title: String,
    subtitle: String,
    imageUrl: String?,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                ArtworkImage(
                    imageUrl = imageUrl,
                    contentDescription = title,
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    modifier = Modifier.size(74.dp)
                )

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = texts.playAction,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TopGenresBentoCard(genres: List<GenreStat>) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = LocalAppStrings.current.topGenres,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary
            )

            genres.forEach { stat ->
                val animatedWidth by animateFloatAsState(
                    targetValue = stat.percentage,
                    label = "genreBar_${stat.genreName}"
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stat.genreName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${(stat.percentage * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedWidth.coerceIn(0.06f, 1f))
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.secondary
                                        )
                                    )
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioDnaBentoGrid(dna: AudioDnaMetrics) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Vibe Score Card
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = LocalAppStrings.current.audioDna,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "${dna.mainstreamIndex}/100 ${LocalAppStrings.current.mainstreamIndexWord}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Text(
                    text = texts.vibeTitle(dna.vibe),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = texts.vibeSubtitle(dna.vibe),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3 Small Bento Tiles: Avg Song Duration | Unique Artists | Top-50 Playtime
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SmallMetricTile(
                value = formatDuration(dna.averageDurationMs),
                label = texts.avgSongLength,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
            SmallMetricTile(
                value = "${dna.uniqueArtistsCount}",
                label = texts.artistsInTop50,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
            SmallMetricTile(
                value = "${dna.totalListeningMinutesTop50} ${strings.minutesShort}",
                label = texts.top50Playtime,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
    }
}

@Composable
private fun SmallMetricTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun WeeklyListeningRecapCard(
    recap: WeeklyRecapSummary,
    topTrackCoverUrl: String?,
    onShareRecap: ((WeeklyRecapSummary, String?) -> Unit)?,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val weekDurationLabel = formatTotalDurationGerman(recap.totalMinutesThisWeek * 60_000L).ifEmpty { "0 ${strings.minutesShort}" }
    val maxDayMinutes = recap.dailyStats.maxOfOrNull { it.minutes }?.coerceAtLeast(1) ?: 1

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = LocalAppStrings.current.weeklyRecap,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = LocalAppStrings.current.thisWeek(weekDurationLabel),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = LocalAppStrings.current.streakLabel(recap.currentStreakDays),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SmallMetricTile(
                    value = "${recap.totalMinutesToday} ${strings.minutesShort}",
                    label = texts.today,
                    modifier = Modifier.weight(1f),
                )
                SmallMetricTile(
                    value = "${recap.totalTracksThisWeek}",
                    label = texts.songs7Days,
                    modifier = Modifier.weight(1f),
                )
                SmallMetricTile(
                    value = texts.dayCount(recap.longestStreakDays),
                    label = texts.recordStreak,
                    modifier = Modifier.weight(1f),
                )
            }

            // 7-Tage Balkendiagramm
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                recap.dailyStats.forEachIndexed { idx, stat ->
                    val frac = (stat.minutes.toFloat() / maxDayMinutes.toFloat()).coerceIn(0f, 1f)
                    val isToday = idx == recap.dailyStats.lastIndex
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (stat.minutes > 0) "${stat.minutes}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.72f)
                                    .height((frac * 64f).coerceAtLeast(if (stat.minutes > 0) 8f else 4f).dp)
                                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                                    .background(
                                        if (isToday) MaterialTheme.colorScheme.primary
                                        else if (stat.minutes > 0) MaterialTheme.colorScheme.secondary
                                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    ),
                            )
                        }
                        Text(
                            text = texts.weekdayShort(LocalDate.ofEpochDay(stat.epochDay).dayOfWeek.value - 1),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isToday) FontWeight.ExtraBold else FontWeight.Medium,
                            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (onShareRecap != null) {
                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onShareRecap(recap, topTrackCoverUrl)
                    },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(texts.shareRecap, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun HourlyListeningHeatmapCard(recap: WeeklyRecapSummary) {
    val texts = LocalAppStrings.current.browseTexts
    val maxCell = recap.hourlyHeatmap.flatten().maxOrNull()?.coerceAtLeast(1) ?: 1
    val primary = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = LocalAppStrings.current.listeningHeatmap,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = primary,
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = LocalAppStrings.current.peakLabel(texts.peakHourLabel(recap.peakHour)),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                recap.hourlyHeatmap.forEachIndexed { dayIdx, hourRow ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = texts.weekdayShort(dayIdx),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(24.dp),
                        )
                        hourRow.forEach { mins ->
                            val intensity = (mins.toFloat() / maxCell.toFloat()).coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        if (mins <= 0) emptyColor
                                        else primary.copy(alpha = (0.24f + intensity * 0.76f).coerceIn(0.24f, 1f)),
                                    ),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 26.dp, top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    listOf("0h", "6h", "12h", "18h", "23h").forEach { lbl ->
                        Text(
                            text = lbl,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentHistoryCarouselCard(
    entries: List<RecentPlayEntry>,
    onPlayTrack: (RecentPlayEntry) -> Unit,
) {
    val texts = LocalAppStrings.current.browseTexts
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = LocalAppStrings.current.listeningHistory,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(entries, key = { idx, item -> "rec_${item.track.id}_$idx" }) { _, entry ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .width(150.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onPlayTrack(entry) }
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ArtworkImage(
                                    imageUrl = entry.track.imageUrl,
                                    contentDescription = entry.track.name,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(48.dp)
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = formatPlayedAtClock(entry.playedAtIso, texts),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Text(
                                text = entry.track.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = entry.track.artistLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TopArtistRankRow(
    rank: Int,
    artist: FollowedProfile,
    onClick: () -> Unit,
) {
    val texts = LocalAppStrings.current.browseTexts
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$rank",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(32.dp)
            )

            ArtworkImage(
                imageUrl = artist.imageUrl,
                contentDescription = artist.name,
                shape = if (rank == 1) MaterialShapes.Cookie9Sided.toShape() else CircleShape,
                modifier = Modifier.size(54.dp)
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val genreLine = artist.genres.take(3).joinToString(" • ").ifBlank { artist.subtitle }
                Text(
                    text = genreLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (artist.popularity != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = texts.popularity.fill("value" to artist.popularity),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

private fun formatPlayedAtClock(isoString: String, texts: BrowseStrings): String {
    if (isoString.isBlank()) return texts.justNow
    return runCatching {
        DateTimeFormatter.ofPattern(texts.clockPattern, texts.locale)
            .withZone(ZoneId.systemDefault())
            .format(Instant.parse(isoString))
    }.getOrDefault(texts.recently)
}
