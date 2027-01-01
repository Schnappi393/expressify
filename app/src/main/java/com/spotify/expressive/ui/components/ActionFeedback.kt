package com.spotify.expressive.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.spotify.expressive.data.settings.LocalAppSettings

/** Führt eine Aktion mit Vibration aus, sofern sie in den Einstellungen erlaubt ist. */
@Composable
internal fun rememberActionFeedback(): (HapticFeedbackType, () -> Unit) -> Unit {
    val haptics = LocalHapticFeedback.current
    val isEnabled = LocalAppSettings.current.hapticFeedbackEnabled
    return remember(haptics, isEnabled) {
        { type, action ->
            if (isEnabled) haptics.performHapticFeedback(type)
            action()
        }
    }
}
