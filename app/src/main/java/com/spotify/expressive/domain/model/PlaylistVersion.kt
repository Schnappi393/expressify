package com.spotify.expressive.domain.model

import androidx.compose.runtime.Immutable

/** Inhalt einer Playlist, wie ihn die App zu einem früheren Zeitpunkt vollständig geladen hat. */
@Immutable
data class PlaylistVersion(
    val id: Long,
    /** Epoch-Millis. */
    val savedAt: Long,
    /** Name der Playlist zu diesem Zeitpunkt. */
    val name: String,
    val snapshotId: String?,
    val tracks: List<Track>,
)

/** Unterschied zwischen einem früheren Stand und der heutigen Playlist. */
@Immutable
data class PlaylistVersionComparison(
    val kind: Kind,
    /** Songs des Stands, die heute nirgends mehr in der Playlist stehen: jeder einmal, in der Reihenfolge des Stands. */
    val missing: List<Track> = emptyList(),
    /** So viele Songs der heutigen Playlist gab es in dem Stand noch nicht. */
    val newCount: Int = 0,
) {
    enum class Kind {
        SAME,
        OTHER_ORDER,

        /** Dieselben Songs, aber einer davon steht heute öfter oder seltener in der Playlist. */
        OTHER_COPIES,
        OTHER_SONGS,
    }
}

/**
 * Vergleicht frühere Stände mit der heutigen Playlist. Steht ein Song mehrfach in der Playlist, fehlt er erst,
 * wenn keine Kopie mehr da ist; so landet beim Wiederherstellen nichts doppelt.
 */
class PlaylistVersionComparer(today: List<Track>) {
    private val todayUris = today.map { it.uri }
    private val todaySongs = todayUris.toHashSet()
    private val todayCopies by lazy { todayUris.groupingBy { it }.eachCount() }

    fun compare(version: PlaylistVersion): PlaylistVersionComparison {
        val uris = version.tracks.map { it.uri }
        val songs = uris.toHashSet()
        val missing = version.tracks.filter { it.uri !in todaySongs }.distinctBy { it.uri }
        val newCount = todaySongs.count { it !in songs }
        val kind = when {
            missing.isNotEmpty() || newCount > 0 -> PlaylistVersionComparison.Kind.OTHER_SONGS
            uris == todayUris -> PlaylistVersionComparison.Kind.SAME
            uris.groupingBy { it }.eachCount() == todayCopies -> PlaylistVersionComparison.Kind.OTHER_ORDER
            else -> PlaylistVersionComparison.Kind.OTHER_COPIES
        }
        return PlaylistVersionComparison(kind, missing, newCount)
    }
}

/** Ergebnis eines Ladevorgangs. Nur wenn [isComplete] gilt, darf daraus ein Stand werden. */
data class LoadedPlaylist(
    val playlist: Playlist,
    /** In der Reihenfolge der Playlist, ohne lokale Dateien und nicht mehr verfügbare Einträge. */
    val tracks: List<Track>,
    /** So viele Einträge kamen von Spotify an, auch die in [tracks] ausgelassenen. */
    val receivedCount: Int,
    /** So viele Einträge hat die Playlist laut Spotify. */
    val reportedCount: Int,
    /** Eine Seite fehlt oder stammt nicht aus der Playlist-Abfrage selbst. */
    val hasGaps: Boolean,
    val accountId: String?,
    /** Beginn des Ladens in Epoch-Millis. */
    val startedAt: Long,
) {
    val isComplete: Boolean
        get() = !hasGaps &&
            // Eigene, bei Spotify noch nicht überall angekommene Änderungen stehen schon in [tracks]
            (receivedCount == reportedCount || tracks.size == reportedCount) &&
            // Eine leere Liste zählt nur, wenn die Playlist auch laut Spotify leer ist
            (tracks.isNotEmpty() || reportedCount == 0)
}
