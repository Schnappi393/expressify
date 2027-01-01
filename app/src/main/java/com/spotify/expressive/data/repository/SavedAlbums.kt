package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.Page
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** [total] ist Spotifys Anzahl beim letzten vollständigen Abgleich; `null`, wenn sich seitdem etwas geändert hat. */
internal data class SavedAlbumList(val albums: List<Album> = emptyList(), val total: Int? = null)

/**
 * Die gespeicherten Alben des Nutzers, zuletzt gespeicherte zuerst. Sie stehen sofort aus dem Zwischenspeicher bereit
 * und werden danach seitenweise mit Spotify abgeglichen. Eigene Änderungen gelten sofort, auch gegenüber einer
 * Antwort, die noch den Stand davor zeigt.
 */
internal class SavedAlbums(
    private val loadPage: suspend (offset: Int) -> Page<Album>,
    private val readCache: () -> SavedAlbumList,
    private val writeCache: (SavedAlbumList) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class OwnChange(val album: Album, val saved: Boolean, val at: Long)

    private val _albums = MutableStateFlow(emptyList<Album>())
    val albums: StateFlow<List<Album>> = _albums.asStateFlow()

    private val loading = Mutex()

    // Alles Weitere nur unter dem Monitor dieses Objekts
    private val ownChanges = LinkedHashMap<String, OwnChange>()
    private var changeCount = 0
    private var session = 0
    private var total: Int? = null
    private var comparedAt: Long? = null
    private var isRestored = false

    suspend fun restore() = loading.withLock { restoreOnce() }

    /**
     * Lädt neu, wenn der letzte Abgleich älter als [FRESH_MS] ist. Zeigt schon die erste Seite, dass sich nichts
     * geändert hat, bleibt es bei einer Abfrage; mit [force] werden immer alle Seiten geladen.
     *
     * @return ob die Liste jetzt frisch mit Spotify abgeglichen ist.
     */
    suspend fun refresh(force: Boolean): Boolean = loading.withLock {
        restoreOnce()
        val startSession: Int
        val startChanges: Int
        val known: List<Album>
        val knownTotal: Int?
        synchronized(this) {
            if (!force && comparedAt?.let { now() - it in 0 until FRESH_MS } == true) return@withLock false
            startSession = session
            startChanges = changeCount
            known = _albums.value
            knownTotal = total
        }

        val first = loadPage(0)
        val isUnchanged = !force && knownTotal == first.total && first.items.isPageOf(known)
        if (isUnchanged) {
            synchronized(this) {
                if (session != startSession) return@withLock false
                comparedAt = now()
            }
            return@withLock true
        }

        val loaded = first.items.toMutableList()
        var next = first.nextOffset
        while (next != null && loaded.size < MAX_ALBUMS) {
            // Bis alles da ist, bleibt der bekannte Rest stehen, damit die Liste nicht kurz schrumpft
            show(startSession, loaded + known)
            val page = loadPage(next)
            if (page.rawPageSize == 0) break
            loaded += page.items
            next = page.nextOffset?.takeIf { it > (next ?: 0) }
        }
        synchronized(this) {
            if (session != startSession) return@withLock false
            _albums.value = withOwnChanges(loaded.distinctBy { it.id })
            total = first.total.takeIf { changeCount == startChanges }
            comparedAt = now()
        }
        save()
        true
    }

    /**
     * Was von [states] (Album-ID → gespeichert) der Liste widerspricht, mit dem Stand der Liste. Endet sie am Höchstwert
     * [MAX_ALBUMS], sagt das Fehlen eines Albums nichts aus.
     */
    fun corrected(states: Map<String, Boolean>): Map<String, Boolean> {
        val savedIds = albums.value.mapTo(HashSet()) { it.id }
        return states.filter { (id, saved) -> if (saved) id !in savedIds && savedIds.size < MAX_ALBUMS else id in savedIds }
            .mapValues { (_, saved) -> !saved }
    }

    /** Übernimmt eine eigene Änderung sofort. Das Ergebnis nimmt sie zurück, falls Spotify sie nicht annimmt. */
    fun apply(album: Album, saved: Boolean): () -> Unit {
        val startSession: Int
        val before = synchronized(this) {
            startSession = session
            val previous = _albums.value
            ownChanges.remove(album.id)
            ownChanges[album.id] = OwnChange(album, saved, now())
            noteChange()
            _albums.value = withOwnChanges(previous)
            previous
        }
        save()
        return { undo(startSession, album.id, before) }
    }

    private fun undo(startSession: Int, albumId: String, before: List<Album>) {
        synchronized(this) {
            // Inzwischen abgemeldet: Das Album gehört zum alten Konto
            if (session != startSession) return
            ownChanges.remove(albumId)
            noteChange()
            val position = before.indexOfFirst { it.id == albumId }
            val others = _albums.value.filter { it.id != albumId }
            _albums.value = if (position < 0) {
                others
            } else {
                others.toMutableList().apply { add(position.coerceAtMost(size), before[position]) }
            }
        }
        save()
    }

    /** Nach dem Abmelden: Die Alben gehören zum Konto und dürfen nicht in ein anderes übergehen. */
    fun clear() {
        synchronized(this) {
            session++
            isRestored = true
            ownChanges.clear()
            total = null
            comparedAt = null
            _albums.value = emptyList()
        }
        save()
    }

    private fun restoreOnce() {
        val startSession = synchronized(this) {
            if (isRestored) return
            session
        }
        val cached = readCache()
        synchronized(this) {
            if (session != startSession) return
            isRestored = true
            if (changeCount == 0) total = cached.total
            _albums.value = withOwnChanges(cached.albums)
        }
    }

    /** Zeigt einen Zwischenstand. Bricht das Laden danach ab, gilt er nicht als abgeglichen. */
    private fun show(startSession: Int, albums: List<Album>) = synchronized(this) {
        if (session != startSession) return@synchronized
        _albums.value = withOwnChanges(albums.distinctBy { it.id })
        total = null
        comparedAt = null
    }

    private fun noteChange() {
        changeCount++
        total = null
    }

    private fun withOwnChanges(albums: List<Album>): List<Album> {
        val time = now()
        ownChanges.values.removeAll { time - it.at > OWN_CHANGE_MS }
        if (ownChanges.isEmpty()) return albums
        val ids = albums.mapTo(HashSet()) { it.id }
        val added = ownChanges.values.filter { it.saved && it.album.id !in ids }.map { it.album }.reversed()
        return added + albums.filter { ownChanges[it.id]?.saved != false }
    }

    private fun List<Album>.isPageOf(known: List<Album>): Boolean =
        size <= known.size && indices.all { this[it].id == known[it].id }

    /** Vor dem ersten Lesen wird nichts geschrieben, sonst ginge der alte Bestand verloren. */
    private fun save() = synchronized(writeCache) {
        val list = synchronized(this) { if (isRestored) SavedAlbumList(_albums.value, total) else null }
        if (list != null) writeCache(list)
    }

    private companion object {
        const val FRESH_MS = 60_000L

        /** So lange darf eine Antwort von Spotify einer eigenen Änderung noch hinterherhinken. */
        const val OWN_CHANGE_MS = 120_000L
        const val MAX_ALBUMS = 500
    }
}
