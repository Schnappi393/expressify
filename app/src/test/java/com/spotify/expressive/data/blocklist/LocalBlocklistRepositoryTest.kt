package com.spotify.expressive.data.blocklist

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalBlocklistRepositoryTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val store = MemoryPreferences()
    private var nowMs = 1_000L
    private val key = stringPreferencesKey("blocked_music")
    private val repository = repository()

    private fun repository() = LocalBlocklistRepository(store, scope) { nowMs }
    private fun LocalBlocklistRepository.ids() = blocklist.value.entries.map { it.id }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `Sperren überstehen einen Neustart, die neueste steht oben`() = runBlocking<Unit> {
        val (a, b) = blockedSongs("a", "b")
        repository.block(a.copy(blockedAtMs = 1L)).getOrThrow()
        repository.block(b.copy(blockedAtMs = 2L)).getOrThrow()
        assertEquals(listOf("b", "a"), repository.ids())
        assertEquals(repository.blocklist.value, repository().blocklist.value)
    }

    @Test
    fun `erneutes Sperren ersetzt die alte Dauer und lässt sich zurücknehmen`() = runBlocking<Unit> {
        val entry = blockedSongs("a", untilMs = 5_000L).single()
        repository.block(entry).getOrThrow()
        val change = repository.block(entry.copy(untilMs = null)).getOrThrow()
        assertEquals(listOf(null), repository.blocklist.value.entries.map { it.untilMs })
        repository.undo(change).getOrThrow()
        assertEquals(listOf(entry), repository.blocklist.value.entries)
    }

    @Test
    fun `Sperren und Aufheben lassen sich zurücknehmen`() = runBlocking<Unit> {
        val added = repository.block(blockedSongs("a").single()).getOrThrow()
        repository.undo(added).getOrThrow()
        assertTrue(repository.blocklist.value.isEmpty)
        assertFalse("nichts bleibt liegen", key in store.data.value)

        blockedSongs("a", "b", "c").forEachIndexed { i, entry -> repository.block(entry.copy(blockedAtMs = i.toLong())).getOrThrow() }
        val removed = repository.unblock(repository.blocklist.value.entries).getOrThrow()
        assertTrue(repository.blocklist.value.isEmpty)
        repository.undo(removed).getOrThrow()
        assertEquals(listOf("c", "b", "a"), repository.ids())
    }

    @Test
    fun `abgelaufene Sperren verschwinden von selbst und aus dem Speicher`() = runBlocking<Unit> {
        repository.block(blockedSongs("kurz", untilMs = 1_500L).single()).getOrThrow()
        repository.block(blockedSongs("immer").single()).getOrThrow()
        assertEquals(2, repository.ids().size)
        nowMs = 1_500L
        withTimeout(10_000L) { repository.blocklist.first { it.entries.size == 1 } }
        assertEquals(listOf("immer"), repository.ids())
        repository.block(blockedSongs("neu").single()).getOrThrow()
        assertFalse("kurz" in checkNotNull(store.data.value[key]))
    }

    @Test
    fun `voller Speicher und kaputter Inhalt reißen nichts mit`() = runBlocking<Unit> {
        store.isFull = true
        assertTrue(repository.block(blockedSongs("a").single()).isFailure)
        assertTrue(repository.blocklist.value.isEmpty)
        store.isFull = false
        store.edit { it[key] = "kein JSON" }
        assertTrue(repository.blocklist.value.isEmpty)
        repository.block(blockedSongs("a").single()).getOrThrow()
        assertEquals(listOf("a"), repository.ids())
    }
}
