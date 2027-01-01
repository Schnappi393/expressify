@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.spotify.expressive.data.repository.newTracks
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.PlaylistMatch
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.fill

/** Ergebnis der Prüfung, zu dem gerade nachgefragt wird. */
internal data class AlreadyInPlaylist(
    val playlist: Playlist,
    /** Die geprüften Songs; die Auswahl dahinter kann sich inzwischen umsortiert haben. */
    val tracks: List<Track>,
    /** Position in [tracks] → Grund. */
    val existing: Map<Int, PlaylistMatch>,
)

/**
 * Rückfrage vor dem Hinzufügen, wenn mindestens einer der [tracks] schon in der Playlist ist.
 *
 * @param existing Position in [tracks] → Grund, siehe `PlaylistIndexRepository.findExisting`.
 * @param onAdd bekommt die Songs, die wirklich hinzugefügt werden sollen.
 */
@Composable
fun AlreadyInPlaylistDialog(
    playlistName: String,
    tracks: List<Track>,
    existing: Map<Int, PlaylistMatch>,
    onAdd: (List<Track>) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val texts = strings.featureTexts
    val newOnes = remember(tracks, existing) { newTracks(tracks, existing) }
    val message = when {
        tracks.size == 1 -> {
            val isOtherAlbum = existing.values.firstOrNull() == PlaylistMatch.SAME_RECORDING
            (if (isOtherAlbum) texts.alreadyInFromOtherAlbum else texts.alreadyIn)
                .fill("song" to tracks.first().name, "playlist" to playlistName)
        }
        newOnes.isEmpty() -> texts.allAlreadyIn.fill("total" to tracks.size, "playlist" to playlistName)
        else -> texts.someAlreadyIn(existing.size, tracks.size, playlistName)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = Icons.Rounded.LibraryAddCheck,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = texts.alreadyInTitle,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (newOnes.isEmpty()) {
                    Button(
                        onClick = { onAdd(tracks) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(texts.addAnyway)
                    }
                } else {
                    Button(
                        onClick = { onAdd(newOnes) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(texts.addOnlyNew.fill("count" to newOnes.size), textAlign = TextAlign.Center)
                    }
                    FilledTonalButton(
                        onClick = { onAdd(tracks) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(texts.addAll.fill("count" to tracks.size), textAlign = TextAlign.Center)
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(strings.cancel)
                }
            }
        },
    )
}
