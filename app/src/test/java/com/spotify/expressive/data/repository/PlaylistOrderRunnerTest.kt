package com.spotify.expressive.data.repository

import com.spotify.expressive.data.api.QuotaManager
import com.spotify.expressive.domain.model.BlockMove
import com.spotify.expressive.domain.model.PlaylistArrangement
import com.spotify.expressive.domain.model.PlaylistEntry
import com.spotify.expressive.domain.model.PlaylistOrderPlan
import com.spotify.expressive.domain.model.moved
import com.spotify.expressive.domain.model.planPlaylistOrder
import com.spotify.expressive.domain.repository.PlaylistChangedException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class PlaylistOrderRunnerTest {

    /** Eine Playlist bei Spotify; jede Änderung ergibt einen neuen Stand. */
    private class Server(var uris: List<String?>) {
        var version = 1
        var loads = 0
        val snapshots = mutableListOf<String?>()
        var beforeMove: suspend (number: Int) -> Unit = {}
        var afterMove: suspend (number: Int) -> Unit = {}
        var onLoad: (number: Int) -> List<String?>? = { null }

        val arrangement get() = PlaylistArrangement(uris.map { PlaylistEntry(it) }, "stand$version")

        fun change(to: List<String?>) {
            uris = to
            version++
        }

        suspend fun send(move: BlockMove, snapshotId: String?): String {
            snapshots += snapshotId
            val number = snapshots.size
            beforeMove(number)
            change(uris.moved(move))
            afterMove(number)
            return "stand$version"
        }

        fun load(): PlaylistArrangement {
            loads++
            return onLoad(loads)?.let { old -> PlaylistArrangement(old.map { PlaylistEntry(it) }, "veraltet") } ?: arrangement
        }
    }

    private val server = Server(listOf("a", "b", "c", "d", "e", "f"))
    private val original = server.uris
    private val steps = mutableListOf<Pair<Int, Int>>()
    private val runner = PlaylistOrderRunner(
        loadSnapshot = { "stand${server.version}" },
        loadArrangement = { server.load() },
        send = { move, snapshotId -> server.send(move, snapshotId) },
        stepPauseMs = 1L,
        checkPauseMs = 1L,
    )

    private fun reversed(): PlaylistOrderPlan = planPlaylistOrder("p", server.arrangement, server.uris.indices.reversed().toList())

    private fun failureOf(plan: PlaylistOrderPlan): Throwable? = runBlocking {
        runCatching { runner.run(plan) { done, total -> steps += done to total } }.exceptionOrNull()
    }

    @Before
    @After
    fun clearQuota() = QuotaManager.clear()

    @Test
    fun everyStepBuildsOnTheAnswerToTheLastOne() {
        val plan = reversed()
        assertEquals(null, failureOf(plan))
        assertEquals(original.reversed(), server.uris)
        assertEquals(List(5) { "stand${it + 1}" }, server.snapshots)
        assertEquals(List(5) { it + 1 to 5 }, steps)
        assertEquals("stand6", runner.snapshotId)
        assertEquals("nur zur Kontrolle am Ende", 1, server.loads)
    }

    @Test
    fun changedPlaylistIsLeftAlone() {
        val plan = reversed()
        server.change(original + "neu")
        assertTrue(failureOf(plan) is PlaylistChangedException)
        assertEquals(original + "neu", server.uris)
        assertFalse(runner.hasStarted)
    }

    @Test
    fun newSnapshotWithTheSameSongsIsNoObstacle() {
        val plan = reversed()
        server.version = 7 // etwa nach dem Umbenennen
        assertEquals(null, failureOf(plan))
        assertEquals(original.reversed(), server.uris)
        assertEquals("stand7", server.snapshots.first())
    }

    @Test
    fun lostAnswerIsNotTakenForALostStep() {
        val plan = reversed()
        server.afterMove = { if (it == 2) throw IOException("Antwort verloren") }
        assertEquals(null, failureOf(plan))
        assertEquals(original.reversed(), server.uris)
        assertEquals("kein Schritt doppelt", 5, server.snapshots.size)
        assertEquals("nach dem Nachsehen geht es mit dem neuen Stand weiter", "stand3", server.snapshots[2])
        assertEquals(5 to 5, steps.last())
    }

    @Test
    fun lostStepIsCalculatedAgain() {
        val plan = reversed()
        server.beforeMove = { if (it == 2) throw IOException("nie angekommen") }
        assertEquals(null, failureOf(plan))
        assertEquals(original.reversed(), server.uris)
        assertEquals(6, server.snapshots.size)
        assertEquals(5 to 5, steps.last())
    }

    @Test
    fun secondLossStopsWithoutLosingASong() {
        val plan = reversed()
        server.afterMove = { if (it == 2) throw IOException("Antwort verloren") }
        server.beforeMove = { if (it == 4) throw IOException("nie angekommen") }
        assertTrue(failureOf(plan) is IOException)
        assertEquals(4, server.snapshots.size)
        assertEquals(original.toSet(), server.uris.toSet())
        assertEquals(original.size, server.uris.size)
        assertTrue("zählt als begonnen", steps.last().first > 0)
    }

    @Test
    fun playlistChangedElsewhereDuringTheRunIsLeftAlone() {
        val plan = reversed()
        server.beforeMove = {
            if (it == 2) {
                server.change(server.uris - "c")
                throw IOException("nie angekommen")
            }
        }
        assertTrue(failureOf(plan) is PlaylistChangedException)
        assertEquals(2, server.snapshots.size)
    }

    @Test
    fun refusalStopsAtOnce() {
        val plan = reversed()
        val refusal = HttpException(Response.error<Any>(403, "{}".toResponseBody()))
        server.beforeMove = { if (it == 2) throw refusal }
        assertSame(refusal, failureOf(plan))
        assertEquals(2, server.snapshots.size)
        assertEquals("nur der erste Schritt zählt", 1 to 5, steps.last())
        assertEquals(0, server.loads)
    }

    @Test
    fun exhaustedQuotaStopsBeforeTheNextStep() {
        val plan = reversed()
        server.afterMove = { if (it == 2) QuotaManager.markQuotaExceeded(60) }
        assertTrue(failureOf(plan) != null)
        assertEquals(2, server.snapshots.size)
    }

    @Test
    fun cancellingWaitsForTheRunningStep() = runBlocking {
        val plan = reversed()
        val isRunning = CompletableDeferred<Unit>()
        val mayFinish = CompletableDeferred<Unit>()
        server.beforeMove = {
            if (it == 2) {
                isRunning.complete(Unit)
                mayFinish.await()
            }
        }
        val job = launch { runner.run(plan) { done, total -> steps += done to total } }
        isRunning.await()
        launch { job.cancelAndJoin() }
        mayFinish.complete(Unit)
        job.join()
        assertTrue(job.isCancelled)
        assertEquals("der laufende Schritt noch, keiner danach", 2, server.snapshots.size)
        assertEquals("stand3", runner.snapshotId)
    }

    @Test
    fun outdatedAnswerAfterTheLastStepIsCheckedAgain() {
        val plan = reversed()
        server.onLoad = { if (it == 1) original else null }
        assertEquals(null, failureOf(plan))
        assertEquals(2, server.loads)
    }

    @Test
    fun finishedOrderCountsEvenIfItCannotBeCheckedAnymore() = runBlocking {
        val plan = reversed()
        server.onLoad = { throw IOException("offline") }
        val saved = runner.run(plan) { _, _ -> }
        assertEquals(original.reversed(), saved.uris)
        assertEquals("stand6", saved.snapshotId)
    }
}
