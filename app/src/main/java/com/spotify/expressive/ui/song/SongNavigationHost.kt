@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.song

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.spotify.expressive.data.settings.LocalAppSettings
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.player.ArtistPickerSheet
import kotlinx.coroutines.delay

/** Ladeanzeige, Künstlerauswahl und Seitenwechsel zu „Zum Künstler“ und „Zum Album“. */
@Composable
internal fun SongNavigationHost(
    uiState: SongNavigationUiState,
    onSelectArtist: (PlayerArtistRef) -> Unit,
    onOpen: (SongDestination) -> Unit,
    onFailed: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    LaunchedEffect(uiState) {
        when (uiState) {
            is SongNavigationUiState.Open -> {
                onDismiss()
                onOpen(uiState.destination)
            }
            is SongNavigationUiState.Failed -> {
                onDismiss()
                onFailed(uiState.message)
            }
            else -> Unit
        }
    }

    when (uiState) {
        is SongNavigationUiState.Loading -> {
            val texts = LocalAppStrings.current.featureTexts
            LoadingDialog(
                text = if (uiState.target == SongTarget.ARTIST) texts.loadingArtist else texts.loadingAlbum,
                onCancel = onDismiss,
            )
        }
        is SongNavigationUiState.ChooseArtist -> ArtistPickerSheet(
            trackTitle = uiState.songTitle,
            artists = uiState.artists,
            hapticsEnabled = LocalAppSettings.current.hapticFeedbackEnabled,
            onSelectArtist = onSelectArtist,
            onDismiss = onDismiss,
        )
        else -> Unit
    }
}

/** Kurze, mit „Zurück“ abbrechbare Ladeanzeige. Erscheint verzögert, damit sie bei schnellen Antworten nicht aufblitzt. */
@Composable
internal fun LoadingDialog(
    text: String,
    onCancel: () -> Unit,
) {
    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_DELAY_MS)
        isVisible = true
    }
    if (!isVisible) return
    Dialog(onDismissRequest = onCancel) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ContainedLoadingIndicator(modifier = Modifier.size(44.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                )
            }
        }
    }
}

private const val LOADING_DELAY_MS = 180L
