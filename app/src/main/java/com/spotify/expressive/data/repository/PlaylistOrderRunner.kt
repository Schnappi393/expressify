package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.domain.model.BlockMove
import com.spotify.expressive.domain.model.PlaylistArrangement
import com.spotify.expressive.domain.model.PlaylistOrderPlan
import com.spotify.expressive.domain.model.orderTowards
import com.spotify.expressive.domain.model.planBlockMoves
import com.spotify.expressive.domain.repository.PlaylistChangedException
import com.spotify.expressive.domain.repository.UserMessageException
import com.spotify.expressive.ui.i18n.currentAppStrings
import com.spotify.expressive.ui.i18n.playlistCareTexts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink
import retrofit2.HttpException

/**
 * Führt einen [PlaylistOrderPlan] Schritt für Schritt aus. Es wird nur verschoben, nie gelöscht: Wo immer es aufhört,
 * ist höchstens ein Teil sortiert und jeder Song noch da.
 */
internal class PlaylistOrderRunner(
    private val loadSnapshot: suspend () -> String?,
    private val loadArrangement: suspend () -> PlaylistArrangement,
    /** Verschiebt einen Block und nennt den neuen Stand der Playlist. */
    private val send: suspend (move: BlockMove, snapshotId: String?) -> String?,
    private val stepPauseMs: Long = 300L,
    private val checkPauseMs: Long = 2_000L,
) {
    /** Ab jetzt kann die Playlist anders aussehen als vorher. */
    var hasStarted = false
        private set
    var snapshotId: String? = null
        private set

    /** @return die fertige Anordnung, möglichst frisch von Spotify. */
    suspend fun run(plan: PlaylistOrderPlan, onStep: (done: Int, total: Int) -> Unit): PlaylistArrangement {
        snapshotId = confirmUnchanged(plan.arrangement)
        val target = plan.targetUris
        val remaining = ArrayDeque(plan.moves)
        var done = 0
        var mayRecalculate = true
        while (remaining.isNotEmpty()) {
            if (hasStarted) delay(stepPauseMs)
            currentCoroutineContext().ensureActive()
            if (QuotaManager.isQuotaExceeded) throw UserMessageException(currentAppStrings.errRateLimit)
            try {
                hasStarted = true
                // Abbrechen wartet den laufenden Schritt ab, sonst bliebe unklar, ob er noch gewirkt hat
                snapshotId = withContext(NonCancellable) { send(remaining.first(), snapshotId) }
                remaining.removeFirst()
                done++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!e.leavesOutcomeOpen()) throw e
                // Kann gewirkt haben und zählt deshalb mit, bis nachgesehen ist
                onStep(done + 1, done + remaining.size)
                if (!mayRecalculate) throw e
                mayRecalculate = false
                // Nie blind wiederholen: erst nachsehen, dann vom jetzigen Stand aus neu rechnen
                delay(checkPauseMs)
                val current = loadArrangement()
                val order = orderTowards(current.uris, target) ?: throw playlistChanged()
                val moves = planBlockMoves(order)
                if (moves.size < remaining.size) done++
                snapshotId = current.snapshotId
                remaining.clear()
                remaining.addAll(moves)
            }
            onStep(done, done + remaining.size)
        }
        return withContext(NonCancellable) { confirmSaved(plan) }.also { snapshotId = it.snapshotId }
    }

    /** Der Plan gilt nur für genau die Anordnung, aus der er berechnet wurde. */
    private suspend fun confirmUnchanged(planned: PlaylistArrangement): String? {
        val snapshot = loadSnapshot()
        if (snapshot != null && snapshot == planned.snapshotId) return snapshot
        val current = loadArrangement()
        if (current.uris != planned.uris) throw playlistChanged()
        return current.snapshotId
    }

    /** Kurz nach einer Änderung liefert Spotify manchmal noch den alten Stand, deshalb mehrere Versuche. */
    private suspend fun confirmSaved(plan: PlaylistOrderPlan): PlaylistArrangement {
        repeat(CONFIRM_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(checkPauseMs)
            val current = try {
                loadArrangement()
            } catch (_: Exception) {
                // Spotify hat jeden Schritt bestätigt, nur das Nachsehen klappt gerade nicht
                return PlaylistArrangement(plan.order.map { plan.arrangement.entries[it] }, snapshotId)
            }
            if (current.uris == plan.targetUris) return current
        }
        throw playlistChanged()
    }

    private companion object {
        const val CONFIRM_ATTEMPTS = 3
    }
}

internal fun playlistChanged() = PlaylistChangedException(currentAppStrings.playlistCareTexts.playlistChanged)

/** Nur eine klare Absage von Spotify heißt, dass nichts passiert ist. Nach allem anderen kann die Änderung gewirkt haben. */
internal fun Exception.leavesOutcomeOpen(): Boolean = this !is HttpException || code() == 408 || code() >= 500

/** OkHttp schickt eine Anfrage nach einem Verbindungsabbruch sonst von sich aus noch einmal. */
internal fun RequestBody.sentOnce(): RequestBody = object : RequestBody() {
    override fun contentType(): MediaType? = this@sentOnce.contentType()
    override fun contentLength(): Long = this@sentOnce.contentLength()
    override fun isOneShot(): Boolean = true
    override fun writeTo(sink: BufferedSink) = this@sentOnce.writeTo(sink)
}
