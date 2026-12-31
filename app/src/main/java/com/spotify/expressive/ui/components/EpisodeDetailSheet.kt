@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import com.spotify.expressive.data.remote.PodcastChapterParser
import com.spotify.expressive.data.remote.openEpisodeVideoInSpotify
import com.spotify.expressive.domain.model.PodcastChapter
import com.spotify.expressive.domain.model.PodcastEpisode
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.browseTexts
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.hoursAndMinutes
import com.spotify.expressive.ui.i18n.releaseDateText
import com.spotify.expressive.ui.i18n.support
import java.util.Locale

/**
 * Material 3 Expressive Detail-Sheet für eine Podcast-Folge:
 * - Vollständige Folgen-Beschreibung & Shownotes (inklusive HTML-Formatierung).
 * - Klickbare Kapitelmarken mit direkter Zeitsprung-Funktion (`seekTo(startMs)`).
 * - Weiterhören-Fortschritt & Play-Aktion.
 * - Link zur Podcast-Serie.
 */
@Composable
fun EpisodeDetailSheet(
    episode: PodcastEpisode,
    chapters: List<PodcastChapter> = emptyList(),
    isPlaying: Boolean = false,
    isCurrentPlaying: Boolean = false,
    isSaved: Boolean = false,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    onSeekToMs: (Long) -> Unit,
    onToggleSave: (PodcastEpisode) -> Unit,
    onOpenShow: ((String) -> Unit)? = null,
    onOpenVideoInSpotify: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = LocalAppStrings.current.browseTexts
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberExpandedModalSheetState()

    val resolvedChapters = remember(episode, chapters) {
        if (chapters.isNotEmpty()) chapters
        else PodcastChapterParser.parseChapters(episode.htmlDescription ?: episode.description)
    }

    val plainDescription = remember(episode) {
        val raw = episode.htmlDescription ?: episode.description.orEmpty()
        runCatching {
            HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()
        }.getOrDefault(raw.trim())
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            // Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = texts.episodeInfo,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onDismiss()
                    },
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = strings.support.close,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Info Header mit Cover, Titel und Sendung
                item(key = "info_card") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        ArtworkImage(
                            imageUrl = episode.imageUrl,
                            contentDescription = episode.name,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.size(92.dp),
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = episode.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!episode.showName.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = episode.showName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable {
                                        if (episode.showId != null && onOpenShow != null) {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            onOpenShow(episode.showId)
                                            onDismiss()
                                        }
                                    },
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            val dateStr = strings.releaseDateText(episode.releaseDate)
                            val durationStr = strings.hoursAndMinutes(episode.durationMs)
                            Text(
                                text = listOf(dateStr, durationStr).filter { it.isNotBlank() }.joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Action Buttons: Play/Resume & Save
                item(key = "action_buttons") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val isCurrentActive = isCurrentPlaying && isPlaying
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                onPlayEpisode(episode)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Icon(
                                imageVector = if (isCurrentActive) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isCurrentActive) texts.pauseAction else texts.playAction,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            val playLabel = if (isCurrentActive) {
                                texts.pauseAction
                            } else if (episode.resumePositionMs > 10_000L && !episode.fullyPlayed) {
                                texts.resumeAt.fill("time" to formatMmSs(episode.resumePositionMs))
                            } else {
                                texts.playEpisode
                            }
                            Text(text = playLabel, fontWeight = FontWeight.Bold)
                        }

                        FilledTonalButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                                onToggleSave(episode)
                            },
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            Icon(
                                imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = if (isSaved) texts.saved else texts.save,
                                tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isSaved) texts.saved else texts.keep)
                        }
                    }
                }

                // Direkter Sprung zum Podcast-Video in der offiziellen Spotify-App
                item(key = "video_spotify_btn") {
                    FilledTonalButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (onOpenVideoInSpotify != null) {
                                onOpenVideoInSpotify()
                            } else {
                                openEpisodeVideoInSpotify(
                                    context = context,
                                    episodeUri = episode.uri.ifBlank { "spotify:episode:${episode.id}" },
                                    positionMs = episode.resumePositionMs,
                                )
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Videocam,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.openVideoInSpotify,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                // Show Link Button falls vorhanden
                if (episode.showId != null && onOpenShow != null) {
                    item(key = "show_link_btn") {
                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                onOpenShow(episode.showId)
                                onDismiss()
                            },
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Podcasts,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = texts.allShowEpisodes,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (!episode.showName.isNullOrBlank()) {
                                        Text(
                                            text = episode.showName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Kapitelmarken falls vorhanden
                if (resolvedChapters.isNotEmpty()) {
                    item(key = "chapters_header") {
                        Column {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = texts.chapters.fill("count" to resolvedChapters.size),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    items(resolvedChapters, key = { "chap_${it.startMs}" }) { chapter ->
                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                if (isCurrentPlaying) {
                                    onSeekToMs(chapter.startMs)
                                } else {
                                    // Folge direkt ab dem Kapitel starten, statt den laufenden Titel zu spulen
                                    onPlayEpisode(episode.copy(resumePositionMs = chapter.startMs, fullyPlayed = false))
                                }
                                onDismiss()
                            },
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text(
                                        text = formatMmSs(chapter.startMs),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = chapter.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                // Shownotes / Beschreibung
                item(key = "description_header") {
                    Column {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = texts.showNotes,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = plainDescription.ifBlank { texts.noDescription },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = MaterialTheme.typography.bodyMedium.lineHeight * 1.3f,
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

private fun formatMmSs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", mins, secs)
    }
}
