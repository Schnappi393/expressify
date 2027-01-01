package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import com.spotify.expressive.domain.model.LoadedPlaylist
import com.spotify.expressive.domain.model.PlaylistVersion
import com.spotify.expressive.domain.model.PlaylistVersionComparer
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistCopy
import com.spotify.expressive.domain.repository.PlaylistVersionRepository
import com.spotify.expressive.domain.repository.TrackTransfer
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistVersionTexts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Speichert frühere Playlist-Stände auf dem Gerät und holt daraus Songs zurück. */
class LocalPlaylistVersionRepository(
    private val libraryRepository: LibraryRepository,
    directory: File,
    json: Json,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Verteilt die Abfragen bei großen Playlists. */
    private val pauseMs: Long = 200L,
    private val settleMs: Long = SETTLE_MS,
) : PlaylistVersionRepository {

    private val store = PlaylistVersionStore(directory, json)

    /** Alle Zugriffe auf [store] und [clearedAt] laufen nacheinander über diesen Dispatcher. */
    private val confinement = Dispatchers.IO.limitedParallelism(1)
    private var clearedAt = 0L
    private val revision = MutableStateFlow(0)

    /** Je Playlist läuft nur eine Wiederherstellung; eine zweite vergleicht erst, wenn die erste fertig ist. */
    private val transferLocks = ConcurrentHashMap<String, Mutex>()

    /** Bestätigte Songs je Playlist. Spotify liefert noch eine Weile Antworten, in denen sie fehlen. */
    private val justAdded = ConcurrentHashMap<String, Map<String, Long>>()

    /** Wann zuletzt offenblieb, ob ein Paket angekommen ist. */
    private val unclearSince = ConcurrentHashMap<String, Long>()

    init {
        scope.launch {
            libraryRepository.playlistChanges.collect { (playlistId, change) ->
                if (change.startsWith("-") || change.startsWith("batch_remove") || change.startsWith("dedupe")) {
                    justAdded.remove(playlistId)
                }
            }
        }
    }

    override suspend fun remember(loaded: LoadedPlaylist) {
        val accountId = loaded.accountId?.takeIf { it.isNotBlank() } ?: return
        if (!loaded.isComplete) return
        // Auch wenn die Seite gerade geschlossen wird. Ein Fehler hier darf das Laden der Playlist nicht abbrechen
        scope.async(confinement) {
            runCatching { record(loaded, accountId) }
                .onFailure { DiagnosticsLogger.logWarn(LogCategory.SYSTEM, "Playlist-Stand nicht gespeichert", throwable = it) }
        }.await()
    }

    private fun record(loaded: LoadedPlaylist, accountId: String) {
        if (loaded.startedAt <= clearedAt) return
        store.openFor(accountId)
        val playlistId = loaded.playlist.id
        val now = clock()
        val updated = (store.read(playlistId) ?: StoredPlaylistVersions()).withVersion(loaded, savedAt = now)
        if (updated == null) {
            store.markUsed(playlistId, now)
        } else {
            store.write(playlistId, updated)
            revision.update { it + 1 }
        }
    }

    override fun versions(playlistId: String): Flow<List<PlaylistVersion>> =
        revision.map { withContext(confinement) { runCatching { store.read(playlistId) }.getOrNull()?.toDomain().orEmpty() } }

    override suspend fun addMissingTracks(playlistId: String, version: PlaylistVersion): Result<TrackTransfer> = runToEnd {
        transferLocks.getOrPut(playlistId) { Mutex() }.withLock {
            awaitClearAnswer(playlistId)
            val today = loadWhole(playlistId)
            remember(today)
            val known = recentlyAdded(playlistId)
            val missing = PlaylistVersionComparer(today.tracks).compare(version).missing.filter { it.uri !in known }
            transfer(playlistId, missing)
        }
    }

    override suspend fun createPlaylistFrom(version: PlaylistVersion, name: String): Result<PlaylistCopy> = runToEnd {
        val created = libraryRepository.createPlaylist(name = name, isPublic = false).getOrThrow()
        val transfer = transfer(created.id, version.tracks)
        PlaylistCopy(created.copy(trackCount = transfer.addedCount), transfer)
    }

    /** Nach dem Abmelden bleibt nichts vom bisherigen Konto zurück. */
    override suspend fun clear() {
        withContext(NonCancellable + confinement) {
            clearedAt = clock()
            store.clear()
            justAdded.clear()
            unclearSince.clear()
            revision.update { it + 1 }
        }
    }

    private suspend fun <T> runToEnd(block: suspend () -> T): Result<T> = scope.async(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }.await()

    /** Lädt die Playlist frisch. Wirft, wenn auch nur eine Seite fehlt: Ein Vergleich mit einem Teil ergäbe Doppelte. */
    private suspend fun loadWhole(playlistId: String): LoadedPlaylist {
        val startedAt = clock()
        val accountId = libraryRepository.currentUser().getOrNull()?.id
        val playlist = libraryRepository.playlist(playlistId, forceRefresh = true).getOrThrow()
        val tracks = ArrayList<Track>()
        val visitedOffsets = HashSet<Int>()
        var receivedCount = 0
        var reportedCount = playlist.trackCount
        var hasGaps = false
        var offset: Int? = 0
        while (offset != null && visitedOffsets.add(offset)) {
            if (QuotaManager.isQuotaExceeded) throw UserMessageException(currentAppStrings.errRateLimit)
            if (offset > 0) delay(pauseMs)
            val page = libraryRepository
                .playlistTracks(playlistId, offset = offset, limit = TRACKS_PER_PAGE, forceRefresh = true)
                .getOrThrow()
            tracks += page.items
            receivedCount = offset + page.rawPageSize
            reportedCount = maxOf(reportedCount, page.total)
            hasGaps = hasGaps || page.fallbackReason != null
            offset = page.nextOffset
        }
        val loaded = LoadedPlaylist(
            playlist = playlist,
            tracks = tracks,
            receivedCount = receivedCount,
            reportedCount = reportedCount,
            hasGaps = hasGaps || offset != null,
            accountId = accountId,
            startedAt = startedAt,
        )
        if (!loaded.isComplete) throw UserMessageException(currentAppStrings.playlistVersionTexts.notLoadedCompletely)
        return loaded
    }

    /** Hängt die Songs paketweise an und zählt nur, was Spotify bestätigt hat. */
    private suspend fun transfer(playlistId: String, tracks: List<Track>): TrackTransfer {
        val waiting = ArrayDeque(tracks.chunked(TRACKS_PER_REQUEST))
        var addedCount = 0
        var rejectedCount = 0
        var refusals = 0
        while (waiting.isNotEmpty()) {
            val batch = waiting.removeFirst()
            val error = libraryRepository.addTracksToPlaylistBatch(playlistId, batch).exceptionOrNull()
            if (error == null) {
                addedCount += batch.size
                noteAdded(playlistId, batch)
            } else if (error.isRefusal && refusals < MAX_REFUSALS) {
                // Ein einziger ungültiger Song lässt Spotify das ganze Paket ablehnen: teilen, bis nur er übrig bleibt
                refusals++
                if (batch.size == 1) {
                    rejectedCount++
                } else {
                    val half = batch.size / 2
                    waiting.addFirst(batch.drop(half))
                    waiting.addFirst(batch.take(half))
                }
            } else {
                // Ob ein Paket ohne Antwort angekommen ist, weiß niemand; ein zweiter Versuch könnte alles verdoppeln
                if (error.isUnclear) unclearSince[playlistId] = clock()
                return TrackTransfer(tracks.size, addedCount, rejectedCount, error)
            }
            if (waiting.isNotEmpty()) delay(pauseMs)
        }
        return TrackTransfer(tracks.size, addedCount, rejectedCount)
    }

    private val Throwable.isRefusal: Boolean get() = this is HttpException && code() in REFUSAL_CODES

    /** Auch nach einem Serverfehler kann das Paket angekommen sein. */
    private val Throwable.isUnclear: Boolean get() = this is IOException || (this is HttpException && code() >= 500)

    private fun noteAdded(playlistId: String, tracks: List<Track>) {
        val now = clock()
        justAdded.merge(playlistId, tracks.associate { it.uri to now }) { before, added -> before + added }
    }

    private fun recentlyAdded(playlistId: String): Set<String> {
        val limit = clock() - JUST_ADDED_MS
        return justAdded[playlistId].orEmpty().filterValues { it >= limit }.keys
    }

    /** Erst nach einer kurzen Wartezeit zeigt Spotify verlässlich, ob das letzte Paket noch angekommen ist. */
    private suspend fun awaitClearAnswer(playlistId: String) {
        val since = unclearSince[playlistId] ?: return
        delay((since + settleMs - clock()).coerceIn(0L, settleMs))
        unclearSince.remove(playlistId, since)
    }

    private companion object {
        const val TRACKS_PER_PAGE = 100

        /** Passt in eine einzige Anfrage, damit feststeht, welche Songs angekommen sind. */
        const val TRACKS_PER_REQUEST = 90
        const val MAX_REFUSALS = 60
        const val SETTLE_MS = 15_000L
        const val JUST_ADDED_MS = 90_000L
        val REFUSAL_CODES = setOf(400, 404)
    }
}
