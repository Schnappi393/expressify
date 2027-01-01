package com.spotify.expressive.data.transfer

import androidx.compose.runtime.Immutable
import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.domain.model.Track
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.domain.transfer.MatchQuality
import com.spotify.expressive.domain.transfer.RatedTrack
import com.spotify.expressive.domain.transfer.SongReading
import com.spotify.expressive.domain.transfer.SongRequest
import com.spotify.expressive.domain.transfer.fieldQuery
import com.spotify.expressive.domain.transfer.freeQuery
import com.spotify.expressive.domain.transfer.isrcQuery
import com.spotify.expressive.domain.transfer.rankTracks
import com.spotify.expressive.ui.i18n.currentAppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/** @param suggestions Bestes zuerst. Auch bei [MatchQuality.NONE] gefüllt, falls Spotify überhaupt etwas geliefert hat. */
@Immutable
data class SongMatch(val quality: MatchQuality, val suggestions: List<Track>)

/**
 * Sucht die Songs einer Liste, einen nach dem anderen und mit so wenigen Anfragen wie möglich. Nicht für mehrere Songs
 * gleichzeitig gedacht.
 */
class SongFinder(
    private val library: LibraryRepository,
    private val pauseMs: Long = 250L,
    private val retryMs: Long = 1_200L,
) {
    private val answers = HashMap<String, List<Track>>()

    /** Wie oft in dieser Liste welche Deutung stimmte. Steht der Titel immer vorn, hilft das allen folgenden Zeilen. */
    private val provenReadings = HashMap<Int, Int>()
    private var hasAsked = false

    /** Scheitert nur, wenn Spotify nicht antwortet. Nichts gefunden zu haben, ist ein Ergebnis. */
    suspend fun find(request: SongRequest): Result<SongMatch> = try {
        Result.success(search(request))
    } catch (e: CancellationException) {
        // Bricht nicht der Aufrufer ab, sondern nur eine einzelne Anfrage, ist das ein gewöhnlicher Fehler
        currentCoroutineContext().ensureActive()
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(e)
    }

    private suspend fun search(request: SongRequest): SongMatch {
        val found = ArrayList<RatedTrack>()
        fun hasMatch() = found.any { it.quality != MatchQuality.NONE }

        request.isrc?.let { found += rated(request, ask(isrcQuery(it)), isSameRecording = true) }
        val readings = request.readings.withIndex().sortedByDescending { provenReadings[it.index] ?: 0 }.map { it.value }
        if (!hasMatch()) {
            readings.firstNotNullOfOrNull(::fieldQuery)?.let { found += rated(request, ask(it)) }
        }
        if (!hasMatch()) {
            freeWords(readings)?.let { found += rated(request, ask(it)) }
        }
        val best = found.sortedByDescending { it.score - it.quality.ordinal * QUALITY_STEP }.distinctBy { it.track.uri }
        val quality = best.firstOrNull()?.quality ?: MatchQuality.NONE
        if (quality == MatchQuality.SURE && request.readings.size > 1) {
            provenReadings.merge(request.readings.indexOf(best.first().reading), 1, Int::plus)
        }
        return SongMatch(quality, best.take(MAX_SUGGESTIONS).map { it.track })
    }

    /** Schreibweisen zu vergleichen kostet Zeit, die dem Hauptthread beim Zeichnen fehlen würde. */
    private suspend fun rated(request: SongRequest, tracks: List<Track>, isSameRecording: Boolean = false): List<RatedTrack> =
        withContext(Dispatchers.Default) { rankTracks(request, tracks, isSameRecording) }

    /** Eine Deutung ohne Künstler enthält die ganze Zeile. So wird aus „Stand by Me“ nicht „me stand“. */
    private fun freeWords(readings: List<SongReading>): String? =
        (readings.firstOrNull { it.artist.isEmpty() } ?: readings.firstOrNull())?.let(::freeQuery)?.ifEmpty { null }

    /** Sucht mit eigenen Worten und lässt Spotifys Reihenfolge, wie sie ist. */
    suspend fun searchByHand(words: String): Result<List<Track>> = library.searchTracks(words.trim().take(MAX_QUERY_LENGTH), MAX_SUGGESTIONS)

    private suspend fun ask(query: String): List<Track> {
        answers[query]?.let { return it }
        if (hasAsked) delay(pauseMs)
        hasAsked = true
        var result = request(query)
        if (result.isFailure && !QuotaManager.isQuotaExceeded) {
            delay(retryMs)
            result = request(query)
        }
        return result.getOrThrow().also { answers[query] = it }
    }

    private suspend fun request(query: String): Result<List<Track>> {
        if (QuotaManager.isQuotaExceeded) return Result.failure(UserMessageException(currentAppStrings.errRateLimit))
        return library.searchTracks(query, MAX_SUGGESTIONS).recoverCatching { error ->
            // Diese eine Anfrage versteht Spotify nicht. Die übrigen Songs sind davon nicht betroffen
            if (error is HttpException && error.code() in setOf(400, 404)) emptyList() else throw error
        }
    }

    private companion object {
        const val MAX_SUGGESTIONS = 10
        const val MAX_QUERY_LENGTH = 200

        /** Größer als jeder Abstand zwischen zwei Bewertungen, damit die Güte immer zuerst zählt. */
        const val QUALITY_STEP = 10
    }
}
