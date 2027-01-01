@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.transfer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.playlistTransferTexts

/** Einstieg im Blatt „Neue Playlist“. */
@Composable
internal fun PlaylistImportEntry(onClick: () -> Unit, enabled: Boolean) {
    val texts = LocalAppStrings.current.playlistTransferTexts
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(imageVector = Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = texts.fromTextOrFile, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(text = texts.fromTextOrFileHint, style = MaterialTheme.typography.bodySmall)
            }
            Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
internal fun WideButton(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isMainAction: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(20.dp)
    val wide = modifier.fillMaxWidth().heightIn(min = 54.dp)
    val label: @Composable () -> Unit = {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null)
            Spacer(Modifier.width(8.dp))
        }
        Text(text = text, style = MaterialTheme.typography.titleMediumEmphasized, textAlign = TextAlign.Center)
    }
    if (isMainAction) {
        Button(onClick = onClick, modifier = wide, enabled = enabled, shape = shape) { label() }
    } else {
        FilledTonalButton(onClick = onClick, modifier = wide, enabled = enabled, shape = shape) { label() }
    }
}

/** Hinweis oder Fehler. TalkBack liest ihn vor, sobald er erscheint. */
@Composable
internal fun Notice(text: String, modifier: Modifier = Modifier, isProblem: Boolean = false, icon: ImageVector? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (isProblem) colors.errorContainer else colors.surfaceContainerHigh,
        contentColor = if (isProblem) colors.onErrorContainer else colors.onSurface,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon ?: if (isProblem) Icons.Filled.ErrorOutline else Icons.Filled.Info,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
