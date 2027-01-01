package com.spotify.expressive.data.history

import android.content.Context
import android.os.SystemClock
import com.spotify.expressive.domain.model.PlayerUiState
import com.spotify.expressive.domain.model.RecentPlayEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * Speichert jede gehörte Wiedergabe-Session lokal und absturzsicher als JSON
 * (`filesDir/listening_history_v1.json`) mit automatischer Deduplizierung bei Pause/Resume.
 */
class ListeningHistoryRepository(
    context: Context,
    private val json: Json,
    private val scope: CoroutineScope,
) {
    private val storageFile = File(context.applicationContext.filesDir, FILE_NAME)
    private val writeMutex = Mutex()
    private val historyLoaded = CompletableDeferred<Unit>()

    private val _sessions = MutableStateFlow<List<ListeningSessionRecord>>(emptyList())
    val sessions: StateFlow<List<ListeningSessionRecord>> = _sessions.asStateFlow()

    @Volatile
    private var activeRecord: ListeningSessionRecord? = null

    @Volatile
    private var lastTickRealtimeMs: Long = 0L

    @Volatile
    private var activeWasPlaying: Boolean = false

    @Volatile
    private var lastPersistedAtRealtimeMs: Long = 0L

    private var lastWrittenRecords: List<ListeningSessionRecord>? = null

    init {
        scope.launch(Dispatchers.IO) {
            val loaded = loadFromDisk()
            // Während des Ladens bereits erfasste Sessions behalten statt sie zu überschreiben
            _sessions.update { current ->
                if (current.isEmpty()) loaded else pruneRecords((current + loaded).distinctBy { it.id })
            }
            historyLoaded.complete(Unit)
        }
    }

    /**
     * Wird bei Zustandswechseln und zyklisch während aktiver Wiedergabe aufgerufen.
     * Pause/Resume desselben Songs erhöht denselben Eintrag ohne Doppelzählung.
     */
    fun onPlaybackSnapshot(state: PlayerUiState) {
        val nowRealtime = SystemClock.elapsedRealtime()
        val currentUri = state.trackUri?.takeIf { it.isNotBlank() }

        synchronized(this) {
            val active = activeRecord
            if (active != null && activeWasPlaying && lastTickRealtimeMs > 0L) {
                val delta = (nowRealtime - lastTickRealtimeMs).coerceIn(0L, MAX_SINGLE_DELTA_MS)
                val maxDur = active.durationMs.takeIf { it > 0L }?.let { it * 2L } ?: Long.MAX_VALUE
                activeRecord = active.copy(listenedMs = (active.listenedMs + delta).coerceAtMost(maxDur))
            }
            lastTickRealtimeMs = nowRealtime

            if (currentUri == null || state.title.isBlank()) {
                flushActiveIfQualifiedLocked(clear = true)
                activeWasPlaying = false
                return
            }

            if (activeRecord?.uri != currentUri) {
                flushActiveIfQualifiedLocked(clear = true)
                activeRecord = ListeningSessionRecord(
                    id = UUID.randomUUID().toString(),
                    trackId = state.trackId ?: currentUri.substringAfterLast(':'),
                    uri = currentUri,
                    title = state.title,
                    artist = state.artist,
                    albumName = state.album,
                    imageUrl = state.coverUrl,
                    durationMs = state.duration.coerceAtLeast(0L),
                    listenedMs = 0L,
                    startedAtEpochMs = System.currentTimeMillis(),
                    isPodcast = state.isPodcastEpisode,
                )
                activeWasPlaying = state.isPlaying
                return
            }

            // Gleicher Track: fehlende Metadaten (z. B. Cover/Dauer) nachtragen
            activeRecord = activeRecord?.let { rec ->
                rec.copy(
                    imageUrl = rec.imageUrl ?: state.coverUrl,
                    durationMs = if (rec.durationMs <= 0L) state.duration.coerceAtLeast(0L) else rec.durationMs,
                )
            }
            activeWasPlaying = state.isPlaying

            val qualified = (activeRecord?.listenedMs ?: 0L) >= MIN_QUALIFIED_LISTEN_MS
            if (qualified && (!state.isPlaying || nowRealtime - lastPersistedAtRealtimeMs >= PERIODIC_FLUSH_INTERVAL_MS)) {
                lastPersistedAtRealtimeMs = nowRealtime
                flushActiveIfQualifiedLocked(clear = false)
            }
        }
    }

    /**
     * Übernimmt deduplizierte Spotify-Recently-Played-Einträge als Startbasis,
     * sodass Statistiken und Wochenrückblick sofort realistische Daten zeigen.
     */
    fun mergeSpotifyRecentPlays(entries: List<RecentPlayEntry>) {
        if (entries.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            historyLoaded.await()
            val current = _sessions.value.toMutableList()
            val additions = mutableListOf<ListeningSessionRecord>()
            entries.forEach { entry ->
                val playedEpoch = runCatching { Instant.parse(entry.playedAtIso).toEpochMilli() }.getOrNull()
                    ?: return@forEach
                val alreadyTracked = current.any { existing ->
                    existing.uri == entry.track.uri &&
                        kotlin.math.abs(existing.startedAtEpochMs - playedEpoch) < SAME_PLAY_WINDOW_MS
                }
                if (!alreadyTracked) {
                    val safeListenMs = entry.track.durationMs.coerceIn(30_000L, 600_000L)
                    val record =
                        ListeningSessionRecord(
                            id = "$SPOTIFY_RECORD_PREFIX${entry.track.id}_$playedEpoch",
                            trackId = entry.track.id,
                            uri = entry.track.uri,
                            title = entry.track.name,
                            artist = entry.track.artistLine,
                            albumName = entry.track.albumName,
                            imageUrl = entry.track.imageUrl,
                            durationMs = entry.track.durationMs,
                            listenedMs = safeListenMs,
                            startedAtEpochMs = playedEpoch,
                            isPodcast = entry.track.uri.startsWith("spotify:episode:"),
                        )
                    current.add(record)
                    additions.add(record)
                }
            }
            if (additions.isNotEmpty()) {
                _sessions.update { latest -> pruneRecords((latest + additions).distinctBy { it.id }) }
                saveToDisk()
            }
        }
    }

    /** Gespeicherter Verlauf, sobald er beim App-Start gelesen ist. */
    suspend fun loadedSessions(): List<ListeningSessionRecord> {
        historyLoaded.await()
        return _sessions.value
    }

    /**
     * Ergänzt den Verlauf um Einträge aus einer Sicherung und liefert die Zahl der neuen.
     * Gilt erst, wenn die Datei geschrieben ist: Scheitert das, wirft der Aufruf und der Verlauf bleibt unverändert.
     */
    suspend fun mergeBackup(records: List<ListeningSessionRecord>): Int = withContext(Dispatchers.IO) {
        historyLoaded.await()
        writeMutex.withLock {
            val before = _sessions.value
            val merged = pruneRecords(mergeListeningHistory(before, records))
            writeRecords(merged)
            // Kam währenddessen ein neuer Eintrag dazu, bleibt er erhalten; sein eigener Speicherauftrag wartet schon
            _sessions.update { current ->
                if (current === before) merged else pruneRecords(mergeListeningHistory(current, records))
            }
            val knownIds = before.mapTo(HashSet()) { it.id }
            merged.count { it.id !in knownIds }
        }
    }

    private fun flushActiveIfQualifiedLocked(clear: Boolean) {
        val snapshot = activeRecord
        if (clear) {
            activeRecord = null
        }
        if (snapshot == null || snapshot.listenedMs < MIN_QUALIFIED_LISTEN_MS) return

        // Atomar, damit ein gleichzeitiges Laden oder Abgleichen des Verlaufs keine Einträge verliert
        _sessions.update { current ->
            val updated = current.toMutableList()
            val existingIdx = updated.indexOfFirst { it.id == snapshot.id }
            if (existingIdx >= 0) {
                updated[existingIdx] = snapshot
            } else {
                updated.add(0, snapshot)
            }
            pruneRecords(updated)
        }
        scope.launch(Dispatchers.IO) { saveToDisk() }
    }

    private fun pruneRecords(records: List<ListeningSessionRecord>): List<ListeningSessionRecord> {
        val cutoffEpochMs = System.currentTimeMillis() - MAX_RETENTION_DAYS * 86_400_000L
        return records
            .filter { it.startedAtEpochMs >= cutoffEpochMs }
            .sortedByDescending { it.startedAtEpochMs }
            .take(MAX_RECORDS)
    }

    private fun loadFromDisk(): List<ListeningSessionRecord> = runCatching {
        if (!storageFile.exists()) return emptyList()
        val raw = storageFile.readText(Charsets.UTF_8)
        if (raw.isBlank()) return emptyList()
        pruneRecords(json.decodeFromString<List<ListeningSessionRecord>>(raw))
    }.getOrDefault(emptyList())

    /** Schreibt immer den neuesten Stand; so kann ein überholter Schreibauftrag nie neuere Daten ersetzen. */
    private suspend fun saveToDisk() {
        historyLoaded.await()
        writeMutex.withLock {
            val records = _sessions.value
            if (records === lastWrittenRecords) return
            runCatching { writeRecords(records) }
        }
    }

    /** Nur mit [writeMutex] aufrufen. Wirft, wenn das Schreiben scheitert; der nächste Speicherversuch schreibt dann auf jeden Fall. */
    private fun writeRecords(records: List<ListeningSessionRecord>) {
        lastWrittenRecords = null
        val tmp = File(storageFile.parentFile, "$FILE_NAME.tmp")
        tmp.writeText(json.encodeToString(records), Charsets.UTF_8)
        if (!tmp.renameTo(storageFile)) {
            storageFile.writeText(json.encodeToString(records), Charsets.UTF_8)
            tmp.delete()
        }
        lastWrittenRecords = records
    }

    private companion object {
        const val FILE_NAME = "listening_history_v1.json"
        const val MIN_QUALIFIED_LISTEN_MS = 15_000L
        const val MAX_SINGLE_DELTA_MS = 120_000L
        const val PERIODIC_FLUSH_INTERVAL_MS = 60_000L
        const val MAX_RETENTION_DAYS = 180L
        const val MAX_RECORDS = 3_000
    }
}
