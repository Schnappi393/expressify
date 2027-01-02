package com.spotify.expressive.data.blocklist

import com.spotify.expressive.data.repository.recordingKey
import com.spotify.expressive.domain.model.BlockCandidate
import com.spotify.expressive.domain.model.BlockMatch
import com.spotify.expressive.domain.model.BlockedEntry
import com.spotify.expressive.domain.model.BlockedKind
import com.spotify.expressive.domain.model.Blocklist
import com.spotify.expressive.domain.model.PlayerArtistRef
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.songId

/** Die Künstler des Songs, mit ID, soweit die Quelle sie mitgeliefert hat. */
val Track.artistRefs: List<PlayerArtistRef>
    get() {
        val ids = artistIds.takeIf { it.size == artists.size }
        return artists.mapIndexed { index, name -> PlayerArtistRef(id = ids?.get(index).orEmpty(), name = name) }
    }

/** Derselbe Song mit den Künstlern aus [known]: Der Player nennt sie einzeln und mit ID, sein Song nur als Text. */
fun Track.withArtists(known: List<PlayerArtistRef>): Track =
    if (known.isEmpty() || known.any { it.name.isBlank() }) {
        this
    } else {
        copy(artists = known.map { it.name }, artistIds = known.map { it.id })
    }

fun Track.blockCandidate(): BlockCandidate = BlockCandidate(songId, artistRefs) { recordingKey() }

/** Ein Song, von dem nicht mehr als die Adresse und vielleicht Titel und Künstler bekannt sind. */
fun blockCandidateOf(uri: String, title: String = "", artists: List<PlayerArtistRef> = emptyList()): BlockCandidate = Track(
    id = uri.substringAfterLast(':'),
    uri = uri,
    name = title,
    artists = emptyList(),
    albumName = "",
    albumUri = null,
    imageUrl = null,
    durationMs = 0L,
).withArtists(artists).blockCandidate()

fun Track.toBlockedEntry(nowMs: Long, untilMs: Long?): BlockedEntry? {
    val id = songId ?: return null
    return BlockedEntry(
        kind = BlockedKind.SONG,
        id = id,
        name = name,
        artists = artists,
        imageUrl = imageUrl,
        recording = recordingKey(),
        blockedAtMs = nowMs,
        untilMs = untilMs,
    )
}

/** Fehlt die ID eines Künstlers, zählt sein Name: Für jeden Song einer Liste nachzufragen wären zu viele Abfragen. */
fun Blocklist.blocks(track: Track): Boolean = !isEmpty && match(track.blockCandidate()) != BlockMatch.NONE

class PlayableTracks(val tracks: List<Track>, val startIndex: Int)

/**
 * Nimmt die gesperrten Songs aus einer Liste, die Expressify selbst zusammenstellt.
 *
 * @param isStartChosen Der Nutzer hat genau den Song an [startIndex] angetippt; dann bleibt er drin.
 */
fun Blocklist.playable(tracks: List<Track>, startIndex: Int, isStartChosen: Boolean): PlayableTracks {
    val start = startIndex.coerceIn(0, maxOf(tracks.lastIndex, 0))
    if (isEmpty) return PlayableTracks(tracks, start)
    val isKept = tracks.mapIndexed { index, track -> (isStartChosen && index == start) || !blocks(track) }
    if (isKept.all { it }) return PlayableTracks(tracks, start)
    val kept = tracks.filterIndexed { index, _ -> isKept[index] }
    val keptBefore = isKept.take(start).count { it }
    // Kommt ab dem Start nichts Spielbares mehr, geht es vorn los
    return PlayableTracks(kept, if (keptBefore < kept.size) keptBefore else 0)
}
