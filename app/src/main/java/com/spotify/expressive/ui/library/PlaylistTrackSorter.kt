package com.spotify.expressive.ui.library

import com.spotify.expressive.domain.model.Track

/**
 * 100% null- und kantenfallsichere Sortierung für jede Playlist (inkl. lokaler Dateien ohne `added_at`,
 * leerer Artist-Listen, leerer Album-Namen, einheitlicher Epoch-Timestamps wie `1970-01-01...` und
 * unvollständiger Datumsstrings). Gibt stets eine neue unveränderliche Liste zurück.
 *
 * Die Vergleichsschlüssel werden je Song genau einmal berechnet statt bei jedem einzelnen Vergleich –
 * bei Playlists mit mehreren tausend Songs macht das den Unterschied zwischen flüssig und spürbarem Hänger.
 */
internal object PlaylistTrackSorter {

    private class Entry(
        val index: Int,
        val track: Track,
        val primaryKey: String?,
        val secondaryKey: String = "",
    )

    fun sort(
        tracks: List<Track>,
        option: PlaylistSortOption,
        isLikedSongs: Boolean,
        mostPlayedIndex: () -> MostPlayedIndex,
    ): List<Track> {
        if (tracks.isEmpty()) return emptyList()
        return when (option) {
            PlaylistSortOption.DEFAULT -> tracks.toList()
            PlaylistSortOption.MOST_PLAYED -> PlaylistMostPlayedHelper.sortByMostPlayed(tracks, mostPlayedIndex())
            PlaylistSortOption.RECENTLY_ADDED -> {
                val entries = tracks.toEntries { normalizeDateKey(it.addedAt) }
                when {
                    entries.hasDistinctPrimaryKeys() -> entries.sortedWith(
                        compareBy<Entry> { it.primaryKey == null }
                            .thenByDescending { it.primaryKey.orEmpty() }
                            .thenByDescending { it.index },
                    ).toTracks()
                    isLikedSongs -> tracks.toList()
                    else -> tracks.reversed()
                }
            }
            PlaylistSortOption.OLDEST_ADDED -> {
                val entries = tracks.toEntries { normalizeDateKey(it.addedAt) }
                when {
                    entries.hasDistinctPrimaryKeys() -> entries.sortedWith(
                        compareBy<Entry> { it.primaryKey == null }
                            .thenBy { it.primaryKey.orEmpty() }
                            .thenBy { it.index },
                    ).toTracks()
                    isLikedSongs -> tracks.reversed()
                    else -> tracks.toList()
                }
            }
            PlaylistSortOption.TITLE_ASC -> tracks
                .toEntries(secondaryKey = { artistKey(it).orEmpty() }) { textKey(it.name) }
                .sortedWith(
                    compareBy<Entry> { it.primaryKey == null }
                        .thenBy { it.primaryKey.orEmpty() }
                        .thenBy { it.secondaryKey }
                        .thenBy { it.index },
                ).toTracks()
            PlaylistSortOption.TITLE_DESC -> tracks
                .toEntries(secondaryKey = { artistKey(it).orEmpty() }) { textKey(it.name) }
                .sortedWith(
                    compareBy<Entry> { it.primaryKey == null }
                        .thenByDescending { it.primaryKey.orEmpty() }
                        .thenBy { it.secondaryKey }
                        .thenBy { it.index },
                ).toTracks()
            PlaylistSortOption.ARTIST_ASC -> tracks
                .toEntries(secondaryKey = { textKey(it.name).orEmpty() }) { artistKey(it) }
                .sortedWith(
                    compareBy<Entry> { it.primaryKey == null }
                        .thenBy { it.primaryKey.orEmpty() }
                        .thenBy { it.secondaryKey }
                        .thenBy { it.index },
                ).toTracks()
            PlaylistSortOption.ALBUM_ASC -> tracks
                .toEntries(secondaryKey = { textKey(it.name).orEmpty() }) { textKey(it.albumName) }
                .sortedWith(
                    compareBy<Entry> { it.primaryKey == null }
                        .thenBy { it.primaryKey.orEmpty() }
                        .thenBy { it.secondaryKey }
                        .thenBy { it.index },
                ).toTracks()
            PlaylistSortOption.DURATION_DESC -> tracks
                .toEntries { textKey(it.name) }
                .sortedWith(
                    compareByDescending<Entry> { it.track.durationMs.coerceAtLeast(0L) }
                        .thenBy { it.primaryKey.orEmpty() }
                        .thenBy { it.index },
                ).toTracks()
            PlaylistSortOption.DURATION_ASC -> tracks
                .toEntries { textKey(it.name) }
                .sortedWith(
                    compareBy<Entry> { it.track.durationMs.coerceAtLeast(0L) }
                        .thenBy { it.primaryKey.orEmpty() }
                        .thenBy { it.index },
                ).toTracks()
        }
    }

    private inline fun List<Track>.toEntries(
        secondaryKey: (Track) -> String = { "" },
        primaryKey: (Track) -> String?,
    ): List<Entry> = mapIndexed { index, track ->
        Entry(index = index, track = track, primaryKey = primaryKey(track), secondaryKey = secondaryKey(track))
    }

    private fun List<Entry>.toTracks(): List<Track> = map { it.track }

    private fun List<Entry>.hasDistinctPrimaryKeys(): Boolean {
        val first = firstNotNullOfOrNull { it.primaryKey } ?: return false
        return any { it.primaryKey != null && it.primaryKey != first }
    }

    private fun textKey(raw: String): String? = nameSortKey(raw).takeIf { it.isNotEmpty() }

    private fun artistKey(track: Track): String? = track.artists.firstOrNull { it.isNotBlank() }?.let(::textKey)

    /**
     * Normalisiert ISO-8601-Datumsstrings (inkl. partieller Angaben wie "2019" oder "2019-05")
     * und filtert leere Werte sowie Spotify-Platzhalter ("1970-01-01...") sauber aus.
     */
    private fun normalizeDateKey(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.startsWith("1970-01-01")) return null
        return when {
            trimmed.length == 4 && trimmed.all { it.isDigit() } -> "$trimmed-01-01T00:00:00Z"
            trimmed.length == 7 && trimmed[4] == '-' -> "$trimmed-01T00:00:00Z"
            trimmed.length == 10 && trimmed[4] == '-' && trimmed[7] == '-' -> "${trimmed}T00:00:00Z"
            else -> trimmed
        }
    }
}
