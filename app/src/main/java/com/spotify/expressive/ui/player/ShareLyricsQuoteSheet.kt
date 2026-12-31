@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.spotify.expressive.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Circle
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.lyrics.LyricsLine
import com.spotify.expressive.ui.components.ShareCardGenerator
import com.spotify.expressive.ui.components.expressiveSheetProperties
import com.spotify.expressive.ui.components.rememberExpandedModalSheetState
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.fill
import com.spotify.expressive.ui.i18n.playerTexts
import kotlinx.coroutines.launch

/**
 * Sheet zum Auswählen von bis zu 4 Songtext-Zeilen und Teilen als visuelle Zitat-Karte.
 */
@Composable
fun ShareLyricsQuoteSheet(
    lines: List<LyricsLine>,
    initialSelectedIndex: Int,
    trackTitle: String,
    artist: String,
    coverUrl: String?,
    spotifyUrl: String?,
    onResultMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = LocalAppStrings.current.playerTexts
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberExpandedModalSheetState()

    var selectedIndices by remember(initialSelectedIndex) {
        mutableStateOf(
            if (initialSelectedIndex in lines.indices) setOf(initialSelectedIndex) else emptySet(),
        )
    }
    var isSharing by remember { mutableStateOf(false) }

    val selectedTexts = remember(selectedIndices, lines) {
        selectedIndices.sorted().mapNotNull { lines.getOrNull(it)?.text?.takeIf { t -> t.isNotBlank() } }
    }

    ModalBottomSheet(
        properties = expressiveSheetProperties(),
        onDismissRequest = { if (!isSharing) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = texts.shareQuoteTitle,
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Text(
                text = texts.selectLines.fill("count" to selectedIndices.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Live-Vorschau
            Surface(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.surfaceContainerHighest,
                                ),
                            ),
                        )
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = selectedTexts.ifEmpty { listOf(texts.selectAtLeastOne) }.joinToString("\n"),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$trackTitle • $artist",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(lines, key = { idx, line -> "quote_${line.startMs}_$idx" }) { idx, line ->
                    val selected = idx in selectedIndices
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                selectedIndices = when {
                                    selected -> selectedIndices - idx
                                    selectedIndices.size < 4 -> selectedIndices + idx
                                    else -> selectedIndices
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = line.text,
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

            Spacer(Modifier.height(2.dp))

            Button(
                onClick = {
                    if (selectedTexts.isEmpty() || isSharing) return@Button
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    isSharing = true
                    scope.launch {
                        ShareCardGenerator.shareLyricsQuoteCard(
                            context = context,
                            quoteLines = selectedTexts,
                            trackTitle = trackTitle,
                            artist = artist,
                            coverUrl = coverUrl,
                            spotifyUrl = spotifyUrl,
                            onResult = { res ->
                                isSharing = false
                                res.onFailure { err ->
                                    onResultMessage(texts.shareCardFailed.fill("error" to err.message))
                                }
                                onDismiss()
                            },
                        )
                    }
                },
                enabled = selectedTexts.isNotEmpty() && !isSharing,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                if (isSharing) {
                    ContainedLoadingIndicator(modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(texts.creatingCard)
                } else {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(texts.shareAsQuoteCard)
                }
            }
        }
    }
}
