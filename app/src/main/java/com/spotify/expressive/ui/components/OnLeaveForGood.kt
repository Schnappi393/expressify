package com.spotify.expressive.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.spotify.expressive.ui.findActivity

/** Räumt auf, sobald dieser Teil der Oberfläche wirklich verschwindet. Beim Drehen des Geräts passiert nichts. */
@Composable
internal fun OnLeaveForGood(action: () -> Unit) {
    val activity = LocalContext.current.findActivity()
    val currentAction by rememberUpdatedState(action)
    DisposableEffect(activity) {
        onDispose {
            if (activity?.isChangingConfigurations != true) currentAction()
        }
    }
}
