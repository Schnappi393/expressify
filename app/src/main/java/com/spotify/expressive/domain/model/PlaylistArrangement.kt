package com.spotify.expressive.domain.model

/** Ein Platz in einer Playlist, so wie Spotify zählt. */
data class PlaylistEntry(
    /** `null`, wenn Spotify den Eintrag selbst nicht mehr kennt. */
    val uri: String?,
    val isLocal: Boolean = false,
    /** Der Song, wie ihn die App zeigt; `null` bei lokalen Dateien und leeren Einträgen. */
    val track: Track? = null,
)

/**
 * Alle Plätze einer Playlist. Expressify zeigt lokale Dateien und leere Einträge nicht an, Spotify zählt sie aber mit:
 * Gibt es solche Einträge, steht ein Song bei Spotify an einem anderen Platz als in der Anzeige.
 */
data class PlaylistArrangement(
    val entries: List<PlaylistEntry>,
    val snapshotId: String? = null,
) {
    /** Plätze der angezeigten Songs, in der Reihenfolge der Anzeige. */
    val shownPositions: List<Int> = entries.indices.filter { entries[it].track != null }
    val hiddenPositions: List<Int> = entries.indices.filter { entries[it].track == null }
    val uris: List<String?> get() = entries.map { it.uri }

    /** Platz, an den ein neuer Song gehört, damit er in der Anzeige an [shownIndex] erscheint. */
    fun insertPosition(shownIndex: Int): Int = shownPositions.getOrNull(shownIndex) ?: entries.size

    fun withInserted(position: Int, entry: PlaylistEntry): PlaylistArrangement =
        copy(entries = entries.take(position) + entry + entries.drop(position))
}
