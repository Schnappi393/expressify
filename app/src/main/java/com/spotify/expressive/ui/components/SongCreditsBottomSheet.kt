@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
)

package com.spotify.expressive.ui.components

import android.content.Intent
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Copyright
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.spotify.expressive.data.credits.SongCreditsInfo
import com.spotify.expressive.data.credits.SongCreditsRepository
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.playerTexts

/**
 * Interaktives Material 3 Expressive BottomSheet für Song-Credits & Hintergrund-Infos:
 * - Spotify-Metadaten (Plattenlabel, genaues Release-Datum, Copyright, ISRC, Popularität) erscheinen sofort
 * - MusicBrainz-Credits (Produzenten, Songwriter, Mix/Mastering, Musiker) & Wikipedia-Auszug laden asynchron nach
 * - Vollständiger Wikipedia-Artikel öffnet sauber im Android Custom Tab
 */
@Composable
fun SongCreditsBottomSheet(
    track: Track,
    creditsRepository: SongCreditsRepository,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberExpandedModalSheetState()

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        SongCreditsContent(
            track = track,
            creditsRepository = creditsRepository,
            showHeader = true,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .navigationBarsPadding(),
        )
    }
}

/**
 * Wiederverwendbarer Credits-Inhalt für ModalBottomSheet und das vereinheitlichte
 * Swipe-Up-Panel im Vollbild-Player.
 */
