package com.spotify.expressive.domain.repository

import com.spotify.expressive.domain.model.PlaylistOrderPlan
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicLong

/** Ein Lauf, der die Reihenfolge einer Playlist in Spotify speichert. */
data class PlaylistOrderRun(
    val playlistId: String,
    val playlistName: String,
    val doneSteps: Int,
    val totalSteps: Int,
    val isStopping: Boolean = false,
    /** `null`, solange der Lauf nicht zu Ende ist. */
    val result: PlaylistOrderResult? = null,
    val id: Long = nextRunId.incrementAndGet(),
)

private val nextRunId = AtomicLong()

sealed interface PlaylistOrderResult {
    data object Saved : PlaylistOrderResult

    /** Auf Wunsch angehalten. */
    data object Stopped : PlaylistOrderResult
    data class Failed(val error: Throwable) : PlaylistOrderResult
}

/** Speichert die Reihenfolge einer Playlist in Spotify, egal welche Seite gerade offen ist. Es läuft immer nur eine. */
interface PlaylistOrderSaver {
    /** Der laufende oder zuletzt beendete Lauf, bis sein Ergebnis mit [dismiss] erledigt ist. */
    val run: StateFlow<PlaylistOrderRun?>

    /** @return `false`, wenn noch ein anderer Lauf unterwegs ist. */
    fun start(plan: PlaylistOrderPlan, playlistName: String, orderName: String): Boolean

    /** Hält nach dem laufenden Schritt an. */
    fun stop()

    fun dismiss(run: PlaylistOrderRun)

    /** Ziel des zuletzt angehaltenen Laufs, damit ein neuer mit derselben Sortierung genau dort weitermacht. */
    fun unfinishedTarget(playlistId: String, orderName: String): List<String?>?
}
