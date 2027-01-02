package com.spotify.expressive.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.spotify.expressive.domain.playback.SavedRules
import com.spotify.expressive.domain.playback.ShowRule
import com.spotify.expressive.domain.playback.SongRange
import com.spotify.expressive.domain.playback.SpeedMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** DataStore ohne Datei. */
class MemoryPreferences(initial: Preferences = emptyPreferences()) : DataStore<Preferences> {
    private val mutex = Mutex()
    var isBroken = false
    override val data = MutableStateFlow(initial)
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = mutex.withLock {
        if (isBroken) throw IOException("voll")
        transform(data.value).also { data.value = it }
    }
}

class PlaybackRuleStoreTest {

    private val preferences = MemoryPreferences()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val store = PlaybackRuleStore(preferences, scope)

    @Test
    fun everythingSurvivesARestart() = runBlocking {
        store.saveSong("spotify:track:a", SongRange(30_000L, 150_000L))
        store.saveSong("spotify:track:b", SongRange(0L, 90_000L))
        store.saveSong("spotify:track:c", SongRange(5_000L))
        store.saveShow("s1", ShowRule(1.5f, 45_000L), SpeedMemory(1f, 1.5f))
        val expected = SavedRules(
            songs = mapOf(
                "spotify:track:a" to SongRange(30_000L, 150_000L),
                "spotify:track:b" to SongRange(0L, 90_000L),
                "spotify:track:c" to SongRange(5_000L),
            ),
            shows = mapOf("s1" to ShowRule(1.5f, 45_000L)),
            speedMemory = SpeedMemory(1f, 1.5f),
        )
        assertEquals(expected, store.saved.value)
        assertEquals(expected, PlaybackRuleStore(MemoryPreferences(preferences.data.value), scope).saved.value)
        assertEquals("neueste zuerst", listOf("c", "b", "a"), store.saved.value.songs.keys.map { it.substringAfterLast(':') })
    }

    @Test
    fun deletedRulesLeaveNothingBehind() = runBlocking {
        store.saveSong("a", SongRange(30_000L))
        store.saveShow("s1", ShowRule(1.5f, 0L))
        store.saveSong("a", null)
        store.saveSong("b", SongRange(0L))
        store.saveShow("s1", null)
        assertTrue(store.saved.value.isEmpty)
        assertTrue(preferences.data.value.asMap().isEmpty())
    }

    @Test
    fun oldestEntriesMakeRoom() = runBlocking {
        repeat(MAX_SONG_RANGES + 3) { store.saveSong("song$it", SongRange(1_000L + it)) }
        assertEquals(MAX_SONG_RANGES, store.saved.value.songs.size)
        assertEquals("song${MAX_SONG_RANGES + 2}", store.saved.value.songs.keys.first())
        assertNull(store.saved.value.songs["song0"])
        // Ein geänderter Eintrag ist wieder der neueste
        store.saveSong("song3", SongRange(9_000L))
        assertEquals(MAX_SONG_RANGES, store.saved.value.songs.size)
        assertEquals("song3", store.saved.value.songs.keys.first())
    }

    @Test
    fun damagedLinesAreIgnored() {
        val broken = mutablePreferencesOf(
            stringPreferencesKey("song_ranges") to "a\t5000\t0\nb\t-1\t0\nc\t9000\t8000\nd\tx\t0\n\t1\t2\n\ne\t0\t0\nf\t1000\t7000\t9",
            stringPreferencesKey("podcast_rules") to "s1\t1.2\t30000\ns2\t9.0\t0\ns3\t1.0\t900000\ns4\tNaN\t0",
            stringPreferencesKey("podcast_speed_memory") to "1.0",
        )
        val saved = PlaybackRuleStore(MemoryPreferences(broken), scope).saved.value
        assertEquals(SavedRules(mapOf("a" to SongRange(5_000L)), mapOf("s1" to ShowRule(1.2f, 30_000L)), null), saved)
    }

    @Test
    fun chosenSpeedFollowsTheRuleOrBecomesTheGeneralOne() = runBlocking {
        store.saveShow("s1", ShowRule(1.5f, 10_000L), SpeedMemory(1f, 1.5f))
        store.chooseSpeed("s1", 2f, isOnPhone = true)
        assertEquals(ShowRule(2f, 10_000L), store.saved.value.shows["s1"])
        assertEquals(SpeedMemory(1f, 2f), store.saved.value.speedMemory)
        // Auf einem anderen Gerät wirkt das Tempo nicht, auf dem Handy bleibt also das alte eingestellt
        store.chooseSpeed("s1", 1.2f, isOnPhone = false)
        assertEquals(1.2f, store.saved.value.shows.getValue("s1").speed)
        assertEquals(SpeedMemory(1f, 2f), store.saved.value.speedMemory)
        // Ohne Einstellung gilt die Wahl ab jetzt allgemein
        store.chooseSpeed("s2", 1.8f, isOnPhone = true)
        assertNull(store.saved.value.speedMemory)
        assertEquals(setOf("s1"), store.saved.value.shows.keys)
    }

    @Test
    fun existingMemoryIsKeptAndFailuresAreReported() = runBlocking {
        store.saveShow("s1", ShowRule(1.5f, 0L), SpeedMemory(1f, 1.5f))
        store.saveShow("s1", ShowRule(1.5f, 5_000L), SpeedMemory(1.5f, 1.5f))
        assertEquals(SpeedMemory(1f, 1.5f), store.saved.value.speedMemory)
        preferences.isBroken = true
        assertTrue(store.saveSong("a", SongRange(5_000L)).isFailure)
        assertTrue(store.saved.value.songs.isEmpty())
    }
}
