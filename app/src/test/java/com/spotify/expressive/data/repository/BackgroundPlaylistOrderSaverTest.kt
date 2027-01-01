package com.spotify.expressive.data.repository

import com.spotify.expressive.domain.model.PlaylistArrangement
import com.spotify.expressive.domain.model.PlaylistEntry
import com.spotify.expressive.domain.model.planPlaylistOrder
import com.spotify.expressive.domain.repository.PlaylistOrderResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class BackgroundPlaylistOrderSaverTest {

    private val library = FakeLibraryRepository()
    private val saved = mutableListOf<String>()

    // Ohne eigenen Thread läuft alles sofort weiter, sobald es kann
    private val saver = BackgroundPlaylistOrderSaver(library, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)) { saved += it }
    private val plan = planPlaylistOrder("p", PlaylistArrangement(listOf("a", "b", "c").map { PlaylistEntry(it) }), listOf(2, 1, 0))

    private fun start() = saver.start(plan, "Mix", orderName = "TITLE_ASC")
    private val run get() = saver.run.value

    @Test
    fun progressAndResultAreReported() {
        val mayFinish = CompletableDeferred<Unit>()
        library.onSaveOrder = { _, onStep ->
            onStep(1, 2)
            mayFinish.await()
            onStep(2, 2)
            Result.success(Unit)
        }
        assertTrue(start())
        assertEquals(1 to 2, run?.let { it.doneSteps to it.totalSteps })
        assertNull(run?.result)
        mayFinish.complete(Unit)
        assertEquals(PlaylistOrderResult.Saved, run?.result)
        assertEquals(listOf("p"), saved)
        assertNull("nichts fortzusetzen", saver.unfinishedTarget("p", "TITLE_ASC"))
        saver.dismiss(run!!)
        assertNull(run)
    }

    @Test
    fun onlyOneRunAtATimeEvenWhileStopping() {
        val stepFinished = CompletableDeferred<Unit>()
        library.onSaveOrder = { _, onStep ->
            withContext(NonCancellable) { stepFinished.await() }
            onStep(1, 2)
            Result.success(Unit)
        }
        assertTrue(start())
        val first = run!!
        assertFalse(start())
        saver.stop()
        assertTrue(run!!.isStopping)
        assertFalse("der letzte Schritt läuft noch", start())
        saver.dismiss(run!!)
        assertEquals("ein laufender Lauf lässt sich nicht wegwischen", first.id, run?.id)
        stepFinished.complete(Unit)
        assertTrue(run?.result != null)
        assertTrue(start())
    }

    @Test
    fun stoppedRunRemembersWhereItWantedToGo() {
        library.onSaveOrder = { _, onStep ->
            onStep(1, 2)
            CompletableDeferred<Unit>().await()
            Result.success(Unit)
        }
        start()
        saver.stop()
        assertEquals(PlaylistOrderResult.Stopped, run?.result)
        assertEquals(emptyList<String>(), saved)
        assertEquals(listOf("c", "b", "a"), saver.unfinishedTarget("p", "TITLE_ASC"))
        assertNull("andere Sortierung", saver.unfinishedTarget("p", "ARTIST_ASC"))
        assertNull("andere Playlist", saver.unfinishedTarget("q", "TITLE_ASC"))
    }

    @Test
    fun failureBeforeTheFirstStepLeavesNothingToContinue() {
        val error = IOException("offline")
        library.onSaveOrder = { _, _ -> Result.failure(error) }
        start()
        assertEquals(PlaylistOrderResult.Failed(error), run?.result)
        assertEquals(0, run?.doneSteps)
        assertNull(saver.unfinishedTarget("p", "TITLE_ASC"))
    }

    @Test
    fun nothingRemainsAfterLoggingOut() {
        library.onSaveOrder = { _, onStep ->
            onStep(1, 2)
            CompletableDeferred<Unit>().await()
            Result.success(Unit)
        }
        start()
        saver.clear()
        assertNull("auch das späte Ergebnis taucht nicht auf", run)
        assertNull(saver.unfinishedTarget("p", "TITLE_ASC"))
        assertEquals(emptyList<String>(), saved)
    }
}
