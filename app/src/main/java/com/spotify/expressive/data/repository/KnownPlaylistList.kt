package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Playlist
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Setzt aus den Seiten, die irgendwo in der App geladen werden, die ganze Playlist-Liste zusammen. Fragt selbst nichts ab. */
internal class KnownPlaylistList {
    private val _playlists = MutableStateFlow<List<Playlist>?>(null)

    /** `null`, bis [restore] den gemerkten Stand gebracht hat. */
    val playlists: StateFlow<List<Playlist>?> = _playlists.asStateFlow()

    private var known = emptyList<Playlist>()
    private var isRestored = false

    /** Die Liste ist seit dem Start der App einmal ganz geladen oder geleert worden, der gemerkte Stand also überholt. */
    private var isConfirmed = false

    /** Seiten seit dem letzten Laden von vorn und wo es weitergeht. Nur ein Durchgang ohne Lücke zeigt, was es nicht mehr gibt. */
    private var walked = emptyList<Playlist>()
    private var walkOffset: Int? = null

    /** Der Stand vom letzten Mal. Was seitdem schon geladen wurde, ist neuer. */
    @Synchronized
    fun restore(stored: List<Playlist>) {
        isRestored = true
        if (!isConfirmed) known = known.followedBy(stored)
        publish()
    }

    /** Die erste Seite nach einer Änderung in der App, zum Beispiel einem neuen Namen. */
    @Synchronized
    fun setFirstPage(items: List<Playlist>) {
        known = items.followedBy(known)
        // Auch im laufenden Durchgang, sonst fiele eine gerade angelegte Playlist an dessen Ende wieder heraus
        walked = items.followedBy(walked)
        publish()
    }

    /** Eine gerade von Spotify geladene Seite; [nextOffset] ist `null` bei der letzten. */
    @Synchronized
    fun addPage(offset: Int, items: List<Playlist>, nextOffset: Int?) {
        if (offset == 0 || offset == walkOffset) {
            walked = if (offset == 0) items else walked.followedBy(items)
            walkOffset = nextOffset
            if (nextOffset == null) isConfirmed = true
            // Was noch fehlt, kann weiter nach hinten gerutscht sein. Erst am Ende steht fest, dass es weg ist
            known = if (nextOffset == null) walked else walked.followedBy(known)
        } else {
            val newer = items.associateBy { it.id }
            known = known.map { newer[it.id] ?: it }.followedBy(items)
        }
        publish()
    }

    /** Neuer Stand einer einzelnen Playlist, falls sie in der Liste steht. */
    fun refresh(playlist: Playlist) = change(playlist.id) { playlist }

    fun rename(playlistId: String, name: String) = change(playlistId) { it.copy(name = name) }

    @Synchronized
    private fun change(playlistId: String, transform: (Playlist) -> Playlist) {
        known = known.map { if (it.id == playlistId) transform(it) else it }
        walked = walked.map { if (it.id == playlistId) transform(it) else it }
        publish()
    }

    @Synchronized
    fun remove(playlistId: String) {
        known = known.filterNot { it.id == playlistId }
        walked = walked.filterNot { it.id == playlistId }
        // Bei Spotify rückt nun alles einen Platz vor. Die nächste Seite überspringt also eine Playlist, die es noch gibt
        walkOffset = null
        publish()
    }

    @Synchronized
    fun clear() {
        known = emptyList()
        walked = emptyList()
        walkOffset = null
        isConfirmed = true
        publish()
    }

    private fun publish() {
        if (isRestored) _playlists.value = known
    }

    private fun List<Playlist>.followedBy(others: List<Playlist>) = (this + others).distinctBy { it.id }
}
