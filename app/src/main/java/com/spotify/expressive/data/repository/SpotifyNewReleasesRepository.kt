package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.data.api.SpotifyApiService
import com.spotify.expressive.domain.model.Album
import com.spotify.expressive.domain.model.NewReleasesState
import com.spotify.expressive.domain.repository.AuthState
import com.spotify.expressive.domain.repository.NewReleasesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import java.time.LocalDate

/** Die beiden nötigen Abfragen, getrennt vom Ablauf, damit der sich ohne Netz testen lässt. */
internal interface NewReleasesSource {
    /** Eine Seite gefolgter Künstler-IDs und die Marke für die nächste Seite (`null` auf der letzten). */
    suspend fun followedArtists(after: String?): Pair<List<String>, String?>

    /** Die neuesten Veröffentlichungen einer Gruppe (`album` oder `single`). */
    suspend fun latestReleases(artistId: String, group: String): List<Album>
}

internal class SpotifyNewReleasesSource(private val api: SpotifyApiService) : NewReleasesSource {

    override suspend fun followedArtists(after: String?): Pair<List<String>, String?> {
        val page = api.getFollowedArtists(after = after).artists ?: throw IOException("Antwort ohne Künstlerliste")
        val ids = page.items.mapNotNull { it.id }
        return ids to (page.cursors?.after ?: ids.lastOrNull()).takeIf { page.next != null }
    }

    override suspend fun latestReleases(artistId: String, group: String): List<Album> =
        api.getArtistAlbums(artistId = artistId, includeGroups = group, limit = MAX_LIMIT)
            .items
            .mapNotNull { it?.toDomain() }
            // Zurückgezogene Veröffentlichungen liefert Spotify ohne Namen
            .filter { it.name.isNotBlank() }

    private companion object {
        /** Mehr erlaubt Spotify bei diesem Endpunkt nicht. */
        const val MAX_LIMIT = 10
    }
}

/**
 * Fragt gefolgte Künstler nacheinander ab und speichert jedes Ergebnis sofort, damit ein Abbruch nichts verliert. Was fällig
 * und was neu ist, entscheidet [NewReleasesState].
 */