@Composable
fun SongCreditsContent(
    track: Track,
    creditsRepository: SongCreditsRepository,
    showHeader: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val texts = LocalAppStrings.current.playerTexts
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val toolbarColorArgb = MaterialTheme.colorScheme.surfaceContainerLow.toArgb()

    val creditsState by produceState<SongCreditsInfo>(
        initialValue = SongCreditsInfo(
            trackId = track.id,
            title = track.name,
            artists = track.artists,
            albumName = track.albumName,
            coverUrl = track.imageUrl,
            performers = track.artists,
        ),
        key1 = track.id.ifBlank { track.uri },
    ) {
        creditsRepository.observeCredits(track).collect { info ->
            value = info
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (showHeader) {
            // Header mit Album-Cover, Titel & Künstler
            item(key = "credits_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtworkImage(
                        imageUrl = creditsState.coverUrl,
                        contentDescription = creditsState.title,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.size(64.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(50),
                        ) {
                            Text(
                                text = texts.creditsBadge,
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = creditsState.title.ifBlank { track.name },
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = creditsState.artists.joinToString(", ").ifBlank { track.artistLine },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

            // 1. Karte: Mitwirkende & Credits (MusicBrainz + Interpreten)
            item(key = "credits_contributors") {
                CreditsSectionCard(
                    title = texts.contributorsTitle,
                    subtitle = if (creditsState.musicBrainzLoaded) "Spotify & MusicBrainz" else texts.loadingCredits,
                    icon = Icons.Filled.Group,
                    isLoading = !creditsState.musicBrainzLoaded,
                ) {
                    if (creditsState.performers.isNotEmpty()) {
                        CreditRoleGroup(label = texts.performers, names = creditsState.performers)
                    }
                    if (creditsState.producers.isNotEmpty()) {
                        CreditRoleGroup(label = texts.producers, names = creditsState.producers)
                    }
                    if (creditsState.songwriters.isNotEmpty()) {
                        CreditRoleGroup(label = texts.songwriters, names = creditsState.songwriters)
                    }
                    if (creditsState.engineering.isNotEmpty()) {
                        CreditRoleGroup(label = texts.engineering, names = creditsState.engineering)
                    }
                    if (creditsState.musicians.isNotEmpty()) {
                        CreditRoleGroup(label = texts.musicians, names = creditsState.musicians)
                    }
                    if (creditsState.musicBrainzLoaded &&
                        creditsState.producers.isEmpty() &&
                        creditsState.songwriters.isEmpty() &&
                        creditsState.engineering.isEmpty() &&
                        creditsState.musicians.isEmpty()
                    ) {
                        Text(
                            text = texts.noExtendedCredits,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 2. Karte: Release & Details (Spotify-Metadaten)
            item(key = "credits_release") {
                CreditsSectionCard(
                    title = texts.releaseTitle,
                    subtitle = creditsState.albumName.ifBlank { texts.spotifyMetadata },
                    icon = Icons.Filled.Album,
                    isLoading = !creditsState.spotifyLoaded,
                ) {
                    if (creditsState.albumName.isNotBlank()) {
                        DetailInfoRow(
                            icon = Icons.Filled.MusicNote,
                            label = texts.albumRelease,
                            value = creditsState.albumName,
                        )
                    }
                    creditsState.label?.let { label ->
                        DetailInfoRow(
                            icon = Icons.Filled.Info,
                            label = texts.recordLabel,
                            value = label,
                        )
                    }
                    creditsState.releaseDate?.let { date ->
                        DetailInfoRow(
                            icon = Icons.Filled.CalendarMonth,
                            label = texts.released,
                            value = date,
                        )
                    }
                    creditsState.popularity?.let { pop ->
                        DetailInfoRow(
                            icon = Icons.Filled.TrendingUp,
                            label = texts.popularity,
                            value = "$pop / 100",
                        )
                    }
                    creditsState.isrc?.let { isrc ->
                        DetailInfoRow(
                            icon = Icons.Filled.Tag,
                            label = "ISRC",
                            value = isrc,
                        )
                    }
                    if (creditsState.copyrights.isNotEmpty()) {
                        DetailInfoRow(
                            icon = Icons.Filled.Copyright,
                            label = "Copyright",
                            value = creditsState.copyrights.joinToString("\n"),
                        )
                    }
                    if (creditsState.spotifyLoaded && !creditsState.hasReleaseDetails && creditsState.albumName.isBlank()) {
                        Text(
                            text = texts.noReleaseDetails,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 3. Karte: Hintergrund-Infos (Wikipedia)
            item(key = "credits_wikipedia") {
                CreditsSectionCard(
                    title = texts.backgroundInfo,
                    subtitle = when {
                        !creditsState.wikipediaLoaded -> texts.searchingWikipedia
                        creditsState.wikiSubjectLabel != null && creditsState.wikiLanguage != null ->
                            "${creditsState.wikiSubjectLabel} • Wikipedia (${creditsState.wikiLanguage})"
                        else -> "Wikipedia"
                    },
                    icon = Icons.Filled.AutoStories,
                    isLoading = !creditsState.wikipediaLoaded,
                ) {
                    val extract = creditsState.wikiExtract
                    if (!extract.isNullOrBlank()) {
                        if (!creditsState.wikiTitle.isNullOrBlank()) {
                            Text(
                                text = creditsState.wikiTitle!!,
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = extract,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val articleUrl = creditsState.wikiUrl
                        if (!articleUrl.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            FilledTonalButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    runCatching {
                                        val colorParams = CustomTabColorSchemeParams.Builder()
                                            .setToolbarColor(toolbarColorArgb)
                                            .build()
                                        val customTabs = CustomTabsIntent.Builder()
                                            .setDefaultColorSchemeParams(colorParams)
                                            .setShowTitle(true)
                                            .build()
                                        customTabs.launchUrl(context, articleUrl.toUri())
                                    }.onFailure {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, articleUrl.toUri()))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(50),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(texts.openFullArticle)
                            }
                        }
                    } else if (creditsState.wikipediaLoaded) {
                        Text(
                            text = texts.noWikipediaEntry,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

@Composable
private fun CreditsSectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isLoading: Boolean,
    content: @Composable () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }

            content()
        }
    }
}

@Composable
private fun CreditRoleGroup(
    label: String,
    names: List<String>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            names.forEach { name ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
