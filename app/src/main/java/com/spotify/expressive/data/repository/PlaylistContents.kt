package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.PlaylistMatch
import com.spotify.expressive.domain.repository.PlaylistTrackChangeEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Inhaltsverzeichnis einer Playlist: genug, um einen Song darin wiederzufinden. */
@Serializable
data class PlaylistContents(
    /** Stand, für den der Inhalt vollständig geladen wurde. */
    val snapshotId: String = "",
    val uris: List<String> = emptyList(),
    /** Zu jeder URI der [recordingKey]; leer, wenn Titel oder Künstler fehlen. */
    val recordings: List<String> = emptyList(),
    /** Einträge, die die App nicht zeigt, zum Beispiel lokale Dateien. */
    val hiddenCount: Int = 0,
    /** Stand nach der letzten eigenen Änderung. */
    val ownSnapshotId: String? = null,
    /** Spotify hat weniger Einträge geliefert, als die Playlist hat. */
    @Transient val isPartial: Boolean = false,
) {
    private val uriSet by lazy { uris.toHashSet() }
    private val recordingSet by lazy { recordings.toHashSet().apply { remove("") } }

    /**
     * Gilt der Inhalt noch? Nach einer eigenen Änderung nur, wenn auch die Anzahl stimmt: Sonst hat kurz zuvor
     * jemand anderes die Playlist geändert, und dessen Songs fehlen hier.
     */
    fun isCurrent(playlist: Playlist): Boolean {
        val current = playlist.snapshotId
        if (current.isNullOrBlank()) return false
        return current == snapshotId || (current == ownSnapshotId && playlist.trackCount == uris.size + hiddenCount)
    }

    /**
     * Beschreibt dieser Inhalt die Playlist direkt vor der eigenen Änderung? Sonst hat sie dazwischen jemand anderes
     * geändert, und das Ergebnis sähe aktuell aus, ohne es zu sein. Ein unbekannter Stand zählt als „nein“.
     */
    fun isStateBefore(event: PlaylistTrackChangeEvent): Boolean {
        val previous = event.previousSnapshotId
        return !previous.isNullOrBlank() && (previous == snapshotId || previous == ownSnapshotId)
    }

    fun reasonFor(track: Track): PlaylistMatch? = when {
        track.uri in uriSet -> PlaylistMatch.SAME_SONG
        track.recordingKey()?.let { it in recordingSet } == true -> PlaylistMatch.SAME_RECORDING
        else -> null
    }

    /** Übernimmt eine eigene Änderung. Spotify entfernt immer alle Kopien eines Songs. */
    fun withChange(event: PlaylistTrackChangeEvent): PlaylistContents {
        if (event.added) {
            return copy(
                uris = uris + event.trackUri,
                recordings = recordings + event.track?.recordingKey().orEmpty(),
                ownSnapshotId = event.snapshotId,
            )
        }
        val kept = uris.indices.filter { uris[it] != event.trackUri }
        return copy(
            uris = kept.map { uris[it] },
            recordings = kept.map { recordings.getOrElse(it) { "" } },
            ownSnapshotId = event.snapshotId,
        )
    }
}

/** Die Songs, die nach der Prüfung wirklich neu sind; mehrfach ausgewählte nur einmal. */
fun newTracks(tracks: List<Track>, existing: Map<Int, PlaylistMatch>): List<Track> =
    tracks.filterIndexed { index, _ -> index !in existing }.distinctBy { it.uri }