internal class SpotifyNewReleasesRepository(
    private val source: NewReleasesSource,
    private val store: NewReleasesStore,
    private val authState: StateFlow<AuthState>,
    followChanges: Flow<Pair<String, Boolean>>,
    notificationsEnabled: Flow<Boolean>,
    scope: CoroutineScope,
    private val onNewReleases: (List<Album>) -> Unit,
    private val log: (String) -> Unit,
    private val isQuotaExceeded: () -> Boolean = { QuotaManager.isQuotaExceeded },
    private val now: () -> Long = System::currentTimeMillis,
    private val today: () -> LocalDate = LocalDate::now,
    private val requestGapMs: Long = 250L,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : NewReleasesRepository {

    private val _releases = MutableStateFlow<List<Album>>(emptyList())
    override val releases: StateFlow<List<Album>> = _releases.asStateFlow()

    /** Startseite und Hintergrundprüfung fragen nie gleichzeitig ab. */
    private val checkMutex = Mutex()

    private val stateMutex = Mutex()
    private var state: NewReleasesState? = null

    /** In dieser Sitzung geänderte Follows mit Zeitpunkt; die Liste von Spotify kennt sie manchmal erst kurz danach. */
    private val recentFollowChanges = mutableMapOf<String, Pair<Boolean, Long>>()

    init {
        scope.launch(io) { current() }
        scope.launch(io) {
            followChanges.collect { (artistId, followed) ->
                change {
                    recentFollowChanges[artistId] = followed to now()
                    it.withFollowChange(artistId, followed)
                }
            }
        }
        scope.launch(io) {
            notificationsEnabled.collect { enabled -> change { it.withNotifications(enabled, today()) } }
        }
        scope.launch(io) {
            authState.collect { auth ->
                if (auth != AuthState.LoggedOut) return@collect
                change {
                    recentFollowChanges.clear()
                    NewReleasesState(notifySince = it.notifySince)
                }
            }
        }
    }

    override suspend fun checkNext(maxArtists: Int): Result<Boolean> = withContext(io) {
        checkMutex.withLock {
            try {
                Result.success(checkArtists(maxArtists))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Neuerscheinungen: Prüfung unterbrochen (${(e as? HttpException)?.code() ?: e.javaClass.simpleName})")
                Result.failure(e)
            }
        }
    }

    private suspend fun checkArtists(maxArtists: Int): Boolean {
        if (!mayRequest(current())) return false
        if (current().isFollowListOutdated(now())) loadFollowedArtists()
        repeat(maxArtists) {
            val artistId = current().nextArtistToCheck(now()) ?: return false
            if (!mayRequest(current())) return false
            checkArtist(artistId)
        }
        return current().nextArtistToCheck(now()) != null
    }

    private fun mayRequest(current: NewReleasesState): Boolean =
        authState.value == AuthState.LoggedIn && !isQuotaExceeded() && !current.isPaused(now())

    private suspend fun loadFollowedArtists() {
        val startedAt = now()
        val ids = LinkedHashSet<String>()
        var after: String? = null
        do {
            val (page, next) = request { source.followedArtists(after) }
            // Eine Seite ohne Neues beendet die Schleife, auch wenn Spotify eine weitere nennt
            after = next.takeIf { ids.addAll(page) }
        } while (after != null)
        change { current ->
            recentFollowChanges.values.removeAll { (_, changedAt) -> startedAt - changedAt > FOLLOW_SYNC_MS }
            recentFollowChanges.forEach { (artistId, change) ->
                if (change.first) ids.add(artistId) else ids.remove(artistId)
            }
            if (authState.value == AuthState.LoggedIn) current.withFollowedArtists(ids.toList(), now()) else current
        }
    }

    private suspend fun checkArtist(artistId: String) {
        // Getrennte Abfragen: Zusammen kämen zuerst alle Alben, und neue Singles lägen hinter der Grenze von 10 Einträgen
        val found = try {
            request { source.latestReleases(artistId, "single") } + request { source.latestReleases(artistId, "album") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val code = (e as? HttpException)?.code()
            if (e is IOException || code == 401 || code == 429) throw e
            // Ein einzelner Künstler ohne brauchbare Antwort darf die übrigen nicht aufhalten
            change { it.afterFailedCheck(artistId, now()) }
            if (code != null && (code == 403 || code >= 500)) throw e
            return
        }
        var news = emptyList<Album>()
        change { current ->
            val (next, reported) = current.afterCheck(artistId, found, today(), now())
            news = reported
            next
        }
        // Erst nach dem Speichern, damit nach einem Absturz nichts zweimal gemeldet wird
        if (news.isNotEmpty() && authState.value == AuthState.LoggedIn) onNewReleases(news)
    }

    /** Einzelne Abfrage mit Abstand zur vorigen; meldet Spotify eine Sperre, ruhen alle weiteren Prüfungen so lange. */
    private suspend fun <T> request(block: suspend () -> T): T {
        delay(requestGapMs)
        try {
            return block()
        } catch (e: HttpException) {
            when (e.code()) {
                429 -> {
                    val seconds = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: DEFAULT_RETRY_AFTER_S
                    change { it.pausedFor(seconds * 1000L, now()) }
                }
                403 -> change { it.pausedFor(FORBIDDEN_PAUSE_MS, now()) }
            }
            throw e
        }
    }

    /** Frischt nebenbei die Anzeige auf, denn an einem neuen Tag gilt anderes als erschienen. */
    private suspend fun current(): NewReleasesState = change { it }

    /** Einzige Stelle, die den Zustand ändert: lädt ihn beim ersten Mal, speichert Änderungen und aktualisiert die Anzeige. */
    private suspend fun change(transform: (NewReleasesState) -> NewReleasesState): NewReleasesState = stateMutex.withLock {
        val before = state ?: store.load()
        val after = transform(before)
        state = after
        if (after != before) store.save(after)
        _releases.value = after.visibleReleases(today())
        after
    }

    private companion object {
        const val DEFAULT_RETRY_AFTER_S = 60L
        const val FORBIDDEN_PAUSE_MS = 60L * 60L * 1000L
        const val FOLLOW_SYNC_MS = 10L * 60L * 1000L
    }
}
