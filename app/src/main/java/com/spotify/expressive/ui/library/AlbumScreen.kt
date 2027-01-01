@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.spotify.expressive.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ExpressivePlayShuffleSplitButton
import com.spotify.expressive.ui.components.ExpressivePullToRefreshBox
import com.spotify.expressive.ui.components.LibraryToggleButton
import com.spotify.expressive.ui.components.SongMenuPage
import com.spotify.expressive.ui.components.TrackListSkeleton
import com.spotify.expressive.ui.components.TrackRowItem
import com.spotify.expressive.ui.components.formatTotalDurationGerman
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playlistTexts
import com.spotify.expressive.ui.i18n.releaseDateText
import com.spotify.expressive.ui.theme.AlbumColors
import com.spotify.expressive.ui.theme.AlbumPaletteExtractor

/**
 * Dedizierte Album-Ansicht im Material 3 Expressive Stil:
 * - Dynamisch aus dem Album-Cover abgeleiteter Edge-to-Edge-Hintergrundverlauf
 * - Direkt anklickbare Künstler-Chips zur Künstler-Ansicht
 * - Play/Shuffle-SplitButton, vollständige Trackliste & Pull-to-Refresh
 */
@Composable
fun AlbumScreen(
    uiState: AlbumDetailUiState,
    currentPlayingTrackUri: String?,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onPlayAll: (shuffle: Boolean) -> Unit,
    onPlayTrackAtIndex: (Track, Int) -> Unit,
    onToggleLike: (Track) -> Unit,
    onOpenArtist: (PlayerArtistRef) -> Unit,
    onAddToPlaylist: ((Track) -> Unit)? = null,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onToggleSaved: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val menuPage = remember(uiState.albumId) { SongMenuPage(albumId = uiState.albumId) }
    val collapseDistancePx = with(density) { 210.dp.toPx() }
    val collapseFraction by remember(collapseDistancePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / collapseDistancePx).coerceIn(0f, 1f)
        }
    }
    // Beim Scrollen nur in Draw-Lambdas gelesen, damit nicht der ganze Screen in jedem Frame neu zusammengesetzt wird
    val topBarTitleAlpha = { ((collapseFraction - 0.48f) / 0.38f).coerceIn(0f, 1f) }
    val isTopBarTitleVisible by remember(collapseDistancePx) { derivedStateOf { topBarTitleAlpha() > 0.05f } }

    val albumPalette by produceState<AlbumColors?>(initialValue = null, key1 = uiState.coverUrl) {
        value = AlbumPaletteExtractor.extract(context, uiState.coverUrl)
    }

    val backgroundColor = MaterialTheme.colorScheme.background
    val fallbackContainer = MaterialTheme.colorScheme.primaryContainer
    val targetTopColor = remember(albumPalette, backgroundColor, fallbackContainer) {
        val accent = albumPalette?.let { lerp(it.darkVibrant, it.vibrant, 0.40f) } ?: fallbackContainer
        lerp(backgroundColor, accent, 0.64f)
    }
    val targetMidColor = remember(albumPalette, backgroundColor, fallbackContainer) {
        val mid = albumPalette?.let { lerp(it.darkMuted, it.dominant, 0.32f) } ?: fallbackContainer
        lerp(backgroundColor, mid, 0.24f)
    }
    val animatedTopColor by animateColorAsState(
        targetValue = targetTopColor,
        animationSpec = tween(550),
        label = "albumTopColor",
    )
    val animatedMidColor by animateColorAsState(
        targetValue = targetMidColor,
        animationSpec = tween(550),
        label = "albumMidColor",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to animatedTopColor,
                        0.28f to animatedMidColor,
                        0.58f to backgroundColor.copy(alpha = 0.96f),
                        1.0f to backgroundColor,
                    ),
                ),
        )

        ExpressivePullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = statusBarTopPadding + 66.dp,
                    bottom = bottomContentPadding + 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "album_header", contentType = "header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .graphicsLayer {
                                    val s = 1f - 0.16f * collapseFraction
                                    scaleX = s
                                    scaleY = s
                                    translationY = collapseFraction * 18.dp.toPx()
                                    alpha = (1f - 0.85f * collapseFraction).coerceIn(0f, 1f)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            ArtworkImage(
                                imageUrl = uiState.coverUrl,
                                contentDescription = uiState.title,
                                shape = RoundedCornerShape(26.dp),
                                modifier = Modifier
                                    .size(220.dp)
                                    .shadow(22.dp, RoundedCornerShape(26.dp)),
                            )
                        }

                        Spacer(Modifier.height(18.dp))

                        val typeBadge = when (uiState.album?.albumType?.lowercase()) {
                            "single" -> texts.badgeSingle
                            "ep" -> texts.badgeEp
                            "compilation" -> texts.badgeCompilation
                            else -> texts.badgeAlbum
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(50),
                        ) {
                            Text(
                                text = typeBadge,
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        Text(
                            text = uiState.title.ifBlank { texts.album },
                            style = MaterialTheme.typography.headlineMediumEmphasized,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        Spacer(Modifier.height(8.dp))

                        // Anklickbare Künstler-Chips
                        if (uiState.artistRefs.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                uiState.artistRefs.forEach { artist ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                onOpenArtist(artist)
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Person,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = artist.name,
                                                style = MaterialTheme.typography.labelLargeEmphasized,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (uiState.artistLine.isNotBlank()) {
                            Text(
                                text = uiState.artistLine,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.height(6.dp))

                        val metaParts = buildList {
                            uiState.album?.releaseYear?.takeIf { it.isNotBlank() }?.let { add(it) }
                            val trackCount = uiState.tracks.size.takeIf { it > 0 } ?: (uiState.album?.totalTracks ?: 0)
                            if (trackCount > 0) {
                                add(texts.songCount(trackCount))
                            }
                            if (uiState.totalDurationMs > 0L) {
                                val formatted = formatTotalDurationGerman(uiState.totalDurationMs)
                                if (formatted.isNotEmpty()) add(formatted)
                            }
                        }
                        if (metaParts.isNotEmpty()) {
                            Text(
                                text = metaParts.joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            ExpressivePlayShuffleSplitButton(
                                onPlayClick = { onPlayAll(false) },
                                onShuffleClick = { onPlayAll(true) },
                                playLabel = if (onToggleSaved != null) strings.playlistTexts.playAction else texts.playAlbum,
                            )

                            if (onToggleSaved != null) {
                                LibraryToggleButton(
                                    isSaved = uiState.isSaved,
                                    label = if (uiState.isSaved) texts.saved else texts.save,
                                    addDescription = strings.featureTexts.saveAlbum,
                                    removeDescription = strings.featureTexts.removeAlbum,
                                    onClick = {
                                        haptics.performHapticFeedback(
                                            if (uiState.isSaved) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
                                        )
                                        onToggleSaved()
                                    },
                                    enabled = uiState.album != null,
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                    }
                }

                when {
                    uiState.isLoading && uiState.tracks.isEmpty() -> {
                        item(key = "album_loading") {
                            TrackListSkeleton(
                                count = 7,
                                horizontalPadding = 16.dp,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }

                    uiState.errorMessage != null && uiState.tracks.isEmpty() -> {
                        item(key = "album_error") {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = uiState.errorMessage,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Button(onClick = onRetry) {
                                        Text(texts.reload)
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        itemsIndexed(
                            items = uiState.tracks,
                            key = { idx, track -> "album_track_${track.id}_$idx" },
                            contentType = { _, _ -> "album_track" },
                        ) { index, track ->
                            TrackRowItem(
                                track = track,
                                isPlayingThisTrack = track.uri == currentPlayingTrackUri,
                                isLiked = track.id in uiState.likedTrackIds,
                                indexBadge = index + 1,
                                onClick = { onPlayTrackAtIndex(track, index) },
                                onLikeToggle = { onToggleLike(track) },
                                onAddToPlaylist = onAddToPlaylist,
                                menuPage = menuPage,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }

                        if (!uiState.label.isNullOrBlank() || !uiState.album?.releaseDate.isNullOrBlank()) {
                            item(key = "album_footer") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 12.dp),
                                ) {
                                    uiState.album?.releaseDate?.takeIf { it.isNotBlank() }?.let { date ->
                                        Text(
                                            text = texts.releasedOn.fill("date" to LocalAppStrings.current.releaseDateText(date)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    uiState.label?.let { label ->
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "© $label",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Angepinnte kollabierende Top-Bar (einheitlich mit PlaylistDetailScreen)
        val pinnedBarColor = remember(backgroundColor, animatedTopColor) {
            lerp(backgroundColor, animatedTopColor, 0.72f)
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .drawBehind {
                    val backgroundAlpha = ((collapseFraction - 0.32f) / 0.5f).coerceIn(0f, 1f)
                    drawRect(pinnedBarColor.copy(alpha = backgroundAlpha * 0.96f))
                }
                .padding(
                    top = statusBarTopPadding + 10.dp,
                    bottom = 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onBack()
                },
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp),
                ),
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = strings.back,
                    modifier = Modifier.size(20.dp),
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { alpha = topBarTitleAlpha() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isTopBarTitleVisible) {
                    ArtworkImage(
                        imageUrl = uiState.coverUrl,
                        contentDescription = null,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.size(30.dp),
                    )
                    Text(
                        text = uiState.title.ifBlank { texts.album },
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onPlayAll(false)
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = texts.playAlbum,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
