package com.spotify.expressive.domain.repository

import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import kotlinx.coroutines.flow.Flow

/** Zwischenstand der Suche nach allen eigenen und gemeinsamen Playlists mit einem Song. */
data class SongPlaylistSearch(
    val matches: List<Playlist> = emptyList(),
    val checkedCount: Int = 0,
    val totalCount: Int = 0,
    /** `null`, solange oder falls das nicht zu erfahren ist. */
    val isLiked: Boolean? = null,
    val isFinished: Boolean = false,
    /** Playlists, deren Inhalt nicht zu prüfen war; nur nach dem Ende aussagekräftig. */
    val uncheckedCount: Int = 0,
    val error: Throwable? = null,
)

/** Woran ein Song in einer Playlist wiedererkannt wurde. */
enum class PlaylistMatch {
    SAME_SONG,

    /** Dieselbe Aufnahme von einem anderen Album. */
    SAME_RECORDING,
}

/** Weiß, welche Songs in welcher Playlist stecken, und lädt dafür nur neue oder geänderte Playlists. */
interface PlaylistIndexRepository {
    /**
     * Prüft vor dem Hinzufügen, welche der [tracks] schon in der [playlist] sind (Position in der Liste → Grund).
     * Schlägt fehl, wenn sich der Inhalt nicht rechtzeitig prüfen lässt; das Hinzufügen soll dann trotzdem möglich sein.
     */
    suspend fun findExisting(playlist: Playlist, tracks: List<Track>): Result<Map<Int, PlaylistMatch>>

    /** IDs der [playlists], von denen ohne neue Abfrage bekannt ist, dass sie den [track] enthalten. */
    suspend fun knownPlaylistsWith(track: Track, playlists: List<Playlist>): Set<String>

    /** Durchsucht alle bearbeitbaren Playlists. Jede Meldung enthält alle bisherigen Treffer; Abbrechen beendet die Suche. */
    fun searchPlaylistsWith(track: Track): Flow<SongPlaylistSearch>
}
