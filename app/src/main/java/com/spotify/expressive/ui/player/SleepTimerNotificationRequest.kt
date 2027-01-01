package com.spotify.expressive.ui.player

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.spotify.expressive.system.SleepTimerService

/**
 * Fragt beim Stellen des Sleep-Timers ein einziges Mal nach der Berechtigung für Benachrichtigungen. Ohne sie läuft der
 * Timer genauso, nur seine laufende Anzeige fehlt.
 */
@Composable
internal fun rememberSleepTimerNotificationRequest(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Bis eben hat das System die Anzeige des bereits laufenden Dienstes unterdrückt
        if (granted) SleepTimerService.start(context)
    }
    return remember(context, launcher) {
        {
            if (needsPermission(context) && markAsked(context)) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

private fun needsPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

/** `true` nur beim ersten Mal. */
private fun markAsked(context: Context): Boolean {
    val prefs = context.getSharedPreferences("sleep_timer_notice", Context.MODE_PRIVATE)
    if (prefs.getBoolean(KEY_ASKED, false)) return false
    prefs.edit().putBoolean(KEY_ASKED, true).apply()
    return true
}

private const val KEY_ASKED = "notification_permission_asked"
