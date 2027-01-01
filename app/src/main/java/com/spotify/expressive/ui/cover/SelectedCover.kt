package com.spotify.expressive.ui.cover

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import java.io.File

/**
 * Das im Bearbeiten-Blatt gewählte neue Cover. Ist es nach einem Neustart der App nicht mehr lesbar, ist nichts
 * gewählt, statt dass erst das Speichern scheitert.
 */
@Composable
internal fun rememberSelectedCover(): MutableState<Uri?> {
    val context = LocalContext.current
    return rememberSaveable(
        saver = Saver<MutableState<Uri?>, Uri>(
            save = { it.value },
            restore = { uri -> mutableStateOf(uri.takeIf { context.canRead(it) }) },
        ),
    ) { mutableStateOf(null) }
}

/** Öffnet das Bild nicht: Ein Foto aus der Cloud müsste Android dafür erst laden. */
private fun Context.canRead(uri: Uri): Boolean = when (uri.scheme) {
    ContentResolver.SCHEME_FILE -> File(uri.path.orEmpty()).canRead()
    else -> checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
        PackageManager.PERMISSION_GRANTED
}
