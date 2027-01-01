package com.spotify.expressive.data.repository

import androidx.compose.runtime.Immutable
import com.spotify.expressive.domain.model.Track
import java.util.Locale

enum class DuplicateReason {
    EXACT_URI,
    SAME_TITLE_AND_ARTIST,
}

@Immutable
data class DuplicateTrackOccurrence(
    val index: Int,
    val track: Track,
    val firstOccurrenceIndex: Int,
    val reason: DuplicateReason,
)

private val DUPLICATE_NORMALIZE_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
private val DUPLICATE_MULTI_SPACE_REGEX = Regex("\\s+")

private fun normalizeDuplicateToken(raw: String): String =
    raw.lowercase(Locale.ROOT)
        .replace(DUPLICATE_NORMALIZE_REGEX, " ")
        .replace(DUPLICATE_MULTI_SPACE_REGEX, " ")
        .trim()

/** Titel + Hauptkünstler ohne Satzzeichen: erkennt dieselbe Aufnahme auch auf einem anderen Album. */
fun Track.recordingKey(): String? {
    val title = normalizeDuplicateToken(name)
    val primaryArtist = normalizeDuplicateToken(artists.firstOrNull().orEmpty())
    return if (title.isNotEmpty() && primaryArtist.isNotEmpty()) "$title||$primaryArtist" else null
}

/**
 * Findet alle doppelten Einträge in einer Playlist (nach exakter URI oder normalisiertem Titel + Hauptkünstler).
 * Das jeweils erste Vorkommen bleibt immer unberührt; nur spätere Duplikate werden zurückgegeben.
 */
fun findPlaylistDuplicates(tracks: List<Track>): List<DuplicateTrackOccurrence> {
    if (tracks.size < 2) return emptyList()
    val firstIndexByUri = HashMap<String, Int>(tracks.size)
    val firstIndexBySignature = HashMap<String, Int>(tracks.size)
    val duplicates = mutableListOf<DuplicateTrackOccurrence>()

    tracks.forEachIndexed { index, track ->
        val uriKey = track.uri.trim().lowercase(Locale.ROOT)
        val signatureKey = track.recordingKey()

        val existingUriIndex = if (uriKey.isNotEmpty()) firstIndexByUri[uriKey] else null
        val existingSigIndex = if (signatureKey != null) firstIndexBySignature[signatureKey] else null

        when {
            existingUriIndex != null -> {
                duplicates.add(
                    DuplicateTrackOccurrence(
                        index = index,
                        track = track,
                        firstOccurrenceIndex = existingUriIndex,
                        reason = DuplicateReason.EXACT_URI,
                    ),
                )
            }

            existingSigIndex != null -> {
                duplicates.add(
                    DuplicateTrackOccurrence(
                        index = index,
                        track = track,
                        firstOccurrenceIndex = existingSigIndex,
                        reason = DuplicateReason.SAME_TITLE_AND_ARTIST,
                    ),
                )
                if (uriKey.isNotEmpty()) {
                    firstIndexByUri.putIfAbsent(uriKey, index)
                }
            }

            else -> {
                if (uriKey.isNotEmpty()) {
                    firstIndexByUri[uriKey] = index
                }
                if (signatureKey != null) {
                    firstIndexBySignature[signatureKey] = index
                }
            }
        }
    }

    return duplicates
}

/**
 * Berechnet den `insert_before`-Parameter der Spotify Web API beim Verschieben eines Eintrags
 * von [fromIndex] an die finale Zielposition [toIndex].
 */
fun computeSpotifyInsertBefore(fromIndex: Int, toIndex: Int): Int =
    if (fromIndex < toIndex) toIndex + 1 else toIndex

/**
 * Positionen der ausgewählten Zeilen in der Playlist. Kommt ein Song mehrfach vor, wird möglichst genau die
 * angetippte Zeile getroffen und jede Kopie höchstens einmal vergeben.
 */
fun playlistPositionsOf(tracks: List<Track>, selected: List<Track>): List<Int> {
    val positionsById = tracks.indices.groupBy { tracks[it].id }
    val used = HashSet<Int>()
    return selected.mapNotNull { track ->
        val free = positionsById[track.id].orEmpty().filter { it !in used }
        (free.firstOrNull { tracks[it] === track } ?: free.firstOrNull())?.also(used::add)
    }.sorted()
}

/**
 * Welche entfernten Einträge „Rückgängig“ wieder einfügen muss. [remaining] zählt die Kopien, die beim Entfernen
 * stehen blieben; was inzwischen schon zurück ist, wird nicht doppelt eingefügt.
 */
fun entriesToRestore(
    current: List<Track>,
    removed: List<Pair<Int, Track>>,
    remaining: Map<String, Int>,
): List<Pair<Int, Track>> {
    val present = current.groupingBy { it.id }.eachCount()
    return removed.groupBy { it.second.id }.flatMap { (id, entries) ->
        val alreadyBack = ((present[id] ?: 0) - (remaining[id] ?: 0)).coerceAtLeast(0)
        entries.dropLast(alreadyBack.coerceAtMost(entries.size))
    }.sortedBy { it.first }
}
