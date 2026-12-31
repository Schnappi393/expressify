package com.spotify.expressive.ui.library

import com.spotify.expressive.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Vergleicht [PlaylistTrackSorter] mit der ursprünglichen Sortierung, die ihre Schlüssel bei jedem Vergleich neu
 * berechnet hat: Die Reihenfolge muss für alle Optionen identisch bleiben. Namen vergleichen beide mit [nameSortKey],
 * das „über“ bei U statt hinter Z einordnet.
 */
class PlaylistTrackSorterTest {

    private val emptyIndex = MostPlayedIndex()

    private fun track(
        id: String,
        name: String = "Song $id",
        artists: List<String> = listOf("Artist"),
        album: String = "Album",
        durationMs: Long = 200_000L,
        addedAt: String? = null,
    ) = Track(
        id = id,
        uri = "spotify:track:$id",
        name = name,
        artists = artists,
        albumName = album,
        albumUri = null,
        imageUrl = null,
        durationMs = durationMs,
        addedAt = addedAt,
    )

    private fun randomTracks(random: Random, size: Int): List<Track> {
        val names = listOf("", "  ", "abc", "ABC ", "Zebra", "Ätna", "ß", "über", "1 Song", "abc")
        val artists = listOf(emptyList(), listOf(""), listOf(" ", "Björk"), listOf("björk"), listOf("Zoe", "Abe"), listOf("abe"))
        val albums = listOf("", " ", "Best Of", "best of", "Zeta", "alpha")
        val dates = listOf(null, "", "1970-01-01T00:00:00Z", "2019", "2019-05", "2019-05-01", "2020-01-01T10:00:00Z", "2021-12-31T23:59:59Z")
        return List(size) { i ->
            track(
                id = "t$i",
                name = names.random(random),
                artists = artists.random(random),
                album = albums.random(random),
                durationMs = listOf(-5L, 0L, 1_000L, 180_000L, 240_000L).random(random),
                addedAt = dates.random(random),
            )
        }
    }

    @Test
    fun matchesOriginalOrderForEveryOption() {
        val random = Random(42)
        repeat(200) {
            val tracks = randomTracks(random, size = random.nextInt(0, 40))
            for (option in PlaylistSortOption.entries) {
                for (isLikedSongs in listOf(true, false)) {
                    assertEquals(
                        "$option, Lieblingssongs=$isLikedSongs",
                        legacySort(tracks, option, isLikedSongs).map { it.id },
                        PlaylistTrackSorter.sort(tracks, option, isLikedSongs) { emptyIndex }.map { it.id },
                    )
                }
            }
        }
    }

    @Test
    fun keepsOriginalOrderWhenAllAddedDatesAreIdentical() {
        val tracks = List(5) { track(id = "t$it", addedAt = "2020-01-01T00:00:00Z") }
        for (option in listOf(PlaylistSortOption.RECENTLY_ADDED, PlaylistSortOption.OLDEST_ADDED)) {
            for (isLikedSongs in listOf(true, false)) {
                assertEquals(
                    legacySort(tracks, option, isLikedSongs),
                    PlaylistTrackSorter.sort(tracks, option, isLikedSongs) { emptyIndex },
                )
            }
        }
    }

    @Test
    fun buildsMostPlayedIndexOnlyWhenNeeded() {
        var builds = 0
        val tracks = listOf(track("a"), track("b"))
        PlaylistTrackSorter.sort(tracks, PlaylistSortOption.TITLE_ASC, isLikedSongs = false) { builds++; emptyIndex }
        assertEquals(0, builds)
        val sorted = PlaylistTrackSorter.sort(tracks, PlaylistSortOption.MOST_PLAYED, isLikedSongs = false) { builds++; emptyIndex }
        assertEquals(1, builds)
        assertTrue(sorted.containsAll(tracks))
    }

