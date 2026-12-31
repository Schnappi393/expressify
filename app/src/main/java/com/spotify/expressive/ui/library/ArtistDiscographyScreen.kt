@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.ui.components.ArtistDiscographySkeleton
import com.spotify.expressive.ui.components.ArtworkImage
import com.spotify.expressive.ui.components.ExpressivePullToRefreshBox
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.theme.AlbumColors
import com.spotify.expressive.ui.theme.AlbumPaletteExtractor

/**
 * Vollständige Künstler-Diskografie-Ansicht (`ArtistDiscographyScreen`):
 * - Lädt alle Alben, Singles & EPs sowie Compilations paginiert und nach Erscheinungsdatum sortiert (neueste zuerst)
 * - Expressive Filter-Chips (Alle, Alben, Singles & EPs, Compilations)
 * - Material 3 Pull-to-Refresh & direkte Navigation zur Album-Ansicht oder Sofort-Wiedergabe
 */
@Composable
fun ArtistDiscographyScreen(
    uiState: ArtistDiscographyUiState,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onSelectFilter: (DiscographyCategoryFilter) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onPlayAlbum: (Album) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val artistPalette by produceState<AlbumColors?>(initialValue = null, key1 = uiState.artistImageUrl) {
        value = AlbumPaletteExtractor.extract(context, uiState.artistImageUrl)
    }

    val backgroundColor = MaterialTheme.colorScheme.background
    val fallbackContainer = MaterialTheme.colorScheme.primaryContainer
    val targetTopColor = remember(artistPalette, backgroundColor, fallbackContainer) {
        val accent = artistPalette?.let { lerp(it.darkVibrant, it.vibrant, 0.38f) } ?: fallbackContainer
        lerp(backgroundColor, accent, 0.52f)
    }
    val animatedTopColor by animateColorAsState(
        targetValue = targetTopColor,
        animationSpec = tween(500),
        label = "discographyTopColor",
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
                        0.32f to backgroundColor.copy(alpha = 0.96f),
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
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = statusBarTopPadding + 12.dp,
                    bottom = bottomContentPadding + 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "discography_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = strings.back,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uiState.artistName.ifBlank { texts.artist },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = texts.discography,
                                    style = MaterialTheme.typography.headlineMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                            if (uiState.allReleases.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = texts.releaseCount(uiState.filteredReleases.size),
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Filter-Chips: Alle | Alben | Singles & EPs | Compilations
                item(key = "discography_filter_chips") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = DiscographyCategoryFilter.entries,
                            key = { it.name },
                        ) { filter ->
                            val selected = uiState.selectedFilter == filter
                            val count = uiState.countFor(filter)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onSelectFilter(filter)
                                },
                                label = {
                                    Text(
                                        text = if (uiState.allReleases.isNotEmpty()) {
                                            "${texts.label(filter, strings)} ($count)"
                                        } else {
                                            texts.label(filter, strings)
                                        },
                                    )
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }
                }

                when {
                    uiState.isLoading && uiState.filteredReleases.isEmpty() -> {
                        item(key = "discography_loading") {
                            ArtistDiscographySkeleton(
                                columns = 2,
                                rows = 3,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }

                    uiState.errorMessage != null && uiState.filteredReleases.isEmpty() -> {
                        item(key = "discography_error") {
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
                                    Button(onClick = onRefresh) {
                                        Text(texts.reload)
                                    }
                                }
                            }
                        }
                    }

                    uiState.filteredReleases.isEmpty() -> {
                        item(key = "discography_empty") {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                            ) {
                                Text(
                                    text = texts.noReleasesInCategory.fill("category" to texts.label(uiState.selectedFilter, strings)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(20.dp),
                                )
                            }
                        }
                    }

                    else -> {
                        itemsIndexed(
                            items = uiState.filteredReleases,
                            key = { idx, album -> "disc_${album.id}_$idx" },
                            contentType = { _, _ -> "discography_release" },
                        ) { _, album ->
                            DiscographyReleaseRow(
                                album = album,
                                onOpen = { onOpenAlbum(album) },
                                onPlay = { onPlayAlbum(album) },
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscographyReleaseRow(
    album: Album,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.browseTexts
    val haptics = LocalHapticFeedback.current
    val typeLabel = when (album.albumType.lowercase()) {
        "single" -> texts.typeSingle
        "ep" -> texts.typeEp
        "compilation" -> texts.typeCompilation
        else -> texts.album
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                imageUrl = album.imageUrl,
                contentDescription = album.name,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(68.dp),
            )

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = typeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    val metaText = buildList {
                        album.releaseYear?.takeIf { it.isNotBlank() }?.let { add(it) }
                        if (album.totalTracks > 0) {
                            add(texts.songCount(album.totalTracks))
                        }
                    }.joinToString(" • ")
                    if (metaText.isNotBlank()) {
                        Text(
                            text = metaText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.width(8.dp))

            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onPlay()
                },
                shapes = IconButtonDefaults.shapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(12.dp),
                ),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = texts.playAction,
                )
            }
        }
    }
}
