@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.cover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.spotify.expressive.ui.components.rememberActionFeedback
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.coverDesignerTexts

/** Die beiden Wege zu einem neuen Playlist-Cover: ein eigenes Foto oder der Gestalter. */
@Composable
internal fun CoverSourceButtons(isEnabled: Boolean, onChoosePhoto: () -> Unit, onDesign: () -> Unit, modifier: Modifier = Modifier) {
    val texts = LocalAppStrings.current.coverDesignerTexts
    Row(modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SourceButton(Icons.Rounded.PhotoCamera, texts.choosePhoto, isEnabled, onChoosePhoto, Modifier.weight(1f))
        SourceButton(Icons.Rounded.Palette, texts.title, isEnabled, onDesign, Modifier.weight(1f))
    }
}

@Composable
private fun SourceButton(icon: ImageVector, text: String, isEnabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val feedback = rememberActionFeedback()
    FilledTonalButton(
        onClick = { feedback(HapticFeedbackType.ContextClick, onClick) },
        shapes = ButtonDefaults.shapes(),
        enabled = isEnabled,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = modifier.fillMaxHeight().heightIn(min = 52.dp),
    ) {
        ButtonLabel(icon, text)
    }
}

/** Symbol und Beschriftung; lange Texte brechen um, statt abgeschnitten zu werden. */
@Composable
internal fun ButtonLabel(icon: ImageVector, text: String) {
    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(text = text, textAlign = TextAlign.Center)
}