    private fun legacySort(tracks: List<Track>, option: PlaylistSortOption, isLikedSongs: Boolean): List<Track> {
        if (tracks.isEmpty()) return emptyList()
        if (option == PlaylistSortOption.MOST_PLAYED) {
            return PlaylistMostPlayedHelper.sortByMostPlayed(tracks, emptyIndex)
        }
        val indexed = tracks.withIndex().toList()

        val validAddedTimestamps = indexed.mapNotNull { normalizeDateKey(it.value.addedAt) }
        val hasDistinctAddedDates = validAddedTimestamps.distinct().size > 1

        val sorted: List<IndexedValue<Track>> = when (option) {
            PlaylistSortOption.DEFAULT -> indexed
            PlaylistSortOption.MOST_PLAYED -> indexed
            PlaylistSortOption.RECENTLY_ADDED -> {
                if (hasDistinctAddedDates) {
                    indexed.sortedWith(
                        compareBy<IndexedValue<Track>> { normalizeDateKey(it.value.addedAt) == null }
                            .thenByDescending { normalizeDateKey(it.value.addedAt).orEmpty() }
                            .thenByDescending { it.index },
                    )
                } else if (isLikedSongs) {
                    indexed
                } else {
                    indexed.reversed()
                }
            }
            PlaylistSortOption.OLDEST_ADDED -> {
                if (hasDistinctAddedDates) {
                    indexed.sortedWith(
                        compareBy<IndexedValue<Track>> { normalizeDateKey(it.value.addedAt) == null }
                            .thenBy { normalizeDateKey(it.value.addedAt).orEmpty() }
                            .thenBy { it.index },
                    )
                } else if (isLikedSongs) {
                    indexed.reversed()
                } else {
                    indexed
                }
            }
            PlaylistSortOption.TITLE_ASC -> indexed.sortedWith(
                compareBy<IndexedValue<Track>> { it.value.name.trim().isEmpty() }
                    .thenBy { nameSortKey(it.value.name) }
                    .thenBy { primaryArtistSortKey(it.value).orEmpty() }
                    .thenBy { it.index },
            )
            PlaylistSortOption.TITLE_DESC -> indexed.sortedWith(
                compareBy<IndexedValue<Track>> { it.value.name.trim().isEmpty() }
                    .thenByDescending { nameSortKey(it.value.name) }
                    .thenBy { primaryArtistSortKey(it.value).orEmpty() }
                    .thenBy { it.index },
            )
            PlaylistSortOption.ARTIST_ASC -> indexed.sortedWith(
                compareBy<IndexedValue<Track>> { primaryArtistSortKey(it.value) == null }
                    .thenBy { primaryArtistSortKey(it.value).orEmpty() }
                    .thenBy { nameSortKey(it.value.name) }
                    .thenBy { it.index },
            )
            PlaylistSortOption.ALBUM_ASC -> indexed.sortedWith(
                compareBy<IndexedValue<Track>> { it.value.albumName.trim().isEmpty() }
                    .thenBy { nameSortKey(it.value.albumName) }
                    .thenBy { nameSortKey(it.value.name) }
                    .thenBy { it.index },
            )
            PlaylistSortOption.DURATION_DESC -> indexed.sortedWith(
                compareByDescending<IndexedValue<Track>> { it.value.durationMs.coerceAtLeast(0L) }
                    .thenBy { nameSortKey(it.value.name) }
                    .thenBy { it.index },
            )
            PlaylistSortOption.DURATION_ASC -> indexed.sortedWith(
                compareBy<IndexedValue<Track>> { it.value.durationMs.coerceAtLeast(0L) }
                    .thenBy { nameSortKey(it.value.name) }
                    .thenBy { it.index },
            )
        }
        return sorted.map { it.value }.toList()
    }

    private fun primaryArtistSortKey(track: Track): String? =
        track.artists
            .firstOrNull { it.isNotBlank() }
            ?.let(::nameSortKey)
            ?.takeIf { it.isNotEmpty() }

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
