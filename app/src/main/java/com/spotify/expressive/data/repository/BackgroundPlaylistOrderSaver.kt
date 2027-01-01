package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.PlaylistOrderPlan
import com.spotify.expressive.domain.repository.LibraryRepository
import com.spotify.expressive.domain.repository.PlaylistOrderResult
import com.spotify.expressive.domain.repository.PlaylistOrderRun
import com.spotify.expressive.domain.repository.PlaylistOrderSaver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Speichert Reihenfolgen im app-weiten [scope]: Drehen und Verlassen der Seite unterbrechen den Lauf nicht. */
class BackgroundPlaylistOrderSaver(
    private val libraryRepository: LibraryRepository,
    private val scope: CoroutineScope,
    private val onSaved: (playlistId: String) -> Unit,
) : PlaylistOrderSaver {

    private class Unfinished(val playlistId: String, val orderName: String, val target: List<String?>)

    private val _run = MutableStateFlow<PlaylistOrderRun?>(null)
    override val run: StateFlow<PlaylistOrderRun?> = _run.asStateFlow()

    private var job: Job? = null
    private var unfinished: Unfinished? = null

    @Synchronized
    override fun start(plan: PlaylistOrderPlan, playlistName: String, orderName: String): Boolean {
        // Ein angehaltener Lauf beendet erst noch seinen letzten Schritt
        if (job?.isCompleted == false) return false
        val started = PlaylistOrderRun(plan.playlistId, playlistName, doneSteps = 0, totalSteps = plan.moves.size)
        _run.value = started
        // Sofort beginnen, damit auch ein Abbruch direkt nach dem Start sein Ergebnis meldet
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val result = try {
                libraryRepository.savePlaylistOrder(plan) { done, total ->
                    updateRun(started.id) { it.copy(doneSteps = done, totalSteps = total) }
                }.fold(onSuccess = { PlaylistOrderResult.Saved }, onFailure = { PlaylistOrderResult.Failed(it) })
            } catch (_: CancellationException) {
                PlaylistOrderResult.Stopped
            }
            finish(started.id, result, Unfinished(plan.playlistId, orderName, plan.targetUris))
        }
        return true
    }

    @Synchronized
    private fun finish(runId: Long, result: PlaylistOrderResult, attempt: Unfinished) {
        val run = _run.value?.takeIf { it.id == runId } ?: return // inzwischen abgemeldet
        if (result == PlaylistOrderResult.Saved) {
            unfinished = null
            onSaved(run.playlistId)
        } else if (run.doneSteps > 0) {
            unfinished = attempt
        }
        updateRun(runId) { it.copy(result = result) }
    }

    private fun updateRun(runId: Long, change: (PlaylistOrderRun) -> PlaylistOrderRun) {
        _run.update { run -> if (run?.id == runId) change(run) else run }
    }

    @Synchronized
    override fun stop() {
        val run = _run.value?.takeIf { it.result == null } ?: return
        updateRun(run.id) { it.copy(isStopping = true) }
        job?.cancel()
    }

    override fun dismiss(run: PlaylistOrderRun) {
        _run.update { current -> if (current?.id == run.id && current.result != null) null else current }
    }

    @Synchronized
    override fun unfinishedTarget(playlistId: String, orderName: String): List<String?>? =
        unfinished?.takeIf { it.playlistId == playlistId && it.orderName == orderName }?.target

    /** Nach dem Abmelden bleibt nichts vom bisherigen Konto zurück. */
    @Synchronized
    fun clear() {
        job?.cancel()
        _run.value = null
        unfinished = null
    }
}
