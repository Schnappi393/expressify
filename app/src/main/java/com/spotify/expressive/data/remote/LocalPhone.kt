package com.spotify.expressive.data.remote

import android.content.Context
import android.os.Build
import android.provider.Settings

/** Namen, unter denen Spotify Connect dieses Handy führen kann. */
fun localPhoneNames(context: Context): List<String> = listOfNotNull(
    runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull(),
    Build.MODEL,
    "${Build.MANUFACTURER} ${Build.MODEL}",
)
