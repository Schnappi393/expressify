package com.spotify.expressive.system

import android.content.Context
import android.content.Intent
import com.spotify.expressive.MainActivity

private const val ACTION_OPEN_SHARED_TEXT = "com.spotify.expressive.ACTION_OPEN_SHARED_TEXT"
private const val MAX_SHARED_TEXT_LENGTH = 10_000

/** Geteilter oder markierter Text bzw. ein angetippter Spotify-Link; `null` bei jedem anderen Aufruf. */
internal fun Intent.sharedText(): String? = when (action) {
    Intent.ACTION_SEND, ACTION_OPEN_SHARED_TEXT -> textExtra(Intent.EXTRA_TEXT)
    Intent.ACTION_PROCESS_TEXT -> textExtra(Intent.EXTRA_PROCESS_TEXT)
    // Die Anmeldung kommt ebenfalls als VIEW zurück, aber mit eigenem Schema
    Intent.ACTION_VIEW -> dataString?.takeIf { it.startsWith("https://", ignoreCase = true) }
    else -> null
}?.take(MAX_SHARED_TEXT_LENGTH)

/** Leer, wenn kein Text dabei ist, zum Beispiel nur eine Datei: Auch das soll eine Antwort bekommen. */
private fun Intent.textExtra(name: String): String =
    // Fremde Extras können schon beim Auspacken scheitern, das darf die App nicht beenden
    runCatching { getCharSequenceExtra(name)?.toString() }.getOrNull().orEmpty()

/** `true`, wenn der Text schon aus einer fremden Aufgabe hierher weitergereicht wurde. */
internal val Intent.isForwardedSharedText: Boolean get() = action == ACTION_OPEN_SHARED_TEXT

/** Reicht geteilten Text an die MainActivity in der eigenen Aufgabe weiter. */
internal fun forwardedSharedTextIntent(context: Context, text: String): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(ACTION_OPEN_SHARED_TEXT)
        .putExtra(Intent.EXTRA_TEXT, text)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
