package com.spotify.expressive.domain.model

/** ID eines Songs aus dem Spotify-Katalog; `null` bei Podcast-Folgen und lokalen Dateien. */
val Track.songId: String?
    get() = idOf(uri, "spotify:track:")

/** ID des Albums, sofern die Quelle es mitgeliefert hat. Bei Podcast-Folgen steht dort die Show, also `null`. */
val Track.albumId: String?
    get() = idOf(albumUri, "spotify:album:")

private fun idOf(uri: String?, prefix: String): String? =
    uri?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { it.isNotBlank() }
