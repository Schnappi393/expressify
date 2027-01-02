package com.spotify.expressive.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp

/** Platz der Meldungen am unteren Rand. Schwebende Knöpfe dort weichen ihnen damit aus. */
@Stable
class MessageSpace {
    /** Abstand der Meldung zur Systemleiste: gleich über Mini-Player und Navigation. */
    var bottom by mutableStateOf(0.dp)

    /** Höhe der gerade gezeigten Meldung in Pixeln, sonst 0. */
    var heightPx by mutableIntStateOf(0)
}
