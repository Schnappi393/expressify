package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.domain.model.Playlist
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.model.songId
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistIndexRepository
import com.spotify.expressive.domain.repository.PlaylistMatch
import com.spotify.expressive.domain.repository.PlaylistTrackChangeEvent
import com.spotify.expressive.domain.repository.SongPlaylistSearch
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Inhaltsverzeichnis der Playlists. Geladen wird eine Playlist erst, wenn jemand nach ihr fragt, und danach nur
 * erneut, wenn sich ihr Stand (`snapshotId`) geändert hat; eigene Änderungen werden direkt übernommen.
 */
class CachedPlaylistIndexRepository(
    private val libraryRepository: LibraryRepository,
    directory: File,
    json: Json,
    private val scope: CoroutineScope,
    private val checkTimeoutMs: Long = 6_000L,
    /** Schont das Spotify-Limit: Eine Suche über viele Playlists verteilt ihre Abfragen. */
    private val searchPauseMs: Long = 250L,
) : PlaylistIndexRepository {

    private class RunningLoad {
        val changes = mutableListOf<PlaylistTrackChangeEvent>()
        var isOutdated = false
    }

    private val store = PlaylistContentsStore(directory, json)

    /** Alle Zugriffe auf [entries], [loading] und [store] laufen nacheinander über diesen Dispatcher. */
    private val confinement = Dispatchers.IO.limitedParallelism(1)
    private val entries = HashMap<String, PlaylistContents>()
    private val loading = HashMap<String, RunningLoad>()

    /** Dieselbe Playlist wird nie doppelt geladen. */
    private val loadLocks = ConcurrentHashMap<String, Mutex>()

    init {
        scope.launch {
            libraryRepository.playlistTrackEvents.collect { event -> withContext(confinement) { onTrackChanged(event) } }
        }
        scope.launch {
            libraryRepository.playlistChanges.collect { (playlistId, change) ->
                if (change.startsWith("batch_") || change.startsWith("dedupe_")) {
                    withContext(confinement) { forget(playlistId) }
                }
            }
        }
    }

    override suspend fun findExisting(playlist: Playlist, tracks: List<Track>): Result<Map<Int, PlaylistMatch>> {
        // Läuft bei großen Playlists nach dem Zeitlimit weiter, damit die nächste Prüfung sofort antwortet
        val check = scope.async { currentContents(playlist) }
        return try {
            val contents = withTimeoutOrNull(checkTimeoutMs) { check.await() }
                ?: throw IOException("Playlist ${playlist.id} nicht rechtzeitig geprüft")
            Result.success(
                withContext(Dispatchers.Default) {
                    tracks.withIndex()
                        .mapNotNull { (index, track) -> contents.reasonFor(track)?.let { index to it } }
                        .toMap()
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun knownPlaylistsWith(track: Track, playlists: List<Playlist>): Set<String> =
        withContext(confinement) {
            playlists
                .filter { playlist -> known(playlist)?.reasonFor(track) != null }
                .mapTo(HashSet()) { it.id }
        }

    override fun searchPlaylistsWith(track: Track): Flow<SongPlaylistSearch> = channelFlow {
        var state = SongPlaylistSearch()
        send(state)
        val liked = async {
            track.songId?.let { libraryRepository.isLikedOrUnknown(it) }
        }
        val list = editablePlaylists()
        val playlists = list.playlists
        var error = list.error
        val matchingIds = HashSet<String>()
        val checkedIds = HashSet<String>()

        fun addResult(playlist: Playlist, contents: PlaylistContents) {
            checkedIds += playlist.id
            if (contents.reasonFor(track) != null) matchingIds += playlist.id
        }

        suspend fun report() {
            state = state.copy(
                matches = playlists.filter { it.id in matchingIds },
                checkedCount = checkedIds.size,
                totalCount = playlists.size,
                isLiked = if (liked.isCompleted) liked.await() else null,
            )
            send(state)
        }

        withContext(confinement) {
            playlists.forEach { playlist -> known(playlist)?.let { addResult(playlist, it) } }
        }
        report()

        for (batch in playlists.filter { it.id !in checkedIds }.chunked(PARALLEL_LOADS)) {
            val failures = batch
                .map { playlist -> playlist to async { runCatchingUnlessCancelled { currentContents(playlist, searchPauseMs) } } }
                .mapNotNull { (playlist, contents) ->
                    contents.await().onSuccess { addResult(playlist, it) }.exceptionOrNull()
                }
            report()
            error = failures.firstOrNull() ?: error
            // Ohne Netz oder nach einem Limit scheitern auch alle weiteren Abfragen
            if (QuotaManager.isQuotaExceeded || failures.any { it is IOException }) break
            delay(searchPauseMs)
        }

        send(
            state.copy(
                isLiked = liked.await(),
                isFinished = true,
                uncheckedCount = playlists.size - checkedIds.size + list.missingCount,
                error = error,
            ),
        )
    }.flowOn(Dispatchers.Default)

    /** Nach dem Abmelden bleibt nichts vom bisherigen Konto zurück. */
    suspend fun clear() = withContext(confinement) {
        loading.values.forEach { it.isOutdated = true }
        entries.clear()
        store.clear()
    }

    /**
     * @param error warum die Liste unvollständig oder nicht mehr aktuell ist.
     * @param missingCount Playlists, die wegen der Obergrenze gar nicht erst in der Liste stehen.
     */
    private class EditablePlaylists(val playlists: List<Playlist>, val error: Throwable?, val missingCount: Int = 0)

    private suspend fun editablePlaylists(): EditablePlaylists {
        val currentUser = libraryRepository.currentUser()
        val user = currentUser.getOrNull()
        val first = libraryRepository.playlists(offset = 0, limit = PLAYLISTS_PER_PAGE)
            .getOrElse { return EditablePlaylists(emptyList(), error = it) }
        val all = first.items.toMutableList()
        var error = first.fallbackReason ?: currentUser.exceptionOrNull()
        var offset = first.nextOffset
        var total = first.total
        while (offset != null && all.size < MAX_PLAYLISTS) {
            val page = libraryRepository.playlists(offset = offset, limit = PLAYLISTS_PER_PAGE)
                .onFailure { error = it }
                .getOrNull() ?: break
            all += page.items
            total = page.total
            offset = page.nextOffset?.takeIf { it > offset }
        }
        return EditablePlaylists(
            playlists = all.distinctBy { it.id }.filter { it.isEditableBy(user?.id, user?.displayName) },
            error = error,
            missingCount = if (offset != null && error == null) (total - offset).coerceAtLeast(1) else 0,
        )
    }

    private suspend fun currentContents(playlist: Playlist, pauseMs: Long = 0L): PlaylistContents =
        loadLocks.getOrPut(playlist.id) { Mutex() }.withLock {
            withContext(confinement) { known(playlist) } ?: load(playlist, pauseMs)
        }

    private suspend fun load(playlist: Playlist, pauseMs: Long): PlaylistContents {
        val running = RunningLoad()
        withContext(confinement) { loading[playlist.id] = running }
        try {
            val loaded = fetch(playlist, pauseMs)
            return withContext(confinement) {
                val contents = running.changes.fold(loaded) { contents, event ->
                    if (!contents.isStateBefore(event)) running.isOutdated = true
                    contents.withChange(event)
                }
                // Fehlen Einträge, kam nur ein Teil der Playlist an: für diese Antwort gut genug, aber nicht zum Merken
                val isComplete = loaded.uris.size + loaded.hiddenCount >= playlist.trackCount
                if (isComplete && !running.isOutdated) save(playlist.id, contents)
                contents
            }
        } finally {
            withContext(NonCancellable + confinement) { loading.remove(playlist.id) }
        }
    }

    private suspend fun fetch(playlist: Playlist, pauseMs: Long): PlaylistContents {
        val uris = ArrayList<String>()
        val recordings = ArrayList<String>()
        val visitedOffsets = HashSet<Int>()
        var rawCount = 0
        var offset: Int? = 0
        while (offset != null && visitedOffsets.add(offset)) {
            if (QuotaManager.isQuotaExceeded) throw UserMessageException(currentAppStrings.errRateLimit)
            if (offset > 0) delay(pauseMs)
            val page = libraryRepository
                .playlistTracks(playlist.id, offset = offset, limit = TRACKS_PER_PAGE, forceRefresh = true)
                .getOrThrow()
            page.items.forEach { track ->
                uris += track.uri
                recordings += track.recordingKey().orEmpty()
            }
            rawCount += page.rawPageSize
            offset = page.nextOffset
        }
        return PlaylistContents(
            snapshotId = playlist.snapshotId.orEmpty(),
            uris = uris,
            recordings = recordings,
            hiddenCount = (rawCount - uris.size).coerceAtLeast(0),
        )
    }

    // Die folgenden Funktionen nur über [confinement] aufrufen

    private fun known(playlist: Playlist): PlaylistContents? = entry(playlist.id)?.takeIf { it.isCurrent(playlist) }

    private fun entry(playlistId: String): PlaylistContents? =
        entries[playlistId] ?: store.read(playlistId)?.also { entries[playlistId] = it }

    private fun save(playlistId: String, contents: PlaylistContents) {
        entries[playlistId] = contents
        store.write(playlistId, contents)
    }

    private fun onTrackChanged(event: PlaylistTrackChangeEvent) {
        loading[event.playlistId]?.changes?.add(event)
        val contents = entry(event.playlistId) ?: return
        if (contents.isStateBefore(event)) save(event.playlistId, contents.withChange(event)) else delete(event.playlistId)
    }

    private fun forget(playlistId: String) {
        loading[playlistId]?.isOutdated = true
        delete(playlistId)
    }

    private fun delete(playlistId: String) {
        entries.remove(playlistId)
        store.delete(playlistId)
    }

    private companion object {
        const val PARALLEL_LOADS = 2
        const val TRACKS_PER_PAGE = 100
        const val PLAYLISTS_PER_PAGE = 50
        const val MAX_PLAYLISTS = 500
    }
}

/** Wie [runCatching], reicht einen Abbruch aber weiter. */
private inline fun <T> runCatchingUnlessCancelled(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

/** Eine kleine Datei je Playlist; eine kaputte oder fehlende kostet nur ein erneutes Laden. */
internal class PlaylistContentsStore(private val directory: File, private val json: Json) {

    fun read(playlistId: String): PlaylistContents? {
        val file = fileFor(playlistId)?.takeIf { it.isFile } ?: return null
        return runCatching { json.decodeFromString<PlaylistContents>(file.readText()) }.getOrNull()
    }

    fun write(playlistId: String, contents: PlaylistContents) {
        val file = fileFor(playlistId) ?: return
        runCatching {
            directory.mkdirs()
            val draft = File(directory, "${file.name}.tmp")
            draft.writeText(json.encodeToString(contents))
            if (!draft.renameTo(file)) draft.delete()
        }
    }

    fun delete(playlistId: String) {
        fileFor(playlistId)?.delete()
    }

    fun clear() {
        directory.deleteRecursively()
    }

    private fun fileFor(playlistId: String): File? =
        playlistId.takeIf { SAFE_ID.matches(it) }?.let { File(directory, "$it.json") }

    private companion object {
        val SAFE_ID = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
