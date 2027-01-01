package com.spotify.expressive.data.history

import kotlin.math.abs

/** Zwei Einträge desselben Songs, die näher beieinander beginnen, gelten als dieselbe Wiedergabe. */
internal const val SAME_PLAY_WINDOW_MS = 120_000L

/** So beginnen die Kennungen von Einträgen, die Spotify als „zuletzt gehört“ gemeldet hat; ihre Hörzeit ist geschätzt. */
internal const val SPOTIFY_RECORD_PREFIX = "sp_"

/**
 * Ergänzt den Hörverlauf [existing] um Einträge aus einer Sicherung, ohne etwas zu löschen oder doppelt aufzunehmen.
 *
 * Gleiche Kennung: derselbe Eintrag, der mit der längeren Hörzeit gewinnt. Andere Kennung, aber derselbe Song zur selben
 * Zeit: ebenfalls dieselbe Wiedergabe, eine gemessene Hörzeit ersetzt dann eine von Spotify geschätzte. Jeder vorhandene
 * Eintrag deckt dabei höchstens einen neuen ab, damit kurz hintereinander wiederholte Songs erhalten bleiben.
 */
internal fun mergeListeningHistory(
    existing: List<ListeningSessionRecord>,
    incoming: List<ListeningSessionRecord>,
): List<ListeningSessionRecord> {
    val merged = existing.associateByTo(LinkedHashMap()) { it.id }
    val incomingIds = incoming.mapTo(HashSet()) { it.id }
    val unmatched = existing.filterNot { it.id in incomingIds }.groupByTo(HashMap()) { it.uri }

    incoming.forEach { record ->
        val sameId = merged[record.id]
        val sameSong = unmatched[record.uri]
        val samePlay = sameSong
            ?.filter { abs(it.startedAtEpochMs - record.startedAtEpochMs) < SAME_PLAY_WINDOW_MS }
            ?.minByOrNull { abs(it.startedAtEpochMs - record.startedAtEpochMs) }
        when {
            sameId != null -> if (record.listenedMs > sameId.listenedMs) merged[record.id] = record
            samePlay != null -> {
                sameSong.remove(samePlay)
                if (samePlay.isEstimated && !record.isEstimated) {
                    merged.remove(samePlay.id)
                    merged[record.id] = record
                }
            }
            else -> merged[record.id] = record
        }
    }
    return merged.values.toList()
}

private val ListeningSessionRecord.isEstimated: Boolean get() = id.startsWith(SPOTIFY_RECORD_PREFIX)
